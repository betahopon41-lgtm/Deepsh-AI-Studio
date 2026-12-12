package com.wangzan101.mika.studio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.wangzan101.mika.core.tool.HostTool
import com.wangzan101.mika.core.tool.HostToolProp
import com.wangzan101.mika.core.tool.HostToolResult
import com.wangzan101.mika.core.tool.Risk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/** Native Android studio tools exposed to the core agent loop via [HostTool]. */
object DeepshHostTools {

    const val PROMPT_NOTE = """
DEEPSH AI STUDIO NATIVE TOOLS:
- `video_link_info`: Inspect public YouTube, Shorts, Instagram, Pinterest, or direct MP4 URLs (returns title, description, timed transcript, metadata, and sampled keyframes for visual analysis & remake/clone prompt creation). Only operates on publicly accessible content; hand to user if login/CAPTCHA is required.
- `screen_record`: Start or stop native 1080p MP4 screen recording (`Movies/DeepshAIStudio/`) so workflows or AI demos can be captured automatically.
- `video_stitch`: Merge multiple generated MP4 clips (`clips` array, workspace-relative or device Movies paths) with an optional voiceover/music track (`audio_path`) into one long continuous MP4 saved to `Movies/DeepshAIStudio/`.
- `clipboard_rw`: Read or write text via the system clipboard cleanly.
"""

    fun create(context: Context, workspaceDir: File): List<HostTool> {
        val appCtx = context.applicationContext
        return listOf(
            ScreenRecordHostTool(appCtx),
            VideoStitchHostTool(appCtx, workspaceDir),
            VideoLinkInfoHostTool(appCtx, workspaceDir),
            ClipboardHostTool(appCtx),
        )
    }
}

private class ScreenRecordHostTool(private val context: Context) : HostTool {
    override val name = "screen_record"
    override val label = "Screen record"
    override val description = "Start, stop, or check status of native 1080p MP4 screen recording saved to Movies/DeepshAIStudio/."
    override val props = mapOf(
        "action" to HostToolProp("string", "Recording action", enumValues = listOf("start", "stop", "status")),
        "include_audio" to HostToolProp("boolean", "Record microphone audio alongside video when permission is already granted (default false)"),
    )
    override val required = listOf("action")
    override val risk = Risk.Write

    override suspend fun execute(args: JsonObject, visionEnabled: Boolean): HostToolResult {
        val action = args["action"]?.jsonPrimitive?.content ?: "status"
        val includeAudio = args["include_audio"]?.jsonPrimitive?.booleanOrNull ?: false
        return when (action) {
            "start" -> {
                val res = ScreenRecordBus.requestStartAndWait(context, includeAudio)
                res.fold(
                    onSuccess = { path ->
                        HostToolResult(buildJsonObject {
                            put("status", "recording")
                            put("output_path", path)
                        })
                    },
                    onFailure = { err ->
                        HostToolResult(buildJsonObject {
                            put("status", "error")
                            put("error", err.message ?: "Failed to start screen recording")
                        })
                    },
                )
            }
            "stop" -> {
                val res = ScreenRecordBus.requestStopAndWait(context)
                res.fold(
                    onSuccess = { path ->
                        HostToolResult(buildJsonObject {
                            put("status", "saved")
                            put("output_path", path)
                        })
                    },
                    onFailure = { err ->
                        HostToolResult(buildJsonObject {
                            put("status", "error")
                            put("error", err.message ?: "Failed to stop screen recording")
                        })
                    },
                )
            }
            else -> {
                val st = ScreenRecordBus.status.value
                HostToolResult(buildJsonObject {
                    when (st) {
                        is ScreenRecordBus.Status.Recording -> {
                            put("status", "recording")
                            put("output_path", st.outputPath)
                            put("started_at_ms", st.startedAtMs)
                        }
                        is ScreenRecordBus.Status.Failed -> {
                            put("status", "failed")
                            put("error", st.message)
                        }
                        ScreenRecordBus.Status.Idle -> {
                            put("status", "idle")
                            ScreenRecordBus.lastSavedPath.value?.let { put("last_saved_path", it) }
                        }
                    }
                })
            }
        }
    }
}

private class VideoStitchHostTool(
    private val context: Context,
    private val workspaceDir: File,
) : HostTool {
    override val name = "video_stitch"
    override val label = "Stitch video clips"
    override val description = "Merge multiple MP4 clips (generated scenes or recordings) plus optional MP3/AAC voiceover/music into one long MP4 in Movies/DeepshAIStudio/."
    override val props = mapOf(
        "clips" to HostToolProp("array", "Ordered list of clip paths (workspace-relative or device absolute paths)", itemType = "string"),
        "audio_path" to HostToolProp("string", "Optional MP3, M4A, or AAC audio file path to mux across the merged video"),
        "output_name" to HostToolProp("string", "Optional base filename without extension"),
    )
    override val required = listOf("clips")
    override val risk = Risk.Write

    override suspend fun execute(args: JsonObject, visionEnabled: Boolean): HostToolResult {
        val rawArr: JsonArray? = runCatching { args["clips"]?.jsonArray }.getOrNull()
        val clips = rawArr?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() }.orEmpty()
        val audioPath = args["audio_path"]?.jsonPrimitive?.content
        val outputName = args["output_name"]?.jsonPrimitive?.content

        return runCatching {
            val res = DeepshVideoStitcher.stitch(context, clips, workspaceDir, audioPath, outputName)
            HostToolResult(buildJsonObject {
                put("status", "saved")
                put("output_path", res.outputPath)
                res.contentUri?.let { put("content_uri", it) }
                put("duration_ms", res.durationMs)
                put("size_bytes", res.sizeBytes)
                put("clip_count", res.clipCount)
            })
        }.getOrElse { err ->
            HostToolResult(buildJsonObject {
                put("status", "error")
                put("error", err.message ?: "Failed to stitch video clips")
            })
        }
    }
}

private class VideoLinkInfoHostTool(
    private val context: Context,
    private val workspaceDir: File,
) : HostTool {
    override val name = "video_link_info"
    override val label = "Inspect video link"
    override val description = "Fetch public metadata, description, captions transcript, and sampled visual frames/thumbnail from a public video URL for analysis or remake prompt generation."
    override val props = mapOf(
        "url" to HostToolProp("string", "Public video URL (YouTube, Shorts, Instagram, Pinterest, or direct MP4)"),
        "sample_frames" to HostToolProp("integer", "Number of keyframes to extract if direct MP4 is available (1..8, default 6)"),
        "download_clip" to HostToolProp("boolean", "Save accessible MP4 into workspace as ref_video.mp4 (default true)"),
    )
    override val required = listOf("url")
    override val risk = Risk.Read

    override suspend fun execute(args: JsonObject, visionEnabled: Boolean): HostToolResult {
        val url = args["url"]?.jsonPrimitive?.content.orEmpty()
        val sampleFrames = args["sample_frames"]?.jsonPrimitive?.intOrNull ?: 6
        val downloadClip = args["download_clip"]?.jsonPrimitive?.booleanOrNull ?: true

        return runCatching {
            val out = VideoLinkAnalyzer.analyze(context, url, workspaceDir, sampleFrames, downloadClip, visionEnabled)
            HostToolResult(out.summary, out.images)
        }.getOrElse { err ->
            HostToolResult(buildJsonObject {
                put("status", "error")
                put("error", err.message ?: "Failed to inspect video link")
            })
        }
    }
}

private class ClipboardHostTool(private val context: Context) : HostTool {
    override val name = "clipboard_rw"
    override val label = "Clipboard"
    override val description = "Read or write plain text on the Android system clipboard."
    override val props = mapOf(
        "action" to HostToolProp("string", "read or write", enumValues = listOf("read", "write")),
        "text" to HostToolProp("string", "Text to copy when action is write"),
    )
    override val required = listOf("action")
    override val risk = Risk.Write

    override suspend fun execute(args: JsonObject, visionEnabled: Boolean): HostToolResult {
        val action = args["action"]?.jsonPrimitive?.content ?: "read"
        val text = args["text"]?.jsonPrimitive?.content.orEmpty()
        val done = CompletableDeferred<JsonObject>()
        Handler(Looper.getMainLooper()).post {
            runCatching {
                val cm = context.getSystemService(ClipboardManager::class.java)
                    ?: error("ClipboardManager unavailable")
                if (action == "write") {
                    cm.setPrimaryClip(ClipData.newPlainText("Deepsh AI Studio", text))
                    done.complete(buildJsonObject {
                        put("status", "copied")
                        put("length", text.length)
                    })
                } else {
                    val clip = cm.primaryClip
                    val clipText = if (clip != null && clip.itemCount > 0) {
                        clip.getItemAt(0).coerceToText(context)?.toString().orEmpty()
                    } else ""
                    done.complete(buildJsonObject {
                        put("status", if (clipText.isNotEmpty()) "ok" else "empty_or_background_restricted")
                        put("text", clipText)
                    })
                }
            }.onFailure { err ->
                done.complete(buildJsonObject {
                    put("status", "error")
                    put("error", err.message ?: "Clipboard access failed")
                })
            }
        }
        val res = withTimeoutOrNull(3_000L) { done.await() } ?: buildJsonObject {
            put("status", "error")
            put("error", "Clipboard handler timed out")
        }
        return HostToolResult(res)
    }
}

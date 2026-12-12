package com.wangzan101.mika.studio.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.settings.ui.PinSetupDialog
import com.wangzan101.mika.studio.DeepshSkillSeeder
import com.wangzan101.mika.studio.DeepshStudioPrefs
import com.wangzan101.mika.studio.DeepshVideoStitcher
import com.wangzan101.mika.studio.ScreenRecordBus
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaSwitch
import com.wangzan101.mika.ui.components.PillTone
import com.wangzan101.mika.ui.components.RowActions
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.StatusPill
import com.wangzan101.mika.ui.components.SubPage
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Deepsh AI Studio control hub: screen capture, Google Flow launcher, video stitcher, skill sync, and PIN lock. */
@Composable
fun StudioScreen(
    onBack: () -> Unit,
    onOpenFlowBrowser: () -> Unit,
    onPrefillChat: (String) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    val recordStatus by ScreenRecordBus.status.collectAsState()
    val lastRecording by ScreenRecordBus.lastSavedPath.collectAsState()
    val seededSkills by DeepshSkillSeeder.seededSkills.collectAsState()
    val pinEnabled by DeepshStudioPrefs.pinEnabled.collectAsState()

    var includeAudio by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var resyncing by remember { mutableStateOf(false) }

    val selectedVideoUris = remember { mutableStateListOf<Uri>() }
    val selectedVideoNames = remember { mutableStateListOf<String>() }
    var selectedAudioUri by remember { mutableStateOf<Uri?>(null) }
    var selectedAudioName by remember { mutableStateOf<String?>(null) }
    var stitching by remember { mutableStateOf(false) }
    var stitchOutput by remember { mutableStateOf<String?>(null) }
    var stitchError by remember { mutableStateOf<String?>(null) }

    val pickVideosLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            selectedVideoUris.clear()
            selectedVideoNames.clear()
            uris.forEach { uri ->
                selectedVideoUris.add(uri)
                selectedVideoNames.add(resolveDisplayName(context, uri))
            }
            stitchError = null
        }
    }

    val pickAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            selectedAudioUri = uri
            selectedAudioName = resolveDisplayName(context, uri)
            stitchError = null
        }
    }

    val recording = recordStatus is ScreenRecordBus.Status.Recording

    SubPage("Deepsh AI Studio", onBack) {
        GroupLabel("1080p MP4 Screen Recorder")
        GroupCard(
            note = when (val st = recordStatus) {
                is ScreenRecordBus.Status.Recording -> "Recording active -> ${st.outputPath}"
                is ScreenRecordBus.Status.Failed -> "Last error: ${st.message}"
                ScreenRecordBus.Status.Idle -> lastRecording?.let { "Last saved -> $it" }
            },
            noteColor = when (recordStatus) {
                is ScreenRecordBus.Status.Recording -> c.accent
                is ScreenRecordBus.Status.Failed -> c.bad
                ScreenRecordBus.Status.Idle -> c.ink2
            },
        ) {
            ListRow(
                icon = if (recording) MikaIcons.Stop else MikaIcons.Camera,
                title = if (recording) "Screen Recording Running" else "Screen Recorder Ready",
                subtitle = "Saves crisp 1080p MP4 directly to Movies/DeepshAIStudio",
                first = true,
                tone = if (recording) TileTone.Accent else TileTone.Neutral,
            ) {
                StatusPill(
                    if (recording) "REC" else "Idle",
                    if (recording) PillTone.Accent else PillTone.Neutral,
                )
            }
            ListRow(
                icon = MikaIcons.Mic,
                title = "Include Microphone Audio",
                subtitle = "Attach mic track if microphone permission is already granted",
                onClick = { includeAudio = !includeAudio },
            ) {
                MikaSwitch(includeAudio, onCheckedChange = { includeAudio = it })
            }
            RowActions {
                MikaButton(
                    text = if (recording) "Stop Recording" else "Start Recording",
                    onClick = {
                        if (recording) ScreenRecordBus.triggerStopBroadcast(context)
                        else ScreenRecordBus.launchConsentUi(context, includeAudio)
                    },
                    kind = if (recording) ButtonKind.Tonal else ButtonKind.Primary,
                    size = ButtonSize.Medium,
                )
            }
        }

        GroupLabel("AI Video & Clone Workflows")
        GroupCard {
            ListRow(
                icon = MikaIcons.Globe,
                title = "Open Google Flow AI",
                subtitle = "Sign in or watch Nano Banana & Veo clip generation in built-in browser",
                first = true,
                onClick = onOpenFlowBrowser,
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Play,
                title = "Clone Any Video Link -> Prompts",
                subtitle = "Analyze public YouTube/Reels/Pinterest link keyframes & transcript",
                onClick = {
                    onPrefillChat(
                        "Inspect this public video link using video_link_info, examine the transcript and frames, and create full 4-section clone remake prompts + Flow AI scene prompts:\n",
                    )
                },
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Spark,
                title = "New Stickman / Vox Studio Video",
                subtitle = "Launch full autopilot multi-scene production + video_stitch",
                onClick = {
                    onPrefillChat(
                        "Create a 9:16 vertical viral video using deepsh-mobile-studio + social-media-grow (with Google Flow scenes and video_stitch assembly) on topic:\n",
                    )
                },
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Frame,
                title = "3D Construction Explainer (2-Prompt)",
                subtitle = "Build a deterministic 1080x1920 Three.js HTML explainer animation",
                onClick = {
                    onPrefillChat(
                        "Use the 3d-explainer-studio skill to build and validate a 20-second vertical 1080x1920 3D explainer animation for:\n",
                    )
                },
            ) { RowChevron() }
        }

        GroupLabel("Native Long Video Stitcher")
        GroupCard(
            note = stitchError ?: stitchOutput?.let { "Saved merged MP4 -> $it" },
            noteColor = if (stitchError != null) c.bad else c.ok,
        ) {
            ListRow(
                icon = MikaIcons.Photos,
                title = "Video Clips (${selectedVideoUris.size} selected)",
                subtitle = if (selectedVideoNames.isEmpty()) "Tap to pick 2+ MP4 clips in playback order" else selectedVideoNames.joinToString(", "),
                first = true,
                onClick = { pickVideosLauncher.launch(arrayOf("video/mp4", "video/*")) },
            ) { RowChevron() }
            ListRow(
                icon = MikaIcons.Sound,
                title = "Optional Voiceover / Music Track",
                subtitle = selectedAudioName ?: "None selected (keeps clip audio if present)",
                onClick = { pickAudioLauncher.launch(arrayOf("audio/*")) },
            ) { RowChevron() }
            RowActions {
                MikaButton(
                    text = if (stitching) "Stitching..." else "Stitch to 1080p MP4",
                    enabled = !stitching && selectedVideoUris.isNotEmpty(),
                    size = ButtonSize.Medium,
                    onClick = {
                        stitching = true
                        stitchError = null
                        stitchOutput = null
                        scope.launch {
                            val result = stitchSelectedUris(
                                context,
                                selectedVideoUris.toList(),
                                selectedAudioUri,
                            )
                            stitching = false
                            result.onSuccess { path ->
                                stitchOutput = path
                                Toast.makeText(context, "Stitched MP4 saved to Movies/DeepshAIStudio", Toast.LENGTH_LONG).show()
                            }.onFailure { err ->
                                stitchError = err.message ?: "Stitch failed"
                            }
                        }
                    },
                )
                if (selectedAudioUri != null || selectedVideoUris.isNotEmpty()) {
                    MikaButton(
                        text = "Clear",
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Medium,
                        onClick = {
                            selectedVideoUris.clear()
                            selectedVideoNames.clear()
                            selectedAudioUri = null
                            selectedAudioName = null
                            stitchError = null
                        },
                    )
                }
            }
        }

        GroupLabel("Bundled Skills & Security")
        GroupCard {
            ListRow(
                icon = MikaIcons.Refresh,
                title = "Bundled Creator Skills (${seededSkills.size} ready)",
                subtitle = seededSkills.joinToString(", ").ifEmpty { "Tap to sync bundled studio skills into workspace" },
                first = true,
                onClick = {
                    if (resyncing) return@ListRow
                    resyncing = true
                    scope.launch {
                        val updated = DeepshSkillSeeder.resyncBundledSkills(app, forceOverwrite = true)
                        resyncing = false
                        Toast.makeText(context, "Synced $updated bundled skills", Toast.LENGTH_SHORT).show()
                    }
                },
            ) {
                StatusPill(if (resyncing) "Syncing" else "Active", PillTone.Ok)
            }
            ListRow(
                icon = MikaIcons.Lock,
                title = "App Lock PIN",
                subtitle = if (pinEnabled) "Require PIN when opening Deepsh AI Studio" else "Off — tap to set a 4-8 digit security PIN",
                onClick = { showPinDialog = true },
            ) {
                StatusPill(if (pinEnabled) "On" else "Off", if (pinEnabled) PillTone.Ok else PillTone.Neutral)
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Autopilot & Ultra-Fast touch pacing enabled on first launch. You can fine-tune model keys or accessibility anytime in Settings.",
                style = MikaType.Hint,
                color = c.ink3,
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showPinDialog) {
        PinSetupDialog(onDismiss = { showPinDialog = false })
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String {
    val queried = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
    return queried ?: uri.lastPathSegment?.substringAfterLast('/') ?: "media"
}

private suspend fun stitchSelectedUris(
    context: Context,
    videoUris: List<Uri>,
    audioUri: Uri?,
): Result<String> = withContext(Dispatchers.IO) {
    val tempFiles = mutableListOf<File>()
    runCatching {
        val clipPaths = videoUris.mapIndexed { idx, uri ->
            val tmp = File.createTempFile("pick_v_${idx}_", ".mp4", context.cacheDir)
            tempFiles += tmp
            copyUriToFile(context, uri, tmp)
            tmp.absolutePath
        }
        val audioPath = audioUri?.let { uri ->
            val ext = resolveDisplayName(context, uri).substringAfterLast('.', "mp3")
            val tmp = File.createTempFile("pick_a_", ".$ext", context.cacheDir)
            tempFiles += tmp
            copyUriToFile(context, uri, tmp)
            tmp.absolutePath
        }
        val res = DeepshVideoStitcher.stitch(context, clipPaths, audioPath = audioPath)
        res.outputPath
    }.also {
        tempFiles.forEach { runCatching { it.delete() } }
    }
}

private fun copyUriToFile(context: Context, uri: Uri, dest: File) {
    context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(dest).use { out -> input.copyTo(out, 64 * 1024) }
    } ?: throw IllegalStateException("Cannot read picked file: $uri")
}

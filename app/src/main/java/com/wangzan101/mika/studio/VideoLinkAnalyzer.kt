package com.wangzan101.mika.studio

import android.content.Context
import android.media.MediaMetadataRetriever
import com.wangzan101.mika.media.VideoProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** Inspects public video links (oEmbed, OpenGraph, public YouTube captions, and accessible MP4 frames). */
object VideoLinkAnalyzer {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private const val UA = "Mozilla/5.0 (Linux; Android 13; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Mobile Safari/537.36"
    private const val MAX_DIRECT_VIDEO_BYTES = 35L * 1024L * 1024L

    data class AnalysisOutput(
        val summary: JsonObject,
        val images: List<ByteArray>,
    )

    suspend fun analyze(
        context: Context,
        url: String,
        workspaceDir: File?,
        sampleFrames: Int = 6,
        downloadClip: Boolean = true,
        visionEnabled: Boolean = true,
    ): AnalysisOutput = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
            "Expected http(s) URL"
        }

        val ytId = extractYouTubeId(cleanUrl)
        val oembed = fetchOEmbed(cleanUrl, isYouTube = ytId != null)
        val html = if (isDirectVideoUrl(cleanUrl)) null else fetchText(cleanUrl, maxBytes = 1_500_000)

        val metaTitle = oembed?.get("title")?.jsonPrimitive?.contentOrNull
            ?: html?.let { metaTag(it, "og:title") ?: titleTag(it) }.orEmpty()
        val author = oembed?.get("author_name")?.jsonPrimitive?.contentOrNull
            ?: html?.let { metaTag(it, "author") }.orEmpty()
        val description = html?.let { metaTag(it, "og:description") ?: metaTag(it, "description") }.orEmpty()
        val thumbnailUrl = oembed?.get("thumbnail_url")?.jsonPrimitive?.contentOrNull
            ?: html?.let { metaTag(it, "og:image") ?: metaTag(it, "twitter:image") }.orEmpty()

        val captionText = if (ytId != null && html != null) fetchYouTubeTranscript(html) else ""

        val directVideoUrl = when {
            isDirectVideoUrl(cleanUrl) -> cleanUrl
            html != null -> extractDirectMp4(html)
            else -> null
        }

        var localClipPath: String? = null
        var durationMs: Long? = null
        var width = 0
        var height = 0
        var hasAudio = false
        val frameImages = mutableListOf<ByteArray>()

        if (directVideoUrl != null) {
            val targetDir = workspaceDir?.also { it.mkdirs() } ?: context.cacheDir
            val clipFile = if (downloadClip && workspaceDir != null) {
                File(targetDir, "ref_video.mp4")
            } else {
                File.createTempFile("vlink_", ".mp4", context.cacheDir)
            }
            val downloaded = downloadSmallVideo(directVideoUrl, clipFile)
            if (downloaded) {
                if (downloadClip && workspaceDir != null) {
                    localClipPath = "ref_video.mp4"
                }
                val count = sampleFrames.coerceIn(1, 8)
                probeLocalFile(clipFile, if (visionEnabled) count else 0)?.let { probed ->
                    durationMs = probed.durationMs
                    width = probed.width
                    height = probed.height
                    hasAudio = probed.hasAudio
                    frameImages += probed.frames
                }
                if (!(downloadClip && workspaceDir != null)) {
                    runCatching { clipFile.delete() }
                }
            } else {
                runCatching { clipFile.delete() }
            }
        }

        if (frameImages.isEmpty() && visionEnabled && thumbnailUrl.isNotBlank()) {
            fetchBytes(thumbnailUrl, maxBytes = 4_000_000L)?.let { frameImages += it }
        }

        val summary = buildJsonObject {
            put("url", cleanUrl)
            put("platform", detectPlatform(cleanUrl, ytId != null))
            if (ytId != null) put("youtube_id", ytId)
            put("title", metaTitle)
            if (author.isNotBlank()) put("author", author)
            if (description.isNotBlank()) put("description", description.take(2_000))
            if (thumbnailUrl.isNotBlank()) put("thumbnail_url", thumbnailUrl)
            if (directVideoUrl != null) put("direct_video_url", directVideoUrl)
            put("direct_mp4_downloaded", localClipPath != null || (directVideoUrl != null && frameImages.isNotEmpty()))
            if (localClipPath != null) put("workspace_clip_path", localClipPath)
            if (durationMs != null) put("duration_ms", durationMs)
            if (width > 0 && height > 0) {
                put("width", width)
                put("height", height)
            }
            put("has_audio", hasAudio)
            put("attached_image_count", frameImages.size)
            if (captionText.isNotBlank()) {
                put("transcript", captionText.take(6_000))
            } else {
                put("transcript", "")
                put("next_step_hint", "Public page had no inline captions/MP4; if more detail is needed, open url via web_open or ask user to share/record clip.")
            }
        }
        AnalysisOutput(summary, frameImages)
    }

    private fun extractYouTubeId(url: String): String? {
        val m1 = Regex("""(?:youtube\.com/watch\?[^#]*v=|youtu\.be/|youtube\.com/shorts/|youtube\.com/embed/)([A-Za-z0-9_-]{11})""").find(url)
        return m1?.groupValues?.getOrNull(1)
    }

    private fun detectPlatform(url: String, isYt: Boolean): String = when {
        isYt -> if ("/shorts/" in url) "youtube_shorts" else "youtube"
        "instagram.com" in url -> "instagram"
        "pinterest." in url || "pin.it" in url -> "pinterest"
        "tiktok.com" in url -> "tiktok"
        "facebook.com" in url || "fb.watch" in url -> "facebook"
        else -> "web"
    }

    private fun isDirectVideoUrl(url: String): Boolean {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        return clean.endsWith(".mp4") || clean.endsWith(".mov") || clean.endsWith(".webm")
    }

    private fun fetchOEmbed(url: String, isYouTube: Boolean): JsonObject? {
        val enc = URLEncoder.encode(url, "UTF-8")
        val endpoints = if (isYouTube) {
            listOf("https://www.youtube.com/oembed?url=$enc&format=json", "https://noembed.com/embed?url=$enc")
        } else {
            listOf("https://noembed.com/embed?url=$enc")
        }
        for (ep in endpoints) {
            val body = fetchText(ep, 250_000) ?: continue
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: continue
            if ("error" !in obj && obj.containsKey("title")) return obj
        }
        return null
    }

    private fun fetchYouTubeTranscript(html: String): String {
        val marker = "\"captionTracks\":"
        val idx = html.indexOf(marker)
        if (idx < 0) return ""
        val after = html.substring(idx + marker.length)
        val arrayStr = extractJsonArray(after) ?: return ""
        val arr: JsonArray = runCatching { json.parseToJsonElement(arrayStr).jsonArray }.getOrNull() ?: return ""
        val chosen = arr.firstOrNull { el ->
            val lang = el.jsonObject["languageCode"]?.jsonPrimitive?.contentOrNull.orEmpty()
            lang.startsWith("en") || lang.startsWith("hi")
        } ?: arr.firstOrNull() ?: return ""
        val baseUrl = chosen.jsonObject["baseUrl"]?.jsonPrimitive?.contentOrNull?.replace("\\u0026", "&") ?: return ""
        val xml = fetchText(baseUrl, 500_000) ?: return ""
        val lineMatcher = Pattern.compile("""<text start="([0-9.]+)"[^>]*>(.*?)</text>""", Pattern.DOTALL).matcher(xml)
        val sb = StringBuilder()
        while (lineMatcher.find() && sb.length < 6_000) {
            val sec = lineMatcher.group(1)?.toDoubleOrNull()?.toInt() ?: 0
            val mm = sec / 60
            val ss = sec % 60
            val raw = decodeHtmlEntities(lineMatcher.group(2).orEmpty())
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (raw.isNotEmpty()) {
                sb.append(String.format(java.util.Locale.US, "[%02d:%02d] %s\n", mm, ss, raw))
            }
        }
        return sb.toString().trim()
    }

    private fun extractJsonArray(src: String): String? {
        var i = 0
        while (i < src.length && src[i].isWhitespace()) i++
        if (i >= src.length || src[i] != '[') return null
        var depth = 0
        var inStr = false
        var escape = false
        val start = i
        while (i < src.length && i - start < 20_000) {
            val c = src[i]
            if (escape) {
                escape = false
            } else if (c == '\\' && inStr) {
                escape = true
            } else if (c == '"') {
                inStr = !inStr
            } else if (!inStr) {
                if (c == '[') depth++
                else if (c == ']') {
                    depth--
                    if (depth == 0) return src.substring(start, i + 1)
                }
            }
            i++
        }
        return null
    }

    private fun extractDirectMp4(html: String): String? {
        metaTag(html, "og:video:secure_url")?.takeIf { ".mp4" in it.lowercase() }?.let { return it }
        metaTag(html, "og:video")?.takeIf { ".mp4" in it.lowercase() }?.let { return it }
        val raw = Regex("""https://[^\s"'<>\\]+\.mp4(?:\?[^\s"'<>\\]+)?""").find(html)?.value
        return raw?.replace("\\/", "/")?.replace("\\u0026", "&")
    }

    private fun metaTag(html: String, name: String): String? {
        val esc = Pattern.quote(name)
        val p1 = Pattern.compile("""<meta[^>]+(?:property|name)=["']$esc["'][^>]+content=["']([^"']+)["']""", Pattern.CASE_INSENSITIVE)
        val m1 = p1.matcher(html)
        if (m1.find()) return decodeHtmlEntities(m1.group(1).orEmpty()).trim()
        val p2 = Pattern.compile("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$esc["']""", Pattern.CASE_INSENSITIVE)
        val m2 = p2.matcher(html)
        if (m2.find()) return decodeHtmlEntities(m2.group(1).orEmpty()).trim()
        return null
    }

    private fun titleTag(html: String): String? {
        val m = Pattern.compile("""<title[^>]*>(.*?)</title>""", Pattern.CASE_INSENSITIVE or Pattern.DOTALL).matcher(html)
        return if (m.find()) decodeHtmlEntities(m.group(1).orEmpty()).trim() else null
    }

    private fun decodeHtmlEntities(s: String): String = s
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&#x27;", "'")

    private fun fetchText(url: String, maxBytes: Int): String? {
        val bytes = fetchBytes(url, maxBytes.toLong()) ?: return null
        return bytes.toString(Charsets.UTF_8)
    }

    private fun fetchBytes(url: String, maxBytes: Long): ByteArray? = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val body = resp.body ?: return@use null
            val len = body.contentLength()
            if (len > maxBytes) return@use null
            val stream = body.byteStream()
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (total < maxBytes) {
                val n = stream.read(buf)
                if (n < 0) break
                val take = minOf(n.toLong(), maxBytes - total).toInt()
                out.write(buf, 0, take)
                total += take
            }
            out.toByteArray()
        }
    }.getOrNull()

    private fun downloadSmallVideo(url: String, dest: File): Boolean = runCatching {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@use false
            val body = resp.body ?: return@use false
            val len = body.contentLength()
            if (len > MAX_DIRECT_VIDEO_BYTES) return@use false
            var total = 0L
            FileOutputStream(dest).use { out ->
                val buf = ByteArray(32 * 1024)
                val stream = body.byteStream()
                while (true) {
                    val n = stream.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_DIRECT_VIDEO_BYTES) return@use false
                    out.write(buf, 0, n)
                }
            }
            dest.length() > 1024L
        }
    }.getOrDefault(false)

    private class Probed(
        val durationMs: Long?,
        val width: Int,
        val height: Int,
        val hasAudio: Boolean,
        val frames: List<ByteArray>,
    )

    private fun probeLocalFile(file: File, frameCount: Int): Probed? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.absolutePath)
            val meta = VideoProbe.meta(r)
            val dur = meta.durationMs ?: 0L
            val frames = if (frameCount > 0 && dur > 0L) {
                VideoProbe.sampleTimes(dur, frameCount).mapNotNull { t -> VideoProbe.frameJpeg(r, t, 720) }
            } else {
                emptyList()
            }
            Probed(meta.durationMs, meta.width, meta.height, meta.hasAudio, frames)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { r.release() }
        }
    }
}

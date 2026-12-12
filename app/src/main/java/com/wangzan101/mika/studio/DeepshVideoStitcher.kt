package com.wangzan101.mika.studio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Result of stitching clips into a single continuous MP4 saved to Movies/DeepshAIStudio. */
data class StitchResult(
    val outputPath: String,
    val contentUri: String?,
    val durationMs: Long,
    val sizeBytes: Long,
    val clipCount: Int,
)

/** Native MediaExtractor + MediaMuxer long-form MP4 assembler with optional audio track replacement. */
object DeepshVideoStitcher {

    fun resolveMediaFile(rawPath: String, workspaceDir: File?): File? {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return null
        val candidates = buildList {
            add(File(trimmed))
            if (workspaceDir != null && !File(trimmed).isAbsolute) {
                add(File(workspaceDir, trimmed))
            }
            val movies = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            add(File(File(movies, "DeepshAIStudio"), trimmed))
            add(File(movies, trimmed))
            val dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            add(File(dl, trimmed))
        }
        return candidates.firstOrNull { it.isFile && it.length() > 0L }
    }

    suspend fun stitch(
        context: Context,
        clipPaths: List<String>,
        workspaceDir: File? = null,
        audioPath: String? = null,
        outputName: String? = null,
    ): StitchResult = withContext(Dispatchers.IO) {
        val files = clipPaths.mapNotNull { resolveMediaFile(it, workspaceDir) }
        require(files.isNotEmpty()) { "No readable video clips found for paths: ${clipPaths.joinToString()}" }

        val customAudioFile = audioPath?.takeIf { it.isNotBlank() }?.let { path ->
            resolveMediaFile(path, workspaceDir)
                ?: throw IllegalArgumentException("Audio file not found: $path")
        }

        val safeTitle = (outputName?.takeIf { it.isNotBlank() } ?: run {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            "deepsh_long_$stamp"
        }).replace(Regex("[^A-Za-z0-9_\\-]"), "_").trimEnd('_').ifEmpty { "deepsh_long" }
        val fileName = if (safeTitle.endsWith(".mp4", true)) safeTitle else "$safeTitle.mp4"

        val tmpFile = File.createTempFile("stitch_", ".mp4", context.cacheDir)
        try {
            val totalUs = muxClips(files, customAudioFile, tmpFile)
            val saved = exportToMovies(context, tmpFile, fileName)
            StitchResult(
                outputPath = saved.first,
                contentUri = saved.second,
                durationMs = totalUs / 1_000L,
                sizeBytes = tmpFile.length(),
                clipCount = files.size,
            )
        } finally {
            runCatching { tmpFile.delete() }
        }
    }

    private suspend fun muxClips(clips: List<File>, customAudio: File?, outFile: File): Long {
        val firstProbe = probeFormat(clips.first())
        val orientationHint = probeOrientation(clips.first())
        val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        var videoOutTrack = -1
        var audioOutTrack = -1

        try {
            val videoFormat = firstProbe.videoFormat
                ?: throw IllegalStateException("First clip has no video track: ${clips.first().name}")
            videoOutTrack = muxer.addTrack(videoFormat)

            val audioFormat = if (customAudio != null) {
                prepareAacFormat(customAudio)
            } else {
                firstProbe.audioFormat
            }
            if (audioFormat != null) {
                audioOutTrack = runCatching { muxer.addTrack(audioFormat) }.getOrDefault(-1)
            }
            if (orientationHint != 0) muxer.setOrientationHint(orientationHint)

            muxer.start()
            muxerStarted = true

            var videoOffsetUs = 0L
            var audioOffsetUs = 0L
            val buf = ByteBuffer.allocateDirect(1024 * 1024)
            val info = MediaCodec.BufferInfo()

            for (clip in clips) {
                currentCoroutineContext().ensureActive()
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(clip.absolutePath)
                    val vTrack = findTrack(extractor, "video/")
                    val aTrack = if (customAudio == null && audioOutTrack >= 0) findTrack(extractor, "audio/") else -1
                    if (vTrack >= 0) extractor.selectTrack(vTrack)
                    if (aTrack >= 0) extractor.selectTrack(aTrack)

                    var clipMaxVideoPts = 0L
                    var clipMaxAudioPts = 0L
                    var vStep = 33_333L
                    var lastVPts = -1L

                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val trackIdx = extractor.sampleTrackIndex
                        if (trackIdx < 0) break
                        buf.clear()
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) break

                        val rawPts = extractor.sampleTime.coerceAtLeast(0L)
                        val syncFlag = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else {
                            0
                        }
                        info.offset = 0
                        info.size = sampleSize
                        info.flags = syncFlag

                        if (trackIdx == vTrack) {
                            if (lastVPts in 0 until rawPts) {
                                vStep = (rawPts - lastVPts).coerceIn(10_000L, 100_000L)
                            }
                            lastVPts = rawPts
                            info.presentationTimeUs = videoOffsetUs + rawPts
                            if (rawPts > clipMaxVideoPts) clipMaxVideoPts = rawPts
                            muxer.writeSampleData(videoOutTrack, buf, info)
                        } else if (trackIdx == aTrack && audioOutTrack >= 0) {
                            info.presentationTimeUs = audioOffsetUs + rawPts
                            if (rawPts > clipMaxAudioPts) clipMaxAudioPts = rawPts
                            muxer.writeSampleData(audioOutTrack, buf, info)
                        }
                        extractor.advance()
                    }
                    val clipDur = maxOf(clipMaxVideoPts + vStep, clipMaxAudioPts + 23_220L)
                    videoOffsetUs += clipDur
                    audioOffsetUs += clipDur
                } finally {
                    runCatching { extractor.release() }
                }
            }

            if (customAudio != null && audioOutTrack >= 0) {
                writeCustomAudioTrack(customAudio, muxer, audioOutTrack, videoOffsetUs)
            }

            return videoOffsetUs
        } finally {
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private class ClipTracks(val videoFormat: MediaFormat?, val audioFormat: MediaFormat?)

    private fun probeFormat(file: File): ClipTracks {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            val v = findTrack(extractor, "video/")
            val a = findTrack(extractor, "audio/")
            ClipTracks(
                videoFormat = if (v >= 0) extractor.getTrackFormat(v) else null,
                audioFormat = if (a >= 0) extractor.getTrackFormat(a) else null,
            )
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun probeOrientation(file: File): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        } catch (_: Throwable) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun prepareAacFormat(audioFile: File): MediaFormat? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(audioFile.absolutePath)
            val a = findTrack(extractor, "audio/")
            if (a < 0) return null
            val fmt = extractor.getTrackFormat(a)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: return null
            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                fmt
            } else {
                val sampleRate = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44_100
                val channels = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
                MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                }
            }
        } finally {
            runCatching { extractor.release() }
        }
    }

    private suspend fun writeCustomAudioTrack(audioFile: File, muxer: MediaMuxer, outTrack: Int, maxVideoUs: Long) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(audioFile.absolutePath)
            val track = findTrack(extractor, "audio/")
            if (track < 0) return
            val srcFormat = extractor.getTrackFormat(track)
            val mime = srcFormat.getString(MediaFormat.KEY_MIME) ?: return
            extractor.selectTrack(track)

            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                val buf = ByteBuffer.allocateDirect(256 * 1024)
                val info = MediaCodec.BufferInfo()
                while (true) {
                    currentCoroutineContext().ensureActive()
                    buf.clear()
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) break
                    val pts = extractor.sampleTime.coerceAtLeast(0L)
                    if (pts > maxVideoUs) break
                    val syncFlag = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }
                    info.set(0, size, pts, syncFlag)
                    muxer.writeSampleData(outTrack, buf, info)
                    extractor.advance()
                }
            } else {
                transcodeAudioToAacMuxer(extractor, srcFormat, muxer, outTrack, maxVideoUs)
            }
        } finally {
            runCatching { extractor.release() }
        }
    }

    private suspend fun transcodeAudioToAacMuxer(
        extractor: MediaExtractor,
        srcFormat: MediaFormat,
        muxer: MediaMuxer,
        outTrack: Int,
        maxVideoUs: Long,
    ) {
        val srcMime = srcFormat.getString(MediaFormat.KEY_MIME) ?: return
        val sampleRate = if (srcFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) srcFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44_100
        val channels = if (srcFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) srcFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2

        val decoder = MediaCodec.createDecoderByType(srcMime)
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        try {
            val encFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 262_144)
            }
            decoder.configure(srcFormat, null, null, 0)
            encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            decoder.start()
            encoder.start()

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var decoderDone = false
            var encoderDone = false
            var lastEncPts = -1L

            while (!encoderDone) {
                currentCoroutineContext().ensureActive()
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0 || extractor.sampleTime > maxVideoUs) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0)
                            extractor.advance()
                        }
                    }
                }

                if (!decoderDone) {
                    val decIdx = decoder.dequeueOutputBuffer(decInfo, 5_000L)
                    if (decIdx >= 0) {
                        val decBuf = decoder.getOutputBuffer(decIdx)
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        if (decInfo.size > 0 && decBuf != null) {
                            val pcm = ByteArray(decInfo.size)
                            decBuf.position(decInfo.offset)
                            decBuf.limit(decInfo.offset + decInfo.size)
                            decBuf.get(pcm)
                            var offset = 0
                            while (offset < pcm.size) {
                                val encInIdx = encoder.dequeueInputBuffer(10_000L)
                                if (encInIdx >= 0) {
                                    val encInBuf = encoder.getInputBuffer(encInIdx)!!
                                    val chunk = minOf(encInBuf.remaining(), pcm.size - offset)
                                    encInBuf.clear()
                                    encInBuf.put(pcm, offset, chunk)
                                    val pts = decInfo.presentationTimeUs.coerceAtLeast(0L)
                                    encoder.queueInputBuffer(encInIdx, 0, chunk, pts, 0)
                                    offset += chunk
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(decIdx, false)
                        if (isEos) {
                            decoderDone = true
                            val encInIdx = encoder.dequeueInputBuffer(10_000L)
                            if (encInIdx >= 0) {
                                encoder.queueInputBuffer(encInIdx, 0, 0, decInfo.presentationTimeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            }
                        }
                    }
                }

                val encIdx = encoder.dequeueOutputBuffer(encInfo, 5_000L)
                if (encIdx >= 0) {
                    val outBuf = encoder.getOutputBuffer(encIdx)
                    val isCodecConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    val isEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    if (!isCodecConfig && encInfo.size > 0 && outBuf != null) {
                        if (encInfo.presentationTimeUs > lastEncPts && encInfo.presentationTimeUs <= maxVideoUs) {
                            lastEncPts = encInfo.presentationTimeUs
                            outBuf.position(encInfo.offset)
                            outBuf.limit(encInfo.offset + encInfo.size)
                            muxer.writeSampleData(outTrack, outBuf, encInfo)
                        }
                    }
                    encoder.releaseOutputBuffer(encIdx, false)
                    if (isEos) encoderDone = true
                }
            }
        } finally {
            runCatching { decoder.stop() }
            runCatching { decoder.release() }
            runCatching { encoder.stop() }
            runCatching { encoder.release() }
        }
    }

    private fun findTrack(extractor: MediaExtractor, prefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith(prefix)) return i
        }
        return -1
    }

    private fun exportToMovies(context: Context, tmpFile: File, fileName: String): Pair<String, String?> {
        val resolver = context.contentResolver
        val publicMovies = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "DeepshAIStudio")
        val expectedPath = File(publicMovies, fileName).absolutePath
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/DeepshAIStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            val wrote = runCatching {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(tmpFile).use { input -> input.copyTo(out, 64 * 1024) }
                } ?: error("openOutputStream null")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                }
                true
            }.getOrDefault(false)
            if (wrote) return expectedPath to uri.toString()
            runCatching { resolver.delete(uri, null, null) }
        }
        val fallbackDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "DeepshAIStudio")
        fallbackDir.mkdirs()
        val dest = File(fallbackDir, fileName)
        tmpFile.copyTo(dest, overwrite = true)
        return dest.absolutePath to null
    }
}

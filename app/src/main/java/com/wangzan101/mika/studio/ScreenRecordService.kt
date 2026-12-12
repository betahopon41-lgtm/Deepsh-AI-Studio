package com.wangzan101.mika.studio

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import com.wangzan101.mika.R
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Foreground MediaProjection screen recorder writing H.264 1080p MP4 clips into Movies/DeepshAIStudio. */
class ScreenRecordService : Service() {
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var recorder: MediaRecorder? = null
    private var pendingUri: Uri? = null
    private var pendingPfd: ParcelFileDescriptor? = null
    private var outputFilePath: String = ""
    private var stopped = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            Handler(Looper.getMainLooper()).post { finishAndStop() }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> finishAndStop()
            ACTION_START -> startFromIntent(intent)
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseAll(finalizeMediaStore = true)
        super.onDestroy()
    }

    private fun startFromIntent(intent: Intent) {
        if (recorder != null) return
        ensureNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        val includeAudio = intent.getBooleanExtra(EXTRA_INCLUDE_AUDIO, false)

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            ScreenRecordBus.onFailed("Missing MediaProjection grant")
            stopSelf()
            return
        }

        runCatching {
            val mgr = getSystemService(MediaProjectionManager::class.java)
                ?: error("MediaProjectionManager unavailable")
            val projection = mgr.getMediaProjection(resultCode, resultData)
                ?: error("Failed to obtain MediaProjection session")
            mediaProjection = projection
            projection.registerCallback(projectionCallback, Handler(Looper.getMainLooper()))

            val (width, height, densityDpi) = resolveVideoGeometry()
            val canRecordAudio = includeAudio && ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED

            prepareOutputTarget()

            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(this)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            recorder = mr
            if (canRecordAudio) mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            if (canRecordAudio) {
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                mr.setAudioEncodingBitRate(128_000)
                mr.setAudioSamplingRate(44_100)
            }
            mr.setVideoEncodingBitRate(8_000_000)
            mr.setVideoFrameRate(30)
            mr.setVideoSize(width, height)
            val fd = pendingPfd?.fileDescriptor
            if (fd != null) {
                mr.setOutputFile(fd)
            } else {
                mr.setOutputFile(outputFilePath)
            }
            mr.prepare()
            virtualDisplay = projection.createVirtualDisplay(
                "DeepshScreenRecord",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                mr.surface,
                null,
                null,
            )
            mr.start()
            stopped = false
            ScreenRecordBus.onStarted(outputFilePath)
        }.onFailure { err ->
            releaseAll(finalizeMediaStore = false)
            ScreenRecordBus.onFailed(err.message ?: "Failed to start screen recording")
            stopSelf()
        }
    }

    private fun resolveVideoGeometry(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val rawW: Int
        val rawH: Int
        val dpi: Int
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            rawW = bounds.width().coerceAtLeast(360)
            rawH = bounds.height().coerceAtLeast(360)
            dpi = resources.configuration.densityDpi.coerceAtLeast(160)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(metrics)
            rawW = metrics.widthPixels.coerceAtLeast(360)
            rawH = metrics.heightPixels.coerceAtLeast(360)
            dpi = metrics.densityDpi.coerceAtLeast(160)
        }
        val maxShortEdge = 1080
        val shortEdge = minOf(rawW, rawH)
        val scale = if (shortEdge > maxShortEdge) maxShortEdge.toDouble() / shortEdge else 1.0
        val w = ((rawW * scale).toInt() and 1.inv()).coerceAtLeast(360)
        val h = ((rawH * scale).toInt() and 1.inv()).coerceAtLeast(360)
        return Triple(w, h, dpi)
    }

    private fun prepareOutputTarget() {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "deepsh_rec_$stamp.mp4"
        val publicMovies = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "DeepshAIStudio",
        )
        val expectedPath = File(publicMovies, fileName).absolutePath
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/DeepshAIStudio")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        if (uri != null) {
            val pfd = contentResolver.openFileDescriptor(uri, "rw")
            if (pfd != null) {
                pendingUri = uri
                pendingPfd = pfd
                outputFilePath = expectedPath
                return
            }
            contentResolver.delete(uri, null, null)
        }
        val fallbackDir = File(getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: filesDir, "DeepshAIStudio")
        fallbackDir.mkdirs()
        outputFilePath = File(fallbackDir, fileName).absolutePath
    }

    private fun finishAndStop() {
        if (stopped) {
            stopSelf()
            return
        }
        stopped = true
        val saved = releaseAll(finalizeMediaStore = true)
        ScreenRecordBus.onStopped(saved)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun releaseAll(finalizeMediaStore: Boolean): String? {
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null

        val mr = recorder
        recorder = null
        var recordedOk = false
        if (mr != null) {
            runCatching {
                mr.stop()
                recordedOk = true
            }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }

        runCatching { pendingPfd?.close() }
        pendingPfd = null

        val proj = mediaProjection
        mediaProjection = null
        if (proj != null) {
            runCatching { proj.unregisterCallback(projectionCallback) }
            runCatching { proj.stop() }
        }

        val uri = pendingUri
        pendingUri = null
        if (uri != null) {
            if (finalizeMediaStore && recordedOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cv = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                runCatching { contentResolver.update(uri, cv, null, null) }
            } else if (!finalizeMediaStore || !recordedOk) {
                runCatching { contentResolver.delete(uri, null, null) }
            }
        }
        return if (recordedOk && outputFilePath.isNotBlank()) outputFilePath else null
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID,
            "Screen Recording",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Active 1080p MP4 screen capture"
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val stopPending = PendingIntent.getService(
            this,
            101,
            stopIntent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Deepsh AI Studio")
            .setContentText("Recording 1080p screen MP4...")
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(null, "Stop", stopPending).build(),
            )
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "deepsh_screen_record"
        private const val NOTIFICATION_ID = 9402
        const val ACTION_START = "com.deepsh.aistudio.screenrecord.START"
        const val ACTION_STOP = "com.deepsh.aistudio.screenrecord.STOP"
        private const val EXTRA_RESULT_CODE = "result_code"
        private const val EXTRA_RESULT_DATA = "result_data"
        private const val EXTRA_INCLUDE_AUDIO = "include_audio"

        fun startIntent(context: Context, resultCode: Int, data: Intent, includeAudio: Boolean): Intent =
            Intent(context, ScreenRecordService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_INCLUDE_AUDIO, includeAudio)
            }

        fun stopIntent(context: Context): Intent =
            Intent(context, ScreenRecordService::class.java).apply {
                action = ACTION_STOP
            }
    }
}

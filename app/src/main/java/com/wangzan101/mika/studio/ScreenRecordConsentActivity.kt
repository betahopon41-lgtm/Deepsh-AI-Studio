package com.wangzan101.mika.studio

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/** Translucent trampoline activity that prompts the OS MediaProjection consent dialog and starts recording. */
class ScreenRecordConsentActivity : ComponentActivity() {
    private var includeAudio: Boolean = false

    private val captureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ContextCompat.startForegroundService(
                this,
                ScreenRecordService.startIntent(this, result.resultCode, data, includeAudio),
            )
        } else {
            ScreenRecordBus.onFailed("Screen capture permission was declined or cancelled by user")
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setBackgroundDrawableResource(android.R.color.transparent)
        includeAudio = intent.getBooleanExtra(EXTRA_INCLUDE_AUDIO, false)
        val mgr = getSystemService(MediaProjectionManager::class.java)
        if (mgr == null) {
            ScreenRecordBus.onFailed("MediaProjection service unavailable on this device")
            finish()
            return
        }
        captureLauncher.launch(mgr.createScreenCaptureIntent())
    }

    companion object {
        private const val EXTRA_INCLUDE_AUDIO = "include_audio"

        fun intent(context: Context, includeAudio: Boolean): Intent =
            Intent(context, ScreenRecordConsentActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_INCLUDE_AUDIO, includeAudio)
            }
    }
}

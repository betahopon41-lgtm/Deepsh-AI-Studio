package com.wangzan101.mika.studio

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference

/** Shared state and coordination bridge between AI tools, UI, consent dialog, and recorder service. */
object ScreenRecordBus {
    sealed interface Status {
        data object Idle : Status
        data class Recording(val startedAtMs: Long, val outputPath: String) : Status
        data class Failed(val message: String) : Status
    }

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _lastSavedPath = MutableStateFlow<String?>(null)
    val lastSavedPath: StateFlow<String?> = _lastSavedPath.asStateFlow()

    private val pendingStart = AtomicReference<CompletableDeferred<Result<String>>?>(null)
    private val pendingStop = AtomicReference<CompletableDeferred<Result<String>>?>(null)

    fun isRecording(): Boolean = _status.value is Status.Recording

    fun launchConsentUi(context: Context, includeAudio: Boolean = false) {
        if (isRecording()) return
        val intent = ScreenRecordConsentActivity.intent(context, includeAudio)
        context.startActivity(intent)
    }

    suspend fun requestStartAndWait(context: Context, includeAudio: Boolean = false, timeoutMs: Long = 25_000L): Result<String> {
        val current = _status.value
        if (current is Status.Recording) return Result.success(current.outputPath)
        val deferred = CompletableDeferred<Result<String>>()
        pendingStart.getAndSet(deferred)?.complete(Result.failure(IllegalStateException("Superseded by newer start request")))
        launchConsentUi(context, includeAudio)
        val awaited = withTimeoutOrNull(timeoutMs) { deferred.await() }
        if (awaited == null) {
            pendingStart.compareAndSet(deferred, null)
            return Result.failure(IllegalStateException("Timed out waiting for screen capture permission dialog"))
        }
        return awaited
    }

    suspend fun requestStopAndWait(context: Context, timeoutMs: Long = 10_000L): Result<String> {
        val current = _status.value
        if (current !is Status.Recording) {
            val last = _lastSavedPath.value
            return if (last != null) Result.success(last)
            else Result.failure(IllegalStateException("Screen recording is not currently active"))
        }
        val deferred = CompletableDeferred<Result<String>>()
        pendingStop.getAndSet(deferred)?.complete(Result.failure(IllegalStateException("Superseded by newer stop request")))
        context.startService(ScreenRecordService.stopIntent(context))
        val awaited = withTimeoutOrNull(timeoutMs) { deferred.await() }
        if (awaited == null) {
            pendingStop.compareAndSet(deferred, null)
            return Result.failure(IllegalStateException("Timed out finalizing recorded MP4"))
        }
        return awaited
    }

    internal fun onStarted(outputPath: String) {
        _status.value = Status.Recording(System.currentTimeMillis(), outputPath)
        pendingStart.getAndSet(null)?.complete(Result.success(outputPath))
    }

    internal fun onStopped(savedPath: String?) {
        _status.value = Status.Idle
        if (!savedPath.isNullOrBlank()) {
            _lastSavedPath.value = savedPath
            pendingStop.getAndSet(null)?.complete(Result.success(savedPath))
        } else {
            pendingStop.getAndSet(null)?.complete(Result.failure(IllegalStateException("Recording stopped without output file")))
        }
    }

    internal fun onFailed(message: String) {
        _status.value = Status.Failed(message)
        val err = Result.failure<String>(IllegalStateException(message))
        pendingStart.getAndSet(null)?.complete(err)
        pendingStop.getAndSet(null)?.complete(err)
    }

    internal fun triggerStopBroadcast(context: Context) {
        context.startService(Intent(context, ScreenRecordService::class.java).apply {
            action = ScreenRecordService.ACTION_STOP
        })
    }
}

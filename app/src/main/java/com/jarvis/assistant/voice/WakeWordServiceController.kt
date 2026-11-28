package com.jarvis.assistant.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.jarvis.assistant.data.notifications.NotificationHelper
import com.jarvis.assistant.domain.model.ErrorCenter
import com.jarvis.assistant.domain.model.JarvisSystemError
import com.jarvis.assistant.domain.model.WakeWordEngineMode
import com.jarvis.assistant.domain.model.WakeWordRuntimeSnapshot
import com.jarvis.assistant.domain.model.WakeWordServiceState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Pluggable offline DSP hotword contract (e.g., future Porcupine .ppn or Vosk local keyword engine).
 * Intentionally separated from WakeWordForegroundService so no native proprietary binary is mocked.
 */
interface OfflineWakeWordEngine {
    val isModelBundled: Boolean
    fun startHotwordSlot(wakePhrase: String): Result<Unit>
    fun stopHotwordSlot()
}

class UnbundledOfflineWakeWordEngine : OfflineWakeWordEngine {
    override val isModelBundled: Boolean = false

    override fun startHotwordSlot(wakePhrase: String): Result<Unit> = Result.failure(
        IllegalStateException("Dedicated offline DSP hotword model binary (.ppn / Vosk) is not bundled in this APK.")
    )

    override fun stopHotwordSlot() = Unit
}

data class WakeWordCommandEvent(
    val fullTranscript: String,
    val commandRemainder: String,
    val detectedAtMillis: Long = System.currentTimeMillis()
)

class WakeWordServiceController(
    private val context: Context,
    private val errorCenter: ErrorCenter,
    val offlineEngine: OfflineWakeWordEngine = UnbundledOfflineWakeWordEngine()
) {
    private val _runtimeSnapshot = MutableStateFlow(
        WakeWordRuntimeSnapshot(offlineBinaryAvailable = offlineEngine.isModelBundled)
    )
    val runtimeSnapshot: StateFlow<WakeWordRuntimeSnapshot> = _runtimeSnapshot.asStateFlow()

    private val _wakeEvents = MutableSharedFlow<WakeWordCommandEvent>(extraBufferCapacity = 8)
    val wakeEvents: SharedFlow<WakeWordCommandEvent> = _wakeEvents.asSharedFlow()

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun startForegroundWakeService(
        wakePhrase: String,
        languageTag: String,
        engineMode: WakeWordEngineMode = WakeWordEngineMode.FOREGROUND_SPEECH_SERVICE
    ): Result<Unit> {
        if (engineMode == WakeWordEngineMode.OFFLINE_HOTWORD_SLOT_NOT_BUNDLED && !offlineEngine.isModelBundled) {
            val msg = "Offline hotword model binary is not bundled. Using Foreground Speech Listener or grant offline asset."
            updateState(
                serviceState = WakeWordServiceState.ERROR,
                engineMode = engineMode,
                wakePhrase = wakePhrase,
                languageTag = languageTag,
                error = msg
            )
            errorCenter.report(
                JarvisSystemError.WakeWordServiceFailure(
                    userMessage = msg,
                    recoveryAction = "Switch Wake Word Engine to Foreground Speech Listener."
                )
            )
            return Result.failure(IllegalStateException(msg))
        }

        if (!hasRecordAudioPermission()) {
            val msg = "Microphone permission (RECORD_AUDIO) is required to start the Wake Word Foreground Service."
            updateState(
                serviceState = WakeWordServiceState.ERROR,
                wakePhrase = wakePhrase,
                languageTag = languageTag,
                error = msg
            )
            errorCenter.report(
                JarvisSystemError.PermissionMissing(
                    userMessage = msg,
                    recoveryAction = "Grant Microphone permission in Permissions Manager or Voice Assistant."
                )
            )
            return Result.failure(SecurityException(msg))
        }

        return runCatching {
            updateState(
                serviceState = WakeWordServiceState.STARTING,
                engineMode = engineMode,
                wakePhrase = wakePhrase,
                languageTag = languageTag,
                error = null
            )
            val intent = Intent(context, WakeWordForegroundService::class.java).apply {
                action = WakeWordForegroundService.ACTION_START
                putExtra(WakeWordForegroundService.EXTRA_WAKE_PHRASE, wakePhrase)
                putExtra(WakeWordForegroundService.EXTRA_LANGUAGE_TAG, languageTag)
            }
            ContextCompat.startForegroundService(context, intent)
        }.onFailure { err ->
            val msg = err.message ?: "Android denied starting foreground microphone service."
            updateState(serviceState = WakeWordServiceState.ERROR, error = msg)
            errorCenter.report(
                JarvisSystemError.WakeWordServiceFailure(
                    userMessage = msg,
                    recoveryAction = "Open JARVIS in foreground and tap Start Wake Service.",
                    technicalCause = err::class.java.simpleName
                )
            )
        }
    }

    fun pauseForegroundWakeService() {
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = NotificationHelper.ACTION_SERVICE_PAUSE
        }
        runCatching { context.startService(intent) }
        updateState(serviceState = WakeWordServiceState.PAUSED)
    }

    fun resumeForegroundWakeService() {
        if (!hasRecordAudioPermission()) {
            updateState(
                serviceState = WakeWordServiceState.ERROR,
                error = "Microphone permission is missing."
            )
            return
        }
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = NotificationHelper.ACTION_SERVICE_RESUME
        }
        runCatching { context.startService(intent) }
        updateState(serviceState = WakeWordServiceState.LISTENING, error = null)
    }

    fun stopForegroundWakeService() {
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = NotificationHelper.ACTION_SERVICE_STOP
        }
        runCatching { context.stopService(Intent(context, WakeWordForegroundService::class.java)) }
        runCatching { context.startService(intent) }
        updateState(serviceState = WakeWordServiceState.STOPPED, error = null)
    }

    internal fun updateState(
        serviceState: WakeWordServiceState? = null,
        engineMode: WakeWordEngineMode? = null,
        wakePhrase: String? = null,
        languageTag: String? = null,
        transcript: String? = null,
        error: String? = null
    ) {
        _runtimeSnapshot.update { current ->
            current.copy(
                serviceState = serviceState ?: current.serviceState,
                engineMode = engineMode ?: current.engineMode,
                wakePhrase = wakePhrase ?: current.wakePhrase,
                activeLanguageTag = languageTag ?: current.activeLanguageTag,
                lastHeardTranscript = transcript ?: current.lastHeardTranscript,
                lastError = error
            )
        }
    }

    internal fun emitWakeDetected(fullTranscript: String, remainder: String) {
        val now = System.currentTimeMillis()
        _runtimeSnapshot.update {
            it.copy(
                lastHeardTranscript = fullTranscript,
                lastWakeDetectedAt = now,
                lastError = null
            )
        }
        _wakeEvents.tryEmit(WakeWordCommandEvent(fullTranscript, remainder, now))
    }
}

package com.jarvis.assistant.voice

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.jarvis.assistant.JarvisApplication
import com.jarvis.assistant.data.notifications.NotificationHelper
import com.jarvis.assistant.domain.model.JarvisSystemError
import com.jarvis.assistant.domain.model.WakeWordServiceState
import java.util.Locale

class WakeWordForegroundService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var wakePhrase: String = "Hey JARVIS"
    private var languageTag: String = "en-US"
    private var isPaused: Boolean = false
    private var isRunning: Boolean = false
    private var consecutiveErrors: Int = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = applicationContext as? JarvisApplication
        val notificationHelper = app?.container?.notificationHelper ?: NotificationHelper(this)
        val controller = app?.container?.wakeWordServiceController

        when (intent?.action) {
            NotificationHelper.ACTION_SERVICE_STOP -> {
                stopListeningLoop()
                controller?.updateState(serviceState = WakeWordServiceState.STOPPED, error = null)
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            NotificationHelper.ACTION_SERVICE_PAUSE -> {
                isPaused = true
                stopListeningLoop()
                controller?.updateState(serviceState = WakeWordServiceState.PAUSED, error = null)
                startAsMicForeground(
                    notificationHelper,
                    "Wake listener paused (microphone closed)"
                )
                return START_STICKY
            }
            NotificationHelper.ACTION_SERVICE_RESUME -> {
                isPaused = false
                consecutiveErrors = 0
                startAsMicForeground(
                    notificationHelper,
                    "Listening for \"$wakePhrase\" ($languageTag)"
                )
                scheduleNextCycle(250L)
                return START_STICKY
            }
            else -> {
                wakePhrase = intent?.getStringExtra(EXTRA_WAKE_PHRASE)?.takeIf { it.isNotBlank() } ?: wakePhrase
                languageTag = intent?.getStringExtra(EXTRA_LANGUAGE_TAG)?.takeIf { it.isNotBlank() } ?: languageTag
                isPaused = false
                isRunning = true
                consecutiveErrors = 0

                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    val msg = "RECORD_AUDIO permission missing; Wake Word Service stopped."
                    controller?.updateState(serviceState = WakeWordServiceState.ERROR, error = msg)
                    app?.container?.errorCenter?.report(
                        JarvisSystemError.PermissionMissing(
                            userMessage = msg,
                            recoveryAction = "Grant microphone permission and restart the service."
                        )
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                startAsMicForeground(
                    notificationHelper,
                    "Listening for \"$wakePhrase\" ($languageTag)"
                )
                controller?.updateState(
                    serviceState = WakeWordServiceState.LISTENING,
                    wakePhrase = wakePhrase,
                    languageTag = languageTag,
                    error = null
                )
                scheduleNextCycle(200L)
                return START_STICKY
            }
        }
    }

    private fun startAsMicForeground(notificationHelper: NotificationHelper, detail: String) {
        val notification = notificationHelper.buildWakeWordForegroundNotification(
            wakePhrase = wakePhrase,
            isPaused = isPaused,
            statusDetail = detail
        )
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            NotificationHelper.WAKE_FOREGROUND_NOTIFICATION_ID,
            notification,
            serviceType
        )
    }

    private fun scheduleNextCycle(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        if (!isRunning || isPaused) return
        mainHandler.postDelayed({ startRecognitionCycle() }, delayMs)
    }

    private fun startRecognitionCycle() {
        val app = applicationContext as? JarvisApplication
        val controller = app?.container?.wakeWordServiceController
        if (!isRunning || isPaused) return

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            val msg = "System SpeechRecognizer unavailable on this device."
            controller?.updateState(serviceState = WakeWordServiceState.ERROR, error = msg)
            app?.container?.errorCenter?.report(
                JarvisSystemError.WakeWordServiceFailure(
                    userMessage = msg,
                    recoveryAction = "Install/enable Google Speech Services."
                )
            )
            return
        }

        destroyRecognizer()
        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(this)
        } catch (e: Exception) {
            controller?.updateState(
                serviceState = WakeWordServiceState.ERROR,
                error = e.message ?: "Failed to create SpeechRecognizer."
            )
            return
        }
        speechRecognizer = recognizer
        controller?.updateState(serviceState = WakeWordServiceState.LISTENING, error = null)

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onResults(results: Bundle?) {
                consecutiveErrors = 0
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (text.isNotEmpty()) {
                    handleTranscript(text)
                }
                scheduleNextCycle(450L)
            }

            override fun onError(error: Int) {
                consecutiveErrors++
                val backoffMs = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        consecutiveErrors = 0
                        400L
                    }
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_AUDIO -> (1200L * consecutiveErrors.coerceAtMost(4))
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        controller?.updateState(
                            serviceState = WakeWordServiceState.ERROR,
                            error = "Microphone permission revoked."
                        )
                        stopSelf()
                        return
                    }
                    else -> (1500L * consecutiveErrors.coerceAtMost(5))
                }
                scheduleNextCycle(backoffMs)
            }
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { recognizer.startListening(intent) }
    }

    private fun handleTranscript(transcript: String) {
        val app = applicationContext as? JarvisApplication ?: return
        val controller = app.container.wakeWordServiceController
        val cleanWake = wakePhrase.trim().lowercase(Locale.ROOT)
        val lower = transcript.lowercase(Locale.ROOT)
        if (cleanWake.isNotEmpty() && lower.contains(cleanWake)) {
            val idx = lower.indexOf(cleanWake)
            val remainder = transcript.substring((idx + cleanWake.length).coerceAtMost(transcript.length))
                .trimStart(',', ' ', ':', '-')
            controller.emitWakeDetected(transcript, remainder)
            val launchIntent = Intent(this, Class.forName("com.jarvis.assistant.MainActivity")).apply {
                action = NotificationHelper.ACTION_OPEN_VOICE_COMMAND
                putExtra(NotificationHelper.EXTRA_WAKE_TRANSCRIPT, remainder.ifBlank { transcript })
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            runCatching { startActivity(launchIntent) }
        } else {
            controller.updateState(transcript = transcript)
        }
    }

    private fun stopListeningLoop() {
        mainHandler.removeCallbacksAndMessages(null)
        destroyRecognizer()
    }

    private fun destroyRecognizer() {
        runCatching {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
    }

    override fun onDestroy() {
        isRunning = false
        stopListeningLoop()
        val app = applicationContext as? JarvisApplication
        app?.container?.wakeWordServiceController?.updateState(serviceState = WakeWordServiceState.STOPPED)
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.jarvis.assistant.action.WAKE_START"
        const val EXTRA_WAKE_PHRASE = "extra_wake_phrase"
        const val EXTRA_LANGUAGE_TAG = "extra_language_tag"
    }
}

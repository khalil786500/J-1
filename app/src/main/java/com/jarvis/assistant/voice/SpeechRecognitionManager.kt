package com.jarvis.assistant.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.jarvis.assistant.domain.capability.VoiceInputProvider
import com.jarvis.assistant.domain.model.SpeechRecognitionEvent
import com.jarvis.assistant.domain.model.SpeechRecognitionProviderOption
import com.jarvis.assistant.domain.model.VoiceError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface SpeechRecognizerGateway : VoiceInputProvider {
    val events: SharedFlow<SpeechRecognitionEvent>
    val isListening: StateFlow<Boolean>
    val rmsLevel: StateFlow<Float>
    val activeProviderDescription: StateFlow<String>

    suspend fun startListening(
        languageTag: String,
        partialResults: Boolean,
        timeoutSeconds: Int,
        providerOption: SpeechRecognitionProviderOption
    )

    suspend fun cancelListening()
    fun release()
}

class SpeechRecognitionManager(
    private val context: Context,
    private val permissionManager: VoicePermissionManager
) : SpeechRecognizerGateway {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _events = MutableSharedFlow<SpeechRecognitionEvent>(extraBufferCapacity = 32)
    override val events: SharedFlow<SpeechRecognitionEvent> = _events.asSharedFlow()

    private val _isListening = MutableStateFlow(false)
    override val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    override val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _activeProviderDescription = MutableStateFlow("System Speech Recognition")
    override val activeProviderDescription: StateFlow<String> = _activeProviderDescription.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var timeoutJob: Job? = null
    private var sessionActive = false

    override fun observeTranscripts(): Flow<String> =
        events.filterIsInstance<SpeechRecognitionEvent.FinalResult>().map { it.text }

    override suspend fun startListening() {
        startListening(
            languageTag = "en-US",
            partialResults = true,
            timeoutSeconds = 10,
            providerOption = SpeechRecognitionProviderOption.SYSTEM_DEFAULT
        )
    }

    override suspend fun startListening(
        languageTag: String,
        partialResults: Boolean,
        timeoutSeconds: Int,
        providerOption: SpeechRecognitionProviderOption
    ) = withContext(Dispatchers.Main.immediate) {
        if (!permissionManager.hasRecordAudioPermission()) {
            _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.PermissionDenied))
            return@withContext
        }
        if (!permissionManager.hasMicrophoneHardware()) {
            _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.MicUnavailable))
            return@withContext
        }

        val useOnDevice = providerOption == SpeechRecognitionProviderOption.ON_DEVICE_PREFERRED &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            permissionManager.isOnDeviceRecognitionAvailable()

        if (!useOnDevice && !permissionManager.isSpeechRecognitionAvailable()) {
            _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.RecognitionUnavailable))
            return@withContext
        }

        destroyRecognizerInternal()

        val recognizer = try {
            if (useOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                _activeProviderDescription.value = "On-Device Speech Recognizer"
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                _activeProviderDescription.value = "Android System Speech Service"
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (_: Exception) {
            _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.RecognitionUnavailable))
            return@withContext
        }

        speechRecognizer = recognizer
        sessionActive = true
        _isListening.value = true
        _rmsLevel.value = 0.08f

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _events.tryEmit(SpeechRecognitionEvent.Ready)
            }

            override fun onBeginningOfSpeech() {
                _events.tryEmit(SpeechRecognitionEvent.BeginningOfSpeech)
            }

            override fun onRmsChanged(rmsdB: Float) {
                // SpeechRecognizer RMS typically spans roughly -2 dB to 10 dB
                val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.05f, 1f)
                _rmsLevel.value = normalized
                _events.tryEmit(SpeechRecognitionEvent.RmsChanged(normalized))
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _isListening.value = false
                _rmsLevel.value = 0f
                _events.tryEmit(SpeechRecognitionEvent.Ended)
            }

            override fun onError(error: Int) {
                if (!sessionActive) return
                sessionActive = false
                timeoutJob?.cancel()
                _isListening.value = false
                _rmsLevel.value = 0f
                destroyRecognizerInternal()
                _events.tryEmit(SpeechRecognitionEvent.Error(mapRecognitionError(error, languageTag)))
            }

            override fun onResults(results: Bundle?) {
                if (!sessionActive) return
                sessionActive = false
                timeoutJob?.cancel()
                _isListening.value = false
                _rmsLevel.value = 0f

                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val best = matches?.firstOrNull()?.trim().orEmpty()
                destroyRecognizerInternal()

                if (best.isEmpty()) {
                    _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.NoSpeechDetected))
                } else {
                    _events.tryEmit(SpeechRecognitionEvent.FinalResult(best))
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!sessionActive) return
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _events.tryEmit(SpeechRecognitionEvent.PartialResult(partial))
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partialResults)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            val silenceMs = (timeoutSeconds.coerceIn(3, 30) * 1000L).coerceAtMost(15_000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs / 2)
        }

        startTimeoutWatchdog(timeoutSeconds)

        try {
            recognizer.startListening(intent)
        } catch (_: SecurityException) {
            sessionActive = false
            timeoutJob?.cancel()
            _isListening.value = false
            _rmsLevel.value = 0f
            destroyRecognizerInternal()
            _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.PermissionDenied))
        } catch (_: Exception) {
            sessionActive = false
            timeoutJob?.cancel()
            _isListening.value = false
            _rmsLevel.value = 0f
            destroyRecognizerInternal()
            _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.RecognitionUnavailable))
        }
    }

    override suspend fun stopListening() {
        withContext(Dispatchers.Main.immediate) {
            if (!sessionActive) return@withContext
            _isListening.value = false
            _rmsLevel.value = 0f
            runCatching { speechRecognizer?.stopListening() }
        }
    }

    override suspend fun cancelListening() {
        withContext(Dispatchers.Main.immediate) {
            sessionActive = false
            timeoutJob?.cancel()
            _isListening.value = false
            _rmsLevel.value = 0f
            runCatching { speechRecognizer?.cancel() }
            destroyRecognizerInternal()
        }
    }

    override fun release() {
        scope.launch {
            cancelListening()
        }
    }

    private fun startTimeoutWatchdog(timeoutSeconds: Int) {
        timeoutJob?.cancel()
        timeoutJob = scope.launch {
            delay((timeoutSeconds.coerceIn(3, 30) + 5) * 1000L)
            if (sessionActive) {
                sessionActive = false
                _isListening.value = false
                _rmsLevel.value = 0f
                runCatching { speechRecognizer?.cancel() }
                destroyRecognizerInternal()
                _events.tryEmit(SpeechRecognitionEvent.Error(VoiceError.RecognitionTimeout))
            }
        }
    }

    private fun destroyRecognizerInternal() {
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun mapRecognitionError(errorCode: Int, languageTag: String): VoiceError = when (errorCode) {
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceError.PermissionDenied
        SpeechRecognizer.ERROR_AUDIO -> VoiceError.MicUnavailable
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> VoiceError.NetworkUnavailable
        SpeechRecognizer.ERROR_NO_MATCH -> VoiceError.NoSpeechDetected
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> VoiceError.RecognitionTimeout
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceError.MicUnavailable
        12, // SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED (API 31+)
        13  // SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE (API 31+)
        -> VoiceError.UnsupportedRecognitionLanguage(languageTag)
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_CLIENT -> VoiceError.RecognitionUnavailable
        else -> VoiceError.NoSpeechDetected
    }
}

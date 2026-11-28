package com.jarvis.assistant.voice

import com.jarvis.assistant.domain.capability.WakeWordEngine
import com.jarvis.assistant.domain.model.AiLanguagePreference
import com.jarvis.assistant.domain.model.AppLanguage
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.SpeechRecognitionProviderOption
import com.jarvis.assistant.domain.model.VoiceInteractionMode
import com.jarvis.assistant.domain.model.WakeWordStatus
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class VoiceSettingsRepository(
    private val preferencesRepository: UserPreferencesRepository
) {
    val preferences: Flow<JarvisPreferences> = preferencesRepository.preferences

    suspend fun getCurrent(): JarvisPreferences = preferencesRepository.getCurrentPreferences()

    suspend fun updateVoicePreferences(transform: (JarvisPreferences) -> JarvisPreferences) {
        preferencesRepository.update(transform)
    }

    suspend fun setVoiceAssistantEnabled(enabled: Boolean) = updateVoicePreferences {
        it.copy(voiceAssistantEnabled = enabled)
    }

    suspend fun setVoiceMode(mode: VoiceInteractionMode) = updateVoicePreferences {
        it.copy(
            defaultVoiceMode = mode,
            pushToTalkMode = mode == VoiceInteractionMode.PUSH_TO_TALK
        )
    }

    suspend fun setSpeechRecognitionLanguage(languageTag: String) = updateVoicePreferences {
        it.copy(speechRecognitionLanguage = languageTag)
    }

    suspend fun setSpeechProvider(provider: SpeechRecognitionProviderOption) = updateVoicePreferences {
        it.copy(speechRecognitionProvider = provider)
    }

    suspend fun setAutoSpeak(enabled: Boolean) = updateVoicePreferences {
        it.copy(autoSpeakResponses = enabled)
    }

    suspend fun setVoiceMuted(muted: Boolean) = updateVoicePreferences {
        it.copy(voiceMuted = muted)
    }
}

class GeminiVoiceRepository(
    private val chatRepository: ChatRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val preferencesRepository: UserPreferencesRepository
) {
    private val submissionMutex = Mutex()
    private val _isRequestInFlight = MutableStateFlow(false)
    val isRequestInFlight: StateFlow<Boolean> = _isRequestInFlight.asStateFlow()

    val messages: StateFlow<List<ChatMessage>> = chatRepository.messages
    val streamingPartialReply: StateFlow<String?> = chatRepository.streamingPartialReply
    val hasApiKey: Flow<Boolean> = apiKeyRepository.hasApiKey

    suspend fun initializeSession() = chatRepository.initializeSession()

    suspend fun submitSpokenPrompt(transcript: String): ChatResult? {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return null
        if (_isRequestInFlight.value) return null

        return submissionMutex.withLock {
            if (_isRequestInFlight.value) return@withLock null
            _isRequestInFlight.value = true
            try {
                chatRepository.sendMessage(trimmed)
            } finally {
                _isRequestInFlight.value = false
            }
        }
    }

    suspend fun retryLastPrompt(): ChatResult? {
        if (_isRequestInFlight.value) return null
        return submissionMutex.withLock {
            if (_isRequestInFlight.value) return@withLock null
            _isRequestInFlight.value = true
            try {
                chatRepository.retryLastMessage()
            } finally {
                _isRequestInFlight.value = false
            }
        }
    }

    suspend fun regenerateLastResponse(): ChatResult? {
        if (_isRequestInFlight.value) return null
        return submissionMutex.withLock {
            if (_isRequestInFlight.value) return@withLock null
            _isRequestInFlight.value = true
            try {
                chatRepository.regenerateLastResponse()
            } finally {
                _isRequestInFlight.value = false
            }
        }
    }

    fun stopGeneration() {
        chatRepository.stopActiveGeneration()
    }

    suspend fun createNewConversation() {
        chatRepository.createNewConversation()
    }

    suspend fun clearCurrentConversation() {
        chatRepository.clearCurrentConversation()
    }

    fun getLastAssistantMessage(): ChatMessage? =
        chatRepository.messages.value.lastOrNull { it.role == MessageRole.ASSISTANT }

    suspend fun resolveTtsLanguageTag(prefs: JarvisPreferences? = null): String {
        val effectivePrefs = prefs ?: preferencesRepository.getCurrentPreferences()
        return when (effectivePrefs.defaultAiLanguage) {
            AiLanguagePreference.ENGLISH -> "en-US"
            AiLanguagePreference.URDU -> "ur-PK"
            AiLanguagePreference.HINDI -> "hi-IN"
            AiLanguagePreference.ARABIC -> "ar-SA"
            AiLanguagePreference.REPLY_IN_USER_LANGUAGE,
            AiLanguagePreference.AUTO_DETECT -> effectivePrefs.speechRecognitionLanguage
            AiLanguagePreference.CUSTOM -> when (effectivePrefs.appLanguage) {
                AppLanguage.URDU -> "ur-PK"
                AppLanguage.HINDI -> "hi-IN"
                AppLanguage.ARABIC -> "ar-SA"
                AppLanguage.ENGLISH -> "en-US"
            }
        }
    }
}

class WakeWordManager(
    private val serviceController: WakeWordServiceController? = null
) : WakeWordEngine {
    private val _wakeWordDetected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    override val wakeWordDetected: Flow<Unit> = _wakeWordDetected.asSharedFlow()

    private val _status = MutableStateFlow(WakeWordStatus.DISABLED)
    val status: StateFlow<WakeWordStatus> = _status.asStateFlow()

    override suspend fun startDetection() {
        val controller = serviceController
        if (controller != null) {
            val snap = controller.runtimeSnapshot.value
            val started = controller.startForegroundWakeService(
                wakePhrase = snap.wakePhrase,
                languageTag = snap.activeLanguageTag
            )
            _status.value = if (started.isSuccess) {
                WakeWordStatus.FOREGROUND_SERVICE_LISTENING
            } else {
                WakeWordStatus.FOREGROUND_SERVICE_ERROR
            }
        } else {
            _status.value = WakeWordStatus.FOREGROUND_PHRASE_READY
        }
    }

    override suspend fun stopDetection() {
        serviceController?.stopForegroundWakeService()
        _status.value = WakeWordStatus.DISABLED
    }

    fun evaluateStatus(prefs: JarvisPreferences): WakeWordStatus {
        val serviceState = serviceController?.runtimeSnapshot?.value?.serviceState
        return when {
            !prefs.wakeWordEnabled -> WakeWordStatus.DISABLED
            serviceState == com.jarvis.assistant.domain.model.WakeWordServiceState.LISTENING ->
                WakeWordStatus.FOREGROUND_SERVICE_LISTENING
            serviceState == com.jarvis.assistant.domain.model.WakeWordServiceState.PAUSED ->
                WakeWordStatus.FOREGROUND_SERVICE_PAUSED
            serviceState == com.jarvis.assistant.domain.model.WakeWordServiceState.ERROR ->
                WakeWordStatus.FOREGROUND_SERVICE_ERROR
            prefs.backgroundListeningEnabled -> WakeWordStatus.FOREGROUND_SERVICE_STOPPED
            else -> WakeWordStatus.FOREGROUND_PHRASE_READY
        }
    }

    fun stripWakePhraseIfPresent(transcript: String, wakePhrase: String): Pair<Boolean, String> {
        val cleanWake = wakePhrase.trim().lowercase()
        val trimmed = transcript.trim()
        if (cleanWake.isEmpty()) return false to trimmed
        val lower = trimmed.lowercase()
        return if (lower.startsWith(cleanWake)) {
            _wakeWordDetected.tryEmit(Unit)
            val remainder = trimmed.substring(cleanWake.length).trimStart(',', ' ', ':', '-')
            true to remainder
        } else {
            false to trimmed
        }
    }
}

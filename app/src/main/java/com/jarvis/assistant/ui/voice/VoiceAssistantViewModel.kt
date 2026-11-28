package com.jarvis.assistant.ui.voice

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.TtsPlaybackState
import com.jarvis.assistant.domain.model.TtsVoiceOption
import com.jarvis.assistant.domain.model.VoiceError
import com.jarvis.assistant.domain.model.VoiceInteractionMode
import com.jarvis.assistant.domain.model.VoiceSessionState
import com.jarvis.assistant.domain.model.WakeWordStatus
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.voice.GeminiVoiceRepository
import com.jarvis.assistant.voice.VoiceCapabilityReport
import com.jarvis.assistant.voice.VoiceCommandAction
import com.jarvis.assistant.voice.VoicePermissionManager
import com.jarvis.assistant.voice.VoiceSessionManager
import com.jarvis.assistant.voice.VoiceSettingsRepository
import com.jarvis.assistant.voice.WakeWordManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class VoiceAssistantUiState(
    val sessionState: VoiceSessionState = VoiceSessionState.IDLE,
    val ttsPlaybackState: TtsPlaybackState = TtsPlaybackState.IDLE,
    val rmsLevel: Float = 0f,
    val partialTranscript: String = "",
    val editableTranscript: String = "",
    val isEditingTranscript: Boolean = false,
    val lastRecognizedTranscript: String = "",
    val lastSpokenResponse: String = "",
    val lastDetectedLanguageLabel: String = "",
    val streamingPartialReply: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val hasApiKey: Boolean = false,
    val activeError: VoiceError? = null,
    val pendingConfirmationPrompt: String? = null,
    val statusNotice: String? = null,
    val continuousLoopActive: Boolean = false,
    val preferences: JarvisPreferences = JarvisPreferences(),
    val availableVoices: List<TtsVoiceOption> = emptyList(),
    val recognitionProviderDescription: String = "System Speech Recognition",
    val audioStatusSummary: String = "Device Speaker & Microphone",
    val wakeWordStatus: WakeWordStatus = WakeWordStatus.DISABLED,
    val hasMicPermission: Boolean = false,
    val isSpeechAvailable: Boolean = true,
    val isOnDeviceSpeechAvailable: Boolean = false
)

class VoiceAssistantViewModel(
    private val voiceSessionManager: VoiceSessionManager,
    private val geminiVoiceRepository: GeminiVoiceRepository,
    private val voiceSettingsRepository: VoiceSettingsRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val wakeWordManager: WakeWordManager,
    private val permissionManager: VoicePermissionManager? = null
) : ViewModel() {

    private val capabilityRefreshTick = MutableStateFlow(0)

    val navigationCommands: SharedFlow<VoiceCommandAction> = voiceSessionManager.navigationCommands

    val uiState: StateFlow<VoiceAssistantUiState> = combine(
        voiceSessionManager.snapshot,
        voiceSessionManager.ttsPlaybackState,
        voiceSessionManager.rmsLevel,
        geminiVoiceRepository.messages,
        geminiVoiceRepository.streamingPartialReply,
        apiKeyRepository.hasApiKey,
        preferencesRepository.preferences,
        voiceSessionManager.availableVoices,
        voiceSessionManager.recognitionProviderDescription,
        voiceSessionManager.audioStatusSummary,
        capabilityRefreshTick
    ) { values ->
        val snap = values[0] as com.jarvis.assistant.voice.VoiceSessionSnapshot
        val ttsState = values[1] as TtsPlaybackState
        val rms = values[2] as Float
        @Suppress("UNCHECKED_CAST")
        val msgs = values[3] as List<ChatMessage>
        val streamPartial = values[4] as String?
        val hasKey = values[5] as Boolean
        val prefs = values[6] as JarvisPreferences
        @Suppress("UNCHECKED_CAST")
        val voices = values[7] as List<TtsVoiceOption>
        val providerDesc = values[8] as String
        val audioSummary = values[9] as String

        val report: VoiceCapabilityReport? = permissionManager?.getCapabilityReport()

        VoiceAssistantUiState(
            sessionState = snap.sessionState,
            ttsPlaybackState = ttsState,
            rmsLevel = rms,
            partialTranscript = snap.partialTranscript,
            editableTranscript = snap.editableTranscript,
            isEditingTranscript = snap.isEditingTranscript,
            lastRecognizedTranscript = snap.lastRecognizedTranscript,
            lastSpokenResponse = snap.lastSpokenResponse,
            lastDetectedLanguageLabel = snap.lastDetectedLanguageLabel,
            streamingPartialReply = streamPartial,
            messages = msgs,
            hasApiKey = hasKey,
            activeError = snap.activeError,
            pendingConfirmationPrompt = snap.pendingConfirmationPrompt,
            statusNotice = snap.statusNotice,
            continuousLoopActive = snap.continuousLoopActive,
            preferences = prefs,
            availableVoices = voices,
            recognitionProviderDescription = providerDesc,
            audioStatusSummary = audioSummary,
            wakeWordStatus = wakeWordManager.evaluateStatus(prefs),
            hasMicPermission = report?.hasRecordAudioPermission ?: true,
            isSpeechAvailable = report?.isSpeechRecognitionAvailable ?: true,
            isOnDeviceSpeechAvailable = report?.isOnDeviceRecognitionAvailable ?: false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = VoiceAssistantUiState()
    )

    fun refreshCapabilities() {
        capabilityRefreshTick.value++
        voiceSessionManager.refreshTtsVoices()
    }

    fun onForegroundChanged(foreground: Boolean) {
        voiceSessionManager.onForegroundChanged(foreground)
    }

    fun onMicButtonPressed() {
        voiceSessionManager.toggleListening()
    }

    fun startListening() {
        viewModelScope.launch {
            voiceSessionManager.startListening()
        }
    }

    fun stopListening() {
        voiceSessionManager.stopListening()
    }

    fun stopAll() {
        voiceSessionManager.stopAll()
    }

    fun interruptAndSpeak() {
        voiceSessionManager.interruptAndSpeak()
    }

    fun setResponseLength(length: ResponseLength) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(responseLength = length) }
        }
    }

    fun toggleMute() {
        voiceSessionManager.toggleMute()
    }

    fun toggleVoiceMode() {
        viewModelScope.launch {
            val current = voiceSettingsRepository.getCurrent()
            val next = if (current.defaultVoiceMode == VoiceInteractionMode.PUSH_TO_TALK) {
                VoiceInteractionMode.CONTINUOUS
            } else {
                VoiceInteractionMode.PUSH_TO_TALK
            }
            voiceSettingsRepository.setVoiceMode(next)
        }
    }

    fun setRecognitionLanguage(languageTag: String) {
        viewModelScope.launch {
            voiceSettingsRepository.setSpeechRecognitionLanguage(languageTag)
        }
    }

    fun toggleAutoSpeak() {
        viewModelScope.launch {
            val current = voiceSettingsRepository.getCurrent()
            voiceSettingsRepository.setAutoSpeak(!current.autoSpeakResponses)
        }
    }

    fun updateEditableTranscript(text: String) {
        voiceSessionManager.updateEditableTranscript(text)
    }

    fun startEditingTranscript() {
        voiceSessionManager.startEditingTranscript()
    }

    fun dismissTranscriptEditor() {
        voiceSessionManager.dismissTranscriptEditor()
    }

    fun submitEditedTranscript() {
        voiceSessionManager.submitEditedTranscript()
    }

    fun submitManualPrompt(text: String) {
        voiceSessionManager.sendPromptToGemini(text)
    }

    fun repeatLastAnswer() {
        voiceSessionManager.repeatLastAnswer()
    }

    fun speakMessage(text: String) {
        voiceSessionManager.speakMessage(text)
    }

    fun pauseSpeaking() {
        voiceSessionManager.pauseSpeaking()
    }

    fun resumeSpeaking() {
        voiceSessionManager.resumeSpeaking()
    }

    fun regenerateLastResponse() {
        voiceSessionManager.regenerateLastResponse()
    }

    fun retryLastPrompt() {
        voiceSessionManager.retryLastGeminiPrompt()
    }

    fun confirmPendingCommand() {
        voiceSessionManager.confirmPendingCommand()
    }

    fun cancelPendingCommand() {
        voiceSessionManager.cancelPendingCommand()
    }

    fun createNewConversation() {
        viewModelScope.launch {
            voiceSessionManager.stopAll()
            geminiVoiceRepository.createNewConversation()
        }
    }

    fun dismissError() {
        voiceSessionManager.dismissError()
    }

    fun consumeNotice() {
        voiceSessionManager.consumeNotice()
    }

    fun createAppSettingsIntent(): Intent? = permissionManager?.createAppSettingsIntent()

    fun createInstallTtsDataIntent(): Intent = voiceSessionManager.createInstallTtsDataIntent()

    class Factory(
        private val voiceSessionManager: VoiceSessionManager,
        private val geminiVoiceRepository: GeminiVoiceRepository,
        private val voiceSettingsRepository: VoiceSettingsRepository,
        private val apiKeyRepository: ApiKeyRepository,
        private val preferencesRepository: UserPreferencesRepository,
        private val wakeWordManager: WakeWordManager,
        private val permissionManager: VoicePermissionManager?
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return VoiceAssistantViewModel(
                voiceSessionManager = voiceSessionManager,
                geminiVoiceRepository = geminiVoiceRepository,
                voiceSettingsRepository = voiceSettingsRepository,
                apiKeyRepository = apiKeyRepository,
                preferencesRepository = preferencesRepository,
                wakeWordManager = wakeWordManager,
                permissionManager = permissionManager
            ) as T
        }
    }
}

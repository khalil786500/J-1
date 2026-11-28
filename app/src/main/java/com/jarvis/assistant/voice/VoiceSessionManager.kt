package com.jarvis.assistant.voice

import com.jarvis.assistant.data.automation.AiCommandEngine
import com.jarvis.assistant.data.automation.AutomationManager
import com.jarvis.assistant.data.automation.PhoneAutomationBridge
import com.jarvis.assistant.data.security.SecurityManager
import com.jarvis.assistant.domain.model.AccessibilityGlobalAction
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.AutomationCommandId
import com.jarvis.assistant.domain.model.AutomationRequest
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.CommandStepStatus
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.SpeechRecognitionEvent
import com.jarvis.assistant.domain.model.SystemSettingPanel
import com.jarvis.assistant.domain.model.ThemeMode
import com.jarvis.assistant.domain.model.TtsPlaybackState
import com.jarvis.assistant.domain.model.TtsVoiceOption
import com.jarvis.assistant.domain.model.VoiceError
import com.jarvis.assistant.domain.model.VoiceInteractionMode
import com.jarvis.assistant.domain.model.VoiceSessionState
import com.jarvis.assistant.domain.model.WakeWordStatus
import com.jarvis.assistant.domain.repository.WebSearchRepository
import com.jarvis.assistant.domain.util.LanguageDetector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VoiceSessionSnapshot(
    val sessionState: VoiceSessionState = VoiceSessionState.IDLE,
    val partialTranscript: String = "",
    val editableTranscript: String = "",
    val isEditingTranscript: Boolean = false,
    val lastRecognizedTranscript: String = "",
    val lastSpokenResponse: String = "",
    val lastDetectedLanguageLabel: String = "",
    val activeError: VoiceError? = null,
    val pendingConfirmationAction: VoiceCommandAction? = null,
    val pendingConfirmationPrompt: String? = null,
    val statusNotice: String? = null,
    val continuousLoopActive: Boolean = false
)

class VoiceSessionManager(
    private val speechRecognizer: SpeechRecognizerGateway,
    private val ttsManager: SpeechSynthesizerGateway,
    private val audioController: AudioController,
    private val commandRouter: VoiceCommandRouter,
    private val geminiVoiceRepository: GeminiVoiceRepository,
    private val voiceSettingsRepository: VoiceSettingsRepository,
    private val wakeWordManager: WakeWordManager,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val automationManager: AutomationManager? = null,
    private val webSearchRepository: WebSearchRepository? = null,
    private val phoneAutomationBridge: PhoneAutomationBridge? = null,
    private val aiCommandEngine: AiCommandEngine? = null,
    private val wakeWordServiceController: WakeWordServiceController? = null,
    private val securityManager: SecurityManager? = null
) {
    private val _snapshot = MutableStateFlow(VoiceSessionSnapshot())
    val snapshot: StateFlow<VoiceSessionSnapshot> = _snapshot.asStateFlow()

    private val _navigationCommands = MutableSharedFlow<VoiceCommandAction>(extraBufferCapacity = 8)
    val navigationCommands: SharedFlow<VoiceCommandAction> = _navigationCommands.asSharedFlow()

    val rmsLevel: StateFlow<Float> = speechRecognizer.rmsLevel
    val ttsPlaybackState: StateFlow<TtsPlaybackState> = ttsManager.playbackState
    val availableVoices: StateFlow<List<TtsVoiceOption>> = ttsManager.availableVoices
    val recognitionProviderDescription: StateFlow<String> = speechRecognizer.activeProviderDescription
    val audioStatusSummary: StateFlow<String> = audioController.audioStatusSummary

    private var activeGeminiJob: Job? = null
    private var continuousRestartJob: Job? = null
    private var lastActionMillis: Long = 0L
    private var isForeground: Boolean = true

    init {
        scope.launch {
            geminiVoiceRepository.initializeSession()
        }
        observeSpeechEvents()
        observeTtsEvents()
        observeAudioInterruptions()
    }

    private fun observeSpeechEvents() {
        scope.launch {
            speechRecognizer.events.collect { event ->
                when (event) {
                    is SpeechRecognitionEvent.Ready -> {
                        _snapshot.update {
                            it.copy(
                                sessionState = VoiceSessionState.LISTENING,
                                activeError = null
                            )
                        }
                    }
                    is SpeechRecognitionEvent.BeginningOfSpeech -> Unit
                    is SpeechRecognitionEvent.RmsChanged -> Unit
                    is SpeechRecognitionEvent.PartialResult -> {
                        _snapshot.update {
                            it.copy(
                                partialTranscript = event.text,
                                sessionState = VoiceSessionState.LISTENING
                            )
                        }
                    }
                    is SpeechRecognitionEvent.FinalResult -> {
                        handleFinalTranscript(event.text)
                    }
                    is SpeechRecognitionEvent.Error -> {
                        audioController.abandonAudioFocus()
                        _snapshot.update {
                            it.copy(
                                sessionState = VoiceSessionState.ERROR,
                                activeError = event.error,
                                continuousLoopActive = false
                            )
                        }
                    }
                    is SpeechRecognitionEvent.Ended -> {
                        if (_snapshot.value.sessionState == VoiceSessionState.LISTENING) {
                            _snapshot.update { it.copy(sessionState = VoiceSessionState.PROCESSING) }
                        }
                    }
                }
            }
        }
    }

    private fun observeTtsEvents() {
        scope.launch {
            ttsManager.playbackCompleted.collect {
                audioController.abandonAudioFocus()
                val shouldContinue = _snapshot.value.continuousLoopActive && isForeground
                _snapshot.update {
                    if (it.sessionState == VoiceSessionState.SPEAKING) {
                        it.copy(sessionState = VoiceSessionState.IDLE)
                    } else {
                        it
                    }
                }
                if (shouldContinue) {
                    val prefs = voiceSettingsRepository.getCurrent()
                    if (prefs.voiceAssistantEnabled &&
                        prefs.voiceInputEnabled &&
                        prefs.defaultVoiceMode == VoiceInteractionMode.CONTINUOUS &&
                        !prefs.voiceMuted
                    ) {
                        continuousRestartJob?.cancel()
                        continuousRestartJob = scope.launch {
                            delay(450L)
                            if (isForeground && _snapshot.value.continuousLoopActive &&
                                _snapshot.value.sessionState == VoiceSessionState.IDLE
                            ) {
                                startListening()
                            }
                        }
                    }
                }
            }
        }

        scope.launch {
            ttsManager.lastError.collect { ttsError ->
                if (ttsError != null) {
                    audioController.abandonAudioFocus()
                    _snapshot.update {
                        it.copy(
                            sessionState = if (it.sessionState == VoiceSessionState.SPEAKING) VoiceSessionState.ERROR else it.sessionState,
                            activeError = ttsError,
                            statusNotice = ttsError.userMessage,
                            continuousLoopActive = false
                        )
                    }
                }
            }
        }
    }

    private fun observeAudioInterruptions() {
        scope.launch {
            audioController.audioInterruptions.collect {
                val wasActive = _snapshot.value.sessionState != VoiceSessionState.IDLE
                stopAllInternal(keepError = false)
                if (wasActive) {
                    _snapshot.update {
                        it.copy(
                            sessionState = VoiceSessionState.ERROR,
                            activeError = VoiceError.AudioInterrupted
                        )
                    }
                }
            }
        }
    }

    fun onForegroundChanged(foreground: Boolean) {
        isForeground = foreground
        if (!foreground) {
            onAppBackgrounded()
        } else {
            audioController.refreshAudioDeviceStatus()
        }
    }

    fun onAppBackgrounded() {
        continuousRestartJob?.cancel()
        scope.launch {
            speechRecognizer.cancelListening()
            ttsManager.stopSpeaking()
        }
        audioController.abandonAudioFocus()
        _snapshot.update {
            it.copy(
                continuousLoopActive = false,
                sessionState = if (it.sessionState == VoiceSessionState.LISTENING ||
                    it.sessionState == VoiceSessionState.SPEAKING
                ) {
                    VoiceSessionState.IDLE
                } else {
                    it.sessionState
                }
            )
        }
    }

    fun interruptAndSpeak() {
        scope.launch {
            continuousRestartJob?.cancel()
            activeGeminiJob?.cancel()
            activeGeminiJob = null
            geminiVoiceRepository.stopGeneration()
            ttsManager.stopSpeaking()
            audioController.abandonAudioFocus()
            startListening()
        }
    }

    fun toggleListening() {
        val now = System.currentTimeMillis()
        if (now - lastActionMillis < 250L) return
        lastActionMillis = now

        when (_snapshot.value.sessionState) {
            VoiceSessionState.LISTENING -> stopListening()
            VoiceSessionState.THINKING, VoiceSessionState.PROCESSING -> Unit
            VoiceSessionState.SPEAKING -> {
                interruptAndSpeak()
            }
            VoiceSessionState.IDLE, VoiceSessionState.ERROR -> {
                scope.launch { startListening() }
            }
        }
    }

    suspend fun startListening() {
        val prefs = voiceSettingsRepository.getCurrent()
        if (!prefs.voiceAssistantEnabled || !prefs.voiceInputEnabled || !prefs.aiAssistantEnabled) {
            _snapshot.update {
                it.copy(
                    sessionState = VoiceSessionState.ERROR,
                    activeError = VoiceError.AssistantDisabled
                )
            }
            return
        }

        continuousRestartJob?.cancel()
        ttsManager.stopSpeaking()
        audioController.setSpeakerOutput(prefs.speakerOutputEnabled)
        audioController.requestListeningFocus()

        _snapshot.update {
            it.copy(
                sessionState = VoiceSessionState.LISTENING,
                partialTranscript = "",
                isEditingTranscript = false,
                activeError = null,
                statusNotice = null,
                continuousLoopActive = prefs.defaultVoiceMode == VoiceInteractionMode.CONTINUOUS
            )
        }

        speechRecognizer.startListening(
            languageTag = prefs.speechRecognitionLanguage,
            partialResults = prefs.partialSpeechResultsEnabled,
            timeoutSeconds = prefs.speechRecognitionTimeoutSeconds,
            providerOption = prefs.speechRecognitionProvider
        )
    }

    fun stopListening() {
        continuousRestartJob?.cancel()
        scope.launch {
            speechRecognizer.stopListening()
            audioController.abandonAudioFocus()
            _snapshot.update {
                it.copy(
                    continuousLoopActive = false,
                    sessionState = if (it.sessionState == VoiceSessionState.LISTENING) {
                        VoiceSessionState.IDLE
                    } else {
                        it.sessionState
                    }
                )
            }
        }
    }

    fun stopAll() {
        scope.launch {
            stopAllInternal(keepError = false)
        }
    }

    private suspend fun stopAllInternal(keepError: Boolean) {
        continuousRestartJob?.cancel()
        activeGeminiJob?.cancel()
        activeGeminiJob = null
        geminiVoiceRepository.stopGeneration()
        speechRecognizer.cancelListening()
        ttsManager.stopSpeaking()
        audioController.abandonAudioFocus()
        _snapshot.update {
            it.copy(
                sessionState = if (keepError && it.activeError != null) VoiceSessionState.ERROR else VoiceSessionState.IDLE,
                continuousLoopActive = false,
                activeError = if (keepError) it.activeError else null
            )
        }
    }

    private suspend fun handleFinalTranscript(rawTranscript: String) {
        val prefs = voiceSettingsRepository.getCurrent()
        audioController.abandonAudioFocus()

        var processedText = rawTranscript.trim()
        if (prefs.wakeWordEnabled) {
            val (_, stripped) = wakeWordManager.stripWakePhraseIfPresent(processedText, prefs.wakePhrase)
            if (stripped.isNotBlank()) {
                processedText = stripped
            }
        }

        val detected = LanguageDetector.detect(processedText)
        _snapshot.update {
            it.copy(
                sessionState = VoiceSessionState.PROCESSING,
                partialTranscript = "",
                lastRecognizedTranscript = processedText,
                editableTranscript = processedText,
                lastDetectedLanguageLabel = if (prefs.autoDetectInputLanguage) detected.displayName else ""
            )
        }

        // Handle pending destructive confirmation first
        val pendingAction = _snapshot.value.pendingConfirmationAction
        if (pendingAction != null) {
            when (commandRouter.resolveConfirmationResponse(processedText)) {
                ConfirmationDecision.CONFIRMED -> {
                    confirmPendingCommand()
                    return
                }
                ConfirmationDecision.CANCELLED -> {
                    cancelPendingCommand()
                    return
                }
                ConfirmationDecision.UNRELATED -> {
                    _snapshot.update {
                        it.copy(pendingConfirmationAction = null, pendingConfirmationPrompt = null)
                    }
                }
            }
        }

        if (!prefs.autoSendVoiceTranscript) {
            _snapshot.update {
                it.copy(
                    sessionState = VoiceSessionState.IDLE,
                    isEditingTranscript = true,
                    statusNotice = "Review or edit your speech, then tap Send to Gemini."
                )
            }
            return
        }

        processRecognizedText(processedText, prefs)
    }

    fun updateEditableTranscript(newText: String) {
        _snapshot.update { it.copy(editableTranscript = newText) }
    }

    fun startEditingTranscript() {
        val current = _snapshot.value.editableTranscript.ifBlank { _snapshot.value.lastRecognizedTranscript }
        _snapshot.update {
            it.copy(
                editableTranscript = current,
                isEditingTranscript = true
            )
        }
    }

    fun dismissTranscriptEditor() {
        _snapshot.update { it.copy(isEditingTranscript = false) }
    }

    fun submitEditedTranscript() {
        val candidate = _snapshot.value.editableTranscript.trim()
        if (candidate.isEmpty()) return
        scope.launch {
            val prefs = voiceSettingsRepository.getCurrent()
            _snapshot.update {
                it.copy(
                    isEditingTranscript = false,
                    lastRecognizedTranscript = candidate
                )
            }
            processRecognizedText(candidate, prefs)
        }
    }

    private suspend fun processRecognizedText(text: String, prefs: JarvisPreferences) {
        when (
            val route = commandRouter.route(
                rawTranscript = text,
                assistantName = prefs.assistantName,
                wakePhrase = prefs.wakePhrase
            )
        ) {
            is VoiceRouteResult.NeedsConfirmation -> {
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        pendingConfirmationAction = route.action,
                        pendingConfirmationPrompt = route.confirmationPrompt,
                        lastSpokenResponse = route.confirmationPrompt
                    )
                }
                speakIfAllowed(route.confirmationPrompt, prefs, forceSpeak = true)
            }
            is VoiceRouteResult.ExecuteAction -> {
                executeVoiceCommand(route, prefs)
            }
            is VoiceRouteResult.SendToGemini -> {
                sendPromptToGemini(route.text, prefs)
            }
        }
    }

    private suspend fun executeVoiceCommand(
        route: VoiceRouteResult.ExecuteAction,
        prefs: JarvisPreferences
    ) {
        val action = route.action
        val feedbackText = route.spokenFeedback
        when (action) {
            VoiceCommandAction.GREET_JARVIS,
            VoiceCommandAction.STATUS_HOW_ARE_YOU,
            VoiceCommandAction.DESCRIBE_CAPABILITIES,
            VoiceCommandAction.TELL_TIME,
            VoiceCommandAction.TELL_DATE -> {
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        lastSpokenResponse = feedbackText,
                        statusNotice = feedbackText
                    )
                }
                speakIfAllowed(feedbackText, prefs, forceSpeak = true)
            }

            VoiceCommandAction.START_NEW_CHAT -> {
                geminiVoiceRepository.createNewConversation()
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        lastSpokenResponse = feedbackText,
                        statusNotice = feedbackText
                    )
                }
                speakIfAllowed(feedbackText, prefs, forceSpeak = true)
            }

            VoiceCommandAction.CLEAR_CONVERSATION -> {
                _snapshot.update {
                    it.copy(
                        pendingConfirmationAction = VoiceCommandAction.CLEAR_CONVERSATION,
                        pendingConfirmationPrompt = "Confirm clearing the current conversation?"
                    )
                }
            }

            VoiceCommandAction.SUMMARIZE_CONVERSATION -> {
                val manager = automationManager
                if (manager == null) {
                    _snapshot.update { it.copy(sessionState = VoiceSessionState.IDLE, statusNotice = "Automation manager unavailable.") }
                } else {
                    _snapshot.update { it.copy(sessionState = VoiceSessionState.THINKING) }
                    val res = manager.execute(AutomationRequest(AutomationCommandId.SUMMARIZE_CONVERSATION, origin = "Voice"))
                    _snapshot.update {
                        it.copy(
                            sessionState = VoiceSessionState.IDLE,
                            lastSpokenResponse = res.message,
                            statusNotice = res.message
                        )
                    }
                    speakIfAllowed(res.message, prefs, forceSpeak = true)
                }
            }

            VoiceCommandAction.CREATE_TASK -> {
                val manager = automationManager
                if (manager == null) {
                    _snapshot.update { it.copy(sessionState = VoiceSessionState.IDLE, statusNotice = feedbackText) }
                } else {
                    val res = manager.execute(
                        AutomationRequest(
                            command = AutomationCommandId.CREATE_TASK,
                            arguments = mapOf("title" to route.argument),
                            origin = "Voice"
                        )
                    )
                    _snapshot.update {
                        it.copy(
                            sessionState = VoiceSessionState.IDLE,
                            lastSpokenResponse = res.message,
                            statusNotice = res.message
                        )
                    }
                    speakIfAllowed(res.message, prefs, forceSpeak = true)
                }
            }

            VoiceCommandAction.CREATE_REMINDER -> {
                val manager = automationManager
                if (manager == null) {
                    _snapshot.update { it.copy(sessionState = VoiceSessionState.IDLE, statusNotice = feedbackText) }
                } else {
                    val args = mapOf("title" to route.argument) + route.extraArguments
                    val res = manager.execute(
                        AutomationRequest(
                            command = AutomationCommandId.CREATE_REMINDER,
                            arguments = args,
                            origin = "Voice"
                        )
                    )
                    _snapshot.update {
                        it.copy(
                            sessionState = VoiceSessionState.IDLE,
                            lastSpokenResponse = res.message,
                            statusNotice = res.message
                        )
                    }
                    speakIfAllowed(res.message, prefs, forceSpeak = true)
                }
            }

            VoiceCommandAction.SEARCH_WEB -> {
                val repo = webSearchRepository
                if (repo == null) {
                    _snapshot.update {
                        it.copy(sessionState = VoiceSessionState.IDLE, statusNotice = "Opening web search.")
                    }
                    _navigationCommands.tryEmit(VoiceCommandAction.OPEN_WEB_SEARCH)
                } else {
                    _snapshot.update { it.copy(sessionState = VoiceSessionState.THINKING) }
                    val res = repo.search(route.argument)
                    val msg = res.fold(
                        onSuccess = { response ->
                            if (response.results.isEmpty()) {
                                "No web results found for ${route.argument}."
                            } else {
                                val top = response.results.first()
                                "Top result from ${top.sourceDomain}: ${top.title}. ${top.snippet.take(180)}"
                            }
                        },
                        onFailure = { err -> err.message ?: "Web search unavailable." }
                    )
                    _snapshot.update {
                        it.copy(
                            sessionState = VoiceSessionState.IDLE,
                            lastSpokenResponse = msg,
                            statusNotice = msg
                        )
                    }
                    speakIfAllowed(msg, prefs, forceSpeak = true)
                }
            }

            VoiceCommandAction.SET_THEME_DARK,
            VoiceCommandAction.SET_THEME_LIGHT,
            VoiceCommandAction.SET_THEME_AMOLED -> {
                val theme = when (action) {
                    VoiceCommandAction.SET_THEME_LIGHT -> ThemeMode.LIGHT
                    VoiceCommandAction.SET_THEME_AMOLED -> ThemeMode.AMOLED_BLACK
                    else -> ThemeMode.DARK
                }
                automationManager?.execute(
                    AutomationRequest(
                        command = AutomationCommandId.SET_THEME_MODE,
                        arguments = mapOf("themeMode" to theme.name),
                        origin = "Voice"
                    )
                )
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        lastSpokenResponse = feedbackText,
                        statusNotice = feedbackText
                    )
                }
                speakIfAllowed(feedbackText, prefs, forceSpeak = true)
            }

            VoiceCommandAction.SET_LENGTH_SHORT,
            VoiceCommandAction.SET_LENGTH_LONG -> {
                val length = if (action == VoiceCommandAction.SET_LENGTH_SHORT) ResponseLength.SHORT else ResponseLength.LONG
                automationManager?.execute(
                    AutomationRequest(
                        command = AutomationCommandId.SET_RESPONSE_LENGTH,
                        arguments = mapOf("responseLength" to length.name),
                        origin = "Voice"
                    )
                )
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        lastSpokenResponse = feedbackText,
                        statusNotice = feedbackText
                    )
                }
                speakIfAllowed(feedbackText, prefs, forceSpeak = true)
            }

            VoiceCommandAction.REPEAT_LAST_ANSWER -> {
                repeatLastAnswer()
            }

            VoiceCommandAction.STOP_SPEAKING -> {
                ttsManager.stopSpeaking()
                audioController.abandonAudioFocus()
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        continuousLoopActive = false,
                        statusNotice = "Speech stopped."
                    )
                }
            }

            VoiceCommandAction.CONTINUE_SPEAKING -> {
                resumeSpeaking()
            }

            VoiceCommandAction.START_LISTENING -> {
                startListening()
            }

            VoiceCommandAction.STOP_LISTENING -> {
                stopListening()
                _snapshot.update { it.copy(statusNotice = feedbackText) }
            }

            VoiceCommandAction.MUTE_VOICE -> {
                voiceSettingsRepository.setVoiceMuted(true)
                ttsManager.stopSpeaking()
                audioController.abandonAudioFocus()
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        statusNotice = feedbackText
                    )
                }
            }

            VoiceCommandAction.UNMUTE_VOICE -> {
                voiceSettingsRepository.setVoiceMuted(false)
                val updated = prefs.copy(voiceMuted = false)
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        statusNotice = feedbackText
                    )
                }
                speakIfAllowed(feedbackText, updated, forceSpeak = true)
            }

            VoiceCommandAction.OPEN_VOICE_SETTINGS,
            VoiceCommandAction.OPEN_CHAT_SETTINGS,
            VoiceCommandAction.OPEN_SETTINGS,
            VoiceCommandAction.OPEN_CHAT,
            VoiceCommandAction.OPEN_VOICE_ASSISTANT,
            VoiceCommandAction.OPEN_GEMINI_SETTINGS,
            VoiceCommandAction.OPEN_APPEARANCE_SETTINGS,
            VoiceCommandAction.OPEN_DASHBOARD,
            VoiceCommandAction.OPEN_TASKS,
            VoiceCommandAction.OPEN_REMINDERS,
            VoiceCommandAction.OPEN_WEB_SEARCH,
            VoiceCommandAction.OPEN_DOCUMENTS,
            VoiceCommandAction.OPEN_MEMORY,
            VoiceCommandAction.OPEN_AUTOMATION_HUB -> {
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        statusNotice = feedbackText,
                        continuousLoopActive = false
                    )
                }
                if (action != VoiceCommandAction.OPEN_VOICE_ASSISTANT) {
                    _navigationCommands.tryEmit(action)
                } else {
                    speakIfAllowed(feedbackText, prefs, forceSpeak = false)
                }
            }

            VoiceCommandAction.OPEN_INSTALLED_APP -> {
                val bridge = phoneAutomationBridge
                val res = bridge?.launchAppByNameOrPackage(route.argument)
                    ?: Result.failure(IllegalStateException("Phone automation bridge unavailable."))
                val msg = res.getOrElse { it.message ?: "Unable to open ${route.argument}." }
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.OPEN_SYSTEM_SETTING -> {
                val panel = enumValues<SystemSettingPanel>().firstOrNull { it.name == route.argument }
                    ?: SystemSettingPanel.APP_DETAILS
                val res = phoneAutomationBridge?.openSystemSettings(panel)
                    ?: Result.failure(IllegalStateException("Settings launcher unavailable."))
                val msg = res.getOrElse { it.message ?: "Unable to open settings." }
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.PREPARE_CALL -> {
                val res = phoneAutomationBridge?.prepareDialer(route.argument)
                    ?: Result.failure(IllegalStateException("Phone dialer bridge unavailable."))
                val msg = res.getOrElse { it.message ?: "Unable to open dialer." }
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.PREPARE_SMS -> {
                val body = route.extraArguments["body"].orEmpty()
                val res = phoneAutomationBridge?.prepareSms(route.argument, body)
                    ?: Result.failure(IllegalStateException("SMS bridge unavailable."))
                val msg = res.getOrElse { it.message ?: "Unable to prepare SMS." }
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.CREATE_CALENDAR_EVENT -> {
                val res = phoneAutomationBridge?.prepareCalendarEvent(route.argument)
                    ?: Result.failure(IllegalStateException("Calendar bridge unavailable."))
                val msg = res.getOrElse { it.message ?: "Unable to open calendar." }
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.ACCESSIBILITY_ACTION -> {
                val gAction = enumValues<AccessibilityGlobalAction>().firstOrNull { it.name == route.argument }
                    ?: AccessibilityGlobalAction.HOME
                val res = phoneAutomationBridge?.performAccessibilityAction(gAction)
                    ?: Result.failure(IllegalStateException("Accessibility bridge unavailable."))
                val msg = res.getOrElse { it.message ?: "Accessibility bridge is disabled in Android Settings." }
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.LOCK_JARVIS -> {
                val sec = securityManager
                val msg = if (sec != null && sec.lockState.value.isPinConfigured) {
                    sec.lockNow(manual = true)
                    "JARVIS locked."
                } else {
                    "Configure an App Lock PIN in Privacy & Security first."
                }
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.START_WAKE_SERVICE -> {
                val ctrl = wakeWordServiceController
                val res = ctrl?.startForegroundWakeService(prefs.wakePhrase, prefs.speechRecognitionLanguage)
                    ?: Result.failure(IllegalStateException("Wake Word Service controller unavailable."))
                val msg = res.fold(
                    onSuccess = { "Wake Word foreground listener started for '${prefs.wakePhrase}'." },
                    onFailure = { it.message ?: "Unable to start Wake Word Service." }
                )
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                }
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }

            VoiceCommandAction.PAUSE_WAKE_SERVICE -> {
                wakeWordServiceController?.pauseForegroundWakeService()
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = feedbackText, statusNotice = feedbackText)
                }
                speakIfAllowed(feedbackText, prefs, forceSpeak = true)
            }

            VoiceCommandAction.RESUME_WAKE_SERVICE -> {
                wakeWordServiceController?.resumeForegroundWakeService()
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = feedbackText, statusNotice = feedbackText)
                }
                speakIfAllowed(feedbackText, prefs, forceSpeak = true)
            }

            VoiceCommandAction.STOP_WAKE_SERVICE -> {
                wakeWordServiceController?.stopForegroundWakeService()
                _snapshot.update {
                    it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = feedbackText, statusNotice = feedbackText)
                }
                speakIfAllowed(feedbackText, prefs, forceSpeak = true)
            }

            VoiceCommandAction.COMPOUND_COMMAND -> {
                val engine = aiCommandEngine
                if (engine == null) {
                    sendPromptToGemini(route.argument, prefs)
                } else {
                    _snapshot.update { it.copy(sessionState = VoiceSessionState.THINKING) }
                    val plan = engine.planCommand(route.argument, useAiPlannerFallback = true)
                    val msg = if (plan.requiresApproval) {
                        _navigationCommands.tryEmit(VoiceCommandAction.OPEN_AUTOMATION_HUB)
                        "Prepared ${plan.steps.size}-step workflow in Automation Hub awaiting your approval."
                    } else {
                        val executed = engine.executePlan(plan, userApproved = true)
                        val done = executed.steps.count { it.status == CommandStepStatus.EXECUTED }
                        "Completed $done of ${executed.steps.size} command steps."
                    }
                    _snapshot.update {
                        it.copy(sessionState = VoiceSessionState.IDLE, lastSpokenResponse = msg, statusNotice = msg)
                    }
                    speakIfAllowed(msg, prefs, forceSpeak = true)
                }
            }
        }
    }

    fun confirmPendingCommand() {
        val pending = _snapshot.value.pendingConfirmationAction ?: return
        scope.launch {
            _snapshot.update {
                it.copy(pendingConfirmationAction = null, pendingConfirmationPrompt = null)
            }
            if (pending == VoiceCommandAction.CLEAR_CONVERSATION) {
                geminiVoiceRepository.clearCurrentConversation()
                val msg = "Conversation cleared."
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.IDLE,
                        lastSpokenResponse = msg,
                        statusNotice = msg
                    )
                }
                val prefs = voiceSettingsRepository.getCurrent()
                speakIfAllowed(msg, prefs, forceSpeak = true)
            }
        }
    }

    fun cancelPendingCommand() {
        _snapshot.update {
            it.copy(
                pendingConfirmationAction = null,
                pendingConfirmationPrompt = null,
                sessionState = VoiceSessionState.IDLE,
                statusNotice = "Cancelled."
            )
        }
    }

    fun sendPromptToGemini(prompt: String, prefsOverride: JarvisPreferences? = null) {
        if (activeGeminiJob?.isActive == true || geminiVoiceRepository.isRequestInFlight.value) {
            return
        }
        activeGeminiJob = scope.launch {
            val prefs = prefsOverride ?: voiceSettingsRepository.getCurrent()
            _snapshot.update {
                it.copy(
                    sessionState = VoiceSessionState.THINKING,
                    activeError = null,
                    statusNotice = null
                )
            }

            val result = geminiVoiceRepository.submitSpokenPrompt(prompt)
            handleGeminiResult(result, prefs)
        }
    }

    fun retryLastGeminiPrompt() {
        if (activeGeminiJob?.isActive == true || geminiVoiceRepository.isRequestInFlight.value) {
            return
        }
        activeGeminiJob = scope.launch {
            val prefs = voiceSettingsRepository.getCurrent()
            _snapshot.update {
                it.copy(sessionState = VoiceSessionState.THINKING, activeError = null)
            }
            val result = geminiVoiceRepository.retryLastPrompt()
            handleGeminiResult(result, prefs)
        }
    }

    fun regenerateLastResponse() {
        if (activeGeminiJob?.isActive == true || geminiVoiceRepository.isRequestInFlight.value) {
            return
        }
        activeGeminiJob = scope.launch {
            val prefs = voiceSettingsRepository.getCurrent()
            ttsManager.stopSpeaking()
            _snapshot.update {
                it.copy(sessionState = VoiceSessionState.THINKING, activeError = null)
            }
            val result = geminiVoiceRepository.regenerateLastResponse()
            handleGeminiResult(result, prefs)
        }
    }

    private suspend fun handleGeminiResult(result: ChatResult?, prefs: JarvisPreferences) {
        when (result) {
            is ChatResult.Success -> {
                val reply = result.assistantMessage.content
                _snapshot.update {
                    it.copy(
                        lastSpokenResponse = reply,
                        activeError = null,
                        sessionState = VoiceSessionState.IDLE
                    )
                }
                if (prefs.autoSpeakResponses && prefs.voiceOutputEnabled && !prefs.voiceMuted) {
                    speakIfAllowed(reply, prefs, forceSpeak = false)
                } else {
                    _snapshot.update { it.copy(continuousLoopActive = false) }
                }
            }
            is ChatResult.Failure -> {
                val mappedError = mapApiErrorToVoiceError(result.error)
                _snapshot.update {
                    it.copy(
                        sessionState = VoiceSessionState.ERROR,
                        activeError = mappedError,
                        continuousLoopActive = false
                    )
                }
            }
            null -> {
                _snapshot.update { it.copy(sessionState = VoiceSessionState.IDLE) }
            }
        }
    }

    fun repeatLastAnswer() {
        scope.launch {
            val lastAssistant = geminiVoiceRepository.getLastAssistantMessage()?.content
                ?: _snapshot.value.lastSpokenResponse
            if (lastAssistant.isBlank()) {
                _snapshot.update { it.copy(statusNotice = "No previous response to repeat.") }
                return@launch
            }
            val prefs = voiceSettingsRepository.getCurrent()
            speakIfAllowed(lastAssistant, prefs, forceSpeak = true)
        }
    }

    fun speakMessage(text: String) {
        scope.launch {
            val prefs = voiceSettingsRepository.getCurrent()
            _snapshot.update { it.copy(lastSpokenResponse = text) }
            if (!prefs.voiceOutputEnabled) {
                _snapshot.update { it.copy(statusNotice = "Enable Text-to-Speech in Speech Settings to play audio.") }
                return@launch
            }
            if (prefs.voiceMuted) {
                _snapshot.update { it.copy(statusNotice = "Voice output is muted. Unmute audio to play speech.") }
                return@launch
            }
            speakIfAllowed(text, prefs, forceSpeak = true)
        }
    }

    fun pauseSpeaking() {
        ttsManager.pause()
        audioController.abandonAudioFocus()
        _snapshot.update {
            it.copy(
                sessionState = VoiceSessionState.IDLE,
                statusNotice = "Speech paused."
            )
        }
    }

    fun resumeSpeaking() {
        scope.launch {
            val prefs = voiceSettingsRepository.getCurrent()
            if (!prefs.voiceOutputEnabled || prefs.voiceMuted) {
                _snapshot.update { it.copy(statusNotice = "Unmute voice output to resume speaking.") }
                return@launch
            }
            audioController.setSpeakerOutput(prefs.speakerOutputEnabled)
            audioController.requestSpeakingFocus()
            ttsManager.resume()
            if (ttsManager.playbackState.value == TtsPlaybackState.SPEAKING) {
                _snapshot.update { it.copy(sessionState = VoiceSessionState.SPEAKING) }
            }
        }
    }

    fun toggleMute() {
        scope.launch {
            val prefs = voiceSettingsRepository.getCurrent()
            val nextMute = !prefs.voiceMuted
            voiceSettingsRepository.setVoiceMuted(nextMute)
            if (nextMute) {
                ttsManager.stopSpeaking()
                audioController.abandonAudioFocus()
                _snapshot.update {
                    it.copy(
                        sessionState = if (it.sessionState == VoiceSessionState.SPEAKING) VoiceSessionState.IDLE else it.sessionState,
                        statusNotice = "Voice output muted."
                    )
                }
            } else {
                _snapshot.update { it.copy(statusNotice = "Voice output unmuted.") }
            }
        }
    }

    fun dismissError() {
        _snapshot.update {
            it.copy(
                activeError = null,
                sessionState = if (it.sessionState == VoiceSessionState.ERROR) VoiceSessionState.IDLE else it.sessionState
            )
        }
    }

    fun consumeNotice() {
        _snapshot.update { it.copy(statusNotice = null) }
    }

    fun refreshTtsVoices() {
        ttsManager.refreshVoices()
    }

    fun createInstallTtsDataIntent() = ttsManager.createInstallVoiceDataIntent()

    private suspend fun speakIfAllowed(text: String, prefs: JarvisPreferences, forceSpeak: Boolean) {
        if (!prefs.voiceOutputEnabled || prefs.voiceMuted) return
        if (!forceSpeak && !prefs.autoSpeakResponses) return
        if (text.isBlank()) return

        audioController.setSpeakerOutput(prefs.speakerOutputEnabled)
        audioController.requestSpeakingFocus()
        val ttsLang = geminiVoiceRepository.resolveTtsLanguageTag(prefs)

        _snapshot.update { it.copy(sessionState = VoiceSessionState.SPEAKING) }
        ttsManager.speak(
            text = text,
            languageTag = ttsLang,
            speechRate = prefs.speechSpeed,
            pitch = prefs.speechPitch,
            volume = prefs.speechVolume,
            preferredVoiceName = prefs.assistantVoiceSelection
        )
        if (ttsManager.playbackState.value == TtsPlaybackState.ERROR) {
            _snapshot.update {
                it.copy(
                    sessionState = VoiceSessionState.ERROR,
                    activeError = ttsManager.lastError.value
                )
            }
        }
    }

    private fun mapApiErrorToVoiceError(error: ApiError): VoiceError = when (error) {
        is ApiError.MissingApiKey -> VoiceError.GeminiFailure(
            detail = error.userMessage,
            canRetry = false,
            needsApiKey = true
        )
        is ApiError.InvalidApiKey -> VoiceError.GeminiFailure(
            detail = error.userMessage,
            canRetry = false,
            needsApiKey = true
        )
        is ApiError.NetworkUnavailable -> VoiceError.NetworkUnavailable
        else -> VoiceError.GeminiFailure(
            detail = error.userMessage,
            canRetry = error.isRetryable,
            needsApiKey = false
        )
    }

    fun release() {
        continuousRestartJob?.cancel()
        activeGeminiJob?.cancel()
        speechRecognizer.release()
        ttsManager.release()
        audioController.abandonAudioFocus()
    }
}

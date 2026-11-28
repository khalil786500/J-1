package com.jarvis.assistant

import com.jarvis.assistant.data.repository.SecureApiKeyRepository
import com.jarvis.assistant.domain.model.ApiConnectionDiagnostics
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.SpeechRecognitionEvent
import com.jarvis.assistant.domain.model.SpeechRecognitionProviderOption
import com.jarvis.assistant.domain.model.StoredApiKeyMeta
import com.jarvis.assistant.domain.model.TtsPlaybackState
import com.jarvis.assistant.domain.model.TtsVoiceOption
import com.jarvis.assistant.domain.model.VoiceError
import com.jarvis.assistant.domain.model.VoiceInteractionMode
import com.jarvis.assistant.domain.model.VoiceSessionState
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.ui.voice.VoiceAssistantViewModel
import com.jarvis.assistant.voice.AudioController
import com.jarvis.assistant.voice.GeminiVoiceRepository
import com.jarvis.assistant.voice.SpeechRecognizerGateway
import com.jarvis.assistant.voice.SpeechSynthesizerGateway
import com.jarvis.assistant.voice.VoiceCommandAction
import com.jarvis.assistant.voice.VoiceCommandRouter
import com.jarvis.assistant.voice.VoiceSessionManager
import com.jarvis.assistant.voice.VoiceSettingsRepository
import com.jarvis.assistant.voice.WakeWordManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VoiceSessionManagerAndViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeSpeechRecognizer : SpeechRecognizerGateway {
        private val _events = MutableSharedFlow<SpeechRecognitionEvent>(extraBufferCapacity = 16)
        override val events: SharedFlow<SpeechRecognitionEvent> = _events
        override val isListening = MutableStateFlow(false)
        override val rmsLevel = MutableStateFlow(0f)
        override val activeProviderDescription = MutableStateFlow("Fake Speech Engine")

        var startCount = 0
        var cancelCount = 0
        var lastLanguageTag = ""

        override fun observeTranscripts(): Flow<String> =
            events.filterIsInstance<SpeechRecognitionEvent.FinalResult>().map { it.text }

        override suspend fun startListening() {
            startListening("en-US", true, 10, SpeechRecognitionProviderOption.SYSTEM_DEFAULT)
        }

        override suspend fun startListening(
            languageTag: String,
            partialResults: Boolean,
            timeoutSeconds: Int,
            providerOption: SpeechRecognitionProviderOption
        ) {
            startCount++
            lastLanguageTag = languageTag
            isListening.value = true
            _events.emit(SpeechRecognitionEvent.Ready)
        }

        override suspend fun stopListening() {
            isListening.value = false
        }

        override suspend fun cancelListening() {
            cancelCount++
            isListening.value = false
        }

        override fun release() {
            isListening.value = false
        }

        suspend fun emitPartial(text: String) {
            _events.emit(SpeechRecognitionEvent.PartialResult(text))
        }

        suspend fun emitFinal(text: String) {
            isListening.value = false
            _events.emit(SpeechRecognitionEvent.FinalResult(text))
        }

        suspend fun emitError(error: VoiceError) {
            isListening.value = false
            _events.emit(SpeechRecognitionEvent.Error(error))
        }
    }

    private class FakeTtsManager : SpeechSynthesizerGateway {
        override val playbackState = MutableStateFlow(TtsPlaybackState.READY)
        override val availableVoices = MutableStateFlow(
            listOf(TtsVoiceOption("en-us-x-sfg", "English (US) · Offline", "en-US", false, 400))
        )
        override val lastError = MutableStateFlow<VoiceError?>(null)
        private val _completed = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
        override val playbackCompleted: SharedFlow<Unit> = _completed

        var lastSpokenText = ""
        var lastLanguageTag = ""
        var speakCallCount = 0
        var stopCount = 0
        var pauseCount = 0
        var resumeCount = 0

        override suspend fun speak(text: String) {
            speak(text, "en-US", 1f, 1f, 1f, "")
        }

        override fun speak(
            text: String,
            languageTag: String,
            speechRate: Float,
            pitch: Float,
            volume: Float,
            preferredVoiceName: String
        ) {
            speakCallCount++
            lastSpokenText = text
            lastLanguageTag = languageTag
            playbackState.value = TtsPlaybackState.SPEAKING
        }

        override fun pause() {
            pauseCount++
            playbackState.value = TtsPlaybackState.PAUSED
        }

        override fun resume() {
            resumeCount++
            playbackState.value = TtsPlaybackState.SPEAKING
        }

        override suspend fun stopSpeaking() {
            stopCount++
            playbackState.value = TtsPlaybackState.READY
        }

        override fun refreshVoices() {}
        override fun createInstallVoiceDataIntent() = android.content.Intent()
        override fun release() {}

        suspend fun finishSpeaking() {
            playbackState.value = TtsPlaybackState.READY
            _completed.emit(Unit)
        }
    }

    private class FakeAudioController : AudioController {
        override val audioInterruptions = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        override val audioStatusSummary = MutableStateFlow("Device Speaker")
        override val hasOutputDevice = MutableStateFlow(true)
        var focusAbandonedCount = 0

        override fun requestListeningFocus(): Boolean = true
        override fun requestSpeakingFocus(): Boolean = true
        override fun abandonAudioFocus() {
            focusAbandonedCount++
        }
        override fun setSpeakerOutput(enabled: Boolean) {}
        override fun refreshAudioDeviceStatus() {}
    }

    private class FakePrefsRepo(initial: JarvisPreferences = JarvisPreferences()) : UserPreferencesRepository {
        private val state = MutableStateFlow(initial)
        override val preferences: Flow<JarvisPreferences> = state
        override suspend fun getCurrentPreferences(): JarvisPreferences = state.value
        override suspend fun update(transform: (JarvisPreferences) -> JarvisPreferences) {
            state.value = transform(state.value).sanitized()
        }
        override suspend fun resetToDefaults() {
            state.value = JarvisPreferences()
        }
        override suspend fun exportPreferencesJson(): String = "{}"
        override suspend fun importPreferencesJson(json: String): Result<Unit> = Result.success(Unit)
    }

    private class FakeKeyRepo(initial: String? = "AIzaTestKey123456") : ApiKeyRepository {
        private val keyFlow = MutableStateFlow(initial)
        override val diagnostics = MutableStateFlow(ApiConnectionDiagnostics())
        override val storedKeys: Flow<List<StoredApiKeyMeta>> = MutableStateFlow(emptyList())
        override val hasApiKey: Flow<Boolean> = keyFlow.map { !it.isNullOrBlank() }
        override val maskedApiKey: Flow<String?> = keyFlow.map { it?.let(SecureApiKeyRepository::maskKeyForDisplay) }
        override suspend fun saveApiKey(rawKey: String, label: String): Result<Unit> = Result.success(Unit)
        override suspend fun updateApiKey(keyId: String, newRawKey: String?, newLabel: String?): Result<Unit> = Result.success(Unit)
        override suspend fun setActiveKey(keyId: String) {}
        override suspend fun getApiKey(): String? = keyFlow.value
        override suspend fun deleteApiKey(keyId: String?) { keyFlow.value = null }
        override suspend fun deleteAllKeys() { keyFlow.value = null }
        override suspend fun testActiveConnection(modelId: String, timeoutSeconds: Int): Result<String> = Result.success(modelId)
        override fun recordUsage(promptTokens: Int?, candidateTokens: Int?, totalTokens: Int?) {}
        override fun recordError(errorMessage: String) {}
    }

    private class FakeChatRepo(
        var delayMillis: Long = 0L,
        var nextFailure: ApiError? = null
    ) : ChatRepository {
        private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
        override val conversations: Flow<List<Conversation>> = MutableStateFlow(emptyList())
        override val activeConversationId: StateFlow<String?> = MutableStateFlow("conv-voice-1")
        override val messages: StateFlow<List<ChatMessage>> = _messages
        override val streamingPartialReply = MutableStateFlow<String?>(null)
        var sendCount = 0

        override suspend fun initializeSession() {}
        override suspend fun createNewConversation(title: String, folderName: String): String = "conv-new"
        override suspend fun selectConversation(conversationId: String) {}
        override suspend fun renameConversation(conversationId: String, newTitle: String) {}
        override suspend fun setConversationPinned(conversationId: String, pinned: Boolean) {}
        override suspend fun moveConversationToFolder(conversationId: String, folderName: String) {}
        override suspend fun updateConversationSummary(conversationId: String, summary: String) {}
        override suspend fun searchConversations(query: String): List<Conversation> = emptyList()
        override suspend fun deleteConversation(conversationId: String) {}
        override suspend fun editMessage(messageId: String, newContent: String, regenerateIfUserMessage: Boolean): ChatResult =
            ChatResult.Success(ChatMessage(role = MessageRole.USER, content = newContent))
        override suspend fun deleteMessage(messageId: String) {}
        override suspend fun clearCurrentConversation() { _messages.value = emptyList() }
        override suspend fun clearAllConversations() { _messages.value = emptyList() }

        override suspend fun sendMessage(rawUserMessage: String): ChatResult {
            sendCount++
            if (delayMillis > 0) delay(delayMillis)
            nextFailure?.let { return ChatResult.Failure(it) }
            val userMsg = ChatMessage(role = MessageRole.USER, content = rawUserMessage)
            val aiMsg = ChatMessage(role = MessageRole.ASSISTANT, content = "Gemini reply to: $rawUserMessage")
            _messages.value = _messages.value + userMsg + aiMsg
            return ChatResult.Success(aiMsg)
        }

        override suspend fun retryLastMessage(): ChatResult = sendMessage("Retried")
        override suspend fun regenerateLastResponse(): ChatResult = sendMessage("Regenerated")
        override fun stopActiveGeneration() {}
        override suspend fun generateConversationSummary(conversationId: String): Result<String> = Result.success("Summary")
        override suspend fun exportConversationAsMarkdown(conversationId: String): String = ""
        override suspend fun exportAllConversationsJson(): String = "{}"
        override suspend fun importConversationsJson(json: String): Result<Int> = Result.success(0)
    }

    private fun createHarness(
        scope: CoroutineScope,
        prefs: JarvisPreferences = JarvisPreferences(),
        chatRepo: FakeChatRepo = FakeChatRepo(),
        keyRepo: FakeKeyRepo = FakeKeyRepo()
    ): Triple<VoiceAssistantViewModel, FakeSpeechRecognizer, FakeTtsManager> {
        val recognizer = FakeSpeechRecognizer()
        val tts = FakeTtsManager()
        val audio = FakeAudioController()
        val prefsRepo = FakePrefsRepo(prefs)
        val settingsRepo = VoiceSettingsRepository(prefsRepo)
        val geminiVoiceRepo = GeminiVoiceRepository(chatRepo, keyRepo, prefsRepo)
        val wakeWordManager = WakeWordManager()
        val sessionManager = VoiceSessionManager(
            speechRecognizer = recognizer,
            ttsManager = tts,
            audioController = audio,
            commandRouter = VoiceCommandRouter(),
            geminiVoiceRepository = geminiVoiceRepo,
            voiceSettingsRepository = settingsRepo,
            wakeWordManager = wakeWordManager,
            scope = scope
        )
        val vm = VoiceAssistantViewModel(
            voiceSessionManager = sessionManager,
            geminiVoiceRepository = geminiVoiceRepo,
            voiceSettingsRepository = settingsRepo,
            apiKeyRepository = keyRepo,
            preferencesRepository = prefsRepo,
            wakeWordManager = wakeWordManager,
            permissionManager = null
        )
        return Triple(vm, recognizer, tts)
    }

    @Test
    fun `full voice pipeline listens, transcribes, queries Gemini, syncs chat, and speaks response`() = runTest(testDispatcher) {
        val chatRepo = FakeChatRepo()
        val (vm, recognizer, tts) = createHarness(backgroundScope, chatRepo = chatRepo)
        val collectJob = launch(testDispatcher) { vm.uiState.collect() }

        assertEquals(VoiceSessionState.IDLE, vm.uiState.value.sessionState)

        vm.startListening()
        assertEquals(VoiceSessionState.LISTENING, vm.uiState.value.sessionState)

        recognizer.emitPartial("Explain black")
        assertEquals("Explain black", vm.uiState.value.partialTranscript)

        recognizer.emitFinal("Explain black holes briefly")
        assertEquals(2, vm.uiState.value.messages.size)
        assertEquals("Explain black holes briefly", vm.uiState.value.messages[0].content)
        assertEquals("Gemini reply to: Explain black holes briefly", vm.uiState.value.messages[1].content)
        assertEquals(VoiceSessionState.SPEAKING, vm.uiState.value.sessionState)
        assertEquals("Gemini reply to: Explain black holes briefly", tts.lastSpokenText)

        tts.finishSpeaking()
        assertEquals(VoiceSessionState.IDLE, vm.uiState.value.sessionState)

        collectJob.cancel()
    }

    @Test
    fun `manual edit before send holds transcript until user submits`() = runTest(testDispatcher) {
        val chatRepo = FakeChatRepo()
        val (vm, recognizer, tts) = createHarness(
            backgroundScope,
            prefs = JarvisPreferences(autoSendVoiceTranscript = false),
            chatRepo = chatRepo
        )
        val collectJob = launch(testDispatcher) { vm.uiState.collect() }

        vm.startListening()
        recognizer.emitFinal("What is Kotlin flow")

        assertTrue(vm.uiState.value.isEditingTranscript)
        assertEquals("What is Kotlin flow", vm.uiState.value.editableTranscript)
        assertEquals(0, chatRepo.sendCount)

        vm.updateEditableTranscript("What is Kotlin StateFlow")
        vm.submitEditedTranscript()

        assertFalse(vm.uiState.value.isEditingTranscript)
        assertEquals(1, chatRepo.sendCount)
        assertEquals("Gemini reply to: What is Kotlin StateFlow", tts.lastSpokenText)

        collectJob.cancel()
    }

    @Test
    fun `continuous mode re-opens microphone after TTS finishes and backgrounding stops it`() = runTest(testDispatcher) {
        val (vm, recognizer, tts) = createHarness(
            backgroundScope,
            prefs = JarvisPreferences(defaultVoiceMode = VoiceInteractionMode.CONTINUOUS, pushToTalkMode = false)
        )
        val collectJob = launch(testDispatcher) { vm.uiState.collect() }

        vm.startListening()
        assertEquals(1, recognizer.startCount)
        recognizer.emitFinal("How does solar energy work?")
        assertEquals(VoiceSessionState.SPEAKING, vm.uiState.value.sessionState)

        tts.finishSpeaking()
        advanceTimeBy(500L)
        assertEquals(2, recognizer.startCount)
        assertEquals(VoiceSessionState.LISTENING, vm.uiState.value.sessionState)

        // Backgrounding immediately releases mic and returns to IDLE
        vm.onForegroundChanged(false)
        assertTrue(recognizer.cancelCount >= 1)
        assertEquals(VoiceSessionState.IDLE, vm.uiState.value.sessionState)

        collectJob.cancel()
    }

    @Test
    fun `duplicate Gemini submissions are blocked while in flight`() = runTest(testDispatcher) {
        val slowChatRepo = FakeChatRepo(delayMillis = 1_000L)
        val (vm, _, _) = createHarness(backgroundScope, chatRepo = slowChatRepo)
        val collectJob = launch(testDispatcher) { vm.uiState.collect() }

        vm.submitManualPrompt("First query")
        vm.submitManualPrompt("Duplicate query")

        advanceTimeBy(1_100L)
        assertEquals(1, slowChatRepo.sendCount)

        collectJob.cancel()
    }

    @Test
    fun `mute, pause, resume, repeat, and errors behave accurately`() = runTest(testDispatcher) {
        val (vm, recognizer, tts) = createHarness(backgroundScope)
        val collectJob = launch(testDispatcher) { vm.uiState.collect() }

        vm.startListening()
        recognizer.emitFinal("Tell me about Mars")
        assertEquals(VoiceSessionState.SPEAKING, vm.uiState.value.sessionState)

        vm.pauseSpeaking()
        assertEquals(1, tts.pauseCount)
        assertEquals(TtsPlaybackState.PAUSED, vm.uiState.value.ttsPlaybackState)

        vm.resumeSpeaking()
        assertEquals(1, tts.resumeCount)
        assertEquals(VoiceSessionState.SPEAKING, vm.uiState.value.sessionState)

        vm.toggleMute()
        assertTrue(vm.uiState.value.preferences.voiceMuted)
        assertTrue(tts.stopCount >= 1)

        vm.toggleMute()
        assertFalse(vm.uiState.value.preferences.voiceMuted)

        vm.repeatLastAnswer()
        assertEquals(2, tts.speakCallCount)

        // Speech error transitions cleanly to ERROR and dismisses back to IDLE
        vm.startListening()
        recognizer.emitError(VoiceError.NoSpeechDetected)
        assertEquals(VoiceSessionState.ERROR, vm.uiState.value.sessionState)
        assertTrue(vm.uiState.value.activeError is VoiceError.NoSpeechDetected)

        vm.dismissError()
        assertNull(vm.uiState.value.activeError)
        assertEquals(VoiceSessionState.IDLE, vm.uiState.value.sessionState)

        collectJob.cancel()
    }

    @Test
    fun `voice command clear conversation requires spoken confirmation before clearing`() = runTest(testDispatcher) {
        val chatRepo = FakeChatRepo()
        val (vm, recognizer, _) = createHarness(backgroundScope, chatRepo = chatRepo)
        val collectJob = launch(testDispatcher) { vm.uiState.collect() }

        vm.submitManualPrompt("Hello Gemini")
        assertEquals(2, vm.uiState.value.messages.size)

        vm.startListening()
        recognizer.emitFinal("Clear conversation")
        assertTrue(vm.uiState.value.pendingConfirmationPrompt != null)
        assertEquals(2, vm.uiState.value.messages.size)

        vm.startListening()
        recognizer.emitFinal("Yes confirm")
        assertNull(vm.uiState.value.pendingConfirmationPrompt)
        assertTrue(vm.uiState.value.messages.isEmpty())

        collectJob.cancel()
    }

    @Test
    fun `tts text sanitizer strips markdown and splits long sentences into chunks`() {
        val raw = "**JARVIS**: Here is `code` and [link](https://example.com).\n```kotlin\nval x = 1\n```\nSecond sentence! Third question?"
        val clean = com.jarvis.assistant.voice.TextToSpeechManager.stripMarkdownForSpeech(raw)
        assertFalse(clean.contains("**"))
        assertFalse(clean.contains("```"))
        assertTrue(clean.contains("JARVIS: Here is code and link."))
        val chunks = com.jarvis.assistant.voice.TextToSpeechManager.splitIntoSpeakableChunks(clean, maxChunkChars = 50)
        assertTrue(chunks.size >= 2)
        assertTrue(chunks.all { it.length <= 50 })
    }
}

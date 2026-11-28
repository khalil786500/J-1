package com.jarvis.assistant

import com.jarvis.assistant.data.repository.SecureApiKeyRepository
import com.jarvis.assistant.domain.model.ApiConnectionDiagnostics
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.AssistantStatus
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.ConnectionState
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.StoredApiKeyMeta
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.MemoryRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.ui.chat.ChatViewModel
import com.jarvis.assistant.ui.settings.ApiKeySettingsViewModel
import com.jarvis.assistant.ui.settings.SettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelUnitTests {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class InMemoryMultiApiKeyRepository(initialKey: String? = null) : ApiKeyRepository {
        private data class Entry(val id: String, val label: String, val key: String, val active: Boolean)
        private val entries = MutableStateFlow(
            if (initialKey == null) emptyList()
            else listOf(Entry("k1", "Primary Key", initialKey, true))
        )
        override val diagnostics = MutableStateFlow(ApiConnectionDiagnostics())
        override val storedKeys: Flow<List<StoredApiKeyMeta>> = entries.map { list ->
            list.map {
                StoredApiKeyMeta(
                    id = it.id,
                    label = it.label,
                    maskedPreview = SecureApiKeyRepository.maskKeyForDisplay(it.key),
                    createdAtMillis = 0L,
                    isActive = it.active
                )
            }
        }
        override val hasApiKey: Flow<Boolean> = entries.map { it.isNotEmpty() }
        override val maskedApiKey: Flow<String?> = entries.map { list ->
            list.firstOrNull { it.active }?.let { SecureApiKeyRepository.maskKeyForDisplay(it.key) }
        }

        override suspend fun saveApiKey(rawKey: String, label: String): Result<Unit> {
            val trimmed = rawKey.trim()
            if (trimmed.isEmpty()) return Result.failure(IllegalArgumentException("Empty"))
            val updated = entries.value.map { it.copy(active = false) } +
                Entry(UUID.randomUUID().toString(), label, trimmed, true)
            entries.value = updated
            return Result.success(Unit)
        }

        override suspend fun updateApiKey(keyId: String, newRawKey: String?, newLabel: String?): Result<Unit> {
            entries.value = entries.value.map { e ->
                if (e.id == keyId) {
                    e.copy(
                        key = newRawKey?.trim() ?: e.key,
                        label = newLabel?.trim() ?: e.label
                    )
                } else e
            }
            return Result.success(Unit)
        }

        override suspend fun setActiveKey(keyId: String) {
            entries.value = entries.value.map { it.copy(active = it.id == keyId) }
        }

        override suspend fun getApiKey(): String? = entries.value.firstOrNull { it.active }?.key

        override suspend fun deleteApiKey(keyId: String?) {
            val target = keyId ?: entries.value.firstOrNull { it.active }?.id ?: return
            val remaining = entries.value.filterNot { it.id == target }
            entries.value = if (remaining.isNotEmpty() && remaining.none { it.active }) {
                remaining.mapIndexed { idx, e -> e.copy(active = idx == 0) }
            } else remaining
        }

        override suspend fun deleteAllKeys() {
            entries.value = emptyList()
        }

        override suspend fun testActiveConnection(modelId: String, timeoutSeconds: Int): Result<String> {
            diagnostics.value = ApiConnectionDiagnostics(ConnectionState.CONNECTED, "Connected · $modelId")
            return Result.success(modelId)
        }

        override fun recordUsage(promptTokens: Int?, candidateTokens: Int?, totalTokens: Int?) {}
        override fun recordError(errorMessage: String) {}
    }

    private class InMemoryPreferencesRepo : UserPreferencesRepository {
        private val state = MutableStateFlow(JarvisPreferences())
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

    private class InMemoryMemoryRepo : MemoryRepository {
        private val items = MutableStateFlow<List<MemoryItem>>(emptyList())
        override val memoryItems: Flow<List<MemoryItem>> = items
        override suspend fun addMemoryItem(
            category: String,
            content: String,
            sensitiveApproved: Boolean,
            source: String
        ): Result<Unit> {
            items.value = items.value + MemoryItem(category = category, content = content, isSensitiveApproved = sensitiveApproved, source = source)
            return Result.success(Unit)
        }
        override suspend fun updateMemoryItem(
            id: String,
            category: String,
            content: String,
            sensitiveApproved: Boolean
        ): Result<Unit> {
            items.value = items.value.map {
                if (it.id == id) it.copy(category = category, content = content, isSensitiveApproved = sensitiveApproved) else it
            }
            return Result.success(Unit)
        }
        override suspend fun deleteMemoryItem(id: String) {
            items.value = items.value.filterNot { it.id == id }
        }
        override suspend fun clearAllMemory() {
            items.value = emptyList()
        }
        override suspend fun getAllMemorySnapshot(): List<MemoryItem> = items.value
        override suspend fun exportMemoryJson(): String = "{}"
        override suspend fun importMemoryJson(json: String): Result<Int> = Result.success(0)
    }

    private class InMemoryChatRepository : ChatRepository {
        private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
        override val conversations: Flow<List<Conversation>> = MutableStateFlow(emptyList())
        override val activeConversationId: StateFlow<String?> = MutableStateFlow("conv-1")
        override val messages: StateFlow<List<ChatMessage>> = _messages
        override val streamingPartialReply: StateFlow<String?> = MutableStateFlow(null)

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
        override suspend fun deleteMessage(messageId: String) {
            _messages.value = _messages.value.filterNot { it.id == messageId }
        }
        override suspend fun clearCurrentConversation() {
            _messages.value = emptyList()
        }
        override suspend fun clearAllConversations() {
            _messages.value = emptyList()
        }
        override suspend fun sendMessage(rawUserMessage: String): ChatResult {
            val trimmed = rawUserMessage.trim()
            if (trimmed.isEmpty()) return ChatResult.Failure(ApiError.EmptyMessage)
            val reply = ChatMessage(role = MessageRole.ASSISTANT, content = "Reply to: $trimmed")
            _messages.value = _messages.value + ChatMessage(role = MessageRole.USER, content = trimmed) + reply
            return ChatResult.Success(reply)
        }
        override suspend fun retryLastMessage(): ChatResult = sendMessage("Retry")
        override suspend fun regenerateLastResponse(): ChatResult = sendMessage("Regenerate")
        override fun stopActiveGeneration() {}
        override suspend fun generateConversationSummary(conversationId: String): Result<String> = Result.success("Summary")
        override suspend fun exportConversationAsMarkdown(conversationId: String): String = ""
        override suspend fun exportAllConversationsJson(): String = "{}"
        override suspend fun importConversationsJson(json: String): Result<Int> = Result.success(0)
    }

    @Test
    fun `multi-key api settings viewModel saves, switches, updates, tests, and deletes keys`() = runTest {
        val keyRepo = InMemoryMultiApiKeyRepository()
        val prefsRepo = InMemoryPreferencesRepo()
        val viewModel = ApiKeySettingsViewModel(keyRepo, prefsRepo)
        val collectJob = launch(testDispatcher) { viewModel.uiState.collect() }

        assertFalse(viewModel.uiState.value.hasStoredKey)

        viewModel.saveOrUpdateApiKey("Empty", "Saved", "Updated")
        assertEquals("Empty", viewModel.uiState.value.validationError)

        viewModel.onLabelChanged("Personal")
        viewModel.onApiKeyInputChanged("AIzaFirstKey9999")
        viewModel.saveOrUpdateApiKey("Empty", "Saved", "Updated")
        assertTrue(viewModel.uiState.value.hasStoredKey)
        assertEquals(1, viewModel.uiState.value.storedKeys.size)

        viewModel.onLabelChanged("Work")
        viewModel.onApiKeyInputChanged("AIzaSecondKey8888")
        viewModel.saveOrUpdateApiKey("Empty", "Saved", "Updated")
        assertEquals(2, viewModel.uiState.value.storedKeys.size)
        assertEquals("AIza••••••••8888", viewModel.uiState.value.maskedActiveKey)

        val firstKey = viewModel.uiState.value.storedKeys.first()
        viewModel.selectActiveKey(firstKey.id)
        assertEquals("AIza••••••••9999", viewModel.uiState.value.maskedActiveKey)

        viewModel.testActiveConnection()
        assertEquals(ConnectionState.CONNECTED, viewModel.uiState.value.diagnostics.state)

        viewModel.requestDeleteKey(firstKey.id)
        viewModel.confirmDeleteKey("Deleted")
        assertEquals(1, viewModel.uiState.value.storedKeys.size)

        val lastKey = viewModel.uiState.value.storedKeys.first()
        viewModel.requestDeleteKey(lastKey.id)
        viewModel.confirmDeleteKey("Deleted")
        assertFalse(viewModel.uiState.value.hasStoredKey)
        assertNull(viewModel.uiState.value.maskedActiveKey)

        collectJob.cancel()
    }

    @Test
    fun `chat viewModel respects assistant enabled toggle, sends message, and clears conversation`() = runTest {
        val keyRepo = InMemoryMultiApiKeyRepository()
        val prefsRepo = InMemoryPreferencesRepo()
        val chatRepo = InMemoryChatRepository()
        val viewModel = ChatViewModel(chatRepo, keyRepo, prefsRepo)
        val collectJob = launch(testDispatcher) { viewModel.uiState.collect() }

        assertEquals(AssistantStatus.IDLE_NO_KEY, viewModel.uiState.value.status)

        keyRepo.saveApiKey("AIzaValidKey1234", "Primary")
        assertEquals(AssistantStatus.READY, viewModel.uiState.value.status)

        prefsRepo.update { it.copy(aiAssistantEnabled = false) }
        assertEquals(AssistantStatus.DISABLED, viewModel.uiState.value.status)
        assertFalse(viewModel.uiState.value.canSend)

        prefsRepo.update { it.copy(aiAssistantEnabled = true) }
        viewModel.onInputChanged("Hello JARVIS")
        assertTrue(viewModel.uiState.value.canSend)
        viewModel.sendMessage()
        assertEquals(2, viewModel.uiState.value.messages.size)

        viewModel.requestClearConversation()
        assertTrue(viewModel.uiState.value.showClearConfirmation)
        viewModel.confirmClearConversation()
        assertTrue(viewModel.uiState.value.messages.isEmpty())

        collectJob.cancel()
    }

    @Test
    fun `settings viewModel manages memory items and resets preferences`() = runTest {
        val prefsRepo = InMemoryPreferencesRepo()
        val keyRepo = InMemoryMultiApiKeyRepository("AIzaKey12345678")
        val chatRepo = InMemoryChatRepository()
        val memoryRepo = InMemoryMemoryRepo()
        val settingsVm = SettingsViewModel(prefsRepo, keyRepo, chatRepo, memoryRepo)
        val collectJob = launch(testDispatcher) { settingsVm.uiState.collect() }

        settingsVm.updateAssistantName("FRIDAY")
        assertEquals("FRIDAY", settingsVm.uiState.value.preferences.assistantName)

        settingsVm.addMemoryItem("Preference", "Reply concisely")
        assertEquals(1, settingsVm.uiState.value.memoryItems.size)

        settingsVm.resetAllPreferences()
        assertEquals("J.A.R.V.I.S.", settingsVm.uiState.value.preferences.assistantName)

        settingsVm.clearSensitiveData()
        assertTrue(settingsVm.uiState.value.memoryItems.isEmpty())
        assertFalse(settingsVm.uiState.value.hasApiKey)

        collectJob.cancel()
    }
}

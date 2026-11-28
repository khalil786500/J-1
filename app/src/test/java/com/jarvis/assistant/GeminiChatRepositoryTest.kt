package com.jarvis.assistant

import com.jarvis.assistant.data.local.db.ConversationDao
import com.jarvis.assistant.data.local.db.ConversationEntity
import com.jarvis.assistant.data.local.db.ConversationWithCountRow
import com.jarvis.assistant.data.local.db.MessageEntity
import com.jarvis.assistant.data.remote.GeminiHttpException
import com.jarvis.assistant.data.remote.JarvisSystemPromptProvider
import com.jarvis.assistant.data.remote.NetworkModule
import com.jarvis.assistant.data.repository.GeminiChatRepository
import com.jarvis.assistant.data.repository.NetworkChecker
import com.jarvis.assistant.data.repository.SecureApiKeyRepository
import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.GatewayResponse
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.AiLanguagePreference
import com.jarvis.assistant.domain.model.ApiConnectionDiagnostics
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.PersonalityPreset
import com.jarvis.assistant.domain.model.StoredApiKeyMeta
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.MemoryRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

@OptIn(ExperimentalCoroutinesApi::class)
class GeminiChatRepositoryTest {

    private class FakeConversationDao : ConversationDao {
        private val conversationsFlow = MutableStateFlow<List<ConversationEntity>>(emptyList())
        private val messagesFlow = MutableStateFlow<List<MessageEntity>>(emptyList())

        override fun observeConversations(): Flow<List<ConversationWithCountRow>> =
            conversationsFlow.map { convs ->
                convs.sortedByDescending { it.updatedAtMillis }.map { conv ->
                    ConversationWithCountRow(
                        id = conv.id,
                        title = conv.title,
                        createdAtMillis = conv.createdAtMillis,
                        updatedAtMillis = conv.updatedAtMillis,
                        messageCount = messagesFlow.value.count { it.conversationId == conv.id },
                        folderName = conv.folderName,
                        isPinned = conv.isPinned,
                        summary = conv.summary
                    )
                }
            }

        override suspend fun getAllConversationsOnce(): List<ConversationEntity> =
            conversationsFlow.value.sortedByDescending { it.updatedAtMillis }

        override suspend fun getConversationById(id: String): ConversationEntity? =
            conversationsFlow.value.firstOrNull { it.id == id }

        override suspend fun searchConversationsAndMessages(query: String): List<ConversationWithCountRow> =
            conversationsFlow.value.filter { conv ->
                conv.title.contains(query, ignoreCase = true) ||
                    conv.summary.contains(query, ignoreCase = true) ||
                    conv.folderName.contains(query, ignoreCase = true) ||
                    messagesFlow.value.any { it.conversationId == conv.id && it.content.contains(query, ignoreCase = true) }
            }.map { conv ->
                ConversationWithCountRow(
                    id = conv.id,
                    title = conv.title,
                    createdAtMillis = conv.createdAtMillis,
                    updatedAtMillis = conv.updatedAtMillis,
                    messageCount = messagesFlow.value.count { it.conversationId == conv.id },
                    folderName = conv.folderName,
                    isPinned = conv.isPinned,
                    summary = conv.summary
                )
            }

        override suspend fun upsertConversation(conversation: ConversationEntity) {
            conversationsFlow.value = conversationsFlow.value.filterNot { it.id == conversation.id } + conversation
        }

        override suspend fun renameConversation(id: String, newTitle: String, updatedAt: Long) {
            conversationsFlow.value = conversationsFlow.value.map {
                if (it.id == id) it.copy(title = newTitle, updatedAtMillis = updatedAt) else it
            }
        }

        override suspend fun updateConversationPinned(id: String, pinned: Boolean, updatedAt: Long) {
            conversationsFlow.value = conversationsFlow.value.map {
                if (it.id == id) it.copy(isPinned = pinned, updatedAtMillis = updatedAt) else it
            }
        }

        override suspend fun updateConversationFolder(id: String, folderName: String, updatedAt: Long) {
            conversationsFlow.value = conversationsFlow.value.map {
                if (it.id == id) it.copy(folderName = folderName, updatedAtMillis = updatedAt) else it
            }
        }

        override suspend fun updateConversationSummary(id: String, summary: String, updatedAt: Long) {
            conversationsFlow.value = conversationsFlow.value.map {
                if (it.id == id) it.copy(summary = summary, updatedAtMillis = updatedAt) else it
            }
        }

        override suspend fun touchConversation(id: String, updatedAt: Long) {
            conversationsFlow.value = conversationsFlow.value.map {
                if (it.id == id) it.copy(updatedAtMillis = updatedAt) else it
            }
        }

        override suspend fun deleteConversationById(id: String) {
            conversationsFlow.value = conversationsFlow.value.filterNot { it.id == id }
            messagesFlow.value = messagesFlow.value.filterNot { it.conversationId == id }
        }

        override suspend fun deleteAllConversations() {
            conversationsFlow.value = emptyList()
            messagesFlow.value = emptyList()
        }

        override fun observeMessagesForConversation(conversationId: String): Flow<List<MessageEntity>> =
            messagesFlow.map { list ->
                list.filter { it.conversationId == conversationId }.sortedBy { it.timestampMillis }
            }

        override suspend fun getMessagesForConversationOnce(conversationId: String): List<MessageEntity> =
            messagesFlow.value.filter { it.conversationId == conversationId }.sortedBy { it.timestampMillis }

        override suspend fun insertMessage(message: MessageEntity) {
            messagesFlow.value = messagesFlow.value.filterNot { it.id == message.id } + message
        }

        override suspend fun insertMessages(messages: List<MessageEntity>) {
            val ids = messages.map { it.id }.toSet()
            messagesFlow.value = messagesFlow.value.filterNot { it.id in ids } + messages
        }

        override suspend fun updateMessageContent(messageId: String, newContent: String) {
            messagesFlow.value = messagesFlow.value.map {
                if (it.id == messageId) it.copy(content = newContent) else it
            }
        }

        override suspend fun getMessageById(messageId: String): MessageEntity? =
            messagesFlow.value.firstOrNull { it.id == messageId }

        override suspend fun deleteMessageById(messageId: String) {
            messagesFlow.value = messagesFlow.value.filterNot { it.id == messageId }
        }

        override suspend fun clearMessagesForConversation(conversationId: String) {
            messagesFlow.value = messagesFlow.value.filterNot { it.conversationId == conversationId }
        }
    }

    private class FakePreferencesRepository(
        initial: JarvisPreferences = JarvisPreferences(streamingEnabled = false, retryFailedRequests = false)
    ) : UserPreferencesRepository {
        private val flow = MutableStateFlow(initial)
        override val preferences: Flow<JarvisPreferences> = flow
        override suspend fun getCurrentPreferences(): JarvisPreferences = flow.value
        override suspend fun update(transform: (JarvisPreferences) -> JarvisPreferences) {
            flow.value = transform(flow.value).sanitized()
        }
        override suspend fun resetToDefaults() {
            flow.value = JarvisPreferences()
        }
        override suspend fun exportPreferencesJson(): String = "{}"
        override suspend fun importPreferencesJson(json: String): Result<Unit> = Result.success(Unit)
    }

    private class FakeMemoryRepository(
        initial: List<MemoryItem> = emptyList()
    ) : MemoryRepository {
        private val flow = MutableStateFlow(initial)
        override val memoryItems: Flow<List<MemoryItem>> = flow
        override suspend fun addMemoryItem(
            category: String,
            content: String,
            sensitiveApproved: Boolean,
            source: String
        ): Result<Unit> {
            flow.value = flow.value + MemoryItem(category = category, content = content, isSensitiveApproved = sensitiveApproved, source = source)
            return Result.success(Unit)
        }
        override suspend fun updateMemoryItem(
            id: String,
            category: String,
            content: String,
            sensitiveApproved: Boolean
        ): Result<Unit> {
            flow.value = flow.value.map {
                if (it.id == id) it.copy(category = category, content = content, isSensitiveApproved = sensitiveApproved) else it
            }
            return Result.success(Unit)
        }
        override suspend fun deleteMemoryItem(id: String) {
            flow.value = flow.value.filterNot { it.id == id }
        }
        override suspend fun clearAllMemory() {
            flow.value = emptyList()
        }
        override suspend fun getAllMemorySnapshot(): List<MemoryItem> = flow.value
        override suspend fun exportMemoryJson(): String = "{}"
        override suspend fun importMemoryJson(json: String): Result<Int> = Result.success(0)
    }

    private class FakeApiKeyRepository(initialKey: String? = "AIzaTestKey123456") : ApiKeyRepository {
        private val keyState = MutableStateFlow(initialKey)
        override val diagnostics: StateFlow<ApiConnectionDiagnostics> =
            MutableStateFlow(ApiConnectionDiagnostics())
        override val storedKeys: Flow<List<StoredApiKeyMeta>> = keyState.map { key ->
            if (key == null) emptyList() else listOf(
                StoredApiKeyMeta("1", "Primary", SecureApiKeyRepository.maskKeyForDisplay(key), 0L, true)
            )
        }
        override val hasApiKey: Flow<Boolean> = keyState.map { !it.isNullOrBlank() }
        override val maskedApiKey: Flow<String?> = keyState.map {
            it?.let { SecureApiKeyRepository.maskKeyForDisplay(it) }
        }
        override suspend fun saveApiKey(rawKey: String, label: String): Result<Unit> {
            keyState.value = rawKey.trim()
            return Result.success(Unit)
        }
        override suspend fun updateApiKey(keyId: String, newRawKey: String?, newLabel: String?): Result<Unit> =
            Result.success(Unit)
        override suspend fun setActiveKey(keyId: String) {}
        override suspend fun getApiKey(): String? = keyState.value
        override suspend fun deleteApiKey(keyId: String?) {
            keyState.value = null
        }
        override suspend fun deleteAllKeys() {
            keyState.value = null
        }
        override suspend fun testActiveConnection(modelId: String, timeoutSeconds: Int): Result<String> =
            Result.success(modelId)
        override fun recordUsage(promptTokens: Int?, candidateTokens: Int?, totalTokens: Int?) {}
        override fun recordError(errorMessage: String) {}
    }

    private class FakeLlmGateway(
        var nextAction: (List<ChatMessage>, String) -> String = { _, _ -> "Systems online, sir." }
    ) : LlmGateway {
        override val providerId: String = "fake-gateway"
        var lastSystemInstruction: String = ""

        override suspend fun generateReply(
            history: List<ChatMessage>,
            systemInstruction: String,
            apiKey: String?,
            config: AiRequestConfig
        ): GatewayResponse {
            lastSystemInstruction = systemInstruction
            return GatewayResponse(text = nextAction(history, systemInstruction))
        }

        override fun streamReply(
            history: List<ChatMessage>,
            systemInstruction: String,
            apiKey: String?,
            config: AiRequestConfig
        ): Flow<String> = flow {
            lastSystemInstruction = systemInstruction
            emit(nextAction(history, systemInstruction))
        }

        override suspend fun testConnection(modelId: String, apiKey: String?, timeoutSeconds: Int): Result<String> =
            Result.success(modelId)
    }

    private class FakeNetworkChecker(var online: Boolean = true) : NetworkChecker {
        override fun isOnline(): Boolean = online
    }

    private fun buildRepo(
        gateway: LlmGateway = FakeLlmGateway(),
        keyRepo: ApiKeyRepository = FakeApiKeyRepository(),
        prefsRepo: UserPreferencesRepository = FakePreferencesRepository(),
        memoryRepo: MemoryRepository = FakeMemoryRepository(),
        network: NetworkChecker = FakeNetworkChecker()
    ) = GeminiChatRepository(
        conversationDao = FakeConversationDao(),
        llmGateway = gateway,
        apiKeyRepository = keyRepo,
        preferencesRepository = prefsRepo,
        memoryRepository = memoryRepo,
        systemPromptProvider = JarvisSystemPromptProvider(),
        networkChecker = network,
        notificationHelper = null,
        moshi = NetworkModule.createMoshi(),
        ioDispatcher = UnconfinedTestDispatcher()
    )

    @Test
    fun `empty message returns EmptyMessage failure without mutating history`() = runTest {
        val repo = buildRepo()
        val result = repo.sendMessage("   ")
        assertTrue(result is ChatResult.Failure)
        assertEquals(ApiError.EmptyMessage, (result as ChatResult.Failure).error)
        assertTrue(repo.messages.value.isEmpty())
    }

    @Test
    fun `missing api key returns MissingApiKey failure`() = runTest {
        val repo = buildRepo(keyRepo = FakeApiKeyRepository(initialKey = null))
        val result = repo.sendMessage("Hello JARVIS")
        assertTrue(result is ChatResult.Failure)
        assertEquals(ApiError.MissingApiKey, (result as ChatResult.Failure).error)
    }

    @Test
    fun `offline state returns NetworkUnavailable and allows retry`() = runTest {
        val network = FakeNetworkChecker(online = false)
        val repo = buildRepo(network = network)

        val firstAttempt = repo.sendMessage("Status report")
        assertTrue(firstAttempt is ChatResult.Failure)
        assertEquals(ApiError.NetworkUnavailable, (firstAttempt as ChatResult.Failure).error)
        assertEquals(1, repo.messages.value.size)

        network.online = true
        val retryAttempt = repo.retryLastMessage()
        assertTrue(retryAttempt is ChatResult.Success)
        assertEquals(2, repo.messages.value.size)
        assertEquals(MessageRole.ASSISTANT, repo.messages.value.last().role)
    }

    @Test
    fun `http 401 and 429 and timeouts map to typed ApiErrors`() = runTest {
        val gateway = FakeLlmGateway()
        val repo = buildRepo(gateway = gateway)

        gateway.nextAction = { _, _ -> throw GeminiHttpException(401, "UNAUTHENTICATED", "Invalid key") }
        val authResult = repo.sendMessage("Test 1") as ChatResult.Failure
        assertTrue(authResult.error is ApiError.InvalidApiKey)

        gateway.nextAction = { _, _ -> throw GeminiHttpException(429, "RESOURCE_EXHAUSTED", "Quota exceeded") }
        val rateResult = repo.sendMessage("Test 2") as ChatResult.Failure
        assertTrue(rateResult.error is ApiError.RateLimited)

        gateway.nextAction = { _, _ -> throw SocketTimeoutException("Timed out") }
        val timeoutResult = repo.sendMessage("Test 3") as ChatResult.Failure
        assertEquals(ApiError.Timeout, timeoutResult.error)
    }

    @Test
    fun `memory items and Urdu language preference inject into separated systemInstruction`() = runTest {
        val gateway = FakeLlmGateway()
        val prefsRepo = FakePreferencesRepository(
            JarvisPreferences(
                streamingEnabled = false,
                defaultAiLanguage = AiLanguagePreference.URDU,
                personalityPreset = PersonalityPreset.INTELLIGENT_TECHNICAL,
                memoryEnabled = true
            )
        )
        val memoryRepo = FakeMemoryRepository(
            listOf(MemoryItem(category = "Preference", content = "Use Kotlin examples"))
        )
        val repo = buildRepo(gateway = gateway, prefsRepo = prefsRepo, memoryRepo = memoryRepo)

        val result = repo.sendMessage("السلام علیکم")
        assertTrue(result is ChatResult.Success)
        assertTrue(gateway.lastSystemInstruction.contains("Urdu"))
        assertTrue(gateway.lastSystemInstruction.contains("Use Kotlin examples"))

        prefsRepo.update { it.copy(memoryEnabled = false) }
        repo.sendMessage("Second prompt")
        assertFalse(gateway.lastSystemInstruction.contains("Use Kotlin examples"))
    }

    @Test
    fun `regenerateLastResponse replaces assistant message and preferences clamp invalid values`() = runTest {
        var count = 0
        val gateway = FakeLlmGateway { _, _ ->
            count++
            "Response #$count"
        }
        val repo = buildRepo(gateway = gateway)
        repo.sendMessage("Tell me a fact")
        assertEquals("Response #1", repo.messages.value.last().content)

        repo.regenerateLastResponse()
        assertEquals("Response #2", repo.messages.value.last().content)
        assertEquals(2, repo.messages.value.size)

        val dirty = JarvisPreferences(
            assistantName = "   ",
            temperature = 9.5f,
            maxOutputTokens = 999999,
            requestTimeoutSeconds = 2,
            selectedModelId = "non-existent-model"
        ).sanitized()
        assertEquals("J.A.R.V.I.S.", dirty.assistantName)
        assertEquals(2.0f, dirty.temperature)
        assertEquals(8192, dirty.maxOutputTokens)
        assertEquals(10, dirty.requestTimeoutSeconds)
        assertEquals("gemini-2.5-flash", dirty.selectedModelId)
    }
}

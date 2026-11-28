package com.jarvis.assistant

import com.jarvis.assistant.data.local.db.ConversationDao
import com.jarvis.assistant.data.local.db.ConversationEntity
import com.jarvis.assistant.data.local.db.ConversationWithCountRow
import com.jarvis.assistant.data.local.db.MemoryDao
import com.jarvis.assistant.data.local.db.MemoryItemEntity
import com.jarvis.assistant.data.local.db.MessageEntity
import com.jarvis.assistant.data.remote.JarvisSystemPromptProvider
import com.jarvis.assistant.data.remote.NetworkModule
import com.jarvis.assistant.data.repository.DuplicateMemoryException
import com.jarvis.assistant.data.repository.FileAssistantRepositoryImpl
import com.jarvis.assistant.data.repository.GeminiChatRepository
import com.jarvis.assistant.data.repository.MemoryManager
import com.jarvis.assistant.data.repository.NetworkChecker
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.data.repository.RoomMemoryRepository
import com.jarvis.assistant.data.repository.SecureApiKeyRepository
import com.jarvis.assistant.data.repository.SensitiveMemoryConsentRequiredException
import com.jarvis.assistant.data.repository.TaskManager
import com.jarvis.assistant.data.repository.WebSearchRepositoryImpl
import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.GatewayResponse
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.ApiConnectionDiagnostics
import com.jarvis.assistant.domain.model.AssistantTask
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.StoredApiKeyMeta
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.domain.model.WebSearchCredentialsMeta
import com.jarvis.assistant.domain.model.WebSearchProvider
import com.jarvis.assistant.domain.model.WebSearchResponse
import com.jarvis.assistant.domain.model.WebSearchResultItem
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.MemoryRepository
import com.jarvis.assistant.domain.repository.TaskRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.domain.repository.WebSearchCredentialsRepository
import com.jarvis.assistant.domain.util.LanguageDetector
import com.jarvis.assistant.voice.VoiceCommandAction
import com.jarvis.assistant.voice.VoiceCommandRouter
import com.jarvis.assistant.voice.VoiceRouteResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class Episode4FeatureUnitTests {

    private val moshi = NetworkModule.createMoshi()
    private val testDispatcher = UnconfinedTestDispatcher()

    // --- Fakes ---

    private class FakeMemoryDao : MemoryDao {
        private val items = MutableStateFlow<List<MemoryItemEntity>>(emptyList())
        override fun observeMemoryItems(): Flow<List<MemoryItemEntity>> = items
        override suspend fun getAllMemoryItemsOnce(): List<MemoryItemEntity> = items.value
        override suspend fun insertMemoryItem(item: MemoryItemEntity) {
            items.value = items.value.filterNot { it.id == item.id } + item
        }
        override suspend fun updateMemoryItem(
            id: String,
            category: String,
            content: String,
            updatedAt: Long,
            sensitiveApproved: Boolean
        ) {
            items.value = items.value.map {
                if (it.id == id) {
                    it.copy(
                        category = category,
                        content = content,
                        updatedAtMillis = updatedAt,
                        isSensitiveApproved = sensitiveApproved
                    )
                } else it
            }
        }
        override suspend fun deleteMemoryItemById(id: String) {
            items.value = items.value.filterNot { it.id == id }
        }
        override suspend fun clearAllMemory() {
            items.value = emptyList()
        }
    }

    private class FakeConversationDao : ConversationDao {
        private val conversationsFlow = MutableStateFlow<List<ConversationEntity>>(emptyList())
        private val messagesFlow = MutableStateFlow<List<MessageEntity>>(emptyList())

        override fun observeConversations(): Flow<List<ConversationWithCountRow>> =
            conversationsFlow.map { convs ->
                convs.sortedWith(
                    compareByDescending<ConversationEntity> { it.isPinned }.thenByDescending { it.updatedAtMillis }
                ).map { conv ->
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

        override suspend fun getAllConversationsOnce(): List<ConversationEntity> = conversationsFlow.value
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
            messagesFlow.map { list -> list.filter { it.conversationId == conversationId }.sortedBy { it.timestampMillis } }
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

    private class FakeApiKeyRepo(initialKey: String? = "AIzaUnitTestKey999") : ApiKeyRepository {
        private val key = MutableStateFlow(initialKey)
        override val diagnostics: StateFlow<ApiConnectionDiagnostics> = MutableStateFlow(ApiConnectionDiagnostics())
        override val storedKeys: Flow<List<StoredApiKeyMeta>> = MutableStateFlow(emptyList())
        override val hasApiKey: Flow<Boolean> = key.map { !it.isNullOrBlank() }
        override val maskedApiKey: Flow<String?> = key.map { it?.let(SecureApiKeyRepository::maskKeyForDisplay) }
        override suspend fun saveApiKey(rawKey: String, label: String): Result<Unit> {
            key.value = rawKey
            return Result.success(Unit)
        }
        override suspend fun updateApiKey(keyId: String, newRawKey: String?, newLabel: String?): Result<Unit> = Result.success(Unit)
        override suspend fun setActiveKey(keyId: String) {}
        override suspend fun getApiKey(): String? = key.value
        override suspend fun deleteApiKey(keyId: String?) { key.value = null }
        override suspend fun deleteAllKeys() { key.value = null }
        override suspend fun testActiveConnection(modelId: String, timeoutSeconds: Int): Result<String> = Result.success(modelId)
        override fun recordUsage(promptTokens: Int?, candidateTokens: Int?, totalTokens: Int?) {}
        override fun recordError(errorMessage: String) {}
    }

    private class FakeLlmGateway(
        var replyAction: (List<ChatMessage>, String) -> String = { history, _ ->
            "Reply to ${history.lastOrNull()?.content.orEmpty()}"
        }
    ) : LlmGateway {
        override val providerId: String = "fake-gateway"
        var lastSystemInstruction: String = ""
        var lastPromptText: String = ""

        override suspend fun generateReply(
            history: List<ChatMessage>,
            systemInstruction: String,
            apiKey: String?,
            config: AiRequestConfig
        ): GatewayResponse {
            lastSystemInstruction = systemInstruction
            lastPromptText = history.lastOrNull()?.content.orEmpty()
            return GatewayResponse(text = replyAction(history, systemInstruction))
        }

        override fun streamReply(
            history: List<ChatMessage>,
            systemInstruction: String,
            apiKey: String?,
            config: AiRequestConfig
        ): Flow<String> = flow {
            lastSystemInstruction = systemInstruction
            lastPromptText = history.lastOrNull()?.content.orEmpty()
            emit(replyAction(history, systemInstruction))
        }

        override suspend fun testConnection(modelId: String, apiKey: String?, timeoutSeconds: Int): Result<String> =
            Result.success(modelId)
    }

    private class FakeNetworkChecker(var online: Boolean = true) : NetworkChecker {
        override fun isOnline(): Boolean = online
    }

    private class FakeTaskRepository : TaskRepository {
        private val flow = MutableStateFlow<List<AssistantTask>>(emptyList())
        override val tasks: Flow<List<AssistantTask>> = flow

        override suspend fun createTask(
            title: String,
            description: String,
            priority: TaskPriority,
            category: String,
            dueAtMillis: Long?,
            reminderId: String?
        ): Result<AssistantTask> {
            val clean = title.trim()
            if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Empty title"))
            val task = AssistantTask(
                id = UUID.randomUUID().toString(),
                title = clean,
                description = description,
                priority = priority,
                category = category,
                dueAtMillis = dueAtMillis,
                reminderId = reminderId
            )
            flow.value = flow.value + task
            return Result.success(task)
        }

        override suspend fun updateTask(task: AssistantTask): Result<Unit> {
            flow.value = flow.value.map { if (it.id == task.id) task else it }
            return Result.success(Unit)
        }

        override suspend fun setTaskCompleted(taskId: String, completed: Boolean): Result<Unit> {
            flow.value = flow.value.map {
                if (it.id == taskId) {
                    it.copy(isCompleted = completed, completedAtMillis = if (completed) System.currentTimeMillis() else null)
                } else it
            }
            return Result.success(Unit)
        }

        override suspend fun linkReminder(taskId: String, reminderId: String?) {
            flow.value = flow.value.map { if (it.id == taskId) it.copy(reminderId = reminderId) else it }
        }

        override suspend fun deleteTask(taskId: String) {
            flow.value = flow.value.filterNot { it.id == taskId }
        }

        override suspend fun clearCompletedTasks() {
            flow.value = flow.value.filterNot { it.isCompleted }
        }

        override suspend fun getTasksSnapshot(): List<AssistantTask> = flow.value
    }

    private class FakeWebSearchCredentialsRepo(
        var googleKey: String? = null,
        var googleCx: String? = null,
        var serperKey: String? = null
    ) : WebSearchCredentialsRepository {
        override val credentialsMeta: Flow<WebSearchCredentialsMeta> =
            MutableStateFlow(WebSearchCredentialsMeta())
        override suspend fun saveGoogleSearchCredentials(apiKey: String, searchEngineCx: String): Result<Unit> {
            googleKey = apiKey
            googleCx = searchEngineCx
            return Result.success(Unit)
        }
        override suspend fun saveSerperApiKey(apiKey: String): Result<Unit> {
            serperKey = apiKey
            return Result.success(Unit)
        }
        override suspend fun getGoogleSearchKey(): String? = googleKey
        override suspend fun getGoogleSearchCx(): String? = googleCx
        override suspend fun getSerperApiKey(): String? = serperKey
        override suspend fun clearAllSearchCredentials() {
            googleKey = null
            googleCx = null
            serperKey = null
        }
    }

    // --- Tests ---

    @Test
    fun `language detector identifies English, Urdu script, Roman Urdu, Hindi, and Arabic`() {
        val en = LanguageDetector.detect("Prepare a sprint retrospective agenda.")
        assertEquals("en", en.code)
        assertFalse(en.isRomanUrdu)

        val ur = LanguageDetector.detect("السلام علیکم آپ کیسے ہیں؟")
        assertEquals("ur", ur.code)
        assertFalse(ur.isRomanUrdu)

        val romanUr = LanguageDetector.detect("Kya haal hai aaj kaam batao")
        assertEquals("ur", romanUr.code)
        assertTrue(romanUr.isRomanUrdu)

        val hi = LanguageDetector.detect("नमस्ते आप कैसे हैं")
        assertEquals("hi", hi.code)

        val ar = LanguageDetector.detect("مرحبا كيف حالك اليوم")
        assertEquals("ar", ar.code)
    }

    @Test
    fun `memory manager prevents duplicates, gates sensitive entries behind consent, edits, and round-trips JSON`() = runTest {
        val repo = RoomMemoryRepository(FakeMemoryDao(), moshi, testDispatcher)
        val manager = MemoryManager(repo)

        assertTrue(manager.saveWithChecks("Preference", "Use concise Kotlin").isSuccess)
        val dupResult = manager.saveWithChecks("Preference", "   use   concise   kotlin ")
        assertTrue(dupResult.isFailure)
        assertTrue(dupResult.exceptionOrNull() is DuplicateMemoryException)

        val sensitiveDenied = manager.saveWithChecks("Note", "My password is secret123", sensitiveApproved = false)
        assertTrue(sensitiveDenied.isFailure)
        assertTrue(sensitiveDenied.exceptionOrNull() is SensitiveMemoryConsentRequiredException)

        val sensitiveAllowed = manager.saveWithChecks("Note", "My password is secret123", sensitiveApproved = true)
        assertTrue(sensitiveAllowed.isSuccess)

        val items = repo.getAllMemorySnapshot()
        assertEquals(2, items.size)

        val firstId = items.first().id
        assertTrue(manager.update(firstId, "Workflow", "Always run unit tests", sensitiveApproved = false).isSuccess)
        assertEquals("Always run unit tests", repo.getAllMemorySnapshot().first { it.id == firstId }.content)

        val exported = manager.exportJson()
        manager.clearAll()
        assertTrue(repo.getAllMemorySnapshot().isEmpty())

        val imported = manager.importJson(exported)
        assertEquals(2, imported.getOrNull())
        assertEquals(2, repo.getAllMemorySnapshot().size)
    }

    @Test
    fun `task manager computes accurate stats and daily summary`() = runTest {
        val taskRepo = FakeTaskRepository()
        val manager = TaskManager(
            taskRepository = taskRepo,
            llmGateway = FakeLlmGateway(),
            apiKeyRepository = FakeApiKeyRepo(),
            preferencesRepository = FakePreferencesRepository(),
            networkChecker = FakeNetworkChecker()
        )
        val now = 1_700_000_000_000L
        val t1 = taskRepo.createTask("Deploy Episode 4", priority = TaskPriority.URGENT, dueAtMillis = now + 3_600_000L).getOrThrow()
        val t2 = taskRepo.createTask("Write docs", priority = TaskPriority.MEDIUM).getOrThrow()
        taskRepo.setTaskCompleted(t2.id, true)

        val snapshot = taskRepo.getTasksSnapshot()
        val stats = manager.computeStats(snapshot, nowMillis = now, timeZone = TimeZone.getTimeZone("UTC"))
        assertEquals(1, stats.totalActive)
        assertEquals(1, stats.totalCompleted)
        assertEquals(1, stats.dueTodayOrOverdue)
        assertEquals(1, stats.urgentCount)

        val summary = manager.buildLocalDailySummary(snapshot, nowMillis = now)
        assertTrue(summary.contains("1 active task(s)"))
        assertTrue(summary.contains(t1.title))
    }

    @Test
    fun `reminder scheduler computes next triggers across ONCE, DAILY, and WEEKLY`() {
        val base = 1_700_000_000_000L
        val utc = "UTC"
        assertNull(ReminderScheduler.computeNextTriggerMillis(base, ReminderRepeat.ONCE, utc, nowMillis = base + 1000L))

        val nextDaily = ReminderScheduler.computeNextTriggerMillis(base, ReminderRepeat.DAILY, utc, nowMillis = base + 1000L)
        assertNotNull(nextDaily)
        assertEquals(base + 86_400_000L, nextDaily)

        val nextWeekly = ReminderScheduler.computeNextTriggerMillis(base, ReminderRepeat.WEEKLY, utc, nowMillis = base + 1000L)
        assertNotNull(nextWeekly)
        assertEquals(base + 7L * 86_400_000L, nextWeekly)
    }

    @Test
    fun `web search parsers handle Wikipedia, Google CSE, Serper JSON, credential errors, and separated synthesis`() = runTest {
        val wikiJson = """
            {"query":{"search":[{"title":"Mars Rover","snippet":"The <span class=\"searchmatch\">Mars</span> rover &amp; lander."}]}}
        """.trimIndent()
        val wikiResults = WebSearchRepositoryImpl.parseWikipediaJson(moshi, wikiJson)
        assertEquals(1, wikiResults.size)
        assertEquals("Mars Rover", wikiResults.first().title)
        assertEquals("The Mars rover & lander.", wikiResults.first().snippet)
        assertEquals("https://en.wikipedia.org/wiki/Mars_Rover", wikiResults.first().url)

        val cseJson = """
            {"items":[{"title":"Android Developers","snippet":"Official docs","link":"https://developer.android.com/guide","displayLink":"developer.android.com"}]}
        """.trimIndent()
        val cseResults = WebSearchRepositoryImpl.parseGoogleCseJson(moshi, cseJson)
        assertEquals(1, cseResults.size)
        assertEquals("developer.android.com", cseResults.first().sourceDomain)

        val serperJson = """
            {"organic":[{"title":"Kotlin Lang","snippet":"Modern language","link":"https://kotlinlang.org/docs"}]}
        """.trimIndent()
        val serperResults = WebSearchRepositoryImpl.parseSerperJson(moshi, serperJson)
        assertEquals(1, serperResults.size)
        assertEquals("kotlinlang.org", serperResults.first().sourceDomain)

        val prefsRepo = FakePreferencesRepository(JarvisPreferences(webSearchProvider = WebSearchProvider.DISABLED))
        val gateway = FakeLlmGateway { _, _ -> "### Sourced Facts\nFact [1]\n\n### AI Explanation\nContext" }
        val repo = WebSearchRepositoryImpl(
            okHttpClient = OkHttpClient(),
            moshi = moshi,
            credentialsRepository = FakeWebSearchCredentialsRepo(),
            preferencesRepository = prefsRepo,
            llmGateway = gateway,
            apiKeyRepository = FakeApiKeyRepo(),
            networkChecker = FakeNetworkChecker(),
            ioDispatcher = testDispatcher
        )

        val disabledRes = repo.search("Mars")
        assertTrue(disabledRes.isFailure)

        val synthesis = repo.synthesizeSearchResponse(
            WebSearchResponse(
                query = "Mars",
                providerUsed = WebSearchProvider.WIKIPEDIA_OPEN,
                results = wikiResults
            )
        )
        assertTrue(synthesis.isSuccess)
        assertTrue(gateway.lastPromptText.contains("### Sourced Facts"))
        assertTrue(gateway.lastPromptText.contains("### AI Explanation"))
        assertTrue(synthesis.getOrThrow().contains("### Sourced Facts"))
    }

    @Test
    fun `file assistant repository validates supported text document formats and rejects binaries`() {
        assertTrue(FileAssistantRepositoryImpl.isSupportedTextDocument("notes.txt", "text/plain"))
        assertTrue(FileAssistantRepositoryImpl.isSupportedTextDocument("readme.md", "text/markdown"))
        assertTrue(FileAssistantRepositoryImpl.isSupportedTextDocument("data.csv", "text/csv"))
        assertTrue(FileAssistantRepositoryImpl.isSupportedTextDocument("config.json", "application/json"))
        assertTrue(FileAssistantRepositoryImpl.isSupportedTextDocument("Main.kt", "application/octet-stream"))
        assertTrue(FileAssistantRepositoryImpl.isSupportedTextDocument("page.html", "text/html; charset=utf-8"))

        assertFalse(FileAssistantRepositoryImpl.isSupportedTextDocument("report.pdf", "application/pdf"))
        assertFalse(FileAssistantRepositoryImpl.isSupportedTextDocument("contract.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
        assertFalse(FileAssistantRepositoryImpl.isSupportedTextDocument("photo.png", "image/png"))
        assertFalse(FileAssistantRepositoryImpl.isSupportedTextDocument("doc.rtf", "text/rtf"))
    }

    @Test
    fun `voice command router parses Episode 4 tasks, reminders, web search, navigation, and theme shortcuts`() {
        val router = VoiceCommandRouter(localeProvider = { Locale.US })

        val createTask = router.route("Create task review pull requests") as VoiceRouteResult.ExecuteAction
        assertEquals(VoiceCommandAction.CREATE_TASK, createTask.action)
        assertEquals("review pull requests", createTask.argument)

        val createReminder = router.route("Remind me to stretch in 15 minutes") as VoiceRouteResult.ExecuteAction
        assertEquals(VoiceCommandAction.CREATE_REMINDER, createReminder.action)
        assertEquals("stretch", createReminder.argument)
        assertEquals("15", createReminder.extraArguments["minutesFromNow"])

        val webSearch = router.route("Search the web for Mars Perseverance rover") as VoiceRouteResult.ExecuteAction
        assertEquals(VoiceCommandAction.SEARCH_WEB, webSearch.action)
        assertEquals("Mars Perseverance rover", webSearch.argument)

        assertEquals(
            VoiceCommandAction.SUMMARIZE_CONVERSATION,
            (router.route("Summarize this conversation") as VoiceRouteResult.ExecuteAction).action
        )
        assertEquals(
            VoiceCommandAction.OPEN_DASHBOARD,
            (router.route("Open dashboard") as VoiceRouteResult.ExecuteAction).action
        )
        assertEquals(
            VoiceCommandAction.OPEN_TASKS,
            (router.route("Open tasks") as VoiceRouteResult.ExecuteAction).action
        )
        assertEquals(
            VoiceCommandAction.OPEN_DOCUMENTS,
            (router.route("Open documents") as VoiceRouteResult.ExecuteAction).action
        )
        assertEquals(
            VoiceCommandAction.SET_THEME_AMOLED,
            (router.route("Switch to AMOLED theme") as VoiceRouteResult.ExecuteAction).action
        )
        assertEquals(
            VoiceCommandAction.SET_LENGTH_SHORT,
            (router.route("Short responses please") as VoiceRouteResult.ExecuteAction).action
        )

        val explanatory = router.route("How do I create a task in Android?")
        assertTrue(explanatory is VoiceRouteResult.SendToGemini)
    }

    @Test
    fun `chat repository supports folders, pinning, search, edit-regenerate, and AI summary context`() = runTest {
        val dao = FakeConversationDao()
        var turn = 0
        val gateway = FakeLlmGateway { history, _ ->
            turn++
            if (history.lastOrNull()?.content?.contains("Summarize the key topics") == true) {
                "User asked about Kotlin coroutines and Compose."
            } else {
                "Answer #$turn for ${history.lastOrNull()?.content}"
            }
        }
        val repo = GeminiChatRepository(
            conversationDao = dao,
            llmGateway = gateway,
            apiKeyRepository = FakeApiKeyRepo(),
            preferencesRepository = FakePreferencesRepository(),
            memoryRepository = RoomMemoryRepository(FakeMemoryDao(), moshi, testDispatcher),
            systemPromptProvider = JarvisSystemPromptProvider(),
            networkChecker = FakeNetworkChecker(),
            notificationHelper = null,
            moshi = moshi,
            ioDispatcher = testDispatcher
        )

        val convId = repo.createNewConversation(title = "Android Architecture", folderName = "Work")
        repo.setConversationPinned(convId, true)
        assertTrue(repo.sendMessage("Explain StateFlow") is ChatResult.Success)

        val convs = repo.conversations.first()
        assertEquals("Work", convs.first { it.id == convId }.folderName)
        assertTrue(convs.first { it.id == convId }.isPinned)

        val searchMatches = repo.searchConversations("StateFlow")
        assertTrue(searchMatches.any { it.id == convId })

        val summaryResult = repo.generateConversationSummary(convId)
        assertEquals("User asked about Kotlin coroutines and Compose.", summaryResult.getOrNull())

        // Subsequent message should inject active summary into system instruction
        assertTrue(repo.sendMessage("Give an example") is ChatResult.Success)
        assertTrue(gateway.lastSystemInstruction.contains("User asked about Kotlin coroutines and Compose."))

        // Edit first user message and regenerate
        val firstUserMsgId = repo.messages.value.first { it.role == MessageRole.USER }.id
        val editRes = repo.editMessage(firstUserMsgId, "Explain SharedFlow", regenerateIfUserMessage = true)
        assertTrue(editRes is ChatResult.Success)
        assertEquals(2, repo.messages.value.size)
        assertEquals("Explain SharedFlow", repo.messages.value.first().content)
        assertTrue(repo.messages.value.last().content.contains("Explain SharedFlow"))
    }
}

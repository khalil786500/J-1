package com.jarvis.assistant.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.jarvis.assistant.data.local.db.ConversationDao
import com.jarvis.assistant.data.local.db.ConversationEntity
import com.jarvis.assistant.data.local.db.MessageEntity
import com.jarvis.assistant.data.notifications.NotificationHelper
import com.jarvis.assistant.data.remote.EmptyGeminiResponseException
import com.jarvis.assistant.data.remote.GeminiHttpException
import com.jarvis.assistant.data.remote.MissingGatewayCredentialsException
import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.capability.SystemPromptProvider
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.JarvisSystemError
import com.jarvis.assistant.domain.model.ErrorCenter
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.StartupBehavior
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.MemoryRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.domain.util.LanguageDetector
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

interface NetworkChecker {
    fun isOnline(): Boolean
}

class AndroidNetworkChecker(private val context: Context) : NetworkChecker {
    override fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val activeNetwork = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }
}

@JsonClass(generateAdapter = true)
data class ChatBackupPayload(
    val version: Int = 3,
    val exportedAtMillis: Long,
    val conversations: List<ConversationBackupItem>
)

@JsonClass(generateAdapter = true)
data class ConversationBackupItem(
    val id: String,
    val title: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val folderName: String = "General",
    val isPinned: Boolean = false,
    val summary: String = "",
    val messages: List<MessageBackupItem>
)

@JsonClass(generateAdapter = true)
data class MessageBackupItem(
    val id: String,
    val role: String,
    val content: String,
    val timestampMillis: Long
)

class GeminiChatRepository(
    private val conversationDao: ConversationDao,
    private val llmGateway: LlmGateway,
    private val apiKeyRepository: ApiKeyRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val memoryRepository: MemoryRepository,
    private val systemPromptProvider: SystemPromptProvider,
    private val networkChecker: NetworkChecker,
    private val notificationHelper: NotificationHelper?,
    private val moshi: Moshi,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val errorCenter: ErrorCenter? = null
) : ChatRepository {

    private val repoScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val _activeConversationId = MutableStateFlow<String?>(null)
    override val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    override val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _streamingPartialReply = MutableStateFlow<String?>(null)
    override val streamingPartialReply: StateFlow<String?> = _streamingPartialReply.asStateFlow()

    private var activeObservationJob: Job? = null
    private var activeGenerationJob: Job? = null
    private var initialized = false

    override val conversations: Flow<List<Conversation>> =
        conversationDao.observeConversations().map { rows ->
            rows.map { row ->
                Conversation(
                    id = row.id,
                    title = row.title,
                    createdAtMillis = row.createdAtMillis,
                    updatedAtMillis = row.updatedAtMillis,
                    messageCount = row.messageCount,
                    folderName = row.folderName,
                    isPinned = row.isPinned,
                    summary = row.summary
                )
            }
        }

    override suspend fun initializeSession() {
        if (initialized) return
        initialized = true
        val prefs = preferencesRepository.getCurrentPreferences()
        val existing = withContext(ioDispatcher) { conversationDao.getAllConversationsOnce() }

        when {
            prefs.startupBehavior == StartupBehavior.NEW_SESSION -> createNewConversation()
            existing.isNotEmpty() -> selectConversation(existing.first().id)
            else -> createNewConversation()
        }
    }

    override suspend fun createNewConversation(title: String, folderName: String): String =
        withContext(ioDispatcher) {
            val prefs = preferencesRepository.getCurrentPreferences()
            val id = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val cleanFolder = folderName.trim().ifEmpty { "General" }.take(32)
            if (prefs.saveChatHistory && prefs.autoSaveConversations) {
                conversationDao.upsertConversation(
                    ConversationEntity(
                        id = id,
                        title = title,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                        folderName = cleanFolder,
                        isPinned = false,
                        summary = ""
                    )
                )
                selectConversation(id)
            } else {
                activeObservationJob?.cancel()
                _activeConversationId.value = id
                _messages.value = emptyList()
            }
            id
        }

    override suspend fun selectConversation(conversationId: String) {
        if (_activeConversationId.value == conversationId && activeObservationJob?.isActive == true) {
            return
        }
        _activeConversationId.value = conversationId
        activeObservationJob?.cancel()
        activeObservationJob = repoScope.launch {
            conversationDao.observeMessagesForConversation(conversationId).collectLatest { rows ->
                _messages.value = rows.map { entity ->
                    ChatMessage(
                        id = entity.id,
                        role = if (entity.role == MessageRole.USER.name) {
                            MessageRole.USER
                        } else {
                            MessageRole.ASSISTANT
                        },
                        content = entity.content,
                        timestampMillis = entity.timestampMillis
                    )
                }
            }
        }
    }

    override suspend fun renameConversation(conversationId: String, newTitle: String) =
        withContext(ioDispatcher) {
            val clean = newTitle.trim().take(60)
            if (clean.isEmpty()) return@withContext
            conversationDao.renameConversation(
                id = conversationId,
                newTitle = clean,
                updatedAt = System.currentTimeMillis()
            )
        }

    override suspend fun setConversationPinned(conversationId: String, pinned: Boolean) =
        withContext(ioDispatcher) {
            conversationDao.updateConversationPinned(
                id = conversationId,
                pinned = pinned,
                updatedAt = System.currentTimeMillis()
            )
        }

    override suspend fun moveConversationToFolder(conversationId: String, folderName: String) =
        withContext(ioDispatcher) {
            val cleanFolder = folderName.trim().ifEmpty { "General" }.take(32)
            conversationDao.updateConversationFolder(
                id = conversationId,
                folderName = cleanFolder,
                updatedAt = System.currentTimeMillis()
            )
        }

    override suspend fun updateConversationSummary(conversationId: String, summary: String) =
        withContext(ioDispatcher) {
            conversationDao.updateConversationSummary(
                id = conversationId,
                summary = summary.trim().take(2000),
                updatedAt = System.currentTimeMillis()
            )
        }

    override suspend fun searchConversations(query: String): List<Conversation> =
        withContext(ioDispatcher) {
            val trimmed = query.trim()
            val rows = if (trimmed.isEmpty()) {
                conversationDao.getAllConversationsOnce().map {
                    Conversation(
                        id = it.id,
                        title = it.title,
                        createdAtMillis = it.createdAtMillis,
                        updatedAtMillis = it.updatedAtMillis,
                        messageCount = conversationDao.getMessagesForConversationOnce(it.id).size,
                        folderName = it.folderName,
                        isPinned = it.isPinned,
                        summary = it.summary
                    )
                }
            } else {
                conversationDao.searchConversationsAndMessages(trimmed).map { row ->
                    Conversation(
                        id = row.id,
                        title = row.title,
                        createdAtMillis = row.createdAtMillis,
                        updatedAtMillis = row.updatedAtMillis,
                        messageCount = row.messageCount,
                        folderName = row.folderName,
                        isPinned = row.isPinned,
                        summary = row.summary
                    )
                }
            }
            rows
        }

    override suspend fun deleteConversation(conversationId: String) = withContext(ioDispatcher) {
        conversationDao.deleteConversationById(conversationId)
        if (_activeConversationId.value == conversationId) {
            val remaining = conversationDao.getAllConversationsOnce()
            if (remaining.isNotEmpty()) {
                selectConversation(remaining.first().id)
            } else {
                createNewConversation()
            }
        }
    }

    override suspend fun editMessage(
        messageId: String,
        newContent: String,
        regenerateIfUserMessage: Boolean
    ): ChatResult {
        val clean = newContent.trim()
        if (clean.isEmpty()) return ChatResult.Failure(ApiError.EmptyMessage)

        val currentMessages = _messages.value
        val targetIndex = currentMessages.indexOfFirst { it.id == messageId }
        if (targetIndex < 0) return ChatResult.Failure(ApiError.Unknown("Message not found."))
        val target = currentMessages[targetIndex]

        withContext(ioDispatcher) {
            conversationDao.updateMessageContent(messageId, clean)
            if (regenerateIfUserMessage && target.role == MessageRole.USER) {
                currentMessages.drop(targetIndex + 1).forEach { subsequent ->
                    conversationDao.deleteMessageById(subsequent.id)
                }
            }
        }

        _messages.update { list ->
            val updated = list.map {
                if (it.id == messageId) it.copy(content = clean) else it
            }
            if (regenerateIfUserMessage && target.role == MessageRole.USER) {
                updated.take(targetIndex + 1)
            } else {
                updated
            }
        }

        return if (regenerateIfUserMessage && target.role == MessageRole.USER) {
            retryLastMessage()
        } else {
            ChatResult.Success(target.copy(content = clean))
        }
    }

    override suspend fun deleteMessage(messageId: String) = withContext(ioDispatcher) {
        conversationDao.deleteMessageById(messageId)
        _messages.update { list -> list.filterNot { it.id == messageId } }
    }

    override suspend fun clearCurrentConversation() = withContext(ioDispatcher) {
        val convId = _activeConversationId.value
        if (convId != null) {
            conversationDao.clearMessagesForConversation(convId)
            conversationDao.updateConversationSummary(convId, "", System.currentTimeMillis())
        }
        _messages.value = emptyList()
        _streamingPartialReply.value = null
    }

    override suspend fun clearAllConversations() {
        withContext(ioDispatcher) {
            conversationDao.deleteAllConversations()
            _messages.value = emptyList()
            _streamingPartialReply.value = null
            createNewConversation()
        }
    }

    override suspend fun sendMessage(rawUserMessage: String): ChatResult {
        val prefs = preferencesRepository.getCurrentPreferences()
        if (!prefs.aiAssistantEnabled) {
            return ChatResult.Failure(
                ApiError.BadRequest("AI Assistant is disabled. Enable it in AI Assistant Settings.")
            )
        }

        val trimmed = rawUserMessage.trim()
        if (trimmed.isEmpty()) {
            return ChatResult.Failure(ApiError.EmptyMessage)
        }

        val apiKey = apiKeyRepository.getApiKey()
        if (apiKey.isNullOrBlank()) {
            return ChatResult.Failure(ApiError.MissingApiKey)
        }

        val convId = ensureActiveConversationId(prefs)
        val userMessage = ChatMessage(role = MessageRole.USER, content = trimmed)

        persistOrAppendMessage(convId, userMessage, prefs, isFirstTitleCandidate = _messages.value.isEmpty())

        val historyToSend = (_messages.value.takeLast(MAX_CONTEXT_MESSAGES - 1) + userMessage)
            .distinctBy { it.id }

        val detectedLangHint = if (prefs.autoDetectInputLanguage) {
            LanguageDetector.detect(trimmed).displayName
        } else {
            ""
        }

        return executeGatewayWithRetry(
            conversationId = convId,
            historyToSend = historyToSend,
            apiKey = apiKey,
            prefs = prefs,
            detectedLangHint = detectedLangHint
        )
    }

    override suspend fun retryLastMessage(): ChatResult {
        val prefs = preferencesRepository.getCurrentPreferences()
        val currentMessages = _messages.value
        if (currentMessages.isEmpty() || currentMessages.last().role != MessageRole.USER) {
            return ChatResult.Failure(ApiError.EmptyMessage)
        }

        val apiKey = apiKeyRepository.getApiKey()
        if (apiKey.isNullOrBlank()) {
            return ChatResult.Failure(ApiError.MissingApiKey)
        }

        val convId = ensureActiveConversationId(prefs)
        val detectedLangHint = if (prefs.autoDetectInputLanguage) {
            LanguageDetector.detect(currentMessages.last().content).displayName
        } else {
            ""
        }
        return executeGatewayWithRetry(
            conversationId = convId,
            historyToSend = currentMessages.takeLast(MAX_CONTEXT_MESSAGES),
            apiKey = apiKey,
            prefs = prefs,
            detectedLangHint = detectedLangHint
        )
    }

    override suspend fun regenerateLastResponse(): ChatResult {
        val currentMessages = _messages.value
        if (currentMessages.isEmpty()) {
            return ChatResult.Failure(ApiError.EmptyMessage)
        }

        if (currentMessages.last().role == MessageRole.ASSISTANT) {
            deleteMessage(currentMessages.last().id)
        }

        return retryLastMessage()
    }

    override fun stopActiveGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
    }

    override suspend fun getConversationSummary(conversationId: String): String =
        withContext(ioDispatcher) {
            conversationDao.getConversationById(conversationId)?.summary.orEmpty()
        }

    override suspend fun generateConversationSummary(conversationId: String): Result<String> =
        withContext(ioDispatcher) {
            val prefs = preferencesRepository.getCurrentPreferences()
            val msgs = conversationDao.getMessagesForConversationOnce(conversationId)
            if (msgs.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Conversation has no messages to summarize."))
            }
            val apiKey = apiKeyRepository.getApiKey()
            if (apiKey.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException(ApiError.MissingApiKey.userMessage))
            }
            if (!networkChecker.isOnline()) {
                return@withContext Result.failure(IllegalStateException(ApiError.NetworkUnavailable.userMessage))
            }

            val transcript = msgs.takeLast(30).joinToString("\n") {
                "${it.role}: ${it.content.take(500)}"
            }
            val prompt = ChatMessage(
                role = MessageRole.USER,
                content = "Summarize the key topics, decisions, and pending questions in this conversation concisely in 3-5 bullet points:\n\n$transcript"
            )
            val modelSpec = GeminiModelCatalog.findById(prefs.selectedModelId)
            val config = AiRequestConfig(
                modelId = modelSpec.id,
                temperature = 0.3f,
                maxOutputTokens = 768,
                timeoutSeconds = prefs.requestTimeoutSeconds,
                streamingEnabled = false,
                reasoningEffort = prefs.reasoningEffort
            )

            runCatching {
                val response = llmGateway.generateReply(
                    history = listOf(prompt),
                    systemInstruction = "You are ${prefs.assistantName}. Produce an accurate, factual summary without inventing details.",
                    apiKey = apiKey,
                    config = config
                )
                val cleanSummary = response.text.trim()
                conversationDao.updateConversationSummary(
                    id = conversationId,
                    summary = cleanSummary.take(2000),
                    updatedAt = System.currentTimeMillis()
                )
                cleanSummary
            }
        }

    private suspend fun ensureActiveConversationId(prefs: JarvisPreferences): String {
        val currentId = _activeConversationId.value
        if (currentId != null) {
            if (prefs.saveChatHistory && prefs.autoSaveConversations) {
                val exists = withContext(ioDispatcher) { conversationDao.getConversationById(currentId) != null }
                if (!exists) {
                    val now = System.currentTimeMillis()
                    withContext(ioDispatcher) {
                        conversationDao.upsertConversation(
                            ConversationEntity(currentId, "New Session", now, now)
                        )
                    }
                }
            }
            return currentId
        }
        return createNewConversation()
    }

    private suspend fun persistOrAppendMessage(
        conversationId: String,
        message: ChatMessage,
        prefs: JarvisPreferences,
        isFirstTitleCandidate: Boolean = false
    ) {
        if (prefs.saveChatHistory && prefs.autoSaveConversations) {
            withContext(ioDispatcher) {
                val existingConv = conversationDao.getConversationById(conversationId)
                val now = System.currentTimeMillis()
                if (existingConv == null) {
                    conversationDao.upsertConversation(
                        ConversationEntity(
                            id = conversationId,
                            title = if (isFirstTitleCandidate && message.role == MessageRole.USER) {
                                deriveTitle(message.content)
                            } else {
                                "New Session"
                            },
                            createdAtMillis = now,
                            updatedAtMillis = now
                        )
                    )
                } else if (isFirstTitleCandidate &&
                    existingConv.title == "New Session" &&
                    message.role == MessageRole.USER
                ) {
                    conversationDao.renameConversation(
                        id = conversationId,
                        newTitle = deriveTitle(message.content),
                        updatedAt = now
                    )
                } else {
                    conversationDao.touchConversation(conversationId, now)
                }

                conversationDao.insertMessage(
                    MessageEntity(
                        id = message.id,
                        conversationId = conversationId,
                        role = message.role.name,
                        content = message.content,
                        timestampMillis = message.timestampMillis
                    )
                )
            }
        }
        _messages.update { list ->
            if (list.any { it.id == message.id }) list else list + message
        }
    }

    private suspend fun executeGatewayWithRetry(
        conversationId: String,
        historyToSend: List<ChatMessage>,
        apiKey: String,
        prefs: JarvisPreferences,
        detectedLangHint: String
    ): ChatResult {
        val firstAttempt = executeSingleGatewayAttempt(
            conversationId,
            historyToSend,
            apiKey,
            prefs,
            detectedLangHint
        )
        if (firstAttempt is ChatResult.Failure &&
            prefs.retryFailedRequests &&
            (firstAttempt.error is ApiError.Timeout || firstAttempt.error is ApiError.ServerError)
        ) {
            return executeSingleGatewayAttempt(
                conversationId,
                historyToSend,
                apiKey,
                prefs,
                detectedLangHint
            )
        }
        return firstAttempt
    }

    private suspend fun executeSingleGatewayAttempt(
        conversationId: String,
        historyToSend: List<ChatMessage>,
        apiKey: String,
        prefs: JarvisPreferences,
        detectedLangHint: String
    ): ChatResult = withContext(ioDispatcher) {
        if (!networkChecker.isOnline()) {
            val offlineError = ApiError.NetworkUnavailable
            apiKeyRepository.recordError(offlineError.userMessage)
            notificationHelper?.notifyErrorIfAllowed(prefs, offlineError.userMessage)
            return@withContext ChatResult.Failure(offlineError)
        }

        val memoryItems = if (prefs.memoryEnabled) {
            val latestUserText = historyToSend.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
            MemoryManager.selectRelevantItems(
                items = memoryRepository.getAllMemorySnapshot(),
                query = latestUserText,
                maxItems = 15
            )
        } else {
            emptyList()
        }

        val convEntity = conversationDao.getConversationById(conversationId)
        val summaryContext = convEntity?.summary.orEmpty()

        val systemInstruction = systemPromptProvider.buildSystemPrompt(
            preferences = prefs,
            memoryItems = memoryItems,
            conversationSummary = summaryContext,
            detectedLanguageHint = detectedLangHint,
            assistantContextNote = ""
        )
        val modelSpec = GeminiModelCatalog.findById(prefs.selectedModelId)
        val effectiveTokens = minOf(
            prefs.maxOutputTokens,
            prefs.responseLength.maxTokensHint.coerceAtLeast(prefs.maxOutputTokens)
        ).coerceIn(128, modelSpec.maxSupportedOutputTokens)

        val requestConfig = AiRequestConfig(
            modelId = modelSpec.id,
            temperature = prefs.temperature,
            maxOutputTokens = effectiveTokens,
            timeoutSeconds = prefs.requestTimeoutSeconds,
            streamingEnabled = prefs.streamingEnabled && modelSpec.supportsStreaming,
            reasoningEffort = prefs.reasoningEffort
        )

        val job = Job(coroutineContext[Job])
        activeGenerationJob = job

        try {
            val replyText: String
            if (requestConfig.streamingEnabled) {
                var latestPartial = ""
                withContext(job) {
                    llmGateway.streamReply(
                        history = historyToSend,
                        systemInstruction = systemInstruction,
                        apiKey = apiKey,
                        config = requestConfig
                    ).collect { partial ->
                        latestPartial = partial
                        _streamingPartialReply.value = partial
                    }
                }
                replyText = latestPartial.trim()
                _streamingPartialReply.value = null
                apiKeyRepository.recordUsage(null, null, null)
            } else {
                val gatewayResponse = withContext(job) {
                    llmGateway.generateReply(
                        history = historyToSend,
                        systemInstruction = systemInstruction,
                        apiKey = apiKey,
                        config = requestConfig
                    )
                }
                replyText = gatewayResponse.text
                apiKeyRepository.recordUsage(
                    promptTokens = gatewayResponse.promptTokens,
                    candidateTokens = gatewayResponse.candidateTokens,
                    totalTokens = gatewayResponse.totalTokens
                )
            }

            if (replyText.isEmpty()) {
                return@withContext ChatResult.Failure(ApiError.EmptyResponse)
            }

            val assistantMessage = ChatMessage(
                role = MessageRole.ASSISTANT,
                content = replyText
            )
            persistOrAppendMessage(conversationId, assistantMessage, prefs)
            notificationHelper?.notifyAiResponseIfAllowed(
                preferences = prefs,
                assistantName = prefs.assistantName,
                previewText = replyText
            )
            ChatResult.Success(assistantMessage)
        } catch (_: CancellationException) {
            val partial = _streamingPartialReply.value?.trim()
            _streamingPartialReply.value = null
            if (!partial.isNullOrEmpty()) {
                val partialMessage = ChatMessage(
                    role = MessageRole.ASSISTANT,
                    content = "$partial\n\n[Generation stopped]"
                )
                persistOrAppendMessage(conversationId, partialMessage, prefs)
                ChatResult.Success(partialMessage)
            } else {
                ChatResult.Failure(ApiError.Unknown("Generation stopped by user."))
            }
        } catch (_: MissingGatewayCredentialsException) {
            _streamingPartialReply.value = null
            ChatResult.Failure(ApiError.MissingApiKey)
        } catch (_: UnknownHostException) {
            _streamingPartialReply.value = null
            handleError(prefs, ApiError.NetworkUnavailable)
        } catch (_: SocketTimeoutException) {
            _streamingPartialReply.value = null
            handleError(prefs, ApiError.Timeout)
        } catch (e: GeminiHttpException) {
            _streamingPartialReply.value = null
            handleError(prefs, mapHttpError(e))
        } catch (e: EmptyGeminiResponseException) {
            _streamingPartialReply.value = null
            val error = if (!e.blockReason.isNullOrBlank()) {
                ApiError.BadRequest("Response withheld by safety policy (${e.blockReason}).")
            } else {
                ApiError.EmptyResponse
            }
            handleError(prefs, error)
        } catch (_: IOException) {
            _streamingPartialReply.value = null
            handleError(prefs, ApiError.NetworkUnavailable)
        } catch (e: Exception) {
            _streamingPartialReply.value = null
            handleError(
                prefs,
                ApiError.Unknown(e.message?.take(140) ?: "Unexpected error communicating with Gemini.")
            )
        } finally {
            job.complete()
            activeGenerationJob = null
        }
    }

    private fun handleError(prefs: JarvisPreferences, error: ApiError): ChatResult.Failure {
        apiKeyRepository.recordError(error.userMessage)
        notificationHelper?.notifyErrorIfAllowed(prefs, error.userMessage)
        errorCenter?.report(
            error = if (error is ApiError.NetworkUnavailable) {
                JarvisSystemError.NetworkOffline(userMessage = error.userMessage)
            } else {
                JarvisSystemError.GeminiFailure(
                    userMessage = error.userMessage,
                    recoveryAction = error.recoveryHint,
                    isRetryable = error.isRetryable
                )
            },
            surfaceToUser = false
        )
        return ChatResult.Failure(error)
    }

    override suspend fun exportConversationAsMarkdown(conversationId: String): String =
        withContext(ioDispatcher) {
            val conv = conversationDao.getConversationById(conversationId)
            val msgs = conversationDao.getMessagesForConversationOnce(conversationId)
            val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
            val sb = StringBuilder()
            sb.appendLine("# ${conv?.title ?: "JARVIS Conversation"}")
            sb.appendLine("Folder: ${conv?.folderName ?: "General"} | Pinned: ${conv?.isPinned ?: false}")
            if (!conv?.summary.isNullOrBlank()) {
                sb.appendLine()
                sb.appendLine("## Summary")
                sb.appendLine(conv?.summary)
            }
            sb.appendLine()
            msgs.forEach { msg ->
                val time = formatter.format(Date(msg.timestampMillis))
                sb.appendLine("**${msg.role}** ($time):")
                sb.appendLine(msg.content)
                sb.appendLine()
            }
            sb.toString()
        }

    override suspend fun exportAllConversationsJson(): String = withContext(ioDispatcher) {
        val convs = conversationDao.getAllConversationsOnce()
        val items = convs.map { conv ->
            val msgs = conversationDao.getMessagesForConversationOnce(conv.id).map { m ->
                MessageBackupItem(m.id, m.role, m.content, m.timestampMillis)
            }
            ConversationBackupItem(
                id = conv.id,
                title = conv.title,
                createdAtMillis = conv.createdAtMillis,
                updatedAtMillis = conv.updatedAtMillis,
                folderName = conv.folderName,
                isPinned = conv.isPinned,
                summary = conv.summary,
                messages = msgs
            )
        }
        val payload = ChatBackupPayload(
            exportedAtMillis = System.currentTimeMillis(),
            conversations = items
        )
        moshi.adapter(ChatBackupPayload::class.java).indent("  ").toJson(payload)
    }

    override suspend fun importConversationsJson(json: String): Result<Int> =
        withContext(ioDispatcher) {
            runCatching {
                val payload = moshi.adapter(ChatBackupPayload::class.java).fromJson(json)
                    ?: throw IllegalArgumentException("Invalid chat backup file.")
                payload.conversations.forEach { conv ->
                    conversationDao.upsertConversation(
                        ConversationEntity(
                            id = conv.id,
                            title = conv.title.ifBlank { "Restored Session" }.take(60),
                            createdAtMillis = conv.createdAtMillis,
                            updatedAtMillis = conv.updatedAtMillis,
                            folderName = conv.folderName.ifBlank { "General" }.take(32),
                            isPinned = conv.isPinned,
                            summary = conv.summary.take(2000)
                        )
                    )
                    conversationDao.insertMessages(
                        conv.messages.map { m ->
                            MessageEntity(
                                id = m.id,
                                conversationId = conv.id,
                                role = if (m.role == MessageRole.USER.name) {
                                    MessageRole.USER.name
                                } else {
                                    MessageRole.ASSISTANT.name
                                },
                                content = m.content,
                                timestampMillis = m.timestampMillis
                            )
                        }
                    )
                }
                if (payload.conversations.isNotEmpty()) {
                    selectConversation(payload.conversations.first().id)
                }
                payload.conversations.size
            }
        }

    private fun deriveTitle(firstMessage: String): String {
        val singleLine = firstMessage.replace('\n', ' ').trim()
        return if (singleLine.length <= 36) singleLine else singleLine.take(33) + "…"
    }

    private fun mapHttpError(exception: GeminiHttpException): ApiError {
        val detail = exception.message
        return when (exception.httpCode) {
            401, 403 -> ApiError.InvalidApiKey()
            400 -> {
                if (detail.contains("API key", ignoreCase = true) ||
                    detail.contains("API_KEY_INVALID", ignoreCase = true)
                ) {
                    ApiError.InvalidApiKey()
                } else {
                    ApiError.BadRequest("Request rejected: $detail")
                }
            }
            429 -> ApiError.RateLimited()
            in 500..599 -> ApiError.ServerError(exception.httpCode)
            else -> ApiError.BadRequest("Gemini API error (HTTP ${exception.httpCode}): $detail")
        }
    }

    companion object {
        private const val MAX_CONTEXT_MESSAGES = 20
    }
}

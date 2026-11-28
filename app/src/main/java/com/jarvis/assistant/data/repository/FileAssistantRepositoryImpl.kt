package com.jarvis.assistant.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.jarvis.assistant.data.local.db.AssistantDocumentEntity
import com.jarvis.assistant.data.local.db.DocumentDao
import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.AssistantDocument
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.domain.model.LoadedDocumentContent
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.FileAssistantRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID

class FileAssistantRepositoryImpl(
    private val documentDao: DocumentDao,
    private val llmGateway: LlmGateway,
    private val apiKeyRepository: ApiKeyRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val networkChecker: NetworkChecker,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : FileAssistantRepository {

    override val savedDocuments: Flow<List<AssistantDocument>> =
        documentDao.observeDocuments().map { rows ->
            rows.map { it.toDomain() }
        }

    override suspend fun importDocumentFromUri(context: Context, uri: Uri): Result<LoadedDocumentContent> =
        withContext(ioDispatcher) {
            runCatching {
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Temporary picker grant only; still readable during active session
                }

                val displayName = resolveDisplayName(context, uri)
                val mimeType = context.contentResolver.getType(uri).orEmpty()
                if (!isSupportedTextDocument(displayName, mimeType)) {
                    throw IllegalArgumentException(
                        "Unsupported file format for \"$displayName\". JARVIS parses UTF-8 plain text formats (.txt, .md, .csv, .json, .xml, .log, .kt, .java, .py, .html) directly without third-party binary PDF/Office parsers."
                    )
                }

                val rawRead = readUtf8Bounded(context, uri)
                val normalizedText = if (displayName.lowercase(Locale.ROOT).endsWith(".html") ||
                    displayName.lowercase(Locale.ROOT).endsWith(".htm") ||
                    mimeType.equals("text/html", ignoreCase = true)
                ) {
                    WebSearchRepositoryImpl.stripHtmlTags(rawRead.text)
                } else {
                    rawRead.text
                }

                val now = System.currentTimeMillis()
                val entity = AssistantDocumentEntity(
                    id = UUID.randomUUID().toString(),
                    displayName = displayName,
                    mimeType = mimeType.ifBlank { "text/plain" },
                    uriString = uri.toString(),
                    extractedSummary = "",
                    characterCount = normalizedText.length,
                    lastAccessedMillis = now,
                    createdAtMillis = now
                )
                documentDao.upsertDocument(entity)
                LoadedDocumentContent(
                    document = entity.toDomain(),
                    fullText = normalizedText,
                    truncated = rawRead.truncated
                )
            }
        }

    override suspend fun loadDocumentContent(
        context: Context,
        document: AssistantDocument
    ): Result<LoadedDocumentContent> = withContext(ioDispatcher) {
        runCatching {
            val uri = Uri.parse(document.uriString)
            val rawRead = readUtf8Bounded(context, uri)
            val normalizedText = if (document.displayName.lowercase(Locale.ROOT).endsWith(".html") ||
                document.displayName.lowercase(Locale.ROOT).endsWith(".htm") ||
                document.mimeType.equals("text/html", ignoreCase = true)
            ) {
                WebSearchRepositoryImpl.stripHtmlTags(rawRead.text)
            } else {
                rawRead.text
            }
            val now = System.currentTimeMillis()
            documentDao.updateSummary(document.id, document.extractedSummary, now)
            LoadedDocumentContent(
                document = document.copy(
                    characterCount = normalizedText.length,
                    lastAccessedMillis = now
                ),
                fullText = normalizedText,
                truncated = rawRead.truncated
            )
        }
    }

    override suspend fun summarizeDocument(content: LoadedDocumentContent): Result<String> {
        val result = runDocumentAnalysisPrompt(
            content = content,
            instruction = "Provide a clear executive summary of this document in bullet points, covering purpose, main points, and action items."
        )
        result.onSuccess { summary ->
            withContext(ioDispatcher) {
                documentDao.updateSummary(
                    id = content.document.id,
                    summary = summary.take(2000),
                    accessedAt = System.currentTimeMillis()
                )
            }
        }
        return result
    }

    override suspend fun extractKeyPoints(content: LoadedDocumentContent): Result<String> {
        return runDocumentAnalysisPrompt(
            content = content,
            instruction = "Extract structured key facts, dates, metrics, technical entities, and action items present in this document."
        )
    }

    override suspend fun askAboutDocument(
        content: LoadedDocumentContent,
        question: String
    ): Result<String> {
        val cleanQuestion = question.trim()
        if (cleanQuestion.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a question about the selected document."))
        }
        return runDocumentAnalysisPrompt(
            content = content,
            instruction = "Answer the user's question accurately using ONLY the provided document content. If the answer is not in the document, state that clearly.\n\nQuestion: $cleanQuestion"
        )
    }

    override suspend fun deleteDocument(documentId: String) = withContext(ioDispatcher) {
        documentDao.deleteDocumentById(documentId)
    }

    private suspend fun runDocumentAnalysisPrompt(
        content: LoadedDocumentContent,
        instruction: String
    ): Result<String> = withContext(ioDispatcher) {
        if (content.fullText.isBlank()) {
            return@withContext Result.failure(IllegalStateException("The selected document contains no readable text."))
        }
        val prefs = preferencesRepository.getCurrentPreferences()
        if (!prefs.aiAssistantEnabled) {
            return@withContext Result.failure(IllegalStateException("AI Assistant is disabled in settings."))
        }
        val apiKey = apiKeyRepository.getApiKey()
        if (apiKey.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException(ApiError.MissingApiKey.userMessage))
        }
        if (!networkChecker.isOnline()) {
            return@withContext Result.failure(IllegalStateException(ApiError.NetworkUnavailable.userMessage))
        }

        val excerpt = content.fullText.take(MAX_PROMPT_CHARS)
        val truncationNotice = if (content.truncated || content.fullText.length > MAX_PROMPT_CHARS) {
            "\n\n[Note: Document excerpt truncated to $MAX_PROMPT_CHARS characters.]"
        } else {
            ""
        }

        val prompt = ChatMessage(
            role = MessageRole.USER,
            content = """
                Document Name: ${content.document.displayName}
                MIME Type: ${content.document.mimeType}

                Instruction:
                $instruction

                Document Content:
                ```
                $excerpt
                ```$truncationNotice
            """.trimIndent()
        )
        val modelSpec = GeminiModelCatalog.findById(prefs.selectedModelId)
        val config = AiRequestConfig(
            modelId = modelSpec.id,
            temperature = 0.25f,
            maxOutputTokens = 1536,
            timeoutSeconds = prefs.requestTimeoutSeconds,
            streamingEnabled = false,
            reasoningEffort = prefs.reasoningEffort
        )

        runCatching {
            llmGateway.generateReply(
                history = listOf(prompt),
                systemInstruction = "You are ${prefs.assistantName}. Analyze user-supplied text accurately without inventing missing details.",
                apiKey = apiKey,
                config = config
            ).text.trim()
        }
    }

    private data class BoundedReadResult(val text: String, val truncated: Boolean)

    private fun readUtf8Bounded(context: Context, uri: Uri): BoundedReadResult {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to read the selected file. Permission may have expired; re-select via SAF picker.")
        stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            var truncated = false
            while (true) {
                val remaining = MAX_READ_BYTES - total
                if (remaining <= 0) {
                    if (input.read() != -1) truncated = true
                    break
                }
                val read = input.read(buffer, 0, minOf(buffer.size, remaining))
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            return BoundedReadResult(
                text = out.toString(Charsets.UTF_8.name()),
                truncated = truncated
            )
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) {
                val name = cursor.getString(index)
                if (!name.isNullOrBlank()) return name
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "document.txt"
    }

    private fun AssistantDocumentEntity.toDomain() = AssistantDocument(
        id = id,
        displayName = displayName,
        mimeType = mimeType,
        uriString = uriString,
        extractedSummary = extractedSummary,
        characterCount = characterCount,
        lastAccessedMillis = lastAccessedMillis,
        createdAtMillis = createdAtMillis
    )

    companion object {
        const val MAX_READ_BYTES = 262_144 // 256 KB
        const val MAX_PROMPT_CHARS = 48_000

        private val supportedExtensions = setOf(
            "txt", "md", "markdown", "csv", "json", "xml", "log",
            "kt", "kts", "java", "py", "html", "htm", "yml", "yaml"
        )

        private val supportedMimeTypes = setOf(
            "application/json",
            "application/xml",
            "text/xml",
            "text/csv",
            "application/csv",
            "text/markdown",
            "text/html",
            "application/x-yaml"
        )

        fun isSupportedTextDocument(displayName: String, mimeType: String): Boolean {
            val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            val normMime = mimeType.lowercase(Locale.ROOT).substringBefore(';').trim()
            if (normMime.startsWith("text/") && normMime != "text/rtf") return true
            if (normMime in supportedMimeTypes) return true
            return ext in supportedExtensions
        }
    }
}

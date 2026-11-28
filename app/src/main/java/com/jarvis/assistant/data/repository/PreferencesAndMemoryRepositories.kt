package com.jarvis.assistant.data.repository

import com.jarvis.assistant.data.local.UserPreferencesDataStore
import com.jarvis.assistant.data.local.db.MemoryDao
import com.jarvis.assistant.data.local.db.MemoryItemEntity
import com.jarvis.assistant.data.remote.NetworkModule
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.domain.repository.MemoryRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

class SensitiveMemoryConsentRequiredException(
    message: String = "Detected potential sensitive data (key, password, PIN, or financial token). Confirm explicit user consent before storing in memory."
) : SecurityException(message)

class DuplicateMemoryException(
    message: String = "This memory item already exists in your personal memory."
) : IllegalStateException(message)

@JsonClass(generateAdapter = true)
data class MemoryBackupPayload(
    val version: Int = 1,
    val exportedAtMillis: Long,
    val items: List<MemoryBackupItem>
)

@JsonClass(generateAdapter = true)
data class MemoryBackupItem(
    val id: String,
    val category: String,
    val content: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long = createdAtMillis,
    val isSensitiveApproved: Boolean = false,
    val source: String = "Imported"
)

class DataStoreUserPreferencesRepository(
    private val dataStore: UserPreferencesDataStore
) : UserPreferencesRepository {

    override val preferences: Flow<JarvisPreferences> = dataStore.preferencesFlow

    override suspend fun getCurrentPreferences(): JarvisPreferences =
        withContext(Dispatchers.IO) { dataStore.getCurrent() }

    override suspend fun update(transform: (JarvisPreferences) -> JarvisPreferences) =
        withContext(Dispatchers.IO) {
            val current = dataStore.getCurrent()
            dataStore.save(transform(current))
        }

    override suspend fun resetToDefaults() = withContext(Dispatchers.IO) {
        dataStore.clear()
    }

    override suspend fun exportPreferencesJson(): String = withContext(Dispatchers.IO) {
        dataStore.exportJson(dataStore.getCurrent())
    }

    override suspend fun importPreferencesJson(json: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val parsed = dataStore.parseJsonSafely(json)
                ?: return@withContext Result.failure(
                    IllegalArgumentException("Invalid or corrupted settings JSON.")
                )
            runCatching { dataStore.save(parsed) }
        }
}

class MemoryManager(
    private val memoryRepository: MemoryRepository
) {
    val memoryItems: Flow<List<MemoryItem>> = memoryRepository.memoryItems

    suspend fun saveWithChecks(
        category: String,
        content: String,
        sensitiveApproved: Boolean = false,
        source: String = "User"
    ): Result<Unit> = memoryRepository.addMemoryItem(category, content, sensitiveApproved, source)

    suspend fun update(
        id: String,
        category: String,
        content: String,
        sensitiveApproved: Boolean = false
    ): Result<Unit> = memoryRepository.updateMemoryItem(id, category, content, sensitiveApproved)

    suspend fun remove(id: String) = memoryRepository.deleteMemoryItem(id)

    suspend fun clearAll() = memoryRepository.clearAllMemory()

    suspend fun exportJson(): String = memoryRepository.exportMemoryJson()

    suspend fun importJson(json: String): Result<Int> = memoryRepository.importMemoryJson(json)

    suspend fun searchMemory(query: String): List<MemoryItem> {
        val all = memoryRepository.getAllMemorySnapshot()
        if (query.isBlank()) return all
        return selectRelevantItems(all, query, maxItems = all.size)
    }

    suspend fun recallRelevantContext(query: String, maxItems: Int = 12): List<MemoryItem> {
        val all = memoryRepository.getAllMemorySnapshot()
        return selectRelevantItems(all, query, maxItems = maxItems)
    }

    companion object {
        private val sensitivePatterns = listOf(
            Regex("""AIza[0-9A-Za-z\-_]{12,}"""),
            Regex("""sk-[0-9A-Za-z]{12,}"""),
            Regex("""\b(password|passcode|pin code|secret key|private key|credit card|cvv|ssn)\b""", RegexOption.IGNORE_CASE),
            Regex("""\b\d{4}[-\s]?\d{4}[-\s]?\d{4}[-\s]?\d{4}\b""")
        )

        fun containsPotentiallySensitiveInfo(content: String): Boolean =
            sensitivePatterns.any { it.containsMatchIn(content) }

        fun normalizeForDuplicateCheck(content: String): String =
            content.trim()
                .lowercase(Locale.ROOT)
                .replace(Regex("\\s+"), " ")

        fun selectRelevantItems(
            items: List<MemoryItem>,
            query: String,
            maxItems: Int = 15
        ): List<MemoryItem> {
            if (items.isEmpty() || maxItems <= 0) return emptyList()
            val tokens = query.lowercase(Locale.ROOT)
                .split(Regex("[^a-z0-9\\u0600-\\u06FF\\u0900-\\u097F]+"))
                .filter { it.length >= 3 }
                .distinct()
            if (tokens.isEmpty()) {
                return items.sortedByDescending { it.updatedAtMillis }.take(maxItems)
            }
            return items.sortedByDescending { item ->
                val haystack = "${item.category} ${item.content}".lowercase(Locale.ROOT)
                val keywordHits = tokens.count { token -> haystack.contains(token) }
                val categoryBoost = if (item.category.equals("Preference", ignoreCase = true) ||
                    item.category.equals("Identity", ignoreCase = true)
                ) 1 else 0
                keywordHits * 10 + categoryBoost
            }.take(maxItems)
        }
    }
}

class RoomMemoryRepository(
    private val memoryDao: MemoryDao,
    private val moshi: Moshi = NetworkModule.createMoshi(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : MemoryRepository {

    override val memoryItems: Flow<List<MemoryItem>> = memoryDao.observeMemoryItems().map { rows ->
        rows.map { entity ->
            MemoryItem(
                id = entity.id,
                category = entity.category,
                content = entity.content,
                createdAtMillis = entity.createdAtMillis,
                updatedAtMillis = entity.updatedAtMillis,
                isSensitiveApproved = entity.isSensitiveApproved,
                source = entity.source
            )
        }
    }

    override suspend fun addMemoryItem(
        category: String,
        content: String,
        sensitiveApproved: Boolean,
        source: String
    ): Result<Unit> = withContext(ioDispatcher) {
        val cleanContent = content.trim()
        if (cleanContent.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Memory content cannot be empty."))
        }
        if (MemoryManager.containsPotentiallySensitiveInfo(cleanContent) && !sensitiveApproved) {
            return@withContext Result.failure(SensitiveMemoryConsentRequiredException())
        }

        val normalizedCandidate = MemoryManager.normalizeForDuplicateCheck(cleanContent)
        val existing = memoryDao.getAllMemoryItemsOnce()
        if (existing.any { MemoryManager.normalizeForDuplicateCheck(it.content) == normalizedCandidate }) {
            return@withContext Result.failure(DuplicateMemoryException())
        }

        val cleanCategory = category.trim().ifEmpty { "Preference" }
        val now = System.currentTimeMillis()
        runCatching {
            memoryDao.insertMemoryItem(
                MemoryItemEntity(
                    id = UUID.randomUUID().toString(),
                    category = cleanCategory.take(32),
                    content = cleanContent.take(300),
                    createdAtMillis = now,
                    updatedAtMillis = now,
                    isSensitiveApproved = sensitiveApproved,
                    source = source.take(32)
                )
            )
        }
    }

    override suspend fun updateMemoryItem(
        id: String,
        category: String,
        content: String,
        sensitiveApproved: Boolean
    ): Result<Unit> = withContext(ioDispatcher) {
        val cleanContent = content.trim()
        if (cleanContent.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Memory content cannot be empty."))
        }
        if (MemoryManager.containsPotentiallySensitiveInfo(cleanContent) && !sensitiveApproved) {
            return@withContext Result.failure(SensitiveMemoryConsentRequiredException())
        }
        val normalizedCandidate = MemoryManager.normalizeForDuplicateCheck(cleanContent)
        val existing = memoryDao.getAllMemoryItemsOnce()
        if (existing.any { it.id != id && MemoryManager.normalizeForDuplicateCheck(it.content) == normalizedCandidate }) {
            return@withContext Result.failure(DuplicateMemoryException())
        }
        val cleanCategory = category.trim().ifEmpty { "Preference" }
        runCatching {
            memoryDao.updateMemoryItem(
                id = id,
                category = cleanCategory.take(32),
                content = cleanContent.take(300),
                updatedAt = System.currentTimeMillis(),
                sensitiveApproved = sensitiveApproved
            )
        }
    }

    override suspend fun deleteMemoryItem(id: String) = withContext(ioDispatcher) {
        memoryDao.deleteMemoryItemById(id)
    }

    override suspend fun clearAllMemory() = withContext(ioDispatcher) {
        memoryDao.clearAllMemory()
    }

    override suspend fun getAllMemorySnapshot(): List<MemoryItem> = withContext(ioDispatcher) {
        memoryDao.getAllMemoryItemsOnce().map {
            MemoryItem(
                id = it.id,
                category = it.category,
                content = it.content,
                createdAtMillis = it.createdAtMillis,
                updatedAtMillis = it.updatedAtMillis,
                isSensitiveApproved = it.isSensitiveApproved,
                source = it.source
            )
        }
    }

    override suspend fun exportMemoryJson(): String = withContext(ioDispatcher) {
        val items = memoryDao.getAllMemoryItemsOnce().map {
            MemoryBackupItem(
                id = it.id,
                category = it.category,
                content = it.content,
                createdAtMillis = it.createdAtMillis,
                updatedAtMillis = it.updatedAtMillis,
                isSensitiveApproved = it.isSensitiveApproved,
                source = it.source
            )
        }
        moshi.adapter(MemoryBackupPayload::class.java).indent("  ").toJson(
            MemoryBackupPayload(
                exportedAtMillis = System.currentTimeMillis(),
                items = items
            )
        )
    }

    override suspend fun importMemoryJson(json: String): Result<Int> = withContext(ioDispatcher) {
        runCatching {
            val payload = moshi.adapter(MemoryBackupPayload::class.java).fromJson(json)
                ?: throw IllegalArgumentException("Invalid memory backup JSON.")
            val existingNormalized = memoryDao.getAllMemoryItemsOnce()
                .map { MemoryManager.normalizeForDuplicateCheck(it.content) }
                .toMutableSet()
            var importedCount = 0
            payload.items.forEach { item ->
                val clean = item.content.trim()
                val norm = MemoryManager.normalizeForDuplicateCheck(clean)
                if (clean.isNotEmpty() && norm !in existingNormalized) {
                    if (!MemoryManager.containsPotentiallySensitiveInfo(clean) || item.isSensitiveApproved) {
                        memoryDao.insertMemoryItem(
                            MemoryItemEntity(
                                id = item.id.ifBlank { UUID.randomUUID().toString() },
                                category = item.category.ifBlank { "Preference" }.take(32),
                                content = clean.take(300),
                                createdAtMillis = item.createdAtMillis,
                                updatedAtMillis = item.updatedAtMillis,
                                isSensitiveApproved = item.isSensitiveApproved,
                                source = item.source.ifBlank { "Imported" }.take(32)
                            )
                        )
                        existingNormalized.add(norm)
                        importedCount++
                    }
                }
            }
            importedCount
        }
    }
}

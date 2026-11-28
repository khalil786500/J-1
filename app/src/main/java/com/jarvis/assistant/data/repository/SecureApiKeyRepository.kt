package com.jarvis.assistant.data.repository

import com.jarvis.assistant.data.local.ApiKeyDataStore
import com.jarvis.assistant.data.local.EncryptedApiKeyRecord
import com.jarvis.assistant.data.security.KeystoreCryptoManager
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.ApiConnectionDiagnostics
import com.jarvis.assistant.domain.model.ApiUsageSnapshot
import com.jarvis.assistant.domain.model.ConnectionState
import com.jarvis.assistant.domain.model.SecurityEventType
import com.jarvis.assistant.domain.model.StoredApiKeyMeta
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.UUID

class SecureApiKeyRepository(
    private val dataStore: ApiKeyDataStore,
    private val cryptoManager: KeystoreCryptoManager,
    private val llmGatewayProvider: () -> LlmGateway,
    private val onSecurityEvent: ((SecurityEventType, String) -> Unit)? = null
) : ApiKeyRepository {

    private val _diagnostics = MutableStateFlow(ApiConnectionDiagnostics())
    override val diagnostics: StateFlow<ApiConnectionDiagnostics> = _diagnostics.asStateFlow()

    override val storedKeys: Flow<List<StoredApiKeyMeta>> = dataStore.keyRecordsFlow.map { records ->
        records.map { record ->
            val preview = if (record.maskedPreview == "••••••••") {
                cryptoManager.decryptFromBase64(record.encryptedBase64)?.let(::maskKeyForDisplay)
                    ?: record.maskedPreview
            } else {
                record.maskedPreview
            }
            StoredApiKeyMeta(
                id = record.id,
                label = record.label,
                maskedPreview = preview,
                createdAtMillis = record.createdAtMillis,
                isActive = record.isActive
            )
        }
    }

    override val hasApiKey: Flow<Boolean> = dataStore.keyRecordsFlow.map { records ->
        val active = records.firstOrNull { it.isActive } ?: records.firstOrNull()
        active != null && cryptoManager.decryptFromBase64(active.encryptedBase64) != null
    }

    override val maskedApiKey: Flow<String?> = dataStore.keyRecordsFlow.map { records ->
        val active = records.firstOrNull { it.isActive } ?: records.firstOrNull()
        if (active == null) {
            null
        } else {
            val plain = cryptoManager.decryptFromBase64(active.encryptedBase64)
            plain?.let(::maskKeyForDisplay)
        }
    }

    override suspend fun saveApiKey(rawKey: String, label: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val sanitized = rawKey.trim()
            if (sanitized.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("API key cannot be empty."))
            }
            val cleanLabel = label.trim().ifEmpty { "Gemini Key" }.take(32)
            runCatching {
                val encrypted = cryptoManager.encryptToBase64(sanitized)
                val existing = dataStore.getRecordsSnapshot().map { it.copy(isActive = false) }
                val newRecord = EncryptedApiKeyRecord(
                    id = UUID.randomUUID().toString(),
                    label = cleanLabel,
                    encryptedBase64 = encrypted,
                    maskedPreview = maskKeyForDisplay(sanitized),
                    createdAtMillis = System.currentTimeMillis(),
                    isActive = true
                )
                dataStore.saveRecords(existing + newRecord)
                _diagnostics.update {
                    it.copy(
                        state = ConnectionState.UNTESTED,
                        statusMessage = "New active key saved — ready to test or chat",
                        lastErrorDetail = null
                    )
                }
                onSecurityEvent?.invoke(
                    SecurityEventType.API_KEY_SAVED,
                    "Encrypted Gemini API key '$cleanLabel' stored in Android Keystore."
                )
            }
        }

    override suspend fun updateApiKey(
        keyId: String,
        newRawKey: String?,
        newLabel: String?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val records = dataStore.getRecordsSnapshot()
        val target = records.firstOrNull { it.id == keyId }
            ?: return@withContext Result.failure(IllegalArgumentException("Key entry not found."))

        val updatedKeyText = newRawKey?.trim()?.takeIf { it.isNotEmpty() }
        val updatedLabel = newLabel?.trim()?.takeIf { it.isNotEmpty() }?.take(32)

        if (updatedKeyText == null && updatedLabel == null) {
            return@withContext Result.failure(IllegalArgumentException("Provide a new key or label to update."))
        }

        runCatching {
            val newEncrypted = if (updatedKeyText != null) {
                cryptoManager.encryptToBase64(updatedKeyText)
            } else {
                target.encryptedBase64
            }
            val newMask = if (updatedKeyText != null) {
                maskKeyForDisplay(updatedKeyText)
            } else {
                target.maskedPreview
            }
            val updatedList = records.map { rec ->
                if (rec.id == keyId) {
                    rec.copy(
                        label = updatedLabel ?: rec.label,
                        encryptedBase64 = newEncrypted,
                        maskedPreview = newMask
                    )
                } else {
                    rec
                }
            }
            dataStore.saveRecords(updatedList)
        }
    }

    override suspend fun setActiveKey(keyId: String) = withContext(Dispatchers.IO) {
        val records = dataStore.getRecordsSnapshot()
        if (records.none { it.id == keyId }) return@withContext
        val updated = records.map { it.copy(isActive = it.id == keyId) }
        dataStore.saveRecords(updated)
        _diagnostics.update {
            it.copy(
                state = ConnectionState.UNTESTED,
                statusMessage = "Switched active API key",
                lastErrorDetail = null
            )
        }
    }

    override suspend fun getApiKey(): String? = withContext(Dispatchers.IO) {
        val records = dataStore.getRecordsSnapshot()
        val active = records.firstOrNull { it.isActive } ?: records.firstOrNull() ?: return@withContext null
        val decrypted = cryptoManager.decryptFromBase64(active.encryptedBase64)?.trim()
        if (decrypted.isNullOrEmpty()) {
            // Remove unreadable ciphertext (e.g., after keystore invalidation)
            deleteApiKey(active.id)
            null
        } else {
            decrypted
        }
    }

    override suspend fun deleteApiKey(keyId: String?) = withContext(Dispatchers.IO) {
        val records = dataStore.getRecordsSnapshot()
        val targetId = keyId ?: records.firstOrNull { it.isActive }?.id ?: records.firstOrNull()?.id
        if (targetId == null) {
            deleteAllKeys()
            return@withContext
        }
        val remaining = records.filterNot { it.id == targetId }
        if (remaining.isEmpty()) {
            deleteAllKeys()
        } else {
            val hasActive = remaining.any { it.isActive }
            val normalized = if (hasActive) {
                remaining
            } else {
                remaining.mapIndexed { index, rec -> rec.copy(isActive = index == 0) }
            }
            dataStore.saveRecords(normalized)
            onSecurityEvent?.invoke(
                SecurityEventType.API_KEY_DELETED,
                "Removed stored Gemini API key entry."
            )
        }
    }

    override suspend fun deleteAllKeys() = withContext(Dispatchers.IO) {
        dataStore.clearAll()
        cryptoManager.deleteKey()
        _diagnostics.value = ApiConnectionDiagnostics()
        onSecurityEvent?.invoke(
            SecurityEventType.API_KEY_DELETED,
            "All encrypted Gemini API keys wiped from storage."
        )
    }

    override suspend fun testActiveConnection(modelId: String, timeoutSeconds: Int): Result<String> =
        withContext(Dispatchers.IO) {
            val key = getApiKey()
            if (key.isNullOrBlank()) {
                _diagnostics.update {
                    it.copy(
                        state = ConnectionState.FAILED,
                        statusMessage = "No active API key configured",
                        lastErrorDetail = "Add and select an API key first.",
                        lastCheckedAtMillis = System.currentTimeMillis()
                    )
                }
                return@withContext Result.failure(IllegalStateException("No active API key configured"))
            }

            _diagnostics.update {
                it.copy(
                    state = ConnectionState.TESTING,
                    statusMessage = "Verifying connection with $modelId…",
                    lastErrorDetail = null
                )
            }

            val result = llmGatewayProvider().testConnection(
                modelId = modelId,
                apiKey = key,
                timeoutSeconds = timeoutSeconds
            )

            result.fold(
                onSuccess = { modelName ->
                    _diagnostics.update {
                        it.copy(
                            state = ConnectionState.CONNECTED,
                            statusMessage = "Connected · $modelName",
                            lastErrorDetail = null,
                            lastCheckedAtMillis = System.currentTimeMillis()
                        )
                    }
                },
                onFailure = { error ->
                    _diagnostics.update {
                        it.copy(
                            state = ConnectionState.FAILED,
                            statusMessage = "Connection failed",
                            lastErrorDetail = error.message ?: "Unable to reach Gemini API",
                            lastCheckedAtMillis = System.currentTimeMillis()
                        )
                    }
                }
            )
            result
        }

    override fun recordUsage(promptTokens: Int?, candidateTokens: Int?, totalTokens: Int?) {
        _diagnostics.update { current ->
            current.copy(
                state = ConnectionState.CONNECTED,
                statusMessage = "Last request succeeded",
                lastErrorDetail = null,
                lastCheckedAtMillis = System.currentTimeMillis(),
                usageSnapshot = ApiUsageSnapshot(
                    lastPromptTokens = promptTokens ?: current.usageSnapshot.lastPromptTokens,
                    lastCandidateTokens = candidateTokens ?: current.usageSnapshot.lastCandidateTokens,
                    lastTotalTokens = totalTokens ?: current.usageSnapshot.lastTotalTokens,
                    totalSessionRequests = current.usageSnapshot.totalSessionRequests + 1
                )
            )
        }
    }

    override fun recordError(errorMessage: String) {
        _diagnostics.update { current ->
            current.copy(
                state = ConnectionState.FAILED,
                statusMessage = "Last request failed",
                lastErrorDetail = errorMessage,
                lastCheckedAtMillis = System.currentTimeMillis()
            )
        }
    }

    companion object {
        internal fun maskKeyForDisplay(key: String): String {
            val trimmed = key.trim()
            if (trimmed.length <= 8) {
                return "••••••••"
            }
            val prefix = trimmed.take(4)
            val suffix = trimmed.takeLast(4)
            return "$prefix••••••••$suffix"
        }
    }
}

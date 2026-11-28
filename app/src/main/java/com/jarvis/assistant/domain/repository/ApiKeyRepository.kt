package com.jarvis.assistant.domain.repository

import com.jarvis.assistant.domain.model.ApiConnectionDiagnostics
import com.jarvis.assistant.domain.model.StoredApiKeyMeta
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface ApiKeyRepository {
    val storedKeys: Flow<List<StoredApiKeyMeta>>
    val hasApiKey: Flow<Boolean>
    val maskedApiKey: Flow<String?>
    val diagnostics: StateFlow<ApiConnectionDiagnostics>

    suspend fun saveApiKey(rawKey: String, label: String = "Primary Key"): Result<Unit>
    suspend fun updateApiKey(keyId: String, newRawKey: String?, newLabel: String?): Result<Unit>
    suspend fun setActiveKey(keyId: String)
    suspend fun getApiKey(): String?
    suspend fun deleteApiKey(keyId: String? = null)
    suspend fun deleteAllKeys()
    suspend fun testActiveConnection(modelId: String, timeoutSeconds: Int): Result<String>
    fun recordUsage(promptTokens: Int?, candidateTokens: Int?, totalTokens: Int?)
    fun recordError(errorMessage: String)
}

package com.jarvis.assistant.domain.model

data class StoredApiKeyMeta(
    val id: String,
    val label: String,
    val maskedPreview: String,
    val createdAtMillis: Long,
    val isActive: Boolean
)

enum class ConnectionState {
    UNTESTED,
    TESTING,
    CONNECTED,
    FAILED
}

data class ApiUsageSnapshot(
    val lastPromptTokens: Int? = null,
    val lastCandidateTokens: Int? = null,
    val lastTotalTokens: Int? = null,
    val totalSessionRequests: Int = 0
)

data class ApiConnectionDiagnostics(
    val state: ConnectionState = ConnectionState.UNTESTED,
    val statusMessage: String = "Connection not tested yet",
    val lastErrorDetail: String? = null,
    val lastCheckedAtMillis: Long? = null,
    val usageSnapshot: ApiUsageSnapshot = ApiUsageSnapshot()
)

package com.jarvis.assistant.domain.repository

import com.jarvis.assistant.domain.model.AutomationAuditRecord
import com.jarvis.assistant.domain.model.BackgroundWorkRecord
import com.jarvis.assistant.domain.model.BackgroundWorkStatus
import com.jarvis.assistant.domain.model.BackgroundWorkType
import com.jarvis.assistant.domain.model.SecurityEvent
import kotlinx.coroutines.flow.Flow

interface SecurityEventRepository {
    fun observeEvents(limit: Int = 50): Flow<List<SecurityEvent>>
    suspend fun logEvent(event: SecurityEvent)
    suspend fun clearEvents()
}

interface AutomationAuditRepository {
    fun observeAuditLogs(limit: Int = 50): Flow<List<AutomationAuditRecord>>
    suspend fun logExecution(record: AutomationAuditRecord)
    suspend fun clearLogs()
}

interface BackgroundWorkRepository {
    fun observeWorkRecords(): Flow<List<BackgroundWorkRecord>>
    suspend fun updateWorkStatus(
        type: BackgroundWorkType,
        status: BackgroundWorkStatus,
        summary: String,
        nextAttemptHint: String = "",
        incrementRunCount: Boolean = false
    )
    suspend fun clearRecords()
}

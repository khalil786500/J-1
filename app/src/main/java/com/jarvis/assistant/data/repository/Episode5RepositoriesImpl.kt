package com.jarvis.assistant.data.repository

import com.jarvis.assistant.data.local.db.AutomationAuditDao
import com.jarvis.assistant.data.local.db.AutomationAuditEntity
import com.jarvis.assistant.data.local.db.BackgroundWorkDao
import com.jarvis.assistant.data.local.db.BackgroundWorkEntity
import com.jarvis.assistant.data.local.db.SecurityEventDao
import com.jarvis.assistant.data.local.db.SecurityEventEntity
import com.jarvis.assistant.domain.model.AutomationAuditRecord
import com.jarvis.assistant.domain.model.BackgroundWorkRecord
import com.jarvis.assistant.domain.model.BackgroundWorkStatus
import com.jarvis.assistant.domain.model.BackgroundWorkType
import com.jarvis.assistant.domain.model.CommandCategory
import com.jarvis.assistant.domain.model.SecurityEvent
import com.jarvis.assistant.domain.model.SecurityEventSeverity
import com.jarvis.assistant.domain.model.SecurityEventType
import com.jarvis.assistant.domain.repository.AutomationAuditRepository
import com.jarvis.assistant.domain.repository.BackgroundWorkRepository
import com.jarvis.assistant.domain.repository.SecurityEventRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomSecurityEventRepository(
    private val dao: SecurityEventDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : SecurityEventRepository {

    override fun observeEvents(limit: Int): Flow<List<SecurityEvent>> =
        dao.observeEvents(limit).map { rows ->
            rows.map { row ->
                SecurityEvent(
                    id = row.id,
                    type = enumValues<SecurityEventType>().firstOrNull { it.name == row.type }
                        ?: SecurityEventType.APP_LOCKED_MANUAL,
                    message = row.message,
                    severity = enumValues<SecurityEventSeverity>().firstOrNull { it.name == row.severity }
                        ?: SecurityEventSeverity.INFO,
                    timestamp = row.timestampMillis
                )
            }
        }

    override suspend fun logEvent(event: SecurityEvent) = withContext(ioDispatcher) {
        dao.insertEvent(
            SecurityEventEntity(
                id = event.id,
                type = event.type.name,
                message = event.message.take(280),
                severity = event.severity.name,
                timestampMillis = event.timestamp
            )
        )
    }

    override suspend fun clearEvents() = withContext(ioDispatcher) {
        dao.clearEvents()
    }
}

class RoomAutomationAuditRepository(
    private val dao: AutomationAuditDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AutomationAuditRepository {

    override fun observeAuditLogs(limit: Int): Flow<List<AutomationAuditRecord>> =
        dao.observeLogs(limit).map { rows ->
            rows.map { row ->
                AutomationAuditRecord(
                    id = row.id,
                    commandText = row.commandText,
                    category = enumValues<CommandCategory>().firstOrNull { it.name == row.category }
                        ?: CommandCategory.AI_QUERY,
                    succeeded = row.succeeded,
                    verificationMessage = row.verificationMessage,
                    timestamp = row.timestampMillis
                )
            }
        }

    override suspend fun logExecution(record: AutomationAuditRecord) = withContext(ioDispatcher) {
        dao.insertLog(
            AutomationAuditEntity(
                id = record.id,
                commandText = record.commandText.take(240),
                category = record.category.name,
                succeeded = record.succeeded,
                verificationMessage = record.verificationMessage.take(320),
                timestampMillis = record.timestamp
            )
        )
    }

    override suspend fun clearLogs() = withContext(ioDispatcher) {
        dao.clearLogs()
    }
}

class RoomBackgroundWorkRepository(
    private val dao: BackgroundWorkDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : BackgroundWorkRepository {

    override fun observeWorkRecords(): Flow<List<BackgroundWorkRecord>> =
        dao.observeRecords().map { rows ->
            val mapByType = rows.associateBy { it.workType }
            BackgroundWorkType.entries.map { type ->
                val entity = mapByType[type.name]
                if (entity != null) {
                    BackgroundWorkRecord(
                        workType = type,
                        status = enumValues<BackgroundWorkStatus>().firstOrNull { it.name == entity.status }
                            ?: BackgroundWorkStatus.IDLE,
                        lastRunAt = entity.lastRunAtMillis,
                        nextAttemptHint = entity.nextAttemptHint,
                        summary = entity.summary,
                        runCount = entity.runCount
                    )
                } else {
                    BackgroundWorkRecord(
                        workType = type,
                        status = BackgroundWorkStatus.IDLE,
                        lastRunAt = null,
                        nextAttemptHint = "Scheduled periodically",
                        summary = "Awaiting first scheduled run",
                        runCount = 0
                    )
                }
            }
        }

    override suspend fun updateWorkStatus(
        type: BackgroundWorkType,
        status: BackgroundWorkStatus,
        summary: String,
        nextAttemptHint: String,
        incrementRunCount: Boolean
    ) = withContext(ioDispatcher) {
        val current = dao.getRecord(type.name)
        val count = (current?.runCount ?: 0) + if (incrementRunCount) 1 else 0
        dao.upsertRecord(
            BackgroundWorkEntity(
                workType = type.name,
                status = status.name,
                lastRunAtMillis = System.currentTimeMillis(),
                nextAttemptHint = nextAttemptHint.take(120),
                summary = summary.take(240),
                runCount = count
            )
        )
    }

    override suspend fun clearRecords() = withContext(ioDispatcher) {
        dao.clearRecords()
    }
}

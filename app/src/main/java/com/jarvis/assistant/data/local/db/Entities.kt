package com.jarvis.assistant.data.local.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val folderName: String = "General",
    val isPinned: Boolean = false,
    val summary: String = ""
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["conversationId"])]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val content: String,
    val timestampMillis: Long
)

@Entity(tableName = "memory_items")
data class MemoryItemEntity(
    @PrimaryKey val id: String,
    val category: String,
    val content: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long = createdAtMillis,
    val isSensitiveApproved: Boolean = false,
    val source: String = "User"
)

@Entity(
    tableName = "tasks",
    indices = [Index(value = ["isCompleted"]), Index(value = ["dueAtMillis"])]
)
data class TaskEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val priority: String = "MEDIUM",
    val category: String = "General",
    val dueAtMillis: Long? = null,
    val reminderId: String? = null,
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(
    tableName = "reminders",
    indices = [Index(value = ["status"]), Index(value = ["triggerAtMillis"])]
)
data class ReminderEntity(
    @PrimaryKey val id: String,
    val title: String,
    val notes: String = "",
    val triggerAtMillis: Long,
    val repeatInterval: String = "ONCE",
    val timeZoneId: String,
    val linkedTaskId: String? = null,
    val status: String = "SCHEDULED",
    val isExactRequested: Boolean = true,
    val executionMode: String = "INEXACT_BATTERY_SAVED",
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "assistant_documents")
data class AssistantDocumentEntity(
    @PrimaryKey val id: String,
    val displayName: String,
    val mimeType: String,
    val uriString: String,
    val extractedSummary: String = "",
    val characterCount: Int = 0,
    val lastAccessedMillis: Long,
    val createdAtMillis: Long
)

data class ConversationWithCountRow(
    val id: String,
    val title: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val messageCount: Int,
    val folderName: String = "General",
    val isPinned: Boolean = false,
    val summary: String = ""
)

@Entity(
    tableName = "security_events",
    indices = [Index(value = ["timestampMillis"])]
)
data class SecurityEventEntity(
    @PrimaryKey val id: String,
    val type: String,
    val message: String,
    val severity: String,
    val timestampMillis: Long
)

@Entity(
    tableName = "automation_audit_logs",
    indices = [Index(value = ["timestampMillis"])]
)
data class AutomationAuditEntity(
    @PrimaryKey val id: String,
    val commandText: String,
    val category: String,
    val succeeded: Boolean,
    val verificationMessage: String,
    val timestampMillis: Long
)

@Entity(tableName = "background_work_records")
data class BackgroundWorkEntity(
    @PrimaryKey val workType: String,
    val status: String,
    val lastRunAtMillis: Long?,
    val nextAttemptHint: String,
    val summary: String,
    val runCount: Int
)

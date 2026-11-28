package com.jarvis.assistant.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {

    @Query(
        """
        SELECT c.id, c.title, c.createdAtMillis, c.updatedAtMillis,
               (SELECT COUNT(*) FROM messages m WHERE m.conversationId = c.id) AS messageCount,
               c.folderName, c.isPinned, c.summary
        FROM conversations c
        ORDER BY c.isPinned DESC, c.updatedAtMillis DESC
        """
    )
    fun observeConversations(): Flow<List<ConversationWithCountRow>>

    @Query("SELECT * FROM conversations ORDER BY isPinned DESC, updatedAtMillis DESC")
    suspend fun getAllConversationsOnce(): List<ConversationEntity>

    @Query("SELECT * FROM conversations WHERE id = :id LIMIT 1")
    suspend fun getConversationById(id: String): ConversationEntity?

    @Query(
        """
        SELECT DISTINCT c.id, c.title, c.createdAtMillis, c.updatedAtMillis,
               (SELECT COUNT(*) FROM messages m2 WHERE m2.conversationId = c.id) AS messageCount,
               c.folderName, c.isPinned, c.summary
        FROM conversations c
        LEFT JOIN messages m ON m.conversationId = c.id
        WHERE c.title LIKE '%' || :query || '%'
           OR c.summary LIKE '%' || :query || '%'
           OR c.folderName LIKE '%' || :query || '%'
           OR m.content LIKE '%' || :query || '%'
        ORDER BY c.isPinned DESC, c.updatedAtMillis DESC
        """
    )
    suspend fun searchConversationsAndMessages(query: String): List<ConversationWithCountRow>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Query("UPDATE conversations SET title = :newTitle, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun renameConversation(id: String, newTitle: String, updatedAt: Long)

    @Query("UPDATE conversations SET isPinned = :pinned, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateConversationPinned(id: String, pinned: Boolean, updatedAt: Long)

    @Query("UPDATE conversations SET folderName = :folderName, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateConversationFolder(id: String, folderName: String, updatedAt: Long)

    @Query("UPDATE conversations SET summary = :summary, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateConversationSummary(id: String, summary: String, updatedAt: Long)

    @Query("UPDATE conversations SET updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun touchConversation(id: String, updatedAt: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun deleteConversationById(id: String)

    @Query("DELETE FROM conversations")
    suspend fun deleteAllConversations()

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestampMillis ASC")
    fun observeMessagesForConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestampMillis ASC")
    suspend fun getMessagesForConversationOnce(conversationId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessages(messages: List<MessageEntity>)

    @Query("UPDATE messages SET content = :newContent WHERE id = :messageId")
    suspend fun updateMessageContent(messageId: String, newContent: String)

    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): MessageEntity?

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun clearMessagesForConversation(conversationId: String)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory_items ORDER BY createdAtMillis DESC")
    fun observeMemoryItems(): Flow<List<MemoryItemEntity>>

    @Query("SELECT * FROM memory_items ORDER BY createdAtMillis DESC")
    suspend fun getAllMemoryItemsOnce(): List<MemoryItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemoryItem(item: MemoryItemEntity)

    @Query(
        "UPDATE memory_items SET category = :category, content = :content, updatedAtMillis = :updatedAt, isSensitiveApproved = :sensitiveApproved WHERE id = :id"
    )
    suspend fun updateMemoryItem(
        id: String,
        category: String,
        content: String,
        updatedAt: Long,
        sensitiveApproved: Boolean
    )

    @Query("DELETE FROM memory_items WHERE id = :id")
    suspend fun deleteMemoryItemById(id: String)

    @Query("DELETE FROM memory_items")
    suspend fun clearAllMemory()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, updatedAtMillis DESC")
    fun observeTasks(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY isCompleted ASC, updatedAtMillis DESC")
    suspend fun getAllTasksOnce(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: String): TaskEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTask(task: TaskEntity)

    @Query("UPDATE tasks SET isCompleted = :completed, completedAtMillis = :completedAt, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateCompletion(id: String, completed: Boolean, completedAt: Long?, updatedAt: Long)

    @Query("UPDATE tasks SET reminderId = :reminderId, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateLinkedReminder(id: String, reminderId: String?, updatedAt: Long)

    @Query("DELETE FROM tasks WHERE id = :id")
    suspend fun deleteTaskById(id: String)

    @Query("DELETE FROM tasks WHERE isCompleted = 1")
    suspend fun clearCompletedTasks()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY triggerAtMillis ASC")
    fun observeReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE status = 'SCHEDULED' ORDER BY triggerAtMillis ASC")
    suspend fun getScheduledRemindersOnce(): List<ReminderEntity>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getReminderById(id: String): ReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminder(reminder: ReminderEntity)

    @Query("UPDATE reminders SET status = :status, triggerAtMillis = :triggerAtMillis, updatedAtMillis = :updatedAt WHERE id = :id")
    suspend fun updateStatusAndTrigger(id: String, status: String, triggerAtMillis: Long, updatedAt: Long)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteReminderById(id: String)

    @Query("DELETE FROM reminders WHERE status != 'SCHEDULED'")
    suspend fun clearHistory()
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM assistant_documents ORDER BY lastAccessedMillis DESC")
    fun observeDocuments(): Flow<List<AssistantDocumentEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: AssistantDocumentEntity)

    @Query("UPDATE assistant_documents SET extractedSummary = :summary, lastAccessedMillis = :accessedAt WHERE id = :id")
    suspend fun updateSummary(id: String, summary: String, accessedAt: Long)

    @Query("DELETE FROM assistant_documents WHERE id = :id")
    suspend fun deleteDocumentById(id: String)
}

@Dao
interface SecurityEventDao {
    @Query("SELECT * FROM security_events ORDER BY timestampMillis DESC LIMIT :limit")
    fun observeEvents(limit: Int): Flow<List<SecurityEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: SecurityEventEntity)

    @Query("DELETE FROM security_events")
    suspend fun clearEvents()
}

@Dao
interface AutomationAuditDao {
    @Query("SELECT * FROM automation_audit_logs ORDER BY timestampMillis DESC LIMIT :limit")
    fun observeLogs(limit: Int): Flow<List<AutomationAuditEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: AutomationAuditEntity)

    @Query("DELETE FROM automation_audit_logs")
    suspend fun clearLogs()
}

@Dao
interface BackgroundWorkDao {
    @Query("SELECT * FROM background_work_records ORDER BY workType ASC")
    fun observeRecords(): Flow<List<BackgroundWorkEntity>>

    @Query("SELECT * FROM background_work_records WHERE workType = :workType LIMIT 1")
    suspend fun getRecord(workType: String): BackgroundWorkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecord(record: BackgroundWorkEntity)

    @Query("DELETE FROM background_work_records")
    suspend fun clearRecords()
}

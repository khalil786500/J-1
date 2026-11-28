package com.jarvis.assistant.data.local.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ConversationEntity::class,
        MessageEntity::class,
        MemoryItemEntity::class,
        TaskEntity::class,
        ReminderEntity::class,
        AssistantDocumentEntity::class,
        SecurityEventEntity::class,
        AutomationAuditEntity::class,
        BackgroundWorkEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class JarvisDatabase : RoomDatabase() {
    abstract fun conversationDao(): ConversationDao
    abstract fun memoryDao(): MemoryDao
    abstract fun taskDao(): TaskDao
    abstract fun reminderDao(): ReminderDao
    abstract fun documentDao(): DocumentDao
    abstract fun securityEventDao(): SecurityEventDao
    abstract fun automationAuditDao(): AutomationAuditDao
    abstract fun backgroundWorkDao(): BackgroundWorkDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE conversations ADD COLUMN folderName TEXT NOT NULL DEFAULT 'General'")
                db.execSQL("ALTER TABLE conversations ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE conversations ADD COLUMN summary TEXT NOT NULL DEFAULT ''")

                db.execSQL("ALTER TABLE memory_items ADD COLUMN updatedAtMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE memory_items SET updatedAtMillis = createdAtMillis WHERE updatedAtMillis = 0")
                db.execSQL("ALTER TABLE memory_items ADD COLUMN isSensitiveApproved INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE memory_items ADD COLUMN source TEXT NOT NULL DEFAULT 'User'")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tasks (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        priority TEXT NOT NULL,
                        category TEXT NOT NULL,
                        dueAtMillis INTEGER,
                        reminderId TEXT,
                        isCompleted INTEGER NOT NULL,
                        completedAtMillis INTEGER,
                        createdAtMillis INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tasks_isCompleted ON tasks(isCompleted)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tasks_dueAtMillis ON tasks(dueAtMillis)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS reminders (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        notes TEXT NOT NULL,
                        triggerAtMillis INTEGER NOT NULL,
                        repeatInterval TEXT NOT NULL,
                        timeZoneId TEXT NOT NULL,
                        linkedTaskId TEXT,
                        status TEXT NOT NULL,
                        isExactRequested INTEGER NOT NULL,
                        executionMode TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reminders_status ON reminders(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reminders_triggerAtMillis ON reminders(triggerAtMillis)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS assistant_documents (
                        id TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        uriString TEXT NOT NULL,
                        extractedSummary TEXT NOT NULL,
                        characterCount INTEGER NOT NULL,
                        lastAccessedMillis INTEGER NOT NULL,
                        createdAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS security_events (
                        id TEXT NOT NULL PRIMARY KEY,
                        type TEXT NOT NULL,
                        message TEXT NOT NULL,
                        severity TEXT NOT NULL,
                        timestampMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_security_events_timestampMillis ON security_events(timestampMillis)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS automation_audit_logs (
                        id TEXT NOT NULL PRIMARY KEY,
                        commandText TEXT NOT NULL,
                        category TEXT NOT NULL,
                        succeeded INTEGER NOT NULL,
                        verificationMessage TEXT NOT NULL,
                        timestampMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_automation_audit_logs_timestampMillis ON automation_audit_logs(timestampMillis)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS background_work_records (
                        workType TEXT NOT NULL PRIMARY KEY,
                        status TEXT NOT NULL,
                        lastRunAtMillis INTEGER,
                        nextAttemptHint TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        runCount INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun create(context: Context): JarvisDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                JarvisDatabase::class.java,
                "jarvis_assistant.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}

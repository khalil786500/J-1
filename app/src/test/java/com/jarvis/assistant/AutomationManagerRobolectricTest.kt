package com.jarvis.assistant

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.jarvis.assistant.data.automation.AutomationManager
import com.jarvis.assistant.data.local.db.MemoryDao
import com.jarvis.assistant.data.local.db.MemoryItemEntity
import com.jarvis.assistant.data.remote.NetworkModule
import com.jarvis.assistant.data.repository.MemoryManager
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.data.repository.RoomMemoryRepository
import com.jarvis.assistant.domain.model.AssistantReminder
import com.jarvis.assistant.domain.model.AssistantTask
import com.jarvis.assistant.domain.model.AutomationCommandId
import com.jarvis.assistant.domain.model.AutomationExecutionStatus
import com.jarvis.assistant.domain.model.AutomationRequest
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.ReminderStatus
import com.jarvis.assistant.domain.model.ScheduleExecutionMode
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.domain.model.ThemeMode
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.ReminderRepository
import com.jarvis.assistant.domain.repository.TaskRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AutomationManagerRobolectricTest {

    private class FakeTaskRepo : TaskRepository {
        private val flow = MutableStateFlow<List<AssistantTask>>(emptyList())
        override val tasks: Flow<List<AssistantTask>> = flow
        override suspend fun createTask(
            title: String,
            description: String,
            priority: TaskPriority,
            category: String,
            dueAtMillis: Long?,
            reminderId: String?
        ): Result<AssistantTask> {
            val task = AssistantTask(UUID.randomUUID().toString(), title, description, priority, category, dueAtMillis, reminderId)
            flow.value = flow.value + task
            return Result.success(task)
        }
        override suspend fun updateTask(task: AssistantTask): Result<Unit> = Result.success(Unit)
        override suspend fun setTaskCompleted(taskId: String, completed: Boolean): Result<Unit> {
            flow.value = flow.value.map { if (it.id == taskId) it.copy(isCompleted = completed) else it }
            return Result.success(Unit)
        }
        override suspend fun linkReminder(taskId: String, reminderId: String?) {}
        override suspend fun deleteTask(taskId: String) {}
        override suspend fun clearCompletedTasks() {}
        override suspend fun getTasksSnapshot(): List<AssistantTask> = flow.value
    }

    private class FakeReminderRepo : ReminderRepository {
        private val flow = MutableStateFlow<List<AssistantReminder>>(emptyList())
        override val reminders: Flow<List<AssistantReminder>> = flow
        override suspend fun createReminder(
            title: String,
            notes: String,
            triggerAtMillis: Long,
            repeatInterval: ReminderRepeat,
            timeZoneId: String,
            linkedTaskId: String?,
            exactRequested: Boolean,
            executionMode: ScheduleExecutionMode
        ): Result<AssistantReminder> {
            val reminder = AssistantReminder(
                id = UUID.randomUUID().toString(),
                title = title,
                notes = notes,
                triggerAtMillis = triggerAtMillis,
                repeatInterval = repeatInterval,
                timeZoneId = timeZoneId,
                linkedTaskId = linkedTaskId,
                isExactRequested = exactRequested,
                executionMode = executionMode
            )
            flow.value = flow.value + reminder
            return Result.success(reminder)
        }
        override suspend fun updateReminder(reminder: AssistantReminder): Result<Unit> {
            flow.value = flow.value.map { if (it.id == reminder.id) reminder else it }
            return Result.success(Unit)
        }
        override suspend fun markTriggered(reminderId: String, nextTriggerMillis: Long?) {}
        override suspend fun cancelReminder(reminderId: String) {
            flow.value = flow.value.map { if (it.id == reminderId) it.copy(status = ReminderStatus.CANCELLED) else it }
        }
        override suspend fun deleteReminder(reminderId: String) {}
        override suspend fun clearHistory() {}
        override suspend fun getReminderById(reminderId: String): AssistantReminder? = flow.value.firstOrNull { it.id == reminderId }
        override suspend fun getScheduledRemindersSnapshot(): List<AssistantReminder> =
            flow.value.filter { it.status == ReminderStatus.SCHEDULED }
    }

    private class FakeChatRepo : ChatRepository {
        override val conversations: Flow<List<Conversation>> = MutableStateFlow(emptyList())
        override val activeConversationId: StateFlow<String?> = MutableStateFlow("conv-1")
        override val messages: StateFlow<List<ChatMessage>> = MutableStateFlow(emptyList())
        override val streamingPartialReply: StateFlow<String?> = MutableStateFlow(null)
        var clearCount = 0
        override suspend fun initializeSession() {}
        override suspend fun createNewConversation(title: String, folderName: String): String = "conv-2"
        override suspend fun selectConversation(conversationId: String) {}
        override suspend fun renameConversation(conversationId: String, newTitle: String) {}
        override suspend fun setConversationPinned(conversationId: String, pinned: Boolean) {}
        override suspend fun moveConversationToFolder(conversationId: String, folderName: String) {}
        override suspend fun updateConversationSummary(conversationId: String, summary: String) {}
        override suspend fun searchConversations(query: String): List<Conversation> = emptyList()
        override suspend fun deleteConversation(conversationId: String) {}
        override suspend fun editMessage(messageId: String, newContent: String, regenerateIfUserMessage: Boolean): ChatResult =
            ChatResult.Success(ChatMessage(role = MessageRole.USER, content = newContent))
        override suspend fun deleteMessage(messageId: String) {}
        override suspend fun clearCurrentConversation() { clearCount++ }
        override suspend fun clearAllConversations() {}
        override suspend fun sendMessage(rawUserMessage: String): ChatResult =
            ChatResult.Success(ChatMessage(role = MessageRole.ASSISTANT, content = "ok"))
        override suspend fun retryLastMessage(): ChatResult = sendMessage("retry")
        override suspend fun regenerateLastResponse(): ChatResult = sendMessage("regen")
        override fun stopActiveGeneration() {}
        override suspend fun generateConversationSummary(conversationId: String): Result<String> = Result.success("Summary")
        override suspend fun exportConversationAsMarkdown(conversationId: String): String = ""
        override suspend fun exportAllConversationsJson(): String = "{}"
        override suspend fun importConversationsJson(json: String): Result<Int> = Result.success(0)
    }

    private class FakeMemoryDao : MemoryDao {
        private val items = MutableStateFlow<List<MemoryItemEntity>>(emptyList())
        override fun observeMemoryItems(): Flow<List<MemoryItemEntity>> = items
        override suspend fun getAllMemoryItemsOnce(): List<MemoryItemEntity> = items.value
        override suspend fun insertMemoryItem(item: MemoryItemEntity) { items.value = items.value + item }
        override suspend fun updateMemoryItem(id: String, category: String, content: String, updatedAt: Long, sensitiveApproved: Boolean) {}
        override suspend fun deleteMemoryItemById(id: String) {}
        override suspend fun clearAllMemory() { items.value = emptyList() }
    }

    private class FakePrefsRepo(initial: JarvisPreferences = JarvisPreferences()) : UserPreferencesRepository {
        private val flow = MutableStateFlow(initial)
        override val preferences: Flow<JarvisPreferences> = flow
        override suspend fun getCurrentPreferences(): JarvisPreferences = flow.value
        override suspend fun update(transform: (JarvisPreferences) -> JarvisPreferences) {
            flow.value = transform(flow.value).sanitized()
        }
        override suspend fun resetToDefaults() { flow.value = JarvisPreferences() }
        override suspend fun exportPreferencesJson(): String = "{}"
        override suspend fun importPreferencesJson(json: String): Result<Unit> = Result.success(Unit)
    }

    @Test
    fun `automation manager enforces validation, permissions, confirmation gates, and audit log`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val taskRepo = FakeTaskRepo()
        val reminderRepo = FakeReminderRepo()
        val chatRepo = FakeChatRepo()
        val prefsRepo = FakePrefsRepo(JarvisPreferences(aiAssistantEnabled = false, notificationsEnabled = false))
        val memoryManager = MemoryManager(
            RoomMemoryRepository(FakeMemoryDao(), NetworkModule.createMoshi(), UnconfinedTestDispatcher())
        )
        var notifPermissionGranted = false

        val manager = AutomationManager(
            taskRepository = taskRepo,
            reminderRepository = reminderRepo,
            reminderScheduler = ReminderScheduler(context),
            chatRepository = chatRepo,
            memoryManager = memoryManager,
            preferencesRepository = prefsRepo,
            notificationPermissionChecker = { notifPermissionGranted }
        )

        // 1. Validation failure
        val invalidTask = manager.execute(
            AutomationRequest(AutomationCommandId.CREATE_TASK, mapOf("title" to "   "), origin = "UI")
        )
        assertEquals(AutomationExecutionStatus.VALIDATION_ERROR, invalidTask.status)

        // 2. Permission blocked on AI disabled and notifications denied
        val blockedSummary = manager.execute(AutomationRequest(AutomationCommandId.SUMMARIZE_CONVERSATION))
        assertEquals(AutomationExecutionStatus.BLOCKED_PERMISSION, blockedSummary.status)

        val blockedReminder = manager.execute(
            AutomationRequest(
                AutomationCommandId.CREATE_REMINDER,
                mapOf("title" to "Stand up", "minutesFromNow" to "10")
            )
        )
        assertEquals(AutomationExecutionStatus.BLOCKED_PERMISSION, blockedReminder.status)

        // 3. Confirmation gate for destructive command
        val needsConfirm = manager.execute(AutomationRequest(AutomationCommandId.CLEAR_CONVERSATION, confirmed = false))
        assertEquals(AutomationExecutionStatus.NEEDS_CONFIRMATION, needsConfirm.status)
        assertEquals(0, chatRepo.clearCount)

        val confirmedClear = manager.execute(AutomationRequest(AutomationCommandId.CLEAR_CONVERSATION, confirmed = true))
        assertEquals(AutomationExecutionStatus.SUCCESS, confirmedClear.status)
        assertEquals(1, chatRepo.clearCount)

        // 4. Successful task, reminder, and preference execution
        val createdTask = manager.execute(
            AutomationRequest(
                AutomationCommandId.CREATE_TASK,
                mapOf("title" to "Review sprint board", "priority" to "HIGH"),
                origin = "Voice"
            )
        )
        assertEquals(AutomationExecutionStatus.SUCCESS, createdTask.status)
        assertEquals(1, taskRepo.getTasksSnapshot().size)

        val completedTask = manager.execute(
            AutomationRequest(AutomationCommandId.COMPLETE_TASK, mapOf("title" to "sprint"))
        )
        assertEquals(AutomationExecutionStatus.SUCCESS, completedTask.status)
        assertTrue(taskRepo.getTasksSnapshot().first().isCompleted)

        notifPermissionGranted = true
        val scheduledReminder = manager.execute(
            AutomationRequest(
                AutomationCommandId.CREATE_REMINDER,
                mapOf("title" to "Water plants", "minutesFromNow" to "15")
            )
        )
        assertEquals(AutomationExecutionStatus.SUCCESS, scheduledReminder.status)
        assertEquals(1, reminderRepo.getScheduledRemindersSnapshot().size)

        val themeSet = manager.execute(
            AutomationRequest(AutomationCommandId.SET_THEME_MODE, mapOf("themeMode" to "AMOLED_BLACK"))
        )
        assertEquals(AutomationExecutionStatus.SUCCESS, themeSet.status)
        assertEquals(ThemeMode.AMOLED_BLACK, prefsRepo.getCurrentPreferences().themeMode)

        // 5. Audit log recorded all executions
        assertTrue(manager.executionLog.value.size >= 8)
    }
}

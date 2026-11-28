package com.jarvis.assistant.domain.repository

import android.content.Context
import android.net.Uri
import com.jarvis.assistant.domain.model.AssistantDocument
import com.jarvis.assistant.domain.model.AssistantReminder
import com.jarvis.assistant.domain.model.AssistantTask
import com.jarvis.assistant.domain.model.LoadedDocumentContent
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.ScheduleExecutionMode
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.domain.model.WebSearchCredentialsMeta
import com.jarvis.assistant.domain.model.WebSearchResponse
import kotlinx.coroutines.flow.Flow

interface TaskRepository {
    val tasks: Flow<List<AssistantTask>>
    suspend fun createTask(
        title: String,
        description: String = "",
        priority: TaskPriority = TaskPriority.MEDIUM,
        category: String = "General",
        dueAtMillis: Long? = null,
        reminderId: String? = null
    ): Result<AssistantTask>

    suspend fun updateTask(task: AssistantTask): Result<Unit>
    suspend fun setTaskCompleted(taskId: String, completed: Boolean): Result<Unit>
    suspend fun linkReminder(taskId: String, reminderId: String?)
    suspend fun deleteTask(taskId: String)
    suspend fun clearCompletedTasks()
    suspend fun getTasksSnapshot(): List<AssistantTask>
}

interface ReminderRepository {
    val reminders: Flow<List<AssistantReminder>>
    suspend fun createReminder(
        title: String,
        notes: String = "",
        triggerAtMillis: Long,
        repeatInterval: ReminderRepeat = ReminderRepeat.ONCE,
        timeZoneId: String,
        linkedTaskId: String? = null,
        exactRequested: Boolean = true,
        executionMode: ScheduleExecutionMode = ScheduleExecutionMode.INEXACT_BATTERY_SAVED
    ): Result<AssistantReminder>

    suspend fun updateReminder(reminder: AssistantReminder): Result<Unit>
    suspend fun markTriggered(reminderId: String, nextTriggerMillis: Long? = null)
    suspend fun cancelReminder(reminderId: String)
    suspend fun deleteReminder(reminderId: String)
    suspend fun clearHistory()
    suspend fun getReminderById(reminderId: String): AssistantReminder?
    suspend fun getScheduledRemindersSnapshot(): List<AssistantReminder>
}

interface WebSearchCredentialsRepository {
    val credentialsMeta: Flow<WebSearchCredentialsMeta>
    suspend fun saveGoogleSearchCredentials(apiKey: String, searchEngineCx: String): Result<Unit>
    suspend fun saveSerperApiKey(apiKey: String): Result<Unit>
    suspend fun getGoogleSearchKey(): String?
    suspend fun getGoogleSearchCx(): String?
    suspend fun getSerperApiKey(): String?
    suspend fun clearAllSearchCredentials()
}

interface WebSearchRepository {
    suspend fun search(query: String): Result<WebSearchResponse>
    suspend fun synthesizeSearchResponse(response: WebSearchResponse): Result<String>
}

interface FileAssistantRepository {
    val savedDocuments: Flow<List<AssistantDocument>>
    suspend fun importDocumentFromUri(context: Context, uri: Uri): Result<LoadedDocumentContent>
    suspend fun loadDocumentContent(context: Context, document: AssistantDocument): Result<LoadedDocumentContent>
    suspend fun summarizeDocument(content: LoadedDocumentContent): Result<String>
    suspend fun extractKeyPoints(content: LoadedDocumentContent): Result<String>
    suspend fun askAboutDocument(content: LoadedDocumentContent, question: String): Result<String>
    suspend fun deleteDocument(documentId: String)
}

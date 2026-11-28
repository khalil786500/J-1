package com.jarvis.assistant.domain.model

import java.util.TimeZone
import java.util.UUID

enum class TaskPriority(val displayName: String, val sortWeight: Int) {
    LOW("Low", 1),
    MEDIUM("Medium", 2),
    HIGH("High", 3),
    URGENT("Urgent", 4)
}

data class AssistantTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val category: String = "General",
    val dueAtMillis: Long? = null,
    val reminderId: String? = null,
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis
)

enum class ReminderRepeat(val displayName: String) {
    ONCE("One-time"),
    DAILY("Daily"),
    WEEKLY("Weekly")
}

enum class ReminderStatus(val displayName: String) {
    SCHEDULED("Scheduled"),
    TRIGGERED("Triggered"),
    CANCELLED("Cancelled")
}

enum class ScheduleExecutionMode(val displayName: String, val isExact: Boolean) {
    EXACT("Exact Alarm", true),
    INEXACT_BATTERY_SAVED("Battery-Aware Window", false),
    UNSCHEDULED("Saved (Alarm Permission Unavailable)", false)
}

data class AssistantReminder(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val notes: String = "",
    val triggerAtMillis: Long,
    val repeatInterval: ReminderRepeat = ReminderRepeat.ONCE,
    val timeZoneId: String = TimeZone.getDefault().id,
    val linkedTaskId: String? = null,
    val status: ReminderStatus = ReminderStatus.SCHEDULED,
    val isExactRequested: Boolean = true,
    val executionMode: ScheduleExecutionMode = ScheduleExecutionMode.INEXACT_BATTERY_SAVED,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = createdAtMillis
)

data class TaskSummaryStats(
    val totalActive: Int = 0,
    val completedToday: Int = 0,
    val totalCompleted: Int = 0,
    val dueTodayOrOverdue: Int = 0,
    val urgentCount: Int = 0
)

data class WebSearchResultItem(
    val title: String,
    val snippet: String,
    val url: String,
    val sourceDomain: String
)

data class WebSearchResponse(
    val query: String,
    val providerUsed: WebSearchProvider,
    val results: List<WebSearchResultItem>,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
    val aiSynthesis: String? = null
)

data class WebSearchCredentialsMeta(
    val hasGoogleSearchKey: Boolean = false,
    val hasGoogleCx: Boolean = false,
    val hasSerperKey: Boolean = false
)

data class AssistantDocument(
    val id: String = UUID.randomUUID().toString(),
    val displayName: String,
    val mimeType: String,
    val uriString: String,
    val extractedSummary: String = "",
    val characterCount: Int = 0,
    val lastAccessedMillis: Long = System.currentTimeMillis(),
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class LoadedDocumentContent(
    val document: AssistantDocument,
    val fullText: String,
    val truncated: Boolean = false
)

enum class AutomationCommandId(
    val displayName: String,
    val description: String,
    val requiresConfirmation: Boolean = false
) {
    NAVIGATE_DASHBOARD("Open Dashboard", "Navigate to JARVIS Command Dashboard"),
    NAVIGATE_CHAT("Open Chat", "Navigate to primary AI Text Chat"),
    NAVIGATE_VOICE("Open Voice Link", "Navigate to Voice Assistant screen"),
    NAVIGATE_TASKS("Open Task Manager", "Navigate to Tasks & Reminders"),
    NAVIGATE_REMINDERS("Open Reminders", "Navigate to Reminder Scheduler"),
    NAVIGATE_WEB_SEARCH("Open Web Search", "Navigate to Web Search workspace"),
    NAVIGATE_DOCUMENTS("Open Document Assistant", "Navigate to SAF File Assistant"),
    NAVIGATE_MEMORY("Open Memory Manager", "Navigate to Personal Memory controls"),
    NAVIGATE_SETTINGS("Open Settings", "Navigate to 16-category Settings Dashboard"),
    CREATE_TASK("Create Task", "Validate and store a new personal task"),
    COMPLETE_TASK("Complete Task", "Mark an existing task as completed"),
    CREATE_REMINDER("Create Reminder", "Schedule a one-time or recurring reminder"),
    CANCEL_REMINDER("Cancel Reminder", "Cancel a scheduled reminder alarm"),
    CREATE_NEW_CHAT("New Conversation", "Start a new conversation session"),
    SUMMARIZE_CONVERSATION("Summarize Active Chat", "Generate AI summary of the current conversation"),
    CLEAR_CONVERSATION("Clear Current Chat", "Delete messages in active conversation", requiresConfirmation = true),
    SAVE_MEMORY("Save Personal Memory", "Save user preference or note to memory"),
    CLEAR_MEMORY("Clear All Memory", "Delete all stored personal memory items", requiresConfirmation = true),
    SET_THEME_MODE("Set Theme Mode", "Update JARVIS theme preference"),
    SET_RESPONSE_LENGTH("Set Response Length", "Update AI response length preference"),
    TOGGLE_MEMORY("Toggle Memory System", "Enable or disable memory injection")
}

enum class AutomationExecutionStatus {
    SUCCESS,
    NEEDS_CONFIRMATION,
    BLOCKED_PERMISSION,
    VALIDATION_ERROR,
    FAILED
}

data class AutomationRequest(
    val command: AutomationCommandId,
    val arguments: Map<String, String> = emptyMap(),
    val confirmed: Boolean = false,
    val origin: String = "User"
)

data class AutomationExecutionResult(
    val command: AutomationCommandId,
    val status: AutomationExecutionStatus,
    val message: String,
    val confirmationPrompt: String? = null,
    val targetRoute: String? = null,
    val createdEntityId: String? = null
)

data class AutomationLogEntry(
    val id: String = UUID.randomUUID().toString(),
    val command: AutomationCommandId,
    val status: AutomationExecutionStatus,
    val detail: String,
    val origin: String,
    val timestampMillis: Long = System.currentTimeMillis()
)

package com.jarvis.assistant.data.automation

import com.jarvis.assistant.data.repository.MemoryManager
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.data.repository.SensitiveMemoryConsentRequiredException
import com.jarvis.assistant.domain.model.AutomationAuditRecord
import com.jarvis.assistant.domain.model.AutomationCommandId
import com.jarvis.assistant.domain.model.AutomationExecutionResult
import com.jarvis.assistant.domain.model.AutomationExecutionStatus
import com.jarvis.assistant.domain.model.AutomationLogEntry
import com.jarvis.assistant.domain.model.AutomationRequest
import com.jarvis.assistant.domain.model.CommandCategory
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.domain.model.ThemeMode
import com.jarvis.assistant.domain.repository.AutomationAuditRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.ReminderRepository
import com.jarvis.assistant.domain.repository.TaskRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.ui.navigation.JarvisRoutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class AutomationManager(
    private val taskRepository: TaskRepository,
    private val reminderRepository: ReminderRepository,
    private val reminderScheduler: ReminderScheduler,
    private val chatRepository: ChatRepository,
    private val memoryManager: MemoryManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val notificationPermissionChecker: () -> Boolean,
    private val automationAuditRepository: AutomationAuditRepository? = null
) {
    private val auditScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _executionLog = MutableStateFlow<List<AutomationLogEntry>>(emptyList())
    val executionLog: StateFlow<List<AutomationLogEntry>> = _executionLog.asStateFlow()

    val registeredCommands: List<AutomationCommandId> = AutomationCommandId.entries

    suspend fun execute(request: AutomationRequest): AutomationExecutionResult {
        val cmd = request.command
        val prefs = preferencesRepository.getCurrentPreferences()

        if (cmd.requiresConfirmation && !request.confirmed) {
            return recordAndReturn(
                request = request,
                result = AutomationExecutionResult(
                    command = cmd,
                    status = AutomationExecutionStatus.NEEDS_CONFIRMATION,
                    message = "Confirmation required before running ${cmd.displayName}.",
                    confirmationPrompt = "Confirm executing \"${cmd.displayName}\"? This action modifies saved assistant data."
                )
            )
        }

        val result = when (cmd) {
            AutomationCommandId.NAVIGATE_DASHBOARD -> navResult(cmd, JarvisRoutes.DASHBOARD, "Opening Dashboard.")
            AutomationCommandId.NAVIGATE_CHAT -> navResult(cmd, JarvisRoutes.CHAT, "Opening Chat.")
            AutomationCommandId.NAVIGATE_VOICE -> navResult(cmd, JarvisRoutes.VOICE_ASSISTANT, "Opening Voice Assistant.")
            AutomationCommandId.NAVIGATE_TASKS -> navResult(cmd, JarvisRoutes.TASKS_REMINDERS, "Opening Tasks & Reminders.")
            AutomationCommandId.NAVIGATE_REMINDERS -> navResult(cmd, JarvisRoutes.TASKS_REMINDERS, "Opening Reminder Scheduler.")
            AutomationCommandId.NAVIGATE_WEB_SEARCH -> navResult(cmd, JarvisRoutes.TOOLS_KNOWLEDGE, "Opening Web Search & Knowledge.")
            AutomationCommandId.NAVIGATE_DOCUMENTS -> navResult(cmd, JarvisRoutes.TOOLS_KNOWLEDGE, "Opening Document Assistant.")
            AutomationCommandId.NAVIGATE_MEMORY -> navResult(cmd, JarvisRoutes.SETTINGS_MEMORY, "Opening Memory Settings.")
            AutomationCommandId.NAVIGATE_SETTINGS -> navResult(cmd, JarvisRoutes.SETTINGS_DASHBOARD, "Opening Settings Dashboard.")

            AutomationCommandId.CREATE_TASK -> {
                val title = request.arguments["title"].orEmpty().trim()
                if (title.isEmpty()) {
                    validationError(cmd, "Task title is required.")
                } else {
                    val priority = parseEnum(request.arguments["priority"], TaskPriority.MEDIUM)
                    val category = request.arguments["category"].orEmpty().ifBlank { "General" }
                    val dueAt = request.arguments["dueAtMillis"]?.toLongOrNull()
                    taskRepository.createTask(
                        title = title,
                        description = request.arguments["description"].orEmpty(),
                        priority = priority,
                        category = category,
                        dueAtMillis = dueAt
                    ).fold(
                        onSuccess = { task ->
                            AutomationExecutionResult(
                                command = cmd,
                                status = AutomationExecutionStatus.SUCCESS,
                                message = "Created task \"${task.title}\" (${task.priority.displayName}).",
                                createdEntityId = task.id
                            )
                        },
                        onFailure = { err -> failed(cmd, err.message ?: "Failed to create task.") }
                    )
                }
            }

            AutomationCommandId.COMPLETE_TASK -> {
                val taskId = request.arguments["taskId"].orEmpty().trim()
                val titleQuery = request.arguments["title"].orEmpty().trim()
                val tasks = taskRepository.getTasksSnapshot()
                val target = when {
                    taskId.isNotEmpty() -> tasks.firstOrNull { it.id == taskId }
                    titleQuery.isNotEmpty() -> tasks.firstOrNull {
                        !it.isCompleted && it.title.contains(titleQuery, ignoreCase = true)
                    }
                    else -> null
                }
                if (target == null) {
                    validationError(cmd, "Specify a valid active task ID or matching title to complete.")
                } else {
                    taskRepository.setTaskCompleted(target.id, true).fold(
                        onSuccess = {
                            AutomationExecutionResult(
                                command = cmd,
                                status = AutomationExecutionStatus.SUCCESS,
                                message = "Completed task \"${target.title}\".",
                                createdEntityId = target.id
                            )
                        },
                        onFailure = { err -> failed(cmd, err.message ?: "Unable to complete task.") }
                    )
                }
            }

            AutomationCommandId.CREATE_REMINDER -> {
                val title = request.arguments["title"].orEmpty().trim()
                val minutesOffset = request.arguments["minutesFromNow"]?.toLongOrNull()
                val explicitTrigger = request.arguments["triggerAtMillis"]?.toLongOrNull()
                val now = System.currentTimeMillis()
                val triggerAt = explicitTrigger ?: minutesOffset?.let { now + it * 60_000L }

                when {
                    title.isEmpty() -> validationError(cmd, "Reminder title is required.")
                    triggerAt == null || triggerAt <= now ->
                        validationError(cmd, "Reminder trigger time must be in the future.")
                    !notificationPermissionChecker() && !prefs.notificationsEnabled ->
                        AutomationExecutionResult(
                            command = cmd,
                            status = AutomationExecutionStatus.BLOCKED_PERMISSION,
                            message = "Notifications permission or in-app reminder alerts must be enabled before scheduling audible reminders."
                        )
                    else -> {
                        val repeat = parseEnum(request.arguments["repeat"], ReminderRepeat.ONCE)
                        val tzId = request.arguments["timeZoneId"]?.takeIf { it.isNotBlank() }
                            ?: TimeZone.getDefault().id
                        val exactReq = request.arguments["exact"]?.toBooleanStrictOrNull() ?: true
                        val created = reminderRepository.createReminder(
                            title = title,
                            notes = request.arguments["notes"].orEmpty(),
                            triggerAtMillis = triggerAt,
                            repeatInterval = repeat,
                            timeZoneId = tzId,
                            exactRequested = exactReq
                        )
                        created.fold(
                            onSuccess = { reminder ->
                                val mode = reminderScheduler.schedule(reminder)
                                reminderRepository.updateReminder(reminder.copy(executionMode = mode))
                                AutomationExecutionResult(
                                    command = cmd,
                                    status = AutomationExecutionStatus.SUCCESS,
                                    message = "Scheduled reminder \"${reminder.title}\" (${mode.displayName}).",
                                    createdEntityId = reminder.id
                                )
                            },
                            onFailure = { err -> failed(cmd, err.message ?: "Failed to create reminder.") }
                        )
                    }
                }
            }

            AutomationCommandId.CANCEL_REMINDER -> {
                val reminderId = request.arguments["reminderId"].orEmpty().trim()
                if (reminderId.isEmpty()) {
                    validationError(cmd, "Reminder ID is required to cancel a reminder.")
                } else {
                    reminderScheduler.cancel(reminderId)
                    reminderRepository.cancelReminder(reminderId)
                    AutomationExecutionResult(
                        command = cmd,
                        status = AutomationExecutionStatus.SUCCESS,
                        message = "Reminder cancelled."
                    )
                }
            }

            AutomationCommandId.CREATE_NEW_CHAT -> {
                val title = request.arguments["title"].orEmpty().ifBlank { "New Session" }
                val folder = request.arguments["folder"].orEmpty().ifBlank { "General" }
                val id = chatRepository.createNewConversation(title, folder)
                AutomationExecutionResult(
                    command = cmd,
                    status = AutomationExecutionStatus.SUCCESS,
                    message = "Created new conversation \"$title\".",
                    createdEntityId = id
                )
            }

            AutomationCommandId.SUMMARIZE_CONVERSATION -> {
                if (!prefs.aiAssistantEnabled) {
                    AutomationExecutionResult(
                        command = cmd,
                        status = AutomationExecutionStatus.BLOCKED_PERMISSION,
                        message = "AI Assistant is disabled in settings."
                    )
                } else {
                    val convId = request.arguments["conversationId"]
                        ?.takeIf { it.isNotBlank() }
                        ?: chatRepository.activeConversationId.value
                    if (convId.isNullOrBlank()) {
                        validationError(cmd, "No active conversation to summarize.")
                    } else {
                        chatRepository.generateConversationSummary(convId).fold(
                            onSuccess = { summary ->
                                AutomationExecutionResult(
                                    command = cmd,
                                    status = AutomationExecutionStatus.SUCCESS,
                                    message = "Conversation summary updated (${summary.length} chars)."
                                )
                            },
                            onFailure = { err -> failed(cmd, err.message ?: "Failed to summarize conversation.") }
                        )
                    }
                }
            }

            AutomationCommandId.CLEAR_CONVERSATION -> {
                chatRepository.clearCurrentConversation()
                AutomationExecutionResult(
                    command = cmd,
                    status = AutomationExecutionStatus.SUCCESS,
                    message = "Current conversation cleared."
                )
            }

            AutomationCommandId.SAVE_MEMORY -> {
                val content = request.arguments["content"].orEmpty().trim()
                val category = request.arguments["category"].orEmpty().ifBlank { "Note" }
                val sensitiveApproved = request.arguments["sensitiveApproved"]?.toBooleanStrictOrNull() ?: false
                if (content.isEmpty()) {
                    validationError(cmd, "Memory content cannot be empty.")
                } else {
                    memoryManager.saveWithChecks(
                        category = category,
                        content = content,
                        sensitiveApproved = sensitiveApproved,
                        source = "Automation"
                    ).fold(
                        onSuccess = {
                            AutomationExecutionResult(
                                command = cmd,
                                status = AutomationExecutionStatus.SUCCESS,
                                message = "Saved \"$content\" to personal memory."
                            )
                        },
                        onFailure = { err ->
                            if (err is SensitiveMemoryConsentRequiredException) {
                                AutomationExecutionResult(
                                    command = cmd,
                                    status = AutomationExecutionStatus.NEEDS_CONFIRMATION,
                                    message = err.message ?: "Sensitive content consent required.",
                                    confirmationPrompt = err.message
                                )
                            } else {
                                validationError(cmd, err.message ?: "Unable to save memory item.")
                            }
                        }
                    )
                }
            }

            AutomationCommandId.CLEAR_MEMORY -> {
                memoryManager.clearAll()
                AutomationExecutionResult(
                    command = cmd,
                    status = AutomationExecutionStatus.SUCCESS,
                    message = "All personal memory cleared."
                )
            }

            AutomationCommandId.SET_THEME_MODE -> {
                val raw = request.arguments["themeMode"].orEmpty().trim().uppercase(Locale.ROOT)
                val target = ThemeMode.entries.firstOrNull { it.name == raw }
                if (target == null) {
                    validationError(cmd, "Invalid theme mode. Expected one of: ${ThemeMode.entries.joinToString { it.name }}")
                } else {
                    preferencesRepository.update { it.copy(themeMode = target) }
                    AutomationExecutionResult(
                        command = cmd,
                        status = AutomationExecutionStatus.SUCCESS,
                        message = "Theme switched to ${target.displayName}."
                    )
                }
            }

            AutomationCommandId.SET_RESPONSE_LENGTH -> {
                val raw = request.arguments["responseLength"].orEmpty().trim().uppercase(Locale.ROOT)
                val target = ResponseLength.entries.firstOrNull { it.name == raw }
                if (target == null) {
                    validationError(cmd, "Invalid response length.")
                } else {
                    preferencesRepository.update { it.copy(responseLength = target) }
                    AutomationExecutionResult(
                        command = cmd,
                        status = AutomationExecutionStatus.SUCCESS,
                        message = "Response length set to ${target.displayName}."
                    )
                }
            }

            AutomationCommandId.TOGGLE_MEMORY -> {
                val explicit = request.arguments["enabled"]?.toBooleanStrictOrNull()
                val nextValue = explicit ?: !prefs.memoryEnabled
                preferencesRepository.update { it.copy(memoryEnabled = nextValue) }
                AutomationExecutionResult(
                    command = cmd,
                    status = AutomationExecutionStatus.SUCCESS,
                    message = if (nextValue) "Personal memory enabled." else "Personal memory disabled."
                )
            }
        }

        return recordAndReturn(request, result)
    }

    fun clearExecutionLog() {
        _executionLog.value = emptyList()
    }

    private fun navResult(cmd: AutomationCommandId, route: String, msg: String) =
        AutomationExecutionResult(
            command = cmd,
            status = AutomationExecutionStatus.SUCCESS,
            message = msg,
            targetRoute = route
        )

    private fun validationError(cmd: AutomationCommandId, msg: String) =
        AutomationExecutionResult(
            command = cmd,
            status = AutomationExecutionStatus.VALIDATION_ERROR,
            message = msg
        )

    private fun failed(cmd: AutomationCommandId, msg: String) =
        AutomationExecutionResult(
            command = cmd,
            status = AutomationExecutionStatus.FAILED,
            message = msg
        )

    private fun recordAndReturn(
        request: AutomationRequest,
        result: AutomationExecutionResult
    ): AutomationExecutionResult {
        _executionLog.update { current ->
            (listOf(
                AutomationLogEntry(
                    command = request.command,
                    status = result.status,
                    detail = result.message,
                    origin = request.origin
                )
            ) + current).take(50)
        }
        automationAuditRepository?.let { repo ->
            val category = when (request.command) {
                AutomationCommandId.CREATE_TASK,
                AutomationCommandId.COMPLETE_TASK -> CommandCategory.CREATE_TASK
                AutomationCommandId.CREATE_REMINDER,
                AutomationCommandId.CANCEL_REMINDER -> CommandCategory.CREATE_REMINDER
                AutomationCommandId.SAVE_MEMORY,
                AutomationCommandId.CLEAR_MEMORY,
                AutomationCommandId.TOGGLE_MEMORY -> CommandCategory.MEMORY_SAVE
                else -> CommandCategory.AI_QUERY
            }
            auditScope.launch {
                runCatching {
                    repo.logExecution(
                        AutomationAuditRecord(
                            id = UUID.randomUUID().toString(),
                            commandText = "${request.command.displayName} (${request.origin})",
                            category = category,
                            succeeded = result.status == AutomationExecutionStatus.SUCCESS,
                            verificationMessage = result.message,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
        return result
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        val clean = raw?.trim()?.uppercase(Locale.ROOT) ?: return fallback
        return enumValues<T>().firstOrNull { it.name == clean } ?: fallback
    }
}

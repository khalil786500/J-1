package com.jarvis.assistant.data.repository

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.jarvis.assistant.data.local.db.ReminderDao
import com.jarvis.assistant.data.local.db.ReminderEntity
import com.jarvis.assistant.data.local.db.TaskDao
import com.jarvis.assistant.data.local.db.TaskEntity
import com.jarvis.assistant.data.scheduler.ReminderBroadcastReceiver
import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.AssistantReminder
import com.jarvis.assistant.domain.model.AssistantTask
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.ReminderStatus
import com.jarvis.assistant.domain.model.ScheduleExecutionMode
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.domain.model.TaskSummaryStats
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ReminderRepository
import com.jarvis.assistant.domain.repository.TaskRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

class RoomTaskRepository(
    private val taskDao: TaskDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : TaskRepository {

    override val tasks: Flow<List<AssistantTask>> = taskDao.observeTasks().map { rows ->
        rows.map { it.toDomain() }
            .sortedWith(
                compareBy<AssistantTask> { it.isCompleted }
                    .thenByDescending { it.priority.sortWeight }
                    .thenBy { it.dueAtMillis ?: Long.MAX_VALUE }
                    .thenByDescending { it.updatedAtMillis }
            )
    }

    override suspend fun createTask(
        title: String,
        description: String,
        priority: TaskPriority,
        category: String,
        dueAtMillis: Long?,
        reminderId: String?
    ): Result<AssistantTask> = withContext(ioDispatcher) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Task title cannot be empty."))
        }
        val now = System.currentTimeMillis()
        val task = AssistantTask(
            id = UUID.randomUUID().toString(),
            title = cleanTitle.take(120),
            description = description.trim().take(600),
            priority = priority,
            category = category.trim().ifEmpty { "General" }.take(32),
            dueAtMillis = dueAtMillis,
            reminderId = reminderId,
            isCompleted = false,
            completedAtMillis = null,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        runCatching {
            taskDao.upsertTask(task.toEntity())
            task
        }
    }

    override suspend fun updateTask(task: AssistantTask): Result<Unit> = withContext(ioDispatcher) {
        val cleanTitle = task.title.trim()
        if (cleanTitle.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Task title cannot be empty."))
        }
        val now = System.currentTimeMillis()
        val sanitized = task.copy(
            title = cleanTitle.take(120),
            description = task.description.trim().take(600),
            category = task.category.trim().ifEmpty { "General" }.take(32),
            updatedAtMillis = now
        )
        runCatching {
            taskDao.upsertTask(sanitized.toEntity())
        }
    }

    override suspend fun setTaskCompleted(taskId: String, completed: Boolean): Result<Unit> =
        withContext(ioDispatcher) {
            val now = System.currentTimeMillis()
            runCatching {
                taskDao.updateCompletion(
                    id = taskId,
                    completed = completed,
                    completedAt = if (completed) now else null,
                    updatedAt = now
                )
            }
        }

    override suspend fun linkReminder(taskId: String, reminderId: String?) =
        withContext(ioDispatcher) {
            taskDao.updateLinkedReminder(
                id = taskId,
                reminderId = reminderId,
                updatedAt = System.currentTimeMillis()
            )
        }

    override suspend fun deleteTask(taskId: String) = withContext(ioDispatcher) {
        taskDao.deleteTaskById(taskId)
    }

    override suspend fun clearCompletedTasks() = withContext(ioDispatcher) {
        taskDao.clearCompletedTasks()
    }

    override suspend fun getTasksSnapshot(): List<AssistantTask> = withContext(ioDispatcher) {
        taskDao.getAllTasksOnce().map { it.toDomain() }
    }

    private fun TaskEntity.toDomain(): AssistantTask = AssistantTask(
        id = id,
        title = title,
        description = description,
        priority = runCatching { TaskPriority.valueOf(priority) }.getOrDefault(TaskPriority.MEDIUM),
        category = category,
        dueAtMillis = dueAtMillis,
        reminderId = reminderId,
        isCompleted = isCompleted,
        completedAtMillis = completedAtMillis,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    private fun AssistantTask.toEntity(): TaskEntity = TaskEntity(
        id = id,
        title = title,
        description = description,
        priority = priority.name,
        category = category,
        dueAtMillis = dueAtMillis,
        reminderId = reminderId,
        isCompleted = isCompleted,
        completedAtMillis = completedAtMillis,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

class TaskManager(
    private val taskRepository: TaskRepository,
    private val llmGateway: LlmGateway,
    private val apiKeyRepository: ApiKeyRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val networkChecker: NetworkChecker
) {
    val tasks: Flow<List<AssistantTask>> = taskRepository.tasks

    fun computeStats(
        tasks: List<AssistantTask>,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): TaskSummaryStats {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val endOfDay = cal.timeInMillis

        val active = tasks.filter { !it.isCompleted }
        val completed = tasks.filter { it.isCompleted }
        val completedToday = completed.count { (it.completedAtMillis ?: 0L) in startOfDay until endOfDay }
        val dueTodayOrOverdue = active.count { it.dueAtMillis != null && it.dueAtMillis < endOfDay }
        val urgentCount = active.count { it.priority == TaskPriority.URGENT || it.priority == TaskPriority.HIGH }

        return TaskSummaryStats(
            totalActive = active.size,
            completedToday = completedToday,
            totalCompleted = completed.size,
            dueTodayOrOverdue = dueTodayOrOverdue,
            urgentCount = urgentCount
        )
    }

    fun buildLocalDailySummary(
        tasks: List<AssistantTask>,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        val stats = computeStats(tasks, nowMillis)
        val active = tasks.filter { !it.isCompleted }
        if (active.isEmpty() && stats.completedToday == 0) {
            return "No active tasks queued. You can add a task manually or by voice."
        }
        val topFocus = active.take(3).joinToString("; ") {
            "[${it.priority.displayName}] ${it.title}"
        }
        return buildString {
            append("${stats.totalActive} active task(s), ${stats.dueTodayOrOverdue} due today/overdue, ${stats.completedToday} completed today.")
            if (topFocus.isNotBlank()) {
                append(" Priority focus: $topFocus.")
            }
        }
    }

    suspend fun generateAiDailySummary(): Result<String> {
        val tasksSnapshot = taskRepository.getTasksSnapshot()
        if (tasksSnapshot.isEmpty()) {
            return Result.success("No tasks are currently stored. Add tasks first for a personalized briefing.")
        }
        val prefs = preferencesRepository.getCurrentPreferences()
        val apiKey = apiKeyRepository.getApiKey()
        if (apiKey.isNullOrBlank()) {
            return Result.failure(IllegalStateException(ApiError.MissingApiKey.userMessage))
        }
        if (!networkChecker.isOnline()) {
            return Result.failure(IllegalStateException(ApiError.NetworkUnavailable.userMessage))
        }
        val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val taskListText = tasksSnapshot.take(40).joinToString("\n") { t ->
            val dueText = t.dueAtMillis?.let { dateFmt.format(Date(it)) } ?: "No deadline"
            val state = if (t.isCompleted) "DONE" else "OPEN"
            "- [$state | ${t.priority.displayName} | ${t.category} | Due: $dueText] ${t.title}${if (t.description.isNotBlank()) " (${t.description.take(80)})" else ""}"
        }
        val prompt = ChatMessage(
            role = MessageRole.USER,
            content = "Provide a concise, actionable daily briefing for these personal tasks (highlight urgent priorities, overdue risks, and recommended order of execution):\n\n$taskListText"
        )
        val modelSpec = GeminiModelCatalog.findById(prefs.selectedModelId)
        val config = AiRequestConfig(
            modelId = modelSpec.id,
            temperature = 0.4f,
            maxOutputTokens = 768,
            timeoutSeconds = prefs.requestTimeoutSeconds,
            streamingEnabled = false,
            reasoningEffort = prefs.reasoningEffort
        )
        return runCatching {
            llmGateway.generateReply(
                history = listOf(prompt),
                systemInstruction = "You are ${prefs.assistantName}. Only reference tasks present in the user's list.",
                apiKey = apiKey,
                config = config
            ).text.trim()
        }
    }
}

class RoomReminderRepository(
    private val reminderDao: ReminderDao,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ReminderRepository {

    override val reminders: Flow<List<AssistantReminder>> = reminderDao.observeReminders().map { rows ->
        rows.map { it.toDomain() }
    }

    override suspend fun createReminder(
        title: String,
        notes: String,
        triggerAtMillis: Long,
        repeatInterval: ReminderRepeat,
        timeZoneId: String,
        linkedTaskId: String?,
        exactRequested: Boolean,
        executionMode: ScheduleExecutionMode
    ): Result<AssistantReminder> = withContext(ioDispatcher) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Reminder title cannot be empty."))
        }
        val now = System.currentTimeMillis()
        val reminder = AssistantReminder(
            id = UUID.randomUUID().toString(),
            title = cleanTitle.take(120),
            notes = notes.trim().take(400),
            triggerAtMillis = triggerAtMillis,
            repeatInterval = repeatInterval,
            timeZoneId = timeZoneId.ifBlank { TimeZone.getDefault().id },
            linkedTaskId = linkedTaskId,
            status = ReminderStatus.SCHEDULED,
            isExactRequested = exactRequested,
            executionMode = executionMode,
            createdAtMillis = now,
            updatedAtMillis = now
        )
        runCatching {
            reminderDao.upsertReminder(reminder.toEntity())
            reminder
        }
    }

    override suspend fun updateReminder(reminder: AssistantReminder): Result<Unit> =
        withContext(ioDispatcher) {
            val cleanTitle = reminder.title.trim()
            if (cleanTitle.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Reminder title cannot be empty."))
            }
            val updated = reminder.copy(
                title = cleanTitle.take(120),
                notes = reminder.notes.trim().take(400),
                updatedAtMillis = System.currentTimeMillis()
            )
            runCatching {
                reminderDao.upsertReminder(updated.toEntity())
            }
        }

    override suspend fun markTriggered(reminderId: String, nextTriggerMillis: Long?) =
        withContext(ioDispatcher) {
            val existing = reminderDao.getReminderById(reminderId) ?: return@withContext
            val nextStatus = if (nextTriggerMillis != null) ReminderStatus.SCHEDULED else ReminderStatus.TRIGGERED
            reminderDao.updateStatusAndTrigger(
                id = reminderId,
                status = nextStatus.name,
                triggerAtMillis = nextTriggerMillis ?: existing.triggerAtMillis,
                updatedAt = System.currentTimeMillis()
            )
        }

    override suspend fun cancelReminder(reminderId: String) = withContext(ioDispatcher) {
        val existing = reminderDao.getReminderById(reminderId) ?: return@withContext
        reminderDao.updateStatusAndTrigger(
            id = reminderId,
            status = ReminderStatus.CANCELLED.name,
            triggerAtMillis = existing.triggerAtMillis,
            updatedAt = System.currentTimeMillis()
        )
    }

    override suspend fun deleteReminder(reminderId: String) = withContext(ioDispatcher) {
        reminderDao.deleteReminderById(reminderId)
    }

    override suspend fun clearHistory() = withContext(ioDispatcher) {
        reminderDao.clearHistory()
    }

    override suspend fun getReminderById(reminderId: String): AssistantReminder? =
        withContext(ioDispatcher) {
            reminderDao.getReminderById(reminderId)?.toDomain()
        }

    override suspend fun getScheduledRemindersSnapshot(): List<AssistantReminder> =
        withContext(ioDispatcher) {
            reminderDao.getScheduledRemindersOnce().map { it.toDomain() }
        }

    private fun ReminderEntity.toDomain(): AssistantReminder = AssistantReminder(
        id = id,
        title = title,
        notes = notes,
        triggerAtMillis = triggerAtMillis,
        repeatInterval = runCatching { ReminderRepeat.valueOf(repeatInterval) }.getOrDefault(ReminderRepeat.ONCE),
        timeZoneId = timeZoneId,
        linkedTaskId = linkedTaskId,
        status = runCatching { ReminderStatus.valueOf(status) }.getOrDefault(ReminderStatus.SCHEDULED),
        isExactRequested = isExactRequested,
        executionMode = runCatching { ScheduleExecutionMode.valueOf(executionMode) }
            .getOrDefault(ScheduleExecutionMode.INEXACT_BATTERY_SAVED),
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )

    private fun AssistantReminder.toEntity(): ReminderEntity = ReminderEntity(
        id = id,
        title = title,
        notes = notes,
        triggerAtMillis = triggerAtMillis,
        repeatInterval = repeatInterval.name,
        timeZoneId = timeZoneId,
        linkedTaskId = linkedTaskId,
        status = status.name,
        isExactRequested = isExactRequested,
        executionMode = executionMode.name,
        createdAtMillis = createdAtMillis,
        updatedAtMillis = updatedAtMillis
    )
}

class ReminderScheduler(
    private val context: Context
) {
    private val alarmManager: AlarmManager?
        get() = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        val manager = alarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun createExactAlarmSettingsIntent(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    fun createBatteryOptimizationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    }

    fun schedule(reminder: AssistantReminder): ScheduleExecutionMode {
        val manager = alarmManager ?: return ScheduleExecutionMode.UNSCHEDULED
        val pendingIntent = buildPendingIntent(reminder.id)
        val exactAllowed = reminder.isExactRequested && canScheduleExactAlarms()

        return try {
            if (exactAllowed) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    reminder.triggerAtMillis,
                    pendingIntent
                )
                ScheduleExecutionMode.EXACT
            } else {
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    reminder.triggerAtMillis,
                    pendingIntent
                )
                ScheduleExecutionMode.INEXACT_BATTERY_SAVED
            }
        } catch (_: SecurityException) {
            try {
                manager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    reminder.triggerAtMillis,
                    pendingIntent
                )
                ScheduleExecutionMode.INEXACT_BATTERY_SAVED
            } catch (_: Exception) {
                ScheduleExecutionMode.UNSCHEDULED
            }
        }
    }

    fun cancel(reminderId: String) {
        val manager = alarmManager ?: return
        manager.cancel(buildPendingIntent(reminderId))
    }

    private fun buildPendingIntent(reminderId: String): PendingIntent {
        val intent = Intent(context, ReminderBroadcastReceiver::class.java).apply {
            action = ACTION_TRIGGER_REMINDER
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        return PendingIntent.getBroadcast(
            context,
            reminderId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val ACTION_TRIGGER_REMINDER = "com.jarvis.assistant.ACTION_TRIGGER_REMINDER"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"

        fun computeNextTriggerMillis(
            currentTriggerMillis: Long,
            repeatInterval: ReminderRepeat,
            timeZoneId: String,
            nowMillis: Long = System.currentTimeMillis()
        ): Long? {
            if (repeatInterval == ReminderRepeat.ONCE) return null
            val tz = TimeZone.getTimeZone(timeZoneId.ifBlank { TimeZone.getDefault().id })
            val cal = Calendar.getInstance(tz).apply {
                timeInMillis = currentTriggerMillis
            }
            val field = Calendar.DAY_OF_YEAR
            val step = if (repeatInterval == ReminderRepeat.WEEKLY) 7 else 1
            do {
                cal.add(field, step)
            } while (cal.timeInMillis <= nowMillis)
            return cal.timeInMillis
        }
    }
}

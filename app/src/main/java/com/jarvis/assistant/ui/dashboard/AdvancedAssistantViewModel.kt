package com.jarvis.assistant.ui.dashboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.automation.AutomationManager
import com.jarvis.assistant.data.notifications.NotificationHelper
import com.jarvis.assistant.data.repository.NetworkChecker
import com.jarvis.assistant.data.repository.ReminderScheduler
import com.jarvis.assistant.data.repository.TaskManager
import com.jarvis.assistant.domain.model.AssistantDocument
import com.jarvis.assistant.domain.model.AssistantReminder
import com.jarvis.assistant.domain.model.AssistantStatus
import com.jarvis.assistant.domain.model.AssistantTask
import com.jarvis.assistant.domain.model.AutomationCommandId
import com.jarvis.assistant.domain.model.AutomationExecutionResult
import com.jarvis.assistant.domain.model.AutomationLogEntry
import com.jarvis.assistant.domain.model.AutomationRequest
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.LoadedDocumentContent
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.ReminderStatus
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.domain.model.TaskSummaryStats
import com.jarvis.assistant.domain.model.VoiceSessionState
import com.jarvis.assistant.domain.model.WebSearchCredentialsMeta
import com.jarvis.assistant.domain.model.WebSearchProvider
import com.jarvis.assistant.domain.model.WebSearchResponse
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.FileAssistantRepository
import com.jarvis.assistant.domain.repository.ReminderRepository
import com.jarvis.assistant.domain.repository.TaskRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.domain.repository.WebSearchCredentialsRepository
import com.jarvis.assistant.domain.repository.WebSearchRepository
import com.jarvis.assistant.voice.VoiceSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.TimeZone

data class AdvancedAssistantUiState(
    val preferences: JarvisPreferences = JarvisPreferences(),
    val hasApiKey: Boolean = false,
    val isOnline: Boolean = true,
    val voiceState: VoiceSessionState = VoiceSessionState.IDLE,
    val recentConversations: List<Conversation> = emptyList(),
    val tasks: List<AssistantTask> = emptyList(),
    val taskStats: TaskSummaryStats = TaskSummaryStats(),
    val localDailySummary: String = "",
    val aiDailySummary: String? = null,
    val isGeneratingTaskSummary: Boolean = false,
    val reminders: List<AssistantReminder> = emptyList(),
    val hasNotificationPermission: Boolean = true,
    val canScheduleExactAlarms: Boolean = true,
    val isIgnoringBatteryOptimizations: Boolean = false,
    val automationLog: List<AutomationLogEntry> = emptyList(),
    val pendingAutomationConfirmation: AutomationRequest? = null,
    val pendingAutomationPrompt: String? = null,
    val webSearchMeta: WebSearchCredentialsMeta = WebSearchCredentialsMeta(),
    val isSearchingWeb: Boolean = false,
    val isSynthesizingWeb: Boolean = false,
    val webSearchResponse: WebSearchResponse? = null,
    val webSearchError: String? = null,
    val savedDocuments: List<AssistantDocument> = emptyList(),
    val activeDocument: LoadedDocumentContent? = null,
    val documentAnalysisOutput: String? = null,
    val isAnalyzingDocument: Boolean = false,
    val documentError: String? = null,
    val statusNotice: String? = null
) {
    val assistantStatus: AssistantStatus
        get() = when {
            !preferences.aiAssistantEnabled -> AssistantStatus.DISABLED
            isGeneratingTaskSummary || isSearchingWeb || isSynthesizingWeb || isAnalyzingDocument -> AssistantStatus.THINKING
            !hasApiKey -> AssistantStatus.IDLE_NO_KEY
            else -> AssistantStatus.READY
        }

    val upcomingReminders: List<AssistantReminder>
        get() = reminders.filter { it.status == ReminderStatus.SCHEDULED }
            .sortedBy { it.triggerAtMillis }
}

class AdvancedAssistantViewModel(
    private val preferencesRepository: UserPreferencesRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val chatRepository: ChatRepository,
    private val taskRepository: TaskRepository,
    private val taskManager: TaskManager,
    private val reminderRepository: ReminderRepository,
    private val reminderScheduler: ReminderScheduler,
    private val automationManager: AutomationManager,
    private val webSearchCredentialsRepository: WebSearchCredentialsRepository,
    private val webSearchRepository: WebSearchRepository,
    private val fileAssistantRepository: FileAssistantRepository,
    private val voiceSessionManager: VoiceSessionManager,
    private val notificationHelper: NotificationHelper,
    private val networkChecker: NetworkChecker
) : ViewModel() {

    private data class MutableWorkState(
        val aiDailySummary: String? = null,
        val isGeneratingTaskSummary: Boolean = false,
        val pendingAutomationConfirmation: AutomationRequest? = null,
        val pendingAutomationPrompt: String? = null,
        val isSearchingWeb: Boolean = false,
        val isSynthesizingWeb: Boolean = false,
        val webSearchResponse: WebSearchResponse? = null,
        val webSearchError: String? = null,
        val activeDocument: LoadedDocumentContent? = null,
        val documentAnalysisOutput: String? = null,
        val isAnalyzingDocument: Boolean = false,
        val documentError: String? = null,
        val statusNotice: String? = null,
        val capabilityRefreshTick: Int = 0
    )

    private val workState = MutableStateFlow(MutableWorkState())

    val uiState: StateFlow<AdvancedAssistantUiState> = combine(
        preferencesRepository.preferences,
        apiKeyRepository.hasApiKey,
        chatRepository.conversations,
        taskManager.tasks,
        reminderRepository.reminders,
        automationManager.executionLog,
        webSearchCredentialsRepository.credentialsMeta,
        fileAssistantRepository.savedDocuments,
        voiceSessionManager.snapshot,
        workState
    ) { values ->
        val prefs = values[0] as JarvisPreferences
        val hasKey = values[1] as Boolean
        @Suppress("UNCHECKED_CAST")
        val conversations = values[2] as List<Conversation>
        @Suppress("UNCHECKED_CAST")
        val tasks = values[3] as List<AssistantTask>
        @Suppress("UNCHECKED_CAST")
        val reminders = values[4] as List<AssistantReminder>
        @Suppress("UNCHECKED_CAST")
        val autoLog = values[5] as List<AutomationLogEntry>
        val searchMeta = values[6] as WebSearchCredentialsMeta
        @Suppress("UNCHECKED_CAST")
        val docs = values[7] as List<AssistantDocument>
        val voiceSnap = values[8] as com.jarvis.assistant.voice.VoiceSessionSnapshot
        val work = values[9] as MutableWorkState

        AdvancedAssistantUiState(
            preferences = prefs,
            hasApiKey = hasKey,
            isOnline = networkChecker.isOnline(),
            voiceState = voiceSnap.sessionState,
            recentConversations = conversations.take(5),
            tasks = tasks,
            taskStats = taskManager.computeStats(tasks),
            localDailySummary = taskManager.buildLocalDailySummary(tasks),
            aiDailySummary = work.aiDailySummary,
            isGeneratingTaskSummary = work.isGeneratingTaskSummary,
            reminders = reminders,
            hasNotificationPermission = notificationHelper.hasNotificationPermission(),
            canScheduleExactAlarms = reminderScheduler.canScheduleExactAlarms(),
            isIgnoringBatteryOptimizations = reminderScheduler.isIgnoringBatteryOptimizations(),
            automationLog = autoLog,
            pendingAutomationConfirmation = work.pendingAutomationConfirmation,
            pendingAutomationPrompt = work.pendingAutomationPrompt,
            webSearchMeta = searchMeta,
            isSearchingWeb = work.isSearchingWeb,
            isSynthesizingWeb = work.isSynthesizingWeb,
            webSearchResponse = work.webSearchResponse,
            webSearchError = work.webSearchError,
            savedDocuments = docs,
            activeDocument = work.activeDocument,
            documentAnalysisOutput = work.documentAnalysisOutput,
            isAnalyzingDocument = work.isAnalyzingDocument,
            documentError = work.documentError,
            statusNotice = work.statusNotice
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AdvancedAssistantUiState()
    )

    fun refreshCapabilities() {
        workState.update { it.copy(capabilityRefreshTick = it.capabilityRefreshTick + 1) }
    }

    fun selectConversation(conversationId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            chatRepository.selectConversation(conversationId)
            onDone()
        }
    }

    fun createNewConversation(onDone: () -> Unit) {
        viewModelScope.launch {
            chatRepository.createNewConversation()
            onDone()
        }
    }

    // --- Task Manager ---
    fun createTask(
        title: String,
        description: String,
        priority: TaskPriority,
        category: String,
        dueAtMillis: Long?,
        alsoScheduleReminderMinutes: Long? = null
    ) {
        viewModelScope.launch {
            taskRepository.createTask(
                title = title,
                description = description,
                priority = priority,
                category = category,
                dueAtMillis = dueAtMillis
            ).fold(
                onSuccess = { task ->
                    if (alsoScheduleReminderMinutes != null && alsoScheduleReminderMinutes > 0L) {
                        val triggerAt = System.currentTimeMillis() + alsoScheduleReminderMinutes * 60_000L
                        reminderRepository.createReminder(
                            title = "Task: ${task.title}",
                            notes = task.description,
                            triggerAtMillis = triggerAt,
                            repeatInterval = ReminderRepeat.ONCE,
                            timeZoneId = TimeZone.getDefault().id,
                            linkedTaskId = task.id,
                            exactRequested = true
                        ).onSuccess { rem ->
                            val mode = reminderScheduler.schedule(rem)
                            reminderRepository.updateReminder(rem.copy(executionMode = mode))
                            taskRepository.linkReminder(task.id, rem.id)
                        }
                    }
                    postNotice("Added task \"${task.title}\"")
                },
                onFailure = { e -> postNotice(e.message ?: "Unable to create task") }
            )
        }
    }

    fun updateTask(task: AssistantTask) {
        viewModelScope.launch {
            taskRepository.updateTask(task).fold(
                onSuccess = { postNotice("Task updated") },
                onFailure = { e -> postNotice(e.message ?: "Unable to update task") }
            )
        }
    }

    fun toggleTaskCompleted(task: AssistantTask) {
        viewModelScope.launch {
            taskRepository.setTaskCompleted(task.id, !task.isCompleted)
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            taskRepository.deleteTask(taskId)
            postNotice("Task deleted")
        }
    }

    fun clearCompletedTasks() {
        viewModelScope.launch {
            taskRepository.clearCompletedTasks()
            postNotice("Completed tasks cleared")
        }
    }

    fun generateAiTaskSummary() {
        if (workState.value.isGeneratingTaskSummary) return
        viewModelScope.launch {
            workState.update { it.copy(isGeneratingTaskSummary = true) }
            val result = taskManager.generateAiDailySummary()
            workState.update {
                it.copy(
                    isGeneratingTaskSummary = false,
                    aiDailySummary = result.getOrNull(),
                    statusNotice = result.exceptionOrNull()?.message
                )
            }
        }
    }

    // --- Reminder & Scheduler ---
    fun createReminder(
        title: String,
        notes: String,
        triggerAtMillis: Long,
        repeatInterval: ReminderRepeat,
        timeZoneId: String,
        exactRequested: Boolean
    ) {
        viewModelScope.launch {
            if (triggerAtMillis <= System.currentTimeMillis()) {
                postNotice("Reminder time must be in the future.")
                return@launch
            }
            reminderRepository.createReminder(
                title = title,
                notes = notes,
                triggerAtMillis = triggerAtMillis,
                repeatInterval = repeatInterval,
                timeZoneId = timeZoneId,
                exactRequested = exactRequested
            ).fold(
                onSuccess = { reminder ->
                    val mode = reminderScheduler.schedule(reminder)
                    reminderRepository.updateReminder(reminder.copy(executionMode = mode))
                    val prefs = preferencesRepository.getCurrentPreferences()
                    notificationHelper.notifyAiTaskCompleteIfAllowed(
                        preferences = prefs,
                        taskTitle = "Reminder Scheduled",
                        detail = "${reminder.title} (${mode.displayName})"
                    )
                    postNotice("Scheduled (${mode.displayName})")
                },
                onFailure = { e -> postNotice(e.message ?: "Unable to create reminder") }
            )
        }
    }

    fun updateReminderAndReschedule(reminder: AssistantReminder) {
        viewModelScope.launch {
            reminderScheduler.cancel(reminder.id)
            val mode = if (reminder.status == ReminderStatus.SCHEDULED) {
                reminderScheduler.schedule(reminder)
            } else {
                reminder.executionMode
            }
            reminderRepository.updateReminder(reminder.copy(executionMode = mode)).fold(
                onSuccess = { postNotice("Reminder updated") },
                onFailure = { e -> postNotice(e.message ?: "Unable to update reminder") }
            )
        }
    }

    fun cancelReminder(reminderId: String) {
        viewModelScope.launch {
            reminderScheduler.cancel(reminderId)
            reminderRepository.cancelReminder(reminderId)
            postNotice("Reminder cancelled")
        }
    }

    fun deleteReminder(reminderId: String) {
        viewModelScope.launch {
            reminderScheduler.cancel(reminderId)
            reminderRepository.deleteReminder(reminderId)
            postNotice("Reminder deleted")
        }
    }

    fun clearReminderHistory() {
        viewModelScope.launch {
            reminderRepository.clearHistory()
            postNotice("Reminder history cleared")
        }
    }

    fun createExactAlarmSettingsIntent(): Intent? = reminderScheduler.createExactAlarmSettingsIntent()
    fun createBatteryOptimizationSettingsIntent(): Intent = reminderScheduler.createBatteryOptimizationSettingsIntent()

    // --- Controlled Automation ---
    fun runAutomation(
        command: AutomationCommandId,
        arguments: Map<String, String> = emptyMap(),
        confirmed: Boolean = false,
        onNavigateRoute: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val request = AutomationRequest(
                command = command,
                arguments = arguments,
                confirmed = confirmed,
                origin = "Automation Hub"
            )
            val result: AutomationExecutionResult = automationManager.execute(request)
            when (result.status) {
                com.jarvis.assistant.domain.model.AutomationExecutionStatus.NEEDS_CONFIRMATION -> {
                    workState.update {
                        it.copy(
                            pendingAutomationConfirmation = request.copy(confirmed = true),
                            pendingAutomationPrompt = result.confirmationPrompt ?: result.message
                        )
                    }
                }
                else -> {
                    workState.update {
                        it.copy(
                            pendingAutomationConfirmation = null,
                            pendingAutomationPrompt = null,
                            statusNotice = result.message
                        )
                    }
                    result.targetRoute?.let(onNavigateRoute)
                }
            }
        }
    }

    fun confirmPendingAutomation(onNavigateRoute: (String) -> Unit = {}) {
        val req = workState.value.pendingAutomationConfirmation ?: return
        runAutomation(
            command = req.command,
            arguments = req.arguments,
            confirmed = true,
            onNavigateRoute = onNavigateRoute
        )
    }

    fun dismissPendingAutomation() {
        workState.update {
            it.copy(pendingAutomationConfirmation = null, pendingAutomationPrompt = null)
        }
    }

    fun clearAutomationLog() {
        automationManager.clearExecutionLog()
    }

    // --- Web Search ---
    fun setWebSearchProvider(provider: WebSearchProvider) {
        viewModelScope.launch {
            preferencesRepository.update { it.copy(webSearchProvider = provider) }
        }
    }

    fun saveGoogleSearchCredentials(apiKey: String, cx: String) {
        viewModelScope.launch {
            webSearchCredentialsRepository.saveGoogleSearchCredentials(apiKey, cx).fold(
                onSuccess = { postNotice("Google Custom Search credentials encrypted and saved.") },
                onFailure = { e -> postNotice(e.message ?: "Failed to save credentials") }
            )
        }
    }

    fun saveSerperKey(apiKey: String) {
        viewModelScope.launch {
            webSearchCredentialsRepository.saveSerperApiKey(apiKey).fold(
                onSuccess = { postNotice("Serper API key encrypted and saved.") },
                onFailure = { e -> postNotice(e.message ?: "Failed to save key") }
            )
        }
    }

    fun clearSearchCredentials() {
        viewModelScope.launch {
            webSearchCredentialsRepository.clearAllSearchCredentials()
            postNotice("Web search credentials cleared.")
        }
    }

    fun searchWeb(query: String, alsoSynthesize: Boolean = false) {
        if (workState.value.isSearchingWeb) return
        viewModelScope.launch {
            workState.update {
                it.copy(isSearchingWeb = true, webSearchError = null)
            }
            val result = webSearchRepository.search(query)
            result.fold(
                onSuccess = { response ->
                    workState.update {
                        it.copy(isSearchingWeb = false, webSearchResponse = response, webSearchError = null)
                    }
                    if (alsoSynthesize && response.results.isNotEmpty()) {
                        synthesizeCurrentSearch()
                    }
                },
                onFailure = { err ->
                    workState.update {
                        it.copy(
                            isSearchingWeb = false,
                            webSearchError = err.message ?: "Web search failed."
                        )
                    }
                }
            )
        }
    }

    fun synthesizeCurrentSearch() {
        val current = workState.value.webSearchResponse ?: return
        if (workState.value.isSynthesizingWeb) return
        viewModelScope.launch {
            workState.update { it.copy(isSynthesizingWeb = true, webSearchError = null) }
            webSearchRepository.synthesizeSearchResponse(current).fold(
                onSuccess = { synthesis ->
                    workState.update {
                        it.copy(
                            isSynthesizingWeb = false,
                            webSearchResponse = current.copy(aiSynthesis = synthesis)
                        )
                    }
                },
                onFailure = { err ->
                    workState.update {
                        it.copy(isSynthesizingWeb = false, webSearchError = err.message ?: "Synthesis failed.")
                    }
                }
            )
        }
    }

    // --- SAF File & Document Assistant ---
    fun importDocument(context: Context, uri: Uri) {
        viewModelScope.launch {
            workState.update { it.copy(isAnalyzingDocument = true, documentError = null) }
            fileAssistantRepository.importDocumentFromUri(context, uri).fold(
                onSuccess = { loaded ->
                    workState.update {
                        it.copy(
                            isAnalyzingDocument = false,
                            activeDocument = loaded,
                            documentAnalysisOutput = loaded.document.extractedSummary.ifBlank { null },
                            documentError = null,
                            statusNotice = "Loaded ${loaded.document.displayName}"
                        )
                    }
                },
                onFailure = { err ->
                    workState.update {
                        it.copy(
                            isAnalyzingDocument = false,
                            documentError = err.message ?: "Unable to read selected file."
                        )
                    }
                }
            )
        }
    }

    fun openSavedDocument(context: Context, document: AssistantDocument) {
        viewModelScope.launch {
            workState.update { it.copy(isAnalyzingDocument = true, documentError = null) }
            fileAssistantRepository.loadDocumentContent(context, document).fold(
                onSuccess = { loaded ->
                    workState.update {
                        it.copy(
                            isAnalyzingDocument = false,
                            activeDocument = loaded,
                            documentAnalysisOutput = document.extractedSummary.ifBlank { null },
                            documentError = null
                        )
                    }
                },
                onFailure = { err ->
                    workState.update {
                        it.copy(
                            isAnalyzingDocument = false,
                            documentError = err.message ?: "Unable to reopen file. Re-select via file picker."
                        )
                    }
                }
            )
        }
    }

    fun summarizeActiveDocument() {
        val loaded = workState.value.activeDocument ?: return
        if (workState.value.isAnalyzingDocument) return
        viewModelScope.launch {
            workState.update { it.copy(isAnalyzingDocument = true, documentError = null) }
            fileAssistantRepository.summarizeDocument(loaded).fold(
                onSuccess = { summary ->
                    workState.update {
                        it.copy(isAnalyzingDocument = false, documentAnalysisOutput = summary)
                    }
                    notificationHelper.notifyAiTaskCompleteIfAllowed(
                        preferencesRepository.getCurrentPreferences(),
                        "Document Summarized",
                        loaded.document.displayName
                    )
                },
                onFailure = { err ->
                    workState.update {
                        it.copy(isAnalyzingDocument = false, documentError = err.message)
                    }
                }
            )
        }
    }

    fun extractActiveDocumentKeyPoints() {
        val loaded = workState.value.activeDocument ?: return
        if (workState.value.isAnalyzingDocument) return
        viewModelScope.launch {
            workState.update { it.copy(isAnalyzingDocument = true, documentError = null) }
            fileAssistantRepository.extractKeyPoints(loaded).fold(
                onSuccess = { keyPoints ->
                    workState.update {
                        it.copy(isAnalyzingDocument = false, documentAnalysisOutput = keyPoints)
                    }
                },
                onFailure = { err ->
                    workState.update {
                        it.copy(isAnalyzingDocument = false, documentError = err.message)
                    }
                }
            )
        }
    }

    fun askAboutActiveDocument(question: String) {
        val loaded = workState.value.activeDocument ?: return
        if (workState.value.isAnalyzingDocument) return
        viewModelScope.launch {
            workState.update { it.copy(isAnalyzingDocument = true, documentError = null) }
            fileAssistantRepository.askAboutDocument(loaded, question).fold(
                onSuccess = { answer ->
                    workState.update {
                        it.copy(isAnalyzingDocument = false, documentAnalysisOutput = answer)
                    }
                },
                onFailure = { err ->
                    workState.update {
                        it.copy(isAnalyzingDocument = false, documentError = err.message)
                    }
                }
            )
        }
    }

    fun exportDocumentAnalysisToUri(context: Context, uri: Uri) {
        val doc = workState.value.activeDocument?.document ?: return
        val output = workState.value.documentAnalysisOutput ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val report = "# Analysis: ${doc.displayName}\n\nMIME: ${doc.mimeType}\nCharacters: ${doc.characterCount}\n\n$output\n"
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(report.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output stream")
                }
            }
            postNotice(
                if (result.isSuccess) "Document report exported as Markdown"
                else "Export failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    fun deleteSavedDocument(documentId: String) {
        viewModelScope.launch {
            fileAssistantRepository.deleteDocument(documentId)
            if (workState.value.activeDocument?.document?.id == documentId) {
                workState.update { it.copy(activeDocument = null, documentAnalysisOutput = null) }
            }
            postNotice("Document removed from saved list")
        }
    }

    fun postNotice(message: String) {
        workState.update { it.copy(statusNotice = message) }
    }

    fun consumeNotice() {
        workState.update { it.copy(statusNotice = null) }
    }

    class Factory(
        private val preferencesRepository: UserPreferencesRepository,
        private val apiKeyRepository: ApiKeyRepository,
        private val chatRepository: ChatRepository,
        private val taskRepository: TaskRepository,
        private val taskManager: TaskManager,
        private val reminderRepository: ReminderRepository,
        private val reminderScheduler: ReminderScheduler,
        private val automationManager: AutomationManager,
        private val webSearchCredentialsRepository: WebSearchCredentialsRepository,
        private val webSearchRepository: WebSearchRepository,
        private val fileAssistantRepository: FileAssistantRepository,
        private val voiceSessionManager: VoiceSessionManager,
        private val notificationHelper: NotificationHelper,
        private val networkChecker: NetworkChecker
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AdvancedAssistantViewModel(
                preferencesRepository,
                apiKeyRepository,
                chatRepository,
                taskRepository,
                taskManager,
                reminderRepository,
                reminderScheduler,
                automationManager,
                webSearchCredentialsRepository,
                webSearchRepository,
                fileAssistantRepository,
                voiceSessionManager,
                notificationHelper,
                networkChecker
            ) as T
        }
    }
}

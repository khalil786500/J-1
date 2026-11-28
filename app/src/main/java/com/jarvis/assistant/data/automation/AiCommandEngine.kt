package com.jarvis.assistant.data.automation

import android.Manifest
import com.jarvis.assistant.data.repository.MemoryManager
import com.jarvis.assistant.data.repository.NetworkChecker
import com.jarvis.assistant.data.security.SecurityManager
import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.AccessibilityGlobalAction
import com.jarvis.assistant.domain.model.AutomationAuditRecord
import com.jarvis.assistant.domain.model.AutomationCommandId
import com.jarvis.assistant.domain.model.AutomationExecutionStatus
import com.jarvis.assistant.domain.model.AutomationRequest
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.CommandCategory
import com.jarvis.assistant.domain.model.CommandPlan
import com.jarvis.assistant.domain.model.CommandStep
import com.jarvis.assistant.domain.model.CommandStepStatus
import com.jarvis.assistant.domain.model.ErrorCenter
import com.jarvis.assistant.domain.model.JarvisSystemError
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.ReasoningEffort
import com.jarvis.assistant.domain.model.SystemSettingPanel
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.AutomationAuditRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.voice.WakeWordServiceController
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

@JsonClass(generateAdapter = true)
data class GeminiCommandPlanDto(
    val summary: String = "",
    val steps: List<GeminiCommandStepDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GeminiCommandStepDto(
    val category: String = "",
    val title: String = "",
    val target: String = "",
    val secondary: String = ""
)

class AiCommandEngine(
    private val phoneAutomationBridge: PhoneAutomationBridge,
    private val automationManager: AutomationManager,
    private val memoryManager: MemoryManager,
    private val wakeWordServiceController: WakeWordServiceController,
    private val securityManager: SecurityManager,
    private val preferencesRepository: UserPreferencesRepository,
    private val auditRepository: AutomationAuditRepository,
    private val errorCenter: ErrorCenter,
    private val apiKeyRepository: ApiKeyRepository? = null,
    private val llmGateway: LlmGateway? = null,
    private val networkChecker: NetworkChecker? = null,
    private val moshi: Moshi? = null
) {
    private val _activePlan = MutableStateFlow<CommandPlan?>(null)
    val activePlan: StateFlow<CommandPlan?> = _activePlan.asStateFlow()

    val auditLogs: Flow<List<AutomationAuditRecord>> = auditRepository.observeAuditLogs(50)

    suspend fun planCommand(rawInput: String, useAiPlannerFallback: Boolean = false): CommandPlan {
        val clean = rawInput.trim()
        val prefs = preferencesRepository.getCurrentPreferences()
        val localSteps = parseDeterministicSteps(clean, prefs.smartAutomationConfirmationRequired)

        val steps = if (localSteps.isNotEmpty() || !useAiPlannerFallback) {
            localSteps.ifEmpty {
                listOf(
                    CommandStep(
                        id = UUID.randomUUID().toString(),
                        orderIndex = 0,
                        category = CommandCategory.AI_QUERY,
                        title = "Process as AI Request",
                        detail = clean,
                        targetPackageOrValue = clean,
                        requiresUserConfirmation = false
                    )
                )
            }
        } else {
            planWithGeminiOrFallback(clean, prefs.smartAutomationConfirmationRequired)
        }

        val requiresApproval = steps.any { it.requiresUserConfirmation }
        val summary = if (steps.size == 1) {
            steps.first().title
        } else {
            "${steps.size}-step workflow prepared"
        }

        val plan = CommandPlan(
            id = UUID.randomUUID().toString(),
            rawInput = clean,
            summary = summary,
            steps = steps,
            requiresApproval = requiresApproval,
            isExecuted = false,
            createdAt = System.currentTimeMillis()
        )
        _activePlan.value = plan
        return plan
    }

    suspend fun executePlan(plan: CommandPlan, userApproved: Boolean): CommandPlan {
        val prefs = preferencesRepository.getCurrentPreferences()
        val updatedSteps = mutableListOf<CommandStep>()

        for (step in plan.steps) {
            if (step.requiresUserConfirmation && !userApproved) {
                updatedSteps.add(
                    step.copy(
                        status = CommandStepStatus.REQUIRES_CONFIRMATION,
                        verificationNote = "User confirmation required before running this step."
                    )
                )
                continue
            }

            if (step.requiredPermission == Manifest.permission.READ_CONTACTS &&
                !phoneAutomationBridge.hasContactsPermission() &&
                step.targetPackageOrValue.any { it.isLetter() }
            ) {
                val msg = "Missing Contacts permission (READ_CONTACTS) to resolve '${step.targetPackageOrValue}'."
                errorCenter.report(
                    JarvisSystemError.PermissionMissing(
                        userMessage = msg,
                        recoveryAction = "Grant Contacts permission or specify a phone number."
                    ),
                    surfaceToUser = false
                )
                updatedSteps.add(
                    step.copy(
                        status = CommandStepStatus.BLOCKED_PERMISSION,
                        verificationNote = msg
                    )
                )
                logAudit(plan.rawInput, step.category, succeeded = false, note = msg)
                continue
            }

            val outcome = executeSingleStep(step, prefs.speechRecognitionLanguage, prefs.wakePhrase)
            val evaluated = outcome.fold(
                onSuccess = { note ->
                    logAudit(plan.rawInput, step.category, succeeded = true, note = note)
                    step.copy(status = CommandStepStatus.EXECUTED, verificationNote = note)
                },
                onFailure = { err ->
                    val note = err.message ?: "Step failed."
                    logAudit(plan.rawInput, step.category, succeeded = false, note = note)
                    step.copy(status = CommandStepStatus.FAILED, verificationNote = note)
                }
            )
            updatedSteps.add(evaluated)
        }

        val finalPlan = plan.copy(steps = updatedSteps, isExecuted = true)
        _activePlan.value = finalPlan
        return finalPlan
    }

    fun clearPlan() {
        _activePlan.value = null
    }

    suspend fun clearAuditLogs() {
        auditRepository.clearLogs()
    }

    private suspend fun executeSingleStep(
        step: CommandStep,
        languageTag: String,
        wakePhrase: String
    ): Result<String> {
        return when (step.category) {
            CommandCategory.OPEN_APP ->
                phoneAutomationBridge.launchAppByNameOrPackage(step.targetPackageOrValue)

            CommandCategory.SYSTEM_SETTING -> {
                val panel = enumValues<SystemSettingPanel>().firstOrNull {
                    it.name == step.targetPackageOrValue
                } ?: SystemSettingPanel.APP_DETAILS
                phoneAutomationBridge.openSystemSettings(panel)
            }

            CommandCategory.PHONE_DIAL ->
                phoneAutomationBridge.prepareDialer(step.targetPackageOrValue)

            CommandCategory.SEND_SMS ->
                phoneAutomationBridge.prepareSms(step.targetPackageOrValue, step.secondaryValue)

            CommandCategory.CALENDAR_EVENT ->
                phoneAutomationBridge.prepareCalendarEvent(
                    title = step.targetPackageOrValue,
                    description = step.secondaryValue
                )

            CommandCategory.CREATE_TASK -> {
                val res = automationManager.execute(
                    AutomationRequest(
                        command = AutomationCommandId.CREATE_TASK,
                        arguments = mapOf("title" to step.targetPackageOrValue),
                        origin = "AiCommandEngine"
                    )
                )
                if (res.status == AutomationExecutionStatus.SUCCESS) {
                    Result.success(res.message)
                } else {
                    Result.failure(IllegalStateException(res.message))
                }
            }

            CommandCategory.CREATE_REMINDER -> {
                val minutes = step.secondaryValue.ifBlank { "30" }
                val res = automationManager.execute(
                    AutomationRequest(
                        command = AutomationCommandId.CREATE_REMINDER,
                        arguments = mapOf(
                            "title" to step.targetPackageOrValue,
                            "minutesFromNow" to minutes
                        ),
                        origin = "AiCommandEngine"
                    )
                )
                if (res.status == AutomationExecutionStatus.SUCCESS) {
                    Result.success(res.message)
                } else {
                    Result.failure(IllegalStateException(res.message))
                }
            }

            CommandCategory.MEMORY_SAVE -> {
                memoryManager.saveWithChecks(
                    category = "Command",
                    content = step.targetPackageOrValue,
                    sensitiveApproved = false,
                    source = "AiCommandEngine"
                ).map { "Saved '${step.targetPackageOrValue}' to memory." }
            }

            CommandCategory.ACCESSIBILITY_GLOBAL -> {
                val action = enumValues<AccessibilityGlobalAction>().firstOrNull {
                    it.name == step.targetPackageOrValue
                } ?: AccessibilityGlobalAction.HOME
                phoneAutomationBridge.performAccessibilityAction(action)
            }

            CommandCategory.WAKE_WORD_CONTROL -> when (step.targetPackageOrValue) {
                "START" -> wakeWordServiceController.startForegroundWakeService(
                    wakePhrase = wakePhrase,
                    languageTag = languageTag
                ).map { "Wake word foreground service started." }
                "PAUSE" -> {
                    wakeWordServiceController.pauseForegroundWakeService()
                    Result.success("Wake word service paused.")
                }
                "RESUME" -> {
                    wakeWordServiceController.resumeForegroundWakeService()
                    Result.success("Wake word service resumed.")
                }
                else -> {
                    wakeWordServiceController.stopForegroundWakeService()
                    Result.success("Wake word service stopped.")
                }
            }

            CommandCategory.SECURITY_CONTROL -> {
                if (securityManager.lockState.value.isPinConfigured) {
                    securityManager.lockNow(manual = true)
                    Result.success("JARVIS locked.")
                } else {
                    Result.failure(IllegalStateException("Configure an App Lock PIN in Privacy & Security first."))
                }
            }

            CommandCategory.AI_QUERY ->
                Result.success("Ready to process via Gemini chat.")
        }
    }

    private fun parseDeterministicSteps(
        rawInput: String,
        confirmSensitive: Boolean
    ): List<CommandStep> {
        val clauses = rawInput
            .split(Regex("""\s+(?:and then|then|and)\s+|;\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val steps = mutableListOf<CommandStep>()
        clauses.forEachIndexed { index, clause ->
            parseSingleClause(clause, index, confirmSensitive)?.let { steps.add(it) }
        }
        return steps
    }

    private fun parseSingleClause(
        clause: String,
        index: Int,
        confirmSensitive: Boolean
    ): CommandStep? {
        val lower = clause.lowercase(Locale.ROOT).trim().trimEnd('.', '!', '?')
        val id = UUID.randomUUID().toString()

        // Reminder clause
        val remindRegex = Regex("""^(?:remind me to|set a reminder to|set reminder to|create reminder)\s+(.+?)(?:\s+in\s+(\d+)\s+(minute|minutes|min|hour|hours|hr|hrs))?$""")
        remindRegex.matchEntire(lower)?.let { m ->
            val title = m.groupValues[1].trim()
            val num = m.groupValues[2].toLongOrNull()
            val unit = m.groupValues[3]
            val mins = when {
                num == null -> 30L
                unit.startsWith("hour") || unit.startsWith("hr") -> (num * 60L).coerceIn(1L, 10080L)
                else -> num.coerceIn(1L, 10080L)
            }
            return CommandStep(
                id = id,
                orderIndex = index,
                category = CommandCategory.CREATE_REMINDER,
                title = "Create Reminder: $title",
                detail = "Triggers in $mins minute(s)",
                targetPackageOrValue = title,
                secondaryValue = mins.toString(),
                requiresUserConfirmation = false
            )
        }

        // Task clause
        val taskPrefixes = listOf("create task ", "add task ", "new task ", "add a task ")
        taskPrefixes.firstOrNull { lower.startsWith(it) }?.let { prefix ->
            val title = clause.trim().substring(prefix.length).trim()
            if (title.isNotEmpty()) {
                return CommandStep(
                    id = id,
                    orderIndex = index,
                    category = CommandCategory.CREATE_TASK,
                    title = "Add Task: $title",
                    detail = "Saves task into JARVIS Task Manager",
                    targetPackageOrValue = title,
                    requiresUserConfirmation = false
                )
            }
        }

        // Calendar clause
        val calPrefixes = listOf("add calendar event ", "schedule event ", "create calendar event ", "schedule ")
        calPrefixes.firstOrNull { lower.startsWith(it) }?.let { prefix ->
            val title = clause.trim().substring(prefix.length).trim()
            if (title.isNotEmpty()) {
                return CommandStep(
                    id = id,
                    orderIndex = index,
                    category = CommandCategory.CALENDAR_EVENT,
                    title = "Calendar Event: $title",
                    detail = "Opens Calendar event composer",
                    targetPackageOrValue = title,
                    requiresUserConfirmation = confirmSensitive
                )
            }
        }

        // Call clause
        val callPrefixes = listOf("call ", "dial ", "phone ")
        callPrefixes.firstOrNull { lower.startsWith(it) }?.let { prefix ->
            val target = clause.trim().substring(prefix.length).trim()
            if (target.isNotEmpty()) {
                return CommandStep(
                    id = id,
                    orderIndex = index,
                    category = CommandCategory.PHONE_DIAL,
                    title = "Prepare Call: $target",
                    detail = "Resolves contact/number and opens Android dialer",
                    targetPackageOrValue = target,
                    requiredPermission = Manifest.permission.READ_CONTACTS,
                    requiresUserConfirmation = confirmSensitive
                )
            }
        }

        // SMS clause
        val smsRegex = Regex("""^(?:send sms to|send message to|text|sms|message)\s+([^:]+?)(?:\s+(?:saying|that|:)\s+(.+))?$""")
        smsRegex.matchEntire(lower)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            return CommandStep(
                id = id,
                orderIndex = index,
                category = CommandCategory.SEND_SMS,
                title = "Prepare SMS to $recipient",
                detail = if (body.isNotBlank()) "Draft: \"$body\"" else "Opens SMS app with recipient",
                targetPackageOrValue = recipient,
                secondaryValue = body,
                requiredPermission = Manifest.permission.READ_CONTACTS,
                requiresUserConfirmation = confirmSensitive
            )
        }

        // System settings
        val settingMap = mapOf(
            "wifi" to SystemSettingPanel.WIFI,
            "wi-fi" to SystemSettingPanel.WIFI,
            "bluetooth" to SystemSettingPanel.BLUETOOTH,
            "location" to SystemSettingPanel.LOCATION,
            "display" to SystemSettingPanel.DISPLAY,
            "sound" to SystemSettingPanel.SOUND,
            "battery" to SystemSettingPanel.BATTERY,
            "accessibility" to SystemSettingPanel.ACCESSIBILITY,
            "notification" to SystemSettingPanel.APP_NOTIFICATIONS
        )
        if (lower.contains("setting")) {
            val matched = settingMap.entries.firstOrNull { lower.contains(it.key) }?.value
            if (matched != null) {
                return CommandStep(
                    id = id,
                    orderIndex = index,
                    category = CommandCategory.SYSTEM_SETTING,
                    title = "Open ${matched.label}",
                    detail = matched.androidActionDescription,
                    targetPackageOrValue = matched.name,
                    requiresUserConfirmation = false
                )
            }
        }

        // Wake word service control
        if (lower.contains("wake")) {
            val mode = when {
                lower.contains("pause") -> "PAUSE"
                lower.contains("resume") -> "RESUME"
                lower.contains("stop") -> "STOP"
                lower.contains("start") || lower.contains("enable") -> "START"
                else -> null
            }
            if (mode != null) {
                return CommandStep(
                    id = id,
                    orderIndex = index,
                    category = CommandCategory.WAKE_WORD_CONTROL,
                    title = "Wake Service: $mode",
                    detail = "Updates foreground microphone wake listener",
                    targetPackageOrValue = mode,
                    requiresUserConfirmation = false
                )
            }
        }

        // Lock app
        if (lower == "lock jarvis" || lower == "lock app") {
            return CommandStep(
                id = id,
                orderIndex = index,
                category = CommandCategory.SECURITY_CONTROL,
                title = "Lock JARVIS",
                detail = "Activates App Lock overlay",
                targetPackageOrValue = "LOCK",
                requiresUserConfirmation = false
            )
        }

        // Accessibility navigation
        when (lower) {
            "go home", "press home" -> return CommandStep(
                id = id, orderIndex = index, category = CommandCategory.ACCESSIBILITY_GLOBAL,
                title = "Global Home", detail = "Triggers Accessibility Home",
                targetPackageOrValue = AccessibilityGlobalAction.HOME.name
            )
            "go back", "press back" -> return CommandStep(
                id = id, orderIndex = index, category = CommandCategory.ACCESSIBILITY_GLOBAL,
                title = "Global Back", detail = "Triggers Accessibility Back",
                targetPackageOrValue = AccessibilityGlobalAction.BACK.name
            )
            "open notifications", "notification shade" -> return CommandStep(
                id = id, orderIndex = index, category = CommandCategory.ACCESSIBILITY_GLOBAL,
                title = "Notification Shade", detail = "Triggers Accessibility Notifications",
                targetPackageOrValue = AccessibilityGlobalAction.NOTIFICATIONS.name
            )
            "open recent apps", "recents" -> return CommandStep(
                id = id, orderIndex = index, category = CommandCategory.ACCESSIBILITY_GLOBAL,
                title = "Recent Apps", detail = "Triggers Accessibility Recents",
                targetPackageOrValue = AccessibilityGlobalAction.RECENTS.name
            )
        }

        // Remember / save memory
        if (lower.startsWith("remember that ") || lower.startsWith("remember ")) {
            val fact = clause.trim().replaceFirst(Regex("^(?i)remember( that)?\\s+"), "").trim()
            if (fact.isNotEmpty()) {
                return CommandStep(
                    id = id,
                    orderIndex = index,
                    category = CommandCategory.MEMORY_SAVE,
                    title = "Save Memory",
                    detail = fact,
                    targetPackageOrValue = fact
                )
            }
        }

        // Launch app
        val openPrefixes = listOf("open ", "launch ", "start app ")
        openPrefixes.firstOrNull { lower.startsWith(it) }?.let { prefix ->
            val target = clause.trim().substring(prefix.length).trim()
            if (target.isNotEmpty()) {
                return CommandStep(
                    id = id,
                    orderIndex = index,
                    category = CommandCategory.OPEN_APP,
                    title = "Open App: $target",
                    detail = "Resolves installed launcher app via PackageManager",
                    targetPackageOrValue = target,
                    requiresUserConfirmation = false
                )
            }
        }

        return null
    }

    private suspend fun planWithGeminiOrFallback(
        cleanInput: String,
        confirmSensitive: Boolean
    ): List<CommandStep> {
        val gateway = llmGateway
        val key = apiKeyRepository?.getApiKey()
        val jsonMoshi = moshi
        if (gateway != null && !key.isNullOrBlank() && jsonMoshi != null && networkChecker?.isOnline() == true) {
            val system = """
                Convert the user request into compact JSON matching:
                {"summary":"short text","steps":[{"category":"OPEN_APP|SYSTEM_SETTING|PHONE_DIAL|SEND_SMS|CALENDAR_EVENT|CREATE_TASK|CREATE_REMINDER|MEMORY_SAVE|AI_QUERY","title":"step title","target":"value","secondary":"optional"}]}
                Return JSON only.
            """.trimIndent()
            val response = runCatching {
                gateway.generateReply(
                    apiKey = key,
                    systemInstruction = system,
                    history = listOf(ChatMessage("plan_req", "plan", MessageRole.USER, cleanInput, System.currentTimeMillis())),
                    config = AiRequestConfig(
                        modelId = "gemini-2.5-flash",
                        temperature = 0.2f,
                        maxOutputTokens = 512,
                        timeoutSeconds = 20,
                        streamingEnabled = false,
                        reasoningEffort = ReasoningEffort.OFF
                    )
                ).text
            }.getOrNull()

            if (!response.isNullOrBlank()) {
                val stripped = response.trim()
                    .removePrefix("```json")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()
                val dto = runCatching { jsonMoshi.adapter(GeminiCommandPlanDto::class.java).fromJson(stripped) }.getOrNull()
                if (dto != null && dto.steps.isNotEmpty()) {
                    return dto.steps.mapIndexed { idx, stepDto ->
                        val cat = enumValues<CommandCategory>().firstOrNull { it.name == stepDto.category }
                            ?: CommandCategory.AI_QUERY
                        CommandStep(
                            id = UUID.randomUUID().toString(),
                            orderIndex = idx,
                            category = cat,
                            title = stepDto.title.ifBlank { cat.label },
                            detail = stepDto.target,
                            targetPackageOrValue = stepDto.target,
                            secondaryValue = stepDto.secondary,
                            requiresUserConfirmation = confirmSensitive && (
                                cat == CommandCategory.PHONE_DIAL ||
                                    cat == CommandCategory.SEND_SMS ||
                                    cat == CommandCategory.CALENDAR_EVENT
                                )
                        )
                    }
                }
            }
        }
        return listOf(
            CommandStep(
                id = UUID.randomUUID().toString(),
                orderIndex = 0,
                category = CommandCategory.AI_QUERY,
                title = "Route to Gemini Reasoning",
                detail = cleanInput,
                targetPackageOrValue = cleanInput
            )
        )
    }

    private suspend fun logAudit(command: String, category: CommandCategory, succeeded: Boolean, note: String) {
        auditRepository.logExecution(
            AutomationAuditRecord(
                id = UUID.randomUUID().toString(),
                commandText = command,
                category = category,
                succeeded = succeeded,
                verificationMessage = note,
                timestamp = System.currentTimeMillis()
            )
        )
    }
}

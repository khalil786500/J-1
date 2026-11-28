package com.jarvis.assistant.domain.model

enum class SecurityEventType(val label: String) {
    PIN_CONFIGURED("PIN Configured"),
    PIN_CHANGED("PIN Changed"),
    PIN_REMOVED("PIN Removed"),
    UNLOCK_PIN_SUCCESS("Unlocked with PIN"),
    UNLOCK_PIN_FAILED("Failed PIN Attempt"),
    UNLOCK_BIOMETRIC_SUCCESS("Unlocked with Biometrics"),
    UNLOCK_BIOMETRIC_FAILED("Failed Biometric Attempt"),
    UNLOCK_DEVICE_CREDENTIAL_SUCCESS("Unlocked with Device Credential"),
    LOCKOUT_TRIGGERED("Temporary Lockout Triggered"),
    APP_LOCKED_MANUAL("Locked Manually"),
    APP_LOCKED_TIMEOUT("Auto-Locked on Timeout"),
    SENSITIVE_SETTINGS_ACCESSED("Sensitive Settings Verified"),
    API_KEY_SAVED("Gemini API Key Saved"),
    API_KEY_DELETED("Gemini API Key Deleted"),
    UNAUTHORIZED_ACTION_BLOCKED("Unauthorized Action Blocked")
}

enum class SecurityEventSeverity { INFO, WARNING, CRITICAL }

data class SecurityEvent(
    val id: String,
    val type: SecurityEventType,
    val message: String,
    val severity: SecurityEventSeverity = SecurityEventSeverity.INFO,
    val timestamp: Long
)

enum class SecurityLockMode {
    DISABLED,
    PIN_ONLY,
    PIN_AND_BIOMETRIC
}

data class SecurityLockState(
    val isPinConfigured: Boolean = false,
    val appLockEnabled: Boolean = false,
    val isLocked: Boolean = false,
    val biometricAvailable: Boolean = false,
    val biometricEnabled: Boolean = false,
    val deviceCredentialFallbackEnabled: Boolean = true,
    val requireAuthForSensitiveSettings: Boolean = true,
    val autoLockTimeoutSeconds: Int = 60,
    val failedAttempts: Int = 0,
    val lockoutUntilMillis: Long = 0L,
    val lastError: String? = null
)

enum class WakeWordEngineMode(val label: String, val description: String) {
    FOREGROUND_SPEECH_SERVICE(
        label = "Foreground Speech Listener",
        description = "Uses Android SpeechRecognizer inside an explicit Foreground Microphone Service with notification controls."
    ),
    OFFLINE_HOTWORD_SLOT_NOT_BUNDLED(
        label = "Dedicated Offline DSP Model (Not Bundled)",
        description = "Pluggable engine interface ready; proprietary native binary (.ppn/Vosk model) is not included in this APK."
    )
}

enum class WakeWordServiceState(val label: String) {
    STOPPED("Stopped"),
    STARTING("Starting Service"),
    LISTENING("Listening"),
    PAUSED("Paused"),
    ERROR("Attention Needed")
}

data class WakeWordRuntimeSnapshot(
    val serviceState: WakeWordServiceState = WakeWordServiceState.STOPPED,
    val engineMode: WakeWordEngineMode = WakeWordEngineMode.FOREGROUND_SPEECH_SERVICE,
    val wakePhrase: String = "Hey JARVIS",
    val activeLanguageTag: String = "en-US",
    val lastHeardTranscript: String = "",
    val lastWakeDetectedAt: Long? = null,
    val lastError: String? = null,
    val offlineBinaryAvailable: Boolean = false
)

enum class BackgroundWorkType(val uniqueName: String, val label: String) {
    REMINDER_RECONCILIATION("jarvis_reminder_reconciliation", "Reminder Reconciliation"),
    MEMORY_MAINTENANCE("jarvis_memory_maintenance", "Memory Index & Hygiene"),
    WAKE_WORD_RECOVERY("jarvis_wake_word_recovery", "Wake Word Service Recovery")
}

enum class BackgroundWorkStatus(val label: String) {
    IDLE("Scheduled / Idle"),
    RUNNING("Running"),
    SUCCEEDED("Completed"),
    RETRY_SCHEDULED("Retry Scheduled"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class BackgroundWorkRecord(
    val workType: BackgroundWorkType,
    val status: BackgroundWorkStatus,
    val lastRunAt: Long?,
    val nextAttemptHint: String = "",
    val summary: String = "",
    val runCount: Int = 0
)

enum class SystemSettingPanel(val label: String, val androidActionDescription: String) {
    WIFI("Wi-Fi Settings", "Open Android Wi-Fi panel"),
    BLUETOOTH("Bluetooth Settings", "Open Android Bluetooth settings"),
    LOCATION("Location Settings", "Open Android Location settings"),
    DISPLAY("Display & Brightness", "Open Display settings"),
    SOUND("Sound & Volume", "Open Sound settings"),
    BATTERY("Battery & Power", "Open Battery optimization settings"),
    APP_NOTIFICATIONS("App Notifications", "Open JARVIS notification settings"),
    ACCESSIBILITY("Accessibility Settings", "Open Android Accessibility settings"),
    APP_DETAILS("JARVIS App Info", "Open JARVIS system permissions")
}

data class InstalledAppInfo(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean = false
)

data class ContactMatch(
    val id: String,
    val displayName: String,
    val phoneNumber: String
)

enum class CommandCategory(val label: String) {
    OPEN_APP("Open App"),
    SYSTEM_SETTING("System Setting"),
    PHONE_DIAL("Prepare Call"),
    SEND_SMS("Prepare SMS"),
    CALENDAR_EVENT("Calendar Event"),
    CREATE_REMINDER("Create Reminder"),
    CREATE_TASK("Create Task"),
    ACCESSIBILITY_GLOBAL("Accessibility Action"),
    WAKE_WORD_CONTROL("Wake Word Control"),
    SECURITY_CONTROL("Security Control"),
    MEMORY_SAVE("Save Memory"),
    AI_QUERY("AI Reasoning")
}

enum class AccessibilityGlobalAction(val label: String) {
    HOME("Go Home"),
    BACK("Navigate Back"),
    RECENTS("Open Recent Apps"),
    NOTIFICATIONS("Open Notification Shade"),
    QUICK_SETTINGS("Open Quick Settings")
}

enum class CommandStepStatus(val label: String) {
    PENDING("Pending"),
    REQUIRES_CONFIRMATION("Awaiting Approval"),
    BLOCKED_PERMISSION("Permission Missing"),
    EXECUTED("Verified Executed"),
    FAILED("Failed"),
    SKIPPED("Skipped")
}

data class CommandStep(
    val id: String,
    val orderIndex: Int,
    val category: CommandCategory,
    val title: String,
    val detail: String,
    val targetPackageOrValue: String = "",
    val secondaryValue: String = "",
    val requiredPermission: String? = null,
    val requiresUserConfirmation: Boolean = false,
    val status: CommandStepStatus = CommandStepStatus.PENDING,
    val verificationNote: String = ""
)

data class CommandPlan(
    val id: String,
    val rawInput: String,
    val summary: String,
    val steps: List<CommandStep>,
    val requiresApproval: Boolean,
    val isExecuted: Boolean = false,
    val createdAt: Long
)

data class AutomationAuditRecord(
    val id: String,
    val commandText: String,
    val category: CommandCategory,
    val succeeded: Boolean,
    val verificationMessage: String,
    val timestamp: Long
)

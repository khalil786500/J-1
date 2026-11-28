package com.jarvis.assistant.voice

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VoiceCommandAction {
    // General
    GREET_JARVIS,
    STATUS_HOW_ARE_YOU,
    DESCRIBE_CAPABILITIES,
    TELL_TIME,
    TELL_DATE,

    // Chat
    START_NEW_CHAT,
    CLEAR_CONVERSATION,
    REPEAT_LAST_ANSWER,
    STOP_SPEAKING,
    CONTINUE_SPEAKING,
    SUMMARIZE_CONVERSATION,

    // Voice Control
    START_LISTENING,
    STOP_LISTENING,
    MUTE_VOICE,
    UNMUTE_VOICE,
    OPEN_VOICE_SETTINGS,
    OPEN_CHAT_SETTINGS,

    // App Navigation
    OPEN_SETTINGS,
    OPEN_CHAT,
    OPEN_VOICE_ASSISTANT,
    OPEN_GEMINI_SETTINGS,
    OPEN_APPEARANCE_SETTINGS,
    OPEN_DASHBOARD,
    OPEN_TASKS,
    OPEN_REMINDERS,
    OPEN_WEB_SEARCH,
    OPEN_DOCUMENTS,
    OPEN_MEMORY,

    // Episode 4 Assistant & Preference Actions
    CREATE_TASK,
    CREATE_REMINDER,
    SEARCH_WEB,
    SET_THEME_DARK,
    SET_THEME_LIGHT,
    SET_THEME_AMOLED,
    SET_LENGTH_SHORT,
    SET_LENGTH_LONG,

    // Episode 5 Smart Phone Automation, Wake Service & Security
    OPEN_AUTOMATION_HUB,
    OPEN_INSTALLED_APP,
    OPEN_SYSTEM_SETTING,
    PREPARE_CALL,
    PREPARE_SMS,
    CREATE_CALENDAR_EVENT,
    ACCESSIBILITY_ACTION,
    LOCK_JARVIS,
    START_WAKE_SERVICE,
    PAUSE_WAKE_SERVICE,
    RESUME_WAKE_SERVICE,
    STOP_WAKE_SERVICE,
    COMPOUND_COMMAND
}

sealed class VoiceRouteResult {
    data class ExecuteAction(
        val action: VoiceCommandAction,
        val spokenFeedback: String,
        val displayReply: String,
        val argument: String = "",
        val extraArguments: Map<String, String> = emptyMap()
    ) : VoiceRouteResult()

    data class NeedsConfirmation(
        val action: VoiceCommandAction,
        val confirmationPrompt: String
    ) : VoiceRouteResult()

    data class SendToGemini(
        val text: String
    ) : VoiceRouteResult()
}

enum class ConfirmationDecision {
    CONFIRMED,
    CANCELLED,
    UNRELATED
}

class VoiceCommandRouter(
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() },
    private val localeProvider: () -> Locale = { Locale.getDefault() }
) {

    fun route(
        rawTranscript: String,
        assistantName: String = "JARVIS",
        wakePhrase: String = "Hey JARVIS"
    ): VoiceRouteResult {
        val cleaned = normalizeCommandText(rawTranscript, assistantName, wakePhrase)
        if (cleaned.isEmpty()) {
            return VoiceRouteResult.SendToGemini(rawTranscript.trim())
        }

        // Question guard: avoid intercepting educational/explanatory questions as UI commands
        if (looksLikeExplanatoryQuestion(cleaned)) {
            return VoiceRouteResult.SendToGemini(rawTranscript.trim())
        }

        // 1. Destructive chat command (requires explicit confirmation)
        if (matchesAny(
                cleaned,
                setOf(
                    "clear conversation",
                    "clear chat",
                    "clear the conversation",
                    "clear the chat",
                    "delete conversation",
                    "delete chat",
                    "گفتگو صاف کریں",
                    "چیٹ صاف کریں"
                )
            )
        ) {
            return VoiceRouteResult.NeedsConfirmation(
                action = VoiceCommandAction.CLEAR_CONVERSATION,
                confirmationPrompt = "Are you sure you want to clear the current conversation? Say confirm to proceed, or cancel."
            )
        }

        // 2. Episode 4 Navigation & Settings commands (specific before general)
        if (matchesAny(cleaned, setOf("open dashboard", "show dashboard", "go to dashboard", "dashboard"))) {
            return action(VoiceCommandAction.OPEN_DASHBOARD, "Opening Command Dashboard.")
        }
        if (matchesAny(cleaned, setOf("open tasks", "show tasks", "task manager", "open task manager"))) {
            return action(VoiceCommandAction.OPEN_TASKS, "Opening Task Manager.")
        }
        if (matchesAny(cleaned, setOf("open reminders", "show reminders", "reminder scheduler", "open reminder scheduler"))) {
            return action(VoiceCommandAction.OPEN_REMINDERS, "Opening Reminders.")
        }
        if (matchesAny(cleaned, setOf("open web search", "show web search", "web search tools"))) {
            return action(VoiceCommandAction.OPEN_WEB_SEARCH, "Opening Web Search workspace.")
        }
        if (matchesAny(cleaned, setOf("open documents", "open files", "open file assistant", "document assistant"))) {
            return action(VoiceCommandAction.OPEN_DOCUMENTS, "Opening Document Assistant.")
        }
        if (matchesAny(cleaned, setOf("open memory", "open memory settings", "memory settings", "show memory"))) {
            return action(VoiceCommandAction.OPEN_MEMORY, "Opening Memory Settings.")
        }
        if (matchesAny(cleaned, setOf("open voice settings", "voice settings", "show voice settings"))) {
            return action(VoiceCommandAction.OPEN_VOICE_SETTINGS, "Opening Voice Settings.")
        }
        if (matchesAny(cleaned, setOf("open chat settings", "chat settings", "show chat settings"))) {
            return action(VoiceCommandAction.OPEN_CHAT_SETTINGS, "Opening Chat Settings.")
        }
        if (matchesAny(
                cleaned,
                setOf(
                    "open gemini settings",
                    "gemini settings",
                    "open api settings",
                    "open api key settings"
                )
            )
        ) {
            return action(VoiceCommandAction.OPEN_GEMINI_SETTINGS, "Opening Gemini API Settings.")
        }
        if (matchesAny(cleaned, setOf("open appearance settings", "appearance settings", "theme settings"))) {
            return action(VoiceCommandAction.OPEN_APPEARANCE_SETTINGS, "Opening Appearance Settings.")
        }
        if (matchesAny(cleaned, setOf("open settings", "settings", "show settings", "سیٹنگز کھولیں"))) {
            return action(VoiceCommandAction.OPEN_SETTINGS, "Opening Core Settings.")
        }
        if (matchesAny(cleaned, setOf("open chat", "open text chat", "return to chat", "back to chat", "go to chat"))) {
            return action(VoiceCommandAction.OPEN_CHAT, "Switching to Text Chat.")
        }
        if (matchesAny(cleaned, setOf("open voice assistant", "voice assistant", "open voice mode"))) {
            return action(VoiceCommandAction.OPEN_VOICE_ASSISTANT, "Voice Assistant is already active.")
        }
        if (matchesAny(cleaned, setOf("open automation", "open automation hub", "open smart automation", "automation center", "background services"))) {
            return action(VoiceCommandAction.OPEN_AUTOMATION_HUB, "Opening Automation & Services Hub.")
        }

        // 2b. Episode 5 Security & Wake Word Service Controls
        if (matchesAny(cleaned, setOf("lock jarvis", "lock app", "enable app lock", "lock screen"))) {
            return action(VoiceCommandAction.LOCK_JARVIS, "Locking JARVIS.")
        }
        if (matchesAny(cleaned, setOf("start wake word", "start wake service", "enable wake service", "start wake listener"))) {
            return action(VoiceCommandAction.START_WAKE_SERVICE, "Starting wake word foreground listener.")
        }
        if (matchesAny(cleaned, setOf("pause wake word", "pause wake service", "pause wake listener"))) {
            return action(VoiceCommandAction.PAUSE_WAKE_SERVICE, "Pausing wake word listener.")
        }
        if (matchesAny(cleaned, setOf("resume wake word", "resume wake service", "resume wake listener"))) {
            return action(VoiceCommandAction.RESUME_WAKE_SERVICE, "Resuming wake word listener.")
        }
        if (matchesAny(cleaned, setOf("stop wake word", "stop wake service", "stop wake listener"))) {
            return action(VoiceCommandAction.STOP_WAKE_SERVICE, "Stopping wake word listener.")
        }

        // 2c. Episode 5 Compound multi-step commands ("... and ...")
        if (cleaned.contains(" and ") && (
                cleaned.startsWith("open ") ||
                    cleaned.startsWith("create ") ||
                    cleaned.startsWith("remind ") ||
                    cleaned.startsWith("call ") ||
                    cleaned.startsWith("dial ") ||
                    cleaned.startsWith("send ") ||
                    cleaned.startsWith("message ") ||
                    cleaned.startsWith("schedule ")
                )
        ) {
            return VoiceRouteResult.ExecuteAction(
                action = VoiceCommandAction.COMPOUND_COMMAND,
                spokenFeedback = "Planning your multi-step workflow.",
                displayReply = "Planning your multi-step workflow.",
                argument = rawTranscript.trim()
            )
        }

        // 2d. Episode 5 System Settings, Accessibility, Phone/SMS/Calendar & App Launching
        val systemSettingMap = mapOf(
            setOf("open wifi settings", "open wi-fi settings", "wifi settings", "wi-fi settings") to "WIFI",
            setOf("open bluetooth settings", "bluetooth settings") to "BLUETOOTH",
            setOf("open location settings", "location settings") to "LOCATION",
            setOf("open display settings", "display settings", "brightness settings") to "DISPLAY",
            setOf("open sound settings", "sound settings", "volume settings") to "SOUND",
            setOf("open battery settings", "battery settings") to "BATTERY",
            setOf("open accessibility settings", "accessibility settings") to "ACCESSIBILITY",
            setOf("open notification settings", "app notification settings") to "APP_NOTIFICATIONS"
        )
        systemSettingMap.entries.firstOrNull { cleaned in it.key }?.let { entry ->
            return VoiceRouteResult.ExecuteAction(
                action = VoiceCommandAction.OPEN_SYSTEM_SETTING,
                spokenFeedback = "Opening system settings panel.",
                displayReply = "Opening system settings panel.",
                argument = entry.value
            )
        }

        if (matchesAny(cleaned, setOf("go home", "press home", "home screen"))) {
            return VoiceRouteResult.ExecuteAction(
                action = VoiceCommandAction.ACCESSIBILITY_ACTION,
                spokenFeedback = "Performing Home navigation.",
                displayReply = "Performing Home navigation.",
                argument = "HOME"
            )
        }
        if (matchesAny(cleaned, setOf("go back", "press back", "navigate back"))) {
            return VoiceRouteResult.ExecuteAction(
                action = VoiceCommandAction.ACCESSIBILITY_ACTION,
                spokenFeedback = "Performing Back navigation.",
                displayReply = "Performing Back navigation.",
                argument = "BACK"
            )
        }
        if (matchesAny(cleaned, setOf("open notifications", "show notifications", "notification shade"))) {
            return VoiceRouteResult.ExecuteAction(
                action = VoiceCommandAction.ACCESSIBILITY_ACTION,
                spokenFeedback = "Opening notification shade.",
                displayReply = "Opening notification shade.",
                argument = "NOTIFICATIONS"
            )
        }
        if (matchesAny(cleaned, setOf("open recent apps", "show recent apps", "recents"))) {
            return VoiceRouteResult.ExecuteAction(
                action = VoiceCommandAction.ACCESSIBILITY_ACTION,
                spokenFeedback = "Opening recent apps.",
                displayReply = "Opening recent apps.",
                argument = "RECENTS"
            )
        }

        val callPrefixes = listOf("call ", "dial ", "phone ")
        callPrefixes.firstOrNull { cleaned.startsWith(it) }?.let { prefix ->
            val target = cleaned.removePrefix(prefix).trim()
            if (target.isNotBlank()) {
                return VoiceRouteResult.ExecuteAction(
                    action = VoiceCommandAction.PREPARE_CALL,
                    spokenFeedback = "Preparing dialer for $target.",
                    displayReply = "Preparing dialer for $target.",
                    argument = target
                )
            }
        }

        val smsRegex = Regex("""^(?:send sms to|send message to|text|sms|message)\s+([^:]+?)(?:\s+(?:saying|that|:)\s+(.+))?$""")
        smsRegex.matchEntire(cleaned)?.let { match ->
            val recipient = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            if (recipient.isNotBlank()) {
                return VoiceRouteResult.ExecuteAction(
                    action = VoiceCommandAction.PREPARE_SMS,
                    spokenFeedback = "Preparing SMS draft for $recipient.",
                    displayReply = "Preparing SMS draft for $recipient.",
                    argument = recipient,
                    extraArguments = mapOf("body" to body)
                )
            }
        }

        val calPrefixes = listOf("add calendar event ", "schedule event ", "create calendar event ")
        calPrefixes.firstOrNull { cleaned.startsWith(it) }?.let { prefix ->
            val eventTitle = cleaned.removePrefix(prefix).trim()
            if (eventTitle.isNotBlank()) {
                return VoiceRouteResult.ExecuteAction(
                    action = VoiceCommandAction.CREATE_CALENDAR_EVENT,
                    spokenFeedback = "Preparing calendar event for $eventTitle.",
                    displayReply = "Preparing calendar event for $eventTitle.",
                    argument = eventTitle
                )
            }
        }

        val openAppPrefixes = listOf("open ", "launch ", "start app ")
        openAppPrefixes.firstOrNull { cleaned.startsWith(it) }?.let { prefix ->
            val appName = cleaned.removePrefix(prefix).trim()
            val reserved = setOf(
                "settings", "chat", "text chat", "voice assistant", "voice settings",
                "chat settings", "gemini settings", "appearance settings", "dashboard",
                "tasks", "reminders", "web search", "documents", "files", "memory",
                "memory settings", "automation", "automation hub", "notifications"
            )
            if (appName.isNotBlank() && appName !in reserved) {
                return VoiceRouteResult.ExecuteAction(
                    action = VoiceCommandAction.OPEN_INSTALLED_APP,
                    spokenFeedback = "Launching $appName.",
                    displayReply = "Launching $appName.",
                    argument = appName
                )
            }
        }

        // 3. Episode 4 Quick Preferences & Summarization
        if (matchesAny(cleaned, setOf("switch to dark mode", "switch to dark theme", "dark mode", "enable dark mode", "dark theme"))) {
            return action(VoiceCommandAction.SET_THEME_DARK, "Switching to Dark HUD theme.")
        }
        if (matchesAny(cleaned, setOf("switch to light mode", "switch to light theme", "light mode", "enable light mode", "light theme"))) {
            return action(VoiceCommandAction.SET_THEME_LIGHT, "Switching to Light Tactical theme.")
        }
        if (matchesAny(cleaned, setOf("switch to amoled", "switch to amoled theme", "amoled mode", "amoled theme", "amoled black", "pitch black mode"))) {
            return action(VoiceCommandAction.SET_THEME_AMOLED, "Switching to AMOLED Pitch Black theme.")
        }
        if (matchesAny(cleaned, setOf("keep answers short", "short responses", "short response mode", "short answers"))) {
            return action(VoiceCommandAction.SET_LENGTH_SHORT, "Response length set to Short.")
        }
        if (matchesAny(cleaned, setOf("give detailed answers", "long responses", "detailed response mode", "long answers"))) {
            return action(VoiceCommandAction.SET_LENGTH_LONG, "Response length set to Long.")
        }
        if (matchesAny(
                cleaned,
                setOf("summarize chat", "summarize conversation", "summarize this chat", "summarize this conversation")
            )
        ) {
            return action(VoiceCommandAction.SUMMARIZE_CONVERSATION, "Summarizing the active conversation.")
        }

        // 4. Episode 4 Parameterized Task / Reminder / Web Search Commands
        val createTaskPrefixes = listOf("create task ", "add task ", "new task ", "add a task ")
        createTaskPrefixes.firstOrNull { cleaned.startsWith(it) }?.let { prefix ->
            val taskTitle = rawTranscript.trim().let { raw ->
                val idx = raw.lowercase(Locale.ROOT).indexOf(prefix.trim())
                if (idx >= 0) raw.substring(idx + prefix.trim().length).trim() else cleaned.removePrefix(prefix).trim()
            }
            if (taskTitle.isNotBlank()) {
                return VoiceRouteResult.ExecuteAction(
                    action = VoiceCommandAction.CREATE_TASK,
                    spokenFeedback = "Adding task: $taskTitle.",
                    displayReply = "Adding task: $taskTitle.",
                    argument = taskTitle
                )
            }
        }

        val remindRegex = Regex("""^(?:remind me to|set a reminder to|set reminder to|create reminder)\s+(.+?)(?:\s+in\s+(\d+)\s+(minute|minutes|min|hour|hours|hr|hrs))?$""")
        remindRegex.matchEntire(cleaned)?.let { match ->
            val titlePart = match.groupValues[1].trim()
            val numVal = match.groupValues[2].toLongOrNull()
            val unit = match.groupValues[3]
            val minutes = when {
                numVal == null -> 30L
                unit.startsWith("hour") || unit.startsWith("hr") -> (numVal * 60L).coerceIn(1L, 10080L)
                else -> numVal.coerceIn(1L, 10080L)
            }
            if (titlePart.isNotBlank()) {
                return VoiceRouteResult.ExecuteAction(
                    action = VoiceCommandAction.CREATE_REMINDER,
                    spokenFeedback = "Scheduling reminder \"$titlePart\" in $minutes minute(s).",
                    displayReply = "Scheduling reminder \"$titlePart\" in $minutes minute(s).",
                    argument = titlePart,
                    extraArguments = mapOf("minutesFromNow" to minutes.toString())
                )
            }
        }

        val webSearchPrefixes = listOf("search the web for ", "web search ", "search online for ", "search wikipedia for ")
        webSearchPrefixes.firstOrNull { cleaned.startsWith(it) }?.let { prefix ->
            val query = rawTranscript.trim().let { raw ->
                val idx = raw.lowercase(Locale.ROOT).indexOf(prefix.trim())
                if (idx >= 0) raw.substring(idx + prefix.trim().length).trim().trimEnd('.', '!', '?') else cleaned.removePrefix(prefix).trim()
            }
            if (query.isNotBlank()) {
                return VoiceRouteResult.ExecuteAction(
                    action = VoiceCommandAction.SEARCH_WEB,
                    spokenFeedback = "Searching the web for $query.",
                    displayReply = "Searching the web for $query.",
                    argument = query
                )
            }
        }

        // 5. Voice control commands
        if (matchesAny(cleaned, setOf("start listening", "listen now", "listen to me"))) {
            return action(VoiceCommandAction.START_LISTENING, "Listening.")
        }
        if (matchesAny(cleaned, setOf("stop listening", "cancel listening", "mic off"))) {
            return action(VoiceCommandAction.STOP_LISTENING, "Microphone stopped.")
        }
        if (matchesAny(cleaned, setOf("mute your voice", "mute voice", "mute", "آواز بند کریں"))) {
            return action(VoiceCommandAction.MUTE_VOICE, "Voice output muted.")
        }
        if (matchesAny(cleaned, setOf("unmute your voice", "unmute voice", "unmute", "آواز کھولیں"))) {
            return action(VoiceCommandAction.UNMUTE_VOICE, "Voice output unmuted.")
        }

        // 6. Chat control commands
        if (matchesAny(cleaned, setOf("start new chat", "new chat", "new conversation", "start a new chat", "نئی چیٹ شروع کریں"))) {
            return action(VoiceCommandAction.START_NEW_CHAT, "Starting a new conversation.")
        }
        if (matchesAny(cleaned, setOf("repeat your last answer", "repeat last answer", "repeat that", "say that again"))) {
            return action(VoiceCommandAction.REPEAT_LAST_ANSWER, "")
        }
        if (matchesAny(cleaned, setOf("stop speaking", "stop talking", "silence", "be quiet", "چپ رہیں", "بولنا بند کریں"))) {
            return action(VoiceCommandAction.STOP_SPEAKING, "")
        }
        if (matchesAny(cleaned, setOf("continue speaking", "resume speaking", "keep speaking"))) {
            return action(VoiceCommandAction.CONTINUE_SPEAKING, "")
        }

        // 7. General commands
        val rawNorm = normalizeLowerStripPunct(rawTranscript)
        if (matchesAny(
                rawNorm,
                setOf("hello jarvis", "hi jarvis", "hey jarvis", "greetings jarvis", "hello", "ہیلو جاروس")
            ) || matchesAny(cleaned, setOf("hello", "hi", "greetings"))
        ) {
            val reply = "At your service. How can $assistantName assist you today?"
            return action(VoiceCommandAction.GREET_JARVIS, reply)
        }

        if (matchesAny(cleaned, setOf("how are you", "how are you doing", "status report", "آپ کیسے ہیں"))) {
            val reply = "All neural systems are operational and ready for your directives."
            return action(VoiceCommandAction.STATUS_HOW_ARE_YOU, reply)
        }

        if (matchesAny(cleaned, setOf("what can you do", "help", "your capabilities"))) {
            val reply = "I can hold voice and text conversations in English, Urdu, Hindi, or Arabic, manage your personal tasks and scheduled reminders, analyze text files, run optional web searches, and control in-app preferences."
            return action(VoiceCommandAction.DESCRIBE_CAPABILITIES, reply)
        }

        if (matchesAny(
                cleaned,
                setOf("tell me the time", "what time is it", "what is the time", "current time", "وقت کیا ہوا ہے")
            )
        ) {
            val timeStr = SimpleDateFormat("h:mm a", localeProvider()).format(Date(clockMillisProvider()))
            return action(VoiceCommandAction.TELL_TIME, "The current time is $timeStr.")
        }

        if (matchesAny(
                cleaned,
                setOf(
                    "tell me today's date",
                    "tell me todays date",
                    "what is today's date",
                    "what is the date",
                    "today's date",
                    "آج کی تاریخ کیا ہے"
                )
            )
        ) {
            val dateStr = SimpleDateFormat("EEEE, MMMM d, yyyy", localeProvider()).format(Date(clockMillisProvider()))
            return action(VoiceCommandAction.TELL_DATE, "Today is $dateStr.")
        }

        return VoiceRouteResult.SendToGemini(rawTranscript.trim())
    }

    fun resolveConfirmationResponse(rawTranscript: String): ConfirmationDecision {
        val norm = normalizeLowerStripPunct(rawTranscript)
        val confirmSet = setOf("yes", "confirm", "yes confirm", "proceed", "do it", "okay", "ok", "sure", "ہاں", "جی", "تصدیق")
        val cancelSet = setOf("no", "cancel", "stop", "never mind", "nevermind", "don't", "do not", "نہیں", "منسوخ")
        return when {
            norm in confirmSet -> ConfirmationDecision.CONFIRMED
            norm in cancelSet -> ConfirmationDecision.CANCELLED
            else -> ConfirmationDecision.UNRELATED
        }
    }

    private fun action(
        cmd: VoiceCommandAction,
        text: String
    ) = VoiceRouteResult.ExecuteAction(
        action = cmd,
        spokenFeedback = text,
        displayReply = text
    )

    private fun normalizeLowerStripPunct(input: String): String {
        return input.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("[.,!?؟۔\"']+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun normalizeCommandText(
        raw: String,
        assistantName: String,
        wakePhrase: String
    ): String {
        var text = normalizeLowerStripPunct(raw)
        val normalizedAssistant = assistantName.lowercase(Locale.ROOT).replace(".", "").trim()
        val normalizedWake = normalizeLowerStripPunct(wakePhrase)

        if (normalizedWake.isNotBlank() && text.startsWith(normalizedWake)) {
            text = text.removePrefix(normalizedWake).trim()
        }
        val prefixes = listOf(
            "hey jarvis",
            "ok jarvis",
            "okay jarvis",
            "jarvis",
            normalizedAssistant,
            "please",
            "can you please",
            "could you please",
            "can you",
            "could you"
        )
        var changed = true
        while (changed) {
            changed = false
            for (prefix in prefixes) {
                if (prefix.isNotBlank() && text.startsWith("$prefix ")) {
                    text = text.removePrefix(prefix).trim()
                    changed = true
                }
            }
        }
        if (text.endsWith(" please")) {
            text = text.removeSuffix(" please").trim()
        }
        return text
    }

    private fun looksLikeExplanatoryQuestion(cleaned: String): Boolean {
        val questionStarters = listOf(
            "why ",
            "explain ",
            "how do ",
            "how does ",
            "how to ",
            "what is the difference ",
            "write ",
            "summarize why ",
            "summarize how "
        )
        return questionStarters.any { cleaned.startsWith(it) }
    }

    private fun matchesAny(candidate: String, targets: Set<String>): Boolean =
        candidate in targets
}

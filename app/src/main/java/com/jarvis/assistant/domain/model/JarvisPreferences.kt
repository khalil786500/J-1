package com.jarvis.assistant.domain.model

enum class DefaultScreen { DASHBOARD, CHAT, VOICE, SETTINGS }
enum class StartupBehavior { RESUME_LAST, NEW_SESSION }
enum class AppLanguage(val tag: String, val displayName: String) {
    ENGLISH("en", "English"),
    URDU("ur", "اردو (Urdu)"),
    HINDI("hi", "हिन्दी (Hindi)"),
    ARABIC("ar", "العربية (Arabic)")
}

enum class AiLanguagePreference(val displayName: String) {
    AUTO_DETECT("Auto-Detect Language"),
    REPLY_IN_USER_LANGUAGE("Reply in User's Language"),
    ENGLISH("English"),
    URDU("Urdu (اردو)"),
    HINDI("Hindi (हिन्दी)"),
    ARABIC("Arabic (العربية)"),
    CUSTOM("Custom Preferred Language")
}

enum class ResponseSpeed(val displayName: String) {
    FAST("Fast (Low Latency)"),
    BALANCED("Balanced"),
    THOROUGH("Thorough (Detailed)")
}

enum class ResponseLength(val displayName: String, val maxTokensHint: Int) {
    SHORT("Short", 512),
    MEDIUM("Medium", 2048),
    LONG("Long", 4096)
}

enum class ResponseStyle(val displayName: String) {
    PROFESSIONAL("Professional"),
    FRIENDLY("Friendly"),
    CASUAL("Casual"),
    TECHNICAL("Technical")
}

enum class ReasoningEffort(val displayName: String, val thinkingBudget: Int?) {
    DEFAULT("Model Default", null),
    OFF("Minimal / Off (Flash)", 0),
    LOW("Light Reasoning", 512),
    MEDIUM("Balanced Reasoning", 2048),
    HIGH("Deep Reasoning", 6144)
}

enum class WebSearchProvider(val displayName: String, val requiresCredentials: Boolean) {
    WIKIPEDIA_OPEN("Wikipedia Open Reference", false),
    GOOGLE_CUSTOM_SEARCH("Google Custom Search API", true),
    SERPER_GOOGLE("Serper Web Search API", true),
    DISABLED("Disabled", false)
}

enum class PreferredInteractionMode(val displayName: String) {
    BALANCED("Balanced (Text + Voice)"),
    TEXT_FIRST("Text-First"),
    VOICE_FIRST("Voice-First")
}

enum class PersonalityPreset(val displayName: String, val summary: String) {
    ORIGINAL_JARVIS("Original JARVIS Style", "Composed, sharp, slightly formal, subtly witty AI butler."),
    PROFESSIONAL("Professional Assistant", "Structured, executive-ready, clear and objective."),
    FRIENDLY("Friendly Assistant", "Warm, approachable, encouraging, conversational."),
    INTELLIGENT_TECHNICAL("Intelligent Technical", "Deep engineering precision, architecture-focused."),
    MINIMAL("Minimal Response", "Ultra-concise answers with zero filler."),
    CUSTOM("Custom Personality", "Uses your custom system instructions verbatim.")
}

enum class CommunicationTone(val displayName: String) {
    FORMAL("Formal"),
    CASUAL("Casual")
}

enum class HumorLevel(val displayName: String) {
    NONE("None"),
    SUBTLE("Subtle"),
    WITTY("Witty")
}

enum class DetailPreference(val displayName: String) {
    CONCISE("Concise"),
    BALANCED("Balanced"),
    DETAILED("Detailed")
}

enum class ThemeMode(val displayName: String) {
    DARK("Dark HUD"),
    LIGHT("Light Tactical"),
    AMOLED_BLACK("AMOLED Pitch Black"),
    AUTOMATIC("System Automatic")
}

enum class AccentColorOption(val displayName: String) {
    CYAN("Arc Cyan"),
    BLUE("Electric Blue"),
    PURPLE("Quantum Purple"),
    GREEN("Matrix Emerald"),
    RED("Crimson Reactor")
}

enum class FontSizeOption(val displayName: String, val scale: Float) {
    SMALL("Small", 0.90f),
    MEDIUM("Medium", 1.00f),
    LARGE("Large", 1.15f)
}

enum class ChatBubbleStyle(val displayName: String) {
    HUD_OUTLINED("HUD Outlined"),
    FILLED_MODERN("Filled Modern"),
    MINIMAL_COMPACT("Minimal Compact")
}

enum class VoiceInteractionMode(val displayName: String) {
    PUSH_TO_TALK("Push-to-Talk"),
    CONTINUOUS("Continuous Conversation")
}

enum class SpeechRecognitionProviderOption(val displayName: String) {
    SYSTEM_DEFAULT("System Speech Service"),
    ON_DEVICE_PREFERRED("On-Device (If Available)")
}

data class SupportedGeminiModel(
    val id: String,
    val displayName: String,
    val supportsTemperature: Boolean = true,
    val supportsStreaming: Boolean = true,
    val supportsThinkingBudget: Boolean = false,
    val minThinkingBudget: Int = 0,
    val maxSupportedOutputTokens: Int = 8192,
    val description: String
)

object GeminiModelCatalog {
    val models = listOf(
        SupportedGeminiModel(
            id = "gemini-2.5-flash",
            displayName = "Gemini 2.5 Flash",
            supportsTemperature = true,
            supportsStreaming = true,
            supportsThinkingBudget = true,
            minThinkingBudget = 0,
            maxSupportedOutputTokens = 8192,
            description = "Fast, balanced reasoning & daily chat"
        ),
        SupportedGeminiModel(
            id = "gemini-2.5-pro",
            displayName = "Gemini 2.5 Pro",
            supportsTemperature = true,
            supportsStreaming = true,
            supportsThinkingBudget = true,
            minThinkingBudget = 128,
            maxSupportedOutputTokens = 8192,
            description = "Deep analytical reasoning & complex coding"
        ),
        SupportedGeminiModel(
            id = "gemini-2.0-flash",
            displayName = "Gemini 2.0 Flash",
            supportsTemperature = true,
            supportsStreaming = true,
            supportsThinkingBudget = false,
            minThinkingBudget = 0,
            maxSupportedOutputTokens = 8192,
            description = "Low-latency previous generation Flash model"
        )
    )

    fun findById(modelId: String): SupportedGeminiModel =
        models.firstOrNull { it.id == modelId } ?: models.first()
}

data class JarvisPreferences(
    // General
    val assistantName: String = "J.A.R.V.I.S.",
    val userName: String = "",
    val welcomeMessage: String = "Neural text, voice, task, and knowledge systems online. How may I assist?",
    val defaultScreen: DefaultScreen = DefaultScreen.CHAT,
    val startupBehavior: StartupBehavior = StartupBehavior.RESUME_LAST,
    val autoSaveConversations: Boolean = true,
    val confirmBeforeClearingChat: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.ENGLISH,
    val defaultAiLanguage: AiLanguagePreference = AiLanguagePreference.REPLY_IN_USER_LANGUAGE,
    val customPreferredLanguage: String = "",

    // AI Assistant
    val aiAssistantEnabled: Boolean = true,
    val defaultProvider: String = "Google Gemini",
    val selectedModelId: String = GeminiModelCatalog.models.first().id,
    val responseSpeed: ResponseSpeed = ResponseSpeed.BALANCED,
    val responseLength: ResponseLength = ResponseLength.MEDIUM,
    val responseStyle: ResponseStyle = ResponseStyle.PROFESSIONAL,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.DEFAULT,
    val autoDetectInputLanguage: Boolean = true,
    val temperature: Float = 0.7f,
    val maxOutputTokens: Int = 2048,
    val streamingEnabled: Boolean = true,
    val retryFailedRequests: Boolean = true,
    val requestTimeoutSeconds: Int = 30,

    // Personality
    val personalityPreset: PersonalityPreset = PersonalityPreset.ORIGINAL_JARVIS,
    val customSystemInstructions: String = "",
    val preferredGreeting: String = "At your service.",
    val communicationTone: CommunicationTone = CommunicationTone.FORMAL,
    val humorLevel: HumorLevel = HumorLevel.SUBTLE,
    val detailPreference: DetailPreference = DetailPreference.BALANCED,
    val userInstructions: String = "",
    val preferredInteractionMode: PreferredInteractionMode = PreferredInteractionMode.BALANCED,

    // Chat
    val showTimestamps: Boolean = true,
    val autoScrollEnabled: Boolean = true,
    val saveChatHistory: Boolean = true,

    // Memory
    val memoryEnabled: Boolean = true,

    // Notifications
    val notificationsEnabled: Boolean = false,
    val notifyOnAiResponse: Boolean = true,
    val notifyOnErrors: Boolean = true,
    val notifyOnBackgroundTasks: Boolean = false,
    val notifyOnTasksAndReminders: Boolean = true,
    val notificationSound: Boolean = true,
    val notificationVibration: Boolean = true,

    // Privacy & Security
    val appLockPreparationEnabled: Boolean = false,

    // Appearance
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentColor: AccentColorOption = AccentColorOption.CYAN,
    val fontSizeOption: FontSizeOption = FontSizeOption.MEDIUM,
    val chatBubbleStyle: ChatBubbleStyle = ChatBubbleStyle.HUD_OUTLINED,
    val animationsEnabled: Boolean = true,
    val glowEffectsEnabled: Boolean = true,
    val compactMode: Boolean = false,

    // Voice & Speech
    val voiceAssistantEnabled: Boolean = true,
    val voiceInputEnabled: Boolean = true,
    val voiceOutputEnabled: Boolean = true,
    val defaultVoiceMode: VoiceInteractionMode = VoiceInteractionMode.PUSH_TO_TALK,
    val autoSendVoiceTranscript: Boolean = true,
    val partialSpeechResultsEnabled: Boolean = true,
    val speechRecognitionTimeoutSeconds: Int = 10,
    val speechRecognitionProvider: SpeechRecognitionProviderOption = SpeechRecognitionProviderOption.SYSTEM_DEFAULT,
    val speechRecognitionLanguage: String = "en-US",
    val assistantVoiceSelection: String = "",
    val speechSpeed: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val speechVolume: Float = 1.0f,
    val autoSpeakResponses: Boolean = true,
    val pushToTalkMode: Boolean = true,
    val speakerOutputEnabled: Boolean = true,
    val voiceMuted: Boolean = false,
    val voiceAudioFeedbackEnabled: Boolean = true,
    val wakeWordEnabled: Boolean = false,
    val wakePhrase: String = "Hey JARVIS",
    val microphoneSensitivity: Float = 0.6f,
    val backgroundListeningEnabled: Boolean = false,

    // Episode 4 Web Search
    val webSearchProvider: WebSearchProvider = WebSearchProvider.WIKIPEDIA_OPEN,

    // Episode 5 Security, Automation & Background Services
    val appLockEnabled: Boolean = false,
    val biometricUnlockEnabled: Boolean = false,
    val deviceCredentialFallbackEnabled: Boolean = true,
    val autoLockTimeoutSeconds: Int = 60,
    val requireAuthForSensitiveSettings: Boolean = true,
    val wakeWordServiceAutoPrompt: Boolean = true,
    val smartAutomationConfirmationRequired: Boolean = true,
    val accessibilityAutomationEnabled: Boolean = false,
    val backgroundWorkersEnabled: Boolean = true,
    val notifyOnSecurityEvents: Boolean = true,
    val notifyOnWakeWordService: Boolean = true
) {
    fun sanitized(): JarvisPreferences {
        val validModel = GeminiModelCatalog.findById(selectedModelId)
        val normalizedMode = if (pushToTalkMode && defaultVoiceMode == VoiceInteractionMode.PUSH_TO_TALK) {
            VoiceInteractionMode.PUSH_TO_TALK
        } else {
            defaultVoiceMode
        }
        val normalizedReasoning = if (!validModel.supportsThinkingBudget) {
            ReasoningEffort.DEFAULT
        } else if (reasoningEffort == ReasoningEffort.OFF && validModel.minThinkingBudget > 0) {
            ReasoningEffort.LOW
        } else {
            reasoningEffort
        }
        return copy(
            assistantName = assistantName.trim().ifEmpty { "J.A.R.V.I.S." }.take(32),
            userName = userName.trim().take(48),
            welcomeMessage = welcomeMessage.trim().ifEmpty {
                "Neural text, voice, task, and knowledge systems online. How may I assist?"
            }.take(240),
            customPreferredLanguage = customPreferredLanguage.trim().take(40),
            selectedModelId = validModel.id,
            reasoningEffort = normalizedReasoning,
            temperature = temperature.coerceIn(0.0f, 2.0f),
            maxOutputTokens = maxOutputTokens.coerceIn(128, validModel.maxSupportedOutputTokens),
            requestTimeoutSeconds = requestTimeoutSeconds.coerceIn(10, 120),
            customSystemInstructions = customSystemInstructions.trim().take(2000),
            preferredGreeting = preferredGreeting.trim().take(100),
            userInstructions = userInstructions.trim().take(1500),
            defaultVoiceMode = normalizedMode,
            speechRecognitionTimeoutSeconds = speechRecognitionTimeoutSeconds.coerceIn(3, 30),
            speechRecognitionLanguage = speechRecognitionLanguage.ifBlank { "en-US" }.take(16),
            assistantVoiceSelection = assistantVoiceSelection.take(128),
            speechSpeed = speechSpeed.coerceIn(0.5f, 2.0f),
            speechPitch = speechPitch.coerceIn(0.5f, 2.0f),
            speechVolume = speechVolume.coerceIn(0.1f, 1.0f),
            wakePhrase = wakePhrase.trim().ifEmpty { "Hey JARVIS" }.take(40),
            microphoneSensitivity = microphoneSensitivity.coerceIn(0.1f, 1.0f),
            autoLockTimeoutSeconds = autoLockTimeoutSeconds.coerceIn(0, 3600)
        )
    }
}

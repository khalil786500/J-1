package com.jarvis.assistant.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.assistant.domain.model.AccentColorOption
import com.jarvis.assistant.domain.model.AiLanguagePreference
import com.jarvis.assistant.domain.model.AppLanguage
import com.jarvis.assistant.domain.model.ChatBubbleStyle
import com.jarvis.assistant.domain.model.CommunicationTone
import com.jarvis.assistant.domain.model.DefaultScreen
import com.jarvis.assistant.domain.model.DetailPreference
import com.jarvis.assistant.domain.model.FontSizeOption
import com.jarvis.assistant.domain.model.HumorLevel
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.PersonalityPreset
import com.jarvis.assistant.domain.model.PreferredInteractionMode
import com.jarvis.assistant.domain.model.ReasoningEffort
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.ResponseSpeed
import com.jarvis.assistant.domain.model.ResponseStyle
import com.jarvis.assistant.domain.model.SpeechRecognitionProviderOption
import com.jarvis.assistant.domain.model.StartupBehavior
import com.jarvis.assistant.domain.model.ThemeMode
import com.jarvis.assistant.domain.model.VoiceInteractionMode
import com.jarvis.assistant.domain.model.WebSearchProvider
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.userSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_user_settings"
)

@JsonClass(generateAdapter = true)
data class JarvisPreferencesDto(
    val assistantName: String = "J.A.R.V.I.S.",
    val userName: String = "",
    val welcomeMessage: String = "Neural text and voice link ready. Speak or enter a directive below.",
    val defaultScreen: String = DefaultScreen.CHAT.name,
    val startupBehavior: String = StartupBehavior.RESUME_LAST.name,
    val autoSaveConversations: Boolean = true,
    val confirmBeforeClearingChat: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val appLanguage: String = AppLanguage.ENGLISH.name,
    val defaultAiLanguage: String = AiLanguagePreference.REPLY_IN_USER_LANGUAGE.name,
    val customPreferredLanguage: String = "",
    val aiAssistantEnabled: Boolean = true,
    val defaultProvider: String = "Google Gemini",
    val selectedModelId: String = "gemini-2.5-flash",
    val responseSpeed: String = ResponseSpeed.BALANCED.name,
    val responseLength: String = ResponseLength.MEDIUM.name,
    val responseStyle: String = ResponseStyle.PROFESSIONAL.name,
    val temperature: Float = 0.7f,
    val maxOutputTokens: Int = 2048,
    val streamingEnabled: Boolean = true,
    val retryFailedRequests: Boolean = true,
    val requestTimeoutSeconds: Int = 30,
    val personalityPreset: String = PersonalityPreset.ORIGINAL_JARVIS.name,
    val customSystemInstructions: String = "",
    val preferredGreeting: String = "At your service.",
    val communicationTone: String = CommunicationTone.FORMAL.name,
    val humorLevel: String = HumorLevel.SUBTLE.name,
    val detailPreference: String = DetailPreference.BALANCED.name,
    val userInstructions: String = "",
    val showTimestamps: Boolean = true,
    val autoScrollEnabled: Boolean = true,
    val saveChatHistory: Boolean = true,
    val memoryEnabled: Boolean = true,
    val notificationsEnabled: Boolean = false,
    val notifyOnAiResponse: Boolean = true,
    val notifyOnErrors: Boolean = true,
    val notifyOnBackgroundTasks: Boolean = false,
    val notificationSound: Boolean = true,
    val notificationVibration: Boolean = true,
    val appLockPreparationEnabled: Boolean = false,
    val themeMode: String = ThemeMode.DARK.name,
    val accentColor: String = AccentColorOption.CYAN.name,
    val fontSizeOption: String = FontSizeOption.MEDIUM.name,
    val chatBubbleStyle: String = ChatBubbleStyle.HUD_OUTLINED.name,
    val animationsEnabled: Boolean = true,
    val glowEffectsEnabled: Boolean = true,
    val compactMode: Boolean = false,
    val voiceAssistantEnabled: Boolean = true,
    val voiceInputEnabled: Boolean = true,
    val voiceOutputEnabled: Boolean = true,
    val defaultVoiceMode: String = VoiceInteractionMode.PUSH_TO_TALK.name,
    val autoSendVoiceTranscript: Boolean = true,
    val partialSpeechResultsEnabled: Boolean = true,
    val speechRecognitionTimeoutSeconds: Int = 10,
    val speechRecognitionProvider: String = SpeechRecognitionProviderOption.SYSTEM_DEFAULT.name,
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
    val reasoningEffort: String = ReasoningEffort.DEFAULT.name,
    val autoDetectInputLanguage: Boolean = true,
    val preferredInteractionMode: String = PreferredInteractionMode.BALANCED.name,
    val notifyOnTasksAndReminders: Boolean = true,
    val webSearchProvider: String = WebSearchProvider.WIKIPEDIA_OPEN.name,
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
)

class UserPreferencesDataStore(
    private val context: Context,
    private val moshi: Moshi
) {
    private val adapter = moshi.adapter(JarvisPreferencesDto::class.java)

    val preferencesFlow: Flow<JarvisPreferences> = context.userSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            val rawJson = prefs[SETTINGS_JSON_KEY]
            if (rawJson.isNullOrBlank()) {
                JarvisPreferences()
            } else {
                parseJsonSafely(rawJson) ?: JarvisPreferences()
            }
        }

    suspend fun getCurrent(): JarvisPreferences = preferencesFlow.first()

    suspend fun save(preferences: JarvisPreferences) {
        val clean = preferences.sanitized()
        val json = adapter.toJson(clean.toDto())
        context.userSettingsDataStore.edit { prefs ->
            prefs[SETTINGS_JSON_KEY] = json
        }
    }

    suspend fun clear() {
        context.userSettingsDataStore.edit { prefs ->
            prefs.remove(SETTINGS_JSON_KEY)
        }
    }

    fun exportJson(preferences: JarvisPreferences): String =
        adapter.indent("  ").toJson(preferences.sanitized().toDto())

    fun parseJsonSafely(json: String): JarvisPreferences? {
        return try {
            adapter.fromJson(json)?.toDomain()?.sanitized()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private val SETTINGS_JSON_KEY = stringPreferencesKey("jarvis_preferences_json_v2")
    }
}

private inline fun <reified T : Enum<T>> safeEnum(name: String, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == name } ?: fallback

private fun JarvisPreferences.toDto() = JarvisPreferencesDto(
    assistantName = assistantName,
    userName = userName,
    welcomeMessage = welcomeMessage,
    defaultScreen = defaultScreen.name,
    startupBehavior = startupBehavior.name,
    autoSaveConversations = autoSaveConversations,
    confirmBeforeClearingChat = confirmBeforeClearingChat,
    hapticFeedbackEnabled = hapticFeedbackEnabled,
    appLanguage = appLanguage.name,
    defaultAiLanguage = defaultAiLanguage.name,
    customPreferredLanguage = customPreferredLanguage,
    aiAssistantEnabled = aiAssistantEnabled,
    defaultProvider = defaultProvider,
    selectedModelId = selectedModelId,
    responseSpeed = responseSpeed.name,
    responseLength = responseLength.name,
    responseStyle = responseStyle.name,
    temperature = temperature,
    maxOutputTokens = maxOutputTokens,
    streamingEnabled = streamingEnabled,
    retryFailedRequests = retryFailedRequests,
    requestTimeoutSeconds = requestTimeoutSeconds,
    personalityPreset = personalityPreset.name,
    customSystemInstructions = customSystemInstructions,
    preferredGreeting = preferredGreeting,
    communicationTone = communicationTone.name,
    humorLevel = humorLevel.name,
    detailPreference = detailPreference.name,
    userInstructions = userInstructions,
    showTimestamps = showTimestamps,
    autoScrollEnabled = autoScrollEnabled,
    saveChatHistory = saveChatHistory,
    memoryEnabled = memoryEnabled,
    notificationsEnabled = notificationsEnabled,
    notifyOnAiResponse = notifyOnAiResponse,
    notifyOnErrors = notifyOnErrors,
    notifyOnBackgroundTasks = notifyOnBackgroundTasks,
    notificationSound = notificationSound,
    notificationVibration = notificationVibration,
    appLockPreparationEnabled = appLockPreparationEnabled,
    themeMode = themeMode.name,
    accentColor = accentColor.name,
    fontSizeOption = fontSizeOption.name,
    chatBubbleStyle = chatBubbleStyle.name,
    animationsEnabled = animationsEnabled,
    glowEffectsEnabled = glowEffectsEnabled,
    compactMode = compactMode,
    voiceAssistantEnabled = voiceAssistantEnabled,
    voiceInputEnabled = voiceInputEnabled,
    voiceOutputEnabled = voiceOutputEnabled,
    defaultVoiceMode = defaultVoiceMode.name,
    autoSendVoiceTranscript = autoSendVoiceTranscript,
    partialSpeechResultsEnabled = partialSpeechResultsEnabled,
    speechRecognitionTimeoutSeconds = speechRecognitionTimeoutSeconds,
    speechRecognitionProvider = speechRecognitionProvider.name,
    speechRecognitionLanguage = speechRecognitionLanguage,
    assistantVoiceSelection = assistantVoiceSelection,
    speechSpeed = speechSpeed,
    speechPitch = speechPitch,
    speechVolume = speechVolume,
    autoSpeakResponses = autoSpeakResponses,
    pushToTalkMode = pushToTalkMode,
    speakerOutputEnabled = speakerOutputEnabled,
    voiceMuted = voiceMuted,
    voiceAudioFeedbackEnabled = voiceAudioFeedbackEnabled,
    wakeWordEnabled = wakeWordEnabled,
    wakePhrase = wakePhrase,
    microphoneSensitivity = microphoneSensitivity,
    backgroundListeningEnabled = backgroundListeningEnabled,
    reasoningEffort = reasoningEffort.name,
    autoDetectInputLanguage = autoDetectInputLanguage,
    preferredInteractionMode = preferredInteractionMode.name,
    notifyOnTasksAndReminders = notifyOnTasksAndReminders,
    webSearchProvider = webSearchProvider.name,
    appLockEnabled = appLockEnabled,
    biometricUnlockEnabled = biometricUnlockEnabled,
    deviceCredentialFallbackEnabled = deviceCredentialFallbackEnabled,
    autoLockTimeoutSeconds = autoLockTimeoutSeconds,
    requireAuthForSensitiveSettings = requireAuthForSensitiveSettings,
    wakeWordServiceAutoPrompt = wakeWordServiceAutoPrompt,
    smartAutomationConfirmationRequired = smartAutomationConfirmationRequired,
    accessibilityAutomationEnabled = accessibilityAutomationEnabled,
    backgroundWorkersEnabled = backgroundWorkersEnabled,
    notifyOnSecurityEvents = notifyOnSecurityEvents,
    notifyOnWakeWordService = notifyOnWakeWordService
)

private fun JarvisPreferencesDto.toDomain() = JarvisPreferences(
    assistantName = assistantName,
    userName = userName,
    welcomeMessage = welcomeMessage,
    defaultScreen = safeEnum(defaultScreen, DefaultScreen.CHAT),
    startupBehavior = safeEnum(startupBehavior, StartupBehavior.RESUME_LAST),
    autoSaveConversations = autoSaveConversations,
    confirmBeforeClearingChat = confirmBeforeClearingChat,
    hapticFeedbackEnabled = hapticFeedbackEnabled,
    appLanguage = safeEnum(appLanguage, AppLanguage.ENGLISH),
    defaultAiLanguage = safeEnum(defaultAiLanguage, AiLanguagePreference.REPLY_IN_USER_LANGUAGE),
    customPreferredLanguage = customPreferredLanguage,
    aiAssistantEnabled = aiAssistantEnabled,
    defaultProvider = defaultProvider,
    selectedModelId = selectedModelId,
    responseSpeed = safeEnum(responseSpeed, ResponseSpeed.BALANCED),
    responseLength = safeEnum(responseLength, ResponseLength.MEDIUM),
    responseStyle = safeEnum(responseStyle, ResponseStyle.PROFESSIONAL),
    temperature = temperature,
    maxOutputTokens = maxOutputTokens,
    streamingEnabled = streamingEnabled,
    retryFailedRequests = retryFailedRequests,
    requestTimeoutSeconds = requestTimeoutSeconds,
    personalityPreset = safeEnum(personalityPreset, PersonalityPreset.ORIGINAL_JARVIS),
    customSystemInstructions = customSystemInstructions,
    preferredGreeting = preferredGreeting,
    communicationTone = safeEnum(communicationTone, CommunicationTone.FORMAL),
    humorLevel = safeEnum(humorLevel, HumorLevel.SUBTLE),
    detailPreference = safeEnum(detailPreference, DetailPreference.BALANCED),
    userInstructions = userInstructions,
    showTimestamps = showTimestamps,
    autoScrollEnabled = autoScrollEnabled,
    saveChatHistory = saveChatHistory,
    memoryEnabled = memoryEnabled,
    notificationsEnabled = notificationsEnabled,
    notifyOnAiResponse = notifyOnAiResponse,
    notifyOnErrors = notifyOnErrors,
    notifyOnBackgroundTasks = notifyOnBackgroundTasks,
    notificationSound = notificationSound,
    notificationVibration = notificationVibration,
    appLockPreparationEnabled = appLockPreparationEnabled,
    themeMode = safeEnum(themeMode, ThemeMode.DARK),
    accentColor = safeEnum(accentColor, AccentColorOption.CYAN),
    fontSizeOption = safeEnum(fontSizeOption, FontSizeOption.MEDIUM),
    chatBubbleStyle = safeEnum(chatBubbleStyle, ChatBubbleStyle.HUD_OUTLINED),
    animationsEnabled = animationsEnabled,
    glowEffectsEnabled = glowEffectsEnabled,
    compactMode = compactMode,
    voiceAssistantEnabled = voiceAssistantEnabled,
    voiceInputEnabled = voiceInputEnabled,
    voiceOutputEnabled = voiceOutputEnabled,
    defaultVoiceMode = safeEnum(defaultVoiceMode, VoiceInteractionMode.PUSH_TO_TALK),
    autoSendVoiceTranscript = autoSendVoiceTranscript,
    partialSpeechResultsEnabled = partialSpeechResultsEnabled,
    speechRecognitionTimeoutSeconds = speechRecognitionTimeoutSeconds,
    speechRecognitionProvider = safeEnum(speechRecognitionProvider, SpeechRecognitionProviderOption.SYSTEM_DEFAULT),
    speechRecognitionLanguage = speechRecognitionLanguage,
    assistantVoiceSelection = assistantVoiceSelection,
    speechSpeed = speechSpeed,
    speechPitch = speechPitch,
    speechVolume = speechVolume,
    autoSpeakResponses = autoSpeakResponses,
    pushToTalkMode = pushToTalkMode,
    speakerOutputEnabled = speakerOutputEnabled,
    voiceMuted = voiceMuted,
    voiceAudioFeedbackEnabled = voiceAudioFeedbackEnabled,
    wakeWordEnabled = wakeWordEnabled,
    wakePhrase = wakePhrase,
    microphoneSensitivity = microphoneSensitivity,
    backgroundListeningEnabled = backgroundListeningEnabled,
    reasoningEffort = safeEnum(reasoningEffort, ReasoningEffort.DEFAULT),
    autoDetectInputLanguage = autoDetectInputLanguage,
    preferredInteractionMode = safeEnum(preferredInteractionMode, PreferredInteractionMode.BALANCED),
    notifyOnTasksAndReminders = notifyOnTasksAndReminders,
    webSearchProvider = safeEnum(webSearchProvider, WebSearchProvider.WIKIPEDIA_OPEN),
    appLockEnabled = appLockEnabled,
    biometricUnlockEnabled = biometricUnlockEnabled,
    deviceCredentialFallbackEnabled = deviceCredentialFallbackEnabled,
    autoLockTimeoutSeconds = autoLockTimeoutSeconds,
    requireAuthForSensitiveSettings = requireAuthForSensitiveSettings,
    wakeWordServiceAutoPrompt = wakeWordServiceAutoPrompt,
    smartAutomationConfirmationRequired = smartAutomationConfirmationRequired,
    accessibilityAutomationEnabled = accessibilityAutomationEnabled,
    backgroundWorkersEnabled = backgroundWorkersEnabled,
    notifyOnSecurityEvents = notifyOnSecurityEvents,
    notifyOnWakeWordService = notifyOnWakeWordService
)

package com.jarvis.assistant.domain.model

enum class VoiceSessionState {
    IDLE,
    LISTENING,
    PROCESSING,
    THINKING,
    SPEAKING,
    ERROR
}

enum class TtsPlaybackState {
    IDLE,
    INITIALIZING,
    READY,
    SPEAKING,
    PAUSED,
    ERROR
}

data class TtsVoiceOption(
    val name: String,
    val displayLabel: String,
    val localeTag: String,
    val isNetworkRequired: Boolean,
    val quality: Int
)

sealed class SpeechRecognitionEvent {
    data object Ready : SpeechRecognitionEvent()
    data object BeginningOfSpeech : SpeechRecognitionEvent()
    data class RmsChanged(val rmsdB: Float) : SpeechRecognitionEvent()
    data class PartialResult(val text: String) : SpeechRecognitionEvent()
    data class FinalResult(val text: String) : SpeechRecognitionEvent()
    data class Error(val error: VoiceError) : SpeechRecognitionEvent()
    data object Ended : SpeechRecognitionEvent()
}

sealed class VoiceError(
    val userMessage: String,
    val recoveryHint: String,
    val isRetryable: Boolean = true
) {
    data object PermissionDenied : VoiceError(
        userMessage = "Microphone permission is required for voice input.",
        recoveryHint = "Grant RECORD_AUDIO permission to speak with JARVIS.",
        isRetryable = false
    )

    data object PermissionPermanentlyDenied : VoiceError(
        userMessage = "Microphone permission is blocked in Android settings.",
        recoveryHint = "Open App Settings and allow Microphone access.",
        isRetryable = false
    )

    data object MicUnavailable : VoiceError(
        userMessage = "Microphone is currently unavailable or in use by another app.",
        recoveryHint = "Close other recording apps and tap the microphone again.",
        isRetryable = true
    )

    data object RecognitionUnavailable : VoiceError(
        userMessage = "Speech recognition service is not installed or unavailable on this device.",
        recoveryHint = "Install or enable Google Speech Recognition, or use Text Chat.",
        isRetryable = false
    )

    data object NoSpeechDetected : VoiceError(
        userMessage = "No speech was detected.",
        recoveryHint = "Tap the microphone and speak clearly close to your device.",
        isRetryable = true
    )

    data object RecognitionTimeout : VoiceError(
        userMessage = "Listening timed out before speech completed.",
        recoveryHint = "Tap the microphone to try again or extend timeout in Voice Settings.",
        isRetryable = true
    )

    data class UnsupportedRecognitionLanguage(val languageTag: String) : VoiceError(
        userMessage = "Speech recognition for '$languageTag' is not supported by the installed engine.",
        recoveryHint = "Switch to English or another installed recognition language.",
        isRetryable = false
    )

    data object NetworkUnavailable : VoiceError(
        userMessage = "Internet connection unavailable.",
        recoveryHint = "Check Wi-Fi or mobile data for Gemini and online speech recognition.",
        isRetryable = true
    )

    data object TtsInitFailed : VoiceError(
        userMessage = "Text-to-Speech engine failed to initialize.",
        recoveryHint = "Check Android Text-to-Speech settings; text replies will still display.",
        isRetryable = false
    )

    data class TtsLanguageUnavailable(val languageTag: String) : VoiceError(
        userMessage = "Installed TTS voices do not support '$languageTag'.",
        recoveryHint = "Install voice data in Android TTS settings or switch speech language.",
        isRetryable = false
    )

    data object TtsMissingVoiceData : VoiceError(
        userMessage = "Voice data for the selected TTS language is not downloaded.",
        recoveryHint = "Download language voice data in Android Text-to-Speech settings.",
        isRetryable = false
    )

    data object AudioInterrupted : VoiceError(
        userMessage = "Audio session was interrupted by another app or system call.",
        recoveryHint = "Tap the microphone when ready to resume.",
        isRetryable = true
    )

    data object AssistantDisabled : VoiceError(
        userMessage = "Voice or AI Assistant is disabled in Settings.",
        recoveryHint = "Enable Voice Assistant and AI Assistant in Settings.",
        isRetryable = false
    )

    data class GeminiFailure(
        val detail: String,
        val canRetry: Boolean,
        val needsApiKey: Boolean = false
    ) : VoiceError(
        userMessage = detail,
        recoveryHint = if (needsApiKey) "Configure a valid Gemini API key in Settings." else "Tap Retry or repeat your request.",
        isRetryable = canRetry
    )
}

enum class WakeWordStatus(val label: String) {
    DISABLED("Disabled"),
    FOREGROUND_PHRASE_READY("Foreground Phrase Filter Only"),
    FOREGROUND_SERVICE_LISTENING("Foreground Microphone Service Active"),
    FOREGROUND_SERVICE_PAUSED("Foreground Service Paused"),
    FOREGROUND_SERVICE_STOPPED("Foreground Service Stopped"),
    FOREGROUND_SERVICE_ERROR("Foreground Service Attention Needed"),
    BACKGROUND_COMING_SOON("Dedicated Offline DSP Model: Not Bundled")
}

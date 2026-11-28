package com.jarvis.assistant.domain.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

sealed class JarvisSystemError(
    open val id: String = UUID.randomUUID().toString(),
    open val category: ErrorCategory,
    open val userMessage: String,
    open val recoveryAction: String,
    open val technicalCause: String = "",
    open val isRetryable: Boolean = true,
    open val timestamp: Long = System.currentTimeMillis()
) {
    enum class ErrorCategory(val label: String) {
        VOICE("Voice / Speech"),
        TTS("Text-to-Speech"),
        WAKE_WORD("Wake Word Service"),
        GEMINI_API("Gemini API"),
        BACKGROUND_SERVICE("Background Work"),
        AUTOMATION("Phone Automation"),
        NOTIFICATION("Notifications"),
        AUTHENTICATION("Security & Lock"),
        DATABASE("Local Database"),
        PERMISSION("Permissions"),
        NETWORK("Connectivity")
    }

    data class VoiceFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = "",
        override val isRetryable: Boolean = true
    ) : JarvisSystemError(
        category = ErrorCategory.VOICE,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = isRetryable
    )

    data class TtsFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.TTS,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = false
    )

    data class WakeWordServiceFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = "",
        override val isRetryable: Boolean = true
    ) : JarvisSystemError(
        category = ErrorCategory.WAKE_WORD,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = isRetryable
    )

    data class GeminiFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = "",
        override val isRetryable: Boolean = true
    ) : JarvisSystemError(
        category = ErrorCategory.GEMINI_API,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = isRetryable
    )

    data class BackgroundWorkFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.BACKGROUND_SERVICE,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = true
    )

    data class AutomationFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.AUTOMATION,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = false
    )

    data class NotificationFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.NOTIFICATION,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = false
    )

    data class AuthenticationFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.AUTHENTICATION,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = true
    )

    data class DatabaseFailure(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.DATABASE,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = false
    )

    data class PermissionMissing(
        override val userMessage: String,
        override val recoveryAction: String,
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.PERMISSION,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = false
    )

    data class NetworkOffline(
        override val userMessage: String = "No active internet connection.",
        override val recoveryAction: String = "Enable Wi-Fi or mobile data and retry.",
        override val technicalCause: String = ""
    ) : JarvisSystemError(
        category = ErrorCategory.NETWORK,
        userMessage = userMessage,
        recoveryAction = recoveryAction,
        technicalCause = technicalCause,
        isRetryable = true
    )
}

class ErrorCenter {
    private val _activeError = MutableStateFlow<JarvisSystemError?>(null)
    val activeError: StateFlow<JarvisSystemError?> = _activeError.asStateFlow()

    private val _errorHistory = MutableStateFlow<List<JarvisSystemError>>(emptyList())
    val errorHistory: StateFlow<List<JarvisSystemError>> = _errorHistory.asStateFlow()

    fun report(error: JarvisSystemError, surfaceToUser: Boolean = true) {
        if (surfaceToUser) {
            _activeError.value = error
        }
        _errorHistory.update { current ->
            (listOf(error) + current).take(50)
        }
    }

    fun dismissActive() {
        _activeError.value = null
    }

    fun clearHistory() {
        _activeError.value = null
        _errorHistory.value = emptyList()
    }
}

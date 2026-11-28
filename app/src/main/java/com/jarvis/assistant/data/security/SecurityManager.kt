package com.jarvis.assistant.data.security

import com.jarvis.assistant.data.notifications.NotificationHelper
import com.jarvis.assistant.domain.model.ErrorCenter
import com.jarvis.assistant.domain.model.JarvisSystemError
import com.jarvis.assistant.domain.model.SecurityEvent
import com.jarvis.assistant.domain.model.SecurityEventSeverity
import com.jarvis.assistant.domain.model.SecurityEventType
import com.jarvis.assistant.domain.model.SecurityLockState
import com.jarvis.assistant.domain.repository.SecurityEventRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

class SecurityManager(
    private val pinCrypto: SecurityPinCrypto,
    private val biometricHelper: BiometricAuthHelper,
    private val preferencesRepository: UserPreferencesRepository,
    private val securityEventRepository: SecurityEventRepository,
    private val errorCenter: ErrorCenter,
    private val notificationHelper: NotificationHelper? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _lockState = MutableStateFlow(SecurityLockState())
    val lockState: StateFlow<SecurityLockState> = _lockState.asStateFlow()

    val securityEvents: Flow<List<SecurityEvent>> = securityEventRepository.observeEvents(50)

    private var lastBackgroundedAtMillis: Long = 0L
    private var sensitiveSettingsVerifiedAtMillis: Long = 0L

    init {
        scope.launch {
            val pinConfigured = pinCrypto.isPinConfigured()
            val prefs = preferencesRepository.getCurrentPreferences()
            val initialLocked = pinConfigured && prefs.appLockEnabled
            _lockState.update {
                it.copy(
                    isPinConfigured = pinConfigured,
                    appLockEnabled = prefs.appLockEnabled,
                    isLocked = initialLocked,
                    biometricAvailable = biometricHelper.isBiometricAvailable(),
                    biometricEnabled = prefs.biometricUnlockEnabled,
                    deviceCredentialFallbackEnabled = prefs.deviceCredentialFallbackEnabled,
                    requireAuthForSensitiveSettings = prefs.requireAuthForSensitiveSettings,
                    autoLockTimeoutSeconds = prefs.autoLockTimeoutSeconds
                )
            }
        }
        scope.launch {
            preferencesRepository.preferences.collectLatest { prefs ->
                val pinConfigured = pinCrypto.isPinConfigured()
                _lockState.update { current ->
                    current.copy(
                        isPinConfigured = pinConfigured,
                        appLockEnabled = prefs.appLockEnabled,
                        biometricAvailable = biometricHelper.isBiometricAvailable(),
                        biometricEnabled = prefs.biometricUnlockEnabled,
                        deviceCredentialFallbackEnabled = prefs.deviceCredentialFallbackEnabled,
                        requireAuthForSensitiveSettings = prefs.requireAuthForSensitiveSettings,
                        autoLockTimeoutSeconds = prefs.autoLockTimeoutSeconds,
                        isLocked = if (!prefs.appLockEnabled || !pinConfigured) false else current.isLocked
                    )
                }
            }
        }
    }

    suspend fun refreshCapabilities() {
        val pinConfigured = pinCrypto.isPinConfigured()
        _lockState.update {
            it.copy(
                isPinConfigured = pinConfigured,
                biometricAvailable = biometricHelper.isBiometricAvailable()
            )
        }
    }

    suspend fun configurePin(pin: String): Result<Unit> {
        val hadPin = pinCrypto.isPinConfigured()
        val result = pinCrypto.savePin(pin)
        if (result.isSuccess) {
            preferencesRepository.update {
                it.copy(
                    appLockEnabled = true,
                    appLockPreparationEnabled = true
                )
            }
            _lockState.update {
                it.copy(
                    isPinConfigured = true,
                    appLockEnabled = true,
                    isLocked = false,
                    failedAttempts = 0,
                    lockoutUntilMillis = 0L,
                    lastError = null
                )
            }
            recordEvent(
                type = if (hadPin) SecurityEventType.PIN_CHANGED else SecurityEventType.PIN_CONFIGURED,
                message = if (hadPin) "App lock PIN updated." else "App lock PIN configured and enabled.",
                severity = SecurityEventSeverity.INFO
            )
        } else {
            val msg = result.exceptionOrNull()?.message ?: "Failed to configure PIN."
            _lockState.update { it.copy(lastError = msg) }
            errorCenter.report(
                JarvisSystemError.AuthenticationFailure(
                    userMessage = msg,
                    recoveryAction = "Enter a 4 to 12 digit numeric PIN."
                ),
                surfaceToUser = false
            )
        }
        return result
    }

    suspend fun disableAndClearPin(): Result<Unit> = runCatching {
        pinCrypto.clearPin()
        preferencesRepository.update {
            it.copy(
                appLockEnabled = false,
                appLockPreparationEnabled = false,
                biometricUnlockEnabled = false
            )
        }
        _lockState.update {
            it.copy(
                isPinConfigured = false,
                appLockEnabled = false,
                isLocked = false,
                biometricEnabled = false,
                failedAttempts = 0,
                lockoutUntilMillis = 0L,
                lastError = null
            )
        }
        recordEvent(
            type = SecurityEventType.PIN_REMOVED,
            message = "App lock PIN cleared and disabled.",
            severity = SecurityEventSeverity.WARNING
        )
    }

    suspend fun verifyPinAndUnlock(pin: String): Boolean {
        val now = System.currentTimeMillis()
        val state = _lockState.value
        if (state.lockoutUntilMillis > now) {
            val secs = ((state.lockoutUntilMillis - now) / 1000L).coerceAtLeast(1L)
            _lockState.update { it.copy(lastError = "Too many attempts. Wait ${secs}s.") }
            return false
        }
        val valid = pinCrypto.verifyPin(pin)
        return if (valid) {
            _lockState.update {
                it.copy(
                    isLocked = false,
                    failedAttempts = 0,
                    lockoutUntilMillis = 0L,
                    lastError = null
                )
            }
            sensitiveSettingsVerifiedAtMillis = now
            recordEvent(
                type = SecurityEventType.UNLOCK_PIN_SUCCESS,
                message = "JARVIS unlocked via PIN.",
                severity = SecurityEventSeverity.INFO
            )
            true
        } else {
            val nextFailures = state.failedAttempts + 1
            val lockoutUntil = if (nextFailures >= MAX_FAILED_ATTEMPTS) {
                now + LOCKOUT_DURATION_MILLIS
            } else {
                0L
            }
            val msg = if (lockoutUntil > 0L) {
                "Maximum attempts reached. Locked for 30 seconds."
            } else {
                "Incorrect PIN (${MAX_FAILED_ATTEMPTS - nextFailures} attempts remaining)."
            }
            _lockState.update {
                it.copy(
                    failedAttempts = nextFailures,
                    lockoutUntilMillis = lockoutUntil,
                    lastError = msg
                )
            }
            recordEvent(
                type = if (lockoutUntil > 0L) SecurityEventType.LOCKOUT_TRIGGERED else SecurityEventType.UNLOCK_PIN_FAILED,
                message = msg,
                severity = if (lockoutUntil > 0L) SecurityEventSeverity.CRITICAL else SecurityEventSeverity.WARNING
            )
            if (lockoutUntil > 0L) {
                val prefs = preferencesRepository.getCurrentPreferences()
                if (prefs.notifyOnSecurityEvents) {
                    notificationHelper?.notifySecurityAlert(
                        prefs = prefs,
                        title = "JARVIS Security Alert",
                        body = "Temporary 30-second lockout triggered after failed PIN attempts."
                    )
                }
            }
            false
        }
    }

    suspend fun verifyPinForChallenge(pin: String): Boolean {
        val ok = pinCrypto.verifyPin(pin)
        if (ok) {
            sensitiveSettingsVerifiedAtMillis = System.currentTimeMillis()
            recordEvent(
                type = SecurityEventType.SENSITIVE_SETTINGS_ACCESSED,
                message = "Sensitive action verified via PIN.",
                severity = SecurityEventSeverity.INFO
            )
        } else {
            recordEvent(
                type = SecurityEventType.UNAUTHORIZED_ACTION_BLOCKED,
                message = "Sensitive action verification failed.",
                severity = SecurityEventSeverity.WARNING
            )
        }
        return ok
    }

    fun onBiometricUnlockSucceeded() {
        val now = System.currentTimeMillis()
        sensitiveSettingsVerifiedAtMillis = now
        _lockState.update {
            it.copy(
                isLocked = false,
                failedAttempts = 0,
                lockoutUntilMillis = 0L,
                lastError = null
            )
        }
        scope.launch {
            recordEvent(
                type = SecurityEventType.UNLOCK_BIOMETRIC_SUCCESS,
                message = "JARVIS unlocked via biometrics.",
                severity = SecurityEventSeverity.INFO
            )
        }
    }

    fun onDeviceCredentialUnlockSucceeded() {
        val now = System.currentTimeMillis()
        sensitiveSettingsVerifiedAtMillis = now
        _lockState.update {
            it.copy(
                isLocked = false,
                failedAttempts = 0,
                lockoutUntilMillis = 0L,
                lastError = null
            )
        }
        scope.launch {
            recordEvent(
                type = SecurityEventType.UNLOCK_DEVICE_CREDENTIAL_SUCCESS,
                message = "JARVIS unlocked via Android device credential.",
                severity = SecurityEventSeverity.INFO
            )
        }
    }

    fun onBiometricUnlockFailed(error: String) {
        _lockState.update { it.copy(lastError = error) }
        scope.launch {
            recordEvent(
                type = SecurityEventType.UNLOCK_BIOMETRIC_FAILED,
                message = error,
                severity = SecurityEventSeverity.WARNING
            )
        }
    }

    fun lockNow(manual: Boolean = true) {
        val state = _lockState.value
        if (!state.appLockEnabled || !state.isPinConfigured) return
        _lockState.update { it.copy(isLocked = true, lastError = null) }
        scope.launch {
            recordEvent(
                type = if (manual) SecurityEventType.APP_LOCKED_MANUAL else SecurityEventType.APP_LOCKED_TIMEOUT,
                message = if (manual) "App locked manually." else "App locked automatically.",
                severity = SecurityEventSeverity.INFO
            )
        }
    }

    fun onAppBackgrounded() {
        lastBackgroundedAtMillis = System.currentTimeMillis()
    }

    fun onAppForegrounded() {
        val state = _lockState.value
        if (!state.appLockEnabled || !state.isPinConfigured) return
        if (lastBackgroundedAtMillis == 0L) return
        val elapsedSeconds = (System.currentTimeMillis() - lastBackgroundedAtMillis) / 1000L
        if (elapsedSeconds >= state.autoLockTimeoutSeconds) {
            lockNow(manual = false)
        }
    }

    fun needsSensitiveSettingsChallenge(): Boolean {
        val state = _lockState.value
        if (!state.appLockEnabled || !state.isPinConfigured || !state.requireAuthForSensitiveSettings) {
            return false
        }
        val elapsed = System.currentTimeMillis() - sensitiveSettingsVerifiedAtMillis
        return elapsed > SENSITIVE_REAUTH_WINDOW_MILLIS
    }

    fun markSensitiveChallengePassed() {
        sensitiveSettingsVerifiedAtMillis = System.currentTimeMillis()
        scope.launch {
            recordEvent(
                type = SecurityEventType.SENSITIVE_SETTINGS_ACCESSED,
                message = "Sensitive settings unlocked after verification.",
                severity = SecurityEventSeverity.INFO
            )
        }
    }

    fun recordSecurityEventAsync(
        type: SecurityEventType,
        message: String,
        severity: SecurityEventSeverity = SecurityEventSeverity.INFO
    ) {
        scope.launch {
            recordEvent(type, message, severity)
        }
    }

    suspend fun clearAuditLog() {
        securityEventRepository.clearEvents()
    }

    private suspend fun recordEvent(
        type: SecurityEventType,
        message: String,
        severity: SecurityEventSeverity
    ) {
        securityEventRepository.logEvent(
            SecurityEvent(
                id = UUID.randomUUID().toString(),
                type = type,
                message = message,
                severity = severity,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    companion object {
        private const val MAX_FAILED_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MILLIS = 30_000L
        private const val SENSITIVE_REAUTH_WINDOW_MILLIS = 60_000L
    }
}

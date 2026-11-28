package com.jarvis.assistant

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.data.notifications.NotificationHelper
import com.jarvis.assistant.domain.model.AppLanguage
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.ThemeMode
import com.jarvis.assistant.ui.navigation.JarvisNavHost
import com.jarvis.assistant.ui.security.AppLockScreen
import com.jarvis.assistant.ui.theme.JarvisTheme
import com.jarvis.assistant.util.LocaleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private var appliedLanguageTag: String = AppLanguage.ENGLISH.tag
    private var pendingWakeActionIntent by mutableStateOf<Intent?>(null)

    override fun attachBaseContext(newBase: Context) {
        val syncPrefs = newBase.getSharedPreferences(LOCALE_PREFS, Context.MODE_PRIVATE)
        val savedTag = syncPrefs.getString(KEY_LANG_TAG, AppLanguage.ENGLISH.tag) ?: AppLanguage.ENGLISH.tag
        appliedLanguageTag = savedTag
        val lang = AppLanguage.entries.firstOrNull { it.tag == savedTag } ?: AppLanguage.ENGLISH
        super.attachBaseContext(LocaleHelper.localizedContext(newBase, lang))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingWakeActionIntent = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        pendingWakeActionIntent = intent
        val appContainer = (application as JarvisApplication).container

        setContent {
            val prefs by appContainer.preferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = JarvisPreferences()
            )
            val lockState by appContainer.securityManager.lockState.collectAsStateWithLifecycle()

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_START -> {
                            appContainer.securityManager.onAppForegrounded()
                        }
                        Lifecycle.Event.ON_STOP -> {
                            appContainer.securityManager.onAppBackgrounded()
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LaunchedEffect(pendingWakeActionIntent, lockState.isLocked) {
                val actionIntent = pendingWakeActionIntent ?: return@LaunchedEffect
                if (lockState.isLocked) return@LaunchedEffect
                when (actionIntent.action) {
                    NotificationHelper.ACTION_RESUME_WAKE_LISTENING -> {
                        pendingWakeActionIntent = null
                        val currentPrefs = appContainer.preferencesRepository.getCurrentPreferences()
                        appContainer.wakeWordServiceController.startForegroundWakeService(
                            wakePhrase = currentPrefs.wakePhrase,
                            languageTag = currentPrefs.speechRecognitionLanguage
                        )
                    }
                    NotificationHelper.ACTION_OPEN_VOICE_COMMAND -> {
                        pendingWakeActionIntent = null
                        val transcript = actionIntent.getStringExtra(NotificationHelper.EXTRA_WAKE_TRANSCRIPT).orEmpty()
                        if (transcript.isNotBlank()) {
                            CoroutineScope(Dispatchers.Main).launch {
                                appContainer.voiceSessionManager.sendPromptToGemini(transcript)
                            }
                        }
                    }
                    else -> {
                        pendingWakeActionIntent = null
                    }
                }
            }

            LaunchedEffect(prefs.appLanguage) {
                val targetTag = prefs.appLanguage.tag
                if (targetTag != appliedLanguageTag) {
                    getSharedPreferences(LOCALE_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_LANG_TAG, targetTag)
                        .apply()
                    recreate()
                }
            }

            val isDark = when (prefs.themeMode) {
                ThemeMode.DARK, ThemeMode.AMOLED_BLACK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.AUTOMATIC -> isSystemInDarkTheme()
            }

            LaunchedEffect(isDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }

            val layoutDir = if (LocaleHelper.isRtl(prefs.appLanguage)) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }

            CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                JarvisTheme(
                    themeMode = prefs.themeMode,
                    accentColor = prefs.accentColor,
                    fontSizeOption = prefs.fontSizeOption,
                    bubbleStyle = prefs.chatBubbleStyle,
                    animationsEnabled = prefs.animationsEnabled,
                    glowEffectsEnabled = prefs.glowEffectsEnabled,
                    compactMode = prefs.compactMode
                ) {
                    if (lockState.isLocked) {
                        AppLockScreen(
                            lockState = lockState,
                            onVerifyPin = { pin -> appContainer.securityManager.verifyPinAndUnlock(pin) },
                            onRequestBiometric = {
                                appContainer.biometricAuthHelper.authenticateBiometric(
                                    activity = this@MainActivity,
                                    title = getString(R.string.lock_title),
                                    subtitle = getString(R.string.lock_subtitle),
                                    onSuccess = { appContainer.securityManager.onBiometricUnlockSucceeded() },
                                    onError = { err -> appContainer.securityManager.onBiometricUnlockFailed(err) }
                                )
                            },
                            onRequestDeviceCredential = {
                                appContainer.biometricAuthHelper.authenticateDeviceCredential(
                                    activity = this@MainActivity,
                                    title = getString(R.string.lock_title),
                                    subtitle = getString(R.string.lock_subtitle),
                                    onSuccess = { appContainer.securityManager.onDeviceCredentialUnlockSucceeded() },
                                    onError = { err -> appContainer.securityManager.onBiometricUnlockFailed(err) }
                                )
                            }
                        )
                    } else {
                        JarvisNavHost(
                            appContainer = appContainer,
                            initialScreen = prefs.defaultScreen,
                            animationsEnabled = prefs.animationsEnabled
                        )
                    }
                }
            }
        }
    }

    companion object {
        private const val LOCALE_PREFS = "jarvis_locale_sync"
        private const val KEY_LANG_TAG = "app_language_tag"
    }
}

package com.jarvis.assistant.data.automation

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import com.jarvis.assistant.domain.model.AccessibilityGlobalAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

class JarvisAccessibilityBridgeService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = WeakReference(this)
        _isConnected.value = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Privacy-preserving bridge: no window content inspection or keystroke logging.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        _isConnected.value = false
        activeInstance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _isConnected.value = false
        activeInstance = null
        super.onDestroy()
    }

    fun executeGlobalAction(action: AccessibilityGlobalAction): Boolean {
        val code = when (action) {
            AccessibilityGlobalAction.HOME -> GLOBAL_ACTION_HOME
            AccessibilityGlobalAction.BACK -> GLOBAL_ACTION_BACK
            AccessibilityGlobalAction.RECENTS -> GLOBAL_ACTION_RECENTS
            AccessibilityGlobalAction.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            AccessibilityGlobalAction.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
        }
        return performGlobalAction(code)
    }

    companion object {
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        private var activeInstance: WeakReference<JarvisAccessibilityBridgeService>? = null

        fun perform(action: AccessibilityGlobalAction): Result<String> {
            val service = activeInstance?.get()
                ?: return Result.failure(
                    IllegalStateException("JARVIS Accessibility Bridge is not enabled in Android Settings.")
                )
            val ok = service.executeGlobalAction(action)
            return if (ok) {
                Result.success("Accessibility action '${action.label}' executed.")
            } else {
                Result.failure(IllegalStateException("Android declined '${action.label}' global action."))
            }
        }

        fun openAccessibilitySettingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
    }
}

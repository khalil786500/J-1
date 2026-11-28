package com.jarvis.assistant.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.domain.model.AccentColorOption
import com.jarvis.assistant.domain.model.ChatBubbleStyle
import com.jarvis.assistant.domain.model.FontSizeOption
import com.jarvis.assistant.domain.model.ThemeMode
import com.jarvis.assistant.ui.components.JarvisChipSelector
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.components.JarvisSwitchRow
import com.jarvis.assistant.ui.theme.JarvisPalette

@Composable
fun AppearanceSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences

    JarvisSettingsScaffold(
        title = "APPEARANCE SETTINGS",
        subtitle = "THEME, ACCENTS, TYPOGRAPHY & EFFECTS",
        onNavigateBack = onNavigateBack
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("THEME & ACCENT COLOR", Icons.Outlined.Palette)

            JarvisChipSelector(
                label = "Interface Theme",
                options = ThemeMode.entries,
                selected = prefs.themeMode,
                optionLabel = { it.displayName },
                onSelect = viewModel::setThemeMode
            )

            JarvisChipSelector(
                label = "Accent Color",
                options = AccentColorOption.entries,
                selected = prefs.accentColor,
                optionLabel = { it.displayName },
                onSelect = viewModel::setAccentColor
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("TYPOGRAPHY & CHAT BUBBLES", Icons.Outlined.Palette)

            JarvisChipSelector(
                label = "Font Size",
                options = FontSizeOption.entries,
                selected = prefs.fontSizeOption,
                optionLabel = { it.displayName },
                onSelect = viewModel::setFontSize
            )

            JarvisChipSelector(
                label = "Chat Bubble Style",
                options = ChatBubbleStyle.entries,
                selected = prefs.chatBubbleStyle,
                optionLabel = { it.displayName },
                onSelect = viewModel::setBubbleStyle
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("VISUAL EFFECTS", Icons.Outlined.Palette)

            JarvisSwitchRow(
                title = "Animation Effects",
                subtitle = "Arc reactor rotation, pulsing rings, and smooth transitions",
                checked = prefs.animationsEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(animationsEnabled = enabled) }
                },
                testTag = "switch_animations"
            )

            JarvisSwitchRow(
                title = "Glow Effects",
                subtitle = "Neon halos on reactor, buttons, and highlighted cards",
                checked = prefs.glowEffectsEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(glowEffectsEnabled = enabled) }
                },
                testTag = "switch_glow"
            )

            JarvisSwitchRow(
                title = "Compact Interface Mode",
                subtitle = "Tighter spacing across cards and chat bubbles",
                checked = prefs.compactMode,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(compactMode = enabled) }
                },
                testTag = "switch_compact"
            )
        }
    }
}

@Composable
fun NotificationSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    fun checkNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    var hasPermission by remember { mutableStateOf(checkNotificationPermission()) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            viewModel.updatePreferences { it.copy(notificationsEnabled = true) }
            viewModel.postFeedback("Notifications enabled")
        } else {
            viewModel.updatePreferences { it.copy(notificationsEnabled = false) }
            viewModel.postFeedback("Notification permission denied")
        }
    }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    JarvisSettingsScaffold(
        title = "NOTIFICATION SETTINGS",
        subtitle = "ALERTS, SOUND & PERMISSION STATUS",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader(
                title = "PERMISSION STATUS",
                icon = Icons.Outlined.Notifications,
                badgeText = if (hasPermission) "GRANTED" else "NOT GRANTED",
                badgeColor = if (hasPermission) palette.successGreen else palette.warningAmber
            )
            Text(
                text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    "Android 13+ requires POST_NOTIFICATIONS runtime permission before posting alerts."
                } else {
                    "Notifications follow your system app notification setting."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            JarvisSwitchRow(
                title = "Enable Notifications",
                subtitle = "Allow JARVIS to post status alerts when enabled",
                checked = prefs.notificationsEnabled && hasPermission,
                onCheckedChange = { enable ->
                    if (!enable) {
                        viewModel.updatePreferences { it.copy(notificationsEnabled = false) }
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !checkNotificationPermission()) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        hasPermission = checkNotificationPermission()
                        viewModel.updatePreferences { it.copy(notificationsEnabled = true) }
                    }
                },
                testTag = "switch_notifications"
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("NOTIFICATION CHANNELS", Icons.Outlined.Notifications)

            JarvisSwitchRow(
                title = "AI Response Notifications",
                subtitle = "Notify when Gemini completes a response",
                checked = prefs.notifyOnAiResponse,
                enabled = prefs.notificationsEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(notifyOnAiResponse = v) } }
            )

            JarvisSwitchRow(
                title = "Error Notifications",
                subtitle = "Alert on network or Gemini API link faults",
                checked = prefs.notifyOnErrors,
                enabled = prefs.notificationsEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(notifyOnErrors = v) } }
            )

            JarvisSwitchRow(
                title = "Background Task Notifications",
                subtitle = "Prepared for Episode 3 background voice/automation tasks",
                checked = prefs.notifyOnBackgroundTasks,
                enabled = prefs.notificationsEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(notifyOnBackgroundTasks = v) } },
                badgeText = "COMING SOON"
            )

            JarvisSwitchRow(
                title = "Notification Sound",
                checked = prefs.notificationSound,
                enabled = prefs.notificationsEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(notificationSound = v) } }
            )

            JarvisSwitchRow(
                title = "Vibration",
                checked = prefs.notificationVibration,
                enabled = prefs.notificationsEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(notificationVibration = v) } }
            )
        }
    }
}

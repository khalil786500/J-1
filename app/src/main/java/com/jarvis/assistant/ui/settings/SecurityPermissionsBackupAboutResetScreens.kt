package com.jarvis.assistant.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.BuildConfig
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.components.JarvisSwitchRow
import com.jarvis.assistant.ui.theme.JarvisPalette

@Composable
fun PrivacySecurityScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onOpenGeminiApiSettings: () -> Unit,
    onOpenPermissions: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }
    var showWipeSensitiveDialog by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    if (showWipeSensitiveDialog) {
        AlertDialog(
            onDismissRequest = { showWipeSensitiveDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Erase All Sensitive Data?") },
            text = { Text("This deletes all encrypted Gemini API keys, all conversations, and all saved memory items.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearSensitiveData()
                        showWipeSensitiveDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Erase All") }
            },
            dismissButton = {
                TextButton(onClick = { showWipeSensitiveDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Clear Chat History?") },
            text = { Text("All stored conversations and messages will be permanently deleted.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllConversations()
                        showClearHistoryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Clear History") }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "PRIVACY & SECURITY",
        subtitle = "ENCRYPTION, LOCK PREP & DATA CONTROLS",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("SECURITY SAFEGUARDS", Icons.Outlined.Security)

            JarvisSwitchRow(
                title = "App Lock Preparation",
                subtitle = "Saves preference for future biometric/PIN gate. Lock screen enforcement is not active yet.",
                checked = prefs.appLockPreparationEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(appLockPreparationEnabled = v) } },
                badgeText = "COMING SOON"
            )

            Text(
                text = "Voice Privacy: Microphone input activates ONLY on explicit user tap in the foreground. No audio recordings are saved on disk. Spoken audio is processed by your device's Android SpeechRecognizer provider (system cloud or on-device depending on device support).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "API Key Protection: Stored with Android Keystore AES-256-GCM encryption in private DataStore. Backup/auto-backup is disabled so encrypted key blobs never leave the device.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Network Security: Strict HTTPS TLS only; x-goog-api-key header is redacted from logs. LlmGateway is modular for future backend proxy migration.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onOpenGeminiApiSettings,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, palette.borderCyan)
                ) {
                    Text("Manage API Keys", color = palette.neonCyan)
                }
                OutlinedButton(
                    onClick = onOpenPermissions,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, palette.borderCyan)
                ) {
                    Text("Permissions", color = palette.neonCyan)
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("DATA DELETION CONTROLS", Icons.Outlined.DeleteForever)

            OutlinedButton(
                onClick = { showClearHistoryDialog = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Clear Chat History")
            }

            Button(
                onClick = { showWipeSensitiveDialog = true },
                modifier = Modifier.fillMaxWidth().testTag("clear_sensitive_data_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Clear Sensitive Data (Keys, Chats & Memory)")
            }
        }
    }
}

@Composable
fun PermissionsManagerScreen(
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }

    fun isMicGranted(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun isNotificationGranted(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }

    fun isInternetConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun canScheduleExact(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return am.canScheduleExactAlarms()
    }

    fun isIgnoringBatteryOpt(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    var micGranted by remember { mutableStateOf(isMicGranted()) }
    var notifGranted by remember { mutableStateOf(isNotificationGranted()) }
    var internetOnline by remember { mutableStateOf(isInternetConnected()) }
    var exactAlarmsAllowed by remember { mutableStateOf(canScheduleExact()) }
    var batteryUnrestricted by remember { mutableStateOf(isIgnoringBatteryOpt()) }
    val speechAvailable = remember { SpeechRecognizer.isRecognitionAvailable(context) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> micGranted = granted }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> notifGranted = granted }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
        context.startActivity(intent)
    }

    JarvisSettingsScaffold(
        title = "PERMISSIONS MANAGER",
        subtitle = "DEVICE CAPABILITIES & ACCESS",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard {
            JarvisSectionHeader(
                title = "MICROPHONE (RECORD_AUDIO)",
                icon = Icons.Outlined.Mic,
                badgeText = if (micGranted) "GRANTED" else "DENIED",
                badgeColor = if (micGranted) palette.successGreen else palette.warningAmber
            )
            Text(
                text = "Required only when you tap the microphone button in the Voice Assistant for Speech-to-Text input. JARVIS never records audio in the background.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!micGranted) {
                    OutlinedButton(
                        onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        border = BorderStroke(1.dp, palette.neonCyan)
                    ) {
                        Text("Grant Microphone", color = palette.neonCyan)
                    }
                }
                OutlinedButton(
                    onClick = { openAppSettings() },
                    border = BorderStroke(1.dp, palette.borderSubtle)
                ) {
                    Text("System Settings")
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader(
                title = "NOTIFICATIONS",
                icon = Icons.Outlined.Notifications,
                badgeText = if (notifGranted) "GRANTED" else "DENIED",
                badgeColor = if (notifGranted) palette.successGreen else palette.warningAmber
            )
            Text(
                text = "Used only when you enable alerts for Gemini responses and link errors.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!notifGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    OutlinedButton(
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        border = BorderStroke(1.dp, palette.neonCyan)
                    ) {
                        Text("Grant Notifications", color = palette.neonCyan)
                    }
                }
                OutlinedButton(
                    onClick = { openAppSettings() },
                    border = BorderStroke(1.dp, palette.borderSubtle)
                ) {
                    Text("System Settings")
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader(
                title = "INTERNET ACCESS",
                icon = Icons.Outlined.Wifi,
                badgeText = if (internetOnline) "ONLINE" else "OFFLINE",
                badgeColor = if (internetOnline) palette.successGreen else MaterialTheme.colorScheme.error
            )
            Text(
                text = "Install-time permission required to communicate securely over HTTPS with Google Gemini.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { internetOnline = isInternetConnected() },
                border = BorderStroke(1.dp, palette.borderCyan)
            ) {
                Text("Refresh Network Status", color = palette.neonCyan)
            }
        }

        JarvisHudCard {
            JarvisSectionHeader(
                title = "SPEECH RECOGNITION SERVICE",
                icon = Icons.Outlined.VerifiedUser,
                badgeText = if (speechAvailable) "AVAILABLE" else "UNAVAILABLE",
                badgeColor = if (speechAvailable) palette.successGreen else palette.warningAmber
            )
            Text(
                text = if (speechAvailable) {
                    "Android SpeechRecognizer service is available on this device for voice recognition."
                } else {
                    "No system speech recognition service detected on this device/emulator."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        JarvisHudCard {
            JarvisSectionHeader(
                title = "EXACT REMINDER ALARMS",
                icon = Icons.Outlined.Notifications,
                badgeText = if (exactAlarmsAllowed) "ALLOWED" else "INEXACT FALLBACK",
                badgeColor = if (exactAlarmsAllowed) palette.successGreen else palette.warningAmber
            )
            Text(
                text = if (exactAlarmsAllowed) {
                    "SCHEDULE_EXACT_ALARM is permitted for punctual task and reminder alerts."
                } else {
                    "Exact alarm access is restricted by Android. Reminders fall back safely to battery-saved inexact scheduling until allowed."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !exactAlarmsAllowed) {
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            runCatching { context.startActivity(intent) }
                        },
                        border = BorderStroke(1.dp, palette.neonCyan)
                    ) { Text("Allow Exact Alarms", color = palette.neonCyan) }
                }
                OutlinedButton(
                    onClick = { exactAlarmsAllowed = canScheduleExact() },
                    border = BorderStroke(1.dp, palette.borderSubtle)
                ) { Text("Refresh") }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader(
                title = "BATTERY OPTIMIZATION & BOOT RESCHEDULING",
                icon = Icons.Outlined.VerifiedUser,
                badgeText = if (batteryUnrestricted) "UNRESTRICTED" else "OPTIMIZED",
                badgeColor = if (batteryUnrestricted) palette.successGreen else palette.warningAmber
            )
            Text(
                text = "Aggressive OEM battery optimization can delay background alarms. BootCompletedReceiver automatically restores scheduled reminders after device reboot.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        runCatching { context.startActivity(intent) }
                    },
                    border = BorderStroke(1.dp, palette.borderCyan)
                ) { Text("Battery Settings", color = palette.neonCyan) }
                OutlinedButton(
                    onClick = { batteryUnrestricted = isIgnoringBatteryOpt() },
                    border = BorderStroke(1.dp, palette.borderSubtle)
                ) { Text("Refresh") }
            }
        }
    }
}

@Composable
fun BackupAndRestoreScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var showResetConfirm by remember { mutableStateOf(false) }

    val exportSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportSettingsToUri(context, it) } }

    val importSettingsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importSettingsFromUri(context, it) } }

    val exportChatsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportChatHistoryToUri(context, it) } }

    val importChatsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importChatHistoryFromUri(context, it) } }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Reset All Preferences?") },
            text = { Text("Restores appearance, personality, language, and AI preferences to defaults. API keys and chat history remain intact.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetAllPreferences()
                        showResetConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "BACKUP & RESTORE",
        subtitle = "SAFE JSON EXPORT & IMPORT",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("SETTINGS BACKUP", Icons.Outlined.Backup)
            Text(
                text = "Exports your personalization, theme, AI, and language preferences as JSON. Encrypted Gemini API keys are NEVER included in exported files.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { exportSettingsLauncher.launch("jarvis_settings_backup.json") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export Settings")
                }

                OutlinedButton(
                    onClick = { importSettingsLauncher.launch(arrayOf("application/json")) },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, palette.neonCyan)
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Settings", color = palette.neonCyan)
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("CHAT HISTORY BACKUP", Icons.Outlined.Backup)
            Text(
                text = "Back up or restore all locally saved conversations and messages.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { exportChatsLauncher.launch("jarvis_chats_backup.json") },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Backup Chats")
                }

                OutlinedButton(
                    onClick = { importChatsLauncher.launch(arrayOf("application/json")) },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, palette.neonCyan)
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restore Chats", color = palette.neonCyan)
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("RESET PREFERENCES", Icons.Outlined.RestartAlt)
            OutlinedButton(
                onClick = { showResetConfirm = true },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Reset Preferences to Defaults")
            }
        }
    }
}

@Composable
fun AboutJarvisScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    var showLicensesDialog by remember { mutableStateOf(false) }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Open Source Licenses") },
            text = {
                Text(
                    text = "• Jetpack Compose & Material 3 (Apache 2.0)\n" +
                        "• AndroidX Room, DataStore & Navigation (Apache 2.0)\n" +
                        "• Kotlin Coroutines (Apache 2.0)\n" +
                        "• Square Retrofit, OkHttp & Moshi (Apache 2.0)\n" +
                        "• Google Fonts: Orbitron, Space Grotesk, JetBrains Mono (OFL)",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) {
                    Text("Close", color = palette.neonCyan)
                }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "ABOUT JARVIS",
        subtitle = "SYSTEM MANIFEST & ARCHITECTURE",
        onNavigateBack = onNavigateBack
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("APPLICATION INFORMATION", Icons.Outlined.Info)
            val modelName = GeminiModelCatalog.findById(prefs.selectedModelId).displayName

            InfoLine("App Name", "JARVIS AI Assistant")
            InfoLine("Version", "Episode 4 – Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
            InfoLine("Episode Number", "Episode 4 — Advanced Personal AI Assistant")
            InfoLine("Package Name", BuildConfig.APPLICATION_ID)
            InfoLine("Developer", "JARVIS Mobile Architecture Team")
            InfoLine("Current AI Provider", prefs.defaultProvider)
            InfoLine("Current Gemini Model", "$modelName (${prefs.selectedModelId})")
        }

        JarvisHudCard {
            JarvisSectionHeader("PRIVACY & ARCHITECTURE", Icons.Outlined.Security)
            Text(
                text = "JARVIS stores conversations and personal memory strictly locally on your device using Room SQLite, preferences in Jetpack DataStore, and Gemini API keys encrypted via Android Keystore (AES-256-GCM). No telemetry or third-party trackers are included.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { showLicensesDialog = true },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, palette.neonCyan)
            ) {
                Text("View Open Source Licenses", color = palette.neonCyan)
            }
        }
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun ResetSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingAction by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    if (pendingAction != null) {
        val action = pendingAction!!
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Confirm Reset Action") },
            text = {
                Text(
                    when (action) {
                        "prefs" -> "Reset all customization, theme, language, and AI preferences to defaults?"
                        "chats" -> "Permanently delete all conversations and chat messages?"
                        "memory" -> "Permanently delete all saved personal memory items?"
                        "keys" -> "Delete all encrypted Gemini API keys from Keystore?"
                        else -> "Erase ALL preferences, conversations, memory, and API keys?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        when (action) {
                            "prefs" -> viewModel.resetAllPreferences()
                            "chats" -> viewModel.clearAllConversations()
                            "memory" -> viewModel.clearAllMemory()
                            "keys" -> viewModel.wipeAllApiKeys()
                            "all" -> {
                                viewModel.resetAllPreferences()
                                viewModel.clearSensitiveData()
                            }
                        }
                        pendingAction = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Confirm") }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "RESET SETTINGS",
        subtitle = "SELECTIVE & FULL SYSTEM RESET",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard {
            JarvisSectionHeader("GRANULAR RESETS", Icons.Outlined.RestartAlt)
            Text(
                text = "Every destructive reset requires confirmation before modifying your data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = { pendingAction = "prefs" },
                modifier = Modifier.fillMaxWidth().testTag("reset_preferences_button"),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Reset Preferences to Defaults") }

            OutlinedButton(
                onClick = { pendingAction = "chats" },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Reset / Clear All Conversations") }

            OutlinedButton(
                onClick = { pendingAction = "memory" },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Reset / Clear Saved Memory") }

            OutlinedButton(
                onClick = { pendingAction = "keys" },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Wipe All Stored API Keys") }

            Button(
                onClick = { pendingAction = "all" },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("Factory Reset JARVIS Data") }
        }
    }
}

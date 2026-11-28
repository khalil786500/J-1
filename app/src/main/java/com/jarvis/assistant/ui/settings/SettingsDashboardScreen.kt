package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.navigation.JarvisRoutes
import com.jarvis.assistant.ui.theme.JarvisPalette

private data class SettingsCategoryItem(
    val route: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val badge: String? = null,
    val testTag: String
)

@Composable
fun SettingsDashboardScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToCategory: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val modelDisplay = GeminiModelCatalog.findById(prefs.selectedModelId).displayName

    val categories = listOf(
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_GENERAL,
            title = "General Settings",
            subtitle = "${prefs.assistantName} · ${prefs.appLanguage.displayName}",
            icon = Icons.Outlined.Tune,
            testTag = "cat_general"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_AI,
            title = "AI Assistant Settings",
            subtitle = if (prefs.aiAssistantEnabled) modelDisplay else "Assistant Paused",
            icon = Icons.Outlined.AutoAwesome,
            testTag = "cat_ai"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_GEMINI_API,
            title = "Gemini API Settings",
            subtitle = if (state.hasApiKey) "Active Key Encrypted" else "No Key Configured",
            icon = Icons.Outlined.Key,
            badge = if (state.hasApiKey) "ACTIVE" else "REQUIRED",
            testTag = "cat_gemini_api"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_CHAT,
            title = "Chat Settings",
            subtitle = "${state.conversations.size} saved conversation(s)",
            icon = Icons.Outlined.Forum,
            testTag = "cat_chat"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_PERSONALITY,
            title = "Personality Settings",
            subtitle = prefs.personalityPreset.displayName,
            icon = Icons.Outlined.Psychology,
            testTag = "cat_personality"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_LANGUAGE,
            title = "Language Settings",
            subtitle = prefs.defaultAiLanguage.displayName,
            icon = Icons.Outlined.Language,
            testTag = "cat_language"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_VOICE,
            title = "Voice Assistant Settings",
            subtitle = if (prefs.voiceAssistantEnabled) {
                "${prefs.defaultVoiceMode.displayName} · ${prefs.speechRecognitionLanguage}"
            } else {
                "Voice Assistant Paused"
            },
            icon = Icons.Outlined.Mic,
            badge = if (prefs.voiceAssistantEnabled) "ACTIVE" else null,
            testTag = "cat_voice"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_SPEECH,
            title = "Speech Settings",
            subtitle = if (prefs.voiceOutputEnabled) {
                String.format("TTS Enabled · %.2fx speed", prefs.speechSpeed)
            } else {
                "Text-to-Speech Muted"
            },
            icon = Icons.Outlined.GraphicEq,
            badge = if (prefs.voiceOutputEnabled) "ACTIVE" else null,
            testTag = "cat_speech"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_MEMORY,
            title = "Memory Settings",
            subtitle = if (prefs.memoryEnabled) "${state.memoryItems.size} memory item(s)" else "Memory Disabled",
            icon = Icons.Outlined.Memory,
            testTag = "cat_memory"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_NOTIFICATIONS,
            title = "Notification Settings",
            subtitle = if (prefs.notificationsEnabled) "Enabled" else "Muted",
            icon = Icons.Outlined.Notifications,
            testTag = "cat_notifications"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_PRIVACY,
            title = "Privacy & Security",
            subtitle = "Keystore crypto & data wipe controls",
            icon = Icons.Outlined.Security,
            testTag = "cat_privacy"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_APPEARANCE,
            title = "Appearance Settings",
            subtitle = "${prefs.themeMode.displayName} · ${prefs.accentColor.displayName}",
            icon = Icons.Outlined.Palette,
            testTag = "cat_appearance"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_PERMISSIONS,
            title = "Permissions Manager",
            subtitle = "Mic, notifications, network & speech status",
            icon = Icons.Outlined.VerifiedUser,
            testTag = "cat_permissions"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_ABOUT,
            title = "About JARVIS",
            subtitle = "Episode 4 · Version 4.0",
            icon = Icons.Outlined.Info,
            testTag = "cat_about"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.DASHBOARD,
            title = "Command Dashboard",
            subtitle = "System HUD, Reactor & Episode 4 Modules",
            icon = Icons.Outlined.Hub,
            badge = "HUD",
            testTag = "cat_dashboard"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.TASKS_REMINDERS,
            title = "Tasks & Reminders",
            subtitle = "Smart task manager, alarms & automation log",
            icon = Icons.Outlined.TaskAlt,
            testTag = "cat_tasks_reminders"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.TOOLS_KNOWLEDGE,
            title = "Web Search & Documents",
            subtitle = "Optional live search & SAF document assistant",
            icon = Icons.Outlined.Search,
            testTag = "cat_tools_knowledge"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_BACKUP,
            title = "Backup & Restore",
            subtitle = "Export/import settings & chat history",
            icon = Icons.Outlined.Backup,
            testTag = "cat_backup"
        ),
        SettingsCategoryItem(
            route = JarvisRoutes.SETTINGS_RESET,
            title = "Reset Settings",
            subtitle = "Restore defaults or reset stored data",
            icon = Icons.Outlined.RestartAlt,
            testTag = "cat_reset"
        )
    )

    JarvisSettingsScaffold(
        title = stringResource(R.string.settings_title),
        subtitle = stringResource(R.string.settings_dashboard_subtitle),
        onNavigateBack = onNavigateBack,
        scrollable = false
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 280.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("settings_dashboard_grid"),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (palette.compactMode) 8.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(categories, key = { it.route }) { item ->
                val glowMod = if (palette.glowEffectsEnabled && item.badge == "REQUIRED") {
                    Modifier.shadow(
                        elevation = 8.dp,
                        shape = RoundedCornerShape(16.dp),
                        ambientColor = palette.warningAmber,
                        spotColor = palette.warningAmber
                    )
                } else {
                    Modifier
                }

                Surface(
                    modifier = glowMod
                        .fillMaxWidth()
                        .clickable { onNavigateToCategory(item.route) }
                        .testTag(item.testTag),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (item.badge == "REQUIRED") palette.warningAmber.copy(alpha = 0.6f) else palette.borderSubtle
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = if (palette.compactMode) 11.dp else 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.neonCyan.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, palette.borderCyan),
                            modifier = Modifier.size(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = palette.neonCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (item.badge != null) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val badgeColor = when (item.badge) {
                                        "ACTIVE" -> palette.successGreen
                                        "REQUIRED" -> palette.warningAmber
                                        else -> palette.warningAmber
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = badgeColor.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = item.badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = badgeColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

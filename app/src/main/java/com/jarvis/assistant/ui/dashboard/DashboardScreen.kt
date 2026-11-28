package com.jarvis.assistant.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.AssistantStatus
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.domain.model.VoiceSessionState
import com.jarvis.assistant.ui.components.ArcReactorCore
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.theme.JarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    viewModel: AdvancedAssistantViewModel,
    onOpenChat: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenTasksAndReminders: () -> Unit,
    onOpenWebSearchAndDocs: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenApiKeySettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = JarvisPalette.colors
    val prefs = uiState.preferences
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCapabilities()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val modelSpec = remember(prefs.selectedModelId) {
        GeminiModelCatalog.findById(prefs.selectedModelId)
    }
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Scaffold(
        containerColor = palette.canvasBackground,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.deepSpace.copy(alpha = 0.96f))
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ArcReactorCore(
                            status = uiState.assistantStatus,
                            modifier = Modifier.size(34.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "${prefs.assistantName} · COMMAND HUD",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = stringResource(R.string.episode_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.neonCyan
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onOpenChat,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_nav_chat")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Chat,
                                contentDescription = stringResource(R.string.cd_open_chat),
                                tint = palette.neonCyan
                            )
                        }
                        IconButton(
                            onClick = onOpenSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dashboard_nav_settings")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Settings,
                                contentDescription = stringResource(R.string.cd_open_settings),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = palette.borderSubtle)
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.electricBlue.copy(alpha = 0.09f),
                            palette.canvasBackground
                        )
                    )
                )
                .padding(innerPadding)
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hero Status & Core Card
                JarvisHudCard(accentBorder = true) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        ArcReactorCore(
                            status = uiState.assistantStatus,
                            modifier = Modifier.size(72.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = if (prefs.userName.isNotBlank()) {
                                    "${prefs.preferredGreeting} ${prefs.userName}"
                                } else {
                                    prefs.preferredGreeting
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${modelSpec.displayName} · ${prefs.reasoningEffort.displayName} · ${prefs.responseLength.displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.neonCyan
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HudStatusPill(
                                    icon = if (uiState.isOnline) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
                                    label = if (uiState.isOnline) "Online" else "Offline",
                                    accent = if (uiState.isOnline) palette.successGreen else palette.warningAmber
                                )
                                HudStatusPill(
                                    icon = Icons.Outlined.Key,
                                    label = if (uiState.hasApiKey) "Gemini Key Ready" else "API Key Missing",
                                    accent = if (uiState.hasApiKey) palette.neonCyan else palette.warningAmber
                                )
                                HudStatusPill(
                                    icon = Icons.Outlined.Mic,
                                    label = when (uiState.voiceState) {
                                        VoiceSessionState.LISTENING -> "Mic Listening"
                                        VoiceSessionState.SPEAKING -> "Speaking"
                                        VoiceSessionState.THINKING, VoiceSessionState.PROCESSING -> "Voice Busy"
                                        else -> "Voice Ready"
                                    },
                                    accent = palette.electricBlue
                                )
                            }
                        }
                    }

                    if (!uiState.hasApiKey) {
                        OutlinedButton(
                            onClick = onOpenApiKeySettings,
                            border = BorderStroke(1.dp, palette.warningAmber),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dashboard_configure_key_button")
                        ) {
                            Icon(Icons.Outlined.Key, contentDescription = null, tint = palette.warningAmber)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Configure Gemini API Key", color = palette.warningAmber)
                        }
                    }
                }

                // Real Quick Actions Grid
                JarvisHudCard {
                    JarvisSectionHeader(
                        title = "Quick Actions",
                        icon = Icons.Outlined.Bolt
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        QuickActionButton(
                            icon = Icons.AutoMirrored.Outlined.Chat,
                            label = "Text Chat",
                            testTag = "qa_chat",
                            onClick = onOpenChat
                        )
                        QuickActionButton(
                            icon = Icons.Outlined.Mic,
                            label = "Voice Link",
                            testTag = "qa_voice",
                            onClick = onOpenVoice
                        )
                        QuickActionButton(
                            icon = Icons.Outlined.TaskAlt,
                            label = "Tasks & Alarms",
                            testTag = "qa_tasks",
                            onClick = onOpenTasksAndReminders
                        )
                        QuickActionButton(
                            icon = Icons.Outlined.Search,
                            label = "Web Search",
                            testTag = "qa_web_search",
                            onClick = onOpenWebSearchAndDocs
                        )
                        QuickActionButton(
                            icon = Icons.Outlined.Description,
                            label = "Documents",
                            testTag = "qa_documents",
                            onClick = onOpenWebSearchAndDocs
                        )
                        QuickActionButton(
                            icon = Icons.Outlined.Settings,
                            label = "Settings",
                            testTag = "qa_settings",
                            onClick = onOpenSettings
                        )
                    }
                }

                // Task Overview
                JarvisHudCard {
                    JarvisSectionHeader(
                        title = "Personal Tasks",
                        icon = Icons.Outlined.TaskAlt,
                        badgeText = "${uiState.taskStats.totalActive} ACTIVE",
                        badgeColor = palette.neonCyan
                    )
                    Text(
                        text = uiState.localDailySummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val activeTasks = uiState.tasks.filter { !it.isCompleted }.take(4)
                    if (activeTasks.isEmpty()) {
                        Text(
                            text = "No active tasks. Tap Manage Tasks to add a priority item.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            activeTasks.forEach { task ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.deepSpace.copy(alpha = 0.65f))
                                        .clickable { viewModel.toggleTaskCompleted(task) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (task.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                                        contentDescription = "Toggle task completion",
                                        tint = palette.neonCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = task.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = task.priority.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = palette.warningAmber
                                    )
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenTasksAndReminders,
                        border = BorderStroke(1.dp, palette.borderCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_open_tasks_button")
                    ) {
                        Text("Open Tasks, Reminders & Automation", color = palette.neonCyan)
                    }
                }

                // Upcoming Reminders Overview
                JarvisHudCard {
                    JarvisSectionHeader(
                        title = "Scheduled Reminders",
                        icon = Icons.Outlined.Alarm,
                        badgeText = "${uiState.upcomingReminders.size} ARMED",
                        badgeColor = if (uiState.canScheduleExactAlarms) palette.successGreen else palette.warningAmber
                    )
                    Text(
                        text = if (uiState.canScheduleExactAlarms && uiState.hasNotificationPermission) {
                            "Exact alarms and notifications ready."
                        } else {
                            "Status: Exact Alarm=${if (uiState.canScheduleExactAlarms) "Allowed" else "Battery Window Fallback"} · Notifications=${if (uiState.hasNotificationPermission) "Allowed" else "Needs Permission"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.upcomingReminders.isEmpty()) {
                        Text(
                            text = "No scheduled reminders yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.upcomingReminders.take(3).forEach { rem ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.deepSpace.copy(alpha = 0.65f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rem.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${dateFmt.format(Date(rem.triggerAtMillis))} · ${rem.repeatInterval.displayName} · ${rem.executionMode.displayName}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Recent Conversations
                JarvisHudCard {
                    JarvisSectionHeader(
                        title = "Recent Conversations",
                        icon = Icons.Outlined.Forum
                    )
                    if (uiState.recentConversations.isEmpty()) {
                        Text(
                            text = "Start a conversation in Text Chat or Voice Link.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        uiState.recentConversations.forEach { conv ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.deepSpace.copy(alpha = 0.65f))
                                    .clickable { viewModel.selectConversation(conv.id, onOpenChat) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = (if (conv.isPinned) "[Pinned] " else "") + conv.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${conv.folderName} · ${conv.messageCount} msgs · ${dateFmt.format(Date(conv.updatedAtMillis))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "Resume",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.neonCyan
                                )
                            }
                        }
                    }
                    Button(
                        onClick = { viewModel.createNewConversation(onOpenChat) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.neonCyan,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_new_chat_button")
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Start New AI Session")
                    }
                }
            }
        }
    }
}

@Composable
private fun HudStatusPill(
    icon: ImageVector,
    label: String,
    accent: androidx.compose.ui.graphics.Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = accent)
        }
    }
}

@Composable
private fun QuickActionButton(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    val palette = JarvisPalette.colors
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.borderCyan),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Icon(icon, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

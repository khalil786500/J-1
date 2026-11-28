package com.jarvis.assistant.ui.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.AssistantStatus
import com.jarvis.assistant.ui.components.ArcReactorCore
import com.jarvis.assistant.ui.theme.JarvisPalette

@Composable
fun JarvisTopBar(
    assistantName: String,
    status: AssistantStatus,
    hasMessages: Boolean,
    onVoiceClick: () -> Unit,
    onNewChatClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onClearClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onDashboardClick: (() -> Unit)? = null,
    onTasksClick: (() -> Unit)? = null,
    onToolsClick: (() -> Unit)? = null,
    onSummarizeClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = JarvisPalette.colors
    val statusColor by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.READY -> palette.neonCyan
            AssistantStatus.THINKING -> palette.electricBlue
            AssistantStatus.IDLE_NO_KEY -> palette.warningAmber
            AssistantStatus.ERROR -> MaterialTheme.colorScheme.error
            AssistantStatus.DISABLED -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "statusColor"
    )
    val statusText = when (status) {
        AssistantStatus.READY -> stringResource(R.string.status_ready)
        AssistantStatus.THINKING -> stringResource(R.string.status_thinking)
        AssistantStatus.IDLE_NO_KEY -> stringResource(R.string.status_no_key)
        AssistantStatus.ERROR -> stringResource(R.string.status_error)
        AssistantStatus.DISABLED -> stringResource(R.string.status_disabled)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.deepSpace.copy(alpha = 0.96f))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (onDashboardClick != null) {
                            Modifier.clickable(onClick = onDashboardClick)
                        } else {
                            Modifier
                        }
                    )
            ) {
                ArcReactorCore(
                    status = status,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = assistantName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = statusColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(statusColor)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = statusColor
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(R.string.episode_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onVoiceClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_voice_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Mic,
                        contentDescription = stringResource(R.string.cd_open_voice),
                        tint = palette.neonCyan
                    )
                }

                IconButton(
                    onClick = onNewChatClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddComment,
                        contentDescription = stringResource(R.string.cd_new_chat),
                        tint = palette.neonCyan
                    )
                }

                IconButton(
                    onClick = onHistoryClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("history_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forum,
                        contentDescription = stringResource(R.string.cd_open_history),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onClearClick,
                    enabled = hasMessages,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("clear_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteSweep,
                        contentDescription = stringResource(R.string.cd_clear_chat),
                        tint = if (hasMessages) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                        }
                    )
                }

                IconButton(
                    onClick = onSettingsClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_open_settings),
                        tint = palette.neonCyan
                    )
                }
            }
        }

        if (onDashboardClick != null || onTasksClick != null || onToolsClick != null || (hasMessages && onSummarizeClick != null)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                onDashboardClick?.let {
                    HudShortcutChip(
                        label = "HUD",
                        icon = Icons.Outlined.Hub,
                        onClick = it,
                        testTag = "open_dashboard_button"
                    )
                }
                onTasksClick?.let {
                    HudShortcutChip(
                        label = "Tasks",
                        icon = Icons.Outlined.TaskAlt,
                        onClick = it,
                        testTag = "open_tasks_button"
                    )
                }
                onToolsClick?.let {
                    HudShortcutChip(
                        label = "Search & Docs",
                        icon = Icons.Outlined.Search,
                        onClick = it,
                        testTag = "open_tools_button"
                    )
                }
                if (hasMessages && onSummarizeClick != null) {
                    HudShortcutChip(
                        label = "Summarize",
                        icon = Icons.Outlined.AutoAwesome,
                        onClick = onSummarizeClick,
                        testTag = "summarize_chat_button"
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = palette.borderSubtle)
    }
}

@Composable
private fun HudShortcutChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    val palette = JarvisPalette.colors
    Surface(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = palette.neonCyan.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, palette.borderCyan.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = palette.neonCyan,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.neonCyan
            )
        }
    }
}

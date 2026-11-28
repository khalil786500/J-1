package com.jarvis.assistant.ui.chat.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.ChatBubbleStyle
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.ui.theme.JarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun MessageBubble(
    message: ChatMessage,
    assistantLabel: String,
    userLabel: String,
    showTimestamp: Boolean,
    isLastAssistantMessage: Boolean,
    onCopyText: (String) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onRegenerate: () -> Unit,
    onSpeakText: ((String) -> Unit)? = null,
    onEditMessage: ((ChatMessage) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = JarvisPalette.colors
    val isUser = message.role == MessageRole.USER

    val formattedTime = remember(message.timestampMillis) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMillis))
    }

    val bubbleShape = when (palette.bubbleStyle) {
        ChatBubbleStyle.HUD_OUTLINED -> if (isUser) {
            RoundedCornerShape(topStart = 18.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
        } else {
            RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
        }
        ChatBubbleStyle.FILLED_MODERN -> RoundedCornerShape(20.dp)
        ChatBubbleStyle.MINIMAL_COMPACT -> RoundedCornerShape(10.dp)
    }

    val containerColor = when (palette.bubbleStyle) {
        ChatBubbleStyle.HUD_OUTLINED -> if (isUser) palette.userBubble else palette.assistantBubble
        ChatBubbleStyle.FILLED_MODERN -> if (isUser) {
            palette.neonCyan.copy(alpha = 0.24f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        }
        ChatBubbleStyle.MINIMAL_COMPACT -> if (isUser) {
            palette.userBubble.copy(alpha = 0.65f)
        } else {
            Color.Transparent
        }
    }

    val borderStroke = when (palette.bubbleStyle) {
        ChatBubbleStyle.HUD_OUTLINED -> BorderStroke(
            1.dp,
            if (isUser) palette.borderCyan else palette.borderSubtle
        )
        ChatBubbleStyle.FILLED_MODERN -> null
        ChatBubbleStyle.MINIMAL_COMPACT -> BorderStroke(
            0.5.dp,
            if (isUser) palette.borderCyan.copy(alpha = 0.5f) else palette.borderSubtle.copy(alpha = 0.6f)
        )
    }

    val horizontalPad = if (palette.compactMode) 11.dp else 14.dp
    val verticalPad = if (palette.compactMode) 8.dp else 10.dp

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 540.dp),
            shape = bubbleShape,
            color = containerColor,
            border = borderStroke,
            tonalElevation = if (palette.bubbleStyle == ChatBubbleStyle.MINIMAL_COMPACT) 0.dp else 2.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = horizontalPad, vertical = verticalPad)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(if (isUser) palette.neonCyan else palette.electricBlue)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isUser) userLabel else assistantLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isUser) palette.neonCyan else palette.electricBlue
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (showTimestamp) {
                            Text(
                                text = formattedTime,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!isUser && onSpeakText != null) {
                            IconButton(
                                onClick = { onSpeakText(message.content) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                                    contentDescription = stringResource(R.string.chat_speak),
                                    tint = palette.neonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (!isUser && isLastAssistantMessage) {
                            IconButton(
                                onClick = onRegenerate,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(R.string.chat_regenerate),
                                    tint = palette.neonCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (onEditMessage != null) {
                            IconButton(
                                onClick = { onEditMessage(message) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(30.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = stringResource(R.string.cd_edit_message),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = { onCopyText(message.content) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = stringResource(R.string.chat_copy),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        IconButton(
                            onClick = { onDeleteMessage(message.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(30.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = stringResource(R.string.chat_delete_message),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                SelectionContainer {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun StreamingAssistantBubble(
    assistantLabel: String,
    partialText: String,
    modifier: Modifier = Modifier
) {
    val palette = JarvisPalette.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 540.dp),
            shape = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
            color = palette.assistantBubble,
            border = BorderStroke(1.dp, palette.borderCyan)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = "$assistantLabel · STREAMING",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.neonCyan
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = partialText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun TypingIndicatorBubble(modifier: Modifier = Modifier) {
    val palette = JarvisPalette.colors
    val infiniteTransition = rememberInfiniteTransition(label = "typingDots")

    val dot1Alpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )
    val dot2Alpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, delayMillis = 160),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )
    val dot3Alpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, delayMillis = 320),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 4.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp),
            color = palette.assistantBubble,
            border = BorderStroke(1.dp, palette.borderCyan.copy(alpha = 0.5f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(dot1Alpha, dot2Alpha, dot3Alpha).forEachIndexed { index, alpha ->
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .alpha(if (palette.animationsEnabled) alpha else 1f)
                            .clip(CircleShape)
                            .background(palette.neonCyan)
                    )
                    if (index < 2) Spacer(modifier = Modifier.width(6.dp))
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.chat_thinking_label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

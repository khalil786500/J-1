package com.jarvis.assistant.ui.chat.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.R
import com.jarvis.assistant.ui.theme.JarvisPalette

@Composable
fun MessageComposer(
    inputText: String,
    isLoading: Boolean,
    hasApiKey: Boolean,
    aiEnabled: Boolean,
    hapticFeedbackEnabled: Boolean,
    onInputChanged: (String) -> Unit,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit,
    onVoiceClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = JarvisPalette.colors
    val haptic = LocalHapticFeedback.current
    val isSendEnabled = inputText.trim().isNotEmpty() && !isLoading && aiEnabled

    val buttonContainerColor by animateColorAsState(
        targetValue = when {
            isLoading -> MaterialTheme.colorScheme.error
            isSendEnabled -> palette.neonCyan
            else -> palette.borderSubtle.copy(alpha = 0.45f)
        },
        label = "sendBtnColor"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.deepSpace.copy(alpha = 0.96f))
            .navigationBarsPadding()
            .imePadding()
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.borderSubtle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (palette.compactMode) 8.dp else 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onInputChanged,
                enabled = aiEnabled,
                modifier = Modifier
                    .weight(1f)
                    .testTag("message_input"),
                placeholder = {
                    Text(
                        text = when {
                            !aiEnabled -> stringResource(R.string.chat_input_disabled_placeholder)
                            hasApiKey -> stringResource(R.string.chat_input_placeholder)
                            else -> stringResource(R.string.chat_input_no_key_placeholder)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                minLines = 1,
                maxLines = 5,
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    cursorColor = palette.neonCyan
                )
            )

            Spacer(modifier = Modifier.width(8.dp))

            Surface(
                modifier = Modifier.size(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, palette.borderCyan)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    IconButton(
                        onClick = onVoiceClick,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("composer_voice_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.cd_open_voice),
                            tint = palette.neonCyan
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            val glowModifier = if ((isSendEnabled || isLoading) && palette.glowEffectsEnabled) {
                val glowColor = if (isLoading) MaterialTheme.colorScheme.error else palette.neonCyan
                Modifier.shadow(
                    elevation = 10.dp,
                    shape = CircleShape,
                    ambientColor = glowColor,
                    spotColor = glowColor
                )
            } else {
                Modifier
            }

            Surface(
                modifier = glowModifier.size(50.dp),
                shape = CircleShape,
                color = buttonContainerColor,
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        isLoading -> MaterialTheme.colorScheme.error
                        isSendEnabled -> palette.neonCyan
                        else -> Color.Transparent
                    }
                )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoading) {
                        IconButton(
                            onClick = {
                                if (hapticFeedbackEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                }
                                onStopClick()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("stop_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.cd_stop_response),
                                tint = MaterialTheme.colorScheme.onError
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (hapticFeedbackEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                onSendClick()
                            },
                            enabled = isSendEnabled,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = stringResource(R.string.cd_send_message),
                                tint = if (isSendEnabled) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

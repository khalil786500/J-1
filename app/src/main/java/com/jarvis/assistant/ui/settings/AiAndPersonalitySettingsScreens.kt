package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.domain.model.CommunicationTone
import com.jarvis.assistant.domain.model.DetailPreference
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.domain.model.HumorLevel
import com.jarvis.assistant.domain.model.PersonalityPreset
import com.jarvis.assistant.domain.model.PreferredInteractionMode
import com.jarvis.assistant.domain.model.ReasoningEffort
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.ResponseSpeed
import com.jarvis.assistant.domain.model.ResponseStyle
import com.jarvis.assistant.ui.components.JarvisChipSelector
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.components.JarvisSliderRow
import com.jarvis.assistant.ui.components.JarvisSwitchRow
import com.jarvis.assistant.ui.theme.JarvisPalette
import kotlin.math.roundToInt

@Composable
fun AiAssistantSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val selectedModel = GeminiModelCatalog.findById(prefs.selectedModelId)

    JarvisSettingsScaffold(
        title = "AI ASSISTANT SETTINGS",
        subtitle = "MODEL, STREAMING & GENERATION",
        onNavigateBack = onNavigateBack
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("ASSISTANT ENGINE", Icons.Outlined.AutoAwesome)

            JarvisSwitchRow(
                title = "Enable AI Assistant",
                subtitle = "Turn off to pause Gemini requests without losing settings",
                checked = prefs.aiAssistantEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(aiAssistantEnabled = enabled) }
                },
                testTag = "switch_ai_enabled"
            )

            Text(
                text = "Default AI Provider: ${prefs.defaultProvider}",
                style = MaterialTheme.typography.labelMedium,
                color = palette.neonCyan
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("SUPPORTED GEMINI MODELS", Icons.Outlined.Tune)
            GeminiModelCatalog.models.forEach { model ->
                val selected = model.id == prefs.selectedModelId
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.setModel(model.id) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) palette.neonCyan.copy(alpha = 0.10f) else palette.deepSpace,
                    border = BorderStroke(1.dp, if (selected) palette.neonCyan else palette.borderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { viewModel.setModel(model.id) },
                            colors = RadioButtonDefaults.colors(selectedColor = palette.neonCyan)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = model.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${model.id} · ${model.description}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("RESPONSE TUNING", Icons.Outlined.Tune)

            JarvisChipSelector(
                label = "AI Response Speed Preference",
                options = ResponseSpeed.entries,
                selected = prefs.responseSpeed,
                optionLabel = { it.displayName },
                onSelect = viewModel::setResponseSpeed
            )

            JarvisChipSelector(
                label = "Response Length",
                options = ResponseLength.entries,
                selected = prefs.responseLength,
                optionLabel = { it.displayName },
                onSelect = viewModel::setResponseLength
            )

            JarvisChipSelector(
                label = "Response Style",
                options = ResponseStyle.entries,
                selected = prefs.responseStyle,
                optionLabel = { it.displayName },
                onSelect = viewModel::setResponseStyle
            )

            if (selectedModel.supportsThinkingBudget) {
                val allowedEfforts = if (selectedModel.minThinkingBudget > 0) {
                    ReasoningEffort.entries.filter { it != ReasoningEffort.OFF }
                } else {
                    ReasoningEffort.entries
                }
                JarvisChipSelector(
                    label = "Reasoning Effort (Thinking Budget)",
                    subtitle = "Controls Gemini 2.5 internal thinking depth for harder queries.",
                    options = allowedEfforts,
                    selected = prefs.reasoningEffort,
                    optionLabel = { it.displayName },
                    onSelect = viewModel::setReasoningEffort
                )
            } else {
                Text(
                    text = "Thinking budget control is only supported on Gemini 2.5 models.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            JarvisSwitchRow(
                title = "Auto-Detect Input Language",
                subtitle = "Detects Urdu, Roman Urdu, Hindi, Arabic, and English automatically",
                checked = prefs.autoDetectInputLanguage,
                onCheckedChange = viewModel::setAutoDetectInputLanguage
            )

            if (selectedModel.supportsTemperature) {
                JarvisSliderRow(
                    title = "Temperature",
                    valueLabel = String.format("%.1f", prefs.temperature),
                    value = prefs.temperature,
                    valueRange = 0.0f..2.0f,
                    steps = 19,
                    subtitle = "Lower values are deterministic; higher values are more creative.",
                    onValueChange = { temp ->
                        val rounded = (temp * 10f).roundToInt() / 10f
                        viewModel.updatePreferences { it.copy(temperature = rounded) }
                    }
                )
            }

            JarvisSliderRow(
                title = "Maximum Output Tokens",
                valueLabel = "${prefs.maxOutputTokens}",
                value = prefs.maxOutputTokens.toFloat(),
                valueRange = 256f..selectedModel.maxSupportedOutputTokens.toFloat(),
                steps = 14,
                subtitle = "Supported limit up to ${selectedModel.maxSupportedOutputTokens} tokens on ${selectedModel.displayName}.",
                onValueChange = { tokens ->
                    viewModel.updatePreferences { it.copy(maxOutputTokens = tokens.roundToInt()) }
                }
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("STREAMING, RETRY & TIMEOUT", Icons.Outlined.AutoAwesome)

            JarvisSwitchRow(
                title = "Streaming Response",
                subtitle = if (selectedModel.supportsStreaming) {
                    "Stream Gemini replies live via SSE and enable Stop AI Response"
                } else {
                    "Not supported on selected model"
                },
                checked = prefs.streamingEnabled && selectedModel.supportsStreaming,
                enabled = selectedModel.supportsStreaming,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(streamingEnabled = enabled) }
                }
            )

            JarvisSwitchRow(
                title = "Retry Failed Requests",
                subtitle = "Automatically retry once on transient timeout or 5xx errors",
                checked = prefs.retryFailedRequests,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(retryFailedRequests = enabled) }
                }
            )

            JarvisSliderRow(
                title = "Request Timeout",
                valueLabel = "${prefs.requestTimeoutSeconds}s",
                value = prefs.requestTimeoutSeconds.toFloat(),
                valueRange = 10f..120f,
                steps = 10,
                onValueChange = { sec ->
                    viewModel.updatePreferences { it.copy(requestTimeoutSeconds = sec.roundToInt()) }
                }
            )

            Text(
                text = "Stop AI Response & Regenerate Response are available directly in the chat screen while streaming or on the latest JARVIS reply.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun PersonalitySettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }

    var customSystemDraft by remember(prefs.customSystemInstructions) {
        mutableStateOf(prefs.customSystemInstructions)
    }
    var greetingDraft by remember(prefs.preferredGreeting) {
        mutableStateOf(prefs.preferredGreeting)
    }
    var userInstrDraft by remember(prefs.userInstructions) {
        mutableStateOf(prefs.userInstructions)
    }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    JarvisSettingsScaffold(
        title = "PERSONALITY SETTINGS",
        subtitle = "SYSTEM INSTRUCTIONS & PERSONA",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("PERSONA PRESET", Icons.Outlined.Psychology)

            PersonalityPreset.entries.forEach { preset ->
                val selected = preset == prefs.personalityPreset
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.setPersonalityPreset(preset) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) palette.neonCyan.copy(alpha = 0.10f) else palette.deepSpace,
                    border = BorderStroke(1.dp, if (selected) palette.neonCyan else palette.borderSubtle)
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { viewModel.setPersonalityPreset(preset) },
                            colors = RadioButtonDefaults.colors(selectedColor = palette.neonCyan)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = preset.summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("COMMUNICATION STYLE", Icons.Outlined.Tune)

            JarvisChipSelector(
                label = "Communication Tone",
                options = CommunicationTone.entries,
                selected = prefs.communicationTone,
                optionLabel = { it.displayName },
                onSelect = viewModel::setCommunicationTone
            )

            JarvisChipSelector(
                label = "Humor Level",
                options = HumorLevel.entries,
                selected = prefs.humorLevel,
                optionLabel = { it.displayName },
                onSelect = viewModel::setHumorLevel
            )

            JarvisChipSelector(
                label = "Answer Detail Preference",
                options = DetailPreference.entries,
                selected = prefs.detailPreference,
                optionLabel = { it.displayName },
                onSelect = viewModel::setDetailPreference
            )

            JarvisChipSelector(
                label = "Preferred Interaction Mode",
                options = PreferredInteractionMode.entries,
                selected = prefs.preferredInteractionMode,
                optionLabel = { it.displayName },
                onSelect = viewModel::setPreferredInteractionMode
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("SYSTEM & USER INSTRUCTIONS", Icons.Outlined.Psychology)
            Text(
                text = "System instructions are sent in Gemini's dedicated systemInstruction channel, isolated from chat history and API credentials.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = greetingDraft,
                onValueChange = { greetingDraft = it },
                label = { Text("Preferred Greeting") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            OutlinedTextField(
                value = customSystemDraft,
                onValueChange = { customSystemDraft = it },
                label = { Text("Custom System Instructions") },
                placeholder = { Text("Define role, domain rules, or formatting guidelines…") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            OutlinedTextField(
                value = userInstrDraft,
                onValueChange = { userInstrDraft = it },
                label = { Text("User Instructions / Profile Context") },
                placeholder = { Text("e.g. I am an Android developer; prefer concise Kotlin examples") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = {
                    viewModel.updatePreferences {
                        it.copy(
                            preferredGreeting = greetingDraft,
                            customSystemInstructions = customSystemDraft,
                            userInstructions = userInstrDraft
                        )
                    }
                    viewModel.postFeedback("Personality instructions saved")
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.neonCyan,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Save Personality Instructions")
            }
        }
    }
}

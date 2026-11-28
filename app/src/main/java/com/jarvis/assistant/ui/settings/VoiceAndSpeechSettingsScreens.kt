package com.jarvis.assistant.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.domain.model.SpeechRecognitionProviderOption
import com.jarvis.assistant.domain.model.TtsPlaybackState
import com.jarvis.assistant.domain.model.VoiceInteractionMode
import com.jarvis.assistant.domain.model.WakeWordStatus
import com.jarvis.assistant.ui.components.JarvisChipSelector
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.components.JarvisSliderRow
import com.jarvis.assistant.ui.components.JarvisSwitchRow
import com.jarvis.assistant.ui.theme.JarvisPalette
import com.jarvis.assistant.ui.voice.VoiceAssistantViewModel
import kotlin.math.roundToInt

@Composable
fun VoiceAssistantSettingsScreen(
    viewModel: SettingsViewModel,
    voiceViewModel: VoiceAssistantViewModel,
    onNavigateBack: () -> Unit,
    onOpenVoiceAssistant: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceState by voiceViewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var wakePhraseDraft by remember(prefs.wakePhrase) { mutableStateOf(prefs.wakePhrase) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        micGranted = granted
        voiceViewModel.refreshCapabilities()
        viewModel.postFeedback(if (granted) "Microphone permission granted" else "Microphone permission denied")
    }

    val speechAvailable = remember { SpeechRecognizer.isRecognitionAvailable(context) }
    val onDeviceAvailable = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        } else {
            false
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
        title = "VOICE ASSISTANT SETTINGS",
        subtitle = "EPISODE 3 · VOICE INPUT, WAKE WORD & AUDIO",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        // Section A: Voice Assistant
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader(
                title = "A. VOICE ASSISTANT",
                icon = Icons.Outlined.Mic,
                badgeText = if (prefs.voiceAssistantEnabled) "ACTIVE" else "PAUSED",
                badgeColor = if (prefs.voiceAssistantEnabled) palette.successGreen else palette.warningAmber
            )

            Button(
                onClick = onOpenVoiceAssistant,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_launch_voice_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.neonCyan,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(Icons.Outlined.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Launch Voice Assistant HUD")
            }

            JarvisSwitchRow(
                title = "Enable Voice Assistant",
                subtitle = "Enables foreground voice interaction and microphone controls",
                checked = prefs.voiceAssistantEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(voiceAssistantEnabled = v) } },
                testTag = "switch_voice_assistant"
            )

            JarvisChipSelector(
                label = "Default Voice Mode",
                subtitle = "Push-to-Talk listens once per tap; Continuous listens again after JARVIS finishes speaking.",
                options = VoiceInteractionMode.entries,
                selected = prefs.defaultVoiceMode,
                optionLabel = { it.displayName },
                onSelect = { mode ->
                    viewModel.updatePreferences {
                        it.copy(
                            defaultVoiceMode = mode,
                            pushToTalkMode = mode == VoiceInteractionMode.PUSH_TO_TALK
                        )
                    }
                }
            )

            JarvisSwitchRow(
                title = "Auto Speak Responses",
                subtitle = "Automatically read Gemini replies aloud in Voice mode",
                checked = prefs.autoSpeakResponses,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(autoSpeakResponses = v) } }
            )

            JarvisSwitchRow(
                title = "Automatic Recognition Send",
                subtitle = "Send final speech directly to Gemini (turn off to review/edit transcript first)",
                checked = prefs.autoSendVoiceTranscript,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(autoSendVoiceTranscript = v) } }
            )
        }

        // Section B: Speech Recognition
        JarvisHudCard {
            JarvisSectionHeader(
                title = "B. SPEECH RECOGNITION",
                icon = Icons.Outlined.RecordVoiceOver,
                badgeText = if (speechAvailable) "ENGINE READY" else "UNAVAILABLE",
                badgeColor = if (speechAvailable) palette.successGreen else palette.warningAmber
            )

            JarvisSwitchRow(
                title = "Voice Input (Speech-to-Text)",
                subtitle = "Allow microphone transcription using Android SpeechRecognizer",
                checked = prefs.voiceInputEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(voiceInputEnabled = v) } }
            )

            JarvisChipSelector(
                label = "Recognition Language",
                subtitle = "Language support depends on installed device speech recognition packs.",
                options = listOf("en-US", "ur-PK", "hi-IN", "ar-SA"),
                selected = prefs.speechRecognitionLanguage,
                optionLabel = { code ->
                    when (code) {
                        "en-US" -> "English (US)"
                        "ur-PK" -> "Urdu (اردو)"
                        "hi-IN" -> "Hindi (हिन्दी)"
                        "ar-SA" -> "Arabic (العربية)"
                        else -> code
                    }
                },
                onSelect = { lang -> viewModel.updatePreferences { it.copy(speechRecognitionLanguage = lang) } }
            )

            JarvisSwitchRow(
                title = "Partial Results",
                subtitle = "Display live words on screen while speaking",
                checked = prefs.partialSpeechResultsEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(partialSpeechResultsEnabled = v) } }
            )

            JarvisSliderRow(
                title = "Recognition Timeout",
                valueLabel = "${prefs.speechRecognitionTimeoutSeconds}s",
                value = prefs.speechRecognitionTimeoutSeconds.toFloat(),
                valueRange = 3f..30f,
                steps = 26,
                onValueChange = { secs ->
                    viewModel.updatePreferences {
                        it.copy(speechRecognitionTimeoutSeconds = secs.roundToInt())
                    }
                }
            )

            JarvisChipSelector(
                label = "Speech Recognition Provider",
                subtitle = if (onDeviceAvailable) {
                    "On-device recognition is available on this Android 12+ device."
                } else {
                    "System Speech Service is active (cloud/device managed by Android; on-device engine not detected)."
                },
                options = SpeechRecognitionProviderOption.entries,
                selected = prefs.speechRecognitionProvider,
                optionLabel = { it.displayName },
                onSelect = { provider ->
                    viewModel.updatePreferences { it.copy(speechRecognitionProvider = provider) }
                }
            )
        }

        // Section D: Wake Word Architecture
        JarvisHudCard {
            JarvisSectionHeader(
                title = "D. WAKE WORD ARCHITECTURE",
                icon = Icons.Outlined.Hearing,
                badgeText = voiceState.wakeWordStatus.label,
                badgeColor = if (voiceState.wakeWordStatus == WakeWordStatus.BACKGROUND_COMING_SOON) {
                    palette.warningAmber
                } else {
                    palette.neonCyan
                }
            )

            Text(
                text = "Privacy & Android Limitation: Continuous always-on background microphone listening is restricted by Android and is NOT active in Episode 3. " +
                    "When enabled, foreground phrase filtering recognizes \"${prefs.wakePhrase}\" during user-initiated listening sessions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            JarvisSwitchRow(
                title = "Enable Foreground Wake Phrase Filter",
                subtitle = "Strips wake phrase when spoken at the start of a foreground voice command",
                checked = prefs.wakeWordEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(wakeWordEnabled = v) } }
            )

            OutlinedTextField(
                value = wakePhraseDraft,
                onValueChange = { wakePhraseDraft = it },
                label = { Text("Wake Phrase") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            OutlinedButton(
                onClick = {
                    viewModel.updatePreferences { it.copy(wakePhrase = wakePhraseDraft) }
                    viewModel.postFeedback("Wake phrase updated")
                },
                border = BorderStroke(1.dp, palette.borderCyan)
            ) {
                Text("Save Wake Phrase", color = palette.neonCyan)
            }

            JarvisSliderRow(
                title = "Detection Sensitivity (Prep)",
                valueLabel = "${(prefs.microphoneSensitivity * 100).roundToInt()}%",
                value = prefs.microphoneSensitivity,
                valueRange = 0.1f..1.0f,
                steps = 8,
                onValueChange = { sens ->
                    viewModel.updatePreferences { it.copy(microphoneSensitivity = sens) }
                }
            )

            JarvisSwitchRow(
                title = "Always-On Background Wake Word",
                subtitle = "Requires dedicated offline hotword engine + foreground mic service",
                checked = prefs.backgroundListeningEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(backgroundListeningEnabled = v) } },
                badgeText = "COMING SOON"
            )
        }

        // Section E: Audio Controls
        JarvisHudCard {
            JarvisSectionHeader(
                title = "E. AUDIO & MICROPHONE CONTROLS",
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                badgeText = if (micGranted) "MIC GRANTED" else "MIC NEEDED",
                badgeColor = if (micGranted) palette.successGreen else palette.warningAmber
            )

            Text(
                text = "Audio Route: ${voiceState.audioStatusSummary} · Speech Service: ${if (speechAvailable) "Available" else "Unavailable"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!micGranted) {
                OutlinedButton(
                    onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    border = BorderStroke(1.dp, palette.neonCyan)
                ) {
                    Text("Grant Microphone Permission", color = palette.neonCyan)
                }
            }

            JarvisSwitchRow(
                title = "Speaker Output",
                subtitle = "Route voice responses through device speaker when no headset is connected",
                checked = prefs.speakerOutputEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(speakerOutputEnabled = v) } }
            )

            JarvisSwitchRow(
                title = "Mute Voice Output",
                subtitle = "Silence spoken responses while keeping transcripts visible",
                checked = prefs.voiceMuted,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(voiceMuted = v) } }
            )

            JarvisSwitchRow(
                title = "Audio & Tactile Feedback",
                subtitle = "Haptic feedback on voice triggers and message actions",
                checked = prefs.voiceAudioFeedbackEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(voiceAudioFeedbackEnabled = v) } }
            )
        }
    }
}

@Composable
fun SpeechSettingsScreen(
    viewModel: SettingsViewModel,
    voiceViewModel: VoiceAssistantViewModel,
    onNavigateBack: () -> Unit,
    onOpenVoiceAssistant: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val voiceState by voiceViewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        voiceViewModel.refreshCapabilities()
    }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    val ttsStatusBadge = when (voiceState.ttsPlaybackState) {
        TtsPlaybackState.SPEAKING -> "SPEAKING"
        TtsPlaybackState.PAUSED -> "PAUSED"
        TtsPlaybackState.READY -> "TTS READY"
        TtsPlaybackState.INITIALIZING -> "LOADING"
        TtsPlaybackState.ERROR -> "TTS ERROR"
        TtsPlaybackState.IDLE -> "STANDBY"
    }

    JarvisSettingsScaffold(
        title = "SPEECH OUTPUT SETTINGS",
        subtitle = "EPISODE 3 · ANDROID TEXT-TO-SPEECH",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        // Section C: Speech Output
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader(
                title = "C. TEXT-TO-SPEECH ENGINE",
                icon = Icons.Outlined.GraphicEq,
                badgeText = ttsStatusBadge,
                badgeColor = if (voiceState.ttsPlaybackState == TtsPlaybackState.ERROR) {
                    MaterialTheme.colorScheme.error
                } else {
                    palette.successGreen
                }
            )

            Text(
                text = "Uses Android TextToSpeech with installed device voices. Voice availability for Urdu, Hindi, or Arabic depends on your device's installed TTS data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        voiceViewModel.speakMessage(
                            "Hello. ${prefs.assistantName} Text to Speech engine is active and calibrated."
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Test Voice")
                }

                OutlinedButton(
                    onClick = { voiceViewModel.stopAll() },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Stop Speaking")
                }
            }

            OutlinedButton(
                onClick = onOpenVoiceAssistant,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, palette.borderCyan)
            ) {
                Text("Open Voice Assistant HUD", color = palette.neonCyan)
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("VOICE SYNTHESIS CONTROLS", Icons.Outlined.GraphicEq)

            JarvisSwitchRow(
                title = "Enable Text-to-Speech (TTS)",
                subtitle = "Allow JARVIS to speak responses aloud",
                checked = prefs.voiceOutputEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(voiceOutputEnabled = v) } },
                testTag = "switch_enable_tts"
            )

            JarvisSwitchRow(
                title = "Auto Speak Gemini Responses",
                subtitle = "Automatically read answers after voice recognition",
                checked = prefs.autoSpeakResponses,
                enabled = prefs.voiceOutputEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(autoSpeakResponses = v) } }
            )

            JarvisSliderRow(
                title = "Speech Speed",
                valueLabel = String.format("%.2fx", prefs.speechSpeed),
                value = prefs.speechSpeed,
                valueRange = 0.5f..2.0f,
                steps = 14,
                onValueChange = { speed ->
                    val rounded = (speed * 20f).roundToInt() / 20f
                    viewModel.updatePreferences { it.copy(speechSpeed = rounded) }
                }
            )

            JarvisSliderRow(
                title = "Speech Pitch",
                valueLabel = String.format("%.2fx", prefs.speechPitch),
                value = prefs.speechPitch,
                valueRange = 0.5f..2.0f,
                steps = 14,
                onValueChange = { pitch ->
                    val rounded = (pitch * 20f).roundToInt() / 20f
                    viewModel.updatePreferences { it.copy(speechPitch = rounded) }
                }
            )

            JarvisSliderRow(
                title = "Speech Volume",
                valueLabel = "${(prefs.speechVolume * 100).roundToInt()}%",
                value = prefs.speechVolume,
                valueRange = 0.1f..1.0f,
                steps = 8,
                onValueChange = { vol ->
                    val rounded = (vol * 10f).roundToInt() / 10f
                    viewModel.updatePreferences { it.copy(speechVolume = rounded) }
                }
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("INSTALLED DEVICE VOICES", Icons.Outlined.RecordVoiceOver)

            val voiceIds = listOf("") + voiceState.availableVoices.map { it.name }
            val voiceLabels = mapOf("" to "System Default Voice") +
                voiceState.availableVoices.associate { it.name to it.displayLabel }

            if (voiceState.availableVoices.isEmpty()) {
                Text(
                    text = "No extra voice profiles exposed by the system TTS engine yet. System default voice will be used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                JarvisChipSelector(
                    label = "Select Installed Voice (${voiceState.availableVoices.size} detected)",
                    options = voiceIds.take(12),
                    selected = if (prefs.assistantVoiceSelection in voiceIds) prefs.assistantVoiceSelection else "",
                    optionLabel = { id -> voiceLabels[id] ?: id },
                    onSelect = { voiceId ->
                        viewModel.updatePreferences { it.copy(assistantVoiceSelection = voiceId) }
                        viewModel.postFeedback("Preferred voice updated")
                    }
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            OutlinedButton(
                onClick = {
                    runCatching { context.startActivity(voiceViewModel.createInstallTtsDataIntent()) }
                },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, palette.borderCyan)
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Download / Manage TTS Voice Data", color = palette.neonCyan)
            }
        }
    }
}

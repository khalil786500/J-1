package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.domain.model.AiLanguagePreference
import com.jarvis.assistant.domain.model.AppLanguage
import com.jarvis.assistant.domain.model.DefaultScreen
import com.jarvis.assistant.domain.model.StartupBehavior
import com.jarvis.assistant.ui.components.JarvisChipSelector
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.components.JarvisSwitchRow
import com.jarvis.assistant.ui.theme.JarvisPalette

@Composable
fun GeneralSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }

    var assistantNameDraft by remember(prefs.assistantName) { mutableStateOf(prefs.assistantName) }
    var userNameDraft by remember(prefs.userName) { mutableStateOf(prefs.userName) }
    var welcomeDraft by remember(prefs.welcomeMessage) { mutableStateOf(prefs.welcomeMessage) }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    JarvisSettingsScaffold(
        title = "GENERAL SETTINGS",
        subtitle = "IDENTITY, STARTUP & BEHAVIOR",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard {
            JarvisSectionHeader("IDENTITY & GREETING", Icons.Outlined.Tune)

            OutlinedTextField(
                value = assistantNameDraft,
                onValueChange = { assistantNameDraft = it },
                label = { Text("Assistant Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("assistant_name_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            OutlinedTextField(
                value = userNameDraft,
                onValueChange = { userNameDraft = it },
                label = { Text("Your Name (Optional)") },
                placeholder = { Text("e.g. Tony, Alex") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("user_name_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            OutlinedTextField(
                value = welcomeDraft,
                onValueChange = { welcomeDraft = it },
                label = { Text("Welcome Message") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            Button(
                onClick = {
                    viewModel.updatePreferences {
                        it.copy(
                            assistantName = assistantNameDraft,
                            userName = userNameDraft,
                            welcomeMessage = welcomeDraft
                        )
                    }
                    viewModel.postFeedback("Identity settings saved")
                },
                modifier = Modifier.fillMaxWidth().testTag("save_general_identity_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.neonCyan,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Save Identity Settings")
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("STARTUP & INTERACTION", Icons.Outlined.Tune)

            JarvisChipSelector(
                label = "Default Screen",
                options = DefaultScreen.entries,
                selected = prefs.defaultScreen,
                optionLabel = {
                    when (it) {
                        DefaultScreen.DASHBOARD -> "Command Dashboard"
                        DefaultScreen.CHAT -> "Chat Interface"
                        DefaultScreen.VOICE -> "Voice Assistant"
                        DefaultScreen.SETTINGS -> "Settings Dashboard"
                    }
                },
                onSelect = viewModel::setDefaultScreen
            )

            Spacer(modifier = Modifier.height(4.dp))

            JarvisChipSelector(
                label = "Startup Behavior",
                options = StartupBehavior.entries,
                selected = prefs.startupBehavior,
                optionLabel = {
                    if (it == StartupBehavior.RESUME_LAST) "Resume Last Session" else "Start New Session"
                },
                onSelect = viewModel::setStartupBehavior
            )

            JarvisSwitchRow(
                title = "Auto Save Conversations",
                subtitle = "Automatically persist messages to local database",
                checked = prefs.autoSaveConversations,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(autoSaveConversations = enabled) }
                },
                testTag = "switch_auto_save"
            )

            JarvisSwitchRow(
                title = "Confirm Before Clearing Chat",
                subtitle = "Ask for confirmation before erasing active messages",
                checked = prefs.confirmBeforeClearingChat,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(confirmBeforeClearingChat = enabled) }
                }
            )

            JarvisSwitchRow(
                title = "Haptic Feedback",
                subtitle = "Tactile vibration feedback on sending or stopping",
                checked = prefs.hapticFeedbackEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(hapticFeedbackEnabled = enabled) }
                }
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("QUICK LANGUAGE DEFAULTS", Icons.Outlined.Language)
            JarvisChipSelector(
                label = "App Interface Language",
                options = AppLanguage.entries,
                selected = prefs.appLanguage,
                optionLabel = { it.displayName },
                onSelect = viewModel::setAppLanguage
            )
            JarvisChipSelector(
                label = "Default AI Response Language",
                options = AiLanguagePreference.entries,
                selected = prefs.defaultAiLanguage,
                optionLabel = { it.displayName },
                onSelect = viewModel::setAiLanguage
            )
        }
    }
}

@Composable
fun LanguageSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }
    var customLangDraft by remember(prefs.customPreferredLanguage) {
        mutableStateOf(prefs.customPreferredLanguage)
    }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    JarvisSettingsScaffold(
        title = "LANGUAGE SETTINGS",
        subtitle = "MULTILINGUAL & URDU SUPPORT",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("APP INTERFACE LANGUAGE", Icons.Outlined.Language)
            Text(
                text = "Changes localized labels and switches layout direction automatically for Urdu and Arabic.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            JarvisChipSelector(
                label = "Interface Language",
                options = AppLanguage.entries,
                selected = prefs.appLanguage,
                optionLabel = { it.displayName },
                onSelect = { lang ->
                    viewModel.setAppLanguage(lang)
                    viewModel.postFeedback("App language set to ${lang.displayName}")
                }
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("GEMINI AI RESPONSE LANGUAGE", Icons.Outlined.Language)
            JarvisChipSelector(
                label = "Preferred AI Reply Language",
                subtitle = "Choose Urdu or Reply in User's Language to chat naturally in اردو and receive Urdu replies.",
                options = AiLanguagePreference.entries,
                selected = prefs.defaultAiLanguage,
                optionLabel = { it.displayName },
                onSelect = { aiLang ->
                    viewModel.setAiLanguage(aiLang)
                    viewModel.postFeedback("AI response language set to ${aiLang.displayName}")
                }
            )

            if (prefs.defaultAiLanguage == AiLanguagePreference.CUSTOM) {
                OutlinedTextField(
                    value = customLangDraft,
                    onValueChange = { customLangDraft = it },
                    label = { Text("Custom Preferred Language") },
                    placeholder = { Text("e.g. Spanish, Turkish, French") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.neonCyan,
                        unfocusedBorderColor = palette.borderSubtle
                    )
                )
                Button(
                    onClick = {
                        viewModel.setCustomAiLanguage(customLangDraft)
                        viewModel.postFeedback("Custom language saved")
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text("Save Custom Language")
                }
            }
        }
    }
}

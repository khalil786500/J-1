package com.jarvis.assistant.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.ConnectionState
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.theme.JarvisPalette

@Composable
fun ApiKeySettingsScreen(
    viewModel: ApiKeySettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }
    val uriHandler = LocalUriHandler.current

    val emptyErrorText = stringResource(R.string.settings_key_empty_error)
    val savedText = stringResource(R.string.settings_key_saved_msg)
    val updatedText = stringResource(R.string.settings_key_updated_msg)
    val deletedText = stringResource(R.string.settings_key_deleted_msg)

    LaunchedEffect(uiState.feedbackMessage) {
        val message = uiState.feedbackMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeFeedback()
        }
    }

    if (uiState.pendingDeleteKeyId != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteConfirmation,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(R.string.settings_delete_dialog_title)) },
            text = { Text(stringResource(R.string.settings_delete_dialog_message)) },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmDeleteKey(deletedText) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.settings_delete_key))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeleteConfirmation) {
                    Text(stringResource(R.string.action_cancel), color = palette.neonCyan)
                }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "GEMINI API SETTINGS",
        subtitle = "MULTI-KEY KEYSTORE & DIAGNOSTICS",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        // 1. Connection Diagnostics & Usage Card
        JarvisHudCard(accentBorder = true) {
            val diag = uiState.diagnostics
            val statusColor = when (diag.state) {
                ConnectionState.CONNECTED -> palette.successGreen
                ConnectionState.TESTING -> palette.electricBlue
                ConnectionState.FAILED -> MaterialTheme.colorScheme.error
                ConnectionState.UNTESTED -> if (uiState.hasStoredKey) palette.neonCyan else palette.warningAmber
            }
            JarvisSectionHeader(
                title = "API DIAGNOSTICS",
                icon = Icons.Outlined.NetworkCheck,
                badgeText = diag.state.name,
                badgeColor = statusColor
            )
            Text(
                text = "Current Model: ${uiState.activeModelId} · Timeout: ${uiState.requestTimeoutSeconds}s",
                style = MaterialTheme.typography.labelMedium,
                color = palette.neonCyan
            )
            Text(
                text = "Request Status: ${diag.statusMessage}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (!diag.lastErrorDetail.isNullOrBlank()) {
                Text(
                    text = "Error Detail: ${diag.lastErrorDetail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            val usage = diag.usageSnapshot
            val usageLine = if (usage.lastTotalTokens != null) {
                "Session Requests: ${usage.totalSessionRequests} · Last Tokens: ${usage.lastTotalTokens} (in ${usage.lastPromptTokens ?: 0} / out ${usage.lastCandidateTokens ?: 0})"
            } else {
                "Session Requests: ${usage.totalSessionRequests} · Token usage appears after non-streaming Gemini replies (quota totals require Google AI Studio console)."
            }
            Text(
                text = usageLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = viewModel::testActiveConnection,
                enabled = uiState.hasStoredKey && diag.state != ConnectionState.TESTING,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_connection_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.neonCyan)
            ) {
                if (diag.state == ConnectionState.TESTING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = palette.neonCyan
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(
                        imageVector = Icons.Outlined.CheckCircle,
                        contentDescription = null,
                        tint = palette.neonCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Test API Connection", color = palette.neonCyan)
            }
        }

        // 2. Configured Keys Switcher
        if (uiState.storedKeys.isNotEmpty()) {
            JarvisHudCard {
                JarvisSectionHeader(
                    title = "CONFIGURED API KEYS (${uiState.storedKeys.size})",
                    icon = Icons.Outlined.Key,
                    badgeText = stringResource(R.string.settings_key_status_active),
                    badgeColor = palette.successGreen
                )

                uiState.storedKeys.forEach { keyMeta ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectActiveKey(keyMeta.id) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (keyMeta.isActive) {
                            palette.neonCyan.copy(alpha = 0.10f)
                        } else {
                            palette.deepSpace
                        },
                        border = BorderStroke(
                            1.dp,
                            if (keyMeta.isActive) palette.neonCyan else palette.borderSubtle
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = keyMeta.isActive,
                                onClick = { viewModel.selectActiveKey(keyMeta.id) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = palette.neonCyan,
                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = keyMeta.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = keyMeta.maskedPreview,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.neonCyan
                                )
                            }
                            IconButton(
                                onClick = { viewModel.startEditingKey(keyMeta) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit key",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { viewModel.requestDeleteKey(keyMeta.id) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("delete_key_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = stringResource(R.string.settings_delete_key),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Add / Update Key Card
        JarvisHudCard {
            val isEditing = uiState.editingKeyId != null
            JarvisSectionHeader(
                title = if (isEditing) "UPDATE API KEY" else "ADD NEW API KEY",
                icon = Icons.Outlined.Key
            )

            OutlinedTextField(
                value = uiState.keyLabelInput,
                onValueChange = viewModel::onLabelChanged,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Key Label (e.g. Personal, Work)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle,
                    cursorColor = palette.neonCyan
                )
            )

            OutlinedTextField(
                value = uiState.apiKeyInput,
                onValueChange = viewModel::onApiKeyInputChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("api_key_input"),
                label = { Text(stringResource(R.string.settings_key_label)) },
                placeholder = {
                    Text(
                        if (isEditing) "Leave blank to keep existing secret, or paste new key"
                        else stringResource(R.string.settings_key_placeholder)
                    )
                },
                singleLine = true,
                isError = uiState.validationError != null,
                supportingText = uiState.validationError?.let { errorMsg ->
                    { Text(text = errorMsg, color = MaterialTheme.colorScheme.error) }
                },
                visualTransformation = if (uiState.isKeyVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false
                ),
                trailingIcon = {
                    IconButton(
                        onClick = viewModel::toggleKeyVisibility,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toggle_key_visibility_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isKeyVisible) {
                                Icons.Outlined.VisibilityOff
                            } else {
                                Icons.Outlined.Visibility
                            },
                            contentDescription = stringResource(R.string.cd_toggle_key_visibility),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle,
                    cursorColor = palette.neonCyan
                )
            )

            if (uiState.apiKeyInput.isNotBlank() && !uiState.apiKeyInput.trim().startsWith("AIza")) {
                Text(
                    text = "Note: Google Gemini API keys typically begin with \"AIza\". Verify your key before saving.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.warningAmber
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        viewModel.saveOrUpdateApiKey(
                            emptyErrorMessage = emptyErrorText,
                            savedMessage = savedText,
                            updatedMessage = updatedText
                        )
                    },
                    enabled = !uiState.isSaving,
                    modifier = Modifier
                        .weight(1f)
                        .let {
                            if (palette.glowEffectsEnabled) {
                                it.shadow(
                                    elevation = 10.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    ambientColor = palette.neonCyan,
                                    spotColor = palette.neonCyan
                                )
                            } else {
                                it
                            }
                        }
                        .testTag("save_key_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = PaddingValues(vertical = 14.dp)
                ) {
                    Text(
                        text = if (isEditing) {
                            stringResource(R.string.settings_update_key)
                        } else {
                            stringResource(R.string.settings_save_key)
                        },
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                if (isEditing) {
                    OutlinedButton(
                        onClick = viewModel::cancelEditing,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            }
        }

        // 4. Instructions Card
        JarvisHudCard {
            JarvisSectionHeader(
                title = stringResource(R.string.settings_get_key_title),
                icon = Icons.Outlined.Shield
            )
            Text(
                text = stringResource(R.string.settings_get_key_steps),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { uriHandler.openUri("https://aistudio.google.com/apikey") },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, palette.borderCyan)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = null,
                    tint = palette.neonCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_open_ai_studio),
                    color = palette.neonCyan
                )
            }
        }

        // 5. Security & Backend Architecture Card
        JarvisHudCard {
            JarvisSectionHeader(
                title = stringResource(R.string.settings_security_title),
                icon = Icons.Outlined.Security,
                badgeText = "HTTPS · KEYSTORE",
                badgeColor = palette.warningAmber
            )
            Text(
                text = stringResource(R.string.settings_security_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

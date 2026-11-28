package com.jarvis.assistant.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.ui.chat.components.JarvisTopBar
import com.jarvis.assistant.ui.chat.components.MessageBubble
import com.jarvis.assistant.ui.chat.components.MessageComposer
import com.jarvis.assistant.ui.chat.components.StreamingAssistantBubble
import com.jarvis.assistant.ui.chat.components.TypingIndicatorBubble
import com.jarvis.assistant.ui.components.ArcReactorCore
import com.jarvis.assistant.ui.theme.JarvisPalette
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    onOpenVoiceAssistant: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenApiKeySettings: () -> Unit,
    onOpenConversations: () -> Unit,
    onSpeakMessage: ((String) -> Unit)? = null,
    onOpenDashboard: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenTools: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = uiState.preferences
    val palette = JarvisPalette.colors
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()
    val copiedToastText = stringResource(R.string.chat_copied_toast)

    LaunchedEffect(uiState.messages.size, uiState.isLoading, uiState.streamingPartialReply) {
        if (prefs.autoScrollEnabled) {
            val totalItems = uiState.messages.size +
                (if (uiState.isLoading || uiState.streamingPartialReply != null) 1 else 0)
            if (totalItems > 0) {
                listState.animateScrollToItem(totalItems - 1)
            }
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        uiState.feedbackMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    if (uiState.showClearConfirmation) {
        AlertDialog(
            onDismissRequest = viewModel::dismissClearConfirmation,
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            title = {
                Text(
                    text = stringResource(R.string.chat_clear_dialog_title),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.chat_clear_dialog_message),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmClearConversation,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.action_clear))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissClearConfirmation) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = palette.neonCyan
                    )
                }
            }
        )
    }

    if (uiState.editingMessageId != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelEditingMessage,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Edit Message") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = uiState.editingDraft,
                        onValueChange = viewModel::updateEditingDraft,
                        minLines = 2,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_message_input"),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = palette.neonCyan,
                            unfocusedBorderColor = palette.borderSubtle
                        )
                    )
                    if (uiState.editingIsUserMessage) {
                        Text(
                            text = "You can save this edit only, or save & regenerate JARVIS's response from here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { viewModel.confirmEditMessage(regenerateIfUser = false) },
                        enabled = uiState.editingDraft.trim().isNotEmpty()
                    ) {
                        Text("Save Only")
                    }
                    if (uiState.editingIsUserMessage) {
                        Button(
                            onClick = { viewModel.confirmEditMessage(regenerateIfUser = true) },
                            enabled = uiState.editingDraft.trim().isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.neonCyan,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text("Save & Regenerate")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelEditingMessage) {
                    Text(stringResource(R.string.action_cancel), color = palette.neonCyan)
                }
            }
        )
    }

    if (uiState.showSummaryDialog) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSummaryDialog,
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = palette.neonCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Conversation Summary")
                }
            },
            text = {
                Text(
                    text = uiState.activeConversationSummary.ifBlank {
                        "No summary generated yet for this conversation."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (uiState.activeConversationSummary.isNotBlank()) {
                        TextButton(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(uiState.activeConversationSummary))
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(copiedToastText)
                                }
                            }
                        ) {
                            Text("Copy", color = palette.neonCyan)
                        }
                    }
                    Button(
                        onClick = viewModel::dismissSummaryDialog,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.neonCyan,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text("Done")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::summarizeActiveConversation) {
                    Text("Refresh", color = palette.neonCyan)
                }
            }
        )
    }

    val userLabel = prefs.userName.ifBlank { stringResource(R.string.chat_user_label) }
    val lastAssistantId = uiState.messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id

    Scaffold(
        containerColor = palette.canvasBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            JarvisTopBar(
                assistantName = prefs.assistantName,
                status = uiState.status,
                hasMessages = uiState.messages.isNotEmpty() || uiState.activeError != null,
                onVoiceClick = onOpenVoiceAssistant,
                onNewChatClick = viewModel::createNewConversation,
                onHistoryClick = onOpenConversations,
                onClearClick = { viewModel.requestClearConversation(prefs) },
                onSettingsClick = onOpenSettings,
                onDashboardClick = onOpenDashboard,
                onTasksClick = onOpenTasks,
                onToolsClick = onOpenTools,
                onSummarizeClick = { viewModel.summarizeActiveConversation() }
            )
        },
        bottomBar = {
            Column {
                if (prefs.autoDetectInputLanguage && uiState.detectedInputLanguageLabel.isNotBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.deepSpace.copy(alpha = 0.96f))
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = palette.neonCyan.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, palette.borderCyan.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = null,
                                tint = palette.neonCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Detected language: ${uiState.detectedInputLanguageLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.neonCyan
                            )
                        }
                    }
                }
                MessageComposer(
                    inputText = uiState.inputText,
                    isLoading = uiState.isLoading,
                    hasApiKey = uiState.hasApiKey,
                    aiEnabled = prefs.aiAssistantEnabled,
                    hapticFeedbackEnabled = prefs.hapticFeedbackEnabled,
                    onInputChanged = viewModel::onInputChanged,
                    onSendClick = { viewModel.sendMessage() },
                    onStopClick = viewModel::stopGeneration,
                    onVoiceClick = onOpenVoiceAssistant
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.electricBlue.copy(alpha = 0.08f),
                            palette.canvasBackground
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            if (uiState.messages.isEmpty() && !uiState.isLoading && uiState.streamingPartialReply == null) {
                EmptyReactorView(
                    uiState = uiState,
                    onOpenApiKeySettings = onOpenApiKeySettings,
                    onOpenSettings = onOpenSettings,
                    onStarterClick = { starter -> viewModel.sendMessage(starter) },
                    onDismissError = viewModel::dismissError
                )
            } else {
                ArcReactorCore(
                    status = uiState.status,
                    ambientAlpha = 0.14f,
                    modifier = Modifier.size(240.dp)
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("chat_message_list"),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(if (palette.compactMode) 8.dp else 12.dp)
                    ) {
                        items(
                            items = uiState.messages,
                            key = { it.id }
                        ) { message ->
                            MessageBubble(
                                message = message,
                                assistantLabel = prefs.assistantName,
                                userLabel = userLabel,
                                showTimestamp = prefs.showTimestamps,
                                isLastAssistantMessage = !uiState.isLoading && message.id == lastAssistantId,
                                onCopyText = { text ->
                                    clipboardManager.setText(AnnotatedString(text))
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(copiedToastText)
                                    }
                                },
                                onDeleteMessage = viewModel::deleteMessage,
                                onRegenerate = viewModel::regenerateLastResponse,
                                onSpeakText = onSpeakMessage,
                                onEditMessage = if (!uiState.isLoading) viewModel::startEditingMessage else null
                            )
                        }

                        val partial = uiState.streamingPartialReply
                        if (!partial.isNullOrEmpty()) {
                            item(key = "streaming_bubble") {
                                StreamingAssistantBubble(
                                    assistantLabel = prefs.assistantName,
                                    partialText = partial
                                )
                            }
                        } else if (uiState.isLoading) {
                            item(key = "typing_indicator") {
                                TypingIndicatorBubble()
                            }
                        }

                        val activeError = uiState.activeError
                        if (activeError != null) {
                            item(key = "inline_error") {
                                ErrorBannerCard(
                                    error = activeError,
                                    onRetry = viewModel::retryLastMessage,
                                    onOpenSettings = onOpenApiKeySettings,
                                    onDismiss = viewModel::dismissError
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyReactorView(
    uiState: ChatUiState,
    onOpenApiKeySettings: () -> Unit,
    onOpenSettings: () -> Unit,
    onStarterClick: (String) -> Unit,
    onDismissError: () -> Unit
) {
    val palette = JarvisPalette.colors
    val prefs = uiState.preferences
    val starters = listOf(
        stringResource(R.string.starter_1),
        stringResource(R.string.starter_2),
        stringResource(R.string.starter_3)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .widthIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ArcReactorCore(
            status = uiState.status,
            modifier = Modifier.size(180.dp)
        )

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = if (prefs.userName.isNotBlank()) {
                "${prefs.preferredGreeting} ${prefs.userName}"
            } else {
                stringResource(R.string.chat_empty_title)
            },
            style = MaterialTheme.typography.headlineSmall,
            color = when {
                !prefs.aiAssistantEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                uiState.hasApiKey -> palette.neonCyan
                else -> palette.warningAmber
            },
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = when {
                !prefs.aiAssistantEnabled -> stringResource(R.string.chat_disabled_subtitle)
                uiState.hasApiKey -> prefs.welcomeMessage
                else -> stringResource(R.string.chat_empty_no_key_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        if (!prefs.aiAssistantEnabled) {
            Spacer(modifier = Modifier.height(18.dp))
            OutlinedButton(
                onClick = onOpenSettings,
                border = BorderStroke(1.dp, palette.neonCyan)
            ) {
                Text(stringResource(R.string.settings_title), color = palette.neonCyan)
            }
        } else if (!uiState.hasApiKey) {
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onOpenApiKeySettings,
                modifier = Modifier
                    .let {
                        if (palette.glowEffectsEnabled) {
                            it.shadow(
                                elevation = 12.dp,
                                shape = RoundedCornerShape(14.dp),
                                ambientColor = palette.neonCyan,
                                spotColor = palette.neonCyan
                            )
                        } else {
                            it
                        }
                    }
                    .testTag("empty_configure_key_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.neonCyan,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Key,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.chat_configure_key_cta),
                    style = MaterialTheme.typography.titleSmall
                )
            }
        } else {
            Spacer(modifier = Modifier.height(20.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                starters.forEach { prompt ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onStarterClick(prompt) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, palette.borderSubtle)
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = uiState.activeError != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            uiState.activeError?.let { error ->
                Spacer(modifier = Modifier.height(16.dp))
                ErrorBannerCard(
                    error = error,
                    onRetry = {},
                    onOpenSettings = onOpenApiKeySettings,
                    onDismiss = onDismissError
                )
            }
        }
    }
}

@Composable
private fun ErrorBannerCard(
    error: ApiError,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = JarvisPalette.colors

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("error_banner"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.65f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = error.userMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.action_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (error is ApiError.MissingApiKey || error is ApiError.InvalidApiKey) {
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onOpenSettings,
                        border = BorderStroke(1.dp, palette.neonCyan)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Key,
                            contentDescription = null,
                            tint = palette.neonCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.chat_configure_key_cta),
                            color = palette.neonCyan
                        )
                    }
                } else if (error.isRetryable) {
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onRetry,
                        modifier = Modifier.testTag("retry_button"),
                        border = BorderStroke(1.dp, palette.neonCyan)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            tint = palette.neonCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.chat_retry),
                            color = palette.neonCyan
                        )
                    }
                }
            }
        }
    }
}

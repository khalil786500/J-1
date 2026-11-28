package com.jarvis.assistant.ui.voice

import android.Manifest
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.R
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.TtsPlaybackState
import com.jarvis.assistant.domain.model.VoiceError
import com.jarvis.assistant.domain.model.VoiceInteractionMode
import com.jarvis.assistant.domain.model.VoiceSessionState
import com.jarvis.assistant.ui.theme.JarvisPalette
import com.jarvis.assistant.ui.voice.components.VoiceReactorVisualizer
import com.jarvis.assistant.voice.VoiceCommandAction

@Composable
fun VoiceAssistantScreen(
    viewModel: VoiceAssistantViewModel,
    onReturnToChat: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenChatSettings: () -> Unit,
    onOpenGeneralSettings: () -> Unit,
    onOpenApiKeySettings: () -> Unit,
    onOpenAppearanceSettings: () -> Unit,
    onOpenDashboard: () -> Unit = {},
    onOpenTasksAndReminders: () -> Unit = {},
    onOpenWebSearchAndDocs: () -> Unit = {},
    onOpenMemorySettings: () -> Unit = {}
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var showRationaleDialog by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshCapabilities()
        if (granted) {
            permanentlyDenied = false
            viewModel.startListening()
        } else {
            val activity = context as? Activity
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            permanentlyDenied = !canAskAgain
        }
    }

    // Release microphone cleanly if user leaves screen or backgrounds the app
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshCapabilities()
                    viewModel.onForegroundChanged(true)
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    viewModel.onForegroundChanged(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onForegroundChanged(false)
        }
    }

    // Handle navigation commands routed by voice
    LaunchedEffect(Unit) {
        viewModel.navigationCommands.collect { action ->
            when (action) {
                VoiceCommandAction.OPEN_CHAT -> onReturnToChat()
                VoiceCommandAction.OPEN_VOICE_SETTINGS -> onOpenVoiceSettings()
                VoiceCommandAction.OPEN_CHAT_SETTINGS -> onOpenChatSettings()
                VoiceCommandAction.OPEN_SETTINGS -> onOpenGeneralSettings()
                VoiceCommandAction.OPEN_GEMINI_SETTINGS -> onOpenApiKeySettings()
                VoiceCommandAction.OPEN_APPEARANCE_SETTINGS -> onOpenAppearanceSettings()
                VoiceCommandAction.OPEN_DASHBOARD -> onOpenDashboard()
                VoiceCommandAction.OPEN_TASKS,
                VoiceCommandAction.OPEN_REMINDERS -> onOpenTasksAndReminders()
                VoiceCommandAction.OPEN_WEB_SEARCH,
                VoiceCommandAction.OPEN_DOCUMENTS -> onOpenWebSearchAndDocs()
                VoiceCommandAction.OPEN_MEMORY -> onOpenMemorySettings()
                else -> Unit
            }
        }
    }

    LaunchedEffect(state.statusNotice) {
        val notice = state.statusNotice
        if (!notice.isNullOrBlank()) {
            snackbarHostState.showSnackbar(notice)
            viewModel.consumeNotice()
        }
    }

    LaunchedEffect(state.messages.size, state.streamingPartialReply) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    fun handleMicTap() {
        if (!state.hasMicPermission) {
            val activity = context as? Activity
            val shouldExplain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            if (shouldExplain || !permanentlyDenied) {
                showRationaleDialog = true
            } else {
                viewModel.createAppSettingsIntent()?.let { context.startActivity(it) }
            }
            return
        }
        viewModel.onMicButtonPressed()
    }

    if (showRationaleDialog) {
        AlertDialog(
            onDismissRequest = { showRationaleDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Microphone Access Required") },
            text = {
                Text(
                    text = stringResource(R.string.voice_mic_explanation),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRationaleDialog = false
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRationaleDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = palette.neonCyan)
                }
            }
        )
    }

    if (state.pendingConfirmationPrompt != null) {
        AlertDialog(
            onDismissRequest = viewModel::cancelPendingCommand,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Confirm Voice Command") },
            text = { Text(state.pendingConfirmationPrompt ?: "") },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmPendingCommand,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::cancelPendingCommand) {
                    Text(stringResource(R.string.action_cancel), color = palette.neonCyan)
                }
            }
        )
    }

    Scaffold(
        containerColor = palette.canvasBackground,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            VoiceTopBar(
                assistantName = prefs.assistantName,
                sessionState = state.sessionState,
                hasApiKey = state.hasApiKey,
                onReturnToChat = onReturnToChat,
                onNewChat = viewModel::createNewConversation,
                onOpenVoiceSettings = onOpenVoiceSettings
            )
        },
        bottomBar = {
            VoiceControlDeck(
                state = state,
                onMicClick = ::handleMicTap,
                onStopClick = viewModel::stopAll,
                onToggleMute = viewModel::toggleMute,
                onTogglePauseResume = {
                    if (state.ttsPlaybackState == TtsPlaybackState.PAUSED) {
                        viewModel.resumeSpeaking()
                    } else {
                        viewModel.pauseSpeaking()
                    }
                },
                onRepeatLast = viewModel::repeatLastAnswer,
                onToggleMode = viewModel::toggleVoiceMode,
                onSelectLanguage = viewModel::setRecognitionLanguage,
                onInterruptAndSpeak = viewModel::interruptAndSpeak,
                onCycleResponseLength = {
                    val entries = ResponseLength.entries
                    val next = entries[(entries.indexOf(prefs.responseLength) + 1) % entries.size]
                    viewModel.setResponseLength(next)
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            palette.electricBlue.copy(alpha = 0.11f),
                            palette.canvasBackground
                        )
                    )
                )
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Central Animated Voice Reactor & Circular Visualizer
                VoiceReactorVisualizer(
                    sessionState = state.sessionState,
                    rmsLevel = state.rmsLevel,
                    modifier = Modifier.size(if (palette.compactMode) 156.dp else 188.dp)
                )

                VoiceStateCaption(state = state)

                if (state.sessionState == VoiceSessionState.SPEAKING ||
                    state.ttsPlaybackState == TtsPlaybackState.SPEAKING ||
                    state.ttsPlaybackState == TtsPlaybackState.PAUSED
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = viewModel::interruptAndSpeak,
                        border = BorderStroke(1.dp, palette.neonCyan),
                        modifier = Modifier.testTag("voice_interrupt_speak_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = palette.neonCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Interrupt & Speak", color = palette.neonCyan)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Permission or API Key Warning Banners
                if (!state.hasMicPermission) {
                    PermissionBannerCard(
                        permanentlyDenied = permanentlyDenied,
                        onRequestPermission = { showRationaleDialog = true },
                        onOpenAppSettings = {
                            viewModel.createAppSettingsIntent()?.let { context.startActivity(it) }
                        }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                if (!state.hasApiKey) {
                    MissingApiKeyBanner(onOpenApiKeySettings = onOpenApiKeySettings)
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Error Banner with actionable recovery
                AnimatedVisibility(visible = state.activeError != null) {
                    state.activeError?.let { voiceError ->
                        VoiceErrorBanner(
                            error = voiceError,
                            onRetry = {
                                if (voiceError is VoiceError.GeminiFailure && !voiceError.needsApiKey) {
                                    viewModel.retryLastPrompt()
                                } else {
                                    handleMicTap()
                                }
                            },
                            onOpenApiSettings = onOpenApiKeySettings,
                            onOpenVoiceSettings = onOpenVoiceSettings,
                            onInstallTtsData = {
                                runCatching { context.startActivity(viewModel.createInstallTtsDataIntent()) }
                            },
                            onDismiss = viewModel::dismissError
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                // Live Recognized Transcript / Edit-before-Send Card
                if (state.isEditingTranscript) {
                    EditableTranscriptCard(
                        transcript = state.editableTranscript,
                        onTranscriptChange = viewModel::updateEditableTranscript,
                        onSend = viewModel::submitEditedTranscript,
                        onCancel = viewModel::dismissTranscriptEditor
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                } else if (state.partialTranscript.isNotBlank() || state.lastRecognizedTranscript.isNotBlank()) {
                    RecognizedSpeechCard(
                        isPartial = state.sessionState == VoiceSessionState.LISTENING && state.partialTranscript.isNotBlank(),
                        text = if (state.sessionState == VoiceSessionState.LISTENING && state.partialTranscript.isNotBlank()) {
                            state.partialTranscript
                        } else {
                            state.lastRecognizedTranscript
                        },
                        onEditClick = viewModel::startEditingTranscript
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }

                // Synchronized Voice + Text Conversation Stream
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, palette.borderSubtle)
                ) {
                    if (state.messages.isEmpty() && state.streamingPartialReply.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Tap the microphone below and speak in English, اردو, हिन्दी, or العربية.\nYour voice exchanges stay synced with Text Chat.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("voice_conversation_list"),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.messages, key = { it.id }) { msg ->
                                VoiceConversationRow(
                                    message = msg,
                                    assistantName = prefs.assistantName,
                                    isLastAssistant = msg.role == MessageRole.ASSISTANT &&
                                        msg.id == state.messages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id,
                                    onSpeak = { viewModel.speakMessage(msg.content) },
                                    onRegenerate = viewModel::regenerateLastResponse
                                )
                            }
                            val streaming = state.streamingPartialReply
                            if (!streaming.isNullOrBlank()) {
                                item(key = "voice_streaming") {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = palette.assistantBubble,
                                        border = BorderStroke(1.dp, palette.borderCyan)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp)) {
                                            Text(
                                                text = "${prefs.assistantName} · STREAMING",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = palette.neonCyan
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Text(
                                                text = streaming,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceTopBar(
    assistantName: String,
    sessionState: VoiceSessionState,
    hasApiKey: Boolean,
    onReturnToChat: () -> Unit,
    onNewChat: () -> Unit,
    onOpenVoiceSettings: () -> Unit
) {
    val palette = JarvisPalette.colors
    val statusColor by animateColorAsState(
        targetValue = when {
            !hasApiKey -> palette.warningAmber
            sessionState == VoiceSessionState.LISTENING -> palette.successGreen
            sessionState == VoiceSessionState.PROCESSING -> palette.warningAmber
            sessionState == VoiceSessionState.THINKING -> palette.electricBlue
            sessionState == VoiceSessionState.SPEAKING -> palette.neonCyan
            sessionState == VoiceSessionState.ERROR -> MaterialTheme.colorScheme.error
            else -> palette.neonCyan
        },
        label = "voiceTopStatusColor"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.deepSpace.copy(alpha = 0.96f))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                IconButton(
                    onClick = onReturnToChat,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("voice_back_to_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.voice_return_to_chat),
                        tint = palette.neonCyan
                    )
                }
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
                            color = statusColor.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = if (!hasApiKey) "KEY REQUIRED" else sessionState.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.voice_title),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onReturnToChat,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, palette.borderCyan),
                    modifier = Modifier.testTag("return_to_text_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Forum,
                        contentDescription = null,
                        tint = palette.neonCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.voice_return_to_chat),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.neonCyan
                    )
                }

                IconButton(
                    onClick = onNewChat,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AddComment,
                        contentDescription = stringResource(R.string.cd_new_chat),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onOpenVoiceSettings,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("voice_settings_shortcut")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = stringResource(R.string.cd_open_settings),
                        tint = palette.neonCyan
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = palette.borderSubtle)
    }
}

@Composable
private fun VoiceStateCaption(state: VoiceAssistantUiState) {
    val palette = JarvisPalette.colors
    val label = when (state.sessionState) {
        VoiceSessionState.IDLE -> stringResource(R.string.voice_state_idle)
        VoiceSessionState.LISTENING -> stringResource(R.string.voice_state_listening)
        VoiceSessionState.PROCESSING -> stringResource(R.string.voice_state_processing)
        VoiceSessionState.THINKING -> stringResource(R.string.voice_state_thinking)
        VoiceSessionState.SPEAKING -> stringResource(R.string.voice_state_speaking)
        VoiceSessionState.ERROR -> stringResource(R.string.voice_state_error)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = if (state.sessionState == VoiceSessionState.ERROR) {
                MaterialTheme.colorScheme.error
            } else {
                palette.neonCyan
            }
        )
        Text(
            text = "${state.preferences.defaultVoiceMode.displayName} · ${state.recognitionProviderDescription}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (state.lastDetectedLanguageLabel.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Detected: ${state.lastDetectedLanguageLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = palette.electricBlue
            )
        }
    }
}

@Composable
private fun RecognizedSpeechCard(
    isPartial: Boolean,
    text: String,
    onEditClick: () -> Unit
) {
    val palette = JarvisPalette.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.borderCyan)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPartial) "LIVE TRANSCRIPT" else "RECOGNIZED SPEECH",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.neonCyan
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (!isPartial) {
                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("edit_transcript_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.voice_edit_transcript),
                        tint = palette.neonCyan
                    )
                }
            }
        }
    }
}

@Composable
private fun EditableTranscriptCard(
    transcript: String,
    onTranscriptChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit
) {
    val palette = JarvisPalette.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.neonCyan)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = stringResource(R.string.voice_edit_transcript),
                style = MaterialTheme.typography.labelSmall,
                color = palette.neonCyan
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedTextField(
                value = transcript,
                onValueChange = onTranscriptChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("editable_transcript_input"),
                minLines = 1,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onSend,
                    enabled = transcript.trim().isNotEmpty(),
                    modifier = Modifier.testTag("send_edited_transcript_button"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.voice_send_transcript))
                }
            }
        }
    }
}

@Composable
private fun VoiceConversationRow(
    message: ChatMessage,
    assistantName: String,
    isLastAssistant: Boolean,
    onSpeak: () -> Unit,
    onRegenerate: () -> Unit
) {
    val palette = JarvisPalette.colors
    val isUser = message.role == MessageRole.USER
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (isUser) palette.userBubble else palette.assistantBubble,
        border = BorderStroke(1.dp, if (isUser) palette.borderCyan else palette.borderSubtle)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isUser) stringResource(R.string.chat_user_label) else assistantName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isUser) palette.neonCyan else palette.electricBlue
                )
                if (!isUser) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onSpeak,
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
                        if (isLastAssistant) {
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
                    }
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun VoiceControlDeck(
    state: VoiceAssistantUiState,
    onMicClick: () -> Unit,
    onStopClick: () -> Unit,
    onToggleMute: () -> Unit,
    onTogglePauseResume: () -> Unit,
    onRepeatLast: () -> Unit,
    onToggleMode: () -> Unit,
    onSelectLanguage: (String) -> Unit,
    onInterruptAndSpeak: () -> Unit,
    onCycleResponseLength: () -> Unit
) {
    val palette = JarvisPalette.colors
    val prefs = state.preferences
    val isListening = state.sessionState == VoiceSessionState.LISTENING
    val isSpeaking = state.sessionState == VoiceSessionState.SPEAKING
    val isPaused = state.ttsPlaybackState == TtsPlaybackState.PAUSED
    val isBusy = isListening || isSpeaking ||
        state.sessionState == VoiceSessionState.THINKING ||
        state.sessionState == VoiceSessionState.PROCESSING

    val micColor by animateColorAsState(
        targetValue = when {
            !prefs.voiceAssistantEnabled || !prefs.voiceInputEnabled -> palette.borderSubtle
            isListening -> palette.successGreen
            else -> palette.neonCyan
        },
        label = "micButtonColor"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.deepSpace.copy(alpha = 0.97f))
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalDivider(thickness = 1.dp, color = palette.borderSubtle)
        Spacer(modifier = Modifier.height(8.dp))

        // Quick Language + Mode + Length Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("en-US" to "EN", "ur-PK" to "UR", "hi-IN" to "HI", "ar-SA" to "AR").forEach { (tag, label) ->
                val selected = prefs.speechRecognitionLanguage == tag
                FilterChip(
                    selected = selected,
                    onClick = { onSelectLanguage(tag) },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = palette.neonCyan.copy(alpha = 0.2f),
                        selectedLabelColor = palette.neonCyan
                    )
                )
            }

            FilterChip(
                selected = prefs.defaultVoiceMode == VoiceInteractionMode.CONTINUOUS,
                onClick = onToggleMode,
                label = {
                    Text(
                        text = if (prefs.defaultVoiceMode == VoiceInteractionMode.CONTINUOUS) "AUTO LOOP" else "PTT",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.electricBlue.copy(alpha = 0.22f),
                    selectedLabelColor = palette.neonCyan
                )
            )

            FilterChip(
                selected = true,
                onClick = onCycleResponseLength,
                label = {
                    Text(
                        text = "LEN:${prefs.responseLength.name}",
                        style = MaterialTheme.typography.labelSmall
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = palette.neonCyan.copy(alpha = 0.14f),
                    selectedLabelColor = palette.neonCyan
                )
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Main Action Controls: Mute | Repeat/Pause | MIC | Stop
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Mute / Unmute
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = if (prefs.voiceMuted) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (prefs.voiceMuted) MaterialTheme.colorScheme.error else palette.borderSubtle
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleMute)
                        .testTag("voice_mute_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (prefs.voiceMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = stringResource(R.string.cd_mute_toggle),
                            tint = if (prefs.voiceMuted) MaterialTheme.colorScheme.error else palette.neonCyan
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = if (prefs.voiceMuted) "Muted" else "Audio",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Pause/Resume or Repeat Last Answer
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val showPauseResume = isSpeaking || isPaused
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (showPauseResume) onTogglePauseResume() else onRepeatLast()
                        }
                        .testTag("voice_replay_pause_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = when {
                                isSpeaking -> Icons.Outlined.Pause
                                isPaused -> Icons.Outlined.PlayArrow
                                else -> Icons.Outlined.Replay
                            },
                            contentDescription = when {
                                isSpeaking -> stringResource(R.string.voice_pause_tts)
                                isPaused -> stringResource(R.string.voice_resume_tts)
                                else -> stringResource(R.string.voice_repeat_last)
                            },
                            tint = palette.neonCyan
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = when {
                        isSpeaking -> "Pause"
                        isPaused -> "Resume"
                        else -> "Repeat"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Central Glowing Microphone Button
            val glowMod = if (palette.glowEffectsEnabled) {
                Modifier.shadow(
                    elevation = if (isListening) 18.dp else 12.dp,
                    shape = CircleShape,
                    ambientColor = micColor,
                    spotColor = micColor
                )
            } else {
                Modifier
            }
            Surface(
                modifier = glowMod
                    .size(72.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onMicClick)
                    .testTag("voice_mic_button"),
                shape = CircleShape,
                color = micColor,
                border = BorderStroke(2.dp, ColorTokenHelper.whiteGlow())
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                        contentDescription = stringResource(R.string.cd_mic_toggle),
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            // Stop Everything Button
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = if (isBusy) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isBusy) MaterialTheme.colorScheme.error else palette.borderSubtle
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onStopClick)
                        .testTag("voice_stop_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = stringResource(R.string.cd_stop_voice),
                            tint = if (isBusy) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.voice_stop_all),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private object ColorTokenHelper {
    @Composable
    fun whiteGlow() = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.4f)
}

@Composable
private fun PermissionBannerCard(
    permanentlyDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val palette = JarvisPalette.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.warningAmber.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, palette.warningAmber.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = if (permanentlyDenied) {
                    "Microphone permission was denied permanently. Allow Microphone in Android Settings to use voice input."
                } else {
                    stringResource(R.string.voice_mic_explanation)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = if (permanentlyDenied) onOpenAppSettings else onRequestPermission,
                border = BorderStroke(1.dp, palette.warningAmber)
            ) {
                Text(
                    text = if (permanentlyDenied) {
                        stringResource(R.string.voice_open_app_settings)
                    } else {
                        stringResource(R.string.voice_grant_mic_cta)
                    },
                    color = palette.warningAmber
                )
            }
        }
    }
}

@Composable
private fun MissingApiKeyBanner(onOpenApiKeySettings: () -> Unit) {
    val palette = JarvisPalette.colors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, palette.warningAmber.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Gemini API key required for AI voice replies.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = onOpenApiKeySettings,
                border = BorderStroke(1.dp, palette.neonCyan)
            ) {
                Icon(Icons.Outlined.Key, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Key", color = palette.neonCyan)
            }
        }
    }
}

@Composable
private fun VoiceErrorBanner(
    error: VoiceError,
    onRetry: () -> Unit,
    onOpenApiSettings: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onInstallTtsData: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = JarvisPalette.colors
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_error_banner"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = error.userMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = error.recoveryHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onErrorContainer)
                }
                when {
                    error is VoiceError.GeminiFailure && error.needsApiKey -> {
                        TextButton(onClick = onOpenApiSettings) {
                            Text("API Settings", color = palette.neonCyan)
                        }
                    }
                    error is VoiceError.TtsMissingVoiceData -> {
                        TextButton(onClick = onInstallTtsData) {
                            Text("Install Voice Data", color = palette.neonCyan)
                        }
                    }
                    error is VoiceError.UnsupportedRecognitionLanguage ||
                        error is VoiceError.TtsLanguageUnavailable ||
                        error is VoiceError.AssistantDisabled -> {
                        TextButton(onClick = onOpenVoiceSettings) {
                            Icon(Icons.Outlined.Tune, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Voice Settings", color = palette.neonCyan)
                        }
                    }
                    error.isRetryable -> {
                        TextButton(onClick = onRetry) {
                            Text(stringResource(R.string.chat_retry), color = palette.neonCyan)
                        }
                    }
                }
            }
        }
    }
}

package com.jarvis.assistant.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.ui.components.JarvisChipSelector
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.components.JarvisSwitchRow
import com.jarvis.assistant.ui.theme.JarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onOpenChat: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var renameTarget by remember { mutableStateOf<Conversation?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var folderTarget by remember { mutableStateOf<Conversation?>(null) }
    var folderDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<Conversation?>(null) }
    var showClearAllDialog by remember { mutableStateOf(false) }
    var pendingExportConvId by remember { mutableStateOf<String?>(null) }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        val convId = pendingExportConvId
        pendingExportConvId = null
        if (uri != null && convId != null) {
            viewModel.exportSingleConversationToUri(context, convId, uri)
        }
    }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Rename Conversation") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("Title") }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        renameTarget?.let { viewModel.renameConversation(it.id, renameDraft) }
                        renameTarget = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (folderTarget != null) {
        AlertDialog(
            onDismissRequest = { folderTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf("General", "Work", "Research", "Personal").forEach { preset ->
                            FilterChip(
                                selected = folderDraft.equals(preset, ignoreCase = true),
                                onClick = { folderDraft = preset },
                                label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = folderDraft,
                        onValueChange = { folderDraft = it },
                        singleLine = true,
                        label = { Text("Folder Name") }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        folderTarget?.let { viewModel.moveConversationToFolder(it.id, folderDraft) }
                        folderTarget = null
                    }
                ) { Text("Move") }
            },
            dismissButton = {
                TextButton(onClick = { folderTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete Conversation?") },
            text = { Text("Delete \"${target.title}\" and all its messages permanently?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteConversation(target.id)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (state.activeSummaryPreview != null) {
        val preview = state.activeSummaryPreview!!
        AlertDialog(
            onDismissRequest = viewModel::dismissSummaryPreview,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Summary · ${preview.title}") },
            text = {
                Text(
                    text = preview.summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                Button(onClick = viewModel::dismissSummaryPreview) {
                    Text("Close")
                }
            }
        )
    }

    if (showClearAllDialog) {
        AlertDialog(
            onDismissRequest = { showClearAllDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Clear All Conversations?") },
            text = { Text("This permanently deletes all saved conversations and messages from local storage.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllConversations()
                        showClearAllDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Clear All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllDialog = false }) { Text("Cancel") }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "CHAT SETTINGS & HISTORY",
        subtitle = "FOLDERS, PINS, SEARCH & SUMMARIES",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("CHAT BEHAVIOR", Icons.Outlined.Forum)

            JarvisSwitchRow(
                title = "Save Chat History",
                subtitle = "Persist conversations locally across app restarts",
                checked = prefs.saveChatHistory,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(saveChatHistory = v) } }
            )

            JarvisSwitchRow(
                title = "Show Chat Timestamps",
                subtitle = "Display message time on every chat bubble",
                checked = prefs.showTimestamps,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(showTimestamps = v) } }
            )

            JarvisSwitchRow(
                title = "Auto Scroll",
                subtitle = "Automatically scroll to newest messages and streaming tokens",
                checked = prefs.autoScrollEnabled,
                onCheckedChange = { v -> viewModel.updatePreferences { it.copy(autoScrollEnabled = v) } }
            )

            Text(
                text = "Tap the edit icon on any chat bubble to edit or edit & regenerate. Use Folders, Pinning, and AI Summarize below.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        JarvisHudCard {
            JarvisSectionHeader("CONVERSATIONS (${state.conversations.size})", Icons.Outlined.Forum)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        val defaultFolder = if (state.selectedFolderFilter == "All") "General" else state.selectedFolderFilter
                        viewModel.createNewConversation(folderName = defaultFolder, onCreated = onOpenChat)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.neonCyan,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Outlined.AddComment, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New Conversation")
                }

                OutlinedButton(
                    onClick = { showClearAllDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear All")
                }
            }

            OutlinedTextField(
                value = state.conversationSearchQuery,
                onValueChange = viewModel::setConversationSearchQuery,
                label = { Text("Search titles, folders, summaries & messages") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.availableFolders.forEach { folder ->
                    val selected = state.selectedFolderFilter == folder
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.setFolderFilter(folder) },
                        label = { Text(folder, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = palette.neonCyan.copy(alpha = 0.2f),
                            selectedLabelColor = palette.neonCyan
                        )
                    )
                }
            }

            if (state.isSummarizingConversation) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.neonCyan)
                    Text("Generating conversation summary...", style = MaterialTheme.typography.bodySmall, color = palette.neonCyan)
                }
            }

            val dateFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

            if (state.filteredConversations.isEmpty()) {
                Text(
                    text = "No matching conversations found.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.filteredConversations.forEach { conv ->
                    val isActive = conv.id == state.activeConversationId
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.selectConversation(conv.id, onSelected = onOpenChat) },
                        shape = RoundedCornerShape(12.dp),
                        color = if (isActive) palette.neonCyan.copy(alpha = 0.10f) else palette.deepSpace,
                        border = BorderStroke(1.dp, if (isActive) palette.neonCyan else palette.borderSubtle)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = (if (conv.isPinned) "[PIN] " else "") + conv.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${conv.folderName} · ${conv.messageCount} msg(s) · ${dateFormatter.format(Date(conv.updatedAtMillis))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (conv.summary.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = conv.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { viewModel.togglePinConversation(conv.id, conv.isPinned) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.PushPin,
                                        contentDescription = if (conv.isPinned) "Unpin conversation" else "Pin conversation",
                                        tint = if (conv.isPinned) palette.neonCyan else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        folderTarget = conv
                                        folderDraft = conv.folderName
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.FolderOpen,
                                        contentDescription = "Move folder",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.summarizeConversation(conv) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = "Summarize conversation",
                                        tint = palette.neonCyan
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        pendingExportConvId = conv.id
                                        exportMarkdownLauncher.launch("jarvis_chat_${conv.id.take(6)}.md")
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Download,
                                        contentDescription = "Export conversation",
                                        tint = palette.neonCyan
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        renameTarget = conv
                                        renameDraft = conv.title
                                    },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = "Rename conversation",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { deleteTarget = conv },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete conversation",
                                        tint = MaterialTheme.colorScheme.error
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

@Composable
fun MemorySettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs = state.preferences
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedCategory by remember { mutableStateOf("Preference") }
    var memoryInput by remember { mutableStateOf("") }
    var editTarget by remember { mutableStateOf<MemoryItem?>(null) }
    var editCategoryDraft by remember { mutableStateOf("Preference") }
    var editContentDraft by remember { mutableStateOf("") }
    var showClearMemoryDialog by remember { mutableStateOf(false) }

    val exportMemoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let { viewModel.exportMemoryToUri(context, it) } }

    val importMemoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importMemoryFromUri(context, it) } }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeFeedback()
        }
    }

    if (state.pendingSensitiveMemory != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissSensitiveMemory,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Sensitive Memory Warning") },
            text = {
                Text(
                    "This memory entry looks like it may contain a password, PIN, API key, or financial number. Only store this if you explicitly want JARVIS to include it in system prompt context."
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmSensitiveMemory,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Store Anyway") }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissSensitiveMemory) { Text("Cancel") }
            }
        )
    }

    if (editTarget != null) {
        AlertDialog(
            onDismissRequest = { editTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Edit Memory Item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    JarvisChipSelector(
                        label = "Category",
                        options = listOf("Preference", "Profile", "Workflow", "Goal", "Project"),
                        selected = editCategoryDraft,
                        optionLabel = { it },
                        onSelect = { editCategoryDraft = it }
                    )
                    OutlinedTextField(
                        value = editContentDraft,
                        onValueChange = { editContentDraft = it },
                        label = { Text("Content") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = editTarget
                        editTarget = null
                        if (target != null) {
                            viewModel.updateMemoryItem(
                                id = target.id,
                                category = editCategoryDraft,
                                content = editContentDraft,
                                sensitiveApproved = target.isSensitiveApproved
                            )
                        }
                    },
                    enabled = editContentDraft.trim().isNotEmpty()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showClearMemoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearMemoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Clear All Personal Memory?") },
            text = { Text("All saved user preferences and memory items will be deleted permanently.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearAllMemory()
                        showClearMemoryDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete All") }
            },
            dismissButton = {
                TextButton(onClick = { showClearMemoryDialog = false }) { Text("Cancel") }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "MEMORY SETTINGS",
        subtitle = "SEARCH, EDIT, BACKUP & CONSENT",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState
    ) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader("MEMORY SYSTEM", Icons.Outlined.Memory)

            JarvisSwitchRow(
                title = "Enable Personal Memory",
                subtitle = "When enabled, saved items below are actively retrieved and provided to Gemini in system context.",
                checked = prefs.memoryEnabled,
                onCheckedChange = { enabled ->
                    viewModel.updatePreferences { it.copy(memoryEnabled = enabled) }
                },
                testTag = "switch_memory_enabled"
            )

            Text(
                text = "Duplicate items are automatically prevented, and sensitive secrets (keys, passwords, card numbers) require explicit consent before storage.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { exportMemoryLauncher.launch("jarvis_memory_backup.json") },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, palette.neonCyan)
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export JSON", color = palette.neonCyan)
                }
                OutlinedButton(
                    onClick = { importMemoryLauncher.launch(arrayOf("application/json")) },
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, palette.neonCyan)
                ) {
                    Icon(Icons.Outlined.Upload, contentDescription = null, tint = palette.neonCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import JSON", color = palette.neonCyan)
                }
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("SAVE NEW MEMORY ITEM", Icons.Outlined.Add)

            JarvisChipSelector(
                label = "Category",
                options = listOf("Preference", "Profile", "Workflow", "Goal", "Project"),
                selected = selectedCategory,
                optionLabel = { it },
                onSelect = { selectedCategory = it }
            )

            OutlinedTextField(
                value = memoryInput,
                onValueChange = { memoryInput = it },
                label = { Text("Preference or Fact to Remember") },
                placeholder = { Text("e.g. Prefer concise Kotlin code snippets") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth().testTag("memory_input"),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            Button(
                onClick = {
                    if (memoryInput.isNotBlank()) {
                        viewModel.addMemoryItem(selectedCategory, memoryInput)
                        memoryInput = ""
                    } else {
                        viewModel.postFeedback("Enter a preference or fact first")
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag("add_memory_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = palette.neonCyan,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Save Preference to Memory")
            }
        }

        JarvisHudCard {
            JarvisSectionHeader("SAVED MEMORY (${state.memoryItems.size})", Icons.Outlined.Memory)

            OutlinedTextField(
                value = state.memorySearchQuery,
                onValueChange = viewModel::setMemorySearchQuery,
                label = { Text("Search Saved Memory") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.neonCyan,
                    unfocusedBorderColor = palette.borderSubtle
                )
            )

            if (state.filteredMemoryItems.isEmpty()) {
                Text(
                    text = if (state.memoryItems.isEmpty()) "No memory items saved yet." else "No matching memory items.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                state.filteredMemoryItems.forEach { item ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = palette.deepSpace,
                        border = BorderStroke(1.dp, palette.borderSubtle)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.category.uppercase(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.neonCyan
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            IconButton(
                                onClick = {
                                    editTarget = item
                                    editCategoryDraft = item.category
                                    editContentDraft = item.content
                                },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit memory item",
                                    tint = palette.neonCyan
                                )
                            }
                            IconButton(
                                onClick = { viewModel.deleteMemoryItem(item.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete memory item",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = { showClearMemoryDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear All Saved Memory")
                }
            }
        }
    }
}

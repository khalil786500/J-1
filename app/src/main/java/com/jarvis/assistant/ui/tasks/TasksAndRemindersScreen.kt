package com.jarvis.assistant.ui.tasks

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryAlert
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.TaskAlt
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
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.domain.model.AssistantReminder
import com.jarvis.assistant.domain.model.AssistantTask
import com.jarvis.assistant.domain.model.AutomationCommandId
import com.jarvis.assistant.domain.model.AutomationExecutionStatus
import com.jarvis.assistant.domain.model.ReminderRepeat
import com.jarvis.assistant.domain.model.ReminderStatus
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.ui.components.JarvisChipSelector
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.components.JarvisSwitchRow
import com.jarvis.assistant.ui.dashboard.AdvancedAssistantUiState
import com.jarvis.assistant.ui.dashboard.AdvancedAssistantViewModel
import com.jarvis.assistant.ui.theme.JarvisPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun TasksAndRemindersScreen(
    viewModel: AdvancedAssistantViewModel,
    initialTab: Int = 0,
    onNavigateBack: () -> Unit,
    onNavigateRoute: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) }

    LaunchedEffect(uiState.statusNotice) {
        uiState.statusNotice?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeNotice()
        }
    }

    if (uiState.pendingAutomationPrompt != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissPendingAutomation,
            title = { Text("Confirm Automation Action") },
            text = { Text(uiState.pendingAutomationPrompt.orEmpty()) },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmPendingAutomation(onNavigateRoute) },
                    modifier = Modifier.testTag("confirm_automation_button")
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissPendingAutomation,
                    modifier = Modifier.testTag("cancel_automation_button")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    JarvisSettingsScaffold(
        title = "Tasks, Reminders & Automation",
        subtitle = "Local Room Storage · Android AlarmManager · Controlled Registry",
        onNavigateBack = onNavigateBack,
        snackbarHostState = snackbarHostState,
        scrollable = false
    ) {
        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = palette.deepSpace,
            contentColor = palette.neonCyan
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Tasks (${uiState.taskStats.totalActive})") },
                modifier = Modifier.testTag("tab_tasks")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Reminders (${uiState.upcomingReminders.size})") },
                modifier = Modifier.testTag("tab_reminders")
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("Automation") },
                modifier = Modifier.testTag("tab_automation")
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp)
        ) {
            when (selectedTab) {
                0 -> TasksTabContent(viewModel = viewModel, uiState = uiState)
                1 -> RemindersTabContent(viewModel = viewModel, uiState = uiState)
                else -> AutomationTabContent(
                    viewModel = viewModel,
                    uiState = uiState,
                    onNavigateRoute = onNavigateRoute
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TasksTabContent(
    viewModel: AdvancedAssistantViewModel,
    uiState: AdvancedAssistantUiState
) {
    val palette = JarvisPalette.colors
    var titleInput by remember { mutableStateOf("") }
    var descInput by remember { mutableStateOf("") }
    var categoryInput by remember { mutableStateOf("Personal") }
    var priority by remember { mutableStateOf(TaskPriority.MEDIUM) }
    var duePresetHours by remember { mutableStateOf<Int?>(24) }
    var linkReminder by remember { mutableStateOf(false) }

    var editingTask by remember { mutableStateOf<AssistantTask?>(null) }
    var deleteCandidate by remember { mutableStateOf<AssistantTask?>(null) }
    var showHistory by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    deleteCandidate?.let { task ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete Task?") },
            text = { Text("Remove \"${task.title}\" permanently?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteTask(task.id)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("confirm_delete_task_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }

    editingTask?.let { task ->
        var editTitle by remember(task.id) { mutableStateOf(task.title) }
        var editDesc by remember(task.id) { mutableStateOf(task.description) }
        var editPriority by remember(task.id) { mutableStateOf(task.priority) }
        var editCat by remember(task.id) { mutableStateOf(task.category) }
        AlertDialog(
            onDismissRequest = { editingTask = null },
            title = { Text("Edit Task") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("Title") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = editDesc,
                        onValueChange = { editDesc = it },
                        label = { Text("Notes") }
                    )
                    OutlinedTextField(
                        value = editCat,
                        onValueChange = { editCat = it },
                        label = { Text("Category") },
                        singleLine = true
                    )
                    JarvisChipSelector(
                        label = "Priority",
                        options = TaskPriority.entries,
                        selected = editPriority,
                        optionLabel = { it.displayName },
                        onSelect = { editPriority = it }
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateTask(
                        task.copy(
                            title = editTitle,
                            description = editDesc,
                            priority = editPriority,
                            category = editCat
                        )
                    )
                    editingTask = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingTask = null }) { Text("Cancel") }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Daily Briefing Card
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader(
                title = "Daily Task Overview",
                icon = Icons.Outlined.TaskAlt,
                badgeText = "${uiState.taskStats.completedToday} DONE TODAY",
                badgeColor = palette.successGreen
            )
            Text(
                text = uiState.localDailySummary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            uiState.aiDailySummary?.let { aiSummary ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = palette.deepSpace,
                    border = BorderStroke(1.dp, palette.borderCyan)
                ) {
                    Text(
                        text = aiSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            OutlinedButton(
                onClick = viewModel::generateAiTaskSummary,
                enabled = !uiState.isGeneratingTaskSummary,
                border = BorderStroke(1.dp, palette.borderCyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("generate_ai_task_summary_button")
            ) {
                if (uiState.isGeneratingTaskSummary) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                } else {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = palette.neonCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Generate AI Daily Task Summary", color = palette.neonCyan)
            }
        }

        // Create Task Form
        JarvisHudCard {
            JarvisSectionHeader(title = "Create Personal Task", icon = Icons.Outlined.Add)
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                label = { Text("Task title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("task_title_input")
            )
            OutlinedTextField(
                value = descInput,
                onValueChange = { descInput = it },
                label = { Text("Description / context (optional)") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("task_desc_input")
            )
            OutlinedTextField(
                value = categoryInput,
                onValueChange = { categoryInput = it },
                label = { Text("Category") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            JarvisChipSelector(
                label = "Priority",
                options = TaskPriority.entries,
                selected = priority,
                optionLabel = { it.displayName },
                onSelect = { priority = it }
            )
            Text("Due Window", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "None", 2 to "2 hrs", 24 to "24 hrs", 72 to "3 days").forEach { (hrs, label) ->
                    FilterChip(
                        selected = duePresetHours == hrs,
                        onClick = { duePresetHours = hrs },
                        label = { Text(label) }
                    )
                }
            }
            JarvisSwitchRow(
                title = "Also schedule a 30-min reminder alarm",
                subtitle = "Links an Android AlarmManager reminder to this task",
                checked = linkReminder,
                onCheckedChange = { linkReminder = it }
            )
            Button(
                onClick = {
                    val due = duePresetHours?.let { System.currentTimeMillis() + it * 3_600_000L }
                    viewModel.createTask(
                        title = titleInput,
                        description = descInput,
                        priority = priority,
                        category = categoryInput,
                        dueAtMillis = due,
                        alsoScheduleReminderMinutes = if (linkReminder) 30L else null
                    )
                    if (titleInput.isNotBlank()) {
                        titleInput = ""
                        descInput = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.neonCyan, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_task_button")
            ) {
                Text("Add Task")
            }
        }

        // Active & Completed Tasks
        val activeTasks = uiState.tasks.filter { !it.isCompleted }
        val completedTasks = uiState.tasks.filter { it.isCompleted }

        JarvisHudCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Active Tasks (${activeTasks.size})", style = MaterialTheme.typography.titleMedium)
                if (completedTasks.isNotEmpty()) {
                    TextButton(onClick = { showHistory = !showHistory }) {
                        Text(if (showHistory) "Hide History" else "History (${completedTasks.size})")
                    }
                }
            }
            if (activeTasks.isEmpty()) {
                Text(
                    "No open tasks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                activeTasks.forEach { task ->
                    TaskRowItem(
                        task = task,
                        dateFmt = dateFmt,
                        onToggle = { viewModel.toggleTaskCompleted(task) },
                        onEdit = { editingTask = task },
                        onDelete = { deleteCandidate = task }
                    )
                }
            }

            if (showHistory && completedTasks.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Completed History", style = MaterialTheme.typography.titleSmall, color = palette.successGreen)
                    TextButton(onClick = viewModel::clearCompletedTasks) {
                        Text("Clear Completed", color = MaterialTheme.colorScheme.error)
                    }
                }
                completedTasks.forEach { task ->
                    TaskRowItem(
                        task = task,
                        dateFmt = dateFmt,
                        onToggle = { viewModel.toggleTaskCompleted(task) },
                        onEdit = { editingTask = task },
                        onDelete = { deleteCandidate = task }
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskRowItem(
    task: AssistantTask,
    dateFmt: SimpleDateFormat,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = JarvisPalette.colors
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = palette.deepSpace.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, palette.borderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onToggle,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("toggle_task_${task.id}")
            ) {
                Icon(
                    imageVector = if (task.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                    contentDescription = "Mark task completed",
                    tint = if (task.isCompleted) palette.successGreen else palette.neonCyan
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (task.description.isNotBlank()) {
                    Text(
                        text = task.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val dueLabel = task.dueAtMillis?.let { " · Due ${dateFmt.format(Date(it))}" }.orEmpty()
                Text(
                    text = "${task.priority.displayName} · ${task.category}$dueLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.warningAmber
                )
            }
            IconButton(
                onClick = onEdit,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Outlined.Edit, contentDescription = "Edit task", tint = palette.neonCyan)
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete task", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemindersTabContent(
    viewModel: AdvancedAssistantViewModel,
    uiState: AdvancedAssistantUiState
) {
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    var titleInput by remember { mutableStateOf("") }
    var notesInput by remember { mutableStateOf("") }
    var delayMinutes by remember { mutableIntStateOf(15) }
    var repeat by remember { mutableStateOf(ReminderRepeat.ONCE) }
    var exactRequested by remember { mutableStateOf(true) }
    var deleteCandidate by remember { mutableStateOf<AssistantReminder?>(null) }
    val timeZoneId = remember { TimeZone.getDefault().id }
    val dateFmt = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshCapabilities()
        viewModel.postNotice(
            if (granted) "Notification permission granted for reminders."
            else "Notification permission denied. Reminder alarms cannot post alerts."
        )
    }

    deleteCandidate?.let { rem ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete Reminder?") },
            text = { Text("Cancel and remove \"${rem.title}\"?") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteReminder(rem.id)
                        deleteCandidate = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Permission & Exact Alarm Readiness Card (Honest Android Status)
        JarvisHudCard(accentBorder = !uiState.hasNotificationPermission || !uiState.canScheduleExactAlarms) {
            JarvisSectionHeader(
                title = "Alarm & Notification Readiness",
                icon = Icons.Outlined.NotificationsActive,
                badgeText = if (uiState.canScheduleExactAlarms && uiState.hasNotificationPermission) "READY" else "ACTION ADVISED",
                badgeColor = if (uiState.canScheduleExactAlarms && uiState.hasNotificationPermission) palette.successGreen else palette.warningAmber
            )
            Text(
                text = "Time Zone: $timeZoneId\n" +
                    "Notifications: ${if (uiState.hasNotificationPermission) "Granted" else "Missing Permission"}\n" +
                    "Exact Alarm Scheduling: ${if (uiState.canScheduleExactAlarms) "Allowed" else "Restricted (falls back to battery-aware window)"}\n" +
                    "Battery Optimization: ${if (uiState.isIgnoringBatteryOptimizations) "Unrestricted" else "Standard Doze rules apply"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!uiState.hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    OutlinedButton(onClick = {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }) {
                        Text("Grant Notifications")
                    }
                }
                if (!uiState.canScheduleExactAlarms) {
                    OutlinedButton(onClick = {
                        viewModel.createExactAlarmSettingsIntent()?.let { runCatching { context.startActivity(it) } }
                    }) {
                        Text("Allow Exact Alarms")
                    }
                }
                if (!uiState.isIgnoringBatteryOptimizations) {
                    OutlinedButton(onClick = {
                        runCatching { context.startActivity(viewModel.createBatteryOptimizationSettingsIntent()) }
                    }) {
                        Icon(Icons.Outlined.BatteryAlert, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Battery Settings")
                    }
                }
            }
        }

        // Schedule Reminder Form
        JarvisHudCard {
            JarvisSectionHeader(title = "Schedule Reminder", icon = Icons.Outlined.Alarm)
            OutlinedTextField(
                value = titleInput,
                onValueChange = { titleInput = it },
                label = { Text("Reminder title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("reminder_title_input")
            )
            OutlinedTextField(
                value = notesInput,
                onValueChange = { notesInput = it },
                label = { Text("Notes (optional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Text("Trigger Offset", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1 to "1 min", 5 to "5 min", 15 to "15 min", 60 to "1 hr", 1440 to "24 hrs").forEach { (mins, label) ->
                    FilterChip(
                        selected = delayMinutes == mins,
                        onClick = { delayMinutes = mins },
                        label = { Text(label) }
                    )
                }
            }
            JarvisChipSelector(
                label = "Repeat Schedule",
                options = ReminderRepeat.entries,
                selected = repeat,
                optionLabel = { it.displayName },
                onSelect = { repeat = it }
            )
            JarvisSwitchRow(
                title = "Request Exact Alarm Timing",
                subtitle = if (uiState.canScheduleExactAlarms) {
                    "Uses AlarmManager.setExactAndAllowWhileIdle"
                } else {
                    "Exact alarm permission not granted; uses battery-aware window fallback"
                },
                checked = exactRequested,
                onCheckedChange = { exactRequested = it }
            )
            Button(
                onClick = {
                    val trigger = System.currentTimeMillis() + delayMinutes * 60_000L
                    viewModel.createReminder(
                        title = titleInput,
                        notes = notesInput,
                        triggerAtMillis = trigger,
                        repeatInterval = repeat,
                        timeZoneId = timeZoneId,
                        exactRequested = exactRequested
                    )
                    if (titleInput.isNotBlank()) {
                        titleInput = ""
                        notesInput = ""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.neonCyan, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("create_reminder_button")
            ) {
                Text("Schedule Reminder")
            }
        }

        // Scheduled & History List
        JarvisHudCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("All Reminders (${uiState.reminders.size})", style = MaterialTheme.typography.titleMedium)
                if (uiState.reminders.any { it.status != ReminderStatus.SCHEDULED }) {
                    TextButton(onClick = viewModel::clearReminderHistory) {
                        Text("Clear History")
                    }
                }
            }
            if (uiState.reminders.isEmpty()) {
                Text("No reminders configured.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                uiState.reminders.forEach { rem ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.deepSpace.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(rem.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${dateFmt.format(Date(rem.triggerAtMillis))} (${rem.timeZoneId})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.neonCyan
                                )
                                Text(
                                    text = "${rem.status.displayName} · ${rem.repeatInterval.displayName} · ${rem.executionMode.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (rem.status == ReminderStatus.SCHEDULED) {
                                TextButton(onClick = { viewModel.cancelReminder(rem.id) }) {
                                    Text("Cancel")
                                }
                            }
                            IconButton(
                                onClick = { deleteCandidate = rem },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete reminder", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutomationTabContent(
    viewModel: AdvancedAssistantViewModel,
    uiState: AdvancedAssistantUiState,
    onNavigateRoute: (String) -> Unit
) {
    val palette = JarvisPalette.colors
    var quickTaskTitle by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader(
                title = "Controlled In-App Automation",
                icon = Icons.Outlined.Hub,
                badgeText = "GUARDED",
                badgeColor = palette.neonCyan
            )
            Text(
                text = "Executes validated in-app commands with permission checks and confirmation gates. External OS actions (calls, SMS, third-party messaging) are intentionally excluded for security.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = quickTaskTitle,
                onValueChange = { quickTaskTitle = it },
                label = { Text("Quick Automation Input (e.g. Task title or Memory note)") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("automation_argument_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        viewModel.runAutomation(
                            command = AutomationCommandId.CREATE_TASK,
                            arguments = mapOf("title" to quickTaskTitle, "priority" to "HIGH"),
                            onNavigateRoute = onNavigateRoute
                        )
                        if (quickTaskTitle.isNotBlank()) quickTaskTitle = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("auto_create_task_button")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Run: Add Task")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.runAutomation(
                            command = AutomationCommandId.SAVE_MEMORY,
                            arguments = mapOf("content" to quickTaskTitle, "category" to "Note"),
                            onNavigateRoute = onNavigateRoute
                        )
                        if (quickTaskTitle.isNotBlank()) quickTaskTitle = ""
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("auto_save_memory_button")
                ) {
                    Text("Run: Save Memory")
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        viewModel.runAutomation(
                            command = AutomationCommandId.SUMMARIZE_CONVERSATION,
                            onNavigateRoute = onNavigateRoute
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Summarize Chat")
                }
                OutlinedButton(
                    onClick = {
                        viewModel.runAutomation(
                            command = AutomationCommandId.TOGGLE_MEMORY,
                            onNavigateRoute = onNavigateRoute
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Toggle Memory")
                }
            }

            OutlinedButton(
                onClick = {
                    viewModel.runAutomation(
                        command = AutomationCommandId.CLEAR_CONVERSATION,
                        onNavigateRoute = onNavigateRoute
                    )
                },
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("auto_clear_chat_gated_button")
            ) {
                Text("Clear Active Chat (Requires Confirmation)", color = MaterialTheme.colorScheme.error)
            }
        }

        JarvisHudCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Execution Audit Log (${uiState.automationLog.size})", style = MaterialTheme.typography.titleMedium)
                if (uiState.automationLog.isNotEmpty()) {
                    TextButton(onClick = viewModel::clearAutomationLog) { Text("Clear Log") }
                }
            }
            if (uiState.automationLog.isEmpty()) {
                Text(
                    "No automation commands run in this session yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                uiState.automationLog.forEach { entry ->
                    val statusColor = when (entry.status) {
                        AutomationExecutionStatus.SUCCESS -> palette.successGreen
                        AutomationExecutionStatus.NEEDS_CONFIRMATION -> palette.warningAmber
                        AutomationExecutionStatus.BLOCKED_PERMISSION,
                        AutomationExecutionStatus.VALIDATION_ERROR,
                        AutomationExecutionStatus.FAILED -> MaterialTheme.colorScheme.error
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.deepSpace.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(entry.command.displayName, style = MaterialTheme.typography.labelLarge, color = statusColor)
                                Text(dateFmt.format(Date(entry.timestampMillis)), style = MaterialTheme.typography.labelSmall)
                            }
                            Text(entry.detail, style = MaterialTheme.typography.bodySmall)
                            Text("Origin: ${entry.origin} · Status: ${entry.status.name}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

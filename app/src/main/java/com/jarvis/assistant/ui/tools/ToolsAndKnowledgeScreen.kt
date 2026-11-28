package com.jarvis.assistant.ui.tools

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddTask
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.domain.model.TaskPriority
import com.jarvis.assistant.domain.model.WebSearchProvider
import com.jarvis.assistant.ui.components.JarvisChipSelector
import com.jarvis.assistant.ui.components.JarvisHudCard
import com.jarvis.assistant.ui.components.JarvisSectionHeader
import com.jarvis.assistant.ui.components.JarvisSettingsScaffold
import com.jarvis.assistant.ui.dashboard.AdvancedAssistantUiState
import com.jarvis.assistant.ui.dashboard.AdvancedAssistantViewModel
import com.jarvis.assistant.ui.theme.JarvisPalette

@Composable
fun ToolsAndKnowledgeScreen(
    viewModel: AdvancedAssistantViewModel,
    initialTab: Int = 0,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val palette = JarvisPalette.colors
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

    LaunchedEffect(uiState.statusNotice) {
        uiState.statusNotice?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.consumeNotice()
        }
    }

    JarvisSettingsScaffold(
        title = "Knowledge & Document Tools",
        subtitle = "Optional Live Web Search · SAF Plain-Text Document Assistant",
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
                text = { Text("Web Search") },
                modifier = Modifier.testTag("tab_web_search")
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Documents (${uiState.savedDocuments.size})") },
                modifier = Modifier.testTag("tab_documents")
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp)
        ) {
            if (selectedTab == 0) {
                WebSearchTabContent(viewModel = viewModel, uiState = uiState)
            } else {
                DocumentsTabContent(viewModel = viewModel, uiState = uiState)
            }
        }
    }
}

@Composable
private fun WebSearchTabContent(
    viewModel: AdvancedAssistantViewModel,
    uiState: AdvancedAssistantUiState
) {
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    var queryInput by remember { mutableStateOf("") }
    var showCredentialsDialog by remember { mutableStateOf(false) }

    if (showCredentialsDialog) {
        var googleKey by remember { mutableStateOf("") }
        var googleCx by remember { mutableStateOf("") }
        var serperKey by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCredentialsDialog = false },
            title = { Text("Encrypted Search Credentials") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Stored locally using Android Keystore AES-256-GCM encryption. Wikipedia Open Reference requires no API key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = googleKey,
                        onValueChange = { googleKey = it },
                        label = { Text("Google Custom Search API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = googleCx,
                        onValueChange = { googleCx = it },
                        label = { Text("Google Search Engine ID (cx)") },
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.saveGoogleSearchCredentials(googleKey, googleCx) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save Google Search Keys") }

                    OutlinedTextField(
                        value = serperKey,
                        onValueChange = { serperKey = it },
                        label = { Text("Serper.dev API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    Button(
                        onClick = { viewModel.saveSerperKey(serperKey) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Save Serper Key") }

                    TextButton(
                        onClick = { viewModel.clearSearchCredentials() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Clear All Search Credentials", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCredentialsDialog = false }) { Text("Done") }
            }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader(
                title = "Live Web Search",
                icon = Icons.Outlined.Search,
                badgeText = uiState.preferences.webSearchProvider.displayName,
                badgeColor = palette.neonCyan
            )
            JarvisChipSelector(
                label = "Search Provider",
                options = WebSearchProvider.entries,
                selected = uiState.preferences.webSearchProvider,
                optionLabel = { it.displayName },
                onSelect = viewModel::setWebSearchProvider
            )

            val meta = uiState.webSearchMeta
            Text(
                text = "Credentials Status: Wikipedia (Open, ready) · Google CSE (${if (meta.hasGoogleSearchKey && meta.hasGoogleCx) "Configured" else "Not configured"}) · Serper (${if (meta.hasSerperKey) "Configured" else "Not configured"})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedButton(
                onClick = { showCredentialsDialog = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("configure_search_credentials_button")
            ) {
                Icon(Icons.Outlined.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Configure Encrypted Search Keys")
            }

            OutlinedTextField(
                value = queryInput,
                onValueChange = { queryInput = it },
                label = { Text("Search query") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("web_search_query_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { viewModel.searchWeb(queryInput, alsoSynthesize = false) },
                    enabled = !uiState.isSearchingWeb && queryInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.neonCyan, contentColor = MaterialTheme.colorScheme.onPrimary),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("run_web_search_button")
                ) {
                    if (uiState.isSearchingWeb) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Search Live")
                    }
                }
                OutlinedButton(
                    onClick = { viewModel.searchWeb(queryInput, alsoSynthesize = true) },
                    enabled = !uiState.isSearchingWeb && queryInput.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_and_synthesize_button")
                ) {
                    Text("Search + AI")
                }
            }
        }

        uiState.webSearchError?.let { err ->
            JarvisHudCard {
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        uiState.webSearchResponse?.let { resp ->
            if (resp.aiSynthesis != null) {
                JarvisHudCard(accentBorder = true) {
                    JarvisSectionHeader(
                        title = "AI Synthesis (Separated from Sources)",
                        icon = Icons.Outlined.AutoAwesome
                    )
                    Text(resp.aiSynthesis, style = MaterialTheme.typography.bodyMedium)
                }
            } else if (resp.results.isNotEmpty()) {
                OutlinedButton(
                    onClick = viewModel::synthesizeCurrentSearch,
                    enabled = !uiState.isSynthesizingWeb,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("synthesize_search_results_button")
                ) {
                    if (uiState.isSynthesizingWeb) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Synthesize Retrieved Results with Gemini")
                }
            }

            JarvisHudCard {
                Text(
                    text = "Retrieved Sources (${resp.results.size}) · ${resp.providerUsed.displayName}",
                    style = MaterialTheme.typography.titleMedium
                )
                if (resp.results.isEmpty()) {
                    Text("No results returned for \"${resp.query}\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    resp.results.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = palette.deepSpace.copy(alpha = 0.72f),
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                                    }
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = palette.neonCyan,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        Icons.Outlined.OpenInBrowser,
                                        contentDescription = "Open source URL",
                                        tint = palette.neonCyan,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Text(item.sourceDomain, style = MaterialTheme.typography.labelSmall, color = palette.warningAmber)
                                if (item.snippet.isNotBlank()) {
                                    Text(item.snippet, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    text = item.url,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DocumentsTabContent(
    viewModel: AdvancedAssistantViewModel,
    uiState: AdvancedAssistantUiState
) {
    val palette = JarvisPalette.colors
    val context = LocalContext.current
    var docQuestion by remember { mutableStateOf("") }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importDocument(context, it) }
    }

    val exportReportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        uri?.let { viewModel.exportDocumentAnalysisToUri(context, it) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        JarvisHudCard(accentBorder = true) {
            JarvisSectionHeader(
                title = "SAF Document Assistant",
                icon = Icons.Outlined.Description
            )
            Text(
                text = "Select files securely via Android Storage Access Framework (no broad storage permission required). Supports UTF-8 plain text formats (.txt, .md, .csv, .json, .xml, .log, .kt, .java, .py, .html) up to 256 KB.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = { openDocLauncher.launch(arrayOf("text/*", "application/json", "application/xml", "*/*")) },
                colors = ButtonDefaults.buttonColors(containerColor = palette.neonCyan, contentColor = MaterialTheme.colorScheme.onPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pick_document_button")
            ) {
                Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Select Document via SAF")
            }
        }

        uiState.documentError?.let { err ->
            JarvisHudCard {
                Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }

        uiState.activeDocument?.let { loaded ->
            JarvisHudCard {
                Text(loaded.document.displayName, style = MaterialTheme.typography.titleMedium, color = palette.neonCyan)
                Text(
                    text = "${loaded.document.mimeType} · ${loaded.document.characterCount} chars" +
                        if (loaded.truncated) " (Truncated at 256 KB)" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.deepSpace,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = loaded.fullText.take(600) + if (loaded.fullText.length > 600) "\n..." else "",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = viewModel::summarizeActiveDocument,
                        enabled = !uiState.isAnalyzingDocument,
                        modifier = Modifier.testTag("summarize_document_button")
                    ) {
                        Text("Summarize")
                    }
                    OutlinedButton(
                        onClick = viewModel::extractActiveDocumentKeyPoints,
                        enabled = !uiState.isAnalyzingDocument,
                        modifier = Modifier.testTag("extract_document_button")
                    ) {
                        Text("Extract Key Points")
                    }
                }

                OutlinedTextField(
                    value = docQuestion,
                    onValueChange = { docQuestion = it },
                    label = { Text("Ask a question about this document") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("document_question_input")
                )
                OutlinedButton(
                    onClick = { viewModel.askAboutActiveDocument(docQuestion) },
                    enabled = !uiState.isAnalyzingDocument && docQuestion.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ask_document_button")
                ) {
                    if (uiState.isAnalyzingDocument) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text("Ask Gemini About Document")
                }

                uiState.documentAnalysisOutput?.let { output ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.deepSpace,
                        border = BorderStroke(1.dp, palette.borderCyan),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("AI Document Analysis", style = MaterialTheme.typography.labelLarge, color = palette.neonCyan)
                            Text(output, style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { exportReportLauncher.launch("${loaded.document.displayName}_analysis.md") },
                                    modifier = Modifier.testTag("export_document_analysis_button")
                                ) {
                                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Export Markdown")
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.createTask(
                                            title = "Review insights: ${loaded.document.displayName}",
                                            description = output.take(350),
                                            priority = TaskPriority.MEDIUM,
                                            category = "Documents",
                                            dueAtMillis = null
                                        )
                                    }
                                ) {
                                    Icon(Icons.Outlined.AddTask, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Create Task")
                                }
                            }
                        }
                    }
                }
            }
        }

        JarvisHudCard {
            Text("Recent Documents (${uiState.savedDocuments.size})", style = MaterialTheme.typography.titleMedium)
            if (uiState.savedDocuments.isEmpty()) {
                Text("No imported documents yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                uiState.savedDocuments.forEach { doc ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = palette.deepSpace.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, palette.borderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.openSavedDocument(context, doc) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.displayName, style = MaterialTheme.typography.titleSmall)
                                Text("${doc.mimeType} · ${doc.characterCount} chars", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(
                                onClick = { viewModel.deleteSavedDocument(doc.id) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove saved document", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }
}

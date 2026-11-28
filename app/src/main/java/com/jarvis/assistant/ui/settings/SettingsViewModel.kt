package com.jarvis.assistant.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.data.repository.SensitiveMemoryConsentRequiredException
import com.jarvis.assistant.domain.model.AccentColorOption
import com.jarvis.assistant.domain.model.AiLanguagePreference
import com.jarvis.assistant.domain.model.AppLanguage
import com.jarvis.assistant.domain.model.ChatBubbleStyle
import com.jarvis.assistant.domain.model.CommunicationTone
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.DefaultScreen
import com.jarvis.assistant.domain.model.DetailPreference
import com.jarvis.assistant.domain.model.FontSizeOption
import com.jarvis.assistant.domain.model.HumorLevel
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.domain.model.PersonalityPreset
import com.jarvis.assistant.domain.model.PreferredInteractionMode
import com.jarvis.assistant.domain.model.ReasoningEffort
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.ResponseSpeed
import com.jarvis.assistant.domain.model.ResponseStyle
import com.jarvis.assistant.domain.model.StartupBehavior
import com.jarvis.assistant.domain.model.ThemeMode
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.MemoryRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PendingSensitiveMemory(
    val editId: String? = null,
    val category: String,
    val content: String
)

data class ConversationSummaryPreview(
    val conversationId: String,
    val title: String,
    val summary: String
)

data class SettingsDashboardUiState(
    val preferences: JarvisPreferences = JarvisPreferences(),
    val hasApiKey: Boolean = false,
    val conversations: List<Conversation> = emptyList(),
    val activeConversationId: String? = null,
    val conversationSearchQuery: String = "",
    val selectedFolderFilter: String = "All",
    val fullTextMatchedConversations: List<Conversation>? = null,
    val memoryItems: List<MemoryItem> = emptyList(),
    val memorySearchQuery: String = "",
    val pendingSensitiveMemory: PendingSensitiveMemory? = null,
    val activeSummaryPreview: ConversationSummaryPreview? = null,
    val isSummarizingConversation: Boolean = false,
    val feedbackMessage: String? = null
) {
    val availableFolders: List<String>
        get() {
            val base = linkedSetOf("All", "General", "Work", "Research")
            conversations.map { it.folderName.ifBlank { "General" } }.forEach { base.add(it) }
            return base.toList()
        }

    val filteredConversations: List<Conversation>
        get() {
            val baseList = if (conversationSearchQuery.isBlank()) {
                conversations
            } else {
                fullTextMatchedConversations ?: run {
                    val q = conversationSearchQuery.trim()
                    conversations.filter {
                        it.title.contains(q, ignoreCase = true) ||
                            it.summary.contains(q, ignoreCase = true) ||
                            it.folderName.contains(q, ignoreCase = true)
                    }
                }
            }
            val folderFiltered = if (selectedFolderFilter == "All") {
                baseList
            } else {
                baseList.filter { it.folderName.equals(selectedFolderFilter, ignoreCase = true) }
            }
            return folderFiltered.sortedWith(
                compareByDescending<Conversation> { it.isPinned }.thenByDescending { it.updatedAtMillis }
            )
        }

    val filteredMemoryItems: List<MemoryItem>
        get() = if (memorySearchQuery.isBlank()) {
            memoryItems
        } else {
            val q = memorySearchQuery.trim()
            memoryItems.filter {
                it.content.contains(q, ignoreCase = true) ||
                    it.category.contains(q, ignoreCase = true)
            }
        }
}

class SettingsViewModel(
    private val preferencesRepository: UserPreferencesRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val chatRepository: ChatRepository,
    private val memoryRepository: MemoryRepository
) : ViewModel() {

    private data class SettingsLocalState(
        val conversationSearchQuery: String = "",
        val selectedFolderFilter: String = "All",
        val fullTextMatchedConversations: List<Conversation>? = null,
        val memorySearchQuery: String = "",
        val pendingSensitiveMemory: PendingSensitiveMemory? = null,
        val activeSummaryPreview: ConversationSummaryPreview? = null,
        val isSummarizingConversation: Boolean = false,
        val feedbackMessage: String? = null
    )

    private val localState = MutableStateFlow(SettingsLocalState())

    val uiState: StateFlow<SettingsDashboardUiState> = combine(
        preferencesRepository.preferences,
        apiKeyRepository.hasApiKey,
        chatRepository.conversations,
        chatRepository.activeConversationId,
        memoryRepository.memoryItems,
        localState
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val local = values[5] as SettingsLocalState
        @Suppress("UNCHECKED_CAST")
        SettingsDashboardUiState(
            preferences = values[0] as JarvisPreferences,
            hasApiKey = values[1] as Boolean,
            conversations = values[2] as List<Conversation>,
            activeConversationId = values[3] as String?,
            conversationSearchQuery = local.conversationSearchQuery,
            selectedFolderFilter = local.selectedFolderFilter,
            fullTextMatchedConversations = local.fullTextMatchedConversations,
            memoryItems = values[4] as List<MemoryItem>,
            memorySearchQuery = local.memorySearchQuery,
            pendingSensitiveMemory = local.pendingSensitiveMemory,
            activeSummaryPreview = local.activeSummaryPreview,
            isSummarizingConversation = local.isSummarizingConversation,
            feedbackMessage = local.feedbackMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsDashboardUiState()
    )

    fun updatePreferences(transform: (JarvisPreferences) -> JarvisPreferences) {
        viewModelScope.launch {
            preferencesRepository.update(transform)
        }
    }

    fun updateAssistantName(value: String) = updatePreferences { it.copy(assistantName = value) }
    fun updateUserName(value: String) = updatePreferences { it.copy(userName = value) }
    fun updateWelcomeMessage(value: String) = updatePreferences { it.copy(welcomeMessage = value) }
    fun setDefaultScreen(screen: DefaultScreen) = updatePreferences { it.copy(defaultScreen = screen) }
    fun setStartupBehavior(behavior: StartupBehavior) = updatePreferences { it.copy(startupBehavior = behavior) }
    fun setAppLanguage(lang: AppLanguage) = updatePreferences { it.copy(appLanguage = lang) }
    fun setAiLanguage(lang: AiLanguagePreference) = updatePreferences { it.copy(defaultAiLanguage = lang) }
    fun setCustomAiLanguage(lang: String) = updatePreferences { it.copy(customPreferredLanguage = lang) }
    fun setModel(modelId: String) = updatePreferences { it.copy(selectedModelId = modelId) }
    fun setResponseSpeed(speed: ResponseSpeed) = updatePreferences { it.copy(responseSpeed = speed) }
    fun setResponseLength(length: ResponseLength) = updatePreferences { it.copy(responseLength = length) }
    fun setResponseStyle(style: ResponseStyle) = updatePreferences { it.copy(responseStyle = style) }
    fun setReasoningEffort(effort: ReasoningEffort) = updatePreferences { it.copy(reasoningEffort = effort) }
    fun setAutoDetectInputLanguage(enabled: Boolean) = updatePreferences { it.copy(autoDetectInputLanguage = enabled) }
    fun setPreferredInteractionMode(mode: PreferredInteractionMode) =
        updatePreferences { it.copy(preferredInteractionMode = mode) }

    fun setPersonalityPreset(preset: PersonalityPreset) = updatePreferences { it.copy(personalityPreset = preset) }
    fun setCommunicationTone(tone: CommunicationTone) = updatePreferences { it.copy(communicationTone = tone) }
    fun setHumorLevel(humor: HumorLevel) = updatePreferences { it.copy(humorLevel = humor) }
    fun setDetailPreference(detail: DetailPreference) = updatePreferences { it.copy(detailPreference = detail) }
    fun setThemeMode(mode: ThemeMode) = updatePreferences { it.copy(themeMode = mode) }
    fun setAccentColor(accent: AccentColorOption) = updatePreferences { it.copy(accentColor = accent) }
    fun setFontSize(fontSize: FontSizeOption) = updatePreferences { it.copy(fontSizeOption = fontSize) }
    fun setBubbleStyle(style: ChatBubbleStyle) = updatePreferences { it.copy(chatBubbleStyle = style) }

    fun setConversationSearchQuery(query: String) {
        localState.update { it.copy(conversationSearchQuery = query) }
        if (query.isBlank()) {
            localState.update { it.copy(fullTextMatchedConversations = null) }
            return
        }
        viewModelScope.launch {
            val matched = chatRepository.searchConversations(query)
            if (localState.value.conversationSearchQuery == query) {
                localState.update { it.copy(fullTextMatchedConversations = matched) }
            }
        }
    }

    fun setFolderFilter(folder: String) {
        localState.update { it.copy(selectedFolderFilter = folder) }
    }

    fun createNewConversation(folderName: String = "General", onCreated: () -> Unit = {}) {
        viewModelScope.launch {
            chatRepository.createNewConversation(folderName = folderName)
            postFeedback("New conversation created")
            onCreated()
        }
    }

    fun selectConversation(id: String, onSelected: () -> Unit = {}) {
        viewModelScope.launch {
            chatRepository.selectConversation(id)
            onSelected()
        }
    }

    fun renameConversation(id: String, newTitle: String) {
        viewModelScope.launch {
            chatRepository.renameConversation(id, newTitle)
            postFeedback("Conversation renamed")
        }
    }

    fun togglePinConversation(id: String, currentlyPinned: Boolean) {
        viewModelScope.launch {
            chatRepository.setConversationPinned(id, !currentlyPinned)
            postFeedback(if (!currentlyPinned) "Conversation pinned" else "Conversation unpinned")
        }
    }

    fun moveConversationToFolder(id: String, folderName: String) {
        viewModelScope.launch {
            val cleanFolder = folderName.trim().ifEmpty { "General" }
            chatRepository.moveConversationToFolder(id, cleanFolder)
            postFeedback("Moved to $cleanFolder")
        }
    }

    fun summarizeConversation(conv: Conversation) {
        if (localState.value.isSummarizingConversation) return
        viewModelScope.launch {
            localState.update { it.copy(isSummarizingConversation = true) }
            chatRepository.generateConversationSummary(conv.id).fold(
                onSuccess = { summary ->
                    localState.update {
                        it.copy(
                            isSummarizingConversation = false,
                            activeSummaryPreview = ConversationSummaryPreview(
                                conversationId = conv.id,
                                title = conv.title,
                                summary = summary
                            )
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(
                            isSummarizingConversation = false,
                            feedbackMessage = err.message ?: "Unable to summarize conversation"
                        )
                    }
                }
            )
        }
    }

    fun dismissSummaryPreview() {
        localState.update { it.copy(activeSummaryPreview = null) }
    }

    fun deleteConversation(id: String) {
        viewModelScope.launch {
            chatRepository.deleteConversation(id)
            postFeedback("Conversation deleted")
        }
    }

    fun clearAllConversations() {
        viewModelScope.launch {
            chatRepository.clearAllConversations()
            postFeedback("All conversations cleared")
        }
    }

    fun setMemorySearchQuery(query: String) {
        localState.update { it.copy(memorySearchQuery = query) }
    }

    fun addMemoryItem(category: String, content: String, sensitiveApproved: Boolean = false) {
        viewModelScope.launch {
            memoryRepository.addMemoryItem(category, content, sensitiveApproved = sensitiveApproved).fold(
                onSuccess = { postFeedback("Saved to personal memory") },
                onFailure = { e ->
                    if (e is SensitiveMemoryConsentRequiredException) {
                        localState.update {
                            it.copy(
                                pendingSensitiveMemory = PendingSensitiveMemory(
                                    editId = null,
                                    category = category,
                                    content = content
                                )
                            )
                        }
                    } else {
                        postFeedback(e.message ?: "Unable to save memory")
                    }
                }
            )
        }
    }

    fun updateMemoryItem(id: String, category: String, content: String, sensitiveApproved: Boolean = false) {
        viewModelScope.launch {
            memoryRepository.updateMemoryItem(id, category, content, sensitiveApproved = sensitiveApproved).fold(
                onSuccess = { postFeedback("Memory item updated") },
                onFailure = { e ->
                    if (e is SensitiveMemoryConsentRequiredException) {
                        localState.update {
                            it.copy(
                                pendingSensitiveMemory = PendingSensitiveMemory(
                                    editId = id,
                                    category = category,
                                    content = content
                                )
                            )
                        }
                    } else {
                        postFeedback(e.message ?: "Unable to update memory")
                    }
                }
            )
        }
    }

    fun confirmSensitiveMemory() {
        val pending = localState.value.pendingSensitiveMemory ?: return
        localState.update { it.copy(pendingSensitiveMemory = null) }
        if (pending.editId == null) {
            addMemoryItem(pending.category, pending.content, sensitiveApproved = true)
        } else {
            updateMemoryItem(pending.editId, pending.category, pending.content, sensitiveApproved = true)
        }
    }

    fun dismissSensitiveMemory() {
        localState.update { it.copy(pendingSensitiveMemory = null) }
    }

    fun deleteMemoryItem(id: String) {
        viewModelScope.launch {
            memoryRepository.deleteMemoryItem(id)
            postFeedback("Memory item removed")
        }
    }

    fun clearAllMemory() {
        viewModelScope.launch {
            memoryRepository.clearAllMemory()
            postFeedback("All personal memory cleared")
        }
    }

    fun exportMemoryToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = memoryRepository.exportMemoryJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output file")
                }
            }
            postFeedback(
                if (result.isSuccess) "Personal memory exported"
                else "Memory export failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    fun importMemoryFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader().readText()
                    } ?: error("Unable to read file")
                    memoryRepository.importMemoryJson(json).getOrThrow()
                }
            }
            postFeedback(
                result.fold(
                    onSuccess = { count -> "Imported $count memory item(s)" },
                    onFailure = { e -> "Memory import failed: ${e.message}" }
                )
            )
        }
    }

    fun clearSensitiveData() {
        viewModelScope.launch {
            apiKeyRepository.deleteAllKeys()
            chatRepository.clearAllConversations()
            memoryRepository.clearAllMemory()
            postFeedback("API keys, chat history, and personal memory erased")
        }
    }

    fun wipeAllApiKeys() {
        viewModelScope.launch {
            apiKeyRepository.deleteAllKeys()
            postFeedback("All stored API keys deleted")
        }
    }

    fun resetAllPreferences() {
        viewModelScope.launch {
            preferencesRepository.resetToDefaults()
            postFeedback("Preferences reset to defaults")
        }
    }

    fun exportSettingsToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = preferencesRepository.exportPreferencesJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output file")
                }
            }
            postFeedback(
                if (result.isSuccess) "Settings exported (API keys excluded)"
                else "Export failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    fun importSettingsFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader().readText()
                    } ?: error("Unable to read file")
                    preferencesRepository.importPreferencesJson(json).getOrThrow()
                }
            }
            postFeedback(
                if (result.isSuccess) "Settings imported successfully"
                else "Import failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    fun exportChatHistoryToUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = chatRepository.exportAllConversationsJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output file")
                }
            }
            postFeedback(
                if (result.isSuccess) "Chat history backup saved"
                else "Backup failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    fun exportSingleConversationToUri(context: Context, conversationId: String, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val markdown = chatRepository.exportConversationAsMarkdown(conversationId)
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(markdown.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output file")
                }
            }
            postFeedback(
                if (result.isSuccess) "Conversation exported as Markdown"
                else "Export failed: ${result.exceptionOrNull()?.message}"
            )
        }
    }

    fun importChatHistoryFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader().readText()
                    } ?: error("Unable to read file")
                    chatRepository.importConversationsJson(json).getOrThrow()
                }
            }
            postFeedback(
                result.fold(
                    onSuccess = { count -> "Restored $count conversation(s)" },
                    onFailure = { e -> "Restore failed: ${e.message}" }
                )
            )
        }
    }

    fun postFeedback(message: String) {
        localState.update { it.copy(feedbackMessage = message) }
    }

    fun consumeFeedback() {
        localState.update { it.copy(feedbackMessage = null) }
    }

    class Factory(
        private val preferencesRepository: UserPreferencesRepository,
        private val apiKeyRepository: ApiKeyRepository,
        private val chatRepository: ChatRepository,
        private val memoryRepository: MemoryRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(
                preferencesRepository,
                apiKeyRepository,
                chatRepository,
                memoryRepository
            ) as T
        }
    }
}

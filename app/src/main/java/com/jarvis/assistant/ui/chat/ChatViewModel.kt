package com.jarvis.assistant.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.AssistantStatus
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.domain.util.LanguageDetector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ChatViewModel(
    private val chatRepository: ChatRepository,
    private val apiKeyRepository: ApiKeyRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private data class LocalInteractionState(
        val inputText: String = "",
        val isLoading: Boolean = false,
        val activeError: ApiError? = null,
        val showClearConfirmation: Boolean = false,
        val editingMessageId: String? = null,
        val editingDraft: String = "",
        val editingIsUserMessage: Boolean = false,
        val activeConversationSummary: String = "",
        val isSummarizing: Boolean = false,
        val showSummaryDialog: Boolean = false,
        val detectedInputLanguageLabel: String = "",
        val feedbackMessage: String? = null
    )

    private val localState = MutableStateFlow(LocalInteractionState())

    init {
        viewModelScope.launch {
            chatRepository.initializeSession()
        }
    }

    val uiState: StateFlow<ChatUiState> = combine(
        chatRepository.messages,
        chatRepository.streamingPartialReply,
        apiKeyRepository.hasApiKey,
        preferencesRepository.preferences,
        localState
    ) { messages, streamingPartial, hasApiKey, prefs, local ->
        val status = when {
            !prefs.aiAssistantEnabled -> AssistantStatus.DISABLED
            local.isLoading || local.isSummarizing -> AssistantStatus.THINKING
            !hasApiKey -> AssistantStatus.IDLE_NO_KEY
            local.activeError != null -> AssistantStatus.ERROR
            else -> AssistantStatus.READY
        }
        ChatUiState(
            messages = messages,
            streamingPartialReply = streamingPartial,
            inputText = local.inputText,
            isLoading = local.isLoading,
            hasApiKey = hasApiKey,
            status = status,
            activeError = local.activeError,
            showClearConfirmation = local.showClearConfirmation,
            preferences = prefs,
            editingMessageId = local.editingMessageId,
            editingDraft = local.editingDraft,
            editingIsUserMessage = local.editingIsUserMessage,
            activeConversationSummary = local.activeConversationSummary,
            isSummarizing = local.isSummarizing,
            showSummaryDialog = local.showSummaryDialog,
            detectedInputLanguageLabel = local.detectedInputLanguageLabel,
            feedbackMessage = local.feedbackMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ChatUiState()
    )

    fun onInputChanged(newText: String) {
        val detected = if (newText.trim().length >= 3) {
            LanguageDetector.detect(newText).displayName
        } else {
            ""
        }
        localState.update { state ->
            val clearedEmptyError = if (state.activeError is ApiError.EmptyMessage) {
                null
            } else {
                state.activeError
            }
            state.copy(
                inputText = newText,
                activeError = clearedEmptyError,
                detectedInputLanguageLabel = detected
            )
        }
    }

    fun sendMessage(overrideText: String? = null) {
        if (localState.value.isLoading) return

        val candidate = (overrideText ?: localState.value.inputText).trim()
        if (candidate.isEmpty()) {
            localState.update { it.copy(activeError = ApiError.EmptyMessage) }
            return
        }

        localState.update {
            it.copy(
                inputText = if (overrideText == null) "" else it.inputText,
                isLoading = true,
                activeError = null,
                detectedInputLanguageLabel = ""
            )
        }

        viewModelScope.launch {
            val result = chatRepository.sendMessage(candidate)
            handleChatResult(result)
        }
    }

    fun stopGeneration() {
        chatRepository.stopActiveGeneration()
        localState.update { it.copy(isLoading = false) }
    }

    fun retryLastMessage() {
        if (localState.value.isLoading) return

        localState.update { it.copy(isLoading = true, activeError = null) }
        viewModelScope.launch {
            val result = chatRepository.retryLastMessage()
            handleChatResult(result)
        }
    }

    fun regenerateLastResponse() {
        if (localState.value.isLoading) return

        localState.update { it.copy(isLoading = true, activeError = null) }
        viewModelScope.launch {
            val result = chatRepository.regenerateLastResponse()
            handleChatResult(result)
        }
    }

    fun startEditingMessage(message: ChatMessage) {
        localState.update {
            it.copy(
                editingMessageId = message.id,
                editingDraft = message.content,
                editingIsUserMessage = message.role == MessageRole.USER
            )
        }
    }

    fun updateEditingDraft(draft: String) {
        localState.update { it.copy(editingDraft = draft) }
    }

    fun cancelEditingMessage() {
        localState.update {
            it.copy(editingMessageId = null, editingDraft = "", editingIsUserMessage = false)
        }
    }

    fun confirmEditMessage(regenerateIfUser: Boolean) {
        val messageId = localState.value.editingMessageId ?: return
        val draft = localState.value.editingDraft.trim()
        if (draft.isEmpty()) return
        val shouldRegen = regenerateIfUser && localState.value.editingIsUserMessage

        localState.update {
            it.copy(
                editingMessageId = null,
                editingDraft = "",
                editingIsUserMessage = false,
                isLoading = shouldRegen,
                activeError = null
            )
        }
        viewModelScope.launch {
            val result = chatRepository.editMessage(
                messageId = messageId,
                newContent = draft,
                regenerateIfUserMessage = shouldRegen
            )
            if (shouldRegen) {
                handleChatResult(result)
            } else {
                localState.update { it.copy(feedbackMessage = "Message updated") }
            }
        }
    }

    fun summarizeActiveConversation() {
        val convId = chatRepository.activeConversationId.value ?: return
        if (localState.value.isSummarizing) return
        viewModelScope.launch {
            localState.update { it.copy(isSummarizing = true) }
            val result = chatRepository.generateConversationSummary(convId)
            result.fold(
                onSuccess = { summary ->
                    localState.update {
                        it.copy(
                            isSummarizing = false,
                            activeConversationSummary = summary,
                            showSummaryDialog = true
                        )
                    }
                },
                onFailure = { err ->
                    localState.update {
                        it.copy(
                            isSummarizing = false,
                            feedbackMessage = err.message ?: "Unable to summarize conversation"
                        )
                    }
                }
            )
        }
    }

    fun openStoredSummaryDialog() {
        val convId = chatRepository.activeConversationId.value ?: return
        viewModelScope.launch {
            val existing = chatRepository.getConversationSummary(convId)
            localState.update {
                it.copy(
                    activeConversationSummary = existing,
                    showSummaryDialog = true
                )
            }
        }
    }

    fun dismissSummaryDialog() {
        localState.update { it.copy(showSummaryDialog = false) }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            chatRepository.deleteMessage(messageId)
        }
    }

    fun createNewConversation() {
        if (localState.value.isLoading) return
        viewModelScope.launch {
            chatRepository.createNewConversation()
            localState.update { it.copy(activeError = null, activeConversationSummary = "") }
        }
    }

    private fun handleChatResult(result: ChatResult) {
        when (result) {
            is ChatResult.Success -> {
                localState.update { it.copy(isLoading = false, activeError = null) }
            }
            is ChatResult.Failure -> {
                localState.update { it.copy(isLoading = false, activeError = result.error) }
            }
        }
    }

    fun requestClearConversation(prefs: JarvisPreferences = uiState.value.preferences) {
        if (chatRepository.messages.value.isEmpty() && localState.value.activeError == null) return
        if (!prefs.confirmBeforeClearingChat) {
            confirmClearConversation()
        } else {
            localState.update { it.copy(showClearConfirmation = true) }
        }
    }

    fun dismissClearConfirmation() {
        localState.update { it.copy(showClearConfirmation = false) }
    }

    fun confirmClearConversation() {
        viewModelScope.launch {
            chatRepository.clearCurrentConversation()
            localState.update {
                it.copy(
                    showClearConfirmation = false,
                    activeError = null,
                    activeConversationSummary = ""
                )
            }
        }
    }

    fun dismissError() {
        localState.update { it.copy(activeError = null) }
    }

    fun consumeFeedback() {
        localState.update { it.copy(feedbackMessage = null) }
    }

    class Factory(
        private val chatRepository: ChatRepository,
        private val apiKeyRepository: ApiKeyRepository,
        private val preferencesRepository: UserPreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatViewModel(chatRepository, apiKeyRepository, preferencesRepository) as T
        }
    }
}

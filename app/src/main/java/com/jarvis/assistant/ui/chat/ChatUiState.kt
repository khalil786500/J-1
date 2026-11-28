package com.jarvis.assistant.ui.chat

import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.AssistantStatus
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.JarvisPreferences

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val streamingPartialReply: String? = null,
    val inputText: String = "",
    val isLoading: Boolean = false,
    val hasApiKey: Boolean = false,
    val status: AssistantStatus = AssistantStatus.IDLE_NO_KEY,
    val activeError: ApiError? = null,
    val showClearConfirmation: Boolean = false,
    val preferences: JarvisPreferences = JarvisPreferences(),
    val editingMessageId: String? = null,
    val editingDraft: String = "",
    val editingIsUserMessage: Boolean = false,
    val activeConversationSummary: String = "",
    val isSummarizing: Boolean = false,
    val showSummaryDialog: Boolean = false,
    val detectedInputLanguageLabel: String = "",
    val feedbackMessage: String? = null
) {
    val canSend: Boolean
        get() = inputText.trim().isNotEmpty() && !isLoading && preferences.aiAssistantEnabled
}

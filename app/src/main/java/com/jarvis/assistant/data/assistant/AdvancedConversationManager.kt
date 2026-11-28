package com.jarvis.assistant.data.assistant

import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.Conversation
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.repository.ChatRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.domain.util.DetectedLanguageInfo
import com.jarvis.assistant.domain.util.LanguageDetector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class AdvancedConversationManager(
    private val chatRepository: ChatRepository,
    private val preferencesRepository: UserPreferencesRepository
) {
    val conversations: Flow<List<Conversation>> = chatRepository.conversations
    val activeConversationId: StateFlow<String?> = chatRepository.activeConversationId

    fun detectInputLanguage(text: String): DetectedLanguageInfo = LanguageDetector.detect(text)

    suspend fun summarizeActiveConversation(): Result<String> {
        val convId = chatRepository.activeConversationId.value
            ?: return Result.failure(IllegalStateException("No active conversation selected."))
        return chatRepository.generateConversationSummary(convId)
    }

    suspend fun getActiveConversationSummary(): String {
        val convId = chatRepository.activeConversationId.value ?: return ""
        return chatRepository.getConversationSummary(convId)
    }

    suspend fun editUserMessageAndRegenerate(messageId: String, updatedText: String): ChatResult {
        return chatRepository.editMessage(
            messageId = messageId,
            newContent = updatedText,
            regenerateIfUserMessage = true
        )
    }

    suspend fun editMessageOnly(messageId: String, updatedText: String): ChatResult {
        return chatRepository.editMessage(
            messageId = messageId,
            newContent = updatedText,
            regenerateIfUserMessage = false
        )
    }

    suspend fun setResponseLength(length: ResponseLength) {
        preferencesRepository.update { it.copy(responseLength = length) }
    }
}

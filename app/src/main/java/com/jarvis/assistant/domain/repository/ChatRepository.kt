package com.jarvis.assistant.domain.repository

import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.ChatResult
import com.jarvis.assistant.domain.model.Conversation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface ChatRepository {
    val conversations: Flow<List<Conversation>>
    val activeConversationId: StateFlow<String?>
    val messages: StateFlow<List<ChatMessage>>
    val streamingPartialReply: StateFlow<String?>

    suspend fun initializeSession()
    suspend fun createNewConversation(title: String = "New Session", folderName: String = "General"): String
    suspend fun selectConversation(conversationId: String)
    suspend fun renameConversation(conversationId: String, newTitle: String)
    suspend fun setConversationPinned(conversationId: String, pinned: Boolean)
    suspend fun moveConversationToFolder(conversationId: String, folderName: String)
    suspend fun updateConversationSummary(conversationId: String, summary: String)
    suspend fun searchConversations(query: String): List<Conversation>
    suspend fun deleteConversation(conversationId: String)
    suspend fun editMessage(messageId: String, newContent: String, regenerateIfUserMessage: Boolean = false): ChatResult
    suspend fun deleteMessage(messageId: String)
    suspend fun clearCurrentConversation()
    suspend fun clearAllConversations()

    suspend fun sendMessage(rawUserMessage: String): ChatResult
    suspend fun sendMessageWithDirectResult(prompt: String): ChatResult = sendMessage(prompt)
    suspend fun retryLastMessage(): ChatResult
    suspend fun regenerateLastResponse(): ChatResult
    fun stopActiveGeneration()

    suspend fun getConversationSummary(conversationId: String): String = ""
    suspend fun generateConversationSummary(conversationId: String): Result<String>
    suspend fun exportConversationAsMarkdown(conversationId: String): String
    suspend fun exportAllConversationsJson(): String
    suspend fun importConversationsJson(json: String): Result<Int>
}

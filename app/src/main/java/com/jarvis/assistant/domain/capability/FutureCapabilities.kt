package com.jarvis.assistant.domain.capability

import com.jarvis.assistant.domain.model.ApiUsageSnapshot
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.domain.model.ReasoningEffort
import kotlinx.coroutines.flow.Flow

data class AiRequestConfig(
    val modelId: String,
    val temperature: Float,
    val maxOutputTokens: Int,
    val timeoutSeconds: Int,
    val streamingEnabled: Boolean,
    val reasoningEffort: ReasoningEffort = ReasoningEffort.DEFAULT
)

data class GatewayResponse(
    val text: String,
    val promptTokens: Int? = null,
    val candidateTokens: Int? = null,
    val totalTokens: Int? = null
)

interface LlmGateway {
    val providerId: String

    suspend fun generateReply(
        history: List<ChatMessage>,
        systemInstruction: String,
        apiKey: String?,
        config: AiRequestConfig
    ): GatewayResponse

    fun streamReply(
        history: List<ChatMessage>,
        systemInstruction: String,
        apiKey: String?,
        config: AiRequestConfig
    ): Flow<String>

    suspend fun testConnection(
        modelId: String,
        apiKey: String?,
        timeoutSeconds: Int
    ): Result<String>
}

interface SystemPromptProvider {
    fun buildSystemPrompt(
        preferences: JarvisPreferences,
        memoryItems: List<MemoryItem>
    ): String

    fun buildSystemPrompt(
        preferences: JarvisPreferences,
        memoryItems: List<MemoryItem>,
        conversationSummary: String = "",
        detectedLanguageHint: String = "",
        assistantContextNote: String = ""
    ): String = buildSystemPrompt(preferences, memoryItems)
}

interface AiModelProvider {
    val modelId: String
    val displayName: String
}

interface UsageTracker {
    val diagnostics: Flow<ApiUsageSnapshot>
}

interface VoiceInputProvider {
    fun observeTranscripts(): Flow<String>
    suspend fun startListening()
    suspend fun stopListening()
}

interface SpeechOutputProvider {
    suspend fun speak(text: String)
    suspend fun stopSpeaking()
}

interface WakeWordEngine {
    val wakeWordDetected: Flow<Unit>
    suspend fun startDetection()
    suspend fun stopDetection()
}

interface MessagingAgent {
    val channelName: String
    suspend fun sendTextMessage(recipient: String, body: String): Result<Unit>
}

interface ContactsProvider {
    suspend fun findContactAddress(query: String): List<String>
}

interface CallAutomationProvider {
    suspend fun initiateCall(phoneNumber: String): Result<Unit>
}

interface MemoryStore {
    suspend fun rememberFact(category: String, content: String)
    suspend fun recallAll(): List<MemoryItem>
}

interface AutomationEngine {
    suspend fun executeCommand(actionName: String, parameters: Map<String, String>): Result<String>
}

interface JarvisPlugin {
    val id: String
    val name: String
    val description: String
    suspend fun onInvoke(input: String): Result<String>
}

interface PluginRegistry {
    fun register(plugin: JarvisPlugin)
    fun listPlugins(): List<JarvisPlugin>
}

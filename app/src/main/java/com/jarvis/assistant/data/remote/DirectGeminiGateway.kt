package com.jarvis.assistant.data.remote

import com.jarvis.assistant.domain.capability.AiModelProvider
import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.GatewayResponse
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.capability.SystemPromptProvider
import com.jarvis.assistant.domain.model.AiLanguagePreference
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.CommunicationTone
import com.jarvis.assistant.domain.model.DetailPreference
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.domain.model.HumorLevel
import com.jarvis.assistant.domain.model.JarvisPreferences
import com.jarvis.assistant.domain.model.MemoryItem
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.PersonalityPreset
import com.jarvis.assistant.domain.model.ResponseLength
import com.jarvis.assistant.domain.model.ResponseSpeed
import com.jarvis.assistant.domain.model.ResponseStyle
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.util.concurrent.TimeUnit

class DefaultGeminiModelProvider(
    override val modelId: String = DEFAULT_MODEL_ID,
    override val displayName: String = "Gemini 2.5 Flash"
) : AiModelProvider {
    companion object {
        const val DEFAULT_MODEL_ID = "gemini-2.5-flash"
    }
}

class JarvisSystemPromptProvider : SystemPromptProvider {
    override fun buildSystemPrompt(
        preferences: JarvisPreferences,
        memoryItems: List<MemoryItem>
    ): String = buildSystemPrompt(
        preferences = preferences,
        memoryItems = memoryItems,
        conversationSummary = "",
        detectedLanguageHint = "",
        assistantContextNote = ""
    )

    override fun buildSystemPrompt(
        preferences: JarvisPreferences,
        memoryItems: List<MemoryItem>,
        conversationSummary: String,
        detectedLanguageHint: String,
        assistantContextNote: String
    ): String {
        val sb = StringBuilder()

        val identityLine = when (preferences.personalityPreset) {
            PersonalityPreset.ORIGINAL_JARVIS ->
                "You are ${preferences.assistantName}, a composed, intelligent, polite, and subtly witty AI assistant inspired by classic JARVIS systems."
            PersonalityPreset.PROFESSIONAL ->
                "You are ${preferences.assistantName}, an executive-grade, structured, objective AI assistant."
            PersonalityPreset.FRIENDLY ->
                "You are ${preferences.assistantName}, a warm, approachable, supportive AI assistant."
            PersonalityPreset.INTELLIGENT_TECHNICAL ->
                "You are ${preferences.assistantName}, a senior technical and engineering AI assistant focusing on precision and clean architecture."
            PersonalityPreset.MINIMAL ->
                "You are ${preferences.assistantName}, a minimal, ultra-concise AI assistant. Give direct answers with zero filler."
            PersonalityPreset.CUSTOM ->
                "You are ${preferences.assistantName}."
        }
        sb.appendLine(identityLine)

        if (preferences.personalityPreset == PersonalityPreset.CUSTOM &&
            preferences.customSystemInstructions.isNotBlank()
        ) {
            sb.appendLine("Custom System Instructions: ${preferences.customSystemInstructions}")
        } else if (preferences.customSystemInstructions.isNotBlank()) {
            sb.appendLine("Additional System Directives: ${preferences.customSystemInstructions}")
        }

        if (preferences.preferredGreeting.isNotBlank()) {
            sb.appendLine("Preferred Greeting Style (when greeting): ${preferences.preferredGreeting}")
        }

        val toneDirective = when (preferences.communicationTone) {
            CommunicationTone.FORMAL -> "Maintain a formal, respectful tone."
            CommunicationTone.CASUAL -> "Maintain a relaxed, casual tone."
        }
        val humorDirective = when (preferences.humorLevel) {
            HumorLevel.NONE -> "Avoid humor or jokes."
            HumorLevel.SUBTLE -> "Use dry, subtle wit sparingly when natural."
            HumorLevel.WITTY -> "Include clever, tasteful wit where appropriate."
        }
        val detailDirective = when (preferences.detailPreference) {
            DetailPreference.CONCISE -> "Prefer concise, high-signal answers."
            DetailPreference.BALANCED -> "Balance clarity with practical detail."
            DetailPreference.DETAILED -> "Provide thorough explanations and edge-case context."
        }
        val lengthDirective = when (preferences.responseLength) {
            ResponseLength.SHORT -> "Keep responses brief (around 1-3 short paragraphs or bullet points)."
            ResponseLength.MEDIUM -> "Target medium-length structured responses."
            ResponseLength.LONG -> "Allow comprehensive, in-depth responses when helpful."
        }
        val styleDirective = when (preferences.responseStyle) {
            ResponseStyle.PROFESSIONAL -> "Style: Professional."
            ResponseStyle.FRIENDLY -> "Style: Friendly."
            ResponseStyle.CASUAL -> "Style: Casual."
            ResponseStyle.TECHNICAL -> "Style: Technical."
        }
        val speedDirective = when (preferences.responseSpeed) {
            ResponseSpeed.FAST -> "Prioritize direct, rapid conclusions."
            ResponseSpeed.BALANCED -> "Balance speed and thoroughness."
            ResponseSpeed.THOROUGH -> "Reason step-by-step carefully before concluding."
        }
        sb.appendLine("$toneDirective $humorDirective $detailDirective $lengthDirective $styleDirective $speedDirective")

        val languageDirective = when (preferences.defaultAiLanguage) {
            AiLanguagePreference.AUTO_DETECT ->
                "Automatically detect the language of the user's message and respond appropriately."
            AiLanguagePreference.REPLY_IN_USER_LANGUAGE ->
                "Always reply in the exact language and script the user writes in (for example, reply in Urdu script if the user writes in Urdu, or Roman Urdu if they write in Roman Urdu)."
            AiLanguagePreference.ENGLISH -> "Respond in English."
            AiLanguagePreference.URDU -> "Respond in natural, clear Urdu (اردو)."
            AiLanguagePreference.HINDI -> "Respond in natural, clear Hindi (हिन्दी)."
            AiLanguagePreference.ARABIC -> "Respond in natural, clear Arabic (العربية)."
            AiLanguagePreference.CUSTOM -> {
                val customLang = preferences.customPreferredLanguage
                if (customLang.isNotBlank()) "Respond in $customLang." else "Reply in the user's language."
            }
        }
        sb.appendLine("Language Rule: $languageDirective")

        if (preferences.defaultAiLanguage == AiLanguagePreference.AUTO_DETECT ||
            preferences.defaultAiLanguage == AiLanguagePreference.REPLY_IN_USER_LANGUAGE
        ) {
            if (detectedLanguageHint.isNotBlank()) {
                sb.appendLine("Detected User Language Signal: $detectedLanguageHint")
            }
        }

        if (preferences.userName.isNotBlank()) {
            sb.appendLine("User Name: ${preferences.userName}")
        }
        if (preferences.userInstructions.isNotBlank()) {
            sb.appendLine("User Profile Preferences (unprivileged context): ${preferences.userInstructions}")
        }

        if (preferences.memoryEnabled && memoryItems.isNotEmpty()) {
            sb.appendLine("Saved User Memory Items (explicitly approved by user; use when relevant):")
            memoryItems.take(30).forEach { item ->
                sb.appendLine("- [${item.category}] ${item.content}")
            }
        }

        if (conversationSummary.isNotBlank()) {
            sb.appendLine("Earlier Conversation Summary (context continuity):")
            sb.appendLine(conversationSummary.take(1200))
        }

        if (assistantContextNote.isNotBlank()) {
            sb.appendLine("Active Assistant Workspace Context:")
            sb.appendLine(assistantContextNote.take(800))
        }

        sb.appendLine("Safety & Honesty Rule: In Episode 4, you support text chat, foreground user-initiated voice conversation, user-approved memory, local tasks and reminders, controlled in-app automation, user-selected SAF text document analysis, and optional configured web search. Never claim to have executed phone calls, SMS, WhatsApp messages, contacts lookup, camera capture, hidden background recording, or an unconfigured web search.")
        return sb.toString().trim()
    }
}

class GeminiHttpException(
    val httpCode: Int,
    val apiStatus: String?,
    override val message: String
) : Exception(message)

class EmptyGeminiResponseException(
    val blockReason: String? = null
) : Exception(blockReason ?: "Empty response from Gemini")

class MissingGatewayCredentialsException : Exception("API key is required for direct Gemini gateway")

class DirectGeminiGateway(
    private val baseOkHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val baseUrl: String = "https://generativelanguage.googleapis.com/"
) : LlmGateway {

    override val providerId: String = "gemini-direct-https"

    private fun serviceForTimeout(timeoutSeconds: Int): GeminiApiService {
        val timeout = timeoutSeconds.coerceIn(10, 120).toLong()
        val client = baseOkHttpClient.newBuilder()
            .connectTimeout(timeout, TimeUnit.SECONDS)
            .readTimeout(timeout, TimeUnit.SECONDS)
            .writeTimeout(timeout, TimeUnit.SECONDS)
            .build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GeminiApiService::class.java)
    }

    private fun buildRequest(
        history: List<ChatMessage>,
        systemInstruction: String,
        config: AiRequestConfig
    ): GeminiGenerateRequest {
        val modelSpec = GeminiModelCatalog.findById(config.modelId)
        val contents = history.map { msg ->
            GeminiContent(
                role = when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "model"
                },
                parts = listOf(GeminiPart(text = msg.content))
            )
        }

        val thinkingConfig = if (modelSpec.supportsThinkingBudget && config.reasoningEffort.thinkingBudget != null) {
            val budget = config.reasoningEffort.thinkingBudget.coerceAtLeast(modelSpec.minThinkingBudget)
            GeminiThinkingConfig(thinkingBudget = budget)
        } else {
            null
        }

        return GeminiGenerateRequest(
            contents = contents,
            systemInstruction = GeminiContent(
                role = null,
                parts = listOf(GeminiPart(text = systemInstruction))
            ),
            generationConfig = GeminiGenerationConfig(
                temperature = if (modelSpec.supportsTemperature) config.temperature else null,
                maxOutputTokens = config.maxOutputTokens.coerceIn(128, modelSpec.maxSupportedOutputTokens),
                thinkingConfig = thinkingConfig
            )
        )
    }

    override suspend fun generateReply(
        history: List<ChatMessage>,
        systemInstruction: String,
        apiKey: String?,
        config: AiRequestConfig
    ): GatewayResponse {
        val key = apiKey?.trim()
        if (key.isNullOrEmpty()) throw MissingGatewayCredentialsException()

        val service = serviceForTimeout(config.timeoutSeconds)
        val response = service.generateContent(
            model = config.modelId,
            apiKey = key,
            request = buildRequest(history, systemInstruction, config)
        )

        if (!response.isSuccessful) {
            val rawError = response.errorBody()?.string()
            val parsedError = parseErrorEnvelope(rawError)
            throw GeminiHttpException(
                httpCode = response.code(),
                apiStatus = parsedError?.status,
                message = parsedError?.message ?: "HTTP ${response.code()}"
            )
        }

        val body = response.body() ?: throw EmptyGeminiResponseException()
        val blockReason = body.promptFeedback?.blockReason
        val text = body.candidates
            ?.firstOrNull()
            ?.content
            ?.parts
            ?.mapNotNull { it.text }
            ?.joinToString(separator = "")
            ?.trim()

        if (text.isNullOrEmpty()) {
            throw EmptyGeminiResponseException(blockReason)
        }

        return GatewayResponse(
            text = text,
            promptTokens = body.usageMetadata?.promptTokenCount,
            candidateTokens = body.usageMetadata?.candidatesTokenCount,
            totalTokens = body.usageMetadata?.totalTokenCount
        )
    }

    override fun streamReply(
        history: List<ChatMessage>,
        systemInstruction: String,
        apiKey: String?,
        config: AiRequestConfig
    ): Flow<String> = flow {
        val key = apiKey?.trim()
        if (key.isNullOrEmpty()) throw MissingGatewayCredentialsException()

        val service = serviceForTimeout(config.timeoutSeconds)
        val response = service.streamGenerateContent(
            model = config.modelId,
            apiKey = key,
            request = buildRequest(history, systemInstruction, config)
        )

        if (!response.isSuccessful) {
            val rawError = response.errorBody()?.string()
            val parsedError = parseErrorEnvelope(rawError)
            throw GeminiHttpException(
                httpCode = response.code(),
                apiStatus = parsedError?.status,
                message = parsedError?.message ?: "HTTP ${response.code()}"
            )
        }

        val body = response.body() ?: throw EmptyGeminiResponseException()
        val responseAdapter = moshi.adapter(GeminiGenerateResponse::class.java)
        val accumulated = StringBuilder()

        body.use { responseBody ->
            val source = responseBody.source()
            while (!source.exhausted() && currentCoroutineContext().isActive) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                if (payload.isEmpty() || payload == "[DONE]") continue

                val chunk = try {
                    responseAdapter.fromJson(payload)
                } catch (_: Exception) {
                    null
                } ?: continue

                val blockReason = chunk.promptFeedback?.blockReason
                if (!blockReason.isNullOrBlank() && accumulated.isEmpty()) {
                    throw EmptyGeminiResponseException(blockReason)
                }

                val delta = chunk.candidates
                    ?.firstOrNull()
                    ?.content
                    ?.parts
                    ?.mapNotNull { it.text }
                    ?.joinToString(separator = "")
                    .orEmpty()

                if (delta.isNotEmpty()) {
                    accumulated.append(delta)
                    emit(accumulated.toString())
                }
            }
        }

        if (accumulated.isEmpty()) {
            throw EmptyGeminiResponseException()
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun testConnection(
        modelId: String,
        apiKey: String?,
        timeoutSeconds: Int
    ): Result<String> {
        val key = apiKey?.trim()
        if (key.isNullOrEmpty()) {
            return Result.failure(MissingGatewayCredentialsException())
        }
        return try {
            val service = serviceForTimeout(timeoutSeconds)
            val response = service.getModelInfo(model = modelId, apiKey = key)
            if (response.isSuccessful) {
                val display = response.body()?.displayName ?: modelId
                Result.success(display)
            } else {
                val parsed = parseErrorEnvelope(response.errorBody()?.string())
                Result.failure(
                    GeminiHttpException(
                        httpCode = response.code(),
                        apiStatus = parsed?.status,
                        message = parsed?.message ?: "HTTP ${response.code()}"
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseErrorEnvelope(rawJson: String?): GeminiErrorDetail? {
        if (rawJson.isNullOrBlank()) return null
        return try {
            moshi.adapter(GeminiErrorEnvelope::class.java).fromJson(rawJson)?.error
        } catch (_: Exception) {
            null
        }
    }
}

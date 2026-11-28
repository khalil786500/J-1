package com.jarvis.assistant.domain.model

sealed class ApiError(
    open val userMessage: String,
    val isRetryable: Boolean
) {
    data object EmptyMessage : ApiError(
        userMessage = "Please enter a message before sending.",
        isRetryable = false
    )

    data object MissingApiKey : ApiError(
        userMessage = "No Gemini API key found. Open Settings to configure your key.",
        isRetryable = false
    )

    data object NetworkUnavailable : ApiError(
        userMessage = "No internet connection detected. Check your network and try again.",
        isRetryable = true
    )

    data object Timeout : ApiError(
        userMessage = "Gemini took too long to respond. Please retry.",
        isRetryable = true
    )

    data class InvalidApiKey(
        override val userMessage: String = "Your Gemini API key appears invalid or unauthorized. Update it in Settings."
    ) : ApiError(userMessage = userMessage, isRetryable = false)

    data class RateLimited(
        override val userMessage: String = "Rate limit reached on your Gemini API key. Wait briefly and retry."
    ) : ApiError(userMessage = userMessage, isRetryable = true)

    data class ServerError(
        val code: Int,
        override val userMessage: String = "Gemini service is temporarily unavailable (HTTP $code). Please retry."
    ) : ApiError(userMessage = userMessage, isRetryable = true)

    data class BadRequest(
        override val userMessage: String
    ) : ApiError(userMessage = userMessage, isRetryable = false)

    data object EmptyResponse : ApiError(
        userMessage = "Gemini returned an empty response. Try rephrasing your prompt.",
        isRetryable = true
    )

    data class Unknown(
        override val userMessage: String = "Unexpected error communicating with Gemini."
    ) : ApiError(userMessage = userMessage, isRetryable = true)
}

sealed interface ChatResult {
    data class Success(val assistantMessage: ChatMessage) : ChatResult
    data class Failure(val error: ApiError) : ChatResult
}

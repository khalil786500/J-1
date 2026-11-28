package com.jarvis.assistant.data.repository

import com.jarvis.assistant.domain.capability.AiRequestConfig
import com.jarvis.assistant.domain.capability.LlmGateway
import com.jarvis.assistant.domain.model.ApiError
import com.jarvis.assistant.domain.model.ChatMessage
import com.jarvis.assistant.domain.model.GeminiModelCatalog
import com.jarvis.assistant.domain.model.MessageRole
import com.jarvis.assistant.domain.model.WebSearchProvider
import com.jarvis.assistant.domain.model.WebSearchResponse
import com.jarvis.assistant.domain.model.WebSearchResultItem
import com.jarvis.assistant.domain.repository.ApiKeyRepository
import com.jarvis.assistant.domain.repository.UserPreferencesRepository
import com.jarvis.assistant.domain.repository.WebSearchCredentialsRepository
import com.jarvis.assistant.domain.repository.WebSearchRepository
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

@JsonClass(generateAdapter = true)
data class WikipediaApiResponse(
    val query: WikipediaQuery? = null
)

@JsonClass(generateAdapter = true)
data class WikipediaQuery(
    val search: List<WikipediaSearchItem> = emptyList()
)

@JsonClass(generateAdapter = true)
data class WikipediaSearchItem(
    val title: String = "",
    val snippet: String = ""
)

@JsonClass(generateAdapter = true)
data class GoogleCseResponse(
    val items: List<GoogleCseItem>? = null
)

@JsonClass(generateAdapter = true)
data class GoogleCseItem(
    val title: String? = null,
    val snippet: String? = null,
    val link: String? = null,
    val displayLink: String? = null
)

@JsonClass(generateAdapter = true)
data class SerperRequest(
    val q: String,
    val num: Int = 6
)

@JsonClass(generateAdapter = true)
data class SerperResponse(
    val organic: List<SerperOrganicItem>? = null
)

@JsonClass(generateAdapter = true)
data class SerperOrganicItem(
    val title: String? = null,
    val snippet: String? = null,
    val link: String? = null
)

class WebSearchRepositoryImpl(
    private val okHttpClient: OkHttpClient,
    private val moshi: Moshi,
    private val credentialsRepository: WebSearchCredentialsRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val llmGateway: LlmGateway,
    private val apiKeyRepository: ApiKeyRepository,
    private val networkChecker: NetworkChecker,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : WebSearchRepository {

    override suspend fun search(query: String): Result<WebSearchResponse> = withContext(ioDispatcher) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a search query first."))
        }

        val prefs = preferencesRepository.getCurrentPreferences()
        val provider = prefs.webSearchProvider
        if (provider == WebSearchProvider.DISABLED) {
            return@withContext Result.failure(
                IllegalStateException("Web Search is disabled. Select a search provider in Web Search settings.")
            )
        }

        if (!networkChecker.isOnline()) {
            return@withContext Result.failure(
                IllegalStateException("Internet connection unavailable. Live web search requires network access.")
            )
        }

        runCatching {
            val items = when (provider) {
                WebSearchProvider.WIKIPEDIA_OPEN -> executeWikipediaSearch(cleanQuery)
                WebSearchProvider.GOOGLE_CUSTOM_SEARCH -> executeGoogleCseSearch(cleanQuery)
                WebSearchProvider.SERPER_GOOGLE -> executeSerperSearch(cleanQuery)
                WebSearchProvider.DISABLED -> emptyList()
            }
            WebSearchResponse(
                query = cleanQuery,
                providerUsed = provider,
                results = items,
                fetchedAtMillis = System.currentTimeMillis()
            )
        }
    }

    override suspend fun synthesizeSearchResponse(response: WebSearchResponse): Result<String> =
        withContext(ioDispatcher) {
            if (response.results.isEmpty()) {
                return@withContext Result.failure(
                    IllegalStateException("No search results available to synthesize.")
                )
            }
            val prefs = preferencesRepository.getCurrentPreferences()
            if (!prefs.aiAssistantEnabled) {
                return@withContext Result.failure(
                    IllegalStateException("AI Assistant is disabled in settings.")
                )
            }
            val apiKey = apiKeyRepository.getApiKey()
            if (apiKey.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException(ApiError.MissingApiKey.userMessage))
            }
            if (!networkChecker.isOnline()) {
                return@withContext Result.failure(IllegalStateException(ApiError.NetworkUnavailable.userMessage))
            }

            val sourcesBlock = response.results.mapIndexed { idx, item ->
                "[${idx + 1}] ${item.title} (${item.sourceDomain})\nURL: ${item.url}\nSnippet: ${item.snippet}"
            }.joinToString("\n\n")

            val prompt = ChatMessage(
                role = MessageRole.USER,
                content = """
                    Search Query: "${response.query}"
                    Provider: ${response.providerUsed.displayName}

                    Retrieved Web Results:
                    $sourcesBlock

                    Respond using two strictly separated sections:
                    ### Sourced Facts
                    Summarize ONLY facts directly supported by the retrieved snippets above, citing [1], [2], etc. Do not invent URLs or facts.

                    ### AI Explanation
                    Provide helpful context or clarification based on general knowledge, clearly marked as AI explanation rather than retrieved web snippet data.
                """.trimIndent()
            )
            val modelSpec = GeminiModelCatalog.findById(prefs.selectedModelId)
            val config = AiRequestConfig(
                modelId = modelSpec.id,
                temperature = 0.3f,
                maxOutputTokens = 1024,
                timeoutSeconds = prefs.requestTimeoutSeconds,
                streamingEnabled = false,
                reasoningEffort = prefs.reasoningEffort
            )

            runCatching {
                llmGateway.generateReply(
                    history = listOf(prompt),
                    systemInstruction = "You are ${prefs.assistantName}. Keep retrieved web facts strictly separated from AI commentary.",
                    apiKey = apiKey,
                    config = config
                ).text.trim()
            }
        }

    private fun executeWikipediaSearch(query: String): List<WebSearchResultItem> {
        val url = "https://en.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("list", "search")
            .addQueryParameter("srsearch", query)
            .addQueryParameter("format", "json")
            .addQueryParameter("utf8", "1")
            .addQueryParameter("srlimit", "6")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "JARVIS-Android-Assistant/4.0 (Personal Assistant)")
            .get()
            .build()

        okHttpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Wikipedia search failed (HTTP ${resp.code}).")
            }
            val body = resp.body?.string().orEmpty()
            return parseWikipediaJson(moshi, body)
        }
    }

    private suspend fun executeGoogleCseSearch(query: String): List<WebSearchResultItem> {
        val apiKey = credentialsRepository.getGoogleSearchKey()
        val cx = credentialsRepository.getGoogleSearchCx()
        if (apiKey.isNullOrBlank() || cx.isNullOrBlank()) {
            throw IllegalStateException(
                "Google Custom Search requires an API key and Search Engine ID (cx). Add credentials or select Wikipedia Open Reference."
            )
        }
        val url = "https://www.googleapis.com/customsearch/v1".toHttpUrl().newBuilder()
            .addQueryParameter("key", apiKey)
            .addQueryParameter("cx", cx)
            .addQueryParameter("q", query)
            .addQueryParameter("num", "6")
            .build()

        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Google Custom Search returned HTTP ${resp.code}. Verify API key and cx.")
            }
            val body = resp.body?.string().orEmpty()
            return parseGoogleCseJson(moshi, body)
        }
    }

    private suspend fun executeSerperSearch(query: String): List<WebSearchResultItem> {
        val apiKey = credentialsRepository.getSerperApiKey()
        if (apiKey.isNullOrBlank()) {
            throw IllegalStateException(
                "Serper API key is not configured. Add your key or switch to Wikipedia Open Reference."
            )
        }
        val payload = moshi.adapter(SerperRequest::class.java).toJson(SerperRequest(q = query, num = 6))
        val request = Request.Builder()
            .url("https://google.serper.dev/search")
            .header("X-API-KEY", apiKey)
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        okHttpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Serper API returned HTTP ${resp.code}. Check your Serper API key.")
            }
            val body = resp.body?.string().orEmpty()
            return parseSerperJson(moshi, body)
        }
    }

    companion object {
        private val htmlTagRegex = Regex("<[^>]+>")

        fun stripHtmlTags(raw: String): String = raw
            .replace(htmlTagRegex, "")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()

        fun parseWikipediaJson(moshi: Moshi, json: String): List<WebSearchResultItem> {
            val parsed = moshi.adapter(WikipediaApiResponse::class.java).fromJson(json)
                ?: return emptyList()
            return parsed.query?.search.orEmpty().mapNotNull { item ->
                val title = item.title.trim()
                if (title.isEmpty()) return@mapNotNull null
                val encodedTitle = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                WebSearchResultItem(
                    title = title,
                    snippet = stripHtmlTags(item.snippet),
                    url = "https://en.wikipedia.org/wiki/$encodedTitle",
                    sourceDomain = "en.wikipedia.org"
                )
            }
        }

        fun parseGoogleCseJson(moshi: Moshi, json: String): List<WebSearchResultItem> {
            val parsed = moshi.adapter(GoogleCseResponse::class.java).fromJson(json)
                ?: return emptyList()
            return parsed.items.orEmpty().mapNotNull { item ->
                val link = item.link?.trim().orEmpty()
                val title = item.title?.trim().orEmpty()
                if (link.isEmpty() || title.isEmpty()) return@mapNotNull null
                WebSearchResultItem(
                    title = title,
                    snippet = item.snippet.orEmpty().trim(),
                    url = link,
                    sourceDomain = item.displayLink?.takeIf { it.isNotBlank() } ?: extractDomain(link)
                )
            }
        }

        fun parseSerperJson(moshi: Moshi, json: String): List<WebSearchResultItem> {
            val parsed = moshi.adapter(SerperResponse::class.java).fromJson(json)
                ?: return emptyList()
            return parsed.organic.orEmpty().mapNotNull { item ->
                val link = item.link?.trim().orEmpty()
                val title = item.title?.trim().orEmpty()
                if (link.isEmpty() || title.isEmpty()) return@mapNotNull null
                WebSearchResultItem(
                    title = title,
                    snippet = item.snippet.orEmpty().trim(),
                    url = link,
                    sourceDomain = extractDomain(link)
                )
            }
        }

        private fun extractDomain(url: String): String {
            return runCatching {
                url.toHttpUrl().host
            }.getOrDefault("web")
        }
    }
}

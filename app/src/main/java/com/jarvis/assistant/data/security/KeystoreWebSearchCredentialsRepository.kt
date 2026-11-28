package com.jarvis.assistant.data.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.jarvis.assistant.domain.model.WebSearchCredentialsMeta
import com.jarvis.assistant.domain.repository.WebSearchCredentialsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.webSearchCredsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_web_search_credentials"
)

class KeystoreWebSearchCredentialsRepository(
    private val context: Context,
    private val cryptoManager: KeystoreCryptoManager
) : WebSearchCredentialsRepository {

    private val dataFlow = context.webSearchCredsDataStore.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    override val credentialsMeta: Flow<WebSearchCredentialsMeta> = dataFlow.map { prefs ->
        WebSearchCredentialsMeta(
            hasGoogleSearchKey = !prefs[KEY_GOOGLE_CSE_API_KEY].isNullOrBlank(),
            hasGoogleCx = !prefs[KEY_GOOGLE_CSE_CX].isNullOrBlank(),
            hasSerperKey = !prefs[KEY_SERPER_API_KEY].isNullOrBlank()
        )
    }

    override suspend fun saveGoogleSearchCredentials(apiKey: String, searchEngineCx: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            val cleanCx = searchEngineCx.trim()
            if (cleanKey.isEmpty() || cleanCx.isEmpty()) {
                return@withContext Result.failure(
                    IllegalArgumentException("Both Google Search API Key and Programmable Search Engine ID (cx) are required.")
                )
            }
            runCatching {
                val encKey = cryptoManager.encryptToBase64(cleanKey)
                val encCx = cryptoManager.encryptToBase64(cleanCx)
                context.webSearchCredsDataStore.edit { prefs ->
                    prefs[KEY_GOOGLE_CSE_API_KEY] = encKey
                    prefs[KEY_GOOGLE_CSE_CX] = encCx
                }
                Unit
            }
        }

    override suspend fun saveSerperApiKey(apiKey: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val cleanKey = apiKey.trim()
            if (cleanKey.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Serper API key cannot be empty."))
            }
            runCatching {
                val encKey = cryptoManager.encryptToBase64(cleanKey)
                context.webSearchCredsDataStore.edit { prefs ->
                    prefs[KEY_SERPER_API_KEY] = encKey
                }
                Unit
            }
        }

    override suspend fun getGoogleSearchKey(): String? = withContext(Dispatchers.IO) {
        val enc = dataFlow.first()[KEY_GOOGLE_CSE_API_KEY] ?: return@withContext null
        cryptoManager.decryptFromBase64(enc)
    }

    override suspend fun getGoogleSearchCx(): String? = withContext(Dispatchers.IO) {
        val enc = dataFlow.first()[KEY_GOOGLE_CSE_CX] ?: return@withContext null
        cryptoManager.decryptFromBase64(enc)
    }

    override suspend fun getSerperApiKey(): String? = withContext(Dispatchers.IO) {
        val enc = dataFlow.first()[KEY_SERPER_API_KEY] ?: return@withContext null
        cryptoManager.decryptFromBase64(enc)
    }

    override suspend fun clearAllSearchCredentials() {
        withContext(Dispatchers.IO) {
            context.webSearchCredsDataStore.edit { prefs ->
                prefs.remove(KEY_GOOGLE_CSE_API_KEY)
                prefs.remove(KEY_GOOGLE_CSE_CX)
                prefs.remove(KEY_SERPER_API_KEY)
            }
        }
    }

    companion object {
        private val KEY_GOOGLE_CSE_API_KEY = stringPreferencesKey("enc_google_cse_api_key")
        private val KEY_GOOGLE_CSE_CX = stringPreferencesKey("enc_google_cse_cx")
        private val KEY_SERPER_API_KEY = stringPreferencesKey("enc_serper_api_key")
    }
}

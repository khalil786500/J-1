package com.jarvis.assistant.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.jarvisSecureDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_secure_prefs"
)

@JsonClass(generateAdapter = true)
data class EncryptedApiKeyRecord(
    val id: String,
    val label: String,
    val encryptedBase64: String,
    val maskedPreview: String,
    val createdAtMillis: Long,
    val isActive: Boolean
)

class ApiKeyDataStore(
    private val context: Context,
    private val moshi: Moshi
) {
    private val listType = Types.newParameterizedType(List::class.java, EncryptedApiKeyRecord::class.java)
    private val listAdapter = moshi.adapter<List<EncryptedApiKeyRecord>>(listType)

    val keyRecordsFlow: Flow<List<EncryptedApiKeyRecord>> = context.jarvisSecureDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            val multiJson = preferences[MULTI_KEYS_JSON]
            if (!multiJson.isNullOrBlank()) {
                parseListSafely(multiJson)
            } else {
                // Backward-compatible migration for Episode 1 single-key storage
                val legacyEncrypted = preferences[LEGACY_ENCRYPTED_API_KEY]
                if (!legacyEncrypted.isNullOrBlank()) {
                    listOf(
                        EncryptedApiKeyRecord(
                            id = LEGACY_MIGRATED_ID,
                            label = "Primary Key",
                            encryptedBase64 = legacyEncrypted,
                            maskedPreview = "••••••••",
                            createdAtMillis = System.currentTimeMillis(),
                            isActive = true
                        )
                    )
                } else {
                    emptyList()
                }
            }
        }

    suspend fun getRecordsSnapshot(): List<EncryptedApiKeyRecord> = keyRecordsFlow.first()

    suspend fun saveRecords(records: List<EncryptedApiKeyRecord>) {
        val json = listAdapter.toJson(records)
        context.jarvisSecureDataStore.edit { preferences ->
            preferences[MULTI_KEYS_JSON] = json
            preferences.remove(LEGACY_ENCRYPTED_API_KEY)
        }
    }

    suspend fun clearAll() {
        context.jarvisSecureDataStore.edit { preferences ->
            preferences.remove(MULTI_KEYS_JSON)
            preferences.remove(LEGACY_ENCRYPTED_API_KEY)
        }
    }

    private fun parseListSafely(json: String): List<EncryptedApiKeyRecord> {
        return try {
            listAdapter.fromJson(json).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private val LEGACY_ENCRYPTED_API_KEY = stringPreferencesKey("encrypted_gemini_api_key")
        private val MULTI_KEYS_JSON = stringPreferencesKey("encrypted_gemini_keys_v2")
        private const val LEGACY_MIGRATED_ID = "legacy_primary_key"
    }
}

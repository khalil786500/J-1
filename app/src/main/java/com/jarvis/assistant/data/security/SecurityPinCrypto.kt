package com.jarvis.assistant.data.security

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Context.securityLockDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "jarvis_security_lock_prefs"
)

class SecurityPinCrypto(
    private val context: Context,
    private val cryptoManager: KeystoreCryptoManager = KeystoreCryptoManager("jarvis_security_pin_master_v1")
) {
    private val secureRandom = SecureRandom()

    suspend fun isPinConfigured(): Boolean {
        val prefs = context.securityLockDataStore.data.first()
        return !prefs[KEY_PIN_PAYLOAD].isNullOrBlank()
    }

    suspend fun savePin(pin: String): Result<Unit> = runCatching {
        require(pin.length in 4..12 && pin.all { it.isDigit() }) {
            "PIN must contain 4 to 12 digits."
        }
        val salt = ByteArray(16).also { secureRandom.nextBytes(it) }
        val hash = derivePbkdf2(pin.toCharArray(), salt)
        val saltB64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(hash, Base64.NO_WRAP)
        val combined = "$ITERATIONS:$saltB64:$hashB64"
        val encrypted = cryptoManager.encryptToBase64(combined)
        context.securityLockDataStore.edit { prefs ->
            prefs[KEY_PIN_PAYLOAD] = encrypted
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        if (pin.isBlank()) return false
        val prefs = context.securityLockDataStore.data.first()
        val encrypted = prefs[KEY_PIN_PAYLOAD] ?: return false
        val decrypted = cryptoManager.decryptFromBase64(encrypted) ?: return false
        val parts = decrypted.split(":")
        if (parts.size != 3) return false
        val iterations = parts[0].toIntOrNull() ?: return false
        val salt = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull() ?: return false
        val expectedHash = runCatching { Base64.decode(parts[2], Base64.NO_WRAP) }.getOrNull() ?: return false
        val actualHash = derivePbkdf2(pin.toCharArray(), salt, iterations)
        return MessageDigest.isEqual(expectedHash, actualHash)
    }

    suspend fun clearPin() {
        context.securityLockDataStore.edit { prefs ->
            prefs.remove(KEY_PIN_PAYLOAD)
        }
        cryptoManager.deleteKey()
    }

    private fun derivePbkdf2(
        pin: CharArray,
        salt: ByteArray,
        iterations: Int = ITERATIONS
    ): ByteArray {
        val spec = PBEKeySpec(pin, salt, iterations, KEY_LENGTH_BITS)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    companion object {
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val ITERATIONS = 100_000
        private const val KEY_LENGTH_BITS = 256
        private val KEY_PIN_PAYLOAD = stringPreferencesKey("encrypted_pbkdf2_pin_v1")
    }
}

package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM storage for sensitive Telegram API credentials
 * and session preferences. Never stores plaintext api_id or api_hash on disk.
 */
class SecureCredentialStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _uploadAsOriginalDocument = MutableStateFlow(
        prefs.getBoolean(KEY_UPLOAD_AS_ORIGINAL, true)
    )
    val uploadAsOriginalDocument: StateFlow<Boolean> = _uploadAsOriginalDocument.asStateFlow()

    private val _appLockEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_APP_LOCK_ENABLED, false)
    )
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled.asStateFlow()

    private val _biometricEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
    )
    val biometricEnabled: StateFlow<Boolean> = _biometricEnabled.asStateFlow()

    private val _hasPin = MutableStateFlow(
        !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
    )
    val hasPinFlow: StateFlow<Boolean> = _hasPin.asStateFlow()

    fun saveApiCredentials(apiId: Int, apiHash: String) {
        val encryptedId = encrypt(apiId.toString())
        val encryptedHash = encrypt(apiHash.trim())
        prefs.edit()
            .putString(KEY_API_ID, encryptedId)
            .putString(KEY_API_HASH, encryptedHash)
            .apply()
    }

    fun getApiCredentials(): ApiCredentials? {
        val encId = prefs.getString(KEY_API_ID, null) ?: return null
        val encHash = prefs.getString(KEY_API_HASH, null) ?: return null
        return runCatching {
            val idStr = decrypt(encId)
            val hash = decrypt(encHash)
            val id = idStr.toIntOrNull() ?: return null
            if (id <= 0 || hash.isBlank()) return null
            ApiCredentials(apiId = id, apiHash = hash)
        }.getOrNull()
    }

    fun hasCredentials(): Boolean = getApiCredentials() != null

    fun setSessionAuthenticated(authenticated: Boolean) {
        prefs.edit().putBoolean(KEY_IS_AUTHENTICATED, authenticated).apply()
    }

    fun isSessionAuthenticated(): Boolean = prefs.getBoolean(KEY_IS_AUTHENTICATED, false)

    fun savePhotosVaultChatId(chatId: Long) {
        prefs.edit().putLong(KEY_PHOTOS_VAULT_CHAT_ID, chatId).apply()
    }

    fun getPhotosVaultChatId(): Long = prefs.getLong(KEY_PHOTOS_VAULT_CHAT_ID, 0L)

    fun setUploadAsOriginalDocument(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_UPLOAD_AS_ORIGINAL, enabled).apply()
        _uploadAsOriginalDocument.value = enabled
    }

    fun hasPin(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun savePin(pin: String) {
        val saltBytes = ByteArray(16)
        java.security.SecureRandom().nextBytes(saltBytes)
        val saltB64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val digestHex = hashPin(pin, saltBytes)
        prefs.edit()
            .putString(KEY_PIN_SALT, encrypt(saltB64))
            .putString(KEY_PIN_HASH, encrypt(digestHex))
            .putBoolean(KEY_APP_LOCK_ENABLED, true)
            .apply()
        _hasPin.value = true
        _appLockEnabled.value = true
    }

    fun verifyPin(pin: String): Boolean {
        val encSalt = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val encHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
        return runCatching {
            val saltBytes = Base64.decode(decrypt(encSalt), Base64.NO_WRAP)
            val expectedHex = decrypt(encHash)
            hashPin(pin, saltBytes) == expectedHex
        }.getOrDefault(false)
    }

    fun setAppLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_APP_LOCK_ENABLED, enabled).apply()
        _appLockEnabled.value = enabled
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
        _biometricEnabled.value = enabled
    }

    fun disableAppLockAndClearPin() {
        prefs.edit()
            .putBoolean(KEY_APP_LOCK_ENABLED, false)
            .remove(KEY_PIN_HASH)
            .remove(KEY_PIN_SALT)
            .apply()
        _appLockEnabled.value = false
        _hasPin.value = false
    }

    private fun hashPin(pin: String, salt: ByteArray): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(salt)
        val digest = md.digest(pin.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Cryptographically wipes saved Telegram API keys, session flag, and vault references.
     */
    fun clearAll() {
        prefs.edit().clear().apply()
        _uploadAsOriginalDocument.value = true
        _appLockEnabled.value = false
        _biometricEnabled.value = true
        _hasPin.value = false
        runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(KEY_ALIAS)) {
                keyStore.deleteEntry(KEY_ALIAS)
            }
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existingKey = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existingKey != null) {
            return existingKey.secretKey
        }
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        val ivLength = combined[0].toInt()
        val iv = combined.copyOfRange(1, 1 + ivLength)
        val cipherBytes = combined.copyOfRange(1 + ivLength, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), spec)
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, Charsets.UTF_8)
    }

    companion object {
        private const val PREFS_NAME = "televault_secure_store"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "televault_master_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128

        private const val KEY_API_ID = "enc_api_id"
        private const val KEY_API_HASH = "enc_api_hash"
        private const val KEY_IS_AUTHENTICATED = "is_authenticated"
        private const val KEY_PHOTOS_VAULT_CHAT_ID = "photos_vault_chat_id"
        private const val KEY_UPLOAD_AS_ORIGINAL = "upload_as_original_document"
        private const val KEY_APP_LOCK_ENABLED = "app_lock_enabled"
        private const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        private const val KEY_PIN_HASH = "enc_pin_hash"
        private const val KEY_PIN_SALT = "enc_pin_salt"
    }
}

data class ApiCredentials(
    val apiId: Int,
    val apiHash: String
)

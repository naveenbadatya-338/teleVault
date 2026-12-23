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

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

/**
 * Hardware-backed Android Keystore AES-256-GCM storage for sensitive Telegram API credentials,
 * optional E2EE passphrase, and session preferences. Never stores plaintext secrets on disk.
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

    private val _autoLockTimeoutSec = MutableStateFlow(
        prefs.getInt(KEY_AUTO_LOCK_TIMEOUT_SEC, 5)
    )
    val autoLockTimeoutSec: StateFlow<Int> = _autoLockTimeoutSec.asStateFlow()

    private val _flagSecureEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_FLAG_SECURE, false)
    )
    val flagSecureEnabled: StateFlow<Boolean> = _flagSecureEnabled.asStateFlow()

    private val _themeMode = MutableStateFlow(
        runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name) ?: ThemeMode.SYSTEM.name)
        }.getOrDefault(ThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
    )
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    private val _wifiOnlyUploads = MutableStateFlow(
        prefs.getBoolean(KEY_WIFI_ONLY_UPLOADS, false)
    )
    val wifiOnlyUploads: StateFlow<Boolean> = _wifiOnlyUploads.asStateFlow()

    private val _cacheLimitMb = MutableStateFlow(
        prefs.getInt(KEY_CACHE_LIMIT_MB, 0)
    )
    val cacheLimitMb: StateFlow<Int> = _cacheLimitMb.asStateFlow()

    private val _autoBackupEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, false)
    )
    val autoBackupEnabled: StateFlow<Boolean> = _autoBackupEnabled.asStateFlow()

    private val _autoBackupWifiOnly = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, true)
    )
    val autoBackupWifiOnly: StateFlow<Boolean> = _autoBackupWifiOnly.asStateFlow()

    private val _autoBackupChargingOnly = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, false)
    )
    val autoBackupChargingOnly: StateFlow<Boolean> = _autoBackupChargingOnly.asStateFlow()

    private val _e2eeEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_E2EE_ENABLED, false)
    )
    val e2eeEnabled: StateFlow<Boolean> = _e2eeEnabled.asStateFlow()

    private val _hasE2eePassphrase = MutableStateFlow(
        !prefs.getString(KEY_E2EE_PASSPHRASE, null).isNullOrBlank()
    )
    val hasE2eePassphrase: StateFlow<Boolean> = _hasE2eePassphrase.asStateFlow()

    private val _photosGridColumns = MutableStateFlow(
        prefs.getInt(KEY_PHOTOS_GRID_COLUMNS, 3).coerceIn(2, 6)
    )
    val photosGridColumns: StateFlow<Int> = _photosGridColumns.asStateFlow()

    private val _driveGridColumns = MutableStateFlow(
        prefs.getInt(KEY_DRIVE_GRID_COLUMNS, 2).coerceIn(2, 4)
    )
    val driveGridColumns: StateFlow<Int> = _driveGridColumns.asStateFlow()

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

    fun setAutoLockTimeoutSec(seconds: Int) {
        prefs.edit().putInt(KEY_AUTO_LOCK_TIMEOUT_SEC, seconds).apply()
        _autoLockTimeoutSec.value = seconds
    }

    fun setFlagSecureEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FLAG_SECURE, enabled).apply()
        _flagSecureEnabled.value = enabled
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _dynamicColorEnabled.value = enabled
    }

    fun setWifiOnlyUploads(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_WIFI_ONLY_UPLOADS, enabled).apply()
        _wifiOnlyUploads.value = enabled
    }

    fun setCacheLimitMb(limitMb: Int) {
        prefs.edit().putInt(KEY_CACHE_LIMIT_MB, limitMb.coerceAtLeast(0)).apply()
        _cacheLimitMb.value = limitMb.coerceAtLeast(0)
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BACKUP_ENABLED, enabled).apply()
        _autoBackupEnabled.value = enabled
    }

    fun setAutoBackupWifiOnly(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BACKUP_WIFI_ONLY, enabled).apply()
        _autoBackupWifiOnly.value = enabled
    }

    fun setAutoBackupChargingOnly(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_BACKUP_CHARGING_ONLY, enabled).apply()
        _autoBackupChargingOnly.value = enabled
    }

    fun saveE2eePassphrase(passphrase: String) {
        val cleaned = passphrase.trim()
        if (cleaned.isEmpty()) return
        prefs.edit()
            .putString(KEY_E2EE_PASSPHRASE, encrypt(cleaned))
            .putBoolean(KEY_E2EE_ENABLED, true)
            .apply()
        _hasE2eePassphrase.value = true
        _e2eeEnabled.value = true
    }

    fun getE2eePassphrase(): String? {
        val enc = prefs.getString(KEY_E2EE_PASSPHRASE, null) ?: return null
        return runCatching { decrypt(enc) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    fun setE2eeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_E2EE_ENABLED, enabled).apply()
        _e2eeEnabled.value = enabled
    }

    fun clearE2eePassphrase() {
        prefs.edit()
            .remove(KEY_E2EE_PASSPHRASE)
            .putBoolean(KEY_E2EE_ENABLED, false)
            .apply()
        _hasE2eePassphrase.value = false
        _e2eeEnabled.value = false
    }

    fun setPhotosGridColumns(columns: Int) {
        val clamped = columns.coerceIn(2, 6)
        prefs.edit().putInt(KEY_PHOTOS_GRID_COLUMNS, clamped).apply()
        _photosGridColumns.value = clamped
    }

    fun setDriveGridColumns(columns: Int) {
        val clamped = columns.coerceIn(2, 4)
        prefs.edit().putInt(KEY_DRIVE_GRID_COLUMNS, clamped).apply()
        _driveGridColumns.value = clamped
    }

    private fun hashPin(pin: String, salt: ByteArray): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(salt)
        val digest = md.digest(pin.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Cryptographically wipes saved Telegram API keys, session flag, E2EE key, and vault references.
     */
    fun clearAll() {
        prefs.edit().clear().apply()
        _uploadAsOriginalDocument.value = true
        _appLockEnabled.value = false
        _biometricEnabled.value = true
        _hasPin.value = false
        _autoLockTimeoutSec.value = 5
        _flagSecureEnabled.value = false
        _themeMode.value = ThemeMode.SYSTEM
        _dynamicColorEnabled.value = true
        _wifiOnlyUploads.value = false
        _cacheLimitMb.value = 0
        _autoBackupEnabled.value = false
        _autoBackupWifiOnly.value = true
        _autoBackupChargingOnly.value = false
        _e2eeEnabled.value = false
        _hasE2eePassphrase.value = false
        _photosGridColumns.value = 3
        _driveGridColumns.value = 2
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
        private const val KEY_AUTO_LOCK_TIMEOUT_SEC = "auto_lock_timeout_sec"
        private const val KEY_FLAG_SECURE = "flag_secure_enabled"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color_enabled"
        private const val KEY_WIFI_ONLY_UPLOADS = "wifi_only_uploads"
        private const val KEY_CACHE_LIMIT_MB = "cache_limit_mb"
        private const val KEY_AUTO_BACKUP_ENABLED = "auto_backup_enabled"
        private const val KEY_AUTO_BACKUP_WIFI_ONLY = "auto_backup_wifi_only"
        private const val KEY_AUTO_BACKUP_CHARGING_ONLY = "auto_backup_charging_only"
        private const val KEY_E2EE_ENABLED = "e2ee_enabled"
        private const val KEY_E2EE_PASSPHRASE = "enc_e2ee_passphrase"
        private const val KEY_PHOTOS_GRID_COLUMNS = "photos_grid_columns"
        private const val KEY_DRIVE_GRID_COLUMNS = "drive_grid_columns"
    }
}

data class ApiCredentials(
    val apiId: Int,
    val apiHash: String
)

package com.example.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Optional client-side AES-256-GCM file encryption helper.
 * Format: [4B magic "TVE1"][16B salt][12B IV][AES-256-GCM ciphertext+tag]
 */
object VaultCrypto {
    private val MAGIC = byteArrayOf('T'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 100_000
    private const val ENCRYPTED_EXT = ".tvenc"

    fun isEncryptedFileName(name: String): Boolean = name.endsWith(ENCRYPTED_EXT, ignoreCase = true)

    fun toEncryptedFileName(originalName: String): String =
        if (isEncryptedFileName(originalName)) originalName else "$originalName$ENCRYPTED_EXT"

    fun toDecryptedFileName(encryptedName: String): String =
        if (isEncryptedFileName(encryptedName)) encryptedName.dropLast(ENCRYPTED_EXT.length) else encryptedName

    fun hasMagicHeader(file: File): Boolean {
        if (!file.exists() || file.length() < MAGIC.size + SALT_LEN + IV_LEN + 16) return false
        return runCatching {
            FileInputStream(file).use { input ->
                val header = ByteArray(MAGIC.size)
                input.read(header) == MAGIC.size && header.contentEquals(MAGIC)
            }
        }.getOrDefault(false)
    }

    fun encryptFile(source: File, destination: File, passphrase: String): File {
        val random = SecureRandom()
        val salt = ByteArray(SALT_LEN).also { random.nextBytes(it) }
        val iv = ByteArray(IV_LEN).also { random.nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))

        FileOutputStream(destination).use { out ->
            out.write(MAGIC)
            out.write(salt)
            out.write(iv)
            CipherOutputStream(out, cipher).use { cos ->
                FileInputStream(source).use { input ->
                    input.copyTo(cos, bufferSize = 128 * 1024)
                }
            }
        }
        return destination
    }

    fun decryptFile(source: File, destination: File, passphrase: String): File {
        FileInputStream(source).use { input ->
            val magic = ByteArray(MAGIC.size)
            if (input.read(magic) != MAGIC.size || !magic.contentEquals(MAGIC)) {
                throw IllegalArgumentException("File is not a valid TeleVault encrypted file.")
            }
            val salt = ByteArray(SALT_LEN)
            if (input.read(salt) != SALT_LEN) throw IllegalArgumentException("Corrupted encryption header (salt).")
            val iv = ByteArray(IV_LEN)
            if (input.read(iv) != IV_LEN) throw IllegalArgumentException("Corrupted encryption header (IV).")

            val key = deriveKey(passphrase, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))

            CipherInputStream(input, cipher).use { cis ->
                FileOutputStream(destination).use { out ->
                    cis.copyTo(out, bufferSize = 128 * 1024)
                }
            }
        }
        return destination
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val bytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES")
    }
}

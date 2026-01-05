package com.ben.amori.util

import android.util.Base64
import android.util.Log
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object CryptoHelper {
    private const val TAG = "CryptoHelper"
    private const val AES_ALGORITHM = "AES"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_IV_LENGTH = 12 // 96 bits
    private const val GCM_TAG_LENGTH = 128 // 128 bits
    private const val KEY_LENGTH = 32 // 256 bits

    fun generateKey(): String {
        val keyBytes = ByteArray(KEY_LENGTH)
        SecureRandom().nextBytes(keyBytes)
        return Base64.encodeToString(keyBytes, Base64.NO_WRAP) // Use NO_WRAP to avoid line breaks
    }

    @Throws(Exception::class)
    fun encrypt(plainText: String, base64Key: String): String {
        if (plainText.isEmpty()) {
            Log.w(TAG, "Attempting to encrypt empty string")
            return ""
        }

        if (base64Key.isEmpty()) {
            throw IllegalArgumentException("Encryption key cannot be empty")
        }

        try {
            val keyBytes = Base64.decode(base64Key, Base64.NO_WRAP)
            if (keyBytes.size != KEY_LENGTH) {
                throw IllegalArgumentException("Invalid key length: expected $KEY_LENGTH bytes, got ${keyBytes.size}")
            }

            val secretKey = SecretKeySpec(keyBytes, AES_ALGORITHM)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)

            val iv = ByteArray(GCM_IV_LENGTH)
            SecureRandom().nextBytes(iv)

            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
            val cipherText = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))

            val combined = iv + cipherText
            return Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed", e)
            throw Exception("Encryption failed: ${e.message}", e)
        }
    }

    @Throws(Exception::class)
    fun decrypt(encryptedText: String, base64Key: String): String {
        if (encryptedText.isEmpty()) {
            Log.w(TAG, "Attempting to decrypt empty string")
            return ""
        }

        if (base64Key.isEmpty()) {
            throw IllegalArgumentException("Decryption key cannot be empty")
        }

        try {
            val keyBytes = Base64.decode(base64Key, Base64.NO_WRAP)
            if (keyBytes.size != KEY_LENGTH) {
                throw IllegalArgumentException("Invalid key length: expected $KEY_LENGTH bytes, got ${keyBytes.size}")
            }

            val combined = Base64.decode(encryptedText, Base64.NO_WRAP)
            if (combined.size < GCM_IV_LENGTH + 16) { // Minimum size: IV + 16-byte auth tag
                throw IllegalArgumentException("Encrypted data too short")
            }

            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val cipherText = combined.copyOfRange(GCM_IV_LENGTH, combined.size)

            val secretKey = SecretKeySpec(keyBytes, AES_ALGORITHM)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))

            val plainText = cipher.doFinal(cipherText)
            return String(plainText, Charsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Decryption failed", e)
            throw Exception("Decryption failed: ${e.message}", e)
        }
    }

    // Utility function to validate if a string is a valid base64 key
    fun isValidKey(base64Key: String?): Boolean {
        if (base64Key.isNullOrEmpty()) return false

        return try {
            val keyBytes = Base64.decode(base64Key, Base64.NO_WRAP)
            keyBytes.size == KEY_LENGTH
        } catch (e: Exception) {
            false
        }
    }

    // Utility function to check if encrypted text is valid format
    fun isValidEncryptedText(encryptedText: String?): Boolean {
        if (encryptedText.isNullOrEmpty()) return false

        return try {
            val combined = Base64.decode(encryptedText, Base64.NO_WRAP)
            combined.size >= GCM_IV_LENGTH + 16 // Minimum: IV + auth tag
        } catch (e: Exception) {
            false
        }
    }


    @Throws(Exception::class)
    fun encryptBytes(data: ByteArray, base64Key: String): ByteArray {
        if (data.isEmpty()) {
            throw IllegalArgumentException("Data to encrypt cannot be empty")
        }

        if (base64Key.isEmpty()) {
            throw IllegalArgumentException("Encryption key cannot be empty")
        }

        try {
            val keyBytes = Base64.decode(base64Key, Base64.NO_WRAP)
            if (keyBytes.size != KEY_LENGTH) {
                throw IllegalArgumentException("Invalid key length: expected $KEY_LENGTH bytes, got ${keyBytes.size}")
            }

            val secretKey = SecretKeySpec(keyBytes, AES_ALGORITHM)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)

            val iv = ByteArray(GCM_IV_LENGTH)
            SecureRandom().nextBytes(iv)

            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))
            val cipherData = cipher.doFinal(data)

            return iv + cipherData
        } catch (e: Exception) {
            Log.e(TAG, "Bytes encryption failed", e)
            throw Exception("Bytes encryption failed: ${e.message}", e)
        }
    }

    @Throws(Exception::class)
    fun decryptBytes(encryptedData: ByteArray, base64Key: String): ByteArray {
        if (encryptedData.isEmpty()) {
            throw IllegalArgumentException("Encrypted data cannot be empty")
        }

        if (base64Key.isEmpty()) {
            throw IllegalArgumentException("Decryption key cannot be empty")
        }

        try {
            val keyBytes = Base64.decode(base64Key, Base64.NO_WRAP)
            if (keyBytes.size != KEY_LENGTH) {
                throw IllegalArgumentException("Invalid key length: expected $KEY_LENGTH bytes, got ${keyBytes.size}")
            }

            if (encryptedData.size < GCM_IV_LENGTH + 16) {
                throw IllegalArgumentException("Encrypted data too short")
            }

            val iv = encryptedData.copyOfRange(0, GCM_IV_LENGTH)
            val cipherData = encryptedData.copyOfRange(GCM_IV_LENGTH, encryptedData.size)

            val secretKey = SecretKeySpec(keyBytes, AES_ALGORITHM)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH, iv))

            return cipher.doFinal(cipherData)
        } catch (e: Exception) {
            Log.e(TAG, "Bytes decryption failed", e)
            throw Exception("Bytes decryption failed: ${e.message}", e)
        }
    }
}
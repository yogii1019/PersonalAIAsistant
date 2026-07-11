package com.example.data.repository

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecureStorage {
    private const val TAG = "SecureStorage"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "NovaSecureKey"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFS_NAME = "nova_secure_prefs"

    init {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            if (!keyStore.containsAlias(ALIAS)) {
                val keyGenerator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES,
                    ANDROID_KEYSTORE
                )
                val spec = KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
                keyGenerator.init(spec)
                keyGenerator.generateKey()
                Log.d(TAG, "Generated secure master key in KeyStore.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error initializing Android Keystore. Falling back to software obfuscation.", e)
        }
    }

    private fun getSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            keyStore.load(null)
            keyStore.getKey(ALIAS, null) as? SecretKey
        } catch (e: Exception) {
            Log.e(TAG, "Failed to retrieve SecretKey from KeyStore.", e)
            null
        }
    }

    fun encryptString(context: Context, key: String, plainText: String) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val secretKey = getSecretKey()
        if (secretKey == null) {
            // Software obfuscation fallback if Keystore fails
            val obfuscated = Base64.encodeToString(plainText.toByteArray(StandardCharsets.UTF_8), Base64.DEFAULT)
            sharedPrefs.edit().putString(key, obfuscated).putString("${key}_iv", "fallback").apply()
            return
        }

        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val encryptedBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
            
            val encryptedString = Base64.encodeToString(encryptedBytes, Base64.NO_WRAP)
            val ivString = Base64.encodeToString(iv, Base64.NO_WRAP)

            sharedPrefs.edit()
                .putString(key, encryptedString)
                .putString("${key}_iv", ivString)
                .apply()
            Log.d(TAG, "Successfully encrypted and saved key: $key")
        } catch (e: Exception) {
            Log.e(TAG, "Encryption failed for $key", e)
            // Save obfuscated as a last-resort fallback
            val obfuscated = Base64.encodeToString(plainText.toByteArray(StandardCharsets.UTF_8), Base64.DEFAULT)
            sharedPrefs.edit().putString(key, obfuscated).putString("${key}_iv", "fallback").apply()
        }
    }

    fun decryptString(context: Context, key: String, defaultValue: String = ""): String {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encryptedString = sharedPrefs.getString(key, null) ?: return defaultValue
        val ivString = sharedPrefs.getString("${key}_iv", null) ?: return defaultValue

        if (ivString == "fallback") {
            return try {
                val decoded = Base64.decode(encryptedString, Base64.DEFAULT)
                String(decoded, StandardCharsets.UTF_8)
            } catch (e: Exception) {
                defaultValue
            }
        }

        val secretKey = getSecretKey() ?: return defaultValue

        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv = Base64.decode(ivString, Base64.NO_WRAP)
            val gcmSpec = GCMParameterSpec(128, iv)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, gcmSpec)

            val encryptedBytes = Base64.decode(encryptedString, Base64.NO_WRAP)
            val decryptedBytes = cipher.doFinal(encryptedBytes)
            String(decryptedBytes, StandardCharsets.UTF_8)
        } catch (e: Exception) {
            Log.e(TAG, "Decryption failed for $key, trying fallback decoding...", e)
            try {
                val decoded = Base64.decode(encryptedString, Base64.DEFAULT)
                String(decoded, StandardCharsets.UTF_8)
            } catch (fallbackEx: Exception) {
                defaultValue
            }
        }
    }

    fun clearKey(context: Context, key: String) {
        val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        sharedPrefs.edit().remove(key).remove("${key}_iv").apply()
    }
}

package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecureStorage {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "NovaSecureKey"
    private const val PREFS_NAME = "nova_secure_prefs"

    private fun getSecretKey(): SecretKey? = try {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
        keyStore.load(null)
        if (!keyStore.containsAlias(ALIAS)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            generator.init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generator.generateKey()
        } else {
            keyStore.getKey(ALIAS, null) as? SecretKey
        }
    } catch (_: Exception) {
        null
    }

    private fun store(context: Context) = SecurePreferenceStore(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE), ::getSecretKey
    )

    @Synchronized
    fun encryptString(context: Context, key: String, plainText: String): Boolean =
        store(context).write(key, plainText)

    @Synchronized
    fun decryptString(context: Context, key: String, defaultValue: String = ""): String =
        store(context).read(key, defaultValue)

    @Synchronized
    fun clearKey(context: Context, key: String): Boolean = store(context).remove(key)
}

/** Keeps the original AES-GCM format; legacy reversible entries are never returned without migration. */
internal class SecurePreferenceStore(
    private val prefs: SharedPreferences,
    private val keyProvider: () -> SecretKey?
) {
    fun write(key: String, value: String): Boolean = try {
        if (value.isEmpty()) {
            remove(key)
        } else {
            val secret = keyProvider()
            if (secret == null) {
                false
            } else {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, secret)
                val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
                prefs.edit()
                    .putString(key, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString("${key}_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
                    .commit()
            }
        }
    } catch (_: Exception) {
        false
    }

    fun read(key: String, defaultValue: String): String {
        val stored = prefs.getString(key, null) ?: return defaultValue
        val iv = prefs.getString("${key}_iv", null) ?: return defaultValue
        if (iv == "fallback") {
            val legacy = try {
                String(Base64.decode(stored, Base64.DEFAULT), Charsets.UTF_8)
            } catch (_: Exception) {
                null
            }
            if (legacy != null && write(key, legacy)) return legacy
            // Fail closed and discard the old reversible value if secure migration fails.
            remove(key)
            return defaultValue
        }
        return try {
            val secret = keyProvider() ?: return defaultValue
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(stored, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            defaultValue
        }
    }

    fun remove(key: String): Boolean = try {
        prefs.edit().remove(key).remove("${key}_iv").commit()
    } catch (_: Exception) {
        false
    }
}

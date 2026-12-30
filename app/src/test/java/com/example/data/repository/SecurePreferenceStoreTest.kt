package com.example.data.repository

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
class SecurePreferenceStoreTest {
    private lateinit var prefs: SharedPreferences
    private lateinit var secret: SecretKey

    @Before fun setup() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("secure_store_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }

    @Test fun encryptedRoundTripUsesDifferentIv() {
        val store = SecurePreferenceStore(prefs) { secret }
        assertTrue(store.write("key", "test-secret"))
        val iv = prefs.getString("key_iv", null)
        assertNotEquals("test-secret", prefs.getString("key", null))
        assertNotEquals("fallback", iv)
        assertEquals("test-secret", store.read("key", ""))
        assertTrue(store.write("key", "test-secret"))
        assertNotEquals(iv, prefs.getString("key_iv", null))
    }

    @Test fun unavailableKeyCannotSaveOrReplaceEncryptedValue() {
        val good = SecurePreferenceStore(prefs) { secret }
        assertTrue(good.write("key", "old"))
        val unavailable = SecurePreferenceStore(prefs) { null }
        assertFalse(unavailable.write("key", "new"))
        assertFalse(unavailable.write("other", "new"))
        assertFalse(prefs.contains("other"))
        assertEquals("old", good.read("key", ""))
        assertEquals("default", unavailable.read("key", "default"))
    }

    @Test fun tamperedCiphertextIsNeverDecodedAsPlaintext() {
        val store = SecurePreferenceStore(prefs) { secret }
        assertTrue(store.write("key", "original"))
        prefs.edit().putString("key", Base64.encodeToString("forged".toByteArray(), Base64.NO_WRAP)).commit()
        assertEquals("default", store.read("key", "default"))
    }

    @Test fun legacyFallbackMigratesBeforeReturning() {
        legacyValue("secret")
        val store = SecurePreferenceStore(prefs) { secret }
        assertEquals("secret", store.read("key", ""))
        assertNotEquals("fallback", prefs.getString("key_iv", null))
        assertNotEquals(Base64.encodeToString("secret".toByteArray(), Base64.NO_WRAP), prefs.getString("key", null))
        assertEquals("secret", store.read("key", ""))
    }

    @Test fun unavailableKeyDiscardsLegacyFallback() {
        legacyValue("secret")
        val store = SecurePreferenceStore(prefs) { null }
        assertEquals("default", store.read("key", "default"))
        assertFalse(prefs.contains("key"))
        assertFalse(prefs.contains("key_iv"))
    }

    @Test fun emptyCredentialRemovesBothFields() {
        val store = SecurePreferenceStore(prefs) { secret }
        assertTrue(store.write("key", "test-secret"))
        assertTrue(SecurePreferenceStore(prefs) { null }.write("key", ""))
        assertFalse(prefs.contains("key"))
        assertFalse(prefs.contains("key_iv"))
    }

    private fun legacyValue(value: String) {
        prefs.edit().putString("key", Base64.encodeToString(value.toByteArray(), Base64.DEFAULT))
            .putString("key_iv", "fallback").commit()
    }
}

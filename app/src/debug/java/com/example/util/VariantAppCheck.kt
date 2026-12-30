package com.example.util

import android.content.Context
import android.content.Intent
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

// Compatibility with AI Studio emulator launches; never compiled into release.
internal fun installVariantAppCheck(context: Context, intent: Intent?): Boolean {
    val extra = "FIREBASE_APPCHECK_DEBUG_TOKEN"
    val token = intent?.getStringExtra(extra)
    intent?.removeExtra(extra)
    if (!token.isNullOrBlank()) {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "com.google.firebase.appcheck.debug.store.$persistenceKey", Context.MODE_PRIVATE
        )
        val key = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
        if (prefs.getString(key, null) == null && !prefs.edit().putString(key, token).commit()) {
            return false
        }
    }
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
    return true
}

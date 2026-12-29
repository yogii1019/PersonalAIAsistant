package com.example.util

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp

private val appCheckGate = AppCheckInitializationGate()

/** Local provider installation is necessary but does not prove backend attestation. */
internal fun isAppCheckConfigured(): Boolean = appCheckGate.ready

fun configureAppCheck(context: Context, intent: Intent?) {
    appCheckGate.configure {
        try {
            if (FirebaseApp.getApps(context).isEmpty() && FirebaseApp.initializeApp(context) == null) {
                false
            } else {
                installVariantAppCheck(context, intent)
            }
        } catch (_: Exception) {
            Log.e("AppCheckInit", "Unable to install App Check provider")
            false
        }
    }
}

internal class AppCheckInitializationGate {
    @Volatile
    var ready: Boolean = false
        private set

    @Synchronized
    fun configure(install: () -> Boolean): Boolean {
        if (!ready) ready = install()
        return ready
    }
}

package com.example.util

import android.content.Context
import android.content.Intent
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

internal fun installVariantAppCheck(context: Context, intent: Intent?): Boolean {
    val resId = context.resources.getIdentifier("recaptcha_site_key", "string", context.packageName)
    if (resId == 0 || context.getString(resId).isBlank()) return false
    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(RecaptchaAppCheckProviderFactory.getInstance())
    return true
}

package com.arflix.tv.util

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** This context in the language chosen in ARVIO, for an activity's `attachBaseContext`. */
fun Context.inAppLanguage(): Context {
    val tag = getSharedPreferences("app_locale", Context.MODE_PRIVATE).getString("locale_tag", null)
    if (tag.isNullOrEmpty()) return this
    val locale = Locale.forLanguageTag(tag)
    Locale.setDefault(locale)
    return createConfigurationContext(Configuration(resources.configuration).apply { setLocale(locale) })
}

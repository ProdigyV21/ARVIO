package com.arflix.tv.util

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import java.util.Locale

/**
 * Text in the app's own language for code outside the screens.
 *
 * Only the Activity runs in the language picked in Settings. The application context that view
 * models, repositories, services and workers hold keeps the language of the device, so a plain
 * `context.getString` there shows a message in the wrong language. Use [appString] with a
 * context, or [uiText] without one.
 */
object AppText {
    private const val PREFS = "app_locale"
    private const val KEY_TAG = "locale_tag"

    @Volatile private var appContext: Context? = null
    @Volatile private var language: String? = null
    @Volatile private var cached: Localized? = null

    private class Localized(
        val tag: String,
        val deviceConfiguration: Configuration,
        val resources: Resources
    )

    fun init(context: Context) {
        appContext = context
    }

    /** The language the screens are drawn in right now; null goes back to the saved choice. */
    fun setLanguage(tag: String?) {
        language = tag
    }

    /** Null until [init] ran, which is never the case in plain JVM tests. */
    fun resources(): Resources? = appContext?.let(::resources)

    fun resources(context: Context): Resources? {
        val base = context.applicationContext ?: context
        val tag = language ?: savedTag(base) ?: return null
        val device = base.resources.configuration
        // Parsers ask for text in tight loops and a localized context is expensive to make.
        cached?.let { if (it.tag == tag && it.deviceConfiguration == device) return it.resources }
        val localized = Configuration(device).apply { setLocale(appLocale(tag)) }
        val resources = base.createConfigurationContext(localized).resources
        cached = Localized(tag, Configuration(device), resources)
        return resources
    }

    /** Before the first screen, as in a worker or a boot receiver, only the saved choice is known. */
    private fun savedTag(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_TAG, null)
            ?.takeIf { it.isNotBlank() }
}

/** [Context.getString] in the language of the app instead of the language of the device. */
fun Context.appString(@StringRes id: Int, vararg args: Any?): String =
    kotlin.runCatching { AppText.resources(this)?.text(id, args) }.getOrNull()
        ?: if (args.isEmpty()) getString(id) else getString(id, *args)

/**
 * Text for code that has no context. [english] must equal the entry in `values/`; it is what
 * tests see and what remains if the resources cannot be read.
 */
fun uiText(english: String, @StringRes id: Int, vararg args: Any?): String =
    kotlin.runCatching { AppText.resources()?.text(id, args) }.getOrNull()
        ?: if (args.isEmpty()) english else String.format(Locale.US, english, *args)

private fun Resources.text(@StringRes id: Int, args: Array<out Any?>): String =
    if (args.isEmpty()) getString(id) else getString(id, *args)

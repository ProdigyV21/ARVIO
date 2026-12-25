package com.arflix.tv.ui.screens.player

import android.content.res.Resources
import androidx.core.os.ConfigurationCompat

/**
 * Languages the subtitle menu lists first: the viewer's subtitle settings, then the language of
 * the app and of the device. Most viewers never set a subtitle language, and the menu then
 * started at Albanian. Names as in [subtitleGroupName].
 */
internal fun subtitleLanguageOrder(
    preferred: String,
    secondary: String,
    appLanguage: String,
    deviceLanguage: String,
): List<String> {
    // "es-ES" is "Spanish (Spain)", while most tracks only say "Spanish".
    fun own(tag: String) = listOf(tag, tag.substringBefore('-').substringBefore('_'))
    return (listOf(preferred, secondary) + own(appLanguage) + own(deviceLanguage))
        .filter { it.isNotBlank() }
        .map(::subtitleGroupName)
        .filter { it != "Unknown" }
        .distinct()
}

internal fun subtitleLanguageRank(groupName: String, order: List<String>): Int =
    order.indexOfFirst { it.equals(groupName, ignoreCase = true) }.let { if (it < 0) order.size else it }

/** The device's language; Locale.getDefault() follows the app's own language setting. */
internal fun defaultSystemLanguage(): String =
    ConfigurationCompat.getLocales(Resources.getSystem().configuration)[0]?.toLanguageTag().orEmpty()

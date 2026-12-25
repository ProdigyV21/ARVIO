package com.arflix.tv.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R

internal const val ACCOUNT_DELETION_URL = "https://auth.arvio.tv/delete"
internal const val PRIVACY_POLICY_URL = "https://arvio.tv/privacy"

internal fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * Resolves a [SettingsMessage] against the app language. Nested messages (e.g. the EPG summary
 * inside an IPTV status line) are resolved first so they are localized too.
 */
@Composable
internal fun SettingsMessage.localizedText(): String = when (this) {
    is SettingsMessage.Raw -> text
    is SettingsMessage.Res -> {
        val args = mutableListOf<Any>()
        formatArgs.forEach { arg ->
            args += if (arg is SettingsMessage) arg.localizedText() else arg
        }
        stringResource(resourceId, *args.toTypedArray())
    }
}

/** Short preview of the poster template for a settings row: its host, or "Off". */
@Composable
internal fun customPosterTemplatePreview(value: String, maxLength: Int): String {
    if (value.isBlank()) return stringResource(R.string.custom_poster_template_off)
    val host = value.substringAfter("://").substringBefore('/')
    return if (host.length > maxLength) host.take(maxLength - 1) + "…" else host
}

@Composable
internal fun formatUserAgentPreview(value: String?, maxLength: Int): String {
    val safeValue = value.orEmpty()
    val displayValue = safeValue.ifBlank { stringResource(R.string.settings_ua_default) }
    val preview = displayValue.take(maxLength)
    return if (displayValue.length > maxLength) "$preview..." else preview
}

/** Secondary audio choices: "Off" plus every real language (no Auto/None). */
internal fun secondaryAudioLanguageOptions(audioOptions: List<String>): List<String> =
    (listOf("Off") + audioOptions.filterNot {
        it.startsWith("Auto", ignoreCase = true) || it.equals("None", ignoreCase = true) || it.equals("Off", ignoreCase = true)
    }).distinct()

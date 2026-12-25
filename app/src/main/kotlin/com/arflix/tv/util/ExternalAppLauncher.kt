package com.arflix.tv.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build

/** Opens a link an addon gave for a title in the app it belongs to (Prime Video, Netflix, …). */
internal object ExternalAppLauncher {
    /**
     * Tries [links] in order: first for an app that takes the link itself, then for a browser.
     * Returns false when nothing on the device opens any of them.
     */
    fun open(context: Context, links: List<String>): Boolean {
        val intents = links.mapNotNull { intentFor(context, it) }
        return intents.any { startInApp(context, it) } || intents.any { start(context, it) }
    }

    /** Null for a link an addon has no business opening. */
    internal fun intentFor(context: Context, link: String): Intent? {
        val scheme = Uri.parse(link).scheme?.lowercase() ?: return null
        if (scheme in BLOCKED_SCHEMES) return null
        val intent = if (scheme == "intent" || scheme == "android-app") {
            val flags = if (scheme == "intent") Intent.URI_INTENT_SCHEME else Intent.URI_ANDROID_APP_SCHEME
            val parsed = runCatching { Intent.parseUri(link, flags) }.getOrNull() ?: return null
            // The link comes from an addon: rebuilt as a plain "view this link" without its flags
            // or selector. Naming a screen of another app is fine, Android only opens public ones.
            Intent(Intent.ACTION_VIEW, parsed.data).apply {
                setPackage(parsed.`package`)
                component = parsed.component
                parsed.extras?.let(::putExtras)
            }.takeIf { it.data?.scheme?.lowercase() !in BLOCKED_SCHEMES } ?: return null
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(link))
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // ARVIO's own screens, private ones included, are not for addons to open.
        val target = intent.component ?: intent.resolveActivity(context.packageManager)
        return intent.takeIf { context.packageName !in setOf(it.`package`, target?.packageName) }
    }

    private fun startInApp(context: Context, intent: Intent): Boolean {
        val isWebLink = intent.data?.scheme?.lowercase() in WEB_SCHEMES
        if (!isWebLink || intent.`package` != null || intent.component != null) return start(context, intent)
        // Before Android 11 the plain start in the second round prefers the app over the browser.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return start(context, Intent(intent).addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER))
    }

    private fun start(context: Context, intent: Intent): Boolean {
        // Android TV without a browser sends web links to a stand-in that only shows a message.
        val target = intent.resolveActivity(context.packageManager)?.packageName
        if (target?.endsWith(TV_STAND_IN_SUFFIX) == true) return false
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private val WEB_SCHEMES = setOf("http", "https")
    private val BLOCKED_SCHEMES = setOf("file", "content", "javascript", "data", "about", "blob")
    private const val TV_STAND_IN_SUFFIX = ".frameworkpackagestubs"
}

package com.arflix.tv.ui.screens.player.dubbing

import com.arflix.tv.ui.screens.player.dubbing.local.LocalDub
import com.arflix.tv.util.normalizeLanguageCode
import com.arflix.tv.util.subtitleLanguageServes
import java.util.Locale

/** Who makes the dub. */
internal enum class DubEngine {
    /** This device, for free; see [com.arflix.tv.ui.screens.player.dubbing.local.LocalDub]. */
    LOCAL,
    /** Google, billed to the user's own key; see [GeminiDubStudio]. Not offered at the moment, see [dubEngines]. */
    GOOGLE,
    /** Google as well, free with a key that has no billing; see [FreeDubStudio]. */
    GOOGLE_FREE,
}

/** What dubbing needs to run. */
internal class DubbingSetup(
    val engine: DubEngine,
    /** Empty for [DubEngine.LOCAL], and for [DubEngine.GOOGLE_FREE] as long as the viewer has no key for that; see [needsKey]. */
    val apiKey: String,
    /** BCP-47 code of the language to speak. */
    val languageCode: String,
    /** Its English name, as the player's menus use it. */
    val languageName: String,
    val title: String,
    val overview: String,
) {
    /** Whoever chooses it is told how to get the key. */
    val needsKey: Boolean get() = engine == DubEngine.GOOGLE_FREE && apiKey.isBlank()

    /** Tells the dubs of one film apart. */
    val key: String
        get() = when (engine) {
            DubEngine.LOCAL -> "$languageCode|$LOCAL"
            DubEngine.GOOGLE -> languageCode
            DubEngine.GOOGLE_FREE -> "$languageCode|free"
        }

    private companion object {
        /** Another name once the local dub has become better, so that what was kept of it before is made again. */
        const val LOCAL = "local-4"
    }
}

/** The dubbing rows under the audio tracks of the player's menus: each language, and under it the one to dub again. */
class DubbingMenu(val rows: List<Row>) {
    class Row(
        val label: String,
        val detail: String,
        val isOn: Boolean,
        /** Does something once, and is not on or off. */
        val isAction: Boolean,
        val onClick: () -> Unit,
    )

    val isOn: Boolean get() = rows.any { it.isOn }

    /** OK on one of the [rows]; nothing for any other number. */
    fun choose(row: Int) {
        rows.getOrNull(row)?.onClick?.invoke()
    }
}

/**
 * The languages to offer, as codes: the [preferred] subtitle language and the [secondary] one (empty
 * when off, and "Forced" is no language either), or that of the [device] when there is neither.
 */
internal fun dubbingLanguages(preferred: String, secondary: String, device: Locale): List<String> =
    listOf(preferred, secondary)
        .map(::normalizeLanguageCode)
        .filter { it.isNotEmpty() && it != "forced" }
        .ifEmpty { listOf(normalizeLanguageCode(device.language)) }
        // Android's older code for Hebrew.
        .map { if (it == "iw") "he" else it }
        .distinct()

/**
 * Who can dub into a language. Google is there for everybody: whoever has no key for it yet is told so
 * when they choose it, and otherwise they would never know of it; see [DubbingSetup.needsKey].
 * [hasLocal]: this device can make its own, and the viewer has asked for that in Settings.
 */
internal fun dubEngines(languageCode: String, hasLocal: Boolean): List<DubEngine> =
    listOfNotNull(
        DubEngine.GOOGLE_FREE,
        DubEngine.LOCAL.takeIf { hasLocal && languageCode in LocalDub.languages },
    )

/** Whether a film whose sound is in [filmLanguage] ("en", "en-us", or null when it is not known) is in the language [code] already. */
internal fun isSpokenIn(filmLanguage: String?, code: String): Boolean =
    filmLanguage != null && subtitleLanguageServes(filmLanguage, normalizeLanguageCode(code))

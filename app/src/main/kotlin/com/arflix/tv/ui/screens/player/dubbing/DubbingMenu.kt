package com.arflix.tv.ui.screens.player.dubbing

import com.arflix.tv.ui.screens.player.dubbing.local.LocalDub
import com.arflix.tv.util.normalizeLanguageCode
import com.arflix.tv.util.subtitleLanguageServes
import java.util.Locale

/** Who makes the dub. */
internal enum class DubEngine {
    /** This device, for free; see [com.arflix.tv.ui.screens.player.dubbing.local.LocalDub]. */
    LOCAL,
    /** Google, billed to the user's own key; see [GeminiDubStudio]. */
    GOOGLE,
}

/** What dubbing needs to run. */
internal class DubbingSetup(
    val engine: DubEngine,
    /** Empty for [DubEngine.LOCAL]. */
    val apiKey: String,
    /** BCP-47 code of the language to speak. */
    val languageCode: String,
    /** Its English name, as the player's menus use it. */
    val languageName: String,
    val title: String,
    val overview: String,
) {
    /** Tells the dubs of one film apart. */
    val key: String get() = if (engine == DubEngine.LOCAL) "$languageCode|$LOCAL" else languageCode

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

/** Who can dub into a language: the free one first. */
internal fun dubEngines(languageCode: String, hasGoogle: Boolean): List<DubEngine> = listOfNotNull(
    DubEngine.LOCAL.takeIf { languageCode in LocalDub.languages },
    DubEngine.GOOGLE.takeIf { hasGoogle },
)

/** A language the user reads subtitles in. [name]: in English, as the player's menus use it. */
internal data class DubLanguage(val code: String, val name: String)

/** What a film can be dubbed with: [setups], one for each dub, into the [languages] of the user. */
internal class DubbingOffer(val languages: List<DubLanguage>, val setups: List<DubbingSetup>) {
    companion object {
        /** For what cannot be dubbed at all. */
        val NONE = DubbingOffer(emptyList(), emptyList())
    }
}

/** Whether a film whose sound is in [filmLanguage] ("en", "en-us", or null when it is not known) is in the language [code] already. */
internal fun isSpokenIn(filmLanguage: String?, code: String): Boolean =
    filmLanguage != null && subtitleLanguageServes(filmLanguage, normalizeLanguageCode(code))

/**
 * Those of the user's [languages] to name when the free dub [speaks] none of them; empty when it
 * does, and where there is nothing to dub because the film is in that language ([filmLanguage]).
 */
internal fun languagesWithoutLocalDub(languages: List<DubLanguage>, filmLanguage: String?, speaks: List<String>): List<DubLanguage> {
    val wanted = languages.filterNot { isSpokenIn(filmLanguage, it.code) }
    return if (speaks.isEmpty() || wanted.any { it.code in speaks }) emptyList() else wanted
}

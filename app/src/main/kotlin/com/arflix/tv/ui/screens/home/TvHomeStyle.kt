package com.arflix.tv.ui.screens.home

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.repository.CloudSyncRepository.CloudProfileSettings
import com.arflix.tv.util.HOME_PRESENTATION_VERSION
import com.arflix.tv.util.profilesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException

/** Per-profile: the card Home ([TvHomeStyle.CARDS] or [TvHomeStyle.CARDS_HERO]) instead of the classic one. */
internal const val NETFLIX_HOME_STYLE_KEY = "netflix_home_style"

/**
 * Per-profile: the card Home draws the focused title full screen behind its rows, with a
 * hero of its details above them, instead of the "For you" banner. Only read with [NETFLIX_HOME_STYLE_KEY] on.
 */
internal const val NETFLIX_HOME_BACKDROP_KEY = "netflix_home_backdrop"

/** The three TV Home styles, stored as the two profile toggles above. [id] is what the cloud stores. */
enum class TvHomeStyle(val id: String) {
    /** Full-screen hero of the focused card with the rows below it. */
    CLASSIC("classic"),
    /** Cards that open wide, under the "For you" banner. */
    CARDS("cards"),
    /** Cards that open wide, over a full-screen hero of the focused title with its details. The default for new profiles. */
    CARDS_HERO("cards_hero");

    fun next(): TvHomeStyle = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(netflixHomeStyle: Boolean, netflixHomeBackdrop: Boolean): TvHomeStyle = when {
            !netflixHomeStyle -> CLASSIC
            netflixHomeBackdrop -> CARDS_HERO
            else -> CARDS
        }

        fun fromId(id: String?): TvHomeStyle? = entries.firstOrNull { it.id == id }
    }
}

private fun styleKey(profileId: String) = booleanPreferencesKey("profile_${profileId}_$NETFLIX_HOME_STYLE_KEY")
private fun backdropKey(profileId: String) = booleanPreferencesKey("profile_${profileId}_$NETFLIX_HOME_BACKDROP_KEY")

/**
 * The style of [profileId]. Nothing stored means a new profile, which starts on [TvHomeStyle.CARDS_HERO]:
 * [TvHomeStyleMigration] stored the style of every profile from before that default.
 */
internal fun storedTvHomeStyle(prefs: Preferences, profileId: String): TvHomeStyle =
    TvHomeStyle.of(prefs[styleKey(profileId)] ?: true, prefs[backdropKey(profileId)] ?: true)

internal fun MutablePreferences.storeTvHomeStyle(profileId: String, style: TvHomeStyle) {
    this[styleKey(profileId)] = style != TvHomeStyle.CLASSIC
    // Classic does not use the backdrop toggle, so it keeps its value.
    if (style != TvHomeStyle.CLASSIC) this[backdropKey(profileId)] = style == TvHomeStyle.CARDS_HERO
}

/**
 * Takes the cloud's style from the two toggles every app version writes, so a change made on an app
 * that does not know `tvHomeStyle` counts too. A payload without them keeps the local style.
 */
internal fun restoreTvHomeStyle(prefs: MutablePreferences, profileId: String, state: CloudProfileSettings) {
    // Before the 2.3 presentation the toggle held an old default, see restoreHomePresentation.
    val style = state.netflixHomeStyle.takeIf { state.homePresentationVersion >= HOME_PRESENTATION_VERSION }
    style?.let { prefs[styleKey(profileId)] = it }
    val backdrop = state.netflixHomeBackdrop
    when {
        backdrop != null -> prefs[backdropKey(profileId)] = backdrop
        // Written by an app from before Cards + hero existed: this profile is not new, it looked like Cards.
        style != null && backdropKey(profileId) !in prefs -> prefs[backdropKey(profileId)] = false
    }
}

/**
 * Keeps every existing profile on the Home it has, once. Until now a profile without a stored
 * choice showed [TvHomeStyle.CARDS]; that is written down here, because a missing value now means
 * a new profile. Whether someone picked Cards or never opened the setting cannot be told apart:
 * account sync also stored the old default as if it was chosen.
 */
internal class TvHomeStyleMigration(
    private val existingProfileIds: suspend () -> List<String>
) : DataMigration<Preferences> {
    constructor(context: Context) : this({ storedProfileIds(context.profilesDataStore.data.first()) })

    override suspend fun shouldMigrate(currentData: Preferences): Boolean = (currentData[VERSION_KEY] ?: 0) < VERSION

    override suspend fun migrate(currentData: Preferences): Preferences {
        val ids = try {
            existingProfileIds()
        } catch (e: IOException) {
            // Unreadable profiles must not make the settings unreadable as well.
            emptyList()
        }
        val styled = currentData.asMap().keys.map { it.name }
            .filter { it.startsWith("profile_") && it.endsWith("_$NETFLIX_HOME_STYLE_KEY") }
            .map { it.removePrefix("profile_").removeSuffix("_$NETFLIX_HOME_STYLE_KEY") }
        return currentData.toMutablePreferences().apply {
            for (id in (ids + styled).distinct()) {
                if (backdropKey(id) !in this) this[backdropKey(id)] = false
            }
            this[VERSION_KEY] = VERSION
        }
    }

    override suspend fun cleanUp() = Unit

    internal companion object {
        // Test builds of 26 and 27 December 2026 also wrote version 1; what they show stays as it is.
        private const val VERSION = 1
        private val VERSION_KEY = intPreferencesKey("tv_home_style_default_version")

        /** The ids in ProfileRepository's stored list. */
        fun storedProfileIds(profiles: Preferences): List<String> = try {
            val list = JSONArray(profiles[stringPreferencesKey("profiles")] ?: "[]")
            (0 until list.length()).mapNotNull { list.optJSONObject(it)?.optString("id")?.takeIf(String::isNotBlank) }
        } catch (e: JSONException) {
            emptyList()
        }
    }
}

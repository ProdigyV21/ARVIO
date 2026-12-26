package com.arflix.tv.ui.screens.home

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import org.json.JSONObject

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
    /** Cards that open wide, over a full-screen hero of the focused title with its details. The default. */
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

/** The style of [profileId]; [TvHomeStyle.CARDS_HERO] until the profile picks another one. */
internal fun storedTvHomeStyle(prefs: Preferences, profileId: String): TvHomeStyle =
    TvHomeStyle.of(prefs[styleKey(profileId)] ?: true, prefs[backdropKey(profileId)] ?: true)

private fun MutablePreferences.storeTvHomeStyle(profileId: String, style: TvHomeStyle) {
    this[styleKey(profileId)] = style != TvHomeStyle.CLASSIC
    // Classic does not use the backdrop toggle, so it keeps its value.
    if (style != TvHomeStyle.CLASSIC) this[backdropKey(profileId)] = style == TvHomeStyle.CARDS_HERO
}

/**
 * Takes the cloud's style. Apps from before [TvHomeStyleMigration] only sync the two old toggles,
 * so a missing (or unknown) value keeps the local style: they must not undo the switch.
 */
internal fun restoreTvHomeStyle(prefs: MutablePreferences, profileId: String, cloudValue: String?) {
    TvHomeStyle.fromId(cloudValue)?.let { prefs.storeTvHomeStyle(profileId, it) }
}

/**
 * Moves every existing profile to [TvHomeStyle.CARDS_HERO], once. A style picked afterwards stays,
 * also when it was picked on another device that updated earlier: the last synced account copy
 * ([CLOUD_BASE_KEY]) already holds that choice.
 */
internal class TvHomeStyleMigration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean = (currentData[VERSION_KEY] ?: 0) < VERSION

    override suspend fun migrate(currentData: Preferences): Preferences =
        currentData.toMutablePreferences().apply {
            currentData.asMap().keys.map { it.name }
                .filter { name -> name.startsWith("profile_") && TOGGLES.any { name.endsWith("_$it") } }
                .forEach { this[booleanPreferencesKey(it)] = true }
            chosenElsewhere(currentData).forEach { (profileId, style) -> storeTvHomeStyle(profileId, style) }
            this[VERSION_KEY] = VERSION
        }

    override suspend fun cleanUp() = Unit

    private fun chosenElsewhere(prefs: Preferences): Map<String, TvHomeStyle> {
        val base = prefs[CLOUD_BASE_KEY]?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return emptyMap()
        return base.keys().asSequence()
            .filter { it.startsWith("p:") && it.endsWith(":$CLOUD_FIELD") }
            .mapNotNull { key ->
                TvHomeStyle.fromId(base.optString(key))?.let { key.removePrefix("p:").removeSuffix(":$CLOUD_FIELD") to it }
            }
            .toMap()
    }

    private companion object {
        const val VERSION = 1
        const val CLOUD_FIELD = "tvHomeStyle"
        val VERSION_KEY = intPreferencesKey("tv_home_style_default_version")
        /** CloudSyncRepository's last synced value of every merged field. */
        val CLOUD_BASE_KEY = stringPreferencesKey("cloud_sync_field_base")
        val TOGGLES = listOf(NETFLIX_HOME_STYLE_KEY, NETFLIX_HOME_BACKDROP_KEY)
    }
}

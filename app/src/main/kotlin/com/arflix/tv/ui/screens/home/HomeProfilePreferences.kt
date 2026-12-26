package com.arflix.tv.ui.screens.home

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.util.IPTV_FAVORITES_ON_HOME
import com.arflix.tv.util.WATCHLIST_ON_HOME
import com.arflix.tv.util.resolveAppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Per-profile toggle for the Netflix-style TV Home (billboard + expanding row cards). */
internal const val NETFLIX_HOME_STYLE_KEY = "netflix_home_style"

/**
 * Per-profile: the card Home draws the focused title full screen behind its rows, with a
 * hero of its details above them, instead of the "For you" banner. Only read with [NETFLIX_HOME_STYLE_KEY] on.
 */
internal const val NETFLIX_HOME_BACKDROP_KEY = "netflix_home_backdrop"

/** Seconds a title stays focused before its trailer fades in, until the user picks another value. */
const val DEFAULT_TRAILER_DELAY_SECONDS = 2

internal data class HomeProfilePreferences(
    val trailerAutoPlay: Boolean,
    val trailerSoundEnabled: Boolean,
    val trailerDelaySeconds: Int,
    val trailerInCards: Boolean,
    val netflixHomeStyle: Boolean,
    val netflixHomeBackdrop: Boolean = false,
    val homeBillboard: HomeBillboardConfig = HomeBillboardConfig.DEFAULT,
    val showBudget: Boolean,
    val iptvFavoritesOnHome: Boolean,
    val watchlistOnHome: Boolean,
    val clockFormat: String,
    val smoothScrolling: Boolean,
    val contentLanguage: String
)

internal fun readHomeProfilePreferences(
    preferences: Preferences,
    profileId: String
): HomeProfilePreferences {
    val prefix = "profile_${profileId}_"
    val contentLang = resolveAppLanguage(preferences, profileId)
    return HomeProfilePreferences(
        trailerAutoPlay = preferences[booleanPreferencesKey("${prefix}trailer_auto_play")] ?: true,
        trailerSoundEnabled = preferences[booleanPreferencesKey("${prefix}trailer_sound_enabled")] ?: false,
        trailerDelaySeconds = preferences[stringPreferencesKey("${prefix}trailer_delay_seconds")]
            ?.toIntOrNull() ?: DEFAULT_TRAILER_DELAY_SECONDS,
        trailerInCards = preferences[booleanPreferencesKey("${prefix}trailer_in_cards")] ?: true,
        netflixHomeStyle = preferences[booleanPreferencesKey("$prefix$NETFLIX_HOME_STYLE_KEY")] ?: true,
        netflixHomeBackdrop = preferences[booleanPreferencesKey("$prefix$NETFLIX_HOME_BACKDROP_KEY")] ?: false,
        homeBillboard = HomeBillboardConfig.decode(storedHomeBillboard(preferences, profileId)),
        showBudget = preferences[booleanPreferencesKey("${prefix}show_budget_on_home")] ?: true,
        iptvFavoritesOnHome = preferences[
            booleanPreferencesKey("$prefix$IPTV_FAVORITES_ON_HOME")
        ] ?: true,
        watchlistOnHome = preferences[booleanPreferencesKey("$prefix$WATCHLIST_ON_HOME")] ?: false,
        clockFormat = preferences[stringPreferencesKey("${prefix}clock_format")] ?: "24h",
        smoothScrolling = preferences[booleanPreferencesKey("${prefix}smooth_scrolling")] ?: false,
        contentLanguage = contentLang
    )
}

internal fun observeHomeProfilePreferences(
    activeProfileId: Flow<String>,
    preferences: Flow<Preferences>
): Flow<HomeProfilePreferences> = activeProfileId
    .combine(preferences) { profileId, profilePreferences ->
        readHomeProfilePreferences(profilePreferences, profileId)
    }
    .distinctUntilChanged()

/** The three TV Home styles, stored as the two profile toggles above. */
enum class TvHomeStyle {
    /** Full-screen hero of the focused card with the rows below it. */
    CLASSIC,
    /** Cards that open wide, under the "For you" banner. */
    CARDS,
    /** Cards that open wide, over a full-screen hero of the focused title with its details. */
    CARDS_HERO;

    fun next(): TvHomeStyle = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(netflixHomeStyle: Boolean, netflixHomeBackdrop: Boolean): TvHomeStyle = when {
            !netflixHomeStyle -> CLASSIC
            netflixHomeBackdrop -> CARDS_HERO
            else -> CARDS
        }
    }
}

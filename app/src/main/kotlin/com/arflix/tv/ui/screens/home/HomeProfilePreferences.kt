package com.arflix.tv.ui.screens.home

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.util.CHANNEL_PREVIEWS_ON_HOME
import com.arflix.tv.util.IPTV_FAVORITES_ON_HOME
import com.arflix.tv.util.WATCHLIST_ON_HOME
import com.arflix.tv.util.resolveAppLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Seconds a title stays focused before its trailer fades in, until the user picks another value. */
const val DEFAULT_TRAILER_DELAY_SECONDS = 2

internal data class HomeProfilePreferences(
    val trailerAutoPlay: Boolean,
    val trailerSoundEnabled: Boolean,
    val trailerDelaySeconds: Int,
    val trailerInCards: Boolean,
    val netflixHomeStyle: Boolean,
    val netflixHomeBackdrop: Boolean = true,
    val homeBillboard: HomeBillboardConfig = HomeBillboardConfig.DEFAULT,
    val showBudget: Boolean,
    val iptvFavoritesOnHome: Boolean,
    val channelPreviewsOnHome: Boolean = true,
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
        netflixHomeBackdrop = preferences[booleanPreferencesKey("$prefix$NETFLIX_HOME_BACKDROP_KEY")] ?: true,
        homeBillboard = HomeBillboardConfig.decode(storedHomeBillboard(preferences, profileId)),
        showBudget = preferences[booleanPreferencesKey("${prefix}show_budget_on_home")] ?: true,
        iptvFavoritesOnHome = preferences[
            booleanPreferencesKey("$prefix$IPTV_FAVORITES_ON_HOME")
        ] ?: true,
        channelPreviewsOnHome = preferences[booleanPreferencesKey("$prefix$CHANNEL_PREVIEWS_ON_HOME")] ?: true,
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

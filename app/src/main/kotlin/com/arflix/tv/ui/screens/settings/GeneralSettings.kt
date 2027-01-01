package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.R
import com.arflix.tv.data.model.AnimeStructuringStyle
import com.arflix.tv.ui.components.SettingsGroupTitle
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.SettingsRowPlacement
import com.arflix.tv.ui.components.SettingsToggleRow
import com.arflix.tv.ui.components.dimmedSettingsRow
import com.arflix.tv.ui.skin.accentColorFromName

@Composable
internal fun navigationVisibilityTitle(section: String): String = stringResource(when (section) {
    "search" -> R.string.navigation_show_search
    "watchlist" -> R.string.navigation_show_library
    "news" -> R.string.navigation_show_news
    "music" -> R.string.navigation_show_music_tv
    "music_phone" -> R.string.navigation_show_music_phone
    else -> R.string.navigation_show_tv
})

@Composable
internal fun TvGeneralSettingsRows(
    section: String,
    uiState: SettingsUiState,
    onOpenLink: (Int) -> Unit,
    defaultSubtitle: String,
    secondarySubtitle: String = "Off",
    defaultAudioLanguage: String,
    contentLanguage: String = "en-US",
    dnsProvider: String,
    cardLayoutMode: String,
    frameRateMatchingMode: String,
    autoPlayNext: Boolean,
    autoPlaySingleSource: Boolean,
    autoPlayMinQuality: String,
    autoPlayMaxQuality: String,
    autoPlayMaxSizeGb: Int,
    subtitleSize: String = "Medium",
    subtitleColor: String = "White",
    subtitleOffset: String = "Low",
    subtitleStyle: String = "Bold",
    subtitleOutlineColor: String = "Black",
    subtitleFont: String = "System",
    deviceModeOverride: String = "auto",
    oledBlackBackground: Boolean = false,
    clockFormat: String = "24h",
    showBudget: Boolean = true,
    showEpisodeRatings: Boolean = false,
    animeStructuringStyle: AnimeStructuringStyle = AnimeStructuringStyle.BROADCAST,
    smoothScrolling: Boolean = true,
    spoilerBlurEnabled: Boolean = false,
    accentColor: String = "White",
    volumeBoostDb: Int = 0,
    focusedIndex: Int,
    onSubtitleClick: () -> Unit,
    onSecondarySubtitleClick: () -> Unit = {},
    onAudioLanguageClick: () -> Unit,
    onCardLayoutToggle: () -> Unit,
    onFrameRateMatchingClick: () -> Unit,
    onDnsProviderClick: () -> Unit,
    onAutoPlayToggle: (Boolean) -> Unit,
    onAutoPlaySingleSourceToggle: (Boolean) -> Unit,
    onAutoPlayMinQualityClick: () -> Unit,
    onAutoPlayMaxQualityClick: () -> Unit,
    onAutoPlayMaxSizeClick: () -> Unit,
    onDeviceModeClick: () -> Unit = {},
    onContentLanguageClick: () -> Unit = {},
    onOledBlackBackgroundToggle: (Boolean) -> Unit = {},
    onClockFormatClick: () -> Unit = {},
    onShowBudgetToggle: (Boolean) -> Unit = {},
    onShowEpisodeRatingsToggle: (Boolean) -> Unit = {},
    onAnimeStructuringStyleToggle: () -> Unit = {},
    onSmoothScrollingToggle: (Boolean) -> Unit = {},
    onSpoilerBlurToggle: (Boolean) -> Unit = {},
    onAccentColorClick: () -> Unit = {},
    showLoadingStats: Boolean = true,
    onShowLoadingStatsToggle: (Boolean) -> Unit = {},
    onVolumeBoostClick: () -> Unit = {},
    trailerAutoPlay: Boolean = false,
    trailerSoundEnabled: Boolean = false,
    onSubtitleSizeClick: () -> Unit = {},
    onSubtitleColorClick: () -> Unit = {},
    onSubtitleOffsetClick: () -> Unit = {},
    onSubtitleStyleClick: () -> Unit = {},
    onSubtitleOutlineColorClick: () -> Unit = {},
    onSubtitleFontClick: () -> Unit = {},
    subtitleStylized: Boolean = true,
    onSubtitleStylizedToggle: () -> Unit = {},
    filterSubtitlesByLanguage: Boolean = true,
    onFilterSubtitlesByLanguageToggle: (Boolean) -> Unit = {},
    useForcedSubtitles: Boolean = false,
    onUseForcedSubtitlesToggle: (Boolean) -> Unit = {},
    onTrailerAutoPlayToggle: (Boolean) -> Unit = {},
    onTrailerSoundEnabledToggle: (Boolean) -> Unit = {},
    trailerInCards: Boolean = true,
    onTrailerInCardsToggle: (Boolean) -> Unit = {},
    netflixHomeStyle: Boolean = true,
    onNetflixHomeStyleToggle: (Boolean) -> Unit = {},
    netflixHomeBackdrop: Boolean = true,
    onHomeStyleCycle: () -> Unit = {},
    watchlistOnHome: Boolean = false,
    comingUpOnHome: Boolean = false,
    channelPreviewsOnHome: Boolean = true,
    onChannelPreviewsOnHomeToggle: (Boolean) -> Unit = {},
    onComingUpOnHomeToggle: (Boolean) -> Unit = {},
    onWatchlistOnHomeToggle: (Boolean) -> Unit = {},
    trailerDelaySeconds: Int = com.arflix.tv.ui.screens.home.DEFAULT_TRAILER_DELAY_SECONDS,
    onTrailerDelayClick: () -> Unit = {},
    guideRowCount: Int = 0,
    onGuideRowCountClick: () -> Unit = {},
    qualityFilterValue: String = "OFF",
    onQualityFiltersClick: () -> Unit = {},
    subtitleAiEnabled: Boolean = false,
    subtitleAiAutoSelect: Boolean = false,
    subtitleAiFindBestMatch: Boolean = false,
    subtitleHearingSync: Boolean = true,
    subtitleHearingSyncLowMemory: Boolean = false,
    subtitlePreloadEnabled: Boolean = false,
    dolbyVisionCompatEnabled: Boolean = true,
    subtitleAiApiKey: String = "",
    subtitleAiModel: com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel = com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GROQ_LLAMA_70B,
    subtitleRemoveHearingImpaired: Boolean = true,
    onSubtitleAiEnabledToggle: (Boolean) -> Unit = {},
    onSubtitleAiModelClick: () -> Unit = {},
    onSubtitleAiAutoSelectToggle: (Boolean) -> Unit = {},
    onSubtitleAiFindBestMatchToggle: (Boolean) -> Unit = {},
    onSubtitleHearingSyncToggle: (Boolean) -> Unit = {},
    onSubtitlePreloadToggle: (Boolean) -> Unit = {},
    onDolbyVisionCompatToggle: (Boolean) -> Unit = {},
    onSubtitleRemoveHearingImpairedToggle: (Boolean) -> Unit = {},
    onBilingualSubtitlesClick: () -> Unit = {},
    homeBillboard: com.arflix.tv.ui.screens.home.HomeBillboardConfig = com.arflix.tv.ui.screens.home.HomeBillboardConfig.DEFAULT,
    onHomeBillboardClick: () -> Unit = {},
    customPosterTemplate: String = "",
    onCustomPosterClick: () -> Unit = {},
    onSubtitleAiApiKeyClick: () -> Unit = {},
    onSubtitleAiQrClick: () -> Unit = {},
    customUserAgent: String = "",
    onCustomUserAgentClick: () -> Unit = {},
    playbackCacheLimitGb: Int = com.arflix.tv.player.cache.PlaybackCache.DEFAULT_LIMIT_GB,
    playbackCacheUsedBytes: Long = 0L,
    playbackCacheMaxBytes: Long = 0L,
    onPlaybackCacheSizeClick: () -> Unit = {},
    openChoice: (Int) -> Unit = {},
    onClearPlaybackCacheClick: () -> Unit = {},
    onPlaybackCompatibilityClick: () -> Unit = {},
    onStorageClick: () -> Unit = {},
    onRemoteClick: () -> Unit = {},
    onDeviceRow: (Int) -> Unit = {},
    showAddonStreamDetails: Boolean = false,
    onShowAddonStreamDetailsToggle: (Boolean) -> Unit = {},
    seekThumbnailsEnabled: Boolean = true,
    onSeekThumbnailsToggle: (Boolean) -> Unit = {},
    secondaryAudioLanguage: String = "Off",
    onSecondaryAudioClick: () -> Unit = {},
    autoSourceFailover: Boolean = true,
    onAutoSourceFailoverToggle: (Boolean) -> Unit = {},
    externalPlayer: Boolean = false,
    onExternalPlayerToggle: (Boolean) -> Unit = {},
    hiddenNavigationSections: Set<String> = emptySet(),
    onNavigationSectionVisibleChange: (String, Boolean) -> Unit = { _, _ -> },
    newsTopicsSummary: String = "",
    newsSourcesSummary: String = "",
    onNewsTopicsClick: () -> Unit = {},
    onNewsSourcesClick: () -> Unit = {},
    musicSourcesSummary: String = "",
    onMusicSourcesClick: () -> Unit = {},
    musicCacheSize: String = "",
    musicCacheDescription: String = "",
    onMusicCacheClear: () -> Unit = {}
) {
    Column {
        var groupStart = 0
        tvGeneralRowGroups(section).forEachIndexed { groupIndex, group ->
            if (groupIndex > 0) Spacer(modifier = Modifier.height(if (group.title != null) 16.dp else 10.dp))
            group.title?.let { SettingsGroupTitle(stringResource(it)) }
            val firstIndex = groupStart
            groupStart += group.rows.size
            group.rows.forEachIndexed { rowInGroup, rowId ->
                val localIndex = firstIndex + rowInGroup
                val placement = SettingsRowPlacement(first = rowInGroup == 0, last = rowInGroup == group.rows.lastIndex)
                when (rowId) {
                    in TV_SETTINGS_LINK_ROWS -> SettingsRecomposeScope(placement) {
                        TvSettingsLinkRow(rowId, uiState, focusedIndex == localIndex, onOpenLink, Modifier.settingsFocusSlot(localIndex))
                    }
                    in 56..58, NEWS_TAB_ROW, MUSIC_TAB_ROW, MUSIC_PHONE_TAB_ROW -> SettingsRecomposeScope(placement) {
                        val section = navigationSectionForRow(rowId)
                        SettingsToggleRow(navigationVisibilityTitle(section), stringResource(R.string.menu_tab_about),
                            section !in hiddenNavigationSections, focusedIndex == localIndex,
                            { onNavigationSectionVisibleChange(section, it) }, Modifier.settingsFocusSlot(localIndex))
                    }
                    62 -> SettingsRecomposeScope(placement) { SettingsRow(icon = Icons.Default.Tune, title = stringResource(R.string.news_topics_section),
                        subtitle = stringResource(R.string.news_topics_desc), value = newsTopicsSummary,
                        isFocused = focusedIndex == localIndex, onClick = onNewsTopicsClick, modifier = Modifier.settingsFocusSlot(localIndex)) }
                    63 -> SettingsRecomposeScope(placement) { SettingsRow(icon = Icons.Default.Newspaper, title = stringResource(R.string.news_sources_section),
                        subtitle = stringResource(R.string.news_sources_desc), value = newsSourcesSummary,
                        isFocused = focusedIndex == localIndex, onClick = onNewsSourcesClick, modifier = Modifier.settingsFocusSlot(localIndex)) }
                    MUSIC_SOURCES_ROW -> SettingsRecomposeScope(placement) { SettingsRow(icon = Icons.Default.LibraryMusic, title = stringResource(R.string.music_sources_title),
                        subtitle = stringResource(R.string.music_sources_desc), value = musicSourcesSummary,
                        isFocused = focusedIndex == localIndex, onClick = onMusicSourcesClick, modifier = Modifier.settingsFocusSlot(localIndex)) }
                    MUSIC_CACHE_ROW -> SettingsRecomposeScope(placement) { SettingsRow(icon = Icons.Default.Delete, title = stringResource(R.string.music_cache_clear),
                        subtitle = musicCacheDescription, value = musicCacheSize,
                        isFocused = focusedIndex == localIndex, onClick = onMusicCacheClear, modifier = Modifier.settingsFocusSlot(localIndex)) }
                    55 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.show_addon_stream_details),
                        stringResource(R.string.show_addon_stream_details_desc), showAddonStreamDetails,
                        focusedIndex == localIndex, onShowAddonStreamDetailsToggle, Modifier.settingsFocusSlot(localIndex)) }
                    P2P_TORRENTS_ROW -> SettingsRecomposeScope(placement) {
                        val p2pEnabled by com.arflix.tv.p2p.P2pSettings.enabled.collectAsState()
                        SettingsToggleRow(stringResource(R.string.p2p_torrents),
                            stringResource(R.string.p2p_torrents_desc), p2pEnabled,
                            focusedIndex == localIndex, { com.arflix.tv.p2p.P2pSettings.setEnabled(it) }, Modifier.settingsFocusSlot(localIndex))
                    }
                    AUTO_SOURCE_FAILOVER_ROW -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.auto_source_failover),
                        stringResource(R.string.setting_failover_about), autoSourceFailover,
                        focusedIndex == localIndex, onAutoSourceFailoverToggle, Modifier.settingsFocusSlot(localIndex)) }
                    EXTERNAL_PLAYER_ROW -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.external_player),
                        stringResource(R.string.setting_external_player_about), externalPlayer,
                        focusedIndex == localIndex, onExternalPlayerToggle, Modifier.settingsFocusSlot(localIndex)) }
                    SECONDARY_AUDIO_ROW -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.VolumeUp,
                        title = stringResource(R.string.secondary_audio),
                        subtitle = stringResource(R.string.secondary_audio_desc),
                        value = secondaryAudioLanguage,
                        isFocused = focusedIndex == localIndex,
                        onClick = onSecondaryAudioClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    SEEK_THUMBNAILS_ROW -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.seek_thumbnails),
                        stringResource(R.string.seek_thumbnails_desc), seekThumbnailsEnabled,
                        focusedIndex == localIndex, onSeekThumbnailsToggle, Modifier.settingsFocusSlot(localIndex)) }
                    0 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Language,
                        title = stringResource(R.string.app_language),
                        subtitle = stringResource(R.string.app_language_desc),
                        value = TMDB_LANGUAGES.firstOrNull { it.first == contentLanguage }?.second ?: contentLanguage,
                        isFocused = focusedIndex == localIndex,
                        onClick = onContentLanguageClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    1 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.default_subtitle),
                        subtitle = stringResource(R.string.subtitle_desc),
                        value = defaultSubtitle,
                        isFocused = focusedIndex == localIndex,
                        onClick = onSubtitleClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    2 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.secondary_subtitle),
                        subtitle = stringResource(R.string.secondary_subtitle_desc),
                        value = secondarySubtitle,
                        isFocused = focusedIndex == localIndex,
                        onClick = onSecondarySubtitleClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    3 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.VolumeUp,
                        title = stringResource(R.string.default_audio),
                        subtitle = stringResource(R.string.audio_desc),
                        value = defaultAudioLanguage,
                        isFocused = focusedIndex == localIndex,
                        onClick = onAudioLanguageClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    4 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Subtitles, stringResource(R.string.subtitle_size), stringResource(R.string.subtitle_size_desc), subtitleSize, focusedIndex == localIndex, onSubtitleSizeClick, Modifier.settingsFocusSlot(localIndex)) }
                    5 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Subtitles, stringResource(R.string.subtitle_color), stringResource(R.string.subtitle_color_desc), subtitleColor, focusedIndex == localIndex, onSubtitleColorClick, Modifier.settingsFocusSlot(localIndex)) }
                    6 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Subtitles, stringResource(R.string.subtitle_offset), stringResource(R.string.subtitle_offset_desc), subtitleOffset, focusedIndex == localIndex, onSubtitleOffsetClick, Modifier.settingsFocusSlot(localIndex)) }
                    7 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Subtitles, stringResource(R.string.subtitle_style), stringResource(R.string.subtitle_style_desc), subtitleStyle, focusedIndex == localIndex, onSubtitleStyleClick, Modifier.settingsFocusSlot(localIndex)) }
                    SUBTITLE_OUTLINE_COLOR_ROW -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Subtitles, stringResource(R.string.subtitle_outline_color), stringResource(R.string.subtitle_outline_color_desc), subtitleOutlineColor, focusedIndex == localIndex, onSubtitleOutlineColorClick, Modifier.settingsFocusSlot(localIndex)) }
                    42 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Subtitles, stringResource(R.string.subtitle_font), stringResource(R.string.subtitle_font_desc), subtitleFont, focusedIndex == localIndex, onSubtitleFontClick, Modifier.settingsFocusSlot(localIndex)) }
                    8 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.subtitle_stylized), stringResource(R.string.setting_own_look_about), subtitleStylized, focusedIndex == localIndex, { onSubtitleStylizedToggle() }, Modifier.settingsFocusSlot(localIndex)) }
                    9 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.filter_subtitles), stringResource(R.string.filter_subtitles_desc), filterSubtitlesByLanguage, focusedIndex == localIndex, onFilterSubtitlesByLanguageToggle, Modifier.settingsFocusSlot(localIndex)) }
                    45 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.use_forced_subtitles), stringResource(R.string.setting_forced_about), useForcedSubtitles, focusedIndex == localIndex, onUseForcedSubtitlesToggle, Modifier.settingsFocusSlot(localIndex)) }
                    BILINGUAL_SUBTITLES_ROW -> SettingsRecomposeScope(placement) { com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualTvSettingsRow(
                        isFocused = focusedIndex == localIndex,
                        onClick = onBilingualSubtitlesClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    10 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.setting_next_episode), stringResource(R.string.setting_next_episode_about), autoPlayNext, focusedIndex == localIndex, onAutoPlayToggle, Modifier.settingsFocusSlot(localIndex)) }
                    11 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.setting_pick_source), stringResource(R.string.setting_pick_source_about), autoPlaySingleSource, focusedIndex == localIndex, onAutoPlaySingleSourceToggle, Modifier.settingsFocusSlot(localIndex)) }
                    12 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.HighQuality, stringResource(R.string.setting_lowest_quality), stringResource(R.string.setting_quality_about), autoPlayMinQuality, focusedIndex == localIndex, onAutoPlayMinQualityClick, Modifier.settingsFocusSlot(localIndex)) }
                    43 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.HighQuality, stringResource(R.string.setting_highest_quality), "", autoPlayMaxQuality, focusedIndex == localIndex, onAutoPlayMaxQualityClick, Modifier.settingsFocusSlot(localIndex)) }
                    44 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Storage, stringResource(R.string.setting_largest_file), "", if (autoPlayMaxSizeGb == 0) stringResource(R.string.autoplay_unlimited) else "$autoPlayMaxSizeGb GB", focusedIndex == localIndex, onAutoPlayMaxSizeClick, Modifier.settingsFocusSlot(localIndex)) }
                    13 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.trailer_auto_play), stringResource(R.string.trailer_desc), trailerAutoPlay, focusedIndex == localIndex, onTrailerAutoPlayToggle, Modifier.settingsFocusSlot(localIndex)) }
                    14 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.trailer_sound), stringResource(R.string.trailer_sound_desc), trailerSoundEnabled, focusedIndex == localIndex, onTrailerSoundEnabledToggle, Modifier.settingsFocusSlot(localIndex)) }
                    15 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Movie, stringResource(R.string.frame_rate), stringResource(R.string.setting_frame_rate_about), frameRateMatchingMode, focusedIndex == localIndex, onFrameRateMatchingClick, Modifier.settingsFocusSlot(localIndex)) }
                    16 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.HighQuality, stringResource(R.string.setting_hide_qualities), stringResource(R.string.setting_hide_qualities_about), qualityFilterValue, focusedIndex == localIndex, onQualityFiltersClick, Modifier.settingsFocusSlot(localIndex)) }
                    17 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Widgets,
                        title = stringResource(R.string.card_layout),
                        subtitle = stringResource(
                            if (netflixHomeStyle) R.string.card_layout_home_exception else R.string.card_layout_desc
                        ),
                        value = cardLayoutMode,
                        isFocused = focusedIndex == localIndex,
                        onClick = onCardLayoutToggle,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    18 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Settings,
                        title = stringResource(R.string.setting_screen_layout),
                        subtitle = stringResource(R.string.setting_screen_layout_about),
                        value = uiModeLabel(deviceModeOverride),
                        isFocused = focusedIndex == localIndex,
                        onClick = onDeviceModeClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    20 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.oled_black_background), stringResource(R.string.oled_black_background_desc), oledBlackBackground, focusedIndex == localIndex, onOledBlackBackgroundToggle, Modifier.settingsFocusSlot(localIndex)) }
                    21 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Schedule, stringResource(R.string.clock_format), stringResource(R.string.clock_format_desc), if (clockFormat == "12h") "12-hour" else "24-hour", focusedIndex == localIndex, onClockFormatClick, Modifier.settingsFocusSlot(localIndex)) }
                    22 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.show_budget), stringResource(R.string.show_budget_desc), showBudget, focusedIndex == localIndex, onShowBudgetToggle, Modifier.settingsFocusSlot(localIndex)) }
                    41 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.show_episode_ratings), stringResource(R.string.show_episode_ratings_desc), showEpisodeRatings, focusedIndex == localIndex, onShowEpisodeRatingsToggle, Modifier.settingsFocusSlot(localIndex)) }
                    46 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.SwapHoriz,
                        title = stringResource(R.string.anime_episode_structuring),
                        subtitle = stringResource(R.string.setting_anime_order_about),
                        value = stringResource(
                            if (animeStructuringStyle == AnimeStructuringStyle.BROADCAST)
                                R.string.anime_structuring_broadcast
                            else
                                R.string.anime_structuring_standard
                        ),
                        isFocused = focusedIndex == localIndex,
                        onClick = onAnimeStructuringStyleToggle,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    36 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.smooth_scrolling), stringResource(R.string.setting_smooth_about), smoothScrolling, focusedIndex == localIndex, onSmoothScrollingToggle, Modifier.settingsFocusSlot(localIndex)) }
                    23 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.spoiler_blur), stringResource(R.string.spoiler_blur_desc), spoilerBlurEnabled, focusedIndex == localIndex, onSpoilerBlurToggle, Modifier.settingsFocusSlot(localIndex)) }
                    24 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Palette, stringResource(R.string.accent_color), stringResource(R.string.accent_color_desc), accentColor, focusedIndex == localIndex, onAccentColorClick, Modifier.settingsFocusSlot(localIndex), valueColor = accentColorFromName(accentColor)) }
                    25 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Language, stringResource(R.string.dns_provider), stringResource(R.string.setting_dns_about), dnsProvider, focusedIndex == localIndex, onDnsProviderClick, Modifier.settingsFocusSlot(localIndex)) }
                    26 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.show_loading_stats), stringResource(R.string.show_loading_stats_desc), showLoadingStats, focusedIndex == localIndex, onShowLoadingStatsToggle, Modifier.settingsFocusSlot(localIndex)) }
                    27 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.VolumeUp,
                        title = stringResource(R.string.volume_boost),
                        subtitle = stringResource(R.string.setting_volume_about),
                        value = if (volumeBoostDb == 0) "0 dB" else "+${volumeBoostDb} dB",
                        isFocused = focusedIndex == localIndex,
                        onClick = onVolumeBoostClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    28 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.ai_subtitle_translation_title), stringResource(R.string.ai_subtitle_translation_desc), subtitleAiEnabled, focusedIndex == localIndex, onSubtitleAiEnabledToggle, Modifier.settingsFocusSlot(localIndex)) }
                    29 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.AutoAwesome,
                        title = stringResource(R.string.ai_model_title),
                        subtitle = aiModelSubtitle(),
                        value = aiModelLabel(subtitleAiModel),
                        isFocused = focusedIndex == localIndex,
                        onClick = onSubtitleAiModelClick,
                        modifier = Modifier.settingsFocusSlot(localIndex).dimmedSettingsRow(!subtitleAiEnabled)
                    )
                        if (subtitleAiEnabled) PremiumAiTvNote()
                    }
                    30 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.ai_auto_select_title), stringResource(R.string.ai_auto_select_desc), subtitleAiAutoSelect, focusedIndex == localIndex, onSubtitleAiAutoSelectToggle, Modifier.settingsFocusSlot(localIndex).dimmedSettingsRow(!subtitleAiEnabled)) }
                    // AI-independent: the timing-based match scan needs no API key.
                    38 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.ai_find_best_match_title), stringResource(R.string.ai_find_best_match_desc), subtitleAiFindBestMatch, focusedIndex == localIndex, onSubtitleAiFindBestMatchToggle, Modifier.settingsFocusSlot(localIndex)) }
                    48 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.subtitle_hearing_sync_title), stringResource(if (subtitleHearingSyncLowMemory) R.string.subtitle_hearing_sync_desc_low_memory else R.string.subtitle_hearing_sync_desc), subtitleHearingSync, focusedIndex == localIndex, onSubtitleHearingSyncToggle, Modifier.settingsFocusSlot(localIndex)) }
                    39 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.subtitle_preload_title), stringResource(R.string.subtitle_preload_desc), subtitlePreloadEnabled, focusedIndex == localIndex, onSubtitlePreloadToggle, Modifier.settingsFocusSlot(localIndex)) }
                    40 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.dv_compat_title), stringResource(R.string.dv_compat_desc), dolbyVisionCompatEnabled, focusedIndex == localIndex, onDolbyVisionCompatToggle, Modifier.settingsFocusSlot(localIndex)) }
                    31 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.ai_remove_hi_title), stringResource(R.string.ai_remove_hi_desc), subtitleRemoveHearingImpaired, focusedIndex == localIndex, onSubtitleRemoveHearingImpairedToggle, Modifier.settingsFocusSlot(localIndex).dimmedSettingsRow(!subtitleAiEnabled)) }
                    32 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.VpnKey, stringResource(R.string.ai_api_key_title), stringResource(R.string.ai_api_key_desc), maskAiApiKey(subtitleAiApiKey, stringResource(R.string.ai_key_not_set)), focusedIndex == localIndex, onSubtitleAiApiKeyClick, Modifier.settingsFocusSlot(localIndex).dimmedSettingsRow(!subtitleAiEnabled)) }
                    33 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.QrCode, stringResource(R.string.ai_scan_qr_title), stringResource(R.string.ai_scan_qr_desc), "", focusedIndex == localIndex, onSubtitleAiQrClick, Modifier.settingsFocusSlot(localIndex).dimmedSettingsRow(!subtitleAiEnabled)) }
                    34 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Schedule, stringResource(R.string.trailer_delay), stringResource(R.string.trailer_delay_desc), "${trailerDelaySeconds}s", focusedIndex == localIndex, onTrailerDelayClick, Modifier.settingsFocusSlot(localIndex)) }
                    47 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.TableRows, stringResource(R.string.guide_rows), stringResource(R.string.guide_rows_desc), if (guideRowCount == 0) stringResource(R.string.auto) else "$guideRowCount", focusedIndex == localIndex, onGuideRowCountClick, Modifier.settingsFocusSlot(localIndex)) }
                    35 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Language, stringResource(R.string.custom_user_agent), stringResource(R.string.custom_user_agent_desc), formatUserAgentPreview(customUserAgent, 30), focusedIndex == localIndex, onCustomUserAgentClick, Modifier.settingsFocusSlot(localIndex)) }
                    37 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.trailer_in_cards), stringResource(R.string.trailer_in_cards_desc), trailerInCards, focusedIndex == localIndex, onTrailerInCardsToggle, Modifier.settingsFocusSlot(localIndex)) }
                    49 -> SettingsRecomposeScope(placement) {
                        HomeStyleTvRow(
                            style = com.arflix.tv.ui.screens.home.TvHomeStyle.of(netflixHomeStyle, netflixHomeBackdrop),
                            isFocused = focusedIndex == localIndex,
                            onClick = onHomeStyleCycle,
                            modifier = Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    CUSTOM_POSTER_ROW -> SettingsRecomposeScope(placement) {
                        SettingsRow(
                            icon = Icons.Default.Image,
                            title = stringResource(R.string.custom_poster_template),
                            subtitle = stringResource(R.string.custom_poster_template_desc),
                            value = customPosterTemplatePreview(customPosterTemplate, 24),
                            isFocused = focusedIndex == localIndex,
                            onClick = onCustomPosterClick,
                            modifier = Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    HOME_BILLBOARD_ROW -> SettingsRecomposeScope(placement) {
                        SettingsRow(
                            icon = Icons.Default.Widgets,
                            title = stringResource(R.string.home_billboard_setting),
                            subtitle = stringResource(R.string.home_billboard_setting_desc),
                            value = com.arflix.tv.ui.screens.home.homeBillboardSummary(homeBillboard),
                            isFocused = focusedIndex == localIndex,
                            onClick = onHomeBillboardClick,
                            modifier = Modifier.settingsFocusSlot(localIndex).dimmedSettingsRow(!(netflixHomeStyle && !netflixHomeBackdrop))
                        )
                    }
                    50 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.watchlist_on_home), stringResource(R.string.watchlist_on_home_desc), watchlistOnHome, focusedIndex == localIndex, onWatchlistOnHomeToggle, Modifier.settingsFocusSlot(localIndex)) }
                    59 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.coming_up_on_home), stringResource(R.string.coming_up_on_home_desc), comingUpOnHome, focusedIndex == localIndex, onComingUpOnHomeToggle, Modifier.settingsFocusSlot(localIndex)) }
                    CHANNEL_PREVIEWS_ROW -> SettingsRecomposeScope(placement) {
                        SettingsToggleRow(
                            stringResource(R.string.channel_previews_on_home), stringResource(R.string.channel_previews_on_home_desc), channelPreviewsOnHome,
                            focusedIndex == localIndex, onChannelPreviewsOnHomeToggle, Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    53 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Storage,
                        title = stringResource(R.string.playback_cache_size),
                        subtitle = stringResource(R.string.playback_cache_size_desc, formatPlaybackCacheBytes(playbackCacheUsedBytes)),
                        value = playbackCacheLimitLabel(playbackCacheLimitGb, playbackCacheMaxBytes),
                        isFocused = focusedIndex == localIndex,
                        onClick = onPlaybackCacheSizeClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    VOD_BUFFER_ROW -> SettingsRecomposeScope(placement) {
                        val bufferContext = LocalContext.current
                        val size by remember(bufferContext) { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.vod(bufferContext) }.collectAsState()
                        SettingsRow(
                            icon = Icons.Default.Speed,
                            title = stringResource(R.string.playback_buffer_vod),
                            subtitle = stringResource(R.string.setting_vod_buffer_about),
                            value = playbackBufferLabel(size),
                            isFocused = focusedIndex == localIndex,
                            onClick = { openChoice(R.string.playback_buffer_vod) },
                            modifier = Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    LIVE_BUFFER_ROW -> SettingsRecomposeScope(placement) {
                        val bufferContext = LocalContext.current
                        val size by remember(bufferContext) { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.live(bufferContext) }.collectAsState()
                        SettingsRow(
                            icon = Icons.Default.LiveTv,
                            title = stringResource(R.string.playback_buffer_live),
                            subtitle = stringResource(R.string.setting_live_buffer_about),
                            value = playbackBufferLabel(size),
                            isFocused = focusedIndex == localIndex,
                            onClick = { openChoice(R.string.playback_buffer_live) },
                            modifier = Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    LIVE_TIMESHIFT_ROW -> SettingsRecomposeScope(placement) {
                        val timeshiftContext = LocalContext.current
                        val minutes by remember(timeshiftContext) { com.arflix.tv.ui.screens.tv.live.LiveTimeshiftPrefs.minutes(timeshiftContext) }.collectAsState()
                        SettingsRow(
                            icon = Icons.Default.LiveTv,
                            title = stringResource(R.string.live_timeshift_setting),
                            subtitle = stringResource(R.string.live_timeshift_setting_desc),
                            value = if (minutes <= 0) stringResource(R.string.live_timeshift_off) else stringResource(R.string.live_timeshift_minutes, minutes),
                            isFocused = focusedIndex == localIndex,
                            onClick = { openChoice(R.string.live_timeshift_setting) },
                            modifier = Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    ADDON_PUBLIC_GUIDE_ROW -> SettingsRecomposeScope(placement) {
                        val guideContext = LocalContext.current
                        val guideEnabled by remember(guideContext) { com.arflix.tv.data.repository.AddonGuidePrefs.enabled(guideContext) }.collectAsState()
                        SettingsToggleRow(stringResource(R.string.addon_public_guide),
                            stringResource(R.string.setting_public_guide_about), guideEnabled,
                            focusedIndex == localIndex, { com.arflix.tv.data.repository.AddonGuidePrefs.setEnabled(guideContext, it) },
                            Modifier.settingsFocusSlot(localIndex))
                    }
                    54 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Delete,
                        title = stringResource(R.string.clear_playback_cache),
                        subtitle = stringResource(R.string.clear_playback_cache_desc),
                        value = null,
                        isFocused = focusedIndex == localIndex,
                        onClick = onClearPlaybackCacheClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    REMOTE_ROW -> SettingsRecomposeScope(placement) { SettingsRow(
                        Icons.Default.Settings, stringResource(R.string.remote_title),
                        stringResource(R.string.remote_desc), "",
                        focusedIndex == localIndex, onRemoteClick, Modifier.settingsFocusSlot(localIndex)
                    ) }
                    STORAGE_ROW -> SettingsRecomposeScope(placement) { SettingsRow(
                        Icons.Default.Storage, stringResource(R.string.storage_overview),
                        stringResource(R.string.storage_overview_desc), "",
                        focusedIndex == localIndex, onStorageClick, Modifier.settingsFocusSlot(localIndex)
                    ) }
                    60 -> SettingsRecomposeScope(placement) { SettingsRow(
                        Icons.Default.Settings, stringResource(R.string.playback_compatibility),
                        stringResource(R.string.playback_compatibility_desc), "",
                        focusedIndex == localIndex, onPlaybackCompatibilityClick, Modifier.settingsFocusSlot(localIndex)
                    ) }
                    TITLE_COLORS_ROW, LIGHT_MODE_ROW -> SettingsRecomposeScope(placement) {
                        VisualEffectTvRow(rowId, focusedIndex == localIndex, Modifier.settingsFocusSlot(localIndex))
                    }
                    in LIVE_AI_SUBS_ROWS -> SettingsRecomposeScope(placement) { LiveAiSubsTvRow(rowId, focusedIndex == localIndex, Modifier.settingsFocusSlot(localIndex)) }
                    in DEVICE_ROWS -> SettingsRecomposeScope(placement) {
                        DeviceTvRow(rowId, focusedIndex == localIndex, onClick = { onDeviceRow(rowId) }, modifier = Modifier.settingsFocusSlot(localIndex))
                    }
                }
            }
        }
    }
}

/** The two switches of [com.arflix.tv.ui.theme.VisualEffects]; light mode overrules the title colours. */
@Composable
private fun VisualEffectTvRow(rowId: Int, focused: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val effects = com.arflix.tv.ui.theme.VisualEffects
    if (rowId == LIGHT_MODE_ROW) {
        SettingsToggleRow(stringResource(R.string.light_mode), stringResource(R.string.light_mode_desc),
            com.arflix.tv.ui.theme.isLightMode(), focused, { effects.toggleLightMode(context) }, modifier)
    } else {
        val on by effects.titleColors(context).collectAsStateWithLifecycle()
        SettingsToggleRow(stringResource(R.string.title_colors), stringResource(R.string.title_colors_desc),
            on, focused, { effects.toggleTitleColors(context) }, modifier)
    }
}

internal fun formatPlaybackCacheBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1L shl 20 -> String.format(java.util.Locale.US, "%.0f MB", bytes / (1024.0 * 1024))
    else -> "0 MB"
}

/** The chosen size, or the free-space cap when that is smaller than the choice. */
@Composable
internal fun playbackCacheLimitLabel(limitGb: Int, maxAllowedBytes: Long): String {
    val chosenBytes = limitGb.toLong() shl 30
    return if (maxAllowedBytes in 1 until chosenBytes) {
        stringResource(R.string.playback_cache_limited, formatPlaybackCacheBytes(maxAllowedBytes))
    } else {
        "$limitGb GB"
    }
}

/** What the layout is set to: a TV, a tablet, a phone, or what the device is. */
@Composable
internal fun uiModeLabel(mode: String): String = when (mode) {
    "tv" -> "TV"
    "tablet" -> stringResource(R.string.settings_mode_tablet)
    "phone" -> stringResource(R.string.settings_mode_phone)
    else -> stringResource(R.string.auto)
}

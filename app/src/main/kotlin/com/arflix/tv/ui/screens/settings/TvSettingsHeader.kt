package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.StreamSearchMode
import com.arflix.tv.data.repository.MAX_IPTV_PLAYLISTS
import com.arflix.tv.ui.components.localizeSettingValue
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SettingsSectionItem(
    icon: ImageVector,
    title: String,
    isSelected: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val active = isSelected || isFocused
    val background = when {
        isFocused -> Color.White.copy(alpha = 0.14f)
        isSelected -> Color.White.copy(alpha = 0.09f)
        else -> Color.Transparent
    }
    val foreground = if (active) TextPrimary else Color.White.copy(alpha = 0.68f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 32.dp)
            .graphicsLayer()
            .clickable { onClick() }
            .background(background, RoundedCornerShape(9.dp))
            .settingsFocusOutline(isFocused, cornerRadius = 9.dp)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(11.dp))
        Text(
            text = title,
            style = ArflixTypography.body.copy(
                fontFamily = InterHeadingFontFamily,
                fontSize = 14.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun TvSettingsSectionHeader(
    section: String,
    uiState: SettingsUiState,
    addonCount: Int,
    /** Menu entry this page was opened from, named above the title. */
    parentSection: String? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (parentSection != null) {
            Text(
                text = tvSettingsSectionTitle(parentSection),
                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                color = TextSecondary.copy(alpha = 0.74f),
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val isStreamIntegrations = section == "stream_integrations"
                Text(
                    text = tvSettingsSectionTitle(section),
                    style = ArflixTypography.sectionTitle.copy(
                        fontFamily = InterHeadingFontFamily,
                        letterSpacing = (-0.2).sp,
                        fontSize = if (isStreamIntegrations) 28.sp else 24.sp,
                        fontWeight = if (isStreamIntegrations) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                // The grouped sections explain themselves row by row.
                if (section !in tvGeneralSectionIds) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tvSettingsSectionDescription(section),
                        style = ArflixTypography.caption.copy(
                            fontSize = if (isStreamIntegrations) 14.sp else 13.sp
                        ),
                        color = TextSecondary.copy(alpha = 0.74f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(18.dp))
            if (section !in tvGeneralSectionIds) Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tvSettingsSectionPills(section, uiState, addonCount).take(2).forEach { pill ->
                    TvSettingsStatusPill(label = pill)
                }
            }
        }
    }
}

@Composable
private fun TvSettingsStatusPill(label: String) {
    Row(
        modifier = Modifier
            .height(26.dp)
            .background(Color.White.copy(alpha = 0.065f), CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(resolveAccentColor(fallback = Pink), CircleShape)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = TextSecondary.copy(alpha = 0.86f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TvSettingsInsightPanel(
    section: String,
    focusedIndex: Int,
    uiState: SettingsUiState,
    addonCount: Int,
    modifier: Modifier = Modifier
) {
    val help = tvSettingsFocusedHelp(section, focusedIndex)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF050505))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(22.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_overview),
            style = ArflixTypography.sectionTitle.copy(fontSize = 22.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = tvSettingsSectionDescription(section),
            style = ArflixTypography.caption,
            color = TextSecondary.copy(alpha = 0.7f),
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.height(22.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.055f), RoundedCornerShape(16.dp))
                .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(16.dp))
                .padding(18.dp)
        ) {
            Column {
                Text(
                    text = if (focusedIndex >= 0) stringResource(R.string.settings_focused_setting) else stringResource(R.string.settings_section_label),
                    style = ArflixTypography.caption,
                    color = resolveAccentColor(fallback = Pink),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = help.title,
                    style = ArflixTypography.cardTitle,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = help.description,
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.76f),
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = stringResource(R.string.settings_status),
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = TextSecondary.copy(alpha = 0.54f),
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(10.dp))
        tvSettingsPanelFacts(section, uiState, addonCount).forEach { fact ->
            TvSettingsFactRow(fact.first, fact.second)
            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun TvSettingsFactRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = ArflixTypography.caption,
            color = TextSecondary.copy(alpha = 0.62f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = ArflixTypography.caption,
            color = TextPrimary.copy(alpha = 0.88f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(max = 132.dp)
        )
    }
}

private data class TvSettingsHelp(
    val title: String,
    val description: String
)

@Composable
internal fun tvSettingsSectionTitle(section: String): String {
    return when (section) {
        SOURCES_SECTION -> stringResource(R.string.sources)
        HOME_SECTION -> stringResource(R.string.home)
        SYSTEM_SECTION -> stringResource(R.string.settings_group_system)
        UPDATES_SECTION -> stringResource(R.string.app_update)
        PRIVACY_SECTION -> stringResource(R.string.settings_privacy_data_title)
        "language" -> stringResource(R.string.language_and_subtitles)
        "ai_subtitles" -> stringResource(R.string.ai_subtitles_section)
        "playback" -> stringResource(R.string.playback)
        "appearance" -> stringResource(R.string.interface_label)
        "news" -> stringResource(R.string.nav_news)
        "music" -> stringResource(R.string.nav_music)
        DEVICE_SECTION -> stringResource(R.string.device_section)
        "stream_integrations" -> stringResource(R.string.settings_stream_integrations)
        "iptv" -> stringResource(R.string.iptv)
        "home_server" -> stringResource(R.string.settings_home_server)
        "catalogs" -> stringResource(R.string.catalogs)
        "assistant" -> stringResource(R.string.assistant_title)
        "stremio" -> stringResource(R.string.addons)
        "accounts" -> stringResource(R.string.accounts)
        else -> section.replaceFirstChar { it.uppercase() }
    }
}

@Composable
internal fun tvSettingsSectionDescription(section: String): String {
    return when (section) {
        "language" -> stringResource(R.string.settings_desc_language)
        "ai_subtitles" -> stringResource(R.string.settings_desc_ai_subtitles)
        "playback" -> stringResource(R.string.settings_desc_playback)
        "appearance" -> stringResource(R.string.settings_desc_appearance)
        "news" -> stringResource(R.string.settings_desc_news)
        UPDATES_SECTION -> stringResource(R.string.settings_help_app_updates_desc)
        PRIVACY_SECTION -> stringResource(R.string.settings_privacy_data_sub_desc)
        "music" -> stringResource(R.string.settings_desc_music)
        DEVICE_SECTION -> stringResource(R.string.device_section_desc)
        "stream_integrations" -> stringResource(R.string.settings_desc_stream_integrations)
        "iptv" -> stringResource(R.string.settings_desc_iptv)
        "home_server" -> stringResource(R.string.settings_desc_home_server)
        "catalogs" -> stringResource(R.string.settings_desc_catalogs)
        "assistant" -> stringResource(R.string.assistant_open_desc)
        "stremio" -> stringResource(R.string.settings_desc_stremio)
        "accounts" -> stringResource(R.string.settings_desc_accounts)
        else -> stringResource(R.string.settings_desc_default)
    }
}

@Composable
private fun tvSettingsSectionPills(
    section: String,
    uiState: SettingsUiState,
    addonCount: Int
): List<String> {
    return when (section) {
        "language" -> listOf(
            stringResource(R.string.settings_pill_app, uiState.contentLanguage.uppercase()),
            stringResource(R.string.settings_pill_audio, localizeSettingValue(uiState.defaultAudioLanguage))
        )
        "subtitles" -> listOf(
            stringResource(R.string.settings_pill_default, localizeSettingValue(uiState.defaultSubtitle)),
            stringResource(R.string.settings_pill_size, localizeSettingValue(uiState.subtitleSize))
        )
        "ai_subtitles" -> listOf(
            if (uiState.subtitleAiEnabled) stringResource(R.string.settings_pill_ai_on) else stringResource(R.string.settings_pill_ai_off),
            if (uiState.subtitleAiAutoSelect) stringResource(R.string.settings_pill_autoselect_on) else stringResource(R.string.settings_pill_autoselect_off)
        )
        "playback" -> listOf(
            stringResource(R.string.settings_pill_autoplay, if (uiState.autoPlaySingleSource) stringResource(R.string.settings_inline_on) else stringResource(R.string.settings_inline_off)),
            stringResource(R.string.settings_pill_trailers, if (uiState.trailerAutoPlay) stringResource(R.string.settings_inline_on) else stringResource(R.string.settings_inline_off)),
            stringResource(R.string.settings_pill_min, localizeSettingValue(uiState.autoPlayMinQuality)),
        )
        "appearance" -> listOf(
            stringResource(R.string.settings_pill_oled, if (uiState.oledBlackBackground) stringResource(R.string.settings_inline_on) else stringResource(R.string.settings_inline_off))
        )
        "profiles" -> listOf(if (uiState.skipProfileSelection) stringResource(R.string.settings_pill_skip_on) else stringResource(R.string.settings_pill_picker_on))
        "network" -> listOf(stringResource(R.string.settings_pill_dns, uiState.dnsProvider), if (uiState.showLoadingStats) stringResource(R.string.settings_pill_stats_on) else stringResource(R.string.settings_pill_stats_off))
        "stream_integrations" -> listOf(
            if (uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) {
                stringResource(R.string.settings_stream_search_mode_sequential)
            } else {
                stringResource(R.string.settings_stream_search_mode_parallel)
            },
            stringResource(R.string.settings_pill_integrations, uiState.streamProviderItems.count { it.isEnabled }),
            stringResource(R.string.settings_profile_scoped)
        )
        "iptv" -> listOf(
            stringResource(R.string.settings_pill_playlists, uiState.iptvPlaylists.size),
            stringResource(R.string.settings_pill_channels, formatCompactCount(uiState.iptvChannelCount)),
            if (uiState.isIptvLoading) stringResource(R.string.settings_refreshing) else stringResource(R.string.settings_ready)
        )
        "home_server" -> listOf(
            stringResource(R.string.settings_pill_connected_count, uiState.homeServerConnections.size),
            if (uiState.isHomeServerConnecting || uiState.isPlexHomeServerPolling) stringResource(R.string.settings_working) else stringResource(R.string.settings_idle)
        )
        "catalogs" -> listOf(stringResource(R.string.settings_pill_catalogs, uiState.catalogs.size),
            stringResource(if (uiState.isLoggedIn) R.string.settings_cloud_synced else R.string.settings_cloud_off))
        "stremio" -> listOf(stringResource(R.string.settings_pill_installed, addonCount), stringResource(R.string.settings_profile_scoped))
        "accounts" -> listOf(
            if (uiState.isLoggedIn) stringResource(R.string.settings_cloud_connected) else stringResource(R.string.settings_cloud_off),
            if (uiState.isTraktAuthenticated) stringResource(R.string.settings_trakt_connected) else stringResource(R.string.settings_trakt_off),
            if (uiState.isForceCloudSyncing) stringResource(R.string.syncing) else stringResource(R.string.settings_ready)
        )
        else -> emptyList()
    }
}

@Composable
private fun tvSettingsPanelFacts(
    section: String,
    uiState: SettingsUiState,
    addonCount: Int
): List<Pair<String, String>> {
    return when (section) {
        "language" -> listOf(
            stringResource(R.string.settings_fact_app_language) to uiState.contentLanguage.uppercase(),
            stringResource(R.string.audio) to uiState.defaultAudioLanguage
        )
        "subtitles" -> listOf(
            stringResource(R.string.settings_fact_default) to uiState.defaultSubtitle,
            stringResource(R.string.settings_fact_secondary) to uiState.secondarySubtitle,
            stringResource(R.string.settings_fact_style) to uiState.subtitleStyle
        )
        "ai_subtitles" -> listOf(
            stringResource(R.string.settings_fact_ai) to if (uiState.subtitleAiEnabled) stringResource(R.string.settings_enabled) else stringResource(R.string.off),
            stringResource(R.string.settings_fact_autoselect) to if (uiState.subtitleAiAutoSelect) stringResource(R.string.on) else stringResource(R.string.off)
        )
        "playback" -> listOf(
            stringResource(R.string.settings_fact_autoplay) to if (uiState.autoPlaySingleSource) stringResource(R.string.on) else stringResource(R.string.off),
            stringResource(R.string.settings_fact_trailers) to if (uiState.trailerAutoPlay) stringResource(R.string.on) else stringResource(R.string.off),
            stringResource(R.string.settings_fact_frame_rate) to uiState.frameRateMatchingMode
        )
        "appearance" -> listOf(
            stringResource(R.string.settings_fact_oled) to if (uiState.oledBlackBackground) stringResource(R.string.on) else stringResource(R.string.off),
            stringResource(R.string.settings_fact_accent_color) to localizeSettingValue(uiState.accentColor)
        )
        "profiles" -> listOf(
            stringResource(R.string.settings_fact_startup) to if (uiState.skipProfileSelection) stringResource(R.string.settings_skip_picker) else stringResource(R.string.settings_show_picker)
        )
        "network" -> listOf(
            stringResource(R.string.settings_fact_dns) to uiState.dnsProvider,
            stringResource(R.string.settings_fact_loading_stats) to if (uiState.showLoadingStats) stringResource(R.string.on) else stringResource(R.string.off),
            stringResource(R.string.settings_fact_user_agent) to formatUserAgentPreview(uiState.customUserAgent, 40)
        )
        DEVICE_SECTION -> devicePanelFacts()
        "stream_integrations" -> listOf(
            stringResource(R.string.settings_stream_search_mode) to if (uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) {
                stringResource(R.string.settings_stream_search_mode_sequential)
            } else {
                stringResource(R.string.settings_stream_search_mode_parallel)
            },
            stringResource(R.string.settings_fact_integrations) to uiState.streamProviderItems.count { it.isEnabled }.toString(),
            stringResource(R.string.settings_fact_scope) to stringResource(R.string.settings_current_profile)
        )
        "iptv" -> listOf(
            stringResource(R.string.settings_fact_playlists) to "${uiState.iptvPlaylists.size}/$MAX_IPTV_PLAYLISTS",
            stringResource(R.string.settings_fact_channels) to formatCompactCount(uiState.iptvChannelCount),
            stringResource(R.string.settings_fact_epg) to if (uiState.iptvPlaylists.any { it.epgUrl.isNotBlank() || it.epgUrls.orEmpty().isNotEmpty() }) stringResource(R.string.settings_configured) else stringResource(R.string.settings_optional),
            stringResource(R.string.settings_fact_state) to if (uiState.isIptvLoading) stringResource(R.string.settings_refreshing) else stringResource(R.string.settings_ready)
        )
        "home_server" -> listOf(
            stringResource(R.string.settings_fact_servers) to uiState.homeServerConnections.size.toString(),
            stringResource(R.string.settings_fact_status) to if (uiState.isHomeServerConnecting || uiState.isPlexHomeServerPolling) stringResource(R.string.settings_working) else stringResource(R.string.settings_ready)
        )
        "catalogs" -> listOf(
            stringResource(R.string.catalogs) to uiState.catalogs.size.toString(),
            stringResource(R.string.settings_fact_discovery) to if (uiState.isCatalogSearching) stringResource(R.string.settings_searching) else stringResource(R.string.settings_ready)
        )
        "stremio" -> listOf(
            stringResource(R.string.addons) to addonCount.toString(),
            stringResource(R.string.settings_fact_scope) to stringResource(R.string.settings_current_profile)
        )
        "accounts" -> listOf(
            stringResource(R.string.settings_fact_cloud) to if (uiState.isLoggedIn) stringResource(R.string.connected) else stringResource(R.string.settings_disconnected),
            stringResource(R.string.settings_fact_trakt) to if (uiState.isTraktAuthenticated) stringResource(R.string.connected) else stringResource(R.string.settings_disconnected),
            stringResource(R.string.settings_fact_updates) to if (uiState.isSelfUpdateSupported) stringResource(R.string.settings_available) else stringResource(R.string.settings_play_build)
        )
        else -> emptyList()
    }
}

@Composable
private fun tvSettingsFocusedHelp(section: String, focusedIndex: Int): TvSettingsHelp {
    if (focusedIndex < 0) {
        return TvSettingsHelp(
            title = stringResource(R.string.settings_help_choose_title),
            description = stringResource(R.string.settings_help_choose_desc)
        )
    }
    return when (section) {
        "language" -> when (focusedIndex) {
            0 -> TvSettingsHelp(stringResource(R.string.settings_fact_app_language), stringResource(R.string.settings_help_app_language_desc))
            tvGeneralRowsForSection(section).indexOf(SECONDARY_AUDIO_ROW) ->
                TvSettingsHelp(stringResource(R.string.secondary_audio), stringResource(R.string.secondary_audio_desc))
            else -> TvSettingsHelp(stringResource(R.string.default_audio), stringResource(R.string.settings_help_default_audio_desc))
        }
        "subtitles" -> when (focusedIndex) {
            0 -> TvSettingsHelp(stringResource(R.string.default_subtitle), stringResource(R.string.settings_help_default_subtitle_desc))
            1 -> TvSettingsHelp(stringResource(R.string.settings_help_secondary_subtitle), stringResource(R.string.settings_help_secondary_subtitle_desc))
            else -> TvSettingsHelp(stringResource(R.string.settings_help_subtitle_pref), stringResource(R.string.settings_help_subtitle_pref_desc))
        }
        "ai_subtitles" -> TvSettingsHelp(stringResource(R.string.ai_subtitles_section), stringResource(R.string.settings_help_ai_subtitles_desc))
        // By row id, so inserting a row never shifts the help of the rows after it.
        "playback" -> when (tvGeneralRowsForSection(section).getOrNull(focusedIndex)) {
            10 -> TvSettingsHelp(stringResource(R.string.settings_help_next_autoplay), stringResource(R.string.settings_help_next_autoplay_desc))
            11 -> TvSettingsHelp(stringResource(R.string.settings_help_source_autoplay), stringResource(R.string.settings_help_source_autoplay_desc))
            13, 14, 34, 37 -> TvSettingsHelp(stringResource(R.string.settings_help_trailers), stringResource(R.string.settings_help_trailers_desc))
            SEEK_THUMBNAILS_ROW -> TvSettingsHelp(stringResource(R.string.seek_thumbnails), stringResource(R.string.seek_thumbnails_desc))
            AUTO_SOURCE_FAILOVER_ROW -> TvSettingsHelp(stringResource(R.string.auto_source_failover), stringResource(R.string.auto_source_failover_desc))
            P2P_TORRENTS_ROW -> TvSettingsHelp(stringResource(R.string.p2p_torrents), stringResource(R.string.p2p_torrents_desc))
            EXTERNAL_PLAYER_ROW -> TvSettingsHelp(stringResource(R.string.external_player), stringResource(R.string.external_player_desc))
            27 -> TvSettingsHelp(stringResource(R.string.volume_boost), stringResource(R.string.settings_help_volume_boost_desc))
            53, 54 -> TvSettingsHelp(stringResource(R.string.playback_cache_size), stringResource(R.string.settings_help_playback_cache_desc))
            STORAGE_ROW -> TvSettingsHelp(stringResource(R.string.storage_overview), stringResource(R.string.storage_overview_help))
            VOD_BUFFER_ROW -> TvSettingsHelp(stringResource(R.string.playback_buffer_vod), stringResource(R.string.playback_buffer_vod_desc))
            LIVE_BUFFER_ROW -> TvSettingsHelp(stringResource(R.string.playback_buffer_live), stringResource(R.string.playback_buffer_live_desc))
            LIVE_TIMESHIFT_ROW -> TvSettingsHelp(stringResource(R.string.live_timeshift_setting), stringResource(R.string.live_timeshift_setting_desc))
            ADDON_PUBLIC_GUIDE_ROW -> TvSettingsHelp(stringResource(R.string.addon_public_guide), stringResource(R.string.addon_public_guide_desc))
            else -> TvSettingsHelp(stringResource(R.string.playback), stringResource(R.string.settings_help_playback_desc))
        }
        "appearance" -> when (tvGeneralRowsForSection(section).getOrNull(focusedIndex)) {
            TITLE_COLORS_ROW -> TvSettingsHelp(stringResource(R.string.title_colors), stringResource(R.string.title_colors_desc))
            LIGHT_MODE_ROW -> TvSettingsHelp(stringResource(R.string.light_mode), stringResource(R.string.light_mode_desc))
            else -> TvSettingsHelp(stringResource(R.string.interface_label), stringResource(R.string.settings_help_interface_desc))
        }
        "news" -> when (focusedIndex) {
            1 -> TvSettingsHelp(stringResource(R.string.news_topics_section), stringResource(R.string.news_topics_desc))
            2 -> TvSettingsHelp(stringResource(R.string.news_sources_section), stringResource(R.string.news_sources_desc))
            else -> TvSettingsHelp(stringResource(R.string.nav_news), stringResource(R.string.settings_desc_news))
        }
        "music" -> when (focusedIndex) {
            1 -> TvSettingsHelp(stringResource(R.string.music_sources_title), stringResource(R.string.music_sources_desc))
            2 -> TvSettingsHelp(stringResource(R.string.music_cache_clear),
                com.arflix.tv.ui.screens.music.musicCacheDescription(com.arflix.tv.music.MusicAudioCache.limitBytes(androidx.compose.ui.platform.LocalContext.current)))
            else -> TvSettingsHelp(stringResource(R.string.nav_music), stringResource(R.string.settings_desc_music))
        }
        "profiles" -> TvSettingsHelp(stringResource(R.string.profiles), stringResource(R.string.settings_help_profiles_desc))
        "network" -> TvSettingsHelp(stringResource(R.string.network), stringResource(R.string.settings_desc_network))
        DEVICE_SECTION -> deviceRowHelp(tvGeneralRowsForSection(section).getOrNull(focusedIndex))
            .let { (title, description) -> TvSettingsHelp(title, description) }
        "stream_integrations" -> when (focusedIndex) {
            0 -> TvSettingsHelp(
                stringResource(R.string.settings_stream_search_mode),
                stringResource(R.string.settings_stream_search_mode_sequential_desc)
            )
            else -> TvSettingsHelp(
                stringResource(R.string.settings_stream_integrations),
                stringResource(R.string.settings_desc_stream_integrations)
            )
        }
        "iptv" -> when (focusedIndex) {
            0 -> TvSettingsHelp(stringResource(R.string.settings_help_add_playlist), stringResource(R.string.settings_help_add_playlist_desc))
            1 -> TvSettingsHelp(stringResource(R.string.settings_help_stalker), stringResource(R.string.settings_help_stalker_desc))
            else -> TvSettingsHelp(stringResource(R.string.settings_help_iptv_playlist), stringResource(R.string.settings_help_iptv_playlist_desc))
        }
        "assistant" -> TvSettingsHelp(stringResource(R.string.assistant_title), stringResource(R.string.assistant_desc))
        "home_server" -> when (focusedIndex) {
            0 -> TvSettingsHelp(stringResource(R.string.settings_help_add_server), stringResource(R.string.settings_help_add_server_desc))
            1 -> TvSettingsHelp(stringResource(R.string.settings_connect_with_code), stringResource(R.string.settings_help_connect_code_desc))
            else -> TvSettingsHelp(stringResource(R.string.settings_help_server_connection), stringResource(R.string.settings_help_server_connection_desc))
        }
        "catalogs" -> when (focusedIndex) {
            0 -> TvSettingsHelp(stringResource(R.string.settings_help_discover_catalog), stringResource(R.string.settings_help_discover_catalog_desc))
            else -> TvSettingsHelp(stringResource(R.string.settings_help_catalog_row), stringResource(R.string.settings_help_catalog_row_desc))
        }
        "stremio" -> TvSettingsHelp(stringResource(R.string.settings_help_addon), stringResource(R.string.settings_help_addon_desc))
        "accounts" -> when (focusedIndex) {
            0 -> TvSettingsHelp(stringResource(R.string.cloud_account), stringResource(R.string.settings_help_cloud_account_desc))
            1 -> TvSettingsHelp(stringResource(R.string.settings_help_trakt), stringResource(R.string.settings_help_trakt_desc))
            2 -> TvSettingsHelp(stringResource(R.string.mdblist_account), stringResource(R.string.settings_mdblist_tagline))
            3 -> TvSettingsHelp("Simkl", stringResource(R.string.settings_simkl_tagline))
            4 -> TvSettingsHelp("WeTrakr", stringResource(R.string.settings_wetrakr_tagline))
            5 -> TvSettingsHelp(stringResource(R.string.settings_routing_watchlist_source), stringResource(R.string.settings_routing_watchlist_source_desc))
            6 -> TvSettingsHelp(stringResource(R.string.settings_routing_continue_source), stringResource(R.string.settings_routing_continue_source_desc))
            7 -> TvSettingsHelp(stringResource(R.string.settings_routing_watched_source), stringResource(R.string.settings_routing_watched_source_desc))
            8 -> TvSettingsHelp(stringResource(R.string.settings_routing_update_trakt), stringResource(R.string.settings_routing_update_trakt_on))
            9 -> TvSettingsHelp(stringResource(R.string.settings_routing_update_simkl), stringResource(R.string.settings_routing_update_simkl_on))
            10 -> TvSettingsHelp(stringResource(R.string.settings_wetrakr_update), stringResource(R.string.settings_routing_update_wetrakr_on))
            11 -> TvSettingsHelp("Telegram", stringResource(R.string.settings_telegram_desc))
            12 -> TvSettingsHelp(stringResource(R.string.usenet_title), stringResource(R.string.usenet_settings_desc))
            13 -> TvSettingsHelp("Discord RPC", stringResource(R.string.discord_rpc_help_desc))
            14 -> TvSettingsHelp(stringResource(R.string.force_cloud_sync), stringResource(R.string.settings_help_force_sync_desc))
            15 -> TvSettingsHelp(stringResource(R.string.settings_force_trakt_sync), stringResource(R.string.settings_force_trakt_sync_desc))
            16 -> TvSettingsHelp(stringResource(R.string.settings_help_app_updates), stringResource(R.string.settings_help_app_updates_desc))
            17 -> TvSettingsHelp(stringResource(R.string.settings_quiet_update_notifications), stringResource(R.string.settings_quiet_update_notifications_desc))
            18 -> TvSettingsHelp(stringResource(R.string.settings_diagnostics_sharing), stringResource(R.string.settings_diagnostics_sharing_desc))
            19 -> TvSettingsHelp(stringResource(R.string.settings_privacy_policy), stringResource(R.string.settings_privacy_policy_desc))
            20 -> TvSettingsHelp(stringResource(R.string.settings_account_data_deletion), stringResource(R.string.settings_account_data_deletion_desc))
            21 -> TvSettingsHelp(stringResource(R.string.about_credits), stringResource(R.string.about_credits_description))
            22 -> TvSettingsHelp(stringResource(R.string.settings_usage_statistics), stringResource(R.string.settings_usage_statistics_desc))
            else -> TvSettingsHelp(stringResource(R.string.settings_help_account_data), stringResource(R.string.settings_help_account_data_desc))
        }
        else -> TvSettingsHelp(stringResource(R.string.settings_help_setting), stringResource(R.string.settings_help_setting_desc))
    }
}

private fun formatCompactCount(value: Int): String {
    return when {
        value >= 1_000_000 -> "${value / 1_000_000}M"
        value >= 1_000 -> "${value / 1_000}k"
        else -> value.toString()
    }
}

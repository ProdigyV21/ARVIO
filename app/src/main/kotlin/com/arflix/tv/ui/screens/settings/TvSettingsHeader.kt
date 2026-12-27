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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.StreamSearchMode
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

/** "Find a setting", above the entries of the TV settings menu. */
@Composable
internal fun SettingsFindItem(isFocused: Boolean, onClick: () -> Unit) {
    val foreground = if (isFocused) TextPrimary else TextSecondary
    Row(
        modifier = Modifier
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .heightIn(min = 34.dp)
            .clickable(onClick = onClick)
            .background(Color.White.copy(alpha = if (isFocused) 0.14f else 0.07f), RoundedCornerShape(9.dp))
            .settingsFocusOutline(isFocused, cornerRadius = 9.dp)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = foreground, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(11.dp))
        Text(
            text = stringResource(R.string.find_setting),
            style = ArflixTypography.body.copy(fontFamily = InterHeadingFontFamily, fontSize = 14.sp),
            color = foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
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
internal fun tvSettingsSectionTitle(section: String): String =
    tvSectionTitleRes(section)?.let { stringResource(it) } ?: section.replaceFirstChar { it.uppercase() }

/** Name of a settings page; null for a page that is called what its id says. */
internal fun tvSectionTitleRes(section: String): Int? = when (section) {
    SOURCES_SECTION -> R.string.sources
    HOME_SECTION -> R.string.home
    SYSTEM_SECTION -> R.string.settings_group_system
    UPDATES_SECTION -> R.string.app_update
    PRIVACY_SECTION -> R.string.settings_privacy_data_title
    PLAYBACK_MORE_SECTION, SUBTITLES_MORE_SECTION, INTERFACE_MORE_SECTION -> R.string.settings_more_options
    "language" -> R.string.language_and_subtitles
    "ai_subtitles" -> R.string.ai_subtitles_section
    "playback" -> R.string.playback
    "appearance" -> R.string.interface_label
    "news" -> R.string.nav_news
    "music" -> R.string.nav_music
    DEVICE_SECTION -> R.string.device_section
    "stream_integrations" -> R.string.setting_source_order
    "iptv" -> R.string.tv_lists
    "plugins" -> R.string.settings_cat_plugins_extensions
    "home_server" -> R.string.settings_home_server
    "catalogs" -> R.string.catalogs
    "assistant" -> R.string.assistant_title
    "stremio" -> R.string.addons
    "accounts" -> R.string.accounts
    else -> null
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
        PLAYBACK_MORE_SECTION -> stringResource(R.string.settings_more_playback)
        SUBTITLES_MORE_SECTION -> stringResource(R.string.settings_more_subtitles)
        INTERFACE_MORE_SECTION -> stringResource(R.string.settings_more_interface)
        DEVICE_SECTION -> stringResource(R.string.device_section_desc)
        "stream_integrations" -> stringResource(R.string.setting_source_order_about)
        "iptv" -> stringResource(R.string.tv_lists_about)
        "plugins" -> stringResource(R.string.plugins_about)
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
            if (uiState.isHomeServerConnecting) stringResource(R.string.settings_working) else stringResource(R.string.settings_idle)
        )
        "catalogs" -> listOf(stringResource(R.string.settings_pill_catalogs, uiState.catalogs.size),
            stringResource(if (uiState.isLoggedIn) R.string.settings_cloud_connected else R.string.settings_cloud_off))
        "stremio" -> listOf(stringResource(R.string.settings_pill_installed, addonCount), stringResource(R.string.settings_profile_scoped))
        "accounts" -> listOf(
            if (uiState.isLoggedIn) stringResource(R.string.settings_cloud_connected) else stringResource(R.string.settings_cloud_off),
            if (uiState.isTraktAuthenticated) stringResource(R.string.settings_trakt_connected) else stringResource(R.string.settings_trakt_off),
            if (uiState.isForceCloudSyncing) stringResource(R.string.syncing) else stringResource(R.string.settings_ready)
        )
        else -> emptyList()
    }
}

private fun formatCompactCount(value: Int): String {
    return when {
        value >= 1_000_000 -> "${value / 1_000_000}M"
        value >= 1_000 -> "${value / 1_000}k"
        else -> value.toString()
    }
}

package com.arflix.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Power
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.arflix.tv.BuildConfig
import com.arflix.tv.R
import com.arflix.tv.ui.components.SettingsRow

/**
 * The TV settings menu: seven entries that fit without scrolling. An entry's page holds settings
 * and links; a link opens a page of its own (playlists, add-ons, ...) in the same panel, and
 * Back or Left returns to the page it was opened from.
 */

internal const val SOURCES_SECTION = "sources"
internal const val HOME_SECTION = "home"
internal const val SYSTEM_SECTION = "system"
internal const val UPDATES_SECTION = "updates"
internal const val PRIVACY_SECTION = "privacy"
internal const val AI_DUBBING_SECTION = "ai_dubbing"
// "More options" of an entry: what few people need, so the page itself stays short.
internal const val PLAYBACK_MORE_SECTION = "playback_more"
internal const val SUBTITLES_MORE_SECTION = "subtitles_more"
internal const val INTERFACE_MORE_SECTION = "interface_more"

internal val TV_SETTINGS_MENU =
    listOf("accounts", SOURCES_SECTION, HOME_SECTION, "playback", "language", "appearance", SYSTEM_SECTION)

/** Rows that open another page. Their ids share one numbering with the other settings rows. */
internal const val LINK_IPTV_ROW = 201
internal const val LINK_ADDONS_ROW = 202
internal const val LINK_HOME_SERVER_ROW = 203
internal const val LINK_PLUGINS_ROW = 204
internal const val LINK_TELEGRAM_ROW = 205
internal const val LINK_USENET_ROW = 206
internal const val LINK_MUSIC_ROW = 207
internal const val LINK_SOURCE_ORDER_ROW = 208
internal const val LINK_CATALOGS_ROW = 209
internal const val LINK_ASSISTANT_ROW = 210
internal const val LINK_AI_SUBTITLES_ROW = 211
internal const val LINK_NEWS_ROW = 212
internal const val LINK_DEVICE_ROW = 213
internal const val LINK_UPDATES_ROW = 214
internal const val LINK_PRIVACY_ROW = 215
internal const val LINK_PLAYBACK_MORE_ROW = 216
internal const val LINK_SUBTITLES_MORE_ROW = 217
internal const val LINK_INTERFACE_MORE_ROW = 218
internal const val LINK_AI_DUBBING_ROW = 219
internal val TV_SETTINGS_LINK_ROWS = LINK_IPTV_ROW..LINK_AI_DUBBING_ROW

/** The settings page a link opens; null for Telegram and Usenet, which are screens of their own. */
internal fun tvSettingsLinkTarget(rowId: Int): String? = when (rowId) {
    LINK_IPTV_ROW -> "iptv"
    LINK_ADDONS_ROW -> "stremio"
    LINK_HOME_SERVER_ROW -> "home_server"
    LINK_PLUGINS_ROW -> "plugins"
    LINK_MUSIC_ROW -> "music"
    LINK_SOURCE_ORDER_ROW -> "stream_integrations"
    LINK_CATALOGS_ROW -> "catalogs"
    LINK_ASSISTANT_ROW -> "assistant"
    LINK_AI_SUBTITLES_ROW -> "ai_subtitles"
    LINK_AI_DUBBING_ROW -> AI_DUBBING_SECTION
    LINK_NEWS_ROW -> "news"
    LINK_DEVICE_ROW -> DEVICE_SECTION
    LINK_UPDATES_ROW -> UPDATES_SECTION
    LINK_PRIVACY_ROW -> PRIVACY_SECTION
    LINK_PLAYBACK_MORE_ROW -> PLAYBACK_MORE_SECTION
    LINK_SUBTITLES_MORE_ROW -> SUBTITLES_MORE_SECTION
    LINK_INTERFACE_MORE_ROW -> INTERFACE_MORE_SECTION
    else -> null
}

/** Links of the Sources page, without the parts this build or a kids profile leaves out. */
internal fun tvSourceRowGroups(kids: Boolean): List<TvSettingsRowGroup> = listOf(
    TvSettingsRowGroup(
        null,
        listOfNotNull(
            LINK_IPTV_ROW,
            LINK_ADDONS_ROW,
            LINK_HOME_SERVER_ROW,
            LINK_PLUGINS_ROW.takeIf { BuildConfig.FEATURE_PLUGINS_ENABLED },
            LINK_TELEGRAM_ROW,
            LINK_USENET_ROW,
            LINK_MUSIC_ROW.takeUnless { kids }
        )
    ),
    TvSettingsRowGroup(null, listOf(LINK_SOURCE_ORDER_ROW))
)

/** Where a page is found: the menu entry, and the page itself when that sits behind a link. */
internal data class TvSettingsLocation(val menuIndex: Int, val page: String?)

/** Places [section], also under a name that older links still use; null when it does not exist here. */
internal fun tvSettingsLocation(section: String?): TvSettingsLocation? {
    val name = when (section) {
        null -> return null
        "profiles" -> "accounts"
        "subtitles" -> "language"
        "network" -> SYSTEM_SECTION
        else -> section
    }
    TV_SETTINGS_MENU.indexOf(name).takeIf { it >= 0 }?.let { return TvSettingsLocation(it, null) }
    val menuIndex = TV_SETTINGS_MENU.indexOfFirst { menu ->
        tvGeneralRowsForSection(menu).any { tvSettingsLinkTarget(it) == name }
    }
    return if (menuIndex >= 0) TvSettingsLocation(menuIndex, name) else null
}

/** Focus position of the link to [page] on the page of [menuSection]. */
internal fun tvSettingsLinkIndex(menuSection: String, page: String): Int =
    tvGeneralRowsForSection(menuSection).indexOfFirst { tvSettingsLinkTarget(it) == page }.coerceAtLeast(0)

/** Focus position of [rowId] on the page of [section]; the first row when it is not there. */
internal fun tvRowIndex(section: String, rowId: Int): Int =
    tvGeneralRowsForSection(section).indexOf(rowId).coerceAtLeast(0)

/** Profile picker switch on the Accounts page. */
internal const val ACCOUNT_PROFILE_PICKER_ROW = 23

/** Rows of the pages drawn by AccountsSettings, in the order the remote walks them. */
internal fun tvAccountRows(section: String): List<Int> = when (section) {
    // ARVIO Cloud and its sync, profile picker, watch history services with their sync, what
    // each of them is used for, Discord.
    "accounts" -> listOf(0, 14, ACCOUNT_PROFILE_PICKER_ROW, 1, 2, 3, 4, 15, 5, 6, 7, 8, 9, 10, 13)
    UPDATES_SECTION -> listOf(16, 17)
    PRIVACY_SECTION -> listOf(18, 22, 19, 20, 21)
    else -> emptyList()
}

internal fun tvSettingsMenuIcon(section: String): ImageVector = when (section) {
    "accounts" -> Icons.Default.Person
    SOURCES_SECTION -> Icons.Default.VideoLibrary
    HOME_SECTION -> Icons.Default.Home
    "playback" -> Icons.Default.PlayArrow
    "language" -> Icons.Default.Language
    "appearance" -> Icons.Default.Palette
    else -> Icons.Default.Settings
}

internal fun linkIcon(rowId: Int): ImageVector = when (rowId) {
    LINK_IPTV_ROW -> Icons.Default.LiveTv
    LINK_ADDONS_ROW -> Icons.Default.Extension
    LINK_HOME_SERVER_ROW -> Icons.Default.Cloud
    LINK_PLUGINS_ROW -> Icons.Default.Power
    LINK_TELEGRAM_ROW -> Icons.Default.Send
    LINK_USENET_ROW -> Icons.Default.CloudDownload
    LINK_MUSIC_ROW -> Icons.Default.LibraryMusic
    LINK_SOURCE_ORDER_ROW -> Icons.Default.Tune
    LINK_CATALOGS_ROW -> Icons.Default.Widgets
    LINK_NEWS_ROW -> Icons.Default.Newspaper
    LINK_DEVICE_ROW -> Icons.Default.Memory
    LINK_UPDATES_ROW -> Icons.Default.SystemUpdate
    LINK_PRIVACY_ROW -> Icons.Default.Shield
    LINK_PLAYBACK_MORE_ROW, LINK_SUBTITLES_MORE_ROW, LINK_INTERFACE_MORE_ROW -> Icons.Default.Tune
    else -> Icons.Default.AutoAwesome
}

@Composable
internal fun tvLinkTitle(rowId: Int, target: String): String = when (rowId) {
    LINK_TELEGRAM_ROW -> "Telegram"
    LINK_USENET_ROW -> stringResource(R.string.usenet_title)
    else -> tvSettingsSectionTitle(target)
}

@Composable
internal fun tvLinkAbout(rowId: Int, target: String): String = when (rowId) {
    LINK_TELEGRAM_ROW -> stringResource(R.string.settings_telegram_desc)
    LINK_USENET_ROW -> stringResource(R.string.usenet_settings_desc)
    else -> tvSettingsSectionDescription(target)
}

/** What is set up behind a link, so the page reads as an overview; null when there is nothing to say. */
@Composable
internal fun linkStatus(rowId: Int, uiState: SettingsUiState): String? {
    fun onOff(on: Boolean) = if (on) R.string.on else R.string.off
    return when (rowId) {
        LINK_IPTV_ROW -> countOf(uiState.iptvPlaylists.size + uiState.iptvStalkerPortals.size, R.string.settings_sum_lists_one, R.string.settings_sum_lists_many)
        LINK_ADDONS_ROW -> countOf(
            uiState.addons.count { it.runtimeKind == com.arflix.tv.data.model.RuntimeKind.STREMIO },
            R.string.settings_sum_addons_one, R.string.settings_sum_addons_many
        )
        LINK_HOME_SERVER_ROW -> homeServersInShort(uiState)
        LINK_TELEGRAM_ROW -> if (uiState.isTelegramConnected) stringResource(R.string.connected) else null
        LINK_MUSIC_ROW -> stringResource(onOff("music" !in uiState.hiddenNavigationSections))
        LINK_NEWS_ROW -> stringResource(onOff("news" !in uiState.hiddenNavigationSections))
        LINK_SOURCE_ORDER_ROW -> stringResource(R.string.settings_pill_integrations, uiState.streamProviderItems.count { it.isEnabled })
        LINK_CATALOGS_ROW -> countOf(uiState.catalogs.size, R.string.settings_sum_rows_one, R.string.settings_sum_rows_many)
        LINK_AI_SUBTITLES_ROW -> stringResource(onOff(uiState.subtitleAiEnabled))
        LINK_UPDATES_ROW -> (uiState.updateStatus as? com.arflix.tv.updater.UpdateStatus.UpdateAvailable)?.update?.tag
            ?: BuildConfig.VERSION_NAME
        else -> null
    }
}

/** "2 TV lists"; null when there are none. */
@Composable
internal fun countOf(number: Int, one: Int, many: Int): String? = when (number) {
    0 -> null
    1 -> stringResource(one)
    else -> stringResource(many, number)
}

@Composable
internal fun homeServersInShort(uiState: SettingsUiState): String? = when (val number = uiState.homeServerConnections.size) {
    0 -> null
    1 -> uiState.homeServerConnections.first().title
    else -> stringResource(R.string.settings_sum_servers, number)
}

/** One link row of a TV settings page. */
@Composable
internal fun TvSettingsLinkRow(
    rowId: Int,
    uiState: SettingsUiState,
    isFocused: Boolean,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val target = tvSettingsLinkTarget(rowId).orEmpty()
    SettingsRow(
        icon = linkIcon(rowId),
        title = tvLinkTitle(rowId, target),
        subtitle = tvLinkAbout(rowId, target),
        value = linkStatus(rowId, uiState).orEmpty(),
        isFocused = isFocused,
        onClick = { onOpen(rowId) },
        modifier = modifier
    )
}

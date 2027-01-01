package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.arflix.tv.BuildConfig
import com.arflix.tv.R

/**
 * Pseudo playlist id used for the Stalker/Ministra portal source. Stalker
 * channels are stored with the `stalker:` id prefix, so the paged channel
 * store reports them under this playlist id. Treating Stalker as a virtual
 * playlist lets it reuse the same group-management UI as M3U playlists
 * (categories / hide / sort / bulk toggle) without a separate code path.
 */

internal const val BILINGUAL_SUBTITLES_ROW = 74

/** Settings > Playback: P2P torrents through an external TorrServer (per device, off by default). */
internal const val P2P_TORRENTS_ROW = 78

internal val tvGeneralSectionIds = setOf(
    SOURCES_SECTION,
    HOME_SECTION,
    "playback",
    "language",
    "ai_subtitles",
    AI_DUBBING_SECTION,
    "appearance",
    "news",
    "music",
    SYSTEM_SECTION,
    DEVICE_SECTION,
    PLAYBACK_MORE_SECTION,
    SUBTITLES_MORE_SECTION,
    INTERFACE_MORE_SECTION
)

/** Row id of the News tab switch; 56..58 are the other optional tabs, in OPTIONAL_NAVIGATION_SECTIONS order. */
internal const val NEWS_TAB_ROW = 61
/** Settings > Playback: seek-bar thumbnails on/off. */
internal const val SEEK_THUMBNAILS_ROW = 64
/** Settings > Language: second-choice audio language. */
internal const val SECONDARY_AUDIO_ROW = 65
/** Settings > Playback: switch to the next source when one fails. */
internal const val AUTO_SOURCE_FAILOVER_ROW = 66
/** Settings > Playback: open streams in another video app. */
internal const val EXTERNAL_PLAYER_ROW = 67
/** Settings > Music: show or hide the Music tab on TV. */
internal const val MUSIC_TAB_ROW = 68

/** Optional tabs whose switch sits on the tab's own settings page, not under Interface. */
internal val MOBILE_OWN_PAGE_SECTIONS = setOf("news", "music", "music_phone")

/** Row id of the Music tab switch for phones and tablets; [MUSIC_TAB_ROW] is the TV one. */
internal const val MUSIC_PHONE_TAB_ROW = 69

/** Row id of Music's sources (adding and removing addons and servers). */
internal const val MUSIC_SOURCES_ROW = 70
internal const val MUSIC_CACHE_ROW = 71

/** Settings > Playback: how far ahead films and episodes, and Live TV, read. */
internal const val VOD_BUFFER_ROW = 72
internal const val LIVE_BUFFER_ROW = 73
/** Settings > Playback: Live TV timeshift (pause live TV) length, or off. */
internal const val LIVE_TIMESHIFT_ROW = 75
/** Settings > Playback: fill the guide of add-on TV channels from a free public guide. */
internal const val ADDON_PUBLIC_GUIDE_ROW = 87
/** Settings > Subtitles: colour of the outline around subtitle text. */
internal const val SUBTITLE_OUTLINE_COLOR_ROW = 76
/** Settings > Interface: what the TV Home banner shows ("For you" slides), and in which order. */
internal const val HOME_BILLBOARD_ROW = 77
/** Settings > Playback: storage overview (guide, channels, recordings, caches) with a clear button each. */
internal const val STORAGE_ROW = 79
/** Settings > Interface: custom poster URL template for title cards (issue #1209). */
internal const val CUSTOM_POSTER_ROW = 88
/** Settings > Interface: light behind the rows and a focus ring in the focused title's colours. */
internal const val TITLE_COLORS_ROW = 89
/** Settings > Interface: one switch for slow boxes, see [com.arflix.tv.ui.theme.VisualEffects]. */
internal const val LIGHT_MODE_ROW = 90
/** Settings > Home: favorite channels play on their card. */
internal const val CHANNEL_PREVIEWS_ROW = 91

@Composable
internal fun playbackBufferLabel(size: com.arflix.tv.ui.screens.player.PlaybackBufferSize): String = stringResource(
    when (size) {
        com.arflix.tv.ui.screens.player.PlaybackBufferSize.Auto -> R.string.playback_buffer_auto
        com.arflix.tv.ui.screens.player.PlaybackBufferSize.Large -> R.string.playback_buffer_large
        com.arflix.tv.ui.screens.player.PlaybackBufferSize.Maximum -> R.string.playback_buffer_maximum
    }
)

/** The optional tab a navigation switch row controls. */
internal fun navigationSectionForRow(rowId: Int): String =
    when (rowId) {
        NEWS_TAB_ROW -> "news"
        MUSIC_TAB_ROW -> "music"
        MUSIC_PHONE_TAB_ROW -> "music_phone"
        else -> com.arflix.tv.util.OPTIONAL_NAVIGATION_SECTIONS[rowId - 56]
    }

/** Rows of a TV settings section that share one card, under a heading when [title] is set. */
internal class TvSettingsRowGroup(@androidx.annotation.StringRes val title: Int?, val rows: List<Int>)

/** Every row of a section in the order the remote walks them. */
internal fun tvGeneralRowsForSection(section: String): List<Int> = tvGeneralRowGroups(section).flatMap { it.rows }

/** Pages drawn by AccountsSettings. */
internal val tvAccountSectionIds = setOf("accounts", UPDATES_SECTION, PRIVACY_SECTION)

internal fun tvGeneralRowGroups(section: String): List<TvSettingsRowGroup> {
    fun group(title: Int?, vararg rows: Int?) = TvSettingsRowGroup(title, rows.filterNotNull())
    val kids = com.arflix.tv.ui.components.KidsNavigation.hideLiveTv
    return when (section) {
        SOURCES_SECTION -> tvSourceRowGroups(kids)
        // What Home shows, with the catalogs its rows come from.
        HOME_SECTION -> listOf(
            group(null, LINK_CATALOGS_ROW, LINK_ASSISTANT_ROW.takeIf { ASSISTANT_AVAILABLE && !kids }),
            group(null, 49, HOME_BILLBOARD_ROW, 50, 59, CHANNEL_PREVIEWS_ROW.takeUnless { kids }, 17, CUSTOM_POSTER_ROW)
        )
        "language" -> listOf(
            group(null, 0),
            group(R.string.audio, 3, SECONDARY_AUDIO_ROW, LINK_AI_DUBBING_ROW),
            group(R.string.subtitles, 1, 2, BILINGUAL_SUBTITLES_ROW, LINK_AI_SUBTITLES_ROW),
            group(R.string.subtitle_look, 4, 5, 6, 7, SUBTITLE_OUTLINE_COLOR_ROW, 42),
            group(null, LINK_SUBTITLES_MORE_ROW)
        )
        // 48 (sync by hearing) only where it exists: the sideload build.
        SUBTITLES_MORE_SECTION -> listOf(
            group(null, 38, 48.takeIf { BuildConfig.AUDIO_SYNC_AVAILABLE }, 39, 9, 45, 8)
        )
        "ai_subtitles" -> listOf(
            group(null, 28, 29, 30, 31, 32, 33),
            TvSettingsRowGroup(R.string.settings_iptv_tab_live, LIVE_AI_SUBS_ROWS)
        )
        AI_DUBBING_SECTION -> listOf(group(null, LIVE_DUB_KEY_ROW, LocalDubRow.ID.takeIf { LocalDubRow.isShown }))
        "playback" -> listOf(
            group(R.string.autoplay, 10, 11, AUTO_SOURCE_FAILOVER_ROW, 12, 43, 44, 16),
            group(
                R.string.playback, 15, 27, EXTERNAL_PLAYER_ROW,
                SEEK_THUMBNAILS_ROW.takeIf { com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_AVAILABLE },
                LIVE_TIMESHIFT_ROW
            ),
            group(R.string.settings_help_trailers, 13, 14, 34, 37),
            group(null, LINK_PLAYBACK_MORE_ROW)
        )
        PLAYBACK_MORE_SECTION -> listOf(
            group(R.string.sources, 55, P2P_TORRENTS_ROW, ADDON_PUBLIC_GUIDE_ROW),
            group(R.string.playback, 40, VOD_BUFFER_ROW, LIVE_BUFFER_ROW, 60),
            group(R.string.storage_overview, 53, 54, STORAGE_ROW)
        )
        "appearance" -> listOf(
            group(R.string.settings_group_look, 24, TITLE_COLORS_ROW, 20, 21),
            group(R.string.details, 23, 22, 41),
            group(
                R.string.navigation_sections, 56, 57, 58.takeUnless { kids },
                LINK_NEWS_ROW.takeUnless { kids }, LINK_MUSIC_ROW.takeUnless { kids }
            ),
            group(null, LINK_INTERFACE_MORE_ROW)
        )
        INTERFACE_MORE_SECTION -> listOf(group(null, 36, LIGHT_MODE_ROW, 46, 47, 18))
        // News: the tab switch, then what the tab shows. Kids profiles never get the section.
        "news" -> if (kids) emptyList() else listOf(group(null, NEWS_TAB_ROW), group(null, 62, 63))
        // Music, like News: the tab switch for TV first (it used to sit under Appearance, so turning
        // off the only switch here, the phone one, left the TV tab in place), then the phone tab
        // switch, the sources and the cache. Kids profiles never get the section.
        "music" -> if (kids) emptyList() else
            listOf(group(null, MUSIC_TAB_ROW, MUSIC_PHONE_TAB_ROW), group(null, MUSIC_SOURCES_ROW, MUSIC_CACHE_ROW))
        SYSTEM_SECTION -> listOf(
            group(null, LINK_UPDATES_ROW, LINK_DEVICE_ROW, LINK_PRIVACY_ROW),
            group(R.string.network, 25, 26, 35)
        )
        DEVICE_SECTION -> listOf(TvSettingsRowGroup(null, DEVICE_ROWS))
        else -> emptyList()
    }
}

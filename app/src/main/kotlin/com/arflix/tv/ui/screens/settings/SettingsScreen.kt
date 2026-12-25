package com.arflix.tv.ui.screens.settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.ui.text.font.FontWeight
import com.arflix.tv.data.model.AnimeStructuringStyle

import androidx.activity.compose.BackHandler
import com.arflix.tv.server.PhoneInputServer
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.updater.installableApk
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.arflix.tv.BuildConfig
import com.arflix.tv.ui.components.PhoneInputButton
import com.arflix.tv.ui.components.PhoneInputOnDemand
import com.arflix.tv.ui.components.PhoneInputPanel
import com.arflix.tv.util.Constants
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Tune
import com.arflix.tv.data.model.StreamIntegrationType
import com.arflix.tv.data.model.StreamSearchMode
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Archive
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.PaddingValues
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Icon
import com.arflix.tv.ui.components.CloudEmailPasswordModal
import com.arflix.tv.ui.components.CloudPairModal
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.components.DragHandleReorderColumn
import com.arflix.tv.ui.components.dragReorderItem
import com.arflix.tv.ui.components.rememberDragReorderState
import com.arflix.tv.ui.components.MobileSettingsCategory
import com.arflix.tv.ui.components.MobileSettingsRow
import com.arflix.tv.ui.components.IptvPlaylistModal
import com.arflix.tv.ui.components.iptvConnectionLimitLabel
import com.arflix.tv.ui.components.iptvProviderAllowanceLabel
import com.arflix.tv.ui.components.IptvSourceType
import com.arflix.tv.ui.components.QrCodeImage
import com.arflix.tv.ui.components.Toast
import com.arflix.tv.ui.components.ToastType as ComponentToastType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfigStore
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiProfiles
import androidx.compose.runtime.compositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.arflix.tv.ui.components.slideWithTopBar
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.arflix.tv.ui.components.SettingsRow
import com.arflix.tv.ui.components.SettingsRowPlacement
import com.arflix.tv.ui.components.SettingsToggleRow
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.components.dimmedSettingsRow
import com.arflix.tv.ui.components.scrollEdgeFade
import com.arflix.tv.ui.components.LocalSettingsRowPlacement
import com.arflix.tv.ui.components.SettingsGroupTitle
import com.arflix.tv.ui.skin.accentColorFromName
import com.arflix.tv.ui.components.localizeSettingValue
import androidx.core.widget.doAfterTextChanged
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogDiscoveryResult
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogPackManifest
import com.arflix.tv.data.model.effectivePackId
import com.arflix.tv.data.model.isRemovable
import com.arflix.tv.data.model.needsConfiguration
import com.arflix.tv.data.model.settingsPageUrl
import com.arflix.tv.data.model.effectivePackName
import com.arflix.tv.data.model.isBulkDeletablePack
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.data.repository.YouTubeCollection
import com.arflix.tv.data.model.QualityFilterConfig
import com.arflix.tv.data.model.RuntimeKind
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.data.repository.HomeServerKind
import com.arflix.tv.data.repository.IptvConnectionLimit
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.MAX_IPTV_PLAYLISTS
import com.arflix.tv.data.repository.StalkerPortalEntry
import com.arflix.tv.ui.components.AppTopBar
import com.arflix.tv.ui.components.AppTopBarContentTopInset
import com.arflix.tv.ui.components.CatalogueRowLayoutToggleButton
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.hasTranslatedMenus
import com.arflix.tv.util.tr
import com.arflix.tv.util.trUpper
import com.arflix.tv.ui.components.SidebarItem
import com.arflix.tv.ui.components.toggleCatalogueRowLayoutMode
import com.arflix.tv.ui.components.topBarFocusedItem
import com.arflix.tv.ui.components.topBarMaxIndex
import com.arflix.tv.ui.focus.arvioDpadFocusGroup
import com.arflix.tv.ui.focus.isArvioDpadNavigationKey
import com.arflix.tv.ui.focus.rememberArvioDpadRepeatGate
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.AccentGreen
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.ErrorRed
import com.arflix.tv.ui.theme.contrastingContentColor
import com.arflix.tv.ui.theme.DangerRed
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import kotlin.math.abs
import androidx.compose.ui.res.stringResource
import com.arflix.tv.R
import com.arflix.tv.network.OkHttpProvider

/**
 * Per-section registry of [BringIntoViewRequester]s keyed by the row's
 * `contentFocusIndex`. Rows register via [settingsFocusSlot]; the scroll
 * effect invokes `bringIntoView()` on the requester for the focused index.
 *
 * This is Compose's native mechanism for nested-scroll focus-follow; it
 * correctly handles variable-height rows and arbitrary nesting depth
 * between the slot and the scrollable ancestor, replacing the old ratio
 * heuristic which failed on variable heights (the root cause of the
 * "focus moves but screen doesn't scroll" bug, e.g. reaching "Account").
 */
@OptIn(ExperimentalFoundationApi::class)
class SettingsFocusTracker {
    // Registration is only consumed by the focus coroutine on the main thread.
    // Keeping this as a regular map avoids invalidating the whole settings tree
    // once for every row that registers during composition.
    val requesters = mutableMapOf<Int, BringIntoViewRequester>()
    val coordinates = mutableMapOf<Int, androidx.compose.ui.layout.LayoutCoordinates>()
    var viewport: androidx.compose.ui.layout.LayoutCoordinates? = null

    /** Scroll distance that shows row [index] with [margin] px of what is around it. */
    fun revealDelta(index: Int, margin: Float = 0f): Float? {
        val parent = viewport?.takeIf { it.isAttached } ?: return null
        val child = coordinates[index]?.takeIf { it.isAttached } ?: return null
        return runCatching {
            val bounds = parent.localBoundingBoxOf(child, clipBounds = false)
            com.arflix.tv.ui.focus.focusRevealDelta(bounds.top - margin, bounds.bottom + margin, parent.size.height.toFloat())
        }.getOrNull()
    }
}

val LocalSettingsFocusTracker = compositionLocalOf<SettingsFocusTracker?> { null }

private const val ACCOUNT_DELETION_URL = "https://auth.arvio.tv/delete"
private const val PRIVACY_POLICY_URL = "https://arvio.tv/privacy"

private fun isRepeatedSettingsSelect(event: androidx.compose.ui.input.key.KeyEvent): Boolean =
    event.type == KeyEventType.KeyDown &&
        (event.key == Key.Enter || event.key == Key.DirectionCenter || event.key == Key.NumPadEnter) &&
        event.nativeKeyEvent.repeatCount > 0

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

private val tvGeneralSectionIds = setOf(
    SOURCES_SECTION,
    HOME_SECTION,
    "playback",
    "language",
    "ai_subtitles",
    "appearance",
    "news",
    "music",
    SYSTEM_SECTION,
    DEVICE_SECTION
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
private val MOBILE_OWN_PAGE_SECTIONS = setOf("news", "music", "music_phone")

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

@Composable
internal fun playbackBufferLabel(size: com.arflix.tv.ui.screens.player.PlaybackBufferSize): String = stringResource(
    when (size) {
        com.arflix.tv.ui.screens.player.PlaybackBufferSize.Auto -> R.string.playback_buffer_auto
        com.arflix.tv.ui.screens.player.PlaybackBufferSize.Large -> R.string.playback_buffer_large
        com.arflix.tv.ui.screens.player.PlaybackBufferSize.Maximum -> R.string.playback_buffer_maximum
    }
)

/**
 * Gives [content] its own recompose scope, so state it reads (the selected section)
 * restarts only this block instead of the whole SettingsScreen body.
 */
@Composable
private fun SettingsRecomposeScope(content: @Composable () -> Unit) = content()

/** The same for one row of a shared settings card, which draws itself by its [placement]. */
@Composable
private fun SettingsRecomposeScope(placement: SettingsRowPlacement, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalSettingsRowPlacement provides placement, content = content)

/** Pause on a settings section before its panel is composed (TV section column). */
private const val SETTINGS_SECTION_SETTLE_MS = 250L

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
private val tvAccountSectionIds = setOf("accounts", UPDATES_SECTION, PRIVACY_SECTION)

internal fun tvGeneralRowGroups(section: String): List<TvSettingsRowGroup> {
    fun group(title: Int?, vararg rows: Int?) = TvSettingsRowGroup(title, rows.filterNotNull())
    val kids = com.arflix.tv.ui.components.KidsNavigation.hideLiveTv
    return when (section) {
        SOURCES_SECTION -> tvSourceRowGroups(kids)
        // What Home shows, with the catalogs its rows come from.
        HOME_SECTION -> listOf(
            group(null, LINK_CATALOGS_ROW, LINK_ASSISTANT_ROW.takeIf { ASSISTANT_AVAILABLE && !kids }),
            group(null, 49, HOME_BILLBOARD_ROW, 50, 59, 17, CUSTOM_POSTER_ROW)
        )
        // 48 (sync by hearing) only where it exists: the sideload build.
        "language" -> listOf(
            group(null, 0),
            group(R.string.audio, 3, SECONDARY_AUDIO_ROW),
            group(
                R.string.subtitles, 1, 2, LINK_AI_SUBTITLES_ROW, 38, 48.takeIf { BuildConfig.AUDIO_SYNC_AVAILABLE },
                39, 9, 45, BILINGUAL_SUBTITLES_ROW
            ),
            group(R.string.settings_group_look, 4, 5, 6, 7, SUBTITLE_OUTLINE_COLOR_ROW, 42, 8)
        )
        "ai_subtitles" -> listOf(
            group(null, 28, 29, 30, 31, 32, 33),
            TvSettingsRowGroup(R.string.settings_iptv_tab_live, LIVE_AI_SUBS_ROWS)
        )
        "playback" -> listOf(
            group(R.string.autoplay, 10, 11, AUTO_SOURCE_FAILOVER_ROW, 12, 43, 44),
            group(R.string.sources, 55, P2P_TORRENTS_ROW, 16),
            group(
                R.string.playback, 15, 40, 27, EXTERNAL_PLAYER_ROW,
                SEEK_THUMBNAILS_ROW.takeIf { com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_AVAILABLE },
                VOD_BUFFER_ROW, 60
            ),
            group(R.string.settings_help_trailers, 13, 14, 34, 37),
            group(R.string.settings_iptv_tab_live, LIVE_BUFFER_ROW, LIVE_TIMESHIFT_ROW, ADDON_PUBLIC_GUIDE_ROW),
            group(R.string.storage_overview, 53, 54, STORAGE_ROW)
        )
        "appearance" -> listOf(
            group(R.string.settings_group_look, 24, TITLE_COLORS_ROW, 20, 21, 36, LIGHT_MODE_ROW),
            group(R.string.details, 23, 22, 41, 46),
            group(
                R.string.navigation_sections, 56, 57, 58.takeUnless { kids },
                LINK_NEWS_ROW.takeUnless { kids }, LINK_MUSIC_ROW.takeUnless { kids }
            ),
            group(R.string.settings_group_system, 18, 47)
        )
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

internal fun orderedIptvGroups(
    playlistId: String,
    availableGroups: List<String>,
    groupOrder: List<String>
): List<String> {
    val available = availableGroups.map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val availableSet = available.toHashSet()
    val explicitOrder = groupOrder
        .map { com.arflix.tv.data.model.PlaylistGroupKey(it) }
        .filter { it.playlistId == playlistId }
        .map { it.groupName }
        .filter { it in availableSet }
    return (explicitOrder + available).distinct()
}

/**
 * Highest sub-focus action index of a content row in the IPTV settings grid.
 * Both M3U playlist rows and Stalker portal rows carry the same full chip row
 * (categories / toggle / edit / up / down / delete) → max action index 5. The
 * "add" rows (index 0 = add M3U, add Stalker portal) have no sub-focus chips.
 */
internal fun iptvRowMaxAction(): Int = 5

/**
 * Focus index of the first category row inside the IPTV categories screen.
 * Every source with categories carries the bulk-toggle "show all / hide all"
 * row at index 1, between Reset and the categories, so the categories start at
 * 2. Only a source without any categories has nothing to toggle and starts at
 * 1. Nothing about the bulk toggle is Stalker-specific - IptvRepository takes
 * any playlist id - so M3U and Xtream sources get the same row.
 */
internal fun firstIptvGroupIndex(orderedGroups: List<String>): Int =
    if (orderedGroups.isNotEmpty()) 2 else 1

/**
 * The same index once the tab bar sits above the list.
 *
 * A Stalker portal gets a row of three buttons - live TV, movies, series - at
 * focus index 0, which pushes everything below it down by one. Every other
 * source has no bar and keeps the indices it always had, which is what makes
 * this a pure addition for M3U and Xtream playlists.
 */
internal fun firstIptvGroupIndex(orderedGroups: List<String>, hasTabBar: Boolean): Int =
    firstIptvGroupIndex(orderedGroups) + if (hasTabBar) 1 else 0

/**
 * Focus index of the first row on the movies or series tab.
 *
 * Those two are shorter than the live TV list: the tab bar sits at 0 and the
 * bulk "hide all / show all" at 1, so the categories start at 2. There is no
 * reset row, because there is no order to reset - a catalog category is either
 * searched or it is not, and the sequence of the checkboxes changes nothing.
 */
internal fun firstStalkerCategoryIndex(categoryCount: Int): Int =
    if (categoryCount > 0) 2 else 1

/** The last focus index of the movies or series tab. */
internal fun lastStalkerCategoryIndex(categoryCount: Int): Int =
    if (categoryCount > 0) firstStalkerCategoryIndex(categoryCount) + categoryCount - 1 else 0

/**
 * The sub-focus column ("chip") the IPTV categories screen keeps when the focus
 * moves to another row.
 *
 * Moving up or down used to drop back to the first chip every time, which threw
 * the focus off the hold chip on the far right after every single step. Now the
 * column is carried along - but only onto rows that actually have that chip:
 * the Reset row and the bulk-toggle row have none, so there the column clamps
 * back to 0. [targetFocusIndex] is the row the focus is about to land on.
 */
internal fun keptIptvActionIndex(actionIndex: Int, targetFocusIndex: Int, firstGroupIndex: Int, groupCount: Int): Int =
    if (groupCount > 0 && targetFocusIndex - firstGroupIndex in 0 until groupCount) actionIndex else 0

/**
 * Focus index a held IPTV category group lands on after being moved one step,
 * or null when it cannot move any further.
 *
 * [focusedIndex] is the focus index of the row the group currently occupies and
 * [firstGroupIndex] the focus index of the very first category row (1 or 2,
 * see [firstIptvGroupIndex]). The edge case matters: at the top of the list
 * IptvRepository.moveGroupUp silently does nothing, so the focus must not move
 * either - otherwise focus and list drift apart and every further press pushes
 * the wrong group around.
 */
internal fun heldGroupMoveTarget(focusedIndex: Int, firstGroupIndex: Int, groupCount: Int, moveUp: Boolean): Int? {
    if (groupCount <= 0) return null
    val position = focusedIndex - firstGroupIndex
    if (position !in 0 until groupCount) return null
    return when {
        moveUp && position == 0 -> null
        moveUp -> focusedIndex - 1
        position == groupCount - 1 -> null
        else -> focusedIndex + 1
    }
}

/**
 * Scroll offset that puts a row in the MIDDLE of a lazy list instead of flush
 * against its top edge.
 *
 * `animateScrollToItem(index)` aligns the row with the top, which leaves no
 * context above it - on the categories screen that means a group being moved
 * around is always the topmost visible row. A negative offset pushes it down by
 * half the remaining viewport. LazyColumn clamps at both ends by itself, so the
 * first and last rows still sit flush and nothing scrolls into empty space.
 *
 * Returns 0 while the list has not been measured yet ([viewportSize] or
 * [itemSize] still 0), which falls back to the old top alignment for one frame.
 */
internal fun centeredScrollOffset(viewportSize: Int, itemSize: Int): Int =
    if (viewportSize <= 0 || itemSize <= 0 || itemSize >= viewportSize) 0
    else -((viewportSize - itemSize) / 2)

/**
 * Builds the Trakt activation URL that already carries the user code, e.g.
 * `https://trakt.tv/activate/AB12CD34`. Trakt redirects such a link to its sign-in page and keeps
 * the code in `callbackURL`, so the user never has to type it. Falls back to the plain
 * verification URL when no code is available yet.
 */
internal fun traktActivationUrl(verificationUrl: String, userCode: String): String {
    val base = verificationUrl.trim().trimEnd('/')
    val code = userCode.trim()
    if (base.isEmpty()) return ""
    return if (code.isEmpty()) base else "$base/$code"
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * Resolves a [SettingsMessage] against the app language. Nested messages (e.g. the EPG summary
 * inside an IPTV status line) are resolved first so they are localized too.
 */
@Composable
private fun SettingsMessage.localizedText(): String = when (this) {
    is SettingsMessage.Raw -> text
    is SettingsMessage.Res -> {
        val args = mutableListOf<Any>()
        formatArgs.forEach { arg ->
            args += if (arg is SettingsMessage) arg.localizedText() else arg
        }
        stringResource(resourceId, *args.toTypedArray())
    }
}

/** Short preview of the poster template for a settings row: its host, or "Off". */
@Composable
private fun customPosterTemplatePreview(value: String, maxLength: Int): String {
    if (value.isBlank()) return stringResource(R.string.custom_poster_template_off)
    val host = value.substringAfter("://").substringBefore('/')
    return if (host.length > maxLength) host.take(maxLength - 1) + "…" else host
}

@Composable
private fun formatUserAgentPreview(value: String?, maxLength: Int): String {
    val safeValue = value.orEmpty()
    val displayValue = safeValue.ifBlank { stringResource(R.string.settings_ua_default) }
    val preview = displayValue.take(maxLength)
    return if (displayValue.length > maxLength) "$preview..." else preview
}

/**
 * Attach to the outermost modifier of a focusable settings row so that when
 * it gains focus the scroll container brings it fully into view. Pass the
 * same [index] the parent uses as its `focusedIndex == N` comparator.
 *
 * Sections that don't adopt this modifier fall back to the legacy ratio
 * scroll — this modifier is purely additive, non-regressive.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.settingsFocusSlot(index: Int): Modifier {
    val tracker = LocalSettingsFocusTracker.current ?: return this
    if (!LocalDeviceType.current.isTouchDevice()) {
        val owner = remember(tracker, index) { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        DisposableEffect(tracker, index) {
            onDispose { if (tracker.coordinates[index] === owner[0]) tracker.coordinates.remove(index) }
        }
        return this.testTag("settings-focus-$index").onGloballyPositioned {
            owner[0] = it
            tracker.coordinates[index] = it
        }
    }
    val requester = remember(index) { BringIntoViewRequester() }
    DisposableEffect(tracker, index, requester) {
        tracker.requesters[index] = requester
        onDispose {
            if (tracker.requesters[index] === requester) {
                tracker.requesters.remove(index)
            }
        }
    }
    return this.bringIntoViewRequester(requester)
}

/**
 * Settings screen
 */
@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    autoStartCloudAuth: Boolean = false,
    initialSection: String? = null,
    installPackUrl: String? = null,
    installAddonUrl: String? = null,
    onNavigateToHome: () -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToTv: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToTelegramSettings: () -> Unit = {},
    onNavigateToUsenetSettings: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onBack: () -> Unit = {},
    onSubPageChanged: (Boolean) -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Back from Android's "install unknown apps" screen: continue the update install.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        viewModel.continueInstallAfterPermission()
        onPauseOrDispose { }
    }
    var showCredits by remember { mutableStateOf(false) }
    var showPlaybackCompatibility by remember { mutableStateOf(false) }
    if (showPlaybackCompatibility) {
        PlaybackCompatibilityDialog { showPlaybackCompatibility = false }
    }
    var showStorage by remember { mutableStateOf(false) }
    if (showStorage) {
        LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }
        StorageOverviewDialog(
            usage = uiState.storageUsage,
            clearing = uiState.storageClearing,
            onClear = viewModel::clearStoragePart,
            onDismiss = { showStorage = false },
        )
    }
    var showDeviceDetails by remember { mutableStateOf(false) }
    if (showDeviceDetails) {
        DeviceDetailsDialog { showDeviceDetails = false }
    }
    var showAssistant by remember { mutableStateOf(false) }
    if (showAssistant) {
        AssistantDialog { showAssistant = false }
    }
    var showDeviceMedia by remember { mutableStateOf(false) }
    if (showDeviceMedia) {
        MediaSupportDialog { showDeviceMedia = false }
    }
    if (showCredits) {
        com.arflix.tv.ui.components.AboutCreditsDialog { showCredits = false }
    }
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isRtlLayoutDirection = LocalLayoutDirection.current == LayoutDirection.Rtl

    val sections = TV_SETTINGS_MENU
    // Telegram and Usenet are screens of their own, so this screen starts anew when they close.
    // The link that opened them is kept here, to put the focus back on it.
    var leftFromRow by rememberSaveable { mutableStateOf<Int?>(null) }
    val returnRow = remember { leftFromRow }
    LaunchedEffect(Unit) { leftFromRow = null }
    val initialLocation = remember(initialSection) {
        tvSettingsLocation(if (returnRow != null) SOURCES_SECTION else initialSection)
    }

    // Auto-start cloud auth if requested (e.g. from profile selection page)
    LaunchedEffect(autoStartCloudAuth) {
        if (autoStartCloudAuth && !uiState.isLoggedIn) {
            if (isTouchDevice) {
                viewModel.openCloudEmailPasswordDialog()
            } else {
                viewModel.startCloudAuth()
            }
        }
    }

    val arrivesAtTopLevel = initialSection == null && returnRow == null
    var isSidebarFocused by remember { mutableStateOf(arrivesAtTopLevel) }
    val hasProfile = currentProfile != null
    val maxSidebarIndex = topBarMaxIndex(hasProfile)
    var sidebarFocusIndex by remember { mutableIntStateOf(com.arflix.tv.ui.components.topBarSelectedIndex(SidebarItem.SETTINGS, hasProfile)) }
    com.arflix.tv.ui.components.ReconcileTopBarFocus(sidebarFocusIndex, hasProfile) { sidebarFocusIndex = it }
    var sectionIndex by remember { mutableIntStateOf(initialLocation?.menuIndex ?: 0) }
    // The page opened from a link on the menu entry's page, or null on that page itself.
    // Always null while the focus is in the section column.
    var linkedPage by remember { mutableStateOf(initialLocation?.page) }
    // The section the right-hand panel shows. The section column moves at once, but the
    // panel only follows once the user pauses on a section: composing a full settings
    // panel for every section passed while holding the D-pad cost 80-150 ms frames on
    // real TVs.
    var contentSection by remember {
        mutableStateOf(initialLocation?.page ?: sections[initialLocation?.menuIndex ?: 0])
    }
    var mobilePage by remember(initialSection) {
        mutableStateOf(
            when (initialSection) {
                "iptv" -> "TV"
                "stremio" -> "Addons"
                "home_server" -> "Home Server"
                "catalogs" -> "Catalogs"
                else -> "MAIN"
            }
        )
    }
    val currentOnSubPageChanged by rememberUpdatedState(onSubPageChanged)
    LaunchedEffect(mobilePage) {
        currentOnSubPageChanged(mobilePage != "MAIN")
    }
    DisposableEffect(Unit) {
        onDispose {
            currentOnSubPageChanged(false)
        }
    }
    var contentFocusIndex by remember { mutableIntStateOf(returnRow?.let(::tvSourceRowIndex) ?: 0) }
    var pluginsMaxIndex by remember { mutableIntStateOf(0) }
    var pluginsEnterTrigger by remember { mutableIntStateOf(-1) }
    var pluginsModalOpen by remember { mutableStateOf(false) }
    var activeZone by remember { mutableStateOf(if (arrivesAtTopLevel) Zone.SIDEBAR else Zone.CONTENT) }
    // sectionIndex is observed outside composition here and below: reading it in the
    // SettingsScreen body restarted the whole (very large) screen on every section step.
    // The panel fades in (and settles up a few dp) when it switches section. Read only in the
    // panel's graphicsLayer block, so the fade itself never recomposes the screen.
    val panelFade = remember { androidx.compose.animation.core.Animatable(1f) }
    val panelFadeScope = rememberCoroutineScope()
    LaunchedEffect(activeZone) {
        snapshotFlow { linkedPage ?: sections[sectionIndex] }.collectLatest { section ->
            if (contentSection == section) return@collectLatest
            if (!isTouchDevice && activeZone == Zone.SECTION) kotlinx.coroutines.delay(SETTINGS_SECTION_SETTLE_MS)
            // Hide before the new panel composes, so it never shows a frame at full opacity.
            panelFade.snapTo(0f)
            contentSection = section
            panelFadeScope.launch {
                panelFade.animateTo(1f, com.arflix.tv.ui.theme.Motion.enter(com.arflix.tv.ui.theme.Motion.STANDARD))
            }
        }
    }

    // Sub-focus for stream integration rows: 0 = toggle, 1 = up, 2 = down, 3 = configure
    var integrationActionIndex by remember { mutableIntStateOf(0) }
    // Sub-focus for addon rows: 0 = toggle, 1 = delete
    var addonActionIndex by remember { mutableIntStateOf(0) }
    // Sub-focus for catalog rows: 0 = edit, 1 = up, 2 = down, 3 = layout, 4 = delete
    var catalogActionIndex by remember { mutableIntStateOf(0) }
    // Sub-focus for IPTV playlist rows: 0 = categories, 1 = enable, 2 = edit, 3 = up, 4 = down, 5 = delete
    // For IPTV category rows: 0 = visibility, 1 = hold and move
    var iptvActionIndex by remember { mutableIntStateOf(0) }
    // The category group currently "held" by its move chip, or null when none
    // is held. While a group is held, D-pad up/down carries it along instead of
    // moving the focus to the next row. It is remembered by name because the
    // ordered list lags behind a move by a frame or more.
    var iptvHeldGroup by remember { mutableStateOf<String?>(null) }
    var showIptvCategoriesSettings by remember { mutableStateOf(false) }
    // Rename dialog state
    var showCatalogRename by remember { mutableStateOf(false) }
    var kidsCatalogOptions by remember { mutableStateOf<CatalogConfig?>(null) }
    var youTubeManagerCatalogId by remember { mutableStateOf<String?>(null) }
    var showYouTubeAddInput by remember { mutableStateOf(false) }
    var youTubeAddUrl by remember { mutableStateOf("") }
    var renameCatalogId by remember { mutableStateOf("") }
    var renameCatalogTitle by remember { mutableStateOf("") }

    // Catalog Pack states
    var showCatalogPackInput by remember { mutableStateOf(false) }
    var catalogPackInputUrl by remember { mutableStateOf("") }
    var showDeletePackConfirm by remember { mutableStateOf(false) }
    var deletePackId by remember { mutableStateOf("") }
    var deletePackName by remember { mutableStateOf("") }

    LaunchedEffect(installPackUrl) {
        if (!installPackUrl.isNullOrBlank()) {
            viewModel.loadPackManifest(installPackUrl)
        }
    }

    // Saved so the link is not offered again when the user comes back to this screen.
    var handledInstallAddonUrl by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(installAddonUrl) {
        if (!installAddonUrl.isNullOrBlank() && installAddonUrl != handledInstallAddonUrl) {
            handledInstallAddonUrl = installAddonUrl
            viewModel.requestAddonInstall(installAddonUrl, fromLink = true)
        }
    }
    // TV only: the addon whose settings page is shown as a QR code.
    var addonConfigureTarget by remember { mutableStateOf<com.arflix.tv.data.model.Addon?>(null) }
    var showCommunityAddons by remember { mutableStateOf(false) }
    LaunchedEffect(showCommunityAddons) {
        if (showCommunityAddons) viewModel.loadCommunityAddons()
    }

    // Input modal states
    var showCustomAddonInput by remember { mutableStateOf(false) }
    var customAddonUrl by remember { mutableStateOf("") }
    var showIptvInput by remember { mutableStateOf(false) }
    var editingIptvIndex by remember { mutableIntStateOf(-1) }
    var showStalkerInput by remember { mutableStateOf(false) }
    var stalkerEditPortal by remember { mutableStateOf("") }
    var stalkerEditMac by remember { mutableStateOf("") }
    var stalkerEditName by remember { mutableStateOf("") }
    // null = adding a new portal; non-null = editing the portal with this id.
    var stalkerEditId by remember { mutableStateOf<String?>(null) }
    var showStalkerRename by remember { mutableStateOf(false) }
    var stalkerRenameId by remember { mutableStateOf("") }
    var stalkerRenameName by remember { mutableStateOf("") }
    var showCatalogInput by remember { mutableStateOf(false) }
    var catalogInputUrl by remember { mutableStateOf("") }
    var showSubtitlePicker by remember { mutableStateOf(false) }
    var subtitlePickerIndex by remember { mutableIntStateOf(0) }
    var showSecondarySubtitlePicker by remember { mutableStateOf(false) }
    var secondarySubtitlePickerIndex by remember { mutableIntStateOf(0) }
    var showAudioLanguagePicker by remember { mutableStateOf(false) }
    var audioLanguagePickerIndex by remember { mutableIntStateOf(0) }
    var showSecondaryAudioPicker by remember { mutableStateOf(false) }
    var secondaryAudioPickerIndex by remember { mutableIntStateOf(0) }
    var showDnsProviderPicker by remember { mutableStateOf(false) }
    var dnsProviderPickerIndex by remember { mutableIntStateOf(0) }
    var showContentLanguagePicker by remember { mutableStateOf(false) }
    var contentLanguagePickerIndex by remember { mutableIntStateOf(0) }
    var showUiModeWarningDialog by remember { mutableStateOf(false) }
    var nextUiMode by remember { mutableStateOf("") }
    var showQualityFiltersModal by remember { mutableStateOf(false) }
    val newsSettingsViewModel: com.arflix.tv.ui.screens.news.NewsSettingsViewModel = hiltViewModel()
    val newsSelection by newsSettingsViewModel.selection.collectAsStateWithLifecycle()
    var newsDialog by remember { mutableStateOf<com.arflix.tv.ui.screens.news.NewsSettingsDialog?>(null) }
    com.arflix.tv.ui.screens.news.NewsSettingsDialogHost(newsDialog, newsSettingsViewModel) { newsDialog = null }
    val musicSourcesViewModel: com.arflix.tv.ui.screens.music.MusicSourcesViewModel = hiltViewModel()
    val musicLibrary by musicSourcesViewModel.library.collectAsStateWithLifecycle()
    val musicCacheBytes by musicSourcesViewModel.cacheBytes.collectAsStateWithLifecycle()
    var showMusicSources by remember { mutableStateOf(false) }
    if (showMusicSources) {
        com.arflix.tv.ui.screens.music.MusicSourcesDialog(musicSourcesViewModel) { showMusicSources = false }
    }
    var showQualityFilterEditor by remember { mutableStateOf(false) }
    var editingQualityFilterId by remember { mutableStateOf<String?>(null) }
    var qualityFilterDeviceName by remember { mutableStateOf("") }
    var showAiModelDialog by remember { mutableStateOf(false) }
    var showAiApiKeyDialog by remember { mutableStateOf(false) }
    var showBilingualSettingsDialog by remember { mutableStateOf(false) }
    var showHomeBillboardDialog by remember { mutableStateOf(false) }
    var showCustomPosterDialog by remember { mutableStateOf(false) }
    var showCustomUserAgentDialog by remember { mutableStateOf(false) }
    var qualityFilterRegexPattern by remember { mutableStateOf("") }
    var showHomeServerInput by remember { mutableStateOf(false) }
    var showPlexHomeServerInput by remember { mutableStateOf(false) }
    var homeServerUrl by remember { mutableStateOf("") }
    var homeServerDisplayName by remember { mutableStateOf("") }
    var homeServerUsername by remember { mutableStateOf("") }
    var homeServerPassword by remember { mutableStateOf("") }
    var plexHomeServerDisplayName by remember { mutableStateOf("") }
    var plexHomeServerUrl by remember { mutableStateOf("") }

    val stremioAddons = remember(uiState.addons) {
        uiState.addons.filter { it.runtimeKind == RuntimeKind.STREMIO }
    }

    // The categories page in one place, so the focus arithmetic below and the
    // page itself can never disagree about which list is on screen.
    val iptvTabBarVisible = uiState.iptvSelectedHasCatalogTabs
    val iptvCatalogKind = uiState.iptvCategoryTab.catalogKind()
    val iptvCatalogCategories = when (iptvCatalogKind) {
        StalkerCatalogKind.MOVIES -> uiState.iptvStalkerVodCategories
        StalkerCatalogKind.SERIES -> uiState.iptvStalkerSeriesCategories
        null -> emptyList()
    }
    val orderedLiveGroups = remember(
        uiState.iptvSelectedPlaylistId, uiState.iptvAvailableGroups, uiState.iptvGroupOrder
    ) {
        orderedIptvGroups(
            uiState.iptvSelectedPlaylistId.orEmpty(),
            uiState.iptvAvailableGroups,
            uiState.iptvGroupOrder
        )
    }

    val sectionMaxIndex: (String) -> Int = { section ->
        when (section) {
            in tvGeneralSectionIds -> (tvGeneralRowsForSection(section).size - 1).coerceAtLeast(0)
            "iptv" -> if (showIptvCategoriesSettings) {
                if (iptvCatalogKind != null) {
                    // Tab bar + (bulk-toggle row) + category rows.
                    lastStalkerCategoryIndex(iptvCatalogCategories.size)
                } else {
                val groups = orderedLiveGroups
                // (Tab bar) + reset row + (bulk-toggle row) + category rows.
                groups.size + (firstIptvGroupIndex(groups, iptvTabBarVisible) - 1)
                }
            } else {
                // Add-Playlist + M3U rows + Stalker rows + order + VOD search
                // + EPG actions + favorites-on-home + refresh + clear + fallback logos + start in last channel
                // + merge channels from several sources
                9 + uiState.iptvPlaylists.size + uiState.iptvStalkerPortals.size
            }
            "stream_integrations" -> uiState.streamProviderItems.size
            "home_server" -> uiState.homeServerConnections.size + 3
            "catalogs" -> uiState.catalogs.size + 2 // Add + Import + Built-in collections toggle + catalogs
            "stremio" -> stremioAddons.size + 2 // rows + refresh + community + add button
            "plugins" -> pluginsMaxIndex
            in tvAccountSectionIds -> tvAccountRows(section).lastIndex
            else -> 0
        }
    }

    val focusRequester = remember { FocusRequester() }
    val scrollState = key(contentSection, showIptvCategoriesSettings) { rememberScrollState() }
    val sectionScrollState = rememberScrollState()
    // Keeps a focused row clear of the faded edges, with the heading above it in view.
    val revealMargin = with(androidx.compose.ui.platform.LocalDensity.current) { 32.dp.toPx() }
    val focusTracker = remember(contentSection, showIptvCategoriesSettings) { SettingsFocusTracker() }
    val sectionFocusTracker = remember { SettingsFocusTracker() }
    val openSubtitlePicker = {
        viewModel.refreshSubtitleOptions()
        val options = uiState.subtitleOptions
        subtitlePickerIndex = options.indexOfFirst { it.equals(uiState.defaultSubtitle, ignoreCase = true) }
            .coerceAtLeast(0)
        showSubtitlePicker = true
    }
    val openSecondarySubtitlePicker = {
        viewModel.refreshSubtitleOptions()
        val options = uiState.subtitleOptions
        secondarySubtitlePickerIndex = options.indexOfFirst { it.equals(uiState.secondarySubtitle, ignoreCase = true) }
            .coerceAtLeast(0)
        showSecondarySubtitlePicker = true
    }
    val openAudioLanguagePicker = {
        viewModel.refreshAudioLanguageOptions()
        val options = uiState.audioLanguageOptions
        audioLanguagePickerIndex = options.indexOfFirst { it.equals(uiState.defaultAudioLanguage, ignoreCase = true) }
            .coerceAtLeast(0)
        showAudioLanguagePicker = true
    }
    val openSecondaryAudioPicker = {
        viewModel.refreshAudioLanguageOptions()
        secondaryAudioPickerIndex = secondaryAudioLanguageOptions(uiState.audioLanguageOptions)
            .indexOfFirst { it.equals(uiState.secondaryAudioLanguage, ignoreCase = true) }
            .coerceAtLeast(0)
        showSecondaryAudioPicker = true
    }
    val openDnsProviderPicker = {
        val options = uiState.dnsProviderOptions
        dnsProviderPickerIndex = options.indexOfFirst { it.equals(uiState.dnsProvider, ignoreCase = true) }
            .coerceAtLeast(0)
        showDnsProviderPicker = true
    }
    val openIptvCategories: (String) -> Unit = { playlistId ->
        viewModel.setIptvSelectedPlaylistId(playlistId)
        showIptvCategoriesSettings = true
        activeZone = Zone.CONTENT
        contentFocusIndex = 0
        iptvActionIndex = 0
        iptvHeldGroup = null
    }
    val openContentLanguagePicker = {
        contentLanguagePickerIndex = TMDB_LANGUAGES.indexOfFirst { it.first == uiState.contentLanguage }.coerceAtLeast(0)
        showContentLanguagePicker = true
    }
    val openUiModeWarningDialog = {
        nextUiMode = when (uiState.deviceModeOverride) {
            "auto" -> "tv"
            "tv" -> "tablet"
            "tablet" -> "phone"
            else -> "auto"
        }
        showUiModeWarningDialog = true
    }

    LaunchedEffect(showSubtitlePicker, uiState.subtitleOptions) {
        if (showSubtitlePicker) {
            val options = uiState.subtitleOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.defaultSubtitle, ignoreCase = true) }
            subtitlePickerIndex = if (targetIndex >= 0) targetIndex else subtitlePickerIndex.coerceIn(0, maxIndex)
        }
    }

    LaunchedEffect(showSecondarySubtitlePicker, uiState.subtitleOptions) {
        if (showSecondarySubtitlePicker) {
            val options = uiState.subtitleOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.secondarySubtitle, ignoreCase = true) }
            secondarySubtitlePickerIndex = if (targetIndex >= 0) targetIndex else secondarySubtitlePickerIndex.coerceIn(0, maxIndex)
        }
    }

    LaunchedEffect(showAudioLanguagePicker, uiState.audioLanguageOptions) {
        if (showAudioLanguagePicker) {
            val options = uiState.audioLanguageOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.defaultAudioLanguage, ignoreCase = true) }
            audioLanguagePickerIndex = if (targetIndex >= 0) targetIndex else audioLanguagePickerIndex.coerceIn(0, maxIndex)
        }
    }

    LaunchedEffect(showDnsProviderPicker, uiState.dnsProviderOptions) {
        if (showDnsProviderPicker) {
            val options = uiState.dnsProviderOptions
            val maxIndex = (options.size - 1).coerceAtLeast(0)
            val targetIndex = options.indexOfFirst { it.equals(uiState.dnsProvider, ignoreCase = true) }
            dnsProviderPickerIndex = if (targetIndex >= 0) targetIndex else dnsProviderPickerIndex.coerceIn(0, maxIndex)
        }
    }

    // Reset content scroll AND position cache when switching sections.
    LaunchedEffect(contentSection, uiState.catalogs.size) {
        if (contentSection == "catalogs") {
            contentFocusIndex = contentFocusIndex.coerceAtMost(uiState.catalogs.size + 2)
        }
    }

    // Also while focus is elsewhere: leaving the column in the middle of a held key must not leave
    // the selected section out of view.
    LaunchedEffect(Unit) {
        if (isTouchDevice) return@LaunchedEffect
        snapshotFlow { sectionIndex }.collectLatest { index ->
            androidx.compose.runtime.withFrameNanos { }
            sectionFocusTracker.revealDelta(index, revealMargin)?.let { delta ->
                val target = if (index == 0) 0
                    else (sectionScrollState.value + delta).toInt().coerceIn(0, sectionScrollState.maxValue)
                if (target != sectionScrollState.value) sectionScrollState.animateScrollTo(target, tween(100, easing = FastOutSlowInEasing))
                return@collectLatest
            }
            val maxScroll = sectionScrollState.maxValue
            if (maxScroll <= 0) return@collectLatest
            val maxIndex = sections.lastIndex.coerceAtLeast(1)
            val ratio = index.coerceIn(0, maxIndex).toFloat() / maxIndex.toFloat()
            val targetScroll = (maxScroll * ratio).toInt().coerceIn(0, maxScroll)
            if (abs(sectionScrollState.value - targetScroll) > 24) {
                // Keep the transition short and cancellable. A long default spring
                // makes rapid DPAD presses feel delayed and leaves the sidebar behind.
                sectionScrollState.animateScrollTo(
                    targetScroll,
                    animationSpec = tween(100, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    // TV reveals measured rows; touch uses native bring-into-view. A new
    // subpage gets its own tracker even if its first focused index is unchanged.
    LaunchedEffect(
        focusTracker,
        contentSection,
        activeZone,
        uiState.catalogs.size,
        uiState.addons.size
    ) {
        if (activeZone != Zone.CONTENT) return@LaunchedEffect
        if (!isTouchDevice && contentSection == "catalogs") return@LaunchedEffect

        // Observe focus outside composition. Restarting the whole SettingsScreen for
        // every row move recreates unrelated panels and their callbacks on the UI thread.
        snapshotFlow { contentFocusIndex }.collectLatest { focusedIndex ->
            if (!isTouchDevice) {
                // Let newly selected sections attach; never retain detached coordinates.
                androidx.compose.runtime.withFrameNanos { }
                // The focused row opens its explanation: measure once that is laid out.
                val grouped = contentSection in tvGeneralSectionIds
                if (grouped) androidx.compose.runtime.withFrameNanos { }
                focusTracker.revealDelta(focusedIndex, if (grouped) revealMargin else 0f)?.let { delta ->
                    // The first row brings the section's title back with it.
                    val target = if (grouped && focusedIndex == 0) 0
                        else (scrollState.value + delta).toInt().coerceIn(0, scrollState.maxValue)
                    if (target != scrollState.value) scrollState.animateScrollTo(target, tween(100, easing = FastOutSlowInEasing))
                    return@collectLatest
                }
            }

            val requester = focusTracker.requesters[focusedIndex]
            if (requester != null && isTouchDevice) {
                runCatching { requester.bringIntoView() }
                return@collectLatest
            }

            // Fall back to the ratio only while measured positions are unknown.
            val maxScroll = scrollState.maxValue
            val currentScroll = scrollState.value
            if (maxScroll <= 0) return@collectLatest
            val currentSection = contentSection
            val maxIndex = sectionMaxIndex(currentSection).coerceAtLeast(1)
            val clampedFocus = focusedIndex.coerceIn(0, maxIndex)
            val ratio = clampedFocus.toFloat() / maxIndex.toFloat()
            val targetScroll = (maxScroll * ratio).toInt().coerceIn(0, maxScroll)
            if (abs(currentScroll - targetScroll) > 24) {
                if (isTouchDevice) {
                    scrollState.animateScrollTo(targetScroll)
                } else {
                    scrollState.animateScrollTo(
                        targetScroll,
                        animationSpec = tween(100, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    LaunchedEffect(showIptvInput) {
        if (!showIptvInput) {
            editingIptvIndex = -1
        }
    }

    var showCloudDisconnectConfirm by remember { mutableStateOf(false) }
    var showTraktDisconnectConfirm by remember { mutableStateOf(false) }
    var showMdbListDisconnectConfirm by remember { mutableStateOf(false) }
    var cloudDialogEmail by remember { mutableStateOf("") }
    var cloudDialogPassword by remember { mutableStateOf("") }

    LaunchedEffect(uiState.showCloudEmailPasswordDialog) {
        if (uiState.showCloudEmailPasswordDialog) {
            cloudDialogEmail = ""
            cloudDialogPassword = ""
        }
    }

    LaunchedEffect(uiState.shouldSwitchProfile) {
        if (uiState.shouldSwitchProfile) {
            viewModel.onCloudProfileSwitchHandled()
            onSwitchProfile()
        }
    }

    fun openCatalogEditor(catalog: CatalogConfig) {
        if (uiState.isKidsProfile && com.arflix.tv.data.repository.KidsTrustedTitles.isTrustedSource(catalog)) {
            kidsCatalogOptions = catalog
        } else if (uiState.isKidsProfile && com.arflix.tv.data.repository.KidsTrustedCatalogs.isApprovable(catalog)) {
            viewModel.openKidsCatalogApproval(catalog)
        } else {
            renameCatalogId = catalog.id
            renameCatalogTitle = catalog.title
            showCatalogRename = true
        }
    }

    val hasBlockingModal by remember { derivedStateOf {
        showCustomAddonInput ||
        showCommunityAddons ||
        showIptvInput ||
        showStalkerInput ||
        showStalkerRename ||
        showHomeServerInput ||
        showPlexHomeServerInput ||
        showCatalogInput ||
        showCatalogRename ||
        kidsCatalogOptions != null ||
        uiState.kidsListApproval != null ||
        uiState.kidsCatalogApproval != null ||
        youTubeManagerCatalogId != null ||
        showYouTubeAddInput ||
        uiState.pendingYouTubeUrl != null ||
        showSubtitlePicker ||
        showSecondarySubtitlePicker ||
        showAudioLanguagePicker ||
        showDnsProviderPicker ||
        showContentLanguagePicker ||
        showUiModeWarningDialog ||
        showQualityFiltersModal ||
        newsDialog != null ||
        showMusicSources ||
        showQualityFilterEditor ||
        showCredits || showPlaybackCompatibility || showStorage || showAssistant ||
        addonConfigureTarget != null ||
        showAiModelDialog ||
        showAiApiKeyDialog ||
        showBilingualSettingsDialog ||
        showHomeBillboardDialog ||
        showCustomPosterDialog ||
        showCustomUserAgentDialog ||
        uiState.aiKeyServerState.isActive ||
        uiState.showCloudPairDialog ||
        uiState.showCloudEmailPasswordDialog ||
        uiState.traktCode != null ||
        uiState.weTrakrCode != null ||
        uiState.simklUserCode != null ||
        uiState.mdbListCode != null ||
        uiState.showMdbListApiKeyDialog ||
        uiState.plexHomeServerAuth != null ||
        uiState.showAppUpdateDialog ||
        uiState.showUnknownSourcesDialog ||
        showCloudDisconnectConfirm ||
        showTraktDisconnectConfirm ||
        showMdbListDisconnectConfirm ||
        showCatalogPackInput ||
        showDeletePackConfirm ||
        uiState.isPackLoading ||
        uiState.packError != null ||
        uiState.pendingPackManifest != null ||
        pluginsModalOpen
    } }

    val inputFocusModifier = rememberSettingsInputFocusModifier(focusRequester, !isTouchDevice, hasBlockingModal)

    // Same D-pad repeat throttle as Home and Details, so holding a direction
    // key walks the settings lists at a readable pace instead of blurring.
    val dpadRepeatGate = rememberArvioDpadRepeatGate(
        horizontalMinRepeatIntervalMs = 80L,
        verticalMinRepeatIntervalMs = 112L
    )

    val resetRowActions: () -> Unit = {
        integrationActionIndex = 0
        addonActionIndex = 0
        iptvActionIndex = 0
        iptvHeldGroup = null
        catalogActionIndex = 0
    }
    // Swaps the panel at once: the page and the focus on it have to change together.
    val showPage: (String?, Int) -> Unit = { page, focusIndex ->
        resetRowActions()
        showIptvCategoriesSettings = false
        linkedPage = page
        contentSection = page ?: sections[sectionIndex]
        contentFocusIndex = focusIndex
        panelFadeScope.launch {
            panelFade.snapTo(0f)
            panelFade.animateTo(1f, com.arflix.tv.ui.theme.Motion.enter(com.arflix.tv.ui.theme.Motion.STANDARD))
        }
    }
    val openSettingsLink: (Int) -> Unit = { rowId ->
        when (rowId) {
            LINK_TELEGRAM_ROW -> {
                leftFromRow = rowId
                onNavigateToTelegramSettings()
            }
            LINK_USENET_ROW -> {
                leftFromRow = rowId
                onNavigateToUsenetSettings()
            }
            else -> {
                activeZone = Zone.CONTENT
                showPage(tvSettingsLinkTarget(rowId), 0)
                if (rowId == LINK_SOURCE_ORDER_ROW && uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) {
                    integrationActionIndex = 1
                }
            }
        }
    }
    // One step out of the panel: from a linked page to the page it was opened from, and from
    // there to the section column.
    val leaveContent: () -> Unit = {
        val page = linkedPage
        if (page != null) {
            showPage(null, tvSettingsLinkIndex(sections[sectionIndex], page))
        } else {
            resetRowActions()
            activeZone = Zone.SECTION
        }
    }

    // One press used to reach two receivers: this screen's key handling consumed
    // Key.Back on the way down, and the system's back dispatcher invoked
    // BackHandler on its own afterwards - so the categories screen closed and the
    // zone stepped back as well, two views for one press. Consuming the key event
    // cannot prevent that: the app sets android:enableOnBackInvokedCallback, so
    // the dispatcher hears about the press through its own channel and does not
    // care whether a view swallowed the key. Everywhere else the two receivers
    // happened to do the same thing, which is why the double step stayed
    // invisible until the categories screen made them differ.
    //
    // BackHandler is therefore the only owner of Back. It is also the one that
    // always arrives: on API 33+ through the back dispatcher, below that through
    // Activity.onKeyUp, which now reaches it because nothing consumes the key any
    // more. Key.Escape keeps its own branch in the key handling below - no
    // dispatcher speaks for it - and calls the same lambda, so the two can never
    // drift apart.
    val topBarReveal = com.arflix.tv.ui.components.rememberTopBarReveal(activeZone == Zone.SIDEBAR)
    val goBack: () -> Unit = {
        when (activeZone) {
            Zone.SIDEBAR -> onBack()
            Zone.SECTION -> {
                activeZone = Zone.SIDEBAR
                isSidebarFocused = true
            }
            Zone.CONTENT -> {
                val inIptvCategories =
                    linkedPage == "iptv" && showIptvCategoriesSettings
                when {
                    // Let go of the group, but stay on the categories screen.
                    inIptvCategories && iptvHeldGroup != null -> iptvHeldGroup = null
                    inIptvCategories -> {
                        showIptvCategoriesSettings = false
                        contentFocusIndex = 0
                        iptvActionIndex = 0
                    }
                    else -> leaveContent()
                }
            }
        }
    }

    BackHandler(enabled = !isTouchDevice && !hasBlockingModal) {
        // Here and not in goBack(): Left leaves a page the same way, but keeps the bar as it is.
        topBarReveal.show()
        goBack()
    }
    BackHandler(enabled = isTouchDevice && mobilePage == "MAIN" && currentProfile == null && !hasBlockingModal) { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
            .then(inputFocusModifier)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                    if (isTouchDevice) return@onPreviewKeyEvent false
                    if (hasBlockingModal) return@onPreviewKeyEvent false

                // One physical OK press is one action, even when a remote repeats it.
                if (isRepeatedSettingsSelect(event)) return@onPreviewKeyEvent true
                if (event.type == KeyEventType.KeyUp &&
                    (event.key == Key.Enter || event.key == Key.DirectionCenter || event.key == Key.NumPadEnter)) {
                    return@onPreviewKeyEvent true
                }

                if (event.type == KeyEventType.KeyUp && isArvioDpadNavigationKey(event.key)) {
                    dpadRepeatGate.reset()
                }
                if (
                    event.type == KeyEventType.KeyDown &&
                    isArvioDpadNavigationKey(event.key) &&
                    dpadRepeatGate.shouldSkip(
                        keyCode = event.nativeKeyEvent.keyCode,
                        repeatCount = event.nativeKeyEvent.repeatCount,
                        nowMs = SystemClock.elapsedRealtime()
                    )
                ) {
                    return@onPreviewKeyEvent true
                }

                if (event.type == KeyEventType.KeyDown) {
                    // Long lists: only arriving at the top brings the bar back, not every step up.
                    topBarReveal.onKeyDown(event.key, activeZone == Zone.SIDEBAR,
                        showOnUp = (if (activeZone == Zone.CONTENT) contentFocusIndex else sectionIndex) <= 1)
                    val currentSection = linkedPage ?: sections[sectionIndex]
                    val focusedStremioAddon = stremioAddons.getOrNull(contentFocusIndex)
                    val focusedStremioAddonMaxAction = focusedStremioAddon
                        ?.let { addonRowActions(it).size - 1 }
                        ?: 0

                    val isRtl = isRtlLayoutDirection
                    val actualKey = event.key
                    val logicalKey = if (isRtl) {
                        when (actualKey) {
                            Key.DirectionLeft -> Key.DirectionRight
                            Key.DirectionRight -> Key.DirectionLeft
                            else -> actualKey
                        }
                    } else actualKey

                    // "Hold and move": while a category group is held, D-pad
                    // up/down carries the group along instead of moving the
                    // focus. Returns true when the press was consumed by it.
                    val moveHeldIptvGroup: (Boolean) -> Boolean = handler@{ moveUp ->
                        val heldGroup = iptvHeldGroup
                        // Never on the movies or series tab: there is no order
                        // to carry a category along in (see the tab bar).
                        if (heldGroup == null || currentSection != "iptv" ||
                            !showIptvCategoriesSettings || iptvCatalogKind != null
                        ) {
                            return@handler false
                        }
                        val heldPlaylistId = uiState.iptvSelectedPlaylistId.orEmpty()
                        val heldGroups = orderedLiveGroups
                        val heldFirstIndex = firstIptvGroupIndex(heldGroups, iptvTabBarVisible)
                        if (heldGroup !in heldGroups || contentFocusIndex - heldFirstIndex !in heldGroups.indices) {
                            // The group is gone (the playlist reloaded) or the focus is not on a
                            // category row at all - let go and navigate normally. The position
                            // itself stays with contentFocusIndex: reading it back out of the
                            // ordered list would lag behind a move that is still being written.
                            iptvHeldGroup = null
                            return@handler false
                        }
                        val target = heldGroupMoveTarget(contentFocusIndex, heldFirstIndex, heldGroups.size, moveUp)
                        if (target != null) {
                            if (moveUp) viewModel.moveIptvGroupUp(heldPlaylistId, heldGroup)
                            else viewModel.moveIptvGroupDown(heldPlaylistId, heldGroup)
                            contentFocusIndex = target
                        }
                        // At the very top or bottom nothing moves, but the group
                        // stays held and the press is swallowed.
                        true
                    }

                    // Sub-focus column the categories screen keeps when the focus
                    // steps to [targetIndex]. Only there - the playlist rows carry
                    // six chips and the catalog rows five, so clamping them needs a
                    // rule per row type and is a change of its own.
                    val nextIptvActionIndex: (Int) -> Int = { targetIndex ->
                        if (currentSection == "iptv" && showIptvCategoriesSettings) {
                            when {
                                // Landing on the tab bar: the column is the tab
                                // cursor, so it shows which tab is open rather
                                // than starting at the left every time.
                                iptvTabBarVisible && targetIndex == 0 -> uiState.iptvCategoryTab.ordinal
                                // A catalog row carries one chip, so there is
                                // no column to keep.
                                iptvCatalogKind != null -> 0
                                else -> {
                                    val groups = orderedLiveGroups
                                    keptIptvActionIndex(
                                        actionIndex = iptvActionIndex,
                                        targetFocusIndex = targetIndex,
                                        firstGroupIndex = firstIptvGroupIndex(groups, iptvTabBarVisible),
                                        groupCount = groups.size
                                    )
                                }
                            }
                        } else 0
                    }

                    when (logicalKey) {
                        // Key.Back deliberately absent: BackHandler owns it, see goBack().
                        Key.Escape -> {
                            goBack()
                            true
                        }
                        Key.DirectionLeft -> {
                            when (activeZone) {
                                Zone.CONTENT -> {
                                    iptvHeldGroup = null
                                    val m3uCount = uiState.iptvPlaylists.size
                                    val stalkerCount = uiState.iptvStalkerPortals.size
                                    val stalkerStart = m3uCount + 1
                                    val stalkerEnd = m3uCount + stalkerCount
                                    if (currentSection == "stream_integrations") {
                                        if (contentFocusIndex == 0 && integrationActionIndex > 0) {
                                            integrationActionIndex--
                                        } else if (contentFocusIndex > 0 && integrationActionIndex > 0) {
                                            integrationActionIndex--
                                        } else {
                                            goBack()
                                        }
                                    } else if (currentSection == "stremio" && contentFocusIndex < stremioAddons.size && addonActionIndex > 0) {
                                        addonActionIndex--
                                    } else if (currentSection == "iptv" && showIptvCategoriesSettings &&
                                        iptvTabBarVisible && contentFocusIndex == 0 && iptvActionIndex > 0
                                    ) {
                                        val previous = StalkerCategoryTab.entries.getOrNull(iptvActionIndex - 1)
                                        if (previous != null) {
                                            iptvActionIndex--
                                            viewModel.setIptvCategoryTab(previous)
                                        }
                                    } else if (currentSection == "iptv" &&
                                        iptvActionIndex > 0 &&
                                        (
                                            showIptvCategoriesSettings && contentFocusIndex > 0 ||
                                                !showIptvCategoriesSettings && (contentFocusIndex in 1..m3uCount || (stalkerCount > 0 && contentFocusIndex in stalkerStart..stalkerEnd))
                                            )
                                    ) {
                                        iptvActionIndex--
                                    } else if (currentSection == "catalogs" && contentFocusIndex > 2 && catalogActionIndex > 0) {
                                        catalogActionIndex--
                                    } else {
                                        goBack()
                                    }
                                }
                                Zone.SECTION -> {
                                    Unit
                                }
                                Zone.SIDEBAR -> {
                                    if (sidebarFocusIndex > 0) {
                                        sidebarFocusIndex = (sidebarFocusIndex - 1).coerceIn(0, maxSidebarIndex)
                                    }
                                }
                            }
                            true
                        }
                        Key.DirectionRight -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> {
                                    if (sidebarFocusIndex < maxSidebarIndex) {
                                        sidebarFocusIndex = (sidebarFocusIndex + 1).coerceIn(0, maxSidebarIndex)
                                    }
                                }
                                Zone.SECTION -> {
                                    activeZone = Zone.CONTENT
                                    integrationActionIndex = if (currentSection == "stream_integrations" && contentFocusIndex == 0) {
                                        if (uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) 1 else 0
                                    } else {
                                        0
                                    }
                                    addonActionIndex = 0
                                    iptvActionIndex = 0
                                    iptvHeldGroup = null
                                    catalogActionIndex = 0
                                }
                                Zone.CONTENT -> {
                                    iptvHeldGroup = null
                                    val m3uCount = uiState.iptvPlaylists.size
                                    val stalkerCount = uiState.iptvStalkerPortals.size
                                    val stalkerStart = m3uCount + 1
                                    val stalkerEnd = m3uCount + stalkerCount
                                    if (currentSection == "stream_integrations") {
                                        val maxAction = if (contentFocusIndex == 0) {
                                            1
                                        } else {
                                            if (uiState.streamProviderItems.size > 1) 2 else 0
                                        }
                                        if (integrationActionIndex < maxAction) {
                                            integrationActionIndex++
                                        }
                                    } else if (currentSection == "stremio" &&
                                        contentFocusIndex in 0 until stremioAddons.size &&
                                        addonActionIndex < focusedStremioAddonMaxAction
                                    ) {
                                        addonActionIndex++
                                    } else if (currentSection == "iptv" && showIptvCategoriesSettings &&
                                        iptvTabBarVisible && contentFocusIndex == 0
                                    ) {
                                        // On the tab bar the cursor and the open
                                        // tab are the same thing: stepping to the
                                        // next button opens it, no OK needed.
                                        val next = StalkerCategoryTab.entries.getOrNull(iptvActionIndex + 1)
                                        if (next != null) {
                                            iptvActionIndex++
                                            viewModel.setIptvCategoryTab(next)
                                        }
                                    } else if (currentSection == "iptv" && showIptvCategoriesSettings &&
                                        iptvCatalogKind == null &&
                                        contentFocusIndex >= firstIptvGroupIndex(
                                            orderedLiveGroups,
                                            iptvTabBarVisible
                                        ) &&
                                        iptvActionIndex < 1
                                    ) {
                                        iptvActionIndex++
                                    } else if (currentSection == "iptv" && !showIptvCategoriesSettings && contentFocusIndex in 1..m3uCount && iptvActionIndex < iptvRowMaxAction()) {
                                        iptvActionIndex++
                                    } else if (currentSection == "iptv" && !showIptvCategoriesSettings && stalkerCount > 0 && contentFocusIndex in stalkerStart..stalkerEnd && iptvActionIndex < iptvRowMaxAction()) {
                                        iptvActionIndex++
                                    } else if (currentSection == "catalogs" && contentFocusIndex > 2 && catalogActionIndex < 5) {
                                        catalogActionIndex++
                                    }
                                }
                            }
                            true
                        }
                        Key.DirectionUp -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> Unit
                                Zone.SECTION -> {
                                    if (sectionIndex > 0) {
                                        sectionIndex--
                                        contentFocusIndex = 0 // Reset content focus when changing section
                                        integrationActionIndex = 0
                                        addonActionIndex = 0
                                        iptvActionIndex = 0
                                        iptvHeldGroup = null
                                        catalogActionIndex = 0
                                        showIptvCategoriesSettings = false
                                    } else {
                                        activeZone = Zone.SIDEBAR
                                        isSidebarFocused = true
                                    }
                                }
                                Zone.CONTENT -> {
                                    if (!moveHeldIptvGroup(true)) {
                                        if (contentFocusIndex > 0) {
                                            contentFocusIndex--
                                            integrationActionIndex = if (currentSection == "stream_integrations" && contentFocusIndex == 0) {
                                                if (uiState.streamSearchMode == StreamSearchMode.SEQUENTIAL) 1 else 0
                                            } else {
                                                0
                                            }
                                            addonActionIndex = 0 // Reset to toggle when changing rows
                                            iptvActionIndex = nextIptvActionIndex(contentFocusIndex)
                                            iptvHeldGroup = null
                                            catalogActionIndex = 0
                                        } else if (linkedPage == null) {
                                            // Not on a page reached from a row, such as the playlists
                                            // and their categories: walking up a list runs into its
                                            // top edge all the time, and handing the focus to the
                                            // section column there drops the user out of the page they
                                            // are working in. Back leaves it, Up does not.
                                            activeZone = Zone.SECTION
                                        }
                                    }
                                }
                            }
                            true
                        }
                        Key.DirectionDown -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> {
                                    activeZone = Zone.SECTION
                                    isSidebarFocused = false
                                }
                                Zone.SECTION -> {
                                    if (sectionIndex < sections.size - 1) {
                                        sectionIndex++
                                        contentFocusIndex = 0 // Reset content focus when changing section
                                        integrationActionIndex = 0
                                        addonActionIndex = 0
                                        iptvActionIndex = 0
                                        iptvHeldGroup = null
                                        catalogActionIndex = 0
                                        showIptvCategoriesSettings = false
                                    }
                                }
                                Zone.CONTENT -> {
                                    if (!moveHeldIptvGroup(false)) {
                                        val maxIndex = sectionMaxIndex(currentSection)
                                        if (contentFocusIndex < maxIndex) {
                                            contentFocusIndex++
                                            integrationActionIndex = 0
                                            addonActionIndex = 0 // Reset to toggle when changing rows
                                            iptvActionIndex = nextIptvActionIndex(contentFocusIndex)
                                            iptvHeldGroup = null
                                            catalogActionIndex = 0
                                        }
                                    }
                                }
                            }
                            true
                        }
                        Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                            when (activeZone) {
                                Zone.SIDEBAR -> {
                                    if (hasProfile && sidebarFocusIndex == 0) {
                                        onSwitchProfile()
                                    } else {
                                        when (topBarFocusedItem(sidebarFocusIndex, hasProfile)) {
                                            SidebarItem.SEARCH -> onNavigateToSearch()
                                            SidebarItem.HOME -> onNavigateToHome()
                                            SidebarItem.TV -> onNavigateToTv()
                                            SidebarItem.WATCHLIST -> onNavigateToWatchlist()
                                            SidebarItem.NEWS -> com.arflix.tv.ui.components.NewsNavigation.open()
                                            SidebarItem.MUSIC -> com.arflix.tv.ui.components.MusicNavigation.open()
                                            SidebarItem.SETTINGS -> { /* Already here */ }
                                            null -> Unit
                                        }
                                    }
                                }
                                Zone.SECTION -> activeZone = Zone.CONTENT
                                Zone.CONTENT -> {
                                    when (currentSection) {
                                        in tvGeneralSectionIds -> {
                                            when (tvGeneralRowsForSection(currentSection).getOrNull(contentFocusIndex)) {
                                                in TV_SETTINGS_LINK_ROWS ->
                                                    openSettingsLink(tvGeneralRowsForSection(currentSection)[contentFocusIndex])
                                                0 -> openContentLanguagePicker()
                                                1 -> openSubtitlePicker()
                                                2 -> openSecondarySubtitlePicker()
                                                3 -> openAudioLanguagePicker()
                                                SECONDARY_AUDIO_ROW -> openSecondaryAudioPicker()
                                                AUTO_SOURCE_FAILOVER_ROW -> viewModel.setAutoSourceFailover(!uiState.autoSourceFailover)
                                                P2P_TORRENTS_ROW -> com.arflix.tv.p2p.P2pSettings.toggle()
                                                EXTERNAL_PLAYER_ROW -> viewModel.setExternalPlayer(!uiState.externalPlayer)
                                                4 -> viewModel.cycleSubtitleSize()
                                                5 -> viewModel.cycleSubtitleColor()
                                                6 -> viewModel.cycleSubtitleOffset()
                                                7 -> viewModel.cycleSubtitleStyle()
                                                SUBTITLE_OUTLINE_COLOR_ROW -> viewModel.cycleSubtitleOutlineColor()
                                                42 -> viewModel.cycleSubtitleFont()
                                                8 -> viewModel.toggleSubtitleStylized()
                                                9 -> viewModel.setFilterSubtitlesByLanguage(!uiState.filterSubtitlesByLanguage)
                                                45 -> viewModel.setUseForcedSubtitles(!uiState.useForcedSubtitles)
                                                BILINGUAL_SUBTITLES_ROW -> showBilingualSettingsDialog = true
                                                10 -> viewModel.setAutoPlayNext(!uiState.autoPlayNext)
                                                11 -> viewModel.setAutoPlaySingleSource(!uiState.autoPlaySingleSource)
                                                12 -> viewModel.cycleAutoPlayMinQuality()
                                                43 -> viewModel.cycleAutoPlayMaxQuality()
                                                44 -> viewModel.cycleAutoPlayMaxSize()
                                                13 -> viewModel.setTrailerAutoPlay(!uiState.trailerAutoPlay)
                                                14 -> viewModel.setTrailerSoundEnabled(!uiState.trailerSoundEnabled)
                                                15 -> viewModel.cycleFrameRateMatchingMode()
                                                16 -> showQualityFiltersModal = true
                                                17 -> viewModel.toggleCardLayoutMode()
                                                18 -> openUiModeWarningDialog()
                                                20 -> viewModel.setOledBlackBackground(!uiState.oledBlackBackground)
                                                21 -> viewModel.cycleClockFormat()
                                                22 -> viewModel.setShowBudget(!uiState.showBudget)
                                                41 -> viewModel.setShowEpisodeRatings(!uiState.showEpisodeRatings)
                                                46 -> viewModel.cycleAnimeStructuringStyle()
                                                 36 -> viewModel.setSmoothScrolling(!uiState.smoothScrolling)
                                                23 -> viewModel.setSpoilerBlurEnabled(!uiState.spoilerBlurEnabled)
                                                24 -> viewModel.cycleAccentColor()
                                                25 -> openDnsProviderPicker()
                                                26 -> viewModel.setShowLoadingStats(!uiState.showLoadingStats)
                                                35 -> showCustomUserAgentDialog = true
                                                27 -> viewModel.cycleVolumeBoost()
                                                28 -> viewModel.setSubtitleAiEnabled(!uiState.subtitleAiEnabled)
                                                29 -> showAiModelDialog = true
                                                30 -> viewModel.setSubtitleAiAutoSelect(!uiState.subtitleAiAutoSelect)
                                                38 -> viewModel.setSubtitleAiFindBestMatch(!uiState.subtitleAiFindBestMatch)
                                                48 -> viewModel.setSubtitleHearingSync(!uiState.subtitleHearingSync)
                                                39 -> viewModel.setSubtitlePreloadEnabled(!uiState.subtitlePreloadEnabled)
                                                40 -> viewModel.setDolbyVisionCompatEnabled(!uiState.dolbyVisionCompatEnabled)
                                                31 -> viewModel.setSubtitleRemoveHearingImpaired(!uiState.subtitleRemoveHearingImpaired)
                                                32 -> showAiApiKeyDialog = true
                                                33 -> viewModel.startAiKeyServer()
                                                51, 52 -> onLiveAiSubsRowClick(context, tvGeneralRowsForSection(currentSection)[contentFocusIndex])
                                                34 -> viewModel.cycleTrailerDelay()
                                                47 -> viewModel.cycleGuideRowCount()
                                                37 -> viewModel.setTrailerInCards(!uiState.trailerInCards)
                                                49 -> viewModel.cycleHomeStyle()
                                                HOME_BILLBOARD_ROW -> showHomeBillboardDialog = true
                                                CUSTOM_POSTER_ROW -> showCustomPosterDialog = true
                                                TITLE_COLORS_ROW -> com.arflix.tv.ui.theme.VisualEffects.toggleTitleColors(context)
                                                LIGHT_MODE_ROW -> com.arflix.tv.ui.theme.VisualEffects.toggleLightMode(context)
                                                50 -> viewModel.setWatchlistOnHome(!uiState.watchlistOnHome)
                                                59 -> viewModel.setComingUpOnHome(!uiState.comingUpOnHome)
                                                53 -> viewModel.cyclePlaybackCacheSize()
                                                VOD_BUFFER_ROW -> com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleVod(context)
                                                LIVE_BUFFER_ROW -> com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleLive(context)
                                                LIVE_TIMESHIFT_ROW -> com.arflix.tv.ui.screens.tv.live.LiveTimeshiftPrefs.cycle(context)
                                                ADDON_PUBLIC_GUIDE_ROW -> com.arflix.tv.data.repository.AddonGuidePrefs.toggle(context)
                                                54 -> viewModel.clearPlaybackCache()
                                                60 -> showPlaybackCompatibility = true
                                                STORAGE_ROW -> showStorage = true
                                                in DEVICE_ROWS -> onDeviceRowClick(
                                                    tvGeneralRowsForSection(currentSection)[contentFocusIndex],
                                                    openDetails = { showDeviceDetails = true },
                                                    openStorage = { showStorage = true },
                                                    openMedia = { showDeviceMedia = true },
                                                )
                                                55 -> viewModel.setShowAddonStreamDetails(!uiState.showAddonStreamDetails)
                                                SEEK_THUMBNAILS_ROW -> viewModel.setSeekThumbnailsEnabled(!uiState.seekThumbnailsEnabled)
                                                62 -> newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.TOPICS
                                                63 -> newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.SOURCES
                                                MUSIC_SOURCES_ROW -> showMusicSources = true
                                                MUSIC_CACHE_ROW -> musicSourcesViewModel.clearCache()
                                                in 56..58, NEWS_TAB_ROW, MUSIC_TAB_ROW, MUSIC_PHONE_TAB_ROW -> {
                                                    val section = navigationSectionForRow(
                                                        tvGeneralRowsForSection(currentSection)[contentFocusIndex])
                                                    viewModel.setNavigationSectionVisible(section, section in uiState.hiddenNavigationSections)
                                                }
                                            }
                                        }
                                        "iptv" -> {
                                            if (showIptvCategoriesSettings && iptvCatalogKind != null) {
                                                val portalId = uiState.iptvSelectedPlaylistId.orEmpty()
                                                val categories = iptvCatalogCategories
                                                val firstCategoryIdx = firstStalkerCategoryIndex(categories.size)
                                                val hiddenKeys = when (iptvCatalogKind) {
                                                    StalkerCatalogKind.MOVIES -> uiState.iptvHiddenVodCategories
                                                    StalkerCatalogKind.SERIES -> uiState.iptvHiddenSeriesCategories
                                                }
                                                when {
                                                    // The tab bar: opening the tab
                                                    // the cursor already sits on
                                                    // is a no-op by design.
                                                    contentFocusIndex == 0 -> {
                                                        StalkerCategoryTab.entries.getOrNull(iptvActionIndex)
                                                            ?.let { viewModel.setIptvCategoryTab(it) }
                                                    }
                                                    contentFocusIndex == 1 && categories.isNotEmpty() -> {
                                                        val allHidden = categories.all {
                                                            com.arflix.tv.data.model.PlaylistGroupKey.build(portalId, it.id) in hiddenKeys
                                                        }
                                                        viewModel.setAllIptvStalkerCategoriesVisible(
                                                            kind = iptvCatalogKind,
                                                            portalId = portalId,
                                                            visible = allHidden
                                                        )
                                                    }
                                                    contentFocusIndex in firstCategoryIdx..lastStalkerCategoryIndex(categories.size) -> {
                                                        categories.getOrNull(contentFocusIndex - firstCategoryIdx)?.let { category ->
                                                            viewModel.toggleIptvHiddenStalkerCategory(
                                                                kind = iptvCatalogKind,
                                                                portalId = portalId,
                                                                categoryId = category.id
                                                            )
                                                        }
                                                    }
                                                }
                                            } else if (showIptvCategoriesSettings) {
                                                val playlistId = uiState.iptvSelectedPlaylistId.orEmpty()
                                                val orderedGroups = orderedLiveGroups
                                                val tabOffset = if (iptvTabBarVisible) 1 else 0
                                                val firstGroupIdx = firstIptvGroupIndex(orderedGroups, iptvTabBarVisible)
                                                val hasBulkToggle = orderedGroups.isNotEmpty()
                                                when {
                                                    iptvTabBarVisible && contentFocusIndex == 0 -> {
                                                        StalkerCategoryTab.entries.getOrNull(iptvActionIndex)
                                                            ?.let { viewModel.setIptvCategoryTab(it) }
                                                    }
                                                    contentFocusIndex == tabOffset -> {
                                                        viewModel.resetIptvGroupOrder(playlistId)
                                                    }
                                                    contentFocusIndex == tabOffset + 1 && hasBulkToggle -> {
                                                        val allHidden = orderedGroups.all {
                                                            com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, it) in uiState.iptvHiddenGroups
                                                        }
                                                        viewModel.setAllIptvGroupsVisible(playlistId, visible = allHidden)
                                                    }
                                                    contentFocusIndex in firstGroupIdx..orderedGroups.size + (firstGroupIdx - 1) -> {
                                                        val group = orderedGroups.getOrNull(contentFocusIndex - firstGroupIdx)
                                                        if (!group.isNullOrBlank()) {
                                                            when (iptvActionIndex) {
                                                                0 -> viewModel.toggleIptvHiddenGroup(playlistId, group)
                                                                // One neutral chip, so there is no direction to act on:
                                                                // it takes hold of the group and D-pad up/down move it.
                                                                // Pressing it again lets go.
                                                                1 -> iptvHeldGroup = if (iptvHeldGroup == null) group else null
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                val m3uCount = uiState.iptvPlaylists.size
                                                val stalkerCount = uiState.iptvStalkerPortals.size
                                                val stalkerStart = m3uCount + 1
                                                val stalkerEnd = m3uCount + stalkerCount
                                                when {
                                                    contentFocusIndex == 0 -> {
                                                        editingIptvIndex = -1
                                                        showIptvInput = true
                                                    }
                                                    contentFocusIndex in 1..m3uCount -> {
                                                        val idx = contentFocusIndex - 1
                                                        val updated = uiState.iptvPlaylists.toMutableList()
                                                        val playlist = updated.getOrNull(idx)
                                                        if (playlist != null) {
                                                            when (iptvActionIndex) {
                                                                0 -> openIptvCategories(playlist.id)
                                                                1 -> {
                                                                    updated[idx] = playlist.copy(enabled = !playlist.enabled)
                                                                    viewModel.saveIptvPlaylists(updated)
                                                                }
                                                                2 -> { editingIptvIndex = idx; showIptvInput = true }
                                                                3 -> {
                                                                    if (idx > 0) {
                                                                        val item = updated.removeAt(idx)
                                                                        updated.add(idx - 1, item)
                                                                        viewModel.saveIptvPlaylists(updated)
                                                                    }
                                                                }
                                                                4 -> {
                                                                    if (idx < updated.lastIndex) {
                                                                        val item = updated.removeAt(idx)
                                                                        updated.add(idx + 1, item)
                                                                        viewModel.saveIptvPlaylists(updated)
                                                                    }
                                                                }
                                                                else -> {
                                                                    updated.removeAt(idx)
                                                                    viewModel.saveIptvPlaylists(updated)
                                                                }
                                                            }
                                                        }
                                                    }
                                                    stalkerCount > 0 && contentFocusIndex in stalkerStart..stalkerEnd -> {
                                                        val sIdx = contentFocusIndex - stalkerStart
                                                        val portal = uiState.iptvStalkerPortals.getOrNull(sIdx)
                                                        if (portal != null) {
                                                            when (iptvActionIndex) {
                                                                0 -> openIptvCategories(portal.id)
                                                                1 -> viewModel.onToggleStalkerPortal(portal.id)
                                                                2 -> {
                                                                    stalkerEditId = portal.id
                                                                    stalkerEditPortal = portal.portalUrl
                                                                    stalkerEditMac = portal.macAddress
                                                                    stalkerEditName = portal.name
                                                                    showStalkerInput = true
                                                                }
                                                                3 -> viewModel.onMoveStalkerPortalUp(portal.id)
                                                                4 -> viewModel.onMoveStalkerPortalDown(portal.id)
                                                                else -> viewModel.onRemoveStalkerPortal(portal.id)
                                                            }
                                                        }
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 1 -> {
                                                        val next = when (uiState.iptvSortOrder) {
                                                            "provider" -> "number"
                                                            "number" -> "name"
                                                            else -> "provider"
                                                        }
                                                        viewModel.setIptvSortOrder(next)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 2 -> {
                                                        viewModel.setVodSearchEnabled(!uiState.vodSearchEnabled)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 3 -> {
                                                        viewModel.setEpgVodActionsEnabled(!uiState.epgVodActionsEnabled)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 4 -> {
                                                        viewModel.setIptvFavoritesOnHome(!uiState.iptvFavoritesOnHome)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 5 -> {
                                                        viewModel.refreshIptv(force = true)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 6 -> {
                                                        viewModel.clearIptvConfig()
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 7 -> {
                                                        viewModel.setFallbackChannelLogosEnabled(!uiState.fallbackChannelLogosEnabled)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 8 -> {
                                                        viewModel.setIptvStartLastChannel(!uiState.iptvStartLastChannel)
                                                    }
                                                    contentFocusIndex == m3uCount + stalkerCount + 9 -> {
                                                        viewModel.setIptvMergeSourceChannels(!uiState.iptvMergeSourceChannels)
                                                    }
                                                }
                                            }
                                        }
                                        "stream_integrations" -> {
                                            if (contentFocusIndex == 0) {
                                                val targetMode = if (integrationActionIndex == 0) {
                                                    StreamSearchMode.PARALLEL
                                                } else {
                                                    StreamSearchMode.SEQUENTIAL
                                                }
                                                viewModel.setStreamSearchMode(targetMode)
                                            } else {
                                                val item = uiState.streamProviderItems.getOrNull(contentFocusIndex - 1)
                                                if (item != null) {
                                                    when (integrationActionIndex) {
                                                        0 -> viewModel.toggleStreamProvider(item.id)
                                                        1 -> viewModel.moveStreamProviderUp(item.id)
                                                        2 -> viewModel.moveStreamProviderDown(item.id)
                                                        else -> viewModel.toggleStreamProvider(item.id)
                                                    }
                                                }
                                            }
                                        }
                                        "home_server" -> {
                                            when (contentFocusIndex) {
                                       0 -> {
                                           homeServerUrl = ""
                                           homeServerDisplayName = ""
                                           homeServerUsername = ""
                                           homeServerPassword = ""
                                           showHomeServerInput = true
                                       }
                                       1 -> {
                                           plexHomeServerDisplayName = ""
                                           plexHomeServerUrl = ""
                                           showPlexHomeServerInput = true
                                       }
                                       in 2..(uiState.homeServerConnections.size + 1) -> {
                                           val connection = uiState.homeServerConnections.getOrNull(contentFocusIndex - 2)
                                           homeServerUrl = connection?.serverUrl.orEmpty()
                                           homeServerDisplayName = connection?.displayName.orEmpty()
                                           homeServerUsername = connection?.userName.orEmpty()
                                           homeServerPassword = ""
                                           showHomeServerInput = true
                                       }
                                                uiState.homeServerConnections.size + 2 -> viewModel.testHomeServerConnection()
                                                uiState.homeServerConnections.size + 3 -> viewModel.disconnectHomeServer()
                                            }
                                        }
                                        "assistant" -> showAssistant = true
                                        "catalogs" -> {
                                            if (contentFocusIndex == 0) {
                                                showCatalogInput = true
                                            } else if (contentFocusIndex == 1) {
                                                showCatalogPackInput = true
                                            } else if (contentFocusIndex == 2) {
                                                viewModel.toggleBuiltInCollections()
                                            } else {
                                                val catalog = uiState.catalogs.getOrNull(contentFocusIndex - 3)
                                                if (catalog != null) {
                                                    when (catalogActionIndex) {
                                                        0 -> {
                                                            if (catalog.sourceType == CatalogSourceType.YOUTUBE) {
                                                                youTubeManagerCatalogId = catalog.id
                                                            } else {
                                                                openCatalogEditor(catalog)
                                                            }
                                                        }
                                                        1 -> viewModel.moveCatalogUp(catalog.id)
                                                        2 -> viewModel.moveCatalogDown(catalog.id)
                                                        3 -> scope.launch {
                                                            if (catalog.kind != CatalogKind.COLLECTION_RAIL) {
                                                                toggleCatalogueRowLayoutMode(context, catalogueLayoutRowKey(catalog))
                                                            }
                                                        }
                                                        4 -> {
                                                            if (catalog.packId != null && catalog.isBulkDeletablePack) {
                                                                viewModel.unpackCatalog(catalog.id)
                                                            }
                                                        }
                                                        else -> {
                                                            if (catalog.isBulkDeletablePack) {
                                                                deletePackId = catalog.effectivePackId
                                                                deletePackName = catalog.effectivePackName
                                                                showDeletePackConfirm = true
                                                            } else {
                                                                viewModel.removeCatalog(catalog.id)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        "stremio" -> {
                                            when {
                                                contentFocusIndex in 0 until stremioAddons.size -> {
                                                    val addon = stremioAddons[contentFocusIndex]
                                                    when (addonRowActions(addon).getOrNull(addonActionIndex)) {
                                                        AddonRowAction.CONFIGURE -> addonConfigureTarget = addon
                                                        AddonRowAction.DELETE -> {
                                                            viewModel.removeAddon(addon.id)
                                                            addonActionIndex = 0
                                                            if (contentFocusIndex >= stremioAddons.size && contentFocusIndex > 0) {
                                                                contentFocusIndex--
                                                            }
                                                        }
                                                        else -> viewModel.toggleAddon(addon.id)
                                                    }
                                                }
                                                contentFocusIndex == stremioAddons.size -> {
                                                    viewModel.refreshAddons()
                                                }
                                                contentFocusIndex == stremioAddons.size + 1 -> {
                                                    showCommunityAddons = true
                                                }
                                                else -> {
                                                    showCustomAddonInput = true
                                                }
                                            }
                                        }
                                        in tvAccountSectionIds -> {
                                            when (tvAccountRows(currentSection).getOrNull(contentFocusIndex)) {
                                                ACCOUNT_PROFILE_PICKER_ROW ->
                                                    viewModel.setSkipProfileSelection(!uiState.skipProfileSelection)
                                                0 -> {
                                                    if (uiState.isLoggedIn) {
                                                        showCloudDisconnectConfirm = true
                                                    } else {
                                                        viewModel.startCloudAuth()
                                                    }
                                                }
                                                1 -> {
                                                    if (uiState.isTraktAuthenticated) {
                                                        showTraktDisconnectConfirm = true
                                                    } else if (uiState.isTraktPolling) {
                                                        viewModel.cancelTraktAuth()
                                                    } else {
                                                        viewModel.startTraktAuth()
                                                    }
                                                }
                                                2 -> {
                                                    // A rejected connection is replaced by connecting again.
                                                    if (uiState.isMdbListConnected && !uiState.mdbListReconnectRequired) {
                                                        showMdbListDisconnectConfirm = true
                                                    } else if (uiState.isMdbListPolling) {
                                                        viewModel.cancelMdbListAuth()
                                                    } else {
                                                        viewModel.startMdbListAuth()
                                                    }
                                                }
                                                3 -> {
                                                    if (uiState.isSimklConnected || uiState.isSimklPolling) {
                                                        viewModel.disconnectSimkl()
                                                    } else {
                                                        viewModel.startSimklAuth()
                                                    }
                                                }
                                                4 -> viewModel.toggleWeTrakr()
                                                10 -> if (uiState.isWeTrakrConnected) viewModel.setTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR, !uiState.trackingWriteToWeTrakr)
                                                5 -> viewModel.setTrackingReadMode(
                                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHLIST,
                                                    nextTrackingMode(uiState.trackingWatchlistReadMode, uiState)
                                                )
                                                6 -> viewModel.setTrackingReadMode(
                                                    com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING,
                                                    nextTrackingMode(uiState.trackingContinueReadMode, uiState)
                                                )
                                                7 -> viewModel.setTrackingReadMode(
                                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHED,
                                                    nextTrackingMode(uiState.trackingWatchedReadMode, uiState)
                                                )
                                                8 -> if (uiState.isTraktAuthenticated) {
                                                    viewModel.setTrackingWriteTarget(
                                                        com.arflix.tv.data.repository.sync.SyncProvider.TRAKT,
                                                        !uiState.trackingWriteToTrakt
                                                    )
                                                }
                                                9 -> if (uiState.isSimklConnected) {
                                                    viewModel.setTrackingWriteTarget(
                                                        com.arflix.tv.data.repository.sync.SyncProvider.SIMKL,
                                                        !uiState.trackingWriteToSimkl
                                                    )
                                                }
                                                13 -> {
                                                    if (com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isSupported) {
                                                        if (com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isLoggedInFlow.value) {
                                                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.logout()
                                                        } else {
                                                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.login(context)
                                                        }
                                                    }
                                                }
                                                14 -> viewModel.forceCloudSyncNow()
                                                15 -> viewModel.forceTraktSync()
                                                16 -> {
                                                    val status = uiState.updateStatus
                                                    when {
                                                        // Also retries after Android's confirmation was cancelled.
                                                        status.installableApk() != null ->
                                                            viewModel.installAppUpdateOrRequestPermission()
                                                        // Still handing the APK to Android.
                                                        status is com.arflix.tv.updater.UpdateStatus.Installing -> Unit
                                                        else -> viewModel.checkForAppUpdates(force = true, showNoUpdateFeedback = true)
                                                    }
                                                }
                                                17 -> viewModel.setQuietUpdateNotifications(!uiState.quietUpdateNotifications)
                                                18 -> viewModel.setDiagnosticsSharingEnabled(!uiState.diagnosticsSharingEnabled)
                                                19 -> openExternalUrl(context, PRIVACY_POLICY_URL)
                                                20 -> openExternalUrl(context, ACCOUNT_DELETION_URL)
                                                21 -> showCredits = true
                                                22 -> viewModel.setUsageStatisticsEnabled(!uiState.usageStatisticsEnabled)
                                            }
                                        }
                                        "plugins" -> {
                                            pluginsEnterTrigger = contentFocusIndex
                                        }
                                        else -> Unit
                                    }
                                }
                                else -> {}
                            }
                            true
                        }
                        else -> false
                    }
                } else false
            }
    ) {
        if (isTouchDevice) {
            MobileSettingsLayout(
                page = mobilePage,
                onNavigate = { mobilePage = it },
                uiState = uiState,
                viewModel = viewModel,
                stremioAddons = stremioAddons,
                onSwitchProfile = onSwitchProfile,
                openContentLanguagePicker = openContentLanguagePicker,
                openSubtitlePicker = openSubtitlePicker,
                openSecondarySubtitlePicker = openSecondarySubtitlePicker,
                openAudioLanguagePicker = openAudioLanguagePicker,
                openSecondaryAudioPicker = openSecondaryAudioPicker,
                openDnsProviderPicker = openDnsProviderPicker,
                openUiModeWarningDialog = openUiModeWarningDialog,
                openQualityFiltersModal = { showQualityFiltersModal = true },
                onSubtitleAiModelClick = { showAiModelDialog = true },
                onSubtitleAiApiKeyClick = { showAiApiKeyDialog = true },
                onSubtitleAiQrClick = { viewModel.startAiKeyServer() },
                onAddIptvClick = { editingIptvIndex = -1; showIptvInput = true },
                onEditIptvClick = { idx -> editingIptvIndex = idx; showIptvInput = true },
                onAddStalkerPortal = {
                    stalkerEditId = null
                    stalkerEditPortal = ""
                    stalkerEditMac = ""
                    stalkerEditName = ""
                    showStalkerInput = true
                },
                onEditStalkerPortal = { portal ->
                    stalkerEditId = portal.id
                    stalkerEditPortal = portal.portalUrl
                    stalkerEditMac = portal.macAddress
                    stalkerEditName = portal.name
                    showStalkerInput = true
                },
                onAddCatalogClick = { showCatalogInput = true },
                onImportCatalogPackClick = { showCatalogPackInput = true },
                onRenameCatalogClick = { catalog ->
                    if (catalog.sourceType == CatalogSourceType.YOUTUBE) {
                        youTubeManagerCatalogId = catalog.id
                    } else {
                        openCatalogEditor(catalog)
                    }
                },
                onDeleteCatalogClick = { catalog ->
                    if (catalog.isBulkDeletablePack) {
                        deletePackId = catalog.effectivePackId
                        deletePackName = catalog.effectivePackName
                        showDeletePackConfirm = true
                    } else {
                        viewModel.removeCatalog(catalog.id)
                    }
                },
                onConnectHomeServerClick = {
                    val connection = uiState.homeServerConnection
                    homeServerUrl = connection?.serverUrl.orEmpty()
                    homeServerDisplayName = connection?.displayName.orEmpty()
                    homeServerUsername = connection?.userName.orEmpty()
                    homeServerPassword = ""
                    showHomeServerInput = true
                },
                onConnectPlexHomeServerClick = {
                    plexHomeServerDisplayName = ""
                    plexHomeServerUrl = ""
                    showPlexHomeServerInput = true
                },
                onAddCustomAddonClick = { showCustomAddonInput = true },
                onBrowseCommunityAddonsClick = { showCommunityAddons = true },
                openCustomUserAgentDialog = { showCustomUserAgentDialog = true },
                openCustomPosterDialog = { showCustomPosterDialog = true },
                onNavigateToTelegram = onNavigateToTelegramSettings,
                onDisconnectCloud = { showCloudDisconnectConfirm = true },
                onDisconnectTrakt = { showTraktDisconnectConfirm = true }
            )
        } else {
            AppTopBar(
                selectedItem = SidebarItem.SETTINGS,
                isFocused = activeZone == Zone.SIDEBAR,
                focusedIndex = sidebarFocusIndex,
                profile = currentProfile,
                reveal = topBarReveal,
                modifier = Modifier.zIndex(1f)
            )

            Row(
                modifier = Modifier
                    // The version line stands at the bottom edge, so the page grows along.
                    .slideWithTopBar(topBarReveal, 74.dp, resizeEachFrame = true)
                    .fillMaxSize()
                    .padding(top = AppTopBarContentTopInset)
                    .padding(start = 34.dp, end = 42.dp, bottom = 28.dp)
            ) {
                // Settings internal sidebar
                Column(
                    modifier = Modifier
                        .width(236.dp)
                        .fillMaxSize()
                ) {
                    val availableUpdate = uiState.updateStatus as? com.arflix.tv.updater.UpdateStatus.UpdateAvailable
                    SettingsSidebarHeader(availableUpdate?.update?.tag)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .onGloballyPositioned { sectionFocusTracker.viewport = it }
                            .scrollEdgeFade(sectionScrollState, appBackgroundDark())
                            .verticalScroll(sectionScrollState)
                    ) {
                      SettingsRecomposeScope {
                        sections.forEachIndexed { index, section ->
                            SettingsSectionItem(
                                modifier = Modifier.onGloballyPositioned { sectionFocusTracker.coordinates[index] = it },
                                icon = tvSettingsMenuIcon(section),
                                title = tvSettingsSectionTitle(section),
                                isSelected = sectionIndex == index,
                                isFocused = activeZone == Zone.SECTION && sectionIndex == index,
                                onClick = {
                                    linkedPage = null
                                    sectionIndex = index
                                    contentFocusIndex = 0
                                    resetRowActions()
                                    showIptvCategoriesSettings = false
                                    activeZone = Zone.SECTION
                                }
                            )
                        }
                      }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = stringResource(R.string.settings_app_version_label, BuildConfig.VERSION_NAME),
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.5f),
                        modifier = Modifier.padding(start = 11.dp)
                    )
                }

                // Content area
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .testTag("settings-content")
                        // While the user steps through the section column the panel does not
                        // change (it follows after SETTINGS_SECTION_SETTLE_MS). Keep it in a
                        // cached layer then, so each step redraws only the column instead of
                        // replaying the whole panel. Read in the layer block: no recomposition.
                        .graphicsLayer {
                            compositingStrategy = if (activeZone == Zone.SECTION) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                            val fade = panelFade.value
                            alpha = fade
                            translationY = (1f - fade) * com.arflix.tv.ui.theme.Motion.PANEL_OFFSET_DP * this.density
                        }
                        .onGloballyPositioned { focusTracker.viewport = it }
                        .then(
                            if (contentSection == "catalogs") Modifier
                            else Modifier.scrollEdgeFade(scrollState, appBackgroundDark()).verticalScroll(scrollState)
                        )
                        .padding(start = 28.dp)
                ) {
                  if (contentSection != "catalogs") {
                    TvSettingsSectionHeader(
                        section = contentSection,
                        uiState = uiState,
                        addonCount = stremioAddons.size,
                        // sectionIndex only when needed: see its declaration.
                        parentSection = if (linkedPage != null) sections[sectionIndex] else null
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                  }
                  CompositionLocalProvider(LocalSettingsFocusTracker provides focusTracker) {
                    when (contentSection) {
                        in tvGeneralSectionIds -> {
                        TvGeneralSettingsRows(
                            section = contentSection,
                            uiState = uiState,
                            onOpenLink = openSettingsLink,
                            defaultSubtitle = uiState.defaultSubtitle,
                            secondarySubtitle = uiState.secondarySubtitle,
                            defaultAudioLanguage = uiState.defaultAudioLanguage,
                            dnsProvider = uiState.dnsProvider,
                            cardLayoutMode = uiState.cardLayoutMode,
                            frameRateMatchingMode = uiState.frameRateMatchingMode,
                            autoPlayNext = uiState.autoPlayNext,
                            autoPlaySingleSource = uiState.autoPlaySingleSource,
                            autoPlayMinQuality = uiState.autoPlayMinQuality,
                            autoPlayMaxQuality = uiState.autoPlayMaxQuality,
                            autoPlayMaxSizeGb = uiState.autoPlayMaxSizeGb,
                            contentLanguage = uiState.contentLanguage,
                            subtitleSize = uiState.subtitleSize,
                            subtitleColor = uiState.subtitleColor,
                            subtitleOffset = uiState.subtitleOffset,
                            subtitleStyle = uiState.subtitleStyle,
                            subtitleOutlineColor = uiState.subtitleOutlineColor,
                            subtitleFont = uiState.subtitleFont,
                            subtitleStylized = uiState.subtitleStylized,
                            deviceModeOverride = uiState.deviceModeOverride,
                            oledBlackBackground = uiState.oledBlackBackground,
                            clockFormat = uiState.clockFormat,
                            showBudget = uiState.showBudget,
                            volumeBoostDb = uiState.volumeBoostDb,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            onSubtitleClick = openSubtitlePicker,
                            onSecondarySubtitleClick = openSecondarySubtitlePicker,
                            onAudioLanguageClick = openAudioLanguagePicker,
                            onCardLayoutToggle = { viewModel.toggleCardLayoutMode() },
                            onFrameRateMatchingClick = { viewModel.cycleFrameRateMatchingMode() },
                            onDnsProviderClick = openDnsProviderPicker,
                            onAutoPlayToggle = { viewModel.setAutoPlayNext(it) },
                            onAutoPlaySingleSourceToggle = { viewModel.setAutoPlaySingleSource(it) },
                            onAutoPlayMinQualityClick = { viewModel.cycleAutoPlayMinQuality() },
                            onAutoPlayMaxQualityClick = { viewModel.cycleAutoPlayMaxQuality() },
                            onAutoPlayMaxSizeClick = { viewModel.cycleAutoPlayMaxSize() },
                            trailerAutoPlay = uiState.trailerAutoPlay,
                            onTrailerAutoPlayToggle = { viewModel.setTrailerAutoPlay(it) },
                            trailerSoundEnabled = uiState.trailerSoundEnabled,
                            onTrailerSoundEnabledToggle = { viewModel.setTrailerSoundEnabled(it) },
                            trailerInCards = uiState.trailerInCards,
                            onTrailerInCardsToggle = { viewModel.setTrailerInCards(it) },
                            netflixHomeStyle = uiState.netflixHomeStyle,
                            onNetflixHomeStyleToggle = { viewModel.setNetflixHomeStyle(it) },
                            netflixHomeBackdrop = uiState.netflixHomeBackdrop,
                            onHomeStyleCycle = viewModel::cycleHomeStyle,
                            watchlistOnHome = uiState.watchlistOnHome,
                            onWatchlistOnHomeToggle = viewModel::setWatchlistOnHome,
                            comingUpOnHome = uiState.comingUpOnHome,
                            onComingUpOnHomeToggle = viewModel::setComingUpOnHome,
                            trailerDelaySeconds = uiState.trailerDelaySeconds,
                            onTrailerDelayClick = { viewModel.cycleTrailerDelay() },
                            guideRowCount = uiState.guideRowCount,
                            onGuideRowCountClick = { viewModel.cycleGuideRowCount() },
                            onDeviceModeClick = openUiModeWarningDialog,
                            onContentLanguageClick = openContentLanguagePicker,
                            onOledBlackBackgroundToggle = { viewModel.setOledBlackBackground(it) },
                            onClockFormatClick = { viewModel.cycleClockFormat() },
                            onShowBudgetToggle = { viewModel.setShowBudget(it) },
                            showEpisodeRatings = uiState.showEpisodeRatings,
                            onShowEpisodeRatingsToggle = { viewModel.setShowEpisodeRatings(it) },
                            animeStructuringStyle = uiState.animeStructuringStyle,
                            onAnimeStructuringStyleToggle = { viewModel.cycleAnimeStructuringStyle() },
                            smoothScrolling = uiState.smoothScrolling,
                            onSmoothScrollingToggle = { viewModel.setSmoothScrolling(it) },
                            spoilerBlurEnabled = uiState.spoilerBlurEnabled,
                            onSpoilerBlurToggle = { viewModel.setSpoilerBlurEnabled(it) },
                            accentColor = uiState.accentColor,
                            onAccentColorClick = { viewModel.cycleAccentColor() },
                            showLoadingStats = uiState.showLoadingStats,
                            onShowLoadingStatsToggle = { viewModel.setShowLoadingStats(it) },
                            onVolumeBoostClick = { viewModel.cycleVolumeBoost() },
                            onSubtitleSizeClick = { viewModel.cycleSubtitleSize() },
                            onSubtitleColorClick = { viewModel.cycleSubtitleColor() },
                            onSubtitleOffsetClick = { viewModel.cycleSubtitleOffset() },
                            onSubtitleStyleClick = { viewModel.cycleSubtitleStyle() },
                            onSubtitleOutlineColorClick = { viewModel.cycleSubtitleOutlineColor() },
                            onSubtitleFontClick = { viewModel.cycleSubtitleFont() },
                            onSubtitleStylizedToggle = { viewModel.toggleSubtitleStylized() },
                            filterSubtitlesByLanguage = uiState.filterSubtitlesByLanguage,
                            onFilterSubtitlesByLanguageToggle = { viewModel.setFilterSubtitlesByLanguage(it) },
                            useForcedSubtitles = uiState.useForcedSubtitles,
                            onUseForcedSubtitlesToggle = { viewModel.setUseForcedSubtitles(it) },
                            qualityFilterValue = uiState.qualityFilterPresetLabel,
                            onQualityFiltersClick = { showQualityFiltersModal = true },
                            subtitleAiEnabled = uiState.subtitleAiEnabled,
                            subtitleAiAutoSelect = uiState.subtitleAiAutoSelect,
                            subtitleAiFindBestMatch = uiState.subtitleAiFindBestMatch,
                            subtitleHearingSync = uiState.subtitleHearingSync,
                            subtitleHearingSyncLowMemory = uiState.subtitleHearingSyncLowMemory,
                            subtitlePreloadEnabled = uiState.subtitlePreloadEnabled,
                            dolbyVisionCompatEnabled = uiState.dolbyVisionCompatEnabled,
                            subtitleAiApiKey = uiState.subtitleAiApiKey,
                            subtitleAiModel = uiState.subtitleAiModel,
                            subtitleRemoveHearingImpaired = uiState.subtitleRemoveHearingImpaired,
                            onSubtitleAiEnabledToggle = { viewModel.setSubtitleAiEnabled(it) },
                            onSubtitleAiModelClick = { showAiModelDialog = true },
                            onSubtitleAiAutoSelectToggle = { viewModel.setSubtitleAiAutoSelect(it) },
                            onSubtitleAiFindBestMatchToggle = { viewModel.setSubtitleAiFindBestMatch(it) },
                            onSubtitleHearingSyncToggle = { viewModel.setSubtitleHearingSync(it) },
                            onSubtitlePreloadToggle = { viewModel.setSubtitlePreloadEnabled(it) },
                            onDolbyVisionCompatToggle = { viewModel.setDolbyVisionCompatEnabled(it) },
                            onSubtitleRemoveHearingImpairedToggle = { viewModel.setSubtitleRemoveHearingImpaired(it) },
                            onBilingualSubtitlesClick = { showBilingualSettingsDialog = true },
                            onHomeBillboardClick = { showHomeBillboardDialog = true },
                            customPosterTemplate = uiState.customPosterTemplate,
                            onCustomPosterClick = { showCustomPosterDialog = true },
                            onSubtitleAiApiKeyClick = { showAiApiKeyDialog = true },
                            onSubtitleAiQrClick = { viewModel.startAiKeyServer() },
                            customUserAgent = uiState.customUserAgent,
                            onCustomUserAgentClick = { showCustomUserAgentDialog = true },
                            playbackCacheLimitGb = uiState.playbackCacheLimitGb,
                            playbackCacheUsedBytes = uiState.playbackCacheUsedBytes,
                            playbackCacheMaxBytes = uiState.playbackCacheMaxBytes,
                            onPlaybackCacheSizeClick = { viewModel.cyclePlaybackCacheSize() },
                            onClearPlaybackCacheClick = { viewModel.clearPlaybackCache() },
                            onPlaybackCompatibilityClick = { showPlaybackCompatibility = true },
                            onStorageClick = { showStorage = true },
                            onDeviceRow = { rowId ->
                                onDeviceRowClick(
                                    rowId,
                                    openDetails = { showDeviceDetails = true },
                                    openStorage = { showStorage = true },
                                    openMedia = { showDeviceMedia = true },
                                )
                            },
                            showAddonStreamDetails = uiState.showAddonStreamDetails,
                            onShowAddonStreamDetailsToggle = { viewModel.setShowAddonStreamDetails(it) },
                            seekThumbnailsEnabled = uiState.seekThumbnailsEnabled,
                            onSeekThumbnailsToggle = { viewModel.setSeekThumbnailsEnabled(it) },
                            secondaryAudioLanguage = uiState.secondaryAudioLanguage,
                            onSecondaryAudioClick = openSecondaryAudioPicker,
                            autoSourceFailover = uiState.autoSourceFailover,
                            onAutoSourceFailoverToggle = { viewModel.setAutoSourceFailover(it) },
                            externalPlayer = uiState.externalPlayer,
                            onExternalPlayerToggle = { viewModel.setExternalPlayer(it) },
                            hiddenNavigationSections = uiState.hiddenNavigationSections,
                            onNavigationSectionVisibleChange = viewModel::setNavigationSectionVisible,
                            newsTopicsSummary = com.arflix.tv.ui.screens.news.newsTopicsSummary(newsSelection),
                            newsSourcesSummary = com.arflix.tv.ui.screens.news.newsSourcesSummary(newsSelection),
                            onNewsTopicsClick = { newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.TOPICS },
                            onNewsSourcesClick = { newsDialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.SOURCES },
                            musicSourcesSummary = com.arflix.tv.ui.screens.music.musicSourcesSummary(musicLibrary),
                            onMusicSourcesClick = { showMusicSources = true },
                            musicCacheSize = com.arflix.tv.ui.screens.music.musicCacheSize(musicCacheBytes),
                            musicCacheDescription = com.arflix.tv.ui.screens.music.musicCacheDescription(musicSourcesViewModel.cacheLimitBytes),
                            onMusicCacheClear = musicSourcesViewModel::clearCache
                        )
                        if (showAiModelDialog) {
                            AiModelDialog(
                                currentModel = uiState.subtitleAiModel,
                                onModelSelected = { model ->
                                    if (model == null) viewModel.setSubtitleAiPremium() else viewModel.setSubtitleAiModel(model)
                                    showAiModelDialog = false
                                },
                                onDismiss = { showAiModelDialog = false }
                            )
                        }
                        if (showHomeBillboardDialog) {
                            com.arflix.tv.ui.screens.home.HomeBillboardSettingsDialog(onDismiss = { showHomeBillboardDialog = false })
                        }
                        if (showBilingualSettingsDialog) {
                            com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSettingsDialog(
                                onDismiss = { showBilingualSettingsDialog = false },
                                inPlayer = false,
                            )
                        }
                        if (showAiApiKeyDialog) {
                            AiApiKeyDialog(
                                currentKey = uiState.subtitleAiApiKey,
                                model = uiState.subtitleAiModel,
                                onSave = { key ->
                                    viewModel.saveSubtitleAiApiKey(key)
                                    showAiApiKeyDialog = false
                                },
                                onDismiss = { showAiApiKeyDialog = false }
                            )
                        }
                        if (showCustomPosterDialog) {
                            CustomPosterTemplateDialog(
                                currentValue = uiState.customPosterTemplate,
                                onSave = { value ->
                                    viewModel.setCustomPosterTemplate(value).also { if (it) showCustomPosterDialog = false }
                                },
                                onDismiss = { showCustomPosterDialog = false }
                            )
                        }
                        if (showCustomUserAgentDialog) {
                            CustomUserAgentDialog(
                                currentValue = uiState.customUserAgent,
                                onSave = { value ->
                                    viewModel.setCustomUserAgent(value)
                                    showCustomUserAgentDialog = false
                                },
                                onDismiss = { showCustomUserAgentDialog = false }
                            )
                        }
                        if (uiState.aiKeyServerState.isActive) {
                            AiKeyQrOverlay(
                                qrBitmap = uiState.aiKeyServerState.qrBitmap,
                                serverUrl = uiState.aiKeyServerState.serverUrl,
                                keyReceived = uiState.aiKeyServerState.keyReceived,
                                onClose = { viewModel.stopAiKeyServer() }
                            )
                        }
                        } // end "general" block
                        "stream_integrations" -> StreamIntegrationsScreen(
                            items = uiState.streamProviderItems,
                            searchMode = uiState.streamSearchMode,
                            onSearchModeChange = { viewModel.setStreamSearchMode(it) },
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = integrationActionIndex,
                            onToggle = { viewModel.toggleStreamProvider(it.id) },
                            onMoveUp = { viewModel.moveStreamProviderUp(it.id) },
                            onMoveDown = { viewModel.moveStreamProviderDown(it.id) }
                        )
                        "iptv" -> if (showIptvCategoriesSettings) {
                            IptvCategoriesSettings(
                                playlistId = uiState.iptvSelectedPlaylistId ?: "",
                                availableGroups = uiState.iptvAvailableGroups,
                                hiddenGroups = uiState.iptvHiddenGroups,
                                groupOrder = uiState.iptvGroupOrder,
                                focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                                focusedActionIndex = iptvActionIndex,
                                onToggleHidden = { viewModel.toggleIptvHiddenGroup(uiState.iptvSelectedPlaylistId ?: "", it) },
                                onToggleHold = { group -> iptvHeldGroup = if (iptvHeldGroup == null) group else null },
                                onReset = { viewModel.resetIptvGroupOrder(uiState.iptvSelectedPlaylistId ?: "") },
                                onBulkToggle = { visible -> viewModel.setAllIptvGroupsVisible(uiState.iptvSelectedPlaylistId ?: "", visible) },
                                heldGroup = iptvHeldGroup,
                                showCategoryTabs = iptvTabBarVisible,
                                selectedTab = uiState.iptvCategoryTab,
                                onSelectTab = { tab -> viewModel.setIptvCategoryTab(tab) },
                                catalogCategories = iptvCatalogCategories,
                                hiddenCatalogCategories = when (iptvCatalogKind) {
                                    StalkerCatalogKind.MOVIES -> uiState.iptvHiddenVodCategories
                                    StalkerCatalogKind.SERIES -> uiState.iptvHiddenSeriesCategories
                                    null -> emptyList()
                                },
                                isCatalogLoading = uiState.isIptvStalkerCategoriesLoading,
                                isCatalogLoaded = uiState.iptvStalkerCategoriesLoaded,
                                onToggleCatalogCategory = { categoryId ->
                                    iptvCatalogKind?.let { kind ->
                                        viewModel.toggleIptvHiddenStalkerCategory(
                                            kind = kind,
                                            portalId = uiState.iptvSelectedPlaylistId ?: "",
                                            categoryId = categoryId
                                        )
                                    }
                                },
                                onBulkToggleCatalogCategories = { visible ->
                                    iptvCatalogKind?.let { kind ->
                                        viewModel.setAllIptvStalkerCategoriesVisible(
                                            kind = kind,
                                            portalId = uiState.iptvSelectedPlaylistId ?: "",
                                            visible = visible
                                        )
                                    }
                                }
                            )
                        } else IptvSettings(
                            playlists = uiState.iptvPlaylists,
                            channelCount = uiState.iptvChannelCount,
                            isLoading = uiState.isIptvLoading,
                            error = uiState.iptvError?.localizedText(),
                            statusMessage = uiState.iptvStatusMessage?.localizedText(),
                            statusType = uiState.iptvStatusType,
                            progressText = uiState.iptvProgressText,
                            progressPercent = uiState.iptvProgressPercent,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = iptvActionIndex,
                            onConfigure = { editingIptvIndex = -1; showIptvInput = true },
                            onDeleteSelectedPlaylists = viewModel::removeIptvPlaylists,
                            onDeleteSelectedPortals = viewModel::removeStalkerPortals,
                            stalkerPortals = uiState.iptvStalkerPortals,
                            onAddStalkerPortal = { stalkerEditId = null; stalkerEditPortal = ""; stalkerEditMac = ""; stalkerEditName = ""; showStalkerInput = true },
                            onEditStalkerPortal = { portal -> stalkerEditId = portal.id; stalkerEditPortal = portal.portalUrl; stalkerEditMac = portal.macAddress; stalkerEditName = portal.name; showStalkerInput = true },
                            onToggleStalkerPortal = { id -> viewModel.onToggleStalkerPortal(id) },
                            onMoveStalkerPortalUp = { id -> viewModel.onMoveStalkerPortalUp(id) },
                            onMoveStalkerPortalDown = { id -> viewModel.onMoveStalkerPortalDown(id) },
                            onRemoveStalkerPortal = { id -> viewModel.onRemoveStalkerPortal(id) },
                            onManageStalkerCategories = { id -> openIptvCategories(id) },
                            onRenameStalkerPortal = { portal -> stalkerRenameId = portal.id; stalkerRenameName = portal.name; showStalkerRename = true },
                            accountInfo = uiState.iptvAccountInfo,
                            onEditPlaylist = { idx -> editingIptvIndex = idx; showIptvInput = true },
                            onTogglePlaylist = { idx ->
                                val updated = uiState.iptvPlaylists.toMutableList()
                                val item = updated.getOrNull(idx) ?: return@IptvSettings
                                updated[idx] = item.copy(enabled = !item.enabled)
                                viewModel.saveIptvPlaylists(updated)
                            },
                            onMovePlaylistUp = { idx ->
                                if (idx <= 0) return@IptvSettings
                                val updated = uiState.iptvPlaylists.toMutableList()
                                val item = updated.removeAt(idx)
                                updated.add(idx - 1, item)
                                viewModel.saveIptvPlaylists(updated)
                            },
                            onMovePlaylistDown = { idx ->
                                val updated = uiState.iptvPlaylists.toMutableList()
                                if (idx !in 0 until updated.lastIndex) return@IptvSettings
                                val item = updated.removeAt(idx)
                                updated.add(idx + 1, item)
                                viewModel.saveIptvPlaylists(updated)
                            },
                            onDeletePlaylist = { idx ->
                                val updated = uiState.iptvPlaylists.toMutableList()
                                if (idx in updated.indices) {
                                    updated.removeAt(idx)
                                    viewModel.saveIptvPlaylists(updated)
                                }
                            },
                            onRefresh = { viewModel.refreshIptvAndAccountInfo() },
                            onDelete = { viewModel.clearIptvConfig() },
                            onManageCategories = openIptvCategories,
                            sortOrder = uiState.iptvSortOrder,
                            onSortOrderChange = { viewModel.setIptvSortOrder(it) },
                            vodSearchEnabled = uiState.vodSearchEnabled,
                            onVodSearchToggle = viewModel::setVodSearchEnabled,
                            epgVodActionsEnabled = uiState.epgVodActionsEnabled,
                            onEpgVodActionsToggle = viewModel::setEpgVodActionsEnabled,
                            fallbackChannelLogosEnabled = uiState.fallbackChannelLogosEnabled,
                            onFallbackChannelLogosToggle = viewModel::setFallbackChannelLogosEnabled,
                            startLastChannelEnabled = uiState.iptvStartLastChannel,
                            mergeSourceChannelsEnabled = uiState.iptvMergeSourceChannels,
                            onMergeSourceChannelsToggle = viewModel::setIptvMergeSourceChannels,
                            onStartLastChannelToggle = viewModel::setIptvStartLastChannel,
                            favoritesOnHomeEnabled = uiState.iptvFavoritesOnHome,
                            onFavoritesOnHomeToggle = viewModel::setIptvFavoritesOnHome,
                        )
                        "TV" -> IptvSettings(
                            playlists = uiState.iptvPlaylists,
                            channelCount = uiState.iptvChannelCount,
                            isLoading = uiState.isIptvLoading,
                            error = uiState.iptvError?.localizedText(),
                            statusMessage = uiState.iptvStatusMessage?.localizedText(),
                            statusType = uiState.iptvStatusType,
                            progressText = uiState.iptvProgressText,
                            progressPercent = uiState.iptvProgressPercent,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = iptvActionIndex,
                            onConfigure = { editingIptvIndex = -1; showIptvInput = true },
                            onDeleteSelectedPlaylists = viewModel::removeIptvPlaylists,
                            onDeleteSelectedPortals = viewModel::removeStalkerPortals,
                            stalkerPortals = uiState.iptvStalkerPortals,
                            onAddStalkerPortal = { stalkerEditId = null; stalkerEditPortal = ""; stalkerEditMac = ""; stalkerEditName = ""; showStalkerInput = true },
                            onEditStalkerPortal = { portal -> stalkerEditId = portal.id; stalkerEditPortal = portal.portalUrl; stalkerEditMac = portal.macAddress; stalkerEditName = portal.name; showStalkerInput = true },
                            onToggleStalkerPortal = { id -> viewModel.onToggleStalkerPortal(id) },
                            onMoveStalkerPortalUp = { id -> viewModel.onMoveStalkerPortalUp(id) },
                            onMoveStalkerPortalDown = { id -> viewModel.onMoveStalkerPortalDown(id) },
                            onRemoveStalkerPortal = { id -> viewModel.onRemoveStalkerPortal(id) },
                            onManageStalkerCategories = { id -> openIptvCategories(id) },
                            onRenameStalkerPortal = { portal -> stalkerRenameId = portal.id; stalkerRenameName = portal.name; showStalkerRename = true },
                            accountInfo = uiState.iptvAccountInfo,
                            onEditPlaylist = { idx -> editingIptvIndex = idx; showIptvInput = true },
                            onTogglePlaylist = { idx ->
                                val updated = uiState.iptvPlaylists.toMutableList()
                                val item = updated.getOrNull(idx) ?: return@IptvSettings
                                updated[idx] = item.copy(enabled = !item.enabled)
                                viewModel.saveIptvPlaylists(updated)
                            },
                            onMovePlaylistUp = { idx ->
                                if (idx <= 0) return@IptvSettings
                                val updated = uiState.iptvPlaylists.toMutableList()
                                val item = updated.removeAt(idx)
                                updated.add(idx - 1, item)
                                viewModel.saveIptvPlaylists(updated)
                            },
                            onMovePlaylistDown = { idx ->
                                val updated = uiState.iptvPlaylists.toMutableList()
                                if (idx !in 0 until updated.lastIndex) return@IptvSettings
                                val item = updated.removeAt(idx)
                                updated.add(idx + 1, item)
                                viewModel.saveIptvPlaylists(updated)
                            },
                            onDeletePlaylist = { idx ->
                                val updated = uiState.iptvPlaylists.toMutableList()
                                if (idx in updated.indices) {
                                    updated.removeAt(idx)
                                    viewModel.saveIptvPlaylists(updated)
                                }
                            },
                            onRefresh = { viewModel.refreshIptvAndAccountInfo() },
                            onDelete = { viewModel.clearIptvConfig() },
                            onManageCategories = openIptvCategories,
                            sortOrder = uiState.iptvSortOrder,
                            onSortOrderChange = { viewModel.setIptvSortOrder(it) },
                            vodSearchEnabled = uiState.vodSearchEnabled,
                            onVodSearchToggle = viewModel::setVodSearchEnabled,
                            epgVodActionsEnabled = uiState.epgVodActionsEnabled,
                            onEpgVodActionsToggle = viewModel::setEpgVodActionsEnabled,
                            fallbackChannelLogosEnabled = uiState.fallbackChannelLogosEnabled,
                            onFallbackChannelLogosToggle = viewModel::setFallbackChannelLogosEnabled,
                            startLastChannelEnabled = uiState.iptvStartLastChannel,
                            mergeSourceChannelsEnabled = uiState.iptvMergeSourceChannels,
                            onMergeSourceChannelsToggle = viewModel::setIptvMergeSourceChannels,
                            onStartLastChannelToggle = viewModel::setIptvStartLastChannel,
                            favoritesOnHomeEnabled = uiState.iptvFavoritesOnHome,
                            onFavoritesOnHomeToggle = viewModel::setIptvFavoritesOnHome,
                        )
                        "home_server" -> HomeServerSettings(
                            connections = uiState.homeServerConnections,
                            isWorking = uiState.isHomeServerConnecting,
                            isPlexWorking = uiState.isPlexHomeServerPolling || uiState.plexHomeServerAuth != null,
                            error = uiState.homeServerError?.localizedText(),
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            onConnect = {
                                homeServerUrl = ""
                                homeServerDisplayName = ""
                                homeServerUsername = ""
                                homeServerPassword = ""
                                showHomeServerInput = true
                            },
                            onConnectPlex = {
                                plexHomeServerDisplayName = ""
                                plexHomeServerUrl = ""
                                showPlexHomeServerInput = true
                            },
                            onEditConnection = { connection ->
                                homeServerUrl = connection.serverUrl
                                homeServerDisplayName = connection.displayName
                                homeServerUsername = connection.userName
                                homeServerPassword = ""
                                showHomeServerInput = true
                            },
                            onTest = { viewModel.testHomeServerConnection() },
                            onDisconnect = { viewModel.disconnectHomeServer() }
                        )
                        "assistant" -> AssistantSettings(isFocused = activeZone == Zone.CONTENT) { showAssistant = true }
                        "catalogs" -> CatalogsSettings(
                            catalogs = uiState.catalogs,
                            header = {
                                TvSettingsSectionHeader("catalogs", uiState, stremioAddons.size, parentSection = HOME_SECTION)
                                Spacer(Modifier.height(12.dp))
                            },
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = catalogActionIndex,
                            onAddCatalog = { showCatalogInput = true },
                            onImportCatalogPack = { showCatalogPackInput = true },
                            builtInCollectionsEnabled = uiState.builtInCollectionsEnabled,
                            onToggleBuiltInCollections = { viewModel.toggleBuiltInCollections() },
                            onRenameCatalog = { catalog ->
                                if (catalog.sourceType == CatalogSourceType.YOUTUBE) {
                                    youTubeManagerCatalogId = catalog.id
                                } else {
                                    openCatalogEditor(catalog)
                                }
                            },
                            onMoveCatalogUp = { catalog -> viewModel.moveCatalogUp(catalog.id) },
                            onMoveCatalogDown = { catalog -> viewModel.moveCatalogDown(catalog.id) },
                            onDeleteCatalog = { catalog ->
                                if (catalog.isBulkDeletablePack) {
                                    deletePackId = catalog.effectivePackId
                                    deletePackName = catalog.effectivePackName
                                    showDeletePackConfirm = true
                                } else {
                                    viewModel.removeCatalog(catalog.id)
                                }
                            },
                            onUnpackCatalog = { catalog -> viewModel.unpackCatalog(catalog.id) }
                        )
                        "stremio" -> StremioAddonsSettings(
                            addons = stremioAddons,
                            isRefreshingAddons = uiState.isRefreshingAddons,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            focusedActionIndex = addonActionIndex,
                            onToggleAddon = { viewModel.toggleAddon(it) },
                            onDeleteAddon = { viewModel.removeAddon(it) },
                            onConfigureAddon = { addonConfigureTarget = it },
                            onAddCustomAddon = { showCustomAddonInput = true },
                            onBrowseCommunityAddons = { showCommunityAddons = true },
                            onRefreshAddons = { viewModel.refreshAddons() }
                        )
                        "plugins" -> {
                            com.arflix.tv.ui.screens.plugin.PluginScreen(
                                focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                                onFocusedIndexChanged = { contentFocusIndex = it },
                                onMaxIndexChanged = { pluginsMaxIndex = it },
                                enterTrigger = if (activeZone == Zone.CONTENT) pluginsEnterTrigger else -1,
                                onEnterTriggerHandled = { pluginsEnterTrigger = -1 },
                                onModalStateChanged = { pluginsModalOpen = it },
                                onBackPressed = leaveContent,
                                onNavigateToSection = leaveContent
                            )
                        }
                        in tvAccountSectionIds -> AccountsSettings(
                            rows = tvAccountRows(contentSection),
                            isCloudAuthenticated = uiState.isLoggedIn,
                            cloudEmail = uiState.accountEmail,
                            cloudHint = null,
                            isTraktAuthenticated = uiState.isTraktAuthenticated,
                            isForceCloudSyncing = uiState.isForceCloudSyncing,
                            lastCloudSyncStatus = uiState.lastCloudSyncStatus?.localizedText(),
                            diagnosticsSharingEnabled = uiState.diagnosticsSharingEnabled,
                            usageStatisticsEnabled = uiState.usageStatisticsEnabled,
                            isSelfUpdateSupported = uiState.isSelfUpdateSupported,
                            updateStatus = uiState.updateStatus,
                            focusedIndex = if (activeZone == Zone.CONTENT) contentFocusIndex else -1,
                            onConnectCloud = {
                                if (isTouchDevice) {
                                    viewModel.openCloudEmailPasswordDialog()
                                } else {
                                    viewModel.startCloudAuth()
                                }
                            },
                            onDisconnectCloud = { showCloudDisconnectConfirm = true },
                            onConnectTrakt = { viewModel.startTraktAuth() },
                            onCancelTrakt = { viewModel.cancelTraktAuth() },
                            onDisconnectTrakt = { showTraktDisconnectConfirm = true },
                            isMdbListConnected = uiState.isMdbListConnected,
                            onConnectMdbList = { viewModel.startMdbListAuth() },
                            onCancelMdbList = { viewModel.cancelMdbListAuth() },
                            onDisconnectMdbList = { showMdbListDisconnectConfirm = true },
                            isSimklConnected = uiState.isSimklConnected,
                            onConnectSimkl = { viewModel.startSimklAuth() },
                            onCancelSimkl = { viewModel.cancelSimklAuth() },
                            onDisconnectSimkl = { viewModel.disconnectSimkl() },
                            onToggleWeTrakr = { viewModel.toggleWeTrakr() },
                            trackingUiState = uiState,
                            onTrackingReadMode = viewModel::setTrackingReadMode,
                            onTrackingWriteTarget = viewModel::setTrackingWriteTarget,
                            onForceCloudSync = { viewModel.forceCloudSyncNow() },
                            onForceTraktSync = { viewModel.forceTraktSync() },
                            onSwitchProfile = onSwitchProfile,
                            onCheckUpdates = { viewModel.checkForAppUpdates(force = true, showNoUpdateFeedback = true) },
                            onInstallUpdate = { viewModel.installAppUpdateOrRequestPermission() },
                            quietUpdateNotifications = uiState.quietUpdateNotifications,
                            onQuietUpdateNotificationsToggle = viewModel::setQuietUpdateNotifications,
                            onDiagnosticsSharingToggle = viewModel::setDiagnosticsSharingEnabled,
                            onUsageStatisticsToggle = viewModel::setUsageStatisticsEnabled,
                            onOpenPrivacy = { openExternalUrl(context, PRIVACY_POLICY_URL) },
                            onOpenCredits = { showCredits = true },
                            onOpenDataDeletion = { openExternalUrl(context, ACCOUNT_DELETION_URL) },
                            onSkipProfileSelectionToggle = viewModel::setSkipProfileSelection
                        )
                    }
                  }
                }
            }
        }

        // Custom Addon Input Modal
        if (showCustomAddonInput) {
            InputModal(
                title = stringResource(R.string.add_addon),
                phoneInput = true,
                fields = listOf(
                    InputField(label = stringResource(R.string.settings_label_url), value = customAddonUrl, onValueChange = { customAddonUrl = it })
                ),
                onConfirm = {
                    if (customAddonUrl.isNotBlank()) {
                        viewModel.addCustomAddon(customAddonUrl.trim())
                        customAddonUrl = ""
                        showCustomAddonInput = false
                    }
                },
                onDismiss = {
                    customAddonUrl = ""
                    showCustomAddonInput = false
                }
            )
        }

        if (showHomeServerInput) {
            InputModal(
                title = stringResource(R.string.settings_home_server),
                phoneInput = true,
                supportingText = stringResource(R.string.settings_home_server_https_note) + "\n\n" + stringResource(R.string.homeserver_silo_help),
                fields = listOf(
                    InputField(
                        label = stringResource(R.string.settings_label_server_name),
                        value = homeServerDisplayName,
                        placeholder = stringResource(R.string.settings_ph_server_name),
                        onValueChange = { homeServerDisplayName = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_server_url),
                        value = homeServerUrl,
                        placeholder = stringResource(R.string.settings_ph_server_url),
                        onValueChange = { homeServerUrl = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_username),
                        value = homeServerUsername,
                        placeholder = stringResource(R.string.settings_ph_username_token),
                        onValueChange = { homeServerUsername = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_password_token),
                        value = homeServerPassword,
                        isSecret = true,
                        onValueChange = { homeServerPassword = it }
                    )
                ),
                onConfirm = {
                    if (homeServerUrl.isNotBlank()) {
                        viewModel.connectHomeServer(
                            serverUrl = homeServerUrl.trim(),
                            username = homeServerUsername.trim(),
                            password = homeServerPassword,
                            displayName = homeServerDisplayName.trim()
                        )
                        homeServerDisplayName = ""
                        homeServerPassword = ""
                        showHomeServerInput = false
                    }
                },
                onDismiss = {
                    homeServerDisplayName = ""
                    homeServerPassword = ""
                    showHomeServerInput = false
                }
            )
        }
        if (showPlexHomeServerInput) {
            InputModal(
                title = stringResource(R.string.settings_connect_with_code),
                supportingText = stringResource(R.string.settings_home_server_https_note),
                fields = listOf(
                    InputField(
                        label = stringResource(R.string.settings_label_server_name),
                        value = plexHomeServerDisplayName,
                        placeholder = stringResource(R.string.settings_ph_server_name),
                        onValueChange = { plexHomeServerDisplayName = it }
                    ),
                    InputField(
                        label = stringResource(R.string.settings_label_server_url_optional),
                        value = plexHomeServerUrl,
                        placeholder = stringResource(R.string.settings_ph_server_url_discover),
                        onValueChange = { plexHomeServerUrl = it }
                    )
                ),
                onConfirm = {
                    viewModel.startPlexHomeServerAuth(
                        serverUrl = plexHomeServerUrl.trim(),
                        displayName = plexHomeServerDisplayName.trim()
                    )
                    plexHomeServerDisplayName = ""
                    plexHomeServerUrl = ""
                    showPlexHomeServerInput = false
                },
                onDismiss = {
                    plexHomeServerDisplayName = ""
                    plexHomeServerUrl = ""
                    showPlexHomeServerInput = false
                }
            )
        }
        if (showIptvInput || showStalkerInput) {
            val editingPlaylist = if (showIptvInput && editingIptvIndex in uiState.iptvPlaylists.indices) {
                uiState.iptvPlaylists[editingIptvIndex]
            } else null
            val isEditingStalker = showStalkerInput && stalkerEditId != null
            val isEditingIptv = showIptvInput && editingPlaylist != null
            val isEditing = isEditingStalker || isEditingIptv

            val resolvedInitialName = when {
                showStalkerInput -> stalkerEditName
                editingPlaylist != null -> editingPlaylist.name
                else -> ""
            }

            val sourceInfo = if (showStalkerInput) {
                ResolvedIptvSource(IptvSourceType.STALKER, stalkerEditPortal, "", "")
            } else if (editingPlaylist != null) {
                val rawUrl = editingPlaylist.m3uUrl.trim()
                val parts = rawUrl.split("\\s+".toRegex()).filter { it.isNotBlank() }
                if (parts.size == 3 && !rawUrl.contains("get.php")) {
                    ResolvedIptvSource(IptvSourceType.XTREAM, parts[0], parts[1], parts[2])
                } else {
                    val uri = try { android.net.Uri.parse(rawUrl) } catch (_: Exception) { null }
                    val u = uri?.getQueryParameter("username").orEmpty()
                    val p = uri?.getQueryParameter("password").orEmpty()
                    if ((rawUrl.contains("get.php") || rawUrl.contains("player_api.php")) && u.isNotBlank() && p.isNotBlank()) {
                        val base = "${uri!!.scheme}://${uri.host}${if (uri.port > 0) ":${uri.port}" else ""}"
                        ResolvedIptvSource(IptvSourceType.XTREAM, base, u, p)
                    } else {
                        ResolvedIptvSource(IptvSourceType.M3U, rawUrl, "", "")
                    }
                }
            } else {
                ResolvedIptvSource(IptvSourceType.M3U, "", "", "")
            }

            val resolvedEpg = editingPlaylist?.settingsEpgInput().orEmpty()

            val resolvedMac = when {
                showStalkerInput -> stalkerEditMac
                else -> ""
            }

            // When a Stalker portal is being edited its own flags win; a missing
            // flag means "on" (see StalkerPortalEntry).
            val editingStalkerPortal = if (showStalkerInput) {
                uiState.iptvStalkerPortals.firstOrNull { it.id == stalkerEditId }
            } else null

            val resolvedImportLiveTv = if (showStalkerInput) {
                editingStalkerPortal?.importLiveTv ?: true
            } else {
                editingPlaylist?.importLiveTv ?: true
            }
            val resolvedImportVod = if (showStalkerInput) {
                editingStalkerPortal?.importVod ?: true
            } else {
                editingPlaylist?.importVod ?: true
            }
            val resolvedImportSeries = if (showStalkerInput) {
                editingStalkerPortal?.importSeries ?: true
            } else {
                editingPlaylist?.importSeries ?: true
            }
            val playlistEnabled = editingPlaylist?.enabled ?: true
            // Account details belong to the saved source, so only an existing one offers "Refresh now".
            val accountSourceId = when {
                isEditingStalker -> editingStalkerPortal?.id
                isEditingIptv -> editingPlaylist?.id
                else -> null
            }
            val accountFingerprint = when {
                isEditingStalker -> editingStalkerPortal?.let { com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(it) }
                isEditingIptv -> editingPlaylist?.let { com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(it) }
                else -> null
            }
            val accountInfo = accountSourceId
                ?.let { uiState.iptvAccountInfo[it] }
                ?.takeIf { it.sourceFingerprint == accountFingerprint }
            val accountCheckedAtLabel = iptvAccountCheckedAtLabel(accountInfo?.checkedAtMs)

            key(
                if (showStalkerInput) "stalker_${stalkerEditId ?: "new"}"
                else if (isEditingIptv) "iptv_${editingPlaylist.id}"
                else "iptv_new"
            ) {
                // Set by the add dialog just before it calls a save callback below.
                var newSourceConnectionLimit by remember { mutableStateOf(IptvConnectionLimit.AUTO) }
                IptvPlaylistModal(
                    isEditing = isEditing,
                    initialSourceType = sourceInfo.sourceType,
                    initialName = resolvedInitialName,
                    initialUrl = sourceInfo.url,
                    initialXtreamUser = sourceInfo.xtreamUser,
                    initialXtreamPass = sourceInfo.xtreamPass,
                    initialEpg = resolvedEpg,
                    initialBackupUrls = com.arflix.tv.data.repository.IptvSourceFailover.toFormInput(
                        editingPlaylist?.backupUrls,
                        sourceInfo.xtreamUser,
                        sourceInfo.xtreamPass,
                    ),
                    initialMacAddress = resolvedMac,
                    initialImportLiveTv = resolvedImportLiveTv,
                    initialImportVod = resolvedImportVod,
                    initialImportSeries = resolvedImportSeries,
                    onSaveIptv = { name, url, xtreamUser, xtreamPass, epg, importLiveTv, importVod, importSeries, backupUrls ->
                        val hasXtream = xtreamUser.isNotBlank() && xtreamPass.isNotBlank()
                        val finalM3uUrl = if (hasXtream) {
                            "${url.trim()} ${xtreamUser.trim()} ${xtreamPass.trim()}"
                        } else {
                            url.trim()
                        }
                        val finalEpgUrl = if (hasXtream && epg.isBlank()) {
                            "${url.trim()} ${xtreamUser.trim()} ${xtreamPass.trim()}"
                        } else {
                            epg.trim()
                        }
                        val finalEpgUrls = splitSettingsEpgInput(finalEpgUrl)
                        val updated = uiState.iptvPlaylists.toMutableList()
                        val entry = com.arflix.tv.data.repository.IptvPlaylistEntry(
                            id = editingPlaylist?.id ?: "list_${java.util.UUID.randomUUID()}",
                            name = name.trim(),
                            m3uUrl = finalM3uUrl,
                            epgUrl = finalEpgUrls.firstOrNull().orEmpty(),
                            enabled = playlistEnabled,
                            epgUrls = finalEpgUrls,
                            importLiveTv = importLiveTv,
                            importVod = importVod,
                            importSeries = importSeries,
                            // Settings this form does not show stay as they were.
                            epgEnabled = editingPlaylist?.epgEnabled ?: true,
                            catchupEnabled = editingPlaylist?.catchupEnabled ?: true,
                            backupUrls = com.arflix.tv.data.repository.IptvSourceFailover.fromFormInput(
                                backupUrls,
                                if (hasXtream) xtreamUser else "",
                                if (hasXtream) xtreamPass else "",
                            ).ifEmpty { null }
                        )
                        if (editingPlaylist != null && editingIptvIndex in updated.indices) {
                            updated[editingIptvIndex] = entry
                        } else {
                            updated.add(entry)
                        }
                        viewModel.saveIptvPlaylists(updated, newSourceConnectionLimit)
                        showIptvInput = false
                        showStalkerInput = false
                        editingIptvIndex = -1
                        stalkerEditId = null
                    },
                    onSaveStalker = { name, portalUrl, macAddress, importLiveTv, importVod, importSeries ->
                        val id = stalkerEditId
                        if (id != null) {
                            viewModel.onEditStalkerPortal(
                                id,
                                portalUrl.trim(),
                                macAddress.trim(),
                                name.trim(),
                                importLiveTv,
                                importVod,
                                importSeries
                            )
                        } else {
                            viewModel.onAddStalkerPortal(
                                portalUrl.trim(),
                                macAddress.trim(),
                                name.trim(),
                                importLiveTv,
                                importVod,
                                importSeries,
                                connectionLimit = newSourceConnectionLimit
                            )
                        }
                        showIptvInput = false
                        showStalkerInput = false
                        editingIptvIndex = -1
                        stalkerEditId = null
                    },
                    onDismiss = {
                        showIptvInput = false
                        showStalkerInput = false
                        editingIptvIndex = -1
                        stalkerEditId = null
                    },
                    accountCheckedAtLabel = accountCheckedAtLabel,
                    isAccountRefreshing = accountSourceId != null && accountSourceId in uiState.iptvAccountInfoRefreshing,
                    onRefreshAccount = accountSourceId?.let { id -> { viewModel.refreshIptvAccountInfo(id) } },
                    providerAllowanceLabel = if (accountSourceId != null && sourceInfo.sourceType == IptvSourceType.XTREAM) {
                        iptvProviderAllowanceLabel(accountInfo?.maxConnections)
                    } else null,
                    connectionLimitLabel = iptvConnectionLimitLabel(uiState.iptvConnectionLimits[accountSourceId]),
                    onStepConnectionLimit = accountSourceId?.let { id -> { viewModel.stepIptvConnectionLimit(id) } },
                    onNewSourceConnectionLimit = { newSourceConnectionLimit = it }
                )
            }
        }
        if (showStalkerRename) {
            InputModal(
                title = stringResource(R.string.settings_stalker_rename_title),
                fields = listOf(
                    InputField(
                        label = stringResource(R.string.settings_stalker_portal_name_label),
                        value = stalkerRenameName,
                        placeholder = stringResource(R.string.settings_stalker_portal_name_placeholder),
                        onValueChange = { stalkerRenameName = it }
                    )
                ),
                onConfirm = {
                    viewModel.onRenameStalkerPortal(stalkerRenameId, stalkerRenameName)
                    showStalkerRename = false
                },
                onDismiss = { showStalkerRename = false }
            )
        }



        if (showCatalogInput) {
            LaunchedEffect(Unit) { viewModel.refreshSimklListsConnection() }
            CatalogDiscoveryModal(
                query = uiState.catalogSearchQuery,
                results = uiState.catalogSearchResults,
                isSearching = uiState.isCatalogSearching,
                error = uiState.catalogSearchError?.localizedText(),
                manualUrl = catalogInputUrl,
                simklConnected = uiState.isSimklV2Connected,
                simklConnecting = uiState.isSimklAuthStarting || uiState.isSimklPolling,
                onConnectSimkl = viewModel::startSimklAuth,
                addedCatalogUrls = uiState.catalogs.mapNotNull { it.sourceUrl }.toSet(),
                onQueryChange = viewModel::setCatalogSearchQuery,
                onSearch = { viewModel.searchCatalogLists() },
                onAddResult = viewModel::addDiscoveredCatalog,
                onManualUrlChange = { catalogInputUrl = it },
                onManualAdd = {
                    if (catalogInputUrl.isNotBlank()) {
                        viewModel.addCatalog(catalogInputUrl)
                        catalogInputUrl = ""
                        showCatalogInput = false
                    }
                },
                onDismiss = {
                    catalogInputUrl = ""
                    viewModel.clearCatalogDiscovery()
                    showCatalogInput = false
                }
            )
        }

        val youTubeManagerCatalog = youTubeManagerCatalogId?.let { id -> uiState.catalogs.firstOrNull { it.id == id } }
        if (youTubeManagerCatalog != null && !showYouTubeAddInput && !showCatalogRename && uiState.pendingYouTubeUrl == null) {
            YouTubeCollectionModal(
                catalog = youTubeManagerCatalog,
                onAddVideo = { youTubeAddUrl = ""; showYouTubeAddInput = true },
                onRename = {
                    renameCatalogId = youTubeManagerCatalog.id
                    renameCatalogTitle = youTubeManagerCatalog.title
                    showCatalogRename = true
                },
                onMoveVideo = { video, delta -> viewModel.moveYouTubeVideo(youTubeManagerCatalog.id, video, delta) },
                onRemoveVideo = { video -> viewModel.removeYouTubeVideo(youTubeManagerCatalog.id, video) },
                onDismiss = { youTubeManagerCatalogId = null }
            )
        }

        if (showYouTubeAddInput) {
            InputModal(
                title = stringResource(R.string.youtube_add_link),
                fields = listOf(
                    InputField(label = stringResource(R.string.youtube_link_label), value = youTubeAddUrl, placeholder = "https://youtu.be/...", onValueChange = { youTubeAddUrl = it })
                ),
                onConfirm = {
                    if (youTubeAddUrl.isNotBlank()) viewModel.addYouTubeVideo(youTubeAddUrl)
                    showYouTubeAddInput = false
                },
                onDismiss = { showYouTubeAddInput = false }
            )
        }

        if (uiState.pendingYouTubeUrl != null) {
            androidx.compose.runtime.key(uiState.youTubeApprovalFailures) {
                com.arflix.tv.ui.screens.profile.PinEntryDialog(
                    title = stringResource(R.string.profile_parent_pin_enter),
                    onPinConfirmed = viewModel::confirmYouTubeAddition,
                    onDismiss = viewModel::dismissYouTubeApproval,
                    pinError = uiState.youTubeApprovalError?.localizedText().orEmpty()
                )
            }
        }

        kidsCatalogOptions?.let { catalog ->
            KidsListOptionsDialog(
                title = catalog.title,
                onRename = {
                    kidsCatalogOptions = null
                    renameCatalogId = catalog.id
                    renameCatalogTitle = catalog.title
                    showCatalogRename = true
                },
                onApprove = {
                    kidsCatalogOptions = null
                    viewModel.requestKidsListApproval(catalog)
                },
                onDismiss = { kidsCatalogOptions = null }
            )
        }

        uiState.kidsCatalogApproval?.let { approval ->
            if (approval.needsPin) {
                androidx.compose.runtime.key(approval.pinAttempts) {
                    com.arflix.tv.ui.screens.profile.PinEntryDialog(
                        title = stringResource(R.string.profile_parent_pin_enter),
                        onPinConfirmed = viewModel::confirmKidsCatalogPin,
                        onDismiss = viewModel::dismissKidsCatalogApproval,
                        pinError = approval.error?.localizedText().orEmpty()
                    )
                }
            } else {
                KidsCatalogOptionsDialog(
                    title = approval.catalog.title,
                    approved = approval.approved,
                    onRename = {
                        viewModel.dismissKidsCatalogApproval()
                        renameCatalogId = approval.catalog.id
                        renameCatalogTitle = approval.catalog.title
                        showCatalogRename = true
                    },
                    onToggleApproval = viewModel::requestKidsCatalogPin,
                    onDismiss = viewModel::dismissKidsCatalogApproval
                )
            }
        }

        uiState.kidsListApproval?.let { approval ->
            if (approval.needsPin) {
                androidx.compose.runtime.key(approval.pinAttempts) {
                    com.arflix.tv.ui.screens.profile.PinEntryDialog(
                        title = stringResource(R.string.profile_parent_pin_enter),
                        onPinConfirmed = viewModel::confirmKidsListPin,
                        onDismiss = viewModel::dismissKidsListApproval,
                        pinError = approval.error?.localizedText().orEmpty()
                    )
                }
            } else {
                KidsListTitleDialog(
                    approval = approval,
                    error = approval.error?.localizedText(),
                    onApprove = viewModel::approveKidsListTitle,
                    onMore = viewModel::loadMoreKidsListTitles,
                    onDismiss = viewModel::dismissKidsListApproval
                )
            }
        }

        if (showCatalogRename) {
            InputModal(
                title = stringResource(R.string.rename_catalog),
                fields = listOf(
                    InputField(label = stringResource(R.string.settings_label_title), value = renameCatalogTitle, onValueChange = { renameCatalogTitle = it })
                ),
                onConfirm = {
                    if (renameCatalogTitle.isNotBlank()) {
                        viewModel.renameCatalog(renameCatalogId, renameCatalogTitle)
                        showCatalogRename = false
                    }
                },
                onDismiss = {
                    showCatalogRename = false
                }
            )
        }

        if (showCatalogPackInput) {
            InputModal(
                title = stringResource(R.string.settings_catalog_pack_import_title),
                fields = listOf(
                    InputField(label = stringResource(R.string.settings_catalog_pack_url_label), value = catalogPackInputUrl, onValueChange = { catalogPackInputUrl = it })
                ),
                onConfirm = {
                    if (catalogPackInputUrl.isNotBlank()) {
                        viewModel.loadPackManifest(catalogPackInputUrl)
                        catalogPackInputUrl = ""
                        showCatalogPackInput = false
                    }
                },
                onDismiss = {
                    catalogPackInputUrl = ""
                    showCatalogPackInput = false
                }
            )
        }

        if (uiState.pendingAddonInstall != null || uiState.isAddonInstallLoading) {
            AddonInstallDialog(
                pending = uiState.pendingAddonInstall,
                isLoading = uiState.isAddonInstallLoading,
                onInstall = { viewModel.confirmAddonInstall(replaceExisting = false) },
                onReplace = { viewModel.confirmAddonInstall(replaceExisting = true) },
                onKeepBoth = { viewModel.confirmAddonInstall(replaceExisting = false) },
                onDismiss = { viewModel.cancelAddonInstall() }
            )
        }

        if (showCommunityAddons) {
            CommunityAddonsBrowser(
                addons = uiState.communityAddons,
                installedAddons = stremioAddons,
                isLoading = uiState.isCommunityAddonsLoading,
                failed = uiState.communityAddonsFailed,
                busyUrls = uiState.communityAddonBusyUrls,
                onRetry = { viewModel.loadCommunityAddons(forceRefresh = true) },
                onInstall = viewModel::installCommunityAddon,
                onUninstall = viewModel::uninstallCommunityAddon,
                onOpenUrl = { openExternalUrl(context, it) },
                onDismiss = { showCommunityAddons = false },
                // The browser is its own window, so the screen's toast would be hidden behind it.
                overlay = {
                    uiState.toastMessage?.let { message ->
                        Toast(
                            message = message.localizedText(),
                            type = when (uiState.toastType) {
                                ToastType.SUCCESS -> ComponentToastType.SUCCESS
                                ToastType.ERROR -> ComponentToastType.ERROR
                                ToastType.INFO -> ComponentToastType.INFO
                            },
                            isVisible = true,
                            onDismiss = { viewModel.dismissToast() }
                        )
                    }
                }
            )
        }

        val configureTarget = addonConfigureTarget
        val configureTargetUrl = configureTarget?.settingsPageUrl
        if (configureTarget != null && configureTargetUrl != null) {
            AddonConfigureQrDialog(
                addonName = configureTarget.name,
                url = configureTargetUrl,
                onDismiss = { addonConfigureTarget = null }
            )
        }

        if (uiState.pendingPackManifest != null || uiState.isPackLoading || uiState.packError != null) {
            CatalogPackImportDialog(
                pendingPack = uiState.pendingPackManifest,
                isLoading = uiState.isPackLoading,
                error = uiState.packError?.localizedText(),
                onConfirm = { manifest ->
                    viewModel.confirmInstallPack(uiState.pendingPackUrl ?: "")
                },
                onDismiss = {
                    viewModel.clearPendingPack()
                }
            )
        }

        if (showDeletePackConfirm) {
            CatalogPackDeleteConfirmDialog(
                packName = deletePackName,
                onConfirm = {
                    viewModel.removeCatalogPack(deletePackId)
                    showDeletePackConfirm = false
                },
                onDismiss = {
                    showDeletePackConfirm = false
                }
            )
        }

        if (showQualityFiltersModal) {
            QualityFiltersModal(
                filters = uiState.qualityFilters,
                onDismiss = { showQualityFiltersModal = false },
                onAdd = {
                    editingQualityFilterId = null
                    qualityFilterDeviceName = ""
                    qualityFilterRegexPattern = ""
                    showQualityFilterEditor = true
                },
                onEdit = { filter ->
                    editingQualityFilterId = filter.id
                    qualityFilterDeviceName = filter.deviceName
                    qualityFilterRegexPattern = filter.regexPattern
                    showQualityFilterEditor = true
                },
                onToggle = { viewModel.toggleQualityFilter(it) },
                onDelete = { viewModel.deleteQualityFilter(it) }
            )
        }

        if (showQualityFilterEditor) {
            QualityFilterEditorModal(
                title = if (editingQualityFilterId == null) stringResource(R.string.settings_add_quality_filter) else stringResource(R.string.settings_edit_quality_filter),
                deviceName = qualityFilterDeviceName,
                regexPattern = qualityFilterRegexPattern,
                onDeviceNameChange = { qualityFilterDeviceName = it },
                onRegexPatternChange = { qualityFilterRegexPattern = it },
                onDismiss = { showQualityFilterEditor = false },
                onSave = {
                    val id = editingQualityFilterId
                    val success = if (id == null) {
                        viewModel.addQualityFilter(qualityFilterDeviceName, qualityFilterRegexPattern)
                    } else {
                        viewModel.updateQualityFilter(id, qualityFilterDeviceName, qualityFilterRegexPattern)
                    }
                    if (success) {
                        showQualityFilterEditor = false
                    }
                }
            )
        }

        if (showSubtitlePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.default_subtitle),
                options = uiState.subtitleOptions,
                selected = uiState.defaultSubtitle,
                focusedIndex = subtitlePickerIndex,
                onFocusChange = { subtitlePickerIndex = it },
                onSelect = {
                    viewModel.setDefaultSubtitle(it)
                    showSubtitlePicker = false
                },
                onDismiss = { showSubtitlePicker = false }
            )
        }

        if (showSecondarySubtitlePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.secondary_subtitle),
                options = uiState.subtitleOptions,
                selected = uiState.secondarySubtitle,
                focusedIndex = secondarySubtitlePickerIndex,
                onFocusChange = { secondarySubtitlePickerIndex = it },
                onSelect = {
                    viewModel.setSecondarySubtitle(it)
                    showSecondarySubtitlePicker = false
                },
                onDismiss = { showSecondarySubtitlePicker = false }
            )
        }

        if (showAudioLanguagePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.default_audio),
                options = uiState.audioLanguageOptions,
                selected = uiState.defaultAudioLanguage,
                focusedIndex = audioLanguagePickerIndex,
                onFocusChange = { audioLanguagePickerIndex = it },
                onSelect = {
                    viewModel.setDefaultAudioLanguage(it)
                    showAudioLanguagePicker = false
                },
                onDismiss = { showAudioLanguagePicker = false }
            )
        }

        if (showSecondaryAudioPicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.secondary_audio),
                options = secondaryAudioLanguageOptions(uiState.audioLanguageOptions),
                selected = uiState.secondaryAudioLanguage,
                focusedIndex = secondaryAudioPickerIndex,
                onFocusChange = { secondaryAudioPickerIndex = it },
                onSelect = {
                    viewModel.setSecondaryAudioLanguage(it)
                    showSecondaryAudioPicker = false
                },
                onDismiss = { showSecondaryAudioPicker = false }
            )
        }

        if (showDnsProviderPicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.dns_provider),
                options = uiState.dnsProviderOptions,
                selected = uiState.dnsProvider,
                focusedIndex = dnsProviderPickerIndex,
                onFocusChange = { dnsProviderPickerIndex = it },
                onSelect = {
                    showDnsProviderPicker = false
                    viewModel.setDnsProvider(it)
                },
                onDismiss = { showDnsProviderPicker = false }
            )
        }

        if (showContentLanguagePicker) {
            SubtitlePickerModal(
                title = stringResource(R.string.app_language),
                options = TMDB_LANGUAGES.map { it.second },
                selected = TMDB_LANGUAGES.firstOrNull { it.first == uiState.contentLanguage }?.second ?: "English",
                focusedIndex = contentLanguagePickerIndex,
                onFocusChange = { contentLanguagePickerIndex = it },
                onSelect = { displayName ->
                    val code = TMDB_LANGUAGES.firstOrNull { it.second == displayName }?.first ?: "en-US"
                    viewModel.setContentLanguage(code)
                    showContentLanguagePicker = false
                },
                onDismiss = { showContentLanguagePicker = false },
                optionLabel = { name ->
                    val code = TMDB_LANGUAGES.firstOrNull { it.second == name }?.first
                    if (code == null || hasTranslatedMenus(code)) name
                    else stringResource(R.string.app_language_menus_in_english, name)
                },
            )
        }

        if (isTouchDevice && showAiModelDialog) {
            AiModelDialog(
                currentModel = uiState.subtitleAiModel,
                onModelSelected = { model ->
                    if (model == null) viewModel.setSubtitleAiPremium() else viewModel.setSubtitleAiModel(model)
                    showAiModelDialog = false
                },
                onDismiss = { showAiModelDialog = false }
            )
        }

        if (isTouchDevice && showAiApiKeyDialog) {
            AiApiKeyDialog(
                currentKey = uiState.subtitleAiApiKey,
                model = uiState.subtitleAiModel,
                onSave = { key ->
                    viewModel.saveSubtitleAiApiKey(key)
                    showAiApiKeyDialog = false
                },
                onDismiss = { showAiApiKeyDialog = false }
            )
        }

        if (isTouchDevice && showCustomPosterDialog) {
            CustomPosterTemplateDialog(
                currentValue = uiState.customPosterTemplate,
                onSave = { value ->
                    viewModel.setCustomPosterTemplate(value).also { if (it) showCustomPosterDialog = false }
                },
                onDismiss = { showCustomPosterDialog = false }
            )
        }

        if (isTouchDevice && showCustomUserAgentDialog) {
            CustomUserAgentDialog(
                currentValue = uiState.customUserAgent,
                onSave = { value ->
                    viewModel.setCustomUserAgent(value)
                    showCustomUserAgentDialog = false
                },
                onDismiss = { showCustomUserAgentDialog = false }
            )
        }

        if (isTouchDevice && uiState.aiKeyServerState.isActive) {
            AiKeyQrOverlay(
                qrBitmap = uiState.aiKeyServerState.qrBitmap,
                serverUrl = uiState.aiKeyServerState.serverUrl,
                keyReceived = uiState.aiKeyServerState.keyReceived,
                onClose = { viewModel.stopAiKeyServer() }
            )
        }

        if (showCloudDisconnectConfirm) {
            AccountDisconnectConfirmDialog(
                title = stringResource(R.string.settings_cloud_disconnect_confirm_title),
                description = stringResource(R.string.settings_cloud_disconnect_confirm_desc),
                onConfirm = {
                    showCloudDisconnectConfirm = false
                    viewModel.logout()
                },
                onDismiss = { showCloudDisconnectConfirm = false }
            )
        }

        if (showTraktDisconnectConfirm) {
            AccountDisconnectConfirmDialog(
                title = stringResource(R.string.settings_trakt_disconnect_confirm_title),
                description = stringResource(R.string.settings_trakt_disconnect_confirm_desc),
                onConfirm = {
                    showTraktDisconnectConfirm = false
                    viewModel.disconnectTrakt()
                },
                onDismiss = { showTraktDisconnectConfirm = false }
            )
        }


        if (showMdbListDisconnectConfirm) {
            AccountDisconnectConfirmDialog(
                title = stringResource(R.string.mdblist_disconnect_confirm_title),
                description = stringResource(R.string.mdblist_disconnect_confirm_desc),
                onConfirm = {
                    showMdbListDisconnectConfirm = false
                    viewModel.disconnectMdbList()
                },
                onDismiss = { showMdbListDisconnectConfirm = false }
            )
        }

        if (uiState.showCloudEmailPasswordDialog) {
            CloudEmailPasswordModal(
                email = cloudDialogEmail,
                password = cloudDialogPassword,
                onEmailChange = { cloudDialogEmail = it },
                onPasswordChange = { cloudDialogPassword = it },
                onDismiss = { viewModel.closeCloudEmailPasswordDialog() },
                onSignIn = { viewModel.completeCloudAuthWithEmailPassword(cloudDialogEmail, cloudDialogPassword, createAccount = false) },
                onCreateAccount = { viewModel.completeCloudAuthWithEmailPassword(cloudDialogEmail, cloudDialogPassword, createAccount = true) },
                onOpenPrivacy = { openExternalUrl(context, PRIVACY_POLICY_URL) }
            )
        }

        if (uiState.showCloudPairDialog) {
            CloudPairModal(
                verificationUrl = uiState.cloudVerificationUrl.orEmpty(),
                userCode = uiState.cloudUserCode.orEmpty(),
                isWorking = uiState.isCloudAuthWorking,
                onDismiss = { viewModel.cancelCloudAuth() },
                onUseEmailPassword = { viewModel.openCloudEmailPasswordDialog() }
            )
        }

        uiState.traktCode?.let { traktCode ->
            TraktActivationModal(
                verificationUrl = traktCode.verificationUrl,
                userCode = traktCode.userCode,
                // Same split Plex already makes: the TV tells you to scan, the phone tells you to
                // tap. Deliberately service-neutral names so SIMKL can reuse them.
                instruction = if (LocalDeviceType.current.isTouchDevice()) {
                    stringResource(R.string.settings_activation_instruction_touch)
                } else {
                    stringResource(
                        R.string.settings_activation_instruction_tv,
                        traktCode.verificationUrl
                    )
                },
                onOpenUrl = {
                    openExternalUrl(
                        context,
                        traktActivationUrl(traktCode.verificationUrl, traktCode.userCode)
                    )
                },
                openUrlLabel = stringResource(R.string.settings_open_trakt_page),
                showCopyCode = false,
                qrData = traktActivationUrl(traktCode.verificationUrl, traktCode.userCode),
                expiresAtMillis = uiState.traktCodeExpiresAtMillis,
                outcome = uiState.traktAuthOutcome,
                onRetry = { viewModel.startTraktAuth() },
                onDismiss = { viewModel.cancelTraktAuth() }
            )
        }

        uiState.weTrakrCode?.let { code ->
            val clipboardManager = LocalClipboardManager.current
            TraktActivationModal(
                verificationUrl = code.verificationUrl,
                userCode = code.userCode,
                title = stringResource(R.string.settings_connect_wetrakr),
                instruction = if (LocalDeviceType.current.isTouchDevice()) {
                    stringResource(R.string.settings_activation_visit_instruction, code.verificationUrl)
                } else {
                    stringResource(R.string.settings_activation_instruction_tv, code.verificationUrl)
                },
                onOpenUrl = {
                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(code.userCode))
                    openExternalUrl(context, code.verificationUrl)
                },
                openUrlLabel = stringResource(R.string.settings_wetrakr_copy_open),
                qrData = code.verificationUrl,
                expiresAtMillis = code.expiresAt,
                onDismiss = viewModel::toggleWeTrakr
            )
        }

        uiState.simklUserCode?.let { simklCode ->
            val verificationUrl = uiState.simklVerificationUrl ?: "https://simkl.com/pin"
            val isV2 = verificationUrl.contains("user_code=")
            val isTouch = LocalDeviceType.current.isTouchDevice()
            val clipboardManager = LocalClipboardManager.current
            TraktActivationModal(
                title = stringResource(R.string.settings_simkl_connect_title),
                // Not the shared settings_activation_instruction_* lines: both promise the code
                // travels with the link or QR, which SIMKL's PIN page does not support.
                instruction = if (isV2) {
                    stringResource(R.string.settings_activation_visit_instruction, "simkl.com/pin")
                } else if (isTouch) {
                    stringResource(R.string.settings_simkl_instruction_touch, verificationUrl)
                } else {
                    stringResource(R.string.settings_activation_visit_instruction, verificationUrl)
                },
                verificationUrl = verificationUrl,
                userCode = simklCode,
                // SIMKL's PIN page (auth v1) ignores a code in the link, so unlike Trakt the
                // phone button copies the code first and the user pastes it on the page.
                onOpenUrl = {
                    if (!isV2) clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(simklCode))
                    openExternalUrl(context, verificationUrl)
                },
                openUrlLabel = stringResource(if (isV2) R.string.settings_simkl_open else R.string.settings_simkl_copy_and_open),
                qrData = verificationUrl,
                showCopyCode = false,
                expiresAtMillis = uiState.simklCodeExpiresAtMillis,
                onDismiss = { viewModel.cancelSimklAuth() }
            )
        }

        uiState.mdbListCode?.let { mdbListCode ->
            val verificationUrl = uiState.mdbListUrl ?: "https://mdblist.com/oauth/device"
            val infoUrl = if (verificationUrl.contains("/device")) {
                verificationUrl.substringBefore("/device") + "/device"
            } else {
                verificationUrl.substringBefore("?").trimEnd('/')
            }
            TraktActivationModal(
                title = stringResource(R.string.mdblist_connect_title),
                instruction = stringResource(R.string.settings_activation_visit_instruction, infoUrl),
                verificationUrl = verificationUrl,
                userCode = mdbListCode,
                onOpenUrl = { openExternalUrl(context, verificationUrl) },
                onDismiss = { viewModel.cancelMdbListAuth() },
                secondaryActionLabel = stringResource(R.string.mdblist_connect_with_key),
                onSecondaryAction = {
                    viewModel.cancelMdbListAuth()
                    viewModel.openMdbListApiKeyDialog()
                }
            )
        }

        if (uiState.showMdbListApiKeyDialog) {
            MdbListConnectDialog(
                connecting = uiState.mdbListConnecting,
                onConnect = { key -> viewModel.connectMdbListApiKey(key) },
                onDismiss = { viewModel.dismissMdbListApiKeyDialog() }
            )
        }

        uiState.plexHomeServerAuth?.let { plexAuth ->
            TraktActivationModal(
                title = stringResource(R.string.settings_connect_with_code),
                instruction = when (plexAuth.serverKind) {
                    HomeServerKind.JELLYFIN -> stringResource(R.string.settings_jellyfin_auth_instruction)
                    else -> if (LocalDeviceType.current.isTouchDevice()) {
                        stringResource(R.string.settings_plex_auth_touch_instruction)
                    } else {
                        stringResource(R.string.settings_plex_auth_tv_instruction)
                    }
                },
                verificationUrl = plexAuth.verificationUrl,
                userCode = plexAuth.code,
                onOpenUrl = { openExternalUrl(context, plexAuth.verificationUrl) },
                onDismiss = { viewModel.cancelPlexHomeServerAuth() }
            )
        }

        val isDiscordDialogVisible by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isAuthDialogVisibleFlow.collectAsStateWithLifecycle()
        val discordAuthUrl by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.authUrlFlow.collectAsStateWithLifecycle()
        val isDiscordAuthLoading by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isAuthLoadingFlow.collectAsStateWithLifecycle()

        if (isDiscordDialogVisible && !discordAuthUrl.isNullOrBlank()) {
            DiscordActivationModal(
                authUrl = discordAuthUrl!!,
                isLoading = isDiscordAuthLoading,
                onDismiss = {
                    com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.closeAuthDialog()
                }
            )
        }

        if (uiState.showAppUpdateDialog) {
            com.arflix.tv.ui.components.AppUpdateModal(
                status = uiState.updateStatus,
                onDownload = { viewModel.downloadAppUpdate() },
                onCancelDownload = { viewModel.cancelDownloadAppUpdate() },
                onInstall = { viewModel.installAppUpdateOrRequestPermission() },
                onDismiss = { viewModel.dismissAppUpdateDialog() },
                onIgnore = { viewModel.ignoreAppUpdate() }
            )
        }

        if (uiState.showUnknownSourcesDialog) {
            UnknownSourcesModal(
                onDismiss = { viewModel.dismissAppUpdateDialog() },
                onOpenSettings = { viewModel.openUnknownSourcesSettings() }
            )
        }

        if (showUiModeWarningDialog) {
            UiModeWarningDialog(
                nextMode = nextUiMode,
                onConfirm = {
                    viewModel.setDeviceModeOverride(nextUiMode)
                    showUiModeWarningDialog = false
                },
                onDismiss = {
                    showUiModeWarningDialog = false
                }
            )
        }

        // Toast notification
        uiState.toastMessage?.let { message ->
            Toast(
                message = message.localizedText(),
                type = when (uiState.toastType) {
                    ToastType.SUCCESS -> ComponentToastType.SUCCESS
                    ToastType.ERROR -> ComponentToastType.ERROR
                    ToastType.INFO -> ComponentToastType.INFO
                },
                isVisible = true,
                onDismiss = { viewModel.dismissToast() }
            )
        }

    }
}

@Composable
internal fun ModalScrim(
    onDismiss: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    val scrimInteraction = remember { MutableInteractionSource() }
    val contentInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            // An OK held while opening a dialog must not select its first option.
            .onPreviewKeyEvent(::isRepeatedSettingsSelect)
            .clickable(
                interactionSource = scrimInteraction,
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.clickable(
                interactionSource = contentInteraction,
                indication = null,
                onClick = {}
            ),
            content = content
        )
    }
}

@Composable
private fun QualityFiltersModal(
    filters: List<QualityFilterConfig>,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (QualityFilterConfig) -> Unit,
    onToggle: (String) -> Unit,
    onDelete: (String) -> Unit,
    focusedFilterIndex: Int = -1,
    onFocusedFilterIndexChange: (Int) -> Unit = {},
    focusedActionIndex: Int = -1,
    onFocusedActionIndexChange: (Int) -> Unit = {}
) {
    val modalFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val hasFilters = filters.isNotEmpty()
    var isFooterFocused by remember(filters) { mutableStateOf(!hasFilters) }
    var selectedFooterAction by remember { mutableIntStateOf(1) } // 0 = Close, 1 = Add
    var selectedFilterIndex by remember(filters, focusedFilterIndex) {
        mutableIntStateOf(
            if (hasFilters) focusedFilterIndex.coerceIn(0, filters.lastIndex).takeIf { it >= 0 } ?: 0 else -1
        )
    }
    var selectedFilterAction by remember(filters, focusedActionIndex) {
        mutableIntStateOf(
            if (hasFilters) focusedActionIndex.coerceIn(0, 2).takeIf { it >= 0 } ?: 0 else 0
        )
    }

    LaunchedEffect(hasFilters) {
        if (!hasFilters) {
            isFooterFocused = true
            selectedFilterIndex = -1
        } else if (selectedFilterIndex !in filters.indices) {
            selectedFilterIndex = 0
        }
    }

    LaunchedEffect(selectedFilterIndex, isFooterFocused, hasFilters) {
        if (hasFilters && !isFooterFocused && selectedFilterIndex in filters.indices) {
            listState.animateScrollToItem(selectedFilterIndex)
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(rememberSettingsInputFocusModifier(modalFocusRequester, enabled = true, blocked = false))
                    .width(760.dp)
                    .heightIn(max = 760.dp)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(24.dp)
                    .focusRequester(modalFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.DirectionUp -> {
                                if (isFooterFocused) {
                                    if (hasFilters) isFooterFocused = false
                                } else if (selectedFilterIndex > 0) {
                                    selectedFilterIndex--
                                }
                                true
                            }
                            Key.DirectionDown -> {
                                if (!isFooterFocused) {
                                    if (selectedFilterIndex < filters.lastIndex) {
                                        selectedFilterIndex++
                                    } else {
                                        isFooterFocused = true
                                    }
                                }
                                true
                            }
                            Key.DirectionLeft -> {
                                if (isFooterFocused) {
                                    if (selectedFooterAction > 0) selectedFooterAction--
                                } else if (selectedFilterAction > 0) {
                                    selectedFilterAction--
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                if (isFooterFocused) {
                                    if (selectedFooterAction < 1) selectedFooterAction++
                                } else if (selectedFilterAction < 2) {
                                    selectedFilterAction++
                                }
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                if (isFooterFocused || !hasFilters) {
                                    if (selectedFooterAction == 0) onDismiss() else onAdd()
                                } else {
                                    val selectedFilter = filters.getOrNull(selectedFilterIndex)
                                    if (selectedFilter != null) {
                                        when (selectedFilterAction) {
                                            0 -> onToggle(selectedFilter.id)
                                            1 -> onEdit(selectedFilter)
                                            2 -> onDelete(selectedFilter.id)
                                        }
                                    }
                                }
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                Text(
                    text = stringResource(R.string.quality_filters),
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_quality_filters_subtitle),
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))

                if (filters.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_no_filters_yet),
                        style = ArflixTypography.body,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp)
                    ) {
                        itemsIndexed(filters, contentType = { _, _ -> "SettingsScreen.filters" }) { index, filter ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = filter.deviceName.ifBlank { stringResource(R.string.settings_unnamed_device) },
                                        style = ArflixTypography.body,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = filter.regexPattern,
                                        style = ArflixTypography.caption,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                CatalogActionChip(
                                    icon = if (filter.enabled) Icons.Default.Check else Icons.Default.VisibilityOff,
                                    isFocused = !isFooterFocused && selectedFilterIndex == index && selectedFilterAction == 0,
                                    onClick = { onToggle(filter.id) }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                CatalogActionChip(
                                    icon = Icons.Default.Edit,
                                    isFocused = !isFooterFocused && selectedFilterIndex == index && selectedFilterAction == 1,
                                    onClick = { onEdit(filter) }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                CatalogActionChip(
                                    icon = Icons.Default.Delete,
                                    isFocused = !isFooterFocused && selectedFilterIndex == index && selectedFilterAction == 2,
                                    isDestructive = true,
                                    onClick = { onDelete(filter.id) }
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsChip(
                        label = stringResource(R.string.close),
                        enabled = true,
                        onClick = onDismiss,
                        isFocused = isFooterFocused && selectedFooterAction == 0,
                        modifier = Modifier.weight(1f)
                    )
                    SettingsChip(
                        label = stringResource(R.string.settings_add_filter),
                        enabled = true,
                        onClick = onAdd,
                        isFocused = isFooterFocused && selectedFooterAction == 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isFocused: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.06f)
                    else -> Color.White.copy(alpha = 0.12f)
                }
            )
            .settingsFocusOutline(isFocused, cornerRadius = 12.dp)
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = ArflixTypography.button,
            color = when {
                !enabled -> TextSecondary
                else -> TextPrimary
            }
        )
    }
}

@Composable
private fun QualityFilterEditorModal(
    title: String,
    deviceName: String,
    regexPattern: String,
    onDeviceNameChange: (String) -> Unit,
    onRegexPatternChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    // Focus order: 0 device name, 1 regex, 2 cancel, 3 save
    var focusedIndex by remember { mutableIntStateOf(0) }
    val totalItems = 4
    val modalFocusRequester = remember { FocusRequester() }
    val deviceNameRequester = remember { FocusRequester() }
    val regexPatternRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { modalFocusRequester.requestFocus() }
    LaunchedEffect(focusedIndex) {
        when (focusedIndex) {
            0 -> deviceNameRequester.requestFocus()
            1 -> regexPatternRequester.requestFocus()
            else -> modalFocusRequester.requestFocus()
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(if (LocalDeviceType.current.isTouchDevice()) 0.92f else 1f)
                    .widthIn(max = 760.dp)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (LocalDeviceType.current.isTouchDevice()) 20.dp else 24.dp)
                    .focusRequester(modalFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionUp -> {
                                    if (focusedIndex > 0) focusedIndex--
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (focusedIndex < totalItems - 1) focusedIndex++
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (focusedIndex == 3) focusedIndex = 2
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (focusedIndex == 2) focusedIndex = 3
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    when (focusedIndex) {
                                        0 -> deviceNameRequester.requestFocus()
                                        1 -> regexPatternRequester.requestFocus()
                                        2 -> onDismiss()
                                        3 -> if (regexPattern.trim().isNotBlank()) onSave()
                                    }
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            ) {
                Text(
                    text = title,
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(12.dp))
                androidx.compose.material3.TextField(
                    value = deviceName,
                    onValueChange = onDeviceNameChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_label_device_preset_name)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(deviceNameRequester)
                        .onFocusChanged {
                            if (it.hasFocus) focusedIndex = 0
                        }
                )
                Spacer(modifier = Modifier.height(12.dp))
                androidx.compose.material3.TextField(
                    value = regexPattern,
                    onValueChange = onRegexPatternChange,
                    singleLine = false,
                    minLines = 3,
                    label = { Text(stringResource(R.string.settings_label_regex_pattern)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(regexPatternRequester)
                        .onFocusChanged {
                            if (it.hasFocus) focusedIndex = 1
                        }
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsChip(
                        label = stringResource(R.string.cancel),
                        enabled = true,
                        onClick = onDismiss,
                        isFocused = focusedIndex == 2,
                        modifier = Modifier.weight(1f)
                    )
                    SettingsChip(
                        label = stringResource(R.string.save),
                        enabled = regexPattern.trim().isNotBlank(),
                        onClick = onSave,
                        isFocused = focusedIndex == 3,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TraktActivationModal(
    verificationUrl: String,
    userCode: String,
    onDismiss: () -> Unit,
    title: String? = null,
    instruction: String? = null,
    onOpenUrl: (() -> Unit)? = null,
    openUrlLabel: String? = null,
    showCopyCode: Boolean = true,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    qrData: String? = null,
    expiresAtMillis: Long? = null,
    outcome: TraktAuthOutcome? = null,
    onRetry: (() -> Unit)? = null
) {
    val resolvedTitle = title ?: stringResource(R.string.settings_connect_trakt)
    val resolvedInstruction = instruction ?: stringResource(R.string.settings_trakt_instruction, verificationUrl)
    val resolvedOpenUrlLabel = openUrlLabel ?: stringResource(R.string.settings_open_auth_page)
    val accentColor = resolveAccentColor(fallback = Pink)
    val accentContentColor = contrastingContentColor(accentColor)
    val focusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }
    val cancelFocusRequester = remember { FocusRequester() }
    val hasSecondaryAction = !secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val qrContainerSize = if (isMobile) 0.dp else 224.dp
    val qrBitmapSizePx = if (isMobile) 0 else 512
    // Services that can embed the user code in the QR payload pass it via [qrData]; everyone
    // else keeps scanning the bare verification URL.
    val qrPayload = qrData?.takeIf { it.isNotBlank() } ?: verificationUrl
    val clipboardManager = LocalClipboardManager.current
    // Only callers that know when their code dies pass [expiresAtMillis]. Without it neither the
    // countdown nor the progress bar is drawn, so the Plex dialog looks as before.
    val totalMillis = remember(expiresAtMillis) {
        expiresAtMillis?.let { (it - System.currentTimeMillis()).coerceAtLeast(1L) }
    }
    var remainingMillis by remember(expiresAtMillis) {
        mutableLongStateOf(totalMillis ?: 0L)
    }

    if (expiresAtMillis != null) {
        LaunchedEffect(expiresAtMillis) {
            while (true) {
                remainingMillis = (expiresAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
                if (remainingMillis <= 0L) break
                kotlinx.coroutines.delay(1_000L)
            }
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        // Dialog content has its own composition. Request focus only after its targets attach.
        LaunchedEffect(userCode, outcome, hasSecondaryAction) {
            if (outcome == TraktAuthOutcome.EXPIRED) {
                retryFocusRequester.requestFocus()
            } else if (hasSecondaryAction && !isMobile) {
                cancelFocusRequester.requestFocus()
            } else {
                focusRequester.requestFocus()
            }
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (isMobile) Modifier.fillMaxWidth(0.92f).widthIn(max = 520.dp)
                        else Modifier.width(560.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .padding(if (isMobile) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                // The expired panel has its own buttons; swallowing OK here
                                // would dismiss the dialog instead of retrying.
                                if (outcome == TraktAuthOutcome.EXPIRED || hasSecondaryAction) {
                                    false
                                } else {
                                    onDismiss()
                                    true
                                }
                            }
                            else -> false
                        }
                    }
            ) {
                Text(
                    text = resolvedTitle,
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                if (outcome == null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = resolvedInstruction,
                        style = ArflixTypography.body,
                        color = TextSecondary
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))

                if (outcome != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        val isConnected = outcome == TraktAuthOutcome.CONNECTED
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    if (isConnected) {
                                        AccentGreen // Green checkmark
                                    } else {
                                        Color.White.copy(alpha = 0.08f)
                                    },
                                    RoundedCornerShape(percent = 50)
                                )
                                .then(
                                    if (isConnected) {
                                        Modifier
                                    } else {
                                        Modifier.border(
                                            1.dp,
                                            TextPrimary.copy(alpha = 0.24f),
                                            RoundedCornerShape(percent = 50)
                                        )
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isConnected) {
                                    Icons.Default.Check
                                } else {
                                    Icons.Default.Schedule
                                },
                                contentDescription = null,
                                tint = if (isConnected) {
                                    BackgroundElevated
                                } else {
                                    TextPrimary.copy(alpha = 0.70f)
                                },
                                modifier = Modifier.size(if (isConnected) 26.dp else 24.dp)
                            )
                        }
                        Text(
                            text = stringResource(
                                if (isConnected) {
                                    R.string.settings_trakt_connected
                                } else {
                                    R.string.settings_trakt_code_expired
                                }
                            ),
                            style = ArflixTypography.sectionTitle,
                            color = TextPrimary
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        if (!isMobile && qrPayload.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(qrContainerSize)
                                    .background(Color.White, RoundedCornerShape(16.dp))
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                QrCodeImage(
                                    data = qrPayload,
                                    sizePx = qrBitmapSizePx,
                                    modifier = Modifier.fillMaxSize(),
                                    foreground = android.graphics.Color.BLACK,
                                    background = android.graphics.Color.WHITE
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = userCode,
                                style = ArflixTypography.heroTitle.copy(fontSize = 42.sp),
                                color = accentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_waiting_for_authorization),
                                    style = ArflixTypography.caption,
                                    color = TextSecondary.copy(alpha = 0.78f),
                                    modifier = Modifier.weight(1f)
                                )
                                if (totalMillis != null) {
                                    val remainingSeconds = remainingMillis / 1000L
                                    Text(
                                        text = "%d:%02d".format(
                                            remainingSeconds / 60,
                                            remainingSeconds % 60
                                        ),
                                        style = ArflixTypography.caption.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = TextSecondary.copy(alpha = 0.78f)
                                    )
                                }
                            }
                            if (totalMillis != null) {
                                Spacer(modifier = Modifier.height(12.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .background(
                                            Color.White.copy(alpha = 0.20f),
                                            RoundedCornerShape(percent = 50)
                                        )
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(
                                                (remainingMillis.toFloat() / totalMillis.toFloat())
                                                    .coerceIn(0f, 1f)
                                            )
                                            .fillMaxHeight()
                                            .background(accentColor, RoundedCornerShape(percent = 50))
                                    )
                                }
                            }
                        }
                    }
                }

                if (outcome == TraktAuthOutcome.CONNECTED) {
                    // Nothing to do here: the dialog closes itself in two seconds.
                    return@Column
                }

                Spacer(modifier = Modifier.height(28.dp))

                if (outcome == TraktAuthOutcome.EXPIRED) {
                    if (isMobile) {
                        ActivationDialogButton(
                            label = stringResource(R.string.retry),
                            isPrimary = true,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = true,
                            focusRequester = retryFocusRequester,
                            onClick = { onRetry?.invoke() }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        ActivationDialogButton(
                            label = stringResource(R.string.cancel),
                            isPrimary = false,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = true,
                            focusRequester = null,
                            onClick = onDismiss
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ActivationDialogButton(
                                label = stringResource(R.string.retry),
                                isPrimary = true,
                                accentColor = accentColor,
                                accentContentColor = accentContentColor,
                                fillWidth = false,
                                focusRequester = retryFocusRequester,
                                onClick = { onRetry?.invoke() }
                            )
                            ActivationDialogButton(
                                label = stringResource(R.string.cancel),
                                isPrimary = false,
                                accentColor = accentColor,
                                accentContentColor = accentContentColor,
                                fillWidth = false,
                                focusRequester = null,
                                onClick = onDismiss
                            )
                        }
                    }
                    return@Column
                }

                if (isMobile && onOpenUrl != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accentColor, RoundedCornerShape(12.dp))
                            .clickable { onOpenUrl() }
                            .padding(vertical = 13.dp, horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = resolvedOpenUrlLabel,
                            style = ArflixTypography.button,
                            color = accentContentColor
                        )
                    }

                    if (showCopyCode) {
                        Spacer(modifier = Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                                .clickable { clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(userCode)) }
                                .padding(vertical = 12.dp, horizontal = 18.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.settings_copy_code),
                                style = ArflixTypography.button,
                                color = Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }

                if (isMobile && !secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .clickable { onSecondaryAction() }
                            .padding(vertical = 12.dp, horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = secondaryActionLabel,
                            style = ArflixTypography.button,
                            color = Color.White
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (!isMobile && !secondaryActionLabel.isNullOrBlank() && onSecondaryAction != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ActivationDialogButton(
                            label = stringResource(R.string.cancel),
                            isPrimary = true,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = false,
                            focusRequester = cancelFocusRequester,
                            onClick = onDismiss
                        )
                        ActivationDialogButton(
                            label = secondaryActionLabel,
                            isPrimary = false,
                            accentColor = accentColor,
                            accentContentColor = accentContentColor,
                            fillWidth = false,
                            focusRequester = null,
                            onClick = onSecondaryAction
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .background(
                                if (isMobile && onOpenUrl != null) Color.White.copy(alpha = 0.08f) else accentColor,
                                RoundedCornerShape(12.dp)
                            )
                            .then(if (isMobile && onOpenUrl != null) Modifier.fillMaxWidth() else Modifier)
                            .clickable { onDismiss() }
                            .padding(vertical = 12.dp, horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            style = ArflixTypography.button,
                            color = if (isMobile && onOpenUrl != null) TextPrimary else accentContentColor
                        )
                    }
                }
            }
        }
    }
}

/**
 * A button for the activation dialog's expired panel. It draws its own focus ring because the
 * dialog stops handling the OK key once two buttons compete for it, so the remote user has to see
 * which one is selected.
 */
@Composable
private fun ActivationDialogButton(
    label: String,
    isPrimary: Boolean,
    accentColor: Color,
    accentContentColor: Color,
    fillWidth: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
            .then(
                if (isFocused) {
                    Modifier.border(3.dp, Color.White, RoundedCornerShape(16.dp))
                } else {
                    Modifier
                }
            )
            .padding(3.dp)
    ) {
        Box(
            modifier = Modifier
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .background(
                    if (isPrimary) accentColor else Color.White.copy(alpha = 0.08f),
                    RoundedCornerShape(12.dp)
                )
                .then(
                    if (isPrimary) {
                        Modifier
                    } else {
                        Modifier.border(
                            1.dp,
                            Color.White.copy(alpha = 0.14f),
                            RoundedCornerShape(12.dp)
                        )
                    }
                )
                .then(
                    if (focusRequester != null) {
                        Modifier.focusRequester(focusRequester)
                    } else {
                        Modifier
                    }
                )
                .onFocusChanged { isFocused = it.isFocused }
                .clickable { onClick() }
                .padding(vertical = 12.dp, horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = ArflixTypography.button,
                color = if (isPrimary) accentContentColor else TextPrimary
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MdbListConnectDialog(
    connecting: Boolean,
    onConnect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var apiKey by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
        title = { Text(stringResource(R.string.mdblist_connect_title)) },
        text = {
            Column {
                androidx.compose.material3.TextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    singleLine = true,
                    enabled = !connecting,
                    label = { Text(stringResource(R.string.mdblist_key_hint)) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.mdblist_key_help),
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                // On a TV, on demand: or paste the key on the phone.
                Spacer(modifier = Modifier.height(12.dp))
                PhoneInputOnDemand(
                    title = stringResource(R.string.mdblist_connect_title),
                    fields = listOf(PhoneInputServer.Field(stringResource(R.string.mdblist_key_hint), apiKey, secret = true)),
                    onValues = { values -> values.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let { apiKey = it } },
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { if (apiKey.isNotBlank()) onConnect(apiKey) },
                enabled = !connecting && apiKey.isNotBlank()
            ) { Text(stringResource(R.string.connect)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscordActivationModal(
    authUrl: String,
    isLoading: Boolean,
    onDismiss: () -> Unit
) {
    val accentColor = Color(0xFF5865F2) // Discord Blurple
    val focusRequester = remember { FocusRequester() }
    val qrContainerSize = 190.dp
    val qrBitmapSizePx = 512

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    BackHandler {
        onDismiss()
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        ModalScrim(onDismiss = onDismiss) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            else -> false
                        }
                    }
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .width(580.dp)
                        .background(BackgroundElevated, RoundedCornerShape(16.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { /* consume tap events to prevent scrim dismissal */ }
                        }
                        .padding(28.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(accentColor.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_discord),
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.discord_connect_title),
                                style = ArflixTypography.sectionTitle,
                                color = TextPrimary
                            )
                            Text(
                                text = stringResource(R.string.discord_rpc_subtitle),
                                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                color = TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.discord_qr_explanation),
                        style = ArflixTypography.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(22.dp))

                    // TV QR Code & Instructions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        if (authUrl.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(qrContainerSize)
                                    .background(Color.White, RoundedCornerShape(16.dp))
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                QrCodeImage(
                                    data = authUrl,
                                    sizePx = qrBitmapSizePx,
                                    modifier = Modifier.fillMaxSize(),
                                    foreground = android.graphics.Color.BLACK,
                                    background = android.graphics.Color.WHITE
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (isLoading) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LoadingIndicator(size = 20.dp, color = accentColor)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = stringResource(R.string.discord_connecting),
                                        style = ArflixTypography.body,
                                        color = TextPrimary
                                    )
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LoadingIndicator(size = 18.dp, color = accentColor)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.discord_waiting_approval),
                                        style = ArflixTypography.caption,
                                        color = TextSecondary.copy(alpha = 0.85f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                Text(
                                    text = stringResource(R.string.discord_qr_instructions),
                                    style = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 18.sp),
                                    color = TextSecondary.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MobileSettingsLayout(
    page: String,
    onNavigate: (String) -> Unit,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    stremioAddons: List<com.arflix.tv.data.model.Addon>,
    onSwitchProfile: () -> Unit,
    openContentLanguagePicker: () -> Unit,
    openSubtitlePicker: () -> Unit,
    openSecondarySubtitlePicker: () -> Unit = {},
    openAudioLanguagePicker: () -> Unit,
    openSecondaryAudioPicker: () -> Unit,
    openDnsProviderPicker: () -> Unit,
    openUiModeWarningDialog: () -> Unit,
    openQualityFiltersModal: () -> Unit,
    onSubtitleAiModelClick: () -> Unit,
    onSubtitleAiApiKeyClick: () -> Unit,
    onSubtitleAiQrClick: () -> Unit,
    onAddIptvClick: () -> Unit,
    onConfigureStalkerClick: () -> Unit = {},
    onEditIptvClick: (Int) -> Unit,
    onAddStalkerPortal: () -> Unit = {},
    onEditStalkerPortal: (StalkerPortalEntry) -> Unit = {},
    onAddCatalogClick: () -> Unit,
    onImportCatalogPackClick: () -> Unit,
    onRenameCatalogClick: (CatalogConfig) -> Unit,
    onDeleteCatalogClick: (CatalogConfig) -> Unit,
    onConnectHomeServerClick: () -> Unit,
    onConnectPlexHomeServerClick: () -> Unit,
    onAddCustomAddonClick: () -> Unit,
    onBrowseCommunityAddonsClick: () -> Unit,
    openCustomUserAgentDialog: () -> Unit = {},
    openCustomPosterDialog: () -> Unit = {},
    onNavigateToTelegram: () -> Unit = {},
    onDisconnectCloud: () -> Unit = {},
    onDisconnectTrakt: () -> Unit = {}
) {
    // Every phone sub-page is opened from the main list and goes back to it. The
    // categories list is the one exception: it is opened from the TV sources page,
    // so sending Back to the main list skips a level and loses the page the user
    // was actually on.
    val backTarget = if (page == "IPTV_CATEGORIES") "TV" else "MAIN"
    val progressAnimatable = remember { Animatable(0f) }
    val exitOffsetAnimatable = remember { Animatable(0f) }
    val exitAlphaAnimatable = remember { Animatable(1f) }
    var isPredictiveBackActive by remember { mutableStateOf(false) }
    var isPredictiveBackCommitted by remember { mutableStateOf(false) }
    var swipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }

    val targetX = screenWidthPx

    PredictiveBackHandler(enabled = page != "MAIN") { progressFlow ->
        try {
            isPredictiveBackActive = true
            isPredictiveBackCommitted = false
            progressFlow.collect { backEvent ->
                swipeEdge = backEvent.swipeEdge
                progressAnimatable.snapTo(backEvent.progress)
            }
            // User completed back gesture (committed).
            // Smoothly glide off-screen to the right and fade out BEFORE calling onNavigate(backTarget),
            // so the card never snaps back to full size / sticks to the screen!
            coroutineScope {
                launch {
                    exitOffsetAnimatable.animateTo(
                        targetValue = targetX,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    exitAlphaAnimatable.animateTo(
                        targetValue = 0f,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                }
                launch {
                    progressAnimatable.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                }
            }
            isPredictiveBackCommitted = true
            onNavigate(backTarget)
        } catch (e: CancellationException) {
            // User cancelled gesture by dragging back to screen edge.
            // Run spring reset inside NonCancellable so coroutine cancellation does not abort it.
            withContext(NonCancellable) {
                try {
                    progressAnimatable.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                } finally {
                    isPredictiveBackActive = false
                    isPredictiveBackCommitted = false
                    exitOffsetAnimatable.snapTo(0f)
                    exitAlphaAnimatable.snapTo(1f)
                }
            }
        } finally {
            isPredictiveBackActive = false
            progressAnimatable.snapTo(0f)
            if (!isPredictiveBackCommitted) {
                exitOffsetAnimatable.snapTo(0f)
                exitAlphaAnimatable.snapTo(1f)
            }
        }
    }

    val backProgress = progressAnimatable.value
    val subPageScale = 1f - (backProgress * 0.10f)
    val cornerRadius = (backProgress * 28).dp
    val direction = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
    val maxShiftDp = 8.dp
    val subPageXOffset = maxShiftDp * (direction * backProgress)

    var lastSubPage by remember { mutableStateOf(if (page != "MAIN") page else "") }
    val displayedSubPage = if (page != "MAIN") page else lastSubPage
    LaunchedEffect(page) {
        if (page != "MAIN") {
            lastSubPage = page
            isPredictiveBackActive = false
            isPredictiveBackCommitted = false
            progressAnimatable.snapTo(0f)
            exitOffsetAnimatable.snapTo(0f)
            exitAlphaAnimatable.snapTo(1f)
        } else {
            isPredictiveBackActive = false
            progressAnimatable.snapTo(0f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (page != "MAIN" && isPredictiveBackActive && backProgress > 0f) {
                        val bgScale = 0.95f + (backProgress * 0.05f)
                        scaleX = bgScale
                        scaleY = bgScale
                        alpha = 0.7f + (backProgress * 0.3f)
                    }
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings),
                    style = ArflixTypography.heroTitle.copy(fontSize = 28.sp, fontWeight = FontWeight.Bold),
                    color = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (uiState.isLoggedIn) {
                    Text(
                        text = stringResource(R.string.log_out),
                        style = ArflixTypography.button,
                        color = Pink,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .widthIn(min = 72.dp)
                            .clickable { onDisconnectCloud() }
                            .padding(horizontal = 12.dp, vertical = 14.dp)
                    )
                }
            }
            MobileSettingsMainPage(
                uiState = uiState,
                viewModel = viewModel,
                onNavigate = onNavigate,
                openContentLanguagePicker = openContentLanguagePicker,
                openSubtitlePicker = openSubtitlePicker,
                openSecondarySubtitlePicker = openSecondarySubtitlePicker,
                openAudioLanguagePicker = openAudioLanguagePicker,
                openSecondaryAudioPicker = openSecondaryAudioPicker,
                onSwitchProfile = onSwitchProfile,
                onNavigateToTelegram = onNavigateToTelegram
            )
        }

        if (page != "MAIN" && isPredictiveBackActive && backProgress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f * (1f - backProgress)))
            )
        }

        AnimatedVisibility(
            visible = page != "MAIN",
            enter = fadeIn(tween(200)) + slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it },
            exit = if (isPredictiveBackCommitted) {
                ExitTransition.None
            } else {
                fadeOut(tween(250, easing = FastOutSlowInEasing)) + slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it }
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (page == "MAIN" && isPredictiveBackCommitted) {
                            alpha = 0f
                            translationX = targetX
                        } else if (isPredictiveBackActive) {
                            scaleX = subPageScale
                            scaleY = subPageScale
                            translationX = subPageXOffset.toPx() + exitOffsetAnimatable.value
                            alpha = exitAlphaAnimatable.value
                            shape = RoundedCornerShape(cornerRadius)
                            clip = cornerRadius > 0.dp
                            shadowElevation = (backProgress * 16).dp.toPx()
                        }
                    }
                    .background(appBackgroundDark())
                    // The main settings list stays composed underneath this page,
                    // and an opaque background hides it without stopping a touch.
                    // A tap that lands anywhere this page has no control - the gap
                    // under a heading, the space beside a row, the empty area below
                    // a short list - therefore reached whatever sat at the same
                    // spot in the list below, which starts with the app language
                    // row. Opening a sub-page and tapping just under its heading
                    // opened the language picker. Swallow what no child of this
                    // page took; children are hit first, so nothing here loses a
                    // tap it would otherwise have received.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 8.dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.material3.IconButton(onClick = { onNavigate(backTarget) }, modifier = Modifier.size(48.dp)) { Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                        tint = TextPrimary,
                        modifier = Modifier.size(24.dp)
                    ) }
                    Text(
                        text = mobileCategoryTitle(displayedSubPage),
                        style = ArflixTypography.heroTitle.copy(fontSize = 20.sp),
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
                MobileSettingsSubPage(
                    page = displayedSubPage,
                    onNavigate = onNavigate,
                    uiState = uiState,
                    viewModel = viewModel,
                    stremioAddons = stremioAddons,
                    onSwitchProfile = onSwitchProfile,
                    openDnsProviderPicker = openDnsProviderPicker,
                    openUiModeWarningDialog = openUiModeWarningDialog,
                    openQualityFiltersModal = openQualityFiltersModal,
                    onSubtitleAiModelClick = onSubtitleAiModelClick,
                    onSubtitleAiApiKeyClick = onSubtitleAiApiKeyClick,
                    onSubtitleAiQrClick = onSubtitleAiQrClick,
                    onAddIptvClick = onAddIptvClick,
                    onConfigureStalkerClick = onConfigureStalkerClick,
                    onEditIptvClick = onEditIptvClick,
                    onAddStalkerPortal = onAddStalkerPortal,
                    onEditStalkerPortal = onEditStalkerPortal,
                    onAddCatalogClick = onAddCatalogClick,
                    onImportCatalogPackClick = onImportCatalogPackClick,
                    onRenameCatalogClick = onRenameCatalogClick,
                    onDeleteCatalogClick = onDeleteCatalogClick,
                    onConnectHomeServerClick = onConnectHomeServerClick,
                    onConnectPlexHomeServerClick = onConnectPlexHomeServerClick,
                    onAddCustomAddonClick = onAddCustomAddonClick,
                    onBrowseCommunityAddonsClick = onBrowseCommunityAddonsClick,
                    openCustomUserAgentDialog = openCustomUserAgentDialog,
                    openCustomPosterDialog = openCustomPosterDialog,
                    onConnectTrakt = { viewModel.startTraktAuth() },
                    onCancelTrakt = { viewModel.cancelTraktAuth() },
                    onDisconnectTrakt = onDisconnectTrakt,
                    onConnectMdbList = { viewModel.startMdbListAuth() },
                    onCancelMdbList = { viewModel.cancelMdbListAuth() },
                    onDisconnectMdbList = { viewModel.disconnectMdbList() },
                    onConnectSimkl = { viewModel.startSimklAuth() },
                    onCancelSimkl = { viewModel.cancelSimklAuth() },
                    onDisconnectSimkl = { viewModel.disconnectSimkl() }
                )
            }
        }
    }
}

/**
 * Maps a stable mobile-settings page navigation key (kept in English so the
 * `when (page)` routing stays stable) to its localized display title.
 */
@Composable
private fun mobileCategoryTitle(page: String): String = when (page) {
    "Stream Integrations" -> stringResource(R.string.settings_stream_integrations)
    "Playback & Controls" -> stringResource(R.string.settings_cat_playback_controls)
    "Audio & Subtitles" -> stringResource(R.string.settings_cat_audio_subtitles)
    "Appearance" -> stringResource(R.string.interface_label)
    "News" -> stringResource(R.string.nav_news)
    "Music" -> stringResource(R.string.nav_music)
    "Addons" -> stringResource(R.string.addons)
    "Plugins & Extensions" -> stringResource(R.string.settings_cat_plugins_extensions)
    "Catalogs" -> stringResource(R.string.catalogs)
    "Assistant" -> stringResource(R.string.assistant_title)
    "TV" -> stringResource(R.string.iptv)
    "Home Server" -> stringResource(R.string.settings_home_server)
    "Tracking Integrations" -> stringResource(R.string.settings_tracking_integrations)
    "Privacy & Data" -> stringResource(R.string.settings_privacy_data_title)
    "Cloud Sync & Account" -> stringResource(R.string.settings_cloud_account_sub_title)
    "IPTV_CATEGORIES" -> stringResource(R.string.settings_iptv_categories)
    "Device" -> stringResource(R.string.device_section)
    else -> page
}


@Composable
private fun MobileSettingsMainPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onNavigate: (String) -> Unit,
    openContentLanguagePicker: () -> Unit,
    openSubtitlePicker: () -> Unit,
    openSecondarySubtitlePicker: () -> Unit = {},
    openAudioLanguagePicker: () -> Unit,
    openSecondaryAudioPicker: () -> Unit,
    onSwitchProfile: () -> Unit,
    onNavigateToTelegram: () -> Unit = {}
) {
    val context = LocalContext.current
    var showAssistant by remember { mutableStateOf(false) }
    if (showAssistant) {
        AssistantDialog { showAssistant = false }
    }
    var showCredits by remember { mutableStateOf(false) }
    if (showCredits) {
        com.arflix.tv.ui.components.AboutCreditsDialog { showCredits = false }
    }
    androidx.compose.foundation.lazy.LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 8.dp,
            bottom = 16.dp + LocalBottomBarInset.current
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item(contentType = "SettingsScreen.item") {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_languages)) {
                MobileSettingsRow(
                    icon = Icons.Default.Language,
                    title = stringResource(R.string.app_language),
                    value = TMDB_LANGUAGES.firstOrNull { it.first == uiState.contentLanguage }?.second ?: uiState.contentLanguage,
                    isToggle = false,
                    isFocused = false,
                    onClick = openContentLanguagePicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.VolumeUp,
                    title = stringResource(R.string.default_audio),
                    value = uiState.defaultAudioLanguage,
                    isToggle = false,
                    isFocused = false,
                    onClick = openAudioLanguagePicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.VolumeUp,
                    title = stringResource(R.string.secondary_audio),
                    value = uiState.secondaryAudioLanguage,
                    isToggle = false,
                    isFocused = false,
                    onClick = openSecondaryAudioPicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.Subtitles,
                    title = stringResource(R.string.default_subtitle),
                    value = uiState.defaultSubtitle,
                    isToggle = false,
                    isFocused = false,
                    onClick = openSubtitlePicker
                )
                MobileSettingsRow(
                    icon = Icons.Default.Subtitles,
                    title = stringResource(R.string.secondary_subtitle),
                    value = uiState.secondarySubtitle,
                    isToggle = false,
                    isFocused = false,
                    showDivider = false,
                    onClick = openSecondarySubtitlePicker
                )
            }
        }

        item(contentType = "SettingsScreen.item2") {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_categories)) {
                val categories = buildList {
                    add("Stream Integrations" to Icons.Default.Tune)
                    add("Playback & Controls" to Icons.Default.PlayArrow)
                    add("Audio & Subtitles" to Icons.Default.Speaker)
                    add("Appearance" to Icons.Default.Palette)
                    if (!uiState.isKidsProfile) add("News" to Icons.Default.Newspaper)
                    if (!uiState.isKidsProfile) add("Music" to Icons.Default.LibraryMusic)
                    add("Addons" to Icons.Default.Extension)
                    if (BuildConfig.FEATURE_PLUGINS_ENABLED) {
                        add("Plugins & Extensions" to Icons.Default.Apps)
                    }
                    add("Catalogs" to Icons.Default.Widgets)
                    if (ASSISTANT_AVAILABLE && !uiState.isKidsProfile) add("Assistant" to Icons.Default.AutoAwesome)
                    add("TV" to Icons.Default.LiveTv)
                    add("Home Server" to Icons.Default.Cloud)
                    add("Device" to Icons.Default.Memory)
                }
                categories.forEachIndexed { index, (name, icon) ->
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { if (name == "Assistant") showAssistant = true else onNavigate(name) }
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(imageVector = icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(text = mobileCategoryTitle(name), style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, modifier = Modifier.weight(1f))
                            Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(20.dp))
                        }
                        if (index < categories.lastIndex) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
        }

        item(contentType = "SettingsScreen.item3") {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_user_account)) {
                MobileSettingsRow(
                    icon = Icons.Default.Person,
                    title = stringResource(R.string.cloud_account),
                    subtitle = if (uiState.isLoggedIn) (uiState.accountEmail ?: "") else stringResource(R.string.settings_cloud_account_sub_desc),
                    value = "",
                    isFocused = false,
                    onClick = { onNavigate("Cloud Sync & Account") }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Movie,
                    title = stringResource(R.string.settings_tracking_integrations),
                    value = when {
                        uiState.isTraktAuthenticated -> "Trakt"
                        uiState.isMdbListConnected -> "MDBList"
                        uiState.isSimklConnected -> "Simkl"
                        uiState.isWeTrakrConnected -> "WeTrakr"
                        else -> ""
                    },
                    isFocused = false,
                    onClick = { onNavigate("Tracking Integrations") }
                )
                MobileSettingsRow(
                    iconRes = R.drawable.ic_telegram,
                    title = "Telegram",
                    subtitle = when {
                        uiState.isTelegramConnected && !uiState.telegramUserName.isNullOrBlank() ->
                            stringResource(R.string.settings_connected_as, uiState.telegramUserName.orEmpty())
                        uiState.isTelegramConnected ->
                            stringResource(R.string.connected)
                        else -> ""
                    },
                    value = if (uiState.isTelegramConnected) stringResource(R.string.connected) else stringResource(R.string.connect),
                    isExternalLink = false,
                    isFocused = false,
                    onClick = { onNavigate("Telegram") }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Dns,
                    title = stringResource(R.string.usenet_title),
                    subtitle = stringResource(R.string.usenet_settings_desc),
                    value = "",
                    isFocused = false,
                    onClick = { onNavigate("Usenet") }
                )
                val isDiscordLoggedIn by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isLoggedInFlow.collectAsStateWithLifecycle(initialValue = false)
                val discordUsername by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.usernameFlow.collectAsStateWithLifecycle(initialValue = null)
                val isDiscordSupported = com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isSupported
                val context = LocalContext.current
                MobileSettingsRow(
                    iconRes = R.drawable.ic_discord,
                    title = "Discord RPC",
                    subtitle = when {
                        !isDiscordSupported -> stringResource(R.string.discord_not_included_in_build)
                        isDiscordLoggedIn && !discordUsername.isNullOrBlank() -> stringResource(R.string.settings_connected_as, discordUsername.orEmpty())
                        else -> ""
                    },
                    value = when {
                        !isDiscordSupported -> stringResource(R.string.unavailable)
                        isDiscordLoggedIn -> stringResource(R.string.settings_disconnect)
                        else -> stringResource(R.string.connect)
                    },
                    enabled = isDiscordSupported,
                    isFocused = false,
                    onClick = {
                        if (isDiscordLoggedIn) {
                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.logout()
                        } else {
                            com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.login(context)
                        }
                    }
                )
                MobileSettingsRow(
                    icon = Icons.Default.SystemUpdate,
                    title = stringResource(R.string.app_version),
                    subtitle = "V${BuildConfig.VERSION_NAME}",
                    value = if (uiState.updateStatus is com.arflix.tv.updater.UpdateStatus.UpdateAvailable) stringResource(R.string.settings_update_available) else stringResource(R.string.settings_check_updates),
                    isFocused = false,
                    onClick = { viewModel.checkForAppUpdates(force = true, showNoUpdateFeedback = true) }
                )
                MobileSettingsRow(
                    icon = Icons.Default.SystemUpdate,
                    title = stringResource(R.string.settings_quiet_update_notifications),
                    subtitle = stringResource(R.string.settings_quiet_update_notifications_desc),
                    value = stringResource(if (uiState.quietUpdateNotifications) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { viewModel.setQuietUpdateNotifications(!uiState.quietUpdateNotifications) }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Security,
                    title = stringResource(R.string.settings_privacy_data_title),
                    subtitle = stringResource(R.string.settings_privacy_data_sub_desc),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = { onNavigate("Privacy & Data") }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Link,
                    title = stringResource(R.string.about_credits),
                    subtitle = stringResource(R.string.about_credits_description),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = { showCredits = true }
                )
            }
        }
    }
}

@Composable
private fun MobileSettingsSubPage(
    page: String,
    onNavigate: (String) -> Unit,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    stremioAddons: List<com.arflix.tv.data.model.Addon>,
    openDnsProviderPicker: () -> Unit,
    openUiModeWarningDialog: () -> Unit,
    openQualityFiltersModal: () -> Unit,
    onSubtitleAiModelClick: () -> Unit,
    onSubtitleAiApiKeyClick: () -> Unit,
    onSubtitleAiQrClick: () -> Unit,
    onAddIptvClick: () -> Unit,
    onConfigureStalkerClick: () -> Unit = {},
    onEditIptvClick: (Int) -> Unit,
    onAddStalkerPortal: () -> Unit = {},
    onEditStalkerPortal: (StalkerPortalEntry) -> Unit = {},
    onAddCatalogClick: () -> Unit,
    onImportCatalogPackClick: () -> Unit,
    onRenameCatalogClick: (CatalogConfig) -> Unit,
    onDeleteCatalogClick: (CatalogConfig) -> Unit,
    onConnectHomeServerClick: () -> Unit,
    onConnectPlexHomeServerClick: () -> Unit,
    onAddCustomAddonClick: () -> Unit,
    onBrowseCommunityAddonsClick: () -> Unit,
    openCustomUserAgentDialog: () -> Unit = {},
    openCustomPosterDialog: () -> Unit = {},
    // Tracking integrations
    onConnectTrakt: () -> Unit = {},
    onCancelTrakt: () -> Unit = {},
    onDisconnectTrakt: () -> Unit = {},
    onConnectMdbList: () -> Unit = {},
    onCancelMdbList: () -> Unit = {},
    onDisconnectMdbList: () -> Unit = {},
    onConnectSimkl: () -> Unit = {},
    onCancelSimkl: () -> Unit = {},
    onDisconnectSimkl: () -> Unit = {},
    onSwitchProfile: () -> Unit = {}
) {

    val scrollState = rememberScrollState()
    LaunchedEffect(page) {
        scrollState.scrollTo(0)
    }
    var showStalkerRename by remember { mutableStateOf(false) }
    var stalkerRenameId by remember { mutableStateOf("") }
    var stalkerRenameName by remember { mutableStateOf("") }

    // The categories page is caught before the shared scrolling column and gets the full height
    // to itself. Press-and-hold reordering needs a list that scrolls itself while a row is held
    // against an edge, and that is impossible inside a page that is already scrolling. Every other
    // sub-page carries on unchanged below; the back arrow and the title live in the caller.
    if (page == "IPTV_CATEGORIES") {
        val categoriesPlaylistId = uiState.iptvSelectedPlaylistId.orEmpty()
        IptvCategoriesSettings(
            playlistId = categoriesPlaylistId,
            availableGroups = uiState.iptvAvailableGroups,
            hiddenGroups = uiState.iptvHiddenGroups,
            groupOrder = uiState.iptvGroupOrder,
            focusedIndex = -1,
            focusedActionIndex = 0,
            onToggleHidden = { viewModel.toggleIptvHiddenGroup(categoriesPlaylistId, it) },
            onReset = { viewModel.resetIptvGroupOrder(categoriesPlaylistId) },
            onBulkToggle = { visible -> viewModel.setAllIptvGroupsVisible(categoriesPlaylistId, visible) },
            onMoveUp = { viewModel.moveIptvGroupUp(categoriesPlaylistId, it) },
            onMoveDown = { viewModel.moveIptvGroupDown(categoriesPlaylistId, it) },
            showCategoryTabs = uiState.iptvSelectedHasCatalogTabs,
            selectedTab = uiState.iptvCategoryTab,
            onSelectTab = { tab -> viewModel.setIptvCategoryTab(tab) },
            catalogCategories = when (uiState.iptvCategoryTab.catalogKind()) {
                StalkerCatalogKind.MOVIES -> uiState.iptvStalkerVodCategories
                StalkerCatalogKind.SERIES -> uiState.iptvStalkerSeriesCategories
                null -> emptyList()
            },
            hiddenCatalogCategories = when (uiState.iptvCategoryTab.catalogKind()) {
                StalkerCatalogKind.MOVIES -> uiState.iptvHiddenVodCategories
                StalkerCatalogKind.SERIES -> uiState.iptvHiddenSeriesCategories
                null -> emptyList()
            },
            isCatalogLoading = uiState.isIptvStalkerCategoriesLoading,
            isCatalogLoaded = uiState.iptvStalkerCategoriesLoaded,
            onToggleCatalogCategory = { categoryId ->
                uiState.iptvCategoryTab.catalogKind()?.let { kind ->
                    viewModel.toggleIptvHiddenStalkerCategory(kind, categoriesPlaylistId, categoryId)
                }
            },
            onBulkToggleCatalogCategories = { visible ->
                uiState.iptvCategoryTab.catalogKind()?.let { kind ->
                    viewModel.setAllIptvStalkerCategoriesVisible(kind, categoriesPlaylistId, visible)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 0.dp)
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        when (page) {
            "Stream Integrations" -> {
                StreamIntegrationsScreen(
                    items = uiState.streamProviderItems,
                    searchMode = uiState.streamSearchMode,
                    onSearchModeChange = { viewModel.setStreamSearchMode(it) },
                    onToggle = { viewModel.toggleStreamProvider(it.id) },
                    onMoveUp = { viewModel.moveStreamProviderUp(it.id) },
                    onMoveDown = { viewModel.moveStreamProviderDown(it.id) },
                    onMoveBy = { item, steps -> viewModel.moveStreamProviderBy(item.id, steps) },
                    pageScrollState = scrollState
                )
            }
            "Playback & Controls" -> {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_playback)) {
                    var showCompatibility by remember { mutableStateOf(false) }
                    if (showCompatibility) PlaybackCompatibilityDialog { showCompatibility = false }
                    MobileSettingsRow(
                        icon = Icons.Default.Settings,
                        title = stringResource(R.string.playback_compatibility),
                        subtitle = stringResource(R.string.playback_compatibility_desc),
                        value = null,
                        isFocused = false,
                        onClick = { showCompatibility = true }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.PlayArrow,
                        title = stringResource(R.string.auto_play_next_title),
                        value = stringResource(if (uiState.autoPlayNext) R.string.on else R.string.off),
                        toggleChecked = uiState.autoPlayNext,
                        isFocused = false,
                        onClick = { viewModel.setAutoPlayNext(!uiState.autoPlayNext) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.SwapHoriz,
                        title = stringResource(R.string.auto_source_failover),
                        subtitle = stringResource(R.string.auto_source_failover_desc),
                        value = stringResource(if (uiState.autoSourceFailover) R.string.on else R.string.off),
                        toggleChecked = uiState.autoSourceFailover,
                        isFocused = false,
                        onClick = { viewModel.setAutoSourceFailover(!uiState.autoSourceFailover) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.OpenInNew,
                        title = stringResource(R.string.external_player),
                        subtitle = stringResource(R.string.external_player_desc),
                        value = stringResource(if (uiState.externalPlayer) R.string.on else R.string.off),
                        toggleChecked = uiState.externalPlayer,
                        isFocused = false,
                        onClick = { viewModel.setExternalPlayer(!uiState.externalPlayer) }
                    )
                    if (com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_AVAILABLE) MobileSettingsRow(
                        icon = Icons.Default.Image,
                        title = stringResource(R.string.seek_thumbnails),
                        subtitle = stringResource(R.string.seek_thumbnails_desc),
                        value = stringResource(if (uiState.seekThumbnailsEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.seekThumbnailsEnabled,
                        isFocused = false,
                        onClick = { viewModel.setSeekThumbnailsEnabled(!uiState.seekThumbnailsEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.PlayArrow,
                        title = stringResource(R.string.autoplay),
                        value = stringResource(if (uiState.autoPlaySingleSource) R.string.on else R.string.off),
                        toggleChecked = uiState.autoPlaySingleSource,
                        isFocused = false,
                        onClick = { viewModel.setAutoPlaySingleSource(!uiState.autoPlaySingleSource) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.HighQuality,
                        title = stringResource(R.string.auto_play_min_quality),
                        value = uiState.autoPlayMinQuality,
                        isFocused = false,
                        onClick = { viewModel.cycleAutoPlayMinQuality() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.HighQuality,
                        title = stringResource(R.string.auto_play_max_quality),
                        value = uiState.autoPlayMaxQuality,
                        isFocused = false,
                        onClick = { viewModel.cycleAutoPlayMaxQuality() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Storage,
                        title = stringResource(R.string.auto_play_max_size),
                        value = if (uiState.autoPlayMaxSizeGb == 0) stringResource(R.string.autoplay_unlimited) else "${uiState.autoPlayMaxSizeGb} GB",
                        isFocused = false,
                        onClick = { viewModel.cycleAutoPlayMaxSize() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.trailer_auto_play),
                        value = stringResource(if (uiState.trailerAutoPlay) R.string.on else R.string.off),
                        toggleChecked = uiState.trailerAutoPlay,
                        isFocused = false,
                        onClick = { viewModel.setTrailerAutoPlay(!uiState.trailerAutoPlay) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.VolumeUp,
                        title = stringResource(R.string.trailer_sound),
                        value = stringResource(if (uiState.trailerSoundEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.trailerSoundEnabled,
                        isFocused = false,
                        onClick = { viewModel.setTrailerSoundEnabled(!uiState.trailerSoundEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Schedule,
                        title = stringResource(R.string.trailer_delay),
                        value = "${uiState.trailerDelaySeconds}s",
                        isFocused = false,
                        onClick = { viewModel.cycleTrailerDelay() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.trailer_in_cards),
                        value = stringResource(if (uiState.trailerInCards) R.string.on else R.string.off),
                        toggleChecked = uiState.trailerInCards,
                        isFocused = false,
                        onClick = { viewModel.setTrailerInCards(!uiState.trailerInCards) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Settings,
                        title = stringResource(R.string.frame_rate),
                        value = uiState.frameRateMatchingMode,
                        isFocused = false,
                        onClick = { viewModel.cycleFrameRateMatchingMode() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.dv_compat_title),
                        subtitle = stringResource(R.string.dv_compat_desc),
                        value = stringResource(if (uiState.dolbyVisionCompatEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.dolbyVisionCompatEnabled,
                        isFocused = false,
                        onClick = { viewModel.setDolbyVisionCompatEnabled(!uiState.dolbyVisionCompatEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.HighQuality,
                        title = stringResource(R.string.quality_filters),
                        value = uiState.qualityFilterPresetLabel,
                        isFocused = false,
                        showDivider = false,
                        onClick = openQualityFiltersModal
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.settings_section_playback_cache)) {
                    val bufferContext = LocalContext.current
                    val vodBuffer by remember(bufferContext) { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.vod(bufferContext) }.collectAsState()
                    val liveBuffer by remember(bufferContext) { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.live(bufferContext) }.collectAsState()
                    MobileSettingsRow(
                        icon = Icons.Default.Speed,
                        title = stringResource(R.string.playback_buffer_vod),
                        subtitle = stringResource(R.string.playback_buffer_vod_desc),
                        value = playbackBufferLabel(vodBuffer),
                        isFocused = false,
                        onClick = { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleVod(bufferContext) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.LiveTv,
                        title = stringResource(R.string.playback_buffer_live),
                        subtitle = stringResource(R.string.playback_buffer_live_desc),
                        value = playbackBufferLabel(liveBuffer),
                        isFocused = false,
                        onClick = { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleLive(bufferContext) }
                    )
                    val publicGuide by remember(bufferContext) { com.arflix.tv.data.repository.AddonGuidePrefs.enabled(bufferContext) }.collectAsState()
                    MobileSettingsRow(
                        icon = Icons.Default.LiveTv,
                        title = stringResource(R.string.addon_public_guide),
                        subtitle = stringResource(R.string.addon_public_guide_desc),
                        value = stringResource(if (publicGuide) R.string.on else R.string.off),
                        isFocused = false,
                        onClick = { com.arflix.tv.data.repository.AddonGuidePrefs.toggle(bufferContext) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Storage,
                        title = stringResource(R.string.playback_cache_size),
                        subtitle = stringResource(R.string.playback_cache_size_desc, formatPlaybackCacheBytes(uiState.playbackCacheUsedBytes)),
                        value = playbackCacheLimitLabel(uiState.playbackCacheLimitGb, uiState.playbackCacheMaxBytes),
                        isFocused = false,
                        onClick = { viewModel.cyclePlaybackCacheSize() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Delete,
                        title = stringResource(R.string.clear_playback_cache),
                        subtitle = stringResource(R.string.clear_playback_cache_desc),
                        value = null,
                        isFocused = false,
                        onClick = { viewModel.clearPlaybackCache() }
                    )
                    var showStorageOverview by remember { mutableStateOf(false) }
                    if (showStorageOverview) {
                        LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }
                        StorageOverviewDialog(
                            usage = uiState.storageUsage,
                            clearing = uiState.storageClearing,
                            onClear = viewModel::clearStoragePart,
                            onDismiss = { showStorageOverview = false },
                        )
                    }
                    MobileSettingsRow(
                        icon = Icons.Default.Storage,
                        title = stringResource(R.string.storage_overview),
                        subtitle = stringResource(R.string.storage_overview_desc),
                        value = null,
                        isFocused = false,
                        showDivider = false,
                        onClick = { showStorageOverview = true }
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.settings_section_controls)) {
                    MobileSettingsRow(
                        icon = Icons.Default.Person,
                        title = stringResource(R.string.skip_profile),
                        value = stringResource(if (uiState.skipProfileSelection) R.string.on else R.string.off),
                        toggleChecked = uiState.skipProfileSelection,
                        isFocused = false,
                        onClick = { viewModel.setSkipProfileSelection(!uiState.skipProfileSelection) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Language,
                        title = stringResource(R.string.dns_provider),
                        value = uiState.dnsProvider,
                        isFocused = false,
                        onClick = openDnsProviderPicker
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Language,
                        title = stringResource(R.string.custom_user_agent),
                        value = formatUserAgentPreview(uiState.customUserAgent, 20),
                        isFocused = false,
                        showDivider = false,
                        onClick = openCustomUserAgentDialog
                    )
                }
            }
            "Audio & Subtitles" -> {
                // Bilingual subtitles: style of the two-language subtitles (separate from the
                // Secondary Subtitle setting).
                com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualSettingsEntry()
                MobileSettingsCategory(title = stringResource(R.string.settings_section_subtitles)) {
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_size),
                        value = uiState.subtitleSize,
                        isFocused = false,
                        onClick = { viewModel.cycleSubtitleSize() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_color),
                        value = uiState.subtitleColor,
                        isFocused = false,
                        onClick = { viewModel.cycleSubtitleColor() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_offset),
                        value = uiState.subtitleOffset,
                        isFocused = false,
                        onClick = { viewModel.cycleSubtitleOffset() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_style),
                        value = uiState.subtitleStyle,
                        isFocused = false,
                        onClick = { viewModel.cycleSubtitleStyle() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_outline_color),
                        subtitle = stringResource(R.string.subtitle_outline_color_desc),
                        value = uiState.subtitleOutlineColor,
                        isFocused = false,
                        onClick = { viewModel.cycleSubtitleOutlineColor() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_font),
                        subtitle = stringResource(R.string.subtitle_font_desc),
                        value = uiState.subtitleFont,
                        isFocused = false,
                        onClick = { viewModel.cycleSubtitleFont() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_stylized),
                        subtitle = stringResource(R.string.subtitle_stylized_desc),
                        value = stringResource(if (uiState.subtitleStylized) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleStylized,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.toggleSubtitleStylized() }
                    )
                    // AI-independent: the timing-based match scan needs no API key.
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.ai_find_best_match_title),
                        subtitle = stringResource(R.string.ai_find_best_match_desc),
                        value = stringResource(if (uiState.subtitleAiFindBestMatch) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleAiFindBestMatch,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleAiFindBestMatch(!uiState.subtitleAiFindBestMatch) }
                    )
                    if (BuildConfig.AUDIO_SYNC_AVAILABLE) {
                        MobileSettingsRow(
                            icon = Icons.Default.Subtitles,
                            title = stringResource(R.string.subtitle_hearing_sync_title),
                            subtitle = stringResource(
                                if (uiState.subtitleHearingSyncLowMemory) R.string.subtitle_hearing_sync_desc_low_memory
                                else R.string.subtitle_hearing_sync_desc
                            ),
                            value = stringResource(if (uiState.subtitleHearingSync) R.string.on else R.string.off),
                            toggleChecked = uiState.subtitleHearingSync,
                            isToggle = true,
                            isFocused = false,
                            onClick = { viewModel.setSubtitleHearingSync(!uiState.subtitleHearingSync) }
                        )
                    }
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.subtitle_preload_title),
                        subtitle = stringResource(R.string.subtitle_preload_desc),
                        value = stringResource(if (uiState.subtitlePreloadEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitlePreloadEnabled,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.setSubtitlePreloadEnabled(!uiState.subtitlePreloadEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.filter_subtitles),
                        subtitle = stringResource(R.string.filter_subtitles_desc),
                        value = stringResource(if (uiState.filterSubtitlesByLanguage) R.string.on else R.string.off),
                        toggleChecked = uiState.filterSubtitlesByLanguage,
                        isToggle = true,
                        isFocused = false,
                        onClick = { viewModel.setFilterSubtitlesByLanguage(!uiState.filterSubtitlesByLanguage) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.use_forced_subtitles),
                        subtitle = stringResource(R.string.use_forced_subtitles_desc),
                        value = stringResource(if (uiState.useForcedSubtitles) R.string.on else R.string.off),
                        toggleChecked = uiState.useForcedSubtitles,
                        isToggle = true,
                        isFocused = false,
                        showDivider = false,
                        onClick = { viewModel.setUseForcedSubtitles(!uiState.useForcedSubtitles) }
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.ai_subtitles_section)) {
                    val context = LocalContext.current
                    val customAiStore by produceState<CustomAiConfigStore?>(null, context) {
                        value = withContext(Dispatchers.IO) { CustomAiConfigStore.from(context) }
                    }
                    val store = customAiStore
                    val customProfiles = if (store != null) {
                        val profiles by store.profiles.collectAsState()
                        profiles
                    } else {
                        CustomAiProfiles()
                    }
                    val activeCustomService = customProfiles.active.takeIf { it.isActive }
                    MobileSettingsRow(
                        icon = Icons.Default.AutoAwesome,
                        title = stringResource(R.string.ai_subtitle_translation_title),
                        subtitle = stringResource(R.string.ai_subtitle_translation_desc),
                        value = stringResource(if (uiState.subtitleAiEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleAiEnabled,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleAiEnabled(!uiState.subtitleAiEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.AutoAwesome,
                        title = stringResource(
                            if (activeCustomService == null) R.string.ai_model_title else R.string.custom_ai_builtin_matching
                        ),
                        subtitle = if (activeCustomService == null) aiModelSubtitle()
                        else stringResource(R.string.custom_ai_using_service, activeCustomService.displayName),
                        value = aiModelLabel(uiState.subtitleAiModel),
                        isFocused = false,
                        onClick = onSubtitleAiModelClick
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.AutoAwesome,
                        title = stringResource(R.string.ai_auto_select_title),
                        subtitle = stringResource(R.string.ai_auto_select_desc),
                        value = stringResource(if (uiState.subtitleAiAutoSelect) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleAiAutoSelect,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleAiAutoSelect(!uiState.subtitleAiAutoSelect) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Subtitles,
                        title = stringResource(R.string.ai_remove_hi_title),
                        subtitle = stringResource(R.string.ai_remove_hi_desc),
                        value = stringResource(if (uiState.subtitleRemoveHearingImpaired) R.string.on else R.string.off),
                        toggleChecked = uiState.subtitleRemoveHearingImpaired,
                        isFocused = false,
                        onClick = { viewModel.setSubtitleRemoveHearingImpaired(!uiState.subtitleRemoveHearingImpaired) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.VpnKey,
                        title = stringResource(R.string.ai_api_key_title),
                        subtitle = stringResource(R.string.ai_api_key_desc),
                        value = maskAiApiKey(uiState.subtitleAiApiKey, stringResource(R.string.ai_key_not_set)),
                        isFocused = false,
                        onClick = onSubtitleAiApiKeyClick
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.QrCode,
                        title = stringResource(R.string.ai_scan_qr_title),
                        subtitle = stringResource(R.string.ai_scan_qr_desc),
                        value = "",
                        isFocused = false,
                        showDivider = false,
                        onClick = onSubtitleAiQrClick
                    )
                    if (store != null) {
                        CustomAiSection(
                            store = store,
                            profiles = customProfiles,
                            targetLanguageName = uiState.defaultSubtitle.takeUnless {
                                it.equals("Off", ignoreCase = true)
                            }.orEmpty(),
                        )
                    }
                    LiveAiSubsMobileRows()
                    if (uiState.subtitleAiEnabled && activeCustomService == null) {
                        Text(
                            text = aiModelDisclaimer(uiState.subtitleAiModel),
                            style = ArflixTypography.caption.copy(fontSize = 11.sp),
                            color = TextSecondary.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                    }
                }
            }
            "News" -> {
                val newsSettings: com.arflix.tv.ui.screens.news.NewsSettingsViewModel = hiltViewModel()
                val selection by newsSettings.selection.collectAsStateWithLifecycle()
                var dialog by remember { mutableStateOf<com.arflix.tv.ui.screens.news.NewsSettingsDialog?>(null) }
                com.arflix.tv.ui.screens.news.NewsSettingsDialogHost(dialog, newsSettings) { dialog = null }
                val visible = "news" !in uiState.hiddenNavigationSections
                MobileSettingsCategory(title = stringResource(R.string.nav_news)) {
                    MobileSettingsRow(
                        icon = Icons.Default.Newspaper,
                        title = stringResource(R.string.navigation_show_news),
                        subtitle = stringResource(R.string.settings_profile_scoped),
                        value = stringResource(if (visible) R.string.on else R.string.off),
                        toggleChecked = visible,
                        onClick = { viewModel.setNavigationSectionVisible("news", !visible) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Tune,
                        title = stringResource(R.string.news_topics_section),
                        subtitle = com.arflix.tv.ui.screens.news.newsTopicsSummary(selection),
                        value = null,
                        onClick = { dialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.TOPICS }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Newspaper,
                        title = stringResource(R.string.news_sources_section),
                        subtitle = com.arflix.tv.ui.screens.news.newsSourcesSummary(selection),
                        value = null,
                        showDivider = false,
                        onClick = { dialog = com.arflix.tv.ui.screens.news.NewsSettingsDialog.SOURCES }
                    )
                }
                Text(
                    text = stringResource(R.string.news_saved_on_device),
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
            "Device" -> {
                var showStorageOverview by remember { mutableStateOf(false) }
                if (showStorageOverview) {
                    LaunchedEffect(Unit) { viewModel.refreshStorageUsage() }
                    StorageOverviewDialog(
                        usage = uiState.storageUsage,
                        clearing = uiState.storageClearing,
                        onClear = viewModel::clearStoragePart,
                        onDismiss = { showStorageOverview = false },
                    )
                }
                DeviceMobilePage(openStorage = { showStorageOverview = true })
            }
            "Music" -> {
                val musicSources: com.arflix.tv.ui.screens.music.MusicSourcesViewModel = hiltViewModel()
                val library by musicSources.library.collectAsStateWithLifecycle()
                val cacheBytes by musicSources.cacheBytes.collectAsStateWithLifecycle()
                var sourcesOpen by remember { mutableStateOf(false) }
                if (sourcesOpen) com.arflix.tv.ui.screens.music.MusicSourcesDialog(musicSources) { sourcesOpen = false }
                MobileSettingsCategory(title = stringResource(R.string.nav_music)) {
                    listOf("music", "music_phone").forEach { section ->
                        val visible = section !in uiState.hiddenNavigationSections
                        MobileSettingsRow(
                            icon = Icons.Default.LibraryMusic,
                            title = navigationVisibilityTitle(section),
                            subtitle = stringResource(R.string.settings_profile_scoped),
                            value = stringResource(if (visible) R.string.on else R.string.off),
                            toggleChecked = visible,
                            onClick = { viewModel.setNavigationSectionVisible(section, !visible) }
                        )
                    }
                    MobileSettingsRow(
                        icon = Icons.Default.LibraryMusic,
                        title = stringResource(R.string.music_sources_title),
                        subtitle = com.arflix.tv.ui.screens.music.musicSourcesSummary(library),
                        value = null,
                        onClick = { sourcesOpen = true }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Delete,
                        title = stringResource(R.string.music_cache_clear),
                        subtitle = com.arflix.tv.ui.screens.music.musicCacheDescription(musicSources.cacheLimitBytes),
                        value = com.arflix.tv.ui.screens.music.musicCacheSize(cacheBytes),
                        showDivider = false,
                        onClick = musicSources::clearCache
                    )
                }
            }
            "Appearance" -> {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_appearance)) {
                    com.arflix.tv.ui.components.MobileHomeHeroStyleSetting()
                    MobileSettingsRow(
                        icon = Icons.Default.Bookmark,
                        title = stringResource(R.string.watchlist_on_home),
                        subtitle = stringResource(R.string.watchlist_on_home_desc),
                        value = stringResource(if (uiState.watchlistOnHome) R.string.on else R.string.off),
                        toggleChecked = uiState.watchlistOnHome,
                        isFocused = false,
                        onClick = { viewModel.setWatchlistOnHome(!uiState.watchlistOnHome) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Bookmark,
                        title = stringResource(R.string.coming_up_on_home),
                        subtitle = stringResource(R.string.coming_up_on_home_desc),
                        value = stringResource(if (uiState.comingUpOnHome) R.string.on else R.string.off),
                        toggleChecked = uiState.comingUpOnHome,
                        isFocused = false,
                        onClick = { viewModel.setComingUpOnHome(!uiState.comingUpOnHome) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.ui_mode),
                        value = uiState.deviceModeOverride.replaceFirstChar { it.uppercase() },
                        isFocused = false,
                        onClick = openUiModeWarningDialog
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Widgets,
                        title = stringResource(R.string.card_layout),
                        value = uiState.cardLayoutMode,
                        isFocused = false,
                        onClick = { viewModel.toggleCardLayoutMode() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Image,
                        title = stringResource(R.string.custom_poster_template),
                        subtitle = stringResource(R.string.custom_poster_template_desc),
                        value = customPosterTemplatePreview(uiState.customPosterTemplate, 18),
                        isFocused = false,
                        onClick = openCustomPosterDialog
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.oled_black_background),
                        subtitle = stringResource(R.string.oled_black_background_desc),
                        value = stringResource(if (uiState.oledBlackBackground) R.string.on else R.string.off),
                        toggleChecked = uiState.oledBlackBackground,
                        isFocused = false,
                        onClick = { viewModel.setOledBlackBackground(!uiState.oledBlackBackground) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Schedule,
                        title = stringResource(R.string.clock_format),
                        value = uiState.clockFormat,
                        isFocused = false,
                        onClick = { viewModel.cycleClockFormat() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Movie,
                        title = stringResource(R.string.show_budget),
                        value = stringResource(if (uiState.showBudget) R.string.on else R.string.off),
                        toggleChecked = uiState.showBudget,
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.setShowBudget(!uiState.showBudget) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Star,
                        title = stringResource(R.string.show_episode_ratings),
                        value = stringResource(if (uiState.showEpisodeRatings) R.string.on else R.string.off),
                        toggleChecked = uiState.showEpisodeRatings,
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.setShowEpisodeRatings(!uiState.showEpisodeRatings) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.SwapHoriz,
                        title = stringResource(R.string.anime_episode_structuring),
                        subtitle = stringResource(R.string.anime_episode_structuring_desc),
                        value = stringResource(
                            if (uiState.animeStructuringStyle == AnimeStructuringStyle.BROADCAST)
                                R.string.anime_structuring_broadcast
                            else
                                R.string.anime_structuring_standard
                        ),
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.cycleAnimeStructuringStyle() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.VisibilityOff,
                        title = stringResource(R.string.spoiler_blur),
                        value = stringResource(if (uiState.spoilerBlurEnabled) R.string.on else R.string.off),
                        toggleChecked = uiState.spoilerBlurEnabled,
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.setSpoilerBlurEnabled(!uiState.spoilerBlurEnabled) }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.accent_color),
                        value = localizeSettingValue(uiState.accentColor),
                        isFocused = false,
                        showDivider = true,
                        onClick = { viewModel.cycleAccentColor() }
                    )
                    MobileSettingsRow(
                        icon = Icons.Default.Palette,
                        title = stringResource(R.string.smooth_scrolling),
                        subtitle = stringResource(R.string.smooth_scrolling_desc),
                        value = stringResource(if (uiState.smoothScrolling) R.string.on else R.string.off),
                        toggleChecked = uiState.smoothScrolling,
                        isFocused = false,
                        showDivider = false,
                        onClick = { viewModel.setSmoothScrolling(!uiState.smoothScrolling) }
                    )
                }
                MobileSettingsCategory(title = stringResource(R.string.navigation_sections)) {
                    com.arflix.tv.util.OPTIONAL_NAVIGATION_SECTIONS
                        .filter { it !in com.arflix.tv.util.KIDS_HIDDEN_NAVIGATION_SECTIONS || !uiState.isKidsProfile }
                        // The News and Music switches live on their own pages.
                        .filter { it !in MOBILE_OWN_PAGE_SECTIONS }
                        .forEach { section ->
                            val visible = section !in uiState.hiddenNavigationSections
                            MobileSettingsRow(
                                icon = when (section) {
                                    "search" -> Icons.Default.Search
                                    "watchlist" -> Icons.Default.Bookmark
                                    else -> Icons.Default.LiveTv
                                },
                                title = navigationVisibilityTitle(section),
                                subtitle = stringResource(R.string.settings_profile_scoped),
                                value = stringResource(if (visible) R.string.on else R.string.off),
                                toggleChecked = visible,
                                isFocused = false,
                                onClick = { viewModel.setNavigationSectionVisible(section, !visible) }
                            )
                        }
                }
            }
            "Addons" -> {
                StremioAddonsSettings(
                    addons = stremioAddons,
                    isRefreshingAddons = uiState.isRefreshingAddons,
                    focusedIndex = -1,
                    focusedActionIndex = 0,
                    onToggleAddon = { viewModel.toggleAddon(it) },
                    onDeleteAddon = { viewModel.removeAddon(it) },
                    onAddCustomAddon = onAddCustomAddonClick,
                    onBrowseCommunityAddons = onBrowseCommunityAddonsClick,
                    onRefreshAddons = { viewModel.refreshAddons() }
                )
            }
            "Plugins & Extensions" -> {
                com.arflix.tv.ui.screens.plugin.PluginScreen(
                    focusedIndex = -1,
                    onFocusedIndexChanged = {},
                    onMaxIndexChanged = {},
                    enterTrigger = -1,
                    onEnterTriggerHandled = {},
                    onModalStateChanged = {},
                    onBackPressed = { onNavigate("MAIN") },
                    onNavigateToSection = {}
                )
            }
            "Catalogs" -> {
                CatalogsSettings(
                    catalogs = uiState.catalogs,
                    focusedIndex = -1,
                    focusedActionIndex = 0,
                    onAddCatalog = onAddCatalogClick,
                    onImportCatalogPack = onImportCatalogPackClick,
                    builtInCollectionsEnabled = uiState.builtInCollectionsEnabled,
                    onToggleBuiltInCollections = { viewModel.toggleBuiltInCollections() },
                    onRenameCatalog = onRenameCatalogClick,
                    onMoveCatalogUp = { viewModel.moveCatalogUp(it.id) },
                    onMoveCatalogDown = { viewModel.moveCatalogDown(it.id) },
                    onDeleteCatalog = onDeleteCatalogClick,
                    onUnpackCatalog = { viewModel.unpackCatalog(it.id) },
                    onMoveCatalogBy = { catalog, steps -> viewModel.moveCatalogBy(catalog.id, steps) },
                    pageScrollState = scrollState
                )
            }
            "TV" -> {
                IptvSettings(
                    playlists = uiState.iptvPlaylists,
                    channelCount = uiState.iptvChannelCount,
                    isLoading = uiState.isIptvLoading,
                    error = uiState.iptvError?.localizedText(),
                    statusMessage = uiState.iptvStatusMessage?.localizedText(),
                    statusType = uiState.iptvStatusType,
                    progressText = uiState.iptvProgressText,
                    progressPercent = uiState.iptvProgressPercent,
                    focusedIndex = -1,
                    focusedActionIndex = 0,
                    onConfigure = onAddIptvClick,
                    onDeleteSelectedPlaylists = viewModel::removeIptvPlaylists,
                    onDeleteSelectedPortals = viewModel::removeStalkerPortals,
                    stalkerPortals = uiState.iptvStalkerPortals,
                    onAddStalkerPortal = onAddStalkerPortal,
                    onEditStalkerPortal = onEditStalkerPortal,
                    onToggleStalkerPortal = { id -> viewModel.onToggleStalkerPortal(id) },
                    onMoveStalkerPortalUp = { id -> viewModel.onMoveStalkerPortalUp(id) },
                    onMoveStalkerPortalDown = { id -> viewModel.onMoveStalkerPortalDown(id) },
                    onRemoveStalkerPortal = { id -> viewModel.onRemoveStalkerPortal(id) },
                    onManageStalkerCategories = { id -> viewModel.setIptvSelectedPlaylistId(id); onNavigate("IPTV_CATEGORIES") },
                    onRenameStalkerPortal = { portal -> stalkerRenameId = portal.id; stalkerRenameName = portal.name; showStalkerRename = true },
                    accountInfo = uiState.iptvAccountInfo,
                    onEditPlaylist = onEditIptvClick,
                    onTogglePlaylist = { idx ->
                        val updated = uiState.iptvPlaylists.toMutableList()
                        val item = updated.getOrNull(idx) ?: return@IptvSettings
                        updated[idx] = item.copy(enabled = !item.enabled)
                        viewModel.saveIptvPlaylists(updated)
                    },
                    onMovePlaylistUp = { idx ->
                        if (idx <= 0) return@IptvSettings
                        val updated = uiState.iptvPlaylists.toMutableList()
                        val item = updated.removeAt(idx)
                        updated.add(idx - 1, item)
                        viewModel.saveIptvPlaylists(updated)
                    },
                    onMovePlaylistDown = { idx ->
                        val updated = uiState.iptvPlaylists.toMutableList()
                        if (idx !in 0 until updated.lastIndex) return@IptvSettings
                        val item = updated.removeAt(idx)
                        updated.add(idx + 1, item)
                        viewModel.saveIptvPlaylists(updated)
                    },
                    onDeletePlaylist = { idx ->
                        val updated = uiState.iptvPlaylists.toMutableList()
                        if (idx in updated.indices) {
                            updated.removeAt(idx)
                            viewModel.saveIptvPlaylists(updated)
                        }
                    },
                    onRefresh = { viewModel.refreshIptvAndAccountInfo() },
                    onDelete = { viewModel.clearIptvConfig() },
                    onManageCategories = { playlistId ->
                        viewModel.setIptvSelectedPlaylistId(playlistId)
                        onNavigate("IPTV_CATEGORIES")
                    },
                    sortOrder = uiState.iptvSortOrder,
                    onSortOrderChange = { viewModel.setIptvSortOrder(it) },
                    vodSearchEnabled = uiState.vodSearchEnabled,
                    onVodSearchToggle = viewModel::setVodSearchEnabled,
                    epgVodActionsEnabled = uiState.epgVodActionsEnabled,
                    onEpgVodActionsToggle = viewModel::setEpgVodActionsEnabled,
                    fallbackChannelLogosEnabled = uiState.fallbackChannelLogosEnabled,
                    onFallbackChannelLogosToggle = viewModel::setFallbackChannelLogosEnabled,
                    startLastChannelEnabled = uiState.iptvStartLastChannel,
                    mergeSourceChannelsEnabled = uiState.iptvMergeSourceChannels,
                    onMergeSourceChannelsToggle = viewModel::setIptvMergeSourceChannels,
                    onStartLastChannelToggle = viewModel::setIptvStartLastChannel,
                    favoritesOnHomeEnabled = uiState.iptvFavoritesOnHome,
                    onFavoritesOnHomeToggle = viewModel::setIptvFavoritesOnHome,
                    onMovePlaylistBy = { id, steps -> viewModel.moveIptvPlaylistBy(id, steps) },
                    onMoveStalkerPortalBy = { id, steps -> viewModel.onMoveStalkerPortalBy(id, steps) },
                    pageScrollState = scrollState,
                )
            }
            "Home Server" -> {
                HomeServerSettings(
                    connections = uiState.homeServerConnections,
                    isWorking = uiState.isHomeServerConnecting,
                    isPlexWorking = uiState.isPlexHomeServerPolling || uiState.plexHomeServerAuth != null,
                    error = uiState.homeServerError?.localizedText(),
                    focusedIndex = -1,
                    onConnect = onConnectHomeServerClick,
                    onConnectPlex = onConnectPlexHomeServerClick,
                    onEditConnection = { connection ->
                        onConnectHomeServerClick()
                    },
                    onTest = { viewModel.testHomeServerConnection() },
                    onDisconnect = { viewModel.disconnectHomeServer() }
                )
            }
            "Tracking Integrations" -> {
                TrackingIntegrationsPage(
                    uiState = uiState,
                    onConnectTrakt = onConnectTrakt,
                    onCancelTrakt = onCancelTrakt,
                    onDisconnectTrakt = onDisconnectTrakt,
                    onConnectMdbList = onConnectMdbList,
                    onCancelMdbList = onCancelMdbList,
                    onDisconnectMdbList = onDisconnectMdbList,
                    onConnectSimkl = onConnectSimkl,
                    onCancelSimkl = onCancelSimkl,
                    onDisconnectSimkl = onDisconnectSimkl,
                    onToggleWeTrakr = { viewModel.toggleWeTrakr() },
                    onReadMode = { feature, mode -> viewModel.setTrackingReadMode(feature, mode) },
                    onWriteTarget = { provider, enabled ->
                        viewModel.setTrackingWriteTarget(provider, enabled)
                    },
                    onForceSync = { viewModel.forceTraktSync() }
                )
            }
            "Privacy & Data" -> {
                MobilePrivacySubPage(
                    uiState = uiState,
                    viewModel = viewModel
                )
            }
            "Cloud Sync & Account" -> {
                MobileCloudAccountSubPage(
                    uiState = uiState,
                    viewModel = viewModel,
                    stremioAddons = stremioAddons,
                    onSwitchProfile = onSwitchProfile,
                    context = LocalContext.current
                )
            }
            "Telegram" -> {
                com.arflix.tv.ui.screens.settings.telegram.TelegramSettingsScreen(
                    onBack = { onNavigate("MAIN") },
                    showHeader = false
                )
            }
            "Usenet" -> {
                com.arflix.tv.ui.screens.settings.usenet.UsenetSettingsScreen(
                    onBack = { onNavigate("MAIN") },
                    showHeader = false
                )
            }
        }
    }

    if (showStalkerRename) {
        InputModal(
            title = stringResource(R.string.settings_stalker_rename_title),
            fields = listOf(
                InputField(
                    label = stringResource(R.string.settings_stalker_portal_name_label),
                    value = stalkerRenameName,
                    placeholder = stringResource(R.string.settings_stalker_portal_name_placeholder),
                    onValueChange = { stalkerRenameName = it }
                )
            ),
            onConfirm = {
                viewModel.onRenameStalkerPortal(stalkerRenameId, stalkerRenameName)
                showStalkerRename = false
            },
            onDismiss = { showStalkerRename = false }
        )
    }
}

@Composable
private fun MobilePrivacySubPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel
) {
    val context = LocalContext.current
    MobileSettingsCategory(title = stringResource(R.string.settings_diagnostics_sharing).uppercase()) {
        MobileSettingsRow(
            icon = Icons.Default.Settings,
            title = stringResource(R.string.settings_usage_statistics),
            subtitle = stringResource(R.string.settings_usage_statistics_desc),
            value = stringResource(if (uiState.usageStatisticsEnabled) R.string.on else R.string.off),
            toggleChecked = uiState.usageStatisticsEnabled,
            isFocused = false,
            onClick = { viewModel.setUsageStatisticsEnabled(!uiState.usageStatisticsEnabled) }
        )
        MobileSettingsRow(
            icon = Icons.Default.Settings,
            title = stringResource(R.string.settings_diagnostics_sharing),
            subtitle = stringResource(R.string.settings_diagnostics_sharing_desc),
            value = stringResource(if (uiState.diagnosticsSharingEnabled) R.string.on else R.string.off),
            toggleChecked = uiState.diagnosticsSharingEnabled,
            isFocused = false,
            showDivider = false,
            onClick = { viewModel.setDiagnosticsSharingEnabled(!uiState.diagnosticsSharingEnabled) }
        )
    }

    MobileSettingsCategory(title = stringResource(R.string.settings_privacy_policy).uppercase()) {
        MobileSettingsRow(
            icon = Icons.Default.Link,
            title = stringResource(R.string.settings_privacy_policy),
            subtitle = stringResource(R.string.settings_privacy_policy_desc),
            value = stringResource(R.string.settings_open),
            isExternalLink = true,
            isFocused = false,
            showDivider = false,
            onClick = { openExternalUrl(context, PRIVACY_POLICY_URL) }
        )
    }
}

@Composable
private fun MobileCloudAccountSubPage(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    stremioAddons: List<com.arflix.tv.data.model.Addon>,
    onSwitchProfile: () -> Unit,
    context: android.content.Context
) {
    val catalogsCount = uiState.catalogs.size
    val addonsCount = stremioAddons.size
    var showSignOutConfirmDialog by remember { mutableStateOf(false) }

    // Section 1: SYNC STATS (2x2 chip grid like Tracking Integrations)
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_section_sync_stats),
            style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
            color = TextSecondary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrackingStatChip(
                    label = stringResource(R.string.watchlist),
                    value = uiState.watchlistCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                TrackingStatChip(
                    label = stringResource(R.string.continue_watching),
                    value = uiState.historyCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                TrackingStatChip(
                    label = stringResource(R.string.addons),
                    value = addonsCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                TrackingStatChip(
                    label = stringResource(R.string.catalogs),
                    value = catalogsCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }

    var showForcePullConfirmDialog by remember { mutableStateOf(false) }

    if (showForcePullConfirmDialog) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.settings_cloud_pull_confirm_title),
            description = stringResource(R.string.settings_cloud_pull_confirm_desc),
            confirmLabel = stringResource(R.string.settings_cloud_restore),
            onConfirm = {
                showForcePullConfirmDialog = false
                viewModel.forceCloudPullOnly()
            },
            onDismiss = { showForcePullConfirmDialog = false }
        )
    }

    if (showSignOutConfirmDialog) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.settings_cloud_disconnect_confirm_title),
            description = stringResource(R.string.settings_cloud_disconnect_confirm_desc),
            confirmLabel = stringResource(R.string.settings_sign_out),
            onConfirm = {
                showSignOutConfirmDialog = false
                viewModel.logout()
            },
            onDismiss = { showSignOutConfirmDialog = false }
        )
    }

    // Section 2: ACCOUNT PROFILE & STATUS
    MobileSettingsCategory(title = stringResource(R.string.cloud_account).uppercase()) {
        if (uiState.isLoggedIn) {
            MobileSettingsRow(
                icon = Icons.Default.Person,
                title = uiState.accountEmail ?: stringResource(R.string.cloud_account),
                subtitle = stringResource(R.string.settings_cloud_active),
                value = "",
                isFocused = false,
                showDivider = true,
                onClick = {}
            )
            MobileSettingsRow(
                icon = Icons.Default.SwitchAccount,
                title = stringResource(R.string.switch_profile),
                subtitle = "",
                value = "",
                isFocused = false,
                showDivider = true,
                onClick = onSwitchProfile
            )
            MobileSettingsRow(
                icon = Icons.Default.ExitToApp,
                iconTint = androidx.compose.ui.graphics.Color(0xFFFF5252),
                title = stringResource(R.string.settings_sign_out),
                subtitle = stringResource(R.string.settings_sign_out_desc),
                value = "",
                isFocused = false,
                showDivider = false,
                onClick = { showSignOutConfirmDialog = true }
            )
        } else {
            MobileSettingsRow(
                icon = Icons.Default.Person,
                title = stringResource(R.string.sign_in),
                subtitle = stringResource(R.string.settings_cloud_signin_sub),
                value = "",
                isFocused = false,
                showDivider = false,
                onClick = { viewModel.openCloudEmailPasswordDialog() }
            )
        }
    }

    val handleCloudAction = { action: () -> Unit ->
        if (uiState.isLoggedIn) {
            action()
        } else {
            viewModel.openCloudEmailPasswordDialog()
        }
    }

    // Section 3: MANUAL CLOUD OPERATIONS
    MobileSettingsCategory(title = stringResource(R.string.settings_section_cloud_actions)) {
        MobileSettingsRow(
            icon = Icons.Default.Sync,
            title = stringResource(R.string.settings_force_sync),
            subtitle = uiState.lastCloudSyncStatus?.localizedText()
                ?: stringResource(R.string.settings_cloud_manual_sync_sub),
            value = if (uiState.isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
            isFocused = false,
            showDivider = true,
            onClick = { handleCloudAction { viewModel.forceCloudSyncNow() } }
        )
        MobileSettingsRow(
            icon = Icons.Default.Upload,
            title = stringResource(R.string.settings_force_push),
            subtitle = stringResource(R.string.settings_force_push_desc),
            value = if (uiState.isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_action_push),
            isFocused = false,
            showDivider = true,
            onClick = { handleCloudAction { viewModel.forceCloudPushOnly() } }
        )
        MobileSettingsRow(
            icon = Icons.Default.Download,
            title = stringResource(R.string.settings_force_pull),
            subtitle = stringResource(R.string.settings_force_pull_desc),
            value = if (uiState.isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_action_pull),
            isFocused = false,
            showDivider = false,
            onClick = { handleCloudAction { showForcePullConfirmDialog = true } }
        )
    }

    // Section 4: ACCOUNT SECURITY & DELETION
    MobileSettingsCategory(title = stringResource(R.string.settings_section_account_security)) {
        MobileSettingsRow(
            icon = Icons.Default.Delete,
            title = stringResource(R.string.settings_account_data_deletion),
            subtitle = stringResource(R.string.settings_account_data_deletion_desc),
            value = stringResource(R.string.settings_open),
            isExternalLink = true,
            isFocused = false,
            showDivider = false,
            onClick = { openExternalUrl(context, ACCOUNT_DELETION_URL) }
        )
    }
}

private enum class Zone {
    SIDEBAR, SECTION, CONTENT
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun UnknownSourcesModal(
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var focusedIndex by remember { mutableIntStateOf(1) }
    val focusRequester = remember { FocusRequester() }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
        BackHandler {
            onDismiss()
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (LocalDeviceType.current.isTouchDevice()) Modifier.fillMaxWidth(0.92f).widthIn(max = 600.dp)
                        else Modifier.width(620.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (LocalDeviceType.current.isTouchDevice()) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> { onDismiss(); true }
                            Key.DirectionLeft -> { focusedIndex = 0; true }
                            Key.DirectionRight -> { focusedIndex = 1; true }
                            Key.Enter, Key.DirectionCenter -> {
                                if (focusedIndex == 0) onDismiss() else onOpenSettings()
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                Text(stringResource(R.string.settings_allow_unknown_sources), style = ArflixTypography.sectionTitle, color = TextPrimary)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    stringResource(R.string.settings_allow_unknown_sources_desc),
                    style = ArflixTypography.body,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    UpdateActionButton(stringResource(R.string.close), focusedIndex == 0, onDismiss)
                    UpdateActionButton(stringResource(R.string.settings_open_settings), focusedIndex == 1, onOpenSettings, highlighted = true)
                }
            }
        }
    }
}

@Composable
private fun UpdateActionButton(
    label: String,
    isFocused: Boolean,
    onClick: () -> Unit,
    highlighted: Boolean = false,
    enabled: Boolean = true
) {
    val accent = resolveAccentColor(fallback = Pink)
    val background = when {
        !enabled -> Color.White.copy(alpha = 0.06f)
        highlighted -> accent.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val textColor = when {
        !enabled -> TextSecondary.copy(alpha = 0.6f)
        highlighted -> Color.White
        isFocused -> TextPrimary
        else -> TextSecondary
    }
    val borderColor = when {
        !enabled -> Color.White.copy(alpha = 0.1f)
        isFocused -> accent
        highlighted -> accent.copy(alpha = 0.4f)
        else -> Color.White.copy(alpha = 0.12f)
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background, RoundedCornerShape(12.dp))
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = ArflixTypography.button,
            color = textColor
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsSectionItem(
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
private fun TvSettingsSectionHeader(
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

@Composable
private fun navigationVisibilityTitle(section: String): String = stringResource(when (section) {
    "search" -> R.string.navigation_show_search
    "watchlist" -> R.string.navigation_show_library
    "news" -> R.string.navigation_show_news
    "music" -> R.string.navigation_show_music_tv
    "music_phone" -> R.string.navigation_show_music_phone
    else -> R.string.navigation_show_tv
})

@Composable
private fun TvGeneralSettingsRows(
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
    netflixHomeBackdrop: Boolean = false,
    onHomeStyleCycle: () -> Unit = {},
    watchlistOnHome: Boolean = false,
    comingUpOnHome: Boolean = false,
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
    onClearPlaybackCacheClick: () -> Unit = {},
    onPlaybackCompatibilityClick: () -> Unit = {},
    onStorageClick: () -> Unit = {},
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
                        SettingsToggleRow(navigationVisibilityTitle(section), stringResource(R.string.settings_profile_scoped),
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
                        stringResource(R.string.auto_source_failover_desc), autoSourceFailover,
                        focusedIndex == localIndex, onAutoSourceFailoverToggle, Modifier.settingsFocusSlot(localIndex)) }
                    EXTERNAL_PLAYER_ROW -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.external_player),
                        stringResource(R.string.external_player_desc), externalPlayer,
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
                    8 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.subtitle_stylized), stringResource(R.string.subtitle_stylized_desc), subtitleStylized, focusedIndex == localIndex, { onSubtitleStylizedToggle() }, Modifier.settingsFocusSlot(localIndex)) }
                    9 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.filter_subtitles), stringResource(R.string.filter_subtitles_desc), filterSubtitlesByLanguage, focusedIndex == localIndex, onFilterSubtitlesByLanguageToggle, Modifier.settingsFocusSlot(localIndex)) }
                    45 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.use_forced_subtitles), stringResource(R.string.use_forced_subtitles_desc), useForcedSubtitles, focusedIndex == localIndex, onUseForcedSubtitlesToggle, Modifier.settingsFocusSlot(localIndex)) }
                    BILINGUAL_SUBTITLES_ROW -> SettingsRecomposeScope(placement) { com.arflix.tv.ui.screens.player.subtitles.bilingual.BilingualTvSettingsRow(
                        isFocused = focusedIndex == localIndex,
                        onClick = onBilingualSubtitlesClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    10 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.auto_play_next_title), stringResource(R.string.auto_play_desc), autoPlayNext, focusedIndex == localIndex, onAutoPlayToggle, Modifier.settingsFocusSlot(localIndex)) }
                    11 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.autoplay), stringResource(R.string.autoplay_desc), autoPlaySingleSource, focusedIndex == localIndex, onAutoPlaySingleSourceToggle, Modifier.settingsFocusSlot(localIndex)) }
                    12 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.HighQuality, stringResource(R.string.auto_play_min_quality), stringResource(R.string.auto_play_quality_desc), autoPlayMinQuality, focusedIndex == localIndex, onAutoPlayMinQualityClick, Modifier.settingsFocusSlot(localIndex)) }
                    43 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.HighQuality, stringResource(R.string.auto_play_max_quality), "", autoPlayMaxQuality, focusedIndex == localIndex, onAutoPlayMaxQualityClick, Modifier.settingsFocusSlot(localIndex)) }
                    44 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Storage, stringResource(R.string.auto_play_max_size), "", if (autoPlayMaxSizeGb == 0) stringResource(R.string.autoplay_unlimited) else "$autoPlayMaxSizeGb GB", focusedIndex == localIndex, onAutoPlayMaxSizeClick, Modifier.settingsFocusSlot(localIndex)) }
                    13 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.trailer_auto_play), stringResource(R.string.trailer_desc), trailerAutoPlay, focusedIndex == localIndex, onTrailerAutoPlayToggle, Modifier.settingsFocusSlot(localIndex)) }
                    14 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.trailer_sound), stringResource(R.string.trailer_sound_desc), trailerSoundEnabled, focusedIndex == localIndex, onTrailerSoundEnabledToggle, Modifier.settingsFocusSlot(localIndex)) }
                    15 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Movie, stringResource(R.string.frame_rate), stringResource(R.string.frame_rate_desc), frameRateMatchingMode, focusedIndex == localIndex, onFrameRateMatchingClick, Modifier.settingsFocusSlot(localIndex)) }
                    16 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.HighQuality, stringResource(R.string.quality_filters), stringResource(R.string.quality_filters_desc), qualityFilterValue, focusedIndex == localIndex, onQualityFiltersClick, Modifier.settingsFocusSlot(localIndex)) }
                    17 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Widgets,
                        title = stringResource(R.string.card_layout),
                        subtitle = stringResource(
                            if (netflixHomeStyle) R.string.card_layout_netflix_exception_desc else R.string.card_layout_desc
                        ),
                        value = cardLayoutMode,
                        isFocused = focusedIndex == localIndex,
                        onClick = onCardLayoutToggle,
                        modifier = Modifier.settingsFocusSlot(localIndex)
                    ) }
                    18 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Settings,
                        title = stringResource(R.string.ui_mode),
                        subtitle = stringResource(R.string.ui_mode_desc),
                        value = when (deviceModeOverride) {
                            "tv" -> "TV"
                            "tablet" -> stringResource(R.string.settings_mode_tablet)
                            "phone" -> stringResource(R.string.settings_mode_phone)
                            else -> stringResource(R.string.auto)
                        },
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
                        subtitle = stringResource(R.string.anime_episode_structuring_desc),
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
                    36 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.smooth_scrolling), stringResource(R.string.smooth_scrolling_desc), smoothScrolling, focusedIndex == localIndex, onSmoothScrollingToggle, Modifier.settingsFocusSlot(localIndex)) }
                    23 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.spoiler_blur), stringResource(R.string.spoiler_blur_desc), spoilerBlurEnabled, focusedIndex == localIndex, onSpoilerBlurToggle, Modifier.settingsFocusSlot(localIndex)) }
                    24 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Palette, stringResource(R.string.accent_color), stringResource(R.string.accent_color_desc), accentColor, focusedIndex == localIndex, onAccentColorClick, Modifier.settingsFocusSlot(localIndex), valueColor = accentColorFromName(accentColor)) }
                    25 -> SettingsRecomposeScope(placement) { SettingsRow(Icons.Default.Language, stringResource(R.string.dns_provider), stringResource(R.string.dns_desc), dnsProvider, focusedIndex == localIndex, onDnsProviderClick, Modifier.settingsFocusSlot(localIndex)) }
                    26 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.show_loading_stats), stringResource(R.string.show_loading_stats_desc), showLoadingStats, focusedIndex == localIndex, onShowLoadingStatsToggle, Modifier.settingsFocusSlot(localIndex)) }
                    27 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.VolumeUp,
                        title = stringResource(R.string.volume_boost),
                        subtitle = stringResource(R.string.volume_boost_desc),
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
                        val billboardContext = LocalContext.current
                        val billboard by remember(billboardContext) { com.arflix.tv.ui.screens.home.HomeBillboardPrefs.config(billboardContext) }.collectAsState()
                        SettingsRow(
                            icon = Icons.Default.Widgets,
                            title = stringResource(R.string.home_billboard_setting),
                            subtitle = stringResource(R.string.home_billboard_setting_desc),
                            value = com.arflix.tv.ui.screens.home.homeBillboardSummary(billboard),
                            isFocused = focusedIndex == localIndex,
                            onClick = onHomeBillboardClick,
                            modifier = Modifier.settingsFocusSlot(localIndex).dimmedSettingsRow(!(netflixHomeStyle && !netflixHomeBackdrop))
                        )
                    }
                    50 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.watchlist_on_home), stringResource(R.string.watchlist_on_home_desc), watchlistOnHome, focusedIndex == localIndex, onWatchlistOnHomeToggle, Modifier.settingsFocusSlot(localIndex)) }
                    59 -> SettingsRecomposeScope(placement) { SettingsToggleRow(stringResource(R.string.coming_up_on_home), stringResource(R.string.coming_up_on_home_desc), comingUpOnHome, focusedIndex == localIndex, onComingUpOnHomeToggle, Modifier.settingsFocusSlot(localIndex)) }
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
                            subtitle = stringResource(R.string.playback_buffer_vod_desc),
                            value = playbackBufferLabel(size),
                            isFocused = focusedIndex == localIndex,
                            onClick = { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleVod(bufferContext) },
                            modifier = Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    LIVE_BUFFER_ROW -> SettingsRecomposeScope(placement) {
                        val bufferContext = LocalContext.current
                        val size by remember(bufferContext) { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.live(bufferContext) }.collectAsState()
                        SettingsRow(
                            icon = Icons.Default.LiveTv,
                            title = stringResource(R.string.playback_buffer_live),
                            subtitle = stringResource(R.string.playback_buffer_live_desc),
                            value = playbackBufferLabel(size),
                            isFocused = focusedIndex == localIndex,
                            onClick = { com.arflix.tv.ui.screens.player.PlaybackBufferPrefs.cycleLive(bufferContext) },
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
                            onClick = { com.arflix.tv.ui.screens.tv.live.LiveTimeshiftPrefs.cycle(timeshiftContext) },
                            modifier = Modifier.settingsFocusSlot(localIndex)
                        )
                    }
                    ADDON_PUBLIC_GUIDE_ROW -> SettingsRecomposeScope(placement) {
                        val guideContext = LocalContext.current
                        val guideEnabled by remember(guideContext) { com.arflix.tv.data.repository.AddonGuidePrefs.enabled(guideContext) }.collectAsState()
                        SettingsToggleRow(stringResource(R.string.addon_public_guide),
                            stringResource(R.string.addon_public_guide_desc), guideEnabled,
                            focusedIndex == localIndex, { com.arflix.tv.data.repository.AddonGuidePrefs.setEnabled(guideContext, it) },
                            Modifier.settingsFocusSlot(localIndex))
                    }
                    54 -> SettingsRecomposeScope(placement) { SettingsRow(
                        icon = Icons.Default.Delete,
                        title = stringResource(R.string.clear_playback_cache),
                        subtitle = stringResource(R.string.clear_playback_cache_desc),
                        value = "",
                        isFocused = focusedIndex == localIndex,
                        onClick = onClearPlaybackCacheClick,
                        modifier = Modifier.settingsFocusSlot(localIndex)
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

private fun formatPlaybackCacheBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> String.format(java.util.Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
    bytes >= 1L shl 20 -> String.format(java.util.Locale.US, "%.0f MB", bytes / (1024.0 * 1024))
    else -> "0 MB"
}

/** The chosen size, or the free-space cap when that is smaller than the choice. */
@Composable
private fun playbackCacheLimitLabel(limitGb: Int, maxAllowedBytes: Long): String {
    val chosenBytes = limitGb.toLong() shl 30
    return if (maxAllowedBytes in 1 until chosenBytes) {
        stringResource(R.string.playback_cache_limited, formatPlaybackCacheBytes(maxAllowedBytes))
    } else {
        "$limitGb GB"
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GeneralSettings(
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
    subtitleSize: String = "Medium",
    subtitleColor: String = "White",
    subtitleOffset: String = "Low",
    subtitleStyle: String = "Bold",
    deviceModeOverride: String = "auto",
    skipProfileSelection: Boolean = false,
    oledBlackBackground: Boolean = false,
    clockFormat: String = "24h",
    showBudget: Boolean = true,
    showEpisodeRatings: Boolean = false,
    animeStructuringStyle: AnimeStructuringStyle = AnimeStructuringStyle.BROADCAST,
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
    onDeviceModeClick: () -> Unit = {},
    onContentLanguageClick: () -> Unit = {},
    onSkipProfileSelectionToggle: (Boolean) -> Unit = {},
    onOledBlackBackgroundToggle: (Boolean) -> Unit = {},
    onClockFormatClick: () -> Unit = {},
    onShowBudgetToggle: (Boolean) -> Unit = {},
    onShowEpisodeRatingsToggle: (Boolean) -> Unit = {},
    onAnimeStructuringStyleToggle: () -> Unit = {},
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
    onSubtitleFontClick: () -> Unit = {},
    subtitleStylized: Boolean = true,
    onSubtitleStylizedToggle: () -> Unit = {},
    filterSubtitlesByLanguage: Boolean = true,
    onFilterSubtitlesByLanguageToggle: (Boolean) -> Unit = {},
    onTrailerAutoPlayToggle: (Boolean) -> Unit = {},
    onTrailerSoundEnabledToggle: (Boolean) -> Unit = {},
    qualityFilterValue: String = "OFF",
    onQualityFiltersClick: () -> Unit = {},
    subtitleAiEnabled: Boolean = false,
    subtitleAiAutoSelect: Boolean = false,
    subtitleAiFindBestMatch: Boolean = false,
    subtitleAiApiKey: String = "",
    subtitleAiModel: com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel = com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GROQ_LLAMA_70B,
    subtitleRemoveHearingImpaired: Boolean = true,
    onSubtitleAiEnabledToggle: (Boolean) -> Unit = {},
    onSubtitleAiModelClick: () -> Unit = {},
    onSubtitleAiAutoSelectToggle: (Boolean) -> Unit = {},
    onSubtitleAiFindBestMatchToggle: (Boolean) -> Unit = {},
    onSubtitleRemoveHearingImpairedToggle: (Boolean) -> Unit = {},
    onSubtitleAiApiKeyClick: () -> Unit = {},
    onSubtitleAiQrClick: () -> Unit = {},
    customUserAgent: String = "",
    onCustomUserAgentClick: () -> Unit = {}
) {
    Column {
        // ── Language & Subtitles ──
        Text(
            text = stringResource(R.string.language_and_subtitles),
            style = ArflixTypography.caption.copy(fontSize = 11.sp, letterSpacing = 0.8.sp),
            color = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )

        SettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.app_language),
            subtitle = stringResource(R.string.app_language_desc),
            value = TMDB_LANGUAGES.firstOrNull { it.first == contentLanguage }?.second ?: contentLanguage,
            isFocused = focusedIndex == 0,
            onClick = onContentLanguageClick,
            modifier = Modifier.settingsFocusSlot(0)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.default_subtitle),
            subtitle = stringResource(R.string.subtitle_desc),
            value = defaultSubtitle,
            isFocused = focusedIndex == 1,
            onClick = onSubtitleClick,
            modifier = Modifier.settingsFocusSlot(1)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.secondary_subtitle),
            subtitle = stringResource(R.string.secondary_subtitle_desc),
            value = secondarySubtitle,
            isFocused = focusedIndex == 2,
            onClick = onSecondarySubtitleClick,
            modifier = Modifier.settingsFocusSlot(2)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.VolumeUp,
            title = stringResource(R.string.default_audio),
            subtitle = stringResource(R.string.audio_desc),
            value = defaultAudioLanguage,
            isFocused = focusedIndex == 3,
            onClick = onAudioLanguageClick,
            modifier = Modifier.settingsFocusSlot(3)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.subtitle_size),
            subtitle = stringResource(R.string.subtitle_size_desc),
            value = subtitleSize,
            isFocused = focusedIndex == 4,
            onClick = onSubtitleSizeClick,
            modifier = Modifier.settingsFocusSlot(4)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.subtitle_color),
            subtitle = stringResource(R.string.subtitle_color_desc),
            value = subtitleColor,
            isFocused = focusedIndex == 5,
            onClick = onSubtitleColorClick,
            modifier = Modifier.settingsFocusSlot(5)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.subtitle_offset),
            subtitle = stringResource(R.string.subtitle_offset_desc),
            value = subtitleOffset,
            isFocused = focusedIndex == 6,
            onClick = onSubtitleOffsetClick,
            modifier = Modifier.settingsFocusSlot(6)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Subtitles,
            title = stringResource(R.string.subtitle_style),
            subtitle = stringResource(R.string.subtitle_style_desc),
            value = subtitleStyle,
            isFocused = focusedIndex == 7,
            onClick = onSubtitleStyleClick,
            modifier = Modifier.settingsFocusSlot(7)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.subtitle_stylized),
            subtitle = stringResource(R.string.subtitle_stylized_desc),
            isEnabled = subtitleStylized,
            isFocused = focusedIndex == 8,
            onToggle = { onSubtitleStylizedToggle() },
            modifier = Modifier.settingsFocusSlot(8)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.filter_subtitles),
            subtitle = stringResource(R.string.filter_subtitles_desc),
            isEnabled = filterSubtitlesByLanguage,
            isFocused = focusedIndex == 9,
            onToggle = onFilterSubtitlesByLanguageToggle,
            modifier = Modifier.settingsFocusSlot(9)
        )

        // ── Playback ──
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.playback),
            style = ArflixTypography.caption.copy(fontSize = 11.sp, letterSpacing = 0.8.sp),
            color = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )

        SettingsToggleRow(
            title = stringResource(R.string.auto_play_next_title),
            subtitle = stringResource(R.string.auto_play_desc),
            isEnabled = autoPlayNext,
            isFocused = focusedIndex == 10,
            onToggle = onAutoPlayToggle,
            modifier = Modifier.settingsFocusSlot(10)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.autoplay),
            subtitle = stringResource(R.string.autoplay_desc),
            isEnabled = autoPlaySingleSource,
            isFocused = focusedIndex == 11,
            onToggle = onAutoPlaySingleSourceToggle,
            modifier = Modifier.settingsFocusSlot(11)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.HighQuality,
            title = stringResource(R.string.auto_play_min_quality),
            subtitle = stringResource(R.string.auto_play_quality_desc),
            value = autoPlayMinQuality,
            isFocused = focusedIndex == 12,
            onClick = onAutoPlayMinQualityClick,
            modifier = Modifier.settingsFocusSlot(12)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.trailer_auto_play),
            subtitle = stringResource(R.string.trailer_desc),
            isEnabled = trailerAutoPlay,
            isFocused = focusedIndex == 13,
            onToggle = onTrailerAutoPlayToggle,
            modifier = Modifier.settingsFocusSlot(13)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.trailer_sound),
            subtitle = stringResource(R.string.trailer_sound_desc),
            isEnabled = trailerSoundEnabled,
            isFocused = focusedIndex == 14,
            onToggle = onTrailerSoundEnabledToggle,
            modifier = Modifier.settingsFocusSlot(14)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Movie,
            title = stringResource(R.string.frame_rate),
            subtitle = stringResource(R.string.frame_rate_desc),
            value = frameRateMatchingMode,
            isFocused = focusedIndex == 15,
            onClick = onFrameRateMatchingClick,
            modifier = Modifier.settingsFocusSlot(15)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.HighQuality,
            title = stringResource(R.string.quality_filters),
            subtitle = stringResource(R.string.quality_filters_desc),
            value = qualityFilterValue,
            isFocused = focusedIndex == 16,
            onClick = onQualityFiltersClick,
            modifier = Modifier.settingsFocusSlot(16)
        )

        // ── Interface ──
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.interface_label),
            style = ArflixTypography.caption.copy(fontSize = 11.sp, letterSpacing = 0.8.sp),
            color = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )

        SettingsRow(
            icon = Icons.Default.Widgets,
            title = stringResource(R.string.card_layout),
            subtitle = stringResource(R.string.card_layout_desc),
            value = cardLayoutMode,
            isFocused = focusedIndex == 17,
            onClick = onCardLayoutToggle,
            modifier = Modifier.settingsFocusSlot(17)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Settings,
            title = stringResource(R.string.ui_mode),
            subtitle = stringResource(R.string.ui_mode_desc),
            value = when (deviceModeOverride) {
                "tv" -> "TV"
                "tablet" -> "Tablet"
                "phone" -> "Phone"
                else -> "Auto"
            },
            isFocused = focusedIndex == 18,
            onClick = onDeviceModeClick,
            modifier = Modifier.settingsFocusSlot(18)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.skip_profile),
            subtitle = stringResource(R.string.skip_profile_desc),
            isEnabled = skipProfileSelection,
            isFocused = focusedIndex == 19,
            onToggle = onSkipProfileSelectionToggle,
            modifier = Modifier.settingsFocusSlot(19)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.oled_black_background),
            subtitle = stringResource(R.string.oled_black_background_desc),
            isEnabled = oledBlackBackground,
            isFocused = focusedIndex == 20,
            onToggle = onOledBlackBackgroundToggle,
            modifier = Modifier.settingsFocusSlot(20)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Schedule,
            title = stringResource(R.string.clock_format),
            subtitle = stringResource(R.string.clock_format_desc),
            value = if (clockFormat == "12h") stringResource(R.string.settings_clock_12h) else stringResource(R.string.settings_clock_24h),
            isFocused = focusedIndex == 21,
            onClick = onClockFormatClick,
            modifier = Modifier.settingsFocusSlot(21)
        )
        Spacer(modifier = Modifier.height(10.dp))
        // Home hero controls — issue #72. The movie Budget line on the hero banner
        // makes the metadata row noisy on small screens and some users want to hide it.
        SettingsToggleRow(
            title = stringResource(R.string.show_budget),
            subtitle = stringResource(R.string.show_budget_desc),
            isEnabled = showBudget,
            isFocused = focusedIndex == 22,
            onToggle = onShowBudgetToggle,
            modifier = Modifier.settingsFocusSlot(22)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.show_episode_ratings),
            subtitle = stringResource(R.string.show_episode_ratings_desc),
            isEnabled = showEpisodeRatings,
            isFocused = focusedIndex == 41,
            onToggle = onShowEpisodeRatingsToggle,
            modifier = Modifier.settingsFocusSlot(41)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.SwapHoriz,
            title = stringResource(R.string.anime_episode_structuring),
            subtitle = stringResource(R.string.anime_episode_structuring_desc),
            value = stringResource(
                if (animeStructuringStyle == AnimeStructuringStyle.BROADCAST)
                    R.string.anime_structuring_broadcast
                else
                    R.string.anime_structuring_standard
            ),
            isFocused = focusedIndex == 46,
            onClick = onAnimeStructuringStyleToggle,
            modifier = Modifier.settingsFocusSlot(46)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.spoiler_blur),
            subtitle = stringResource(R.string.spoiler_blur_desc),
            isEnabled = spoilerBlurEnabled,
            isFocused = focusedIndex == 23,
            onToggle = onSpoilerBlurToggle,
            modifier = Modifier.settingsFocusSlot(23)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Palette,
            title = stringResource(R.string.accent_color),
            subtitle = stringResource(R.string.accent_color_desc),
            value = accentColor,
            isFocused = focusedIndex == 24,
            onClick = onAccentColorClick,
            modifier = Modifier.settingsFocusSlot(24)
        )

        // ── Network ──
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.network),
            style = ArflixTypography.caption.copy(fontSize = 11.sp, letterSpacing = 0.8.sp),
            color = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )

        SettingsRow(
            icon = Icons.Default.Language,
            title = stringResource(R.string.dns_provider),
            subtitle = stringResource(R.string.dns_desc),
            value = dnsProvider,
            isFocused = focusedIndex == 25,
            onClick = onDnsProviderClick,
            modifier = Modifier.settingsFocusSlot(25)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.show_loading_stats),
            subtitle = stringResource(R.string.show_loading_stats_desc),
            isEnabled = showLoadingStats,
            isFocused = focusedIndex == 26,
            onToggle = onShowLoadingStatsToggle,
            modifier = Modifier.settingsFocusSlot(26)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.Language,
            title = stringResource(R.string.custom_user_agent),
            subtitle = stringResource(R.string.custom_user_agent_desc),
            value = formatUserAgentPreview(customUserAgent, 30),
            isFocused = focusedIndex == 35,
            onClick = onCustomUserAgentClick,
            modifier = Modifier.settingsFocusSlot(35)
        )

        // ── Audio ──
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.audio),
            style = ArflixTypography.caption.copy(fontSize = 11.sp, letterSpacing = 0.8.sp),
            color = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )

        SettingsRow(
            icon = Icons.Default.VolumeUp,
            title = stringResource(R.string.volume_boost),
            subtitle = stringResource(R.string.volume_boost_desc),
            value = when (volumeBoostDb) {
                0 -> stringResource(R.string.off)
                else -> "+${volumeBoostDb} dB"
            },
            isFocused = focusedIndex == 27,
            onClick = onVolumeBoostClick,
            modifier = Modifier.settingsFocusSlot(27)
        )

        // ── AI Subtitles ──
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.ai_subtitles_section),
            style = ArflixTypography.caption.copy(fontSize = 11.sp, letterSpacing = 0.8.sp),
            color = TextSecondary.copy(alpha = 0.5f),
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
        )
        SettingsToggleRow(
            title = stringResource(R.string.ai_subtitle_translation_title),
            subtitle = stringResource(R.string.ai_subtitle_translation_desc),
            isEnabled = subtitleAiEnabled,
            isFocused = focusedIndex == 28,
            onToggle = onSubtitleAiEnabledToggle,
            modifier = Modifier.settingsFocusSlot(28)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.AutoAwesome,
            title = stringResource(R.string.ai_model_title),
            subtitle = aiModelSubtitle(),
            value = aiModelLabel(subtitleAiModel),
            isFocused = focusedIndex == 29,
            onClick = onSubtitleAiModelClick,
            modifier = Modifier.settingsFocusSlot(29).alpha(if (subtitleAiEnabled) 1f else 0.4f)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.ai_auto_select_title),
            subtitle = stringResource(R.string.ai_auto_select_desc),
            isEnabled = subtitleAiAutoSelect,
            isFocused = focusedIndex == 30,
            onToggle = onSubtitleAiAutoSelectToggle,
            modifier = Modifier.settingsFocusSlot(30).alpha(if (subtitleAiEnabled) 1f else 0.4f)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsToggleRow(
            title = stringResource(R.string.ai_remove_hi_title),
            subtitle = stringResource(R.string.ai_remove_hi_desc),
            isEnabled = subtitleRemoveHearingImpaired,
            isFocused = focusedIndex == 31,
            onToggle = onSubtitleRemoveHearingImpairedToggle,
            modifier = Modifier.settingsFocusSlot(31).alpha(if (subtitleAiEnabled) 1f else 0.4f)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.VpnKey,
            title = stringResource(R.string.ai_api_key_title),
            subtitle = stringResource(R.string.ai_api_key_desc),
            value = maskAiApiKey(subtitleAiApiKey, stringResource(R.string.ai_key_not_set)),
            isFocused = focusedIndex == 32,
            onClick = onSubtitleAiApiKeyClick,
            modifier = Modifier.settingsFocusSlot(32).alpha(if (subtitleAiEnabled) 1f else 0.4f)
        )
        Spacer(modifier = Modifier.height(10.dp))
        SettingsRow(
            icon = Icons.Default.QrCode,
            title = stringResource(R.string.ai_scan_qr_title),
            subtitle = stringResource(R.string.ai_scan_qr_desc),
            value = "",
            isFocused = focusedIndex == 33,
            onClick = onSubtitleAiQrClick,
            modifier = Modifier.settingsFocusSlot(33).alpha(if (subtitleAiEnabled) 1f else 0.4f)
        )
        if (subtitleAiEnabled) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = aiModelDisclaimer(subtitleAiModel),
                style = ArflixTypography.caption.copy(fontSize = 11.sp),
                color = TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp)
            )
        }
    }
}

private fun maskAiApiKey(key: String, notSetLabel: String = "Not set"): String {
    val trimmed = key.trim()
    if (trimmed.isBlank()) return notSetLabel
    // Same prefix rules as the model switch, so the label and the model can't disagree.
    val provider = when (com.arflix.tv.ui.screens.player.subtitles.subtitleAiModelForKey(trimmed)) {
        com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GROQ_LLAMA_70B -> "Groq · "
        com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GEMINI_FLASH_25 -> "Gemini · "
        com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.CLAUDE_HAIKU -> "Claude · "
        null -> ""
    }
    val masked = if (trimmed.length <= 4) "••••" else "••••${trimmed.takeLast(4)}"
    return "$provider$masked"
}

@Composable
private fun AiModelDialog(
    currentModel: com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel,
    /** null: included with ARVIO Premium. */
    onModelSelected: (com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel?) -> Unit,
    onDismiss: () -> Unit
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val premiumSelected = rememberPremiumAiSelected()
    val options = listOf(
        Triple(null, stringResource(R.string.ai_premium_model), stringResource(R.string.ai_premium_model_note)),
        Triple(com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GROQ_LLAMA_70B, "Groq – GPT-OSS 120B", stringResource(R.string.ai_groq_model_note)),
        Triple(com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GEMINI_FLASH_25, "Google – Gemini 3.5 Flash Lite", stringResource(R.string.ai_gemini_model_note)),
        Triple(com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.CLAUDE_HAIKU, "Anthropic – Claude Haiku 5.5", stringResource(R.string.ai_claude_model_note))
    )
    BackHandler { onDismiss() }
    com.arflix.tv.ui.theme.MotionDialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .then(
                    if (isMobile) Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    else Modifier.width(480.dp)
                )
                .clip(RoundedCornerShape(16.dp))
                .background(BackgroundElevated)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Text(
                    text = stringResource(R.string.ai_model_title),
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.ai_model_dialog_subtitle),
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                options.forEach { (model, label, note) ->
                    val focusRequester = remember { FocusRequester() }
                    val isSelected = if (premiumSelected) model == null else model == currentModel
                    Surface(
                        onClick = { onModelSelected(model) },
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                            .focusRequester(focusRequester)
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { onModelSelected(model) })
                            },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = if (isSelected) Pink.copy(alpha = 0.15f) else BackgroundElevated,
                            focusedContainerColor = Pink.copy(alpha = 0.25f)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = label, style = ArflixTypography.cardTitle, color = TextPrimary)
                                Text(text = note, style = ArflixTypography.caption, color = TextSecondary)
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = Pink,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiApiKeyDialog(
    currentKey: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    model: com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel = com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GROQ_LLAMA_70B
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    var value by remember(currentKey) { mutableStateOf(currentKey) }
    val inputFocusRequester = remember { FocusRequester() }
    val placeholder = when (model) {
        com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GROQ_LLAMA_70B -> "gsk_..."
        com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GEMINI_FLASH_25 -> "AIzaSy..."
        com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.CLAUDE_HAIKU -> "sk-ant-..."
    }
    BackHandler { onDismiss() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        inputFocusRequester.requestFocus()
    }
    com.arflix.tv.ui.theme.MotionDialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .then(
                    if (isMobile) Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    else Modifier.width(520.dp)
                )
                .clip(RoundedCornerShape(16.dp))
                .background(BackgroundElevated)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Text(text = stringResource(R.string.ai_api_key_title), style = ArflixTypography.sectionTitle, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(
                        when (model) {
                            com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GROQ_LLAMA_70B -> R.string.ai_api_key_dialog_subtitle_groq
                            com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GEMINI_FLASH_25 -> R.string.ai_api_key_dialog_subtitle_gemini
                            com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.CLAUDE_HAIKU -> R.string.ai_api_key_dialog_subtitle_claude
                        }
                    ),
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = { Text(placeholder, color = TextSecondary.copy(alpha = 0.4f)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(inputFocusRequester),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = Pink,
                        unfocusedBorderColor = TextSecondary.copy(alpha = 0.3f)
                    )
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val cancelFocus = remember { FocusRequester() }
                    val saveFocus = remember { FocusRequester() }
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).focusRequester(cancelFocus).pointerInput(Unit) {
                            detectTapGestures(onTap = { onDismiss() })
                        },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = BackgroundElevated,
                            focusedContainerColor = BackgroundElevated.copy(alpha = 0.8f)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        border = ClickableSurfaceDefaults.border(
                            border = androidx.tv.material3.Border(
                                border = androidx.compose.foundation.BorderStroke(1.dp, TextSecondary.copy(alpha = 0.3f))
                            )
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = TextSecondary
                        )
                    }
                    Surface(
                        onClick = { onSave(value) },
                        modifier = Modifier.weight(1f).focusRequester(saveFocus).pointerInput(Unit) {
                            detectTapGestures(onTap = { onSave(value) })
                        },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Pink.copy(alpha = 0.15f),
                            focusedContainerColor = Pink.copy(alpha = 0.3f)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp))
                    ) {
                        Text(
                            text = stringResource(R.string.save),
                            modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = Pink
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomUserAgentDialog(
    currentValue: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    SettingsTextInputDialog(
        title = stringResource(R.string.custom_user_agent),
        description = stringResource(R.string.custom_user_agent_desc),
        placeholder = OkHttpProvider.DEFAULT_USER_AGENT,
        currentValue = currentValue,
        onSave = onSave,
        onDismiss = onDismiss,
    )
}

/** Custom poster URL template (issue #1209); an invalid URL shows an error instead of saving. */
@Composable
private fun CustomPosterTemplateDialog(
    currentValue: String,
    onSave: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    var invalid by remember { mutableStateOf(false) }
    SettingsTextInputDialog(
        title = stringResource(R.string.custom_poster_template),
        description = stringResource(R.string.custom_poster_template_help),
        placeholder = "https://example.com/{type}/{shape}/{imdb}.jpg",
        currentValue = currentValue,
        error = if (invalid) stringResource(R.string.custom_poster_template_invalid) else null,
        onSave = { value -> invalid = !onSave(value) },
        onDismiss = onDismiss,
    )
}

@Composable
private fun SettingsTextInputDialog(
    title: String,
    description: String,
    placeholder: String,
    currentValue: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    error: String? = null,
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    var value by remember(currentValue) { mutableStateOf(currentValue) }
    val inputFocusRequester = remember { FocusRequester() }
    BackHandler { onDismiss() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(100)
        inputFocusRequester.requestFocus()
    }
    com.arflix.tv.ui.theme.MotionDialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .then(
                    if (isMobile) Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    else Modifier.width(520.dp)
                )
                .clip(RoundedCornerShape(16.dp))
                .background(BackgroundElevated)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Text(text = title, style = ArflixTypography.sectionTitle, color = TextPrimary)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = description,
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                androidx.compose.material3.OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    placeholder = { Text(placeholder, color = TextSecondary.copy(alpha = 0.4f)) },
                    isError = error != null,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().focusRequester(inputFocusRequester),
                    colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        errorTextColor = TextPrimary,
                        errorCursorColor = TextPrimary,
                        focusedBorderColor = Pink,
                        unfocusedBorderColor = TextSecondary.copy(alpha = 0.3f)
                    )
                )
                if (error != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(text = error, style = ArflixTypography.caption, color = androidx.compose.ui.graphics.Color(0xFFFF6B6B))
                }
                Spacer(modifier = Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val cancelFocus = remember { FocusRequester() }
                    val saveFocus = remember { FocusRequester() }
                    Surface(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f).focusRequester(cancelFocus).pointerInput(Unit) {
                            detectTapGestures(onTap = { onDismiss() })
                        },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = BackgroundElevated,
                            focusedContainerColor = BackgroundElevated.copy(alpha = 0.8f)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        border = ClickableSurfaceDefaults.border(
                            border = androidx.tv.material3.Border(
                                border = androidx.compose.foundation.BorderStroke(1.dp, TextSecondary.copy(alpha = 0.3f))
                            )
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = TextSecondary
                        )
                    }
                    Surface(
                        onClick = { onSave(value) },
                        modifier = Modifier.weight(1f).focusRequester(saveFocus).pointerInput(Unit) {
                            detectTapGestures(onTap = { onSave(value) })
                        },
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Pink.copy(alpha = 0.15f),
                            focusedContainerColor = Pink.copy(alpha = 0.25f)
                        ),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                        border = ClickableSurfaceDefaults.border(
                            border = androidx.tv.material3.Border(
                                border = androidx.compose.foundation.BorderStroke(1.dp, Pink.copy(alpha = 0.4f))
                            )
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.save),
                            modifier = Modifier.padding(vertical = 12.dp).fillMaxWidth(),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            color = Pink
                        )
                    }
                    LaunchedEffect(Unit) {
                        kotlinx.coroutines.delay(150)
                        inputFocusRequester.requestFocus()
                    }
                }
            }
        }
    }
}

@Composable
private fun AiKeyQrOverlay(
    qrBitmap: android.graphics.Bitmap?,
    serverUrl: String?,
    keyReceived: Boolean = false,
    onClose: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    BackHandler { onClose() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.88f)),
        contentAlignment = Alignment.Center
    ) {
        if (keyReceived) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Pink,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(text = stringResource(R.string.ai_key_saved_title), style = ArflixTypography.sectionTitle, color = TextPrimary)
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = stringResource(R.string.ai_key_saved_subtitle), style = ArflixTypography.caption, color = TextSecondary)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.ai_qr_scan_hint),
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))
                if (qrBitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.settings_cd_qr_code),
                        modifier = Modifier.size(220.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                if (serverUrl != null) {
                    Text(text = serverUrl, style = ArflixTypography.caption, color = TextSecondary.copy(alpha = 0.5f))
                }
                Spacer(modifier = Modifier.height(24.dp))
                Surface(
                    onClick = onClose,
                    modifier = Modifier.focusRequester(focusRequester).pointerInput(Unit) {
                        detectTapGestures(onTap = { onClose() })
                    },
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = BackgroundElevated,
                        contentColor = TextPrimary,
                        focusedContainerColor = Pink,
                        focusedContentColor = contrastingContentColor(Pink)
                    ),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp))
                ) {
                    Text(
                        text = stringResource(R.string.done),
                        modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun HomeServerSettings(
    connections: List<HomeServerConnection>,
    isWorking: Boolean,
    isPlexWorking: Boolean,
    error: String?,
    focusedIndex: Int,
    onConnect: () -> Unit,
    onConnectPlex: () -> Unit,
    onEditConnection: (HomeServerConnection) -> Unit,
    onTest: () -> Unit,
    onDisconnect: () -> Unit
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val hasConnections = connections.isNotEmpty()

    if (isMobile) {
        // Mobile UI: use MobileSettingsCategory/MobileSettingsRow style
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_connections)) {
                MobileSettingsRow(
                    icon = Icons.Default.Cloud,
                    title = stringResource(R.string.settings_add_server),
                    subtitle = stringResource(R.string.settings_add_server_subtitle),
                    value = if (isWorking) stringResource(R.string.settings_working) else if (hasConnections) stringResource(R.string.settings_add_another) else "",
                    isFocused = false,
                    onClick = onConnect
                )
                MobileSettingsRow(
                    icon = Icons.Default.QrCode,
                    title = stringResource(R.string.settings_connect_with_code),
                    subtitle = stringResource(R.string.settings_connect_code_subtitle),
                    value = if (isPlexWorking) stringResource(R.string.settings_waiting) else "",
                    isFocused = false,
                    showDivider = hasConnections,
                    onClick = onConnectPlex
                )
                connections.forEachIndexed { index, connection ->
                    val libraries = connection.collections.count { it.enabled }
                    val description = listOfNotNull(
                        homeServerKindLabel(connection.serverKind).takeIf { it.isNotBlank() },
                        connection.userName.takeIf { it.isNotBlank() },
                        if (libraries > 0) stringResource(R.string.settings_collections_count, libraries) else null
                    ).joinToString("  |  ").ifBlank { connection.serverUrl }
                    MobileSettingsRow(
                        icon = Icons.Default.Cloud,
                        title = connection.displayName.ifBlank { connection.serverName }.ifBlank { connection.serverUrl },
                        subtitle = description,
                        value = "",
                        isFocused = false,
                        showDivider = index < connections.size - 1,
                        onClick = { onEditConnection(connection) }
                    )
                }
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_actions)) {
                MobileSettingsRow(
                    icon = Icons.Default.Settings,
                    title = stringResource(R.string.settings_test_connection),
                    subtitle = if (!hasConnections) stringResource(R.string.settings_connect_server_first) else stringResource(R.string.settings_test_reach_servers),
                    value = "",
                    isFocused = false,
                    onClick = { if (hasConnections) onTest() }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Delete,
                    title = stringResource(R.string.settings_disconnect_all),
                    subtitle = if (!hasConnections) stringResource(R.string.settings_no_server_connected) else stringResource(R.string.settings_remove_all_servers),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = { if (hasConnections) onDisconnect() }
                )
            }
            if (!error.isNullOrBlank()) {
                Text(
                    text = error,
                    style = ArflixTypography.caption.copy(fontSize = 11.sp),
                    color = Color(0xFFFF6B6B),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    } else {
        // TV UI: existing layout
        Column {
            SettingsRow(
                icon = Icons.Default.Cloud,
                title = stringResource(R.string.settings_add_server),
                subtitle = stringResource(R.string.settings_add_server_subtitle),
                value = if (isWorking) stringResource(R.string.settings_working) else if (hasConnections) stringResource(R.string.settings_add_another) else stringResource(R.string.connect),
                isFocused = focusedIndex == 0,
                onClick = onConnect,
                modifier = Modifier.settingsFocusSlot(0)
            )

            Spacer(modifier = Modifier.height(16.dp))

            SettingsActionRow(
                title = stringResource(R.string.settings_connect_with_code),
                description = stringResource(R.string.settings_connect_code_description),
                actionLabel = if (isPlexWorking) stringResource(R.string.settings_waiting) else stringResource(R.string.settings_code),
                isFocused = focusedIndex == 1,
                onClick = onConnectPlex,
                modifier = Modifier.settingsFocusSlot(1)
            )

            connections.forEachIndexed { index, connection ->
                Spacer(modifier = Modifier.height(16.dp))
                val libraries = connection.collections.count { it.enabled }
                val description = listOfNotNull(
                    homeServerKindLabel(connection.serverKind).takeIf { it.isNotBlank() },
                    connection.userName.takeIf { it.isNotBlank() },
                    if (libraries > 0) stringResource(R.string.settings_collections_count, libraries) else null
                ).joinToString("  |  ").ifBlank { connection.serverUrl }

                SettingsActionRow(
                    title = connection.displayName.ifBlank { connection.serverName }.ifBlank { connection.serverUrl },
                    description = description,
                    actionLabel = stringResource(R.string.settings_change),
                    isFocused = focusedIndex == index + 2,
                    onClick = { onEditConnection(connection) },
                    modifier = Modifier.settingsFocusSlot(index + 2)
                )
            }

            val testIndex = connections.size + 2
            val disconnectIndex = connections.size + 3

            Spacer(modifier = Modifier.height(16.dp))

            SettingsActionRow(
                title = stringResource(R.string.settings_test_connection),
                description = if (!hasConnections) stringResource(R.string.settings_connect_server_first) else stringResource(R.string.settings_test_reach_servers),
                actionLabel = if (isWorking) stringResource(R.string.settings_working) else stringResource(R.string.settings_test),
                isFocused = focusedIndex == testIndex,
                onClick = { if (hasConnections) onTest() },
                modifier = Modifier.settingsFocusSlot(testIndex)
            )

            Spacer(modifier = Modifier.height(16.dp))

            SettingsActionRow(
                title = stringResource(R.string.settings_disconnect_all),
                description = if (!hasConnections) stringResource(R.string.settings_no_server_connected) else stringResource(R.string.settings_remove_all_servers),
                actionLabel = stringResource(R.string.settings_remove),
                isFocused = focusedIndex == disconnectIndex,
                onClick = { if (hasConnections) onDisconnect() },
                modifier = Modifier.settingsFocusSlot(disconnectIndex)
            )

            if (!error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = error,
                    style = ArflixTypography.caption,
                    color = Color(0xFFFF6B6B)
                )
            }
        }
    }
}

@Composable
private fun homeServerKindLabel(kind: HomeServerKind): String {
    return when (kind) {
        HomeServerKind.JELLYFIN,
        HomeServerKind.EMBY,
        HomeServerKind.PLEX -> stringResource(R.string.settings_media_server)
        HomeServerKind.UNKNOWN -> ""
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun IptvSettings(
    playlists: List<com.arflix.tv.data.repository.IptvPlaylistEntry>,
    channelCount: Int,
    isLoading: Boolean,
    error: String?,
    statusMessage: String?,
    statusType: ToastType,
    progressText: String?,
    progressPercent: Int,
    focusedIndex: Int,
    focusedActionIndex: Int,
    onFocusedIndexChanged: (Int) -> Unit = {},
    onConfigure: () -> Unit,
    onEditPlaylist: (Int) -> Unit,
    onTogglePlaylist: (Int) -> Unit,
    onMovePlaylistUp: (Int) -> Unit,
    onMovePlaylistDown: (Int) -> Unit,
    onDeletePlaylist: (Int) -> Unit,
    onDeleteSelectedPlaylists: (Set<String>) -> Unit,
    onDeleteSelectedPortals: (Set<String>) -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
    onManageCategories: (String) -> Unit = {},
    sortOrder: String = "provider",
    onSortOrderChange: (String) -> Unit = {},
    stalkerPortals: List<StalkerPortalEntry> = emptyList(),
    onAddStalkerPortal: () -> Unit = {},
    onEditStalkerPortal: (StalkerPortalEntry) -> Unit = {},
    onToggleStalkerPortal: (String) -> Unit = {},
    onMoveStalkerPortalUp: (String) -> Unit = {},
    onMoveStalkerPortalDown: (String) -> Unit = {},
    onRemoveStalkerPortal: (String) -> Unit = {},
    onManageStalkerCategories: (String) -> Unit = {},
    onRenameStalkerPortal: (StalkerPortalEntry) -> Unit = {},
    accountInfo: Map<String, com.arflix.tv.data.repository.IptvAccountInfo> = emptyMap(),
    vodSearchEnabled: Boolean = true,
    onVodSearchToggle: (Boolean) -> Unit = {},
    epgVodActionsEnabled: Boolean = true,
    onEpgVodActionsToggle: (Boolean) -> Unit = {},
    fallbackChannelLogosEnabled: Boolean = false,
    onFallbackChannelLogosToggle: (Boolean) -> Unit = {},
    startLastChannelEnabled: Boolean = false,
    onStartLastChannelToggle: (Boolean) -> Unit = {},
    mergeSourceChannelsEnabled: Boolean = true,
    onMergeSourceChannelsToggle: (Boolean) -> Unit = {},
    favoritesOnHomeEnabled: Boolean = true,
    onFavoritesOnHomeToggle: (Boolean) -> Unit = {},
    // Touch only: a row dragged by its handle moves several places in one go.
    onMovePlaylistBy: (playlistId: String, steps: Int) -> Unit = { _, _ -> },
    onMoveStalkerPortalBy: (portalId: String, steps: Int) -> Unit = { _, _ -> },
    pageScrollState: ScrollState? = null,
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    var selection by remember { mutableStateOf(IptvSourceSelection()) }
    val selectionMode = selection.isActive

    if (!isMobile) {
        LaunchedEffect(focusedIndex) {
            if (focusedIndex >= 0) {
                onFocusedIndexChanged(focusedIndex)
            }
        }
    }

    if (isMobile) {
        val heldAccent = resolveAccentColor(fallback = Pink)
        val currentPlaylists by rememberUpdatedState(playlists)
        val currentPortals by rememberUpdatedState(stalkerPortals)
        val playlistIds = playlists.map { it.id }.toSet()
        val portalIds = stalkerPortals.map { it.id }.toSet()
        LaunchedEffect(playlistIds, portalIds) {
            selection = selection.retain(playlistIds, portalIds)
        }
        // A tap on a playlist or portal opens its menu; these name the one whose menu is open.
        var menuPlaylistId by remember { mutableStateOf<String?>(null) }
        var menuPortalId by remember { mutableStateOf<String?>(null) }
        playlists.firstOrNull { it.id == menuPlaylistId }?.let { playlist ->
            MobileSourceMenuSheet(
                title = playlist.name,
                onDismiss = { menuPlaylistId = null },
                onCategories = { onManageCategories(playlist.id) },
                onEdit = { currentPlaylists.indexOfFirst { it.id == playlist.id }.takeIf { it >= 0 }?.let(onEditPlaylist) },
                onDelete = { onDeleteSelectedPlaylists(setOf(playlist.id)) }
            )
        }
        stalkerPortals.firstOrNull { it.id == menuPortalId }?.let { portal ->
            MobileSourceMenuSheet(
                title = portal.name,
                onDismiss = { menuPortalId = null },
                onCategories = { onManageStalkerCategories(portal.id) },
                onEdit = { currentPortals.firstOrNull { it.id == portal.id }?.let(onEditStalkerPortal) },
                onDelete = { onDeleteSelectedPortals(setOf(portal.id)) }
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (selectionMode) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.settings_n_selected, selection.ids.size), style = ArflixTypography.sectionTitle, color = TextPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selection.ids.isNotEmpty()) {
                        Box(modifier = Modifier.size(36.dp).clickable {
                            val selected = selection.retain(playlistIds, portalIds)
                            if (selected.ids.isNotEmpty()) {
                                if (selected.section == IptvSourceSection.PORTALS) {
                                    onDeleteSelectedPortals(selected.ids)
                                } else onDeleteSelectedPlaylists(selected.ids)
                            }
                            selection = IptvSourceSelection()
                        }.background(DangerRed, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Box(modifier = Modifier.size(36.dp).clickable { selection = IptvSourceSelection() }.background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_playlists)) {
                MobileSettingsRow(icon = Icons.Default.Add, title = stringResource(R.string.add_playlist), subtitle = if (playlists.isEmpty()) stringResource(R.string.settings_add_tv_lists_hint) else stringResource(R.string.settings_create_another_tv), value = if (playlists.size >= MAX_IPTV_PLAYLISTS) stringResource(R.string.settings_badge_full_short) else "", isFocused = false, showDivider = true, onClick = onConfigure)
                DragHandleReorderColumn(
                    items = playlists,
                    key = { it.id },
                    onDrop = { playlist, from, to -> onMovePlaylistBy(playlist.id, to - from) },
                    heldBackground = BackgroundElevated,
                    heldAccent = heldAccent,
                    pageScrollState = pageScrollState,
                    enabled = !selectionMode && playlists.size > 1
                ) { playlist, shownIndex, _, handle, isHeld ->
                    // The callbacks below address playlists by their place in the stored list; while
                    // a dropped row waits for the stored order the shown place can differ from it.
                    val index = playlists.indexOf(playlist)
                    val isSelected = selection.contains(IptvSourceSection.PLAYLISTS, playlist.id)
                    val epgSourceCount = playlist.settingsEpgInput().lineSequence().count { it.isNotBlank() }
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .background(if (isSelected) Pink.copy(alpha = 0.15f) else Color.Transparent)
                                .then(Modifier.combinedClickable(
                                    onClickLabel = stringResource(R.string.settings_source_menu_open),
                                    onLongClickLabel = stringResource(R.string.settings_source_menu_select),
                                    onClick = { if (selectionMode) selection = selection.toggle(IptvSourceSection.PLAYLISTS, playlist.id) else menuPlaylistId = playlist.id },
                                    onLongClick = { if (!selectionMode) selection = selection.toggle(IptvSourceSection.PLAYLISTS, playlist.id) }
                                ))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selectionMode) {
                                Icon(imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, contentDescription = null, tint = if (isSelected) Pink else TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            } else {
                                Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                MobileSourceRowTitle(name = playlist.name, showMenuHint = !selectionMode)
                                // Only the account state (days left, streams): the address is set in the editor.
                                val fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(playlist)
                                val epgSuffix = buildString { when { epgSourceCount > 1 -> append(" • $epgSourceCount EPGs"); epgSourceCount == 1 -> append(" • EPG") } }
                                if (accountInfo[playlist.id]?.sourceFingerprint == fingerprint) {
                                    IptvAccountSubtitle(info = accountInfo[playlist.id], fingerprint = fingerprint, fallback = "", suffix = epgSuffix, textColor = TextSecondary, stacked = true, modifier = Modifier.padding(top = 4.dp))
                                } else if (epgSuffix.isNotEmpty()) {
                                    Text(epgSuffix.removePrefix(" • "), style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                            if (!selectionMode) {
                                MobileSourceRowDivider()
                                // Toggle chip
                                Box(modifier = Modifier.width(44.dp).height(24.dp).background(color = if (playlist.enabled) SuccessGreen else Color.White.copy(alpha = 0.2f), shape = RoundedCornerShape(16.dp)).clickable { onTogglePlaylist(index) }.padding(3.dp), contentAlignment = if (playlist.enabled) Alignment.CenterEnd else Alignment.CenterStart) {
                                    Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                                }
                                if (playlists.size > 1) MobileReorderHandle(handle = handle, isHeld = isHeld, accent = heldAccent)
                            }
                        }
                        if (shownIndex < playlists.size - 1 && !isHeld) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
            if (stalkerPortals.isNotEmpty()) {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_stalker_portals)) {
                    DragHandleReorderColumn(
                        items = stalkerPortals,
                        key = { it.id },
                        onDrop = { portal, from, to -> onMoveStalkerPortalBy(portal.id, to - from) },
                        heldBackground = BackgroundElevated,
                        heldAccent = heldAccent,
                        pageScrollState = pageScrollState,
                        enabled = !selectionMode && stalkerPortals.size > 1
                    ) { portal, shownIndex, _, handle, isHeld ->
                    val isSelected = selection.contains(IptvSourceSection.PORTALS, portal.id)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .background(if (isSelected) Pink.copy(alpha = 0.15f) else Color.Transparent)
                                .then(Modifier.combinedClickable(
                                    onClickLabel = stringResource(R.string.settings_source_menu_open),
                                    onLongClickLabel = stringResource(R.string.settings_source_menu_select),
                                    onClick = { if (selectionMode) selection = selection.toggle(IptvSourceSection.PORTALS, portal.id) else menuPortalId = portal.id },
                                    onLongClick = { if (!selectionMode) selection = selection.toggle(IptvSourceSection.PORTALS, portal.id) }
                                ))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (selectionMode) {
                                Icon(imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, contentDescription = null, tint = if (isSelected) Pink else TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            } else {
                                Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(16.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                MobileSourceRowTitle(name = portal.name, showMenuHint = !selectionMode)
                                val fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(portal)
                                if (accountInfo[portal.id]?.sourceFingerprint == fingerprint) {
                                    IptvAccountSubtitle(info = accountInfo[portal.id], fingerprint = fingerprint, fallback = "", suffix = "", textColor = TextSecondary, stacked = true, modifier = Modifier.padding(top = 4.dp))
                                }
                            }
                            if (!selectionMode) {
                                MobileSourceRowDivider()
                                Box(modifier = Modifier.width(44.dp).height(24.dp).background(color = if (portal.enabled) SuccessGreen else Color.White.copy(alpha = 0.2f), shape = RoundedCornerShape(16.dp)).clickable { onToggleStalkerPortal(portal.id) }.padding(3.dp), contentAlignment = if (portal.enabled) Alignment.CenterEnd else Alignment.CenterStart) {
                                    Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                                }
                                if (stalkerPortals.size > 1) MobileReorderHandle(handle = handle, isHeld = isHeld, accent = heldAccent)
                            }
                        }
                        if (shownIndex < stalkerPortals.size - 1 && !isHeld) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
        }
        MobileSettingsCategory(title = stringResource(R.string.settings_section_options)) {
                val sortDisplayValue = when (sortOrder) {
                    "number" -> stringResource(R.string.settings_iptv_order_number)
                    "name" -> stringResource(R.string.settings_iptv_order_name)
                    else -> stringResource(R.string.settings_iptv_order_provider)
                }
                MobileSettingsRow(
                    icon = Icons.Default.List,
                    title = stringResource(R.string.settings_iptv_channel_order),
                    subtitle = stringResource(R.string.settings_iptv_channel_order_description),
                    value = sortDisplayValue,
                    isFocused = false,
                    onClick = {
                        val next = when (sortOrder) {
                            "provider" -> "number"
                            "number" -> "name"
                            else -> "provider"
                        }
                        onSortOrderChange(next)
                    }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Movie,
                    title = stringResource(R.string.settings_iptv_vod_search),
                    subtitle = stringResource(R.string.settings_iptv_vod_search_desc),
                    value = stringResource(if (vodSearchEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onVodSearchToggle(!vodSearchEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.LiveTv,
                    title = stringResource(R.string.settings_epg_vod_actions),
                    subtitle = stringResource(R.string.settings_epg_vod_actions_desc),
                    value = stringResource(if (epgVodActionsEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onEpgVodActionsToggle(!epgVodActionsEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.Star,
                    title = stringResource(R.string.settings_iptv_favorites_home),
                    subtitle = stringResource(R.string.settings_iptv_favorites_home_desc),
                    value = stringResource(if (favoritesOnHomeEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    showDivider = false,
                    onClick = { onFavoritesOnHomeToggle(!favoritesOnHomeEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.LiveTv,
                    title = stringResource(R.string.settings_iptv_fallback_logos),
                    subtitle = stringResource(R.string.settings_iptv_fallback_logos_desc),
                    value = stringResource(if (fallbackChannelLogosEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onFallbackChannelLogosToggle(!fallbackChannelLogosEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.PlayArrow,
                    title = stringResource(R.string.settings_iptv_start_last_channel),
                    subtitle = stringResource(R.string.settings_iptv_start_last_channel_desc),
                    value = stringResource(if (startLastChannelEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onStartLastChannelToggle(!startLastChannelEnabled) },
                )
                MobileSettingsRow(
                    icon = Icons.Default.LiveTv,
                    title = stringResource(R.string.settings_iptv_merge_sources),
                    subtitle = stringResource(R.string.settings_iptv_merge_sources_desc),
                    value = stringResource(if (mergeSourceChannelsEnabled) R.string.on else R.string.off),
                    isFocused = false,
                    onClick = { onMergeSourceChannelsToggle(!mergeSourceChannelsEnabled) },
                )
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_actions)) {
                val refreshSubtitle = when { isLoading -> stringResource(R.string.settings_refreshing_channels_epg); error != null -> error; playlists.none { it.epgUrl.isNotBlank() || it.epgUrls.orEmpty().isNotEmpty() } -> stringResource(R.string.settings_reload_playlists_now); else -> stringResource(R.string.settings_reload_playlist_epg_now) }
                MobileSettingsRow(icon = Icons.Default.Link, title = stringResource(R.string.refresh_iptv), subtitle = refreshSubtitle, value = if (isLoading) stringResource(R.string.loading_label) else "", isFocused = false, onClick = onRefresh)
                MobileSettingsRow(icon = Icons.Default.Delete, title = stringResource(R.string.delete_iptv), subtitle = if (playlists.isEmpty()) stringResource(R.string.settings_no_playlists_configured) else stringResource(R.string.settings_remove_playlists_epg), value = "", isFocused = false, showDivider = false, onClick = onDelete)
            }
            if (isLoading && !progressText.isNullOrBlank()) {
                Text(stringResource(R.string.settings_progress_format, progressText, progressPercent.coerceIn(0, 100)), style = ArflixTypography.caption, color = TextSecondary)
                Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(Color.White.copy(alpha = 0.12f), CircleShape)) {
                    Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progressPercent.coerceIn(0, 100) / 100f).background(Pink, CircleShape))
                }
            }
        }
    } else {
        // TV UI
        Column {
            SettingsRow(icon = Icons.Default.LiveTv, title = stringResource(R.string.add_playlist), subtitle = if (playlists.isEmpty()) stringResource(R.string.settings_add_iptv_lists_hint) else stringResource(R.string.settings_create_another_iptv), value = if (playlists.size >= MAX_IPTV_PLAYLISTS) stringResource(R.string.settings_badge_full) else stringResource(R.string.settings_badge_add), isFocused = focusedIndex == 0, onClick = onConfigure, modifier = Modifier.settingsFocusSlot(0))
            Spacer(modifier = Modifier.height(6.dp))
            playlists.forEachIndexed { index, playlist ->
                val rowIndex = index + 1
                val epgSourceCount = playlist.settingsEpgInput().lineSequence().count { it.isNotBlank() }
                val focusRingColor = resolveAccentColor(fallback = Pink)
                Row(modifier = Modifier.settingsFocusSlot(rowIndex).fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(width = if (focusedIndex == rowIndex) 2.dp else 0.dp, color = if (focusedIndex == rowIndex) focusRingColor else Color.Transparent, shape = RoundedCornerShape(12.dp)).clickable { onEditPlaylist(index) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(playlist.name, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = if (focusedIndex == rowIndex) TextPrimary else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(4.dp))
                        IptvAccountSubtitle(info = accountInfo[playlist.id], fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(playlist), fallback = playlist.m3uUrl.take(56), suffix = buildString { when { epgSourceCount > 1 -> append(" • $epgSourceCount EPGs"); epgSourceCount == 1 -> append(" • EPG") } }, textColor = TextSecondary.copy(alpha = 0.72f))
                    }
                    CatalogActionChip(
                        icon = Icons.Default.List,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 0,
                        onClick = { onManageCategories(playlist.id) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = if (playlist.enabled) Icons.Default.Check else Icons.Default.VisibilityOff,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 1,
                        onClick = { onTogglePlaylist(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.Edit,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 2,
                        onClick = { onEditPlaylist(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.ArrowUpward,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 3,
                        onClick = { onMovePlaylistUp(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.ArrowDownward,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 4,
                        onClick = { onMovePlaylistDown(index) }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(
                        icon = Icons.Default.Delete,
                        isFocused = focusedIndex == rowIndex && focusedActionIndex == 5,
                        isDestructive = true,
                        onClick = { onDeletePlaylist(index) }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }
            Spacer(modifier = Modifier.height(6.dp))
            // ── Stalker portals section ──
            if (stalkerPortals.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                stalkerPortals.forEachIndexed { index, portal ->
                    val rowIndex = playlists.size + 1 + index
                    val focusRingColor = resolveAccentColor(fallback = Pink)
                    Row(modifier = Modifier.settingsFocusSlot(rowIndex).fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(width = if (focusedIndex == rowIndex) 2.dp else 0.dp, color = if (focusedIndex == rowIndex) focusRingColor else Color.Transparent, shape = RoundedCornerShape(12.dp)).clickable { onEditStalkerPortal(portal) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(imageVector = Icons.Default.LiveTv, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(portal.name, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = if (focusedIndex == rowIndex) TextPrimary else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(modifier = Modifier.height(4.dp))
                            IptvAccountSubtitle(info = accountInfo[portal.id], fingerprint = com.arflix.tv.data.repository.IptvAccountInfoParser.fingerprint(portal), fallback = portal.portalUrl.take(56), suffix = "", textColor = TextSecondary.copy(alpha = 0.72f))
                        }
                        CatalogActionChip(
                            icon = Icons.Default.List,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 0,
                            onClick = { onManageStalkerCategories(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = if (portal.enabled) Icons.Default.Check else Icons.Default.VisibilityOff,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 1,
                            onClick = { onToggleStalkerPortal(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.Edit,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 2,
                            onClick = { onEditStalkerPortal(portal) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.ArrowUpward,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 3,
                            onClick = { onMoveStalkerPortalUp(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.ArrowDownward,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 4,
                            onClick = { onMoveStalkerPortalDown(portal.id) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        CatalogActionChip(
                            icon = Icons.Default.Delete,
                            isFocused = focusedIndex == rowIndex && focusedActionIndex == 5,
                            isDestructive = true,
                            onClick = { onRemoveStalkerPortal(portal.id) }
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            val trailingBase = playlists.size + stalkerPortals.size + 1
            SettingsRow(
                icon = Icons.Default.List,
                title = stringResource(R.string.settings_iptv_channel_order),
                subtitle = stringResource(R.string.settings_iptv_channel_order_description),
                value = when (sortOrder) {
                    "number" -> stringResource(R.string.settings_iptv_order_number)
                    "name" -> stringResource(R.string.settings_iptv_order_name)
                    else -> stringResource(R.string.settings_iptv_order_provider)
                },
                isFocused = focusedIndex == trailingBase,
                onClick = {
                    val next = when (sortOrder) {
                        "provider" -> "number"
                        "number" -> "name"
                        else -> "provider"
                    }
                    onSortOrderChange(next)
                },
                modifier = Modifier.settingsFocusSlot(trailingBase)
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_vod_search),
                subtitle = stringResource(R.string.settings_iptv_vod_search_desc),
                isEnabled = vodSearchEnabled,
                isFocused = focusedIndex == trailingBase + 1,
                onToggle = onVodSearchToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 1),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_epg_vod_actions),
                subtitle = stringResource(R.string.settings_epg_vod_actions_desc),
                isEnabled = epgVodActionsEnabled,
                isFocused = focusedIndex == trailingBase + 2,
                onToggle = onEpgVodActionsToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 2),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_favorites_home),
                subtitle = stringResource(R.string.settings_iptv_favorites_home_desc),
                isEnabled = favoritesOnHomeEnabled,
                isFocused = focusedIndex == trailingBase + 3,
                onToggle = onFavoritesOnHomeToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 3),
            )
            Spacer(modifier = Modifier.height(16.dp))
            val refreshSubtitle = when { isLoading -> stringResource(R.string.settings_refreshing_channels_epg); error != null -> error; playlists.none { it.epgUrl.isNotBlank() || it.epgUrls.orEmpty().isNotEmpty() } -> stringResource(R.string.settings_reload_playlists_now); else -> stringResource(R.string.settings_reload_playlist_epg_now) }
            SettingsRow(icon = Icons.Default.Link, title = stringResource(R.string.refresh_iptv), subtitle = refreshSubtitle, value = if (isLoading) stringResource(R.string.settings_badge_loading) else stringResource(R.string.settings_badge_refresh), isFocused = focusedIndex == trailingBase + 4, onClick = onRefresh, modifier = Modifier.settingsFocusSlot(trailingBase + 4))
            Spacer(modifier = Modifier.height(16.dp))
            val hasNoSources = playlists.isEmpty() && stalkerPortals.isEmpty()
            SettingsRow(icon = Icons.Default.Delete, title = stringResource(R.string.delete_iptv), subtitle = if (hasNoSources) stringResource(R.string.settings_no_playlists_configured) else stringResource(R.string.settings_remove_playlists_epg), value = if (hasNoSources) stringResource(R.string.settings_badge_empty) else stringResource(R.string.settings_badge_delete), isFocused = focusedIndex == trailingBase + 5, onClick = onDelete, modifier = Modifier.settingsFocusSlot(trailingBase + 5))
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_fallback_logos),
                subtitle = stringResource(R.string.settings_iptv_fallback_logos_desc),
                isEnabled = fallbackChannelLogosEnabled,
                isFocused = focusedIndex == trailingBase + 6,
                onToggle = onFallbackChannelLogosToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 6),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_start_last_channel),
                subtitle = stringResource(R.string.settings_iptv_start_last_channel_desc),
                isEnabled = startLastChannelEnabled,
                isFocused = focusedIndex == trailingBase + 7,
                onToggle = onStartLastChannelToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 7),
            )
            Spacer(modifier = Modifier.height(16.dp))
            SettingsToggleRow(
                title = stringResource(R.string.settings_iptv_merge_sources),
                subtitle = stringResource(R.string.settings_iptv_merge_sources_desc),
                isEnabled = mergeSourceChannelsEnabled,
                isFocused = focusedIndex == trailingBase + 8,
                onToggle = onMergeSourceChannelsToggle,
                modifier = Modifier.settingsFocusSlot(trailingBase + 8),
            )
            if (isLoading && !progressText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(stringResource(R.string.settings_progress_format, progressText, progressPercent.coerceIn(0, 100)), style = ArflixTypography.caption, color = TextSecondary)
                Spacer(modifier = Modifier.height(6.dp))
                Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(Color.White.copy(alpha = 0.12f), CircleShape)) { Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(progressPercent.coerceIn(0, 100) / 100f).background(Pink, CircleShape)) }
            }
            if (!statusMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(16.dp))
                val statusColor = when (statusType) { ToastType.SUCCESS -> SuccessGreen; ToastType.ERROR -> Color(0xFFFF8A8A); ToastType.INFO -> TextSecondary }
                Box(modifier = Modifier.fillMaxWidth().background(statusColor.copy(alpha = 0.12f), RoundedCornerShape(12.dp)).border(1.dp, statusColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) { Text(statusMessage, style = ArflixTypography.caption, color = statusColor) }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun CatalogDiscoveryModal(
    query: String,
    results: List<CatalogDiscoveryResult>,
    isSearching: Boolean,
    error: String?,
    manualUrl: String,
    addedCatalogUrls: Set<String>,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onAddResult: (CatalogDiscoveryResult) -> Unit,
    onManualUrlChange: (String) -> Unit,
    onManualAdd: () -> Unit,
    onDismiss: () -> Unit,
    simklConnected: Boolean = false,
    simklConnecting: Boolean = false,
    onConnectSimkl: () -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    var editingInput by remember { mutableStateOf<CatalogDiscoveryInputTarget?>(null) }
    val normalizedAddedCatalogUrls = remember(addedCatalogUrls) {
        addedCatalogUrls.map { normalizeCatalogDiscoveryUrl(it) }.toSet()
    }
    fun addResult(result: CatalogDiscoveryResult) {
        val normalizedUrl = normalizeCatalogDiscoveryUrl(result.sourceUrl)
        if (normalizedUrl in normalizedAddedCatalogUrls) return
        onAddResult(result)
    }
    fun submitSearch() {
        focusManager.clearFocus()
        (view.context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
        onSearch()
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompact = maxWidth < 720.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.96f))
                    .padding(
                        horizontal = if (isCompact) 10.dp else 48.dp,
                        vertical = if (isCompact) 10.dp else 34.dp
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(if (isCompact) 12.dp else 18.dp))
                    .background(Color(0xFF0E0E10), RoundedCornerShape(if (isCompact) 12.dp else 18.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(if (isCompact) 12.dp else 18.dp))
                    .padding(if (isCompact) 10.dp else 18.dp)
            ) {
                if (LocalDeviceType.current.isTouchDevice()) {
                    // Phones: a real heading so the sheet doesn't open straight onto a hint line.
                    Text(
                        stringResource(R.string.add_catalog),
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 6.dp)
                    )
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_simkl_lists_hint), style = ArflixTypography.caption,
                        color = TextSecondary, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    DiscoveryActionButton(
                        label = stringResource(if (simklConnected) R.string.settings_simkl_lists_connected else R.string.settings_simkl_lists_connect),
                        enabled = !simklConnecting,
                        onClick = onConnectSimkl
                    )
                }
                if (isCompact) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.32f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                            .padding(10.dp)
                    ) {
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_search_lists),
                            value = query,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = "Trakt, MDBList, Simkl…",
                            onClick = { editingInput = CatalogDiscoveryInputTarget.Search }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DiscoveryActionButton(
                                label = if (isSearching) stringResource(R.string.settings_searching) else stringResource(R.string.search),
                                onClick = { submitSearch() },
                                highlighted = true,
                                enabled = !isSearching && query.isNotBlank(),
                                modifier = Modifier.weight(1f)
                            )
                            DiscoveryActionButton(
                                label = stringResource(R.string.close),
                                onClick = onDismiss,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_paste_url),
                            value = manualUrl,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = stringResource(R.string.settings_ph_trakt_mdblist),
                            onClick = { editingInput = CatalogDiscoveryInputTarget.ManualUrl }
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        DiscoveryActionButton(
                            label = stringResource(R.string.settings_add_url),
                            onClick = onManualAdd,
                            enabled = manualUrl.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black.copy(alpha = 0.32f))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_search_lists),
                            value = query,
                            modifier = Modifier.weight(1f),
                            placeholder = "Trakt, MDBList, Simkl…",
                            onClick = { editingInput = CatalogDiscoveryInputTarget.Search }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        DiscoveryActionButton(
                            label = if (isSearching) stringResource(R.string.settings_searching) else stringResource(R.string.search),
                            onClick = { submitSearch() },
                            highlighted = true,
                            enabled = !isSearching && query.isNotBlank()
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        CatalogDiscoveryInputButton(
                            label = stringResource(R.string.settings_paste_url),
                            value = manualUrl,
                            modifier = Modifier.weight(1f),
                            placeholder = stringResource(R.string.settings_ph_trakt_mdblist),
                            onClick = { editingInput = CatalogDiscoveryInputTarget.ManualUrl }
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        DiscoveryActionButton(
                            label = stringResource(R.string.settings_add_url),
                            onClick = onManualAdd,
                            enabled = manualUrl.isNotBlank()
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        DiscoveryActionButton(
                            label = stringResource(R.string.close),
                            onClick = onDismiss
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isCompact) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = when {
                                isSearching -> stringResource(R.string.settings_searching_both_sources)
                                results.isNotEmpty() -> stringResource(R.string.settings_lists_found, results.size)
                                else -> stringResource(R.string.settings_searches_trakt_mdblist)
                            },
                            style = ArflixTypography.caption,
                            color = TextSecondary
                        )
                        Text(
                            text = stringResource(R.string.settings_tap_field_to_edit),
                            style = ArflixTypography.caption,
                            color = TextSecondary.copy(alpha = 0.75f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                    Text(
                        text = when {
                            isSearching -> stringResource(R.string.settings_searching_both_sources)
                            results.isNotEmpty() -> stringResource(R.string.settings_lists_found, results.size)
                            else -> stringResource(R.string.settings_searches_trakt_mdblist)
                        },
                        style = ArflixTypography.caption,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = stringResource(R.string.settings_press_select_to_edit),
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.75f)
                    )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.20f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                        .padding(if (isCompact) 8.dp else 12.dp)
                ) {
                    when {
                        isSearching -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                LoadingIndicator(size = 30.dp)
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(stringResource(R.string.settings_searching_lists), color = TextSecondary, style = ArflixTypography.body)
                            }
                        }
                        error != null -> {
                            Text(
                                text = error,
                                color = TextSecondary,
                                style = ArflixTypography.body,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        results.isEmpty() -> {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_start_with_search),
                                    color = TextPrimary,
                                    style = ArflixTypography.bodyLarge
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.settings_search_examples),
                                    color = TextSecondary,
                                    style = ArflixTypography.body,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 28.dp)
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                itemsIndexed(results, key = { _, item -> item.id }, contentType = { _, _ -> "SettingsScreen.results" }) { _, item ->
                                    val isAdded = normalizeCatalogDiscoveryUrl(item.sourceUrl) in normalizedAddedCatalogUrls
                                    CatalogDiscoveryResultRow(
                                        result = item,
                                        isAdded = isAdded,
                                        onAdd = { addResult(item) },
                                        compact = isCompact
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }

    editingInput?.let { target ->
        CatalogDiscoveryTextInputDialog(
            title = if (target == CatalogDiscoveryInputTarget.Search) stringResource(R.string.settings_search_lists) else stringResource(R.string.settings_paste_catalog_url),
            initialValue = if (target == CatalogDiscoveryInputTarget.Search) query else manualUrl,
            placeholder = if (target == CatalogDiscoveryInputTarget.Search) stringResource(R.string.settings_search_lists) else "https://trakt.tv/users/...",
            confirmLabel = if (target == CatalogDiscoveryInputTarget.Search) stringResource(R.string.settings_use_search) else stringResource(R.string.settings_use_url),
            onConfirm = { value ->
                if (target == CatalogDiscoveryInputTarget.Search) {
                    onQueryChange(value)
                } else {
                    onManualUrlChange(value)
                }
                editingInput = null
            },
            onDismiss = { editingInput = null }
        )
    }
}

private enum class CatalogDiscoveryInputTarget {
    Search,
    ManualUrl
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogDiscoveryInputButton(
    label: String,
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val inputFocusColor = resolveAccentColor(fallback = Color.White)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.36f))
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) inputFocusColor else Color.White.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = ArflixTypography.caption,
            color = TextSecondary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value.ifBlank { placeholder },
            style = ArflixTypography.body,
            color = when {
                value.isBlank() -> TextSecondary.copy(alpha = 0.7f)
                else -> TextPrimary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogDiscoveryTextInputDialog(
    title: String,
    initialValue: String,
    placeholder: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val isCompact = maxWidth < 720.dp
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(if (isCompact) 0.92f else 0.76f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .padding(if (isCompact) 16.dp else 20.dp)
            ) {
            Text(title, style = ArflixTypography.sectionTitle, color = TextPrimary)
            Spacer(modifier = Modifier.height(14.dp))
            androidx.compose.material3.TextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { androidx.compose.material3.Text(placeholder) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.TextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedContainerColor = Color.White.copy(alpha = 0.08f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.06f),
                    focusedIndicatorColor = Color.White,
                    unfocusedIndicatorColor = Color.White.copy(alpha = 0.18f),
                    focusedPlaceholderColor = TextSecondary,
                    unfocusedPlaceholderColor = TextSecondary
                )
            )
            Spacer(modifier = Modifier.height(18.dp))
            if (isCompact) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DiscoveryActionButton(
                        label = confirmLabel,
                        onClick = { onConfirm(value.trim()) },
                        highlighted = true,
                        enabled = value.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    DiscoveryActionButton(
                        label = stringResource(R.string.cancel),
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    DiscoveryActionButton(label = stringResource(R.string.cancel), onClick = onDismiss)
                    Spacer(modifier = Modifier.width(10.dp))
                    DiscoveryActionButton(
                        label = confirmLabel,
                        onClick = { onConfirm(value.trim()) },
                        highlighted = true,
                        enabled = value.isNotBlank()
                    )
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogDiscoveryResultRow(
    result: CatalogDiscoveryResult,
    isAdded: Boolean,
    onAdd: () -> Unit,
    compact: Boolean = false
) {
    var isFocused by remember { mutableStateOf(false) }
    val compactFocusColor = resolveAccentColor(fallback = Color.White)
    val creator = result.creatorName ?: result.creatorHandle
    val creatorMeta = creator?.let { stringResource(R.string.settings_by, it) }
    val itemCountMeta = result.itemCount?.let { stringResource(R.string.settings_items_count, it.toString()) }
    val likesMeta = result.likes?.let { stringResource(R.string.settings_likes_count, it.toString()) } ?: stringResource(R.string.settings_likes_count, "0")
    val updatedMeta = result.updatedAt?.let { stringResource(R.string.settings_updated_meta, formatCatalogDiscoveryDate(it)) }

    if (compact) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
                .clickable(onClick = { if (!isAdded) onAdd() })
                .background(
                    Color.Black.copy(alpha = 0.38f),
                    RoundedCornerShape(16.dp)
                )
                .border(
                    width = if (isFocused) 3.dp else 1.dp,
                    color = if (isFocused) compactFocusColor else Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(16.dp)
                )
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val posters = result.previewPosterUrls.take(5)
                if (posters.isEmpty()) {
                    repeat(5) {
                        Box(
                            modifier = Modifier
                                .size(width = 52.dp, height = 78.dp)
                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                        )
                    }
                } else {
                    posters.forEach { posterUrl ->
                        AsyncImage(
                            model = posterUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(width = 52.dp, height = 78.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = result.title,
                style = ArflixTypography.bodyLarge,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(5.dp))

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                SourceChip(label = sourceLabel(result.sourceType), active = true, compact = true)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = listOfNotNull(itemCountMeta, likesMeta).joinToString("  |  "),
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            if (!creatorMeta.isNullOrBlank()) {
                Text(
                    text = creatorMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (!updatedMeta.isNullOrBlank()) {
                Text(
                    text = updatedMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (!result.description.isNullOrBlank()) {
                Text(
                    text = result.description,
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            CatalogDiscoveryAddPill(
                isAdded = isAdded,
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    val resultFocusColor = resolveAccentColor(fallback = Color.White)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .onFocusChanged { isFocused = it.isFocused || it.hasFocus }
            .clickable(onClick = { if (!isAdded) onAdd() })
            .background(
                Color.Black.copy(alpha = 0.38f),
                RoundedCornerShape(16.dp)
            )
            .border(
                width = if (isFocused) 3.dp else 1.dp,
                color = if (isFocused) resultFocusColor else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(16.dp)
            )
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .width(330.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            val posters = result.previewPosterUrls.take(5)
            if (posters.isEmpty()) {
                repeat(5) {
                    Box(
                        modifier = Modifier
                            .size(width = 60.dp, height = 90.dp)
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                    )
                }
            } else {
                posters.forEach { posterUrl ->
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 60.dp, height = 90.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(18.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = result.title,
                style = ArflixTypography.bodyLarge,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                SourceChip(label = sourceLabel(result.sourceType), active = true, compact = true)
                if (!creatorMeta.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = creatorMeta,
                        style = ArflixTypography.caption,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (!itemCountMeta.isNullOrBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "|",
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.65f),
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = itemCountMeta,
                        style = ArflixTypography.caption,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 112.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "|",
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.65f),
                    maxLines = 1
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = likesMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(min = 64.dp, max = 86.dp)
                )
            }

            if (!updatedMeta.isNullOrBlank()) {
                Text(
                    text = updatedMeta,
                    style = ArflixTypography.caption,
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (!result.description.isNullOrBlank()) {
                Text(
                    text = result.description,
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.width(18.dp))
        CatalogDiscoveryAddPill(isAdded = isAdded)
    }
}

@Composable
private fun CatalogDiscoveryAddPill(
    isAdded: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .widthIn(min = 112.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.46f), RoundedCornerShape(12.dp))
            .border(
                width = 1.dp,
                color = Color.White.copy(alpha = 0.74f),
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (isAdded) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = if (isAdded) stringResource(R.string.settings_added) else stringResource(R.string.add),
                style = ArflixTypography.button,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SourceChip(
    label: String,
    active: Boolean,
    compact: Boolean = false
) {
    Text(
        text = label,
        style = if (compact) ArflixTypography.label else ArflixTypography.body,
        color = if (active) TextPrimary else TextSecondary,
        modifier = Modifier
            .background(
                if (active) Color.Black.copy(alpha = 0.30f) else Color.White.copy(alpha = 0.06f),
                CircleShape
            )
            .border(
                width = 1.dp,
                color = if (active) Color.White.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.12f),
                shape = CircleShape
            )
            .padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 3.dp else 5.dp)
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DiscoveryActionButton(
    label: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    highlighted: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusAccent = resolveAccentColor(fallback = Pink)
    Box(
        modifier = modifier
            .widthIn(min = if (label.length <= 5) 112.dp else 132.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    !enabled -> Color.Black.copy(alpha = 0.18f)
                    highlighted -> Color.Black.copy(alpha = 0.46f)
                    else -> Color.Black.copy(alpha = 0.36f)
                },
                RoundedCornerShape(12.dp)
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = when {
                    !enabled -> Color.White.copy(alpha = 0.18f)
                    isFocused -> focusAccent
                    highlighted -> Color.White.copy(alpha = 0.74f)
                    else -> Color.White.copy(alpha = 0.55f)
                },
                shape = RoundedCornerShape(12.dp)
            )
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center
    ) {
        val contentColor = when {
            !enabled -> TextSecondary.copy(alpha = 0.72f)
            else -> TextPrimary
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = ArflixTypography.button,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun normalizeCatalogDiscoveryUrl(url: String): String {
    return url.trim().trimEnd('/').lowercase()
}

@Composable
private fun sourceLabel(sourceType: CatalogSourceType): String {
    return when (sourceType) {
        CatalogSourceType.TRAKT -> "Trakt"
        CatalogSourceType.SIMKL -> "SIMKL"
        CatalogSourceType.MDBLIST -> "MDBList"
        CatalogSourceType.TMDB -> "TMDB"
        CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_source_builtin)
        CatalogSourceType.ADDON -> stringResource(R.string.settings_source_addon)
        CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_home_server)
        CatalogSourceType.YOUTUBE -> "YouTube"
    }
}

private fun formatCatalogDiscoveryDate(raw: String): String {
    return raw.substringBefore('T')
        .takeIf { it.length == 10 }
        ?: raw.replace('T', ' ').substringBefore('.').take(16)
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun CatalogsSettings(
    catalogs: List<CatalogConfig>,
    focusedIndex: Int,
    focusedActionIndex: Int,
    onAddCatalog: () -> Unit,
    onImportCatalogPack: () -> Unit,
    builtInCollectionsEnabled: Boolean,
    onToggleBuiltInCollections: () -> Unit,
    onRenameCatalog: (CatalogConfig) -> Unit,
    onMoveCatalogUp: (CatalogConfig) -> Unit,
    onMoveCatalogDown: (CatalogConfig) -> Unit,
    onDeleteCatalog: (CatalogConfig) -> Unit,
    onUnpackCatalog: (CatalogConfig) -> Unit,
    header: @Composable () -> Unit = {},
    // Touch only: a row dragged by its handle moves several places in one go.
    onMoveCatalogBy: (CatalogConfig, Int) -> Unit = { _, _ -> },
    pageScrollState: ScrollState? = null
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }

    if (isMobile) {
        val heldAccent = resolveAccentColor(fallback = Pink)
        Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
            if (selectionMode) {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_n_selected, selectedIds.size), style = ArflixTypography.sectionTitle, color = TextPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selectedIds.isNotEmpty()) {
                        Box(modifier = Modifier.size(36.dp).clickable { selectedIds.forEach { id -> val cat = catalogs.find { it.id == id }; if (cat != null) onDeleteCatalog(cat) }; selectionMode = false; selectedIds = emptySet() }.background(DangerRed, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Box(modifier = Modifier.size(36.dp).clickable { selectionMode = false; selectedIds = emptySet() }.background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_add_catalog)) {
                MobileSettingsRow(icon = Icons.Default.Add, title = stringResource(R.string.add_catalog), subtitle = stringResource(R.string.add_catalog_desc), value = "", isFocused = false, showDivider = true, onClick = onAddCatalog)
                MobileSettingsRow(icon = Icons.Default.Widgets, title = stringResource(R.string.settings_catalog_pack_import_title), subtitle = stringResource(R.string.settings_catalog_pack_import_desc), value = "", isFocused = false, showDivider = true, onClick = onImportCatalogPack)
                MobileSettingsRow(icon = if (builtInCollectionsEnabled) Icons.Default.Visibility else Icons.Default.VisibilityOff, title = stringResource(R.string.settings_builtin_collections_title), subtitle = stringResource(R.string.settings_builtin_collections_desc), value = stringResource(if (builtInCollectionsEnabled) R.string.on else R.string.off), isFocused = false, showDivider = false, onClick = onToggleBuiltInCollections)
            }
            if (catalogs.isNotEmpty()) {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_my_catalogs)) {
                    DragHandleReorderColumn(
                        items = catalogs,
                        key = { it.id },
                        onDrop = { catalog, from, to -> onMoveCatalogBy(catalog, to - from) },
                        heldBackground = BackgroundElevated,
                        heldAccent = heldAccent,
                        pageScrollState = pageScrollState,
                        enabled = !selectionMode && catalogs.size > 1
                    ) { catalog, shownIndex, previousCatalog, handle, isHeld ->
                        // Pack headers follow the order as shown, so they stay right while a row is held.
                        val index = shownIndex
                        val title = if (catalog.isPreinstalled && catalog.collectionRailKey == null) { when (catalog.kind) { CatalogKind.COLLECTION -> stringResource(R.string.settings_title_builtin_collection, catalog.title); CatalogKind.COLLECTION_RAIL -> stringResource(R.string.settings_title_builtin_rail, catalog.title); else -> stringResource(R.string.settings_title_builtin, catalog.title) } } else catalog.title
                        val currentPackId = catalog.packId
                        val prevPackId = previousCatalog?.packId
                        val showPackHeader = currentPackId != null && currentPackId != prevPackId && catalog.isBulkDeletablePack
                        val collectionFallback = stringResource(R.string.settings_collection_fallback)
                        val addonFallback = stringResource(R.string.settings_source_addon)
                        val subtitle = run {
                            val baseSubtitle = when {
                                catalog.kind == CatalogKind.COLLECTION_RAIL -> {
                                    val group = (if (catalog.collectionRailKey != null) catalog.packName else catalog.collectionGroup?.name?.lowercase()?.replaceFirstChar { it.uppercase() }) ?: collectionFallback
                                    stringResource(R.string.settings_group_rail, group)
                                }
                                catalog.kind == CatalogKind.COLLECTION -> {
                                    val group = catalog.collectionGroup?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: collectionFallback
                                    stringResource(R.string.settings_group_collection, group)
                                }
                                catalog.sourceType == CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_preinstalled_catalog)
                                catalog.sourceType == CatalogSourceType.ADDON -> {
                                    val addonLabel = catalog.addonName?.takeIf { it.isNotBlank() } ?: addonFallback
                                    stringResource(R.string.settings_from_source, addonLabel)
                                }
                                catalog.sourceType == CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_from_home_server)
                                catalog.sourceType == CatalogSourceType.YOUTUBE -> stringResource(R.string.youtube_video_count, YouTubeCollection.decode(catalog.sourceRef).size)
                                else -> catalog.sourceUrl ?: stringResource(R.string.settings_custom_catalog)
                            }
                            "Pack: ${catalog.effectivePackName} • $baseSubtitle"
                        }
                        val isSelected = selectedIds.contains(catalog.id)
                        val layoutToggleEnabled = catalog.kind != CatalogKind.COLLECTION_RAIL
                        val layoutRowKey = remember(catalog.id, catalog.kind) { catalogueLayoutRowKey(catalog) }
                        Column {
                            if (showPackHeader) {
                                if (index > 0) {
                                    Spacer(modifier = Modifier.height(16.dp))
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Archive,
                                        contentDescription = null,
                                        tint = Pink,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = catalog.effectivePackName.uppercase(),
                                        style = ArflixTypography.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
                                        color = Pink
                                    )
                                }
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Pink.copy(alpha = 0.2f)))
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .background(if (isSelected) Pink.copy(alpha = 0.15f) else Color.Transparent)
                                    .combinedClickable(
                                        onClick = { if (selectionMode) { selectedIds = if (isSelected) selectedIds - catalog.id else selectedIds + catalog.id; if (selectedIds.isEmpty()) selectionMode = false } else onRenameCatalog(catalog) },
                                        onLongClick = { if (!selectionMode) { selectionMode = true; selectedIds = setOf(catalog.id) } }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selectionMode) {
                                    Icon(if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, contentDescription = null, tint = if (isSelected) Pink else TextSecondary, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                } else {
                                    Icon(Icons.Default.Widgets, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(24.dp))
                                    Spacer(modifier = Modifier.width(16.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(subtitle, style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (!selectionMode) {
                                    CatalogueRowLayoutToggleButton(rowKey = layoutRowKey, enabled = layoutToggleEnabled)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (catalog.packId != null && catalog.isBulkDeletablePack) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clickable { onUnpackCatalog(catalog) }
                                                .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Unarchive,
                                                contentDescription = stringResource(R.string.settings_cd_unpack_catalog_row),
                                                tint = Color.White.copy(alpha = 0.7f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                }
                                if (!selectionMode && catalogs.size > 1) {
                                    MobileReorderHandle(handle = handle, isHeld = isHeld, accent = heldAccent)
                                }
                            }
                            if (shownIndex < catalogs.size - 1 && !isHeld) {
                                Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                            }
                        }
                    }
                }
            }
        }
    } else {
        // Keep off-screen catalog controls and their preference observers out of composition.
        val layoutRowKeys = remember(catalogs) { catalogs.map(::catalogueLayoutRowKey) }
        val layoutModes = com.arflix.tv.ui.components.rememberCatalogueRowLayoutModes(layoutRowKeys)
        val listState = rememberLazyListState()
        LaunchedEffect(focusedIndex, catalogs.size) {
            if (focusedIndex < 0) return@LaunchedEffect
            androidx.compose.runtime.withFrameNanos { }
            val target = (focusedIndex + 1).coerceAtMost(catalogs.size + 3) // Heading is item zero.
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == target }
            if (item == null) {
                listState.animateScrollToItem(target)
            } else {
                val delta = settingsCategoryScrollDelta(
                    item.offset, item.size, info.viewportStartOffset, info.viewportEndOffset,
                    center = false
                )
                if (delta != 0f) listState.animateScrollBy(delta, tween(100, easing = FastOutSlowInEasing))
            }
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
          item(key = "heading", contentType = "SettingsScreen.heading") {
            header()
            if (selectionMode) {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.settings_n_selected, selectedIds.size), style = ArflixTypography.sectionTitle, color = TextPrimary)
                    Spacer(modifier = Modifier.weight(1f))
                    if (selectedIds.isNotEmpty()) { Box(modifier = Modifier.size(36.dp).clickable { selectedIds.forEach { id -> val cat = catalogs.find { it.id == id }; if (cat != null) onDeleteCatalog(cat) }; selectionMode = false; selectedIds = emptySet() }.background(DangerRed, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete), tint = Color.White, modifier = Modifier.size(20.dp)) }; Spacer(modifier = Modifier.width(12.dp)) }
                    Box(modifier = Modifier.size(36.dp).clickable { selectionMode = false; selectedIds = emptySet() }.background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.close), tint = Color.White, modifier = Modifier.size(20.dp)) }
                }
            }
            Text(text = stringResource(R.string.catalogs), style = ArflixTypography.caption, color = TextSecondary.copy(alpha = 0.65f), modifier = Modifier.padding(bottom = 20.dp))
          }
          item(key = "add", contentType = "SettingsScreen.add") {
            SettingsRow(icon = Icons.Default.Add, title = stringResource(R.string.add_catalog), subtitle = stringResource(R.string.add_catalog_desc), value = stringResource(R.string.settings_badge_add), isFocused = focusedIndex == 0, onClick = onAddCatalog, modifier = Modifier.settingsFocusSlot(0))
            Spacer(modifier = Modifier.height(16.dp))
          }
          item(key = "import", contentType = "SettingsScreen.import") {
            SettingsRow(icon = Icons.Default.Widgets, title = stringResource(R.string.settings_catalog_pack_import_title), subtitle = stringResource(R.string.settings_catalog_pack_import_desc), value = stringResource(R.string.settings_catalog_pack_import_badge), isFocused = focusedIndex == 1, onClick = onImportCatalogPack, modifier = Modifier.settingsFocusSlot(1))
            Spacer(modifier = Modifier.height(16.dp))
          }
          item(key = "collections", contentType = "SettingsScreen.collections") {
            SettingsRow(icon = if (builtInCollectionsEnabled) Icons.Default.Visibility else Icons.Default.VisibilityOff, title = stringResource(R.string.settings_builtin_collections_title), subtitle = stringResource(R.string.settings_builtin_collections_desc), value = stringResource(if (builtInCollectionsEnabled) R.string.on else R.string.off), isFocused = focusedIndex == 2, onClick = onToggleBuiltInCollections, modifier = Modifier.settingsFocusSlot(2))
            Spacer(modifier = Modifier.height(16.dp))
          }
            itemsIndexed(catalogs, key = { _, catalog -> "catalog:${catalog.id}" }, contentType = { _, _ -> "catalog" }) { index, catalog ->
                val rowFocusIndex = index + 3; val isRowFocused = focusedIndex == rowFocusIndex
                val currentPackId = catalog.packId
                val prevPackId = if (index > 0) catalogs[index - 1].packId else null
                val showPackHeader = currentPackId != null && currentPackId != prevPackId && catalog.isBulkDeletablePack
                TvCatalogSettingsRow(
                    catalog = catalog,
                    rowFocusIndex = rowFocusIndex,
                    isRowFocused = isRowFocused,
                    focusedActionIndex = if (isRowFocused) focusedActionIndex else -1,
                    isSelected = selectedIds.contains(catalog.id),
                    showPackHeader = showPackHeader,
                    layoutMode = layoutModes[catalogueLayoutRowKey(catalog)] ?: com.arflix.tv.ui.components.CardLayoutMode.LANDSCAPE,
                    onRenameCatalog = onRenameCatalog,
                    onMoveCatalogUp = onMoveCatalogUp,
                    onMoveCatalogDown = onMoveCatalogDown,
                    onUnpackCatalog = onUnpackCatalog,
                    onDeleteCatalog = onDeleteCatalog
                )
            }
        }
    }
}

// A restartable row boundary lets Compose skip unchanged neighbours on DPAD moves.
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvCatalogSettingsRow(
    catalog: CatalogConfig,
    rowFocusIndex: Int,
    isRowFocused: Boolean,
    focusedActionIndex: Int,
    isSelected: Boolean,
    showPackHeader: Boolean,
    layoutMode: com.arflix.tv.ui.components.CardLayoutMode,
    onRenameCatalog: (CatalogConfig) -> Unit,
    onMoveCatalogUp: (CatalogConfig) -> Unit,
    onMoveCatalogDown: (CatalogConfig) -> Unit,
    onUnpackCatalog: (CatalogConfig) -> Unit,
    onDeleteCatalog: (CatalogConfig) -> Unit
) {

                if (showPackHeader) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Archive,
                            contentDescription = null,
                            tint = Pink,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = catalog.effectivePackName.uppercase(),
                            style = ArflixTypography.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, letterSpacing = androidx.compose.ui.unit.TextUnit.Unspecified),
                            color = Pink
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                }

                val title = if (catalog.isPreinstalled && catalog.collectionRailKey == null) { when (catalog.kind) { CatalogKind.COLLECTION -> stringResource(R.string.settings_title_builtin_collection, catalog.title); CatalogKind.COLLECTION_RAIL -> stringResource(R.string.settings_title_builtin_rail, catalog.title); else -> stringResource(R.string.settings_title_builtin, catalog.title) } } else catalog.title
                val collectionFallback = stringResource(R.string.settings_collection_fallback)
                val addonFallback = stringResource(R.string.settings_source_addon)
                val subtitle = run {
                    val baseSubtitle = when {
                        catalog.kind == CatalogKind.COLLECTION_RAIL -> {
                            val group = (if (catalog.collectionRailKey != null) catalog.packName else catalog.collectionGroup?.name?.lowercase()?.replaceFirstChar { it.uppercase() }) ?: collectionFallback
                            stringResource(R.string.settings_group_rail, group)
                        }
                        catalog.kind == CatalogKind.COLLECTION -> {
                            val group = catalog.collectionGroup?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: collectionFallback
                            stringResource(R.string.settings_group_collection, group)
                        }
                        catalog.sourceType == CatalogSourceType.PREINSTALLED -> stringResource(R.string.settings_preinstalled_catalog)
                        catalog.sourceType == CatalogSourceType.ADDON -> {
                            val addonLabel = catalog.addonName?.takeIf { it.isNotBlank() } ?: addonFallback
                            stringResource(R.string.settings_from_source, addonLabel)
                        }
                        catalog.sourceType == CatalogSourceType.HOME_SERVER -> stringResource(R.string.settings_from_home_server)
                        catalog.sourceType == CatalogSourceType.YOUTUBE -> stringResource(R.string.youtube_video_count, YouTubeCollection.decode(catalog.sourceRef).size)
                        else -> catalog.sourceUrl ?: stringResource(R.string.settings_custom_catalog)
                    }
                    "Pack: ${catalog.effectivePackName} • $baseSubtitle"
                }
                val layoutToggleEnabled = catalog.kind != CatalogKind.COLLECTION_RAIL
                val layoutRowKey = remember(catalog.id, catalog.kind) { catalogueLayoutRowKey(catalog) }
                val focusRingColor = resolveAccentColor(fallback = Pink)
                // Moving a row can reuse its pixels instead of rasterizing six
                // outlined action chips and both text lines on every scroll frame.
                Row(modifier = Modifier.settingsFocusSlot(rowFocusIndex).fillMaxWidth().graphicsLayer {
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                }.background(if (isSelected) Pink.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)).border(width = if (isRowFocused) 2.dp else 0.dp, color = if (isRowFocused) focusRingColor else Color.Transparent, shape = RoundedCornerShape(12.dp)).clickable { onRenameCatalog(catalog) }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = if (isRowFocused || isSelected) TextPrimary else TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(subtitle, style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    CatalogActionChip(icon = Icons.Default.Edit, isFocused = isRowFocused && focusedActionIndex == 0, onClick = { onRenameCatalog(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.ArrowUpward, isFocused = isRowFocused && focusedActionIndex == 1, onClick = { onMoveCatalogUp(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.ArrowDownward, isFocused = isRowFocused && focusedActionIndex == 2, onClick = { onMoveCatalogDown(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogueRowLayoutToggleButton(
                        rowKey = layoutRowKey,
                        enabled = layoutToggleEnabled,
                        forceFocused = isRowFocused && focusedActionIndex == 3,
                        layoutMode = layoutMode
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.Unarchive, isFocused = isRowFocused && focusedActionIndex == 4, enabled = catalog.packId != null && catalog.isBulkDeletablePack, onClick = { onUnpackCatalog(catalog) })
                    Spacer(modifier = Modifier.width(6.dp))
                    CatalogActionChip(icon = Icons.Default.Delete, isFocused = isRowFocused && focusedActionIndex == 5, isDestructive = true, enabled = true, onClick = { onDeleteCatalog(catalog) })
                }
                Spacer(modifier = Modifier.height(10.dp))
}


private fun catalogueLayoutRowKey(catalog: CatalogConfig): String {
    return if (catalog.kind == CatalogKind.COLLECTION) {
        "collection:${catalog.id}"
    } else {
        "home:${catalog.id}"
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogActionChip(
    icon: ImageVector,
    isFocused: Boolean,
    isDestructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit = {}
) {
    // Support both D-pad focus AND touch pressed state. Focus is shown as a themed
    // border only (never a fill), matching every other settings control.
    val accent = resolveAccentColor(fallback = Pink)
    var isPressed by remember { mutableStateOf(false) }
    val visualActive = isFocused || isPressed
    val borderAccent = if (isDestructive) DangerRed else accent
    val bgColor = when {
        !enabled -> Color.Black.copy(alpha = 0.4f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val fgColor = when {
        !enabled -> Color.White.copy(alpha = 0.5f)
        visualActive && isDestructive -> DangerRed
        visualActive -> Color.White
        else -> Color.White.copy(alpha = 0.7f)
    }
    Box(
        modifier = Modifier
            .size(36.dp)
            .onPreviewKeyEvent { event ->
                if (!enabled || !isFocused || event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.Enter, Key.DirectionCenter -> {
                        onClick()
                        true
                    }
                    else -> false
                }
            }
            .clickable(enabled = enabled, onClick = onClick)
            .background(bgColor, RoundedCornerShape(8.dp))
            .border(
                width = if (visualActive) 2.dp else 1.dp,
                color = if (visualActive) borderAccent else Color.White.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(16.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StremioAddonsSettings(
    addons: List<com.arflix.tv.data.model.Addon> = emptyList(),
    isRefreshingAddons: Boolean = false,
    focusedIndex: Int = -1,
    focusedActionIndex: Int = 0,
    onToggleAddon: (String) -> Unit = {},
    onDeleteAddon: (String) -> Unit = {},
    onConfigureAddon: (com.arflix.tv.data.model.Addon) -> Unit = {},
    onAddCustomAddon: () -> Unit = {},
    onBrowseCommunityAddons: () -> Unit = {},
    onRefreshAddons: () -> Unit = {}
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val context = LocalContext.current

    if (isMobile) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            MobileSettingsCategory(title = stringResource(R.string.settings_section_add_addon)) {
                MobileSettingsRow(
                    icon = Icons.Default.Refresh,
                    title = stringResource(R.string.refresh_addons),
                    subtitle = stringResource(R.string.settings_refresh_addons_desc),
                    value = if (isRefreshingAddons) {
                        stringResource(R.string.settings_pulling_latest_addon)
                    } else {
                        ""
                    },
                    isFocused = false,
                    onClick = {
                        if (!isRefreshingAddons) onRefreshAddons()
                    }
                )
                MobileSettingsRow(
                    icon = Icons.Default.Explore,
                    title = stringResource(R.string.settings_community_addons),
                    subtitle = stringResource(R.string.settings_community_addons_desc),
                    value = "",
                    isFocused = false,
                    onClick = onBrowseCommunityAddons
                )
                MobileSettingsRow(
                    icon = Icons.Default.Add,
                    title = stringResource(R.string.add_addon),
                    subtitle = stringResource(R.string.settings_install_custom_addon),
                    value = "",
                    isFocused = false,
                    showDivider = false,
                    onClick = onAddCustomAddon
                )
            }
            MobileSettingsCategory(title = stringResource(R.string.settings_section_my_addons)) {
                if (addons.isEmpty()) {
                    MobileSettingsRow(icon = Icons.Default.Extension, title = stringResource(R.string.settings_no_addons_installed), value = "", isFocused = false, showDivider = false, onClick = {})
                } else {
                    addons.forEachIndexed { index, addon ->
                        val canDelete = addon.isRemovable
                        val settingsUrl = addon.settingsPageUrl
                        val needsSetup = addon.needsConfiguration && !addon.isEnabled
                        Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onToggleAddon(addon.id) }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AddonLogo(addon = addon, size = 32.dp, fallbackTint = TextSecondary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(addon.name, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (needsSetup) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    AddonSetupRequiredChip()
                                } else {
                                    Text(addon.description, style = ArflixTypography.caption.copy(fontSize = 13.sp), color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            if (needsSetup && settingsUrl != null) {
                                // Replaces the toggle: it cannot be switched on before setup anyway,
                                // and the row is too narrow on phones for both.
                                Box(modifier = Modifier.clickable { openExternalUrl(context, settingsUrl) }.background(AddonSetupRequiredColor, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
                                    Text(stringResource(R.string.settings_addon_setup), style = ArflixTypography.button.copy(fontSize = 13.sp), color = Color.Black, maxLines = 1)
                                }
                            } else {
                                // Toggle switch
                                Box(modifier = Modifier.width(44.dp).height(24.dp).background(color = if (addon.isEnabled) SuccessGreen else Color.White.copy(alpha = 0.2f), shape = RoundedCornerShape(16.dp)).padding(3.dp), contentAlignment = if (addon.isEnabled) Alignment.CenterEnd else Alignment.CenterStart) {
                                    Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(start = 56.dp, end = 8.dp), horizontalArrangement = Arrangement.End) {
                            if (settingsUrl != null && !needsSetup) {
                                Spacer(modifier = Modifier.width(12.dp))
                                Box(modifier = Modifier.size(48.dp).clickable { openExternalUrl(context, settingsUrl) }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.settings_addon_configure), tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                            if (canDelete) {
                                Spacer(modifier = Modifier.width(12.dp))
                                Box(modifier = Modifier.size(48.dp).clickable { onDeleteAddon(addon.id) }, contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.settings_cd_delete_addon), tint = TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        }
                        if (index < addons.size - 1) {
                            Box(modifier = Modifier.fillMaxWidth().height(1.dp).padding(horizontal = 16.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                }
            }
        }
    } else {
        // TV UI
        Column {
            Text(stringResource(R.string.settings_section_stremio_addons), style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp), color = TextSecondary, modifier = Modifier.padding(bottom = 10.dp))
            if (addons.isEmpty()) {
                Text(stringResource(R.string.settings_no_addons_installed), style = ArflixTypography.body, color = TextSecondary)
            } else {
                addons.forEachIndexed { index, addon ->
                    AddonRow(
                        addon = addon,
                        isFocused = focusedIndex == index,
                        focusedAction = if (focusedIndex == index) focusedActionIndex else -1,
                        onToggle = { onToggleAddon(addon.id) },
                        onConfigure = { onConfigureAddon(addon) },
                        onDelete = { onDeleteAddon(addon.id) },
                        modifier = Modifier.settingsFocusSlot(index)
                    )
                    if (index < addons.size - 1) { Spacer(modifier = Modifier.height(12.dp)) }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            Row(
                modifier = Modifier
                    .settingsFocusSlot(addons.size)
                    .fillMaxWidth()
                    .clickable(enabled = !isRefreshingAddons, onClick = onRefreshAddons)
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .settingsFocusOutline(focusedIndex == addons.size, cornerRadius = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, tint = Pink, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(
                        if (isRefreshingAddons) {
                            R.string.settings_pulling_latest_addon
                        } else {
                            R.string.refresh_addons
                        }
                    ),
                    style = ArflixTypography.button,
                    color = Pink
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .settingsFocusSlot(addons.size + 1)
                    .fillMaxWidth()
                    .clickable(onClick = onBrowseCommunityAddons)
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .settingsFocusOutline(focusedIndex == addons.size + 1, cornerRadius = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Explore, contentDescription = null, tint = Pink, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(stringResource(R.string.settings_community_addons), style = ArflixTypography.button, color = Pink)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .settingsFocusSlot(addons.size + 2)
                    .fillMaxWidth()
                    .clickable(onClick = onAddCustomAddon)
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .settingsFocusOutline(focusedIndex == addons.size + 2, cornerRadius = 12.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Default.Widgets, contentDescription = null, tint = Pink, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(12.dp))
                Text(stringResource(R.string.add_addon), style = ArflixTypography.button, color = Pink)
            }
        }
    }
}

@Composable
private fun AddonStatusChip(
    text: String,
    background: Color,
    textColor: Color
) {
    Box(
        modifier = Modifier
            .background(background, CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = textColor,
            maxLines = 1
        )
    }
}

@Composable
private fun AddonRow(
    addon: com.arflix.tv.data.model.Addon,
    isFocused: Boolean,
    focusedAction: Int = -1,
    onToggle: () -> Unit,
    onConfigure: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val actions = addonRowActions(addon)
    val focusedRowAction = if (isFocused) actions.getOrNull(focusedAction) else null
    val isToggleFocused = focusedRowAction == AddonRowAction.TOGGLE
    val isConfigureFocused = focusedRowAction == AddonRowAction.CONFIGURE
    val isDeleteFocused = focusedRowAction == AddonRowAction.DELETE
    val isEnabled = addon.isEnabled
    val needsSetup = addon.needsConfiguration && !isEnabled
    val focusRingColor = resolveAccentColor(fallback = Pink)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onToggle() }
            .background(
                Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(12.dp)
            )
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) focusRingColor else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Pink.copy(alpha = 0.2f), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                AddonLogo(addon = addon, size = 32.dp, fallbackTint = Pink)
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column {
                Text(
                    text = addon.name,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = addon.description,
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AddonStatusChip(
                        text = stringResource(R.string.settings_status_installed),
                        background = Color(0xFF2563EB).copy(alpha = 0.18f),
                        textColor = Color(0xFF93C5FD)
                    )
                    AddonStatusChip(
                        text = if (isEnabled) stringResource(R.string.settings_enabled) else stringResource(R.string.settings_disabled),
                        background = if (isEnabled) SuccessGreen.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f),
                        textColor = if (isEnabled) SuccessGreen else TextSecondary
                    )
                    if (needsSetup) {
                        AddonStatusChip(
                            text = stringResource(R.string.settings_addon_setup_required),
                            background = AddonSetupRequiredColor,
                            textColor = Color.Black
                        )
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .border(
                        width = if (isToggleFocused) 2.dp else 0.dp,
                        color = if (isToggleFocused) focusRingColor else Color.Transparent,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(24.dp)
                        .background(
                            color = if (isEnabled) SuccessGreen else Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .padding(3.dp),
                    contentAlignment = if (isEnabled) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(
                                color = Color.White,
                                shape = RoundedCornerShape(12.dp)
                            )
                    )
                }
            }

            if (AddonRowAction.CONFIGURE in actions) {
                CatalogActionChip(
                    icon = Icons.Default.Settings,
                    isFocused = isConfigureFocused,
                    onClick = onConfigure
                )
            }

            if (AddonRowAction.DELETE in actions) {
                CatalogActionChip(
                    icon = Icons.Default.Delete,
                    isFocused = isDeleteFocused,
                    isDestructive = true,
                    onClick = onDelete
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AccountsSettings(
    rows: List<Int>,
    isCloudAuthenticated: Boolean,
    cloudEmail: String?,
    cloudHint: String?,
    isTraktAuthenticated: Boolean,
    isMdbListConnected: Boolean,
    onConnectMdbList: () -> Unit,
    onCancelMdbList: () -> Unit = {},
    onDisconnectMdbList: () -> Unit,
    isSimklConnected: Boolean = false,
    onConnectSimkl: () -> Unit = {},
    onCancelSimkl: () -> Unit = {},
    onDisconnectSimkl: () -> Unit = {},
    onToggleWeTrakr: () -> Unit = {},
    trackingUiState: SettingsUiState,
    onTrackingReadMode: (
        com.arflix.tv.data.repository.sync.TrackingFeature,
        com.arflix.tv.data.repository.sync.TrackingReadMode
    ) -> Unit,
    onTrackingWriteTarget: (com.arflix.tv.data.repository.sync.SyncProvider, Boolean) -> Unit,
    isForceCloudSyncing: Boolean,
    lastCloudSyncStatus: String?,
    diagnosticsSharingEnabled: Boolean,
    usageStatisticsEnabled: Boolean,
    isSelfUpdateSupported: Boolean,
    updateStatus: com.arflix.tv.updater.UpdateStatus,
    focusedIndex: Int,
    onConnectCloud: () -> Unit,
    onDisconnectCloud: () -> Unit,
    onConnectTrakt: () -> Unit,
    onCancelTrakt: () -> Unit = {},
    onDisconnectTrakt: () -> Unit,
    onForceCloudSync: () -> Unit,
    onForceTraktSync: () -> Unit = {},
    onSwitchProfile: () -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    quietUpdateNotifications: Boolean = false,
    onQuietUpdateNotificationsToggle: (Boolean) -> Unit = {},
    onDiagnosticsSharingToggle: (Boolean) -> Unit,
    onUsageStatisticsToggle: (Boolean) -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDataDeletion: () -> Unit,
    onOpenCredits: () -> Unit,
    onSkipProfileSelectionToggle: (Boolean) -> Unit
) {
    Column {
        rows.forEachIndexed { index, rowId ->
            if (index > 0) Spacer(modifier = Modifier.height(16.dp))
            SettingsRecomposeScope {
                when (rowId) {
                    0 -> {
                        AccountRow(
                            name = stringResource(R.string.settings_arvio_cloud),
                            description = cloudEmail ?: stringResource(R.string.settings_cloud_account_desc),
                            isConnected = isCloudAuthenticated,
                            isWorking = false,
                            authCode = null,
                            authUrl = null,
                            isFocused = focusedIndex == index,
                            onConnect = {
                                onConnectCloud()
                            },
                            onDisconnect = onDisconnectCloud,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = cloudHint
                        )
                    }
                    ACCOUNT_PROFILE_PICKER_ROW -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.skip_profile),
                            subtitle = stringResource(R.string.skip_profile_desc),
                            isEnabled = trackingUiState.skipProfileSelection,
                            isFocused = focusedIndex == index,
                            onToggle = onSkipProfileSelectionToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    1 -> {
                        // Trakt.tv
                        AccountRow(
                            name = "Trakt.tv",
                            description = when {
                                trackingUiState.traktReconnectRequired -> stringResource(R.string.trakt_reconnect_required)
                                isTraktAuthenticated && trackingUiState.traktUnavailable -> stringResource(R.string.trakt_session_unavailable)
                                isTraktAuthenticated && !trackingUiState.traktUsername.isNullOrBlank() ->
                                    stringResource(R.string.settings_connected_as, "@${trackingUiState.traktUsername}")
                                else -> stringResource(R.string.settings_trakt_desc)
                            },
                            isConnected = isTraktAuthenticated,
                            isWorking = trackingUiState.isTraktAuthStarting || trackingUiState.isTraktPolling,
                            authCode = trackingUiState.traktCode?.userCode,
                            authUrl = trackingUiState.traktCode?.verificationUrl,
                            isFocused = focusedIndex == index,
                            onConnect = { if (trackingUiState.isTraktPolling) onCancelTrakt() else onConnectTrakt() },
                            onDisconnect = onDisconnectTrakt,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = null  // Don't show expiration - Trakt tokens auto-refresh
                        )
                    }
                    2 -> {
                        // MDBList (per-profile alternative to Trakt)
                        AccountRow(
                            name = stringResource(R.string.mdblist_account),
                            description = when {
                                isMdbListConnected && trackingUiState.mdbListReconnectRequired -> stringResource(R.string.mdblist_reconnect_required)
                                isMdbListConnected && trackingUiState.mdbListUnavailable -> stringResource(R.string.mdblist_session_unavailable)
                                isMdbListConnected && !trackingUiState.mdbListUsername.isNullOrBlank() ->
                                    stringResource(R.string.settings_connected_as, "@${trackingUiState.mdbListUsername}")
                                else -> stringResource(R.string.settings_mdblist_tagline)
                            },
                            isConnected = isMdbListConnected && !trackingUiState.mdbListReconnectRequired,
                            isWorking = trackingUiState.mdbListConnecting || trackingUiState.isMdbListPolling,
                            authCode = trackingUiState.mdbListCode,
                            authUrl = trackingUiState.mdbListUrl,
                            isFocused = focusedIndex == index,
                            onConnect = { if (trackingUiState.isMdbListPolling) onCancelMdbList() else onConnectMdbList() },
                            onDisconnect = onDisconnectMdbList,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = null
                        )
                    }
                    3 -> {
                        // Simkl (per-profile alternative to Trakt)
                        AccountRow(
                            name = "Simkl",
                            description = stringResource(R.string.settings_simkl_tagline),
                            isConnected = isSimklConnected,
                            isWorking = trackingUiState.isSimklAuthStarting || trackingUiState.isSimklPolling,
                            authCode = trackingUiState.simklUserCode,
                            authUrl = trackingUiState.simklVerificationUrl,
                            isFocused = focusedIndex == index,
                            onConnect = { if (trackingUiState.isSimklPolling) onCancelSimkl() else onConnectSimkl() },
                            onDisconnect = onDisconnectSimkl,
                            modifier = Modifier.settingsFocusSlot(index),
                            expirationText = null
                        )
                    }
                    4 -> {
                        AccountRow(
                            name = "WeTrakr",
                            description = stringResource(R.string.settings_wetrakr_tagline),
                            isConnected = trackingUiState.isWeTrakrConnected,
                            isWorking = trackingUiState.weTrakrBusy,
                            authCode = trackingUiState.weTrakrCode?.userCode,
                            authUrl = trackingUiState.weTrakrCode?.verificationUrl,
                            isFocused = focusedIndex == index,
                            onConnect = onToggleWeTrakr,
                            onDisconnect = onToggleWeTrakr,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    5 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_routing_watchlist_source),
                            description = stringResource(R.string.settings_routing_watchlist_source_desc),
                            actionLabel = trackingModeLabel(trackingUiState.trackingWatchlistReadMode),
                            isFocused = focusedIndex == index,
                            onClick = {
                                onTrackingReadMode(
                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHLIST,
                                    nextTrackingMode(trackingUiState.trackingWatchlistReadMode, trackingUiState)
                                )
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    6 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_routing_continue_source),
                            description = stringResource(R.string.settings_routing_continue_source_desc),
                            actionLabel = trackingModeLabel(trackingUiState.trackingContinueReadMode),
                            isFocused = focusedIndex == index,
                            onClick = {
                                onTrackingReadMode(
                                    com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING,
                                    nextTrackingMode(trackingUiState.trackingContinueReadMode, trackingUiState)
                                )
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    7 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_routing_watched_source),
                            description = stringResource(R.string.settings_routing_watched_source_desc),
                            actionLabel = trackingModeLabel(trackingUiState.trackingWatchedReadMode),
                            isFocused = focusedIndex == index,
                            onClick = {
                                onTrackingReadMode(
                                    com.arflix.tv.data.repository.sync.TrackingFeature.WATCHED,
                                    nextTrackingMode(trackingUiState.trackingWatchedReadMode, trackingUiState)
                                )
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    8 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_routing_update_trakt),
                            subtitle = stringResource(if (isTraktAuthenticated) R.string.settings_routing_update_trakt_on else R.string.settings_routing_update_trakt_off),
                            isEnabled = isTraktAuthenticated && trackingUiState.trackingWriteToTrakt,
                            isFocused = focusedIndex == index,
                            onToggle = { enabled -> if (isTraktAuthenticated) onTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.TRAKT, enabled) },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    9 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_routing_update_simkl),
                            subtitle = stringResource(if (isSimklConnected) R.string.settings_routing_update_simkl_on else R.string.settings_routing_update_simkl_off),
                            isEnabled = isSimklConnected && trackingUiState.trackingWriteToSimkl,
                            isFocused = focusedIndex == index,
                            onToggle = { enabled -> if (isSimklConnected) onTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.SIMKL, enabled) },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    10 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_wetrakr_update),
                            subtitle = stringResource(if (trackingUiState.isWeTrakrConnected) R.string.settings_routing_update_wetrakr_on else R.string.settings_routing_update_wetrakr_off),
                            isEnabled = trackingUiState.isWeTrakrConnected && trackingUiState.trackingWriteToWeTrakr,
                            isFocused = focusedIndex == index,
                            onToggle = { if (trackingUiState.isWeTrakrConnected) onTrackingWriteTarget(com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR, it) },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    13 -> {
                        // Discord RPC
                        val context = LocalContext.current
                        val isDiscordLoggedIn by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isLoggedInFlow.collectAsStateWithLifecycle(initialValue = false)
                        val discordUsername by com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.usernameFlow.collectAsStateWithLifecycle(initialValue = null)
                        val isDiscordSupported = com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.isSupported
                        AccountRow(
                            name = "Discord Rich Presence",
                            description = when {
                                !isDiscordSupported -> stringResource(R.string.discord_not_included_in_build)
                                isDiscordLoggedIn && !discordUsername.isNullOrBlank() -> stringResource(R.string.settings_connected_as, discordUsername.orEmpty())
                                else -> ""
                            },
                            isConnected = isDiscordLoggedIn,
                            isWorking = false,
                            isEnabled = isDiscordSupported,
                            isFocused = focusedIndex == index,
                            onConnect = {
                                com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.login(context)
                            },
                            onDisconnect = {
                                com.arflix.tv.ui.screens.details.discord.DiscordRpcManager.logout()
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    14 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.force_cloud_sync),
                            description = if (isForceCloudSyncing) {
                                stringResource(R.string.settings_sync_local_cloud_now)
                            } else if (!lastCloudSyncStatus.isNullOrBlank()) {
                                lastCloudSyncStatus
                            } else if (isCloudAuthenticated) {
                                stringResource(R.string.settings_upload_restore_now)
                            } else {
                                stringResource(R.string.settings_signin_to_force_sync)
                            },
                            actionLabel = if (isForceCloudSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
                            isFocused = focusedIndex == index,
                            onClick = { if (!isForceCloudSyncing) onForceCloudSync() },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    15 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_force_trakt_sync),
                            description = if (trackingUiState.isSyncing) {
                                stringResource(R.string.settings_syncing_trakt_now)
                            } else {
                                stringResource(R.string.settings_force_trakt_sync_desc)
                            },
                            actionLabel = if (trackingUiState.isSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
                            isFocused = focusedIndex == index,
                            onClick = { if (!trackingUiState.isSyncing) onForceTraktSync() },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    16 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.app_update),
                            description = when {
                                !isSelfUpdateSupported -> stringResource(R.string.settings_update_managed_play)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.ReadyToInstall -> stringResource(R.string.settings_update_ready_install)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Installing && updateStatus.preparing != null ->
                                    stringResource(R.string.update_msg_preparing_install)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Installing ->
                                    stringResource(R.string.update_msg_android_installing)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Checking -> stringResource(R.string.settings_update_checking)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.UpdateAvailable -> stringResource(R.string.settings_update_available_format, updateStatus.update.title.ifBlank { updateStatus.update.tag })
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Success -> stringResource(R.string.settings_update_latest)
                                else -> stringResource(R.string.settings_update_check_releases)
                            },
                            actionLabel = when {
                                !isSelfUpdateSupported -> stringResource(R.string.settings_badge_play)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.ReadyToInstall -> stringResource(R.string.settings_badge_install)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Installing && updateStatus.preparing != null ->
                                    "${((updateStatus.preparing ?: 0f) * 100).toInt()}%"
                                updateStatus is com.arflix.tv.updater.UpdateStatus.Checking -> stringResource(R.string.settings_badge_checking)
                                updateStatus is com.arflix.tv.updater.UpdateStatus.UpdateAvailable -> stringResource(R.string.settings_badge_update)
                                else -> stringResource(R.string.settings_badge_check)
                            },
                            isFocused = focusedIndex == index,
                            onClick = {
                                if (updateStatus is com.arflix.tv.updater.UpdateStatus.ReadyToInstall) onInstallUpdate() else onCheckUpdates()
                            },
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    17 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_quiet_update_notifications),
                            subtitle = stringResource(R.string.settings_quiet_update_notifications_desc),
                            isEnabled = quietUpdateNotifications,
                            isFocused = focusedIndex == index,
                            onToggle = onQuietUpdateNotificationsToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    18 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_diagnostics_sharing),
                            subtitle = stringResource(R.string.settings_diagnostics_sharing_desc),
                            isEnabled = diagnosticsSharingEnabled,
                            isFocused = focusedIndex == index,
                            onToggle = onDiagnosticsSharingToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    19 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_privacy_policy),
                            description = stringResource(R.string.settings_privacy_policy_desc),
                            actionLabel = stringResource(R.string.settings_badge_open),
                            isFocused = focusedIndex == index,
                            onClick = onOpenPrivacy,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    20 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.settings_account_data_deletion),
                            description = stringResource(R.string.settings_account_data_deletion_desc),
                            actionLabel = stringResource(R.string.settings_badge_open),
                            isFocused = focusedIndex == index,
                            onClick = onOpenDataDeletion,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    21 -> {
                        SettingsActionRow(
                            title = stringResource(R.string.about_credits),
                            description = stringResource(R.string.about_credits_description),
                            actionLabel = stringResource(R.string.settings_badge_open),
                            isFocused = focusedIndex == index,
                            onClick = onOpenCredits,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                    22 -> {
                        SettingsToggleRow(
                            title = stringResource(R.string.settings_usage_statistics),
                            subtitle = stringResource(R.string.settings_usage_statistics_desc),
                            isEnabled = usageStatisticsEnabled,
                            isFocused = focusedIndex == index,
                            onToggle = onUsageStatisticsToggle,
                            modifier = Modifier.settingsFocusSlot(index)
                        )
                    }
                }
            }
        }
    }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AccountActionRow(
    title: String,
    description: String,
    actionLabel: String,
    isEnabled: Boolean,
    isFocused: Boolean
) {
    val focusRingColor = resolveAccentColor(fallback = Pink)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(12.dp)
            )
            .border(
                width = if (isFocused) 2.dp else 0.dp,
                color = if (isFocused) focusRingColor else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (description.isNotEmpty()) {
                Text(
                    text = description,
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .background(
                    if (isEnabled) Pink.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f),
                    CircleShape
                )
                .border(
                    1.dp,
                    if (isEnabled) Pink.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.15f),
                    CircleShape
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = actionLabel.uppercase(),
                style = ArflixTypography.label.copy(fontSize = 11.sp, letterSpacing = 0.5.sp),
                color = if (isEnabled) Pink else TextSecondary,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SettingsActionRow(
    title: String,
    description: String,
    actionLabel: String,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsRow(
        title = title,
        subtitle = description,
        value = actionLabel,
        isFocused = isFocused,
        onClick = onClick,
        modifier = modifier
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AccountDisconnectConfirmDialog(
    title: String,
    description: String,
    confirmLabel: String = stringResource(R.string.settings_disconnect),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    var focusedButton by remember { mutableIntStateOf(0) } // 0 = cancel, 1 = disconnect
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // onPreviewKeyEvent on the root Box fires for ANY focused child (Cancel button,
    // Disconnect button, or the Box itself). This is intentional: it intercepts key
    // events BEFORE clickable children can handle them, preventing the Cancel button
    // from firing via its own clickable when the user presses OK/Enter to open the dialog.
    BackHandler {
        onDismiss()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.65f))
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Back, Key.Escape -> { onDismiss(); true }
                    Key.DirectionLeft  -> { focusedButton = if (isRtl) 1 else 0; true }
                    Key.DirectionRight -> { focusedButton = if (isRtl) 0 else 1; true }
                    Key.Enter, Key.DirectionCenter -> {
                        if (focusedButton == 0) onDismiss() else onConfirm()
                        true
                    }
                    else -> false
                }
            }
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 360.dp)
                .background(BackgroundElevated, RoundedCornerShape(16.dp))
                .clickable(enabled = false) {}
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = 18.sp),
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (focusedButton == 0) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.06f),
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (focusedButton == 0) 2.dp else 0.dp,
                            color = if (focusedButton == 0) Color.White.copy(alpha = 0.5f) else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onDismiss() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.cancel).uppercase(),
                        style = ArflixTypography.label.copy(fontSize = 12.sp),
                        color = TextPrimary
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            if (focusedButton == 1) Pink.copy(alpha = 0.3f) else Pink.copy(alpha = 0.12f),
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (focusedButton == 1) 2.dp else 1.dp,
                            color = if (focusedButton == 1) Pink else Pink.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .clickable { onConfirm() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = confirmLabel.uppercase(),
                        style = ArflixTypography.label.copy(fontSize = 12.sp),
                        color = Pink
                    )
                }
            }
        }
    }
}

// ========== Tracking Integrations Mobile Sub-Page ==========

/**
 * Full Tracking Integrations sub-page rendered inside MobileSettingsSubPage.
 * Uses standard MobileSettingsCategory blocks matching the rest of the settings UI.
 */
@Composable
private fun TrackingIntegrationsPage(
    uiState: SettingsUiState,
    onConnectTrakt: () -> Unit,
    onCancelTrakt: () -> Unit = {},
    onDisconnectTrakt: () -> Unit,
    onConnectMdbList: () -> Unit = {},
    onCancelMdbList: () -> Unit = {},
    onDisconnectMdbList: () -> Unit,
    onConnectSimkl: () -> Unit = {},
    onCancelSimkl: () -> Unit = {},
    onDisconnectSimkl: () -> Unit = {},
    onToggleWeTrakr: () -> Unit = {},
    onReadMode: (
        com.arflix.tv.data.repository.sync.TrackingFeature,
        com.arflix.tv.data.repository.sync.TrackingReadMode
    ) -> Unit = { _, _ -> },
    onWriteTarget: (com.arflix.tv.data.repository.sync.SyncProvider, Boolean) -> Unit = { _, _ -> },
    onForceSync: () -> Unit = {}
) {
    var showMdbListDisconnectConfirm by remember { mutableStateOf(false) }
    var showTraktDisconnectConfirm by remember { mutableStateOf(false) }
    if (showMdbListDisconnectConfirm) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.mdblist_disconnect_confirm_title),
            description = stringResource(R.string.mdblist_disconnect_confirm_desc),
            onConfirm = {
                showMdbListDisconnectConfirm = false
                onDisconnectMdbList()
            },
            onDismiss = { showMdbListDisconnectConfirm = false }
        )
    }
    if (showTraktDisconnectConfirm) {
        AccountDisconnectConfirmDialog(
            title = stringResource(R.string.settings_trakt_disconnect_confirm_title),
            description = stringResource(R.string.settings_trakt_disconnect_confirm_desc),
            onConfirm = {
                showTraktDisconnectConfirm = false
                onDisconnectTrakt()
            },
            onDismiss = { showTraktDisconnectConfirm = false }
        )
    }

    val activeProviders = buildList {
        if (uiState.isTraktAuthenticated) add("Trakt")
        if (uiState.isMdbListConnected) add("MDBList")
        if (uiState.isSimklConnected) add("Simkl")
        if (uiState.isWeTrakrConnected) add("WeTrakr")
    }
    val activeProvider = if (activeProviders.isNotEmpty()) {
        activeProviders.joinToString(", ")
    } else {
        stringResource(R.string.settings_tracking_none)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // Section 1: SYNC STATS (2x2 grid with BackgroundElevated chips)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.settings_tracking_section_stats),
                style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
                color = TextSecondary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_movies),
                        value = if (uiState.syncedMovies > 0) uiState.syncedMovies.toString() else "\u2014",
                        modifier = Modifier.weight(1f)
                    )
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_episodes),
                        value = if (uiState.syncedEpisodes > 0) uiState.syncedEpisodes.toString() else "\u2014",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_provider),
                        value = activeProvider,
                        modifier = Modifier.weight(1f)
                    )
                    TrackingStatChip(
                        label = stringResource(R.string.settings_tracking_last_sync),
                        value = uiState.lastSyncTime ?: "\u2014",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        MobileSettingsCategory(title = stringResource(R.string.settings_section_actions)) {
            MobileSettingsRow(
                icon = Icons.Default.Sync,
                title = stringResource(R.string.settings_force_trakt_sync),
                subtitle = if (uiState.isSyncing) {
                    stringResource(R.string.settings_syncing_trakt_now)
                } else {
                    stringResource(R.string.settings_force_trakt_sync_desc)
                },
                value = if (uiState.isSyncing) stringResource(R.string.settings_badge_syncing) else stringResource(R.string.settings_badge_sync),
                isFocused = false,
                showDivider = false,
                onClick = { if (!uiState.isSyncing) onForceSync() }
            )
        }

        // Section 2: SERVICES
        MobileSettingsCategory(title = stringResource(R.string.settings_tracking_section_services)) {
            // Trakt
            TrackingServiceRow(
                iconRes = R.drawable.ic_trakt,
                title = "Trakt",
                tagline = stringResource(when {
                    uiState.traktReconnectRequired -> R.string.trakt_reconnect_required
                    uiState.isTraktAuthenticated && uiState.traktUnavailable -> R.string.trakt_session_unavailable
                    else -> R.string.settings_trakt_tagline
                }),
                isConnected = uiState.isTraktAuthenticated,
                isWorking = uiState.isTraktPolling || uiState.isTraktAuthStarting,
                connectedAs = uiState.traktUsername,
                showDivider = true,
                onConnect = {
                    if (uiState.isTraktPolling) {
                        onCancelTrakt()
                    } else {
                        onConnectTrakt()
                    }
                },
                onDisconnect = { showTraktDisconnectConfirm = true }
            )

            // MDBList
            TrackingServiceRow(
                iconRes = R.drawable.ic_mdblist,
                title = "MDBList",
                tagline = stringResource(when {
                    uiState.isMdbListConnected && uiState.mdbListReconnectRequired -> R.string.mdblist_reconnect_required
                    uiState.isMdbListConnected && uiState.mdbListUnavailable -> R.string.mdblist_session_unavailable
                    else -> R.string.settings_mdblist_tagline
                }),
                isConnected = uiState.isMdbListConnected && !uiState.mdbListReconnectRequired,
                isWorking = uiState.mdbListConnecting || uiState.isMdbListPolling,
                connectedAs = if (uiState.isMdbListConnected) (uiState.mdbListUsername ?: stringResource(R.string.connected)) else null,
                showDivider = true,
                onConnect = {
                    if (uiState.isMdbListPolling) {
                        onCancelMdbList()
                    } else {
                        onConnectMdbList()
                    }
                },
                onDisconnect = { showMdbListDisconnectConfirm = true }
            )

            // Simkl
            TrackingServiceRow(
                iconRes = R.drawable.ic_simkl,
                title = "Simkl",
                tagline = stringResource(R.string.settings_simkl_tagline),
                isConnected = uiState.isSimklConnected,
                isWorking = uiState.isSimklAuthStarting || uiState.isSimklPolling,
                connectedAs = if (uiState.isSimklConnected) (uiState.simklUsername ?: stringResource(R.string.connected)) else null,
                comingSoon = false,
                showDivider = true,
                onConnect = {
                    if (uiState.isSimklPolling || uiState.isSimklConnected) {
                        onCancelSimkl()
                    } else {
                        onConnectSimkl()
                    }
                },
                onDisconnect = onDisconnectSimkl
            )

            // WeTrakr
            TrackingServiceRow(
                iconRes = R.drawable.ic_wetrakr,
                title = "WeTrakr",
                tagline = stringResource(R.string.settings_wetrakr_tagline),
                isConnected = uiState.isWeTrakrConnected,
                isWorking = uiState.weTrakrBusy,
                connectedAs = null,
                comingSoon = false,
                showDivider = false,
                onConnect = onToggleWeTrakr,
                onDisconnect = onToggleWeTrakr
            )
        }

        if (uiState.isTraktAuthenticated || uiState.isSimklConnected || uiState.isMdbListConnected || uiState.isWeTrakrConnected) {
            MobileSettingsCategory(title = stringResource(R.string.settings_data_routing)) {
                TrackingRoutingRow(
                    title = stringResource(R.string.settings_routing_watchlist_source),
                    value = trackingModeLabel(uiState.trackingWatchlistReadMode),
                    showDivider = true,
                    onClick = {
                        onReadMode(
                            com.arflix.tv.data.repository.sync.TrackingFeature.WATCHLIST,
                            nextTrackingMode(uiState.trackingWatchlistReadMode, uiState)
                        )
                    }
                )
                TrackingRoutingRow(
                    title = stringResource(R.string.settings_routing_continue_source),
                    value = trackingModeLabel(uiState.trackingContinueReadMode),
                    showDivider = true,
                    onClick = {
                        onReadMode(
                            com.arflix.tv.data.repository.sync.TrackingFeature.CONTINUE_WATCHING,
                            nextTrackingMode(uiState.trackingContinueReadMode, uiState)
                        )
                    }
                )
                TrackingRoutingRow(
                    title = stringResource(R.string.settings_routing_watched_source),
                    value = trackingModeLabel(uiState.trackingWatchedReadMode),
                    showDivider = uiState.isTraktAuthenticated || uiState.isSimklConnected || uiState.isWeTrakrConnected,
                    onClick = {
                        onReadMode(
                            com.arflix.tv.data.repository.sync.TrackingFeature.WATCHED,
                            nextTrackingMode(uiState.trackingWatchedReadMode, uiState)
                        )
                    }
                )
                if (uiState.isTraktAuthenticated) {
                    TrackingRoutingRow(
                        title = stringResource(R.string.settings_routing_update_trakt),
                        value = stringResource(if (uiState.trackingWriteToTrakt) R.string.on else R.string.off),
                        showDivider = uiState.isSimklConnected || uiState.isWeTrakrConnected,
                        onClick = {
                            onWriteTarget(
                                com.arflix.tv.data.repository.sync.SyncProvider.TRAKT,
                                !uiState.trackingWriteToTrakt
                            )
                        }
                    )
                }
                if (uiState.isSimklConnected) {
                    TrackingRoutingRow(
                        title = stringResource(R.string.settings_routing_update_simkl),
                        value = stringResource(if (uiState.trackingWriteToSimkl) R.string.on else R.string.off),
                        showDivider = uiState.isWeTrakrConnected,
                        onClick = {
                            onWriteTarget(
                                com.arflix.tv.data.repository.sync.SyncProvider.SIMKL,
                                !uiState.trackingWriteToSimkl
                            )
                        }
                    )
                }
                if (uiState.isWeTrakrConnected) {
                    TrackingRoutingRow(
                        title = stringResource(R.string.settings_wetrakr_update),
                        value = stringResource(if (uiState.trackingWriteToWeTrakr) R.string.on else R.string.off),
                        showDivider = false,
                        onClick = {
                            onWriteTarget(
                                com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR,
                                !uiState.trackingWriteToWeTrakr
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun trackingModeLabel(mode: com.arflix.tv.data.repository.sync.TrackingReadMode): String = when (mode) {
    com.arflix.tv.data.repository.sync.TrackingReadMode.BOTH -> "Trakt + Simkl"
    com.arflix.tv.data.repository.sync.TrackingReadMode.TRAKT -> "Trakt"
    com.arflix.tv.data.repository.sync.TrackingReadMode.SIMKL -> "Simkl"
    com.arflix.tv.data.repository.sync.TrackingReadMode.WETRAKR -> "WeTrakr"
    com.arflix.tv.data.repository.sync.TrackingReadMode.MDBLIST -> "MDBList"
    com.arflix.tv.data.repository.sync.TrackingReadMode.AUTO -> stringResource(R.string.settings_tracking_mode_automatic)
}

private fun nextTrackingMode(
    current: com.arflix.tv.data.repository.sync.TrackingReadMode,
    state: SettingsUiState
): com.arflix.tv.data.repository.sync.TrackingReadMode {
    val choices = buildList {
        if (state.isTraktAuthenticated && state.isSimklConnected) {
            add(com.arflix.tv.data.repository.sync.TrackingReadMode.BOTH)
        }
        if (state.isTraktAuthenticated) add(com.arflix.tv.data.repository.sync.TrackingReadMode.TRAKT)
        if (state.isSimklConnected) add(com.arflix.tv.data.repository.sync.TrackingReadMode.SIMKL)
        if (state.isWeTrakrConnected) add(com.arflix.tv.data.repository.sync.TrackingReadMode.WETRAKR)
        if (state.isMdbListConnected) add(com.arflix.tv.data.repository.sync.TrackingReadMode.MDBLIST)
    }.distinct()
    if (choices.isEmpty()) return com.arflix.tv.data.repository.sync.TrackingReadMode.AUTO
    val index = choices.indexOf(current)
    return choices[(index + 1).mod(choices.size)]
}

@Composable
private fun TrackingRoutingRow(
    title: String,
    value: String,
    showDivider: Boolean,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = ArflixTypography.cardTitle.copy(fontSize = 15.sp),
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = value,
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = Pink
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 16.dp)
                    .background(Color.White.copy(alpha = 0.05f))
            )
        }
    }
}

@Composable
private fun TrackingStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(BackgroundElevated)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = value,
            style = ArflixTypography.cardTitle.copy(fontSize = 18.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = ArflixTypography.caption.copy(fontSize = 11.sp),
            color = TextSecondary
        )
    }
}

@Composable
private fun TrackingServiceRow(
    @androidx.annotation.DrawableRes iconRes: Int,
    title: String,
    tagline: String,
    isConnected: Boolean,
    isWorking: Boolean,
    connectedAs: String?,
    comingSoon: Boolean = false,
    showDivider: Boolean = true,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val rowAlpha = if (comingSoon) 0.5f else 1f

    Column(modifier = Modifier.alpha(rowAlpha)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!comingSoon && !isWorking) {
                        Modifier.clickable { if (isConnected) onDisconnect() else onConnect() }
                    } else Modifier
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    painter = painterResource(id = iconRes),
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Text(
                        text = title,
                        style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                        color = TextPrimary
                    )
                    Text(
                        text = tagline,
                        style = ArflixTypography.caption.copy(fontSize = 13.sp),
                        color = TextSecondary
                    )
                    if (isConnected && !connectedAs.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.settings_connected_as, "@$connectedAs"),
                            style = ArflixTypography.caption.copy(fontSize = 12.sp),
                            color = TextSecondary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            val statusText = when {
                comingSoon -> stringResource(R.string.settings_coming_soon)
                isWorking -> stringResource(R.string.settings_connecting)
                isConnected -> stringResource(R.string.connected)
                else -> stringResource(R.string.connect)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isConnected) Box(Modifier.size(6.dp).background(SuccessGreen, androidx.compose.foundation.shape.CircleShape))
                Text(
                    text = statusText,
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = TextSecondary
                )
            }
        }

        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 16.dp)
                    .background(Color.White.copy(alpha = 0.05f))
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun AccountRow(
    name: String,
    description: String,
    isConnected: Boolean,
    isWorking: Boolean = false,
    isEnabled: Boolean = true,
    authCode: String? = null,
    authUrl: String? = null,
    isFocused: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    expirationText: String? = null
) {
    val foreground = TextPrimary
    val secondary = TextSecondary
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = isEnabled) {
                if (isConnected) onDisconnect() else onConnect()
            }
            .background(
                Color.White.copy(alpha = 0.05f),
                RoundedCornerShape(8.dp)
            )
            .settingsFocusOutline(isFocused)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (description.isNotEmpty()) {
                    Text(
                        text = description,
                        style = ArflixTypography.caption.copy(fontSize = 13.sp),
                        color = secondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))

            if (isConnected) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(6.dp).background(SuccessGreen, androidx.compose.foundation.shape.CircleShape))
                    Text(
                        text = stringResource(R.string.connected),
                        style = ArflixTypography.body.copy(fontSize = 13.sp),
                        color = foreground,
                        maxLines = 1
                    )
                }
            } else if (isWorking) {
                LoadingIndicator(
                    color = foreground,
                    size = 24.dp,
                    strokeWidth = 2.dp
                )
            } else if (isEnabled) {
                    Text(
                        text = stringResource(R.string.connect),
                        style = ArflixTypography.body.copy(fontSize = 13.sp),
                        color = foreground,
                        maxLines = 1
                    )
            } else {
                Text(
                    text = stringResource(R.string.unavailable),
                    style = ArflixTypography.body.copy(fontSize = 13.sp),
                    color = secondary,
                    maxLines = 1
                )
            }
        }

        // Show expiration date when connected
        if (isConnected && expirationText != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = expirationText,
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = secondary.copy(alpha = 0.7f)
            )
        }

        // Show auth code when polling
        if (!isConnected && isWorking && !authCode.isNullOrBlank() && !authUrl.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = stringResource(R.string.settings_go_to, authUrl),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = secondary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.enter_code),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp),
                    color = secondary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .background(foreground.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = authCode,
                        style = ArflixTypography.label,
                        color = foreground
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.loading_label),
                style = ArflixTypography.caption.copy(fontSize = 13.sp),
                color = secondary.copy(alpha = 0.7f)
            )
        }
    }
}

/**
 * Data class for input field
 */
data class InputField(
    val label: String,
    val value: String,
    val placeholder: String = "",
    val helper: String = "",
    val isSecret: Boolean = false,
    val singleLine: Boolean = true,
    // Digits-only field (port, connection count): TV keyboard opens as a number pad.
    val numeric: Boolean = false,
    val onValueChange: (String) -> Unit
)

data class ToggleField(
    val label: String,
    val value: Boolean,
    val onValueChange: (Boolean) -> Unit
)

private data class ResolvedIptvSource(
    val sourceType: IptvSourceType,
    val url: String,
    val xtreamUser: String,
    val xtreamPass: String
)

internal fun IptvPlaylistEntry.settingsEpgInput(): String {
    return (epgUrls.orEmpty().ifEmpty { listOf(epgUrl) })
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString("\n")
}

private fun splitSettingsEpgInput(raw: String): List<String> {
    return raw
        .split('\n', '\r', ',', ';', '|')
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
}

/**
 * Input modal for text entry (custom addon URL, API keys, etc.)
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InputModalLegacy(
    title: String,
    fields: List<InputField>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    // Track which element is focused: 0 to fields.size-1 = text fields, fields.size = paste button, fields.size+1 = cancel, fields.size+2 = confirm
    var focusedIndex by remember { mutableIntStateOf(0) } // Start on first text field
    val totalItems = fields.size + 3 // fields + paste + cancel + confirm

    // Create focus requesters for each text field
    val fieldFocusRequesters = remember { fields.map { FocusRequester() } }

    // Clipboard manager for paste functionality
    val clipboardManager = LocalClipboardManager.current

    // Request focus on first field when modal opens
    LaunchedEffect(Unit) {
        if (fieldFocusRequesters.isNotEmpty()) {
            fieldFocusRequesters[0].requestFocus()
        }
    }

    // Request focus when focusedIndex changes to a text field
    LaunchedEffect(focusedIndex) {
        if (focusedIndex < fields.size && focusedIndex >= 0) {
            fieldFocusRequesters[focusedIndex].requestFocus()
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler {
            onDismiss()
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .width(550.dp)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(32.dp)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionUp -> {
                                    if (focusedIndex > 0) {
                                        focusedIndex--
                                    }
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (focusedIndex < totalItems - 1) {
                                        focusedIndex++
                                    }
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (focusedIndex == fields.size + 2) {
                                        focusedIndex = fields.size + 1
                                    }
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (focusedIndex == fields.size + 1) {
                                        focusedIndex = fields.size + 2
                                    }
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    when {
                                        focusedIndex == fields.size -> {
                                            val clipboardText = clipboardManager.getText()?.text
                                            // Paste into URL field (index 1) when available
                                            val targetIndex = if (fields.size > 1) 1 else 0
                                            if (clipboardText != null && fields.size > targetIndex) {
                                                fields[targetIndex].onValueChange(clipboardText)
                                            }
                                            true
                                        }
                                        focusedIndex == fields.size + 1 -> {
                                            onDismiss()
                                            true
                                        }
                                        focusedIndex == fields.size + 2 -> {
                                            onConfirm()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                else -> false
                            }
                        } else false
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            Text(
                text = title,
                style = ArflixTypography.sectionTitle,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 24.dp)
            )

            // Input fields
            fields.forEachIndexed { index, field ->
                val isFocused = focusedIndex == index

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = field.label,
                        style = ArflixTypography.caption,
                        color = if (isFocused) Pink else TextSecondary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    androidx.compose.material3.TextField(
                        value = field.value,
                        onValueChange = field.onValueChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.settings_enter_field, field.label.lowercase()),
                                color = TextSecondary.copy(alpha = 0.5f)
                            )
                        },
                        textStyle = ArflixTypography.body.copy(color = TextPrimary),
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = Color.White.copy(alpha = 0.1f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                            focusedIndicatorColor = Pink,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = Pink
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fieldFocusRequesters[index])
                            .border(
                                width = if (isFocused) 2.dp else 1.dp,
                                color = if (isFocused) resolveAccentColor(fallback = Pink) else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(8.dp)
                            )
                    )
                }

                if (index < fields.size - 1) {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Paste button
            val isPasteFocused = focusedIndex == fields.size
            val pasteFocusRingColor = resolveAccentColor(fallback = Pink)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = if (isPasteFocused) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .border(
                        width = if (isPasteFocused) 2.dp else 0.dp,
                        color = if (isPasteFocused) pasteFocusRingColor else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(vertical = 12.dp, horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = stringResource(R.string.settings_cd_paste),
                    tint = if (isPasteFocused) Pink else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_paste_from_clipboard),
                    style = ArflixTypography.button,
                    color = if (isPasteFocused) Pink else TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Buttons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Cancel button
                val isCancelFocused = focusedIndex == fields.size + 1
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            color = if (isCancelFocused) Color.White.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (isCancelFocused) 2.dp else 0.dp,
                            color = if (isCancelFocused) Pink else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Cancel"),
                        style = ArflixTypography.button,
                        color = if (isCancelFocused) TextPrimary else TextSecondary
                    )
                }

                // Confirm button
                val isConfirmFocused = focusedIndex == fields.size + 2
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            color = if (isConfirmFocused) SuccessGreen else Pink.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (isConfirmFocused) 2.dp else 0.dp,
                            color = if (isConfirmFocused) SuccessGreen.copy(alpha = 0.5f) else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Confirm"),
                        style = ArflixTypography.button,
                        color = Color.White
                    )
                }
            }

            // Hint text, only for a remote
            if (!LocalDeviceType.current.isTouchDevice()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_hint_enter_dpad),
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.5f)
                )
            }
            }
        }
    }
}

/**
 * TV IME-safe input modal.
 * - D-pad navigation is handled by the dialog container
 * - Keyboard opens only on OK/Click on a field
 * - Back closes the keyboard first (doesn't dismiss), second Back dismisses
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun InputModal(
    title: String,
    supportingText: String? = null,
    fields: List<InputField>,
    toggleFields: List<ToggleField> = emptyList(),
    // On a TV: a "Use your phone" button beside Paste reveals a QR code to fill the fields from the phone.
    phoneInput: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (LocalDeviceType.current.isTouchDevice()) {
        MobileConnectionForm(title, supportingText, fields, toggleFields, onConfirm, onDismiss)
        return
    }
    var focusedIndex by remember(title, fields.size) { mutableIntStateOf(0) }
    // The paste row holds "Use your phone" on its right; Left/Right move between the two.
    val phoneEnabled = phoneInput && fields.isNotEmpty()
    var phoneSlotFocused by remember(title) { mutableStateOf(false) }
    var phoneRevealed by remember(title) { mutableStateOf(false) }
    var lastFocusedFieldIndex by remember(title, fields.size) { mutableStateOf<Int?>(null) }
    val totalItems = fields.size + toggleFields.size + 3 // inputs + toggles + paste + cancel + confirm
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val maxDialogHeight = (screenHeightDp * 0.88f).coerceAtMost(if (isTouchDevice) 620.dp else 660.dp)

    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val view = LocalView.current
    val modalFocusRequester = remember { FocusRequester() }
    val formScrollState = rememberScrollState()

    val editTextRefs = remember { MutableList<EditText?>(fields.size) { null } }

    fun anyEditTextFocused(): Boolean = editTextRefs.any { it?.hasFocus() == true }

    fun pasteTargetIndex(): Int {
        if (focusedIndex in 0 until fields.size) return focusedIndex
        lastFocusedFieldIndex?.takeIf { it in 0 until fields.size }?.let { return it }
        return fields.indexOfFirst { field ->
            field.label.contains("url", ignoreCase = true) ||
                field.label.contains("server", ignoreCase = true) ||
                field.label.contains("host", ignoreCase = true)
        }.takeIf { it >= 0 } ?: if (fields.size > 1) 1 else 0
    }

    fun pasteClipboardIntoTarget() {
        val clipboardText = clipboardManager.getText()?.text ?: return
        val targetIndex = pasteTargetIndex()
        val target = fields.getOrNull(targetIndex) ?: return
        target.onValueChange(clipboardText)
        editTextRefs.getOrNull(targetIndex)?.let { edit ->
            edit.setText(clipboardText)
            edit.setSelection(edit.text?.length ?: 0)
            edit.clearFocus()
        }
        modalFocusRequester.requestFocus()
    }

    fun hideKeyboardAll() {
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        editTextRefs.forEach { edit ->
            if (edit != null) {
                imm?.hideSoftInputFromWindow(edit.windowToken, 0)
                edit.clearFocus()
                // A closed field may not take focus again on its own: when Android hands focus to
                // "the first focusable view" after clearFocus(), that used to be another field and
                // made Up/Down jump around. Only showKeyboardFor() opens a field.
                edit.isFocusable = false
                edit.isFocusableInTouchMode = false
                runCatching { imm?.restartInput(edit) }
            }
        }
        runCatching { modalFocusRequester.requestFocus() }
    }

    // Snapshot of what the dialog opened with, so Back can tell whether anything would be lost.
    val initialValues = remember(title) { fields.map { it.value } + toggleFields.map { it.value.toString() } }
    fun hasUnsavedChanges(): Boolean =
        (fields.map { it.value } + toggleFields.map { it.value.toString() }) != initialValues
    var confirmDiscard by remember(title) { mutableStateOf(false) }
    var discardFocused by remember(title) { mutableStateOf(false) }

    // Back, a click outside or the system dismiss: never throw typed input away silently.
    fun requestClose() {
        hideKeyboardAll()
        if (hasUnsavedChanges()) {
            discardFocused = false
            confirmDiscard = true
        } else {
            onDismiss()
        }
    }

    // A key can reach both the field's own key listener and the dialog's handler; act on it once.
    val lastNavKey = remember { longArrayOf(Long.MIN_VALUE, 0L) }
    fun alreadyHandled(eventTime: Long, keyCode: Int): Boolean {
        if (lastNavKey[0] == eventTime && lastNavKey[1] == keyCode.toLong()) return true
        lastNavKey[0] = eventTime
        lastNavKey[1] = keyCode.toLong()
        return false
    }

    fun showKeyboardFor(index: Int) {
        val edit = editTextRefs.getOrNull(index) ?: return
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        edit.isFocusable = true
        edit.isFocusableInTouchMode = true
        edit.post {
            edit.requestFocus()
            // Type after what's already there, not in front of it.
            edit.setSelection(edit.text?.length ?: 0)
            val shown = imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT) ?: false
            if (!shown) imm?.showSoftInput(edit, InputMethodManager.SHOW_FORCED)
        }
    }

    // Keyboard "Next"/Enter in a field: straight into the next field with the keyboard open;
    // after the last field the keyboard closes and Save is highlighted.
    fun advanceFrom(index: Int) {
        phoneSlotFocused = false
        if (index < fields.size - 1) {
            hideKeyboardAll()
            focusedIndex = index + 1
            showKeyboardFor(index + 1)
        } else {
            hideKeyboardAll()
            focusedIndex = fields.size + toggleFields.size + 2
        }
    }

    fun moveFocus(delta: Int) {
        phoneSlotFocused = false
        val target = (focusedIndex + delta).coerceIn(0, totalItems - 1)
        if (target != focusedIndex) {
            if (anyEditTextFocused()) hideKeyboardAll()
            focusedIndex = target
        }
    }

    LaunchedEffect(title, fields.size) {
        // Ensure D-pad events always start from the dialog on all TV devices.
        modalFocusRequester.requestFocus()
    }

    // Auto-scroll the form so the focused field stays in view when D-pad navigates.
    // Each field is ~86dp tall (label 22dp + spacer 6dp + edittext 48dp + spacing 12dp).
    // Scroll so the focused field stays in view. Distribute proportionally across the actual
    // scroll range so the calculation works at any screen density and form height.
    LaunchedEffect(focusedIndex) {
        if (focusedIndex in 0 until fields.size) {
            lastFocusedFieldIndex = focusedIndex
            val maxScroll = formScrollState.maxValue
            if (maxScroll > 0 && fields.size > 1) {
                val targetScroll = (focusedIndex.toFloat() / (fields.size - 1) * maxScroll).toInt()
                runCatching { formScrollState.animateScrollTo(targetScroll) }
            }
        } else if (focusedIndex >= fields.size) {
            // Focused on paste/cancel/confirm — scroll form to end so it's not blocking
            runCatching { formScrollState.animateScrollTo(formScrollState.maxValue) }
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = { if (confirmDiscard) confirmDiscard = false else requestClose() },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler {
            if (confirmDiscard) confirmDiscard = false else requestClose()
        }
        ModalScrim(
            onDismiss = { if (confirmDiscard) confirmDiscard = false else requestClose() }
        ) {
            Column(
                modifier = Modifier
                    .then(
                        if (isTouchDevice) Modifier.fillMaxWidth(0.92f).widthIn(max = 640.dp)
                        else Modifier.width(620.dp)
                    )
                    .navigationBarsPadding()
                    .imePadding()
                    .heightIn(max = maxDialogHeight)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .padding(horizontal = if (isTouchDevice) 16.dp else 20.dp, vertical = 18.dp)
                    .focusRequester(modalFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && confirmDiscard) {
                            // "Discard your changes?" is up: Left/Right pick, OK acts, Back keeps editing.
                            when (event.key) {
                                Key.DirectionLeft -> discardFocused = false
                                Key.DirectionRight -> discardFocused = true
                                Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                                    confirmDiscard = false
                                    if (discardFocused) onDismiss()
                                }
                                Key.Back, Key.Escape -> confirmDiscard = false
                                else -> Unit
                            }
                            true
                        } else if (event.type == KeyEventType.KeyDown) {
                            if (alreadyHandled(event.nativeKeyEvent.eventTime, event.nativeKeyEvent.keyCode)) return@onPreviewKeyEvent true
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    // First Back closes the keyboard / leaves the field, the next one asks
                                    // before throwing typed input away.
                                    if (anyEditTextFocused()) hideKeyboardAll() else requestClose()
                                    true
                                }
                                Key.DirectionUp -> {
                                    moveFocus(-1)
                                    true
                                }
                                Key.DirectionDown -> {
                                    moveFocus(1)
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (phoneEnabled && focusedIndex == fields.size + toggleFields.size) phoneSlotFocused = false
                                    if (focusedIndex == fields.size + toggleFields.size + 2) focusedIndex = fields.size + toggleFields.size + 1
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (phoneEnabled && focusedIndex == fields.size + toggleFields.size) phoneSlotFocused = true
                                    if (focusedIndex == fields.size + toggleFields.size + 1) focusedIndex = fields.size + toggleFields.size + 2
                                    true
                                }
                                Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                                    when {
                                        focusedIndex in 0 until fields.size -> {
                                            // Enter while typing in a one-line field moves on; otherwise OK opens the field.
                                            if (anyEditTextFocused() && event.key != Key.DirectionCenter &&
                                                fields[focusedIndex].singleLine
                                            ) advanceFrom(focusedIndex) else showKeyboardFor(focusedIndex)
                                            true
                                        }
                                        focusedIndex in fields.size until (fields.size + toggleFields.size) -> {
                                            val toggle = toggleFields[focusedIndex - fields.size]
                                            toggle.onValueChange(!toggle.value)
                                            true
                                        }
                                        focusedIndex == fields.size + toggleFields.size -> {
                                            if (phoneEnabled && phoneSlotFocused) phoneRevealed = !phoneRevealed
                                            else pasteClipboardIntoTarget()
                                            true
                                        }
                                        focusedIndex == fields.size + toggleFields.size + 1 -> {
                                            hideKeyboardAll()
                                            onDismiss()
                                            true
                                        }
                                        focusedIndex == fields.size + toggleFields.size + 2 -> {
                                            hideKeyboardAll()
                                            onConfirm()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                else -> false
                            }
                        } else false
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Text(
                    text = if (LocalDeviceType.current.isTouchDevice()) {
                        stringResource(R.string.settings_modal_hint_touch)
                    } else {
                        stringResource(R.string.settings_modal_hint_tv)
                    },
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 2.dp, bottom = if (supportingText == null) 12.dp else 4.dp)
                )
                if (supportingText != null) {
                    Text(
                        text = supportingText,
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.68f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                // On a TV, once "Use your phone" is chosen: fill these fields from the phone.
                // An empty phone field leaves the TV's as it is.
                if (phoneEnabled && phoneRevealed) {
                    PhoneInputPanel(
                        title = title,
                        fields = fields.map { PhoneInputServer.Field(it.label, it.value, it.isSecret, !it.singleLine) },
                        onValues = { values ->
                            values.forEachIndexed { i, v -> if (v.isNotEmpty()) fields.getOrNull(i)?.onValueChange?.invoke(v) }
                        },
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(formScrollState)
                ) {
                    fields.forEachIndexed { index, field ->
                        val isFocused = focusedIndex == index

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .background(
                                            if (isFocused) Pink.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .border(
                                            1.dp,
                                            if (isFocused) Pink else Color.White.copy(alpha = 0.12f),
                                            RoundedCornerShape(12.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = ArflixTypography.caption,
                                        color = if (isFocused) Pink else TextSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = field.label,
                                    style = ArflixTypography.caption,
                                    color = if (isFocused) Pink else TextSecondary
                                )
                            }
                            if (field.helper.isNotBlank()) {
                                Text(
                                    text = field.helper,
                                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                    color = TextSecondary.copy(alpha = 0.68f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 30.dp, bottom = 6.dp)
                                )
                            }

                            val enterFieldHint = stringResource(R.string.settings_input_hint_enter, field.label)
                            val regexFieldFocusColor = resolveAccentColor(fallback = Pink)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (isFocused) 2.dp else 1.dp,
                                        color = if (isFocused) regexFieldFocusColor else Color.White.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .padding(2.dp)
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        EditText(ctx).apply {
                                            editTextRefs[index] = this
                                            setText(field.value)
                                            setTextColor(android.graphics.Color.WHITE)
                                            setHintTextColor(android.graphics.Color.GRAY)
                                            hint = field.placeholder.ifBlank { enterFieldHint }
                                            textSize = 16f
                                            background = null
                                            setPadding(20, 14, 20, 14)
                                            isSingleLine = field.singleLine
                                            setHorizontallyScrolling(field.singleLine)
                                            minLines = if (field.singleLine) 1 else 3
                                            maxLines = if (field.singleLine) 1 else 5
                                            // Not focusable until OK opens it (see hideKeyboardAll / showKeyboardFor).
                                            isFocusable = false
                                            isFocusableInTouchMode = false
                                            setOnClickListener {
                                                focusedIndex = index
                                                showKeyboardFor(index)
                                            }
                                            if (field.singleLine) {
                                                // The keyboard's action key says "Next" and moves on; the last field says "Done".
                                                imeOptions = (if (index < fields.size - 1) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE) or
                                                    EditorInfo.IME_FLAG_NO_EXTRACT_UI
                                            } else {
                                                imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                                            }

                                            val isPasswordField = field.isSecret || field.label.contains("password", ignoreCase = true)
                                            val isLikelyUrlField =
                                                field.label.contains("url", ignoreCase = true) ||
                                                    field.label.contains("m3u", ignoreCase = true) ||
                                                    field.label.contains("epg", ignoreCase = true) ||
                                                    field.label.contains("server", ignoreCase = true)
                                            inputType = if (field.numeric) {
                                                InputType.TYPE_CLASS_NUMBER
                                            } else if (isPasswordField) {
                                                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                                            } else if (isLikelyUrlField) {
                                                (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) or
                                                    if (field.singleLine) 0 else InputType.TYPE_TEXT_FLAG_MULTI_LINE
                                            } else {
                                                InputType.TYPE_CLASS_TEXT or
                                                    if (field.singleLine) 0 else InputType.TYPE_TEXT_FLAG_MULTI_LINE
                                            }
                                            if (isPasswordField) {
                                                transformationMethod = PasswordTransformationMethod.getInstance()
                                            }

                                            doAfterTextChanged { editable ->
                                                field.onValueChange(editable?.toString() ?: "")
                                            }

                                            // Sync Compose focusedIndex when this EditText gains native focus
                                            // (prevents Bug 25: clicking one field opens another)
                                            setOnFocusChangeListener { _, hasFocus ->
                                                if (hasFocus && focusedIndex != index) {
                                                    focusedIndex = index
                                                }
                                                if (hasFocus) {
                                                    lastFocusedFieldIndex = index
                                                }
                                            }

                                            // Forward D-pad events to Compose navigation instead of letting EditText consume them
                                            setOnKeyListener { _, keyCode, event ->
                                                if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                                                    when (keyCode) {
                                                        android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                                                        android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                                            if (!alreadyHandled(event.eventTime, keyCode)) {
                                                                focusedIndex = index
                                                                moveFocus(if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1)
                                                                hideKeyboardAll()
                                                            }
                                                            true
                                                        }
                                                        android.view.KeyEvent.KEYCODE_BACK -> {
                                                            // Keyboard already closed by the IME's own Back: leave the field, keep the text.
                                                            alreadyHandled(event.eventTime, keyCode)
                                                            hideKeyboardAll()
                                                            true
                                                        }
                                                        android.view.KeyEvent.KEYCODE_ENTER,
                                                        android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                                            if (!field.singleLine) return@setOnKeyListener false
                                                            if (!alreadyHandled(event.eventTime, keyCode)) advanceFrom(index)
                                                            true
                                                        }
                                                        else -> false
                                                    }
                                                } else false
                                            }

                                            setOnEditorActionListener { _, actionId, _ ->
                                                when (actionId) {
                                                    EditorInfo.IME_ACTION_NEXT,
                                                    EditorInfo.IME_ACTION_DONE,
                                                    EditorInfo.IME_ACTION_GO,
                                                    EditorInfo.IME_NULL -> {
                                                        advanceFrom(index)
                                                        true
                                                    }
                                                    else -> false
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    update = { editText ->
                                        editText.hint = field.placeholder.ifBlank { enterFieldHint }
                                        val current = editText.text?.toString().orEmpty()
                                        if (current != field.value) {
                                            editText.setText(field.value)
                                            editText.setSelection(field.value.length)
                                        }
                                    }
                                )
                            }

                            if (index < fields.size - 1) {
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                    }
                }
                if (toggleFields.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    toggleFields.forEachIndexed { toggleIndex, toggle ->
                        val absoluteIndex = fields.size + toggleIndex
                        val isFocused = focusedIndex == absoluteIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                .border(
                                    width = if (isFocused) 2.dp else 1.dp,
                                    color = if (isFocused) resolveAccentColor(fallback = Pink) else Color.White.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { toggle.onValueChange(!toggle.value) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = toggle.label,
                                style = ArflixTypography.caption,
                                color = if (isFocused) Pink else TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(24.dp)
                                    .background(
                                        color = if (toggle.value) SuccessGreen else Color.White.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(3.dp),
                                contentAlignment = if (toggle.value) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                            }
                        }
                        if (toggleIndex < toggleFields.size - 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                val isPasteRowFocused = focusedIndex == fields.size + toggleFields.size
                val isPasteFocused = isPasteRowFocused && !(phoneEnabled && phoneSlotFocused)
                val fieldFallbackLabel = stringResource(R.string.settings_field_fallback)
                val pasteTargetLabel = fields.getOrNull(pasteTargetIndex())
                    ?.label
                    ?.substringBefore("(")
                    ?.trim()
                    ?.ifBlank { fieldFallbackLabel }
                    ?: fieldFallbackLabel
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            color = if (isPasteFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isPasteFocused) Color.White else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            pasteClipboardIntoTarget()
                        }
                        .padding(vertical = 11.dp, horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = stringResource(R.string.settings_cd_paste),
                        tint = if (isPasteFocused) Color.Black else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_paste_into, pasteTargetLabel),
                        style = ArflixTypography.button,
                        color = if (isPasteFocused) Color.Black else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (phoneEnabled) {
                    PhoneInputButton(
                        revealed = phoneRevealed,
                        onClick = { phoneRevealed = !phoneRevealed },
                        focused = isPasteRowFocused && phoneSlotFocused
                    )
                }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (confirmDiscard) InputModalDiscardPrompt(
                    discardFocused = discardFocused,
                    onKeepEditing = { confirmDiscard = false },
                    onDiscard = {
                        confirmDiscard = false
                        onDismiss()
                    }
                ) else Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val isCancelFocused = focusedIndex == fields.size + toggleFields.size + 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                color = if (isCancelFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isCancelFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                hideKeyboardAll()
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Cancel"),
                            style = ArflixTypography.button,
                            color = if (isCancelFocused) Color.Black else Color.White
                        )
                    }

                    val isConfirmFocused = focusedIndex == fields.size + toggleFields.size + 2
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                color = if (isConfirmFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isConfirmFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                hideKeyboardAll()
                                onConfirm()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Confirm"),
                            style = ArflixTypography.button,
                            color = if (isConfirmFocused) Color.Black else Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (LocalDeviceType.current.isTouchDevice()) stringResource(R.string.settings_modal_footer_touch) else stringResource(R.string.settings_modal_footer_tv),
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.56f)
                    )
            }
        }
    }
}

/** "Discard your changes?" in place of Cancel/Confirm; the dialog's key handler drives it on a TV. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InputModalDiscardPrompt(
    discardFocused: Boolean,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.settings_discard_changes_title),
            style = ArflixTypography.button,
            color = TextPrimary,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple(stringResource(R.string.settings_keep_editing), !discardFocused, onKeepEditing),
                Triple(stringResource(R.string.settings_discard), discardFocused, onDiscard)
            ).forEach { (label, focused, action) ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (focused) Color.White else Color.Black.copy(alpha = 0.82f), RoundedCornerShape(12.dp))
                        .border(1.dp, if (focused) Color.White else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                        .clickable { action() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = label, style = ArflixTypography.button, color = if (focused) Color.Black else Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SubtitlePickerModal(
    title: String,
    options: List<String>,
    selected: String,
    focusedIndex: Int,
    onFocusChange: (Int) -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    optionLabel: @Composable (String) -> String = { localizeSettingValue(it) },
) {
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val safeIndex = focusedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))

    LaunchedEffect(safeIndex) {
        if (options.isNotEmpty()) {
            listState.animateScrollToItem(safeIndex)
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        LaunchedEffect(focusRequester) {
            focusRequester.requestFocus()
        }
        BackHandler {
            onDismiss()
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (LocalDeviceType.current.isTouchDevice()) Modifier.fillMaxWidth(0.92f).widthIn(max = 520.dp)
                        else Modifier.width(520.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (LocalDeviceType.current.isTouchDevice()) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionUp -> {
                                    if (safeIndex > 0) onFocusChange(safeIndex - 1)
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (safeIndex < options.size - 1) onFocusChange(safeIndex + 1)
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    if (options.isNotEmpty()) {
                                        onSelect(options[safeIndex])
                                    }
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            ) {
                Text(
                    text = title,
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(16.dp))

                LazyColumn(
                    state = listState,
                    modifier = Modifier.heightIn(max = 360.dp).arvioDpadFocusGroup()
                ) {
                    itemsIndexed(options, contentType = { _, _ -> "SettingsScreen.options" }) { index, option ->
                        val isFocused = index == safeIndex
                        val isSelected = option.equals(selected, ignoreCase = true)
                        val optionFocusColor = resolveAccentColor(fallback = Pink)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    Color.Transparent,
                                    RoundedCornerShape(12.dp)
                                )
                                .border(
                                    width = if (isFocused) 2.dp else 1.dp,
                                    color = if (isFocused) optionFocusColor else Color.White.copy(alpha = 0.1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { onSelect(option) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = optionLabel(option),
                                style = ArflixTypography.body,
                                color = if (isFocused) TextPrimary else TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = SuccessGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }

                if (!LocalDeviceType.current.isTouchDevice()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.settings_press_enter_to_select),
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun UiModeWarningDialog(
    nextMode: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    var focusedIndex by remember { mutableIntStateOf(0) } // 0 = Confirm, 1 = Cancel
    val focusRequester = remember { FocusRequester() }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
        BackHandler {
            onDismiss()
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (LocalDeviceType.current.isTouchDevice()) Modifier.fillMaxWidth(0.92f).widthIn(max = 400.dp)
                        else Modifier.width(400.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (LocalDeviceType.current.isTouchDevice()) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (focusedIndex > 0) focusedIndex--
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (focusedIndex < 1) focusedIndex++
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    if (focusedIndex == 0) onConfirm() else onDismiss()
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            ) {
                Text(
                    text = stringResource(R.string.settings_change_ui_mode),
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )

                Spacer(modifier = Modifier.height(16.dp))

                val modeString = when (nextMode) {
                    "tv" -> stringResource(R.string.settings_mode_tv)
                    "tablet" -> stringResource(R.string.settings_mode_tablet)
                    "phone" -> stringResource(R.string.settings_mode_phone)
                    else -> stringResource(R.string.auto)
                }

                Text(
                    text = stringResource(R.string.settings_change_ui_mode_confirm, modeString),
                    style = ArflixTypography.body,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(32.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val isConfirmFocused = focusedIndex == 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                color = if (isConfirmFocused) SuccessGreen else SuccessGreen.copy(alpha = 0.6f)
                            )
                            .clickable { onConfirm() }
                            .border(
                                width = if (isConfirmFocused) 2.dp else 0.dp,
                                color = if (isConfirmFocused) Color.White else Color.Transparent,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Confirm"),
                            style = ArflixTypography.button,
                            color = Color.White
                        )
                    }

                    val isCancelFocused = focusedIndex == 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                color = if (isCancelFocused) Color.White.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.1f)
                            )
                            .clickable { onDismiss() }
                            .border(
                                width = if (isCancelFocused) 2.dp else 0.dp,
                                color = if (isCancelFocused) Pink else Color.Transparent,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Cancel"),
                            style = ArflixTypography.button,
                            color = if (isCancelFocused) TextPrimary else TextSecondary
                        )
                    }
                }
            }
        }
    }
}

/** App languages as (code, displayName): fully translated ones first, both groups alphabetical. */
val TMDB_LANGUAGES = listOf(
    "af-ZA" to "Afrikaans",
    "sq-AL" to "Albanian (Shqip)",
    "ar-SA" to "Arabic",
    "eu-ES" to "Basque (Euskara)",
    "bn-BD" to "Bengali",
    "bg-BG" to "Bulgarian",
    "ca-ES" to "Catalan",
    "zh-CN" to "Chinese (Simplified)",
    "zh-TW" to "Chinese (Traditional)",
    "hr-HR" to "Croatian (Hrvatski)",
    "cs-CZ" to "Czech (Cesky)",
    "da-DK" to "Danish (Dansk)",
    "nl-NL" to "Dutch (Nederlands)",
    "en-US" to "English",
    "et-EE" to "Estonian",
    "tl-PH" to "Filipino/Tagalog",
    "fi-FI" to "Finnish (Suomi)",
    "fr-FR" to "French (Francais)",
    "gl-ES" to "Galician (Galego)",
    "de-DE" to "German (Deutsch)",
    "el-GR" to "Greek",
    "gu-IN" to "Gujarati",
    "he-IL" to "Hebrew",
    "hi-IN" to "Hindi",
    "hu-HU" to "Hungarian (Magyar)",
    "id-ID" to "Indonesian",
    "it-IT" to "Italian (Italiano)",
    "ja-JP" to "Japanese",
    "kn-IN" to "Kannada",
    "ko-KR" to "Korean",
    "lv-LV" to "Latvian",
    "lt-LT" to "Lithuanian",
    "ms-MY" to "Malay",
    "ml-IN" to "Malayalam",
    "mr-IN" to "Marathi",
    "no-NO" to "Norwegian (Norsk)",
    "fa-IR" to "Persian (Farsi)",
    "pl-PL" to "Polish (Polski)",
    "pt-PT" to "Portuguese (Portugues)",
    "pt-BR" to "Português (Brasil)",
    "pa-IN" to "Punjabi",
    "ro-RO" to "Romanian (Romana)",
    "ru-RU" to "Russian",
    "sr-RS" to "Serbian (Srpski)",
    "sk-SK" to "Slovak (Slovensky)",
    "sl-SI" to "Slovenian (Slovenscina)",
    "es-ES" to "Spanish (Espanol)",
    "sw-KE" to "Swahili",
    "sv-SE" to "Swedish (Svenska)",
    "ta-IN" to "Tamil",
    "te-IN" to "Telugu",
    "th-TH" to "Thai",
    "tr-TR" to "Turkish (Turkce)",
    "uk-UA" to "Ukrainian",
    "ur-PK" to "Urdu",
    "vi-VN" to "Vietnamese"
).sortedBy { (code, _) -> !hasTranslatedMenus(code) }

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun IptvCategoriesSettings(
    playlistId: String,
    availableGroups: List<String>,
    hiddenGroups: List<String>,
    groupOrder: List<String>,
    focusedIndex: Int,
    focusedActionIndex: Int,
    onToggleHidden: (String) -> Unit,
    onReset: () -> Unit,
    onBulkToggle: (visible: Boolean) -> Unit = {},
    // The three-button bar and everything behind it. Off for M3U and Xtream
    // sources, which have no catalog categories to pick - their page is the
    // live TV list alone, exactly as before.
    showCategoryTabs: Boolean = false,
    selectedTab: StalkerCategoryTab = StalkerCategoryTab.LIVE,
    onSelectTab: (StalkerCategoryTab) -> Unit = {},
    catalogCategories: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory> = emptyList(),
    hiddenCatalogCategories: List<String> = emptyList(),
    isCatalogLoading: Boolean = false,
    // False until this portal's names have been stored by a channel load. An
    // empty list then means "not fetched yet", not "this portal has none".
    isCatalogLoaded: Boolean = false,
    onToggleCatalogCategory: (String) -> Unit = {},
    onBulkToggleCatalogCategories: (visible: Boolean) -> Unit = {},
    // Hold-and-move is a D-pad affair: the phone route renders rows without
    // chips at all, so both of these stay at their defaults there.
    heldGroup: String? = null,
    onToggleHold: (String) -> Unit = {},
    // The phone route moves a group by name while the finger is still down. The
    // TV route never calls these: there, the D-pad does the moving.
    onMoveUp: (String) -> Unit = {},
    onMoveDown: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val heldAccent = resolveAccentColor(fallback = Pink)
    val orderedGroups = remember(groupOrder, availableGroups, playlistId) {
        orderedIptvGroups(
            playlistId = playlistId,
            availableGroups = availableGroups,
            groupOrder = groupOrder
        )
    }
    val categoryListState = rememberLazyListState()
    // The tab bar takes focus index 0 when it is there; the bulk toggle
    // occupies the index after Reset whenever there are categories, so the
    // first category row sits two below Reset. The same functions the D-pad
    // handling uses, so the two can never drift apart.
    val tabOffset = if (showCategoryTabs) 1 else 0
    val firstGroupIndex = firstIptvGroupIndex(orderedGroups, showCategoryTabs)

    // Bulk button reflects the current state: when every category is hidden
    // it offers "Show all", otherwise "Hide all".
    val allCategoriesHidden = remember(orderedGroups, hiddenGroups, playlistId) {
        if (orderedGroups.isEmpty()) false
        else orderedGroups.all { com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, it) in hiddenGroups }
    }

    LaunchedEffect(isMobile, focusedIndex, orderedGroups.size, heldGroup, firstGroupIndex) {
        if (!isMobile && focusedIndex >= firstGroupIndex && orderedGroups.isNotEmpty()) {
            val row = (focusedIndex - firstGroupIndex).coerceIn(0, orderedGroups.lastIndex)
            val info = categoryListState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == row }
            if (item != null) {
                // Only held/reordered groups need centering. Normal navigation
                // reveals overflow without moving rows that are already visible.
                val delta = settingsCategoryScrollDelta(
                    item.offset, item.size,
                    info.viewportStartOffset, info.viewportEndOffset,
                    center = heldGroup != null
                )
                if (delta != 0f) {
                    categoryListState.animateScrollBy(delta, tween(100, easing = FastOutSlowInEasing))
                }
            } else {
                val offset = if (heldGroup != null) centeredScrollOffset(
                    viewportSize = info.viewportEndOffset - info.viewportStartOffset,
                    itemSize = info.visibleItemsInfo.firstOrNull()?.size ?: 0
                ) else 0
                categoryListState.animateScrollToItem(row, offset)
            }
        }
    }

    Column(modifier = modifier) {
        if (!isMobile) {
            Text(
                text = stringResource(R.string.settings_iptv_categories),
                style = ArflixTypography.sectionTitle,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }

        if (showCategoryTabs) {
            StalkerCategoryTabBar(
                selectedTab = selectedTab,
                cursorTab = StalkerCategoryTab.entries.getOrNull(focusedActionIndex) ?: selectedTab,
                isFocused = focusedIndex == 0,
                onSelectTab = onSelectTab
            )
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (selectedTab != StalkerCategoryTab.LIVE) {
            StalkerCatalogCategoryList(
                portalId = playlistId,
                categories = catalogCategories,
                hiddenCategories = hiddenCatalogCategories,
                isLoading = isCatalogLoading,
                isLoaded = isCatalogLoaded,
                focusedIndex = focusedIndex,
                onToggleCategory = onToggleCatalogCategory,
                onBulkToggle = onBulkToggleCatalogCategories,
                // Exactly what the live TV list below does: the phone page
                // fills the height it was given, the TV page sits in a column
                // that scrolls as a whole and must not ask for a weight there.
                modifier = if (isMobile) Modifier.weight(1f) else Modifier
            )
            return@Column
        }

        if (isMobile) {
            // The TV row squeezes its title, its description and its badge into one line and
            // relies on a focus frame to be readable; on a phone that came out overlapping.
            MobileSettingsRow(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.settings_reset_order),
                subtitle = stringResource(R.string.settings_reset_order_desc),
                // No badge on the phone: the row is the button, and the badge took away so much
                // width that the title was cut off mid-word.
                value = "",
                onClick = onReset,
                showDivider = false
            )
        } else {
            SettingsRow(
                icon = Icons.Default.Refresh,
                title = stringResource(R.string.settings_reset_order),
                subtitle = stringResource(R.string.settings_reset_order_desc),
                value = stringResource(R.string.settings_badge_reset),
                isFocused = focusedIndex == tabOffset,
                onClick = onReset,
                modifier = Modifier.settingsFocusSlot(tabOffset)
            )
        }

        if (orderedGroups.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            val bulkTitle = if (allCategoriesHidden) stringResource(R.string.settings_iptv_show_all) else stringResource(R.string.settings_iptv_hide_all)
            val bulkSubtitle = if (allCategoriesHidden) stringResource(R.string.settings_iptv_show_all_desc) else stringResource(R.string.settings_iptv_hide_all_desc)
            val bulkIcon = if (allCategoriesHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff
            if (isMobile) {
                MobileSettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = "",
                    onClick = { onBulkToggle(allCategoriesHidden) },
                    showDivider = true
                )
            } else {
                SettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = stringResource(R.string.settings_badge_reset),
                    isFocused = focusedIndex == tabOffset + 1,
                    onClick = { onBulkToggle(allCategoriesHidden) },
                    modifier = Modifier.settingsFocusSlot(tabOffset + 1)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (isMobile) {
            if (orderedGroups.isEmpty()) {
                MobileSettingsCategory(title = stringResource(R.string.settings_section_categories)) {
                    Text(
                        text = stringResource(R.string.settings_no_categories_available),
                        style = ArflixTypography.body,
                        color = TextSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                MobileIptvCategoryReorderList(
                    playlistId = playlistId,
                    orderedGroups = orderedGroups,
                    hiddenGroups = hiddenGroups,
                    onToggleHidden = onToggleHidden,
                    onMoveUp = onMoveUp,
                    onMoveDown = onMoveDown,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            if (orderedGroups.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_no_categories_available),
                    style = ArflixTypography.body,
                    color = TextSecondary,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                LazyColumn(
                    state = categoryListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    itemsIndexed(
                        items = orderedGroups,
                        key = { _, group -> com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group) },
                        contentType = { _, _ -> "SettingsScreen.items" },
                    ) { index, group ->
                        val rowFocusIndex = index + firstGroupIndex
                        val isRowFocused = focusedIndex == rowFocusIndex
                        val isRowHeld = heldGroup != null && group == heldGroup
                        val groupKey = com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group)
                        val isHidden = hiddenGroups.contains(groupKey)

                        Row(
                            modifier = Modifier
                                .settingsFocusSlot(rowFocusIndex)
                                .fillMaxWidth()
                                .background(
                                    when {
                                        isRowHeld -> heldAccent.copy(alpha = 0.20f)
                                        isRowFocused -> Color.White.copy(alpha = 0.08f)
                                        else -> Color.Transparent
                                    },
                                    RoundedCornerShape(12.dp)
                                )
                                .then(
                                    if (isRowHeld) Modifier.border(2.dp, heldAccent, RoundedCornerShape(12.dp))
                                    else Modifier
                                )
                                .clickable { onToggleHidden(group) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isRowHeld) {
                                Icon(
                                    imageVector = Icons.Default.SwapVert,
                                    contentDescription = stringResource(R.string.settings_cd_drag_reorder),
                                    tint = heldAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = group,
                                    style = ArflixTypography.body,
                                    color = if (isRowFocused) TextPrimary else TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (isHidden) stringResource(R.string.settings_hidden) else stringResource(R.string.settings_visible),
                                    style = ArflixTypography.caption,
                                    color = TextSecondary.copy(alpha = 0.7f)
                                )
                            }

                            CatalogActionChip(
                                icon = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                                isFocused = isRowFocused && focusedActionIndex == 0,
                                onClick = { onToggleHidden(group) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            // One chip, not an up and a down arrow: it takes hold of
                            // the group, and the D-pad does the moving from there.
                            // Two direction buttons next to a hold-and-move gesture
                            // say the same thing twice.
                            CatalogActionChip(
                                icon = Icons.Default.SwapVert,
                                isFocused = isRowFocused && focusedActionIndex == 1,
                                onClick = { onToggleHold(group) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The three-button bar above the categories list: live TV, movies, series.
 *
 * Only a Stalker portal gets it, because only a Stalker portal has a movie and
 * a series catalog to narrow. [selectedTab] is the list currently on screen;
 * [cursorTab] is where the D-pad sits, which is the same thing while the bar
 * has focus and stays put when the focus walks down into the list.
 */
@Composable
private fun StalkerCategoryTabBar(
    selectedTab: StalkerCategoryTab,
    cursorTab: StalkerCategoryTab,
    isFocused: Boolean,
    onSelectTab: (StalkerCategoryTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = resolveAccentColor(fallback = Pink)
    Row(
        modifier = modifier
            .settingsFocusSlot(0)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StalkerCategoryTab.entries.forEach { tab ->
            val isSelected = tab == selectedTab
            val hasCursor = isFocused && tab == cursorTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(
                        when {
                            isSelected -> accent.copy(alpha = 0.28f)
                            else -> Color.White.copy(alpha = 0.06f)
                        },
                        RoundedCornerShape(12.dp)
                    )
                    .then(
                        if (hasCursor) Modifier.border(2.dp, accent, RoundedCornerShape(12.dp))
                        else Modifier
                    )
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(
                        when (tab) {
                            StalkerCategoryTab.LIVE -> R.string.settings_iptv_tab_live
                            StalkerCategoryTab.MOVIES -> R.string.settings_iptv_tab_movies
                            StalkerCategoryTab.SERIES -> R.string.settings_iptv_tab_series
                        }
                    ),
                    style = ArflixTypography.body,
                    color = if (isSelected || hasCursor) TextPrimary else TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * The movies resp. series list: one checkbox row per catalog category of the
 * portal, plus the same bulk toggle the live TV list has.
 *
 * Deliberately simpler than the live TV list next door - no reset row and no
 * hold-and-move chip. A catalog category is only ever searched or not, and the
 * order of the checkboxes changes nothing about a lookup, so a reorder gesture
 * here would be a control that does nothing.
 *
 * An empty [categories] is not an error: plenty of portal builds do not
 * implement `get_categories` at all, and the text says so and leaves every
 * category searched.
 */
@Composable
private fun StalkerCatalogCategoryList(
    portalId: String,
    categories: List<com.arflix.tv.data.api.StalkerApi.StalkerCategory>,
    hiddenCategories: List<String>,
    isLoading: Boolean,
    isLoaded: Boolean,
    focusedIndex: Int,
    onToggleCategory: (String) -> Unit,
    onBulkToggle: (visible: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()
    val listState = rememberLazyListState()
    val firstCategoryIndex = firstStalkerCategoryIndex(categories.size)
    val allHidden = remember(categories, hiddenCategories, portalId) {
        categories.isNotEmpty() && categories.all {
            com.arflix.tv.data.model.PlaylistGroupKey.build(portalId, it.id) in hiddenCategories
        }
    }
    val hiddenForPortal = remember(hiddenCategories, portalId) {
        hiddenCategories
            .asSequence()
            .map { com.arflix.tv.data.model.PlaylistGroupKey(it) }
            .filter { it.playlistId == portalId }
            .map { it.groupName }
            .toHashSet()
    }

    LaunchedEffect(isMobile, focusedIndex, categories.size) {
        if (!isMobile && focusedIndex >= firstCategoryIndex && categories.isNotEmpty()) {
            val row = (focusedIndex - firstCategoryIndex).coerceIn(0, categories.lastIndex)
            val info = listState.layoutInfo
            listState.animateScrollToItem(
                row,
                centeredScrollOffset(
                    viewportSize = info.viewportEndOffset - info.viewportStartOffset,
                    itemSize = info.visibleItemsInfo.firstOrNull()?.size ?: 0
                )
            )
        }
    }

    Column(modifier = modifier) {
        if (categories.isNotEmpty()) {
            val bulkTitle = if (allHidden) stringResource(R.string.settings_iptv_show_all)
            else stringResource(R.string.settings_iptv_hide_all)
            val bulkSubtitle = if (allHidden) stringResource(R.string.settings_iptv_show_all_desc)
            else stringResource(R.string.settings_iptv_hide_all_desc)
            val bulkIcon = if (allHidden) Icons.Default.Visibility else Icons.Default.VisibilityOff
            if (isMobile) {
                MobileSettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = "",
                    onClick = { onBulkToggle(allHidden) },
                    showDivider = true
                )
            } else {
                SettingsRow(
                    icon = bulkIcon,
                    title = bulkTitle,
                    subtitle = bulkSubtitle,
                    value = stringResource(R.string.settings_badge_reset),
                    isFocused = focusedIndex == 1,
                    onClick = { onBulkToggle(allHidden) },
                    modifier = Modifier.settingsFocusSlot(1)
                )
            }
            // On TV the hint sits directly under the bulk row, as it always has.
            // The phone puts it under the CATEGORIES heading instead, where the
            // live TV page has its own heading - the two pages are read as one.
            if (hiddenForPortal.isEmpty() && !isMobile) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.settings_iptv_catalog_all_searched),
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        if (categories.isEmpty()) {
            Text(
                // Three states, not two. "Nothing stored yet" is a page opened
                // before the first channel load finished and reads as such;
                // only a portal that answered with no categories gets told it
                // has none.
                text = stringResource(
                    when {
                        isLoading -> R.string.settings_iptv_catalog_loading
                        !isLoaded -> R.string.settings_iptv_catalog_not_loaded
                        else -> R.string.settings_iptv_catalog_unsupported
                    }
                ),
                style = ArflixTypography.body,
                color = TextSecondary,
                modifier = Modifier.padding(16.dp)
            )
            return@Column
        }

        if (isMobile) {
            // Everything below is the live TV categories page, rebuilt row for
            // row: the same CATEGORIES heading, the same card, the same hairline
            // between rows and the same row. Only the drag handle is missing,
            // because an order changes nothing here (G-T5).
            Text(
                text = stringResource(R.string.settings_section_categories),
                style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
                color = TextSecondary,
                modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
            )
            if (hiddenForPortal.isEmpty()) {
                Text(
                    text = stringResource(R.string.settings_iptv_catalog_all_searched),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = TextSecondary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                )
            }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BackgroundElevated)
            ) {
                itemsIndexed(
                    items = categories,
                    key = { _, category -> category.id },
                    contentType = { _, _ -> "SettingsScreen.items2" },
                ) { index, category ->
                    MobileStalkerCatalogRow(
                        title = category.title,
                        isHidden = category.id in hiddenForPortal,
                        showDivider = index < categories.lastIndex,
                        onClick = { onToggleCategory(category.id) }
                    )
                }
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            itemsIndexed(
                items = categories,
                key = { _, category -> category.id },
                contentType = { _, _ -> "SettingsScreen.items3" },
            ) { index, category ->
                val rowFocusIndex = index + firstCategoryIndex
                val isRowFocused = focusedIndex == rowFocusIndex
                val isHidden = category.id in hiddenForPortal
                Row(
                    modifier = Modifier
                        .settingsFocusSlot(rowFocusIndex)
                        .fillMaxWidth()
                        .background(
                            Color.Transparent,
                            RoundedCornerShape(12.dp)
                        )
                        .settingsFocusOutline(isRowFocused, cornerRadius = 12.dp)
                        .clickable { onToggleCategory(category.id) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = category.title,
                            style = ArflixTypography.body,
                            color = if (isRowFocused) TextPrimary else TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(
                                if (isHidden) R.string.settings_iptv_catalog_skipped
                                else R.string.settings_iptv_catalog_searched
                            ),
                            style = ArflixTypography.caption,
                            color = TextSecondary.copy(alpha = 0.7f)
                        )
                    }
                    CatalogActionChip(
                        icon = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                        isFocused = isRowFocused,
                        onClick = { onToggleCategory(category.id) }
                    )
                }
            }
        }
    }
}

/**
 * The phone list of IPTV categories: tap a row to show or hide it, press and hold it to move it.
 *
 * A LazyColumn with stable keys is what makes the second gesture work. It reports where every row
 * actually sits and how tall it is, it scrolls itself while a row is held against an edge, and it
 * slides the other rows out of the way on its own. None of that is available in the plain Column
 * the phone settings pages are otherwise built from, which is why this page escapes them.
 */
@Composable
private fun MobileIptvCategoryReorderList(
    playlistId: String,
    orderedGroups: List<String>,
    hiddenGroups: List<String>,
    onToggleHidden: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    // The gesture hands back the row's key, and the key is what the move is addressed by. Nothing
    // here counts positions: a group that has already moved keeps its name, its position does not.
    val groupsByKey = remember(playlistId, orderedGroups) {
        orderedGroups.associateBy { com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, it) }
    }
    val reorderState = rememberDragReorderState(listState) { key, from, to ->
        val group = groupsByKey[key]
        if (group != null) {
            if (to > from) onMoveDown(group) else onMoveUp(group)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.settings_section_categories),
            style = ArflixTypography.caption.copy(fontSize = 12.sp, letterSpacing = 1.sp),
            color = TextSecondary,
            modifier = Modifier.padding(start = 16.dp, bottom = 8.dp)
        )
        LazyColumn(
            state = listState,
            // While a row is held the list must not follow the finger as well: the
            // gesture belongs to the row, and the only scrolling a move needs is the
            // one the list does by itself at its edges.
            userScrollEnabled = reorderState.draggedKey == null,
            contentPadding = PaddingValues(
                bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            ),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(BackgroundElevated)
        ) {
            itemsIndexed(
                items = orderedGroups,
                key = { _, group -> com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group) },
                contentType = { _, _ -> "SettingsScreen.items4" },
            ) { index, group ->
                val groupKey = com.arflix.tv.data.model.PlaylistGroupKey.build(playlistId, group)
                MobileIptvCategoryRow(
                    group = group,
                    isHidden = hiddenGroups.contains(groupKey),
                    isDragged = reorderState.isDragging(groupKey),
                    showDivider = index < orderedGroups.lastIndex,
                    onClick = {
                        if (!reorderState.consumeClickAfterPickUp()) onToggleHidden(group)
                    },
                    modifier = dragReorderItem(reorderState, groupKey)
                )
            }
        }
    }
}

/**
 * The name of a playlist or portal on the phone, with a small arrow after it that says the row opens
 * something: a tap brings up [MobileSourceMenuSheet]. Hidden in the selection mode, where a tap
 * selects instead.
 */
@Composable
private fun MobileSourceRowTitle(name: String, showMenuHint: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (showMenuHint) {
            Icon(
                imageVector = Icons.Default.ChevronRight,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/** A short upright line between the part of a row that opens its menu and the switch and handle. */
@Composable
private fun MobileSourceRowDivider() {
    Box(modifier = Modifier.padding(horizontal = 12.dp).width(1.dp).height(28.dp).background(Color.White.copy(alpha = 0.08f)))
}

/**
 * What a tap on a playlist or portal opens on the phone: its categories, the editor (name, address,
 * MAC) and delete. Deleting asks for a second tap, as one tap in a menu is too easy to hit by mistake.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MobileSourceMenuSheet(
    title: String,
    onDismiss: () -> Unit,
    onCategories: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var deleteArmed by remember { mutableStateOf(false) }
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // Slides the sheet down before acting, as a swipe or a tap beside it does.
    fun closeThen(action: () -> Unit) {
        scope.launch {
            sheetState.hide()
            if (!sheetState.isVisible) {
                onDismiss()
                action()
            }
        }
    }
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BackgroundElevated,
        contentColor = TextPrimary
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Text(
                title,
                style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
            )
            MobileSourceMenuItem(Icons.Default.List, stringResource(R.string.settings_source_menu_categories), TextPrimary) {
                closeThen(onCategories)
            }
            MobileSourceMenuItem(Icons.Default.Edit, stringResource(R.string.settings_source_menu_edit), TextPrimary) {
                closeThen(onEdit)
            }
            MobileSourceMenuItem(
                Icons.Default.Delete,
                stringResource(if (deleteArmed) R.string.settings_source_menu_delete_confirm else R.string.delete),
                ErrorRed
            ) {
                if (deleteArmed) closeThen(onDelete) else deleteArmed = true
            }
        }
    }
}

@Composable
private fun MobileSourceMenuItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, style = ArflixTypography.body.copy(fontSize = 15.sp), color = color)
    }
}

/**
 * The handle at the end of a phone row that is held and dragged to move the row - see
 * [DragHandleReorderColumn]. 40dp, so a thumb finds it; the icon inside stays the size of the
 * others on the row.
 */
@Composable
private fun MobileReorderHandle(handle: Modifier, isHeld: Boolean, accent: Color) {
    Spacer(modifier = Modifier.width(8.dp))
    Box(modifier = Modifier.size(40.dp).then(handle), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = stringResource(R.string.settings_cd_drag_reorder),
            tint = if (isHeld) accent else TextSecondary,
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * One category row on the phone. Built here rather than reusing MobileSettingsRow, which belongs to
 * every phone settings page: this one carries a drag handle and a held state that none of the
 * others have any use for. The handle is a sign that the row can be moved, not a button - the whole
 * row is what gets held.
 */
@Composable
private fun MobileIptvCategoryRow(
    group: String,
    isHidden: Boolean,
    isDragged: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val heldAccent = resolveAccentColor(fallback = Pink)
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Opaque underneath, so a held row covers the rows it floats over.
            .background(BackgroundElevated)
            .background(if (isDragged) heldAccent.copy(alpha = 0.20f) else Color.Transparent)
            .then(
                // The same frame the remote control draws around a held group, so both ways of
                // moving a group look like the same thing happening.
                if (isDragged) Modifier.border(2.dp, heldAccent, RoundedCornerShape(12.dp))
                else Modifier
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isHidden) stringResource(R.string.settings_hidden) else stringResource(R.string.settings_visible),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = TextSecondary
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Icon(
                imageVector = Icons.Default.DragHandle,
                contentDescription = stringResource(R.string.settings_cd_drag_reorder),
                tint = if (isDragged) heldAccent else TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
        if (showDivider && !isDragged) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 16.dp)
                    .background(Color.White.copy(alpha = 0.05f))
            )
        }
    }
}

/**
 * One catalog category row on the phone: tap it to include or exclude the
 * category from a lookup.
 *
 * Deliberately a near-copy of [MobileIptvCategoryRow] rather than a shared
 * composable: the two rows must *look* the same, but the live TV one carries a
 * drag handle, a held state and a reorder gesture that none of this has any use
 * for (G-T5 - an order changes nothing in a catalog lookup). Folding both into
 * one composable would mean a handful of flags that only ever say "not here",
 * and the next person to touch the live TV row would silently change this one.
 * The measurements are what is shared, and they are kept in step by hand.
 */
@Composable
private fun MobileStalkerCatalogRow(
    title: String,
    isHidden: Boolean,
    showDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BackgroundElevated)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onClick() }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (isHidden) Icons.Default.VisibilityOff else Icons.Default.Check,
                contentDescription = null,
                tint = TextSecondary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                    // The excluded rows are the ones the eye should skip, so they
                    // step back a shade - the same thing a hidden live TV group
                    // says with its crossed-out eye.
                    color = if (isHidden) TextSecondary else TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        if (isHidden) R.string.settings_iptv_catalog_skipped
                        else R.string.settings_iptv_catalog_searched
                    ),
                    style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 17.sp),
                    color = TextSecondary
                )
            }
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .padding(horizontal = 16.dp)
                    .background(Color.White.copy(alpha = 0.05f))
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogPackImportDialog(
    pendingPack: CatalogPackManifest?,
    isLoading: Boolean,
    error: String?,
    onConfirm: (CatalogPackManifest) -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    var focusedIndex by remember(pendingPack) { mutableIntStateOf(0) } // 0 = Confirm, 1 = Cancel/Dismiss
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        LaunchedEffect(pendingPack, isLoading, error) { focusRequester.requestFocus() }
        BackHandler {
            onDismiss()
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (isTouchDevice) Modifier.fillMaxWidth(0.92f).widthIn(max = 480.dp)
                        else Modifier.width(480.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (isTouchDevice) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (focusedIndex > 0) focusedIndex--
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (focusedIndex < 1) focusedIndex++
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    if (isLoading) {
                                        // Ignore clicks while loading
                                    } else if (error != null) {
                                        onDismiss()
                                    } else if (pendingPack != null) {
                                        if (focusedIndex == 0) {
                                            onConfirm(pendingPack)
                                        } else {
                                            onDismiss()
                                        }
                                    }
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            ) {
                if (isLoading) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        LoadingIndicator(size = 40.dp)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.settings_catalog_pack_loading),
                            style = ArflixTypography.body,
                            color = TextPrimary
                        )
                    }
                } else if (error != null) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_catalog_pack_import_failed),
                            style = ArflixTypography.sectionTitle,
                            color = DangerRed
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = error,
                            style = ArflixTypography.body,
                            color = TextSecondary
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White)
                                .clickable { onDismiss() }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.close),
                                style = ArflixTypography.button,
                                color = Color.Black
                            )
                        }
                    }
                } else if (pendingPack != null) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.settings_catalog_pack_import_title),
                            style = ArflixTypography.sectionTitle,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = pendingPack.name ?: "",
                            style = ArflixTypography.cardTitle.copy(fontSize = 18.sp),
                            color = resolveAccentColor(fallback = Pink)
                        )
                        if (!pendingPack.author.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.settings_catalog_pack_author, pendingPack.author.orEmpty(), pendingPack.version ?: "1.0.0"),
                                style = ArflixTypography.caption,
                                color = TextSecondary.copy(alpha = 0.8f)
                            )
                        }
                        if (!pendingPack.description.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = pendingPack.description,
                                style = ArflixTypography.body.copy(fontSize = 14.sp),
                                color = TextSecondary
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.settings_catalog_pack_included, pendingPack.catalogs?.size ?: 0),
                            style = ArflixTypography.caption,
                            color = TextSecondary.copy(alpha = 0.6f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        // Display a preview list of catalogs (scrollable if many)
                        val previewScrollState = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 160.dp)
                                .verticalScroll(previewScrollState)
                                .background(Color.Black.copy(alpha = 0.25f), RoundedCornerShape(8.dp))
                                .padding(8.dp)
                        ) {
                            pendingPack.catalogs?.forEach { cat ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Widgets,
                                        contentDescription = null,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = cat.name ?: "",
                                        style = ArflixTypography.body.copy(fontSize = 14.sp),
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                        // Action buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            val isConfirmFocused = focusedIndex == 0
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        color = if (isConfirmFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isConfirmFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onConfirm(pendingPack) }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_catalog_pack_install),
                                    style = ArflixTypography.button,
                                    color = if (isConfirmFocused) Color.Black else Color.White
                                )
                            }

                            val isCancelFocused = focusedIndex == 1
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        color = if (isCancelFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (isCancelFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onDismiss() }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = stringResource(R.string.cancel),
                                    style = ArflixTypography.button,
                                    color = if (isCancelFocused) Color.Black else Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CatalogPackDeleteConfirmDialog(
    packName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    var focusedIndex by remember { mutableIntStateOf(0) } // 0 = Confirm, 1 = Cancel
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
        BackHandler {
            onDismiss()
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(
                        if (isTouchDevice) Modifier.fillMaxWidth(0.92f).widthIn(max = 400.dp)
                        else Modifier.width(400.dp)
                    )
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (isTouchDevice) 20.dp else 28.dp)
                    .focusRequester(focusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (focusedIndex > 0) focusedIndex--
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (focusedIndex < 1) focusedIndex++
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    if (focusedIndex == 0) onConfirm() else onDismiss()
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            ) {
                Text(
                    text = stringResource(R.string.settings_catalog_pack_delete_title),
                    style = ArflixTypography.sectionTitle,
                    color = DangerRed
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.settings_catalog_pack_delete_message, packName),
                    style = ArflixTypography.body,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val isConfirmFocused = focusedIndex == 0
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                color = if (isConfirmFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isConfirmFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onConfirm() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.settings_catalog_pack_delete_confirm),
                            style = ArflixTypography.button,
                            color = if (isConfirmFocused) Color.Black else Color.White
                        )
                    }

                    val isCancelFocused = focusedIndex == 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                color = if (isCancelFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isCancelFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onDismiss() }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.cancel),
                            style = ArflixTypography.button,
                            color = if (isCancelFocused) Color.Black else Color.White
                        )
                    }
                }
            }
        }
    }
}

/**
 * Lists the videos of the profile's YouTube row (see YouTubeCollection) in Home's order, with
 * add, rename, move and remove. On TV, Left/Right picks a video's action (up, down, remove) and
 * OK runs it; remove needs a second OK, so a stray press cannot drop a video.
 */
@Composable
private fun YouTubeCollectionModal(
    catalog: CatalogConfig,
    onAddVideo: () -> Unit,
    onRename: () -> Unit,
    onMoveVideo: (YouTubeCollection.Video, Int) -> Unit,
    onRemoveVideo: (YouTubeCollection.Video) -> Unit,
    onDismiss: () -> Unit
) {
    val videos = remember(catalog.sourceRef) { YouTubeCollection.decode(catalog.sourceRef) }
    // 0 = add, 1 = rename, 2.. = videos
    var focusedIndex by remember { mutableIntStateOf(0) }
    // Within a video row: which of its buttons OK runs.
    var focusedAction by remember { mutableIntStateOf(VIDEO_ACTION_REMOVE) }
    var armedVideoId by remember { mutableStateOf<String?>(null) }
    val itemCount = 2 + videos.size
    LaunchedEffect(itemCount) { focusedIndex = focusedIndex.coerceAtMost(itemCount - 1) }
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val modalFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    LaunchedEffect(Unit) { modalFocusRequester.requestFocus() }
    LaunchedEffect(focusedIndex) { runCatching { listState.animateScrollToItem(focusedIndex.coerceAtLeast(0)) } }

    fun runVideoAction(videoIndex: Int, action: Int) {
        val video = videos.getOrNull(videoIndex) ?: return
        when (action) {
            VIDEO_ACTION_UP, VIDEO_ACTION_DOWN -> {
                armedVideoId = null
                val delta = if (action == VIDEO_ACTION_UP) -1 else 1
                if (videoIndex + delta !in videos.indices) return
                onMoveVideo(video, delta)
                // Focus follows the video to its new place.
                focusedIndex = videoIndex + delta + 2
            }
            else -> if (isTouchDevice || armedVideoId == video.id) {
                armedVideoId = null
                onRemoveVideo(video)
            } else {
                armedVideoId = video.id
            }
        }
    }

    fun activate(index: Int) {
        when (index) {
            0 -> onAddVideo()
            1 -> onRename()
            else -> runVideoAction(index - 2, focusedAction)
        }
    }

    fun stepAction(towardsLast: Boolean) {
        if (focusedIndex < 2) return
        armedVideoId = null
        focusedAction = (focusedAction + if (towardsLast) 1 else -1).coerceIn(VIDEO_ACTION_UP, VIDEO_ACTION_REMOVE)
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(if (isTouchDevice) Modifier.fillMaxWidth(0.92f).widthIn(max = 640.dp) else Modifier.width(720.dp))
                    .heightIn(max = 620.dp)
                    .background(BackgroundElevated, RoundedCornerShape(14.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 20.dp, vertical = 18.dp)
                    .focusRequester(modalFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.Back, Key.Escape -> { onDismiss(); true }
                            Key.DirectionUp -> { if (focusedIndex > 0) focusedIndex--; armedVideoId = null; true }
                            Key.DirectionDown -> { if (focusedIndex < itemCount - 1) focusedIndex++; armedVideoId = null; true }
                            // The buttons are laid out mirrored in RTL, so keys follow what is on screen.
                            Key.DirectionLeft -> { stepAction(towardsLast = isRtl); true }
                            Key.DirectionRight -> { stepAction(towardsLast = !isRtl); true }
                            Key.Enter, Key.DirectionCenter -> { activate(focusedIndex); true }
                            else -> false
                        }
                    }
            ) {
                Text(catalog.title, style = ArflixTypography.sectionTitle, color = TextPrimary)
                Text(
                    text = when {
                        videos.isEmpty() -> stringResource(R.string.youtube_no_videos)
                        isTouchDevice -> stringResource(R.string.youtube_videos_home_order, videos.size)
                        else -> stringResource(R.string.youtube_videos_home_order_tv, videos.size)
                    },
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
                )
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    item(key = "add", contentType = "SettingsScreen.add2") {
                        YouTubeModalRow(
                            title = stringResource(R.string.youtube_add_link), subtitle = stringResource(R.string.youtube_add_link_desc),
                            isFocused = focusedIndex == 0, onClick = { focusedIndex = 0; activate(0) }
                        ) { YouTubeActionChip(Icons.Default.Add, highlighted = focusedIndex == 0, onClick = { focusedIndex = 0; activate(0) }) }
                    }
                    item(key = "rename", contentType = "SettingsScreen.rename") {
                        YouTubeModalRow(
                            title = stringResource(R.string.youtube_rename_row), subtitle = catalog.title,
                            isFocused = focusedIndex == 1, onClick = { focusedIndex = 1; activate(1) }
                        ) { YouTubeActionChip(Icons.Default.Edit, highlighted = focusedIndex == 1, onClick = { focusedIndex = 1; activate(1) }) }
                    }
                    itemsIndexed(videos, key = { _, video -> video.id }, contentType = { _, _ -> "SettingsScreen.videos" }) { index, video ->
                        val rowIndex = index + 2
                        val rowFocused = focusedIndex == rowIndex
                        val armed = armedVideoId == video.id
                        fun press(action: Int) {
                            focusedIndex = rowIndex
                            focusedAction = action
                            runVideoAction(index, action)
                        }
                        YouTubeModalRow(
                            title = video.title,
                            subtitle = when {
                                armed -> stringResource(R.string.youtube_press_ok_again_remove)
                                !rowFocused || isTouchDevice -> "${index + 1}"
                                focusedAction == VIDEO_ACTION_UP -> stringResource(R.string.youtube_ok_move_up, index + 1)
                                focusedAction == VIDEO_ACTION_DOWN -> stringResource(R.string.youtube_ok_move_down, index + 1)
                                else -> stringResource(R.string.youtube_ok_remove, index + 1)
                            },
                            isFocused = rowFocused,
                            danger = armed,
                            imageUrl = YouTubeCollection.posterUrl(video.id),
                            onClick = null
                        ) {
                            YouTubeActionChip(
                                Icons.Default.ArrowUpward,
                                highlighted = rowFocused && focusedAction == VIDEO_ACTION_UP,
                                enabled = index > 0,
                                onClick = { press(VIDEO_ACTION_UP) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            YouTubeActionChip(
                                Icons.Default.ArrowDownward,
                                highlighted = rowFocused && focusedAction == VIDEO_ACTION_DOWN,
                                enabled = index < videos.size - 1,
                                onClick = { press(VIDEO_ACTION_DOWN) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            YouTubeActionChip(
                                Icons.Default.Delete,
                                highlighted = rowFocused && focusedAction == VIDEO_ACTION_REMOVE,
                                danger = armed,
                                onClick = { press(VIDEO_ACTION_REMOVE) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val VIDEO_ACTION_UP = 0
private const val VIDEO_ACTION_DOWN = 1
private const val VIDEO_ACTION_REMOVE = 2

@Composable
private fun YouTubeModalRow(
    title: String,
    subtitle: String,
    isFocused: Boolean,
    onClick: (() -> Unit)?,
    danger: Boolean = false,
    imageUrl: String? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit
) {
    val accent = if (danger) DangerRed else resolveAccentColor(fallback = Pink)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(10.dp))
            .border(if (isFocused) 2.dp else 1.dp, if (isFocused) accent else Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (imageUrl != null) {
            coil.compose.AsyncImage(
                model = imageUrl,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(6.dp))
            )
            Spacer(modifier = Modifier.width(14.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = ArflixTypography.caption.copy(fontSize = 13.sp), color = if (danger) accent else TextSecondary, maxLines = 1)
        }
        Spacer(modifier = Modifier.width(12.dp))
        actions()
    }
}

@Composable
private fun YouTubeActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    highlighted: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .background(
                when {
                    highlighted && danger -> DangerRed
                    highlighted -> Color.White
                    else -> Color.White.copy(alpha = 0.08f)
                },
                RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                highlighted && danger -> Color.White
                highlighted -> Color.Black
                !enabled -> TextSecondary.copy(alpha = 0.3f)
                else -> TextSecondary
            },
            modifier = Modifier.size(20.dp)
        )
    }
}

/** Secondary audio choices: "Off" plus every real language (no Auto/None). */
internal fun secondaryAudioLanguageOptions(audioOptions: List<String>): List<String> =
    (listOf("Off") + audioOptions.filterNot {
        it.startsWith("Auto", ignoreCase = true) || it.equals("None", ignoreCase = true) || it.equals("Off", ignoreCase = true)
    }).distinct()

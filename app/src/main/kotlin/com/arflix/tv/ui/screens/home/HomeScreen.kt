@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.arflix.tv.ui.screens.home

import com.arflix.tv.ui.screens.tv.live.withLiveSubtitleDefault
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.components.LocalBottomBarHeight
import androidx.activity.compose.BackHandler
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.ui.res.painterResource
import com.arflix.tv.R
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import android.os.SystemClock
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import android.content.res.Configuration
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.ImageLoader
import coil.imageLoader
import coil.compose.AsyncImage
import coil.decode.SvgDecoder
import com.arflix.tv.ui.components.ImdbSvgRatingBadge
import coil.request.ImageRequest
import coil.size.Precision
import com.arflix.tv.data.repository.AddonLiveChannels
import com.arflix.tv.ui.components.KeepChannelPictures
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.telegram.TELEGRAM_GROUPS_ROW_ID
import com.arflix.tv.data.telegram.isTelegramGroupStatus
import com.arflix.tv.data.telegram.telegramGroupChatId
import com.arflix.tv.data.telegram.withTelegramGroupsRow
import com.arflix.tv.ui.screens.telegram.TelegramHomeRowViewModel
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CollectionTileShape
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.isPortrait
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.ui.components.FeaturedMediaCard
import com.arflix.tv.ui.components.movieGenreNameRes
import com.arflix.tv.ui.components.tvGenreNameRes
import com.arflix.tv.ui.components.MediaCard as ArvioMediaCard
import com.arflix.tv.ui.components.TrailerPlayer
import com.arflix.tv.ui.components.CardLayoutMode
import com.arflix.tv.ui.components.AppTopBar
import com.arflix.tv.ui.components.AppTopBarContentTopInset
import com.arflix.tv.data.model.SportsAddonCapabilities
import com.arflix.tv.ui.components.SkeletonMobileHeroBanner
import com.arflix.tv.ui.components.SkeletonPosterCard
import com.arflix.tv.ui.components.SkeletonMediaCard
import androidx.compose.material3.TextButton
import com.arflix.tv.ui.components.MobileHeroBanner
import com.arflix.tv.ui.components.MobileHeroLayoutSpec
import com.arflix.tv.ui.components.mobileDetailsArtworkSource
import com.arflix.tv.ui.components.resolveMobileHeroLayout
import com.arflix.tv.ui.components.ProfileAvatarVisual
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.TmdbImageSizing
import com.arflix.tv.ui.components.ListPickerMenu
import com.arflix.tv.ui.components.MediaContextMenu
import com.arflix.tv.ui.components.rememberCardLayoutMode
import com.arflix.tv.ui.components.rememberCatalogueRowLayoutMode
import com.arflix.tv.ui.components.SidebarItem
import com.arflix.tv.ui.components.topBarFocusedItem
import com.arflix.tv.ui.components.topBarMaxIndex
import com.arflix.tv.ui.focus.arvioManualBringIntoViewBoundary
import com.arflix.tv.ui.focus.arvioDpadFocusGroup
import com.arflix.tv.ui.focus.isArvioDpadNavigationKey
import com.arflix.tv.ui.focus.rememberArvioDpadRepeatGate
import com.arflix.tv.ui.skin.ArvioFocusableSurface
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.rememberArvioCardShape
import com.arflix.tv.ui.theme.AnimationConstants
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.ui.theme.AccentRed
import com.arflix.tv.ui.theme.PrimeBlue
import com.arflix.tv.ui.theme.PrimeGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.BackgroundGradientCenter
import com.arflix.tv.ui.theme.BackgroundGradientEnd
import com.arflix.tv.ui.theme.BackgroundGradientStart
import com.arflix.tv.util.isInCinema
import com.arflix.tv.util.parseRatingValue
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import dagger.hilt.android.EntryPointAccessors
import com.arflix.tv.ui.components.TrailerPlayerEntryPoint
import kotlin.math.max
import kotlin.math.min
import kotlin.math.abs
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.res.stringResource



private object HomeRegexes {
    val HTML_TAG = Regex("<[^>]*>")
    val NON_BREAKING_SPACE = Regex("[\u00A0\u2007\u202F]")
    val UNICODE_SPACE = Regex("\\p{Z}+")
    val WHITESPACE = Regex("\\s+")
}

internal fun Context.cleanOverviewText(value: String): String {
    return value
        .replace(HomeRegexes.HTML_TAG, " ")
        .replace(HomeRegexes.NON_BREAKING_SPACE, " ")
        .replace(HomeRegexes.UNICODE_SPACE, " ")
        .replace(HomeRegexes.WHITESPACE, " ")
        .trim()
        .ifBlank { getString(R.string.home_no_description) }
}

// Genre ID to display name (TMDB standard). The numeric id stays the key;
// only the rendered label is localized — see `TmdbGenreNames.kt`.
internal fun Context.genreNames(mediaType: MediaType, genreIds: List<Int>): List<String> =
    genreIds.mapNotNull { id ->
        val res = if (mediaType == MediaType.TV) tvGenreNameRes(id) else movieGenreNameRes(id)
        res?.let { getString(it) }
    }

@Stable
/** How long focus rests on a billboard title before its trailer starts by itself. */
private const val BILLBOARD_TRAILER_REST_MS = 2_000L

/** Periodic Home refreshes wait until no key has moved focus for this long. */
private const val HOME_REFRESH_NAV_QUIET_MS = 5_000L

internal class HomeFocusState(
    initialRowIndex: Int = 0,
    initialItemIndex: Int = 0,
    initialSidebarIndex: Int = 1
) {
    var isSidebarFocused by mutableStateOf(false)
    /** The floating top bar: away while going down through the rows. */
    var topBar = com.arflix.tv.ui.components.TopBarReveal()
        private set
    // Netflix-style Home: the billboard holds focus. It stays set while the top bar is
    // focused from the billboard, so Down returns there instead of to a row.
    var isHeroFocused by mutableStateOf(false)
    var heroButtonIndex by mutableIntStateOf(0)
    /** The "For you" billboard: which slide shows, and whether its trailer was asked for (Menu). */
    var billboardSlideKey by mutableStateOf<String?>(null)
    var billboardTrailerRequested by mutableStateOf(false)
    /** OK went down on the billboard (and was already handled as a hold). Not state: keys only. */
    var billboardSelectDown = false
    var billboardSelectHandled = false
    var sidebarFocusIndex by mutableIntStateOf(initialSidebarIndex)
    var currentRowIndex by mutableIntStateOf(initialRowIndex)
    var currentItemIndex by mutableIntStateOf(initialItemIndex)
    var lastNavEventTime by mutableLongStateOf(0L)
    // Left or Right is held down (key repeat): the Netflix rail glides without opening cards.
    var horizontalHold by mutableStateOf(false)
    /** The same for Up or Down: the rows glide on without a card opening on the way. */
    var verticalHold by mutableStateOf(false)
    var userHasNavigated by mutableStateOf(false)
    var scrollResetRequest by mutableIntStateOf(0)
    var preferredCategoryId: String? = null
    private var reconciledCategories: List<Category>? = null
    // Per-row item indices — when pressing D-pad Down, we save the current item
    // index for the current row so pressing Up later returns to the same position.
    // Netflix preserves horizontal scroll position across rows; without this,
    // every Down press resets to item 0 which is jarring.
    // Catalog IDs remain stable while background loads insert or reorder rows.
    val rowItemIndicesByCategoryId = mutableMapOf<String, Int>()
    // Keep the exact focused title as well as its index. Catalog refreshes can
    // insert or reorder items, so the numeric index alone is not a stable anchor.
    val rowItemKeysByCategoryId = mutableMapOf<String, String>()
    private var categoryHasMoreMap: Map<String, Boolean> = emptyMap()

    /**
     * Home came on screen. The top bar's cursor is saved with the rest, so after leaving Home
     * through the menu it would still stand on the page the viewer just came back from.
     */
    fun placeTopBarOnHome(hasProfile: Boolean) {
        sidebarFocusIndex = com.arflix.tv.ui.components.topBarSelectedIndex(SidebarItem.HOME, hasProfile).coerceAtLeast(0)
    }

    /** [keepMenu]: a viewer who is on the top bar stays there; only what is below it starts again. */
    fun returnToStart(categories: List<Category>, now: Long, billboard: Boolean = false, keepMenu: Boolean = false) {
        rowItemIndicesByCategoryId.clear()
        rowItemKeysByCategoryId.clear()
        currentRowIndex = 0
        currentItemIndex = 0
        preferredCategoryId = categories.firstOrNull()?.id
        isSidebarFocused = keepMenu && isSidebarFocused
        topBar.show()
        isHeroFocused = billboard
        heroButtonIndex = 0
        userHasNavigated = true
        lastNavEventTime = now
        scrollResetRequest++
        recordSelection(categories)
    }

    private fun selectionKeys(category: Category): List<String> {
        val keys = stableHomeRowItemKeys(category.id, navigableHomeItems(category.items))
        return if (homeRowSupportsViewAll(category, categoryHasMoreMap[category.id] == true)) {
            keys + HOME_VIEW_ALL_FOCUS_KEY
        } else keys
    }

    fun restoredItemIndex(category: Category, fallback: Int): Int = resolveHomeItemIndex(
        selectionKeys(category), rowItemKeysByCategoryId[category.id], fallback,
    )

    fun recordSelection(categories: List<Category>) {
        val category = categories.getOrNull(currentRowIndex) ?: return
        preferredCategoryId = category.id
        val items = navigableHomeItems(category.items)
        if (currentItemIndex == homeRowViewAllIndex(category, categoryHasMoreMap[category.id] == true)) {
            rowItemIndicesByCategoryId[category.id] = currentItemIndex
            rowItemKeysByCategoryId[category.id] = HOME_VIEW_ALL_FOCUS_KEY
            return
        }
        val item = items.getOrNull(currentItemIndex) ?: return
        rowItemIndicesByCategoryId[category.id] = currentItemIndex
        if (!item.isPlaceholder) {
            rowItemKeysByCategoryId[category.id] = stableHomeRowItemKeys(category.id, items)[currentItemIndex]
        }
    }

    fun reconcile(categories: List<Category>, hasMoreMap: Map<String, Boolean> = emptyMap()) {
        if (categories.isEmpty()) return
        if (categories === reconciledCategories && categoryHasMoreMap == hasMoreMap) return
        reconciledCategories = categories
        categoryHasMoreMap = hasMoreMap
        currentRowIndex = resolveHomeCategoryIndex(categories.map { it.id }, preferredCategoryId, currentRowIndex)
        val category = categories[currentRowIndex]
        preferredCategoryId = category.id
        val items = navigableHomeItems(category.items)
        // A transient empty/skeleton response is not a user selection or deletion.
        if (items.isEmpty() || items.all { it.isPlaceholder }) return
        val keys = selectionKeys(category)
        val anchor = rowItemKeysByCategoryId[category.id]
        val fallback = rowItemIndicesByCategoryId[category.id] ?: currentItemIndex
        currentItemIndex = resolveHomeItemIndex(keys, anchor, fallback)
        if (anchor == null || anchor in keys) recordSelection(categories)
    }

    companion object {
        // `userHasNavigated` is saved as the 4th element (0/1). Without it,
        // returning from a Collection/Details screen caused the "preferred
        // start row" reset to fire (since the field defaulted back to false),
        // which snapped the scroll position to Trending Movies — losing the
        // user's place in Franchises or wherever they were.
        val Saver: androidx.compose.runtime.saveable.Saver<HomeFocusState, List<Any>> =
            androidx.compose.runtime.saveable.Saver(
                save = {
                    listOf(
                        it.currentRowIndex,
                        it.currentItemIndex,
                        it.sidebarFocusIndex,
                        if (it.userHasNavigated) 1 else 0,
                        it.preferredCategoryId.orEmpty(),
                        HashMap(it.rowItemIndicesByCategoryId),
                        HashMap(it.rowItemKeysByCategoryId),
                        it.isSidebarFocused,
                        it.isHeroFocused,
                        it.scrollResetRequest,
                        it.topBar.shown
                    )
                },
                restore = {
                    HomeFocusState(it[0] as Int, it[1] as Int, it[2] as Int).apply {
                        userHasNavigated = (it.getOrNull(3) ?: 0) == 1
                        preferredCategoryId = (it.getOrNull(4) as? String)?.takeIf(String::isNotBlank)
                        (it.getOrNull(5) as? Map<*, *>)?.forEach { (key, value) ->
                            if (key is String && value is Int) rowItemIndicesByCategoryId[key] = value
                        }
                        (it.getOrNull(6) as? Map<*, *>)?.forEach { (key, value) ->
                            if (key is String && value is String) rowItemKeysByCategoryId[key] = value
                        }
                        isSidebarFocused = it.getOrNull(7) as? Boolean ?: false
                        isHeroFocused = it.getOrNull(8) as? Boolean ?: false
                        scrollResetRequest = it.getOrNull(9) as? Int ?: 0
                        topBar = com.arflix.tv.ui.components.TopBarReveal(it.getOrNull(10) as? Boolean ?: true)
                    }
                }
            )
    }
}

/** Names of built-in rows that the active profile chose itself; they win over the app's own words. */
internal object HomeRowNames {
    var chosen by mutableStateOf<Map<String, String>>(emptyMap())
}

@Composable
internal fun localizedCategoryTitle(category: Category): String =
    HomeRowNames.chosen[category.id] ?: builtInCategoryTitle(category)

/** The row's name in the app's language, whatever the user called it. */
@Composable
internal fun builtInCategoryTitle(category: Category): String = when (category.id) {
    "continue_watching"        -> stringResource(R.string.continue_watching)
    HOME_WATCHLIST_ROW_ID       -> stringResource(R.string.watchlist)
    HOME_COMING_UP_ROW_ID      -> stringResource(R.string.home_coming_up)
    HOME_BASED_ON_WATCHED_ROW_ID -> stringResource(R.string.home_based_on_watched)
    "trending_movies"          -> stringResource(R.string.trending_movies)
    "trending_series"          -> stringResource(R.string.trending_series)
    "trending_tv"              -> stringResource(R.string.trending_in_shows)
    "trending_anime"           -> stringResource(R.string.trending_anime)
    "collection_row_service"   -> stringResource(R.string.services)
    "collection_row_genre"     -> stringResource(R.string.genres)
    "collection_row_decade"    -> stringResource(R.string.decades)
    "collection_row_franchise" -> stringResource(R.string.franchises)
    "collection_row_network"   -> stringResource(R.string.networks)
    "collection_row_featured"  -> stringResource(R.string.featured)
    "top10_movies_today"       -> stringResource(R.string.home_top10_movies_today)
    "top10_shows_today"        -> stringResource(R.string.home_top10_shows_today)
    "favorite_tv"              -> stringResource(R.string.home_favorite_tv)
    "sports"                   -> stringResource(R.string.home_sports)
    TELEGRAM_GROUPS_ROW_ID     -> stringResource(R.string.telegram_home_row)
    "popular_live_tv"          -> stringResource(R.string.home_popular_live_sports)
    "just_added"               -> stringResource(R.string.home_just_added)
    "top_movies_week"          -> stringResource(R.string.home_top_movies_week)
    "new_kdramas"              -> stringResource(R.string.home_new_kdramas)
    "coming_soon"              -> stringResource(R.string.settings_coming_soon)
    else                       -> category.title
}

private fun deduplicateHomeCategories(categories: List<Category>): List<Category> {
    if (categories.size < 2) return categories
    val byId = LinkedHashMap<String, Category>(categories.size)
    categories.forEach { category ->
        val existing = byId[category.id]
        byId[category.id] = when {
            existing == null -> category
            category.id == "continue_watching" -> chooseContinueWatchingCategory(existing, category)
            existing.items.isEmpty() && category.items.isNotEmpty() -> category
            else -> existing
        }
    }
    return byId.values.toList()
}

private fun chooseContinueWatchingCategory(first: Category, second: Category): Category {
    val firstHasRealItems = first.items.any { !it.isPlaceholder }
    val secondHasRealItems = second.items.any { !it.isPlaceholder }
    return when {
        secondHasRealItems && !firstHasRealItems -> second
        firstHasRealItems && !secondHasRealItems -> first
        second.items.size > first.items.size -> second
        else -> first
    }
}

private fun getFocusedItem(categories: List<Category>, rowIndex: Int, itemIndex: Int): MediaItem? {
    val row = categories.getOrNull(rowIndex)
    return row?.items?.let(::navigableHomeItems)?.getOrNull(itemIndex)
        ?: row?.items?.firstOrNull()
        ?: categories.firstOrNull()?.items?.firstOrNull()
}

internal fun navigableHomeItems(items: List<MediaItem>): List<MediaItem> =
    if (items.any { it.isPlaceholder } && items.any { !it.isPlaceholder }) items.filterNot { it.isPlaceholder } else items

internal fun homeRowItemKey(item: MediaItem): String {
    val episodeSuffix = item.nextEpisode?.let { "_S${it.seasonNumber}E${it.episodeNumber}" }.orEmpty()
    return "${item.mediaType.name}-${item.id}$episodeSuffix"
}

internal fun stableHomeRowItemKeys(categoryId: String, items: List<MediaItem>): List<String> {
    val occurrences = HashMap<String, Int>()
    return items.map { item ->
        val baseKey = if (item.isPlaceholder) {
            "placeholder_${categoryId}_${item.id}"
        } else {
            homeRowItemKey(item)
        }
        val occurrence = occurrences[baseKey] ?: 0
        occurrences[baseKey] = occurrence + 1
        if (occurrence == 0) baseKey else "$baseKey#duplicate$occurrence"
    }
}

internal fun stableHomeRowKey(layout: String, categoryId: String): String =
    "${layout}_home_row_$categoryId"

internal fun resolveHomeCategoryIndex(
    categoryIds: List<String>,
    preferredCategoryId: String?,
    fallbackIndex: Int
): Int {
    if (categoryIds.isEmpty()) return 0
    val preferredIndex = preferredCategoryId?.let(categoryIds::indexOf) ?: -1
    return if (preferredIndex >= 0) {
        preferredIndex
    } else {
        fallbackIndex.coerceIn(0, categoryIds.lastIndex)
    }
}

internal fun resolveHomeItemIndex(
    itemKeys: List<String>,
    preferredItemKey: String?,
    fallbackIndex: Int
): Int {
    val preferredIndex = preferredItemKey?.let(itemKeys::indexOf) ?: -1
    if (preferredIndex >= 0) return preferredIndex
    if (itemKeys.isEmpty()) return 0
    return fallbackIndex.coerceIn(0, itemKeys.lastIndex)
}

internal fun clampHomeItemIndex(items: List<MediaItem>, index: Int): Int {
    val realItemCount = items.count { !it.isPlaceholder }
    val navigableItemCount = if (realItemCount > 0) realItemCount else items.size
    return if (navigableItemCount == 0) 0 else index.coerceIn(0, navigableItemCount - 1)
}

/** A fully loaded row shorter than this already shows everything, so it gets no "View all". */
private const val HOME_VIEW_ALL_MIN_ITEMS = 15

/**
 * A home rail keeps loading pages while it is scrolled, so every title of a catalog can be
 * browsed in the row itself. Only past this many titles does it stop growing and end with a
 * "View all" card that opens the full grid; this bounds the memory a single rail may hold.
 */
internal const val HOME_RAIL_MAX_ITEMS = 500

/** Focus-anchor key recorded while a row's trailing "View all" card is focused. */
private const val HOME_VIEW_ALL_FOCUS_KEY = "__view_all__"

/**
 * Whether a home row ends with a "View all" card that opens its full paginated grid.
 * The grid only opens title details, so rows of IPTV channels, sports events or
 * collection tiles (which need their own routing) are excluded.
 *
 * While a row can still load more titles it has no "View all": the row itself keeps growing
 * as it is scrolled, so the card would only keep moving away. It appears once the row is
 * complete (as a grid view of what the row holds) or has reached [HOME_RAIL_MAX_ITEMS].
 */
internal fun homeRowSupportsViewAll(category: Category, hasMore: Boolean): Boolean {
    if (category.id == "continue_watching" || category.id.startsWith("collection_row_")) return false
    val realItems = category.items.filterNot { it.isPlaceholder }
    if (realItems.isEmpty()) return false
    val hasNonTitleItems = realItems.any { item ->
        val status = item.status
        status?.startsWith("iptv:") == true ||
            status?.startsWith("collection:") == true ||
            SportsAddonCapabilities.isSportsHomeStatus(status) ||
            isTelegramGroupStatus(status)
    }
    if (hasNonTitleItems) return false
    return if (hasMore) realItems.size >= HOME_RAIL_MAX_ITEMS else realItems.size >= HOME_VIEW_ALL_MIN_ITEMS
}

/** Index of a row's trailing "View all" slot (one past its last title), or -1 when it has none. */
internal fun homeRowViewAllIndex(category: Category, hasMore: Boolean): Int =
    if (homeRowSupportsViewAll(category, hasMore)) category.items.count { !it.isPlaceholder } else -1

/**
 * The title the hero shows for a place in a row. "View all" follows the last title, so holding
 * Right to the end does not leave the hero on a title it passed on the way.
 */
internal fun homeHeroItemAt(category: Category, index: Int): MediaItem? {
    val titles = category.items.count { !it.isPlaceholder }
    return category.items.getOrNull(if (index == titles) titles - 1 else index)
}

@androidx.compose.runtime.Immutable
private data class HomeFocusedHeroSnapshot(
    val heroFocused: Boolean,
    val rowIndex: Int,
    val itemIndex: Int,
    val focusedItemKey: String,
    val heroItemKey: String
)

private fun preferredHomeStartRowIndex(categories: List<Category>): Int {
    val realContentIndex = categories.indexOfFirst { category ->
        !category.id.startsWith("collection_row_") && category.items.any { !it.isPlaceholder }
    }
    if (realContentIndex >= 0) return realContentIndex

    val nonCollectionIndex = categories.indexOfFirst { !it.id.startsWith("collection_row_") }
    if (nonCollectionIndex >= 0) return nonCollectionIndex

    return 0
}

internal fun isActionableHomeItem(item: MediaItem?): Boolean {
    return item != null && item.hasOpenableId && !item.isPlaceholder
}

/**
 * Whether the hero preview plays [url] as HLS. Everything the address alone used to qualify still
 * does; [serverSaysHls] adds what the server reported for an address without a file type.
 */
internal fun homeHeroUsesHls(url: String, serverSaysHls: Boolean): Boolean {
    val lower = url.lowercase()
    return serverSaysHls || lower.contains(".m3u8") || lower.contains("/hls") || lower.contains("format=hls")
}

@androidx.compose.runtime.Immutable
private data class HomeHeroPlaybackHandles(
    val player: ExoPlayer,
    val hlsFactory: HlsMediaSource.Factory,
    val iptvClient: OkHttpClient,
    val userAgent: String
)

private fun createHomeHeroPlaybackHandles(context: Context): HomeHeroPlaybackHandles {
    val heroOkHttp = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(2, 2, TimeUnit.MINUTES))
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .dns(OkHttpProvider.dns)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    val heroUserAgent = OkHttpProvider.getAppUserAgent(context)
    val heroDataSourceFactory =
        OkHttpDataSource.Factory(heroOkHttp).setUserAgent(heroUserAgent)
    // The hero previews favorite IPTV channels, so it needs the same non-IDR keyframe
    // extractors as the TV screens or those channels stall on the home screen.
    val heroHlsFactory = HlsMediaSource.Factory(heroDataSourceFactory)
        .setAllowChunklessPreparation(com.arflix.tv.ui.screens.tv.live.IPTV_HLS_CHUNKLESS_PREPARATION)
        .setExtractorFactory(com.arflix.tv.ui.screens.tv.live.iptvHlsExtractorFactory())
    val heroDefaultFactory = DefaultMediaSourceFactory(context, com.arflix.tv.ui.screens.tv.live.iptvExtractorsFactory())
        .setDataSourceFactory(heroDataSourceFactory)
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(2_000, 8_000, 750, 1_500)
        .setTargetBufferBytes(12 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(true)
        .setBackBuffer(0, false)
        .build()
    val player = ExoPlayer.Builder(context)
        .setMediaSourceFactory(heroDefaultFactory)
        .setLoadControl(loadControl)
        .build()
        .apply {
            playWhenReady = false
            videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
            volume = 1f
        }
    return HomeHeroPlaybackHandles(
        player = player,
        hlsFactory = heroHlsFactory,
        iptvClient = homeHeroIptvClient(heroOkHttp),
        userAgent = heroUserAgent
    )
}

/** A focused row card folds open after the focus settles, and folds shut a little quicker. */
private const val FEATURED_CARD_OPEN_MS = 220
private const val FEATURED_CARD_CLOSE_MS = 160
/** Hero video crossfade with the still image on TV. */
private const val HERO_VIDEO_FADE_IN_MS = 360
private const val HERO_VIDEO_FADE_OUT_MS = 240
/** How long a channel card is in focus before its add-on is asked for streams. */
private const val HOME_ADDON_PREFETCH_DWELL_MS = 400L
/** Backdrop behind the TV rows: waits for focus to rest, then crossfades. */
private const val BACKDROP_SETTLE_MS = 300L
private const val BACKDROP_CROSSFADE_MS = 420
private const val BACKDROP_LOAD_TIMEOUT_MS = 4_000L

/** A channel's picture is kept once its preview has settled. */
private const val HOME_CHANNEL_PICTURE_MS = 2_000L
/** Not from a 4K frame here, where the copy could hold up the rows; Live TV keeps those. */
private const val HOME_CHANNEL_PICTURE_MAX_HEIGHT = 1_200

/** The hero preview player (channels, service videos): no controls, never focusable. */
@Composable
internal fun HomeHeroVideoSurface(
    player: ExoPlayer,
    modifier: Modifier = Modifier,
    /** The channel to keep the last picture of, for its card once it no longer plays. */
    pictureChannelId: String? = null
) {
    val view = remember { arrayOfNulls<PlayerView>(1) }
    KeepChannelPictures(
        player, pictureChannelId, firstAfterMs = HOME_CHANNEL_PICTURE_MS, everyMs = null,
        maxVideoHeight = HOME_CHANNEL_PICTURE_MAX_HEIGHT
    ) { view[0] }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                setControllerAutoShow(false)
                hideController()
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setKeepContentOnPlayerReset(true)
                this.player = player
                view[0] = this
            }
        },
        update = { pv ->
            pv.useController = false
            pv.setControllerAutoShow(false)
            pv.hideController()
            pv.player = player
        },
        modifier = modifier
    )
}

@Composable
private fun HomeBackdropCrossfade(
    backdropUrl: String?,
    backdropSize: Pair<Int, Int>,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var displayedBackdropUrl by remember { mutableStateOf<String?>(null) }
    var pendingBackdropUrl by remember { mutableStateOf<String?>(null) }
    var pendingBackdropReady by remember { mutableStateOf(false) }
    val pendingAlpha = remember { Animatable(0f) }
    val (backdropWidthPx, backdropHeightPx) = backdropSize
    val heroMaxWidthPx = remember(context) { com.arflix.tv.util.heroBackdropMaxWidthPx(context) }

    // One crossfade at a time: a new image waits until the running fade has finished, so a
    // half-faded backdrop never snaps back. While a new image is still loading (invisible),
    // a newer request simply replaces it.
    val latestBackdropUrl by rememberUpdatedState(backdropUrl)
    LaunchedEffect(Unit) {
        snapshotFlow { latestBackdropUrl }.collect { url ->
            when {
                url.isNullOrBlank() -> {
                    displayedBackdropUrl = null
                    pendingBackdropUrl = null
                    pendingBackdropReady = false
                    pendingAlpha.snapTo(0f)
                }

                displayedBackdropUrl == null -> {
                    displayedBackdropUrl = url
                    pendingBackdropUrl = null
                    pendingBackdropReady = false
                    pendingAlpha.snapTo(0f)
                }

                displayedBackdropUrl == url -> {
                    pendingBackdropUrl = null
                    pendingBackdropReady = false
                    pendingAlpha.snapTo(0f)
                }

                else -> {
                    pendingBackdropUrl = url
                    pendingBackdropReady = false
                    pendingAlpha.snapTo(0f)
                    withTimeoutOrNull(BACKDROP_LOAD_TIMEOUT_MS) {
                        snapshotFlow { pendingBackdropReady || latestBackdropUrl != url }.first { it }
                    }
                    if (pendingBackdropReady && pendingBackdropUrl == url) {
                        pendingAlpha.animateTo(
                            targetValue = 1f,
                            animationSpec = Motion.move(BACKDROP_CROSSFADE_MS)
                        )
                        displayedBackdropUrl = url
                    }
                    pendingBackdropUrl = null
                    pendingBackdropReady = false
                    pendingAlpha.snapTo(0f)
                }
            }
        }
    }

    fun buildBackdropRequest(url: String): ImageRequest {
        val imageUrl = TmdbImageSizing.forSlot(
            url, backdropWidthPx, backdropHeightPx, TmdbImageSizing.Kind.BACKDROP, heroMaxWidthPx
        )
        val cacheKey = "$imageUrl|${backdropWidthPx}x$backdropHeightPx"
        return ImageRequest.Builder(context)
            .data(imageUrl)
            .size(backdropWidthPx, backdropHeightPx)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .memoryCacheKey(cacheKey)
            .placeholderMemoryCacheKey(cacheKey)
            .crossfade(false)
            .build()
    }

    Box(modifier = modifier) {
        displayedBackdropUrl?.let { stableBackdropUrl ->
            val request = remember(stableBackdropUrl, backdropWidthPx, backdropHeightPx) {
                buildBackdropRequest(stableBackdropUrl)
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        pendingBackdropUrl?.let { nextBackdropUrl ->
            val request = remember(nextBackdropUrl, backdropWidthPx, backdropHeightPx) {
                buildBackdropRequest(nextBackdropUrl)
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onSuccess = { pendingBackdropReady = true },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // This layer contains one image, so per-draw alpha is identical
                        // without allocating a full-screen intermediate texture.
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                        alpha = pendingAlpha.value
                    }
            )
        }
    }
}

/**
 * Home screen matching webapp design exactly:
 * - Large hero with logo image
 * - Single visible content row with large cards
 * - Slim sidebar on left
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    telegramRowViewModel: TelegramHomeRowViewModel = hiltViewModel(),
    billboardFeedViewModel: HomeBillboardFeedViewModel = hiltViewModel(),
    preloadedCategories: List<Category> = emptyList(),
    preloadedHeroItem: MediaItem? = null,
    preloadedHeroLogoUrl: String? = null,
    preloadedLogoCache: Map<String, String> = emptyMap(),
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    onNavigateToDetails: (MediaType, Int, Int?, Int?, Boolean) -> Unit = { _, _, _, _, _ -> },
    onNavigateToCollection: (String) -> Unit = {},
    onNavigateToCategory: (String) -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToTv: (channelId: String?, streamUrl: String?) -> Unit = { _, _ -> },
    onNavigateToPlayer: (MediaType, Int, String, String?, String?) -> Unit = { _, _, _, _, _ -> },
    onNavigateToSettings: () -> Unit = {},
    onNavigateToTrackingSettings: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onExitApp: () -> Unit = {},
    onNavigateToTelegramGroup: (chatId: Long, title: String) -> Unit = { _, _ -> },
    upcomingItems: List<MediaItem> = emptyList()
) {
    val isMobile = LocalDeviceType.current.isTouchDevice()

    // Use preloaded data from StartupViewModel if available
    LaunchedEffect(preloadedCategories, preloadedHeroItem, preloadedHeroLogoUrl, preloadedLogoCache) {
        if (preloadedCategories.isNotEmpty()) {
            viewModel.setPreloadedData(
                categories = preloadedCategories,
                heroItem = preloadedHeroItem,
                heroLogoUrl = preloadedHeroLogoUrl,
                logoCache = preloadedLogoCache
            )
        }
    }
    // Lifecycle-aware: stops collecting when HomeScreen is off-screen so the
    // ViewModel's TMDB/Trakt refresh pushes don't drive recompositions behind
    // an invisible UI.
    val rawUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val rawHomeWatchlistItems by viewModel.homeWatchlistItems.collectAsStateWithLifecycle()
    val kidsFilterState by viewModel.kidsFilterState.collectAsStateWithLifecycle()
    // A kids profile sees Home age-filtered; any other profile gets the state unchanged.
    val lightMode = com.arflix.tv.ui.theme.isLightMode()
    val uiState = remember(rawUiState, kidsFilterState, lightMode) {
        viewModel.applyKidsFilter(rawUiState, kidsFilterState)
            // Light mode starts no trailers by itself, whatever the profile's trailer settings say.
            .let { if (lightMode && it.trailerAutoPlay) it.copy(trailerAutoPlay = false) else it }
    }
    val homeWatchlistItems = remember(rawHomeWatchlistItems, kidsFilterState) {
        viewModel.filterForKids(rawHomeWatchlistItems, kidsFilterState)
    }
    val basedOnWatchedRow by viewModel.basedOnWatchedRow.collectAsStateWithLifecycle()
    val basedOnWatchedRowsAbove by viewModel.basedOnWatchedRowsAbove.collectAsStateWithLifecycle()
    val basedOnWatchedItems = remember(basedOnWatchedRow, kidsFilterState) {
        viewModel.filterForKids(basedOnWatchedRow.items, kidsFilterState)
    }
    // Per-card logo reads now come from a stable snapshotStateMap so a single
    // logo arriving no longer recomposes the full home surface.
    val cardLogoUrls = viewModel.cardLogoUrls
    val cardImdbRatings = viewModel.cardImdbRatings
    val heroTextlessArt = viewModel.heroTextlessArt
    val profileCount = if (currentProfile != null) 1 else 0
    val usePosterCards = rememberCardLayoutMode() == CardLayoutMode.POSTER
    val lifecycleOwner = LocalLifecycleOwner.current
    var suppressSelectUntilMs by remember { mutableLongStateOf(0L) }

    val navigateToDetailsWithCache: (MediaType, Int, Int?, Int?, Boolean) -> Unit = { mediaType, mediaId, initialSeason, initialEpisode, autoPlay ->
        val matchingItem = uiState.categories.asSequence()
            .flatMap { it.items.asSequence() }
            .firstOrNull { it.id == mediaId && it.mediaType == mediaType }
            ?: homeWatchlistItems.firstOrNull { it.id == mediaId && it.mediaType == mediaType }
            ?: uiState.heroItem?.takeIf { it.id == mediaId && it.mediaType == mediaType }
        if (matchingItem != null) {
            viewModel.cacheItem(matchingItem)
        }
        val matchingLogo = cardLogoUrls["${mediaType}_$mediaId"]
            ?: cardLogoUrls["${mediaType.name.lowercase()}_$mediaId"]
            ?: uiState.heroLogoUrl?.takeIf { uiState.heroItem?.id == mediaId && uiState.heroItem?.mediaType == mediaType }
        if (!matchingLogo.isNullOrBlank()) {
            viewModel.cacheLogoUrl(mediaType, mediaId, matchingLogo)
        }
        onNavigateToDetails(mediaType, mediaId, initialSeason, initialEpisode, autoPlay)
    }

    LaunchedEffect(Unit) {
        // Prevent stale select key events from previous screen from reopening details.
        suppressSelectUntilMs = SystemClock.elapsedRealtime() + 150L
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                // Keep the profile-to-Home transition local-first. A forced remote
                // refresh here cancelled the cache fast path on every app launch.
                // Returning from the background is handled by AppForegroundSignals,
                // which fires whatever screen the app resumes onto.
                viewModel.refreshContinueWatchingOnly(force = false)
                viewModel.refreshHomeWatchlist()
                // A title marked watched in Details should show its tick once Home is back.
                viewModel.refreshWatchedBadgesOnResume()
                // Catalog rows: no-op unless they have gone stale (6h). Home now survives
                // navigation, so nothing else would re-fetch them in a long session.
                viewModel.refreshHomeDataIfStale()
                // Pull the full cloud state (addons, catalogs, settings) on resume.
                // This catches any changes pushed by another device while this one
                // was backgrounded — the WebSocket may have been killed by Android,
                // so we can't rely on realtime alone. Throttled internally to avoid
                // redundant pulls on rapid activity transitions.
                viewModel.pullCloudStateOnResume()
                suppressSelectUntilMs = SystemClock.elapsedRealtime() + 150L
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // The startup preload bypasses the kids filter, so a kids profile never falls back to it.
    val rawDisplayCategoriesBase =if (uiState.categories.isNotEmpty() || kidsFilterState.isActive) {
        uiState.categories
    } else {
        preloadedCategories
    }
    val allSportsHomeRows by viewModel.sportsHomeRows.collectAsStateWithLifecycle()
    // Live sports carry no age rating; a kids profile does not get them.
    val sportsHomeRows = if (kidsFilterState.isActive) emptyList() else allSportsHomeRows
    val rawDisplayCategories = remember(rawDisplayCategoriesBase, sportsHomeRows) {
        viewModel.withSportsHomeRows(rawDisplayCategoriesBase, sportsHomeRows)
    }
    val telegramGroupsRow by telegramRowViewModel.row.collectAsStateWithLifecycle()
    val displayCategories = remember(rawDisplayCategories, homeWatchlistItems, upcomingItems, basedOnWatchedItems, basedOnWatchedRowsAbove, kidsFilterState, telegramGroupsRow) {
        val rows = withHomeWatchlistRow(deduplicateHomeCategories(rawDisplayCategories), homeWatchlistItems, enabled = true)
        val withComingUp = withHomeComingUpRow(rows, viewModel.filterForKids(upcomingItems, kidsFilterState))
        val withBasedOnWatched = basedOnWatchedRowsAbove?.let { withHomeBasedOnWatchedRow(withComingUp, basedOnWatchedItems, it) } ?: withComingUp
        // A chat's videos carry no age rating: a kids profile does not get the row.
        withTelegramGroupsRow(withBasedOnWatched, telegramGroupsRow.takeUnless { kidsFilterState.isActive })
    }
    val displayHeroItem = uiState.heroItem ?: preloadedHeroItem?.takeIf { !kidsFilterState.isActive }
        ?: if (uiState.categories.isEmpty()) {
            // Only fall through to first-row hero while the ViewModel is still
            // publishing its initial categories. Once categories are populated,
            // the hero-update LaunchedEffect drives heroItem from focused cards.
            displayCategories.firstOrNull()?.items?.firstOrNull()
        } else {
            null
        }
    val displayHeroLogo = homeHeroLogo(
        displayHeroItem, uiState.heroLogoUrl, preloadedHeroItem, preloadedHeroLogoUrl
    )
    val displayHeroOverview = uiState.heroOverviewOverride
    val latestDisplayCategories by rememberUpdatedState(displayCategories)
    val hasSomethingToShow = displayCategories.isNotEmpty() || uiState.error != null
    LaunchedEffect(hasSomethingToShow) {
        if (hasSomethingToShow) com.arflix.tv.ui.screens.profile.ProfileChoose.onHomeReady()
    }
    val latestDisplayHeroItem by rememberUpdatedState(displayHeroItem)

    val context = LocalContext.current
    // Telegram group cards share the Sports cards' path (see HomeViewModel.isSportsHomeItem).
    val openSportsHomeItem: (MediaItem) -> Unit = { item ->
        val telegramChatId = telegramGroupChatId(item)
        if (telegramChatId != null) {
            onNavigateToTelegramGroup(telegramChatId, item.title)
        } else {
            viewModel.openSportsHomeItem(
                item = item,
                onNavigateToSettings = onNavigateToSettings,
                onNavigateToPlayer = onNavigateToPlayer
            )
        }
    }
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val backdropSize = remember(configuration, density) {
        val widthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
        val heightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }
        widthPx.coerceAtLeast(1) to heightPx.coerceAtLeast(1)
    }
    val backdropGradient = remember {
        Brush.linearGradient(
            colors = listOf(
                BackgroundGradientStart,
                BackgroundGradientCenter,
                BackgroundGradientEnd
            )
        )
    }
    val contentStartPadding = if (isMobile) 16.dp else 36.dp

    // Use rememberSaveable to persist focus position across navigation (back from details page)
    val focusState = rememberSaveable(currentProfile?.id, saver = HomeFocusState.Saver) { HomeFocusState() }
    remember(focusState) { focusState.apply { placeTopBarOnHome(currentProfile != null) } }
    // Netflix-style Home (TV only): a billboard above the rows, and the focused card
    // of the focused row expands with its description below it.
    val netflixHome = !isMobile && uiState.netflixHomeStyle
    // The card Home with a hero background: no banner; the focused title fills the screen
    // behind the rows, as on the classic Home, with its details above the focused row.
    val cinematicHome = netflixHome && uiState.netflixHomeBackdrop
    val netflixBillboard = netflixHome && !cinematicHome
    LaunchedEffect(netflixBillboard) {
        if (!netflixBillboard) {
            focusState.isHeroFocused = false
        } else if (!focusState.userHasNavigated) {
            focusState.isHeroFocused = true
            focusState.heroButtonIndex = 0
        }
    }
    // A random title per Home visit; saved so returning from Details keeps it.
    // The popular pick: a random title per Home visit; saved so returning from Details keeps it.
    var popularKey by rememberSaveable(currentProfile?.id) { mutableStateOf<String?>(null) }
    var popularPick by remember(currentProfile?.id) { mutableStateOf<MediaItem?>(null) }
    var popularCandidates by remember(currentProfile?.id) { mutableStateOf<List<MediaItem>>(emptyList()) }
    val isBillboardSpecialItem: (MediaItem) -> Boolean = remember(viewModel) {
        { item -> viewModel.isIptvItem(item) || viewModel.isCollectionItem(item) || viewModel.isSportsHomeItem(item) }
    }
    LaunchedEffect(netflixBillboard, displayCategories, kidsFilterState) {
        if (!netflixBillboard) return@LaunchedEffect
        val candidates = netflixBillboardCandidates(displayCategories.filterNot { it.id == HOME_COMING_UP_ROW_ID }, isBillboardSpecialItem)
        // The billboard keeps its title for the whole visit; on a kids profile that title
        // must still pass the age filter, or it is picked again from the filtered rows.
        if (popularPick?.let(kidsFilterState::allows) == false) {
            popularPick = null
            popularKey = null
        }
        popularCandidates = candidates
        if (candidates.isEmpty()) return@LaunchedEffect
        val restored = popularPick ?: popularKey?.let { key -> candidates.firstOrNull { homeRowItemKey(it) == key } }
        // A new visit shows a title from the top of the day that recent visits did not show.
        val selected = stableNetflixBillboard(restored, candidates) { list ->
            chooseNetflixBillboard(list, NetflixBillboardHistory.read(context, currentProfile?.id)).also {
                NetflixBillboardHistory.record(context, currentProfile?.id, homeRowItemKey(it))
            }
        }
        popularPick = selected
        popularKey = selected?.let(::homeRowItemKey)
    }
    // The "For you" mix: the kinds the user chose, filled from Home's rows, followed teams'
    // games and news headlines. Kids profiles get titles only.
    val billboardConfig = uiState.homeBillboard
    val billboardShowsExtras = netflixBillboard && !kidsFilterState.isActive
    LaunchedEffect(billboardShowsExtras, billboardConfig) {
        billboardFeedViewModel.setActive(
            teams = billboardShowsExtras && HomeBillboardKind.TEAM in billboardConfig.enabled,
            news = billboardShowsExtras && HomeBillboardKind.NEWS in billboardConfig.enabled &&
                !com.arflix.tv.ui.components.KidsNavigation.hideLiveTv
        )
    }
    val billboardGames by billboardFeedViewModel.games.collectAsStateWithLifecycle()
    val billboardHeadlines by billboardFeedViewModel.headlines.collectAsStateWithLifecycle()
    val billboardSlides = remember(
        netflixBillboard, billboardConfig, displayCategories, popularPick, popularCandidates, billboardGames, billboardHeadlines,
        homeWatchlistItems, kidsFilterState
    ) {
        if (!netflixBillboard) return@remember emptyList<NetflixBillboardSlide>()
        val popular = listOfNotNull(popularPick) + popularCandidates.filter { it.isSameHomeHero(popularPick).not() }.take(8)
        buildHomeBillboardSlides(
            config = billboardConfig,
            categories = displayCategories,
            popular = popular,
            games = if (kidsFilterState.isActive) emptyList() else billboardGames,
            headlines = if (kidsFilterState.isActive) emptyList() else billboardHeadlines,
            watchlist = homeWatchlistItems,
            isSpecialItem = isBillboardSpecialItem
        )
    }
    // The slide on screen is kept by key, so late slides (a game, the news) never move it.
    val billboardSlideIndex = billboardSlideIndex(billboardSlides, focusState.billboardSlideKey)
    val billboardSlide = billboardSlides.getOrNull(billboardSlideIndex)
    // That includes the first one Home shows, before anyone pressed a key: slides that load later
    // are added around it.
    LaunchedEffect(focusState, billboardSlide?.key, focusState.billboardSlideKey) {
        billboardSlide?.let { focusState.billboardSlideKey = it.key }
    }
    // The title the billboard shows: the slide's, or no title for a game or story slide.
    val billboardItem: MediaItem? = if (billboardSlides.isEmpty()) null else billboardSlide?.item
    val billboardKey = billboardItem?.let(::homeRowItemKey)
    // Home finished loading and no row offers a billboard title: collapse the billboard
    // and move focus off it, or Home opens on an empty black box that Up can't return to.
    // Addon rows (the last billboard fallback) can land after Home reports loaded, so
    // give them a grace period, and hand focus back if a title arrives before any input.
    var billboardHidden by remember(currentProfile?.id) { mutableStateOf(false) }
    val billboardLoading = uiState.isLoading || uiState.isInitialLoad
    LaunchedEffect(focusState, netflixBillboard, billboardSlides.isNotEmpty(), billboardLoading) {
        updateNetflixBillboardVisibility(
            enabled = netflixBillboard,
            hasCandidate = billboardSlides.isNotEmpty(),
            isLoading = billboardLoading,
            wasHidden = billboardHidden,
            focusState = focusState,
            categories = { latestDisplayCategories },
            onHiddenChanged = { billboardHidden = it }
        )
    }

    // Come back later (TV off overnight, app in the background, or just 10 minutes without a
    // key press) and Home starts again from its first row with fresh rows, instead of wherever
    // a catalog was left scrolled. While someone is moving through Home nothing jumps.
    val longPauseReturns by viewModel.longPauseReturns.collectAsStateWithLifecycle()
    var appliedLongPause by rememberSaveable(currentProfile?.id) { mutableLongStateOf(longPauseReturns) }
    // Home went back to its start by itself. Until a key says somebody is there, no trailer or
    // preview starts: nobody chose the card that has the focus now.
    var resetWhileIdle by remember { mutableStateOf(false) }
    val latestHasBillboard by rememberUpdatedState(netflixBillboard && billboardSlides.isNotEmpty() && !billboardHidden)
    val returnHomeToStartQuietly = {
        focusState.billboardSlideKey = null
        focusState.returnToStart(latestDisplayCategories, SystemClock.elapsedRealtime(), latestHasBillboard, keepMenu = true)
    }
    LaunchedEffect(longPauseReturns) {
        if (longPauseReturns == appliedLongPause) return@LaunchedEffect
        appliedLongPause = longPauseReturns
        // Already sent back while nobody was looking: the key that ended the pause moves on from there.
        if (resetWhileIdle) resetWhileIdle = false else returnHomeToStartQuietly()
        viewModel.refreshAfterLongPause()
    }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(60_000L)
                if (viewModel.deviceIdleForMs() >= com.arflix.tv.data.repository.IdleReturnCoordinator.LONG_PAUSE_MS) {
                    if (!resetWhileIdle) {
                        resetWhileIdle = true
                        returnHomeToStartQuietly()
                        viewModel.refreshAfterLongPause()
                    }
                } else if (SystemClock.elapsedRealtime() - focusState.lastNavEventTime > HOME_REFRESH_NAV_QUIET_MS) {
                    viewModel.refreshWhileVisible()
                }
            }
        }
    }
    // While the billboard is focused it is the ViewModel's hero, which loads its
    // details, logo and trailer exactly as for a focused card.
    val vmHeroKey = uiState.heroItem?.let { homeRowItemKey(it) }
    LaunchedEffect(netflixBillboard, focusState.isHeroFocused, billboardKey, billboardItem != null, vmHeroKey) {
        val item = billboardItem ?: return@LaunchedEffect
        if (netflixBillboard && focusState.isHeroFocused && !uiState.heroItem.isSameHomeHero(item)) {
            viewModel.updateHeroItem(item)
        }
    }
    val fastScrollThresholdMs = 650L
    // How long the D-pad must sit still before the hero starts a live IPTV preview.
    // This gates only the IPTV branch of heroVideoUrl (collection MP4s skip it), so it is
    // purely "how fast does hovering a Favorite TV card start playing". It was 6s, which
    // read as the preview being broken rather than deliberate. 600ms still debounces
    // scrubbing through a row — no stream is opened while the selector is actually moving —
    // but starts as soon as the user settles on a card.
    val heroVideoIdleThresholdMs = 600L
    val startupEffectsDelayMs = if (isMobile) 0L else 900L
    var startupEffectsSettled by remember { mutableStateOf(isMobile) }
    var suppressHeroVideoPlayback by remember { mutableStateOf(false) }

    LaunchedEffect(isMobile) {
        if (isMobile) {
            startupEffectsSettled = true
            return@LaunchedEffect
        }
        startupEffectsSettled = false
        delay(startupEffectsDelayMs)
        startupEffectsSettled = true
    }
    val allowHomeBackgroundWork = startupEffectsSettled || focusState.userHasNavigated
    val showCinematicHomeLayer = isMobile || allowHomeBackgroundWork
    val limitRowsDuringStartup = !isMobile && !allowHomeBackgroundWork && !focusState.userHasNavigated

    LaunchedEffect(isMobile, focusState) {
        if (isMobile) {
            suppressHeroVideoPlayback = false
            return@LaunchedEffect
        }
        snapshotFlow { focusState.lastNavEventTime to focusState.isSidebarFocused }
            .distinctUntilChanged()
            .collectLatest { (anchor, sidebarFocused) ->
                if (sidebarFocused) {
                    suppressHeroVideoPlayback = true
                    return@collectLatest
                }
                if (anchor <= 0L) {
                    suppressHeroVideoPlayback = false
                    return@collectLatest
                }
                suppressHeroVideoPlayback = true
                delay(heroVideoIdleThresholdMs)
                if (focusState.lastNavEventTime == anchor && !focusState.isSidebarFocused) {
                    suppressHeroVideoPlayback = false
                }
            }
    }

    // Context menu state (Menu button only, no long-press)
    val focusedCardPosition = remember { com.arflix.tv.ui.skin.FocusedCardPosition() }
    var showContextMenu by remember { mutableStateOf(false) }
    var contextMenuItem by remember { mutableStateOf<MediaItem?>(null) }
    var contextMenuIsContinueWatching by remember { mutableStateOf(false) }
    var contextMenuIsInWatchlist by remember { mutableStateOf(false) }
    var contextMenuHasLists by remember { mutableStateOf(false) }
    val listPicker by viewModel.listPicker.collectAsStateWithLifecycle()
    // The list picker opens from the context menu and blocks Home the same way.
    val homeOverlayOpen = showContextMenu || listPicker != null

    val focusedCategory = displayCategories.getOrNull(focusState.currentRowIndex)
    val focusedHomeItem = focusedCategory?.items?.getOrNull(focusState.currentItemIndex)
    // The classic hero describes the focused card: a card of the "Based on what you've watched"
    // row also says which watched title put it there.
    val heroBecauseWatched = focusedHomeItem
        ?.takeIf { focusedCategory?.id == HOME_BASED_ON_WATCHED_ROW_ID && displayHeroItem.isSameHomeHero(it) }
        ?.let { basedOnWatchedRow.because[it.mediaType to it.id] }
    // Reserve space before metadata arrives, keeping the rail still while a trailer loads.
    val reserveTrailerSpace = !isMobile && uiState.trailerAutoPlay && uiState.trailerInCards &&
        focusedCategory?.id != "continue_watching" && focusedHomeItem != null &&
        !viewModel.isIptvItem(focusedHomeItem) && !viewModel.isCollectionItem(focusedHomeItem) &&
        !viewModel.isSportsHomeItem(focusedHomeItem)
    val focusedHomeTrailerKey = uiState.heroTrailerKey.takeIf {
        !isMobile && uiState.trailerAutoPlay && !homeOverlayOpen && !focusState.isSidebarFocused &&
            !focusState.isHeroFocused && !resetWhileIdle &&
            focusedCategory?.id != "continue_watching" && focusedHomeItem != null &&
            uiState.heroItem.isSameHomeHero(focusedHomeItem) && displayHeroItem.isSameHomeHero(focusedHomeItem) &&
            !viewModel.isIptvItem(focusedHomeItem) && !viewModel.isCollectionItem(focusedHomeItem) &&
            !viewModel.isSportsHomeItem(focusedHomeItem)
    }

    // The billboard's trailer starts on Menu, or by itself (trailer autoplay on) once focus has
    // rested on a title slide for a while: browsing slides or stepping down to the rows never
    // starts a video that would be torn down a moment later.
    val billboardRests = netflixBillboard && uiState.trailerAutoPlay && focusState.isHeroFocused &&
        !focusState.isSidebarFocused && !homeOverlayOpen && !resetWhileIdle && billboardItem != null
    LaunchedEffect(billboardRests, billboardKey) {
        if (!billboardRests || focusState.billboardTrailerRequested) return@LaunchedEffect
        delay(BILLBOARD_TRAILER_REST_MS)
        focusState.billboardTrailerRequested = true
    }
    LaunchedEffect(focusState.billboardTrailerRequested, billboardKey) {
        if (focusState.billboardTrailerRequested) billboardItem?.let { viewModel.requestHeroTrailerNow(it) }
    }
    val billboardTrailerKey = uiState.heroTrailerKey.takeIf {
        // Only while the billboard itself has focus: the top bar above it stops the trailer.
        netflixBillboard && focusState.billboardTrailerRequested && !homeOverlayOpen && focusState.isHeroFocused &&
            !focusState.isSidebarFocused && !resetWhileIdle && billboardItem != null &&
            uiState.heroItem.isSameHomeHero(billboardItem)
    }

    BackHandler(enabled = showContextMenu) {
        showContextMenu = false
        contextMenuIsContinueWatching = false
    }

    // Preload artwork for the focused row and the next rows soon after DPAD settles.
    LaunchedEffect(allowHomeBackgroundWork) {
        if (!allowHomeBackgroundWork) return@LaunchedEffect
        val rowPreloadIdleMs = 320L
        snapshotFlow {
            Triple(
                focusState.currentRowIndex,
                focusState.currentItemIndex,
                focusState.lastNavEventTime
            )
        }
            .distinctUntilChanged()
            .collectLatest { (rowIndex, itemIndex, navEventTime) ->
                val idleForMs = if (navEventTime > 0L) {
                    SystemClock.elapsedRealtime() - navEventTime
                } else {
                    rowPreloadIdleMs
                }
                if (idleForMs < rowPreloadIdleMs) {
                    delay(rowPreloadIdleMs - idleForMs)
                }
                if (focusState.currentRowIndex != rowIndex) return@collectLatest
                if (focusState.currentItemIndex != itemIndex) return@collectLatest
                val visibleRows = latestDisplayCategories
                viewModel.onFocusChanged(rowIndex, itemIndex, shouldPrefetch = true, visibleCategory = visibleRows.getOrNull(rowIndex))
                for (index in rowIndex..rowIndex + 2) {
                    val category = visibleRows.getOrNull(index) ?: continue
                    viewModel.preloadLogosForCategory(index, prioritizeVisible = index == rowIndex, visibleCategory = category)
                }
            }
    }

    // Update hero based on focused item with adaptive idle delay to avoid heavy churn while scrolling
    LaunchedEffect(allowHomeBackgroundWork) {
        if (!allowHomeBackgroundWork) return@LaunchedEffect
        snapshotFlow {
            val focusedItem = latestDisplayCategories
                .getOrNull(focusState.currentRowIndex)
                ?.let { homeHeroItemAt(it, focusState.currentItemIndex) }
            HomeFocusedHeroSnapshot(
                heroFocused = focusState.isHeroFocused,
                rowIndex = focusState.currentRowIndex,
                itemIndex = focusState.currentItemIndex,
                // Include the exact focused item key so async row updates, especially
                // Continue Watching reloads, cannot leave the hero bound to an old
                // first-row fallback while the visual focus is on another card.
                focusedItemKey = focusedItem?.let { homeRowItemKey(it) }.orEmpty(),
                // Reconcile focus when the visible rows themselves change.
                heroItemKey = latestDisplayHeroItem?.let { homeRowItemKey(it) }.orEmpty()
            )
        }
            .distinctUntilChanged()
            .collectLatest { focusSnapshot ->
                val categoriesSnapshot = latestDisplayCategories
                // Also while the top bar has focus: the rows below it already stand on this card, and
                // Down returns to it without changing the snapshot, so a skipped update never came back.
                if (categoriesSnapshot.isEmpty() || focusSnapshot.heroFocused) return@collectLatest
                if (focusSnapshot.focusedItemKey.isBlank()) return@collectLatest
                if (focusSnapshot.focusedItemKey == focusSnapshot.heroItemKey) return@collectLatest
                categoriesSnapshot.getOrNull(focusSnapshot.rowIndex)
                    ?.let { homeHeroItemAt(it, focusSnapshot.itemIndex) }
                    ?: return@collectLatest

                val now = SystemClock.elapsedRealtime()
                val isFastScrolling = now - focusState.lastNavEventTime < fastScrollThresholdMs
                if (isFastScrolling) {
                    delay(360L)
                    if (
                        focusState.currentRowIndex != focusSnapshot.rowIndex ||
                        focusState.currentItemIndex != focusSnapshot.itemIndex ||
                        focusState.isHeroFocused
                    ) {
                        return@collectLatest
                    }
                }
                val latestFocusedItem = latestDisplayCategories
                    .getOrNull(focusSnapshot.rowIndex)
                    ?.let { homeHeroItemAt(it, focusSnapshot.itemIndex) }
                    ?: return@collectLatest
                if (homeRowItemKey(latestFocusedItem) != focusSnapshot.focusedItemKey) {
                    return@collectLatest
                }
                viewModel.onFocusChanged(
                    focusSnapshot.rowIndex, focusSnapshot.itemIndex, shouldPrefetch = true,
                    visibleCategory = latestDisplayCategories.getOrNull(focusSnapshot.rowIndex)
                )
                viewModel.updateHeroItem(latestFocusedItem)
            }
    }

    // Infinite row pagination: keep initial Home fast, then append as user reaches row end.
    LaunchedEffect(allowHomeBackgroundWork) {
        if (!allowHomeBackgroundWork) return@LaunchedEffect
        snapshotFlow {
            Triple(
                focusState.currentRowIndex,
                focusState.currentItemIndex,
                focusState.isSidebarFocused
            )
        }
            .distinctUntilChanged()
            .collectLatest { (rowIndex, itemIndex, sidebarFocused) ->
                if (sidebarFocused) return@collectLatest
                val category = latestDisplayCategories.getOrNull(rowIndex) ?: return@collectLatest
                viewModel.maybeLoadNextPageForCategory(category.id, itemIndex)
            }
    }

    LaunchedEffect(showContextMenu, contextMenuItem) {
        if (showContextMenu) {
            val item = contextMenuItem
            contextMenuIsInWatchlist = if (item != null) {
                viewModel.isInWatchlist(item)
            } else {
                false
            }
        } else {
            contextMenuIsInWatchlist = false
        }
    }
    LaunchedEffect(showContextMenu, contextMenuItem) {
        val item = contextMenuItem
        contextMenuHasLists = showContextMenu && item != null && item.id > 0 &&
            !viewModel.isSportsHomeItem(item) && !viewModel.isIptvItem(item) &&
            !viewModel.isCollectionItem(item) && viewModel.hasPersonalLists()
    }

    // ── IPTV + service-collection hero player state ──
    val isHeroIptv = displayHeroItem != null && viewModel.isIptvItem(displayHeroItem)
    val iptvChannelsVersion by viewModel.iptvChannelsVersion.collectAsStateWithLifecycle()
    val isHeroCollection = displayHeroItem != null && viewModel.isCollectionItem(displayHeroItem)
    // Track service-collection "played once" — after the video ends we stop
    // re-spawning the player until the user focuses a *different* service.
    // Keyed on the focused collection id so re-entering the card after
    // moving elsewhere replays it.
    var collectionVideoFinishedId by remember { mutableStateOf<Int?>(null) }
    val heroVideoAllowed = true
    // Leaving the app (Home button / minimize) stops the activity but keeps this
    // composition alive, so the hero preview has to follow the lifecycle or its
    // audio keeps playing in the background.
    val homeLifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val isHomeStarted = homeLifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val serviceHeroVideoUrl = displayHeroItem
        ?.takeIf { heroVideoAllowed && isHeroCollection && collectionVideoFinishedId != it.id }
        ?.let { viewModel.getCollectionHeroVideoUrl(it) }
    var heroIptvPreviewGate by remember { mutableStateOf<HomeIptvPreviewGate?>(null) }
    LaunchedEffect(displayHeroItem?.id, isHeroIptv, iptvChannelsVersion, isHomeStarted, uiState.channelPreviewsOnHome) {
        heroIptvPreviewGate = displayHeroItem?.takeIf { isHeroIptv }?.let { viewModel.iptvPreviewGate(it.id) }
    }
    val heroVideoUrl = when {
        netflixHome && focusState.isHeroFocused -> null
        !isMobile && !focusState.userHasNavigated -> null
        !heroVideoAllowed -> null
        !isHomeStarted -> null
        resetWhileIdle -> null
        // Service collection MP4s should start as soon as the card becomes the hero.
        // Keep the idle gate for heavier IPTV/live playback, but do not delay MP4 previews.
        serviceHeroVideoUrl != null -> serviceHeroVideoUrl
        suppressHeroVideoPlayback -> null
        // The gate's effect keys on the channels version, so this re-evaluates once resolveIptvChannels() finds the channel.
        isHeroIptv -> homeIptvPreviewUrl(
            homeIptvPreviewItemId(isMobile, displayHeroItem, focusedHomeItem), heroIptvPreviewGate, viewModel::getIptvStreamUrl
        )
        else -> null
    }
    // A focused channel card whose channel isn't known yet: look it up now rather than
    // waiting for the home load to rebuild its row.
    LaunchedEffect(displayHeroItem?.id, isHeroIptv) {
        val item = displayHeroItem?.takeIf { isHeroIptv } ?: return@LaunchedEffect
        if (viewModel.getIptvStreamUrl(item.id) == null) viewModel.resolveIptvChannels(listOf(item))
    }
    LaunchedEffect(displayHeroItem?.id, isHeroIptv, iptvChannelsVersion, uiState.channelPreviewsOnHome) {
        val item = displayHeroItem?.takeIf { isHeroIptv && isHomeStarted && uiState.channelPreviewsOnHome } ?: return@LaunchedEffect
        delay(HOME_ADDON_PREFETCH_DWELL_MS)
        viewModel.prefetchAddonPreviews(item.id)
    }

    var isTrailerPlaying by remember { mutableStateOf(false) }
    var trailerSuppressed by remember { mutableStateOf(false) }
    LaunchedEffect(displayHeroItem?.id) { trailerSuppressed = false }
    val heroRowIsContinueWatching = latestDisplayCategories
        .getOrNull(focusState.currentRowIndex)?.id == "continue_watching"
    // Vertical (poster) rows have no in-card trailer, so the hero plays it for them.
    val heroRowIsPoster = latestDisplayCategories
        .getOrNull(focusState.currentRowIndex)?.isPortrait(usePosterCards) == true

    var heroPlaybackHandles by remember { mutableStateOf<HomeHeroPlaybackHandles?>(null) }
    var preparedHeroVideoUrl by remember { mutableStateOf<String?>(null) }
    var preparedHeroStopsOnLeave by remember { mutableStateOf(false) }
    var heroPictureChannelId by remember { mutableStateOf<String?>(null) }
    val homeIptvPreview = remember { HomeIptvPreviewSessions(checkAccount = viewModel::iptvAccountUsage) }
    val heroExoPlayer = heroPlaybackHandles?.player
    DisposableEffect(Unit) {
        onDispose {
            heroPlaybackHandles?.player?.release()
            homeIptvPreview.close()
            heroPlaybackHandles = null
            preparedHeroVideoUrl = null
        }
    }

    // Fully release the stream while backgrounded: a paused live channel would be
    // behind the live window on return, so it gets re-prepared fresh instead.
    LaunchedEffect(isHomeStarted) {
        if (!isHomeStarted) {
            heroPlaybackHandles?.player?.let { player ->
                player.playWhenReady = false
                player.stop()
                player.clearMediaItems()
            }
            homeIptvPreview.close()
            preparedHeroVideoUrl = null
        }
    }

    // Service-collection video lifecycle: play once on focus, with sound,
    // then mark the card "played" so subsequent focus returns fall back to
    // the stock image. IPTV live streams bypass this (they loop naturally).
    // On TV the video sits on a SurfaceView, which ignores layer alpha. There the video
    // fades in by fading out a cover of the still image above it, only once the first frame
    // is on screen, so the still never jumps to video or to a black buffering frame.
    var heroFrameReady by remember { mutableStateOf(false) }
    val focusedCollectionId = displayHeroItem?.id?.takeIf { isHeroCollection }
    val latestFocusedCollectionId by rememberUpdatedState(focusedCollectionId)
    val heroVideoAlpha by animateFloatAsState(
        targetValue = if (heroVideoUrl != null && (isMobile || heroFrameReady)) 1f else 0f,
        animationSpec = if (isMobile) {
            tween(durationMillis = 420)
        } else if (heroVideoUrl != null) {
            Motion.move(HERO_VIDEO_FADE_IN_MS)
        } else {
            Motion.exit(HERO_VIDEO_FADE_OUT_MS)
        },
        label = "home-hero-video-alpha"
    )
    val heroSurfaceAlpha = if (isMobile) heroVideoAlpha else 1f
    DisposableEffect(heroExoPlayer) {
        val player = heroExoPlayer ?: return@DisposableEffect onDispose { }
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == androidx.media3.common.Player.STATE_ENDED) {
                    latestFocusedCollectionId?.let { collectionVideoFinishedId = it }
                }
            }
            override fun onRenderedFirstFrame() {
                heroFrameReady = true
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(heroVideoUrl) {
        if (heroVideoUrl != null && heroPlaybackHandles == null) {
            heroPlaybackHandles = createHomeHeroPlaybackHandles(context)
        }
        val player = heroPlaybackHandles?.player
        if (heroVideoUrl != null) {
            val handles = heroPlaybackHandles ?: return@LaunchedEffect
            if (preparedHeroVideoUrl != heroVideoUrl) {
                heroFrameReady = false
                val heroIptvItem = displayHeroItem?.takeIf { isHeroIptv }
                val iptvSession: com.arflix.tv.network.IptvStreamSession?
                if (heroIptvItem != null) {
                    // The admission may stop the player, so nothing counts as prepared until the new source is.
                    preparedHeroVideoUrl = null
                    val admission = homeIptvPreview.admit(player) { viewModel.iptvPreviewPolicy(heroIptvItem.id) }
                    if (admission == null) {
                        heroIptvPreviewGate = heroIptvPreviewGate.refused(heroIptvItem.id)
                        return@LaunchedEffect
                    }
                    iptvSession = admission.session
                } else {
                    homeIptvPreview.close()
                    iptvSession = null
                }
                val (iptvTarget, subtitleDefault) = try {
                    // Channel previews probe through the admitted session and follow the profile subtitle setting.
                    val target = heroIptvItem?.let { viewModel.resolveIptvPreviewTarget(it.id, iptvSession) }
                    val subtitles = if (isHeroIptv) viewModel.previewSubtitleDefault() else null
                    target to subtitles
                } catch (error: Throwable) {
                    iptvSession?.close()
                    throw error
                }
                if (iptvSession?.isClosed == true) {
                    heroIptvItem?.let { heroIptvPreviewGate = heroIptvPreviewGate.refused(it.id) }
                    return@LaunchedEffect
                }
                // Without a stream from its add-on there is nothing to play: the address is only a marker.
                if (heroIptvItem != null && iptvTarget == null && AddonLiveChannels.parseStreamMarker(heroVideoUrl) != null) {
                    heroIptvPreviewGate = heroIptvPreviewGate.refused(heroIptvItem.id)
                    return@LaunchedEffect
                }
                val pictureChannelId = heroIptvItem?.let { viewModel.iptvPictureChannelId(it.id) }
                player?.stop()
                player?.clearMediaItems()
                player?.let { p ->
                    p.trackSelectionParameters = subtitleDefault
                        ?.let { p.trackSelectionParameters.withLiveSubtitleDefault(it) }
                        ?: androidx.media3.common.TrackSelectionParameters.Builder(context).build()
                }
                val useHls = homeHeroUsesHls(heroVideoUrl, iptvTarget?.isHls == true)
                val mi = androidx.media3.common.MediaItem.Builder()
                    .setUri(iptvTarget?.url ?: heroVideoUrl)
                    .setMediaId(pictureChannelId.orEmpty())
                    .apply { if (!useHls) iptvTarget?.mimeType?.let { setMimeType(it) } }
                    .setLiveConfiguration(
                        androidx.media3.common.MediaItem.LiveConfiguration.Builder()
                            .setMinPlaybackSpeed(1.0f).setMaxPlaybackSpeed(1.0f)
                            .setTargetOffsetMs(4_000).build()
                    ).build()
                if (heroIptvItem != null) {
                    val headers = homeIptvPreviewHeaders(handles.userAgent, viewModel.getIptvRequestHeaders(heroIptvItem.id))
                    player?.setMediaSource(homeIptvPreviewSource(context, handles.iptvClient, headers, iptvSession, mi, useHls))
                } else if (useHls) {
                    player?.setMediaSource(handles.hlsFactory.createMediaSource(mi))
                } else {
                    player?.setMediaItem(mi)
                }
                player?.prepare()
                heroPictureChannelId = pictureChannelId
                preparedHeroVideoUrl = heroVideoUrl
                preparedHeroStopsOnLeave = homeHeroStopsOnLeave(isHeroIptv, heroIptvPreviewGate)
            }
            // Service videos play once with sound and stop; IPTV live streams
            // naturally don't loop (they're live) so REPEAT_MODE_OFF is safe
            // for both paths.
            player?.repeatMode = androidx.media3.common.Player.REPEAT_MODE_OFF
            player?.volume = 1f
            player?.playWhenReady = true
        } else {
            if (homeIptvPreview.leave(player, preparedHeroStopsOnLeave)) {
                preparedHeroVideoUrl = null
                preparedHeroStopsOnLeave = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
      ) {
        val currentBackdrop = displayHeroItem?.let { item ->
            if (viewModel.isCollectionItem(item)) {
                viewModel.getCollectionHeroImageUrl(item) ?: item.image
            } else {
                item.backdrop ?: item.image
            }
        }
        var settledBackdrop by remember { mutableStateOf<String?>(null) }
        val latestCurrentBackdrop by rememberUpdatedState(currentBackdrop)
        LaunchedEffect(currentBackdrop, isMobile) {
            if (isMobile) {
                settledBackdrop = currentBackdrop
                return@LaunchedEffect
            }
            if (currentBackdrop.isNullOrBlank() || settledBackdrop == null) {
                settledBackdrop = currentBackdrop
                return@LaunchedEffect
            }
            if (currentBackdrop == settledBackdrop) return@LaunchedEffect

            val elapsedSinceNav = SystemClock.elapsedRealtime() - focusState.lastNavEventTime
            val settleDelayMs = (BACKDROP_SETTLE_MS - elapsedSinceNav).coerceAtLeast(0L)
            if (settleDelayMs > 0L) {
                delay(settleDelayMs)
            }
            if (latestCurrentBackdrop == currentBackdrop) {
                settledBackdrop = currentBackdrop
            }
        }
        // On mobile, the hero backdrop is rendered inline inside MobileHomeRowsLayer — skip the fixed backdrop.
        // On TV, fill the entire screen with the backdrop.
        if (!isMobile && (!netflixHome || cinematicHome)) {
            val backdropModifier = Modifier.fillMaxSize()
            Box(modifier = backdropModifier) {
                if (!showCinematicHomeLayer || settledBackdrop == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                brush = backdropGradient
                            )
                    )
                }

                if (showCinematicHomeLayer && settledBackdrop != null) {
                    HomeBackdropCrossfade(
                        backdropUrl = settledBackdrop,
                        backdropSize = backdropSize,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // On the card Home a channel previews inside its open card, not behind the rows.
                val heroSurfaceMounted = heroExoPlayer != null && (heroVideoUrl != null || heroVideoAlpha > 0.01f) &&
                    !(cinematicHome && isHeroIptv)
                if (heroSurfaceMounted && heroExoPlayer != null) {
                    HomeHeroVideoSurface(
                        player = heroExoPlayer,
                        pictureChannelId = heroPictureChannelId.takeIf { isHeroIptv },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = heroSurfaceAlpha }
                    )
                }
                if (heroSurfaceMounted && !isMobile && heroVideoAlpha < 0.995f) {
                    // The same still as underneath, so the video crossfades in and out of it.
                    HomeBackdropCrossfade(
                        backdropUrl = settledBackdrop,
                        backdropSize = backdropSize,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
                                alpha = 1f - heroVideoAlpha
                            }
                    )
                }

                // YouTube trailer auto-play — on TV, trailer plays inside the focused card instead
                if (!cinematicHome && (isMobile || !uiState.trailerInCards || heroRowIsPoster) && !resetWhileIdle && heroVideoUrl == null && uiState.trailerAutoPlay && uiState.heroTrailerKey != null && !trailerSuppressed && !heroRowIsContinueWatching) {
                    TrailerPlayer(
                        youtubeKey = uiState.heroTrailerKey!!,
                        delayMs = uiState.trailerDelaySeconds * 1000L,
                        volume = if (uiState.trailerSoundEnabled) 1f else 0f,
                        onPlayingChanged = { playing -> isTrailerPlaying = playing },
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // === SCRIM SYSTEM ===
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // Cache only the static scrims. Caching the images together
                        // with them rerendered all gradients on every crossfade frame.
                        .graphicsLayer {
                            compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                        }
                        .drawWithCache {
                            val width = size.width
                            val height = size.height
                            // Darkens the side the hero text is on: the start edge, which is
                            // the right one in right-to-left languages.
                            val isRtl = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl
                            val leftScrim = Brush.horizontalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.95f),
                                    0.14f to Color.Black.copy(alpha = 0.90f),
                                    0.26f to Color.Black.copy(alpha = 0.80f),
                                    0.38f to Color.Black.copy(alpha = 0.62f),
                                    0.50f to Color.Black.copy(alpha = 0.38f),
                                    0.60f to Color.Black.copy(alpha = 0.18f),
                                    0.70f to Color.Black.copy(alpha = 0.05f),
                                    0.76f to Color.Transparent,
                                    1.0f to Color.Transparent
                                ),
                                startX = if (isRtl) width else 0f,
                                endX = if (isRtl) 0f else width
                            )
                            val topScrim = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    // Barely there: the menu brings its own shade and takes it along
                                    // when it leaves. The hero text has the scrim at its side.
                                    0.0f to Color.Black.copy(alpha = 0.12f),
                                    0.14f to Color.Black.copy(alpha = 0.10f),
                                    0.30f to Color.Black.copy(alpha = 0.03f),
                                    0.36f to Color.Transparent,
                                    1.0f to Color.Transparent
                                ),
                                startY = 0f,
                                endY = height
                            )
                            val bottomScrim = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.85f to Color.Transparent,
                                    0.92f to Color.Black.copy(alpha = 0.5f),
                                    1.0f to Color.Black.copy(alpha = 0.85f)
                                ),
                                startY = 0f,
                                endY = height
                            )
                            // The card Home's rows sit on the backdrop's lower half: darken it.
                            val rowsScrim = if (cinematicHome) Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Black.copy(alpha = 0.10f),
                                    0.30f to Color.Black.copy(alpha = 0.16f),
                                    0.46f to Color.Black.copy(alpha = 0.52f),
                                    0.62f to Color.Black.copy(alpha = 0.86f),
                                    1.0f to Color.Black.copy(alpha = 0.96f)
                                ),
                                startY = 0f,
                                endY = height
                            ) else null
                            onDrawBehind {
                                rowsScrim?.let { drawRect(brush = it) }
                                drawRect(
                                    brush = leftScrim,
                                    topLeft = Offset(if (isRtl) width * 0.24f else 0f, 0f),
                                    size = Size(width * 0.76f, height)
                                )
                                drawRect(
                                    brush = topScrim,
                                    size = Size(width, height * 0.36f)
                                )
                                drawRect(
                                    brush = bottomScrim,
                                    topLeft = Offset(0f, height * 0.84f),
                                    size = Size(width, height * 0.16f)
                                )
                            }
                        }
                )
            }
        } // end if (!isMobile) backdrop

        // Netflix mode has no backdrop, but a focused service card still previews behind
        // the rows, as on the classic Home. Channels preview inside their expanded card.
        val netflixHeroVideoMounted = netflixHome && !cinematicHome && !isHeroIptv && heroExoPlayer != null &&
            (heroVideoUrl != null || heroVideoAlpha > 0.01f)
        if (netflixHeroVideoMounted && heroExoPlayer != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = heroSurfaceAlpha }
            ) {
                HomeHeroVideoSurface(player = heroExoPlayer, modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.75f),
                                0.35f to Color.Black.copy(alpha = 0.35f),
                                0.7f to Color.Black.copy(alpha = 0.55f),
                                1f to Color.Black.copy(alpha = 0.9f)
                            )
                        )
                )
            }
            if (!isMobile && heroVideoAlpha < 0.995f) {
                // Page background over the video until its first frame, then fades away.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - heroVideoAlpha }
                        .background(appBackgroundDark())
                )
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalBasedOnWatchedBecause provides basedOnWatchedRow.because,
            com.arflix.tv.ui.skin.LocalFocusedCardPosition provides focusedCardPosition
        ) {
        val colorItem = if (focusState.isHeroFocused) billboardItem else focusedHomeItem
        HomeTitleLight(
            item = colorItem,
            logoUrl = colorItem?.let { cardLogoUrls["${it.mediaType}_${it.id}"] },
            enabled = !isMobile,
            showLight = heroVideoUrl == null && !isTrailerPlaying
        ) {
        HomeInputLayer(
            categories = displayCategories,
            cardLogoUrls = cardLogoUrls,
            cardImdbRatings = cardImdbRatings,
            heroTextlessArt = heroTextlessArt,
            onPreloadHeroImdbRatings = viewModel::preloadImdbRatingsForHeroItems,
            focusState = focusState,
            limitRowsDuringStartup = limitRowsDuringStartup,
            suppressSelectUntilMs = suppressSelectUntilMs,
            contentStartPadding = contentStartPadding,
            fastScrollThresholdMs = fastScrollThresholdMs,
            usePosterCards = usePosterCards,
            isContextMenuOpen = homeOverlayOpen,
            trailerIsPlaying = isTrailerPlaying,
            onTrailerStop = { trailerSuppressed = true },
            isMobile = isMobile,
            heroItem = displayHeroItem,
            heroOverviewOverride = displayHeroOverview,
            onPlay = {
                displayHeroItem?.let { item ->
                    if (viewModel.isSportsHomeItem(item)) {
                        openSportsHomeItem(item)
                    } else if (viewModel.isIptvItem(item)) {
                        onNavigateToTv(viewModel.getIptvChannelId(item), null)
                    } else if (viewModel.isCollectionItem(item)) {
                        onNavigateToCollection(item.status?.removePrefix("collection:").orEmpty())
                    } else {
                        navigateToDetailsWithCache(item.mediaType, item.id, item.nextEpisode?.seasonNumber, item.nextEpisode?.episodeNumber, true)
                    }
                }
            },
            onDetails = {
                displayHeroItem?.let { item ->
                    if (viewModel.isSportsHomeItem(item)) {
                        openSportsHomeItem(item)
                    } else if (viewModel.isIptvItem(item)) {
                        onNavigateToTv(viewModel.getIptvChannelId(item), null)
                    } else if (viewModel.isCollectionItem(item)) {
                        onNavigateToCollection(item.status?.removePrefix("collection:").orEmpty())
                    } else {
                        navigateToDetailsWithCache(item.mediaType, item.id, null, null, false)
                    }
                }
            },
            currentProfile = currentProfile,
            profileCount = profileCount,
            clockFormat = uiState.clockFormat,
            syncStatus = uiState.syncStatus,
            hasUpdateBadge = uiState.hasUpdateBadge,
            categoryHasMoreMap = uiState.categoryHasMoreMap,
            smoothScrolling = uiState.smoothScrolling,
            isSlowLoading = uiState.isMobileSlowLoading,
            onRetry = { viewModel.retryMobileHomeLoading() },
            onLoadMoreCategory = { viewModel.loadNextHomeRowPage(it) },
            onItemFocusedPrefetch = {},
            onMobileCategoryVisiblePosition = { categoryId, lastVisibleItemIndex ->
                viewModel.onMobileCategoryVisiblePosition(categoryId, lastVisibleItemIndex)
            },
            onNavigateToDetails = { type, id, s, ep -> navigateToDetailsWithCache(type, id, s, ep, false) },
            onNavigateToCollection = onNavigateToCollection,
            onNavigateToCategory = onNavigateToCategory,
            onNavigateToSearch = onNavigateToSearch,
            onNavigateToWatchlist = onNavigateToWatchlist,
            onNavigateToTv = onNavigateToTv,
            isSportsHomeItem = { item -> viewModel.isSportsHomeItem(item) },
            onSportsHomeItemClick = openSportsHomeItem,
            onNavigateToSettings = onNavigateToSettings,
            onSwitchProfile = onSwitchProfile,
            onExitApp = onExitApp,
            featuredTrailerKey = if (uiState.trailerInCards) focusedHomeTrailerKey else null,
            netflix = if (netflixHome) {
                val billboard = billboardItem?.let { item ->
                    uiState.heroItem?.takeIf { it.isSameHomeHero(item) } ?: item
                }
                NetflixHomeContent(
                    billboardItem = billboard,
                    billboardLogoUrl = billboard?.let { item ->
                        uiState.heroLogoUrl?.takeIf { uiState.heroItem.isSameHomeHero(item) }
                            ?: cardLogoUrls["${item.mediaType}_${item.id}"]
                    },
                    billboardTrailerKey = billboardTrailerKey,
                    featuredItem = uiState.heroItem,
                    cardTrailerKey = focusedHomeTrailerKey,
                    cardTrailerDelayMs = uiState.trailerDelaySeconds * 1000L,
                    trailerVolume = if (uiState.trailerSoundEnabled) 1f else 0f,
                    featuredOverview = displayHeroOverview,
                    channelPreviewPlayer = heroExoPlayer?.takeIf { isHeroIptv },
                    channelPreviewItem = displayHeroItem?.takeIf { isHeroIptv },
                    channelPreviewPictureId = heroPictureChannelId.takeIf { isHeroIptv },
                    billboardHidden = billboardHidden || cinematicHome,
                    billboardSlides = billboardSlides,
                    billboardSlideIndex = billboardSlideIndex,
                    clockFormat = uiState.clockFormat,
                    cinematic = if (cinematicHome) CinematicHeroContent(
                        item = displayHeroItem,
                        logoUrl = displayHeroLogo,
                        overview = displayHeroOverview
                    ) else null
                )
            } else null,
            onBillboardOpen = { item, play ->
                navigateToDetailsWithCache(
                    item.mediaType, item.id,
                    item.nextEpisode?.seasonNumber.takeIf { play },
                    item.nextEpisode?.episodeNumber.takeIf { play },
                    play
                )
            },
            onBillboardSlideOpen = { slide ->
                slide.game?.let { game ->
                    // Live TV plays the game on a channel a reminder found, else opens Sports on it.
                    billboardFeedViewModel.sportsPreferences.requestSwitch(game.switchRequest())
                    onNavigateToTv(null, null)
                }
                slide.article?.let { article ->
                    com.arflix.tv.ui.components.NewsNavigation.pendingArticle = article
                    com.arflix.tv.ui.components.NewsNavigation.open()
                }
            },
            reserveTrailerSpace = reserveTrailerSpace,
            featuredTrailerDelayMs = uiState.trailerDelaySeconds * 1000L,
            featuredTrailerVolume = if (uiState.trailerSoundEnabled) 1f else 0f,
            onOpenContextMenu = { item, isContinue ->
                contextMenuItem = item
                contextMenuIsContinueWatching = isContinue
                showContextMenu = true
            }
        )
        }
        }
        } // end trailer-dim wrapper

        if (showCinematicHomeLayer && !netflixHome) {
            Box(modifier = Modifier.fillMaxSize()) {
            CompositionLocalProvider(LocalHeroBecauseWatched provides heroBecauseWatched) {
            HomeHeroLayer(
                heroItem = displayHeroItem,
                heroLogoUrl = displayHeroLogo,
                heroOverviewOverride = displayHeroOverview,
                contentStartPadding = contentStartPadding,
                isMobile = isMobile,
                showBudget = uiState.showBudget,
                compactForTrailer = reserveTrailerSpace,
                onNavigateToDetails = { type, id, s, ep -> navigateToDetailsWithCache(type, id, s, ep, false) },
                onNavigateToTv = { channelId, streamUrl -> onNavigateToTv(channelId, streamUrl) },
                isIptvItem = { item -> viewModel.isIptvItem(item) },
                getIptvChannelId = { item -> viewModel.getIptvChannelId(item) }
            )
            }
            } // end trailer-dim wrapper
        }

        // Error state - show message when loading failed and no content
        if (!uiState.isLoading && displayCategories.isEmpty() && uiState.error != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(appBackgroundDark()),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.no_results),
                        style = ArflixTypography.sectionTitle,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = uiState.error ?: stringResource(R.string.home_please_check_connection),
                        style = ArflixTypography.body,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    androidx.tv.material3.Button(
                        onClick = { viewModel.refresh() }
                    ) {
                        Text(stringResource(R.string.retry))
                    }
                }
            }
        }

        // Context menu
        contextMenuItem?.let { item ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(120f)
            ) {
                MediaContextMenu(
                    isVisible = showContextMenu,
                    title = item.title,
                    item = item,
                    logoUrl = cardLogoUrls["${item.mediaType}_${item.id}"],
                    cardBounds = { if (focusState.isHeroFocused) null else focusedCardPosition.bounds },
                    isInWatchlist = contextMenuIsInWatchlist,
                    isWatched = item.isWatched,
                    isContinueWatching = contextMenuIsContinueWatching,
                    onPlay = {
                        if (viewModel.isSportsHomeItem(item)) {
                            openSportsHomeItem(item)
                        } else if (viewModel.isIptvItem(item)) {
                            onNavigateToTv(viewModel.getIptvChannelId(item), null)
                        } else {
                            navigateToDetailsWithCache(item.mediaType, item.id, item.nextEpisode?.seasonNumber, item.nextEpisode?.episodeNumber, true)
                        }
                    },
                    onViewDetails = {
                        if (viewModel.isSportsHomeItem(item)) {
                            openSportsHomeItem(item)
                        } else if (viewModel.isIptvItem(item)) {
                            onNavigateToTv(viewModel.getIptvChannelId(item), null)
                        } else {
                            navigateToDetailsWithCache(item.mediaType, item.id, item.nextEpisode?.seasonNumber, item.nextEpisode?.episodeNumber, false)
                        }
                    },
                    onToggleWatchlist = {
                        viewModel.toggleWatchlist(item)
                    },
                    onToggleWatched = {
                        viewModel.toggleWatched(item)
                    },
                    onRemoveFromContinueWatching = if (contextMenuIsContinueWatching) {
                        { viewModel.removeFromContinueWatching(item) }
                    } else null,
                    onAddToList = if (contextMenuHasLists) {
                        { viewModel.openListPicker(item) }
                    } else null,
                    onDismiss = {
                        // The item stays, so the menu can fade out with its content.
                        showContextMenu = false
                    }
                )
            }
        }


        listPicker?.let { picker ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(121f)
            ) {
                ListPickerMenu(
                    title = picker.item.title,
                    isLoading = picker.isLoading,
                    choices = picker.choices,
                    busyKeys = picker.busyKeys,
                    onToggle = viewModel::toggleListMembership,
                    onDismiss = viewModel::closeListPicker
                )
            }
        }


        val quietUpdateNotice by viewModel.quietUpdateNotice.collectAsStateWithLifecycle()
        HomeToastNotifications(
            toastMessage = uiState.toastMessage,
            toastType = uiState.toastType,
            quietUpdateNotice = quietUpdateNotice,
            onToastDismiss = viewModel::dismissToast,
            onQuietUpdateDismiss = viewModel::dismissQuietUpdateNotice,
            isReconnectNotice = uiState.toastMessage != null && uiState.toastMessage == uiState.reconnectNotice,
            onReconnect = if (isMobile) {
                {
                    viewModel.dismissToast()
                    onNavigateToTrackingSettings()
                }
            } else null
        )

        // Back from Android's "install unknown apps" screen: continue the update install.
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
            viewModel.continueInstallAfterPermission()
            onPauseOrDispose { }
        }

        // App Update Modal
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
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun HeroSection(
    item: MediaItem,
    logoUrl: String?,
    overviewOverride: String? = null,
    // Hide the Budget line on the hero metadata row when false. Plumbed from
    // HomeUiState.showBudget, which is loaded from the per-profile
    // `show_budget_on_home` DataStore key and defaults to true so existing
    // users see no behavior change. Issue #72.
    showBudget: Boolean = true,
    compactForTrailer: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val metadataLogoImageLoader = context.imageLoader
    val density = LocalDensity.current
    val logoSize = remember(density) {
        val widthPx = with(density) { 320.dp.roundToPx() }
        val heightPx = with(density) { 72.dp.roundToPx() }
        widthPx.coerceAtLeast(1) to heightPx.coerceAtLeast(1)
    }

    // === PREMIUM LAYERED TEXT SHADOWS ===
    // Multiple shadows create depth and ensure readability on any background
    val textShadowPrimary = Shadow(
        color = Color.Black.copy(alpha = 0.9f),
        offset = Offset(0f, 2f),
        blurRadius = 8f  // Soft spread shadow
    )
    val textShadowSecondary = Shadow(
        color = Color.Black.copy(alpha = 0.7f),
        offset = Offset(1f, 3f),
        blurRadius = 4f  // Medium shadow
    )
    // Use primary shadow for text (Compose only supports one shadow per text)
    // But the frosted pill provides additional protection
    val textShadow = textShadowPrimary
    val heroTextWidth = 420.dp
    val configuration = LocalConfiguration.current
    val isCompactHeight = configuration.screenHeightDp < 720
    val logoHeight = if (isCompactHeight) 64.dp else 72.dp

    Column(
        modifier = modifier
    ) {
        // Performance: Instant logo transition, no animation overhead
        key(logoUrl, item.id) {
            val currentLogoUrl = logoUrl
            val currentItem = item
            val showInCinema = remember(currentItem.releaseDate, currentItem.mediaType) {
                isInCinema(currentItem)
            }
            val inCinemaColor = Color(0xFF8AD5FF)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier.height(logoHeight),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (currentLogoUrl != null) {
                        val (logoWidthPx, logoHeightPx) = logoSize
                        val request = remember(currentLogoUrl, logoWidthPx, logoHeightPx) {
                            val cacheKey = "$currentLogoUrl|${logoWidthPx}x$logoHeightPx"
                            ImageRequest.Builder(context)
                                .data(currentLogoUrl)
                                .bitmapConfig(Bitmap.Config.ARGB_8888)
                                .allowRgb565(false)
                                .size(logoWidthPx, logoHeightPx)
                                .precision(Precision.INEXACT)
                                .allowHardware(true)
                                .memoryCacheKey(cacheKey)
                                .placeholderMemoryCacheKey(cacheKey)
                                .crossfade(false)
                                .build()
                        }
                        AsyncImage(
                            model = request,
                            contentDescription = currentItem.title,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            modifier = Modifier
                                .height(72.dp)
                                .width(320.dp)
                        )
                    } else {
                        // Fallback to title text
                        Text(
                            text = currentItem.title.uppercase(),
                            style = ArflixTypography.heroTitle.copy(
                                fontSize = 40.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 2.sp,
                                shadow = textShadow
                            ),
                            color = TextPrimary,
                            maxLines = 2
                        )
                    }
                }

                if (showInCinema) {
                    Box(
                        modifier = Modifier
                            .background(inCinemaColor, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.in_cinema),
                            style = ArflixTypography.caption.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.Black
                        )
                    }
                }
            }
        }

                Spacer(modifier = Modifier.height(4.dp))

        // Performance: Use key instead of AnimatedContent for faster transitions
        key(item.id) {
            val currentItem = item
            val isIptvHero = currentItem.status?.startsWith("iptv:") == true
            Column {
                if (isIptvHero) {
                    // IPTV hero: LIVE badge + channel group
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .background(AccentRed, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.live).uppercase(),
                                style = ArflixTypography.caption.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                ),
                                color = Color.White
                            )
                        }
                        if (currentItem.subtitle.isNotBlank()) {
                            Text(
                                text = currentItem.subtitle,
                                style = ArflixTypography.caption.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    shadow = textShadow
                                ),
                                color = Color.White
                            )
                        }
                    }
                } else {
                    // Get actual genre names from genre IDs (memoized to avoid list allocations per recomposition)
                    val genreText = remember(currentItem.id, currentItem.genreIds, context) {
                        context.genreNames(currentItem.mediaType, currentItem.genreIds).take(2).joinToString(" / ")
                    }
                    val displayDate = currentItem.releaseDate?.takeIf { it.isNotEmpty() } ?: currentItem.year
                    val hasDuration = currentItem.duration.isNotEmpty() && currentItem.duration != "0m"
                    val hasGenre = genreText.isNotEmpty()
                    val primaryNetworkLogo = currentItem.primaryNetworkLogo?.takeIf { it.isNotBlank() }
                    val budgetText = remember(currentItem.mediaType, currentItem.budget) {
                        val budgetValue = currentItem.budget
                        if (currentItem.mediaType == MediaType.MOVIE && budgetValue != null && budgetValue > 0L) {
                            formatBudgetCompact(budgetValue)
                        } else {
                            null
                        }
                    }
                    val rating = imdbRatingFor(currentItem)
                    val ratingValue = parseRatingValue(rating)
                    val hasRatingMetadata = ratingValue > 0f
                    val hasBudgetMetadata = showBudget && !budgetText.isNullOrBlank()
                    val hasSecondaryMetadata = primaryNetworkLogo != null ||
                        hasRatingMetadata ||
                        hasBudgetMetadata

                    Column(
                        modifier = Modifier.width(heroTextWidth),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (displayDate.isNotEmpty()) {
                                Text(
                                    text = displayDate,
                                    style = ArflixTypography.caption.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        shadow = textShadow
                                    ),
                                    color = Color.White,
                                    maxLines = 1
                                )

                                if (hasGenre || hasDuration) {
                                    Text(
                                        text = "|",
                                        style = ArflixTypography.caption.copy(
                                            fontSize = 13.sp,
                                            shadow = textShadow
                                        ),
                                        color = Color.White.copy(alpha = 0.6f)
                                    )
                                }
                            }

                            if (hasGenre) {
                                Text(
                                    text = genreText,
                                    style = ArflixTypography.caption.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        shadow = textShadow
                                    ),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }

                            if (hasDuration) {
                                if (hasGenre) {
                                    Text(
                                        text = "|",
                                        style = ArflixTypography.caption.copy(
                                            fontSize = 13.sp,
                                            shadow = textShadow
                                        ),
                                        color = Color.White.copy(alpha = 0.6f)
                                    )
                                }
                                Text(
                                    text = currentItem.duration,
                                    style = ArflixTypography.caption.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        shadow = textShadow
                                    ),
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }

                        if (hasSecondaryMetadata) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (primaryNetworkLogo != null) {
                                    val networkLogoRequest = remember(primaryNetworkLogo, context) {
                                        ImageRequest.Builder(context)
                                            .data(primaryNetworkLogo)
                                            .bitmapConfig(Bitmap.Config.ARGB_8888)
                                            .allowRgb565(false)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = networkLogoRequest,
                                        imageLoader = metadataLogoImageLoader,
                                        contentDescription = stringResource(R.string.home_cd_primary_provider),
                                        contentScale = ContentScale.Fit,
                                        alignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .height(16.dp)
                                            .width(52.dp)
                                    )

                                    if (hasRatingMetadata || hasBudgetMetadata) {
                                        Text(
                                            text = "|",
                                            style = ArflixTypography.caption.copy(
                                                fontSize = 12.sp,
                                                shadow = textShadow
                                            ),
                                            color = Color.White.copy(alpha = 0.58f)
                                        )
                                    }
                                }

                                if (hasRatingMetadata) {
                                    ImdbSvgRatingBadge(
                                        rating = rating,
                                        imageLoader = metadataLogoImageLoader,
                                        ratingFontSize = 13,
                                        logoWidth = 28.dp,
                                        logoHeight = 14.dp,
                                        textShadow = textShadow
                                    )

                                    if (hasBudgetMetadata) {
                                        Text(
                                            text = "|",
                                            style = ArflixTypography.caption.copy(
                                                fontSize = 12.sp,
                                                shadow = textShadow
                                            ),
                                            color = Color.White.copy(alpha = 0.58f)
                                        )
                                    }
                                }

                                if (hasBudgetMetadata) {
                                    Text(
                                        text = "${stringResource(R.string.budget)} $budgetText",
                                        style = ArflixTypography.caption.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            shadow = textShadow
                                        ),
                                        color = Color.White.copy(alpha = 0.74f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                val becauseWatched = LocalHeroBecauseWatched.current
                becauseWatched?.let { watched ->
                    BecauseWatchedLine(watched, fontSize = 14, shadow = textShadow, modifier = Modifier.width(heroTextWidth))
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Overview text (EPG data for IPTV, synopsis for movies/shows)
                val displayOverview = remember(overviewOverride, currentItem.overview, context) {
                    context.cleanOverviewText(overviewOverride ?: currentItem.overview)
                }

                Box(
                    modifier = Modifier
                        .width(heroTextWidth)
                ) {
                    Text(
                        text = displayOverview,
                        style = ArflixTypography.body.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal,
                            lineHeight = 19.sp,
                            shadow = textShadow
                        ),
                        color = Color.White,
                        // Larger text, one line fewer: the block keeps its old height. The line that says
                        // why a title is recommended takes the place of one more.
                        maxLines = (if (compactForTrailer || configuration.screenHeightDp < 450) 2 else 3) -
                            (if (becauseWatched != null) 1 else 0),
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private fun formatBudgetCompact(budget: Long): String {
    return when {
        budget >= 1_000_000_000 -> "$${budget / 1_000_000_000.0}B"
        budget >= 1_000_000 -> "$${budget / 1_000_000}M"
        budget >= 1_000 -> "$${budget / 1_000}K"
        else -> "$$budget"
    }
}

private fun imdbRatingFor(item: MediaItem): String {
    val imdbValue = parseRatingValue(item.imdbRating)
    if (imdbValue > 0f) return item.imdbRating
    val tmdbValue = parseRatingValue(item.tmdbRating)
    if (tmdbValue > 0f) return item.tmdbRating
    val ratingValue = parseRatingValue(item.rating)
    if (ratingValue > 0f) return item.rating
    return ""
}

@Composable
internal fun TopRankRibbon(
    rank: Int,
    isFocused: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val clamped = rank.coerceIn(1, 10)
    val resId = when (clamped) {
        1 -> R.drawable.rank_banner_01
        2 -> R.drawable.rank_banner_02
        3 -> R.drawable.rank_banner_03
        4 -> R.drawable.rank_banner_04
        5 -> R.drawable.rank_banner_05
        6 -> R.drawable.rank_banner_06
        7 -> R.drawable.rank_banner_07
        8 -> R.drawable.rank_banner_08
        9 -> R.drawable.rank_banner_09
        else -> R.drawable.rank_banner_10
    }
    val width = if (compact) 30.dp else 38.dp
    val context = LocalContext.current
    val density = LocalDensity.current
    // Decode only the pixels we'll actually draw — the source PNGs are 3334×3334 but
    // the ribbon is displayed at 30–38dp. Full-size decode was ~44 MB per card × 10 cards.
    val targetPx = remember(compact, density) {
        with(density) { (if (compact) 60.dp else 76.dp).roundToPx() }
    }

    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(resId)
            .size(targetPx, targetPx)
            .allowHardware(true)
            .build(),
        contentDescription = stringResource(R.string.home_cd_rank, clamped),
        contentScale = ContentScale.Fit,
        // The source is square. Without a height the picture takes the whole card's while it
        // loads, and the ribbon hangs halfway down it.
        modifier = modifier
            .size(width)
            .alpha(if (isFocused) 1f else 0.97f)
    )
}

@Composable
private fun HomeHeroLayer(
    heroItem: MediaItem?,
    heroLogoUrl: String?,
    heroOverviewOverride: String?,
    contentStartPadding: androidx.compose.ui.unit.Dp,
    isMobile: Boolean = false,
    showBudget: Boolean = true,
    compactForTrailer: Boolean = false,
    onNavigateToDetails: (MediaType, Int, Int?, Int?) -> Unit = { _, _, _, _ -> },
    onNavigateToTv: (channelId: String?, streamUrl: String?) -> Unit = { _, _ -> },
    isIptvItem: (MediaItem) -> Boolean = { false },
    getIptvChannelId: (MediaItem) -> String? = { null }
) {
    if (isMobile) {
        // Mobile hero is rendered inline inside MobileHomeRowsLayer's LazyColumn — no fixed overlay needed.
    } else {
        // TV hero: full-screen overlay with clearlogo
        val configuration = LocalConfiguration.current
        val isCompactHeight = configuration.screenHeightDp < 720
        val heroTopPadding = AppTopBarContentTopInset + if (compactForTrailer) 0.dp else if (isCompactHeight) 10.dp else 16.dp

        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(3f)
        ) {
            heroItem?.let { item ->
                if (!item.status.orEmpty().startsWith("collection:")) {
                    HeroSection(
                        item = item,
                        logoUrl = heroLogoUrl,
                        overviewOverride = heroOverviewOverride,
                        showBudget = showBudget,
                        compactForTrailer = compactForTrailer,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(
                                top = heroTopPadding,
                                start = contentStartPadding,
                                end = 400.dp
                            )
                    )
                }
            }
        }
    }
}

/** Compact mobile hero overlay with gradient, title, metadata, description, and action buttons. */
@Composable
private fun MobileHeroOverlay(
    item: MediaItem,
    overviewOverride: String?,
    contentStartPadding: androidx.compose.ui.unit.Dp,
    onPlay: () -> Unit,
    onDetails: () -> Unit
) {
    val context = LocalContext.current
    val metadataLogoImageLoader = context.imageLoader
    val mobileHeroGradient = remember {
        Brush.verticalGradient(
            listOf(
                Color.Transparent,
                Color.Transparent,
                Color.Black.copy(alpha = 0.7f),
                Color.Black.copy(alpha = 0.95f)
            )
        )
    }

    val textShadow = Shadow(
        color = Color.Black.copy(alpha = 0.9f),
        offset = Offset(0f, 2f),
        blurRadius = 8f
    )

    val genreText = remember(item.id, item.genreIds, context) {
        context.genreNames(item.mediaType, item.genreIds).take(2).joinToString(" | ")
    }
    val year = item.releaseDate?.take(4)?.takeIf { it.isNotEmpty() } ?: item.year
    val rating = imdbRatingFor(item)
    val ratingValue = parseRatingValue(rating)
    val hasMetadata = genreText.isNotEmpty() || year.isNotEmpty() || ratingValue > 0f

    val displayOverview = remember(overviewOverride, item.overview, context) {
        context.cleanOverviewText(overviewOverride ?: item.overview)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.42f)
            .zIndex(3f)
    ) {
        // Bottom gradient over the backdrop
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.6f)
                .align(Alignment.BottomCenter)
                .background(mobileHeroGradient)
        )

        // Content at the bottom
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = contentStartPadding, end = contentStartPadding, bottom = 12.dp)
        ) {
            // Title
            Text(
                text = item.title,
                style = ArflixTypography.heroTitle.copy(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = textShadow
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (hasMetadata) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (genreText.isNotEmpty()) {
                        Text(
                            text = genreText,
                            style = ArflixTypography.caption.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                shadow = textShadow
                            ),
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (year.isNotEmpty()) {
                        if (genreText.isNotEmpty()) {
                            Text(
                                text = "|",
                                style = ArflixTypography.caption.copy(fontSize = 12.sp, shadow = textShadow),
                                color = Color.White.copy(alpha = 0.6f)
                            )
                        }
                        Text(
                            text = year,
                            style = ArflixTypography.caption.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                shadow = textShadow
                            ),
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1
                        )
                    }
                    if (ratingValue > 0f) {
                        if (genreText.isNotEmpty() || year.isNotEmpty()) {
                            Text(
                                text = "|",
                                style = ArflixTypography.caption.copy(fontSize = 12.sp, shadow = textShadow),
                                color = Color.White.copy(alpha = 0.6f)
                            )
                        }
                        ImdbSvgRatingBadge(
                            rating = rating,
                            imageLoader = metadataLogoImageLoader,
                            ratingFontSize = 12,
                            logoWidth = 32.dp,
                            logoHeight = 13.dp,
                            textShadow = textShadow
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = displayOverview,
                style = ArflixTypography.body.copy(
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                    shadow = textShadow
                ),
                color = Color.White.copy(alpha = 0.75f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Action buttons
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // Play button
                Box(
                    modifier = Modifier
                        .background(AccentRed, RoundedCornerShape(8.dp))
                        .clickable(onClick = onPlay)
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.play),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.play),
                            style = ArflixTypography.caption.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White
                        )
                    }
                }

                // Details button
                Box(
                    modifier = Modifier
                        .background(Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                        .clickable(onClick = onDetails)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = stringResource(R.string.details),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.details),
                            style = ArflixTypography.caption.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MobileHomeHeader(
    currentProfile: com.arflix.tv.data.model.Profile?,
    onSwitchProfile: () -> Unit,
    onNavigateToSettings: () -> Unit,
) {
    // Wordmark left, profile avatar right (Switch profile, News, Settings), like the web app.
    // Search has its own tab, so the header no longer repeats it.
    Row(
        Modifier.fillMaxWidth().statusBarsPadding()
            .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_arvio_wordmark),
            contentDescription = "ARVIO",
            tint = Color.White,
            modifier = Modifier.height(16.dp).testTag("mobile_home_wordmark"),
        )
        com.arflix.tv.ui.components.MobileAccountButton(
            profile = currentProfile,
            onSwitchProfile = onSwitchProfile,
            onOpenSettings = onNavigateToSettings,
        )
    }
}

/** Mobile hero carousel; immersive artwork extends behind the safe-area header. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileHeroCarousel(
    categories: List<Category>,
    heroLayout: MobileHeroLayoutSpec,
    posterStyle: Boolean = true,
    cardLogoUrls: Map<String, String> = emptyMap(),
    cardImdbRatings: Map<String, String> = emptyMap(),
    heroTextlessArt: Map<String, String> = emptyMap(),
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    onNavigateToSearch: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onHeroOpen: (item: MediaItem, play: Boolean) -> Unit = { _, _ -> },
    onNavigateToDetails: (MediaType, Int, Int?, Int?) -> Unit,
    onPreloadHeroImdbRatings: (List<MediaItem>) -> Unit = {},
) {
    val context = LocalContext.current
    val incomingItems = remember(categories) { mobileHeroItems(categories) }
    var heroItems by remember { mutableStateOf(incomingItems) }

    LaunchedEffect(heroItems) {
        if (heroItems.isNotEmpty()) {
            onPreloadHeroImdbRatings(heroItems)
        }
    }

    if (heroItems.isEmpty()) {
        LaunchedEffect(incomingItems) { heroItems = incomingItems }
        Column(modifier = Modifier.fillMaxWidth()) {
            if (posterStyle) MobileHomeHeader(currentProfile, onSwitchProfile, onNavigateToSettings)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroLayout.cardHeightDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                SkeletonMobileHeroBanner(
                    compactContent = heroLayout.compactContent,
                    modifier = Modifier.size(
                        heroLayout.cardWidthDp.dp,
                        heroLayout.cardHeightDp.dp,
                    ),
                )
                if (!posterStyle) Box(Modifier.align(Alignment.TopCenter)) {
                    MobileHomeHeader(currentProfile, onSwitchProfile, onNavigateToSettings)
                }
            }
        }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = mobileHeroPageForIndex(MobileHeroPageCount / 2, heroItems.size, 0),
        pageCount = { MobileHeroPageCount },
    )
    LaunchedEffect(incomingItems) {
        if (incomingItems == heroItems) return@LaunchedEffect
        if (incomingItems.isEmpty()) {
            heroItems = emptyList()
            return@LaunchedEffect
        }
        snapshotFlow { pagerState.isScrollInProgress }.first { !it }
        val selected = heroItems[pagerState.currentPage.mod(heroItems.size)]
        val nextIndex = incomingItems.indexOfFirst { it.id == selected.id && it.mediaType == selected.mediaType }
            .coerceAtLeast(0)
        pagerState.scrollToPage(mobileHeroPageForIndex(pagerState.currentPage, incomingItems.size, nextIndex))
        heroItems = incomingItems
    }

    val isDragged by pagerState.interactionSource.collectIsDraggedAsState()
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(pagerState.settledPage, heroItems, isDragged, lifecycleState) {
        if (heroItems.size <= 1 || isDragged || !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        delay(10000L)
        if (pagerState.isScrollInProgress) return@LaunchedEffect
        if (pagerState.currentPage == MobileHeroPageCount - 1) {
            pagerState.scrollToPage(mobileHeroPageForIndex(MobileHeroPageCount / 2, heroItems.size,
                pagerState.currentPage.mod(heroItems.size)))
        }
        pagerState.animateScrollToPage(
            pagerState.currentPage + 1,
            animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing)
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (posterStyle) MobileHomeHeader(currentProfile, onSwitchProfile, onNavigateToSettings)

        // Banner card pager — circular, peeks at adjacent cards on both sides
        Box(Modifier.fillMaxWidth().height(heroLayout.cardHeightDp.dp).testTag("mobile_hero_pager")) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = heroLayout.carouselHorizontalPaddingDp.dp),
            pageSpacing = 18.dp,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxWidth()
                .height(heroLayout.cardHeightDp.dp),
        ) { page ->
            val item = heroItems[page % heroItems.size]
            val genres = remember(item.id, item.genreIds, context) {
                context.genreNames(item.mediaType, item.genreIds).take(3)
            }
            // releaseDate is stored as "d MMM yyyy" by MediaRepository.formatDate()
            val year = remember(item.id, item.releaseDate, item.year) {
                val rd = item.releaseDate
                if (!rd.isNullOrBlank()) {
                    runCatching {
                        val parsed = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.ENGLISH).parse(rd)
                        parsed?.let { java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(it) }
                    }.getOrNull() ?: item.year
                } else {
                    item.year
                }
            }
            val dynamicImdb = cardImdbRatings["${item.mediaType}_${item.id}"]
            val rating = remember(item.id, dynamicImdb, item.imdbRating, item.tmdbRating, item.rating) {
                if (!dynamicImdb.isNullOrBlank() && parseRatingValue(dynamicImdb) > 0f) {
                    dynamicImdb
                } else {
                    imdbRatingFor(item)
                }
            }
            val logoUrl = cardLogoUrls["${item.mediaType}_${item.id}"]
            // Prefer artwork without title text: a poster with the title printed on it plus the
            // clear logo on top showed the title twice.
            val textlessPoster = heroTextlessArt["${item.mediaType}_${item.id}:poster"]
            val textlessBackdrop = heroTextlessArt["${item.mediaType}_${item.id}:backdrop"]
            val heroArtwork = remember(item.backdrop, item.image, heroLayout.compactContent, textlessPoster, textlessBackdrop, logoUrl) {
                // No clean poster but a clean backdrop: crop the backdrop rather than show the
                // printed title under the logo.
                val poster = textlessPoster ?: if (logoUrl != null && textlessBackdrop != null) null else item.image
                mobileDetailsArtworkSource(poster, textlessBackdrop ?: item.backdrop, portrait = !heroLayout.compactContent)
            }

            // Scale down cards that aren't in the center; animate smoothly as they scroll in/out
            val scale by remember(page, posterStyle) {
                derivedStateOf {
                    val offset = abs(
                        (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                    )
                    if (posterStyle) (1f - offset * 0.08f).coerceIn(0.92f, 1f) else 1f
                }
            }

            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MobileHeroBanner(
                    imageUrl = heroArtwork?.url.orEmpty(),
                    isPosterArtwork = heroArtwork?.isPoster == true,
                    title = item.title,
                    genres = genres,
                    year = year,
                    rating = rating,
                    logoUrl = logoUrl,
                    onClick = { onNavigateToDetails(item.mediaType, item.id, null, null) },
                    onPlay = { onHeroOpen(item, true) },
                    onMoreInfo = { onHeroOpen(item, false) },
                    compactContent = heroLayout.compactContent,
                    immersive = !posterStyle,
                    showPageIndicators = heroItems.size > 1,
                    modifier = Modifier
                        .size(heroLayout.cardWidthDp.dp, heroLayout.cardHeightDp.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        },
                )
            }
        }
        if (!posterStyle) MobileHomeHeader(currentProfile, onSwitchProfile, onNavigateToSettings)

        // Keep pagination on the artwork, without adding a separate strip below the hero.
        if (heroItems.size > 1) {
            val currentIndex = pagerState.currentPage % heroItems.size
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .testTag("mobile_hero_indicators"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                heroItems.forEachIndexed { index, _ ->
                    if (index > 0) Spacer(modifier = Modifier.width(5.dp))
                    val isSelected = currentIndex == index
                    val expandFraction by animateFloatAsState(
                        targetValue = if (isSelected) 1f else 0f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "pill_$index"
                    )
                    Box(
                        modifier = Modifier
                            .testTag("mobile_hero_dot_$index")
                            .height(4.dp)
                            .width(6.dp + 18.dp * expandFraction)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isSelected) Color.White else Color.White.copy(alpha = 0.30f)
                            )
                    )
                }
            }
        }
        }
    }
}

@Composable
internal fun HomeInputLayer(
    categories: List<Category>,
    cardLogoUrls: Map<String, String>,
    cardImdbRatings: Map<String, String> = emptyMap(),
    heroTextlessArt: Map<String, String> = emptyMap(),
    onPreloadHeroImdbRatings: (List<MediaItem>) -> Unit = {},
    focusState: HomeFocusState,
    limitRowsDuringStartup: Boolean,
    suppressSelectUntilMs: Long,
    contentStartPadding: androidx.compose.ui.unit.Dp,
    fastScrollThresholdMs: Long,
    usePosterCards: Boolean,
    isContextMenuOpen: Boolean,
    trailerIsPlaying: Boolean = false,
    onTrailerStop: () -> Unit = {},
    isMobile: Boolean = false,
    heroItem: MediaItem? = null,
    heroOverviewOverride: String? = null,
    onPlay: () -> Unit = {},
    onDetails: () -> Unit = {},
    currentProfile: com.arflix.tv.data.model.Profile?,
    profileCount: Int = 1,
    clockFormat: String = "24h",
    syncStatus: com.arflix.tv.data.repository.CloudSyncStatus = com.arflix.tv.data.repository.CloudSyncStatus.NOT_SIGNED_IN,
    hasUpdateBadge: Boolean = false,
    categoryHasMoreMap: Map<String, Boolean> = emptyMap(),
    smoothScrolling: Boolean = true,
    isSlowLoading: Boolean = false,
    onRetry: () -> Unit = {},
    onLoadMoreCategory: (String) -> Unit = {},
    onItemFocusedPrefetch: (MediaItem) -> Unit = {},
    onMobileCategoryVisiblePosition: (String, Int) -> Unit = { _, _ -> },
    onNavigateToDetails: (MediaType, Int, Int?, Int?) -> Unit,
    onNavigateToCollection: (String) -> Unit,
    onNavigateToCategory: (String) -> Unit = {},
    onNavigateToSearch: () -> Unit,
    onNavigateToWatchlist: () -> Unit,
    onNavigateToTv: (channelId: String?, streamUrl: String?) -> Unit,
    isSportsHomeItem: (MediaItem) -> Boolean = { false },
    onSportsHomeItemClick: (MediaItem) -> Unit = {},
    onNavigateToSettings: () -> Unit,
    onSwitchProfile: () -> Unit,
    onExitApp: () -> Unit,
    featuredTrailerKey: String? = null,
    reserveTrailerSpace: Boolean = featuredTrailerKey != null,
    featuredTrailerDelayMs: Long = 0L,
    featuredTrailerVolume: Float = 0f,
    netflix: NetflixHomeContent? = null,
    onBillboardOpen: (item: MediaItem, play: Boolean) -> Unit = { _, _ -> },
    onBillboardSlideOpen: (NetflixBillboardSlide) -> Unit = {},
    onOpenContextMenu: (MediaItem, Boolean) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val homeView = androidx.compose.ui.platform.LocalView.current
    val isRtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    var selectPressedInHome by remember { mutableStateOf(false) }
    var selectDownAtMs by remember { mutableLongStateOf(0L) }
    var rootHasFocus by remember { mutableStateOf(false) }
    val backPress = remember { HomeBackPress() }
    val backScope = rememberCoroutineScope()
    var backHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var suppressNativeBackUntil by remember { mutableLongStateOf(0L) }
    val returnHomeToStart by rememberUpdatedState {
        selectPressedInHome = false
        selectDownAtMs = 0L
        focusState.returnToStart(categories, SystemClock.elapsedRealtime(), netflix?.hasBillboard == true)
    }

    fun shortBack() {
        selectPressedInHome = false
        selectDownAtMs = 0L
        focusState.topBar.show()
        if (focusState.isSidebarFocused) {
            onExitApp()
        } else {
            focusState.recordSelection(categories)
            if (netflix?.hasBillboard == true && !focusState.isHeroFocused) {
                focusState.isHeroFocused = true
                focusState.heroButtonIndex = 0
            } else focusState.isSidebarFocused = true
        }
    }

    fun finishBackPress() {
        backHoldJob?.cancel()
        backHoldJob = null
        when (backPress.up(SystemClock.elapsedRealtime())) {
            HomeBackAction.RETURN_TO_START -> returnHomeToStart()
            HomeBackAction.BACK -> shortBack()
            HomeBackAction.NONE -> Unit
        }
        suppressNativeBackUntil = SystemClock.elapsedRealtime() + 200L
    }

    DisposableEffect(Unit) {
        onDispose { backHoldJob?.cancel(); backPress.cancel() }
    }
    LaunchedEffect(isContextMenuOpen, isMobile) {
        if (isContextMenuOpen || isMobile) {
            backHoldJob?.cancel()
            backPress.cancel()
        }
    }
    val focusRecoveryDelayMs = 180L
    val dpadRepeatGate = rememberArvioDpadRepeatGate(
        // The Netflix rail glides one card per held step; a faster repeat would outrun the glide.
        // Slightly under the step: repeats come every 50 ms and one may be a little early.
        horizontalMinRepeatIntervalMs = if (netflix != null) NETFLIX_HOLD_STEP_MS - 10L else 80L,
        verticalMinRepeatIntervalMs = if (netflix != null) NETFLIX_HOLD_STEP_MS - 10L else 112L
    )
    // Profile avatar is always shown when a profile exists (clickable, opens
    // profile switcher). Focus navigation includes it as the first focusable item.
    val hasProfile = currentProfile != null
    val maxSidebarIndex = topBarMaxIndex(hasProfile)
    com.arflix.tv.ui.components.ReconcileTopBarFocus(focusState.sidebarFocusIndex, hasProfile) { focusState.sidebarFocusIndex = it }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    val reminderBannerOpen = com.arflix.tv.ui.screens.tv.live.ReminderBannerFocus.active
    LaunchedEffect(rootHasFocus, isContextMenuOpen, isMobile, reminderBannerOpen) {
        if (isMobile || isContextMenuOpen || rootHasFocus || reminderBannerOpen) return@LaunchedEffect
        delay(focusRecoveryDelayMs)
        if (!rootHasFocus && !isContextMenuOpen && homeView.findFocus() !is android.webkit.WebView) {
            runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(hasProfile) {
        if (!focusState.userHasNavigated) focusState.sidebarFocusIndex = com.arflix.tv.ui.components.topBarSelectedIndex(SidebarItem.HOME, hasProfile)
    }

    // One owner reconciles both row and title identity. Input records anchors
    // synchronously, so a late refresh cannot restore the previous key press.
    LaunchedEffect(categories, categoryHasMoreMap) {
        if (categories.isEmpty()) return@LaunchedEffect

        // The Netflix billboard is itself the start position; the rows below it start at the top.
        if (!focusState.userHasNavigated && !focusState.isSidebarFocused && !focusState.isHeroFocused) {
            val preferredStartRow = preferredHomeStartRowIndex(categories)
            if (focusState.currentRowIndex != preferredStartRow) {
                focusState.currentRowIndex = preferredStartRow
                focusState.currentItemIndex = 0
                focusState.preferredCategoryId = categories.getOrNull(preferredStartRow)?.id
            }
        }

        // If the preferred category still exists, restore the row index to it.
        // Otherwise keep the current index but clamp to valid range.
        focusState.reconcile(categories, categoryHasMoreMap)
    }

    BackHandler(enabled = !isContextMenuOpen) {
        selectPressedInHome = false
        selectDownAtMs = 0L
        val embeddedFocus = homeView.findFocus() as? android.webkit.WebView
        if (embeddedFocus != null) {
            embeddedFocus.clearFocus()
            focusRequester.requestFocus()
        } else if (backPress.isPressed) finishBackPress()
        else if (SystemClock.elapsedRealtime() >= suppressNativeBackUntil) shortBack()
    }

    val keyEventModifier = if (isMobile) {
        Modifier // No D-pad key handling on mobile
    } else {
        Modifier.onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyUp && isArvioDpadNavigationKey(event.key)) {
                dpadRepeatGate.reset()
                focusState.horizontalHold = false
                focusState.verticalHold = false
            }
            if (isContextMenuOpen || homeView.findFocus() is android.webkit.WebView) {
                return@onPreviewKeyEvent false
            }
            if (trailerIsPlaying && event.type == KeyEventType.KeyDown &&
                (isArvioDpadNavigationKey(event.key) || event.key == Key.Enter || event.key == Key.DirectionCenter || event.key == Key.Back)
            ) {
                onTrailerStop()
                return@onPreviewKeyEvent true
            }
            if (event.key == Key.Back) {
                if (event.type == KeyEventType.KeyDown) {
                    val now = SystemClock.elapsedRealtime()
                    if (backPress.down(now)) {
                        backHoldJob = backScope.launch {
                            delay(HOME_BACK_HOLD_MS)
                            if (backPress.hold(SystemClock.elapsedRealtime())) returnHomeToStart()
                        }
                    } else if (backPress.hold(now)) returnHomeToStart()
                } else if (event.type == KeyEventType.KeyUp) {
                    if (event.nativeKeyEvent.isCanceled) backPress.cancel()
                    finishBackPress()
                }
                return@onPreviewKeyEvent true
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
            if (event.type == KeyEventType.KeyDown && isArvioDpadNavigationKey(event.key)) {
                val horizontal = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                val held = netflix != null && event.nativeKeyEvent.repeatCount > 0
                focusState.horizontalHold = held && horizontal
                focusState.verticalHold = held && !horizontal
            }
            // The trailing "View all" card is a virtual slot one past the row's last title.
            // getFocusedItem() falls back to the first title for that index, so Enter/Menu
            // must check this before resolving an item.
            val isOnViewAllSlot = {
                val row = categories.getOrNull(focusState.currentRowIndex)
                row != null &&
                    focusState.currentItemIndex == homeRowViewAllIndex(row, categoryHasMoreMap[row.id] == true)
            }

            val moveNext = {
                if (focusState.isSidebarFocused) {
                    if (focusState.sidebarFocusIndex < maxSidebarIndex) {
                        focusState.sidebarFocusIndex++
                        focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                    }
                    true
                } else {
                    val row = categories.getOrNull(focusState.currentRowIndex)
                    val maxItems = row?.items?.let(::navigableHomeItems)?.size ?: 0
                    val viewAllSlots = if (row != null && homeRowSupportsViewAll(row, categoryHasMoreMap[row.id] == true)) 1 else 0
                    if (focusState.currentItemIndex < maxItems - 1 + viewAllSlots) {
                        focusState.currentItemIndex++
                        focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                    }
                    true
                }
            }

            val movePrev = {
                if (!focusState.isSidebarFocused) {
                    if (focusState.currentItemIndex == 0) {
                        true
                    } else {
                        focusState.currentItemIndex--
                        focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                        true
                    }
                } else {
                    if (focusState.sidebarFocusIndex > 0) {
                        focusState.sidebarFocusIndex--
                        focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                    }
                    true
                }
            }

            // Reconcile against this render's data before applying new input, not in
            // an asynchronous effect after a background update and key press race.
            focusState.reconcile(categories, categoryHasMoreMap)
            if (event.type == KeyEventType.KeyDown) {
                // The top is the billboard, or the first row on a Home without one.
                val rowsAboveTop = if (netflix?.hasBillboard == true) 0 else 1
                focusState.topBar.onKeyDown(event.key, focusState.isSidebarFocused,
                    reachesTop = focusState.isHeroFocused || focusState.currentRowIndex <= rowsAboveTop)
            }
            if (netflix != null) {
                handleNetflixHomeKey(
                    event = event,
                    netflix = netflix,
                    focusState = focusState,
                    categories = categories,
                    isRtl = isRtl,
                    onBillboardOpen = onBillboardOpen,
                    onOpenContextMenu = onOpenContextMenu,
                    onBillboardSlideOpen = onBillboardSlideOpen
                )?.let { netflixHandled ->
                    selectPressedInHome = false
                    selectDownAtMs = 0L
                    return@onPreviewKeyEvent netflixHandled
                }
            }
            val handled = when (event.type) {
                KeyEventType.KeyDown -> when (event.key) {
                    Key.Enter, Key.DirectionCenter -> {
                        // Track KeyDown time for long-press detection.
                        // Sidebar actions fire immediately; content items wait for KeyUp
                        // to distinguish tap (navigate) from long-press (context menu).
                        if (focusState.isSidebarFocused) {
                            if (hasProfile && focusState.sidebarFocusIndex == 0) {
                                onSwitchProfile()
                            } else {
                                when (topBarFocusedItem(focusState.sidebarFocusIndex, hasProfile)) {
                                    SidebarItem.SEARCH -> onNavigateToSearch()
                                    SidebarItem.HOME -> Unit
                                    SidebarItem.WATCHLIST -> onNavigateToWatchlist()
                                    SidebarItem.TV -> onNavigateToTv(null, null)
                                    SidebarItem.NEWS -> com.arflix.tv.ui.components.NewsNavigation.open(); SidebarItem.MUSIC -> com.arflix.tv.ui.components.MusicNavigation.open()
                                    SidebarItem.SETTINGS -> onNavigateToSettings()
                                    null -> Unit
                                }
                            }
                        } else {
                            if (!selectPressedInHome) {
                                selectPressedInHome = true
                                selectDownAtMs = SystemClock.elapsedRealtime()
                            }
                        }
                        true
                    }

                    Key.DirectionLeft -> {
                        selectPressedInHome = false
                        selectDownAtMs = 0L
                        focusState.userHasNavigated = true
                        if (isRtl) moveNext() else movePrev()
                    }
                    Key.DirectionRight -> {
                        selectPressedInHome = false
                        selectDownAtMs = 0L
                        focusState.userHasNavigated = true
                        if (isRtl) movePrev() else moveNext()
                    }
                    Key.DirectionUp -> {
                        selectPressedInHome = false
                        selectDownAtMs = 0L
                        focusState.userHasNavigated = true
                        if (focusState.isSidebarFocused) {
                            true
                        } else if (focusState.currentRowIndex > 0) {
                            // Save current item position before leaving this row
                            categories.getOrNull(focusState.currentRowIndex)?.id?.let { categoryId ->
                                focusState.rowItemIndicesByCategoryId[categoryId] = focusState.currentItemIndex
                            }
                            focusState.currentRowIndex--
                            // Restore saved position for the target row (or 0 if never visited)
                            val targetCategory = categories.getOrNull(focusState.currentRowIndex)
                            val restoredIndex = targetCategory?.id
                                ?.let(focusState.rowItemIndicesByCategoryId::get)
                                ?: 0
                            focusState.currentItemIndex = targetCategory
                                ?.let { focusState.restoredItemIndex(it, restoredIndex) }
                                ?: 0
                            focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                            true
                        } else {
                            categories.getOrNull(focusState.currentRowIndex)?.id?.let { categoryId ->
                                focusState.rowItemIndicesByCategoryId[categoryId] = focusState.currentItemIndex
                            }
                            focusState.isSidebarFocused = true
                            true
                        }
                    }
                    Key.DirectionDown -> {
                        selectPressedInHome = false
                        selectDownAtMs = 0L
                        focusState.userHasNavigated = true
                        if (focusState.isSidebarFocused) {
                            focusState.isSidebarFocused = false
                            val targetCategory = categories.getOrNull(focusState.currentRowIndex)
                            val restoredIndex = targetCategory?.id
                                ?.let(focusState.rowItemIndicesByCategoryId::get)
                                ?: focusState.currentItemIndex
                            focusState.currentItemIndex = targetCategory
                                ?.let { focusState.restoredItemIndex(it, restoredIndex) }
                                ?: 0
                            focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                            true
                        } else if (!focusState.isSidebarFocused && focusState.currentRowIndex < categories.size - 1) {
                            // Save current item position before leaving this row
                            categories.getOrNull(focusState.currentRowIndex)?.id?.let { categoryId ->
                                focusState.rowItemIndicesByCategoryId[categoryId] = focusState.currentItemIndex
                            }
                            focusState.currentRowIndex++
                            // Restore saved position for the target row (or 0 if never visited)
                            val targetCategory = categories.getOrNull(focusState.currentRowIndex)
                            val restoredIndex = targetCategory?.id
                                ?.let(focusState.rowItemIndicesByCategoryId::get)
                                ?: 0
                            focusState.currentItemIndex = targetCategory
                                ?.let { focusState.restoredItemIndex(it, restoredIndex) }
                                ?: 0
                            focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                            true
                        } else {
                            true
                        }
                    }
                        Key.Escape -> {
                            selectPressedInHome = false
                            selectDownAtMs = 0L
                            if (focusState.isSidebarFocused) {
                                onExitApp()
                            } else {
                                categories.getOrNull(focusState.currentRowIndex)?.id?.let { categoryId ->
                                    focusState.rowItemIndicesByCategoryId[categoryId] = focusState.currentItemIndex
                                }
                                focusState.isSidebarFocused = true
                            }
                            true
                        }
                        Key.Menu, Key.Info -> {
                            selectPressedInHome = false
                            selectDownAtMs = 0L
                            if (!focusState.isSidebarFocused && !isOnViewAllSlot()) {
                                val currentItem = getFocusedItem(
                                    categories,
                                    focusState.currentRowIndex,
                                    focusState.currentItemIndex
                                )
                                currentItem?.takeIf { isActionableHomeItem(it) }?.let { item ->
                                    if (isSportsHomeItem(item)) {
                                        onSportsHomeItemClick(item)
                                    } else {
                                        val currentCategory = categories.getOrNull(focusState.currentRowIndex)
                                        val isContinue = currentCategory?.id == "continue_watching"
                                        onOpenContextMenu(item, isContinue)
                                    }
                                }
                            }
                            true
                        }
                        else -> false
                    }
                    KeyEventType.KeyUp -> when (event.key) {
                        Key.Enter, Key.DirectionCenter -> {
                            if (selectPressedInHome && !focusState.isSidebarFocused && isOnViewAllSlot()) {
                                categories.getOrNull(focusState.currentRowIndex)?.id?.let(onNavigateToCategory)
                            } else if (selectPressedInHome && !focusState.isSidebarFocused) {
                                val holdMs = SystemClock.elapsedRealtime() - selectDownAtMs
                                val currentItem = getFocusedItem(
                                    categories,
                                    focusState.currentRowIndex,
                                    focusState.currentItemIndex
                                )
                                currentItem?.takeIf { isActionableHomeItem(it) }?.let { item ->
                                    if (isSportsHomeItem(item)) {
                                        onSportsHomeItemClick(item)
                                        return@let
                                    }
                                    if (holdMs >= 500L) {
                                        // Long-press: open context menu
                                        val currentCategory = categories.getOrNull(focusState.currentRowIndex)
                                        val isContinue = currentCategory?.id == "continue_watching"
                                        onOpenContextMenu(item, isContinue)
                                    } else {
                                        // Short press: navigate. Must check collection:
                                        // BEFORE falling through to Details — D-pad SELECT
                                        // on a service tile (Netflix, HBO, ...) was hitting
                                        // DetailsScreen with the synthetic hash id and
                                        // spamming TMDB 404s instead of opening the catalog.
                                        val iptvId = item.status?.removePrefix("iptv:")
                                            ?.takeIf { item.status?.startsWith("iptv:") == true && it.isNotBlank() }
                                        val collectionId = item.status?.removePrefix("collection:")
                                            ?.takeIf { item.status?.startsWith("collection:") == true && it.isNotBlank() }
                                        if (iptvId != null) {
                                            onNavigateToTv(iptvId, null)
                                        } else if (collectionId != null) {
                                            onNavigateToCollection(collectionId)
                                        } else {
                                            onNavigateToDetails(item.mediaType, item.id, item.nextEpisode?.seasonNumber, item.nextEpisode?.episodeNumber)
                                        }
                                    }
                                }
                            }
                            selectPressedInHome = false
                            selectDownAtMs = 0L
                            true
                        }
                        else -> false
                    }
                    else -> false
                }
            if (event.type == KeyEventType.KeyDown && isArvioDpadNavigationKey(event.key)) {
                focusState.recordSelection(categories)
            }
            handled
            }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .onFocusChanged {
                rootHasFocus = it.hasFocus
                if (!it.hasFocus) {
                    selectPressedInHome = false
                    selectDownAtMs = 0L
                    backHoldJob?.cancel()
                    backPress.cancel()
                }
            }
            .focusable()
            .then(keyEventModifier)
    ) {
        if (!isMobile) {
            com.arflix.tv.ui.components.AnimateTopBar(focusState.topBar, focusState.isSidebarFocused)
            AppTopBar(
                selectedItem = SidebarItem.HOME,
                isFocused = focusState.isSidebarFocused,
                focusedIndex = focusState.sidebarFocusIndex,
                profile = currentProfile,
                profileCount = profileCount,
                clockFormat = clockFormat,
                hasUpdateBadge = hasUpdateBadge,
                reveal = focusState.topBar,
                // Floats above the rows, which slide under it.
                modifier = Modifier.zIndex(1f)
            )
        }

        HomeRowsLayer(
            categories = categories,
            cardLogoUrls = cardLogoUrls,
            cardImdbRatings = cardImdbRatings,
            heroTextlessArt = heroTextlessArt,
            onPreloadHeroImdbRatings = onPreloadHeroImdbRatings,
            focusState = focusState,
            limitRowsDuringStartup = limitRowsDuringStartup,
            contentStartPadding = contentStartPadding,
            fastScrollThresholdMs = fastScrollThresholdMs,
            usePosterCards = usePosterCards,
            isMobile = isMobile,
            categoryHasMoreMap = categoryHasMoreMap,
            smoothScrolling = smoothScrolling,
            isSlowLoading = isSlowLoading,
            onRetry = onRetry,
            onLoadMoreCategory = onLoadMoreCategory,
            onItemFocusedPrefetch = onItemFocusedPrefetch,
            heroItem = heroItem,
            heroOverviewOverride = heroOverviewOverride,
            onPlay = onPlay,
            onDetails = onDetails,
            currentProfile = currentProfile,
            onNavigateToSearch = onNavigateToSearch,
            onSwitchProfile = onSwitchProfile,
            onNavigateToSettings = onNavigateToSettings,
            onHeroOpen = onBillboardOpen,
            onNavigateToDetails = onNavigateToDetails,
            onMobileCategoryVisiblePosition = onMobileCategoryVisiblePosition,
            onViewAllCategory = onNavigateToCategory,
            featuredTrailerKey = featuredTrailerKey,
            reserveTrailerSpace = reserveTrailerSpace,
            featuredTrailerDelayMs = featuredTrailerDelayMs,
            featuredTrailerVolume = featuredTrailerVolume,
            netflix = netflix,
            // Channels expand like titles (their live preview plays in the card).
            isSpecialItem = { item ->
                isSportsHomeItem(item) || item.status?.startsWith("collection:") == true
            },
            onItemClick = { item ->
                if (!isActionableHomeItem(item)) {
                    return@HomeRowsLayer
                }
                if (isSportsHomeItem(item)) {
                    onSportsHomeItemClick(item)
                    return@HomeRowsLayer
                }
                val iptvId = item.status?.removePrefix("iptv:")?.takeIf { item.status?.startsWith("iptv:") == true && it.isNotBlank() }
                val collectionId = item.status?.removePrefix("collection:")?.takeIf { item.status?.startsWith("collection:") == true && it.isNotBlank() }
                if (iptvId != null) {
                    // Deliberately no stream URL: the cached channel's raw streamUrl is
                    // not playable for Xtream/Stalker sources until IptvRepository
                    // resolves it. Passing it made Live TV skip resolution and play the
                    // wrong source. The id alone lets Live TV resolve it properly.
                    onNavigateToTv(iptvId, null)
                } else if (collectionId != null) {
                    onNavigateToCollection(collectionId)
                } else {
                    onNavigateToDetails(item.mediaType, item.id, item.nextEpisode?.seasonNumber, item.nextEpisode?.episodeNumber)
                }
            },
            onItemLongClick = if (isMobile) {
                { item, isContinue ->
                    if (isSportsHomeItem(item)) {
                        onSportsHomeItemClick(item)
                    } else {
                        onOpenContextMenu(item, isContinue)
                    }
                }
            } else null
        )
    }
}

@Composable
private fun HomeRowsLayer(
    categories: List<Category>,
    cardLogoUrls: Map<String, String>,
    cardImdbRatings: Map<String, String> = emptyMap(),
    heroTextlessArt: Map<String, String> = emptyMap(),
    onPreloadHeroImdbRatings: (List<MediaItem>) -> Unit = {},
    focusState: HomeFocusState,
    limitRowsDuringStartup: Boolean,
    contentStartPadding: androidx.compose.ui.unit.Dp,
    fastScrollThresholdMs: Long,
    usePosterCards: Boolean,
    isMobile: Boolean = false,
    categoryHasMoreMap: Map<String, Boolean> = emptyMap(),
    smoothScrolling: Boolean = true,
    isSlowLoading: Boolean = false,
    onRetry: () -> Unit = {},
    onLoadMoreCategory: (String) -> Unit = {},
    onItemFocusedPrefetch: (MediaItem) -> Unit = {},
    heroItem: MediaItem? = null,
    heroOverviewOverride: String? = null,
    onPlay: () -> Unit = {},
    onDetails: () -> Unit = {},
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    onNavigateToSearch: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onHeroOpen: (item: MediaItem, play: Boolean) -> Unit = { _, _ -> },
    onNavigateToDetails: (MediaType, Int, Int?, Int?) -> Unit = { _, _, _, _ -> },
    onMobileCategoryVisiblePosition: (String, Int) -> Unit = { _, _ -> },
    onViewAllCategory: (String) -> Unit = {},
    featuredTrailerKey: String? = null,
    reserveTrailerSpace: Boolean = featuredTrailerKey != null,
    featuredTrailerDelayMs: Long = 0L,
    featuredTrailerVolume: Float = 0f,
    netflix: NetflixHomeContent? = null,
    isSpecialItem: (MediaItem) -> Boolean = { false },
    onItemClick: (MediaItem) -> Unit,
    onItemLongClick: ((MediaItem, Boolean) -> Unit)? = null
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    if (!isMobile && netflix != null) {
        NetflixTvHomeRowsLayer(
            categories = categories,
            cardLogoUrls = cardLogoUrls,
            focusState = focusState,
            contentStartPadding = contentStartPadding,
            categoryHasMoreMap = categoryHasMoreMap,
            smoothScrolling = smoothScrolling,
            onLoadMoreCategory = onLoadMoreCategory,
            onViewAllCategory = onViewAllCategory,
            netflix = netflix,
            isSpecialItem = isSpecialItem,
            onItemClick = onItemClick
        )
    } else if (isMobile) {
        HomeOrientationState(isLandscape) {
            if (isLandscape) {
                LandscapeHomeRowsLayer(
                    categories = categories,
                    cardLogoUrls = cardLogoUrls,
                    cardImdbRatings = cardImdbRatings,
            heroTextlessArt = heroTextlessArt,
                    onPreloadHeroImdbRatings = onPreloadHeroImdbRatings,
                    contentStartPadding = contentStartPadding,
                    onNavigateToDetails = onNavigateToDetails,
                    onItemClick = onItemClick,
                    onItemLongClick = onItemLongClick,
                    onViewAllCategory = onViewAllCategory,
                    onCategoryVisiblePosition = { categoryId, lastVisibleItemIndex ->
                        onMobileCategoryVisiblePosition(categoryId, lastVisibleItemIndex)
                        val rowIndex = categories.indexOfFirst { it.id == categoryId }
                        val visibleItem = categories
                            .getOrNull(rowIndex)
                            ?.items
                            ?.getOrNull(lastVisibleItemIndex)
                        if (visibleItem != null) onItemFocusedPrefetch(visibleItem)
                    },
                    categoryHasMoreMap = categoryHasMoreMap,
                    isSlowLoading = isSlowLoading,
                    onRetry = onRetry
                )
            } else {
                MobileHomeRowsLayer(
                    categories = categories,
                    cardLogoUrls = cardLogoUrls,
                    cardImdbRatings = cardImdbRatings,
            heroTextlessArt = heroTextlessArt,
                    onPreloadHeroImdbRatings = onPreloadHeroImdbRatings,
                    contentStartPadding = contentStartPadding,
                    currentProfile = currentProfile,
                    onNavigateToSearch = onNavigateToSearch,
                    onSwitchProfile = onSwitchProfile,
                    onNavigateToSettings = onNavigateToSettings,
                    onHeroOpen = onHeroOpen,
                    usePosterCards = usePosterCards,
                    categoryHasMoreMap = categoryHasMoreMap,
                    isSlowLoading = isSlowLoading,
                    onRetry = onRetry,
                    onLoadMoreCategory = onLoadMoreCategory,
                    onNavigateToDetails = onNavigateToDetails,
                    onItemClick = onItemClick,
                    onItemLongClick = onItemLongClick,
                    onViewAllCategory = onViewAllCategory,
                    onCategoryVisiblePosition = { categoryId, lastVisibleItemIndex ->
                        onMobileCategoryVisiblePosition(categoryId, lastVisibleItemIndex)
                        val rowIndex = categories.indexOfFirst { it.id == categoryId }
                        val visibleItem = categories
                            .getOrNull(rowIndex)
                            ?.items
                            ?.getOrNull(lastVisibleItemIndex)
                        if (visibleItem != null) onItemFocusedPrefetch(visibleItem)
                    }
                )
            }
        }
    } else {
        TvHomeRowsLayer(
            categories = categories,
            cardLogoUrls = cardLogoUrls,
            focusState = focusState,
            limitRowsDuringStartup = limitRowsDuringStartup,
            contentStartPadding = contentStartPadding,
            fastScrollThresholdMs = fastScrollThresholdMs,
            usePosterCards = usePosterCards,
            categoryHasMoreMap = categoryHasMoreMap,
            smoothScrolling = smoothScrolling,
            onLoadMoreCategory = onLoadMoreCategory,
            onItemFocusedPrefetch = onItemFocusedPrefetch,
            featuredTrailerKey = featuredTrailerKey,
            reserveTrailerSpace = reserveTrailerSpace,
            featuredTrailerDelayMs = featuredTrailerDelayMs,
            featuredTrailerVolume = featuredTrailerVolume,
            onViewAllCategory = onViewAllCategory,
            onItemClick = onItemClick
        )
    }
}

/**
 * Room left of the card for each numeral. Glyphs differ in width ("1" is narrow, "10" is two
 * digits), so a fixed inset hid most of a "2" or "8" under the poster.
 */
internal fun mobileRankInset(rank: Int): androidx.compose.ui.unit.Dp = when {
    rank >= 10 -> 78.dp
    rank == 1 -> 34.dp
    else -> 50.dp
}

/** Outlined rank numeral for phone Top 10 rows; the card that follows overlaps its right edge. */
@Composable
private fun MobileRankNumber(rank: Int, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.home_cd_rank, rank)
    val style = androidx.compose.ui.text.TextStyle(
        fontSize = 76.sp,
        lineHeight = 76.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = (-6).sp,
        platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    )
    Box(
        modifier = modifier
            .width(mobileRankInset(rank) + 40.dp)
            .semantics { contentDescription = label }
            .testTag("mobile_rank_$rank"),
        contentAlignment = Alignment.BottomStart
    ) {
        Text(rank.toString(), style = style, color = Color(0xFF0B0B0D), maxLines = 1, softWrap = false)
        Text(
            rank.toString(),
            style = style.copy(drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f)),
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Mobile-optimized rows: free-scrolling LazyColumn with smaller cards, no viewport constraint. */
@Composable
private fun MobileHomeRowsLayer(
    categories: List<Category>,
    cardLogoUrls: Map<String, String>,
    cardImdbRatings: Map<String, String> = emptyMap(),
    heroTextlessArt: Map<String, String> = emptyMap(),
    onPreloadHeroImdbRatings: (List<MediaItem>) -> Unit = {},
    contentStartPadding: androidx.compose.ui.unit.Dp,
    usePosterCards: Boolean,
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    onNavigateToSearch: () -> Unit = {},
    onSwitchProfile: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onHeroOpen: (item: MediaItem, play: Boolean) -> Unit = { _, _ -> },
    categoryHasMoreMap: Map<String, Boolean> = emptyMap(),
    isSlowLoading: Boolean = false,
    onRetry: () -> Unit = {},
    onLoadMoreCategory: (String) -> Unit = {},
    onNavigateToDetails: (MediaType, Int, Int?, Int?) -> Unit = { _, _, _, _ -> },
    onItemClick: (MediaItem) -> Unit,
    onItemLongClick: ((MediaItem, Boolean) -> Unit)? = null,
    onViewAllCategory: (String) -> Unit = {},
    onCategoryVisiblePosition: (String, Int) -> Unit = { _, _ -> }
) {
    val mobileItemSpacing = 14.dp
    val bottomBarHeight = LocalBottomBarHeight.current
    val posterHero = com.arflix.tv.ui.components.rememberMobileHomeHeroStyle() == com.arflix.tv.ui.components.MobileHomeHeroStyle.POSTER
    val mobileListState = rememberLazyListState()
    val statusScrimScrollDistance = with(LocalDensity.current) { 72.dp.toPx() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroLayout = remember(maxWidth, maxHeight, bottomBarHeight, posterHero) {
            val poster = resolveMobileHeroLayout(
                availableWidthDp = maxWidth.value,
                availableHeightDp = (maxHeight - bottomBarHeight).coerceAtLeast(1.dp).value,
            )
            if (posterHero) poster else com.arflix.tv.ui.components.resolveImmersiveMobileHeroLayout(
                maxWidth.value, (maxHeight - bottomBarHeight).coerceAtLeast(1.dp).value)
        }
        LazyColumn(
            state = mobileListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp + LocalBottomBarInset.current),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
        // Hero carousel — profile/search row + banner card pager
        item(key = "mobile_hero", contentType = "mobile_hero") {
            MobileHeroCarousel(
                categories = categories,
                heroLayout = heroLayout,
                posterStyle = posterHero,
                cardLogoUrls = cardLogoUrls,
                cardImdbRatings = cardImdbRatings,
            heroTextlessArt = heroTextlessArt,
                currentProfile = currentProfile,
                onNavigateToSearch = onNavigateToSearch,
                onSwitchProfile = onSwitchProfile,
                onNavigateToSettings = onNavigateToSettings,
                onHeroOpen = onHeroOpen,
                onNavigateToDetails = onNavigateToDetails,
                onPreloadHeroImdbRatings = onPreloadHeroImdbRatings
            )
        }

        itemsIndexed(
            items = categories,
            key = { _, category -> stableHomeRowKey("mobile", category.id) },
            contentType = { _, _ -> "mobile_home_category_row" }
        ) { _, category ->
            val isContinueWatching = category.id == "continue_watching"
            val isRanked = category.title.contains("Top 10", ignoreCase = true)
            val isCollectionRow = category.id.startsWith("collection_row_")
            val rowKey = remember(category.id) { "home:${category.id}" }
            val rowUsePosterCards = rememberCatalogueRowLayoutMode(rowKey) == CardLayoutMode.POSTER
            val isPortrait = category.isPortrait(rowUsePosterCards)
            val isServiceRow = isCollectionRow && category.items.firstOrNull()?.status?.startsWith("collection:collection_service_") == true
            val rowMobileItemWidth = when {
                isServiceRow -> 112.dp
                isPortrait -> HOME_MOBILE_POSTER_CARD_WIDTH_DP.dp
                isContinueWatching -> HOME_MOBILE_LANDSCAPE_CARD_WIDTH_DP.dp
                else -> 180.dp
            }
            // The keyed lazy item saves this state across disposal and navigation.
            val rowState = rememberLazyListState()

            LaunchedEffect(rowState, category.id) {
                snapshotFlow {
                    rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                }
                    .distinctUntilChanged()
                    .collectLatest { lastVisible ->
                        if (lastVisible >= 0) {
                            onCategoryVisiblePosition(category.id, lastVisible)
                        }
                    }
            }

            val rowHasMore = categoryHasMoreMap[category.id] == true
            val showViewAll = remember(category.items, rowHasMore) {
                homeRowSupportsViewAll(category, rowHasMore)
            }

            Column(modifier = Modifier.padding(bottom = 0.dp)) {
                // Section title
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = contentStartPadding,
                            end = contentStartPadding,
                            bottom = 4.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = localizedCategoryTitle(category),
                        style = ArflixTypography.sectionTitle.copy(
                            fontSize = 20.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (showViewAll) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onViewAllCategory(category.id) }
                                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.home_view_all),
                                style = ArflixTypography.label.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                color = TextSecondary
                            )
                            Icon(
                                Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                                tint = TextSecondary, modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val isPortrait = if (isCollectionRow) {
                    category.items.firstOrNull()?.collectionTileShape == CollectionTileShape.POSTER
                } else {
                    rowUsePosterCards
                }
                val isRowSkeleton = category.items.isEmpty() || category.items.all { it.isPlaceholder }

                if (isRowSkeleton) {
                    // Render structured skeleton cards while category metadata is loading
                    LazyRow(
                        state = rowState,
                        modifier = Modifier.arvioDpadFocusGroup(),
                        contentPadding = PaddingValues(
                            start = contentStartPadding,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 4.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(mobileItemSpacing)
                    ) {
                        items(8, key = { "skeleton_${category.id}_$it" }, contentType = { "HomeScreen.rows" }) {
                            if (isPortrait) {
                                SkeletonPosterCard(width = rowMobileItemWidth)
                            } else {
                                SkeletonMediaCard(width = rowMobileItemWidth)
                            }
                        }
                    }
                } else {
                    val realItems = remember(category.items) {
                        category.items.filter { !it.isPlaceholder }
                    }
                    val itemKeys = remember(category.id, realItems) {
                        stableHomeRowItemKeys(category.id, realItems)
                    }

                    // Horizontal card row with touch scrolling
                    LazyRow(
                        state = rowState,
                        modifier = Modifier.arvioDpadFocusGroup(),
                        contentPadding = PaddingValues(
                            start = contentStartPadding,
                            end = 16.dp,
                            top = 4.dp,
                            bottom = 4.dp
                        ),
                        horizontalArrangement = Arrangement.spacedBy(mobileItemSpacing)
                    ) {
                        itemsIndexed(
                            realItems,
                            key = { index, _ -> itemKeys[index] },
                            contentType = { _, item -> "${item.mediaType.name}_mobile_card" }
                        ) { index, item ->
                            val currentItem = rememberUpdatedState(item)
                            val onCardClick = remember {
                                { onItemClick(currentItem.value) }
                            }
                            val onCardLongClick = if (onItemLongClick != null) {
                                remember {
                                    { onItemLongClick(currentItem.value, isContinueWatching) }
                                }
                            } else null

                            if (isRanked && index < 10) {
                                // A large outlined rank number beside the artwork, instead of a small ribbon.
                                val artworkHeight = if (isPortrait) rowMobileItemWidth * 1.5f else rowMobileItemWidth * (9f / 16f)
                                val rankInset = mobileRankInset(index + 1)
                                Box(
                                    modifier = Modifier.width(rowMobileItemWidth + rankInset)
                                ) {
                                    MobileRankNumber(
                                        rank = index + 1,
                                        modifier = Modifier.height(artworkHeight)
                                    )
                                    val cardLogoUrl = if (isCollectionRow) null else cardLogoUrls["${item.mediaType}_${item.id}"]
                                    ArvioMediaCard(
                                        item = item,
                                        width = rowMobileItemWidth,
                                        isLandscape = !isPortrait,
                                        logoImageUrl = cardLogoUrl,
                                        showProgress = false,
                                        showTitle = !item.collectionHideTitle,
                                        showSubtitle = category.id != TELEGRAM_GROUPS_ROW_ID,
                                        isFocusedOverride = false,
                                        enableSystemFocus = false,
                                        onFocused = {},
                                        onClick = onCardClick,
                                        onLongClick = onCardLongClick,
                                        modifier = Modifier.padding(start = rankInset)
                                    )
                                }
                            } else {
                                val cardLogoUrl = if (isCollectionRow) null else cardLogoUrls["${item.mediaType}_${item.id}"]
                                ArvioMediaCard(
                                    item = item,
                                    width = rowMobileItemWidth,
                                    isLandscape = !isPortrait,
                                    logoImageUrl = cardLogoUrl,
                                    showProgress = isContinueWatching,
                                    showTitle = !item.collectionHideTitle,
                                    showSubtitle = category.id != TELEGRAM_GROUPS_ROW_ID,
                                    isFocusedOverride = false,
                                    enableSystemFocus = false,
                                    onFocused = {},
                                    onClick = onCardClick,
                                    onLongClick = onCardLongClick,
                                )
                            }
                        }

                        if (showViewAll) {
                            // The "View all" card replaces the loading tail;
                            // the next page still loads as it scrolls into view.
                            item(key = "${category.id}_view_all", contentType = "view_all_card") {
                                HomeViewAllCard(
                                    width = rowMobileItemWidth,
                                    isLandscape = !isPortrait,
                                    isFocused = false,
                                    enableSystemFocus = false,
                                    onClick = { onViewAllCategory(category.id) }
                                )
                            }
                        } else if (rowHasMore) {
                            item(key = "${category.id}_loading_more", contentType = "loading_more_card") {
                                if (isPortrait) {
                                    SkeletonPosterCard(width = rowMobileItemWidth)
                                } else {
                                    SkeletonMediaCard(width = rowMobileItemWidth)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isSlowLoading) {
            item(key = "mobile_slow_loading_indicator", contentType = "mobile_slow_loading") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.home_still_loading_catalogue),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 14.sp
                    )
                    TextButton(onClick = onRetry) {
                        Text(stringResource(R.string.retry), color = Color(0xFF00F0D0), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        }
        // Rows scroll under the status bar: a solid band as tall as the bar, then a short fade.
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth()
            .graphicsLayer {
                val progress = if (mobileListState.firstVisibleItemIndex > 0) 1f
                    else (mobileListState.firstVisibleItemScrollOffset / statusScrimScrollDistance).coerceIn(0f, 1f)
                alpha = 0.35f + progress * 0.65f
            }) {
            Spacer(Modifier.fillMaxWidth().background(Color.Black).statusBarsPadding())
            Spacer(Modifier.fillMaxWidth().height(14.dp)
                .background(Brush.verticalGradient(0f to Color.Black, 1f to Color.Transparent)))
        }
    }
}

/** TV-optimized rows: D-pad controlled, viewport-constrained to bottom half of screen. */
@Composable
private fun TvHomeRowsLayer(
    categories: List<Category>,
    cardLogoUrls: Map<String, String>,
    focusState: HomeFocusState,
    limitRowsDuringStartup: Boolean,
    contentStartPadding: androidx.compose.ui.unit.Dp,
    fastScrollThresholdMs: Long,
    usePosterCards: Boolean,
    categoryHasMoreMap: Map<String, Boolean> = emptyMap(),
    smoothScrolling: Boolean = true,
    onLoadMoreCategory: (String) -> Unit = {},
    onItemFocusedPrefetch: (MediaItem) -> Unit = {},
    onViewAllCategory: (String) -> Unit = {},
    featuredTrailerKey: String? = null,
    reserveTrailerSpace: Boolean = featuredTrailerKey != null,
    featuredTrailerDelayMs: Long = 0L,
    featuredTrailerVolume: Float = 0f,
    onItemClick: (MediaItem) -> Unit
) {
    val currentRowIndex = focusState.currentRowIndex
    val rowWindowStart = remember(categories, currentRowIndex, limitRowsDuringStartup) {
        if (!limitRowsDuringStartup || categories.size <= 3) {
            0
        } else {
            currentRowIndex
                .coerceIn(0, (categories.size - 1).coerceAtLeast(0))
        }
    }
    val renderedCategories = remember(categories, rowWindowStart, limitRowsDuringStartup) {
        if (!limitRowsDuringStartup || categories.size <= 3) {
            categories
        } else {
            categories.subList(
                rowWindowStart,
                min(categories.size, rowWindowStart + 3)
            )
        }
    }
    val localCurrentRowIndex = (currentRowIndex - rowWindowStart)
        .coerceIn(0, (renderedCategories.size - 1).coerceAtLeast(0))

    var isFastScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(focusState) {
        snapshotFlow { focusState.lastNavEventTime }
            .distinctUntilChanged()
            .collectLatest { anchor ->
                if (anchor <= 0L) {
                    isFastScrolling = false
                    return@collectLatest
                }
                isFastScrolling = true
                delay(fastScrollThresholdMs)
                if (focusState.lastNavEventTime == anchor) {
                    isFastScrolling = false
                }
            }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 24.dp)
    ) {
        val normalRowsHeight = if (maxHeight < 600.dp) 238.dp else (maxHeight * 0.35f).coerceIn(260.dp, 340.dp)
        val rowsViewportHeight = if (reserveTrailerSpace) maxOf(284.dp, normalRowsHeight) else normalRowsHeight
        // Compose the row below the screen while idle, so stepping down shows a finished row
        // with its artwork instead of building it (and decoding its posters) mid-animation.
        val listState = rememberLazyListState(
            cacheWindow = remember(normalRowsHeight) { LazyLayoutCacheWindow(ahead = normalRowsHeight, behind = normalRowsHeight / 2) }
        )
        val listScrollFollower = remember { HomeScrollFollower(settleMillis = 260) }
        var appliedScrollReset by rememberSaveable { mutableIntStateOf(0) }
        var lastAppliedTargetIndex by remember { mutableIntStateOf(-1) }
        val targetIndex = localCurrentRowIndex.coerceIn(0, (renderedCategories.size - 1).coerceAtLeast(0))
        LaunchedEffect(targetIndex, focusState.scrollResetRequest) {
            val currentIndex = listState.firstVisibleItemIndex
            val currentOffset = listState.firstVisibleItemScrollOffset
            val initialPlacement = lastAppliedTargetIndex < 0
            if (currentIndex == targetIndex && currentOffset <= 2) {
                lastAppliedTargetIndex = targetIndex
                appliedScrollReset = focusState.scrollResetRequest
                return@LaunchedEffect
            }

            val recentUserNav = focusState.lastNavEventTime > 0L &&
                (SystemClock.elapsedRealtime() - focusState.lastNavEventTime) <= fastScrollThresholdMs
            if (!initialPlacement && !recentUserNav) return@LaunchedEffect

            val jumpDistance = abs(targetIndex - currentIndex)
            if (initialPlacement || jumpDistance > 7 || appliedScrollReset != focusState.scrollResetRequest) {
                listState.scrollToItem(index = targetIndex, scrollOffset = 0)
            } else {
                if (smoothScrolling) {
                    // One continuous motion that keeps its speed when Up/Down is pressed again.
                    listScrollFollower.scrollTo(listState, index = targetIndex, scrollOffset = 0)
                } else {
                    listState.animateScrollToItem(index = targetIndex, scrollOffset = 0)
                }
            }
            lastAppliedTargetIndex = targetIndex
            appliedScrollReset = focusState.scrollResetRequest
        }
        // Keep rows in the lower portion of the screen so hero metadata has dedicated space,
        // matching the separation used on Details.
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(rowsViewportHeight)
                .arvioManualBringIntoViewBoundary()
                .clipToBounds()
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = rowsViewportHeight),
                modifier = Modifier
                    .fillMaxSize()
                    .arvioDpadFocusGroup(enableFocusRestorer = false),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                itemsIndexed(
                    items = renderedCategories,
                    key = { _, category -> stableHomeRowKey("tv", category.id) },
                    contentType = { _, category ->
                        when {
                            category.id.startsWith("collection_row_") -> "home_collection_row"
                            category.title.contains("Top 10", ignoreCase = true) -> "home_ranked_row"
                            else -> "home_category_row"
                        }
                    }
                ) { index, category ->
                    val actualRowIndex = rowWindowStart + index
                    val rowIsFocused = !focusState.isSidebarFocused && actualRowIndex == focusState.currentRowIndex
                    val rowKey = remember(category.id) { "home:${category.id}" }
                    val rowUsePosterCards = rememberCatalogueRowLayoutMode(rowKey) == CardLayoutMode.POSTER
                    val rowHeight = if (rowIsFocused && reserveTrailerSpace) 284.dp else
                        if (category.isPortrait(rowUsePosterCards)) 245.dp else 202.dp
                    val onRowLoadMore = remember(category.id) {
                        { onLoadMoreCategory(category.id) }
                    }
                    val rowHasMore = categoryHasMoreMap[category.id] == true
                    val rowViewAllIndex = remember(category.items, rowHasMore) {
                        homeRowViewAllIndex(category, rowHasMore)
                    }
                    val onRowViewAll = remember(category.id) {
                        { onViewAllCategory(category.id) }
                    }
                    val onRowItemFocused = remember(actualRowIndex, category.id, categories) {
                        { item: MediaItem, itemIdx: Int ->
                            focusState.currentRowIndex = actualRowIndex
                            focusState.currentItemIndex = itemIdx
                            focusState.rowItemIndicesByCategoryId[category.id] = itemIdx
                            focusState.isSidebarFocused = false
                            focusState.lastNavEventTime = SystemClock.elapsedRealtime()
                            focusState.recordSelection(categories)
                        }
                    }
                    Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowHeight)
                        .testTag("home_row_${category.id}")
                        .clipToBounds()
                    ) {
                        ContentRow(
                            category = category,
                            scrollResetRequest = focusState.scrollResetRequest,
                            cardLogoUrls = cardLogoUrls,
                            isCurrentRow = rowIsFocused,
                            isRanked = category.title.contains("Top 10", ignoreCase = true),
                            usePosterCards = rowUsePosterCards,
                            startPadding = contentStartPadding,
                            categoryHasMore = rowHasMore,
                            smoothScrolling = smoothScrolling,
                            onLoadMore = onRowLoadMore,
                            showViewAll = rowViewAllIndex >= 0,
                            onViewAll = onRowViewAll,
                            focusedItemIndex = if (rowIsFocused) {
                                if (rowViewAllIndex >= 0 && focusState.currentItemIndex == rowViewAllIndex) {
                                    rowViewAllIndex
                                } else {
                                    clampHomeItemIndex(category.items, focusState.currentItemIndex)
                                }
                            } else {
                                -1
                            },
                            isFastScrolling = rowIsFocused && isFastScrolling,
                            featuredTrailerKey = if (rowIsFocused) featuredTrailerKey else null,
                            featuredTrailerDelayMs = featuredTrailerDelayMs,
                            featuredTrailerVolume = featuredTrailerVolume,
                            onItemClick = onItemClick,
                            onItemFocused = onRowItemFocused
                        )
                    }
                }
            }
        }
    }
}

/** Trailing card of a home row that opens the row's full grid ("View all"). */
@Composable
internal fun HomeViewAllCard(
    width: Dp,
    isLandscape: Boolean,
    isFocused: Boolean,
    enableSystemFocus: Boolean,
    onClick: () -> Unit
) {
    val shape = rememberArvioCardShape(ArvioSkin.radius.md)
    ArvioFocusableSurface(
        modifier = Modifier
            .width(width)
            .aspectRatio(if (isLandscape) 16f / 9f else 2f / 3f),
        shape = shape,
        // Dark enough to stay readable over bright hero backdrops.
        backgroundColor = Color.Black.copy(alpha = 0.6f),
        outlineColor = ArvioSkin.colors.focusOutline,
        outlineWidth = 2.5.dp,
        focusedScale = 1f,
        animateFocus = false,
        enableSystemFocus = enableSystemFocus,
        isFocusedOverride = isFocused,
        onClick = onClick
    ) { focused ->
        val contentColor = if (focused) Color.White else TextSecondary
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(if (isLandscape) 28.dp else 24.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.home_view_all),
                style = ArflixTypography.label,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun lockedHomeRailEndPadding(
    itemWidth: Dp,
    startPadding: Dp,
    minimum: Dp
): Dp {
    val configuration = LocalConfiguration.current
    return (configuration.screenWidthDp.dp - startPadding - itemWidth)
        .coerceAtLeast(minimum)
}

@Composable
private fun ArcticFuseRatingBadge(
    label: String,
    rating: String,
    backgroundColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .background(backgroundColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                text = label,
                style = ArflixTypography.caption.copy(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
            )
        }
        Text(
            text = rating,
            style = ArflixTypography.caption.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
            color = Color.White
        )
    }
}

@Composable
private fun PrimeLogo(modifier: Modifier = Modifier) {
    // Simple text-based logo for now, but blue "prime" with smile curve
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        // "prime" text
        Text(
            text = "prime",
            style = TextStyle(
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                color = PrimeBlue,
                letterSpacing = (-0.5).sp
            )
        )
        // Smile curve path could be drawn here, but text is sufficient for now
    }
}

@Composable
private fun IncludedWithPrimeBadge() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = PrimeBlue,
            modifier = Modifier
                .size(16.dp)
                .background(Color.Transparent) // No circle bg in screenshot, just check
        )
        Text(
            text = stringResource(R.string.included_with_prime),
            style = ArflixTypography.caption.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            ),
            color = TextPrimary
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MetaPill(text: String) {
    Box(
        modifier = Modifier
            .background(
                color = Color.White.copy(alpha = 0.2f),
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = ArflixTypography.caption.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            ),
            color = TextPrimary
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ImdbBadge(rating: String) {
    // Kept for compatibility but not strictly in new hero design
    Box(
        modifier = Modifier
            .background(
                color = Color(0xFFF5C518), // IMDb yellow
                shape = RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "IMDb",
                style = ArflixTypography.caption.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
            )
            Text(
                text = rating,
                style = ArflixTypography.caption.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black
                )
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ContentRow(
    category: Category,
    scrollResetRequest: Int = 0,
    cardLogoUrls: Map<String, String>,
    isCurrentRow: Boolean,
    isRanked: Boolean = false,
    usePosterCards: Boolean = false,
    startPadding: androidx.compose.ui.unit.Dp = 12.dp,
    categoryHasMore: Boolean = false,
    smoothScrolling: Boolean = true,
    heroShowsTitle: Boolean = false,
    onLoadMore: () -> Unit = {},
    showViewAll: Boolean = false,
    onViewAll: () -> Unit = {},
    focusedItemIndex: Int,
    isFastScrolling: Boolean,
    featuredTrailerKey: String? = null,
    featuredTrailerDelayMs: Long = 0L,
    featuredTrailerVolume: Float = 0f,
    onItemClick: (MediaItem) -> Unit,
    onItemFocused: (MediaItem, Int) -> Unit
) {
    val isCollectionRow = category.id.startsWith("collection_row_")
    // The hero names the focused service; on the tile the name would cover the service's own logo.
    val logoNamesTile = heroShowsTitle && category.id == "collection_row_service"
    // Group cards are chat pictures, not titles with a logo: they need their name under them.
    val isTelegramRow = category.id == TELEGRAM_GROUPS_ROW_ID
    val effectiveCategoryHasMore = !isCollectionRow && categoryHasMore
    val rowState = rememberLazyListState()
    val density = LocalDensity.current
    val isContinueWatching = category.id == "continue_watching"
    // Poster rows felt too tight vertically when focused. Instead of adding more
    // row spacing (which made the section layout feel loose), slightly reduce the
    // poster card width so the 1.05x focus zoom has more breathing room inside the
    // existing row spacing. ~5% smaller than before.
    val effectivePosterMode = category.isPortrait(usePosterCards)
    val cardAspectRatio = if (effectivePosterMode) 2f / 3f else 16f / 9f
    val itemWidth = if (effectivePosterMode) HOME_TV_POSTER_CARD_WIDTH_DP.dp else HOME_TV_LANDSCAPE_CARD_WIDTH_DP.dp
    val itemSpacing = 14.dp
    val itemsToRender = remember(category.items) {
        if (category.items.isEmpty()) {
            (1..8).map { index ->
                MediaItem(
                    id = -index,
                    title = "",
                    mediaType = MediaType.MOVIE,
                    isPlaceholder = true
                )
            }
        } else {
            navigableHomeItems(category.items)
        }
    }
    val itemKeys = remember(category.id, itemsToRender) {
        stableHomeRowItemKeys(category.id, itemsToRender)
    }
    val totalItems = itemsToRender.size
    val hasViewAllCard = showViewAll && itemsToRender.none { it.isPlaceholder }
    // Scroll and focus bounds include the trailing "View all" card when present.
    val railItemCount = totalItems + if (hasViewAllCard) 1 else 0
    val maxFirstIndex = remember(railItemCount) {
        (railItemCount - 1).coerceAtLeast(0)
    }
    val isScrollable = railItemCount > 1
    val hasFeaturedCard = !isContinueWatching && !isCollectionRow && !featuredTrailerKey.isNullOrBlank()
    // Include the title identity and trailer key: a refresh can replace the
    // item at the same index without changing the row's focus coordinates.
    val previewItem = itemsToRender.getOrNull(focusedItemIndex)
    val previewFocusedAtMs = remember(category.id, previewItem?.let { homeRowItemKey(it) }, isCurrentRow, focusedItemIndex) {
        SystemClock.elapsedRealtime()
    }
    val autoplayNotBeforeMs = previewFocusedAtMs + featuredTrailerDelayMs.coerceAtLeast(500L)
    val previewToken = "${category.id}:${previewItem?.mediaType}:${previewItem?.id}:$featuredTrailerKey"
    var featuredExpandedToken by remember { mutableStateOf<String?>(null) }
    val featuredExpanded = hasFeaturedCard && isCurrentRow &&
        featuredExpandedToken == previewToken && focusedItemIndex >= 0
    val context = LocalContext.current
    LaunchedEffect(previewToken, focusedItemIndex, isCurrentRow, featuredTrailerDelayMs) {
        featuredExpandedToken = null
        if (hasFeaturedCard && isCurrentRow && focusedItemIndex >= 0) {
            // Expand after a short stable focus, so the official player can
            // prepare during the remaining autoplay delay. Metadata arriving
            // later must not restart the full focus delay.
            delay((previewFocusedAtMs + 500L - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
            featuredExpandedToken = previewToken
        }
    }
    // Collection rails keep one anchored outline while their tiles animate underneath.
    // Handing it to an offscreen card mid-scroll makes Left briefly lose focus visually.
    val railFocusOverlayActive by remember(isCollectionRow, isCurrentRow, isScrollable, focusedItemIndex, totalItems, hasFeaturedCard) {
        derivedStateOf {
            isCurrentRow && isScrollable && focusedItemIndex in 0 until totalItems &&
                !hasFeaturedCard && (isCollectionRow ||
                    (focusedItemIndex == rowState.firstVisibleItemIndex &&
                        rowState.firstVisibleItemScrollOffset == 0))
        }
    }
    val focusedCardIndex = if (railFocusOverlayActive) {
        -1
    } else {
        focusedItemIndex
    }
    val railFocusShape = rememberArvioCardShape(ArvioSkin.radius.md)
    val railEndPadding = lockedHomeRailEndPadding(
        itemWidth = itemWidth,
        startPadding = startPadding,
        minimum = itemWidth + 30.dp
    )
    val latestOnItemClick = rememberUpdatedState(onItemClick)
    val latestOnItemFocused = rememberUpdatedState(onItemFocused)
    // Keep focused card anchored by scrolling the row on every focus change.
    // Use smooth scroll (animated) for D-pad moves to avoid abrupt jumps.
    var lastScrollIndex by remember { mutableIntStateOf(-1) }
    var lastScrollOffset by remember { mutableIntStateOf(-1) }
    val rowScrollFollower = remember { HomeScrollFollower(settleMillis = 240) }
    var appliedScrollReset by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(scrollResetRequest) {
        if (appliedScrollReset != scrollResetRequest) {
            rowState.scrollToItem(0)
            lastScrollIndex = -1
            lastScrollOffset = -1
            appliedScrollReset = scrollResetRequest
        }
    }
    LaunchedEffect(isCurrentRow, category.id) {
        lastScrollIndex = -1
        lastScrollOffset = -1
    }
    LaunchedEffect(isCurrentRow, focusedItemIndex, railItemCount) {
        if (!isCurrentRow || focusedItemIndex < 0 || totalItems == 0) return@LaunchedEffect

        val currentFirstIndex = rowState.firstVisibleItemIndex.coerceAtMost(maxFirstIndex)
        val currentFirstOffset = rowState.firstVisibleItemScrollOffset
        // TV rows should behave like a stable focus rail: the focused tile stays
        // in the first visible slot while D-pad Right moves the row underneath it.
        // Allowing a leading comfort item made focus sit on the second tile.
        val scrollTargetIndex = when {
            !isScrollable || lastScrollIndex == -1 -> focusedItemIndex.coerceAtMost(maxFirstIndex)
            focusedItemIndex != currentFirstIndex -> focusedItemIndex.coerceAtLeast(0)
            else -> currentFirstIndex
        }.coerceAtMost(maxFirstIndex)

        val extraOffset = 0

        if (lastScrollIndex == scrollTargetIndex && currentFirstIndex == scrollTargetIndex &&
            abs(currentFirstOffset - extraOffset) <= 1) return@LaunchedEffect
        val isFirstScroll = lastScrollIndex == -1
        lastScrollIndex = scrollTargetIndex
        lastScrollOffset = extraOffset

        if (isFirstScroll) {
            // First time we jump directly to the correct position (no animation)
            rowState.scrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
            return@LaunchedEffect
        }

        val currentLastIndex = rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: currentFirstIndex
        val targetOutsideViewport = focusedItemIndex < currentFirstIndex || focusedItemIndex > currentLastIndex
        val jumpDistance = abs(scrollTargetIndex - currentFirstIndex)
        val offsetDelta = abs(extraOffset - currentFirstOffset)
        if (jumpDistance > 7) {
            rowState.scrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
        } else if (
            scrollTargetIndex != currentFirstIndex ||
            targetOutsideViewport ||
            offsetDelta > 1
        ) {
            if (smoothScrolling) {
                // Follows the live layout, so a card folding shut while the row moves needs
                // no corrective jump at the end, and a held key bends the motion instead of
                // restarting it.
                rowScrollFollower.scrollTo(rowState, index = scrollTargetIndex, scrollOffset = extraOffset)
            } else {
                rowState.animateScrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
            }
        } else {
            rowState.scrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
        }
    }

    Column(
        modifier = Modifier
            .padding(bottom = 12.dp)
    ) {
        // Section title - clean white text, aligned with cards
        Row(
            modifier = Modifier.padding(start = startPadding, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (heroShowsTitle) {
                CinematicRowTitle(localizedCategoryTitle(category))
            } else {
                Text(
                    text = localizedCategoryTitle(category),
                    style = ArflixTypography.sectionTitle.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        shadow = Shadow(
                            color = Color.Black.copy(alpha = 0.8f),
                            offset = androidx.compose.ui.geometry.Offset(1f, 1f),
                            blurRadius = 4f
                        )
                    ),
                    color = Color.White
                )
            }
        }

        // Cards row - clipped to hide previous items when scrolling
        val clipModifier = if (isContinueWatching) Modifier else Modifier.clipToBounds()
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .arvioManualBringIntoViewBoundary()
                .then(clipModifier)
        ) {
            LazyRow(
                state = rowState,
                modifier = Modifier.testTag("home_rail_${category.id}")
                    .arvioDpadFocusGroup(enableFocusRestorer = false),
                contentPadding = PaddingValues(
                    start = startPadding,
                    end = railEndPadding,
                    top = 8.dp,
                    bottom = 8.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                userScrollEnabled = false
            ) {
                itemsIndexed(
                    itemsToRender,
                    key = { index, _ -> itemKeys[index] },
                    contentType = { index, item ->
                        when {
                            item.isPlaceholder -> "placeholder_card"
                            isCollectionRow -> "collection_tile"
                            isRanked && index < 10 -> "${item.mediaType.name}_ranked_card"
                            else -> "${item.mediaType.name}_card"
                        }
                    }
                ) { index, item ->
                if (!item.isPlaceholder && effectiveCategoryHasMore && index >= itemsToRender.size - 5) {
                    LaunchedEffect(itemsToRender.size) {
                        onLoadMore()
                    }
                }
                val itemIsFocused = isCurrentRow && index == focusedCardIndex
                val currentItem = rememberUpdatedState(item)
                val onCardFocused = remember(index) {
                    { latestOnItemFocused.value(currentItem.value, index) }
                }
                val onCardClick = remember {
                    { latestOnItemClick.value(currentItem.value) }
                }
                if (isRanked && index < 10) {
                    val cardLogoUrl = if (isCollectionRow) null else cardLogoUrls["${item.mediaType}_${item.id}"]
                    val rankedExpanded = hasFeaturedCard && itemIsFocused && featuredExpanded
                    // Folds open and shut with the same curve, so leaving the card is one motion
                    // too. The row scroll follows the live width, so it needs no correction.
                    val rankedWidth by animateDpAsState(
                        targetValue = if (rankedExpanded) 360.dp else itemWidth,
                        animationSpec = if (rankedExpanded) Motion.enter(FEATURED_CARD_OPEN_MS) else Motion.exit(FEATURED_CARD_CLOSE_MS),
                        label = "rankedFeaturedCardWidth"
                    )
                    if (rankedExpanded || rankedWidth > itemWidth + 0.5.dp) {
                        val expandedWidth = rankedWidth
                        Box(modifier = Modifier.width(expandedWidth)) {
                            FeaturedMediaCard(
                                item = item,
                                width = expandedWidth,
                                height = if (effectivePosterMode) {
                                    val progress = ((expandedWidth.value - itemWidth.value) / (360f - itemWidth.value)).coerceIn(0f, 1f)
                                    (157.5f + 45f * progress).dp
                                } else (expandedWidth * (9f / 16f)).coerceAtMost(202.5.dp),
                                artworkWidth = 360.dp,
                                trailerKey = featuredTrailerKey.takeIf { rankedExpanded },
                                trailerDelayMs = 0L,
                                trailerVolume = featuredTrailerVolume,
                                autoplayNotBeforeMs = autoplayNotBeforeMs,
                                isFocused = rankedExpanded,
                                onClick = onCardClick,
                            )

                        }
                    } else {
                        // Collapsed: plain constant width — no animation state, no frame delay.
                        // The LazyRow item is immediately itemWidth, same as non-ranked cards,
                        // so the scroll delta is always computed against the correct layout.
                        Box(modifier = Modifier.width(itemWidth)) {
                            ArvioMediaCard(
                                item = item,
                                width = itemWidth,
                                isLandscape = !effectivePosterMode,
                                logoImageUrl = cardLogoUrl,
                                showLogoImage = true,
                                raiseOnFocus = !isFastScrolling,
                                showProgress = false,
                                showTitle = (isCollectionRow && !item.collectionHideTitle && !logoNamesTile) || isTelegramRow,
                                showSubtitle = !isTelegramRow,
                                isFocusedOverride = itemIsFocused && !railFocusOverlayActive,
                                focusedScale = 1f,
                                enableFocusedImageSwap = !isCollectionRow && !isFastScrolling,
                                animateFocus = false,
                                enableSystemFocus = false,
                                onFocused = onCardFocused,
                                onClick = onCardClick,
                            )
                            TopRankRibbon(
                                rank = index + 1,
                                isFocused = itemIsFocused,
                                compact = !effectivePosterMode,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .zIndex(2f)
                                    .padding(start = 8.dp)
                            )
                        }
                    }
                } else {
                    val cardLogoUrl = if (isCollectionRow) null else cardLogoUrls["${item.mediaType}_${item.id}"]
                    val cardExpanded = hasFeaturedCard && itemIsFocused && featuredExpanded
                    val animatedCardWidth by animateDpAsState(
                        targetValue = if (cardExpanded) 360.dp else itemWidth,
                        animationSpec = if (cardExpanded) Motion.enter(FEATURED_CARD_OPEN_MS) else Motion.exit(FEATURED_CARD_CLOSE_MS),
                        label = "featuredCardWidth"
                    )
                    if (cardExpanded || animatedCardWidth > itemWidth + 0.5.dp) {
                        FeaturedMediaCard(
                            item = item,
                            width = animatedCardWidth,
                            height = if (effectivePosterMode) {
                                    val progress = ((animatedCardWidth.value - itemWidth.value) / (360f - itemWidth.value)).coerceIn(0f, 1f)
                                    (157.5f + 45f * progress).dp
                                } else (animatedCardWidth * (9f / 16f)).coerceAtMost(202.5.dp),
                            artworkWidth = 360.dp,
                            trailerKey = featuredTrailerKey.takeIf { cardExpanded },
                            trailerDelayMs = 0L,
                            trailerVolume = featuredTrailerVolume,
                            autoplayNotBeforeMs = autoplayNotBeforeMs,
                            isFocused = cardExpanded,
                            onClick = onCardClick,
                        )
                    } else {
                        // Normal card — not focused, not yet expanded, or hasFeaturedCard off
                        ArvioMediaCard(
                            item = item,
                            width = itemWidth,
                            isLandscape = !effectivePosterMode,
                            logoImageUrl = cardLogoUrl,
                            showLogoImage = true,
                            raiseOnFocus = !isFastScrolling,
                            showProgress = isContinueWatching,
                            showTitle = (isCollectionRow && !item.collectionHideTitle && !logoNamesTile) || isTelegramRow,
                            showSubtitle = !isTelegramRow,
                            isFocusedOverride = itemIsFocused && !railFocusOverlayActive,
                            focusedScale = 1f,
                            enableFocusedImageSwap = !isCollectionRow && !isFastScrolling,
                            animateFocus = false,
                            enableSystemFocus = false,
                            onFocused = onCardFocused,
                            onClick = onCardClick,
                        )
                    }
                }
                }
                if (hasViewAllCard) {
                    item(key = "${category.id}_view_all", contentType = "view_all_card") {
                        HomeViewAllCard(
                            width = itemWidth,
                            isLandscape = !effectivePosterMode,
                            isFocused = isCurrentRow && focusedItemIndex == totalItems,
                            enableSystemFocus = false,
                            onClick = onViewAll
                        )
                    }
                }
            }
            if (railFocusOverlayActive) {
                ArvioFocusableSurface(
                    modifier = Modifier
                        .padding(start = startPadding, top = 8.dp)
                        .width(itemWidth)
                        .aspectRatio(cardAspectRatio)
                        .testTag("home_focus_${category.id}")
                        .zIndex(4f),
                    shape = railFocusShape,
                    backgroundColor = Color.Transparent,
                    outlineColor = ArvioSkin.colors.focusOutline,
                    outlineWidth = 2.5.dp,
                    focusedScale = 1f,
                    pressedScale = com.arflix.tv.ui.theme.Motion.PRESSED_SCALE,
                    animateFocus = false,
                    enableSystemFocus = false,
                    isFocusedOverride = true
                ) {
                    // Empty by design: this keeps the D-pad focus ring anchored to
                    // the first rail slot while the selected item scrolls under it.
                }
            }
        }  // Close Box
    }  // Close Column
}

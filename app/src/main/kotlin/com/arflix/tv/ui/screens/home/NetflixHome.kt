package com.arflix.tv.ui.screens.home

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListPrefetchScope
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.foundation.lazy.layout.NestedPrefetchScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.offset
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import com.arflix.tv.R
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.repository.KidsStarterCatalogs
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.isPortrait
import com.arflix.tv.ui.components.AppTopBarHeight
import com.arflix.tv.ui.components.slideWithTopBar
import com.arflix.tv.ui.components.CardLayoutMode
import com.arflix.tv.ui.components.CardClearLogo
import com.arflix.tv.ui.components.ChannelPictureCard
import com.arflix.tv.ui.components.rememberChannelPicture
import com.arflix.tv.ui.components.HomeCardPictures
import com.arflix.tv.ui.components.TrailerPlayer
import com.arflix.tv.ui.components.WatchedBadge
import com.arflix.tv.ui.components.MediaCard
import com.arflix.tv.ui.components.rememberCatalogueRowLayoutMode
import com.arflix.tv.ui.skin.CardCornerRadius
import com.arflix.tv.ui.skin.focusRingColor
import com.arflix.tv.ui.skin.trackFocusedCard
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.util.TmdbImageSizing
import com.arflix.tv.util.parseRatingValue
import com.arflix.tv.ui.components.ImdbSvgRatingBadge
import coil.imageLoader
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates

private const val NETFLIX_RAIL_MORPH_MS = 280

/** Space between two cards of a row. */
private val NETFLIX_CARD_GAP = 12.dp

/** Spring (1/s) of a step left/right: the picture crosses the wide window in about 320 ms. */
private const val NETFLIX_WINDOW_SPRING = 21f

/** How far the picture underneath moves, and how dark it gets, while the next one passes over it. */
private const val NETFLIX_PICTURE_LAG = 0.45f

/** Cards of a Home row built ahead of time when the row itself is prefetched: one TV screen's worth. */
private const val HOME_ROW_NESTED_PREFETCH_CARDS = 6
/** One curve for every part of a row move (scroll, card size, spacing, description), so they land together. */
private val NetflixMotionEasing = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0f, 0f, 1f)
/** One step of a held Left/Right: the key repeat and the rail glide share this pace. */
internal const val NETFLIX_HOLD_STEP_MS = 150L
/** A rail asks for its next page this many cards before its end. */
private const val HOME_ROW_LOAD_AHEAD_ITEMS = 12
/** Margin past the vertical scroll before a row that left through the top collapses. */
private const val NETFLIX_COLLAPSE_SETTLE_MS = 80
/** Resting row titles draw at 17sp of the focused row's 20sp. */
/** Focus scale and description fade: short, so a held key never queues animations. */
private const val NETFLIX_FOCUS_MS = 180
/** Zoom of the in-card trailer, past the letterbox bars most trailers carry. */
private const val NETFLIX_CARD_TRAILER_ZOOM = 1.3f

/** Share of the screen height a Home row's cards take; 0.41 is 221 dp at 1080p. */
internal const val NETFLIX_CARD_HEIGHT_FRACTION = 0.41f

/** The clear logo on an open card, as shares of the card's width and height. */
internal const val NETFLIX_CARD_LOGO_WIDTH_FRACTION = 0.25f
internal const val NETFLIX_CARD_LOGO_HEIGHT_FRACTION = 0.16f
/** The same under a hero that carries the title in large already: about 79 by 28 dp at 1080p. */
private const val NETFLIX_CARD_COMPACT_LOGO_WIDTH_FRACTION = 0.2f
private const val NETFLIX_CARD_COMPACT_LOGO_HEIGHT_FRACTION = 0.125f

/** Landscape cards are this many times the row's card height wide, never narrower than before. */
internal const val NETFLIX_LANDSCAPE_CARD_WIDTH_FACTOR = 1.15f

/** Share of the opening that the poster takes to dissolve into the wide picture. */
internal const val NETFLIX_POSTER_DISSOLVE_SHARE = 0.6f
/**
 * Height every row reserves under its cards for the focused title's description:
 * 12 dp gap, the 18 dp metadata line, 4 dp spacing and three 15.5 dp overview lines.
 */
private val NETFLIX_DESCRIPTION_SLOT = 81.dp

/** How long a card's wide picture takes to change into another picture of the title. */
private const val NETFLIX_PICTURE_SWAP_MS = 420

/** Lines the open card's overview may take below the row. */
private const val NETFLIX_CARD_OVERVIEW_LINES = 3

/** A row's title above its cards (20 sp text and its 8 dp gap). */
private val CINEMATIC_ROW_TITLE_HEIGHT = 36.dp
/** How much of the next row shows below the focused one: its whole title and the top of its cards. */
private val CINEMATIC_NEXT_ROW_PEEK = 34.dp
internal val CINEMATIC_HERO_TEXT_WIDTH = 580.dp

/** Lines the billboard's overview may take. */
private const val NETFLIX_BILLBOARD_OVERVIEW_LINES = 4

/** What the Netflix-style TV Home draws beyond the classic rows. Null selects the classic Home. */
@Immutable
internal data class NetflixHomeContent(
    val billboardItem: MediaItem?,
    val billboardLogoUrl: String?,
    val billboardTrailerKey: String?,
    /** The ViewModel hero: the focused card with its loaded details (overview, runtime...). */
    val featuredItem: MediaItem?,
    val cardTrailerKey: String?,
    val cardTrailerDelayMs: Long,
    val trailerVolume: Float,
    /** The ViewModel hero's overview; for a channel, the programme on air. */
    val featuredOverview: String? = null,
    /**
     * The hero preview player while a channel is the hero ([channelPreviewItem]). Channel
     * cards share one surface on it: many IPTV streams rarely send keyframes, so moving the
     * decoder to a new surface would leave the video black under playing audio.
     */
    val channelPreviewPlayer: androidx.media3.exoplayer.ExoPlayer? = null,
    val channelPreviewItem: MediaItem? = null,
    /** The channel whose last picture is kept while it previews. */
    val channelPreviewPictureId: String? = null,
    /** Home finished loading with no billboard candidate: collapse the slot instead of a black box. */
    val billboardHidden: Boolean = false,
    /**
     * The "For you" mix the user browses with Left/Right. Empty keeps the single-title
     * billboard with Play and More info (service pages).
     */
    val billboardSlides: List<NetflixBillboardSlide> = emptyList(),
    val billboardSlideIndex: Int = 0,
    /** "24h" or "12h", the profile's clock setting, for kick-off times on game slides. */
    val clockFormat: String = "24h",
    /**
     * Set for the card Home with a hero background: no banner, the focused title is drawn
     * full screen behind the rows (by Home) and its details sit above the focused row.
     */
    val cinematic: CinematicHeroContent? = null,
) {
    val billboardSlide: NetflixBillboardSlide? get() = billboardSlides.getOrNull(billboardSlideIndex)
    val hasBillboard: Boolean get() = billboardItem != null || billboardSlide != null
}

private val NETFLIX_BILLBOARD_TOP10_IDS = setOf("top10_movies_today", "top10_shows_today")
private val NETFLIX_BILLBOARD_TRENDING_IDS = setOf("trending_movies", "trending_tv")
private val NETFLIX_BILLBOARD_KIDS_IDS = setOf(
    KidsStarterCatalogs.ROW_MOVIES, KidsStarterCatalogs.ROW_ANIMATED,
    KidsStarterCatalogs.ROW_SHOWS, KidsStarterCatalogs.ROW_FAMILY_SHOWS
)

/**
 * Billboard candidates: today's Top 10 and the trending movies and series together, ranked
 * by position across the rows (each row's #1, then each row's #2, ...), so the pool is the
 * most popular titles of the day and is large enough to vary between visits. When those
 * rows are hidden, any other Top 10 row, then the kids starter rows. Those exist
 * on a kids profile, where the age filter can empty every Top 10 and trending row and an
 * empty candidate list left a black billboard. Last, any other row except Continue
 * Watching, for profiles whose Home has none of those rows (only collections and addon
 * catalogs); special items (channels, collections, sports) are filtered out per item.
 */
internal fun netflixBillboardCandidates(
    categories: List<Category>,
    isSpecialItem: (MediaItem) -> Boolean
): List<MediaItem> {
    // Round-robin over the rows by rank, so the best of every row comes first.
    fun itemsOf(rows: List<Category>): List<MediaItem> {
        val longest = rows.maxOfOrNull { it.items.size } ?: 0
        return (0 until longest).asSequence()
            .flatMap { rank -> rows.asSequence().mapNotNull { it.items.getOrNull(rank) } }
            .filter { isActionableHomeItem(it) && !isSpecialItem(it) && !it.backdrop.isNullOrBlank() }
            .distinctBy { homeRowItemKey(it) }
            .toList()
    }

    val isOtherTop10 = { category: Category ->
        category.id.contains("top10", ignoreCase = true) ||
            category.title.contains("Top 10", ignoreCase = true)
    }
    return sequenceOf<(Category) -> Boolean>(
        { it.id in NETFLIX_BILLBOARD_TOP10_IDS || it.id in NETFLIX_BILLBOARD_TRENDING_IDS },
        isOtherTop10,
        { it.id in NETFLIX_BILLBOARD_KIDS_IDS },
        { it.id != "continue_watching" }
    )
        .map { matches -> itemsOf(categories.filter(matches)) }
        .firstOrNull { it.isNotEmpty() }
        .orEmpty()
}

/** How many of the top-ranked candidates a visit picks from. */
private const val NETFLIX_BILLBOARD_POOL = 16
/** Titles shown on recent visits that are skipped while others are available. */
internal const val NETFLIX_BILLBOARD_HISTORY = 24

/**
 * Picks the billboard title for a visit: a random one of the [NETFLIX_BILLBOARD_POOL]
 * best-ranked candidates that were not shown in the [recent] visits. Only when every
 * candidate was shown recently does a recent one come back.
 */
internal fun chooseNetflixBillboard(
    candidates: List<MediaItem>, recent: List<String>, random: kotlin.random.Random = kotlin.random.Random
): MediaItem {
    val recentKeys = recent.toHashSet()
    val fresh = candidates.filterNot { homeRowItemKey(it) in recentKeys }
    return fresh.ifEmpty { candidates }.take(NETFLIX_BILLBOARD_POOL).random(random)
}

/** The billboard titles of recent visits, newest last, per profile. */
internal object NetflixBillboardHistory {
    private const val PREFS = "netflix_billboard_history"

    fun read(context: android.content.Context, profileId: String?): List<String> =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getString(profileId ?: "default", null)
            ?.split('\n')?.filter { it.isNotBlank() }
            .orEmpty()

    fun record(context: android.content.Context, profileId: String?, key: String) {
        val history = (read(context, profileId).filterNot { it == key } + key).takeLast(NETFLIX_BILLBOARD_HISTORY)
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .putString(profileId ?: "default", history.joinToString("\n")).apply()
    }
}

internal fun stableNetflixBillboard(previous: MediaItem?, candidates: List<MediaItem>, pick: (List<MediaItem>) -> MediaItem): MediaItem? =
    previous?.let { selected -> candidates.firstOrNull { homeRowItemKey(it) == homeRowItemKey(selected) } ?: selected }
        ?: candidates.takeIf { it.isNotEmpty() }?.let(pick)

/**
 * D-pad handling the Netflix layout adds on top of the classic Home: the billboard is a
 * focus stop between the top bar and the first row. Returns null for keys it leaves to
 * the classic handler.
 */
internal fun handleNetflixHomeKey(
    event: KeyEvent,
    netflix: NetflixHomeContent,
    focusState: HomeFocusState,
    categories: List<Category>,
    isRtl: Boolean,
    onBillboardOpen: (MediaItem, Boolean) -> Unit,
    onOpenContextMenu: (MediaItem, Boolean) -> Unit,
    onBillboardSlideOpen: (NetflixBillboardSlide) -> Unit = {}
): Boolean? {
    val keyDown = event.type == KeyEventType.KeyDown
    val isSelect = event.key == Key.Enter || event.key == Key.DirectionCenter
    val isBack = event.key == Key.Back || event.key == Key.Escape
    val now = SystemClock.elapsedRealtime()
    val billboardFocused = focusState.isHeroFocused && !focusState.isSidebarFocused

    if (billboardFocused && netflix.billboardSlides.isNotEmpty()) {
        return handleNetflixBillboardSlideKey(event, netflix, focusState, categories, isRtl, now, onBillboardOpen, onBillboardSlideOpen)
    }

    if (billboardFocused) {
        if (!keyDown) return if (isSelect) true else null
        return when (event.key) {
            Key.DirectionLeft, Key.DirectionRight -> {
                val forward = (event.key == Key.DirectionRight) != isRtl
                focusState.heroButtonIndex = if (forward) 1 else 0
                focusState.userHasNavigated = true
                focusState.lastNavEventTime = now
                true
            }
            Key.DirectionUp -> {
                focusState.userHasNavigated = true
                focusState.isSidebarFocused = true
                focusState.lastNavEventTime = now
                true
            }
            Key.DirectionDown -> {
                val firstRow = categories.firstOrNull() ?: return true
                focusState.userHasNavigated = true
                focusState.isHeroFocused = false
                focusState.currentRowIndex = 0
                // Catalog refreshes reconcile focus to the preferred row: make it this one.
                focusState.preferredCategoryId = firstRow.id
                focusState.currentItemIndex = focusState.restoredItemIndex(
                    firstRow,
                    focusState.rowItemIndicesByCategoryId[firstRow.id] ?: 0
                )
                focusState.lastNavEventTime = now
                true
            }
            Key.Enter, Key.DirectionCenter -> {
                if (event.nativeKeyEvent.repeatCount == 0) {
                    netflix.billboardItem?.takeIf { isActionableHomeItem(it) }
                        ?.let { onBillboardOpen(it, focusState.heroButtonIndex == 0) }
                }
                true
            }
            Key.Menu, Key.Info -> {
                netflix.billboardItem?.takeIf { isActionableHomeItem(it) }
                    ?.let { onOpenContextMenu(it, false) }
                true
            }
            Key.Back, Key.Escape -> {
                focusState.isSidebarFocused = true
                true
            }
            else -> null
        }
    }

    if (!keyDown) return null

    // The top bar above the billboard: Down returns to the billboard, not a row.
    if (focusState.isSidebarFocused && focusState.isHeroFocused && event.key == Key.DirectionDown) {
        focusState.isSidebarFocused = false
        focusState.lastNavEventTime = now
        return true
    }

    // A row: Up from the first row and Back both scroll back to the billboard.
    val rowFocused = !focusState.isSidebarFocused && !focusState.isHeroFocused
    val toBillboard = (event.key == Key.DirectionUp && focusState.currentRowIndex == 0) || isBack
    if (rowFocused && toBillboard && netflix.hasBillboard) {
        categories.getOrNull(focusState.currentRowIndex)?.id?.let { categoryId ->
            focusState.rowItemIndicesByCategoryId[categoryId] = focusState.currentItemIndex
        }
        focusState.recordSelection(categories)
        focusState.userHasNavigated = true
        focusState.isHeroFocused = true
        focusState.heroButtonIndex = 0
        focusState.billboardTrailerRequested = false
        focusState.lastNavEventTime = now
        return true
    }
    return null
}

/**
 * Keys on the "For you" billboard: Left/Right browse the slides, OK runs the slide's action
 * (on release, so holding OK can open More info instead), Menu plays the title's trailer.
 */
private fun handleNetflixBillboardSlideKey(
    event: KeyEvent,
    netflix: NetflixHomeContent,
    focusState: HomeFocusState,
    categories: List<Category>,
    isRtl: Boolean,
    now: Long,
    onBillboardOpen: (MediaItem, Boolean) -> Unit,
    onBillboardSlideOpen: (NetflixBillboardSlide) -> Unit
): Boolean? {
    val slides = netflix.billboardSlides
    val slide = netflix.billboardSlide ?: slides.first()
    val keyDown = event.type == KeyEventType.KeyDown
    val isSelect = event.key == Key.Enter || event.key == Key.DirectionCenter
    if (isSelect) {
        if (keyDown) {
            if (event.nativeKeyEvent.repeatCount == 0) {
                focusState.billboardSelectDown = true
                focusState.billboardSelectHandled = false
            } else if (focusState.billboardSelectDown && !focusState.billboardSelectHandled) {
                // Held: More info for a title. Games and stories have one action only.
                focusState.billboardSelectHandled = true
                slide.item?.takeIf { isActionableHomeItem(it) }?.let { onBillboardOpen(it, false) }
                    ?: onBillboardSlideOpen(slide)
            }
            return true
        }
        // Released: a press that started elsewhere (another screen) does nothing here.
        if (focusState.billboardSelectDown && !focusState.billboardSelectHandled) {
            val item = slide.item
            if (item != null) {
                if (isActionableHomeItem(item)) onBillboardOpen(item, slide.plays)
            } else onBillboardSlideOpen(slide)
        }
        focusState.billboardSelectDown = false
        focusState.billboardSelectHandled = false
        return true
    }
    if (!keyDown) return null
    return when (event.key) {
        Key.DirectionLeft, Key.DirectionRight -> {
            val forward = (event.key == Key.DirectionRight) != isRtl
            val current = netflix.billboardSlideIndex.coerceIn(0, slides.lastIndex)
            // Wraps around, so the mix is a loop rather than a dead end.
            val next = if (forward) (current + 1) % slides.size else (current - 1 + slides.size) % slides.size
            focusState.billboardSlideKey = slides[next].key
            focusState.billboardTrailerRequested = false
            focusState.userHasNavigated = true
            focusState.lastNavEventTime = now
            true
        }
        Key.DirectionUp -> {
            focusState.billboardTrailerRequested = false
            focusState.userHasNavigated = true
            focusState.isSidebarFocused = true
            focusState.lastNavEventTime = now
            true
        }
        Key.DirectionDown -> {
            val firstRow = categories.firstOrNull() ?: return true
            focusState.billboardTrailerRequested = false
            focusState.userHasNavigated = true
            focusState.isHeroFocused = false
            focusState.currentRowIndex = 0
            focusState.preferredCategoryId = firstRow.id
            focusState.currentItemIndex = focusState.restoredItemIndex(
                firstRow,
                focusState.rowItemIndicesByCategoryId[firstRow.id] ?: 0
            )
            focusState.lastNavEventTime = now
            true
        }
        Key.Menu, Key.Info -> {
            if (slide.item != null) focusState.billboardTrailerRequested = !focusState.billboardTrailerRequested
            true
        }
        Key.Back, Key.Escape -> {
            focusState.billboardTrailerRequested = false
            focusState.isSidebarFocused = true
            true
        }
        else -> null
    }
}

/** Where the focused row's title starts once the top bar is away. */
private val HOME_ROWS_TOP_WITHOUT_BAR = 24.dp

/** TV rows for the Netflix layout: the billboard scrolls with the rows as their first item. */
@Composable
internal fun NetflixTvHomeRowsLayer(
    categories: List<Category>,
    cardLogoUrls: Map<String, String>,
    focusState: HomeFocusState,
    contentStartPadding: Dp,
    categoryHasMoreMap: Map<String, Boolean>,
    smoothScrolling: Boolean,
    onLoadMoreCategory: (String) -> Unit,
    onViewAllCategory: (String) -> Unit,
    netflix: NetflixHomeContent,
    isSpecialItem: (MediaItem) -> Boolean,
    onItemClick: (MediaItem) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenHeight = maxHeight
        val topInset = AppTopBarHeight + 6.dp
        // About 70% of the screen, leaving the first row's title and the top of
        // its cards peeking below it.
        val billboardHeight = (maxHeight - topInset - 70.dp).coerceAtLeast(200.dp)
        // Focused-row card height: room for the row title above, the description
        // below and a peek of the next row. The open card is 16:9 at this height.
        val cinematic = netflix.cinematic
        // The same card size as the card Home with the banner.
        val bigCardHeight = (maxHeight * NETFLIX_CARD_HEIGHT_FRACTION).coerceIn(150.dp, 330.dp)
        // With a hero background the focused row sits low: its title and cards, then a peek
        // of the next row's title. Everything above is the hero's.
        val rowsTop = if (cinematic != null) {
            (maxHeight - CINEMATIC_ROW_TITLE_HEIGHT - bigCardHeight - CINEMATIC_NEXT_ROW_PEEK)
                .coerceAtLeast(topInset + 150.dp)
        } else topInset
        @OptIn(ExperimentalFoundationApi::class)
        val listState = rememberLazyListState(prefetchStrategy = remember { NetflixNextRowPrefetchStrategy() })
        val targetIndex = if (focusState.isHeroFocused) 0 else focusState.currentRowIndex + 1
        val focusedRowId = if (focusState.isHeroFocused) null else categories.getOrNull(focusState.currentRowIndex)?.id
        var appliedTarget by remember { mutableIntStateOf(-1) }
        var appliedScrollReset by rememberSaveable { mutableIntStateOf(0) }
        val verticalGlide = remember { RailGlide() }
        val verticalAnimation = remember { mutableStateOf(false) }
        var verticalAnimating by verticalAnimation
        val verticalHold = focusState.verticalHold
        LaunchedEffect(targetIndex, focusedRowId, focusState.scrollResetRequest, verticalHold) {
            val previousTarget = appliedTarget
            val reset = appliedScrollReset != focusState.scrollResetRequest
            appliedTarget = targetIndex
            appliedScrollReset = focusState.scrollResetRequest
            // A row just outside the screen is laid out first, so a held key never outruns the list.
            val target = if (!reset && previousTarget >= 0 && abs(targetIndex - previousTarget) <= 4) {
                listState.revealItem(targetIndex)
            } else null
            if (target != null) {
                // Stays set when a newer step cancels this one: that step's glide clears it.
                verticalAnimating = true
                verticalGlide.run(target.distance, verticalHold) { distance ->
                    listState.requestScrollToItem(targetIndex, -distance.roundToInt())
                }
            } else {
                verticalGlide.stop()
                listState.scrollToItem(targetIndex)
            }
            // While the key is down the next row follows: no trailer starts until it is released.
            verticalAnimating = verticalHold
        }
        // Rows inserted or removed above the focused one (late catalog / channel loads)
        // shift the list under a keyed LazyColumn: re-anchor to the focused row.
        val rowIds = remember(categories) { categories.map { it.id } }
        LaunchedEffect(rowIds) {
            if (appliedTarget >= 0 && !verticalAnimating && !listState.isScrollInProgress &&
                listState.firstVisibleItemIndex != targetIndex
            ) {
                listState.scrollToItem(targetIndex)
            }
        }

        // Where the focused channel card's media area is, relative to this layer.
        var layerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
        var channelMediaBounds by remember { mutableStateOf<Rect?>(null) }
        val onChannelCardPlaced: (LayoutCoordinates) -> Unit = { card ->
            layerCoordinates?.takeIf { it.isAttached && card.isAttached }?.let { layer ->
                channelMediaBounds = layer.localBoundingBoxOf(card, clipBounds = false)
            }
        }
        val focusedChannel = if (!focusState.isSidebarFocused && !focusState.isHeroFocused) {
            categories.getOrNull(focusState.currentRowIndex)
                ?.let { row -> navigableHomeItems(row.items).getOrNull(focusState.currentItemIndex) }
                ?.takeIf { it.isIptvChannel() }
        } else null

        if (cinematic != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(rowsTop)
                    .padding(start = contentStartPadding, end = contentStartPadding, bottom = 8.dp)
            ) {
                // Sits on the focused row at a fixed height, so the logo never moves between titles.
                // Larger system text grows it upwards under the top bar's fade instead of cutting its last line.
                CinematicHomeHero(
                    content = cinematic,
                    textWidth = CINEMATIC_HERO_TEXT_WIDTH,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .wrapContentHeight(align = Alignment.Bottom, unbounded = true)
                )
            }
        }
        // Without the top bar the rows move up into its space. Under a hero they stay put.
        val barLift = if (cinematic == null) topInset - HOME_ROWS_TOP_WITHOUT_BAR else 0.dp
        Box(
            modifier = Modifier
                .slideWithTopBar(focusState.topBar, barLift)
                .fillMaxSize()
                .padding(top = rowsTop)
                .clipToBounds()
                .onGloballyPositioned { layerCoordinates = it }
        ) {
            LazyColumn(
                state = listState,
                userScrollEnabled = false,
                // Lets the last row scroll up to the top like every other row.
                contentPadding = PaddingValues(bottom = screenHeight),
                modifier = Modifier.fillMaxSize().testTag("netflix_vertical_rails")
            ) {
                // Stays item 0 even when hidden, so row N remains list index N + 1.
                item(key = "netflix_billboard", contentType = "netflix_billboard") {
                    if (netflix.billboardHidden) return@item
                    NetflixBillboard(
                        item = netflix.billboardItem,
                        slides = netflix.billboardSlides,
                        slideIndex = netflix.billboardSlideIndex,
                        clockFormat = netflix.clockFormat,
                        logoUrl = netflix.billboardLogoUrl,
                        trailerKey = netflix.billboardTrailerKey,
                        trailerVolume = netflix.trailerVolume,
                        autoplayEnabled = focusState.isHeroFocused,
                        isFocused = focusState.isHeroFocused && !focusState.isSidebarFocused,
                        focusedButton = focusState.heroButtonIndex,
                        horizontalPadding = contentStartPadding,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(billboardHeight)
                    )
                    Spacer(Modifier.height(14.dp))
                }
                itemsIndexed(
                    items = categories,
                    key = { _, category -> stableHomeRowKey("netflix", category.id) },
                    contentType = { _, category ->
                        if (netflixRowIsSpecial(category, isSpecialItem)) "netflix_special_row" else "netflix_row"
                    }
                ) { rowIndex, category ->
                    val rowIsFocused = !focusState.isSidebarFocused && !focusState.isHeroFocused &&
                        rowIndex == focusState.currentRowIndex
                    // Focus on the banner or the menu dims nothing: there is no other row to stand out from.
                    val rowRests = !focusState.isHeroFocused && rowIndex != focusState.currentRowIndex
                    val rowHasMore = categoryHasMoreMap[category.id] == true
                    val viewAllIndex = remember(category.items, rowHasMore) {
                        homeRowViewAllIndex(category, rowHasMore)
                    }
                    val focusedItemIndex = when {
                        !rowIsFocused -> -1
                        viewAllIndex >= 0 && focusState.currentItemIndex == viewAllIndex -> viewAllIndex
                        else -> clampHomeItemIndex(category.items, focusState.currentItemIndex)
                    }
                    val onRowLoadMore = remember(category.id) { { onLoadMoreCategory(category.id) } }
                    val onRowViewAll = remember(category.id) { { onViewAllCategory(category.id) } }
                    val rowUsePosterCards =
                        rememberCatalogueRowLayoutMode("home:${category.id}") == CardLayoutMode.POSTER
                    if (netflixRowIsSpecial(category, isSpecialItem)) {
                        // Channel, service and sports tiles have no backdrop/overview to
                        // expand into: they keep the classic rail.
                        Box(
                            modifier = Modifier
                                .dimRestingRow(rowRests)
                                .fillMaxWidth()
                                .height(if (category.isPortrait(rowUsePosterCards)) 245.dp else 202.dp)
                                .clipToBounds()
                        ) {
                            ContentRow(
                                category = category,
                                scrollResetRequest = focusState.scrollResetRequest,
                                cardLogoUrls = cardLogoUrls,
                                isCurrentRow = rowIsFocused,
                                usePosterCards = rowUsePosterCards,
                                startPadding = contentStartPadding,
                                categoryHasMore = rowHasMore,
                                smoothScrolling = smoothScrolling,
                                heroShowsTitle = cinematic != null,
                                onLoadMore = onRowLoadMore,
                                showViewAll = viewAllIndex >= 0,
                                onViewAll = onRowViewAll,
                                focusedItemIndex = focusedItemIndex,
                                isFastScrolling = false,
                                onItemClick = onItemClick,
                                onItemFocused = { _, _ -> }
                            )
                        }
                    } else {
                        val cacheArtwork = remember(category.items) {
                            category.items.isNotEmpty() && category.items.none { it.isPlaceholder }
                        }
                        val cacheInactiveRow by remember(listState, rowIndex, rowIsFocused, cacheArtwork) {
                            derivedStateOf {
                                cacheArtwork && !rowIsFocused &&
                                    listState.layoutInfo.visibleItemsInfo.any { it.index == rowIndex + 1 }
                            }
                        }
                        val rowFeaturedItem = netflix.featuredItem?.takeIf { featured ->
                            category.items.any { it.isSameHomeHero(featured) }
                        }
                        val rowLogos = rememberNetflixRowLogos(category.items, cardLogoUrls)
                        NetflixContentRow(
                            category = category,
                            scrollResetRequest = focusState.scrollResetRequest,
                            cardLogoUrls = rowLogos,
                            isCurrentRow = rowIsFocused,
                            rests = rowRests,
                            cacheInactiveRow = cacheInactiveRow,
                            verticalAnimating = verticalAnimation,
                            focusedItemIndex = focusedItemIndex,
                            restingItemIndex = focusState.rowItemIndicesByCategoryId[category.id] ?: 0,
                            holdingHorizontal = rowIsFocused && focusState.horizontalHold,
                            usePosterCards = true,
                            bigCardHeight = bigCardHeight,
                            startPadding = contentStartPadding,
                            categoryHasMore = rowHasMore,
                            showViewAll = viewAllIndex >= 0,
                            featuredItem = rowFeaturedItem,
                            featuredOverview = netflix.featuredOverview.takeIf { rowFeaturedItem != null },
                            onChannelCardPlaced = onChannelCardPlaced,
                            trailerKey = if (rowIsFocused) netflix.cardTrailerKey else null,
                            trailerDelayMs = netflix.cardTrailerDelayMs,
                            trailerVolume = netflix.trailerVolume,
                            heroShowsTitle = cinematic != null,
                            onLoadMore = onRowLoadMore,
                            onViewAll = onRowViewAll,
                            onItemClick = onItemClick
                        )
                    }
                }
            }
            // One surface for every channel card (see NetflixHomeContent.channelPreviewPlayer):
            // it follows focus along the row instead of each card creating its own.
            val previewPlayer = netflix.channelPreviewPlayer
            val bounds = channelMediaBounds
            if (focusedChannel != null && previewPlayer != null && bounds != null) {
                val density = LocalDensity.current
                NetflixChannelPreview(
                    player = previewPlayer,
                    focusedItem = focusedChannel,
                    streamItem = netflix.channelPreviewItem,
                    pictureChannelId = netflix.channelPreviewPictureId,
                    modifier = Modifier
                        // Measured bounds are physical (from the left edge); anchor there in RTL too.
                        .align(AbsoluteAlignment.TopLeft)
                        .absoluteOffset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                        .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
                )
            }
        }
    }
}

/** Id prefix of rows drawn with rank ribbons whatever their (translated) title says. */
internal const val RANKED_ROW_ID_PREFIX = "ranked_"

/**
 * Rows that show rank ribbons: Home's Top 10 rows, found by their English title, and rows
 * whose id says so, which keep their ribbons once the title is translated.
 */
internal fun isRankedHomeRow(category: Category): Boolean =
    category.title.contains("Top 10", ignoreCase = true) || category.id.startsWith(RANKED_ROW_ID_PREFIX)

private fun netflixRowIsSpecial(category: Category, isSpecialItem: (MediaItem) -> Boolean): Boolean =
    category.id.startsWith("collection_row_") ||
        category.items.firstOrNull { !it.isPlaceholder }?.let(isSpecialItem) == true

@Composable
private fun NetflixBillboard(
    item: MediaItem?,
    slides: List<NetflixBillboardSlide>,
    slideIndex: Int,
    clockFormat: String,
    logoUrl: String?,
    trailerKey: String?,
    trailerVolume: Float,
    autoplayEnabled: Boolean,
    isFocused: Boolean,
    focusedButton: Int,
    horizontalPadding: Dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val shape = RoundedCornerShape(10.dp)
    val borderAlpha = animateFloatAsState(
        targetValue = if (isFocused) 0.85f else 0.12f,
        animationSpec = tween(160),
        label = "netflix-billboard-border"
    )
    val ringColor = focusRingColor()
    Box(modifier = modifier.padding(horizontal = horizontalPadding).testTag("netflix_billboard")) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    drawContent()
                    val stroke = 2.dp.toPx()
                    drawRoundRect(
                        (if (isFocused) ringColor() else Color.White).copy(alpha = borderAlpha.value),
                        Offset(stroke / 2f, stroke / 2f),
                        Size(size.width - stroke, size.height - stroke),
                        androidx.compose.ui.geometry.CornerRadius(10.dp.toPx() - stroke / 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
                    )
                }
                // The border stays outside the media, which must not be covered.
                .padding(3.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            // The trailer and artwork fill the width at 16:9; the billboard crops them.
            val mediaWidth = maxWidth
            val mediaHeight = maxOf(maxHeight, maxWidth * (9f / 16f))
            val slide = slides.getOrNull(slideIndex)
            val heroMaxWidthPx = remember(context) { com.arflix.tv.util.heroBackdropMaxWidthPx(context) }
            val widthPx = with(density) { mediaWidth.roundToPx() }.coerceAtLeast(1)
            val heightPx = with(density) { mediaHeight.roundToPx() }.coerceAtLeast(1)
            fun artworkRequest(url: String): ImageRequest = ImageRequest.Builder(context)
                .data(TmdbImageSizing.forSlot(url, widthPx, heightPx, TmdbImageSizing.Kind.BACKDROP, heroMaxWidthPx))
                .size(widthPx, heightPx)
                .precision(Precision.INEXACT)
                .crossfade(250)
                .build()
            val artworkUrl = if (slide != null && slide.item == null) slide.imageUrl
                else (item?.backdrop ?: item?.image)?.takeIf { it.isNotBlank() }
            val backdropRequest = remember(artworkUrl, widthPx, heightPx) { artworkUrl?.let(::artworkRequest) }
            // Every slide's artwork is fetched up front, so browsing shows it from memory at once.
            val slideArtwork = remember(slides) { slides.mapNotNull { it.imageUrl } }
            LaunchedEffect(slideArtwork, widthPx, heightPx) {
                val loader = context.imageLoader
                slideArtwork.forEach { loader.enqueue(artworkRequest(it)) }
            }
            if (backdropRequest != null) {
                AsyncImage(
                    model = backdropRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    // Match posters carry the competition name at the top: keep it in view.
                    alignment = if (slide?.game != null) Alignment.TopCenter else Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (autoplayEnabled && trailerKey != null && (slide == null || slide.item != null)) {
                TrailerPlayer(
                    youtubeKey = trailerKey,
                    delayMs = NETFLIX_RAIL_MORPH_MS.toLong(),
                    volume = trailerVolume,
                    modifier = Modifier.requiredSize(mediaWidth, mediaHeight)
                )
            }

            if (item != null || slide != null) {
                val darkenArtwork = slide?.game != null
                val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val start = if (isRtl) size.width else 0f
                            val end = if (isRtl) 0f else size.width
                            val sideScrim = Brush.horizontalGradient(
                                0f to Color.Black.copy(alpha = 0.82f),
                                0.35f to Color.Black.copy(alpha = 0.5f),
                                0.6f to Color.Transparent,
                                startX = start,
                                endX = end
                            )
                            val bottomScrim = Brush.verticalGradient(
                                0.55f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.7f),
                                startY = 0f,
                                endY = size.height
                            )
                            onDrawBehind {
                                // Club crests and posters are busy: the game's title needs more shade.
                                if (darkenArtwork) drawRect(Color.Black.copy(alpha = 0.38f))
                                drawRect(sideScrim)
                                drawRect(bottomScrim)
                            }
                        }
                )
                val infoModifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(0.58f)
                    .padding(start = 36.dp, bottom = 30.dp)
                when {
                    slide?.game != null -> NetflixBillboardGameInfo(slide.game, isFocused, slides.size > 1, clockFormat, infoModifier)
                    slide?.article != null -> NetflixBillboardNewsInfo(slide.article, isFocused, slides.size > 1, infoModifier)
                    item != null -> NetflixBillboardInfo(
                        item = item,
                        logoUrl = logoUrl,
                        isFocused = isFocused,
                        focusedButton = focusedButton,
                        slide = slide,
                        browsable = slides.size > 1,
                        modifier = infoModifier
                    )
                }
                if (slides.size > 1) {
                    NetflixBillboardDots(
                        count = slides.size,
                        selected = slideIndex,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 34.dp)
                    )
                }
            }
        }
    }
}

internal val NetflixTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.85f),
    offset = Offset(0f, 2f),
    blurRadius = 6f
)

@Composable
private fun NetflixBillboardInfo(
    item: MediaItem,
    logoUrl: String?,
    isFocused: Boolean,
    focusedButton: Int,
    slide: NetflixBillboardSlide? = null,
    browsable: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        slide?.let { NetflixBillboardKindLabel(it.kind) }
        if (!logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                modifier = Modifier
                    // 76 dp leaves room for the fourth overview line inside the billboard.
                    .height(76.dp)
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
            )
        } else {
            Text(
                text = item.title,
                style = ArflixTypography.heroTitle.copy(
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    shadow = NetflixTextShadow
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        NetflixMetaLine(
            item = item,
            fontSize = 15,
            upcomingDate = item.releaseDate.takeIf { slide?.kind == HomeBillboardKind.NEW_EPISODE },
            // A long national label ("Kijkwijzer 16") would push the runtime off the line.
            showAge = item.contentRating.orEmpty().length <= 6
        )
        if (slide?.kind == HomeBillboardKind.CONTINUE && item.showPlaybackProgress && item.progress in 1..99) {
            NetflixBillboardProgress(item.progress / 100f)
        }
        // The whole overview: the extra lines show what used to be cut after the first sentence.
        val overview = remember(item.overview, context) { context.cleanOverviewText(item.overview) }
        Text(
            text = overview,
            style = ArflixTypography.body.copy(
                fontSize = 14.sp,
                lineHeight = 19.sp,
                shadow = NetflixTextShadow
            ),
            color = Color.White,
            maxLines = NETFLIX_BILLBOARD_OVERVIEW_LINES,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(4.dp))
        if (slide != null) {
            NetflixBillboardSlideActions(
                primaryLabel = netflixBillboardPrimaryLabel(slide, item),
                isFocused = isFocused,
                browsable = browsable,
                hasTrailer = true
            )
        } else Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            // With focus elsewhere (the top bar), Play keeps the resting highlight.
            NetflixBillboardButton(
                label = stringResource(R.string.play),
                icon = { tint ->
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                },
                highlighted = if (isFocused) focusedButton == 0 else true
            )
            NetflixBillboardButton(
                label = stringResource(R.string.home_more_info),
                icon = { tint ->
                    Icon(Icons.Filled.Info, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                },
                highlighted = isFocused && focusedButton == 1
            )
        }
    }
}

@Composable
internal fun NetflixBillboardButton(
    label: String,
    icon: @Composable (Color) -> Unit,
    highlighted: Boolean
) {
    val content = if (highlighted) Color.Black else Color.White
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (highlighted) Color.White else Color.White.copy(alpha = 0.22f))
            .padding(horizontal = 22.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        icon(content)
        Text(
            text = label,
            style = ArflixTypography.label.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
            color = content,
            maxLines = 1
        )
    }
}

/** "Series • Drama • 2026 • 16+": the Netflix metadata line. */
@Composable
internal fun NetflixMetaLine(item: MediaItem, fontSize: Int, upcomingDate: String? = null, showAge: Boolean = true) {
    val context = LocalContext.current
    val parts = remember(item.id, item.mediaType, item.genreIds, item.year, item.duration, item.contentRating, context, upcomingDate, showAge) {
        buildList {
            add(context.getString(if (item.mediaType == MediaType.TV) R.string.series else R.string.movie))
            context.genreNames(item.mediaType, item.genreIds).firstOrNull()?.let(::add)
            (upcomingDate ?: item.year).takeIf { it.isNotBlank() }?.let(::add)
            item.duration.takeIf { it.isNotBlank() && it != "0m" }?.let(::add)
            item.contentRating?.takeIf { showAge && it.isNotBlank() }?.let(::add)
        }
    }
    // The IMDb rating comes with the title's details, which can land after the card. It is
    // never waited for: it joins the end of the line when it arrives, so nothing else moves.
    // Kept per title, so it doesn't flicker away when a later copy of the item lacks it.
    var imdbRating by remember(item.id, item.mediaType) { mutableStateOf("") }
    LaunchedEffect(item.imdbRating) {
        if (parseRatingValue(item.imdbRating) > 0f) imdbRating = item.imdbRating
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = parts.joinToString("  •  "),
            style = ArflixTypography.caption.copy(
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Bold,
                shadow = NetflixTextShadow
            ),
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        if (imdbRating.isNotEmpty()) {
            Text(
                text = "  •  ",
                style = ArflixTypography.caption.copy(fontSize = fontSize.sp, fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.92f)
            )
            ImdbSvgRatingBadge(
                rating = imdbRating,
                imageLoader = context.imageLoader,
                ratingFontSize = fontSize,
                logoWidth = (fontSize * 2.2f).dp,
                logoHeight = (fontSize * 1.1f).dp,
                textShadow = NetflixTextShadow
            )
        }
    }
}

/**
 * A row of the TV Home. It starts with a window: a wide frame that never moves and shows the picture
 * of the title the row stands on, focused or not. A step up/down only moves the rows. A step
 * left/right slides the next picture through the window while the posters beside it move up one
 * place. Every card keeps one fixed slot in the rail's layout and only graphics layers move
 * ([NetflixWindowGeometry]), so no move re-measures a single card. A portrait card
 * without a poster shows the middle of the title's wide picture ([sharesWideArt]).
 *
 * Continue Watching is the exception: its cards are all wide ([ContinueWatchingWideCard]) and only the
 * ring moves on, so it has no window.
 */
@Composable
private fun NetflixContentRow(
    category: Category,
    scrollResetRequest: Int,
    cardLogoUrls: Map<String, String>,
    isCurrentRow: Boolean,
    /** Another row has focus. */
    rests: Boolean,
    cacheInactiveRow: Boolean,
    verticalAnimating: State<Boolean>,
    focusedItemIndex: Int,
    restingItemIndex: Int,
    holdingHorizontal: Boolean = false,
    usePosterCards: Boolean = true,
    bigCardHeight: Dp,
    startPadding: Dp,
    categoryHasMore: Boolean,
    showViewAll: Boolean,
    featuredItem: MediaItem?,
    featuredOverview: String?,
    onChannelCardPlaced: (LayoutCoordinates) -> Unit,
    trailerKey: String?,
    trailerDelayMs: Long,
    trailerVolume: Float,
    /**
     * True on the card Home with a hero background: the hero above the rows names and describes the
     * title, and its backdrop fills the screen, so the wide cards show another picture of it.
     */
    heroShowsTitle: Boolean = false,
    onLoadMore: () -> Unit,
    onViewAll: () -> Unit,
    onItemClick: (MediaItem) -> Unit
) {
    val isContinueWatching = category.id == "continue_watching"
    val isRanked = isRankedHomeRow(category)
    val items = remember(category.items) {
        if (category.items.isEmpty()) {
            (1..8).map { MediaItem(id = -it, title = "", mediaType = MediaType.MOVIE, isPlaceholder = true) }
        } else {
            navigableHomeItems(category.items)
        }
    }
    val itemKeys = remember(category.id, items) { stableHomeRowItemKeys(category.id, items) }
    val hasViewAllCard = showViewAll && items.none { it.isPlaceholder }
    val posterWidth = bigCardHeight * (2f / 3f)
    val restingPoster = !isContinueWatching && category.isPortrait(usePosterCards)
    // One size per row, whatever has focus.
    val cardWidth = when {
        restingPoster -> posterWidth
        isContinueWatching -> bigCardHeight * CONTINUE_CARD_WIDTH_FACTOR
        else -> (bigCardHeight * NETFLIX_LANDSCAPE_CARD_WIDTH_FACTOR).coerceAtLeast(HOME_TV_LANDSCAPE_CARD_WIDTH_DP.dp)
    }
    val cardHeight = if (restingPoster) bigCardHeight else cardWidth * (9f / 16f)

    val hasComposed = remember { booleanArrayOf(false) }
    SideEffect { hasComposed[0] = true }
    val settlingForCache = remember(isCurrentRow) { !isCurrentRow && hasComposed[0] }
    var cacheSettled by remember(isCurrentRow) { mutableStateOf(!settlingForCache) }
    LaunchedEffect(settlingForCache) {
        if (settlingForCache) {
            delay(NETFLIX_RAIL_MORPH_MS.toLong())
            cacheSettled = true
        }
    }
    val renderCacheReady = remember { mutableStateOf(false) }
    LaunchedEffect(cacheInactiveRow, cacheSettled, verticalAnimating) {
        if (!cacheInactiveRow || !cacheSettled) {
            renderCacheReady.value = false
        } else {
            snapshotFlow { verticalAnimating.value }.collectLatest { moving ->
                renderCacheReady.value = false
                if (!moving) {
                    // Avoid texture creation between successive D-pad moves. Readiness is
                    // consumed by the graphics layer, not by the row's composition/layout.
                    delay((NETFLIX_RAIL_MORPH_MS + NETFLIX_COLLAPSE_SETTLE_MS).toLong())
                    renderCacheReady.value = true
                }
            }
        }
    }
    val focusedItem = items.getOrNull(focusedItemIndex)?.takeIf { isCurrentRow && !it.isPlaceholder }

    // The focused title always sits in the first slot; a resting row keeps its position.
    val anchorIndex = (if (isCurrentRow) focusedItemIndex else restingItemIndex)
        .coerceIn(0, (items.size - 1 + if (hasViewAllCard) 1 else 0).coerceAtLeast(0))
    // Prefetching this row from the vertical list also builds its cards. A 1080p TV shows
    // five to six cards per row; with only three prefetched, the rest were composed inside
    // the frame that revealed the row. Prefetch runs in idle frame time.
    @OptIn(ExperimentalFoundationApi::class)
    val rowState = rememberLazyListState(
        initialFirstVisibleItemIndex = anchorIndex,
        prefetchStrategy = remember { LazyListPrefetchStrategy(nestedPrefetchItemCount = HOME_ROW_NESTED_PREFETCH_CARDS) }
    )
    val wideWidth = bigCardHeight * (16f / 9f)
    val density = LocalDensity.current
    val geometry = remember(density, cardWidth, wideWidth, items.size) {
        with(density) {
            NetflixWindowGeometry(
                card = cardWidth.roundToPx().toFloat(),
                wide = wideWidth.roundToPx().toFloat(),
                gap = NETFLIX_CARD_GAP.roundToPx().toFloat(),
                lastTitle = items.lastIndex
            )
        }
    }
    val rail = remember { NetflixRailPosition(anchorIndex) }
    var lastAnchor by remember { mutableIntStateOf(-1) }
    var appliedScrollReset by rememberSaveable { mutableIntStateOf(0) }
    val railGlide = remember { RailGlide(NETFLIX_WINDOW_SPRING) }
    LaunchedEffect(anchorIndex, isCurrentRow, scrollResetRequest, holdingHorizontal) {
        val previousAnchor = lastAnchor
        val reset = appliedScrollReset != scrollResetRequest
        lastAnchor = anchorIndex
        appliedScrollReset = scrollResetRequest
        // A row that loses focus in the middle of a glide still finishes it.
        val glides = !reset && (isCurrentRow || railGlide.moving) &&
            previousAnchor >= 0 && abs(anchorIndex - previousAnchor) <= 3
        val anchor = if (glides) rowState.revealItem(anchorIndex) else null
        if (anchor != null) {
            // Cards never change width, so this is a pure translation of the rail. The window reads
            // the same whole pixels as the list, so its frame stands perfectly still.
            railGlide.run(anchor.distance, holdingHorizontal) { distance ->
                val pixels = distance.roundToInt()
                rowState.requestScrollToItem(anchorIndex, -pixels)
                rail.moveTo(anchorIndex - pixels / geometry.slot)
            }
        } else {
            railGlide.stop()
            val target = if (reset) 0 else anchorIndex
            rail.moveTo(target.toFloat())
            rowState.scrollToItem(target)
        }
    }
    val latestOnItemClick by rememberUpdatedState(onItemClick)
    // Read by each card through derivedStateOf, not captured by the item lambda: a step left or
    // right then recomposes only the card losing focus and the one gaining it, not every card.
    val focusIndex = rememberUpdatedState(if (isCurrentRow) focusedItemIndex else -1)
    val latestTrailerKey = rememberUpdatedState(trailerKey)
    // The wide pictures that can slide into the window next are decoded ahead.
    val prefetchContext = LocalContext.current
    val prefetchDensity = LocalDensity.current
    LaunchedEffect(restingPoster, heroShowsTitle, isCurrentRow, if (isCurrentRow) focusedItemIndex else restingItemIndex, items) {
        val wideRow = isContinueWatching && heroShowsTitle
        if (!restingPoster && !wideRow) return@LaunchedEffect
        val center = if (isCurrentRow) focusedItemIndex else restingItemIndex
        // A resting row only needs the picture in its window; the focused row its neighbours too.
        val indices = when {
            wideRow -> (center..center + 3).toList()
            isCurrentRow -> listOf(center, center + 1, center - 1, center + 2)
            else -> listOf(center)
        }
        if (isCurrentRow) delay(NETFLIX_RAIL_MORPH_MS.toLong())
        val loader = prefetchContext.imageLoader
        indices.forEach { index ->
            val item = items.getOrNull(index)?.takeUnless { it.isPlaceholder } ?: return@forEach
            launch {
                if (item.isIptvChannel()) {
                    // Without its logo in memory a channel slides in as an empty window.
                    if (item.image.isNotBlank()) {
                        loader.enqueue(channelLogoRequest(prefetchContext, prefetchDensity, item, wideWidth, bigCardHeight))
                    }
                    return@launch
                }
                if (heroShowsTitle) HomeCardPictures.load(prefetchContext, item)
                // The cards of a wide row are on screen and load their own picture.
                if (wideRow) return@launch
                val raw = netflixWideArt(item, isContinueWatching, heroShowsTitle) ?: return@launch
                loader.enqueue(netflixArtworkRequest(prefetchContext, prefetchDensity, item, raw, true, wideWidth, bigCardHeight))
            }
        }
    }
    val latestHoldingState = rememberUpdatedState(holdingHorizontal)
    val ringColor = focusRingColor()

    // A row whose titles are still loading shows plain placeholders, and a landscape row is wide already.
    val hasWindow = restingPoster && items.firstOrNull()?.isPlaceholder == false
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Lets the last card, and "View all" after it, travel all the way to the start of the row.
    val railEnd = LocalConfiguration.current.screenWidthDp.dp

    // Outside the row's cached texture, which must not be drawn again for a fade.
    Column(modifier = Modifier.dimRestingRow(rests).padding(bottom = 6.dp)
        .netflixRowRenderCache(cacheInactiveRow && cacheSettled, renderCacheReady)
        .testTag("netflix_row_${category.id}")) {
        val titleModifier = Modifier.padding(start = startPadding, bottom = 8.dp)
        if (heroShowsTitle) {
            CinematicRowTitle(localizedCategoryTitle(category), titleModifier)
        } else {
            Text(
                text = localizedCategoryTitle(category),
                style = ArflixTypography.sectionTitle.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = NetflixTextShadow
                ),
                color = Color.White,
                modifier = titleModifier
            )
        }
        LazyRow(
            state = rowState,
            modifier = Modifier.testTag("home_rail_${category.id}"),
            userScrollEnabled = false,
            contentPadding = PaddingValues(start = startPadding, end = railEnd),
            horizontalArrangement = Arrangement.spacedBy(NETFLIX_CARD_GAP),
            verticalAlignment = Alignment.Top
        ) {
            itemsIndexed(
                items = items,
                key = { index, _ -> itemKeys[index] },
                contentType = { _, item ->
                    if (item.isPlaceholder) "placeholder_card" else "netflix_media_card"
                }
            ) { index, item ->
                if (!item.isPlaceholder && categoryHasMore && index >= items.size - HOME_ROW_LOAD_AHEAD_ITEMS) {
                    LaunchedEffect(items.size) { onLoadMore() }
                }
                val onClick = remember(item) { { latestOnItemClick(item) } }
                val hasFocus by remember(index) { derivedStateOf { focusIndex.value == index } }
                val focused = hasFocus && !item.isPlaceholder
                // Read directly, not through derivedStateOf. While an accessibility service that can
                // read the screen is on (a remote button remapper on many TVs), a change made just
                // after the focus moved never reached a derived state. This recomposes the row's
                // visible cards when a picture enters or leaves the window, not on every frame.
                val inWindow = hasWindow && (rail.from == index || rail.to == index)
                // A portrait card shows the title's poster; one without a poster falls back to its
                // wide artwork.
                val landscape = !restingPoster
                val usePoster = !landscape && item.image.isNotBlank()
                val sharedArt = !item.isPlaceholder && !usePoster && sharesWideArt(category, item, isContinueWatching)
                val artLandscape = landscape || sharedArt
                val artwork = if (item.isPlaceholder) null else rememberNetflixArtwork(
                    item, artLandscape,
                    if (restingPoster && artLandscape) wideWidth else cardWidth, cardHeight, isContinueWatching,
                    otherScene = heroShowsTitle)
                val rank = (index + 1).takeIf { isRanked && index < 10 && !item.isPlaceholder }
                Box(
                    Modifier
                        .size(cardWidth, cardHeight)
                        .testTag("netflix_morph_${item.mediaType}_${item.id}")
                ) {
                    // The poster stays built behind the window, ready to come out on either side of it.
                    Box(
                        Modifier
                            .matchParentSize()
                            .then(if (hasWindow) Modifier.netflixPosterPlace(rail, index, geometry, isRtl) else Modifier)
                    ) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .then(if (focused && !hasWindow) Modifier.netflixFocusRing(ringColor) else Modifier)
                                .trackFocusedCard(focused && !hasWindow),
                            propagateMinConstraints = true
                        ) {
                            if (isContinueWatching && artwork != null && !item.isIptvChannel()) {
                                ContinueWatchingWideCard(
                                    item = item,
                                    logoUrl = cardLogoUrls["${item.mediaType}_${item.id}"],
                                    artwork = artwork,
                                    onClick = onClick
                                )
                            } else {
                                MediaCard(
                                    item = item,
                                    width = cardWidth,
                                    isLandscape = landscape,
                                    logoImageUrl = cardLogoUrls["${item.mediaType}_${item.id}"],
                                    showLogoImage = true,
                                    raiseOnFocus = false,
                                    showProgress = isContinueWatching,
                                    showTitle = false,
                                    focusedScale = 1f,
                                    animateFocus = false,
                                    enableSystemFocus = false,
                                    // Without a logo there is nothing to paint; the card shows the channel's name then.
                                    artworkPainter = artwork.takeUnless { item.isIptvChannel() && item.image.isBlank() },
                                    fillArtworkHeight = true,
                                    onClick = onClick
                                )
                            }
                        }
                        if (sharedArt && !landscape) {
                            // The slice rarely shows the title, so the card carries its clear logo.
                            NetflixSliceTitle(item, cardLogoUrls["${item.mediaType}_${item.id}"], Modifier.matchParentSize())
                        }
                        if (rank != null) NetflixRankRibbon(rank, isFocused = focused, compact = landscape)
                    }
                    if (inWindow) {
                        val onTitle = focusIndex.value in 0..items.lastIndex
                        val hasFocusHere = focusIndex.value == index
                        // The rail has landed on this title and so have the rows: a trailer or channel
                        // preview built inside the scroll frames made the moves stutter.
                        val settled = hasFocusHere && rail.from == rail.to && !verticalAnimating.value
                        val trailer = if (settled && !latestHoldingState.value) latestTrailerKey.value else null
                        val wideArtwork = rememberNetflixArtwork(
                            item, true, wideWidth, cardHeight, isContinueWatching, otherScene = heroShowsTitle)
                        Box(
                            Modifier
                                .netflixWideSlot(wideWidth, cardHeight)
                                .netflixWindowPlace(rail, index, geometry, isRtl, ringColor.takeIf { onTitle })
                                .trackFocusedCard(hasFocusHere)
                        ) {
                            Box(Modifier.netflixPicturePlace(rail, index, geometry, isRtl)) {
                                NetflixFeaturedCard(
                                    item = item,
                                    logoUrl = cardLogoUrls["${item.mediaType}_${item.id}"],
                                    width = wideWidth,
                                    height = cardHeight,
                                    trailerKey = trailer,
                                    trailerDelayMs = trailerDelayMs,
                                    trailerVolume = trailerVolume,
                                    isFocused = hasFocusHere,
                                    // Only the focused card carries the channel preview.
                                    onChannelCardPlaced = onChannelCardPlaced.takeIf { settled },
                                    artworkPainter = wideArtwork,
                                    loadingPainter = artwork,
                                    // A collection tile's artwork carries its name.
                                    showTitle = !heroShowsTitle || !category.id.startsWith("collection_row_"),
                                    compactTitle = heroShowsTitle
                                )
                                if (rank != null) NetflixRankRibbon(rank, isFocused = hasFocusHere, compact = false)
                            }
                        }
                    }
                }
            }
            if (hasViewAllCard) {
                item(key = "${category.id}_view_all", contentType = "view_all_card") {
                    val viewAllFocused by remember(items.size) { derivedStateOf { focusIndex.value == items.size } }
                    Box(if (hasWindow) Modifier.netflixPosterPlace(rail, items.size, geometry, isRtl) else Modifier) {
                        HomeViewAllCard(
                            width = cardWidth,
                            isLandscape = !restingPoster,
                            isFocused = viewAllFocused,
                            enableSystemFocus = false,
                            onClick = onViewAll
                        )
                    }
                }
            }
        }
        if (heroShowsTitle) return@Column
        // Every row reserves the description's height, so focusing a row never moves the rows
        // below it. Only the focused row composes the text, and it fades in and out.
        val descriptionAlpha = animateFloatAsState(
            if (focusedItem != null) 1f else 0f,
            tween(NETFLIX_FOCUS_MS, easing = NetflixMotionEasing), label = "netflixRowDescription"
        )
        // The last description stays while it fades out, then leaves the composition.
        val lastDescribed = remember { arrayOfNulls<MediaItem>(1) }
        var fadedOut by remember(isCurrentRow) { mutableStateOf(false) }
        if (focusedItem != null) lastDescribed[0] = focusedItem
        LaunchedEffect(focusedItem == null) {
            if (focusedItem == null) {
                delay(NETFLIX_FOCUS_MS.toLong())
                fadedOut = true
            }
        }
        val shownItem = focusedItem ?: lastDescribed[0].takeUnless { fadedOut }
        Box(
            Modifier
                .fillMaxWidth()
                .height(NETFLIX_DESCRIPTION_SLOT)
                .graphicsLayer { alpha = descriptionAlpha.value }
        ) {
            val descriptionItem = shownItem ?: return@Box
            // The ViewModel hero carries the loaded details once it is this title.
            val isFeatured = featuredItem.isSameHomeHero(descriptionItem)
            val details = featuredItem?.takeIf { isFeatured } ?: descriptionItem
            // Spans the open card and the next poster, so the overview is not cut at the card edge.
            val textWidth = bigCardHeight * (16f / 9f) + bigCardHeight * (2f / 3f) + 12.dp
            NetflixCardDescription(
                item = details,
                maxTextWidth = textWidth,
                overviewOverride = featuredOverview?.takeIf { isFeatured },
                upcomingDate = descriptionItem.releaseDate.takeIf { category.id == HOME_COMING_UP_ROW_ID },
                becauseWatched = LocalBasedOnWatchedBecause.current[descriptionItem.mediaType to descriptionItem.id]
                    ?.takeIf { category.id == HOME_BASED_ON_WATCHED_ROW_ID },
                modifier = Modifier
                    .padding(start = startPadding + 4.dp, end = startPadding, top = 12.dp)
                    .widthIn(max = textWidth)
                    .fillMaxWidth()
            )
        }
    }
}

@Composable
private fun BoxScope.NetflixRankRibbon(rank: Int, isFocused: Boolean, compact: Boolean) {
    TopRankRibbon(
        rank = rank,
        isFocused = isFocused,
        compact = compact,
        modifier = Modifier.align(Alignment.TopStart).padding(start = 8.dp)
    )
}

/**
 * Where a rail stands between its cards: 3f is on card 3, 3.25f a quarter of the way to card 4.
 * [position] changes every frame and is only read while drawing; [from] and [to], the cards the
 * window shows, change once per card and may be read in composition.
 */
internal class NetflixRailPosition(anchor: Int) {
    var position by mutableFloatStateOf(anchor.toFloat())
        private set
    var from by mutableIntStateOf(anchor)
        private set
    var to by mutableIntStateOf(anchor)
        private set

    fun moveTo(position: Float) {
        this.position = position
        from = floor(position).toInt()
        to = ceil(position).toInt()
    }
}

/**
 * The places of a row's cards around its window, in pixels from each card's own slot in the rail.
 * Everything follows from one number, how many cards a card is away from the rail's position, so
 * a step that is reversed, repeated or held never leaves two animations out of step.
 */
internal class NetflixWindowGeometry(
    private val card: Float,
    private val wide: Float,
    private val gap: Float,
    /** Index of the last title. The "View all" card after it is not wide: the window scrolls off for it. */
    private val lastTitle: Int
) {
    /** Distance between two cards of the rail. */
    val slot = card + gap

    /** How much of the window has made way for the "View all" card. */
    private fun leaving(position: Float): Float = (position - lastTitle).coerceIn(0f, 1f)

    /** Cards after the window stand clear of it. */
    fun posterShift(index: Int, position: Float): Float =
        if (index > position) (wide - card) * (1f - leaving(position)) else 0f

    /** First visible pixel of a poster that is still partly behind the window's end. */
    fun posterStart(index: Int, position: Float): Float =
        if (index > lastTitle || index <= position) 0f
        else (slot * (1f - (index - position))).coerceIn(0f, card)

    /** Last visible pixel of a poster that comes out at the window's start. "View all" is never behind it. */
    fun posterEnd(index: Int, position: Float): Float =
        if (index > position || index > lastTitle) card
        else (slot * (position - index) - gap).coerceIn(0f, card)

    /** Holds the window in its place while the slot it is drawn from moves with the rail. */
    fun windowShift(index: Int, position: Float): Float {
        val away = index - position
        return if (leaving(position) > 0f) away * (wide - card) else -away * slot
    }

    /** The picture inside the window. The one underneath moves slower than the one passing over it. */
    fun pictureShift(index: Int, position: Float): Float {
        val away = index - position
        return when {
            leaving(position) > 0f -> 0f
            away >= 0f -> away * wide
            else -> away * wide * NETFLIX_PICTURE_LAG
        }
    }

    /** Shade over the picture underneath. */
    fun pictureShade(index: Int, position: Float): Float =
        if (leaving(position) > 0f) 0f else (position - index).coerceIn(0f, 1f) * NETFLIX_PICTURE_LAG
}

private fun Modifier.netflixPosterPlace(
    rail: NetflixRailPosition, index: Int, geometry: NetflixWindowGeometry, isRtl: Boolean
): Modifier = graphicsLayer {
    val position = rail.position
    translationX = geometry.posterShift(index, position) * (if (isRtl) -1f else 1f)
    val start = geometry.posterStart(index, position)
    val end = geometry.posterEnd(index, position)
    alpha = if (end > start) 1f else 0f
    if (end > start && (start > 0f || end < size.width)) {
        clip = true
        shape = if (isRtl) NetflixSliceShape(size.width - end, size.width - start, CardCornerRadius.toPx())
            else NetflixSliceShape(start, end, CardCornerRadius.toPx())
    }
}

/** The window itself: a rounded frame with the focus ring, in [ringColor], that stands still. */
private fun Modifier.netflixWindowPlace(
    rail: NetflixRailPosition, index: Int, geometry: NetflixWindowGeometry, isRtl: Boolean, ringColor: (() -> Color)?
): Modifier = graphicsLayer {
    translationX = geometry.windowShift(index, rail.position) * (if (isRtl) -1f else 1f)
    clip = true
    shape = RoundedCornerShape(CardCornerRadius)
}.drawWithContent {
    drawContent()
    val shade = geometry.pictureShade(index, rail.position)
    if (shade > 0f) drawRect(Color.Black, alpha = shade)
    if (ringColor == null) return@drawWithContent
    val stroke = 2.dp.toPx()
    drawRoundRect(
        ringColor(),
        Offset(stroke / 2f, stroke / 2f),
        Size(size.width - stroke, size.height - stroke),
        androidx.compose.ui.geometry.CornerRadius(CardCornerRadius.toPx() - stroke / 2f),
        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
    )
}

private fun Modifier.netflixPicturePlace(
    rail: NetflixRailPosition, index: Int, geometry: NetflixWindowGeometry, isRtl: Boolean
): Modifier = graphicsLayer {
    translationX = geometry.pictureShift(index, rail.position) * (if (isRtl) -1f else 1f)
}

/** Measures the wide card at its full [width] but takes only the poster slot in the rail; it draws past the slot. */
private fun Modifier.netflixWideSlot(width: Dp, height: Dp): Modifier =
    layout { measurable, constraints ->
        val w = width.roundToPx()
        val h = height.roundToPx()
        val placeable = measurable.measure(Constraints.fixed(w, h))
        // The slot keeps the poster's width; in right-to-left the card opens towards the left.
        layout(constraints.maxWidth, h) { placeable.placeRelative(0, 0) }
    }

/** The part of a card from pixel [left] to [right], with the card's rounded corners. */
private class NetflixSliceShape(
    private val left: Float, private val right: Float, private val radius: Float
) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: Size, layoutDirection: LayoutDirection, density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline = androidx.compose.ui.graphics.Outline.Rounded(
        androidx.compose.ui.geometry.RoundRect(left, 0f, right, size.height,
            androidx.compose.ui.geometry.CornerRadius(radius))
    )
}

/**
 * The wide picture of a title's card: the episode still when continuing, else the backdrop. With
 * [otherScene] the backdrop already fills the screen, and another picture of the title goes first.
 */
internal fun netflixWideArt(item: MediaItem, watching: Boolean, otherScene: Boolean = false): String? =
    item.episodeStill?.takeIf { watching && it.isNotBlank() }
        ?: item.takeIf { otherScene }?.let(HomeCardPictures::urlFor)
        ?: item.backdrop?.takeIf(String::isNotBlank)

/**
 * True when [item]'s card shows its wide picture in every shape. Channel cards and collection
 * tiles keep their own artwork, as does a title without a wide picture.
 */
internal fun sharesWideArt(category: Category, item: MediaItem, watching: Boolean): Boolean =
    !category.id.startsWith("collection_row_") && !item.isIptvChannel() && netflixWideArt(item, watching) != null

/** A portrait card's title over its slice of the wide picture: the clear logo, or the name until one arrives. */
@Composable
internal fun NetflixSliceTitle(
    item: MediaItem,
    logoUrl: String?,
    modifier: Modifier = Modifier,
    imageLoader: coil.ImageLoader = LocalContext.current.imageLoader
) {
    var logoLoaded by remember(logoUrl, imageLoader) { mutableStateOf(false) }
    Box(
        modifier
            .clip(RoundedCornerShape(CardCornerRadius))
            .background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.7f)))
    ) {
        if (!logoUrl.isNullOrBlank()) {
            CardClearLogo(
                url = logoUrl,
                imageLoader = imageLoader,
                onLoadedChanged = { logoLoaded = it },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, end = 10.dp, bottom = 14.dp)
                    .testTag("netflix_slice_logo_${item.mediaType}_${item.id}")
            )
        }
        if (!logoLoaded) {
            Text(
                text = item.title,
                style = ArflixTypography.sectionTitle.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black,
                    shadow = NetflixTextShadow
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, end = 10.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun NetflixCardDescription(
    item: MediaItem,
    overviewOverride: String?,
    upcomingDate: String?,
    maxTextWidth: Dp,
    becauseWatched: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val overview = remember(overviewOverride, item.overview, context) {
        context.cleanOverviewText(overviewOverride ?: item.overview)
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.heightIn(min = 18.dp)) {
            when {
                item.isIptvChannel() -> NetflixLiveLine(item)
                // "Because you watched ..." leads the metadata line, which gives way to it: the
                // slot has no room for a line of its own without cutting the overview.
                becauseWatched != null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    BecauseWatchedLine(becauseWatched, fontSize = 13, shadow = NetflixTextShadow)
                    Text(
                        text = "  •  ",
                        style = ArflixTypography.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        color = Color.White.copy(alpha = 0.92f)
                    )
                    // No room for the age rating beside it.
                    Box(Modifier.weight(1f, fill = false)) {
                        NetflixMetaLine(item = item, fontSize = 13, upcomingDate = upcomingDate, showAge = false)
                    }
                }
                else -> NetflixMetaLine(item = item, fontSize = 13, upcomingDate = upcomingDate)
            }
        }
        HomeOverviewText(text = overview, maxLines = NETFLIX_CARD_OVERVIEW_LINES, maxWidth = maxTextWidth)
    }
}

/** Keeps each source's crop independent while blending; a portrait must not suddenly use the backdrop's crop. */
private class NetflixArtworkBlendPainter(
    private val poster: Painter?, private val backdrop: Painter?, private val progress: State<Float>,
    private val swap: NetflixPictureSwap? = null
) : Painter() {
    override val intrinsicSize: Size = Size.Unspecified

    override fun DrawScope.onDraw() {
        val fraction = progress.value
        val posterBox = Size(minOf(size.width, size.height * (2f / 3f)), size.height)
        if (poster == null || backdrop == null) {
            // A poster alone keeps its portrait crop; it is not stretched over an opening card.
            poster?.let { drawCropped(it, 1f, posterBox) } ?: backdrop?.let { drawBackdrop(it) }
            return
        }
        // The backdrop lies underneath and the poster dissolves on top of it. The poster keeps
        // its own portrait crop at the card's height while the card widens or narrows, so it
        // is never zoomed into: the widening card reveals the backdrop around it.
        if (fraction > 0f) drawBackdrop(backdrop)
        // The poster is gone before the card is fully open, so the end of the opening shows
        // one picture instead of a poster-shaped patch sliding over the backdrop.
        val posterAlpha = 1f - (fraction / NETFLIX_POSTER_DISSOLVE_SHARE).coerceIn(0f, 1f)
        if (posterAlpha > 0f) {
            drawCropped(poster, posterAlpha, posterBox)
        }
    }

    private fun DrawScope.drawBackdrop(picture: Painter) {
        swap?.let { drawCropped(it.previous, 1f, size) }
        drawCropped(picture, swap?.progress?.value ?: 1f, size)
    }

    private fun DrawScope.drawCropped(painter: Painter, alpha: Float, box: Size) {
        if (alpha <= 0f || size.width <= 0f || size.height <= 0f) return
        val source = painter.intrinsicSize.let {
            if (it.width.isFinite() && it.height.isFinite() && it.width > 0f && it.height > 0f) it else box
        }
        val scale = ContentScale.Crop.computeScaleFactor(source, box)
        val drawn = Size(source.width * scale.scaleX, source.height * scale.scaleY)
        // Anchored to the card's left edge, where the card stays put while it opens to the right.
        val left = 0f
        clipRect(left = left, top = 0f, right = left + box.width, bottom = size.height) {
            translate(left + (box.width - drawn.width) / 2f, (size.height - drawn.height) / 2f) {
                with(painter) { draw(drawn, alpha) }
            }
        }
    }
}

/** Row spacing still morphs, but must not recompose all cards on each animation frame. */
internal fun Modifier.netflixRowSpacing(bottom: State<Dp>): Modifier =
    layout { measurable, constraints ->
        val padding = bottom.value.roundToPx().coerceAtLeast(0)
        val placeable = measurable.measure(constraints.offset(vertical = -padding))
        layout(placeable.width, constraints.constrainHeight(placeable.height + padding)) {
            placeable.placeRelative(0, 0)
        }
    }

/** Preserve the map identity when enrichment only changes logos in other rails. */
@Composable
internal fun rememberNetflixRowLogos(items: List<MediaItem>, logos: Map<String, String>): Map<String, String> {
    val keys = remember(items) { items.map { "${it.mediaType}_${it.id}" } }
    val values = keys.map { logos[it] }
    return remember(keys, values) {
        buildMap { keys.forEachIndexed { index, key -> values[index]?.let { put(key, it) } } }
    }
}

/** Rasterize stationary neighbours once, not their artwork/clips/borders on every scroll frame. */
internal fun Modifier.netflixRowRenderCache(enabled: Boolean, ready: State<Boolean>? = null): Modifier {
    if (!enabled) return this
    // Offscreen layers clip to their bounds. Expand only the layer, not the row's layout,
    // so shadows and half-outside border strokes retain their original pixels and position.
    return layout { measurable, constraints ->
        val pixels = maxOf(16, 8.dp.roundToPx())
        val extra = pixels * 2
        val placeable = measurable.measure(constraints.offset(horizontal = extra, vertical = extra))
        layout(constraints.constrainWidth(placeable.width - extra),
            constraints.constrainHeight(placeable.height - extra)) {
            placeable.place(-pixels, -pixels)
        }
    }.graphicsLayer {
        compositingStrategy = if (ready?.value != false) CompositingStrategy.Offscreen else CompositingStrategy.Auto
    }
        .layout { measurable, constraints ->
            val pixels = maxOf(16, 8.dp.roundToPx())
            val extra = pixels * 2
            val placeable = measurable.measure(constraints.offset(horizontal = -extra, vertical = -extra))
            layout(constraints.constrainWidth(placeable.width + extra),
                constraints.constrainHeight(placeable.height + extra)) {
                placeable.place(pixels, pixels)
            }
        }
}

/** The smallest 16:9 box that covers a [width] × [height] card. */
internal fun netflixWideBox(width: Dp, height: Dp): Pair<Dp, Dp> =
    maxOf(width, height * (16f / 9f)) to maxOf(height, width * (9f / 16f))

/**
 * The request a card makes for its artwork. A wide picture is decoded for the 16:9 box covering
 * the card, so a portrait slice and a wide card of the same height share one decoded image.
 */
internal fun netflixArtworkRequest(
    context: android.content.Context, density: androidx.compose.ui.unit.Density, item: MediaItem,
    raw: String, landscape: Boolean, width: Dp, height: Dp
): ImageRequest {
    val (slotWidth, slotHeight) = if (landscape) netflixWideBox(width, height) else width to height
    val widthPx = with(density) { slotWidth.roundToPx() }.coerceAtLeast(1)
    val heightPx = with(density) { slotHeight.roundToPx() }.coerceAtLeast(1)
    val url = TmdbImageSizing.forSlot(raw, widthPx, heightPx,
        TmdbImageSizing.cardArtworkKind(raw, item.backdrop, landscape))
    val cacheKey = "$url|${widthPx}x$heightPx"
    return ImageRequest.Builder(context).data(url.takeIf(String::isNotBlank))
        .size(widthPx, heightPx).precision(Precision.INEXACT)
        .memoryCacheKey(cacheKey).placeholderMemoryCacheKey(cacheKey).crossfade(false).build()
}

/** Keep the current image while loading, then blend the ready poster/backdrop without a blank frame. */
@Composable
internal fun rememberNetflixArtwork(
    item: MediaItem, landscape: Boolean, width: Dp, height: Dp, watching: Boolean,
    imageLoader: coil.ImageLoader = LocalContext.current.imageLoader,
    /** See [netflixWideArt]. */
    otherScene: Boolean = false
): Painter {
    val context = LocalContext.current
    val density = LocalDensity.current
    // The profile's own poster service (issue #1209) on portrait title cards.
    val customPoster = if (!landscape && item.status?.startsWith("collection:") != true &&
        item.status?.startsWith("iptv:") != true) {
        com.arflix.tv.ui.components.CustomPosters.urlFor(item, landscape = false)
    } else null
    val raw = customPoster ?: if (landscape) netflixWideArt(item, watching, otherScene) ?: item.image else item.image
    var poster by remember(homeRowItemKey(item)) { mutableStateOf<Painter?>(null) }
    var backdrop by remember(homeRowItemKey(item)) { mutableStateOf<Painter?>(null) }
    // The title's other scene can arrive while its card already shows the backdrop: they crossfade.
    var backdropUrl by remember(homeRowItemKey(item)) { mutableStateOf<String?>(null) }
    var swap by remember(homeRowItemKey(item)) { mutableStateOf<NetflixPictureSwap?>(null) }
    if (raw.isBlank()) {
        return poster ?: backdrop ?: remember { androidx.compose.ui.graphics.painter.ColorPainter(Color.Transparent) }
    }
    val request = remember(raw, width, height, density, context, landscape) {
        netflixArtworkRequest(context, density, item, raw, landscape, width, height)
    }
    val painter = rememberAsyncImagePainter(request, imageLoader = imageLoader, onState = { state ->
        if (state is AsyncImagePainter.State.Success && state.result.request.memoryCacheKey == request.memoryCacheKey) {
            if (!landscape) {
                poster = state.painter
            } else {
                val shown = backdrop
                if (shown != null && backdropUrl != raw) swap = NetflixPictureSwap(shown)
                backdropUrl = raw
                backdrop = state.painter
            }
        }
        if (state is AsyncImagePainter.State.Error && landscape && otherScene &&
            raw == HomeCardPictures.urlFor(item)) {
            HomeCardPictures.markFailed(context, item)
        }
        // A missing custom poster falls back to the TMDB artwork.
        if (state is AsyncImagePainter.State.Error && customPoster != null) {
            com.arflix.tv.ui.components.CustomPosters.markFailed(customPoster)
        }
    })
    val fade = remember(homeRowItemKey(item)) { Animatable(if (landscape) 1f else 0f) }
    val target = when {
        landscape && backdrop != null -> 1f
        !landscape && poster != null -> 0f
        poster != null -> 0f
        backdrop != null -> 1f
        landscape -> 1f
        else -> 0f
    }
    // Keep the loaded source until the requested one is ready. Rapid reversals retarget
    // the same animation from its current value rather than flashing either endpoint.
    // The picture changes over the same time and curve as the card's shape.
    LaunchedEffect(target) { fade.animateTo(target, tween(NETFLIX_RAIL_MORPH_MS, easing = NetflixMotionEasing)) }
    LaunchedEffect(swap) {
        val running = swap ?: return@LaunchedEffect
        running.progress.animateTo(1f, tween(NETFLIX_PICTURE_SWAP_MS))
        swap = null
    }
    if (poster == null && backdrop == null) return painter
    return remember(poster, backdrop, fade, swap) { NetflixArtworkBlendPainter(poster, backdrop, fade.asState(), swap) }
}

/** The change from one wide picture of a card to another; [previous] lies under the new one until it is there. */
private class NetflixPictureSwap(val previous: Painter) {
    val progress = Animatable(0f)
}

@Composable
private fun NetflixFeaturedCard(
    item: MediaItem,
    logoUrl: String?,
    width: Dp,
    height: Dp,
    trailerKey: String?,
    trailerDelayMs: Long,
    trailerVolume: Float,
    isFocused: Boolean = true,
    onChannelCardPlaced: ((LayoutCoordinates) -> Unit)? = null,
    artworkPainter: Painter? = null,
    /** The poster, which fills the card until [artworkPainter] has its picture. */
    loadingPainter: Painter? = null,
    showTitle: Boolean = true,
    /** A smaller logo, for the Home style whose hero shows the title too. */
    compactTitle: Boolean = false
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    if (item.isIptvChannel()) {
        NetflixChannelCard(item, width, height, isFocused, onChannelCardPlaced)
        return
    }
    // A card can stand in the window long before it gets focus: the trailer's delay counts from the focus.
    val focusedAtMs = remember(item.id, item.mediaType, isFocused) { SystemClock.elapsedRealtime() }
    val imageRequest = remember(item.backdrop, item.image, width, height, artworkPainter != null) {
        if (artworkPainter != null) return@remember null
        (item.backdrop ?: item.image).takeIf { it.isNotBlank() }?.let { url ->
            val widthPx = with(density) { width.roundToPx() }.coerceAtLeast(1)
            val heightPx = with(density) { height.roundToPx() }.coerceAtLeast(1)
            ImageRequest.Builder(context)
                .data(TmdbImageSizing.forSlot(url, widthPx, heightPx, TmdbImageSizing.Kind.BACKDROP))
                .size(widthPx, heightPx)
                .precision(Precision.INEXACT)
                .build()
        }
    }
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            // The row's window draws the focus ring.
            .clip(RoundedCornerShape(CardCornerRadius))
            .background(Color.Black)
            .testTag("netflix_card_${item.mediaType}_${item.id}")
    ) {
        // Remaining focus delay, fixed once the trailer is known so recompositions don't restart it.
        val startDelayMs = remember(focusedAtMs, trailerKey) {
            (focusedAtMs + trailerDelayMs.coerceAtLeast(500L) - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                if (loadingPainter != null && artworkPainter is AsyncImagePainter) {
                    Image(loadingPainter, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.align(Alignment.Center).requiredSize(width, width * 1.5f))
                }
                if (artworkPainter != null) {
                    Image(artworkPainter, item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else if (imageRequest != null) {
                    AsyncImage(
                        model = imageRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (trailerKey != null) {
                    TrailerPlayer(
                        youtubeKey = trailerKey,
                        delayMs = startDelayMs,
                        volume = trailerVolume,
                        // Most trailers are letterboxed inside a 16:9 frame: zoom past the
                        // black bars so the video fills the card.
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = NETFLIX_CARD_TRAILER_ZOOM
                            scaleY = NETFLIX_CARD_TRAILER_ZOOM
                        }
                    )
                }
                // The title stays over a playing trailer.
                if (showTitle) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.5f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.65f)
                                )
                            )
                    )
                }
                if (showTitle && !logoUrl.isNullOrBlank()) {
                    CardClearLogo(
                        url = logoUrl,
                        width = width *
                            if (compactTitle) NETFLIX_CARD_COMPACT_LOGO_WIDTH_FRACTION else NETFLIX_CARD_LOGO_WIDTH_FRACTION,
                        height = height *
                            if (compactTitle) NETFLIX_CARD_COMPACT_LOGO_HEIGHT_FRACTION else NETFLIX_CARD_LOGO_HEIGHT_FRACTION,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = if (compactTitle) 16.dp else 20.dp, bottom = if (compactTitle) 14.dp else 18.dp)
                            .testTag("netflix_logo_${item.mediaType}_${item.id}")
                    )
                } else if (showTitle) {
                    Text(
                        text = item.title,
                        style = ArflixTypography.sectionTitle.copy(
                            fontSize = if (compactTitle) 17.sp else 22.sp,
                            fontWeight = FontWeight.Black,
                            shadow = NetflixTextShadow
                        ),
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 16.dp, bottom = 16.dp)
                            .fillMaxWidth(0.6f)
                    )
                }
                if (item.isWatched) {
                    WatchedBadge(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp, bottom = 12.dp)
                            .testTag("netflix_watched_${item.mediaType}_${item.id}"),
                        size = 18.dp
                    )
                }
            }
        }
    }
}

private fun MediaItem.isIptvChannel(): Boolean = status?.startsWith("iptv:") == true

/** "LIVE  Channel • Group": the channel's metadata line. */
@Composable
private fun NetflixLiveLine(item: MediaItem) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.live).uppercase(),
            style = ArflixTypography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.Black),
            color = Color.White,
            modifier = Modifier
                .background(Color(0xFFE50914), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
        Text(
            text = listOf(item.title, item.subtitle).filter { it.isNotBlank() }.distinct().joinToString("  •  "),
            style = ArflixTypography.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** An open channel card: its last picture or its logo, and the border while focused. Its live preview is [NetflixChannelPreview]. */
@Composable
private fun NetflixChannelCard(
    item: MediaItem,
    width: Dp,
    height: Dp,
    isFocused: Boolean,
    onMediaPlaced: ((LayoutCoordinates) -> Unit)?
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .then(if (isFocused) Modifier.netflixFocusRing(focusRingColor()) else Modifier)
            .padding(CHANNEL_CARD_PADDING)
            .then(if (onMediaPlaced != null) Modifier.onGloballyPositioned(onMediaPlaced) else Modifier)
            .clip(RoundedCornerShape(3.dp))
            .testTag("netflix_channel_${item.id}")
    ) {
        NetflixChannelLogo(item)
    }
}

private const val CHANNEL_LOGO_WIDTH = 0.4f
private const val CHANNEL_LOGO_HEIGHT = 0.5f
private val CHANNEL_CARD_PADDING = 4.dp

/** The logo of an open channel card, in the size [NetflixChannelLogo] asks for. */
private fun channelLogoRequest(
    context: android.content.Context, density: androidx.compose.ui.unit.Density, item: MediaItem, width: Dp, height: Dp
): ImageRequest =
    with(density) {
        ImageRequest.Builder(context)
            .data(item.image)
            .size(
                ((width - CHANNEL_CARD_PADDING * 2) * CHANNEL_LOGO_WIDTH).roundToPx().coerceAtLeast(1),
                ((height - CHANNEL_CARD_PADDING * 2) * CHANNEL_LOGO_HEIGHT).roundToPx().coerceAtLeast(1)
            )
            .build()
    }

@Composable
private fun NetflixChannelLogo(item: MediaItem) {
    val picture = rememberChannelPicture(item)
    if (picture != null) {
        ChannelPictureCard(item, picture, Modifier.fillMaxSize())
        return
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF15161A)),
        contentAlignment = Alignment.Center
    ) {
        if (item.image.isNotBlank()) {
            AsyncImage(
                model = item.image,
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth(CHANNEL_LOGO_WIDTH)
                    .fillMaxHeight(CHANNEL_LOGO_HEIGHT)
            )
        } else {
            Text(
                text = item.title,
                style = ArflixTypography.sectionTitle.copy(fontSize = 24.sp, fontWeight = FontWeight.Black),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * The live preview over the focused channel card. The channel's last picture or logo covers the surface until the
 * focused channel's own stream renders, so the previous channel's last frame never shows
 * on the new card.
 */
@Composable
private fun NetflixChannelPreview(
    player: androidx.media3.exoplayer.ExoPlayer,
    focusedItem: MediaItem,
    streamItem: MediaItem?,
    pictureChannelId: String?,
    modifier: Modifier = Modifier
) {
    var frameShown by remember(focusedItem.id) { mutableStateOf(false) }
    val latestFocused by rememberUpdatedState(focusedItem)
    val latestStream by rememberUpdatedState(streamItem)
    DisposableEffect(player, focusedItem.id) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() {
                if (latestStream.isSameHomeHero(latestFocused)) frameShown = true
            }

            // Returning to the channel that is still prepared resumes without a new first frame.
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && player.videoSize.width > 0 && latestStream.isSameHomeHero(latestFocused)) {
                    frameShown = true
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    Box(modifier = modifier.clip(RoundedCornerShape(3.dp))) {
        HomeHeroVideoSurface(player = player, modifier = Modifier.fillMaxSize(), pictureChannelId = pictureChannelId)
        if (!frameShown) NetflixChannelLogo(focusedItem)
    }
}


/**
 * The vertical rails move only through requestScrollToItem / scrollToItem, which never call the
 * default prefetcher (it reacts to scroll deltas). Without this, each newly revealed row is
 * composed and measured in one frame in the middle of the morph animation. After every layout,
 * schedule the row just below the last visible one so it is built ahead of time.
 */
@OptIn(ExperimentalFoundationApi::class)
private class NetflixNextRowPrefetchStrategy : LazyListPrefetchStrategy {
    private var scheduledIndex = -1
    private var handle: LazyLayoutPrefetchState.PrefetchHandle? = null

    override fun LazyListPrefetchScope.onScroll(delta: Float, layoutInfo: LazyListLayoutInfo) = Unit

    override fun LazyListPrefetchScope.onVisibleItemsUpdated(layoutInfo: LazyListLayoutInfo) {
        val next = (layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: return) + 1
        if (next == scheduledIndex || next >= layoutInfo.totalItemsCount) return
        handle?.cancel()
        scheduledIndex = next
        handle = schedulePrefetch(next)
    }

    override fun NestedPrefetchScope.onNestedPrefetch(firstVisibleItemIndex: Int) = Unit
}

/**
 * The focused card's frame: a thin ring hugging the card's edge, concentric with its
 * rounded corners. It overlaps the artwork by half a pixel, so no dark seam shows between the
 * ring and the picture. Drawn outside the card's layout, so the morph keeps the card's size.
 */
private fun Modifier.netflixFocusRing(ringColor: () -> Color): Modifier = drawWithContent {
    drawContent()
    val stroke = 2.dp.toPx()
    val inset = stroke / 2f - 0.5f
    val radius = androidx.compose.ui.geometry.CornerRadius(CardCornerRadius.toPx() + inset)
    drawRoundRect(
        ringColor(),
        androidx.compose.ui.geometry.Offset(-inset, -inset),
        androidx.compose.ui.geometry.Size(size.width + inset * 2, size.height + inset * 2),
        radius,
        style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
    )
}

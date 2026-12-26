package com.arflix.tv.ui.screens.details

import com.arflix.tv.ui.focus.TvPivotScroll

import androidx.activity.compose.BackHandler
import android.content.Context
import android.graphics.Bitmap
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import com.arflix.tv.ui.components.WatchedBadge
import com.arflix.tv.ui.components.LocalBottomBarInset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed as standardItemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.mutableStateMapOf
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import com.arflix.tv.ui.screens.profile.PinEntryDialog
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import coil.ImageLoader
import coil.imageLoader
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import coil.size.Precision
import com.arflix.tv.R
import com.arflix.tv.data.model.CastMember
import com.arflix.tv.data.model.Episode
import com.arflix.tv.data.model.EpisodeIdentity
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.Review
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.data.repository.addonNoticeRows
import com.arflix.tv.data.repository.externalLinksOf
import com.arflix.tv.data.repository.isAddonNoticeRow
import com.arflix.tv.data.repository.isExternalLinkRow
import com.arflix.tv.data.repository.MdbExternalRating
import com.arflix.tv.data.repository.YouTubeCollection
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.ui.components.EpisodeContextMenu
import com.arflix.tv.ui.components.KeepScreenOn
import com.arflix.tv.ui.components.SeasonContextMenu
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.components.AppTopBar
import com.arflix.tv.ui.components.AppTopBarContentTopInset
import com.arflix.tv.ui.components.CardLayoutMode
import com.arflix.tv.ui.components.DetailsTvHeroLayout
import com.arflix.tv.ui.components.fadeUnderTopBar
import com.arflix.tv.ui.components.fadeWithHeroOffset
import com.arflix.tv.ui.components.AppTopBarHeight
import com.arflix.tv.ui.components.MediaCard
import com.arflix.tv.ui.components.PersonModal
import com.arflix.tv.ui.components.PosterCard
import com.arflix.tv.ui.components.resolveDetailsBackdropHeightDp
import com.arflix.tv.ui.components.MobileDetailsArtwork
import com.arflix.tv.ui.components.mobileDetailsArtworkSource
import com.arflix.tv.ui.components.rememberCatalogueRowLayoutMode
import com.arflix.tv.ui.components.SidebarItem
import com.arflix.tv.ui.components.SkeletonDetailsPage
import com.arflix.tv.ui.components.SkeletonEpisodeCard
import com.arflix.tv.ui.components.StreamSelector
import com.arflix.tv.ui.components.addSourceRow
import com.arflix.tv.ui.components.isAddSourceRow
import com.arflix.tv.ui.components.YouTubeTrailerModal
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.key.onKeyEvent
import com.arflix.tv.ui.components.ListPickerMenu
import com.arflix.tv.ui.components.IptvVodSearchMenu
import com.arflix.tv.ui.components.TextInputModal
import com.arflix.tv.data.model.IptvVodSourceIds
import com.arflix.tv.ui.components.Toast
import com.arflix.tv.ui.components.topBarFocusedItem
import com.arflix.tv.ui.components.topBarMaxIndex
import com.arflix.tv.ui.focus.arvioManualBringIntoViewBoundary
import com.arflix.tv.ui.focus.arvioDpadFocusGroup
import com.arflix.tv.ui.focus.isArvioDpadNavigationKey
import com.arflix.tv.ui.focus.DetailsFocusIndices
import com.arflix.tv.ui.focus.DetailsSectionContent
import com.arflix.tv.ui.focus.FocusSection
import com.arflix.tv.ui.focus.handleLeft
import com.arflix.tv.ui.focus.handleRight
import com.arflix.tv.ui.focus.isAtLeftmost
import com.arflix.tv.ui.focus.moveDownSection
import com.arflix.tv.ui.focus.moveUpSection
import com.arflix.tv.ui.focus.rememberArvioDpadRepeatGate
import com.arflix.tv.ui.skin.ArvioFocusableSurface
import com.arflix.tv.ui.skin.ArvioSkin
import com.arflix.tv.ui.skin.rememberArvioCardShape
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.AnimationConstants
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.appBackgroundDark
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.Purple
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.Constants
import com.arflix.tv.util.ExternalAppLauncher
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.TmdbImageSizing
import com.arflix.tv.util.formatGenreName
import com.arflix.tv.util.isInCinema
import com.arflix.tv.util.parseRatingValue
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import androidx.compose.ui.res.stringResource


private object DetailsScreenRegexes {
    val YEAR_REGEX = Regex("""\d{4}""")
}

/**
 * Details screen for movies and TV shows
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun DetailsScreen(
    mediaType: MediaType,
    mediaId: Int,
    initialSeason: Int? = null,
    initialEpisode: Int? = null,
    autoPlay: Boolean = false,
    onAutoPlayHandled: () -> Unit = {},
    /** The top-level tab this page was opened from; its top bar highlights that tab. */
    originTab: SidebarItem = SidebarItem.HOME,
    viewModel: DetailsViewModel = hiltViewModel(),
    currentProfile: com.arflix.tv.data.model.Profile? = null,
    onNavigateToPlayer: (MediaType, Int, EpisodeIdentity?, String?, String?, String?, String?, Long?, String?) -> Unit,
    onNavigateToDetails: (MediaType, Int) -> Unit,
    onNavigateToCollection: (String) -> Unit = {},
    onNavigateToHome: () -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToTv: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    /** Opens the settings where a streaming source is added. */
    onNavigateToSourceSettings: () -> Unit = onNavigateToSettings,
    onSwitchProfile: () -> Unit = {},
    onFullscreenChanged: (Boolean) -> Unit = {},
    onBack: () -> Unit
) {
    val isRtlLayoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val rawUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val kidsFilterState by viewModel.kidsFilterState.collectAsStateWithLifecycle()
    val listPicker by viewModel.listPicker.collectAsStateWithLifecycle()
    // A kids profile sees the rows age-filtered; any other profile gets the state unchanged.
    val uiState = remember(rawUiState, kidsFilterState) {
        viewModel.applyKidsFilter(rawUiState, kidsFilterState)
    }
    // "Add to list" sits at the end of the action row, after "View Collection" when present,
    // so the D-pad button indices stay contiguous; -1 hides it (no Trakt/MDBList connected).
    var hasPersonalLists by remember(mediaType, mediaId) { mutableStateOf(false) }
    LaunchedEffect(mediaType, mediaId) {
        hasPersonalLists = mediaId > 0 && viewModel.hasPersonalLists()
    }
    val usePosterCards = rememberCatalogueRowLayoutMode("details:similar") == CardLayoutMode.POSTER
    val context = LocalContext.current
    // A title can be reached from anywhere (a person's page, a deep link, an old Continue
    // Watching entry), so a kids profile judges the title itself and leaves when it fails.
    // Until the verdict is in, the page stays on its loading skeleton and ignores input: no
    // buttons, no trailer, nothing to start before the age check has passed.
    var kidsApproved by remember(mediaType, mediaId) { mutableStateOf(false) }
    LaunchedEffect(mediaType, mediaId, kidsFilterState.isActive) {
        if (!kidsFilterState.isActive) return@LaunchedEffect
        if (viewModel.isAllowedForKids(mediaType, mediaId)) {
            kidsApproved = true
        } else {
            android.widget.Toast.makeText(
                context, R.string.kids_title_blocked, android.widget.Toast.LENGTH_LONG
            ).show()
            onBack()
        }
    }
    val kidsGatePending = kidsFilterState.isActive && !kidsApproved
    val lifecycleOwner = LocalLifecycleOwner.current
    val isMobile = LocalDeviceType.current.isTouchDevice()

    // Start on buttons for both TV and movies (buttons are now shown for both)
    var focusedSection by rememberSaveable(mediaType, mediaId) { mutableStateOf(FocusSection.BUTTONS) }
    var hasEnteredDetails by rememberSaveable(mediaType, mediaId, initialSeason, initialEpisode) { mutableStateOf(false) }
    var buttonIndex by remember { mutableIntStateOf(0) }
    var episodeIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedEpisodeIdentity by rememberSaveable(mediaType, mediaId) {
        mutableStateOf<EpisodeIdentity?>(null)
    }
    var selectedEpisodeRevision by rememberSaveable(mediaType, mediaId) { mutableLongStateOf(uiState.idleSyncRevision) }
    var ratingsIndex by rememberSaveable { mutableIntStateOf(0) }
    var seasonIndex by rememberSaveable { mutableIntStateOf(0) }
    var castIndex by remember { mutableIntStateOf(0) }
    var reviewIndex by remember { mutableIntStateOf(0) }
    var similarIndex by remember { mutableIntStateOf(0) }
    var collectionIndex by remember { mutableIntStateOf(0) }

    // Sidebar state
    var isSidebarFocused by remember { mutableStateOf(false) }
    val topBarReveal = com.arflix.tv.ui.components.rememberTopBarReveal(isSidebarFocused)
    LaunchedEffect(focusedSection) { if (focusedSection == FocusSection.BUTTONS) topBarReveal.onTopRowFocused() }
    val hasProfile = currentProfile != null
    val maxSidebarIndex = topBarMaxIndex(hasProfile)
    var sidebarFocusIndex by remember { mutableIntStateOf(com.arflix.tv.ui.components.topBarSelectedIndex(originTab, hasProfile).takeIf { it >= 0 } ?: com.arflix.tv.ui.components.topBarSelectedIndex(SidebarItem.HOME, hasProfile)) }
    com.arflix.tv.ui.components.ReconcileTopBarFocus(sidebarFocusIndex, hasProfile) { sidebarFocusIndex = it }

    // Stream Selector state
    var showStreamSelector by remember { mutableStateOf(false) }
    // True while the source picker is open for "Download" rather than "Play": the same list of
    // sources, but picking one queues it for offline viewing instead of starting playback.
    var streamSelectorForDownload by remember { mutableStateOf(false) }
    // The episode a queued download applies to. Resolved when the picker is opened (from the
    // action button, or from one specific episode's context menu) so the source that gets picked
    // can never land on a different episode than the one the user was looking at.
    var downloadTargetEpisode by remember { mutableStateOf<Episode?>(null) }
    // Android 13+: without this a download still runs, but shows no progress notification.
    // Denying it changes nothing else, so the result is ignored.
    val downloadNotificationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { }
    // Every route that closes the picker clears the mode, so a stale "download" flag can never
    // turn a later Play into a silent download.
    LaunchedEffect(showStreamSelector) {
        if (!showStreamSelector) {
            streamSelectorForDownload = false
            downloadTargetEpisode = null
        }
    }
    var showTrailerPlayer by remember { mutableStateOf(false) }
    // Tell the app shell the trailer covers the screen, so the bottom bar stops
    // reserving its height. Reset on leaving, or the bar would stay hidden.
    DisposableEffect(showTrailerPlayer) {
        onFullscreenChanged(showTrailerPlayer)
        onDispose { onFullscreenChanged(false) }
    }
    KeepScreenOn(active = showTrailerPlayer)

    // Episode Context Menu state
    var showEpisodeContextMenu by remember { mutableStateOf(false) }
    var contextMenuEpisode by remember { mutableStateOf<Episode?>(null) }
    var showSeasonContextMenu by remember { mutableStateOf(false) }
    var contextMenuSeason by remember { mutableIntStateOf(1) }
    var seasonSelectDownAtMs by remember { mutableLongStateOf(0L) }
    var ignoreFirstResumeRefresh by remember(mediaType, mediaId, initialSeason, initialEpisode) { mutableStateOf(true) }
    val currentUiState = rememberUpdatedState(uiState)

    fun requestFastAutoPlay(
        imdbId: String?,
        displaySeason: Int?,
        displayEpisode: Int?,
        startPositionMs: Long?,
        tmdbSeason: Int? = displaySeason,
        tmdbEpisode: Int? = displayEpisode
    ) {
        val state = currentUiState.value
        if (!viewModel.canStartPlayback(state.idleSyncRevision)) return
        showStreamSelector = false
        val identity = state.episodes.firstOrNull {
            it.seasonNumber == displaySeason && it.episodeNumber == displayEpisode
        }?.identity ?: viewModel.resolveEpisodeIdentity(
            displaySeason = displaySeason,
            displayEpisode = displayEpisode,
            tmdbSeason = tmdbSeason,
            tmdbEpisode = tmdbEpisode
        )
        viewModel.recordPlayedEpisode(mediaId, identity)
        if (identity != null) focusedSection = FocusSection.EPISODES
        // Let the player resolve this identity. The current Details snapshot may still
        // contain another episode's sources, and starting both resolvers duplicates requests.
        onNavigateToPlayer(
            mediaType,
            mediaId,
            identity,
            imdbId,
            null,
            null,
            null,
            startPositionMs,
            null
        )
    }

    // Spoiler blur setting
    var spoilerBlurEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(context, currentProfile) {
        try {
            val prefs = context.settingsDataStore.data.first()
            val profileId = currentProfile?.id
            if (profileId != null) {
                spoilerBlurEnabled = prefs[booleanPreferencesKey("profile_${profileId}_spoiler_blur")] ?: false
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
        }
    }

    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(mediaType, mediaId, initialSeason, initialEpisode) {
        if (!hasEnteredDetails) {
            focusedSection = FocusSection.BUTTONS
            buttonIndex = 0
            episodeIndex = 0
            selectedEpisodeIdentity = null
            ratingsIndex = 0
            seasonIndex = 0
            castIndex = 0
            reviewIndex = 0
            similarIndex = 0
            isSidebarFocused = false
            hasEnteredDetails = true
        }
        viewModel.loadDetails(mediaType, mediaId, initialSeason, initialEpisode)
    }

    LaunchedEffect(uiState.episodes.size, uiState.totalSeasons, uiState.cast.size, uiState.reviews.size, uiState.similar.size) {
        if (uiState.episodes.isNotEmpty() && episodeIndex >= uiState.episodes.size) {
            episodeIndex = (uiState.episodes.size - 1).coerceAtLeast(0)
        }
        if (seasonIndex >= uiState.totalSeasons) {
            seasonIndex = (uiState.totalSeasons - 1).coerceAtLeast(0)
        }
        if (castIndex >= uiState.cast.size) {
            castIndex = (uiState.cast.size - 1).coerceAtLeast(0)
        }
        if (reviewIndex >= uiState.reviews.size) {
            reviewIndex = (uiState.reviews.size - 1).coerceAtLeast(0)
        }
        if (similarIndex >= uiState.similar.size) {
            similarIndex = (uiState.similar.size - 1).coerceAtLeast(0)
        }
    }

    // Keep watched badges and continue target fresh when returning from player.
    DisposableEffect(lifecycleOwner, mediaType, mediaId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (ignoreFirstResumeRefresh) {
                    ignoreFirstResumeRefresh = false
                } else {
                    viewModel.refreshAfterPlayerReturn()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    // Place episode focus for whichever season is actually loaded. Keyed on currentSeason (which
    // loadSeason updates atomically with episodes) so it also fixes the automatic season switch:
    // moving to a different season focuses its first episode instead of leaving focus on the
    // previously-selected episode index. For the initially-loaded season we keep the ViewModel's
    // resume / first-unwatched target. Keep the ratings heatmap page (12 episodes/page) aligned.
    LaunchedEffect(
        uiState.currentSeason,
        uiState.episodes.map { it.identity },
        uiState.initialSeasonIndex,
        uiState.initialEpisodeIndex
    ) {
        if (uiState.episodes.isEmpty()) return@LaunchedEffect
        episodeIndex = if (detailInitialEpisodeSeasonMatches(uiState.currentSeason, uiState.initialSeasonIndex, initialSeason)) {
            uiState.initialEpisodeIndex.coerceIn(0, uiState.episodes.lastIndex)
        } else {
            0
        }
        ratingsIndex = episodeIndex / 12
    }

    // Sync seasonIndex with initialSeasonIndex from ViewModel
    LaunchedEffect(uiState.initialSeasonIndex) {
        if (uiState.initialSeasonIndex > 0) {
            seasonIndex = uiState.initialSeasonIndex
        }
    }

    // Reflect the episodes of the season the user is MOVING to, not only the one they click. The
    // 100ms debounce means stepping quickly through seasons (1→4) cancels the intermediate loads
    // and only fetches the season they settle on. loadSeason() ignores duplicate/in-flight requests
    // and cancels a superseded load, so overlapping requests can't display a stale season. Episode
    // focus is reset by the currentSeason-driven effect above once the new season's episodes arrive.
    LaunchedEffect(seasonIndex) {
        val requestedSeason = detailSeasonForAutomaticSelection(seasonIndex, uiState.currentSeason, initialSeason)
        if (uiState.totalSeasons > 1 && uiState.currentSeason != requestedSeason) {
            selectedEpisodeIdentity = null
            delay(100)
            viewModel.loadSeason(requestedSeason)
        }
    }

    val hasCollectionButton = uiState.collectionId != null
    val listButtonIndex = when {
        !hasPersonalLists -> -1
        hasCollectionButton -> 6
        else -> 5
    }
    val maxActionButtonIndex = 4 + (if (hasCollectionButton) 1 else 0) + (if (hasPersonalLists) 1 else 0)
    val currentListButtonIndex = rememberUpdatedState(listButtonIndex)
    val currentEpisodeIndex = rememberUpdatedState(episodeIndex)
    val currentSelectedEpisodeIdentity = rememberUpdatedState(selectedEpisodeIdentity)
    // The episode card the user tapped, kept as an object. The phone layout
    // draws a season from its own per-season cache while uiState.episodes may still hold another
    // season (e.g. season 1 right after reopening the page), so an index or identity lookup in
    // uiState.episodes alone resolved taps to the wrong episode — usually S1E1.
    var tappedEpisode by remember { mutableStateOf<Episode?>(null) }
    val currentTappedEpisode = rememberUpdatedState(tappedEpisode)
    val currentSelectionRevision = rememberUpdatedState(selectedEpisodeRevision)
    LaunchedEffect(uiState.idleSyncRevision) {
        if (selectedEpisodeRevision != uiState.idleSyncRevision) {
            selectedEpisodeIdentity = null
            selectedEpisodeRevision = uiState.idleSyncRevision
            tappedEpisode = null
            showStreamSelector = false
        }
    }
    fun selectedEpisodeIn(state: DetailsUiState, identity: EpisodeIdentity?): Episode? =
        if (identity == null || currentSelectionRevision.value != state.idleSyncRevision) null
        else state.episodes.firstOrNull { it.identity == identity }
            ?: currentTappedEpisode.value?.takeIf { it.identity == identity }

    val onButtonClickRemembered = remember(isMobile, mediaType, mediaId) {
        { idx: Int ->
            val state = currentUiState.value
            val currentEpIdx = currentEpisodeIndex.value
            val selectedEp = selectedEpisodeIn(state, currentSelectedEpisodeIdentity.value)
            // While a post-idle sync runs the play target may still be the stale one.
            if (idx in 0..1 && !viewModel.canStartPlayback(state.idleSyncRevision)) Unit
            else if (idx == currentListButtonIndex.value) viewModel.openListPicker() else when (idx) {
                0 -> { // Play
                    val season = if (mediaType == MediaType.TV) {
                        selectedEp?.seasonNumber
                            ?: state.playSeason
                            ?: state.episodes.getOrNull(currentEpIdx)?.seasonNumber
                            ?: 1
                    } else null
                    val episode = if (mediaType == MediaType.TV) {
                        selectedEp?.episodeNumber
                            ?: state.playEpisode
                            ?: state.episodes.getOrNull(currentEpIdx)?.episodeNumber
                            ?: 1
                    } else null
                    val startPositionMs = if (
                        selectedEp != null
                    ) {
                        state.episodePlaybackProgress[selectedEp.identity]?.positionMs
                    } else if (mediaType == MediaType.TV &&
                        season == state.playSeason &&
                        episode == state.playEpisode
                    ) {
                        state.playPositionMs
                    } else if (mediaType == MediaType.MOVIE) {
                        state.playPositionMs
                    } else null

                    val youTubeVideoId = YouTubeCollection.videoIdFromMetaId(state.imdbId)
                    if (youTubeVideoId != null) {
                        // A YouTube collection video has exactly one source: play it as if
                        // it had been picked, whatever the autoplay setting says.
                        val stream = YouTubeCollection.stream(youTubeVideoId)
                        viewModel.recordPlayedEpisode(mediaId, null)
                        onNavigateToPlayer(
                            mediaType, mediaId, null, state.imdbId,
                            stream.url, stream.addonId, stream.source, startPositionMs, null
                        )
                    } else if (!state.autoPlaySingleSource) {
                        // Autoplay OFF → open the source picker; never auto-play.
                        showStreamSelector = true
                        val identity = selectedEp?.identity ?: state.episodes.firstOrNull {
                            it.seasonNumber == season && it.episodeNumber == episode
                        }?.identity ?: viewModel.resolveEpisodeIdentity(
                            displaySeason = season,
                            displayEpisode = episode,
                            tmdbSeason = state.playTmdbSeason ?: season,
                            tmdbEpisode = state.playTmdbEpisode ?: episode,
                        )
                        viewModel.loadStreams(state.imdbId, identity)
                    } else {
                        // Autoplay ON → go straight to the player; PlayerScreen auto-picks.
                        requestFastAutoPlay(
                            state.imdbId, season, episode, startPositionMs,
                            selectedEp?.tmdbSeasonNumber ?: state.playTmdbSeason ?: season,
                            selectedEp?.tmdbEpisodeNumber ?: state.playTmdbEpisode ?: episode
                        )
                    }
                }
                1 -> { // Sources
                    showStreamSelector = true
                    val ep = selectedEp ?: state.episodes.getOrNull(currentEpIdx)
                    viewModel.loadStreams(state.imdbId, ep?.identity)
                }
                2 -> { // Trailer
                    state.trailerKey?.let { showTrailerPlayer = true }
                }
                3 -> viewModel.toggleWatched(
                    selectedEp?.let { state.episodes.indexOf(it) }?.takeIf { it >= 0 } ?: currentEpIdx
                )
                4 -> viewModel.toggleWatchlist()
                DOWNLOAD_ACTION_INDEX -> if (OFFLINE_DOWNLOADS_ENABLED) { // Download (phones/tablets)
                    // Targets the selected/highlighted episode, which is also what the button
                    // spells out ("Download S1E3") — so what you see is what gets saved.
                    val ep = selectedEp ?: state.episodes.getOrNull(currentEpIdx)
                    downloadTargetEpisode = ep
                    streamSelectorForDownload = true
                    showStreamSelector = true
                    viewModel.loadStreams(state.imdbId, ep?.identity)
                }
                5 -> { // View Collection — scroll to and focus the collection row on this page
                    focusedSection = FocusSection.COLLECTION
                    collectionIndex = 0
                }
            }
        }
    }

    var autoPlayPending by rememberSaveable(mediaType, mediaId) { mutableStateOf(autoPlay) }

    LaunchedEffect(autoPlayPending, uiState.isLoading, uiState.item, uiState.isPlaybackTargetReady,
        uiState.isSyncingProgress, uiState.idleSyncRevision, kidsGatePending) {
        if (autoPlayPending && !uiState.isLoading && uiState.item != null &&
            uiState.isPlaybackTargetReady && !kidsGatePending && viewModel.canStartPlayback(uiState.idleSyncRevision)) {
            autoPlayPending = false
            onAutoPlayHandled()
            onButtonClickRemembered(0)
        }
    }

    val onSeasonClickRemembered = remember {
        { idx: Int ->
            seasonIndex = idx
            episodeIndex = 0
            selectedEpisodeIdentity = null
            ratingsIndex = 0
            viewModel.loadSeason(idx + 1)
        }
    }

    val onSeasonLongClickRemembered = remember {
        { idx: Int ->
            contextMenuSeason = idx + 1
            showSeasonContextMenu = true
        }
    }

    val onEpisodeItemLongClickRemembered: (Episode) -> Unit = remember {
        { episode ->
            contextMenuEpisode = episode
            showEpisodeContextMenu = true
        }
    }
    val onEpisodeItemClickRemembered: (Episode) -> Unit = remember(isMobile, mediaType, mediaId) {
        { ep: Episode ->
            val state = currentUiState.value
            if (viewModel.canStartPlayback(state.idleSyncRevision)) {
                selectedEpisodeRevision = state.idleSyncRevision
                tappedEpisode = ep
                val idx = state.episodes.indexOfFirst { it.identity == ep.identity }
                if (idx >= 0) episodeIndex = idx
                if (isMobile && currentSelectedEpisodeIdentity.value != ep.identity) {
                    selectedEpisodeIdentity = ep.identity
                } else if (isMobile || !state.autoPlaySingleSource) {
                    selectedEpisodeIdentity = ep.identity
                    showStreamSelector = true
                    viewModel.loadStreams(state.imdbId, ep.identity)
                } else {
                    requestFastAutoPlay(
                        state.imdbId, ep.seasonNumber, ep.episodeNumber,
                        state.episodePlaybackProgress[ep.identity]?.positionMs,
                        ep.tmdbSeasonNumber, ep.tmdbEpisodeNumber
                    )
                }
            }
        }
    }
    val onEpisodeClickRemembered: (Int) -> Unit = remember(onEpisodeItemClickRemembered) {
        { idx: Int ->
            currentUiState.value.episodes.getOrNull(idx)?.let { onEpisodeItemClickRemembered(it) }
            Unit
        }
    }

    val onCastClickRemembered = remember {
        { idx: Int ->
            val member = currentUiState.value.cast.getOrNull(idx)
            if (member != null) {
                viewModel.loadPerson(member.id)
            }
        }
    }

    val onSimilarClickRemembered = remember {
        { idx: Int ->
            val sim = currentUiState.value.similar.getOrNull(idx)
            if (sim != null) {
                onNavigateToDetails(sim.mediaType, sim.id)
            }
        }
    }

    val onCollectionClickRemembered = remember {
        { idx: Int ->
            val item = currentUiState.value.collectionItems.getOrNull(idx)
            if (item != null) {
                onNavigateToDetails(item.mediaType, item.id)
            }
        }
    }

    BackHandler(enabled = !showStreamSelector && !showEpisodeContextMenu && !showSeasonContextMenu && !uiState.showPersonModal && !showTrailerPlayer) {
        // Issue 2: leaving within the dwell window must not leak a scraping session.
        viewModel.cancelStreamPrefetch()
        onBack()
    }

    // Issue 2: leaving the composition by any path (nav pop, player launch,
    // Similar-chain replace) cancels the pending dwell / running prefetch.
    DisposableEffect(mediaType, mediaId) {
        onDispose { viewModel.cancelStreamPrefetch() }
    }

    // D-pad key handler — only used on TV (skipped on mobile/touch devices)
    val dpadRepeatGate = rememberArvioDpadRepeatGate(
        horizontalMinRepeatIntervalMs = 80L,
        verticalMinRepeatIntervalMs = 112L
    )
    val keyModifier = if (isMobile) Modifier else Modifier.onPreviewKeyEvent { event ->
                if (kidsGatePending) {
                    if (event.type == KeyEventType.KeyUp && (event.key == Key.Back || event.key == Key.Escape)) onBack()
                    return@onPreviewKeyEvent true
                }
                // Check if any modal is showing — let the modal handle all keys exclusively
                if (showStreamSelector || showEpisodeContextMenu || showSeasonContextMenu || uiState.showPersonModal || showTrailerPlayer || listPicker != null) {
                    return@onPreviewKeyEvent false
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
                if (
                    event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionUp || event.key == Key.DirectionDown) &&
                    event.nativeKeyEvent.repeatCount > 0
                ) {
                    return@onPreviewKeyEvent true
                }
                if (event.type == KeyEventType.KeyDown) {
                    // One physical OK press performs one action, even while a Bluetooth remote
                    // repeats its DOWN events. Season holds are timed from the original DOWN.
                    if ((event.key == Key.Enter || event.key == Key.DirectionCenter) &&
                        event.nativeKeyEvent.repeatCount > 0
                    ) return@onPreviewKeyEvent true

                    val isRtl = isRtlLayoutDirection
                    val actualKey = event.key
                    val logicalKey = if (isRtl) {
                        when (actualKey) {
                            Key.DirectionLeft -> Key.DirectionRight
                            Key.DirectionRight -> Key.DirectionLeft
                            else -> actualKey
                        }
                    } else actualKey
                    topBarReveal.onKeyDown(actualKey, isSidebarFocused)

                    when (logicalKey) {
                        Key.Back, Key.Escape -> {
                            onBack()
                            true
                        }
                        Key.DirectionLeft -> {
                            if (isSidebarFocused) {
                                if (sidebarFocusIndex > 0) {
                                    sidebarFocusIndex = (sidebarFocusIndex - 1).coerceIn(0, maxSidebarIndex)
                                }
                                true
                            } else {
                                // At the leftmost item focus goes to the sidebar;
                                // otherwise move within the section (rules in TvFocusCoordinator).
                                val atLeftmost = isAtLeftmost(
                                    focusedSection,
                                    DetailsFocusIndices(
                                        buttonIndex, episodeIndex, ratingsIndex, seasonIndex,
                                        castIndex, reviewIndex, similarIndex, collectionIndex
                                    )
                                )
                                if (atLeftmost) {
                                    true
                                } else {
                                    handleLeft(
                                        focusedSection, buttonIndex, episodeIndex, ratingsIndex, seasonIndex, castIndex, reviewIndex, similarIndex, collectionIndex,
                                        { buttonIndex = it }, { episodeIndex = it }, { ratingsIndex = it }, { seasonIndex = it },
                                        { castIndex = it }, { reviewIndex = it }, { similarIndex = it },
                                        { collectionIndex = it }
                                    )
                                }
                            }
                        }
                        Key.DirectionRight -> {
                            if (isSidebarFocused) {
                                if (sidebarFocusIndex < maxSidebarIndex) {
                                    sidebarFocusIndex = (sidebarFocusIndex + 1).coerceIn(0, maxSidebarIndex)
                                }
                                true
                            } else {
                                handleRight(
                                    focusedSection, buttonIndex, episodeIndex, ratingsIndex, seasonIndex, castIndex, reviewIndex, similarIndex, collectionIndex,
                                    maxActionButtonIndex,
                                    uiState.episodes.size,
                                    (uiState.episodes.size + 11) / 12,
                                    uiState.totalSeasons,
                                    uiState.cast.size,
                                    uiState.reviews.size,
                                    uiState.similar.size,
                                    uiState.collectionItems.size,
                                    { buttonIndex = it }, { episodeIndex = it }, { ratingsIndex = it }, { seasonIndex = it },
                                    { castIndex = it }, { reviewIndex = it }, { similarIndex = it },
                                    { collectionIndex = it }
                                )
                            }
                        }
                        Key.DirectionUp -> {
                            if (isSidebarFocused) {
                                true
                            } else {
                                // Vertical section order (rules in TvFocusCoordinator):
                                // BUTTONS -> SEASONS -> EPISODES -> RATINGS -> CAST
                                //   -> REVIEWS -> COLLECTION -> SIMILAR
                                val isTV = mediaType == MediaType.TV
                                val hasEpisodes = uiState.episodes.isNotEmpty()
                                val hasAnyValidRating = uiState.episodes.any { (it.imdbRating.toFloatOrNull() ?: 0f) > 0f }
                                val content = DetailsSectionContent(
                                    episodeCount = uiState.episodes.size,
                                    totalSeasons = uiState.totalSeasons,
                                    ratingsPageCount = (uiState.episodes.size + 11) / 12,
                                    castCount = uiState.cast.size,
                                    reviewCount = uiState.reviews.size,
                                    similarCount = uiState.similar.size,
                                    collectionCount = uiState.collectionItems.size,
                                    maxButtonIndex = maxActionButtonIndex,
                                    isTv = isTV,
                                    hasRatingsSection = isTV && hasEpisodes && uiState.showEpisodeRatings && hasAnyValidRating
                                )
                                if (focusedSection == FocusSection.BUTTONS) {
                                    isSidebarFocused = true
                                }
                                focusedSection = moveUpSection(focusedSection, content)
                                true
                            }
                        }
                        Key.DirectionDown -> {
                            if (isSidebarFocused) {
                                isSidebarFocused = false
                                true
                            } else {
                                // Vertical section order (rules in TvFocusCoordinator):
                                // BUTTONS -> SEASONS -> EPISODES -> RATINGS -> CAST
                                //   -> REVIEWS -> COLLECTION -> SIMILAR
                                val isTV = mediaType == MediaType.TV
                                val hasEpisodes = uiState.episodes.isNotEmpty()
                                val hasAnyValidRating = uiState.episodes.any { (it.imdbRating.toFloatOrNull() ?: 0f) > 0f }
                                val content = DetailsSectionContent(
                                    episodeCount = uiState.episodes.size,
                                    totalSeasons = uiState.totalSeasons,
                                    ratingsPageCount = (uiState.episodes.size + 11) / 12,
                                    castCount = uiState.cast.size,
                                    reviewCount = uiState.reviews.size,
                                    similarCount = uiState.similar.size,
                                    collectionCount = uiState.collectionItems.size,
                                    maxButtonIndex = maxActionButtonIndex,
                                    isTv = isTV,
                                    hasRatingsSection = isTV && hasEpisodes && uiState.showEpisodeRatings && hasAnyValidRating
                                )
                                focusedSection = moveDownSection(focusedSection, content)
                                true
                            }
                        }
                        Key.Enter, Key.DirectionCenter -> {
                            if (!isSidebarFocused && focusedSection == FocusSection.SEASONS) {
                                if (seasonSelectDownAtMs == 0L) {
                                    seasonSelectDownAtMs = SystemClock.elapsedRealtime()
                                }
                                return@onPreviewKeyEvent true
                            }
                            if (isSidebarFocused) {
                                if (hasProfile && sidebarFocusIndex == 0) {
                                    onSwitchProfile()
                                } else {
                                    when (topBarFocusedItem(sidebarFocusIndex, hasProfile)) {
                                        SidebarItem.SEARCH -> onNavigateToSearch()
                                        SidebarItem.HOME -> onNavigateToHome()
                                        SidebarItem.WATCHLIST -> onNavigateToWatchlist()
                                        SidebarItem.TV -> onNavigateToTv()
                                        SidebarItem.NEWS -> com.arflix.tv.ui.components.NewsNavigation.open(); SidebarItem.MUSIC -> com.arflix.tv.ui.components.MusicNavigation.open()
                                        SidebarItem.SETTINGS -> onNavigateToSettings()
                                        null -> Unit
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }
                            when (focusedSection) {
                                FocusSection.BUTTONS -> {
                                    onButtonClickRemembered(buttonIndex)
                                }
                                FocusSection.EPISODES -> {
                                    onEpisodeClickRemembered(episodeIndex)
                                }
                                FocusSection.SEASONS -> {
                                    episodeIndex = 0
                                    ratingsIndex = 0
                                    selectedEpisodeIdentity = null
                                    viewModel.loadSeason(seasonIndex + 1)
                                }
                                FocusSection.RATINGS -> {
                                }
                                FocusSection.CAST -> {
                                    val member = uiState.cast.getOrNull(castIndex)
                                    if (member != null) {
                                        viewModel.loadPerson(member.id)
                                    }
                                }
                                FocusSection.REVIEWS -> {
                                    // Reviews don't have an action on Enter, just focus
                                }
                                FocusSection.SIMILAR -> {
                                    val similar = uiState.similar.getOrNull(similarIndex)
                                    if (similar != null) {
                                        onNavigateToDetails(similar.mediaType, similar.id)
                                    }
                                }
                                FocusSection.COLLECTION -> {
                                    val collectionItem = uiState.collectionItems.getOrNull(collectionIndex)
                                    if (collectionItem != null) {
                                        onNavigateToDetails(collectionItem.mediaType, collectionItem.id)
                                    }
                                }
                            }
                            true
                        }
                        // Long press or menu key for context menu
                        Key.Menu -> {
                            if (focusedSection == FocusSection.EPISODES) {
                                contextMenuEpisode = uiState.episodes.getOrNull(episodeIndex)
                                showEpisodeContextMenu = true
                            } else if (focusedSection == FocusSection.SEASONS) {
                                contextMenuSeason = seasonIndex + 1
                                showSeasonContextMenu = true
                            }
                            true
                        }
                        else -> false
                    }
                } else if (event.type == KeyEventType.KeyUp && (event.key == Key.Enter || event.key == Key.DirectionCenter)) {
                    if (!isSidebarFocused && focusedSection == FocusSection.SEASONS && seasonSelectDownAtMs > 0L) {
                        val heldMs = SystemClock.elapsedRealtime() - seasonSelectDownAtMs
                        seasonSelectDownAtMs = 0L
                        if (heldMs >= 900L) {
                            contextMenuSeason = seasonIndex + 1
                            showSeasonContextMenu = true
                        } else {
                            episodeIndex = 0
                            ratingsIndex = 0
                            viewModel.loadSeason(seasonIndex + 1)
                        }
                        true
                    } else {
                        seasonSelectDownAtMs = 0L
                        false
                    }
                } else false
            }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
            .then(keyModifier)
            .focusRequester(focusRequester)
            .focusable()
    ) {
        // Main content - full screen with sidebar overlay (same as HomeScreen)
        Crossfade(
            targetState = uiState.isLoading || uiState.item == null || kidsGatePending,
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            label = "details_loading_crossfade"
        ) { loading ->
            if (loading) {
                // Use skeleton loader for better UX
                SkeletonDetailsPage(
                    isTV = mediaType == MediaType.TV,
                    isMobile = isMobile,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                uiState.item?.let { item ->
                    val selectedEpisode = selectedEpisodeIn(uiState, selectedEpisodeIdentity)
                    val selectedProgress = selectedEpisode?.let {
                        uiState.episodePlaybackProgress[it.identity]
                    }
                    val effectivePlayLabel = if (uiState.isSyncingProgress) {
                        context.getString(R.string.syncing_progress)
                    } else selectedEpisode?.let { episode ->
                        context.getString(
                            if (selectedProgress != null) {
                                R.string.continue_season_episode
                            } else {
                                R.string.play_season_episode
                            },
                            episode.seasonNumber,
                            episode.episodeNumber
                        )
                    } ?: uiState.playLabel
                    DetailsContent(
                        item = item,
                        logoUrl = uiState.logoUrl,
                        textlessPosterUrl = uiState.textlessPosterUrl,
                        textlessBackdropUrl = uiState.textlessBackdropUrl,
                        episodes = uiState.episodes,
                        totalSeasons = uiState.totalSeasons,
                        currentSeason = uiState.currentSeason,
                        cast = uiState.cast,
                        reviews = uiState.reviews,
                        similar = uiState.similar,
                        similarLogoUrls = uiState.similarLogoUrls,
                        collectionItems = uiState.collectionItems,
                        collectionName = uiState.collectionName,
                        hasCollectionAction = uiState.collectionId != null,
                        listButtonIndex = listButtonIndex,
                        collectionIndex = collectionIndex,
                        focusedSection = focusedSection,
                        buttonIndex = buttonIndex,
                        episodeIndex = episodeIndex,
                        ratingsIndex = ratingsIndex,
                        seasonIndex = seasonIndex,
                        castIndex = castIndex,
                        reviewIndex = reviewIndex,
                        similarIndex = similarIndex,
                        isInWatchlist = uiState.isInWatchlist,
                        isYouTubeVideo = uiState.isYouTubeVideo,
                        genres = uiState.genres,
                        budget = uiState.budget,
                        externalRatings = uiState.externalRatings,
                        seasonProgress = uiState.seasonProgress,
                        episodePlaybackProgress = uiState.episodePlaybackProgress,
                        selectedEpisodeIdentity = selectedEpisodeIdentity.takeIf { selectedEpisodeRevision == uiState.idleSyncRevision },
                        playLabel = effectivePlayLabel,
                        showEpisodeRatings = uiState.showEpisodeRatings,
                        hasTrailer = uiState.trailerKey != null,
                        contentHasFocus = !isSidebarFocused,
                        topBarReveal = topBarReveal,
                        usePosterCards = usePosterCards,
                        isMobile = isMobile,
                        spoilerBlurEnabled = spoilerBlurEnabled,
                        isLoading = uiState.isLoading,
                        isSeasonLoading = uiState.isSeasonLoading,
                        onBack = onBack,
                        onButtonClick = onButtonClickRemembered,
                        onSeasonClick = onSeasonClickRemembered,
                        onSeasonLongClick = onSeasonLongClickRemembered,
                        onEpisodeClick = onEpisodeClickRemembered,
                        onEpisodeItemClick = onEpisodeItemClickRemembered,
                        onEpisodeItemLongClick = onEpisodeItemLongClickRemembered,
                        onCastClick = onCastClickRemembered,
                        onSimilarClick = onSimilarClickRemembered,
                        onCollectionClick = onCollectionClickRemembered
                    )
                }
            }
        }

        if (!LocalDeviceType.current.isTouchDevice()) {
            AppTopBar(
                selectedItem = originTab,
                isFocused = isSidebarFocused,
                focusedIndex = sidebarFocusIndex,
                profile = currentProfile,
                reveal = topBarReveal
            )
        }

        // Person Modal
        PersonModal(
            isVisible = uiState.showPersonModal,
            person = uiState.selectedPerson,
            isLoading = uiState.isLoadingPerson,
            onClose = { viewModel.closePersonModal() },
            onMediaClick = { type, id ->
                viewModel.closePersonModal()
                onNavigateToDetails(type, id)
            }
        )

        if (uiState.youTubeParentPinRequested) {
            PinEntryDialog(
                title = stringResource(R.string.youtube_parent_pin_title),
                onPinConfirmed = viewModel::submitYouTubeParentPin,
                onDismiss = viewModel::dismissYouTubeParentPin
            )
        }

        if (showTrailerPlayer && uiState.trailerKey != null) {
            YouTubeTrailerModal(
                youtubeKey = uiState.trailerKey!!,
                onClose = {
                    showTrailerPlayer = false
                    runCatching { focusRequester.requestFocus() }
                }
            )
        }
        // Stream Selector Modal
        // With "only search Telegram when clicking", Telegram is offered as a row the user selects
        // (see TelegramSearchRow). It is added here, for display only: autoplay, pre-warming and
        // every other reader of uiState.streams never see it.
        val telegramRowLabel = when (uiState.telegramSearchRow) {
            TelegramSearchRow.HIDDEN -> null
            TelegramSearchRow.IDLE -> stringResource(R.string.telegram_search_row_idle).touchTapWording(LocalDeviceType.current.isTouchDevice())
                .takeIf { uiState.streams.none { it.addonId == TELEGRAM_SEARCH_ROW.addonId } }
            TelegramSearchRow.SEARCHING -> stringResource(R.string.telegram_search_row_searching)
            TelegramSearchRow.NONE -> stringResource(R.string.telegram_search_row_none)
        }
        // Likewise the "Search YouTube" row (Settings > Sources > YouTube): searched on press only.
        val youTubeRowLabel = when (uiState.youTubeSourceRow) {
            YouTubeSourceRow.HIDDEN -> null
            YouTubeSourceRow.IDLE -> stringResource(R.string.youtube_source_row_idle).touchTapWording(LocalDeviceType.current.isTouchDevice())
            YouTubeSourceRow.SEARCHING -> stringResource(R.string.youtube_source_row_searching)
            YouTubeSourceRow.NONE -> stringResource(R.string.youtube_source_row_none)
            YouTubeSourceRow.FAILED -> stringResource(R.string.youtube_source_row_failed)
        }
        // "Search your IPTV playlist" (#1218): fixes a title the automatic match missed.
        val iptvVodSearchRowLabel = if (uiState.iptvVodSearchRow) {
            stringResource(R.string.iptv_vod_search_row).touchTapWording(LocalDeviceType.current.isTouchDevice())
        } else null
        // Without any source, the way to add one leads the list.
        val addSourceRow = if (!uiState.hasStreamingAddons && !uiState.isLoadingStreams && uiState.streams.isEmpty()) {
            addSourceRow(stringResource(R.string.get_started_title), stringResource(R.string.settings))
        } else null
        // Addon messages (AIOStreams "[❌] Comet …") are display-only rows like the Telegram row, and
        // so are links to other apps (WatchHub), which can't be downloaded.
        val opensAppHint = stringResource(R.string.source_opens_in_app)
        val isTvDevice = !LocalDeviceType.current.isTouchDevice()
        val listedNotices = if (streamSelectorForDownload) uiState.addonNotices.filterNot { it.opensOtherApp } else uiState.addonNotices
        val selectorStreams = remember(
            uiState.streams, listedNotices, telegramRowLabel, youTubeRowLabel, iptvVodSearchRowLabel, addSourceRow, opensAppHint
        ) {
            val withNotices = listOfNotNull(addSourceRow) + uiState.streams + addonNoticeRows(listedNotices, opensAppHint, isTvDevice)
            val withTelegram = if (telegramRowLabel == null) withNotices
            else withNotices + TELEGRAM_SEARCH_ROW.copy(source = telegramRowLabel)
            val withYouTube = if (youTubeRowLabel == null) withTelegram
            else withTelegram + YOUTUBE_SEARCH_ROW.copy(source = youTubeRowLabel)
            if (iptvVodSearchRowLabel == null) withYouTube
            else withYouTube + IPTV_VOD_SEARCH_ROW.copy(source = iptvVodSearchRowLabel)
        }
        StreamSelector(
            // Hidden while the playlist search is open, so that search owns the remote; reopening
            // puts focus back on the list, where a linked entry now shows.
            isVisible = showStreamSelector && uiState.iptvVodSearch == null,
            streams = selectorStreams,
            selectedStream = null,
            recentSource = uiState.recentSource,
            isLoading = uiState.isLoadingStreams,
            title = if (streamSelectorForDownload) {
                stringResource(R.string.downloads_select_source_title)
            } else {
                ""
            },
            subtitle = if (streamSelectorForDownload) {
                stringResource(R.string.downloads_select_source_subtitle)
            } else {
                ""
            },
            hasStreamingAddons = uiState.hasStreamingAddons,
            addonOrderedIds = uiState.addonOrderedIds,
            completedAddons = uiState.completedAddons,
            totalAddons = uiState.totalAddons,
            streamSearchStartTime = uiState.streamSearchStartTime,
            pluginScrapersLoading = uiState.pluginScrapersLoading,
            loadingPluginNames = uiState.loadingPluginNames,
            preferredAudioLanguage = uiState.preferredAudioLanguage,
            mediaTitle = uiState.item?.title.orEmpty(),
            onFocusedStream = { stream ->
                if (!isTelegramSearchRow(stream) && !isYouTubeSearchRow(stream) && !isAddonNoticeRow(stream) &&
                    !isIptvVodSearchRow(stream) && !isAddSourceRow(stream) && !isExternalLinkRow(stream)) {
                    viewModel.prewarmStreamsAround(stream, uiState.streams)
                }
            },
            onSelect = { stream ->
                if (!viewModel.canStartPlayback(uiState.idleSyncRevision) ||
                    currentSelectionRevision.value != uiState.idleSyncRevision) return@StreamSelector
                if (isAddSourceRow(stream)) {
                    showStreamSelector = false
                    onNavigateToSourceSettings()
                    return@StreamSelector
                }
                if (isTelegramSearchRow(stream)) {
                    viewModel.searchTelegramNow()
                    return@StreamSelector
                }
                if (isYouTubeSearchRow(stream)) {
                    viewModel.searchYouTubeSourceNow()
                    return@StreamSelector
                }
                if (isIptvVodSearchRow(stream)) {
                    viewModel.openIptvVodSearch()
                    return@StreamSelector
                }
                if (isAddonNoticeRow(stream)) {
                    viewModel.showToast(
                        listOf(stream.source, stream.description).filterNot { it.isNullOrBlank() }.joinToString(": "),
                        ToastType.ERROR
                    )
                    return@StreamSelector
                }
                if (isExternalLinkRow(stream)) {
                    // The list stays open: it is where the user returns to from the other app.
                    if (!ExternalAppLauncher.open(context, externalLinksOf(stream))) {
                        viewModel.showToast(
                            context.getString(R.string.source_no_app_for_link, stream.source),
                            ToastType.ERROR
                        )
                    }
                    return@StreamSelector
                }
                if (isPendingDebridStream(stream)) {
                    viewModel.showToast(
                        context.getString(R.string.details_toast_debrid_downloading),
                        ToastType.ERROR
                    )
                    return@StreamSelector
                }
                if (streamSelectorForDownload) {
                    // Download mode: same source list, but the pick is queued for offline viewing
                    // against the episode resolved when the picker was opened.
                    val target = if (mediaType == MediaType.TV) downloadTargetEpisode else null
                    showStreamSelector = false
                    viewModel.downloadStream(stream, target)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                        androidx.core.content.ContextCompat.checkSelfPermission(
                            context,
                            android.Manifest.permission.POST_NOTIFICATIONS
                        ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        runCatching {
                            downloadNotificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    return@StreamSelector
                }
                showStreamSelector = false
                val identity = uiState.streamsEpisodeIdentity
                    ?: uiState.episodes.firstOrNull { it.identity == selectedEpisodeIdentity }?.identity
                    ?: uiState.episodes.getOrNull(episodeIndex)?.identity
                val startPositionMs = if (mediaType == MediaType.MOVIE) {
                    uiState.playPositionMs
                } else {
                    identity?.let { uiState.episodePlaybackProgress[it]?.positionMs }
                        ?: if (
                            identity?.displaySeason == uiState.playSeason &&
                            identity?.displayEpisode == uiState.playEpisode
                        ) uiState.playPositionMs else null
                }
                viewModel.recordPlayedEpisode(mediaId, identity)
                if (identity != null) focusedSection = FocusSection.EPISODES
                // The route only carries the URL: hand the player the full source (format hints)
                // and the list it came from (failover candidates).
                com.arflix.tv.ui.screens.player.PickedSourceHandoff.put(stream, uiState.streams)
                onNavigateToPlayer(
                    mediaType, mediaId,
                    identity,
                    uiState.imdbId,
                    stream.url?.takeIf { it.isNotBlank() },
                    stream.addonId.takeIf { it.isNotBlank() },
                    stream.source.takeIf { it.isNotBlank() },
                    startPositionMs,
                    stream.iptvSourceId
                )
            },
            onClose = {
                showStreamSelector = false
                try { focusRequester.requestFocus() } catch (_: Exception) {}
            }
        )

        // Episode Context Menu
        contextMenuEpisode?.let { heldEpisode ->
            val episode = uiState.episodes.firstOrNull { it.identity == heldEpisode.identity } ?: heldEpisode
            EpisodeContextMenu(
                isVisible = showEpisodeContextMenu,
                episodeName = episode.name,
                seasonEpisode = stringResource(R.string.details_episode_code_short, episode.seasonNumber, episode.episodeNumber),
                isWatched = episode.isWatched,
                onPlay = {
                    showEpisodeContextMenu = false
                    requestFastAutoPlay(
                        uiState.imdbId, episode.seasonNumber, episode.episodeNumber,
                        uiState.episodePlaybackProgress[episode.identity]?.positionMs,
                        episode.tmdbSeasonNumber, episode.tmdbEpisodeNumber
                    )
                },
                onSelectSource = {
                    showEpisodeContextMenu = false
                    val state = currentUiState.value
                    if (viewModel.canStartPlayback(state.idleSyncRevision)) {
                        selectedEpisodeRevision = state.idleSyncRevision
                        tappedEpisode = episode
                        selectedEpisodeIdentity = episode.identity
                        val index = state.episodes.indexOfFirst { it.identity == episode.identity }
                        if (index >= 0) episodeIndex = index
                        showStreamSelector = true
                        viewModel.loadStreams(state.imdbId, episode.identity)
                    }
                },
                // Offline viewing is a phone/tablet feature: a touch long-press on an episode
                // offers it here; TV's episode menu stays as it was.
                onDownload = if (OFFLINE_DOWNLOADS_ENABLED && isMobile) {
                    {
                        showEpisodeContextMenu = false
                        downloadTargetEpisode = episode
                        streamSelectorForDownload = true
                        showStreamSelector = true
                        viewModel.loadStreams(uiState.imdbId, episode.identity)
                    }
                } else null,
                onToggleWatched = {
                    viewModel.markEpisodeWatched(
                        episode.seasonNumber,
                        episode.episodeNumber,
                        !episode.isWatched
                    )
                },
                onDismiss = {
                    showEpisodeContextMenu = false
                    contextMenuEpisode = null
                }
            )
        }

        SeasonContextMenu(
            isVisible = showSeasonContextMenu,
            seasonNumber = contextMenuSeason,
            onMarkSeasonWatched = {
                viewModel.markSeasonWatched(contextMenuSeason)
            },
            onMarkSeasonUnwatched = {
                viewModel.markSeasonUnwatched(contextMenuSeason)
            },
            onDismiss = {
                showSeasonContextMenu = false
            }
        )

        uiState.iptvVodSearch?.let { search ->
            if (search.editing) {
                TextInputModal(
                    isVisible = true,
                    title = stringResource(R.string.iptv_vod_search_title),
                    hint = stringResource(R.string.iptv_vod_search_hint),
                    initialValue = search.query,
                    onConfirm = viewModel::submitIptvVodSearch,
                    onCancel = viewModel::dismissIptvVodSearch
                )
            } else {
                IptvVodSearchMenu(
                    query = search.query,
                    isSearching = search.isSearching,
                    searched = search.searched,
                    isLinking = search.isLinking,
                    hits = search.hits,
                    onSearchAgain = viewModel::editIptvVodSearch,
                    onPick = viewModel::linkIptvVodHit,
                    onDismiss = viewModel::dismissIptvVodSearch
                )
            }
        }

        listPicker?.let { picker ->
            ListPickerMenu(
                title = picker.item.title,
                isLoading = picker.isLoading,
                choices = picker.choices,
                busyKeys = picker.busyKeys,
                onToggle = viewModel::toggleListMembership,
                onDismiss = {
                    viewModel.closeListPicker()
                    runCatching { focusRequester.requestFocus() }
                }
            )
        }

        // Toast notifications, above the list picker whose results they report
        uiState.toastMessage?.let { message ->
            Box(modifier = Modifier.fillMaxSize().zIndex(70f)) {
                Toast(
                    message = message,
                    type = when (uiState.toastType) {
                        com.arflix.tv.ui.screens.details.ToastType.SUCCESS -> com.arflix.tv.ui.components.ToastType.SUCCESS
                        com.arflix.tv.ui.screens.details.ToastType.ERROR -> com.arflix.tv.ui.components.ToastType.ERROR
                        com.arflix.tv.ui.screens.details.ToastType.INFO -> com.arflix.tv.ui.components.ToastType.INFO
                    },
                    isVisible = true,
                    durationMs = if (uiState.toastType == com.arflix.tv.ui.screens.details.ToastType.ERROR) 8000 else 4000,
                    onDismiss = { viewModel.dismissToast() }
                )
            }
        }
    }
}

// Focus navigation rules live in ui.focus.TvFocusCoordinator (Issue 5 Layer 1);
// DetailsScreen keeps only the state vars and applies the outcomes below.



@Composable
internal fun DetailsContent(
    item: MediaItem,
    logoUrl: String?,
    textlessPosterUrl: String? = null,
    textlessBackdropUrl: String? = null,
    episodes: List<Episode>,
    totalSeasons: Int,
    currentSeason: Int,
    cast: List<CastMember>,
    reviews: List<Review>,
    similar: List<MediaItem>,
    similarLogoUrls: Map<String, String>,
    collectionItems: List<MediaItem> = emptyList(),
    collectionName: String? = null,
    hasCollectionAction: Boolean = collectionItems.isNotEmpty(),
    listButtonIndex: Int = -1,
    collectionIndex: Int = 0,
    focusedSection: FocusSection,
    buttonIndex: Int,
    episodeIndex: Int,
    ratingsIndex: Int,
    seasonIndex: Int,
    castIndex: Int,
    reviewIndex: Int,
    similarIndex: Int,
    isInWatchlist: Boolean,
    // A YouTube video's bookmark saves it to the profile's YouTube row: drawn as a heart.
    isYouTubeVideo: Boolean = false,
    genres: List<String> = emptyList(),
    budget: String? = null,
    externalRatings: List<MdbExternalRating> = emptyList(),
    seasonProgress: Map<Int, Pair<Int, Int>> = emptyMap(),
    episodePlaybackProgress: Map<EpisodeIdentity, EpisodePlaybackProgress> = emptyMap(),
    selectedEpisodeIdentity: EpisodeIdentity? = null,
    playLabel: String? = null,
    hasTrailer: Boolean = false,
    contentHasFocus: Boolean = true,
    topBarReveal: com.arflix.tv.ui.components.TopBarReveal? = null,
    usePosterCards: Boolean = false,
    showEpisodeRatings: Boolean = false,
    isMobile: Boolean = false,
    isLoading: Boolean = false,
    isSeasonLoading: Boolean = false,
    // Persistent back callback used by the phone-layout back button overlay
    // (issue #43). No-op by default so tablet/TV callers don't need to pass it.
    onBack: () -> Unit = {},
    onButtonClick: (Int) -> Unit = {},
    onSeasonClick: (Int) -> Unit = {},
    onSeasonLongClick: ((Int) -> Unit)? = null,
    onEpisodeClick: (Int) -> Unit = {},
    onEpisodeItemClick: ((Episode) -> Unit)? = null,
    onEpisodeItemLongClick: ((Episode) -> Unit)? = null,
    onCastClick: (Int) -> Unit = {},
    spoilerBlurEnabled: Boolean = false,
    onSimilarClick: (Int) -> Unit = {},
    onCollectionClick: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val metadataLogoImageLoader = context.imageLoader
    val focusSectionForUi = if (contentHasFocus) focusedSection else null
    // === PREMIUM LAYERED TEXT SHADOWS ===
    val textShadow = Shadow(
        color = Color.Black.copy(alpha = 0.9f),
        offset = Offset(0f, 2f),
        blurRadius = 8f  // Soft spread shadow for better readability
    )

    // ===================== MOBILE LAYOUT =====================
    if (isMobile) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val navigationBottomPadding = WindowInsets.navigationBars
            .asPaddingValues()
            .calculateBottomPadding()
        val backdropHeight = resolveDetailsBackdropHeightDp(
            availableWidthDp = maxWidth.value,
            availableHeightDp = (maxHeight - navigationBottomPadding).coerceAtLeast(1.dp).value,
        ).dp
        // With a logo on top, use artwork that doesn't already print the title.
        // The profile's own poster service (issue #1209) wins; it falls back here on an error.
        val customPosterUrl = com.arflix.tv.ui.components.CustomPosters.urlFor(item, landscape = false)
        val artwork = mobileDetailsArtworkSource(
            customPosterUrl ?: if (logoUrl == null) item.image
            else textlessPosterUrl ?: if (textlessBackdropUrl != null) null else item.image,
            (if (logoUrl != null) textlessBackdropUrl else null) ?: item.backdrop,
            maxWidth <= maxHeight,
        )
        var mobileLogoFailed by remember(item.id, logoUrl) { mutableStateOf(false) }
        val mobileScrollState = rememberScrollState()
        val density = LocalDensity.current
        var stickyThreshold by remember { mutableStateOf(-1f) }
        val topBarAlpha by remember {
            derivedStateOf {
                if (stickyThreshold >= 0f && mobileScrollState.value > stickyThreshold) {
                    val overscroll = mobileScrollState.value - stickyThreshold
                    val maxOverscroll = 150f
                    (overscroll / maxOverscroll).coerceIn(0f, 1f)
                } else {
                    0f
                }
            }
        }

        val cachedSeasonEpisodes = remember { mutableStateMapOf<Int, List<Episode>>() }
        LaunchedEffect(currentSeason, episodes) {
            if (episodes.isNotEmpty() && episodes.all { it.seasonNumber == currentSeason }) {
                cachedSeasonEpisodes[currentSeason] = episodes
            }
        }

        val tvSeriesLabel = stringResource(R.string.details_label_tv_series)
        val movieLabel = stringResource(R.string.movie)
        val genreText = genres.take(2).map(::formatGenreName).joinToString(" / ").ifBlank {
            if (item.mediaType == MediaType.TV) tvSeriesLabel else movieLabel
        }
        val displayDate = item.year.takeIf { it.isNotBlank() }
            ?: item.releaseDate?.trim()?.takeIf { it.isNotEmpty() }?.let { date ->
                DetailsScreenRegexes.YEAR_REGEX.find(date)?.value ?: date
            }
            ?: ""
        val hasDuration = item.duration.isNotEmpty() && item.duration != "0m"
        val rating = imdbRatingFor(item)
        val ratingValue = parseRatingValue(rating)
        val buttonWatched = if (item.mediaType == MediaType.TV) {
            episodes.getOrNull(episodeIndex)?.isWatched ?: item.isWatched
        } else {
            item.isWatched
        }

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(mobileScrollState)
            ) {
                // --- Backdrop with gradient ---
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(backdropHeight)
                        .zIndex(10f)
                ) {
                    MobileDetailsArtwork(artwork, Modifier.fillMaxSize().testTag("details_mobile_artwork"))
                    // Strong bottom gradient
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                brush = Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Transparent,
                                        0.55f to Color.Transparent,
                                        0.76f to Color.Black.copy(alpha = if (artwork?.isPoster == true) 1f else 0.70f),
                                        0.8f to Color.Black.copy(alpha = if (artwork?.isPoster == true) 1f else 0.84f),
                                        1.0f to Color.Black
                                    )
                                )
                            )
                    )

                    // Title and metadata over backdrop bottom
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, bottom = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val statusBarsTop = WindowInsets.statusBars.getTop(density)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(11f)
                                .height(86.dp)
                                .onGloballyPositioned { coords ->
                                    val currentInitialY = coords.positionInWindow().y + mobileScrollState.value
                                    val pinnedY = statusBarsTop + with(density) { 56.dp.toPx() }
                                    val calculatedThreshold = currentInitialY - pinnedY

                                    // Update if uninitialized, or if the layout shifts significantly (e.g. metadata loaded)
                                    // The > 10f check prevents infinite recomposition loops and ignores 1-2px scroll jitter.
                                    if (stickyThreshold < 0f || kotlin.math.abs(calculatedThreshold - stickyThreshold) > 10f) {
                                        stickyThreshold = calculatedThreshold
                                    }
                                }
                                .graphicsLayer {
                                    if (stickyThreshold >= 0f && mobileScrollState.value > stickyThreshold) {
                                        val overscroll = mobileScrollState.value - stickyThreshold
                                        alpha = 0f

                                        // Smooth scale down to feel like a header
                                        val maxOverscroll = 200f
                                        val progress = (overscroll / maxOverscroll).coerceIn(0f, 1f)
                                        val scale = 1f - (0.28f * progress)
                                        scaleX = scale
                                        scaleY = scale
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Crossfade(
                                targetState = logoUrl.takeUnless { mobileLogoFailed },
                                animationSpec = tween(300, easing = FastOutSlowInEasing),
                                label = "mobile_logo_crossfade"
                            ) { currentLogoUrl ->
                                if (!currentLogoUrl.isNullOrBlank()) {
                                    // Black title logos vanish on the dark scrim; those are drawn white.
                                    val logoContext = LocalContext.current
                                    var logoDark by remember(currentLogoUrl) { mutableStateOf(false) }
                                    val logoRequest = remember(currentLogoUrl, logoContext) {
                                        coil.request.ImageRequest.Builder(logoContext)
                                            .data(currentLogoUrl)
                                            .allowHardware(false)
                                            .build()
                                    }
                                    AsyncImage(
                                        model = logoRequest,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Fit,
                                        onError = { mobileLogoFailed = true },
                                        onSuccess = { state ->
                                            (state.result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap?.let {
                                                logoDark = com.arflix.tv.ui.components.logoBitmapIsDark(it)
                                            }
                                        },
                                        colorFilter = if (logoDark) androidx.compose.ui.graphics.ColorFilter.tint(Color.White) else null,
                                        alignment = Alignment.Center,
                                        modifier = Modifier
                                            .fillMaxWidth(0.78f)
                                            .height(86.dp)
                                    )
                                } else if (!isLoading) {
                                    Text(
                                        text = item.title,
                                        style = ArflixTypography.heroTitle.copy(
                                            fontSize = 28.sp,
                                            fontWeight = FontWeight.Bold,
                                            shadow = textShadow
                                        ),
                                        color = Color.White,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.fillMaxWidth(0.85f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.fillMaxWidth(0.78f).height(86.dp))
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateContentSize(
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                            ) {
                                AnimatedVisibility(
                                    visible = ratingValue > 0f,
                                    enter = fadeIn(tween(250)) + expandHorizontally(tween(250)),
                                    exit = fadeOut(tween(150)) + shrinkHorizontally(tween(150))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        DetailsImdbSvgRatingBadge(
                                            rating = rating,
                                            imageLoader = metadataLogoImageLoader,
                                            ratingFontSize = 13,
                                            logoWidth = 34.dp,
                                            logoHeight = 14.dp,
                                            textShadow = textShadow
                                        )
                                        if (displayDate.isNotEmpty() || hasDuration) {
                                            MobileMetadataSeparator()
                                        }
                                    }
                                }
                                if (displayDate.isNotEmpty()) {
                                    Text(
                                        text = displayDate,
                                        style = ArflixTypography.caption.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            shadow = textShadow
                                        ),
                                        color = Color.White.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (hasDuration) {
                                    if (displayDate.isNotEmpty()) {
                                        MobileMetadataSeparator()
                                    }
                                    Text(
                                        text = item.duration,
                                        style = ArflixTypography.caption.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            shadow = textShadow,
                                            textDirection = LatinMetadataDirection
                                        ),
                                        color = Color.White.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                item.contentRating?.let { contentRating ->
                                    if (ratingValue > 0f || displayDate.isNotEmpty() || hasDuration) {
                                        MobileMetadataSeparator()
                                    }
                                    Text(
                                        text = contentRating,
                                        style = ArflixTypography.caption.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            shadow = textShadow
                                        ),
                                        color = Color.White.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (externalRatings.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                MdbExternalRatingsRow(
                                    ratings = externalRatings,
                                    centered = true,
                                    textShadow = textShadow
                                )
                            }

                            if (genreText.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = genreText,
                                    style = ArflixTypography.caption.copy(
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        shadow = textShadow
                                    ),
                                    color = Color.White.copy(alpha = 0.74f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth(0.9f)
                                )
                            }
                        }
                    }

                }

                // --- Content on black background ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black)
                        .padding(horizontal = 16.dp)
                ) {
                    Spacer(modifier = Modifier.height(12.dp))

                    // Primary mobile actions
                    val playButtonLabel = if (!playLabel.isNullOrBlank()) playLabel else stringResource(R.string.play)
                    MobileDetailsActions(
                        playLabel = playButtonLabel,
                        hasTrailer = hasTrailer,
                        isWatched = buttonWatched,
                        isInWatchlist = isInWatchlist,
                        watchlistIcon = bookmarkIcon(isInWatchlist, isYouTubeVideo),
                        watchlistLabel = when {
                            isYouTubeVideo && isInWatchlist -> stringResource(R.string.youtube_favorite)
                            isYouTubeVideo -> stringResource(R.string.youtube_favorite_add)
                            isInWatchlist -> stringResource(R.string.details_in_watchlist)
                            else -> stringResource(R.string.add_to_watchlist)
                        },
                        onPlay = { onButtonClick(0) },
                        onSources = { onButtonClick(1) },
                        onTrailer = { onButtonClick(2) },
                        onToggleWatched = { onButtonClick(3) },
                        onToggleWatchlist = { onButtonClick(4) },
                        onAddToList = if (listButtonIndex >= 0) ({ onButtonClick(listButtonIndex) }) else null,
                        downloadLabel = if (OFFLINE_DOWNLOADS_ENABLED) downloadActionLabel(item, episodes, episodeIndex) else null,
                        onDownload = if (OFFLINE_DOWNLOADS_ENABLED) ({ onButtonClick(DOWNLOAD_ACTION_INDEX) }) else null,
                    )

                    Spacer(modifier = Modifier.height(18.dp))

                    // Description
                    Text(
                        text = item.overview,
                        style = ArflixTypography.body.copy(
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = Color.White.copy(alpha = 0.88f),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )

                    // --- TV Show: Season selector & Episodes ---
                    if (item.mediaType == MediaType.TV && (episodes.isNotEmpty() || isSeasonLoading)) {
                        if (totalSeasons > 1) {
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = stringResource(R.string.seasons),
                                style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                (1..totalSeasons).forEachIndexed { index, season ->
                                    val progress = seasonProgress[season]
                                    val currentSeasonProgress = if (season == currentSeason && episodes.isNotEmpty()) {
                                        Pair(episodes.count { it.isWatched }, episodes.size)
                                    } else null
                                    val seasonClick = remember(index, onSeasonClick) { { onSeasonClick(index) } }
                                    val seasonLongClick = remember(index, onSeasonLongClick) {
                                        onSeasonLongClick?.let { callback -> { callback(index) } }
                                    }
                                    SeasonButton(
                                        season = season,
                                        isSelected = season == currentSeason,
                                        isFocused = false,
                                        watchedCount = currentSeasonProgress?.first ?: progress?.first ?: 0,
                                        totalCount = currentSeasonProgress?.second ?: progress?.second ?: 0,
                                        onClick = seasonClick,
                                        onLongClick = seasonLongClick
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                        Text(
                            text = stringResource(R.string.episodes),
                            style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                // Episodes & Ratings sliding viewport container (Apple TV-style horizontal content transition)
                if (item.mediaType == MediaType.TV && (episodes.isNotEmpty() || isSeasonLoading)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clipToBounds()
                    ) {
                        val appleEase = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1.0f)
                        AnimatedContent(
                            targetState = currentSeason,
                            transitionSpec = {
                                val animDuration = 340
                                val slideSpec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(
                                    durationMillis = animDuration,
                                    easing = appleEase
                                )
                                val fadeSpec = androidx.compose.animation.core.tween<Float>(
                                    durationMillis = animDuration,
                                    easing = appleEase
                                )
                                if (targetState > initialState) {
                                    // Moving forward (e.g. S1 -> S2):
                                    // Old content exits completely to the left, New content enters from the right
                                    (slideInHorizontally(animationSpec = slideSpec) { fullWidth -> fullWidth } +
                                     fadeIn(animationSpec = fadeSpec)) togetherWith
                                    (slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> -fullWidth } +
                                     fadeOut(animationSpec = fadeSpec))
                                } else {
                                    // Moving backward (e.g. S2 -> S1):
                                    // Old content exits completely to the right, New content enters from the left
                                    (slideInHorizontally(animationSpec = slideSpec) { fullWidth -> -fullWidth } +
                                     fadeIn(animationSpec = fadeSpec)) togetherWith
                                    (slideOutHorizontally(animationSpec = slideSpec) { fullWidth -> fullWidth } +
                                     fadeOut(animationSpec = fadeSpec))
                                }
                            },
                            label = "mobile_season_viewport_anim"
                        ) { season ->
                            val seasonEpisodes = cachedSeasonEpisodes[season]
                                ?: episodes.takeIf { it.isNotEmpty() && it.all { ep -> ep.seasonNumber == season } }
                                ?: emptyList()
                            val isCurrentSeasonLoading = (isSeasonLoading && season == currentSeason) || seasonEpisodes.isEmpty()

                            Column(modifier = Modifier.fillMaxWidth()) {
                                if (isCurrentSeasonLoading || seasonEpisodes.isEmpty()) {
                                    LazyRow(
                                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        items(4, contentType = { "DetailsScreen.rows" }) {
                                            SkeletonEpisodeCard()
                                        }
                                    }
                                } else {
                                    LazyRow(
                                        modifier = Modifier.arvioDpadFocusGroup(),
                                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        standardItemsIndexed(
                                            seasonEpisodes,
                                            key = { index, ep -> "mob_ep_${ep.seasonNumber}_${ep.episodeNumber}_$index" },
                                            contentType = { _, _ -> "episode" }
                                        ) { index, episode ->
                                            EpisodeCard(
                                                episode = episode,
                                                playbackProgress = episodePlaybackProgress[episode.identity],
                                                isSelected = episode.identity == selectedEpisodeIdentity,
                                                isFocused = false,
                                                spoilerBlurEnabled = spoilerBlurEnabled,
                                                onClick = {
                                                    onEpisodeItemClick?.invoke(episode) ?: onEpisodeClick(index)
                                                },
                                                onLongClick = onEpisodeItemLongClick?.let { callback -> { callback(episode) } },
                                            )
                                        }
                                    }
                                }

                                val hasValidRating = remember(seasonEpisodes) {
                                    seasonEpisodes.any { (it.imdbRating.toFloatOrNull() ?: 0f) > 0f }
                                }
                                AnimatedVisibility(
                                    visible = showEpisodeRatings && hasValidRating,
                                    enter = fadeIn(animationSpec = androidx.compose.animation.core.tween(250)),
                                    exit = fadeOut(animationSpec = androidx.compose.animation.core.tween(150))
                                ) {
                                    DetailsEpisodeRatingsRail(
                                        episodes = seasonEpisodes,
                                        totalSeasons = totalSeasons,
                                        currentSeason = season,
                                        episodeIndex = episodeIndex,
                                        isMobile = true,
                                        isSeasonLoading = false
                                    )
                                }
                            }
                        }
                    }
                }

                // Cast section
                if (cast.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = stringResource(R.string.cast),
                            style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    LazyRow(
                        modifier = Modifier.arvioDpadFocusGroup(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        standardItemsIndexed(
                            cast,
                            key = { index, c -> "mob_cast_${c.id}_$index" },
                            contentType = { _, _ -> "cast" }
                        ) { index, castMember ->
                            CircularCastCard(
                                castMember = castMember,
                                isFocused = false,
                                onClick = { onCastClick(index) }
                            )
                        }
                    }
                }

                // Similar / More Like This section
                if (similar.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = stringResource(R.string.more_like_this),
                            style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    LazyRow(
                        modifier = Modifier.arvioDpadFocusGroup(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        standardItemsIndexed(
                            similar,
                            key = { index, m -> "mob_sim_${m.mediaType.name}_${m.id}_$index" },
                            contentType = { _, _ -> "similar" }
                        ) { index, mediaItem ->
                            SimilarMediaCard(
                                item = mediaItem,
                                logoImageUrl = similarLogoUrls["${mediaItem.mediaType}_${mediaItem.id}"],
                                usePosterCards = usePosterCards,
                                isFocused = false,
                                onClick = { onSimilarClick(index) }
                            )
                        }
                    }
                }

                // Collection items section — shown when this movie belongs to a TMDB collection
                if (collectionItems.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Spacer(modifier = Modifier.height(24.dp))
                        val displayName = collectionName ?: stringResource(R.string.more_like_this)
                        Text(
                            text = displayName,
                            style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    LazyRow(
                        modifier = Modifier.arvioDpadFocusGroup(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        standardItemsIndexed(
                            collectionItems,
                            key = { index, m -> "mob_col_${m.mediaType.name}_${m.id}_$index" },
                            contentType = { _, _ -> "collection" }
                        ) { index, mediaItem ->
                            SimilarMediaCard(
                                item = mediaItem,
                                logoImageUrl = null,
                                usePosterCards = usePosterCards,
                                isFocused = false,
                                onClick = { onCollectionClick(index) }
                            )
                        }
                    }
                }

                // Reviews section
                if (reviews.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        Spacer(modifier = Modifier.height(24.dp))
                        Text(
                            text = stringResource(R.string.reviews),
                            style = ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            color = Color.White.copy(alpha = 0.9f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    LazyRow(
                        modifier = Modifier.arvioDpadFocusGroup(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        standardItemsIndexed(
                            reviews,
                            key = { index, r -> "mob_review_${r.author}_$index" },
                            contentType = { _, _ -> "review" }
                        ) { index, review ->
                            ReviewCard(
                                review = review,
                                isFocused = false
                            )
                        }
                    }
                }

                // Bottom spacing
                Spacer(modifier = Modifier.height(32.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + LocalBottomBarInset.current))
            }

            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .height(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 72.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent))))
            if (topBarAlpha > 0f) Box(Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .graphicsLayer { alpha = topBarAlpha }
                .background(Color.Black)
                .statusBarsPadding()
                .height(56.dp).padding(start = 64.dp, end = 16.dp), contentAlignment = Alignment.CenterStart) {
                Text(item.title, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // Sits on top of the scrolling Column so it's always reachable even
            // when the system nav bar auto-hides. Issue #43.
            androidx.compose.material3.IconButton(onClick = onBack,
                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 8.dp, top = 4.dp)
                    .size(48.dp).background(Color.Black.copy(alpha = 0.45f), CircleShape)) {
                androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = Color.White)
            }
        }
        }
        return
    }
    // ===================== END MOBILE LAYOUT =====================

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 4 removed for performance - radial gradients are expensive on TV

        // Unified hero metadata and action buttons positioned safely below the top bar
        val heroStartPadding = 36.dp
        val configuration = LocalConfiguration.current
        val isCompactHeight = configuration.screenHeightDp < 720
        val hasEpisodeRail = item.mediaType == MediaType.TV && (episodes.isNotEmpty() || isSeasonLoading)
        val compactEpisodeHero = isCompactHeight && hasEpisodeRail
        val heroEndPadding = if (compactEpisodeHero) 240.dp else 400.dp
        val heroTopPadding = if (compactEpisodeHero) AppTopBarHeight else
            AppTopBarContentTopInset + if (isCompactHeight) 10.dp else 16.dp

        val hasPosterDetailRails = usePosterCards && (collectionItems.isNotEmpty() || similar.isNotEmpty())
        // Seasons and episodes share the hero composition; only deeper rails need more space.
        val isBrowsingRails = focusSectionForUi != null && focusSectionForUi !in setOf(
            FocusSection.BUTTONS, FocusSection.SEASONS, FocusSection.EPISODES
        )

        val shiftAmount = if (isCompactHeight) 135.dp else 175.dp
        val railExpansionProgress by animateFloatAsState(
            targetValue = if (isBrowsingRails) 1f else 0f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
            label = "details_rail_expansion"
        )
        val heroAlpha = 1f - 0.65f * railExpansionProgress

        // First child, so it stays behind everything. Darker while browsing cast and reviews:
        // their names reach the right side, where the artwork has no dark layer of its own.
        DetailsTvBackdrop(backdrop = item.backdrop, image = item.image, artworkAlpha = { 1f - 0.6f * railExpansionProgress })

        val minRestingRowHeight = if (hasEpisodeRail) 252.dp else if (hasPosterDetailRails) 226.dp else 210.dp
        val maxRestingRowHeight = if (hasEpisodeRail) 272.dp else if (hasPosterDetailRails) 246.dp else 226.dp
        val restingRowHeight = if (isCompactHeight) {
            minRestingRowHeight
        } else {
            (configuration.screenHeightDp * 0.38f).dp.coerceIn(
                minimumValue = minRestingRowHeight,
                maximumValue = maxRestingRowHeight
            )
        }
        val expandedRowHeight = restingRowHeight + shiftAmount

        val contentRowBottomPadding = if (hasEpisodeRail) 12.dp else 0.dp

        val heroOffset = remember { mutableFloatStateOf(0f) }
        DetailsTvHeroLayout(
            restingRowsHeight = restingRowHeight,
            expandedRowsHeight = expandedRowHeight,
            expansionProgress = railExpansionProgress,
            heroGap = if (compactEpisodeHero) 8.dp else 12.dp,
            heroOffset = heroOffset,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = heroAlpha
                        if (railExpansionProgress > 0f) compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .fadeUnderTopBar(heroOffset, topBarReveal)
                    .padding(
                        top = heroTopPadding,
                        start = heroStartPadding,
                        end = heroEndPadding
                    )
            ) {
                // Own recompose scope: logo, metadata and overview depend only on the title, so a
                // D-pad step (button or episode focus) skips them instead of re-running ~250 lines.
                DetailsRecomposeScope {
                val showInCinema = remember(item.releaseDate, item.mediaType) {
                    isInCinema(item)
                }
                val inCinemaColor = Color(0xFF8AD5FF)
                val logoHeight = if (compactEpisodeHero) 48.dp else if (isCompactHeight) 64.dp else 72.dp
                Row(
                    modifier = Modifier.fadeWithHeroOffset(heroOffset),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier.height(logoHeight),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Crossfade(
                            targetState = logoUrl,
                            animationSpec = tween(300, easing = FastOutSlowInEasing),
                            label = "tv_logo_crossfade"
                        ) { currentLogoUrl ->
                            if (!currentLogoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = currentLogoUrl,
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .height(logoHeight)
                                        .width(320.dp)
                                )
                            } else {
                                Text(
                                    text = item.title,
                                    style = ArflixTypography.heroTitle.copy(
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = Color.White,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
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

                Spacer(modifier = Modifier.height(if (compactEpisodeHero) 6.dp else 8.dp))

                val tvSeriesLabel = stringResource(R.string.details_label_tv_series)
                val movieLabel = stringResource(R.string.movie)
                val genreText = genres.take(2).map(::formatGenreName).joinToString(" / ").ifEmpty {
                    if (item.mediaType == MediaType.TV) tvSeriesLabel else movieLabel
                }
                val displayDate = item.releaseDate?.takeIf { it.isNotEmpty() }?.let { dateStr ->
                    formatEpisodeAirDateLabel(dateStr) ?: dateStr
                } ?: item.year
                val hasDuration = item.duration.isNotEmpty() && item.duration != "0m"
                val rating = imdbRatingFor(item)
                val ratingValue = parseRatingValue(rating)
                val hasRatingMetadata = ratingValue > 0f
                val primaryNetworkLogo = item.primaryNetworkLogo?.takeIf { it.isNotBlank() }
                val budgetText = budget?.trim()?.takeIf { it.isNotEmpty() && item.mediaType == MediaType.MOVIE }
                val hasBudgetMetadata = !budgetText.isNullOrBlank()
                val hasSecondaryMetadata = primaryNetworkLogo != null ||
                    hasRatingMetadata ||
                    hasBudgetMetadata
                val overviewMaxHeight = if (compactEpisodeHero) 60.dp else if (isCompactHeight) 78.dp else 88.dp

                val separatorStyle = ArflixTypography.caption.copy(
                    fontSize = 13.sp,
                    shadow = textShadow
                )

                Column(
                    modifier = Modifier.width(420.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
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

                        if (displayDate.isNotEmpty()) {
                            Text(text = "|", style = separatorStyle, color = Color.White.copy(alpha = 0.6f))
                            Text(
                                text = displayDate,
                                style = ArflixTypography.caption.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    shadow = textShadow,
                                    textDirection = LatinMetadataDirection
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                        }

                        if (hasDuration) {
                            Text(text = "|", style = separatorStyle, color = Color.White.copy(alpha = 0.6f))
                            Text(
                                text = item.duration,
                                style = ArflixTypography.caption.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    shadow = textShadow,
                                    textDirection = LatinMetadataDirection
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                        }

                        item.contentRating?.let { contentRating ->
                            Text(text = "|", style = separatorStyle, color = Color.White.copy(alpha = 0.6f))
                            Text(
                                text = contentRating,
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
                                    contentDescription = stringResource(R.string.details_cd_primary_provider),
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.CenterStart,
                                    modifier = Modifier
                                        .height(16.dp)
                                        .width(52.dp)
                                )

                                if (hasRatingMetadata || hasBudgetMetadata) {
                                    Text(text = "|", style = separatorStyle, color = Color.White.copy(alpha = 0.58f))
                                }
                            }

                            if (hasRatingMetadata) {
                                DetailsImdbSvgRatingBadge(
                                    rating = rating,
                                    imageLoader = metadataLogoImageLoader,
                                    ratingFontSize = 13,
                                    logoWidth = 28.dp,
                                    logoHeight = 14.dp,
                                    textShadow = textShadow
                                )

                                if (hasBudgetMetadata) {
                                    Text(text = "|", style = separatorStyle, color = Color.White.copy(alpha = 0.58f))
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

                    if (externalRatings.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(7.dp))
                        MdbExternalRatingsRow(
                            ratings = externalRatings,
                            centered = false,
                            textShadow = textShadow
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (compactEpisodeHero) 8.dp else 10.dp))

                val displayOverview = item.overview

                // Wider than the metadata column: the overview has the space to its side, and the
                // extra width shows far more of it in the same three lines.
                Box(
                    modifier = Modifier
                        .width(minOf(820.dp, configuration.screenWidthDp.dp * 0.66f).coerceAtLeast(420.dp))
                        .heightIn(max = overviewMaxHeight)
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
                        // Reserve a complete season/episode rail on compact-height TVs.
                        maxLines = if (compactEpisodeHero) 3 else 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                }

                // Space before action buttons (flexible slot for future in-between items)
                Spacer(modifier = Modifier.height(if (compactEpisodeHero) 8.dp else 14.dp))

                val buttonWatched = if (item.mediaType == MediaType.TV) {
                    episodes.getOrNull(episodeIndex)?.isWatched ?: item.isWatched
                } else {
                    item.isWatched
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val playButtonLabel = if (!playLabel.isNullOrBlank()) {
                        playLabel
                    } else {
                        stringResource(R.string.play)
                    }
                    Box(modifier = Modifier.clickable { onButtonClick(0) }) {
                        PremiumActionButton(
                            icon = Icons.Default.PlayArrow,
                            text = playButtonLabel,
                            isPrimary = true,
                            isFocused = focusSectionForUi == FocusSection.BUTTONS && buttonIndex == 0
                        )
                    }
                    Box(modifier = Modifier.clickable { onButtonClick(1) }) {
                        PremiumActionButton(
                            icon = Icons.Default.List,
                            text = stringResource(R.string.sources),
                            isFocused = focusSectionForUi == FocusSection.BUTTONS && buttonIndex == 1,
                            isIconOnly = true
                        )
                    }
                    Box(modifier = Modifier
                        .clickable(enabled = hasTrailer) { onButtonClick(2) }
                        .graphicsLayer { alpha = if (hasTrailer) 1f else 0.4f }
                    ) {
                        PremiumActionButton(
                            icon = Icons.Default.Movie,
                            text = stringResource(R.string.trailer),
                            isFocused = focusSectionForUi == FocusSection.BUTTONS && buttonIndex == 2,
                            isIconOnly = true
                        )
                    }
                    Box(modifier = Modifier.clickable { onButtonClick(3) }) {
                        PremiumActionButton(
                            icon = if (buttonWatched) Icons.Default.Check else Icons.Default.Visibility,
                            text = if (buttonWatched) stringResource(R.string.watched) else stringResource(R.string.details_btn_mark_watched),
                            isFocused = focusSectionForUi == FocusSection.BUTTONS && buttonIndex == 3,
                            isActive = buttonWatched,
                            isIconOnly = true
                        )
                    }
                    Box(modifier = Modifier.clickable { onButtonClick(4) }) {
                        PremiumActionButton(
                            icon = bookmarkIcon(isInWatchlist, isYouTubeVideo),
                            text = stringResource(if (isYouTubeVideo) R.string.youtube_favorite else R.string.watchlist),
                            isFocused = focusSectionForUi == FocusSection.BUTTONS && buttonIndex == 4,
                            isIconOnly = true,
                            isActive = isInWatchlist
                        )
                    }

                    // "View Collection" button — only shown when this movie belongs to a TMDB collection
                    if (hasCollectionAction) {
                        Box(modifier = Modifier.clickable { onButtonClick(5) }) {
                            PremiumActionButton(
                                icon = Icons.Default.Star,
                                text = stringResource(R.string.view_collection),
                                isFocused = focusSectionForUi == FocusSection.BUTTONS && buttonIndex == 5,
                                isIconOnly = true
                            )
                        }
                    }

                    if (listButtonIndex >= 0) {
                        Box(modifier = Modifier.clickable { onButtonClick(listButtonIndex) }) {
                            PremiumActionButton(
                                icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                                text = stringResource(R.string.list_add_to),
                                isFocused = focusSectionForUi == FocusSection.BUTTONS && buttonIndex == listButtonIndex,
                                isIconOnly = true
                            )
                        }
                    }
                }
            }

            DetailsTvRows(
                modifier = Modifier,
                item = item,
                episodes = episodes,
                totalSeasons = totalSeasons,
                currentSeason = currentSeason,
                cast = cast,
                reviews = reviews,
                similar = similar,
                similarLogoUrls = similarLogoUrls,
                collectionItems = collectionItems,
                collectionName = collectionName,
                collectionIndex = collectionIndex,
                focusedSection = focusedSection,
                focusSectionForUi = focusSectionForUi,
                episodeIndex = episodeIndex,
                ratingsIndex = ratingsIndex,
                seasonIndex = seasonIndex,
                castIndex = castIndex,
                reviewIndex = reviewIndex,
                similarIndex = similarIndex,
                seasonProgress = seasonProgress,
                episodePlaybackProgress = episodePlaybackProgress,
                selectedEpisodeIdentity = selectedEpisodeIdentity,
                usePosterCards = usePosterCards,
                showEpisodeRatings = showEpisodeRatings,
                spoilerBlurEnabled = spoilerBlurEnabled,
                isSeasonLoading = isSeasonLoading,
                contentRowBottomPadding = contentRowBottomPadding,
                configuration = configuration,
                contentHasFocus = contentHasFocus,
                onSeasonClick = onSeasonClick,
                onSeasonLongClick = onSeasonLongClick,
                onEpisodeClick = onEpisodeClick,
                onCastClick = onCastClick,
                onSimilarClick = onSimilarClick,
                onCollectionClick = onCollectionClick
            )
        }
    }
}

@Composable
private fun DetailsTvRows(
    modifier: Modifier,
    item: MediaItem,
    episodes: List<Episode>,
    totalSeasons: Int,
    currentSeason: Int,
    cast: List<CastMember>,
    reviews: List<Review>,
    similar: List<MediaItem>,
    similarLogoUrls: Map<String, String>,
    collectionItems: List<MediaItem> = emptyList(),
    collectionName: String? = null,
    collectionIndex: Int = 0,
    focusedSection: FocusSection,
    focusSectionForUi: FocusSection?,
    episodeIndex: Int,
    ratingsIndex: Int,
    seasonIndex: Int,
    castIndex: Int,
    reviewIndex: Int,
    similarIndex: Int,
    seasonProgress: Map<Int, Pair<Int, Int>>,
    episodePlaybackProgress: Map<EpisodeIdentity, EpisodePlaybackProgress>,
    selectedEpisodeIdentity: EpisodeIdentity?,
    usePosterCards: Boolean,
    showEpisodeRatings: Boolean,
    spoilerBlurEnabled: Boolean,
    isSeasonLoading: Boolean = false,
    contentRowBottomPadding: Dp,
    configuration: android.content.res.Configuration,
    contentHasFocus: Boolean,
    onSeasonClick: (Int) -> Unit,
    onSeasonLongClick: ((Int) -> Unit)? = null,
    onEpisodeClick: (Int) -> Unit,
    onCastClick: (Int) -> Unit,
    onSimilarClick: (Int) -> Unit,
    onCollectionClick: (Int) -> Unit = {}
) {
    val contentScrollState = rememberLazyListState()
    val isTV = item.mediaType == MediaType.TV
    val hasEpisodes = isTV && episodes.isNotEmpty()
    val hasAnyValidRating = remember(episodes) {
        episodes.any { (it.imdbRating.toFloatOrNull() ?: 0f) > 0f }
    }
    val hasRatings = hasEpisodes && showEpisodeRatings && hasAnyValidRating
    val hasSeasons = isTV && totalSeasons > 1
    val hasCast = cast.isNotEmpty()
    val hasReviews = reviews.isNotEmpty()
    val hasSimilar = similar.isNotEmpty()
    val hasCollection = collectionItems.isNotEmpty()

    var idx = 0
    val seasonsIdx = if (hasSeasons) idx.also { idx++ } else -1
    val episodesIdx = if (hasEpisodes) idx.also { idx++ } else -1
    val ratingsIdx = if (hasRatings) idx.also { idx++ } else -1
    if (hasCast) idx++
    val castIdx = if (hasCast) idx.also { idx++ } else -1
    if (hasReviews) idx++
    val reviewsIdx = if (hasReviews) idx.also { idx++ } else -1
    if (hasCollection) idx++
    val collectionIdx = if (hasCollection) idx.also { idx++ } else -1
    if (hasSimilar) idx++
    val similarIdx = if (hasSimilar) idx.also { idx++ } else -1

    LaunchedEffect(item.mediaType, item.id, currentSeason, hasEpisodes, hasSeasons) {
        contentScrollState.scrollToItem(0, 0)
    }

    LaunchedEffect(focusedSection, contentHasFocus, hasCollection, hasSimilar) {
        if (!contentHasFocus) return@LaunchedEffect

        val targetIndex = when (focusedSection) {
            FocusSection.BUTTONS, FocusSection.EPISODES, FocusSection.SEASONS -> 0
            FocusSection.RATINGS -> ratingsIdx
            FocusSection.CAST -> castIdx
            FocusSection.REVIEWS -> reviewsIdx
            FocusSection.COLLECTION -> collectionIdx
            FocusSection.SIMILAR -> similarIdx
        }
        if (targetIndex < 0) return@LaunchedEffect
        val firstFocusableRailIndex = listOf(
            seasonsIdx,
            episodesIdx,
            ratingsIdx,
            castIdx,
            reviewsIdx,
            collectionIdx,
            similarIdx
        ).firstOrNull { it >= 0 } ?: -1
        val targetScrollIndex = if (targetIndex == firstFocusableRailIndex && targetIndex > 0) {
            0
        } else {
            targetIndex
        }

        val firstVisible = contentScrollState.firstVisibleItemIndex
        val topClusterMaxIndex = maxOf(episodesIdx, seasonsIdx, 0)
        if (
            focusSectionForUi == FocusSection.BUTTONS ||
            focusSectionForUi == FocusSection.EPISODES ||
            focusSectionForUi == FocusSection.SEASONS
        ) {
            if (firstVisible > topClusterMaxIndex || contentScrollState.firstVisibleItemScrollOffset != 0) {
                val visibleTop = contentScrollState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 0 }
                if (visibleTop != null) {
                    contentScrollState.animateDetailsScrollDelta(visibleTop.offset.toFloat(), 130)
                } else {
                    contentScrollState.animateScrollToItem(0, 0)
                }
            }
            return@LaunchedEffect
        }

        val targetAligned = firstVisible == targetScrollIndex &&
            contentScrollState.firstVisibleItemScrollOffset == 0
        if (targetAligned) {
            return@LaunchedEffect
        }

        val visibleTarget = contentScrollState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetScrollIndex }
        if (visibleTarget != null) {
            contentScrollState.animateDetailsScrollDelta(visibleTarget.offset.toFloat(), 130)
        } else {
            contentScrollState.animateScrollToItem(targetScrollIndex, 0)
        }
    }

    val contentStartPadding = 12.dp
    val contentOuterStartPadding = 24.dp

    TvPivotScroll { LazyColumn(
        state = contentScrollState,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 24.dp, bottom = contentRowBottomPadding)
            .arvioManualBringIntoViewBoundary()
            .arvioDpadFocusGroup(enableFocusRestorer = false)
            .clipToBounds(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        contentPadding = PaddingValues(top = 6.dp)
    ) {
        if (item.mediaType == MediaType.TV && (episodes.isNotEmpty() || isSeasonLoading)) {
            if (totalSeasons > 1) {
                item(contentType = "DetailsScreen.item") {
                    DetailsSeasonRail(
                        totalSeasons = totalSeasons,
                        currentSeason = currentSeason,
                        episodes = episodes,
                        seasonProgress = seasonProgress,
                        focusSectionForUi = focusSectionForUi,
                        seasonIndex = seasonIndex,
                        contentStartPadding = contentStartPadding,
                        contentOuterStartPadding = contentOuterStartPadding,
                        onSeasonClick = onSeasonClick,
                        onSeasonLongClick = onSeasonLongClick
                    )
                }
            }

            item(contentType = "DetailsScreen.item2") {
                DetailsEpisodeRail(
                    episodes = episodes,
                    episodePlaybackProgress = episodePlaybackProgress,
                    selectedEpisodeIdentity = selectedEpisodeIdentity,
                    episodeIndex = episodeIndex,
                    focusSectionForUi = focusSectionForUi,
                    configuration = configuration,
                    contentStartPadding = contentStartPadding,
                    contentOuterStartPadding = contentOuterStartPadding,
                    spoilerBlurEnabled = spoilerBlurEnabled,
                    isSeasonLoading = isSeasonLoading,
                    onEpisodeClick = onEpisodeClick
                )
            }
        }

        if (item.mediaType == MediaType.TV && episodes.isNotEmpty() && showEpisodeRatings && hasAnyValidRating) {
            item(contentType = "DetailsScreen.item3") {
                DetailsEpisodeRatingsRail(
                    episodes = episodes,
                    totalSeasons = totalSeasons,
                    currentSeason = currentSeason,
                    episodeIndex = episodeIndex,
                    ratingsIndex = ratingsIndex,
                    isMobile = false,
                    focusSectionForUi = focusSectionForUi,
                    contentStartPadding = contentStartPadding,
                    contentOuterStartPadding = contentOuterStartPadding
                )
            }
        }

        if (cast.isNotEmpty()) {
            item(contentType = "DetailsScreen.spacer") { Spacer(modifier = Modifier.height(4.dp)) }
            item(contentType = "DetailsScreen.item5") {
                DetailsCastRail(
                    cast = cast,
                    castIndex = castIndex,
                    focusSectionForUi = focusSectionForUi,
                    contentStartPadding = contentStartPadding,
                    contentOuterStartPadding = contentOuterStartPadding,
                    onCastClick = onCastClick
                )
            }
        }

        if (reviews.isNotEmpty()) {
            item(contentType = "DetailsScreen.spacer") { Spacer(modifier = Modifier.height(4.dp)) }
            item(contentType = "DetailsScreen.item7") {
                DetailsReviewRail(
                    reviews = reviews,
                    reviewIndex = reviewIndex,
                    focusSectionForUi = focusSectionForUi,
                    contentStartPadding = contentStartPadding,
                    contentOuterStartPadding = contentOuterStartPadding
                )
            }
        }

        // Collection items row — shown when this movie belongs to a TMDB collection
        if (collectionItems.isNotEmpty()) {
            item(contentType = "DetailsScreen.spacer") { Spacer(modifier = Modifier.height(4.dp)) }
            item(contentType = "DetailsScreen.item9") {
                DetailsCollectionRail(
                    collectionItems = collectionItems,
                    collectionName = collectionName,
                    collectionIndex = collectionIndex,
                    focusSectionForUi = focusSectionForUi,
                    usePosterCards = usePosterCards,
                    contentStartPadding = contentStartPadding,
                    contentOuterStartPadding = contentOuterStartPadding,
                    onCollectionClick = onCollectionClick
                )
            }
        }

        if (similar.isNotEmpty()) {
            item(contentType = "DetailsScreen.spacer") { Spacer(modifier = Modifier.height(4.dp)) }
            item(contentType = "DetailsScreen.item11") {
                DetailsSimilarRail(
                    similar = similar,
                    similarLogoUrls = similarLogoUrls,
                    similarIndex = similarIndex,
                    focusSectionForUi = focusSectionForUi,
                    usePosterCards = usePosterCards,
                    contentStartPadding = contentStartPadding,
                    contentOuterStartPadding = contentOuterStartPadding,
                    onSimilarClick = onSimilarClick
                )
            }
        }

        item(contentType = "DetailsScreen.spacer") { Spacer(modifier = Modifier.height(20.dp)) }
    } }
}

@Composable
private fun DetailsSeasonRail(
    totalSeasons: Int,
    currentSeason: Int,
    episodes: List<Episode>,
    seasonProgress: Map<Int, Pair<Int, Int>>,
    focusSectionForUi: FocusSection?,
    seasonIndex: Int,
    contentStartPadding: Dp,
    contentOuterStartPadding: Dp,
    onSeasonClick: (Int) -> Unit,
    onSeasonLongClick: ((Int) -> Unit)? = null
) {
    val seasonRowState = rememberLazyListState()
    val seasonItems = remember(totalSeasons) { (1..totalSeasons).toList() }
    // When every season tab already fits on screen, keep the row still: pinning the focused tab
    // to the left scrolled Season 1 out of view although there was room on the right.
    val allSeasonsFit by remember {
        derivedStateOf {
            val info = seasonRowState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            info.totalItemsCount > 0 && seasonRowState.firstVisibleItemIndex == 0 &&
                seasonRowState.firstVisibleItemScrollOffset == 0 && last != null &&
                last.index == info.totalItemsCount - 1 &&
                last.offset + last.size <= info.viewportEndOffset
        }
    }
    HomeStyleRowAutoScroll(
        rowState = seasonRowState,
        isCurrentRow = focusSectionForUi == FocusSection.SEASONS && !allSeasonsFit,
        focusedItemIndex = seasonIndex,
        totalItems = totalSeasons,
        itemWidth = 96.dp,
        itemSpacing = 8.dp
    )

    val seasonFocusIndex by remember(focusSectionForUi, seasonIndex) {
        derivedStateOf {
            if (focusSectionForUi == FocusSection.SEASONS) seasonIndex else -1
        }
    }

    val currentOnSeasonClick = rememberUpdatedState(onSeasonClick)

    TvPivotScroll { LazyRow(
        state = seasonRowState,
        modifier = Modifier.arvioDpadFocusGroup(enableFocusRestorer = false),
        contentPadding = PaddingValues(
            start = contentStartPadding,
            end = lockedDetailsRailEndPadding(
                itemWidth = 96.dp,
                startPadding = contentStartPadding,
                outerStartPadding = contentOuterStartPadding,
                minimum = 150.dp
            ),
            top = 6.dp,
            bottom = 6.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(seasonItems, key = { _, s -> s }, contentType = { _, _ -> "DetailsScreen.seasonItems" }) { index, season ->
            val progress = seasonProgress[season]
            val currentSeasonProgress = if (season == currentSeason && episodes.isNotEmpty()) {
                Pair(episodes.count { it.isWatched }, episodes.size)
            } else {
                null
            }
            val onClickForSeason = remember(index) {
                { currentOnSeasonClick.value(index) }
            }
            val onLongClickForSeason = remember(index, onSeasonLongClick) {
                onSeasonLongClick?.let { callback -> { callback(index) } }
            }
            SeasonButton(
                season = season,
                isSelected = season == currentSeason,
                isFocused = focusSectionForUi == FocusSection.SEASONS && index == seasonFocusIndex,
                watchedCount = currentSeasonProgress?.first ?: progress?.first ?: 0,
                totalCount = currentSeasonProgress?.second ?: progress?.second ?: 0,
                onClick = onClickForSeason,
                onLongClick = onLongClickForSeason
            )
        }
    } }
}

private fun getEpisodeRatingColor(rating: Float): Color {
    return when {
        rating >= 9.0f -> Color(0xFF186A3B)
        rating >= 8.0f -> Color(0xFF28B463)
        rating >= 7.5f -> Color(0xFFF4D03F)
        rating >= 7.0f -> Color(0xFFF39C12)
        rating >= 6.0f -> Color(0xFFE74C3C)
        rating > 0.0f -> Color(0xFF633974)
        else -> Color.DarkGray
    }
}

private fun getEpisodeRatingTextColor(rating: Float): Color {
    return when {
        rating >= 7.0f && rating < 8.0f -> Color(0xFF1D1D1F)
        else -> Color.White
    }
}

private fun formatEpisodeRating(ratingStr: String): String {
    val rating = ratingStr.toFloatOrNull() ?: return "—"
    if (rating <= 0f) return "—"
    val formatted = String.format(java.util.Locale.US, "%.1f", rating)
    return if (formatted.endsWith(".0")) formatted.substringBefore(".") else formatted
}

@Composable
private fun DetailsEpisodeRatingsRail(
    episodes: List<Episode>,
    totalSeasons: Int,
    currentSeason: Int,
    episodeIndex: Int,
    ratingsIndex: Int = 0,
    isMobile: Boolean,
    isSeasonLoading: Boolean = false,
    focusSectionForUi: FocusSection? = null,
    contentStartPadding: Dp = 0.dp,
    contentOuterStartPadding: Dp = 0.dp
) {
    if (episodes.isEmpty() && !isSeasonLoading) return

    var previousRatingsIndex by remember { mutableIntStateOf(ratingsIndex) }
    var leftChevronBump by remember { mutableStateOf(false) }
    var rightChevronBump by remember { mutableStateOf(false) }

    LaunchedEffect(ratingsIndex) {
        if (ratingsIndex < previousRatingsIndex) {
            leftChevronBump = true
            kotlinx.coroutines.delay(100)
            leftChevronBump = false
        } else if (ratingsIndex > previousRatingsIndex) {
            rightChevronBump = true
            kotlinx.coroutines.delay(100)
            rightChevronBump = false
        }
        previousRatingsIndex = ratingsIndex
    }

    val leftOffset by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (leftChevronBump) (-8).dp else 0.dp,
        animationSpec = androidx.compose.animation.core.tween(100)
    )

    val rightOffset by androidx.compose.animation.core.animateDpAsState(
        targetValue = if (rightChevronBump) 8.dp else 0.dp,
        animationSpec = androidx.compose.animation.core.tween(100)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (isMobile) 16.dp else 0.dp)
    ) {
        if (isMobile) Spacer(modifier = Modifier.height(24.dp)) else Spacer(modifier = Modifier.height(4.dp))
        
        Text(
            text = stringResource(R.string.ratings),
            style = if (isMobile) ArvioSkin.typography.sectionTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold) 
                    else ArvioSkin.typography.sectionTitle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.padding(
                start = if (isMobile) 0.dp else contentStartPadding,
                bottom = if (isMobile) 0.dp else 2.dp
            )
        )

        if (!isMobile) {
            val episodesLabel = stringResource(R.string.episodes).lowercase()
            val textStr = if (totalSeasons > 1) {
                val seasonLabel = "${stringResource(R.string.season_label)} $currentSeason"
                "$seasonLabel • ${episodes.size} $episodesLabel"
            } else {
                "${episodes.size} $episodesLabel"
            }
            Text(
                text = textStr,
                style = ArvioSkin.typography.body.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                color = Color.White.copy(alpha = 0.5f),
                modifier = Modifier.padding(
                    start = contentStartPadding,
                    bottom = 10.dp
                )
            )
        }
        
        if (isMobile) Spacer(modifier = Modifier.height(8.dp))

        if (isMobile) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                standardItemsIndexed(
                    episodes,
                    key = { index, ep -> "mob_rate_${ep.seasonNumber}_${ep.episodeNumber}_$index" }
                ) { index, episode ->
                    val ratingValue = episode.imdbRating.toFloatOrNull() ?: 0f
                    val bgColor = getEpisodeRatingColor(ratingValue)
                    val txtColor = getEpisodeRatingTextColor(ratingValue)
                    val ratingText = formatEpisodeRating(episode.imdbRating)
                    
                    Box(
                        modifier = Modifier
                            .size(width = 48.dp, height = 48.dp)
                            .background(bgColor, RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text(
                                text = "E${episode.episodeNumber}",
                                color = txtColor.copy(alpha = 0.8f),
                                style = ArvioSkin.typography.body.copy(fontWeight = FontWeight.Normal, fontSize = 10.sp)
                            )
                            Text(
                                text = ratingText,
                                color = txtColor,
                                style = ArvioSkin.typography.body.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            )
                        }
                    }
                }
            }
        } else {
            val isRowFocused = focusSectionForUi == FocusSection.RATINGS
            val adjustedStart = if (contentStartPadding > 36.dp) contentStartPadding - 36.dp else 0.dp
            
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = adjustedStart, top = 12.dp, bottom = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val pageSize = 12
                    val totalPages = (episodes.size + pageSize - 1) / pageSize
                    val safePageIndex = ratingsIndex.coerceIn(0, maxOf(0, totalPages - 1))
                    val startIndex = safePageIndex * pageSize
                    val endIndex = minOf(startIndex + pageSize, episodes.size)
                    val displayEpisodes = if (startIndex < episodes.size) episodes.subList(startIndex, endIndex) else emptyList()
                    
                    if (!isRowFocused) {
                        Spacer(modifier = Modifier.width(24.dp))
                    } else {
                        if (safePageIndex > 0) {
                            Icon(
                                imageVector = Icons.Default.ChevronLeft,
                                contentDescription = stringResource(R.string.details_episodes_previous_page),
                                tint = Color.White,
                                modifier = Modifier.size(24.dp).offset(x = leftOffset)
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(Color.White, CircleShape)
                                )
                            }
                        }
                    }
                    
                    val crossfadeTarget = Pair(displayEpisodes, safePageIndex == totalPages - 1 && isRowFocused)
                    
                    androidx.compose.animation.Crossfade(
                        targetState = crossfadeTarget,
                        label = "RatingsPagination",
                        animationSpec = androidx.compose.animation.core.tween(durationMillis = 200)
                    ) { (currentEpisodes, isLastPageFocused) ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            currentEpisodes.forEachIndexed { index, episode ->
                                val ratingValue = episode.imdbRating.toFloatOrNull() ?: 0f
                                val bgColor = getEpisodeRatingColor(ratingValue)
                                val txtColor = getEpisodeRatingTextColor(ratingValue)
                                val ratingText = formatEpisodeRating(episode.imdbRating)
                                
                                Box(
                                    modifier = Modifier
                                        .size(width = 64.dp, height = 64.dp)
                                        .background(bgColor, RoundedCornerShape(8.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Text(
                                            text = "E${episode.episodeNumber}",
                                            color = txtColor.copy(alpha = 0.8f),
                                            style = ArvioSkin.typography.body.copy(fontWeight = FontWeight.Normal, fontSize = 12.sp)
                                        )
                                        Text(
                                            text = ratingText,
                                            color = txtColor,
                                            style = ArvioSkin.typography.body.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        )
                                    }
                                }
                            }
                            
                            if (isLastPageFocused) {
                                Box(
                                    modifier = Modifier.size(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .background(Color.White, CircleShape)
                                    )
                                }
                            }
                        }
                    }
                    
                    if (!isRowFocused) {
                        Spacer(modifier = Modifier.width(24.dp))
                    } else if (safePageIndex < totalPages - 1) {
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = stringResource(R.string.details_episodes_next_page),
                            tint = Color.White,
                            modifier = Modifier.size(24.dp).offset(x = rightOffset)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full-screen backdrop and its three scrims, drawn into one offscreen layer. On a TV GPU these
 * four full-screen layers were blended again on every frame of every D-pad step (RenderThread
 * ~50% on Details); as one cached texture they cost a single quad until the artwork changes.
 * A separate composable so episode/button focus changes skip it entirely.
 */
@Composable
private fun DetailsRecomposeScope(content: @Composable () -> Unit) = content()

@Composable
private fun DetailsTvBackdrop(backdrop: String?, image: String, artworkAlpha: () -> Float = { 1f }) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                // Fading this one cached layer over the dark page costs no extra full-screen pass.
                alpha = artworkAlpha()
            }
    ) {
        // Full-screen hero background, sized like the Home hero so both share one file.
        val heroConfiguration = LocalConfiguration.current
        val heroDensity = LocalDensity.current
        val heroContext = LocalContext.current
        val heroMaxWidthPx = remember(heroContext) { com.arflix.tv.util.heroBackdropMaxWidthPx(heroContext) }
        val heroBackdropUrl = remember(backdrop, image, heroConfiguration, heroDensity) {
            TmdbImageSizing.forSlot(
                backdrop ?: image,
                with(heroDensity) { heroConfiguration.screenWidthDp.dp.roundToPx() },
                with(heroDensity) { heroConfiguration.screenHeightDp.dp.roundToPx() },
                TmdbImageSizing.Kind.BACKDROP,
                heroMaxWidthPx
            )
        }
        AsyncImage(
            model = heroBackdropUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        // === PREMIUM MULTI-LAYER SCRIM SYSTEM ===

        // Layer 1: Strong left gradient for hero text area (Netflix-style)
        // Uses colorStops with percentages to work on any resolution.
        // It darkens the start edge, where the hero text is: the right one in right-to-left languages.
        // The overview runs to about 70% of the width (up to 820dp, 66% of the screen, plus the
        // start padding), so the scrim stays dark well past it and only clears after ~80%.
        val isRtlScrim = androidx.compose.ui.platform.LocalLayoutDirection.current ==
            androidx.compose.ui.unit.LayoutDirection.Rtl
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.88f),
                            0.20f to Color.Black.copy(alpha = 0.80f),
                            0.40f to Color.Black.copy(alpha = 0.66f),
                            0.55f to Color.Black.copy(alpha = 0.50f),
                            0.68f to Color.Black.copy(alpha = 0.30f),
                            0.80f to Color.Transparent,
                            1.0f to Color.Transparent
                        ),
                        startX = if (isRtlScrim) Float.POSITIVE_INFINITY else 0f,
                        endX = if (isRtlScrim) 0f else Float.POSITIVE_INFINITY
                    )
                )
        )

        // Layer 2: Top vignette for clock/status area
        // Uses colorStops with percentages to work on any resolution
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.5f),
                            0.05f to Color.Black.copy(alpha = 0.25f),
                            0.12f to Color.Transparent,
                            1.0f to Color.Transparent
                        )
                    )
                )
        )

        // Layer 3: Bottom floor-fade (starts low, darker at bottom)
        // Uses colorStops with percentages to work on any resolution
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Transparent,
                            0.85f to Color.Transparent,
                            0.92f to Color.Black.copy(alpha = 0.5f),
                            1.0f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
                )
        )
    }
}

@Composable
private fun DetailsEpisodeRail(
    episodes: List<Episode>,
    episodePlaybackProgress: Map<EpisodeIdentity, EpisodePlaybackProgress>,
    selectedEpisodeIdentity: EpisodeIdentity?,
    episodeIndex: Int,
    focusSectionForUi: FocusSection?,
    configuration: android.content.res.Configuration,
    contentStartPadding: Dp,
    contentOuterStartPadding: Dp,
    spoilerBlurEnabled: Boolean,
    isSeasonLoading: Boolean = false,
    onEpisodeClick: (Int) -> Unit
) {
    val episodeCardWidth = if (configuration.screenWidthDp < 1400) 292.dp else 300.dp
    val episodeRowState = rememberLazyListState()
    val episodeFixedFocus = focusSectionForUi == FocusSection.EPISODES &&
        detailsRailUsesFixedFirstSlotFocus(
            totalItems = episodes.size,
            focusedItemIndex = episodeIndex
        )
    HomeStyleRowAutoScroll(
        rowState = episodeRowState,
        isCurrentRow = focusSectionForUi == FocusSection.EPISODES,
        focusedItemIndex = episodeIndex,
        totalItems = episodes.size,
        itemWidth = episodeCardWidth,
        itemSpacing = 16.dp
    )

    val currentFocusedSection by rememberUpdatedState(focusSectionForUi)
    val currentEpisodeIndex by rememberUpdatedState(episodeIndex)

    val currentOnEpisodeClick = rememberUpdatedState(onEpisodeClick)

    Box(modifier = Modifier.fillMaxWidth()) {
        TvPivotScroll { LazyRow(
            state = episodeRowState,
            modifier = Modifier.arvioDpadFocusGroup(enableFocusRestorer = false),
            contentPadding = PaddingValues(
                start = contentStartPadding,
                end = lockedDetailsRailEndPadding(
                    itemWidth = episodeCardWidth,
                    startPadding = contentStartPadding,
                    outerStartPadding = contentOuterStartPadding,
                    minimum = 520.dp
                ),
                top = 6.dp,
                bottom = 6.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isSeasonLoading) {
                items(4, contentType = { "DetailsScreen.rows2" }) {
                    SkeletonEpisodeCard(modifier = Modifier.width(episodeCardWidth))
                }
            } else {
                itemsIndexed(
                    episodes,
                    key = { index, ep -> "${ep.seasonNumber}_${ep.episodeNumber}_$index" },
                    contentType = { _, _ -> "DetailsScreen.episodes" },
                ) { index, episode ->
                    val isFocused = currentFocusedSection == FocusSection.EPISODES && index == currentEpisodeIndex
                    val onClickForEpisode = remember(index) {
                        { currentOnEpisodeClick.value(index) }
                    }
                    EpisodeCard(
                        episode = episode,
                        playbackProgress = episodePlaybackProgress[episode.identity],
                        isSelected = episode.identity == selectedEpisodeIdentity,
                        cardWidth = episodeCardWidth,
                        isFocused = isFocused && !episodeFixedFocus,
                        spoilerBlurEnabled = spoilerBlurEnabled,
                        onClick = onClickForEpisode
                    )
                }
            }
        } }
        if (episodeFixedFocus) {
            FixedDetailsRailFocusOverlay(
                startPadding = contentStartPadding,
                topPadding = 6.dp,
                width = episodeCardWidth,
                aspectRatio = 16f / 9f,
                highContrast = true
            )
        }
    }
}

@Composable
private fun DetailsCastRail(
    cast: List<CastMember>,
    castIndex: Int,
    focusSectionForUi: FocusSection?,
    contentStartPadding: Dp,
    contentOuterStartPadding: Dp,
    onCastClick: (Int) -> Unit
) {
    val castRowState = rememberLazyListState()
    HomeStyleRowAutoScroll(
        rowState = castRowState,
        isCurrentRow = focusSectionForUi == FocusSection.CAST,
        focusedItemIndex = castIndex,
        totalItems = cast.size,
        itemWidth = 90.dp,
        itemSpacing = 16.dp
    )

    val currentOnCastClick = rememberUpdatedState(onCastClick)

    Column {
        Text(
            text = stringResource(R.string.cast),
            style = ArvioSkin.typography.sectionTitle.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.padding(start = contentStartPadding, bottom = 10.dp)
        )

        TvPivotScroll { LazyRow(
            state = castRowState,
            modifier = Modifier.arvioDpadFocusGroup(enableFocusRestorer = false),
            contentPadding = PaddingValues(
                start = contentStartPadding,
                end = lockedDetailsRailEndPadding(
                    itemWidth = 90.dp,
                    startPadding = contentStartPadding,
                    outerStartPadding = contentOuterStartPadding,
                    minimum = 120.dp
                ),
                top = 10.dp,
                bottom = 10.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(
                cast,
                key = { index, c -> "${c.id}_${c.character}_$index" },
                contentType = { _, _ -> "DetailsScreen.cast" },
            ) { index, castMember ->
                val onClickForCast = remember(index) {
                    { currentOnCastClick.value(index) }
                }
                CircularCastCard(
                    castMember = castMember,
                    isFocused = focusSectionForUi == FocusSection.CAST && index == castIndex,
                    onClick = onClickForCast
                )
            }
        } }
    }
}

@Composable
private fun DetailsReviewRail(
    reviews: List<Review>,
    reviewIndex: Int,
    focusSectionForUi: FocusSection?,
    contentStartPadding: Dp,
    contentOuterStartPadding: Dp
) {
    val reviewRowState = rememberLazyListState()
    HomeStyleRowAutoScroll(
        rowState = reviewRowState,
        isCurrentRow = focusSectionForUi == FocusSection.REVIEWS,
        focusedItemIndex = reviewIndex,
        totalItems = reviews.size,
        itemWidth = 320.dp,
        itemSpacing = 16.dp
    )

    Column {
        Text(
            text = stringResource(R.string.reviews),
            style = ArvioSkin.typography.sectionTitle.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.padding(start = contentStartPadding, bottom = 10.dp)
        )

        TvPivotScroll { LazyRow(
            state = reviewRowState,
            modifier = Modifier.arvioDpadFocusGroup(enableFocusRestorer = false),
            contentPadding = PaddingValues(
                start = contentStartPadding,
                end = lockedDetailsRailEndPadding(
                    itemWidth = 320.dp,
                    startPadding = contentStartPadding,
                    outerStartPadding = contentOuterStartPadding,
                    minimum = 350.dp
                ),
                top = 14.dp,
                bottom = 14.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(
                reviews,
                key = { index, r -> "${r.id}_$index" },
                contentType = { _, _ -> "DetailsScreen.reviews" },
            ) { index, review ->
                ReviewCard(
                    review = review,
                    isFocused = focusSectionForUi == FocusSection.REVIEWS && index == reviewIndex
                )
            }
        } }
    }
}

@Composable
private fun DetailsSimilarRail(
    similar: List<MediaItem>,
    similarLogoUrls: Map<String, String>,
    similarIndex: Int,
    focusSectionForUi: FocusSection?,
    usePosterCards: Boolean,
    contentStartPadding: Dp,
    contentOuterStartPadding: Dp,
    onSimilarClick: (Int) -> Unit
) {
    val similarRowState = rememberLazyListState()
    val similarCardWidth = if (usePosterCards) 126.dp else 210.dp
    val similarFocusBleed = if (usePosterCards) 18.dp else 14.dp
    val similarFixedFocus = focusSectionForUi == FocusSection.SIMILAR &&
        detailsRailUsesFixedFirstSlotFocus(
            totalItems = similar.size,
            focusedItemIndex = similarIndex
        )
    HomeStyleRowAutoScroll(
        rowState = similarRowState,
        isCurrentRow = focusSectionForUi == FocusSection.SIMILAR,
        focusedItemIndex = similarIndex,
        totalItems = similar.size,
        itemWidth = similarCardWidth,
        itemSpacing = 14.dp
    )

    val currentOnSimilarClick = rememberUpdatedState(onSimilarClick)

    Column {
        Text(
            text = stringResource(R.string.more_like_this),
            style = ArvioSkin.typography.sectionTitle.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.padding(start = contentStartPadding, bottom = 10.dp)
        )

        Box(modifier = Modifier.fillMaxWidth()) {
            TvPivotScroll { LazyRow(
                state = similarRowState,
                modifier = Modifier.arvioDpadFocusGroup(enableFocusRestorer = false),
                contentPadding = PaddingValues(
                    start = contentStartPadding,
                    end = lockedDetailsRailEndPadding(
                        itemWidth = similarCardWidth,
                        startPadding = contentStartPadding,
                        outerStartPadding = contentOuterStartPadding,
                        minimum = if (usePosterCards) 140.dp else 210.dp
                    ),
                    top = similarFocusBleed,
                    bottom = similarFocusBleed,
                ),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(
                    similar,
                    key = { index, m -> "${m.mediaType.name}_${m.id}_$index" },
                    contentType = { _, _ -> "DetailsScreen.similar" },
                ) { index, mediaItem ->
                    val onClickForSimilar = remember(index) {
                        { currentOnSimilarClick.value(index) }
                    }
                    SimilarMediaCard(
                        item = mediaItem,
                        logoImageUrl = similarLogoUrls["${mediaItem.mediaType}_${mediaItem.id}"],
                        usePosterCards = usePosterCards,
                        isFocused = focusSectionForUi == FocusSection.SIMILAR && index == similarIndex && !similarFixedFocus,
                        onClick = onClickForSimilar
                    )
                }
            } }
            if (similarFixedFocus) {
                FixedDetailsRailFocusOverlay(
                    startPadding = contentStartPadding,
                    topPadding = similarFocusBleed,
                    width = similarCardWidth,
                    aspectRatio = if (usePosterCards) 2f / 3f else 16f / 9f
                )
            }
        }
    }
}

@Composable
private fun DetailsCollectionRail(
    collectionItems: List<MediaItem>,
    collectionName: String?,
    collectionIndex: Int,
    focusSectionForUi: FocusSection?,
    usePosterCards: Boolean,
    contentStartPadding: Dp,
    contentOuterStartPadding: Dp,
    onCollectionClick: (Int) -> Unit
) {
    val collectionRowState = rememberLazyListState()
    val collectionCardWidth = if (usePosterCards) 126.dp else 210.dp
    val collectionFocusBleed = if (usePosterCards) 18.dp else 14.dp
    val collectionFixedFocus = focusSectionForUi == FocusSection.COLLECTION &&
        detailsRailUsesFixedFirstSlotFocus(
            totalItems = collectionItems.size,
            focusedItemIndex = collectionIndex
        )
    HomeStyleRowAutoScroll(
        rowState = collectionRowState,
        isCurrentRow = focusSectionForUi == FocusSection.COLLECTION,
        focusedItemIndex = collectionIndex,
        totalItems = collectionItems.size,
        itemWidth = collectionCardWidth,
        itemSpacing = 14.dp
    )

    val currentOnCollectionClick = rememberUpdatedState(onCollectionClick)

    Column {
        val displayName = collectionName ?: stringResource(R.string.more_like_this)
        Text(
            text = displayName,
            style = ArvioSkin.typography.sectionTitle.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.padding(start = contentStartPadding, bottom = 10.dp)
        )

        Box(modifier = Modifier.fillMaxWidth()) {
            TvPivotScroll { LazyRow(
                state = collectionRowState,
                modifier = Modifier.arvioDpadFocusGroup(enableFocusRestorer = false),
                contentPadding = PaddingValues(
                    start = contentStartPadding,
                    end = lockedDetailsRailEndPadding(
                        itemWidth = collectionCardWidth,
                        startPadding = contentStartPadding,
                        outerStartPadding = contentOuterStartPadding,
                        minimum = if (usePosterCards) 140.dp else 210.dp
                    ),
                    top = collectionFocusBleed,
                    bottom = collectionFocusBleed,
                ),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(
                    collectionItems,
                    key = { index, m -> "col_${m.mediaType.name}_${m.id}_$index" },
                    contentType = { _, _ -> "DetailsScreen.collectionItems" },
                ) { index, mediaItem ->
                    val onClickForCollection = remember(index) {
                        { currentOnCollectionClick.value(index) }
                    }
                    SimilarMediaCard(
                        item = mediaItem,
                        logoImageUrl = null,
                        usePosterCards = usePosterCards,
                        isFocused = focusSectionForUi == FocusSection.COLLECTION && index == collectionIndex && !collectionFixedFocus,
                        onClick = onClickForCollection
                    )
                }
            } }
            if (collectionFixedFocus) {
                FixedDetailsRailFocusOverlay(
                    startPadding = contentStartPadding,
                    topPadding = collectionFocusBleed,
                    width = collectionCardWidth,
                    aspectRatio = if (usePosterCards) 2f / 3f else 16f / 9f
                )
            }
        }
    }
}

@Composable
private fun detailsRailIsScrollable(
    totalItems: Int,
    itemWidth: Dp,
    itemSpacing: Dp
): Boolean {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val visibleCapacity = remember(configuration, density, itemWidth, itemSpacing) {
        val availablePx = with(density) {
            (configuration.screenWidthDp.dp - 56.dp - 12.dp).coerceAtLeast(1.dp).roundToPx()
        }
        val itemSpanPx = with(density) { (itemWidth + itemSpacing).roundToPx() }.coerceAtLeast(1)
        ((availablePx + itemSpanPx - 1) / itemSpanPx).coerceAtLeast(1)
    }
    return totalItems > visibleCapacity
}

private fun detailsRailUsesFixedFirstSlotFocus(
    totalItems: Int,
    focusedItemIndex: Int
): Boolean {
    if (focusedItemIndex < 0 || totalItems <= 0) return false
    return totalItems > 1 && focusedItemIndex <= totalItems - 1
}

@Composable
private fun lockedDetailsRailEndPadding(
    itemWidth: Dp,
    startPadding: Dp,
    outerStartPadding: Dp,
    minimum: Dp
): Dp {
    val configuration = LocalConfiguration.current
    return (configuration.screenWidthDp.dp - outerStartPadding - startPadding - itemWidth)
        .coerceAtLeast(minimum)
}

private val DetailsScrollEasing = FastOutSlowInEasing

private suspend fun LazyListState.animateDetailsScrollDelta(
    deltaPx: Float,
    durationMillis: Int,
    easing: Easing = DetailsScrollEasing
) {
    if (abs(deltaPx) <= 0.5f) return
    scroll(scrollPriority = MutatePriority.PreventUserInput) {
        var previousValue = 0f
        animate(
            initialValue = 0f,
            targetValue = deltaPx,
            animationSpec = tween(durationMillis = durationMillis, easing = easing)
        ) { value, _ ->
            val step = value - previousValue
            if (abs(step) > 0.001f) {
                scrollBy(step)
            }
            previousValue = value
        }
    }
}

@Composable
private fun FixedDetailsRailFocusOverlay(
    startPadding: Dp,
    topPadding: Dp,
    width: Dp,
    aspectRatio: Float,
    highContrast: Boolean = false
) {
    ArvioFocusableSurface(
        modifier = Modifier
            .padding(start = startPadding, top = topPadding)
            .width(width)
            .aspectRatio(aspectRatio)
            .zIndex(4f),
        shape = rememberArvioCardShape(ArvioSkin.radius.md),
        backgroundColor = Color.Transparent,
        outlineColor = if (highContrast) Color.White else ArvioSkin.colors.focusOutline,
        outlineWidth = 2.5.dp,
        focusedScale = 1f,
        pressedScale = com.arflix.tv.ui.theme.Motion.PRESSED_SCALE,
        animateFocus = false,
        enableSystemFocus = false,
        isFocusedOverride = true
    ) {
        // Fixed focus lane: rows scroll under this ring.
    }
}

@Composable
private fun HomeStyleRowAutoScroll(
    rowState: LazyListState,
    isCurrentRow: Boolean,
    focusedItemIndex: Int,
    totalItems: Int,
    itemWidth: androidx.compose.ui.unit.Dp,
    itemSpacing: androidx.compose.ui.unit.Dp
) {
    val density = LocalDensity.current
    val maxFirstIndex = remember(totalItems) {
        (totalItems - 1).coerceAtLeast(0)
    }
    val scrollTargetIndex by remember(rowState, focusedItemIndex, isCurrentRow, totalItems, maxFirstIndex) {
        derivedStateOf {
            if (!isCurrentRow || focusedItemIndex < 0) return@derivedStateOf -1
            if (totalItems == 0) return@derivedStateOf -1
            focusedItemIndex.coerceAtMost(maxFirstIndex)
        }
    }
    val itemSizes = remember { mutableMapOf<Int, Int>() }
    val visibleItems = rowState.layoutInfo.visibleItemsInfo
    LaunchedEffect(visibleItems) {
        visibleItems.forEach { item ->
            itemSizes[item.index] = item.size
        }
    }

    var lastScrollIndex by remember { mutableIntStateOf(-1) }
    var lastScrollOffset by remember { mutableIntStateOf(-1) }
    var lastScrollTimeMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isCurrentRow) {
        if (!isCurrentRow) {
            lastScrollIndex = -1
            lastScrollOffset = -1
        }
    }
    LaunchedEffect(scrollTargetIndex, isCurrentRow, focusedItemIndex) {
        if (!isCurrentRow || scrollTargetIndex < 0) return@LaunchedEffect

        val extraOffset = 0

        val currentFirst = rowState.firstVisibleItemIndex
        val currentOffset = rowState.firstVisibleItemScrollOffset
        val isAlreadyAtTarget = currentFirst == scrollTargetIndex &&
            abs(currentOffset - extraOffset) <= 2
        if (isAlreadyAtTarget) {
            lastScrollIndex = scrollTargetIndex
            lastScrollOffset = extraOffset
            return@LaunchedEffect
        }

        if (lastScrollIndex == -1) {
            rowState.scrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
            lastScrollIndex = scrollTargetIndex
            lastScrollOffset = extraOffset
            return@LaunchedEffect
        }

        val currentLast = rowState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: currentFirst
        val targetOutsideViewport = scrollTargetIndex < currentFirst || scrollTargetIndex > currentLast
        val delta = scrollTargetIndex - currentFirst
        val offsetDelta = abs(extraOffset - currentOffset)

        if (abs(delta) > 6) {
            rowState.scrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
        } else if (delta != 0 || targetOutsideViewport || offsetDelta > 2) {
            val nowMs = SystemClock.elapsedRealtime()
            val isFast = (nowMs - lastScrollTimeMs) < 180L
            lastScrollTimeMs = nowMs

            val layoutInfo = rowState.layoutInfo
            layoutInfo.visibleItemsInfo.forEach { item ->
                itemSizes[item.index] = item.size
            }

            val defaultItemSizePx = with(density) { itemWidth.roundToPx() }
            val spacingPx = layoutInfo.mainAxisItemSpacing.takeIf { it > 0 }
                ?: with(density) { itemSpacing.roundToPx() }
            val beforePaddingPx = layoutInfo.beforeContentPadding

            fun calculateScrollPosition(index: Int, scrollOffset: Int): Int {
                if (index <= 0) return scrollOffset
                var pos = beforePaddingPx + scrollOffset
                for (i in 0 until index) {
                    pos += (itemSizes[i] ?: defaultItemSizePx) + spacingPx
                }
                return pos
            }

            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == scrollTargetIndex }
            val deltaPx = if (scrollTargetIndex == 0) {
                if (currentFirst == 0) {
                    -currentOffset.toFloat()
                } else {
                    val currentPos = calculateScrollPosition(currentFirst, currentOffset)
                    -currentPos.toFloat()
                }
            } else if (targetItem != null) {
                (targetItem.offset - extraOffset).toFloat()
            } else {
                val currentPos = calculateScrollPosition(currentFirst, currentOffset)
                val targetPos = calculateScrollPosition(scrollTargetIndex, extraOffset)
                (targetPos - currentPos).toFloat()
            }

            val duration = when {
                isFast -> 120
                abs(delta) >= 3 -> 200
                else -> 180
            }

            rowState.animateDetailsScrollDelta(
                deltaPx = deltaPx,
                durationMillis = duration,
                easing = DetailsScrollEasing
            )

            // Ensure exact alignment if item index is off, or if significantly drifted
            if (rowState.firstVisibleItemIndex != scrollTargetIndex) {
                rowState.scrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
            } else if (abs(rowState.firstVisibleItemScrollOffset - extraOffset) > 16) {
                rowState.scrollToItem(index = scrollTargetIndex, scrollOffset = extraOffset)
            }
        }
        lastScrollIndex = scrollTargetIndex
        lastScrollOffset = extraOffset
    }
}

private fun imdbRatingFor(item: MediaItem): String {
    val imdbValue = parseRatingValue(item.imdbRating)
    return if (imdbValue > 0f) item.imdbRating else ""
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DetailsImdbSvgRatingBadge(
    rating: String,
    imageLoader: ImageLoader,
    ratingFontSize: Int,
    logoWidth: Dp,
    logoHeight: Dp,
    textShadow: Shadow
) {
    val context = LocalContext.current
    val request = remember(context) {
        ImageRequest.Builder(context)
            .data(R.raw.logo_imdb_rectangle)
            .bitmapConfig(Bitmap.Config.ARGB_8888)
            .allowRgb565(false)
            .build()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        AsyncImage(
            model = request,
            imageLoader = imageLoader,
            contentDescription = "IMDb",
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            modifier = Modifier
                .width(logoHeight * 2)
                .height(logoHeight)
        )
        Text(
            text = rating,
            style = ArflixTypography.caption.copy(
                fontSize = ratingFontSize.sp,
                fontWeight = FontWeight.Bold,
                shadow = textShadow
            ),
            color = Color.White,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun MdbExternalRatingsRow(
    ratings: List<MdbExternalRating>,
    centered: Boolean,
    textShadow: Shadow
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(
            6.dp,
            if (centered) Alignment.CenterHorizontally else Alignment.Start
        ),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        ratings.forEach { rating ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.62f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 7.dp, vertical = 4.dp)
            ) {
                Text(
                    text = rating.label,
                    style = ArflixTypography.caption.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        shadow = textShadow
                    ),
                    color = Color.White.copy(alpha = 0.7f),
                    maxLines = 1
                )
                Text(
                    text = rating.value,
                    style = ArflixTypography.caption.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        shadow = textShadow
                    ),
                    color = Color.White,
                    maxLines = 1
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MobileScoreBadge(
    label: String,
    value: String,
    backgroundColor: Color,
    contentColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .background(backgroundColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = ArflixTypography.caption.copy(fontSize = 8.sp, fontWeight = FontWeight.Black),
            color = contentColor,
            maxLines = 1
        )
        Text(
            text = value,
            style = ArflixTypography.caption.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            color = contentColor,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MobileMetadataSeparator() {
    Text(
        text = "•",
        style = ArflixTypography.caption.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        color = Color.White.copy(alpha = 0.42f),
        maxLines = 1
    )
}

/**
 * Premium ActionButton with smooth animations and glass morphism effect
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PremiumActionButton(
    icon: ImageVector,
    text: String,
    isFocused: Boolean,
    isPrimary: Boolean = false,
    isIconOnly: Boolean = false,
    isActive: Boolean = false
) {
    val shape = RoundedCornerShape(12.dp)
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val textStyle = ArvioSkin.typography.button.copy(
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.3.sp
    )
    val iconSize = 20.dp
    val expandedPadding = 12.dp
    val collapsedPadding = 0.dp
    val labelSpacing = 8.dp
    val labelExtraWidth = 6.dp
    val showLabel = isFocused && text.isNotBlank()

    val labelWidthPx = remember(text, density) {
        if (text.isBlank()) 0 else {
            textMeasurer.measure(AnnotatedString(text), style = textStyle).size.width
        }
    }
    val labelWidthDp = with(density) { labelWidthPx.toDp() }
    val targetPadding = if (showLabel) expandedPadding else collapsedPadding
    val horizontalPadding by animateDpAsState(
        targetValue = targetPadding,
        animationSpec = tween(140),
        label = "button_padding"
    )
    val baseWidth = iconSize + (if (showLabel) targetPadding * 2 else 0.dp)
    val expandedWidth = baseWidth + labelSpacing + labelWidthDp + labelExtraWidth
    val targetWidth = if (showLabel) expandedWidth else iconSize
    val animatedWidth by animateDpAsState(
        targetValue = targetWidth,
        animationSpec = tween(
            durationMillis = AnimationConstants.DURATION_FAST,
            easing = AnimationConstants.EaseOut
        ),
        label = "button_width"
    )
    val labelAlpha by animateFloatAsState(
        targetValue = if (showLabel) 1f else 0f,
        animationSpec = tween(
            durationMillis = AnimationConstants.DURATION_FAST,
            easing = AnimationConstants.EaseOut
        ),
        label = "button_label_alpha"
    )

    // Animated scale for focus
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.BUTTON, label = "button_scale")

    // Resolve accent color for focused button backgrounds
    val accent = resolveAccentColor(fallback = Color.White)

    // Animated background color - button fills with accent when focused
    val backgroundColor by animateColorAsState(
        targetValue = when {
            isFocused && isPrimary -> accent
            isFocused -> accent
            else -> Color.Transparent
        },
        animationSpec = tween(150),
        label = "button_bg"
    )

    // Animated text/icon color - white on accent bg when focused, white otherwise
    // Use dark text for light accent colors (White, Yellow) to ensure contrast
    val contentColor by animateColorAsState(
        targetValue = if (isFocused) {
            val l = 0.299f * accent.red + 0.587f * accent.green + 0.114f * accent.blue
            if (l > 0.5f) Color.Black else Color.White
        } else Color.White.copy(alpha = 0.9f),
        animationSpec = tween(150),
        label = "button_content"
    )

    // Animated border - all non-focused buttons get a subtle border
    val borderAlpha by animateFloatAsState(
        targetValue = 0f,
        animationSpec = tween(150),
        label = "border_alpha"
    )

    val contentAlignment = if (!showLabel) Alignment.Center else Alignment.CenterStart

    Box(
        modifier = Modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .width(animatedWidth)
            .background(
                if (isFocused) backgroundColor else Color.Transparent,
                shape
            )
            .then(
                if (borderAlpha > 0f) {
                    Modifier.border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = borderAlpha),
                        shape = shape
                    )
                } else Modifier
            )
            .clipToBounds()
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        contentAlignment = contentAlignment
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(labelSpacing)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(iconSize)
            )
            if (text.isNotEmpty() && (showLabel || labelAlpha > 0.01f)) {
                Text(
                    text = text,
                    style = textStyle,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    modifier = Modifier.graphicsLayer {
                        alpha = labelAlpha
                        translationX = (1f - labelAlpha) * with(density) { 6.dp.toPx() }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun EpisodeCard(
    episode: Episode,
    playbackProgress: EpisodePlaybackProgress? = null,
    isSelected: Boolean = false,
    cardWidth: androidx.compose.ui.unit.Dp = 300.dp,
    isFocused: Boolean,
    spoilerBlurEnabled: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val aspectRatio = 16f / 9f
    val context = LocalContext.current
    val density = LocalDensity.current
    val metadataLogoImageLoader = context.imageLoader

    val shape = rememberArvioCardShape(ArvioSkin.radius.md)
    val borderWidth = when {
        isFocused -> 3.dp
        isSelected -> 2.dp
        else -> 0.dp
    }

    val spoilerStill = spoilerBlurEnabled && !episode.isWatched
    val imageRequest = remember(episode.stillPath, cardWidth, context, density, spoilerStill) {
        // A spoiler still is decoded tiny and scaled up, which blurs it for free. The
        // RenderEffect blur it replaces re-ran on the GPU for every card on every frame
        // of a row scroll, which TV GPUs cannot keep up with.
        val widthPx = if (spoilerStill) 24 else with(density) { cardWidth.roundToPx() }
        val heightPx = (widthPx / aspectRatio).toInt().coerceAtLeast(1)
        ImageRequest.Builder(context)
            .data(episode.stillPath)
            .size(widthPx, heightPx)
            .precision(Precision.INEXACT)
            .allowHardware(true)
            .crossfade(false)
            .build()
    }

    val episodeCode = "S${episode.seasonNumber} • E${String.format("%02d", episode.episodeNumber)}"
    val ratingLabel = episode.imdbRating.takeIf { parseRatingValue(it) > 0f }
    val isSpoilerBlurred = spoilerBlurEnabled && !episode.isWatched
    val noSynopsisText = stringResource(R.string.details_no_synopsis)
    val previewText = if (isSpoilerBlurred) {
        ""
    } else {
        episode.overview
            .trim()
            .ifEmpty { noSynopsisText }
    }
    val episodeAirDateLabel = remember(episode.airDate) { formatEpisodeAirDateLabel(episode.airDate) }
    val isEpisodeUnaired = remember(episode.airDate) { isFutureEpisodeAirDate(episode.airDate) }

    ArvioFocusableSurface(
        modifier = Modifier
            .width(cardWidth)
            .aspectRatio(aspectRatio)
            .testTag("episode_${episode.seasonNumber}_${episode.episodeNumber}"),
        shape = shape,
        backgroundColor = ArvioSkin.colors.surface,
        outlineColor = Color.White,
        outlineWidth = borderWidth,
        focusedScale = 1f,
        pressedScale = 1f,
        enableSystemFocus = false,
        isFocusedOverride = isFocused,
        onClick = onClick,
        onLongClick = onLongClick,
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = imageRequest,
                contentDescription = episode.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()

            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.18f),
                                Color.Black.copy(alpha = 0.05f),
                                Color.Black.copy(alpha = 0.65f),
                                Color.Black.copy(alpha = 0.95f)
                            )
                        )
                    )
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = episodeCode,
                        style = ArvioSkin.typography.caption.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.sp
                        ),
                        color = Color.White.copy(alpha = 0.95f),
                        maxLines = 1
                    )
                }
                if (episode.isWatched) {
                    Icon(Icons.Default.Check, stringResource(R.string.watched), tint = ArvioSkin.colors.watchedGreen, modifier = Modifier.size(16.dp))
                }
            }

            ratingLabel?.let { rating ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    DetailsImdbSvgRatingBadge(
                        rating = rating,
                        imageLoader = metadataLogoImageLoader,
                        ratingFontSize = 9,
                        logoWidth = 24.dp,
                        logoHeight = 10.dp,
                        textShadow = Shadow(
                            color = Color.Black.copy(alpha = 0.75f),
                            offset = Offset(0f, 1f),
                            blurRadius = 2f
                        )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 10.dp,
                        end = 10.dp,
                        top = 8.dp,
                        bottom = if (playbackProgress != null) 15.dp else 8.dp
                    )
            ) {
                Text(
                    text = episode.name,
                    style = ArvioSkin.typography.cardTitle.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metadata = listOfNotNull(
                    episodeAirDateLabel,
                    episode.runtime.takeIf { it > 0 }?.let { "${it}m" }
                ).joinToString(" · ")
                if (metadata.isNotEmpty()) {
                    Text(
                        text = metadata,
                        style = ArvioSkin.typography.caption.copy(
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            textDirection = LatinMetadataDirection
                        ),
                        color = if (isEpisodeUnaired) Color(0xFFBDEBFF) else Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = previewText,
                    style = ArvioSkin.typography.caption.copy(
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (
                !episode.isWatched &&
                playbackProgress != null &&
                playbackProgress.percent in 1 until Constants.WATCHED_THRESHOLD
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 7.dp)
                        .height(4.dp)
                        .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(playbackProgress.percent / 100f)
                            .height(4.dp)
                            .background(Pink, RoundedCornerShape(8.dp))
                    )
                }
            }

        }
    }
}

/** "13 okt. 2026" in the app's language (Locale.getDefault() follows the app language). */
private val episodeAirDateFormatter: DateTimeFormatter
    get() = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

/**
 * Dates ("15 Feb 2015") and runtimes ("1h 42m", "42m") are written in English. In a right-to-left
 * layout their paragraph would be RTL, and the bidi algorithm splits off a leading number: the
 * line read "Feb 2015 15". Their own first letter decides the direction instead, so they keep
 * their English order wherever they sit.
 */
internal val LatinMetadataDirection = TextDirection.Content

internal fun formatEpisodeAirDateLabel(rawDate: String): String? {
    val value = rawDate.trim()
    if (value.isEmpty()) return null

    // If timestamp has explicit time and timezone, convert that instant to device zone
    if (value.contains('T') || value.contains(':')) {
        val instant = episodeAirInstant(value)
        if (instant != null) {
            val localDate = instant.atZone(ZoneId.systemDefault()).toLocalDate()
            return localDate.format(episodeAirDateFormatter)
        }
    }

    // Preserve date-only air dates (e.g. "2026-01-01") directly as calendar dates without timezone shifting
    val localDate = runCatching {
        val datePart = if (value.length >= 10) value.take(10) else value
        LocalDate.parse(datePart)
    }.getOrNull()
    if (localDate != null) {
        return localDate.format(episodeAirDateFormatter)
    }

    // Release dates are stored as English "13 Oct 2026" (MediaRepository.formatDate).
    runCatching { LocalDate.parse(value, DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)) }
        .getOrNull()?.let { return it.format(episodeAirDateFormatter) }

    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        parser.isLenient = false
        val date = parser.parse(value) ?: return value
        SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(date)
    } catch (_: Exception) {
        value
    }
}

private fun episodeAirInstant(rawDate: String): Instant? {
    val value = rawDate.trim()
    if (value.isEmpty()) return null
    if (value.contains('T') || value.contains(':')) {
        return runCatching { Instant.parse(value) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
    }
    return null
}

internal fun isFutureEpisodeAirDate(rawDate: String): Boolean {
    val value = rawDate.trim()
    if (value.isEmpty()) return false
    val instant = episodeAirInstant(value)
    if (instant != null) {
        return Instant.now().isBefore(instant)
    }
    return runCatching { LocalDate.parse(value.take(10)).isAfter(LocalDate.now()) }.getOrDefault(false)
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SeasonButton(
    season: Int,
    isSelected: Boolean,
    isFocused: Boolean,
    watchedCount: Int = 0,
    totalCount: Int = 0,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null
) {
    val shape = CircleShape
    val targetBackgroundColor = when {
        isFocused -> Color.White
        else -> Color.Transparent
    }
    val targetTextColor = when {
        isFocused -> Color.Black
        isSelected -> Color.White
        else -> Color.White.copy(alpha = 0.6f)
    }

    val isFullyWatched = totalCount > 0 && watchedCount >= totalCount

    val selectSeasonLabel = stringResource(R.string.details_cd_select_season, season)
    val seasonOptionsLabel = stringResource(R.string.details_cd_season_options)
    val clickModifier = if (onLongClick != null) {
        @OptIn(ExperimentalFoundationApi::class)
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick,
            role = Role.Button,
            onClickLabel = selectSeasonLabel,
            onLongClickLabel = seasonOptionsLabel
        )
    } else {
        Modifier.clickable(onClick = onClick)
    }

    Column(
        modifier = clickModifier
            .semantics { selected = isSelected }
            .testTag("season_$season")
            .background(targetBackgroundColor, shape)
            .defaultMinSize(minWidth = 96.dp)
            .width(androidx.compose.foundation.layout.IntrinsicSize.Max)
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.heightIn(min = if (LocalDeviceType.current.isTouchDevice()) 48.dp else 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        Text(
            text = "${stringResource(R.string.season_label)} $season",
            style = ArvioSkin.typography.button.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = targetTextColor
        )

        if (isFullyWatched) {
            WatchedBadge()
        }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(if (isSelected) targetTextColor else Color.Transparent))
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CastCard(
    member: CastMember,
    isFocused: Boolean
) {
    val shape = CircleShape
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.ICON, label = "cast_scale")
    val borderWidth = if (isFocused || scale != 1f) 3.dp else 0.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(120.dp)
    ) {
        val scaleModifier = if (scale != 1f) {
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
        } else {
            Modifier
        }
        ArvioFocusableSurface(
            modifier = Modifier
                .size(100.dp)
                .then(scaleModifier),
            shape = shape,
            backgroundColor = ArvioSkin.colors.surfaceRaised.copy(alpha = 0.65f),
            enableSystemFocus = false,
            isFocusedOverride = isFocused,
            outlineWidth = borderWidth,
            focusedScale = 1f,
            pressedScale = 1f,
            onClick = null,
            glowWidth = 8.dp,
            glowAlpha = 0.18f,
        ) { _ ->
            if (member.profilePath != null) {
                AsyncImage(
                    model = member.profilePath,
                    contentDescription = member.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = member.name.firstOrNull()?.toString().orEmpty(),
                        style = ArvioSkin.typography.sectionTitle,
                        color = ArvioSkin.colors.textMuted
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = member.name,
            style = ArvioSkin.typography.cardTitle,
            color = if (isFocused) ArvioSkin.colors.textPrimary else ArvioSkin.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (member.character.isNotEmpty()) {
            Text(
                text = member.character,
                style = ArvioSkin.typography.caption,
                color = ArvioSkin.colors.textMuted.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Circular cast card with premium focus effect matching home screen style
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CircularCastCard(
    castMember: CastMember,
    isFocused: Boolean,
    onClick: () -> Unit
) {
    // Animated scale for focus
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.ICON, label = "cast_scale")

    // Border stays consistent; scale handles the jump
    val borderWidth = if (isFocused || scale != 1f) 3.dp else 0.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(90.dp)
            .clickable { onClick() }
    ) {
        val scaleModifier = if (scale != 1f) {
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
        } else {
            Modifier
        }
        Box(
            modifier = Modifier
                .size(72.dp)
                .then(scaleModifier)
                .then(
                    if (isFocused) {
                        Modifier.border(
                            width = borderWidth,
                            color = ArvioSkin.colors.focusOutline,
                            shape = CircleShape
                        )
                    } else Modifier
                )
                .clip(CircleShape)
                .background(ArvioSkin.colors.surfaceRaised.copy(alpha = 0.4f)),
            contentAlignment = Alignment.Center
        ) {
            if (castMember.profilePath != null) {
                AsyncImage(
                    model = castMember.profilePath,
                    contentDescription = castMember.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Placeholder with initials
                Text(
                    text = castMember.name.take(1).uppercase(),
                    style = ArvioSkin.typography.sectionTitle.copy(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White.copy(alpha = 0.6f)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Name
        Text(
            text = castMember.name,
            style = ArvioSkin.typography.caption.copy(
                fontSize = 11.sp,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (isFocused) Color.White else Color.White.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        // Character name
        if (castMember.character.isNotEmpty()) {
            Text(
                text = castMember.character,
                style = ArvioSkin.typography.caption.copy(fontSize = 10.sp),
                color = Color.White.copy(alpha = 0.5f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Beautiful transparent review card
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ReviewCard(
    review: Review,
    isFocused: Boolean
) {
    val shape = RoundedCornerShape(16.dp)

    // Animated scale for focus
    val scale by com.arflix.tv.ui.theme.animateFocusScale(isFocused, com.arflix.tv.ui.theme.Motion.FocusScale.ICON, label = "review_scale")

    // Animated border
    val borderAlpha by animateFloatAsState(
        targetValue = if (isFocused) 1f else 0.2f,
        animationSpec = tween(150),
        label = "review_border"
    )

    val scaleModifier = if (scale != 1f) {
        Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .width(320.dp)
            .height(160.dp)
            .then(scaleModifier)
            .background(
                color = Color.White.copy(alpha = if (isFocused) 0.12f else 0.06f),
                shape = shape
            )
            .border(
                width = if (isFocused) 2.dp else 1.dp,
                color = if (isFocused) ArvioSkin.colors.focusOutline else Color.White.copy(alpha = borderAlpha),
                shape = shape
            )
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Author row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Author avatar
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(ArvioSkin.colors.surfaceRaised.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (review.authorAvatar != null) {
                        AsyncImage(
                            model = review.authorAvatar,
                            contentDescription = review.author,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = review.author.take(1).uppercase(),
                            style = ArvioSkin.typography.button.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }

                Column {
                    Text(
                        text = review.author,
                        style = ArvioSkin.typography.cardTitle.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    // Rating if available
                    if (review.rating != null && review.rating > 0f) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFF5C518),
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = String.format("%.1f", review.rating),
                                style = ArvioSkin.typography.caption.copy(fontSize = 11.sp),
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            // Review content
            Text(
                text = review.content,
                style = ArvioSkin.typography.body.copy(
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                ),
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun MetaPill(text: String) {
    Box(
        modifier = Modifier
            .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(8.dp))
            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = text.uppercase(),
            style = ArflixTypography.label,
            color = TextSecondary
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ImdbBadge(rating: String) {
    Box(
        modifier = Modifier
            .background(Color(0xFFF5C518), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "IMDb",
                style = ArflixTypography.label,
                color = Color.Black
            )
            Text(
                text = rating,
                style = ArflixTypography.label,
                color = Color.Black
            )
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OngoingBadge() {
    // Cyan/teal color like webapp
    val cyanColor = Color(0xFF22D3EE)

    Row(
        modifier = Modifier
            .background(cyanColor.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .border(1.dp, cyanColor.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Default.Schedule,
            contentDescription = null,
            tint = cyanColor,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = stringResource(R.string.ongoing).uppercase(),
            style = ArflixTypography.label,
            color = cyanColor
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun GenreBadge(genre: String) {
    Box(
        modifier = Modifier
            .background(Pink.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .border(1.dp, Pink.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = formatGenreName(genre),
            style = ArflixTypography.label,
            color = Pink
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LanguageBadge(language: String) {
    // Purple color for language
    val purpleColor = Purple

    Box(
        modifier = Modifier
            .background(purpleColor.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .border(1.dp, purpleColor.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = language.uppercase(),
            style = ArflixTypography.label,
            color = purpleColor
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun BudgetBadge(budget: String) {
    // Green color for budget
    val greenColor = Color(0xFF10B981) // Emerald green

    Box(
        modifier = Modifier
            .background(greenColor.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .border(1.dp, greenColor.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = "${stringResource(R.string.budget).uppercase()}: $budget",
            style = ArflixTypography.label,
            color = greenColor
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun StatusBadge(status: String) {
    // Different colors based on status
    val (bgColor, textColor) = when {
        status.contains("Return", ignoreCase = true) -> Pair(Color(0xFF22D3EE), Color(0xFF22D3EE)) // Cyan for ongoing
        status.contains("Ended", ignoreCase = true) -> Pair(Color(0xFF6B7280), Color(0xFF6B7280)) // Gray for ended
        status.contains("Cancel", ignoreCase = true) -> Pair(Color(0xFFEF4444), Color(0xFFEF4444)) // Red for canceled
        else -> Pair(Color(0xFF6B7280), Color(0xFF6B7280))
    }

    Box(
        modifier = Modifier
            .background(bgColor.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .border(1.dp, bgColor.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = status.uppercase(),
            style = ArflixTypography.label,
            color = textColor
        )
    }
}

/**
 * Similar media card for "More Like This" section - same style as home screen
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun SimilarMediaCard(
    item: MediaItem,
    logoImageUrl: String?,
    usePosterCards: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit = {}
) {
    val mediaTypeLabel = if (item.mediaType == MediaType.TV) stringResource(R.string.details_label_tv_series) else stringResource(R.string.movie)
    val yearSuffix = item.year.takeIf { it.isNotBlank() }?.let { " | $it" }.orEmpty()
    MediaCard(
        item = item.copy(subtitle = "$mediaTypeLabel$yearSuffix"),
        width = if (usePosterCards) 126.dp else 210.dp,
        isLandscape = !usePosterCards,
        logoImageUrl = logoImageUrl,
        showProgress = false,
        titleMaxLines = if (usePosterCards) 2 else 1,
        subtitleMaxLines = 1,
        isFocusedOverride = isFocused,
        enableSystemFocus = false,
        onFocused = { },
        onClick = onClick
    )
}


/** The "Search Telegram" row's stand-in source: listed under Telegram, never played. */
private val TELEGRAM_SEARCH_ROW = StreamSource(
    source = "",
    addonName = "Telegram",
    addonId = "telegram_native",
    quality = "",
    size = "",
    url = "arvio-telegram-search://row"
)

private fun isTelegramSearchRow(stream: StreamSource): Boolean = stream.url == TELEGRAM_SEARCH_ROW.url

/** The "Search YouTube" row's stand-in source: listed under YouTube, never played. */
private val YOUTUBE_SEARCH_ROW = StreamSource(
    source = "",
    addonName = YouTubeCollection.ADDON_NAME,
    addonId = YouTubeCollection.ADDON_ID,
    quality = "",
    size = "",
    url = "arvio-youtube-search://row"
)

private fun isYouTubeSearchRow(stream: StreamSource): Boolean = stream.url == YOUTUBE_SEARCH_ROW.url

/** The "Search your IPTV playlist" row's stand-in source: listed under IPTV, never played. */
private val IPTV_VOD_SEARCH_ROW = StreamSource(
    source = "",
    addonName = "IPTV VOD",
    addonId = IptvVodSourceIds.XTREAM,
    quality = "",
    size = "",
    url = "arvio-iptv-vod-search://row"
)

private fun isIptvVodSearchRow(stream: StreamSource): Boolean = stream.url == IPTV_VOD_SEARCH_ROW.url

/** The Details bookmark: the watchlist's bookmark, or a heart for a YouTube video's favorite. */
private fun bookmarkIcon(saved: Boolean, isYouTubeVideo: Boolean) = when {
    isYouTubeVideo && saved -> Icons.Default.Favorite
    isYouTubeVideo -> Icons.Default.FavoriteBorder
    saved -> Icons.Default.Bookmark
    else -> Icons.Default.BookmarkBorder
}

/** Phones are tapped, not clicked: reword the English "Click to ..." source rows on touch. */
internal fun String.touchTapWording(touch: Boolean): String =
    if (touch && startsWith("Click to ")) "Tap to " + removePrefix("Click to ") else this

/** Saving titles for offline viewing exists only in sideload builds, never in the Play build. */
private val OFFLINE_DOWNLOADS_ENABLED: Boolean get() = com.arflix.tv.BuildConfig.OFFLINE_DOWNLOADS_AVAILABLE

/**
 * Action id of the phone/tablet Download button. It has no place in the TV action row's focus
 * order, so it uses an id far past every D-pad index instead of the next free slot.
 */
private const val DOWNLOAD_ACTION_INDEX = 100

/**
 * Label for the Download action. On a show it names the episode it would save
 * ("Download S1E3") — the button acts on whichever episode is highlighted in the row below, and
 * without the code there is no way to tell which one that is.
 */
@Composable
private fun downloadActionLabel(item: MediaItem, episodes: List<Episode>, episodeIndex: Int): String {
    val target = if (item.mediaType == MediaType.TV) episodes.getOrNull(episodeIndex) else null
    return if (target != null) {
        stringResource(R.string.downloads_button_episode, target.seasonNumber, target.episodeNumber)
    } else {
        stringResource(R.string.download)
    }
}

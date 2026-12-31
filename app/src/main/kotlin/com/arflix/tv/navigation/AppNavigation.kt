package com.arflix.tv.navigation

import com.arflix.tv.ui.theme.Motion

import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.components.LocalBottomBarHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.hilt.navigation.compose.hiltViewModel
import com.arflix.tv.ui.components.KidsNavigation
import androidx.compose.runtime.SideEffect
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.repository.AuthState
import com.arflix.tv.ui.screens.details.DetailsScreen
import com.arflix.tv.ui.screens.home.CategoryViewAllScreen
import com.arflix.tv.ui.screens.home.HomeScreen
import com.arflix.tv.ui.screens.login.LoginScreen
import com.arflix.tv.ui.screens.player.PlayerScreen
import com.arflix.tv.ui.screens.collections.CollectionDetailsScreen
import com.arflix.tv.ui.screens.downloads.DownloadsScreen
import com.arflix.tv.ui.screens.search.SearchScreen
import com.arflix.tv.ui.screens.settings.SettingsScreen
import com.arflix.tv.ui.screens.settings.telegram.TelegramSettingsScreen
import com.arflix.tv.ui.screens.tv.live.LiveTvScreen
import com.arflix.tv.ui.screens.watchlist.WatchlistScreen
import com.arflix.tv.ui.screens.news.NewsScreen
import com.arflix.tv.ui.screens.music.MusicScreen
import com.arflix.tv.ui.screens.music.TvMusicScreen
import com.arflix.tv.ui.screens.watchlist.calendar.ReleaseCalendarViewModel
import com.arflix.tv.ui.screens.home.HOME_COMING_UP_ROW_ID
import com.arflix.tv.ui.screens.profile.ProfileSelectionScreen
import com.arflix.tv.util.LocalDeviceType
import kotlinx.coroutines.delay

@Composable
private fun CalendarIdlePreload(viewModel: ReleaseCalendarViewModel, profileId: String?, content: @Composable () -> Unit) {
    var lastInteraction by remember { mutableLongStateOf(0L) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    LaunchedEffect(profileId, lifecycle, lastInteraction) {
        if (profileId != null && lifecycle == Lifecycle.State.RESUMED) {
            delay(6_000)
            viewModel.preloadIdle()
        }
    }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent {
        lastInteraction = android.os.SystemClock.uptimeMillis()
        false
    }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                awaitPointerEvent(PointerEventPass.Initial)
                lastInteraction = android.os.SystemClock.uptimeMillis()
            }
        }
    }) { content() }
}

/**
 * Navigation destinations
 */
sealed class Screen(val route: String) {
    data object Login : Screen("login")
    data object Home : Screen("home")
    data object Search : Screen("search")
    data object Watchlist : Screen("watchlist")
    data object News : Screen("news")
    data object Music : Screen("music")
    data object CollectionDetails : Screen(
        "collections/{catalogId}?serviceRow={serviceRow}&serviceFilter={serviceFilter}"
    ) {
        fun createRoute(catalogId: String): String {
            return "collections/${android.net.Uri.encode(catalogId)}"
        }

        /** A row opens its exact query; the header Filter action opens the full service grid. */
        internal fun createGridRoute(catalogId: String, rowId: String?, filter: String): String =
            "${createRoute(catalogId)}?serviceFilter=${android.net.Uri.encode(filter)}" +
                rowId?.let { "&serviceRow=${android.net.Uri.encode(it)}" }.orEmpty()
    }
    data object CategoryViewAll : Screen("home_category/{categoryId}") {
        fun createRoute(categoryId: String): String {
            return "home_category/${android.net.Uri.encode(categoryId)}"
        }
    }
    data object Tv : Screen("tv?channelId={channelId}&streamUrl={streamUrl}") {
        fun createRoute(channelId: String? = null, streamUrl: String? = null): String {
            if (channelId == null) return "tv"
            val enc = android.net.Uri.encode(channelId)
            val streamEnc = streamUrl?.let { android.net.Uri.encode(it) }
            return if (streamEnc != null) "tv?channelId=$enc&streamUrl=$streamEnc" else "tv?channelId=$enc"
        }
    }
    data object Settings : Screen("settings") {
        fun createRoute(autoCloudAuth: Boolean = false, initialSection: String? = null, initialRow: Int? = null, initialSetting: String? = null): String {
            val base = "settings"
            val params = mutableListOf<String>()
            if (autoCloudAuth) params.add("autoCloudAuth=true")
            initialSection?.let { params.add("initialSection=${android.net.Uri.encode(it)}") }
            initialRow?.let { params.add("initialRow=$it") }
            initialSetting?.let { params.add("initialSetting=${android.net.Uri.encode(it)}") }
            return if (params.isNotEmpty()) "$base?${params.joinToString("&")}" else base
        }
    }
    data object Downloads : Screen("downloads")
    data object TelegramSettings : Screen("telegram_settings")
    data object UsenetSettings : Screen("usenet_settings")
    data object Assistant : Screen("assistant?q={q}") {
        fun createRoute(question: String? = null): String =
            if (question.isNullOrBlank()) "assistant" else "assistant?q=${android.net.Uri.encode(question)}"
    }
    data object TelegramGroup : Screen("telegram_group/{chatId}?title={title}") {
        fun createRoute(chatId: Long, title: String): String =
            "telegram_group/$chatId?title=${android.net.Uri.encode(title)}"
    }
    data object ProfileSelection : Screen("profile_selection")

    data object Details : Screen("details/{mediaType}/{mediaId}?initialSeason={initialSeason}&initialEpisode={initialEpisode}&autoPlay={autoPlay}") {
        fun createRoute(
            mediaType: MediaType,
            mediaId: Int,
            initialSeason: Int? = null,
            initialEpisode: Int? = null,
            autoPlay: Boolean = false
        ): String {
            val base = "details/${mediaType.name.lowercase()}/$mediaId"
            val params = mutableListOf<String>()
            initialSeason?.let { params.add("initialSeason=$it") }
            initialEpisode?.let { params.add("initialEpisode=$it") }
            if (autoPlay) params.add("autoPlay=true")
            return if (params.isNotEmpty()) "$base?${params.joinToString("&")}" else base
        }
    }

    data object Player : Screen("player/{mediaType}/{mediaId}?seasonNumber={seasonNumber}&episodeNumber={episodeNumber}&tmdbSeasonNumber={tmdbSeasonNumber}&tmdbEpisodeNumber={tmdbEpisodeNumber}&kitsuId={kitsuId}&kitsuEpisodeNumber={kitsuEpisodeNumber}&imdbId={imdbId}&streamUrl={streamUrl}&preferredAddonId={preferredAddonId}&preferredSourceName={preferredSourceName}&preferredBingeGroup={preferredBingeGroup}&startPositionMs={startPositionMs}&isLiveStream={isLiveStream}&iptvSourceId={iptvSourceId}&offlineId={offlineId}") {
        fun createRoute(
            mediaType: MediaType,
            mediaId: Int,
            seasonNumber: Int? = null,
            episodeNumber: Int? = null,
            tmdbSeasonNumber: Int? = seasonNumber,
            tmdbEpisodeNumber: Int? = episodeNumber,
            kitsuId: Int? = null,
            kitsuEpisodeNumber: Int? = null,
            imdbId: String? = null,
            streamUrl: String? = null,
            preferredAddonId: String? = null,
            preferredSourceName: String? = null,
            preferredBingeGroup: String? = null,
            startPositionMs: Long? = null,
            isLiveStream: Boolean = false,
            iptvSourceId: String? = null,
            offlineId: String? = null
        ): String {
            val base = "player/${mediaType.name.lowercase()}/$mediaId"
            val params = mutableListOf<String>()
            seasonNumber?.let { params.add("seasonNumber=$it") }
            episodeNumber?.let { params.add("episodeNumber=$it") }
            tmdbSeasonNumber?.let { params.add("tmdbSeasonNumber=$it") }
            tmdbEpisodeNumber?.let { params.add("tmdbEpisodeNumber=$it") }
            kitsuId?.let { params.add("kitsuId=$it") }
            kitsuEpisodeNumber?.let { params.add("kitsuEpisodeNumber=$it") }
            imdbId?.let { params.add("imdbId=${android.net.Uri.encode(it)}") }
            streamUrl?.let { params.add("streamUrl=${android.net.Uri.encode(it)}") }
            preferredAddonId?.let { params.add("preferredAddonId=${android.net.Uri.encode(it)}") }
            preferredSourceName?.let { params.add("preferredSourceName=${android.net.Uri.encode(it)}") }
            preferredBingeGroup?.let { params.add("preferredBingeGroup=${android.net.Uri.encode(it)}") }
            startPositionMs?.let { params.add("startPositionMs=$it") }
            if (isLiveStream) params.add("isLiveStream=true")
            iptvSourceId?.let { params.add("iptvSourceId=${android.net.Uri.encode(it)}") }
            offlineId?.let { params.add("offlineId=${java.net.URLEncoder.encode(it, "UTF-8")}") }
            return if (params.isNotEmpty()) "$base?${params.joinToString("&")}" else base
        }
    }
}

internal fun NavHostController.navigateToProfileSelection() {
    navigate(Screen.ProfileSelection.route) {
        // The start destination may already have been removed after profile selection.
        popUpTo(graph.id) { inclusive = false }
        launchSingleTop = true
    }
}

/** Per-destination clearance keeps the NavHost and outgoing screens at a stable width. */
@Composable
internal fun NavigationRailScreen(
    startInset: Dp,
    showRail: Boolean = true,
    bottomInset: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val inset by animateDpAsState(
        targetValue = if (showRail) startInset else 0.dp,
        animationSpec = androidx.compose.animation.core.tween(220,
            easing = androidx.compose.animation.core.FastOutSlowInEasing),
        label = "destination_rail_inset",
    )
    CompositionLocalProvider(
        LocalBottomBarInset provides if (startInset > 0.dp) bottomInset else LocalBottomBarInset.current,
        LocalBottomBarHeight provides if (startInset > 0.dp) bottomInset else LocalBottomBarHeight.current,
    ) {
        Box(Modifier.fillMaxSize().padding(start = inset)) { content() }
    }
}

private val SETTINGS_ROUTES = setOf(Screen.Settings.route, Screen.TelegramSettings.route, Screen.UsenetSettings.route)

/** Settings of a kids profile belong to the parent: nothing of [content] is there before their PIN. */
@Composable
private fun ParentPinGate(
    profile: Profile?,
    unlockedFor: String?,
    onUnlock: (String) -> Unit,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    if (profile == null || !com.arflix.tv.util.KidsGate.isGuarded(profile) || profile.id == unlockedFor) {
        content()
        return
    }
    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black))
    com.arflix.tv.ui.screens.profile.PinEntryDialog(
        title = stringResource(com.arflix.tv.R.string.profile_ask_grown_up),
        onPinConfirmed = { onUnlock(profile.id) },
        onDismiss = onBack,
        storedPin = profile.parentPin,
        profile = profile
    )
}

/**
 * Main navigation graph
 */
@Composable
fun AppNavigation(
    navController: NavHostController = rememberNavController(),
    startDestination: String = Screen.Login.route,
    navigationRailInset: Dp = 0.dp,
    navigationRailBottomInset: Dp = 0.dp,
    preloadedCategories: List<Category> = emptyList(),
    preloadedHeroItem: MediaItem? = null,
    preloadedHeroLogoUrl: String? = null,
    preloadedLogoCache: Map<String, String> = emptyMap(),
    currentProfile: Profile? = null,
    isCloudConnected: Boolean = false,
    /** True when the app started with no connectivity and opened straight into Downloads. */
    offlineLaunch: Boolean = false,
    /** False until a profile was picked (or auto-selected) in this session, which is what checks its PIN. */
    sessionProfileSelected: Boolean = true,
    onSwitchProfile: () -> Unit = {},
    onProfileSelected: (String) -> Unit = {},
    onTvFullscreenChanged: (Boolean) -> Unit = {},
    onOverlayFullscreenChanged: (Boolean) -> Unit = {},
    onSettingsSubPageChanged: (Boolean) -> Unit = {},
    onTvSubScreenChanged: (Boolean) -> Unit = {},
    onExitApp: () -> Unit = {}
) {
    // Activity-scoped results survive Home/Library navigation and remain profile-scoped internally.
    val calendarViewModel: ReleaseCalendarViewModel = hiltViewModel()
    // Activity-scoped: the "start in last channel" choice is made once per app launch.
    val liveTvStartup: com.arflix.tv.ui.screens.tv.LiveTvStartupViewModel = hiltViewModel()
    // Live TV carries no age ratings: a kids profile loses the tab and every way into it.
    val isKidsProfile = currentProfile?.isKidsProfile == true
    SideEffect { KidsNavigation.hideLiveTv = isKidsProfile }
    // The tab a Details page was opened from, so its top bar highlights that tab, not Home.
    val topLevelRoute = navController.currentBackStackEntryAsState().value?.destination?.route?.substringBefore('?')
    var lastTopLevelTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(Screen.Home.route) }
    if (topLevelRoute != null && topLevelRoute in DETAILS_ORIGIN_TABS && topLevelRoute != lastTopLevelTab) {
        lastTopLevelTab = topLevelRoute
    }
    // The kids profile whose parent PIN opened Settings; asked again after leaving Settings.
    var settingsUnlockedFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(topLevelRoute) {
        if (topLevelRoute != null && topLevelRoute !in SETTINGS_ROUTES) settingsUnlockedFor = null
    }
    val navigateTopLevel: (String) -> Unit = navigate@{ route ->
        if (isKidsProfile && route.substringBefore('?') in com.arflix.tv.util.KIDS_HIDDEN_NAVIGATION_SECTIONS) return@navigate
        if (route.substringBefore('?') == "tv" && navController.currentDestination?.route?.startsWith("tv") != true) {
            com.arflix.tv.ui.screens.tv.live.LiveTvStartup.markFreshVisit()
        }
        // The page is already open underneath (Settings below a film page): go back to it. Saving and
        // restoring that stack would bring the film page straight back, as if the button did nothing.
        if ('?' !in route) {
            val openRoute = navController.graph.firstOrNull { it.route?.substringBefore('?') == route }?.route
            if (openRoute != null && navController.popBackStack(openRoute, inclusive = false)) return@navigate
        }
        navController.navigate(route) {
            popUpTo(Screen.Home.route) { saveState = true }
            launchSingleTop = true
            // A link to one settings section (e.g. "Open settings" on an empty Live TV page) must
            // open that section, not restore wherever Settings was left last time.
            restoreState = !route.contains("initialSection=")
        }
    }

    val openAssistant: (String?) -> Unit = { question ->
        if (!isKidsProfile) navController.navigate(Screen.Assistant.createRoute(question)) { launchSingleTop = true }
    }

    SideEffect { com.arflix.tv.ui.components.NewsNavigation.open = { navigateTopLevel(Screen.News.route) } }
    SideEffect { com.arflix.tv.ui.components.DownloadsNavigation.open = { navigateTopLevel(Screen.Downloads.route) } }
    SideEffect {
        com.arflix.tv.ui.components.MusicNavigation.open = {
            // The TV top bar's Music chip names the playing song, so it opens on that song.
            if (com.arflix.tv.music.MusicNowPlaying.song.value != null) com.arflix.tv.music.MusicNowPlaying.requestOpenPlayer()
            navigateTopLevel(Screen.Music.route)
        }
    }

    val navigateHome: () -> Unit = {
        // Pop back to the EXISTING Home entry rather than replacing it.
        //
        // navigateTopLevel uses popUpTo(Home) with inclusive = false, so Home is still on the back
        // stack while the user is on Watchlist/TV/Search. Re-navigating with inclusive = true
        // destroyed that entry, and with it the HomeViewModel that hiltViewModel() scopes to it —
        // so every return to Home rebuilt the whole screen from scratch (~550 requests, ~5s).
        //
        // popBackStack also clears everything stacked above Home, which is what the previous
        // comment here wanted (no stale Details pages); the fallback covers the case it worried
        // about, Home not being on the stack at all.
        if (!navController.popBackStack(Screen.Home.route, inclusive = false, saveState = true)) {
            navController.navigate(Screen.Home.route) {
                popUpTo(Screen.Home.route) { inclusive = true; saveState = false }
                launchSingleTop = true
                restoreState = false
            }
        }
    }

    com.arflix.tv.ui.components.PlayReviewPromptEffect(navController)
    val touchNav = com.arflix.tv.util.LocalDeviceType.current.isTouchDevice()
    val tvZoom = !touchNav && !com.arflix.tv.ui.theme.isLightMode()
    Box(Modifier.fillMaxSize()) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        // Premium screen transitions — subtle fade + slight depth push.
        // Netflix TV uses ~250ms fade; this is tuned for Android TV's 60fps.
        // Pure crossfade — no horizontal slides (those feel mobile, not TV).
        // Netflix TV uses ~250ms crossfade for all screen transitions.
        // TV: crossfade; opening a title also grows it in from 96%, and Back settles it away again
        // (not in light mode, nor between a title and the player). Phones: tabs crossfade, while opening a page (details, a list,
        // a settings section) gently grows in from 96% and returning settles it back.
        enterTransition = {
            if (touchNav && !isTopLevelRoute(targetState.destination.route)) {
                fadeIn(Motion.enter(Motion.STANDARD)) + androidx.compose.animation.scaleIn(Motion.enter(Motion.EMPHASIS), initialScale = 0.96f)
            } else if (tvZoom && targetState.destination.route == Screen.Details.route && initialState.destination.route != Screen.Player.route) {
                fadeIn(Motion.enter(Motion.STANDARD)) + androidx.compose.animation.scaleIn(Motion.enter(Motion.EMPHASIS), initialScale = 0.96f)
            } else fadeIn(Motion.enter(Motion.STANDARD))
        },
        exitTransition = {
            if (touchNav && !isTopLevelRoute(targetState.destination.route)) {
                fadeOut(Motion.exit(Motion.QUICK)) + androidx.compose.animation.scaleOut(Motion.exit(Motion.EMPHASIS), targetScale = 1.02f)
            } else fadeOut(Motion.exit(Motion.QUICK))
        },
        popEnterTransition = {
            if (touchNav && !isTopLevelRoute(initialState.destination.route)) {
                fadeIn(Motion.enter(Motion.STANDARD)) + androidx.compose.animation.scaleIn(Motion.enter(Motion.EMPHASIS), initialScale = 1.02f)
            } else fadeIn(Motion.enter(Motion.STANDARD))
        },
        popExitTransition = {
            if (touchNav && !isTopLevelRoute(initialState.destination.route)) {
                fadeOut(Motion.exit(Motion.QUICK)) + androidx.compose.animation.scaleOut(Motion.exit(Motion.EMPHASIS), targetScale = 0.96f)
            } else if (tvZoom && initialState.destination.route == Screen.Details.route) {
                fadeOut(Motion.exit(Motion.STANDARD)) + androidx.compose.animation.scaleOut(Motion.exit(Motion.STANDARD), targetScale = 0.96f)
            } else fadeOut(Motion.exit(Motion.QUICK))
        }
    ) {
        // Login screen
        composable(Screen.Login.route) {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                }
            )
        }

        // Home screen
        composable(Screen.Home.route) {
            // Settings > TV > Start in last channel: the first Home of a launch hands over
            // to that channel, full screen. Back from it lands on this Home.
            LaunchedEffect(currentProfile?.id) {
                if (liveTvStartup.decided || currentProfile == null) return@LaunchedEffect
                liveTvStartup.decided = true
                if (isKidsProfile) return@LaunchedEffect
                val channelId = liveTvStartup.startupChannelId() ?: return@LaunchedEffect
                // A link the app was opened with (or a quick tap elsewhere) wins.
                if (navController.currentDestination?.route != Screen.Home.route) return@LaunchedEffect
                navigateTopLevel(Screen.Tv.createRoute(channelId))
            }
            NavigationRailScreen(navigationRailInset, bottomInset = navigationRailBottomInset) {
              CalendarIdlePreload(calendarViewModel, currentProfile?.id) {
                val upcoming by calendarViewModel.homeUpcomingItems.collectAsState()
                HomeScreen(
                    preloadedCategories = preloadedCategories,
                    preloadedHeroItem = preloadedHeroItem,
                    preloadedHeroLogoUrl = preloadedHeroLogoUrl,
                    preloadedLogoCache = preloadedLogoCache,
                    currentProfile = currentProfile,
                    upcomingItems = upcoming,
                    onNavigateToDetails = { mediaType, mediaId, initialSeason, initialEpisode, autoPlay ->
                        navController.navigate(Screen.Details.createRoute(mediaType, mediaId, initialSeason, initialEpisode, autoPlay))
                    },
                    onNavigateToCollection = { catalogId ->
                        navController.navigate(Screen.CollectionDetails.createRoute(catalogId))
                    },
                    onNavigateToCategory = { categoryId ->
                        if (categoryId == HOME_COMING_UP_ROW_ID) {
                            navController.navigate("${Screen.Watchlist.route}?openCalendar=true") {
                                popUpTo(Screen.Home.route) { saveState = true }
                                launchSingleTop = true
                            }
                        } else if (categoryId == com.arflix.tv.ui.screens.home.HOME_WATCHLIST_ROW_ID) {
                            // "View all" means this watchlist, not a previously restored server/calendar tab.
                            navController.navigate(Screen.Watchlist.route) {
                                popUpTo(Screen.Home.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = false
                            }
                        } else navController.navigate(Screen.CategoryViewAll.createRoute(categoryId))
                    },
                    onNavigateToSearch = {
                        navigateTopLevel(Screen.Search.route)
                    },
                    onNavigateToWatchlist = {
                        navigateTopLevel(Screen.Watchlist.route)
                    },
                    onNavigateToTv = { channelId, streamUrl ->
                        navigateTopLevel(Screen.Tv.createRoute(channelId, streamUrl))
                    },
                    onNavigateToPlayer = { mediaType, mediaId, streamUrl, preferredAddonId, preferredSourceName ->
                        navController.navigate(
                            Screen.Player.createRoute(
                                mediaType = mediaType,
                                mediaId = mediaId,
                                streamUrl = streamUrl,
                                preferredAddonId = preferredAddonId,
                                preferredSourceName = preferredSourceName,
                                isLiveStream = true
                            )
                        )
                    },
                    onNavigateToSettings = {
                        navigateTopLevel(Screen.Settings.route)
                    },
                    onNavigateToTrackingSettings = {
                        navigateTopLevel(Screen.Settings.createRoute(initialSection = com.arflix.tv.ui.screens.settings.MobilePages.TRACKING))
                    },
                    onSwitchProfile = {
                        onSwitchProfile()
                        navController.navigateToProfileSelection()
                    },
                    onExitApp = onExitApp,
                    onNavigateToTelegramGroup = { chatId, title ->
                        navController.navigate(Screen.TelegramGroup.createRoute(chatId, title))
                    }
                )
              }
            }
            // First start without any source: show where to add one (once).
            com.arflix.tv.ui.screens.home.HomeGetStartedPrompt(
                profileId = currentProfile?.id.takeUnless { isKidsProfile },
                onOpenSettings = { section -> navigateTopLevel(Screen.Settings.createRoute(initialSection = section)) }
            )
        }

        // Search screen
        composable(Screen.Search.route) {
            NavigationRailScreen(navigationRailInset, bottomInset = navigationRailBottomInset) {
                SearchScreen(
                    currentProfile = currentProfile,
                    onNavigateToDetails = { mediaType, mediaId ->
                        navController.navigate(Screen.Details.createRoute(mediaType, mediaId))
                    },
                    onNavigateToHome = { navigateHome() },
                    onNavigateToWatchlist = { navigateTopLevel(Screen.Watchlist.route) },
                    onNavigateToTv = { navigateTopLevel(Screen.Tv.createRoute()) },
                    onNavigateToSettings = { navigateTopLevel(Screen.Settings.route) },
                    onNavigateToAssistant = openAssistant,
                    onSwitchProfile = {
                        onSwitchProfile()
                        navController.navigateToProfileSelection()
                    },
                    onBack = { navigateHome() }
                )
            }
        }

        composable(Screen.News.route) {
            NavigationRailScreen(navigationRailInset, bottomInset = navigationRailBottomInset) {
                NewsScreen(
                    currentProfile = currentProfile,
                    onNavigateToHome = { navigateHome() },
                    onNavigateToSearch = { navigateTopLevel(Screen.Search.route) },
                    onNavigateToWatchlist = { navigateTopLevel(Screen.Watchlist.route) },
                    onNavigateToTv = { navigateTopLevel(Screen.Tv.createRoute()) },
                    onNavigateToSettings = { navigateTopLevel(Screen.Settings.route) },
                    onNavigateToDetails = { mediaType, mediaId ->
                        navController.navigate(Screen.Details.createRoute(mediaType, mediaId))
                    },
                    onSwitchProfile = {
                        onSwitchProfile()
                        navController.navigateToProfileSelection()
                    },
                    onBack = { navigateHome() }
                )
            }
        }

        // Music: the user's own sources. Phones get the touch tab, TV a D-pad layout under the top bar.
        composable(Screen.Music.route) {
            NavigationRailScreen(navigationRailInset, bottomInset = navigationRailBottomInset) {
                if (touchNav) {
                    MusicScreen(onFullscreenChanged = onOverlayFullscreenChanged, onBack = { navigateHome() })
                } else {
                    TvMusicScreen(
                        currentProfile = currentProfile,
                        onNavigateToHome = { navigateHome() },
                        onNavigateToSearch = { navigateTopLevel(Screen.Search.route) },
                        onNavigateToWatchlist = { navigateTopLevel(Screen.Watchlist.route) },
                        onNavigateToTv = { navigateTopLevel(Screen.Tv.createRoute()) },
                        onNavigateToSettings = { navigateTopLevel(Screen.Settings.route) },
                        onSwitchProfile = {
                            onSwitchProfile()
                            navController.navigateToProfileSelection()
                        },
                        onBack = { navigateHome() },
                    )
                }
            }
        }

        // Watchlist screen
        composable(
            route = "${Screen.Watchlist.route}?openCalendar={openCalendar}",
            arguments = listOf(navArgument("openCalendar") { type = NavType.BoolType; defaultValue = false })
        ) { entry ->
            NavigationRailScreen(navigationRailInset, bottomInset = navigationRailBottomInset) {
                // The Calendar pane starts its own load when that tab is shown; opening
                // Library on another tab must not fetch a month of releases.
                DisposableEffect(calendarViewModel) {
                    onDispose { calendarViewModel.onHidden() }
                }
                WatchlistScreen(
                    calendarViewModel = calendarViewModel,
                    openCalendar = entry.arguments?.getBoolean("openCalendar") == true,
                    onCalendarOpenRelease = { release ->
                        navController.navigate(Screen.Details.createRoute(release.media.mediaType, release.media.id,
                            release.seasonNumber, release.episodeNumber))
                    },
                    onCalendarPlayRelease = { release ->
                        navController.navigate(Screen.Details.createRoute(release.media.mediaType, release.media.id,
                            release.seasonNumber, release.episodeNumber, autoPlay = true))
                    },
                    currentProfile = currentProfile,
                    onNavigateToDetails = { mediaType, mediaId ->
                        navController.navigate(Screen.Details.createRoute(mediaType, mediaId))
                    },
                    onNavigateToHome = { navigateHome() },
                    onNavigateToSearch = { navigateTopLevel(Screen.Search.route) },
                    onNavigateToTv = { navigateTopLevel(Screen.Tv.createRoute()) },
                    onNavigateToSettings = { section ->
                        navigateTopLevel(Screen.Settings.createRoute(initialSection = section))
                    },
                    onSwitchProfile = {
                        onSwitchProfile()
                        navController.navigateToProfileSelection()
                    },
                    onBack = { navigateHome() }
                )
            }
        }

        // Downloads / offline library: sideload builds only, opened from the phone/tablet
        // account menu or by an offline launch. The Play build never registers the route.
        if (com.arflix.tv.BuildConfig.OFFLINE_DOWNLOADS_AVAILABLE) composable(Screen.Downloads.route) {
            // Navigation 2.7.6 drops arguments supplied on the start destination, so the
            // offline-launch case is recognised structurally instead: Downloads is the root of
            // the back stack only when MainActivity made it the start destination.
            val launchedOffline = offlineLaunch && navController.previousBackStackEntry == null
            DownloadsScreen(
                launchedOffline = launchedOffline,
                onPlay = { download ->
                    navController.navigate(
                        Screen.Player.createRoute(
                            mediaType = download.mediaType,
                            mediaId = download.mediaId,
                            seasonNumber = download.season,
                            episodeNumber = download.episode,
                            tmdbSeasonNumber = download.tmdbSeason ?: download.season,
                            tmdbEpisodeNumber = download.tmdbEpisode ?: download.episode,
                            imdbId = download.imdbId,
                            streamUrl = download.videoUri,
                            offlineId = download.id
                        )
                    )
                },
                onNavigateToHome = {
                    // Offline launch made Downloads the start destination, so leaving means
                    // replacing it. The last used profile is still active then, but it was not
                    // picked in this session, so go through the picker like a normal launch.
                    val target = if (sessionProfileSelected) {
                        Screen.Home.route
                    } else {
                        Screen.ProfileSelection.route
                    }
                    navController.navigate(target) {
                        popUpTo(navController.graph.startDestinationId) { inclusive = true }
                        launchSingleTop = true
                    }
                },
                // Launched offline, Downloads IS the start destination — Back has nothing to
                // pop, so it leaves the app rather than silently doing nothing.
                onBack = { if (launchedOffline) onExitApp() else navController.popBackStack() }
            )
        }

        // TV screen
        composable(
            route = Screen.Tv.route,
            arguments = listOf(
                navArgument("channelId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("streamUrl") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { backStackEntry ->
            var tvHasSubScreen by remember { mutableStateOf(false) }
            var tvFullscreen by remember { mutableStateOf(false) }
            NavigationRailScreen(navigationRailInset, showRail = !tvHasSubScreen && !tvFullscreen, bottomInset = navigationRailBottomInset) {
                val initialChannelId = backStackEntry.arguments?.getString("channelId")
                val initialStreamUrl = backStackEntry.arguments?.getString("streamUrl")
                if (isKidsProfile) {
                    LaunchedEffect(Unit) { navigateHome() }
                    return@NavigationRailScreen
                }
                LiveTvScreen(
                    currentProfile = currentProfile,
                    initialChannelId = initialChannelId,
                    initialStreamUrl = initialStreamUrl,
                    onFullscreenChanged = { tvFullscreen = it; onTvFullscreenChanged(it) },
                    onSubScreenChanged = { tvHasSubScreen = it; onTvSubScreenChanged(it) },
                    onNavigateToHome = { navigateHome() },
                    onNavigateToSearch = { navigateTopLevel(Screen.Search.route) },
                    onNavigateToWatchlist = { navigateTopLevel(Screen.Watchlist.route) },
                    onNavigateToSettings = { navigateTopLevel(Screen.Settings.route) },
                    onNavigateToIptvSettings = { navigateTopLevel(Screen.Settings.createRoute(initialSection = "iptv")) },
                    onNavigateToDetails = { mediaType, mediaId ->
                        navController.navigate(Screen.Details.createRoute(mediaType, mediaId))
                    },
                    onSwitchProfile = {
                        onSwitchProfile()
                        navController.navigateToProfileSelection()
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        // Settings screen
        composable(
            route = "settings?autoCloudAuth={autoCloudAuth}&initialSection={initialSection}&initialRow={initialRow}&initialSetting={initialSetting}&installPackUrl={installPackUrl}&installAddonUrl={installAddonUrl}",
            arguments = listOf(
                navArgument("autoCloudAuth") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("initialSection") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("initialRow") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("initialSetting") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("installPackUrl") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("installAddonUrl") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            var settingsHasSubPage by remember { mutableStateOf(false) }
            NavigationRailScreen(navigationRailInset, showRail = !settingsHasSubPage, bottomInset = navigationRailBottomInset) {
                val autoCloudAuth = backStackEntry.arguments?.getBoolean("autoCloudAuth") ?: false
                val initialSection = backStackEntry.arguments?.getString("initialSection")
                val installPackUrl = backStackEntry.arguments?.getString("installPackUrl")
                val installAddonUrl = backStackEntry.arguments?.getString("installAddonUrl")
                ParentPinGate(currentProfile, settingsUnlockedFor, { settingsUnlockedFor = it }, { if (!navController.popBackStack()) navigateHome() }) { SettingsScreen(
                    currentProfile = currentProfile,
                    autoStartCloudAuth = autoCloudAuth,
                    initialSection = initialSection,
                    initialRow = backStackEntry.arguments?.getInt("initialRow")?.takeIf { it >= 0 },
                    initialSetting = backStackEntry.arguments?.getString("initialSetting"),
                    installPackUrl = installPackUrl,
                    installAddonUrl = installAddonUrl,
                    onNavigateToHome = { navigateHome() },
                    onNavigateToSearch = { navigateTopLevel(Screen.Search.route) },
                    onNavigateToTv = { navigateTopLevel(Screen.Tv.createRoute()) },
                    onNavigateToWatchlist = { navigateTopLevel(Screen.Watchlist.route) },
                    onNavigateToTelegramSettings = { navController.navigate(Screen.TelegramSettings.route) },
                    onNavigateToAssistant = { openAssistant(null) },
                    onNavigateToUsenetSettings = { navController.navigate(Screen.UsenetSettings.route) },
                    onSwitchProfile = {
                        onSwitchProfile()
                        navController.navigateToProfileSelection()
                    },
                    onBack = {
                        if (currentProfile == null) {
                            navController.navigateToProfileSelection()
                        } else {
                            navController.popBackStack()
                        }
                    },
                    onSubPageChanged = { settingsHasSubPage = it; onSettingsSubPageChanged(it) }
                ) }
            }
        }

        // Telegram settings screen
        composable(Screen.TelegramSettings.route) {
            ParentPinGate(currentProfile, settingsUnlockedFor, { settingsUnlockedFor = it }, { navController.popBackStack() }) {
                TelegramSettingsScreen(onBack = { navController.popBackStack() })
            }
        }

        // Usenet settings screen (provider + Newznab indexers)
        composable(Screen.UsenetSettings.route) {
            ParentPinGate(currentProfile, settingsUnlockedFor, { settingsUnlockedFor = it }, { navController.popBackStack() }) {
                com.arflix.tv.ui.screens.settings.usenet.UsenetSettingsScreen(onBack = { navController.popBackStack() })
            }
        }

        // The AI assistant: from Settings and from Search, which may bring the question along.
        composable(
            route = Screen.Assistant.route,
            arguments = listOf(navArgument("q") { type = NavType.StringType; nullable = true; defaultValue = null })
        ) { entry ->
            if (isKidsProfile) {
                LaunchedEffect(Unit) { navigateHome() }
                return@composable
            }
            // Opened from Settings: use the settings that screen holds, so it shows a change right away.
            val settingsEntry = remember(entry) {
                navController.previousBackStackEntry?.takeIf { it.destination.route?.substringBefore('?') == Screen.Settings.route }
            }
            com.arflix.tv.ui.screens.settings.AssistantScreen(
                question = entry.arguments?.getString("q"),
                settingsViewModel = hiltViewModel(settingsEntry ?: entry),
                onOpenTitle = { mediaType, mediaId -> navController.navigate(Screen.Details.createRoute(mediaType, mediaId)) },
                onOpenLiveTv = { navigateTopLevel(Screen.Tv.createRoute()) },
                onOpenSetting = { place ->
                    // Settings without a page of its own for it still starts at the top.
                    navController.navigate(Screen.Settings.createRoute(initialSection = place.section, initialRow = place.row, initialSetting = place.name))
                },
                onBack = { navController.popBackStack() },
            )
        }

        composable(
            route = Screen.TelegramGroup.route,
            arguments = listOf(
                navArgument("chatId") { type = NavType.StringType },
                navArgument("title") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            )
        ) { backStackEntry ->
            com.arflix.tv.ui.screens.telegram.TelegramGroupScreen(
                title = backStackEntry.arguments?.getString("title").orEmpty(),
                onBack = { navController.popBackStack() }
            )
        }

        // Profile selection screen
        composable(Screen.ProfileSelection.route) {
            ProfileSelectionScreen(
                onProfileSelected = { profileId ->
                    onProfileSelected(profileId)
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.ProfileSelection.route) { inclusive = true }
                    }
                },
                isCloudConnected = isCloudConnected
            )
        }

        // Details screen
        composable(
            route = Screen.CollectionDetails.route,
            arguments = listOf(
                navArgument("catalogId") { type = NavType.StringType },
                navArgument("serviceRow") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("serviceFilter") { type = NavType.StringType; nullable = true; defaultValue = null }
            ),
            // Opening a collection zooms it up out of its tile (TV and phones), and going back
            // settles it into the page underneath, so the folder feels like it opens.
            enterTransition = {
                fadeIn(Motion.enter(Motion.EMPHASIS)) + androidx.compose.animation.scaleIn(Motion.enter(Motion.EMPHASIS + 120), initialScale = 0.9f)
            },
            popExitTransition = {
                fadeOut(Motion.exit(Motion.STANDARD)) + androidx.compose.animation.scaleOut(Motion.exit(Motion.EMPHASIS), targetScale = 0.92f)
            }
        ) { backStackEntry ->
            val catalogId = backStackEntry.arguments?.getString("catalogId").orEmpty()
            val gridArgs = backStackEntry.arguments
            if (catalogId.isBlank()) {
                navigateHome()
                return@composable
            }
            CollectionDetailsScreen(
                catalogId = catalogId,
                currentProfile = currentProfile,
                serviceRowId = gridArgs?.getString("serviceRow"),
                serviceFilter = gridArgs?.getString("serviceFilter"),
                onNavigateToDetails = { mediaType, mediaId ->
                    navController.navigate(Screen.Details.createRoute(mediaType, mediaId))
                },
                onNavigateToDetailsAutoPlay = { mediaType, mediaId ->
                    navController.navigate(Screen.Details.createRoute(mediaType, mediaId, autoPlay = true))
                },
                onOpenServiceGrid = { serviceId, rowId, filter ->
                    navController.navigate(Screen.CollectionDetails.createGridRoute(serviceId, rowId, filter))
                },
                onNavigateToPlayer = { mediaType, mediaId, streamUrl, preferredAddonId, preferredSourceName ->
                    navController.navigate(
                        Screen.Player.createRoute(
                            mediaType = mediaType,
                            mediaId = mediaId,
                            streamUrl = streamUrl,
                            preferredAddonId = preferredAddonId,
                            preferredSourceName = preferredSourceName,
                            isLiveStream = true
                        )
                    )
                },
                onNavigateToHome = { navigateHome() },
                onNavigateToSearch = { navigateTopLevel(Screen.Search.route) },
                onNavigateToWatchlist = { navigateTopLevel(Screen.Watchlist.route) },
                onNavigateToTv = { navigateTopLevel(Screen.Tv.createRoute()) },
                onNavigateToSettings = { navigateTopLevel(Screen.Settings.route) },
                onBack = { navController.popBackStack() }
            )
        }

        // Home row "View all" grid. Shares Home's ViewModel so the row's pages and
        // pagination state live in one place (Home stays on the back stack underneath).
        composable(
            route = Screen.CategoryViewAll.route,
            arguments = listOf(navArgument("categoryId") { type = NavType.StringType })
        ) { backStackEntry ->
            val categoryId = backStackEntry.arguments?.getString("categoryId").orEmpty()
            val homeEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry(Screen.Home.route) }.getOrNull()
            }
            if (categoryId.isBlank() || homeEntry == null) {
                LaunchedEffect(Unit) { navController.popBackStack() }
                return@composable
            }
            CategoryViewAllScreen(
                categoryId = categoryId,
                viewModel = hiltViewModel(homeEntry),
                onNavigateToDetails = { mediaType, mediaId ->
                    navController.navigate(Screen.Details.createRoute(mediaType, mediaId))
                },
                onBack = { navController.popBackStack() }
            )
        }

        // Details screen
        composable(
            route = Screen.Details.route,
            arguments = listOf(
                navArgument("mediaType") { type = NavType.StringType },
                navArgument("mediaId") { type = NavType.IntType },
                navArgument("initialSeason") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("initialEpisode") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("autoPlay") {
                    type = NavType.BoolType
                    defaultValue = false
                }
            )
        ) { backStackEntry ->
            val mediaTypeStr = backStackEntry.arguments?.getString("mediaType") ?: "movie"
            val mediaId = backStackEntry.arguments?.getInt("mediaId") ?: 0
            // Negative ids are native addon items (see AddonNativeCatalog).
            if (mediaId == 0) {
                navigateHome()
                return@composable
            }
            val initialSeason = backStackEntry.arguments?.getInt("initialSeason")?.takeIf { it >= 0 }
            val initialEpisode = backStackEntry.arguments?.getInt("initialEpisode")?.takeIf { it >= 0 }
            val autoPlayArg = backStackEntry.arguments?.getBoolean("autoPlay") ?: false
            val autoPlayHandled = backStackEntry.savedStateHandle.get<Boolean>("autoPlayHandled") ?: false
            val autoPlay = autoPlayArg && !autoPlayHandled
            val mediaType = if (mediaTypeStr == "tv") MediaType.TV else MediaType.MOVIE

            DetailsScreen(
                originTab = detailsOriginTab(lastTopLevelTab),
                onFullscreenChanged = onOverlayFullscreenChanged,
                mediaType = mediaType,
                mediaId = mediaId,
                initialSeason = initialSeason,
                initialEpisode = initialEpisode,
                autoPlay = autoPlay,
                onAutoPlayHandled = {
                    backStackEntry.savedStateHandle["autoPlayHandled"] = true
                },
                currentProfile = currentProfile,
                onNavigateToPlayer = { type, id, identity, imdbId, url, preferredAddonId, preferredSourceName, startPositionMs, iptvSourceId ->
                    navController.navigate(
                        Screen.Player.createRoute(
                            mediaType = type,
                            mediaId = id,
                            seasonNumber = identity?.displaySeason,
                            episodeNumber = identity?.displayEpisode,
                            tmdbSeasonNumber = identity?.tmdbSeason,
                            tmdbEpisodeNumber = identity?.tmdbEpisode,
                            kitsuId = identity?.kitsuId,
                            kitsuEpisodeNumber = identity?.kitsuEpisode,
                            imdbId = imdbId,
                            streamUrl = url,
                            preferredAddonId = preferredAddonId,
                            preferredSourceName = preferredSourceName,
                            startPositionMs = startPositionMs,
                            iptvSourceId = iptvSourceId
                        )
                    ) {
                        if (autoPlayArg) {
                            popUpTo(Screen.Details.route) { inclusive = true }
                        }
                    }
                },
                onNavigateToDetails = { type, id ->
                    navController.navigate(Screen.Details.createRoute(type, id))
                },
                onNavigateToCollection = { catalogId ->
                    navController.navigate(Screen.CollectionDetails.createRoute(catalogId))
                },
                onNavigateToHome = {
                    navigateHome()
                },
                onNavigateToSearch = {
                    navigateTopLevel(Screen.Search.route)
                },
                onNavigateToTv = {
                    navigateTopLevel(Screen.Tv.createRoute())
                },
                onNavigateToWatchlist = {
                    navigateTopLevel(Screen.Watchlist.route)
                },
                onNavigateToSettings = {
                    navigateTopLevel(Screen.Settings.route)
                },
                onNavigateToSourceSettings = {
                    navigateTopLevel(Screen.Settings.createRoute(initialSection = "stremio"))
                },
                onSwitchProfile = {
                    onSwitchProfile()
                    navController.navigate(Screen.ProfileSelection.route) {
                        popUpTo(Screen.Home.route) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }

        // Player screen
        composable(
            route = Screen.Player.route,
            arguments = listOf(
                navArgument("mediaType") { type = NavType.StringType },
                navArgument("mediaId") { type = NavType.IntType },
                navArgument("seasonNumber") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("episodeNumber") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("tmdbSeasonNumber") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("tmdbEpisodeNumber") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("kitsuId") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("kitsuEpisodeNumber") {
                    type = NavType.IntType
                    defaultValue = -1
                },
                navArgument("imdbId") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("streamUrl") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("preferredAddonId") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("preferredSourceName") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("preferredBingeGroup") {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument("startPositionMs") {
                    type = NavType.LongType
                    defaultValue = -1L
                },
                navArgument("isLiveStream") {
                    type = NavType.BoolType
                    defaultValue = false
                },
                navArgument("iptvSourceId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument("offlineId") {
                    type = NavType.StringType
                    defaultValue = ""
                }
            ),
            exitTransition = { ExitTransition.None },
            popExitTransition = { ExitTransition.None }
        ) { backStackEntry ->
            val mediaTypeStr = backStackEntry.arguments?.getString("mediaType") ?: "movie"
            val mediaId = backStackEntry.arguments?.getInt("mediaId") ?: 0
            val seasonNumber = backStackEntry.arguments?.getInt("seasonNumber")?.takeIf { it >= 0 }
            val episodeNumber = backStackEntry.arguments?.getInt("episodeNumber")?.takeIf { it >= 0 }
            val tmdbSeasonNumber = backStackEntry.arguments?.getInt("tmdbSeasonNumber")?.takeIf { it >= 0 }
                ?: seasonNumber
            val tmdbEpisodeNumber = backStackEntry.arguments?.getInt("tmdbEpisodeNumber")?.takeIf { it >= 0 }
                ?: episodeNumber
            val kitsuId = backStackEntry.arguments?.getInt("kitsuId")?.takeIf { it > 0 }
            val kitsuEpisodeNumber = backStackEntry.arguments?.getInt("kitsuEpisodeNumber")?.takeIf { it > 0 }
            val imdbId = backStackEntry.arguments?.getString("imdbId")?.takeIf { it.isNotBlank() }
            val streamUrl = backStackEntry.arguments?.getString("streamUrl")?.takeIf { it.isNotEmpty() }
            val preferredAddonId = backStackEntry.arguments?.getString("preferredAddonId")?.takeIf { it.isNotBlank() }
            val preferredSourceName = backStackEntry.arguments?.getString("preferredSourceName")?.takeIf { it.isNotBlank() }
            val preferredBingeGroup = backStackEntry.arguments?.getString("preferredBingeGroup")?.takeIf { it.isNotBlank() }
            val startPositionMs = backStackEntry.arguments?.getLong("startPositionMs")?.takeIf { it >= 0L }
            val isLiveStream = backStackEntry.arguments?.getBoolean("isLiveStream") ?: false
            val iptvSourceId = backStackEntry.arguments?.getString("iptvSourceId")?.takeIf { it.isNotBlank() }
            val offlineId = backStackEntry.arguments?.getString("offlineId")?.takeIf { it.isNotBlank() }
            val mediaType = if (mediaTypeStr == "tv") MediaType.TV else MediaType.MOVIE

            PlayerScreen(
                mediaType = mediaType,
                mediaId = mediaId,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                tmdbSeasonNumber = tmdbSeasonNumber,
                tmdbEpisodeNumber = tmdbEpisodeNumber,
                kitsuId = kitsuId,
                kitsuEpisodeNumber = kitsuEpisodeNumber,
                imdbId = imdbId,
                streamUrl = streamUrl,
                preferredAddonId = preferredAddonId,
                preferredSourceName = preferredSourceName,
                preferredBingeGroup = preferredBingeGroup,
                startPositionMs = startPositionMs,
                isLiveStream = isLiveStream,
                iptvSourceId = iptvSourceId,
                offlineDownloadId = offlineId,
                onBack = { navController.popBackStack() },
                onOpenAddonSettings = { navigateTopLevel(Screen.Settings.createRoute(initialSection = "stremio")) },
                onPlayNext = { nextIdentity, nextPreferredAddonId, nextPreferredSourceName, nextPreferredBingeGroup ->
                    // Navigate to next episode
                    navController.navigate(
                        Screen.Player.createRoute(
                            mediaType = mediaType,
                            mediaId = mediaId,
                            seasonNumber = nextIdentity.displaySeason,
                            episodeNumber = nextIdentity.displayEpisode,
                            tmdbSeasonNumber = nextIdentity.tmdbSeason,
                            tmdbEpisodeNumber = nextIdentity.tmdbEpisode,
                            kitsuId = nextIdentity.kitsuId,
                            kitsuEpisodeNumber = nextIdentity.kitsuEpisode,
                            preferredAddonId = nextPreferredAddonId,
                            preferredSourceName = nextPreferredSourceName,
                            preferredBingeGroup = nextPreferredBingeGroup
                        )
                    ) {
                        popUpTo(Screen.Player.route) { inclusive = true }
                    }
                }
            )
        }
    }
    // Kick-off reminders for sports, over whatever screen is open.
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    com.arflix.tv.ui.screens.tv.live.SportsReminderHost(
        enabled = !isKidsProfile && currentRoute != null &&
            currentRoute.substringBefore('?') !in setOf(Screen.Login.route, Screen.ProfileSelection.route),
        isOnLiveTv = { navController.currentDestination?.route?.substringBefore('?') == "tv" },
        openLiveTv = { navigateTopLevel(Screen.Tv.createRoute()) },
    )
    // Calendar reminders on a TV, which has no notifications.
    com.arflix.tv.ui.screens.watchlist.calendar.CalendarReminderHost(
        enabled = !isKidsProfile && currentRoute != null &&
            currentRoute.substringBefore('?') !in setOf(Screen.Login.route, Screen.ProfileSelection.route, "player"),
    )
    // Score alerts for followed teams, over whatever screen is open.
    com.arflix.tv.ui.screens.tv.live.SportsScoreAlertHost(
        enabled = !isKidsProfile && currentRoute != null &&
            currentRoute.substringBefore('?') !in setOf(Screen.Login.route, Screen.ProfileSelection.route),
    )
    }
}

/** The tab destinations; moving between them is a crossfade, never a zoom. */
private val TopLevelRoutes = setOf("home", "search", "watchlist", "tv", "music", "news", "downloads", "settings", "profile_selection", "player", "login")

internal fun isTopLevelRoute(route: String?): Boolean =
    route == null || route.substringBefore('?').substringBefore('/') in TopLevelRoutes

/** Top-level routes a Details page can be opened from (and highlights in its top bar). */
private val DETAILS_ORIGIN_TABS = setOf("home", "search", "watchlist", "tv", "news")

private fun detailsOriginTab(route: String): com.arflix.tv.ui.components.SidebarItem = when (route) {
    "search" -> com.arflix.tv.ui.components.SidebarItem.SEARCH
    "watchlist" -> com.arflix.tv.ui.components.SidebarItem.WATCHLIST
    "tv" -> com.arflix.tv.ui.components.SidebarItem.TV
    "news" -> com.arflix.tv.ui.components.SidebarItem.NEWS
    else -> com.arflix.tv.ui.components.SidebarItem.HOME
}

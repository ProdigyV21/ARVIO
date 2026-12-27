package com.arflix.tv.ui.screens.news

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.Profile
import com.arflix.tv.ui.components.AppTopBar
import com.arflix.tv.ui.components.CompactLoadingIndicator
import com.arflix.tv.ui.components.MusicNavigation
import com.arflix.tv.ui.components.NewsNavigation
import com.arflix.tv.ui.components.ReconcileTopBarFocus
import com.arflix.tv.ui.components.SidebarItem
import com.arflix.tv.ui.components.TopBarFocusStripHeight
import com.arflix.tv.ui.components.TopBarPageLift
import com.arflix.tv.ui.components.TopBarReveal
import com.arflix.tv.ui.components.rememberTopBarReveal
import com.arflix.tv.ui.components.slideWithTopBar
import com.arflix.tv.ui.components.topBarFocusedItem
import com.arflix.tv.ui.components.topBarMaxIndex
import com.arflix.tv.ui.components.topBarSelectedIndex
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.screens.music.TvChoice
import com.arflix.tv.ui.screens.music.TvChoiceDialog
import com.arflix.tv.ui.screens.music.TvPillButton
import com.arflix.tv.ui.screens.watchlist.LibraryTabsTopInset
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.util.LocalDeviceType
import kotlinx.coroutines.launch

@Composable
fun NewsScreen(
    viewModel: NewsViewModel = hiltViewModel(),
    settingsViewModel: NewsSettingsViewModel = hiltViewModel(),
    currentProfile: Profile? = null,
    onNavigateToHome: () -> Unit = {},
    onNavigateToSearch: () -> Unit = {},
    onNavigateToWatchlist: () -> Unit = {},
    onNavigateToTv: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToDetails: (MediaType, Int) -> Unit = { _, _ -> },
    onSwitchProfile: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val touch = LocalDeviceType.current.isTouchDevice()
    val focus = rememberTvNewsFocus()
    var menu by remember { mutableStateOf<Pair<String?, List<TvChoice>>?>(null) }
    var settings by remember { mutableStateOf<NewsSettingsDialog?>(null) }
    // The Home billboard's news slide opens its story straight in the reader; closing that
    // reader goes back to Home, where the story was picked.
    var readerFromHome by rememberSaveable { mutableStateOf(false) }

    LifecycleResumeEffect(viewModel) {
        viewModel.onShown()
        onPauseOrDispose { }
    }
    LaunchedEffect(Unit) {
        NewsNavigation.pendingArticle?.let { article ->
            NewsNavigation.pendingArticle = null
            readerFromHome = true
            viewModel.openArticle(article)
        }
    }
    // A story stays open behind the film it leads to; leaving News in any other way closes it.
    var toFilm by remember { mutableStateOf(false) }
    DisposableEffect(viewModel) { onDispose { if (!toFilm) viewModel.closeArticle() } }
    val openDetails by rememberUpdatedState(onNavigateToDetails)
    val actions = remember(viewModel) {
        NewsPageActions(
            openStory = viewModel::openStory,
            openArticle = viewModel::openArticle,
            openTitle = { toFilm = true; openDetails(if (it.isSeries) MediaType.TV else MediaType.MOVIE, it.id) },
            showSource = { focus.toStart(); viewModel.showSource(it) },
            chooseSources = { settings = NewsSettingsDialog.SOURCES },
            chooseTopics = { settings = NewsSettingsDialog.TOPICS },
            refresh = { focus.toStart(); viewModel.refresh() },
            needPicture = viewModel::needPicture,
            onStoryFocused = viewModel::onStoryFocused,
            loadFrom = viewModel::loadFrom,
            menu = { title, choices -> menu = title to choices },
        )
    }

    Box(Modifier.fillMaxSize().background(Color.Black).testTag("news-screen")) {
        if (touch) {
            // Back first undoes the choice of one source.
            BackHandler(state.reader == null) { if (state.sourceId != null) viewModel.showSource(null) else onBack() }
            NewsContent(state, actions, emptyFocus = null) { TouchNewsPage(state, actions) }
        } else {
            TvNewsScaffold(state, actions, focus, menu != null || settings != null, currentProfile, onNavigateToHome, onNavigateToSearch, onNavigateToWatchlist, onNavigateToTv,
                onNavigateToSettings, onSwitchProfile, onBack)
        }
        state.reader?.let { reader ->
            NewsReader(
                state, reader, touch,
                onNext = viewModel::openNext, onPrevious = viewModel::openPrevious,
                onOpenTitle = actions.openTitle, onNeedPicture = viewModel::needPicture,
                onClose = {
                    // The cursor goes back to the story that was read last, wherever it was opened from.
                    reader.sectionId?.let { focus.returnTo(it, reader.article.link) }
                    viewModel.closeArticle()
                    if (readerFromHome) {
                        readerFromHome = false
                        onNavigateToHome()
                    }
                },
            )
        }
    }
    menu?.let { (title, choices) -> TvChoiceDialog(title = title, choices = choices, onDismiss = { menu = null }) }
    NewsSettingsDialogHost(settings, settingsViewModel) { settings = null }
}

/** The page under the top bar, and the way of the remote between the two. */
@Composable
private fun TvNewsScaffold(
    state: NewsUiState,
    actions: NewsPageActions,
    focus: TvNewsFocus,
    dialogOpen: Boolean,
    currentProfile: Profile?,
    onNavigateToHome: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToWatchlist: () -> Unit,
    onNavigateToTv: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onSwitchProfile: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // The menu bar also gets the focus when the card under the remote goes away. Then nobody asked
    // for it, and the cursor goes back to the page.
    var barFocused by remember { mutableStateOf(false) }
    var wantsBar by remember { mutableStateOf(false) }
    val topFocused = barFocused && wantsBar
    val topBarReveal = rememberTopBarReveal(topFocused)
    val topFocus = remember { FocusRequester() }
    val emptyFocus = remember { FocusRequester() }
    val rows = remember(state.sections, state.selection) { tvNewsRows(state) }
    val currentRows by rememberUpdatedState(rows)
    val toPage: suspend () -> Unit = {
        wantsBar = false
        if (focus.isAtStart) topBarReveal.show()
        val there = if (currentRows.isEmpty()) runCatching { emptyFocus.requestFocus() }.isSuccess else focus.request(currentRows)
        if (!there) wantsBar = true
    }
    val enterPage: () -> Unit = { scope.launch { toPage() } }
    val toMenuBar: () -> Unit = { wantsBar = true; topBarReveal.show(); runCatching { topFocus.requestFocus() } }

    // The Back that closes a dialog can still arrive here, when the dialog is gone already.
    var dialogClosedAt by remember { mutableLongStateOf(0L) }
    DisposableEffect(dialogOpen) { onDispose { if (dialogOpen) dialogClosedAt = SystemClock.uptimeMillis() } }

    BackHandler(state.reader == null) {
        when {
            dialogOpen || SystemClock.uptimeMillis() - dialogClosedAt < 400 -> enterPage()
            topFocused -> onBack()
            state.sourceId != null -> { topBarReveal.show(); actions.showSource(null) }
            else -> toMenuBar()
        }
    }
    // Keeps the cursor on its story while headlines come in, and puts it back after the reader.
    val reading = state.reader != null
    LaunchedEffect(rows, reading, dialogOpen) {
        if (!reading && !dialogOpen && !topFocused && state.isReady) toPage()
    }

    Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        if (!reading && event.type == KeyEventType.KeyDown) {
            topBarReveal.onKeyDown(event.key, topFocused)
            if (!topFocused && event.key in arrows) {
                focus.onArrow()
                if (event.key == Key.DirectionUp && rows.isEmpty()) { toMenuBar(); return@onPreviewKeyEvent true }
            }
        }
        false
    }) {
        TvNewsBackdrop(state, focus)
        TvNewsTopBar(topBarReveal, topFocus, topFocused, { barFocused = it; if (it && !wantsBar && state.isReady) enterPage() }, currentProfile, enterPage) { item ->
            when (item) {
                SidebarItem.HOME -> onNavigateToHome()
                SidebarItem.SEARCH -> onNavigateToSearch()
                SidebarItem.WATCHLIST -> onNavigateToWatchlist()
                SidebarItem.TV -> onNavigateToTv()
                SidebarItem.SETTINGS -> onNavigateToSettings()
                SidebarItem.NEWS -> enterPage()
                SidebarItem.MUSIC -> MusicNavigation.open()
                null -> onSwitchProfile()
            }
        }
        Box(Modifier.slideWithTopBar(topBarReveal, TopBarPageLift).fillMaxSize().padding(top = LibraryTabsTopInset)) {
            NewsContent(state, actions, emptyFocus) {
                TvNewsPage(state, actions, focus, topBarReveal::onTopRowFocusChanged, toMenuBar)
            }
        }
    }
}

private val arrows = setOf(Key.DirectionDown, Key.DirectionUp, Key.DirectionLeft, Key.DirectionRight)

@Composable
private fun TvNewsTopBar(
    reveal: TopBarReveal,
    topFocus: FocusRequester,
    focused: Boolean,
    onFocused: (Boolean) -> Unit,
    profile: Profile?,
    onDown: () -> Unit,
    onOpen: (SidebarItem?) -> Unit,
) {
    val hasProfile = profile != null
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var index by remember { mutableIntStateOf(topBarSelectedIndex(SidebarItem.NEWS, hasProfile).coerceAtLeast(0)) }
    ReconcileTopBarFocus(index, hasProfile) { index = it }
    Box(Modifier.zIndex(1f).fillMaxWidth().height(TopBarFocusStripHeight).focusRequester(topFocus)
        .onFocusChanged { onFocused(it.isFocused) }
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) false else when (event.key.mirrorHorizontalForRtl(isRtl)) {
                Key.DirectionLeft -> { index = (index - 1).coerceAtLeast(0); true }
                Key.DirectionRight -> { index = (index + 1).coerceAtMost(topBarMaxIndex(hasProfile)); true }
                Key.DirectionDown -> { onDown(); true }
                Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> { onOpen(topBarFocusedItem(index, hasProfile)); true }
                else -> false
            }
        }.focusable()) {
        AppTopBar(SidebarItem.NEWS, focused, index, profile = profile, reveal = reveal,
            modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true))
    }
}

/** The page, or what to do when there is nothing to show. */
@Composable
private fun NewsContent(state: NewsUiState, actions: NewsPageActions, emptyFocus: FocusRequester?, page: @Composable () -> Unit) {
    when {
        !state.isReady -> CompactLoadingIndicator(Modifier.fillMaxSize())
        state.selection.providers.isEmpty() -> NewsEmptyState(stringResource(R.string.news_no_sources), null, actions, emptyFocus, canRefresh = false)
        state.visibleSections.isEmpty() -> NewsEmptyState(
            stringResource(if (state.failedProviders.isEmpty()) R.string.news_no_topic_sources else R.string.news_no_articles),
            state.failedProviders.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.news_load_failed, it.joinToString(", ")) },
            actions, emptyFocus, canRefresh = true,
        )
        else -> page()
    }
}

@Composable
private fun NewsEmptyState(title: String, body: String?, actions: NewsPageActions, focus: FocusRequester?, canRefresh: Boolean) {
    val accent = resolveAccentColor(Color.White)
    val first = if (focus != null) Modifier.focusRequester(focus) else Modifier
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(Icons.Outlined.Newspaper, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        if (body != null) Text(body, color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (canRefresh) TvPillButton(stringResource(R.string.news_refresh), Icons.Outlined.Refresh, accent, filled = true, enabled = true, modifier = first, onClick = actions.refresh)
            TvPillButton(stringResource(R.string.news_choose_sources), Icons.Outlined.Tune, accent, filled = !canRefresh, enabled = true,
                modifier = if (canRefresh) Modifier else first, onClick = actions.chooseSources)
        }
    }
}

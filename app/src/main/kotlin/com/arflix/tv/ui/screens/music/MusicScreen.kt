package com.arflix.tv.ui.screens.music

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.focusable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.music.MusicAlbum
import com.arflix.tv.music.MusicSearchRanking
import com.arflix.tv.music.ChartsSource
import com.arflix.tv.music.SearchSection
import com.arflix.tv.music.MusicArtist
import com.arflix.tv.music.MusicCollections
import com.arflix.tv.music.MusicCovers
import com.arflix.tv.music.MusicHome
import com.arflix.tv.music.MusicHomeRow
import com.arflix.tv.music.MusicMatch
import com.arflix.tv.music.MusicPlaylist
import com.arflix.tv.music.MusicNowPlaying
import com.arflix.tv.music.MusicPlaybackProblem
import com.arflix.tv.music.MusicPin
import com.arflix.tv.music.MusicPinType
import com.arflix.tv.music.MusicPlaybackState
import com.arflix.tv.music.MusicServerType
import com.arflix.tv.music.MusicTrack
import com.arflix.tv.ui.components.LocalBottomBarInset
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.BackgroundElevated
import kotlinx.coroutines.launch

internal val Surface = Color(0xFF141414)
internal val Muted = Color(0xB3EDEDED)
internal val Faint = Color(0x80EDEDED)
internal val ProblemText = Color(0xFFFF8A80)
private val MiniPlayerHeight = 64.dp

/**
 * The Music tab: the user's own music server (Navidrome and other Subsonic servers, or
 * Jellyfin), with a home of album shelves, albums, artists, search and a player.
 */
@Composable
fun MusicScreen(
    viewModel: MusicViewModel = hiltViewModel(),
    onFullscreenChanged: (Boolean) -> Unit = {},
    onBack: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    // The full player covers the whole screen, bottom bar included.
    val fullscreen = state.playerOpen && playback.current != null
    DisposableEffect(fullscreen) {
        onFullscreenChanged(fullscreen)
        onDispose { onFullscreenChanged(false) }
    }
    MusicContent(state, playback, viewModel, onBack)
}

/** What the long-press menus act on. */
internal val LocalMusicMenu = compositionLocalOf<Pair<MusicCollections, MusicActions>?> { null }

/** The Music tab from its state alone, so screenshot tests can render it with sample data. */
@Composable
internal fun MusicContent(
    state: MusicUiState,
    playback: MusicPlaybackState,
    actions: MusicActions,
    onBack: () -> Unit = {},
) {
    val viewModel = actions
    val accent = resolveAccentColor(fallback = Color.White)

    var addingSource by rememberSaveable { mutableStateOf(false) }
    // Only a change of sources closes the form, not coming back to it (after a rotation, say).
    var sources by remember { mutableStateOf(state.library) }
    LaunchedEffect(state.library) {
        if (sources != state.library) { sources = state.library; addingSource = false }
    }

    BackHandler {
        if (addingSource) addingSource = false else if (!viewModel.back()) onBack()
    }

    CompositionLocalProvider(LocalMissingSongs provides state.missingSongs, LocalMusicMenu provides (state.collections to viewModel)) {
    Box(
        Modifier.fillMaxSize().background(Color.Black).testTag("music-screen"),
    ) {
        when {
            !state.configLoaded -> Unit
            // The first source is added here; more are added and removed in Settings -> Music.
            addingSource -> ConnectView(
                status = MusicSourceStatus(state.connecting, state.connectError, state.addingAddon, state.addonError),
                accent = accent,
                onConnect = viewModel::connect,
                onAddAddon = viewModel::addAddon,
                onClose = { addingSource = false },
            )
            else -> {
                val miniSpace = if (playback.current != null) MiniPlayerHeight + 8.dp else 0.dp
                // The lists scroll on under the mini player.
                val bottomPadding = LocalBottomBarInset.current + miniSpace + 16.dp
                // Back from a page lands where the list was left; a page that was closed starts at its top again.
                val saveable = rememberSaveableStateHolder()
                val openKeys = state.pages.map(::pageKey)
                val knownKeys = remember { mutableSetOf<String>() }
                LaunchedEffect(openKeys) {
                    (knownKeys - openKeys.toSet()).forEach { saveable.removeState(it); knownKeys.remove(it) }
                    knownKeys += openKeys
                }
                val page = state.pages.lastOrNull()
                Box(Modifier.fillMaxSize()) {
                    saveable.SaveableStateProvider(page?.let(::pageKey) ?: "library") { when (page) {
                        is MusicPage.Album -> AlbumPageView(page, state.collections, playback, accent, bottomPadding, viewModel)
                        is MusicPage.Artist -> ArtistPageView(page, state.collections, accent, bottomPadding, viewModel)
                        is MusicPage.Playlist -> PlaylistPageView(page, state.collections, playback, accent, bottomPadding, viewModel)
                        is MusicPage.Shelf -> ShelfPageView(page, bottomPadding, viewModel)
                        null -> LibraryView(state, playback, accent, bottomPadding, viewModel) { addingSource = true }
                    } }
                }
            }
        }

        val current = playback.current
        if (current != null && !addingSource) {
            MiniPlayer(
                track = current,
                playback = playback,
                accent = accent,
                onOpen = { viewModel.setPlayerOpen(true) },
                onToggle = viewModel::togglePlay,
                onNext = viewModel::next,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = LocalBottomBarInset.current + 8.dp, start = 8.dp, end = 8.dp),
            )
        }

        AnimatedVisibility(
            visible = state.playerOpen && current != null,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
        ) {
            if (current != null) FullPlayer(current, playback, state, accent, viewModel)
        }

        state.addingToPlaylist?.let { tracks -> AddToPlaylistDialog(tracks, state.collections, viewModel) }
        if (state.sourcePrompt) SourcePrompt(state, accent, viewModel) { viewModel.closeSourcePrompt(); addingSource = true }
    }
    }
}

/** Play was pressed without a source: what is needed, and the two ways to it. */
@Composable
private fun SourcePrompt(state: MusicUiState, accent: Color, viewModel: MusicActions, onAddSource: () -> Unit) {
    AlertDialog(
        onDismissRequest = viewModel::closeSourcePrompt,
        modifier = com.arflix.tv.ui.theme.motionEnterModifier().testTag("music-source-prompt"),
        containerColor = BackgroundElevated,
        title = { Text(stringResource(R.string.music_source_needed), color = Color.White) },
        text = {
            Text(
                state.addonError?.let { stringResource(R.string.music_addon_failed, it) } ?: stringResource(R.string.music_start_body),
                color = if (state.addonError != null) ProblemText else Muted, fontSize = 14.sp, lineHeight = 20.sp,
            )
        },
        confirmButton = {
            TextButton(onClick = viewModel::startWithFreeMusic, enabled = !state.addingAddon) {
                if (state.addingAddon) CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                else Text(stringResource(R.string.music_start_free), color = accent)
            }
        },
        dismissButton = { TextButton(onClick = onAddSource) { Text(stringResource(R.string.music_own_source), color = Color.White) } },
    )
}

// ---------------------------------------------------------------------------------------------
// Connecting a server

/** How a source is added: an addon URL, or a login on the user's own server. */
private enum class SourceKind { ADDON, SUBSONIC, JELLYFIN }

/** Where adding a source stands: a server login or an addon being checked, and why the last try failed. */
internal data class MusicSourceStatus(
    val connecting: Boolean = false,
    val connectError: String? = null,
    val addingAddon: Boolean = false,
    val addonError: String? = null,
)

@Composable
internal fun ConnectView(
    status: MusicSourceStatus,
    accent: Color,
    onConnect: (MusicServerType, String, String, String) -> Unit,
    onAddAddon: (String) -> Unit,
    onClose: (() -> Unit)?,
) {
    var kind by rememberSaveable { mutableStateOf(SourceKind.ADDON) }
    var url by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val isAddon = kind == SourceKind.ADDON
    val connecting = if (isAddon) status.addingAddon else status.connecting
    val error = if (isAddon) status.addonError?.let { stringResource(R.string.music_addon_failed, it) }
    else status.connectError?.let { stringResource(R.string.music_connect_failed, it) }
    val canConnect = url.isNotBlank() && (isAddon || username.isNotBlank()) && !connecting
    val submit = {
        if (canConnect) {
            when (kind) {
                SourceKind.ADDON -> onAddAddon(url)
                SourceKind.SUBSONIC -> onConnect(MusicServerType.SUBSONIC, url, username, password)
                SourceKind.JELLYFIN -> onConnect(MusicServerType.JELLYFIN, url, username, password)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp)
            .padding(top = if (onClose != null) 8.dp else 48.dp, bottom = LocalBottomBarInset.current + 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (onClose != null) {
            Row(Modifier.fillMaxWidth()) {
                IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.music_back), tint = Color.White)
                }
            }
        }
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.LibraryMusic, null, tint = accent, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text(
            stringResource(R.string.music_connect_title),
            color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.music_connect_body),
            color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
            modifier = Modifier.widthIn(max = 420.dp),
        )
        Spacer(Modifier.height(24.dp))

        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    SourceKind.ADDON to R.string.music_source_addon,
                    SourceKind.SUBSONIC to R.string.music_server_subsonic_short,
                    SourceKind.JELLYFIN to R.string.music_server_jellyfin,
                ).forEach { (option, label) ->
                    val selected = option == kind
                    Box(
                        Modifier
                            .weight(1f)
                            .tvFocusRing(RoundedCornerShape(9.dp))
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) accent else Color.Transparent)
                            .clickable { kind = option }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            stringResource(label),
                            color = if (selected) contentOn(accent) else Muted,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            MusicField(
                value = url, onValue = { url = it },
                label = stringResource(if (isAddon) R.string.music_addon_url else R.string.music_server_url),
                placeholder = stringResource(if (isAddon) R.string.music_addon_url_hint else R.string.music_server_url_hint),
                accent = accent,
                tvFocus = rememberTvInitialFocus(kind),
                keyboard = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = if (isAddon) ImeAction.Done else ImeAction.Next,
                    autoCorrectEnabled = false,
                ),
                onDone = submit,
            )
            if (!isAddon) {
                Spacer(Modifier.height(12.dp))
                MusicField(
                    value = username, onValue = { username = it },
                    label = stringResource(R.string.music_username),
                    accent = accent,
                    keyboard = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
                )
                Spacer(Modifier.height(12.dp))
                MusicField(
                    value = password, onValue = { password = it },
                    label = stringResource(R.string.music_password),
                    accent = accent,
                    password = true,
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    onDone = submit,
                )
            }
            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Text(error, color = Color(0xFFE74C3C), fontSize = 13.sp)
            }
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .tvFocusRing(RoundedCornerShape(26.dp))
                    .clip(RoundedCornerShape(26.dp))
                    .background(if (canConnect) accent else accent.copy(alpha = 0.3f))
                    .clickable(enabled = canConnect, onClick = submit)
                    .testTag("music-connect"),
                contentAlignment = Alignment.Center,
            ) {
                if (connecting) {
                    CircularProgressIndicator(color = contentOn(accent), strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                } else {
                    Text(
                        stringResource(if (isAddon) R.string.music_add_addon else R.string.music_connect),
                        color = contentOn(accent), fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MusicField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    accent: Color,
    placeholder: String? = null,
    password: Boolean = false,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    onDone: () -> Unit = {},
    leading: ImageVector? = null,
    modifier: Modifier = Modifier.fillMaxWidth(),
    /** On TV, where the remote lands on the field (it opens the keyboard only on OK). */
    tvFocus: FocusRequester = remember { FocusRequester() },
) {
    if (isMusicTv()) {
        TvMusicField(value, onValue, label, accent, placeholder, password, keyboard, onDone, leading, modifier, tvFocus)
        return
    }
    val labelContent: (@Composable () -> Unit)? = if (label.isNotEmpty()) {
        { Text(label) }
    } else null
    val placeholderContent: (@Composable () -> Unit)? = if (placeholder != null) {
        { Text(placeholder, color = Faint) }
    } else null
    val leadingContent: (@Composable () -> Unit)? = if (leading != null) {
        { Icon(leading, null, tint = Muted) }
    } else null
    val trailingContent: (@Composable () -> Unit)? = if (leading != null && value.isNotEmpty()) {
        { IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = { onValue("") }) { Icon(Icons.Default.Close, null, tint = Muted) } }
    } else null
    OutlinedTextField(
        value = value,
        onValueChange = onValue,
        modifier = modifier,
        singleLine = true,
        label = labelContent,
        placeholder = placeholderContent,
        leadingIcon = leadingContent,
        trailingIcon = trailingContent,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = keyboard,
        keyboardActions = KeyboardActions(onDone = { onDone() }, onSearch = { onDone() }),
        shape = RoundedCornerShape(12.dp),
        colors = musicFieldColors(accent),
    )
}

@Composable
private fun musicFieldColors(accent: Color) = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Color.White,
    unfocusedTextColor = Color.White,
    focusedBorderColor = accent,
    unfocusedBorderColor = Color(0x33EDEDED),
    focusedLabelColor = accent,
    unfocusedLabelColor = Muted,
    cursorColor = accent,
    focusedContainerColor = Surface,
    unfocusedContainerColor = Surface,
)

/**
 * The TV version of [MusicField]. A focused text field opens the keyboard at once and keeps the
 * remote's Up and Down, so here the remote lands on a frame around the field instead: OK starts
 * typing, and Up or Down (or the keyboard's own Done) leaves the field again.
 */
@Composable
private fun TvMusicField(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    accent: Color,
    placeholder: String?,
    password: Boolean,
    keyboard: KeyboardOptions,
    onDone: () -> Unit,
    leading: ImageVector?,
    modifier: Modifier,
    frame: FocusRequester,
) {
    var editing by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(editing) { if (editing) runCatching { field.requestFocus() } }
    fun leave(direction: FocusDirection?) {
        editing = false
        runCatching { frame.requestFocus() }
        direction?.let { focusManager.moveFocus(it) }
    }
    Box(
        modifier
            .tvFocusRing(RoundedCornerShape(12.dp))
            .focusRequester(frame)
            .onKeyEvent { event ->
                val ok = event.key == Key.Enter || event.key == Key.DirectionCenter || event.key == Key.NumPadEnter
                if (ok && event.type == KeyEventType.KeyUp && !editing) {
                    editing = true
                    true
                } else ok && !editing
            }
            .focusable(),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValue,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(field)
                .focusProperties { canFocus = editing }
                .onFocusChanged { if (!it.isFocused && editing) editing = false }
                .onPreviewKeyEvent { event ->
                    when {
                        event.type != KeyEventType.KeyDown -> false
                        event.key == Key.DirectionDown -> { leave(FocusDirection.Down); true }
                        event.key == Key.DirectionUp -> { leave(FocusDirection.Up); true }
                        else -> false
                    }
                },
            singleLine = true,
            label = if (label.isNotEmpty()) ({ Text(label) }) else null,
            placeholder = placeholder?.let { { Text(it, color = Faint) } },
            leadingIcon = leading?.let { { Icon(it, null, tint = Muted) } },
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = keyboard,
            keyboardActions = KeyboardActions(
                onDone = { onDone(); leave(null) },
                onSearch = { onDone(); leave(null) },
                onNext = { leave(FocusDirection.Down) },
            ),
            shape = RoundedCornerShape(12.dp),
            colors = musicFieldColors(accent),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Library: home shelves, albums, artists, search

@Composable
private fun LibraryView(
    state: MusicUiState,
    playback: MusicPlaybackState,
    accent: Color,
    bottomPadding: Dp,
    viewModel: MusicActions,
    onAddSource: () -> Unit,
) {
    val searchField = rememberTvInitialFocus()
    var searchFocused by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            // The height the sources menu button gave the row before sources moved to Settings.
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.nav_music),
                color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
        }

        MusicField(
            value = state.query,
            onValue = viewModel::setQuery,
            label = "",
            placeholder = stringResource(R.string.music_search_hint),
            accent = accent,
            leading = Icons.Default.Search,
            keyboard = KeyboardOptions(imeAction = ImeAction.Search),
            tvFocus = searchField,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .then(if (isMusicTv()) Modifier else Modifier.focusRequester(searchField))
                .onFocusChanged { searchFocused = it.hasFocus }.testTag("music-search"),
        )
        if (searchFocused && state.query.isBlank()) RecentSearches(state.taste.recentSearches(RECENT_SEARCHES), viewModel::setQuery)

        if (state.query.isNotBlank()) {
            SearchResultsView(state, playback, accent, bottomPadding, viewModel)
            return@Column
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                MusicTab.HOME to R.string.music_tab_home,
                MusicTab.MINE to R.string.music_tab_mine,
                MusicTab.ALBUMS to R.string.music_tab_albums,
                MusicTab.ARTISTS to R.string.music_tab_artists,
            ).forEach { (tab, label) ->
                val selected = state.tab == tab
                Box(
                    Modifier
                        .tvFocusRing(RoundedCornerShape(20.dp))
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (selected) accent else Surface)
                        .clickable { viewModel.selectTab(tab) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        stringResource(label),
                        color = if (selected) contentOn(accent) else Color.White,
                        fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        when (state.tab) {
            MusicTab.HOME -> HomeShelves(state, accent, bottomPadding, viewModel, onAddSource)
            MusicTab.MINE -> MyMusicView(state, accent, bottomPadding, viewModel)
            MusicTab.ALBUMS -> {
                val albums = state.allAlbums
                when {
                    albums == null -> LoadingBox()
                    albums.isEmpty() -> NothingHere(accent, searchField)
                    else -> AlbumGrid(albums, bottomPadding, viewModel)
                }
            }
            MusicTab.ARTISTS -> {
                val artists = state.artists
                if (artists == null) LoadingBox() else if (artists.isEmpty()) NothingHere(accent, searchField) else LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding),
                ) {
                    items(artists, key = { it.id }) { artist -> ArtistRow(artist) { viewModel.openArtist(artist) } }
                }
            }
        }
    }
}

/** An empty list with the way out of it: looking for music. */
@Composable
private fun NothingHere(accent: Color, searchField: FocusRequester) {
    MessageBox(stringResource(R.string.music_nothing_here), stringResource(R.string.search), accent, Icons.Default.Search) { runCatching { searchField.requestFocus() } }
}

@Composable
private fun HomeShelves(state: MusicUiState, accent: Color, bottomPadding: Dp, viewModel: MusicActions, onAddSource: () -> Unit) {
    val shelves = state.shelves
    val rows = remember(shelves, state.collections, state.taste, state.topSongs, state.chartsPlayable) {
        MusicHome.rows(shelves, state.collections, state.taste, state.topSongs, state.chartsPlayable)
    }
    val featured = remember(shelves, state.chartsPlayable) { MusicHome.featured(shelves, state.chartsPlayable, java.time.LocalDate.now().toEpochDay()) }
    LazyColumn(Modifier.fillMaxSize().testTag("music-home"), contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding)) {
        if (!state.hasSources) item(key = "welcome") { WelcomeCard(state, accent, viewModel::startWithFreeMusic, onAddSource) }
        else featured?.let { (shelf, album) ->
            item(key = "featured") { FeaturedCard(shelfTitle(shelf), album, onPlay = { viewModel.playAlbum(album) }) { viewModel.openAlbum(album) } }
        }
        when {
            state.loading && shelves.isEmpty() -> item(key = "loading") { LoadingBox(Modifier.fillMaxWidth().height(260.dp)) }
            state.error != null && shelves.isEmpty() -> item(key = "error") {
                MessageBox(
                    text = stringResource(R.string.music_load_failed) + "\n" + state.error,
                    action = stringResource(R.string.music_retry),
                    accent = accent,
                    onAction = viewModel::refresh,
                )
            }
            shelves.isEmpty() -> item(key = "nothing") { MessageBox(stringResource(R.string.music_nothing_here)) }
        }
        if (shelves.isNotEmpty() || !state.collections.isEmpty) rows.forEach { row ->
            if (row is MusicHomeRow.Tiles) {
                item(key = row.key) { SectionTitle(stringResource(R.string.music_genres)) }
                val pairs = row.shelves.chunked(2)
                itemsIndexed(pairs, key = { _, pair -> "tiles/" + pair.first().key }) { index, pair ->
                    GenreTilePair(pair, index * 2) { shelf, title -> viewModel.openShelf(shelf.key, title, shelf.albums) }
                }
                return@forEach
            }
            item(key = row.key, contentType = row::class) {
                when (row) {
                    MusicHomeRow.SpeedDial -> SpeedDial(state.collections, accent, viewModel)
                    is MusicHomeRow.TopSongs -> TopSongsRow(row, onPlay = { viewModel.play(row.tracks, it) }) { track, open, onDismiss ->
                        TrackMenu(trackActions(track, state.collections, viewModel), open, onDismiss)
                    }
                    is MusicHomeRow.Recent -> JumpBackInRow(row.tracks, viewModel)
                    is MusicHomeRow.Favorites -> AlbumRow(stringResource(R.string.music_shelf_favorites), row.albums, viewModel)
                    is MusicHomeRow.Covers -> AlbumRow(shelfTitle(row.shelf), row.shelf.albums, viewModel, round = row.round)
                    is MusicHomeRow.Tiles -> Unit
                }
            }
        }
        if (shelves.any { ChartsSource.isChartShelf(it.key) }) item(key = "charts-credit") {
            Text(
                stringResource(R.string.music_charts_credit),
                color = Color.White.copy(alpha = 0.45f), fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
            )
        }
    }
}

@Composable
private fun AlbumRow(title: String, albums: List<MusicAlbum>, viewModel: MusicActions, round: Boolean = false) {
    Text(
        title,
        color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 10.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(albums, key = { it.id }) { album ->
            if (round) MixCard(album) { viewModel.openAlbum(album) }
            else AlbumCard(album, Modifier.width(144.dp)) { viewModel.openAlbum(album) }
        }
    }
}

/** A home row on its own page, opened from its tile. */
@Composable
private fun ShelfPageView(page: MusicPage.Shelf, bottomPadding: Dp, viewModel: MusicActions) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackRow(viewModel)
        AlbumGrid(page.albums, bottomPadding, viewModel, header = {
            Text(page.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        })
    }
}

@Composable
private fun AlbumGrid(albums: List<MusicAlbum>, bottomPadding: Dp, viewModel: MusicActions, header: (@Composable () -> Unit)? = null) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(albums, key = { it.id }) { album -> AlbumCard(album) { viewModel.openAlbum(album) } }
    }
}

@Composable
private fun SearchResultsView(
    state: MusicUiState,
    playback: MusicPlaybackState,
    accent: Color,
    bottomPadding: Dp,
    viewModel: MusicActions,
) {
    val results = state.results
    when {
        results == null -> LoadingBox()
        results.isEmpty && !state.searching -> MessageBox(stringResource(R.string.music_no_results, state.query.trim()))
        else -> {
            val order = remember(results, state.query) { MusicSearchRanking.order(state.query, results) }
            LazyColumn(Modifier.fillMaxSize().testTag("music-search-results"), contentPadding = PaddingValues(bottom = bottomPadding)) {
                order.forEachIndexed { position, section ->
                    when (section) {
                        // Artists that only come after songs are a short list, so songs stay near the top.
                        SearchSection.ARTISTS -> if (results.artists.isNotEmpty()) {
                            val artists = if (position == 0) results.artists else results.artists.take(5)
                            item(key = "artists-title") { SectionTitle(stringResource(R.string.music_tab_artists)) }
                            items(artists, key = { "artist-" + it.id }) { artist ->
                                ArtistRow(artist) { viewModel.openArtist(artist) }
                            }
                        }
                        SearchSection.ALBUMS -> if (results.albums.isNotEmpty()) {
                            item(key = "albums") { SearchAlbumRow(stringResource(R.string.music_tab_albums), results.albums, viewModel) }
                        }
                        SearchSection.PLAYLISTS -> if (results.playlists.isNotEmpty()) {
                            item(key = "playlists") { SearchAlbumRow(stringResource(R.string.music_playlists), results.playlists, viewModel) }
                        }
                        SearchSection.TRACKS -> if (results.tracks.isNotEmpty()) {
                            item(key = "tracks-title") { SectionTitle(stringResource(R.string.music_songs)) }
                            itemsIndexed(results.tracks, key = { _, track -> "track-" + track.id }) { index, track ->
                                TrackRow(
                                    track = track,
                                    playing = playback.current?.id == track.id,
                                    accent = accent,
                                    showCover = true,
                                    actions = trackActions(track, state.collections, viewModel),
                                ) { viewModel.play(results.tracks, index) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchAlbumRow(title: String, albums: List<MusicAlbum>, viewModel: MusicActions) {
    Column {
        SectionTitle(title)
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(albums, key = { it.id }) { album ->
                AlbumCard(album, Modifier.width(144.dp)) { viewModel.openAlbum(album) }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Album and artist pages

@Composable
private fun AlbumPageView(
    page: MusicPage.Album,
    collections: MusicCollections,
    playback: MusicPlaybackState,
    accent: Color,
    bottomPadding: Dp,
    viewModel: MusicActions,
) {
    val album = page.album
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            Box(Modifier.fillMaxWidth()) {
                BlurredCover(album.coverUrl, 48.dp, Modifier.fillMaxWidth().height(300.dp))
                Box(
                    Modifier.fillMaxWidth().height(300.dp)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black)))
                )
                Column(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(top = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BackRow(viewModel) {
                        PinButton(collections.isPinned(MusicPinType.ALBUM, album.id), accent) { viewModel.togglePin(MusicPin.of(album)) }
                        FavoriteButton(collections.isFavorite(album), accent) { viewModel.toggleFavorite(album) }
                        IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = { viewModel.showAddToPlaylist(page.tracks) }, enabled = page.tracks.isNotEmpty()) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.music_add_to_playlist), tint = Color.White)
                        }
                    }
                    Cover(album.coverUrl, Modifier.size(220.dp), shape = RoundedCornerShape(14.dp), icon = Icons.Default.Album)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        album.name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    Text(
                        album.artist, color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .tvFocusRing(RoundedCornerShape(6.dp))
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = album.artistId != null) { viewModel.openArtist(album.artistId, album.artist) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    val count = page.tracks.size.takeIf { it > 0 } ?: album.trackCount
                    val meta = listOfNotNull(
                        album.year?.toString(),
                        count?.let { pluralStringResource(R.plurals.music_track_count, it, it) },
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) Text(meta, color = Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                    Spacer(Modifier.height(16.dp))
                    PlayButtons(accent, enabled = page.tracks.isNotEmpty(),
                        onPlay = { viewModel.play(page.tracks) },
                        onShuffle = { viewModel.shuffle(page.tracks) })
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        when {
            page.loading -> item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
            page.error != null -> item { MessageBox(stringResource(R.string.music_load_failed) + "\n" + page.error) }
            else -> itemsIndexed(page.tracks, key = { _, track -> track.id }) { index, track ->
                TrackRow(
                    track = track,
                    playing = playback.current?.id == track.id,
                    accent = accent,
                    number = track.trackNumber ?: (index + 1),
                    showArtist = track.artist.isNotBlank() && track.artist != album.artist,
                    actions = trackActions(track, collections, viewModel),
                ) { viewModel.play(page.tracks, index) }
            }
        }
    }
}

@Composable
private fun ArtistPageView(page: MusicPage.Artist, collections: MusicCollections, accent: Color, bottomPadding: Dp, viewModel: MusicActions) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        BackRow(viewModel) {
            PinButton(collections.isPinned(MusicPinType.ARTIST, page.artist.id), accent) { viewModel.togglePin(MusicPin.of(page.artist)) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(page.artist.coverUrl, Modifier.size(72.dp), shape = CircleShape, icon = Icons.Default.Person)
            Spacer(Modifier.width(16.dp))
            Text(
                page.artist.name, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        when {
            page.loading -> LoadingBox()
            page.error != null -> MessageBox(stringResource(R.string.music_load_failed) + "\n" + page.error)
            else -> AlbumGrid(page.albums, bottomPadding, viewModel, header = {
                Box(Modifier.padding(vertical = 4.dp)) {
                    PlayButtons(accent, enabled = page.albums.isNotEmpty(),
                        onPlay = { viewModel.playAlbums(page.albums) },
                        onShuffle = { viewModel.playAlbums(page.albums, shuffle = true) })
                }
            })
        }
    }
}

@Composable
private fun BackRow(viewModel: MusicActions, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = { viewModel.back() }) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.music_back), tint = Color.White)
        }
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun FavoriteButton(favorite: Boolean, accent: Color, onClick: () -> Unit) {
    IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = onClick) {
        Icon(
            if (favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            stringResource(if (favorite) R.string.music_unlike else R.string.music_like),
            tint = if (favorite) accent else Color.White,
        )
    }
}

@Composable
private fun PlayButtons(accent: Color, enabled: Boolean, onPlay: () -> Unit, onShuffle: (() -> Unit)?) {
    // A page opens with the remote on Play, once there is something to play.
    val playFocus = rememberTvInitialFocus(enabled)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PillButton(stringResource(R.string.music_play), Icons.Default.PlayArrow, accent, filled = true, enabled = enabled,
            modifier = Modifier.focusRequester(playFocus), onClick = onPlay)
        if (onShuffle != null) {
            PillButton(stringResource(R.string.music_shuffle), Icons.Default.Shuffle, accent, filled = false, enabled = enabled, onClick = onShuffle)
        }
    }
}

@Composable
private fun PillButton(label: String, icon: ImageVector, accent: Color, filled: Boolean, enabled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val content = if (filled) contentOn(accent) else Color.White
    Row(
        modifier
            .tvFocusRing(RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .then(if (filled) Modifier.background(accent) else Modifier.border(1.dp, Color(0x4DEDEDED), RoundedCornerShape(24.dp)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = content, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, color = content, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

// ---------------------------------------------------------------------------------------------
// Rows and cards

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumCard(album: MusicAlbum, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Column(
        modifier.tvFocusRing(RoundedCornerShape(10.dp), lift = true).clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick, onLongClick = { menu = true }),
    ) {
        AlbumMenu(album, menu) { menu = false }
        Cover(album.coverUrl, Modifier.fillMaxWidth().aspectRatio(1f), shape = RoundedCornerShape(10.dp), icon = Icons.Default.Album)
        Text(
            album.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
        )
        Text(album.artist, color = Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArtistRow(artist: MusicArtist, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(artist.coverUrl, Modifier.size(52.dp), shape = CircleShape, icon = Icons.Default.Person)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(artist.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            artist.albumCount?.takeIf { it > 0 }?.let {
                Text("$it " + stringResource(R.string.music_tab_albums).lowercase(), color = Faint, fontSize = 12.sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRow(
    track: MusicTrack,
    playing: Boolean,
    accent: Color,
    number: Int? = null,
    showCover: Boolean = false,
    showArtist: Boolean = true,
    actions: List<MenuAction> = emptyList(),
    onClick: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val missing = !playing && MusicMatch.isMissing(LocalMissingSongs.current, track)
    // The ⋮ button sits beside the clickable part, not inside it, so a remote can move across to it.
    Row(
        Modifier.fillMaxWidth().padding(end = if (actions.isEmpty()) 0.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f)
                // As tall as when the ⋮ button (48dp) sat inside the row's padding.
                .heightIn(min = if (actions.isEmpty()) 0.dp else 68.dp)
                .tvFocusRing(RoundedCornerShape(10.dp))
                .combinedClickable(onClick = onClick, onLongClick = if (actions.isEmpty()) null else ({ menu = true }))
                .alpha(if (missing) 0.45f else 1f)
                .padding(start = 20.dp, end = if (actions.isEmpty()) 20.dp else 0.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showCover) {
                Cover(track.coverUrl, Modifier.size(46.dp), shape = RoundedCornerShape(6.dp), icon = Icons.Default.MusicNote)
                Spacer(Modifier.width(14.dp))
            } else if (number != null) {
                Box(Modifier.width(32.dp)) {
                    if (playing) Icon(Icons.Default.MusicNote, null, tint = accent, modifier = Modifier.size(18.dp))
                    else Text(number.toString(), color = Faint, fontSize = 14.sp)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, color = if (playing) accent else Color.White, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (missing || (showArtist && track.artist.isNotBlank())) {
                    Text(
                        if (missing) listOf(track.artist, stringResource(R.string.music_not_in_sources)).filter { it.isNotBlank() }.joinToString(" · ")
                        else if (showCover && track.album.isNotBlank()) "${track.artist} · ${track.album}" else track.artist,
                        color = Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (track.durationSec > 0) {
                Text(formatTime(track.durationSec * 1000L), color = Faint, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
            }
        }
        if (actions.isNotEmpty()) {
            Box {
                IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = { menu = true }) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.music_more), tint = Faint)
                }
                TrackMenu(actions, menu) { menu = false }
            }
        }
    }
}

@Composable
private fun TrackMenu(actions: List<MenuAction>, open: Boolean, onDismiss: () -> Unit) {
    DropdownMenu(expanded = open, onDismissRequest = onDismiss, containerColor = BackgroundElevated) {
        actions.forEach { action -> MenuItem(action.label, action.icon) { onDismiss(); action.onClick() } }
    }
}

@Composable
internal fun MenuItem(label: String, icon: ImageVector?, onClick: () -> Unit) {
    DropdownMenuItem(
        modifier = Modifier.tvFocusRing(RoundedCornerShape(4.dp)),
        text = { Text(label, color = Color.White) },
        leadingIcon = icon?.let { @Composable { Icon(it, null, tint = Muted) } },
        onClick = onClick,
    )
}

/** One entry in a song's ⋮ menu. */
private class MenuAction(val label: String, val icon: ImageVector? = null, val onClick: () -> Unit)

/** The menu every song gets: like or unlike, and add to a playlist. */
@Composable
private fun trackActions(track: MusicTrack, collections: MusicCollections, viewModel: MusicActions): List<MenuAction> {
    val liked = collections.isFavorite(track)
    return listOf(
        MenuAction(
            stringResource(if (liked) R.string.music_unlike else R.string.music_like),
            if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
        ) { viewModel.toggleFavorite(track) },
        MenuAction(stringResource(R.string.music_add_to_playlist), Icons.AutoMirrored.Filled.PlaylistAdd) {
            viewModel.showAddToPlaylist(listOf(track))
        },
        MenuAction(stringResource(R.string.music_play_next), Icons.AutoMirrored.Filled.PlaylistPlay) { viewModel.playNext(track) },
        MenuAction(stringResource(R.string.music_add_to_queue), Icons.AutoMirrored.Filled.QueueMusic) { viewModel.addToQueue(track) },
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
internal fun Cover(url: String?, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, icon: ImageVector, large: Boolean = false) {
    Box(modifier.clip(shape).background(Surface), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color(0x33EDEDED), modifier = Modifier.fillMaxSize(0.4f))
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            // Over the cover the lists already loaded, so there is something to see meanwhile.
            val sharp = if (large) MusicCovers.large(url) else null
            if (sharp != null && sharp != url) {
                AsyncImage(model = sharp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
internal fun LoadingBox(modifier: Modifier = Modifier.fillMaxSize()) {
    Box(modifier, contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun MessageBox(text: String, action: String? = null, accent: Color = Color.White, actionIcon: ImageVector = Icons.Default.Repeat, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            PillButton(action, actionIcon, accent, filled = true, enabled = true, onClick = onAction)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Player

@Composable
private fun MiniPlayer(
    track: MusicTrack,
    playback: MusicPlaybackState,
    accent: Color,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .tvFocusRing(RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .background(BackgroundElevated)
            .clickable(onClick = onOpen)
            .testTag("music-mini-player"),
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.coverUrl, Modifier.size(46.dp), shape = RoundedCornerShape(8.dp), icon = Icons.Default.MusicNote)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val note = playbackNote(playback, short = true)
                Text(
                    note ?: track.artist, color = if (playback.shownProblem != null) ProblemText else Faint, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = if (note != null) Modifier.testTag("music-playback-note") else Modifier,
                )
            }
            PlayPauseIcon(playback, Color.White, onToggle, size = 44.dp)
            IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = onNext) { Icon(Icons.Default.SkipNext, stringResource(R.string.music_next), tint = Color.White) }
            IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = MusicNowPlaying::close) {
                Icon(Icons.Default.Close, stringResource(R.string.music_stop_close), tint = Faint)
            }
        }
        val progress = if (playback.durationMs > 0) (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f) else 0f
        Box(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp).fillMaxWidth(progress)
                .height(2.dp).clip(RoundedCornerShape(1.dp)).background(accent)
        )
    }
}

/** Why the song stopped, or that it is still being prepared; null while it plays normally. */
@Composable
internal fun playbackNote(playback: MusicPlaybackState, short: Boolean): String? =
    // A closing mark keeps an English note's final "." or "…" at its end in a right-to-left layout.
    playbackNoteText(playback, short)?.let { "$it‎" }

@Composable
private fun playbackNoteText(playback: MusicPlaybackState, short: Boolean): String? {
    if (playback.skipping) return stringResource(if (short) R.string.music_skipping_short else R.string.music_skipping)
    playback.shownProblem?.let { problem ->
        return when (problem.kind) {
            MusicPlaybackProblem.Kind.ADDON_TIMEOUT -> stringResource(R.string.music_error_addon_timeout)
            MusicPlaybackProblem.Kind.ADDON_ERROR -> problem.code?.let { stringResource(R.string.music_error_addon_code, it) }
                ?: stringResource(R.string.music_error_addon)
            MusicPlaybackProblem.Kind.STREAM_ERROR -> stringResource(R.string.music_error_stream)
            MusicPlaybackProblem.Kind.NO_CONNECTION -> stringResource(R.string.music_error_offline)
            MusicPlaybackProblem.Kind.NOT_IN_SOURCES -> if (short) stringResource(R.string.music_not_in_sources) else {
                val missing = LocalMissingSongs.current
                // The player tried the songs after it too before it gave up.
                if (playback.queue.count { MusicMatch.isMissing(missing, it) } > 1) stringResource(R.string.music_error_list_not_found)
                else stringResource(R.string.music_error_not_found, problem.detail.orEmpty())
            }
            MusicPlaybackProblem.Kind.FORMAT -> stringResource(R.string.music_error_format)
            MusicPlaybackProblem.Kind.OTHER -> stringResource(R.string.music_error_other)
        }
    }
    return when (playback.loadingWait) {
        MusicPlaybackState.LoadingWait.NONE -> null
        MusicPlaybackState.LoadingWait.PREPARING -> stringResource(R.string.music_preparing)
        MusicPlaybackState.LoadingWait.SLOW -> stringResource(if (short) R.string.music_preparing else R.string.music_preparing_slow)
    }
}

@Composable
private fun PlayPauseIcon(playback: MusicPlaybackState, tint: Color, onClick: () -> Unit, size: Dp, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(size).tvFocusRing(CircleShape)) {
        if (playback.isPreparing) {
            CircularProgressIndicator(color = tint, strokeWidth = 2.dp, modifier = Modifier.size(size * 0.45f))
        } else {
            Icon(
                if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                stringResource(if (playback.isPlaying) R.string.music_pause else R.string.music_play),
                tint = tint,
                modifier = Modifier.size(size * 0.6f),
            )
        }
    }
}

@Composable
private fun FullPlayer(
    track: MusicTrack,
    playback: MusicPlaybackState,
    state: MusicUiState,
    appAccent: Color,
    viewModel: MusicActions,
) {
    val collections = state.collections
    // The player takes its colours from the cover: a dark tint behind, a bright one for the controls.
    val coverColors = rememberCoverColors(track.coverUrl)
    val accent = coverColors?.accent ?: appAccent
    val tint = coverColors?.background ?: Color.Black
    var panel by rememberSaveable { mutableStateOf(PlayerPanel.COVER) }
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var sleepDialog by remember { mutableStateOf(false) }
    LaunchedEffect(panel, track.id) { if (panel == PlayerPanel.LYRICS) viewModel.loadLyrics(track) }
    BackHandler(enabled = queueOpen || panel == PlayerPanel.LYRICS) {
        if (queueOpen) queueOpen = false else panel = PlayerPanel.COVER
    }
    val playFocus = rememberTvInitialFocus()

    // Pulling the player down closes it, as the arrow at the top does.
    val pulled = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val closeAt = with(LocalDensity.current) { 140.dp.toPx() }
    val pull = rememberDraggableState { delta -> scope.launch { pulled.snapTo((pulled.value + delta).coerceAtLeast(0f)) } }

    Box(
        Modifier.fillMaxSize().graphicsLayer { translationY = pulled.value }.background(Color.Black).clickable(enabled = false) {}
            .draggable(pull, Orientation.Vertical, enabled = panel == PlayerPanel.COVER && !queueOpen, onDragStopped = { velocity ->
                if (pulled.value > closeAt || (velocity > 2_000f && pulled.value > closeAt / 4)) viewModel.setPlayerOpen(false)
                else pulled.animateTo(0f)
            })
            .testTag("music-player"),
    ) {
        BlurredCover(track.coverUrl, 80.dp, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(tint.copy(alpha = 0.6f), tint.copy(alpha = 0.85f), Color.Black))
            )
        )
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = { viewModel.setPlayerOpen(false) }) {
                    Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.music_close_player), tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Text(
                    track.album, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = { viewModel.showAddToPlaylist(listOf(track)) }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, stringResource(R.string.music_add_to_playlist), tint = Color.White)
                }
                // Stops the song for good: the player, the mini player and the notification all go.
                IconButton(
                    modifier = Modifier.tvFocusRing(CircleShape),
                    onClick = {
                        viewModel.setPlayerOpen(false)
                        MusicNowPlaying.close()
                    },
                ) {
                    Icon(Icons.Default.Close, stringResource(R.string.music_stop_close), tint = Color.White)
                }
            }
            val lyrics = state.lyrics?.takeIf { it.trackId == track.id }
            val extras: @Composable () -> Unit = {
                PlayerExtrasRow(
                    panel = panel,
                    playback = playback,
                    accent = accent,
                    onLyrics = { panel = if (panel == PlayerPanel.LYRICS) PlayerPanel.COVER else PlayerPanel.LYRICS },
                    onSleep = { sleepDialog = true },
                    onQueue = { queueOpen = true },
                )
            }
            val lyricsPanel: @Composable (Modifier) -> Unit = { modifier ->
                LyricsPanel(lyrics = lyrics, positionMs = playback.positionMs, accent = accent, onSeek = viewModel::seekTo, modifier = modifier)
            }
            val cover: @Composable (Modifier) -> Unit = { modifier ->
                Cover(
                    track.coverUrl, modifier.clickable { panel = PlayerPanel.LYRICS },
                    shape = RoundedCornerShape(18.dp), icon = Icons.Default.MusicNote, large = true,
                )
            }
            // A phone on its side has no height for the cover above the controls, so they go beside it.
            if (LocalConfiguration.current.run { screenWidthDp > screenHeightDp && screenHeightDp < 520 }) {
                Row(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(0.8f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        if (panel == PlayerPanel.LYRICS) lyricsPanel(Modifier.fillMaxSize())
                        else cover(Modifier.fillMaxHeight().aspectRatio(1f, matchHeightConstraintsFirst = true))
                    }
                    PlayerControls(track, playback, collections, accent, viewModel, playFocus,
                        Modifier.weight(1f).verticalScroll(rememberScrollState()), extras)
                }
                return@Column
            }
            if (panel == PlayerPanel.LYRICS) lyricsPanel(Modifier.weight(1f).widthIn(max = 560.dp).fillMaxWidth())
            else {
                Spacer(Modifier.weight(0.6f))
                cover(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f))
                Spacer(Modifier.weight(0.5f))
            }
            PlayerControls(track, playback, collections, accent, viewModel, playFocus, Modifier.widthIn(max = 520.dp).fillMaxWidth(), extras)
            Spacer(Modifier.weight(if (panel == PlayerPanel.LYRICS) 0.05f else 0.4f))
        }

        AnimatedVisibility(visible = queueOpen, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            QueueOverlay(playback, background = Color(0xFF0B0B0B), accent = accent, viewModel = viewModel) { queueOpen = false }
        }
        if (sleepDialog) SleepTimerDialog(playback, accent, viewModel) { sleepDialog = false }
    }
}

/** The song's title and state, the seek bar, the playback buttons and [extras] below them. */
@Composable
private fun PlayerControls(
    track: MusicTrack,
    playback: MusicPlaybackState,
    collections: MusicCollections,
    accent: Color,
    viewModel: MusicActions,
    playFocus: FocusRequester,
    modifier: Modifier,
    extras: @Composable () -> Unit,
) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    track.artist, color = Muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            FavoriteButton(collections.isFavorite(track), accent) { viewModel.toggleFavorite(track) }
        }
        playbackNote(playback, short = false)?.let { note ->
            Text(
                note, color = if (playback.shownProblem != null) ProblemText else Muted, fontSize = 14.sp,
                modifier = Modifier.padding(top = 10.dp).testTag("music-playback-note"),
            )
        }
        Spacer(Modifier.height(18.dp))

        var dragging by remember { mutableStateOf(false) }
        var dragValue by remember { mutableFloatStateOf(0f) }
        val duration = playback.durationMs.coerceAtLeast(1L)
        val value = if (dragging) dragValue else (playback.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        Slider(
            value = value,
            onValueChange = { dragging = true; dragValue = it },
            onValueChangeFinished = {
                viewModel.seekTo((dragValue * duration).toLong())
                dragging = false
            },
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0x33EDEDED),
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatTime((value * duration).toLong()), color = Faint, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(formatTime(playback.durationMs), color = Faint, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = viewModel::toggleShuffle) {
                Icon(Icons.Default.Shuffle, stringResource(R.string.music_shuffle), tint = if (playback.shuffle) accent else Muted)
            }
            IconButton(onClick = viewModel::previous, modifier = Modifier.size(56.dp).tvFocusRing(CircleShape)) {
                Icon(Icons.Default.SkipPrevious, stringResource(R.string.music_previous), tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center,
            ) {
                PlayPauseIcon(playback, contentOn(accent), viewModel::togglePlay, size = 72.dp, modifier = Modifier.focusRequester(playFocus))
            }
            IconButton(onClick = viewModel::next, modifier = Modifier.size(56.dp).tvFocusRing(CircleShape)) {
                Icon(Icons.Default.SkipNext, stringResource(R.string.music_next), tint = Color.White, modifier = Modifier.size(36.dp))
            }
            IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = viewModel::cycleRepeat) {
                Icon(
                    if (playback.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    stringResource(R.string.music_repeat),
                    tint = if (playback.repeatMode != Player.REPEAT_MODE_OFF) accent else Muted,
                )
            }
        }
        extras()
    }
}

/** Black text on a light accent (the default white), white text on a dark one. */
internal fun contentOn(color: Color): Color =
    if (color.red * 0.299f + color.green * 0.587f + color.blue * 0.114f > 0.6f) Color.Black else Color.White

internal fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

// ---------------------------------------------------------------------------------------------
// My music: liked songs, favourite albums and the user's own playlists

@Composable
private fun MyMusicView(state: MusicUiState, accent: Color, bottomPadding: Dp, viewModel: MusicActions) {
    val collections = state.collections
    var creating by remember { mutableStateOf(false) }
    var explainingImport by remember { mutableStateOf(false) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        viewModel.importSpotify(uris)
    }
    LazyColumn(Modifier.fillMaxSize().testTag("music-mine"), contentPadding = PaddingValues(top = 8.dp, bottom = bottomPadding)) {
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PillButton(stringResource(R.string.music_new_playlist), Icons.Default.Add, accent, filled = false, enabled = true) { creating = true }
                PillButton(
                    stringResource(R.string.music_import_spotify), Icons.Default.FileUpload, accent,
                    filled = false, enabled = state.importProgress == null,
                ) { explainingImport = true }
            }
        }
        state.importProgress?.let { (done, total) ->
            item(key = "import-progress") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = accent, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (total == 0) stringResource(R.string.music_import_reading)
                        else stringResource(R.string.music_import_progress, done, total),
                        color = Muted, fontSize = 14.sp,
                    )
                }
            }
        }
        state.importResult?.let { result ->
            item(key = "import-result") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Surface).padding(start = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            result.error == "no_playlists" -> stringResource(R.string.music_import_nothing)
                            result.error != null -> stringResource(R.string.music_import_failed, result.error)
                            else -> pluralStringResource(R.plurals.music_import_done, result.playlists, result.playlists, result.found, result.total)
                        },
                        color = Color.White, fontSize = 14.sp, lineHeight = 19.sp, modifier = Modifier.weight(1f),
                    )
                    IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = viewModel::dismissImportResult) {
                        Icon(Icons.Default.Close, stringResource(R.string.music_cancel), tint = Faint)
                    }
                }
            }
        }
        item(key = "liked") {
            CollectionRow(
                title = stringResource(R.string.music_liked_songs),
                subtitle = pluralStringResource(R.plurals.music_track_count, collections.favoriteTracks.size, collections.favoriteTracks.size),
                coverUrl = null,
                icon = Icons.Default.Favorite,
                iconTint = accent,
            ) { viewModel.openPlaylist(MusicPage.LIKED) }
        }
        if (collections.playlists.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.music_your_playlists)) }
            items(collections.playlists, key = { "pl-" + it.id }) { playlist ->
                CollectionRow(
                    title = playlist.name,
                    subtitle = pluralStringResource(R.plurals.music_track_count, playlist.tracks.size, playlist.tracks.size),
                    coverUrl = playlist.tracks.firstNotNullOfOrNull { it.coverUrl },
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                ) { viewModel.openPlaylist(playlist.id) }
            }
        }
        if (collections.favoriteAlbums.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.music_favorite_albums)) }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(collections.favoriteAlbums, key = { "fa-" + it.id }) { album ->
                        AlbumCard(album, Modifier.width(144.dp)) { viewModel.openAlbum(album) }
                    }
                }
            }
        }
        if (collections.isEmpty) item { MessageBox(stringResource(R.string.music_mine_empty)) }
    }
    if (creating) {
        NameDialog(
            title = stringResource(R.string.music_new_playlist),
            initial = "",
            confirm = stringResource(R.string.music_create),
            onConfirm = { creating = false; viewModel.createPlaylist(it) },
            onDismiss = { creating = false },
        )
    }
    if (explainingImport) {
        AlertDialog(
            onDismissRequest = { explainingImport = false },
            modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
            containerColor = BackgroundElevated,
            title = { Text(stringResource(R.string.music_import_spotify), color = Color.White) },
            text = {
                Text(stringResource(R.string.music_import_explain), color = Muted, fontSize = 14.sp, lineHeight = 20.sp)
            },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusRing(RoundedCornerShape(20.dp)), onClick = {
                    explainingImport = false
                    pickFiles.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/json", "application/zip", "application/octet-stream"))
                }) { Text(stringResource(R.string.music_import_choose), color = accent) }
            },
            dismissButton = {
                TextButton(modifier = Modifier.tvFocusRing(RoundedCornerShape(20.dp)), onClick = { explainingImport = false }) { Text(stringResource(R.string.music_cancel), color = Muted) }
            },
        )
    }
}

@Composable
private fun CollectionRow(
    title: String,
    subtitle: String,
    coverUrl: String?,
    icon: ImageVector,
    iconTint: Color? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconTint != null) {
            Box(
                Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                    .background(Brush.linearGradient(listOf(iconTint.copy(alpha = 0.55f), Surface))),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp)) }
        } else {
            Cover(coverUrl, Modifier.size(56.dp), shape = RoundedCornerShape(8.dp), icon = icon)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Faint, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun PlaylistPageView(
    page: MusicPage.Playlist,
    collections: MusicCollections,
    playback: MusicPlaybackState,
    accent: Color,
    bottomPadding: Dp,
    viewModel: MusicActions,
) {
    val liked = page.id == MusicPage.LIKED
    val playlist: MusicPlaylist? = if (liked) null else collections.playlist(page.id)
    if (!liked && playlist == null) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            BackRow(viewModel)
            MessageBox(stringResource(R.string.music_playlist_gone))
        }
        return
    }
    val name = playlist?.name ?: stringResource(R.string.music_liked_songs)
    val tracks = playlist?.tracks ?: collections.favoriteTracks
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }

    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = bottomPadding)) {
        item {
            BackRow(viewModel) {
                PinButton(collections.isPinned(MusicPinType.PLAYLIST, page.id), accent) {
                    viewModel.togglePin(playlist?.let { MusicPin.of(it) } ?: MusicPin(MusicPinType.PLAYLIST, page.id, name))
                }
                if (playlist != null) {
                    var menu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(modifier = Modifier.tvFocusRing(CircleShape), onClick = { menu = true }) {
                            Icon(Icons.Default.MoreVert, stringResource(R.string.music_more), tint = Color.White)
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, containerColor = BackgroundElevated) {
                            DropdownMenuItem(
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(4.dp)),
                                text = { Text(stringResource(R.string.music_rename), color = Color.White) },
                                onClick = { menu = false; renaming = true },
                            )
                            DropdownMenuItem(
                                modifier = Modifier.tvFocusRing(RoundedCornerShape(4.dp)),
                                text = { Text(stringResource(R.string.music_delete_playlist), color = Color.White) },
                                onClick = { menu = false; deleting = true },
                            )
                        }
                    }
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (liked) {
                    Box(
                        Modifier.size(180.dp).clip(RoundedCornerShape(14.dp))
                            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.6f), Surface))),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Default.Favorite, null, tint = Color.White, modifier = Modifier.size(64.dp)) }
                } else {
                    Cover(
                        tracks.firstNotNullOfOrNull { it.coverUrl }, Modifier.size(180.dp),
                        shape = RoundedCornerShape(14.dp), icon = Icons.AutoMirrored.Filled.QueueMusic,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    name, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp),
                )
                Text(
                    pluralStringResource(R.plurals.music_track_count, tracks.size, tracks.size),
                    color = Faint, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(Modifier.height(16.dp))
                PlayButtons(accent, enabled = tracks.isNotEmpty(),
                    onPlay = { viewModel.play(tracks) },
                    onShuffle = { viewModel.shuffle(tracks) })
                Spacer(Modifier.height(8.dp))
            }
        }
        if (tracks.isEmpty()) {
            item { MessageBox(stringResource(if (liked) R.string.music_liked_empty else R.string.music_playlist_empty)) }
        }
        itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
            val actions = buildList {
                if (playlist != null) {
                    addAll(trackActions(track, collections, viewModel))
                    if (index > 0) add(MenuAction(stringResource(R.string.music_move_up)) { viewModel.movePlaylistTrack(playlist.id, index, index - 1) })
                    if (index < tracks.lastIndex) add(MenuAction(stringResource(R.string.music_move_down)) { viewModel.movePlaylistTrack(playlist.id, index, index + 1) })
                    add(MenuAction(stringResource(R.string.music_remove_from_playlist), Icons.Default.Close) { viewModel.removeFromPlaylist(playlist.id, index) })
                } else {
                    addAll(trackActions(track, collections, viewModel))
                }
            }
            TrackRow(
                track = track,
                playing = playback.current?.id == track.id,
                accent = accent,
                showCover = true,
                actions = actions,
            ) { viewModel.play(tracks, index) }
        }
    }

    if (renaming && playlist != null) {
        NameDialog(
            title = stringResource(R.string.music_rename),
            initial = playlist.name,
            confirm = stringResource(R.string.music_save),
            onConfirm = { renaming = false; viewModel.renamePlaylist(playlist.id, it) },
            onDismiss = { renaming = false },
        )
    }
    if (deleting && playlist != null) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
            containerColor = BackgroundElevated,
            title = { Text(stringResource(R.string.music_delete_playlist), color = Color.White) },
            text = { Text(stringResource(R.string.music_delete_playlist_confirm, playlist.name), color = Muted) },
            confirmButton = {
                TextButton(modifier = Modifier.tvFocusRing(RoundedCornerShape(20.dp)), onClick = { deleting = false; viewModel.deletePlaylist(playlist.id) }) {
                    Text(stringResource(R.string.music_delete), color = accent)
                }
            },
            dismissButton = {
                TextButton(modifier = Modifier.tvFocusRing(RoundedCornerShape(20.dp)), onClick = { deleting = false }) { Text(stringResource(R.string.music_cancel), color = Color.White) }
            },
        )
    }
}

/** Picks the playlist to add songs to, or makes a new one with them. */
@Composable
private fun AddToPlaylistDialog(tracks: List<MusicTrack>, collections: MusicCollections, viewModel: MusicActions) {
    var creating by remember { mutableStateOf(collections.playlists.isEmpty()) }
    if (creating) {
        NameDialog(
            title = stringResource(R.string.music_new_playlist),
            initial = "",
            confirm = stringResource(R.string.music_create),
            onConfirm = { viewModel.createPlaylist(it, tracks) },
            onDismiss = { viewModel.showAddToPlaylist(null) },
        )
        return
    }
    AlertDialog(
        onDismissRequest = { viewModel.showAddToPlaylist(null) },
        modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
        containerColor = BackgroundElevated,
        title = { Text(stringResource(R.string.music_add_to_playlist), color = Color.White) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).clickable { creating = true }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Add, null, tint = Color.White)
                    Spacer(Modifier.width(12.dp))
                    Text(stringResource(R.string.music_new_playlist), color = Color.White, fontSize = 16.sp)
                }
                collections.playlists.forEach { playlist ->
                    Row(
                        Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp))
                            .clickable { viewModel.addToPlaylist(playlist.id, tracks) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = Muted)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, color = Color.White, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                pluralStringResource(R.plurals.music_track_count, playlist.tracks.size, playlist.tracks.size),
                                color = Faint, fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(modifier = Modifier.tvFocusRing(RoundedCornerShape(20.dp)), onClick = { viewModel.showAddToPlaylist(null) }) { Text(stringResource(R.string.music_cancel), color = Color.White) }
        },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = com.arflix.tv.ui.theme.motionEnterModifier(),
        containerColor = BackgroundElevated,
        title = { Text(title, color = Color.White) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.music_playlist_name), color = Faint) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onConfirm(name) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = Color.White, unfocusedBorderColor = Color(0x4DEDEDED), cursorColor = Color.White,
                ),
                modifier = Modifier.testTag("music-playlist-name"),
            )
        },
        confirmButton = {
            TextButton(modifier = Modifier.tvFocusRing(RoundedCornerShape(20.dp)), onClick = { onConfirm(name) }, enabled = name.isNotBlank()) {
                Text(confirm, color = if (name.isNotBlank()) Color.White else Faint)
            }
        },
        dismissButton = { TextButton(modifier = Modifier.tvFocusRing(RoundedCornerShape(20.dp)), onClick = onDismiss) { Text(stringResource(R.string.music_cancel), color = Muted) } },
    )
}

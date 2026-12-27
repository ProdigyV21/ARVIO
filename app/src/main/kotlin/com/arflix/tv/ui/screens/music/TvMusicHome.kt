package com.arflix.tv.ui.screens.music

import android.content.Context
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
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
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.music.ChartsSource
import com.arflix.tv.music.MusicAlbum
import com.arflix.tv.music.MusicArtist
import com.arflix.tv.music.MusicCollections
import com.arflix.tv.music.MusicHome
import com.arflix.tv.music.MusicHomeRow
import com.arflix.tv.music.MusicMatch
import com.arflix.tv.music.MusicPin
import com.arflix.tv.music.MusicPinType
import com.arflix.tv.music.MusicTrack
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.isLightMode
import com.arflix.tv.ui.theme.titleColorsEnabled
import kotlinx.coroutines.delay
import kotlin.math.abs

/*
 * The Music start page on Android TV, built like the video Home: what the remote is on shows large
 * at the top, and the rows move under it.
 */

/** Opens the menu a long press on OK asks for: a title and what can be done with it. */
internal val LocalTvMenu = staticCompositionLocalOf<(String?, List<TvChoice>) -> Unit> { { _, _ -> } }

/** What the top of the page shows. */
internal data class TvHeroItem(val label: String, val title: String, val subtitle: String, val coverUrl: String?)

private val HeroHeight = 150.dp
private val WelcomeHeight = 212.dp
/**
 * From just inside the top of a row to its cards. The row has 12 dp of space above its title; 11 of those
 * may scroll away, so that the card growing under the remote never leaves a strip of the row above.
 */
private val RowTitleHeight = 37.dp
/** The lowest row there is, the genre tiles with their title. */
private val LastRowHeight = 149.dp

/** Puts the row the remote is on right under the hero, its title included. */
@OptIn(ExperimentalFoundationApi::class)
internal class RowUnderHero(private val titlePx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val distance = offset - titlePx
        val visible = offset >= 0f && offset + size <= containerSize
        return if (visible && abs(distance) < 12f) 0f else distance
    }
}

/** The cover of [item] at the top right, fading into its own colour. */
@Composable
internal fun TvHeroBackdrop(item: TvHeroItem?) {
    // While the remote runs along a row the picture waits, so only the card it stops on loads.
    var shown by remember { mutableStateOf(item) }
    LaunchedEffect(item) {
        if (shown != null) delay(180)
        shown = item
    }
    val still = isLightMode()
    val colors = if (titleColorsEnabled()) rememberCoverColors(shown?.coverUrl) else null
    val tint by animateColorAsState(colors?.background ?: Color.Black, tween(if (still) 0 else 500), label = "tv-hero-tint")
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black, 0.12f to tint, 0.8f to Color.Black))) {
        Crossfade(
            targetState = shown,
            animationSpec = tween(if (still) 0 else 450),
            label = "tv-hero-cover",
            modifier = Modifier.align(Alignment.TopEnd).width(430.dp).height(330.dp),
        ) { item ->
            val url = item?.coverUrl
            var failed by remember(url) { mutableStateOf(false) }
            var loaded by remember(url) { mutableStateOf(false) }
            if (item != null && !loaded) {
                // Until the picture is there, or without one, a soft glow keeps the corner from being an empty black hole.
                val glow = tileColor(Math.floorMod(item.title.hashCode(), 10))
                Box(Modifier.fillMaxSize().drawWithContent {
                    drawRect(Brush.radialGradient(listOf(glow.copy(alpha = 0.7f), Color.Transparent), center = Offset(size.width * (if (rtl) 0.35f else 0.65f), size.height * 0.4f), radius = size.height * 0.6f))
                })
            }
            if (url != null && !failed) AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop, onSuccess = { loaded = true }, onError = { failed = true },
                modifier = Modifier.fillMaxSize()
                    .graphicsLayer(alpha = 0.8f, compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        val across = arrayOf(0.2f to Color.Transparent, 0.75f to Color.Black, 1f to Color.Black)
                        drawRect(
                            if (rtl) Brush.horizontalGradient(*across, startX = size.width, endX = 0f) else Brush.horizontalGradient(*across),
                            blendMode = BlendMode.DstIn,
                        )
                        drawRect(
                            Brush.verticalGradient(0.06f to Color.Transparent, 0.34f to Color.Black, 0.5f to Color.Black, 1f to Color.Transparent),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }
    }
}

@Composable
private fun TvHeroText(item: TvHeroItem?) {
    Column(
        Modifier.fillMaxWidth().height(HeroHeight).padding(horizontal = TvGutter).padding(bottom = 10.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        if (item == null) return@Column
        if (item.label.isNotBlank()) {
            Text(item.label, color = Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            item.title, color = Color.White, fontSize = 34.sp, lineHeight = 39.sp, fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 540.dp).padding(top = 2.dp).testTag("tv-music-hero-title"),
        )
        if (item.subtitle.isNotBlank()) {
            Text(item.subtitle, color = Muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 540.dp).padding(top = 2.dp))
        }
    }
}

/** Instead of the hero while there is no source: what Music needs, and the quickest way to it. */
@Composable
private fun TvWelcome(state: MusicUiState, accent: Color, viewModel: MusicActions, onAddSource: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().height(WelcomeHeight).padding(horizontal = TvGutter).padding(bottom = 14.dp).testTag("tv-music-welcome"),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(
            stringResource(R.string.music_connect_title), color = Color.White, fontSize = 32.sp, lineHeight = 37.sp,
            fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold,
        )
        Text(
            stringResource(R.string.music_start_body), color = Muted, fontSize = 16.sp, lineHeight = 22.sp,
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 540.dp).padding(top = 6.dp, bottom = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TvPillButton(stringResource(R.string.music_start_free), Icons.Default.PlayArrow, accent, filled = true, enabled = !state.addingAddon,
                tag = "tv-music-start-free") { viewModel.startWithFreeMusic() }
            TvPillButton(stringResource(R.string.music_own_source), Icons.Default.LibraryMusic, accent, filled = false, enabled = true,
                tag = "tv-music-own-source", onClick = onAddSource)
            if (state.addingAddon) CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            else state.addonError?.let { error ->
                Text(stringResource(R.string.music_addon_failed, error), color = ProblemText, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TvHome(
    state: MusicUiState,
    accent: Color,
    viewModel: MusicActions,
    cardFocus: MutableMap<String, FocusRequester>,
    hero: TvHeroItem?,
    onHero: (TvHeroItem) -> Unit,
    onAddSource: () -> Unit,
    open: (String, () -> Unit) -> Unit,
) {
    val shelves = state.shelves
    val menu = LocalTvMenu.current
    val context = LocalContext.current
    val rows = remember(shelves, state.collections, state.taste, state.topSongs, state.chartsPlayable) {
        MusicHome.rows(shelves, state.collections, state.taste, state.topSongs, state.chartsPlayable)
    }
    val rowSpec = LocalBringIntoViewSpec.current
    val titlePx = with(LocalDensity.current) { RowTitleHeight.toPx() }
    val pageSpec = remember(titlePx) { RowUnderHero(titlePx) }
    Column(Modifier.fillMaxSize()) {
        if (state.hasSources) TvHeroText(hero) else TvWelcome(state, accent, viewModel, onAddSource)
        when {
            state.loading && shelves.isEmpty() -> LoadingBox()
            state.error != null && shelves.isEmpty() && state.collections.isEmpty -> TvMessage(
                text = stringResource(R.string.music_load_failed) + "\n" + state.error,
                action = stringResource(R.string.music_retry),
                accent = accent,
                onAction = viewModel::refresh,
            )
            shelves.isEmpty() && state.collections.isEmpty -> TvMessage(stringResource(R.string.music_nothing_here))
            else -> CompositionLocalProvider(LocalBringIntoViewSpec provides pageSpec) {
                // Room under the last row, so that it too can move up until it is whole under the hero.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize().testTag("tv-music-home"), contentPadding = PaddingValues(bottom = (maxHeight - LastRowHeight).coerceAtLeast(64.dp))) {
                    items(rows, key = { it.key }, contentType = { it::class }) { row ->
                        // Along a row the lists scroll the way they do everywhere else.
                        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
                            when (row) {
                                MusicHomeRow.SpeedDial -> TvSpeedDial(state.collections, accent, viewModel, cardFocus, open)
                                is MusicHomeRow.TopSongs -> TvTopSongs(row, state, viewModel, cardFocus, onHero)
                                is MusicHomeRow.Recent -> {
                                    val title = stringResource(R.string.music_jump_back_in)
                                    TvRowTitle(title)
                                    TvCardRow {
                                        itemsIndexed(row.tracks, key = { _, t -> "recent-" + t.id }) { index, track ->
                                            TvCoverCard(
                                                title = track.title, subtitle = track.artist, coverUrl = track.coverUrl, icon = Icons.Default.MusicNote,
                                                focusKey = "recent/" + track.id, cardFocus = cardFocus, width = 140.dp,
                                                onFocused = { onHero(TvHeroItem(title, track.title, track.artist, track.coverUrl)) },
                                                onLongClick = { menu(track.title, trackChoices(context, track, state.collections, viewModel, emptyList())) },
                                            ) { viewModel.play(row.tracks, index) }
                                        }
                                    }
                                }
                                is MusicHomeRow.Favorites -> {
                                    val title = stringResource(R.string.music_shelf_favorites)
                                    TvAlbumRow(title, "fav", row.albums, state.collections, viewModel, cardFocus, onFocusAlbum = { onHero(heroOf(title, it)) }, open = open)
                                }
                                is MusicHomeRow.Covers -> {
                                    val title = shelfTitle(row.shelf)
                                    TvAlbumRow(title, row.shelf.key, row.shelf.albums, state.collections, viewModel, cardFocus, round = row.round,
                                        onFocusAlbum = { onHero(heroOf(title, it)) }, open = open)
                                }
                                is MusicHomeRow.Tiles -> {
                                    val label = stringResource(R.string.music_genres)
                                    TvRowTitle(label)
                                    TvCardRow {
                                        itemsIndexed(row.shelves, key = { _, s -> s.key }) { index, shelf ->
                                            val title = shelfTitle(shelf)
                                            TvGenreTile(title, shelf.albums.firstOrNull()?.coverUrl, index, "tile/" + shelf.key, cardFocus,
                                                onFocused = { onHero(TvHeroItem(label, title, "", shelf.albums.firstOrNull()?.coverUrl)) },
                                            ) { open("tile/" + shelf.key) { viewModel.openShelf(shelf.key, title, shelf.albums) } }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (shelves.any { ChartsSource.isChartShelf(it.key) }) item(key = "charts-credit") {
                        Text(
                            stringResource(R.string.music_charts_credit),
                            color = Color.White.copy(alpha = 0.45f), fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = TvGutter, vertical = 20.dp),
                        )
                    }
                }
                }
            }
        }
    }
}

internal fun heroOf(label: String, album: MusicAlbum) = TvHeroItem(label, album.name, album.artist, album.coverUrl)

@Composable
internal fun TvCardRow(content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    // Room below for the card that grows a little; the title's own padding leaves it at the top.
    LazyRow(contentPadding = PaddingValues(start = TvGutter, end = TvGutter, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), content = content)
}

/** The chart's first songs, each beside its place in it. */
@Composable
private fun TvTopSongs(
    row: MusicHomeRow.TopSongs,
    state: MusicUiState,
    viewModel: MusicActions,
    cardFocus: MutableMap<String, FocusRequester>,
    onHero: (TvHeroItem) -> Unit,
) {
    val menu = LocalTvMenu.current
    val context = LocalContext.current
    val away = stringResource(R.string.music_not_in_sources)
    TvRowTitle(row.title)
    TvCardRow {
        itemsIndexed(row.tracks, key = { _, t -> "top-" + t.id }) { index, track ->
            val missing = MusicMatch.isMissing(state.missingSongs, track)
            Box(Modifier.width(if (index < 9) 190.dp else 222.dp)) {
                Text(
                    "${index + 1}", color = Color.White.copy(alpha = if (missing) 0.12f else 0.28f), fontSize = 92.sp, lineHeight = 92.sp,
                    fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold, letterSpacing = (-6).sp, maxLines = 1,
                    modifier = Modifier.offset(y = 30.dp),
                )
                Box(Modifier.align(Alignment.TopEnd).width(136.dp).alpha(if (missing) 0.45f else 1f)) {
                    TvCoverCard(
                        title = track.title, subtitle = if (missing) away else track.artist, coverUrl = track.coverUrl, icon = Icons.Default.MusicNote,
                        focusKey = "top/" + track.id, cardFocus = cardFocus,
                        onFocused = { onHero(TvHeroItem(row.title, track.title, track.artist, track.coverUrl)) },
                        onLongClick = { menu(track.title, trackChoices(context, track, state.collections, viewModel, emptyList())) },
                    ) { viewModel.play(row.tracks, index) }
                }
            }
        }
    }
}

private val TileColors = listOf(
    0xFF7A2E4D, 0xFF24557A, 0xFF5B3A8C, 0xFF1F6B5C, 0xFF8A4A1F, 0xFF37458F, 0xFF7B3636, 0xFF2F6B35, 0xFF6B2F7D, 0xFF5E5A22,
).map { Color(it) }

/** The colour of the genre tile at [index]; neighbours never share one. */
internal fun tileColor(index: Int): Color = TileColors[index % TileColors.size]

/** A genre or mood as one tile, with a corner of its first cover. */
@Composable
private fun TvGenreTile(
    title: String,
    coverUrl: String?,
    index: Int,
    focusKey: String,
    cardFocus: MutableMap<String, FocusRequester>,
    width: Dp? = 214.dp,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
) {
    TvFocusBox(
        shape = RoundedCornerShape(12.dp),
        modifier = (if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).height(112.dp),
        focusKey = focusKey, cardFocus = cardFocus,
        onFocus = { if (it) onFocused() },
        onClick = onClick,
    ) { GenreTileContent(title, coverUrl, index, titleSize = 18) }
}

/** The face of a genre tile, shared with the phone. */
@Composable
internal fun GenreTileContent(title: String, coverUrl: String?, index: Int, titleSize: Int) {
    val color = tileColor(index)
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(color, color.copy(red = color.red * 0.6f, green = color.green * 0.6f, blue = color.blue * 0.6f))))) {
        if (coverUrl != null) Cover(
            coverUrl,
            Modifier.align(Alignment.BottomEnd).offset(x = 14.dp, y = 12.dp).rotate(18f).size(74.dp),
            shape = RoundedCornerShape(6.dp), icon = Icons.Default.Album,
        )
        Text(
            title, color = Color.White, fontSize = titleSize.sp, lineHeight = (titleSize + 4).sp, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 14.dp, top = 12.dp, end = 48.dp),
        )
    }
}

/** Before anything is typed: the last searches, and the genres to look around in. */
@Composable
internal fun TvSearchStart(
    state: MusicUiState,
    accent: Color,
    viewModel: MusicActions,
    cardFocus: MutableMap<String, FocusRequester>,
    open: (String, () -> Unit) -> Unit,
) {
    val recent = state.taste.recentSearches(RECENT_SEARCHES)
    val genres = remember(state.shelves) { MusicHome.genres(state.shelves) }
    if (recent.isEmpty() && genres.isEmpty()) return
    LazyVerticalGrid(
        columns = GridCells.Adaptive(200.dp),
        modifier = Modifier.fillMaxSize().testTag("tv-music-search-start"),
        contentPadding = PaddingValues(start = TvGutter, end = TvGutter, top = 4.dp, bottom = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (recent.isNotEmpty()) item(key = "recent", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(stringResource(R.string.music_recent_searches), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(4.dp)) {
                    items(recent, key = { it }) { query -> TvChip(query, Icons.Default.Search, selected = false, accent = accent) { viewModel.setQuery(query) } }
                }
            }
        }
        if (genres.isNotEmpty()) item(key = "genres", span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.music_genres), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        }
        items(genres.size, key = { genres[it].key }) { index ->
            val shelf = genres[index]
            val title = shelfTitle(shelf)
            val key = "search-tile/" + shelf.key
            TvGenreTile(title, shelf.albums.firstOrNull()?.coverUrl, index, key, cardFocus, width = null) {
                open(key) { viewModel.openShelf(shelf.key, title, shelf.albums) }
            }
        }
    }
}

internal const val RECENT_SEARCHES = 8

// ---------------------------------------------------------------------------------------------
// What a long press on OK offers

internal fun albumChoices(context: Context, album: MusicAlbum, collections: MusicCollections, viewModel: MusicActions): List<TvChoice> = buildList {
    val liked = collections.isFavorite(album)
    val pinned = collections.isPinned(MusicPinType.ALBUM, album.id)
    add(TvChoice(context.getString(R.string.music_play), Icons.Default.PlayArrow) { viewModel.playAlbums(listOf(album)) })
    add(TvChoice(context.getString(R.string.music_shuffle), Icons.Default.Shuffle) { viewModel.playAlbums(listOf(album), shuffle = true) })
    add(TvChoice(context.getString(if (liked) R.string.music_unfavorite_album else R.string.music_favorite_album),
        if (liked) Icons.Default.Favorite else Icons.Default.FavoriteBorder) { viewModel.toggleFavorite(album) })
    add(pinChoice(context, pinned) { viewModel.togglePin(MusicPin.of(album)) })
    if (!album.artistId.isNullOrBlank()) add(TvChoice(context.getString(R.string.music_go_to_artist), Icons.Default.Person) { viewModel.openArtist(album.artistId, album.artist) })
}

internal fun artistChoices(context: Context, artist: MusicArtist, collections: MusicCollections, viewModel: MusicActions): List<TvChoice> =
    listOf(pinChoice(context, collections.isPinned(MusicPinType.ARTIST, artist.id)) { viewModel.togglePin(MusicPin.of(artist)) })

/** For something kept in the collections, whose songs are at hand. */
internal fun playlistChoices(context: Context, pin: MusicPin, tracks: List<MusicTrack>, collections: MusicCollections, viewModel: MusicActions): List<TvChoice> = buildList {
    if (tracks.isNotEmpty()) {
        add(TvChoice(context.getString(R.string.music_play), Icons.Default.PlayArrow) { viewModel.play(tracks) })
        add(TvChoice(context.getString(R.string.music_shuffle), Icons.Default.Shuffle) { viewModel.shuffle(tracks) })
    }
    add(pinChoice(context, collections.isPinned(pin.type, pin.id)) { viewModel.togglePin(pin) })
}

internal fun pinChoice(context: Context, pinned: Boolean, onClick: () -> Unit) =
    TvChoice(context.getString(if (pinned) R.string.music_unpin else R.string.music_pin), if (pinned) Icons.Default.PushPin else Icons.Outlined.PushPin, onClick)

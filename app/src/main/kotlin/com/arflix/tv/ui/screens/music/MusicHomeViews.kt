package com.arflix.tv.ui.screens.music

import android.os.Build
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.arflix.tv.R
import com.arflix.tv.music.AlbumShelf
import com.arflix.tv.music.MusicAlbum
import com.arflix.tv.music.MusicHomeRow
import com.arflix.tv.music.MusicMatch
import com.arflix.tv.music.MusicShelf
import com.arflix.tv.music.MusicTrack
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.InterHeadingFontFamily

/** The chart songs known to be in none of the user's sources; their rows are dimmed. */
internal val LocalMissingSongs = compositionLocalOf<Set<String>> { emptySet() }

@Composable
internal fun shelfTitle(shelf: MusicShelf): String = when (shelf.kind) {
    AlbumShelf.NEWEST -> stringResource(R.string.music_shelf_newest)
    AlbumShelf.RECENT -> stringResource(R.string.music_shelf_recent)
    AlbumShelf.FREQUENT -> stringResource(R.string.music_shelf_frequent)
    AlbumShelf.RANDOM -> stringResource(R.string.music_shelf_random)
    else -> shelf.title.orEmpty()
}

/**
 * A cover blurred beyond recognition, for behind a page. Android before 12 has no blur, so there
 * the cover is loaded a few pixels wide and stretched, which looks much the same.
 */
@Composable
internal fun BlurredCover(url: String?, radius: Dp, modifier: Modifier) {
    if (url == null) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.blur(radius))
        return
    }
    val context = LocalContext.current
    val request = remember(url) { ImageRequest.Builder(context).data(url).size(16).memoryCacheKey("music-blur:$url").build() }
    AsyncImage(request, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

// ---------------------------------------------------------------------------------------------
// The phone's start page

/** The large card at the top of the start page; Play starts it, a tap elsewhere opens it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FeaturedCard(label: String, album: MusicAlbum, onPlay: () -> Unit, onOpen: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp).widthIn(max = 640.dp).height(248.dp)
            .clip(RoundedCornerShape(18.dp))
            // Shows while the picture loads, and stays when there is none.
            .background(Brush.linearGradient(listOf(tileColor(Math.floorMod(album.name.hashCode(), 10)), Surface)))
            .combinedClickable(onClick = onOpen, onLongClick = { menu = true }).testTag("music-featured"),
    ) {
        AsyncImage(album.coverUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.15f to Color.Transparent, 0.62f to Color.Black.copy(alpha = 0.62f), 1f to Color.Black.copy(alpha = 0.9f))))
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    album.name, color = Color.White, fontSize = 27.sp, lineHeight = 31.sp, fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
                )
                if (album.artist.isNotBlank()) Text(album.artist, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.size(54.dp).clip(CircleShape).background(Color.White).clickable(onClick = onPlay).testTag("music-featured-play"),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.PlayArrow, stringResource(R.string.music_play), tint = Color.Black, modifier = Modifier.size(32.dp)) }
        }
        AlbumMenu(album, menu) { menu = false }
    }
}

/** The start page's top while there is no source: what Music needs, and the quickest way to it. */
@Composable
internal fun WelcomeCard(state: MusicUiState, accent: Color, onStartFree: () -> Unit, onAddSource: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp).widthIn(max = 640.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF26364F), Color(0xFF151515))))
            .padding(20.dp).testTag("music-welcome"),
    ) {
        Text(
            stringResource(R.string.music_connect_title), color = Color.White, fontSize = 24.sp, lineHeight = 29.sp,
            fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold,
        )
        Text(stringResource(R.string.music_start_body), color = Muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 8.dp, bottom = 18.dp))
        Row(
            Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(accent)
                .clickable(enabled = !state.addingAddon, onClick = onStartFree).testTag("music-start-free"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            if (state.addingAddon) CircularProgressIndicator(color = contentOn(accent), strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            else {
                Icon(Icons.Default.PlayArrow, null, tint = contentOn(accent), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.music_start_free), color = contentOn(accent), fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.1f))
                .clickable(onClick = onAddSource).testTag("music-own-source"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Default.LibraryMusic, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.music_own_source), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        state.addonError?.let {
            Text(stringResource(R.string.music_addon_failed, it), color = ProblemText, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        }
    }
}

/** The chart's first songs, each beside its place in it; a tap plays from there. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TopSongsRow(row: MusicHomeRow.TopSongs, onPlay: (Int) -> Unit, menuFor: @Composable (MusicTrack, Boolean, () -> Unit) -> Unit) {
    val missingSongs = LocalMissingSongs.current
    Text(
        row.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 10.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.testTag("music-top-songs"),
    ) {
        itemsIndexed(row.tracks, key = { _, t -> "top-" + t.id }) { index, track ->
            val missing = MusicMatch.isMissing(missingSongs, track)
            var menu by remember { mutableStateOf(false) }
            Box(
                Modifier.width(if (index < 9) 162.dp else 188.dp).clip(RoundedCornerShape(10.dp))
                    .combinedClickable(onClick = { onPlay(index) }, onLongClick = { menu = true }),
            ) {
                Text(
                    "${index + 1}", color = Color.White.copy(alpha = if (missing) 0.12f else 0.28f), fontSize = 80.sp, lineHeight = 80.sp,
                    fontFamily = InterHeadingFontFamily, fontWeight = FontWeight.Bold, letterSpacing = (-5).sp, maxLines = 1,
                    modifier = Modifier.offset(y = 32.dp),
                )
                Column(Modifier.align(Alignment.TopEnd).width(118.dp).alpha(if (missing) 0.45f else 1f)) {
                    Cover(track.coverUrl, Modifier.fillMaxWidth().aspectRatio(1f), shape = RoundedCornerShape(10.dp), icon = Icons.Default.MusicNote)
                    Text(
                        track.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        if (missing) stringResource(R.string.music_not_in_sources) else track.artist,
                        color = Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                menuFor(track, menu) { menu = false }
            }
        }
    }
}

/** An artist's mix: the artist's picture, round. */
@Composable
internal fun MixCard(album: MusicAlbum, onClick: () -> Unit) {
    Column(Modifier.width(120.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Cover(album.coverUrl, Modifier.fillMaxWidth().aspectRatio(1f), shape = CircleShape, icon = Icons.Default.Person)
        Text(
            album.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
        )
        Text(album.artist, color = Faint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Two genre tiles side by side. */
@Composable
internal fun GenreTilePair(shelves: List<MusicShelf>, firstIndex: Int, onOpen: (MusicShelf, String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        shelves.forEachIndexed { i, shelf ->
            val title = shelfTitle(shelf)
            Box(Modifier.weight(1f).height(88.dp).clip(RoundedCornerShape(12.dp)).clickable { onOpen(shelf, title) }) {
                GenreTileContent(title, shelf.albums.firstOrNull()?.coverUrl, firstIndex + i, titleSize = 15)
            }
        }
        if (shelves.size == 1) Spacer(Modifier.weight(1f))
    }
}

/** The last searches, under the search field while nothing is typed. */
@Composable
internal fun RecentSearches(searches: List<String>, onPick: (String) -> Unit) {
    if (searches.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("music-recent-searches")) {
        Text(stringResource(R.string.music_recent_searches), color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, bottom = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            searches.forEach { query ->
                Row(
                    Modifier.clip(RoundedCornerShape(18.dp)).background(BackgroundElevated).clickable { onPick(query) }.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Search, null, tint = Muted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(query, color = Color.White, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
    }
}

/** The menu a long press on an album or playlist opens. */
@Composable
internal fun AlbumMenu(album: MusicAlbum, open: Boolean, onDismiss: () -> Unit) {
    val (collections, viewModel) = LocalMusicMenu.current ?: return
    val context = LocalContext.current
    DropdownMenu(expanded = open, onDismissRequest = onDismiss, containerColor = BackgroundElevated) {
        albumChoices(context, album, collections, viewModel).forEach { choice -> MenuItem(choice.label, choice.icon) { onDismiss(); choice.onClick() } }
    }
}

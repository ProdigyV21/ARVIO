package com.arflix.tv.ui.screens.telegram

import android.graphics.BitmapFactory
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.telegram.TelegramGroupVideo
import com.arflix.tv.ui.components.LoadingIndicator
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.appBackgroundDark
import java.io.File
import java.text.DateFormat
import java.util.Date

/** All the videos of one Telegram chat picked for Home; selecting one plays it here. */
@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TelegramGroupScreen(
    title: String,
    onBack: () -> Unit,
    viewModel: TelegramGroupViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var playing by remember { mutableStateOf<TelegramGroupVideo?>(null) }
    BackHandler(enabled = playing == null) { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = TextPrimary,
                    modifier = Modifier
                        .clickable { onBack() }
                        .padding(end = 16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = ArflixTypography.sectionTitle,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (state.videos.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                if (state.hasMore) R.string.telegram_group_video_count_more else R.string.telegram_group_video_count,
                                state.videos.size
                            ),
                            style = ArflixTypography.caption.copy(fontSize = 13.sp),
                            color = TextSecondary
                        )
                    }
                }
            }

            when {
                state.isLoading -> CenterMessage(stringResource(R.string.telegram_group_loading), loading = true)
                state.notConnected -> CenterMessage(stringResource(R.string.telegram_group_not_connected))
                state.loadFailed -> CenterMessage(stringResource(R.string.telegram_group_load_failed), onRetry = viewModel::retry)
                state.videos.isEmpty() && !state.hasMore -> CenterMessage(stringResource(R.string.telegram_group_empty))
                else -> VideoGrid(
                    videos = state.videos,
                    hasMore = state.hasMore,
                    isLoadingMore = state.isLoadingMore,
                    thumbnails = viewModel.thumbnails,
                    onRequestThumbnail = viewModel::requestThumbnail,
                    onLoadMore = viewModel::loadMore,
                    onPlay = { playing = it }
                )
            }
        }
    }

    playing?.let { video ->
        TelegramVideoPlayer(url = viewModel.streamUrl(video), onClose = { playing = null })
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun CenterMessage(text: String, loading: Boolean = false, onRetry: (() -> Unit)? = null) {
    val retryFocus = remember { FocusRequester() }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (loading) {
            LoadingIndicator(size = 48.dp)
            Spacer(Modifier.height(12.dp))
        }
        Text(text, style = ArflixTypography.caption.copy(fontSize = 14.sp), color = TextSecondary)
        if (onRetry != null) {
            Spacer(Modifier.height(16.dp))
            var focused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .focusRequester(retryFocus)
                    .onFocusChanged { focused = it.isFocused }
                    .background(if (focused) Pink.copy(alpha = 0.3f) else Pink.copy(alpha = 0.12f), RoundedCornerShape(50))
                    .border(1.dp, Pink.copy(alpha = if (focused) 1f else 0.4f), RoundedCornerShape(50))
                    .clickable { onRetry() }
                    .padding(horizontal = 24.dp, vertical = 10.dp)
            ) {
                Text(stringResource(R.string.telegram_try_again), style = ArflixTypography.label.copy(fontSize = 13.sp), color = Pink)
            }
            LaunchedEffect(Unit) { runCatching { retryFocus.requestFocus() } }
        }
    }
}

@Composable
private fun VideoGrid(
    videos: List<TelegramGroupVideo>,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    thumbnails: Map<Int, String>,
    onRequestThumbnail: (TelegramGroupVideo) -> Unit,
    onLoadMore: () -> Unit,
    onPlay: (TelegramGroupVideo) -> Unit
) {
    val gridState = rememberLazyGridState()
    val firstFocus = remember { FocusRequester() }
    var focusedOnce by rememberSaveable { mutableStateOf(false) }

    val nearEnd by remember(videos.size) {
        derivedStateOf {
            val last = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= videos.size - 8
        }
    }
    LaunchedEffect(nearEnd, hasMore) { if (nearEnd && hasMore) onLoadMore() }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 230.dp),
        state = gridState,
        contentPadding = PaddingValues(bottom = 24.dp, top = 4.dp, start = 4.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(videos, key = { _, v -> v.messageId }) { index, video ->
            LaunchedEffect(video.thumbnailFileId) { onRequestThumbnail(video) }
            VideoCard(
                video = video,
                thumbnailPath = video.thumbnailFileId?.let { thumbnails[it] },
                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                onClick = { onPlay(video) }
            )
        }
        if (isLoadingMore) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                    LoadingIndicator(size = 32.dp, strokeWidth = 3.dp)
                }
            }
        }
    }
    LaunchedEffect(videos.isNotEmpty()) {
        if (videos.isNotEmpty() && !focusedOnce) {
            focusedOnce = true
            runCatching { firstFocus.requestFocus() }
        }
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun VideoCard(
    video: TelegramGroupVideo,
    thumbnailPath: String?,
    modifier: Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val mini = remember(video.minithumbnail) {
        video.minithumbnail?.let { bytes ->
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
        }
    }
    val dateText = remember(video.date) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(video.date * 1000L))
    }
    val untitled = stringResource(R.string.telegram_group_untitled_video, dateText)
    Column(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(
                    width = if (focused) 3.dp else 0.dp,
                    color = if (focused) Color.White else Color.Transparent,
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            when {
                thumbnailPath != null -> AsyncImage(
                    model = File(thumbnailPath),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                mini != null -> Image(mini, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else -> Icon(Icons.Default.PlayArrow, null, tint = TextSecondary, modifier = Modifier.size(40.dp))
            }
            if (video.durationSeconds > 0) {
                Text(
                    text = ltrIsolate(formatDuration(video.durationSeconds)),
                    style = ArflixTypography.label.copy(fontSize = 11.sp),
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = video.title.ifBlank { untitled },
            style = ArflixTypography.cardTitle.copy(fontSize = 14.sp),
            color = if (focused) Pink else TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row {
            Text(
                text = listOfNotNull(dateText, formatSize(video.fileSize)?.let(::ltrIsolate)).joinToString(" · "),
                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                color = TextSecondary,
                maxLines = 1
            )
            Spacer(Modifier.width(4.dp))
        }
    }
}

/** Plays a chat video through the Telegram streaming proxy, with the standard remote controls. */
@OptIn(UnstableApi::class)
@Composable
private fun TelegramVideoPlayer(url: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(
            context,
            DefaultRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true)
        ).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(url)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler(onBack = onClose)
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        useController = true
                        controllerAutoShow = true
                        keepScreenOn = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                        this.player = player
                        requestFocus()
                    }
                },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Keeps "829 MB" / "1:02:03" in reading order inside a right-to-left line. */
private fun ltrIsolate(text: String): String = "\u2066$text\u2069"

private fun formatDuration(seconds: Int): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

private fun formatSize(bytes: Long): String? = when {
    bytes <= 0 -> null
    bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "%.0f MB".format(bytes / 1_000_000.0)
    else -> "%.0f KB".format(bytes / 1_000.0)
}

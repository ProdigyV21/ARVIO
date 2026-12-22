package com.arflix.tv.ui.screens.downloads

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.arflix.tv.R
import com.arflix.tv.data.download.DownloadStatus
import com.arflix.tv.data.download.formatDownloadBytes
import com.arflix.tv.data.download.ltrIsolate
import com.arflix.tv.data.download.OfflineDownload
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.appBackgroundDark

/**
 * Offline viewing: the list of saved titles and the ones still being saved.
 *
 * A phone/tablet screen (opened from the account menu, never from the TV top bar). It doubles as
 * the offline landing page: when the device has no connection at launch, MainActivity starts
 * here instead of Home. Everything it renders is local (records, sidecar files, saved artwork),
 * so it works with the radio off. Every item carries its own Delete button and its size, and the
 * header shows how much space downloads use and how much is left.
 */
@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel = hiltViewModel(),
    /** True when this screen was opened because the device is offline. */
    launchedOffline: Boolean = false,
    onPlay: (OfflineDownload) -> Unit = {},
    onNavigateToHome: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // null = no dialog; a download = confirm deleting it; DELETE_ALL = confirm deleting everything.
    var pendingDelete by remember { mutableStateOf<DeleteRequest?>(null) }

    BackHandler {
        if (pendingDelete != null) pendingDelete = null else onBack()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(appBackgroundDark())
            .testTag("downloads_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                // Tablets: keep rows a readable width instead of stretching edge to edge.
                .widthIn(max = 760.dp)
                .fillMaxWidth()
                .statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "header", contentType = "header") {
                DownloadsHeader(
                    launchedOffline = launchedOffline,
                    usedBytes = uiState.usedBytes,
                    freeBytes = uiState.freeBytes,
                    showBack = !launchedOffline,
                    showGoHome = launchedOffline && uiState.isOnline,
                    showDeleteAll = !uiState.isEmpty,
                    onBack = onBack,
                    onNavigateToHome = onNavigateToHome,
                    onDeleteAll = { pendingDelete = DeleteRequest.All(uiState.usedBytes) }
                )
            }

            if (uiState.isEmpty) {
                item(key = "empty", contentType = "empty") {
                    DownloadsEmptyState(isOffline = !uiState.isOnline || launchedOffline)
                }
            }

            if (uiState.inProgress.isNotEmpty()) {
                item(key = "section_progress", contentType = "section") {
                    SectionTitle(stringResource(R.string.downloads_section_in_progress))
                }
                items(uiState.inProgress, key = { "progress_${it.id}" }, contentType = { "progress" }) { download ->
                    DownloadRow(
                        download = download,
                        onClick = null,
                        primaryAction = when (download.status) {
                            DownloadStatus.FAILED -> RowAction(
                                Icons.Filled.Refresh, stringResource(R.string.downloads_action_retry)
                            ) { viewModel.resume(download.id) }
                            DownloadStatus.PAUSED -> RowAction(
                                Icons.Filled.PlayArrow, stringResource(R.string.downloads_action_resume)
                            ) { viewModel.resume(download.id) }
                            else -> RowAction(
                                Icons.Filled.Pause, stringResource(R.string.downloads_action_pause)
                            ) { viewModel.pause(download.id) }
                        },
                        onDelete = { pendingDelete = DeleteRequest.One(download) }
                    )
                }
            }

            if (uiState.available.isNotEmpty()) {
                item(key = "section_ready", contentType = "section") {
                    SectionTitle(stringResource(R.string.downloads_section_available))
                }
                items(uiState.available, key = { "ready_${it.id}" }, contentType = { "ready" }) { download ->
                    DownloadRow(
                        download = download,
                        onClick = { onPlay(download) },
                        primaryAction = null,
                        onDelete = { pendingDelete = DeleteRequest.One(download) }
                    )
                }
            }
        }

        pendingDelete?.let { request ->
            DeleteConfirmDialog(
                request = request,
                onConfirm = {
                    pendingDelete = null
                    when (request) {
                        is DeleteRequest.One -> viewModel.delete(request.download.id)
                        is DeleteRequest.All -> viewModel.deleteAll()
                    }
                },
                onDismiss = { pendingDelete = null }
            )
        }
    }
}

private sealed interface DeleteRequest {
    data class One(val download: OfflineDownload) : DeleteRequest
    data class All(val bytes: Long) : DeleteRequest
}

private data class RowAction(val icon: ImageVector, val label: String, val onClick: () -> Unit)

@Composable
private fun DownloadsHeader(
    launchedOffline: Boolean,
    usedBytes: Long,
    freeBytes: Long,
    showBack: Boolean,
    showGoHome: Boolean,
    showDeleteAll: Boolean,
    onBack: () -> Unit,
    onNavigateToHome: () -> Unit,
    onDeleteAll: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (showBack) {
                IconAction(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), onBack)
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = if (launchedOffline) {
                    stringResource(R.string.downloads_offline_title)
                } else {
                    stringResource(R.string.downloads_title)
                },
                style = ArflixTypography.body.copy(fontSize = 26.sp, fontWeight = FontWeight.Bold),
                color = TextPrimary,
                modifier = Modifier.weight(1f)
            )
            if (showDeleteAll) {
                TextAction(stringResource(R.string.downloads_delete_all), onDeleteAll)
            }
        }
        if (launchedOffline) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    if (showGoHome) R.string.downloads_back_online else R.string.downloads_offline_subtitle
                ),
                style = ArflixTypography.caption.copy(fontSize = 14.sp),
                color = TextSecondary
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (freeBytes > 0L) {
                stringResource(R.string.downloads_storage_used_free, formatDownloadBytes(usedBytes), formatDownloadBytes(freeBytes))
            } else {
                stringResource(R.string.downloads_storage_used, formatDownloadBytes(usedBytes))
            },
            style = ArflixTypography.caption.copy(fontSize = 13.sp),
            color = TextSecondary,
            modifier = Modifier.testTag("downloads_storage")
        )
        if (showGoHome) {
            Spacer(Modifier.height(12.dp))
            // The connection came back while sitting on the offline landing page: offer the way
            // out instead of leaving the user in the offline library.
            TextAction(stringResource(R.string.downloads_go_online), onNavigateToHome)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = ArflixTypography.body.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
        color = TextPrimary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
    )
}

/**
 * One download. Ready rows play on tap and show the watched progress like Continue Watching;
 * rows still saving show transfer progress and a Pause/Resume/Retry button. Every row has Delete.
 */
@Composable
private fun DownloadRow(
    download: OfflineDownload,
    onClick: (() -> Unit)?,
    primaryAction: RowAction?,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(10.dp)
            .testTag("download_row_${download.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(112.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White.copy(alpha = 0.08f))
        ) {
            val artwork = download.artworkUrl(landscape = true)
            if (artwork != null) {
                AsyncImage(
                    model = artwork,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            val watched = download.watchedFraction()
            if (onClick != null && watched > 0f) {
                ProgressBar(
                    fraction = watched,
                    modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = download.title,
                style = ArflixTypography.body.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val detail = download.displaySubtitle
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                    color = TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (onClick == null) {
                Spacer(Modifier.height(6.dp))
                ProgressBar(
                    fraction = download.progress ?: 0f,
                    modifier = Modifier.fillMaxWidth().height(4.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = statusLine(download),
                style = ArflixTypography.caption.copy(fontSize = 12.sp),
                color = TextSecondary,
                // A failure explains what to do next; let it wrap rather than cut that part off.
                maxLines = if (download.status == DownloadStatus.FAILED) 5 else 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(4.dp))
        primaryAction?.let { IconAction(it.icon, it.label, it.onClick) }
        IconAction(
            Icons.Outlined.Delete,
            stringResource(R.string.downloads_action_delete),
            onDelete,
            modifier = Modifier.testTag("download_delete_${download.id}")
        )
    }
}

@Composable
private fun statusLine(download: OfflineDownload): String {
    if (download.status == DownloadStatus.COMPLETED) {
        val parts = buildList {
            add(formatDownloadBytes(download.totalBytes.coerceAtLeast(download.bytesDownloaded)))
            download.quality.takeIf { it.isNotBlank() }?.let { add(ltrIsolate(it)) }
            if (download.subtitles.isNotEmpty()) {
                add(stringResource(R.string.downloads_subtitle_count, download.subtitles.size))
            }
        }
        return parts.joinToString(" · ")
    }
    val label = when (download.status) {
        DownloadStatus.QUEUED -> stringResource(R.string.downloads_status_queued)
        DownloadStatus.DOWNLOADING -> stringResource(R.string.downloads_status_downloading)
        DownloadStatus.PAUSED -> stringResource(R.string.downloads_status_paused)
        else -> download.errorMessage ?: stringResource(R.string.downloads_status_failed)
    }
    val sizes = when {
        // A failure's reason already says what matters; "0 MB / 12 GB" after it is noise.
        download.status == DownloadStatus.FAILED -> ""
        download.totalBytes > 0L -> " · " + ltrIsolate("${formatDownloadBytes(download.bytesDownloaded)} / ${formatDownloadBytes(download.totalBytes)}")
        download.bytesDownloaded > 0L -> " · ${formatDownloadBytes(download.bytesDownloaded)}"
        else -> ""
    }
    return label + sizes
}

@Composable
private fun DownloadsEmptyState(isOffline: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 64.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            Icons.Outlined.DownloadForOffline,
            contentDescription = null,
            tint = TextSecondary,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.downloads_empty_title),
            style = ArflixTypography.body.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold),
            color = TextPrimary
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (isOffline) {
                stringResource(R.string.downloads_empty_offline)
            } else {
                stringResource(R.string.downloads_empty_subtitle)
            },
            style = ArflixTypography.caption.copy(fontSize = 14.sp),
            color = TextSecondary
        )
    }
}

/**
 * An in-screen confirmation rather than a platform Dialog: some phones hand full-screen dialogs
 * zero navigation-bar insets, which would put the buttons under the system bar.
 */
@Composable
private fun DeleteConfirmDialog(
    request: DeleteRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1A1C20))
                // Swallow taps on the card so only the scrim dismisses.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .padding(22.dp)
        ) {
            val (title, message) = when (request) {
                is DeleteRequest.One -> stringResource(R.string.downloads_delete_title) to stringResource(
                    R.string.downloads_delete_message,
                    // " · " rather than parentheses: a bracket around the LTR episode code lands
                    // on the wrong side in a right-to-left UI.
                    request.download.title + request.download.displaySubtitle
                        .takeIf { request.download.isEpisode && it.isNotBlank() }
                        ?.let { " · $it" }.orEmpty(),
                    formatDownloadBytes(request.download.bytesOnDisk())
                )
                is DeleteRequest.All -> stringResource(R.string.downloads_delete_all_title) to stringResource(
                    R.string.downloads_delete_all_message,
                    formatDownloadBytes(request.bytes)
                )
            }
            Text(
                text = title,
                style = ArflixTypography.body.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                color = TextPrimary
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = ArflixTypography.caption.copy(fontSize = 14.sp),
                color = TextSecondary
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextAction(stringResource(R.string.cancel), onDismiss)
                Spacer(Modifier.width(10.dp))
                TextAction(
                    stringResource(R.string.delete),
                    onConfirm,
                    emphasized = true,
                    modifier = Modifier.testTag("downloads_delete_confirm")
                )
            }
        }
    }
}

@Composable
private fun IconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (emphasized) Color.White else Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = ArflixTypography.caption.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = if (emphasized) Color.Black else TextPrimary
        )
    }
}

@Composable
private fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier = modifier.clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.18f))) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(Color.White.copy(alpha = 0.9f))
        )
    }
}

private fun OfflineDownload.watchedFraction(): Float =
    if (durationMs > 0L) (resumePositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

private fun OfflineDownload.bytesOnDisk(): Long =
    if (status == DownloadStatus.COMPLETED) totalBytes.coerceAtLeast(bytesDownloaded) else bytesDownloaded

/**
 * Isolates a left-to-right run (a size, "480p") so a right-to-left UI such as Hebrew keeps it
 * intact: without it, "423 MB · 3.2 GB" inside Hebrew text reorders into "MB · 3.2 GB 423".
 */

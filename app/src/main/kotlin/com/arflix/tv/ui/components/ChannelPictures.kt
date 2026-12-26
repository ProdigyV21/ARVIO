package com.arflix.tv.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.view.SurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.ui.screens.player.preview.captureRenderedSeekPreview
import com.arflix.tv.ui.skin.ArvioSkin
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The last picture seen of a TV channel, shown on its card on Home while the channel is not
 * playing. It is copied from video that is on screen anyway ([KeepChannelPictures]), so a row
 * of channels looks alive without opening a connection for any of them.
 */
internal object ChannelPictures {
    private val pictures = mutableStateMapOf<String, File>()
    private val loaded = AtomicBoolean(false)

    private fun folder(context: Context) = File(context.applicationContext.cacheDir, "channel_pictures")

    /** A snapshot read: null until [load] is done, and for a channel without a picture. */
    fun fileFor(key: String): File? = pictures[key]

    /** Reads what earlier sessions kept, once, and deletes what is too old or too much. */
    suspend fun load(context: Context) {
        if (!loaded.compareAndSet(false, true)) return
        withContext(Dispatchers.IO) {
            val files = folder(context).listFiles().orEmpty().associateBy { it.name }
            val kept = channelPicturesToKeep(files.keys, System.currentTimeMillis())
            // A picture taken while this was reading is newer than anything on disk.
            kept.forEach { (key, name) -> if (key !in pictures) pictures[key] = files.getValue(name) }
            (files.keys - kept.values.toSet() - pictures.values.map { it.name }.toSet())
                .forEach { files.getValue(it).delete() }
        }
    }

    suspend fun save(context: Context, channelId: String, picture: Bitmap) = withContext(Dispatchers.IO) {
        val folder = folder(context)
        val key = channelPictureKey(channelId)
        // A new name each time, so no image cache can answer with the old picture.
        val file = File(folder, channelPictureName(key, System.currentTimeMillis()))
        val written = try {
            folder.mkdirs()
            file.outputStream().use { picture.compress(Bitmap.CompressFormat.JPEG, 82, it) }
        } catch (_: IOException) {
            false
        }
        if (!written) {
            file.delete()
            return@withContext
        }
        // A card may still be reading the previous one; it goes with the next cleanup.
        pictures[key] = file
    }

    /** The system cleared the cache: the card goes back to the channel's logo. */
    fun forget(key: String, file: File) {
        if (pictures[key] == file) pictures.remove(key)
    }
}

private const val CHANNEL_PICTURE_SUFFIX = ".jpg"
internal const val MAX_CHANNEL_PICTURES = 80
internal const val MAX_CHANNEL_PICTURE_AGE_MS = 7 * 24 * 60 * 60_000L

/** Channel ids can hold parts of an address, so only their hash reaches a file name. */
internal fun channelPictureKey(channelId: String): String =
    MessageDigest.getInstance("SHA-256").digest(channelId.toByteArray())
        .take(16).joinToString("") { "%02x".format(it) }

internal fun channelPictureName(key: String, takenAtMs: Long): String = "$key-$takenAtMs$CHANNEL_PICTURE_SUFFIX"

/** The newest picture per channel, by key, without old ones and with a ceiling on their number. */
internal fun channelPicturesToKeep(names: Collection<String>, nowMs: Long): Map<String, String> =
    names.mapNotNull { name ->
        val takenAt = name.removeSuffix(CHANNEL_PICTURE_SUFFIX).substringAfterLast('-', "").toLongOrNull()
        val key = name.substringBeforeLast('-', "")
        if (takenAt == null || key.isEmpty() || nowMs - takenAt > MAX_CHANNEL_PICTURE_AGE_MS) null
        else Triple(key, takenAt, name)
    }
        .sortedByDescending { it.second }
        .distinctBy { it.first }
        .take(MAX_CHANNEL_PICTURES)
        .associate { it.first to it.third }

private const val CHANNEL_PICTURE_WIDTH = 640

/** The size a frame is kept at: its own shape, with stretched pixels (many SD channels) undone. */
internal fun channelPictureSize(videoWidth: Int, videoHeight: Int, pixelRatio: Float): Pair<Int, Int>? {
    if (videoWidth <= 0 || videoHeight <= 0 || pixelRatio <= 0f) return null
    val height = (CHANNEL_PICTURE_WIDTH * videoHeight / (videoWidth * pixelRatio)).roundToInt()
    return CHANNEL_PICTURE_WIDTH to height.coerceIn(CHANNEL_PICTURE_WIDTH / 4, CHANNEL_PICTURE_WIDTH)
}

private const val STEADY_POLL_MS = 500L
private const val EMPTY_PICTURE_RETRY_MS = 10_000L

/**
 * Keeps a picture of [channelId] while [player] shows it in the view [playerView] gives: the first
 * after [firstAfterMs] of steady playback, then every [everyMs], or only once when that is null.
 * [player]'s media item must carry the channel id as its media id, so a picture of the previous
 * channel is never kept under the next one's name. A null [channelId] keeps nothing.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun KeepChannelPictures(
    player: ExoPlayer,
    channelId: String?,
    firstAfterMs: Long,
    everyMs: Long?,
    /** Copying a large frame can hold up drawing for a moment on a slow TV. */
    maxVideoHeight: Int = Int.MAX_VALUE,
    playerView: () -> PlayerView?,
) {
    val context = LocalContext.current
    LaunchedEffect(player, channelId) {
        if (channelId == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return@LaunchedEffect
        fun shows() = player.isPlaying && player.videoFormat != null &&
            player.currentMediaItem?.mediaId == channelId
        var wait = firstAfterMs
        while (true) {
            var steady = 0L
            while (steady < wait) {
                delay(STEADY_POLL_MS)
                steady = if (shows()) steady + STEADY_POLL_MS else 0L
            }
            val video = player.videoSize
            if (video.height > maxVideoHeight) return@LaunchedEffect
            val size = channelPictureSize(video.width, video.height, video.pixelWidthHeightRatio)
            val surface = (playerView()?.videoSurfaceView as? SurfaceView)?.holder?.surface?.takeIf { it.isValid }
            // The copy waits for the GPU, so it is asked for away from the main thread.
            val picture = if (size == null || surface == null) null else withContext(Dispatchers.Default) {
                captureRenderedSeekPreview(surface, size.first, size.second)
                    ?.takeUnless { isEmptyPicture(greyPicture(it)) }
            }
            if (picture != null && shows()) {
                ChannelPictures.save(context, channelId, picture)
                wait = everyMs ?: return@LaunchedEffect
            } else {
                wait = EMPTY_PICTURE_RETRY_MS
            }
        }
    }
}

/** The last picture of the channel [item] stands for; null for a title or a channel without one. */
@Composable
internal fun rememberChannelPicture(item: MediaItem): File? {
    val key = rememberChannelPictureKey(item) ?: return null
    val context = LocalContext.current
    LaunchedEffect(Unit) { ChannelPictures.load(context) }
    return ChannelPictures.fileFor(key)
}

@Composable
private fun rememberChannelPictureKey(item: MediaItem): String? = remember(item.status) {
    item.status?.takeIf { it.startsWith(CHANNEL_STATUS_PREFIX) }
        ?.removePrefix(CHANNEL_STATUS_PREFIX)?.takeIf { it.isNotBlank() }
        ?.let(::channelPictureKey)
}

private const val CHANNEL_STATUS_PREFIX = "iptv:"

/** A channel's last [picture] with its logo, or its name without one, in the lower corner. */
@Composable
internal fun ChannelPictureCard(item: MediaItem, picture: File, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val key = rememberChannelPictureKey(item)
    val request = remember(picture) {
        ImageRequest.Builder(context).data(picture).memoryCacheKey("channel_picture_${picture.name}").build()
    }
    Box(modifier.background(ArvioSkin.colors.surface).testTag("channel_picture_${item.id}")) {
        AsyncImage(
            model = request,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            onError = { key?.let { ChannelPictures.forget(it, picture) } },
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f)))
        )
        val corner = Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 10.dp)
        if (item.image.isNotBlank()) {
            AsyncImage(
                model = item.image,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                modifier = corner.widthIn(max = 96.dp).fillMaxWidth(0.6f).height(30.dp)
            )
        } else {
            Text(
                text = item.title,
                style = ArvioSkin.typography.cardTitle,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = corner
            )
        }
    }
}

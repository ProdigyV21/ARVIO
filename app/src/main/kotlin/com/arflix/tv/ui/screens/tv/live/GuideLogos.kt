package com.arflix.tv.ui.screens.tv.live

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import coil.size.Scale
import com.arflix.tv.BuildConfig
import com.arflix.tv.data.repository.ChannelLogoDirectory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** How long the key is held: 0 is the press itself. */
internal fun guideKeyRepeat(event: KeyEvent): Int = event.nativeKeyEvent.repeatCount

/**
 * For a window that opens while OK is still held: the rest of that press goes to the new window,
 * where it would click whatever has the cursor. Only a press that starts here counts.
 */
@Composable
internal fun Modifier.ignoreHeldOk(): Modifier {
    val guard = remember { GuideSelectKeyGuard().apply { blockCurrentPress(includeSyntheticBurst = true) } }
    return onPreviewKeyEvent { event ->
        (event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter) && guard.consume(
            downTime = event.nativeKeyEvent.downTime,
            eventTime = event.nativeKeyEvent.eventTime,
            isDown = event.type == KeyEventType.KeyDown,
            repeatCount = event.nativeKeyEvent.repeatCount,
        )
    }
}

/**
 * Channel logos as plain bitmaps for the guide, which draws its rows itself. The same sources in
 * the same order as [ChannelLogo]: the playlist's own logo, then the public logo directory.
 */
internal class GuideLogos(
    private val context: Context,
    private val scope: CoroutineScope,
    private val widthPx: Int,
    private val heightPx: Int,
) : GuideLogoSource {
    private val loaded = mutableStateMapOf<String, ImageBitmap>()
    private val order = ArrayDeque<String>()
    /** Asked before, and when to try again if nothing came. */
    private val retryAt = HashMap<String, Long>()
    private val gate = Semaphore(4)

    override fun logo(channel: EnrichedChannel): ImageBitmap? {
        loaded[channel.id]?.let { return it }
        val now = SystemClock.elapsedRealtime()
        if (now >= (retryAt[channel.id] ?: 0L)) {
            retryAt[channel.id] = now + RETRY_MS
            scope.launch { gate.withPermit { load(channel) }?.let { keep(channel.id, it) } }
        }
        return null
    }

    /** The logo directory was switched on or off: channels without a logo get another try. */
    fun retryMissing() = retryAt.clear()

    private fun keep(id: String, logo: ImageBitmap) {
        loaded[id] = logo
        order += id
        while (order.size > KEEP) order.removeFirst().let { old ->
            loaded.remove(old)
            retryAt.remove(old)
        }
    }

    private suspend fun load(channel: EnrichedChannel): ImageBitmap? {
        val own = safeChannelLogoUrl(channel.logo)
        if (own != null) bitmap(own, fromDirectory = false)?.let { return it }
        if (!ChannelLogoDirectory.fallbackEnabled(context).value) return null
        val source = channel.source
        for (url in ChannelLogoDirectory.candidates(context, source.epgId, channel.name, source.tvgName).take(4)) {
            if (FailedChannelLogos.contains(url)) continue
            bitmap(url, fromDirectory = true)?.let { return it }
            FailedChannelLogos.add(url)
        }
        return null
    }

    // Wikimedia rejects the generic okhttp agent.
    private suspend fun bitmap(url: String, fromDirectory: Boolean): ImageBitmap? = loadGuideBitmap(
        context, url, widthPx, heightPx, if (fromDirectory) "ARVIO/${BuildConfig.VERSION_NAME} (https://arvio.tv)" else null)

    private companion object {
        const val KEEP = 300
        const val RETRY_MS = 90_000L
    }
}

/** A picture for something that is drawn by hand; null when it cannot be loaded. */
internal suspend fun loadGuideBitmap(context: Context, url: String, widthPx: Int, heightPx: Int, userAgent: String? = null): ImageBitmap? {
    val request = ImageRequest.Builder(context)
        .data(url)
        .apply { if (userAgent != null) setHeader("User-Agent", userAgent) }
        .size(widthPx, heightPx)
        .scale(Scale.FIT)
        .precision(Precision.INEXACT)
        .build()
    val drawable = (context.imageLoader.execute(request) as? SuccessResult)?.drawable ?: return null
    val bitmap = (drawable as? BitmapDrawable)?.bitmap ?: runCatching {
        drawable.toBitmap(
            drawable.intrinsicWidth.takeIf { it > 0 } ?: widthPx,
            drawable.intrinsicHeight.takeIf { it > 0 } ?: heightPx,
        )
    }.getOrNull()
    return bitmap?.takeIf { it.width > 1 && it.height > 1 }?.asImageBitmap()
}

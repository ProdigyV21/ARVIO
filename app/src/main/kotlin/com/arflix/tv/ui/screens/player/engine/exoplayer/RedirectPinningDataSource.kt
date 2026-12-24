package com.arflix.tv.ui.screens.player.engine.exoplayer

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers where an add-on link redirected to.
 *
 * ExoPlayer opens a file several times: for its header, its index, the resume position and every
 * seek. An add-on link that redirects to the debrid file is resolved again on each of those opens,
 * and every resolve is a round trip through the add-on and the debrid service. Here the first open
 * follows the redirect and the next ones go straight to the file. When the file's address no longer
 * works, the add-on link is asked again.
 */
@OptIn(UnstableApi::class)
internal class RedirectPins {
    @Volatile
    private var enabled = true
    private val targets = ConcurrentHashMap<String, Uri>()
    private val unpinnable: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun targetOf(url: String): Uri? = targets[url]

    fun remember(url: String, target: Uri) {
        // A film is one link; HLS brings a new one per segment, which are not opened twice.
        if (enabled && url !in unpinnable && targets.size < MAX_PINS) targets[url] = target
    }

    fun drop(url: String) {
        targets.remove(url)
    }

    /** The address was refused: it may work only once, so [url] is not remembered again. */
    fun refuse(url: String) {
        unpinnable += url
        targets.remove(url)
    }

    /** Forgets everything: the add-on's answer may have changed since the last playback. */
    fun startPlayback(enabled: Boolean) {
        this.enabled = enabled
        targets.clear()
        unpinnable.clear()
    }

    private companion object {
        const val MAX_PINS = 16
    }
}

@OptIn(UnstableApi::class)
internal class RedirectPinningDataSource(
    private val upstream: HttpDataSource,
    private val pins: RedirectPins,
) : DataSource {

    class Factory(
        private val upstream: HttpDataSource.Factory,
        private val pins: RedirectPins,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            RedirectPinningDataSource(upstream.createDataSource(), pins)
    }

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val url = dataSpec.uri.toString()
        val target = pins.targetOf(url) ?: return openAndRemember(dataSpec, url)
        try {
            val length = upstream.open(dataSpec.withUri(target))
            if (!servesWebPage()) return length
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            // Not about the address: a position past the end, or a host asking for a pause.
            if (e.responseCode == 416 || e.responseCode == 429) throw e
        } catch (e: IOException) {
            // Connection trouble: the player's own retry starts over from the add-on link.
            pins.drop(url)
            throw e
        }
        pins.refuse(url)
        closeQuietly()
        return openAndRemember(dataSpec, url)
    }

    private fun openAndRemember(dataSpec: DataSpec, url: String): Long {
        val length = upstream.open(dataSpec)
        val target = upstream.uri
        if (target != null && target.toString() != url && canPin(dataSpec, target)) {
            pins.remember(url, target)
        }
        return length
    }

    private fun canPin(dataSpec: DataSpec, target: Uri): Boolean {
        if (dataSpec.httpMethod != DataSpec.HTTP_METHOD_GET) return false
        // Playlists are read again on purpose, and their address is the base of what they list.
        val path = target.path.orEmpty().lowercase()
        if (path.endsWith(".m3u8") || path.endsWith(".mpd")) return false
        val type = contentType()
        return "mpegurl" !in type && "dash+xml" !in type && !servesWebPage()
    }

    private fun servesWebPage(): Boolean = contentType().startsWith("text/html")

    private fun contentType(): String =
        upstream.responseHeaders.entries
            .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
            ?.value?.firstOrNull().orEmpty().lowercase()

    private fun closeQuietly() {
        try {
            upstream.close()
        } catch (_: IOException) {
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        upstream.read(buffer, offset, length)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()
}

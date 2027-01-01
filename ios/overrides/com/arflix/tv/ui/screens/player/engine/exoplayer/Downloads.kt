package com.arflix.tv.ui.screens.player.engine.exoplayer

import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DirectFactory
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.LoadControl

/*
 * mpv downloads films by itself: it keeps its connection and the address an add-on link led to. These
 * names stay so the player screen is the same, and only pass on where to download from.
 */

internal class RedirectPins {
    fun startPlayback(enabled: Boolean) = Unit
}

internal class RedirectPinningDataSource {
    class Factory(private val upstream: HttpDataSource.Factory, private val pins: RedirectPins) : DataSource.Factory, DirectFactory {
        override val inner: DataSource.Factory get() = upstream
        override fun createDataSource(): DataSource = upstream.createDataSource()
    }
}

internal class ParallelDownloadDataSource {
    class Shared(private val minFileBytes: Long = 15_000_000_000L, private val heavyMbps: Double = 50.0) {
        @Volatile var largeFileBytes = 0L
            internal set
        @Volatile var durationUs = 0L
        val memoryBytes: Int get() = 0
        val isHeavy: Boolean get() = durationUs > 0L && largeFileBytes * 8.0 / durationUs >= heavyMbps
        fun startPlayback(redirectsAllowed: Boolean) { largeFileBytes = 0L; durationUs = 0L }
        fun mayAskDirectly(requested: Uri, answered: Uri): Boolean = true
    }
    class Factory(private val upstreamFactory: DataSource.Factory, private val shared: Shared = Shared(), private val pieceFactory: DataSource.Factory = upstreamFactory) : DataSource.Factory, DirectFactory {
        override val inner: DataSource.Factory get() = upstreamFactory
        override fun createDataSource(): DataSource = upstreamFactory.createDataSource()
    }
}

internal class HeavyFilmLoadControl(
    private val delegate: LoadControl,
    private val download: ParallelDownloadDataSource.Shared,
    private val targetBufferBytes: Int,
    private val holdsFilm: (positionUs: Long, couldStart: Boolean) -> Boolean = { _, _ -> false },
    private val onHeldFilmFull: () -> Unit = {},
) : LoadControl by delegate {
    override fun holds(positionUs: Long, bufferedUs: Long): Boolean = holdsFilm(positionUs, bufferedUs >= START_BUFFER_US) || delegate.holds(positionUs, bufferedUs)
    companion object { const val START_BUFFER_US = 4_000_000L }
}

/** Picture subtitles are drawn by mpv, and only the ones that are on. */
internal class SelectedBitmapSubtitles

package com.arflix.tv.ui.screens.player.audiosync

import android.net.Uri
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DataSource
import androidx.media3.extractor.ExtractorsFactory
import arvio.compat.host.Hosts
import arvio.compat.host.samplesOf
import arvio.compat.player.directAddress

/** Listens to short pieces from all over the film, over a connection of its own. */
internal class AudioSpotSampler(
    private val uri: Uri,
    private val dataSourceFactory: DataSource.Factory,
    private val targetBytes: Long,
    private val maxBytes: Long,
    private val minSpotMs: Long,
    private val onRefused: (String) -> Unit = {},
) {
    class Result(val sampled: Int, val bytes: Long, val failure: String?, val connections: Int)

    fun run(
        spotsMs: List<Long>,
        spotMs: Long,
        maxWorkers: Int,
        newWorker: () -> ExtractorsFactory,
        mayAddConnection: () -> Boolean,
        isCancelled: () -> Boolean,
        onSpot: (Int, Long) -> Unit,
    ): Result {
        val address = directAddress(dataSourceFactory, uri)
        val reader = Hosts.sound?.open(address.url, address.headers, address.agent, null, -1) ?: return Result(0, 0, "no reader", 0)
        val taps = newWorker().soundTaps
        val format = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(16_000).setChannelCount(1).build()
        var done = 0
        try {
            for (at in spotsMs) {
                if (isCancelled()) break
                reader.seek(at)
                taps.forEach { it.onJump() }
                while (!isCancelled()) {
                    val piece = reader.read() ?: break
                    val samples = piece.samplesOf()
                    taps.forEach { it.onSound(format, piece.positionUs, samples, samples.size, 16_000) }
                    if (piece.positionUs >= (at + spotMs) * 1000) break
                }
                onSpot(++done, 0)
            }
            return Result(done, 0, reader.failure, 1)
        } finally {
            reader.close()
        }
    }
}

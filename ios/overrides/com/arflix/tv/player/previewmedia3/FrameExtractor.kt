package com.arflix.tv.player.previewmedia3

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.common.MediaItem
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import arvio.compat.host.FrameReader
import arvio.compat.host.Hosts
import arvio.compat.host.bitmap
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.io.IOException
import java.util.concurrent.Executors

/** Takes single pictures out of a film, with a decoder of its own next to the player. */
class FrameExtractor private constructor(private val url: String, private val width: Int, private val height: Int) {
    class Frame(val presentationTimeMs: Long, val bitmap: Bitmap)
    class Builder(context: Context, private val item: MediaItem) {
        private var width = 480
        private var height = 270
        fun setSeekParameters(parameters: SeekParameters) = this
        fun setMediaCodecSelector(selector: MediaCodecSelector) = this
        fun setEffects(effects: List<Presentation>): Builder {
            effects.firstOrNull()?.let { width = it.width; height = it.height }
            return this
        }
        fun build() = FrameExtractor(item.localConfiguration?.uri.toString(), width, height)
    }

    private val worker = Executors.newSingleThreadExecutor()
    private var reader: FrameReader? = null

    fun getFrame(positionMs: Long): ListenableFuture<Frame> {
        val result = SettableFuture.create<Frame>()
        worker.execute {
            try {
                val open = reader ?: (Hosts.frames?.open(url) ?: throw IOException("This film gives no pictures")).also { reader = it }
                val picture = open.picture(positionMs, width, height) ?: throw IOException("No picture here")
                result.set(Frame(picture.positionMs, picture.bitmap()))
            } catch (e: Throwable) {
                result.setException(e)
            }
        }
        return result
    }

    fun close() {
        reader?.stop()
        worker.execute { reader?.close(); reader = null }
        worker.shutdown()
    }
}

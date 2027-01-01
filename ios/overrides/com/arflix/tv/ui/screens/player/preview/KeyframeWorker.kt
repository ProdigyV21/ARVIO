package com.arflix.tv.ui.screens.player.preview

import android.content.Context
import android.graphics.Bitmap
import arvio.compat.host.FrameReader
import arvio.compat.host.Hosts
import arvio.compat.host.bitmap
import java.io.Closeable
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal class KeyframeResult(val bitmap: Bitmap, val positionMs: Long)

/** Pictures for the seek bar. On Android a process of its own makes them; here a thread does. */
internal class KeyframeWorkerClient(context: Context) : Closeable {
    private val worker = Executors.newSingleThreadExecutor()
    private var reader: FrameReader? = null
    private var url: String? = null
    private var closed = false

    suspend fun prepare(): Boolean = Hosts.frames != null && !closed

    suspend fun frameAt(url: String, positionMs: Long, size: Long, playbackPaused: Boolean = false): KeyframeResult? =
        suspendCancellableCoroutine { waiting ->
            waiting.invokeOnCancellation { reader?.stop() }
            worker.execute {
                val result = runCatching {
                    if (this.url != url) { reader?.close(); reader = Hosts.frames?.open(url); this.url = url }
                    reader?.picture(positionMs, 480, 270)?.let { KeyframeResult(it.bitmap(), it.positionMs) }
                }.getOrNull()
                if (waiting.isActive) waiting.resume(result)
            }
        }

    override fun close() {
        closed = true
        reader?.stop()
        worker.execute { reader?.close(); reader = null }
        worker.shutdown()
    }
}

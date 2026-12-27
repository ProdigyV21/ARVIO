@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.tv.live

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicInteger

/**
 * Live TV timeshift: pause, rewind and catch up on a live channel, like a PVR.
 *
 * While a plain (MPEG-TS / progressive) channel plays, one connection records the stream into
 * a rolling buffer of chunk files on disk, and the player reads from that buffer instead of from
 * the network. Pausing only stops the reader; the recording carries on, so Play resumes where the
 * picture stopped. Rewind and forward restart the player at another byte offset of the buffer.
 * The Java heap only ever holds the player's normal small read-ahead.
 *
 * HLS, DRM and catch-up streams keep the normal path: they already have their own window.
 */

/** Per device, not per profile: how many minutes of a channel are kept on disk. 0 is off. */
object LiveTimeshiftPrefs {
    private const val FILE = "live_timeshift"
    private const val MINUTES = "minutes"
    val STEPS = intArrayOf(0, 15, 30, 60, 120)

    private val minutesState = MutableStateFlow(0)
    @Volatile private var loaded = false

    fun minutes(context: Context): StateFlow<Int> {
        load(context)
        return minutesState.asStateFlow()
    }

    /** Off, 15, 30, 60, 120 minutes, then back to Off. */
    fun cycle(context: Context) {
        load(context)
        val index = STEPS.indexOf(minutesState.value).coerceAtLeast(0)
        set(context, STEPS[(index + 1) % STEPS.size])
    }

    fun set(context: Context, minutes: Int) {
        load(context)
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putInt(MINUTES, minutes).apply()
        minutesState.value = minutes
    }

    private fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val stored = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt(MINUTES, 0)
            minutesState.value = if (stored in STEPS) stored else 0
            loaded = true
        }
    }
}

/**
 * A rolling byte buffer of one channel, kept as fixed-size chunk files. Byte offsets are logical:
 * they keep growing while the oldest chunks are deleted, so a reader can tell when it fell out of
 * the buffer. One writer (the recorder), any number of readers.
 */
internal class TimeshiftBuffer(
    private val dir: File,
    private val maxAgeMs: Long,
    private val chunkBytes: Int = DEFAULT_CHUNK_BYTES,
    private val minFreeBytes: Long = MIN_FREE_BYTES,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Object()
    private var written = 0L
    private var start = 0L
    private var failure: IOException? = null
    private var released = false
    /** [offset, wall time the byte at offset arrived], oldest first, about two per second. */
    private val times = ArrayDeque<LongArray>()
    private var out: RandomAccessFile? = null
    private var outChunk = -1L

    init {
        dir.mkdirs()
    }

    val writtenBytes: Long get() = synchronized(lock) { written }
    val startOffset: Long get() = synchronized(lock) { start }

    /** Wall time of the oldest moment still in the buffer, or null while it is empty. */
    val startTimeMs: Long? get() = synchronized(lock) { times.firstOrNull()?.get(1) }

    /** Recorder thread only. */
    fun append(data: ByteArray, offset: Int, length: Int) {
        var from = offset
        var left = length
        while (left > 0) {
            val position = synchronized(lock) {
                if (released) throw IOException("Timeshift buffer released")
                written
            }
            val chunk = position / chunkBytes
            if (chunk != outChunk) {
                out?.close()
                evict(chunk)
                out = RandomAccessFile(chunkFile(chunk), "rw")
                outChunk = chunk
            }
            val inChunk = (position % chunkBytes).toInt()
            val count = minOf(left, chunkBytes - inChunk)
            out!!.write(data, from, count)
            from += count
            left -= count
            synchronized(lock) {
                val now = clock()
                val last = times.lastOrNull()
                if (last == null || now - last[1] >= INDEX_STEP_MS) times.addLast(longArrayOf(position, now))
                written = position + count
                lock.notifyAll()
            }
        }
    }

    /** The recorder gave up: readers see [error] once they reach the end of what was recorded. */
    fun fail(error: IOException) {
        synchronized(lock) {
            if (failure == null) failure = error
            lock.notifyAll()
        }
    }

    /**
     * Waits until there is data at [position]. Returns the position to read from (later than asked
     * when that part was already deleted) and the end of the recorded data.
     */
    fun awaitData(position: Long): LongArray {
        synchronized(lock) {
            while (true) {
                if (released) throw IOException("Timeshift buffer released")
                val from = maxOf(position, start)
                if (written > from) return longArrayOf(from, written)
                failure?.let { throw it }
                lock.wait(WAIT_STEP_MS)
                if (Thread.interrupted()) throw InterruptedIOException()
            }
        }
    }

    fun chunkFile(chunk: Long): File = File(dir, "$chunk.ts")

    fun chunkBytes(): Int = chunkBytes

    /** Wall time the byte at [offset] arrived (the nearest index point at or before it). */
    fun timeAt(offset: Long): Long? = synchronized(lock) {
        var result: Long? = null
        for (entry in times) {
            if (entry[0] <= offset) result = entry[1] else break
        }
        result ?: times.firstOrNull()?.get(1)
    }

    /** The offset of the last index point recorded at or before [wallMs], clamped to the buffer. */
    fun offsetAt(wallMs: Long): Long = synchronized(lock) {
        var result = start
        for (entry in times) {
            if (entry[1] <= wallMs) result = entry[0] else break
        }
        maxOf(result, start)
    }

    fun release() {
        synchronized(lock) {
            released = true
            lock.notifyAll()
        }
        runCatching { out?.close() }
        dir.deleteRecursively()
    }

    /** Called before writing into [newChunk]: drop chunks that are too old or that disk needs back. */
    private fun evict(newChunk: Long) {
        while (true) {
            val oldest = synchronized(lock) { start / chunkBytes }
            // Always keep the chunk before the one being written, so a reader at the live edge never loses its data.
            if (oldest >= newChunk - 1) return
            val nextStart = (oldest + 1) * chunkBytes
            val nextTime = synchronized(lock) { times.firstOrNull { it[0] >= nextStart }?.get(1) }
            val tooOld = nextTime != null && clock() - nextTime > maxAgeMs
            val lowDisk = dir.usableSpace in 0 until minFreeBytes
            if (!tooOld && !lowDisk) return
            synchronized(lock) {
                start = nextStart
                while (times.size > 1 && times[1][0] <= nextStart) times.removeFirst()
                times.firstOrNull()?.let { if (it[0] < nextStart) it[0] = nextStart }
            }
            chunkFile(oldest).delete()
        }
    }

    companion object {
        const val DEFAULT_CHUNK_BYTES = 4 * 1024 * 1024
        const val MIN_FREE_BYTES = 512L * 1024 * 1024
        private const val INDEX_STEP_MS = 500L
        private const val WAIT_STEP_MS = 250L
    }
}

/** Reads a [TimeshiftBuffer] like a never-ending file, starting [baseOffset] bytes in. */
internal class TimeshiftDataSource(
    private val buffer: TimeshiftBuffer,
    private val baseOffset: Long,
    private val onRead: (Long) -> Unit = {},
) : DataSource {
    private var uri: Uri? = null
    private var position = 0L
    private var file: RandomAccessFile? = null
    private var fileChunk = -1L

    override fun addTransferListener(transferListener: TransferListener) = Unit

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        position = baseOffset + dataSpec.position
        onRead(position)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (true) {
            val (from, end) = buffer.awaitData(position).let { it[0] to it[1] }
            position = from
            val chunkBytes = buffer.chunkBytes()
            val chunk = from / chunkBytes
            val inChunk = from % chunkBytes
            val count = minOf(length.toLong(), end - from, chunkBytes - inChunk).toInt()
            val reader = try {
                if (chunk != fileChunk) {
                    file?.close()
                    file = RandomAccessFile(buffer.chunkFile(chunk), "r")
                    fileChunk = chunk
                }
                file!!
            } catch (_: java.io.FileNotFoundException) {
                // Deleted between the wait and the open: the next wait skips past it.
                fileChunk = -1L
                file = null
                position = maxOf(position, buffer.startOffset)
                continue
            }
            reader.seek(inChunk)
            val read = reader.read(target, offset, count)
            if (read <= 0) continue
            position += read
            onRead(position)
            return read
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        runCatching { file?.close() }
        file = null
        fileChunk = -1L
    }
}

/**
 * Pulls one live stream into a [TimeshiftBuffer] on its own thread. A dropped connection is
 * reopened a few times when [reconnect] allows it; limited accounts leave that to the app, which
 * asks the panel first, so there a drop ends the recording.
 */
internal class TimeshiftRecorder(
    private val upstreamFactory: DataSource.Factory,
    private val uri: Uri,
    private val buffer: TimeshiftBuffer,
    private val reconnect: Boolean,
) : Thread("live-timeshift") {
    @Volatile private var stopped = false
    @Volatile private var current: DataSource? = null

    init {
        isDaemon = true
    }

    override fun run() {
        val bytes = ByteArray(READ_BYTES)
        var failedAttempts = 0
        try {
            while (!stopped) {
                val source = upstreamFactory.createDataSource()
                current = source
                var error: IOException? = null
                try {
                    source.open(DataSpec(uri))
                    while (!stopped) {
                        val read = source.read(bytes, 0, bytes.size)
                        if (read == C.RESULT_END_OF_INPUT) break
                        if (read > 0) {
                            buffer.append(bytes, 0, read)
                            failedAttempts = 0
                        }
                    }
                } catch (e: IOException) {
                    error = e
                } finally {
                    current = null
                    runCatching { source.close() }
                }
                if (stopped) return
                val reason = error ?: LiveCleanEofException()
                failedAttempts++
                // Nothing recorded yet, a format switch, or no reconnects allowed: hand the error to the player.
                if (!reconnect || buffer.writtenBytes == 0L || reason is IptvHlsFormatDetected || failedAttempts > MAX_RECONNECTS) {
                    buffer.fail(reason)
                    return
                }
                Thread.sleep(RECONNECT_DELAY_MS * failedAttempts)
            }
        } catch (_: InterruptedException) {
            // Stopped while waiting to reconnect.
        } catch (e: Exception) {
            buffer.fail(e as? IOException ?: IOException(e))
        } finally {
            if (stopped) buffer.release()
        }
    }

    /** Stops recording and deletes the buffer. Never blocks the caller on the network. */
    fun shutdown() {
        stopped = true
        interrupt()
        val open = current
        if (open != null) {
            Thread({ runCatching { open.close() } }, "live-timeshift-close").apply { isDaemon = true }.start()
        }
        if (!isAlive) buffer.release()
    }

    private companion object {
        const val READ_BYTES = 64 * 1024
        const val MAX_RECONNECTS = 3
        const val RECONNECT_DELAY_MS = 1_000L
    }
}

/**
 * The Live TV player's timeshift: owns the current channel's recorder and moves the player
 * around inside the buffer. Main thread only, except where noted.
 */
class LiveTimeshift internal constructor(context: Context, private val player: ExoPlayer) {
    private val root = File(context.applicationContext.cacheDir, "live_timeshift")
    private val appContext = context.applicationContext
    private var recorder: TimeshiftRecorder? = null
    private var buffer: TimeshiftBuffer? = null
    private var rebuild: ((DataSource.Factory) -> MediaSource)? = null
    private val generation = AtomicInteger(0)
    @Volatile private var readPosition = 0L

    private val listener = object : Player.Listener {
        // Stopped, failed or suspended: the recording has no reader any more, so it ends too.
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_IDLE) close()
        }
    }

    init {
        player.addListener(listener)
        // A buffer left by an earlier run of the app is never read again.
        Thread({ root.listFiles()?.forEach { it.deleteRecursively() } }, "live-timeshift-clean").apply { isDaemon = true }.start()
    }

    /** True while the current channel plays through the buffer. */
    val isActive: Boolean get() = buffer != null && rebuild != null

    /**
     * Starts recording [stream] when timeshift is on, and returns the factory the player reads
     * through, or null when the channel plays the normal way. [build] makes the player's source
     * for a given data factory; it is kept to restart the player elsewhere in the buffer.
     */
    fun begin(
        upstream: DataSource.Factory,
        stream: String,
        reconnect: Boolean,
        build: (DataSource.Factory) -> MediaSource,
    ): MediaSource? {
        close()
        val minutes = LiveTimeshiftPrefs.minutes(appContext).value
        if (minutes <= 0) return null
        val dir = File(root, System.nanoTime().toString())
        val newBuffer = TimeshiftBuffer(dir, maxAgeMs = minutes * 60_000L)
        val newRecorder = TimeshiftRecorder(upstream, Uri.parse(stream), newBuffer, reconnect)
        buffer = newBuffer
        recorder = newRecorder
        rebuild = build
        readPosition = 0L
        newRecorder.start()
        System.err.println("[IPTV-Timeshift] start minutes=$minutes reconnect=$reconnect")
        return build(factoryAt(0L))
    }

    /** How far the picture is behind the live edge, or null when timeshift is not running. */
    fun behindLiveMs(): Long? {
        val current = buffer ?: return null
        if (rebuild == null) return null
        val readAt = current.timeAt(readPosition) ?: return 0L
        val buffered = player.totalBufferedDuration.coerceAtLeast(0L)
        return (System.currentTimeMillis() - readAt + buffered).coerceAtLeast(0L)
    }

    /** Wall time of the oldest moment that can still be replayed. */
    fun startTimeMs(): Long? = buffer?.startTimeMs

    fun isBehindLive(): Boolean = (behindLiveMs() ?: 0L) > LIVE_THRESHOLD_MS

    fun seekBy(deltaMs: Long) {
        val behind = behindLiveMs() ?: return
        seekToWallTime(System.currentTimeMillis() - behind + deltaMs)
    }

    /** Plays from [wallMs] (clamped to the buffer); at or after the live edge this is [goLive]. */
    fun seekToWallTime(wallMs: Long) {
        val current = buffer ?: return
        val now = System.currentTimeMillis()
        if (wallMs >= now - LIVE_EDGE_MS) {
            goLive()
            return
        }
        restartAt(current.offsetAt(wallMs))
    }

    fun goLive() {
        val current = buffer ?: return
        if (!isBehindLive()) return
        restartAt(current.offsetAt(System.currentTimeMillis() - LIVE_EDGE_MS))
    }

    fun close() {
        val oldRecorder = recorder
        val oldBuffer = buffer
        recorder = null
        buffer = null
        rebuild = null
        generation.incrementAndGet()
        if (oldRecorder != null) {
            oldRecorder.shutdown()
            System.err.println("[IPTV-Timeshift] stop")
        } else {
            oldBuffer?.release()
        }
    }

    fun release() {
        player.removeListener(listener)
        close()
    }

    private fun restartAt(offset: Long) {
        val build = rebuild ?: return
        System.err.println("[IPTV-Timeshift] restart offset=$offset")
        readPosition = offset
        // Replacing the source keeps the player prepared (no IDLE), so the recording carries on.
        player.setMediaSource(build(factoryAt(offset)))
        player.prepare()
        player.playWhenReady = true
    }

    private fun factoryAt(offset: Long): DataSource.Factory {
        val current = buffer ?: throw IllegalStateException("Timeshift not running")
        val owner = generation.incrementAndGet()
        return DataSource.Factory {
            TimeshiftDataSource(current, offset) { position ->
                if (generation.get() == owner) readPosition = position
            }
        }
    }

    companion object {
        /** Further behind than this counts as "not live": the LIVE badge gives way to the delay. */
        const val LIVE_THRESHOLD_MS = 10_000L
        private const val LIVE_EDGE_MS = 3_000L
        const val SEEK_STEP_MS = 10_000L
    }
}

/** The remote's media keys while a live channel runs through the timeshift buffer. */
internal fun handleTimeshiftKey(keyCode: Int, player: Player, timeshift: LiveTimeshift): Boolean {
    when (keyCode) {
        android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        android.view.KeyEvent.KEYCODE_SPACE -> if (player.playWhenReady) player.pause() else player.play()
        android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> player.play()
        android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> player.pause()
        android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> timeshift.seekBy(-LiveTimeshift.SEEK_STEP_MS)
        android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> timeshift.seekBy(LiveTimeshift.SEEK_STEP_MS)
        else -> return false
    }
    return true
}

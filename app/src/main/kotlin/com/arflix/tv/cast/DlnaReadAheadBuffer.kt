package com.arflix.tv.cast

import android.util.Log
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicLong

/**
 * Memory-bounded sliding-window read-ahead cache for a single seekable DLNA proxy stream.
 *
 * Why this exists:
 * Smart TVs (especially built-in DLNA MediaPlayers and FFmpeg-based renderers) frequently read
 * remote media via repeated small HTTP Range requests (64 KB – 512 KB), or close and reopen
 * open-ended Range requests during demuxing and seeking. Forwarding each request 1-to-1 over a
 * high-latency mobile VPN destroys TCP congestion windows and forces repeated TLS/HTTP round-trips,
 * collapsing throughput to ~80 KB/s ("play 1s, buffer 30s").
 *
 * This buffer decouples the upstream VPN download from the downstream LAN TV connection:
 * - One warm, continuous upstream `Range: bytes=<offset>-` stream downloads ahead up to
 *   [readAheadBytes] into fixed-size chunks capped at [maxCachedChunks] total RAM.
 * - First bytes are delivered immediately as they arrive (no wait for a full chunk to fill).
 * - Head and tail chunks (container headers, MP4 moov, MKV Cues) are pinned in RAM for the
 *   session so repeated probes return in <1 ms without interrupting the main stream.
 * - Upstream stalls (read timeout) or mid-stream drops automatically reconnect at the exact next
 *   byte offset without dropping the TV's HTTP response.
 */
internal class DlnaReadAheadBuffer(
    private val totalLength: Long,
    private val httpClient: OkHttpClient,
    private val executor: ExecutorService,
    private val urlProvider: () -> String,
    private val onUrlExpired: (failedUrl: String) -> String?,
    private val onUrlResolved: (resolvedUrl: String) -> Unit = {},
    private val headerApplier: (Request.Builder) -> Unit,
    private val chunkSize: Int = DEFAULT_CHUNK_SIZE,
    private val maxCachedChunks: Int = defaultMaxCachedChunks(),
    private val readAheadBytes: Long = DEFAULT_READ_AHEAD_BYTES,
    private val resumePrefetchBytes: Long = DEFAULT_RESUME_PREFETCH_BYTES,
    private val forwardSkipReuseBytes: Long = DEFAULT_FORWARD_SKIP_REUSE_BYTES,
    private val smallProbeMaxBytes: Long = DEFAULT_SMALL_PROBE_MAX_BYTES,
    private val idleFullCloseMs: Long = DEFAULT_IDLE_FULL_CLOSE_MS,
    private val maxUpstreamRetries: Int = DEFAULT_MAX_UPSTREAM_RETRIES,
    private val retryBackoffBaseMs: Long = DEFAULT_RETRY_BACKOFF_BASE_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : Closeable {

    class RangeNotSupportedByUpstreamException : IOException("Upstream ignored Range request")

    private class Chunk(
        val index: Long,
        val capacity: Int,
    ) {
        val data = ByteArray(capacity)
        var filled: Int = 0
        var lastAccessSeq: Long = 0L
    }

    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lock = Object()
    private val chunks = HashMap<Long, Chunk>()
    private val totalChunks: Long = ((totalLength + chunkSize - 1L) / chunkSize).coerceAtLeast(1L)

    private var closed = false
    private var accessSeq = 0L
    private val readerIdGen = AtomicLong(0L)

    // Active reader tracking: readerId -> current read offset
    private val activeReaders = HashMap<Long, Long>()

    // Single main sequential upstream prefetch worker state (guarded by lock)
    private var workerGeneration = 0L
    private var workerActive = false
    private var workerOwnerReaderId = 0L
    private var workerCursor = -1L
    private var workerCall: Call? = null
    private var workerError: IOException? = null

    private var lastReadActivityOffset = 0L
    private var lastReadActivityTimeMs = nowMs()

    private val auxiliaryCalls = ConcurrentHashMap.newKeySet<Call>()

    fun registerReader(initialOffset: Long): Long {
        val id = readerIdGen.incrementAndGet()
        synchronized(lock) {
            if (!closed) {
                activeReaders[id] = initialOffset
                lastReadActivityTimeMs = nowMs()
            }
        }
        return id
    }

    fun unregisterReader(readerId: Long) {
        synchronized(lock) {
            activeReaders.remove(readerId)
            lock.notifyAll()
        }
    }

    /**
     * Decides whether a bounded request `[start..end]` looks like an out-of-window metadata/Cues
     * probe that should be fetched independently without interrupting the main sequential worker.
     */
    fun shouldServeAsSmallProbe(start: Long, end: Long): Boolean {
        val len = end - start + 1L
        if (len <= 0L || len > smallProbeMaxBytes) return false
        synchronized(lock) {
            if (closed) return false
            // If the first requested byte is already cached, serve directly from cache.
            if (hasCachedByteLocked(start)) return false
            if (!workerActive) return false
            val distAhead = start - workerCursor
            val isNearMainWorker = distAhead in (-2L * chunkSize)..forwardSkipReuseBytes
            return !isNearMainWorker
        }
    }

    /**
     * Serves a small out-of-window probe `[start..end]` directly from upstream without disturbing
     * the main sequential worker. If the probe touches the pinned tail region (MKV Cues / MP4 moov),
     * populates the pinned tail chunks in RAM so repeat probes are instant.
     */
    @Throws(IOException::class)
    fun fetchSmallProbe(start: Long, end: Long): ByteArray {
        val tailStart = pinnedTailStartOffset()
        val coversTail = start >= tailStart && (totalLength - tailStart) <= smallProbeMaxBytes * 2L
        val fetchStart = if (coversTail) tailStart else start
        val fetchEnd = if (coversTail) totalLength - 1L else end
        val expectedLen = (fetchEnd - fetchStart + 1L).toInt()

        val fetched = executeBoundedUpstreamRange(fetchStart, fetchEnd)
        if (coversTail && fetched.size == expectedLen) {
            storeAlignedRangeIntoChunks(fetchStart, fetched)
        }
        val sliceStart = (start - fetchStart).toInt().coerceIn(0, fetched.size)
        val sliceEnd = (end - fetchStart + 1L).toInt().coerceIn(sliceStart, fetched.size)
        return fetched.copyOfRange(sliceStart, sliceEnd)
    }

    /**
     * Reads up to [maxLen] bytes starting at [offset] into [dst] starting at [dstOffset].
     * Returns the number of bytes read (> 0), or -1 if [offset] is at or beyond [totalLength].
     */
    @Throws(IOException::class)
    fun read(
        offset: Long,
        dst: ByteArray,
        dstOffset: Int,
        maxLen: Int,
        readerId: Long,
    ): Int {
        if (offset >= totalLength) return -1
        if (maxLen <= 0) return 0

        val chunkIdx = offset / chunkSize
        val inChunkOffset = (offset % chunkSize).toInt()
        var waitStartedMs = 0L

        synchronized(lock) {
            while (true) {
                if (closed) throw IOException("DLNA read-ahead buffer closed")

                activeReaders[readerId] = offset
                lastReadActivityTimeMs = nowMs()

                val existing = chunks[chunkIdx]
                if (existing != null && existing.filled > inChunkOffset) {
                    val avail = minOf(maxLen, existing.filled - inChunkOffset)
                    System.arraycopy(existing.data, inChunkOffset, dst, dstOffset, avail)
                    existing.lastAccessSeq = ++accessSeq
                    val nextOffset = offset + avail
                    activeReaders[readerId] = nextOffset
                    if (isOffsetNearWorkerLocked(nextOffset) && (readerId >= workerOwnerReaderId || !workerActive)) {
                        lastReadActivityOffset = nextOffset
                    }
                    maybeTriggerPrefetchLocked(nextOffset, readerId)
                    lock.notifyAll()
                    return avail
                }

                // Cache miss at [offset]. Check whether the active worker is already heading here.
                val workerWillReachSoon = workerActive &&
                    workerCursor >= 0L &&
                    offset >= workerCursor - chunkSize &&
                    offset <= workerCursor + forwardSkipReuseBytes

                if (workerWillReachSoon) {
                    if (readerId >= workerOwnerReaderId) {
                        lastReadActivityOffset = maxOf(lastReadActivityOffset, offset)
                    }
                    lock.notifyAll()
                    lock.wait(250L)
                    continue
                }

                // Decide if this reader is allowed to reposition/start the main upstream worker.
                val ownerStillActive = activeReaders.containsKey(workerOwnerReaderId)
                val canReposition = !workerActive || readerId >= workerOwnerReaderId || !ownerStillActive

                if (!canReposition) {
                    // A newer reader has taken over the main worker (likely a seek on a new TV socket).
                    // Wait briefly in case the newer reader finishes quickly, then fail cleanly so we
                    // never ping-pong the upstream worker back and forth.
                    if (waitStartedMs == 0L) waitStartedMs = nowMs()
                    if (nowMs() - waitStartedMs >= SUPERSEDED_READER_TIMEOUT_MS) {
                        throw IOException("Superseded by newer stream request")
                    }
                    lock.wait(150L)
                    continue
                }

                // If the last worker failed permanently, propagate non-retryable or owned errors.
                val err = workerError
                if (!workerActive && err != null &&
                    (err is RangeNotSupportedByUpstreamException || workerOwnerReaderId == readerId)
                ) {
                    if (err !is RangeNotSupportedByUpstreamException) {
                        workerError = null
                    }
                    throw err
                }

                // Start a new continuous upstream worker at the chunk-aligned start of [offset].
                val alignedStart = chunkIdx * chunkSize
                startWorkerLocked(alignedStart, readerId, activityOffset = offset)
                lock.wait(250L)
            }
        }
    }

    private fun maybeTriggerPrefetchLocked(fromOffset: Long, readerId: Long) {
        if (closed || workerActive || fromOffset >= totalLength) return
        val firstMissing = findFirstUncachedOffsetLocked(fromOffset, resumePrefetchBytes)
        if (firstMissing != null && firstMissing < totalLength) {
            val alignedStart = (firstMissing / chunkSize) * chunkSize
            startWorkerLocked(alignedStart, readerId, activityOffset = fromOffset)
        }
    }

    private fun findFirstUncachedOffsetLocked(fromOffset: Long, windowBytes: Long): Long? {
        val endLimit = minOf(totalLength, fromOffset + windowBytes)
        var idx = fromOffset / chunkSize
        val endIdx = ((endLimit - 1L) / chunkSize).coerceAtLeast(idx)
        while (idx <= endIdx) {
            val expectedCap = chunkCapacity(idx)
            val c = chunks[idx]
            if (c == null || c.filled < expectedCap) {
                return idx * chunkSize
            }
            idx++
        }
        return null
    }

    private fun startWorkerLocked(startOffset: Long, ownerReaderId: Long, activityOffset: Long) {
        val oldCall = workerCall
        workerCall = null
        val gen = ++workerGeneration
        workerActive = true
        workerOwnerReaderId = ownerReaderId
        workerCursor = startOffset
        workerError = null
        lastReadActivityOffset = activityOffset
        lastReadActivityTimeMs = nowMs()
        lock.notifyAll()

        if (oldCall != null) {
            runCatching { oldCall.cancel() }
        }

        val launched = runCatching {
            executor.execute { runWorkerLoop(gen, startOffset) }
        }
        if (launched.isFailure) {
            workerActive = false
            workerError = IOException("Unable to schedule upstream reader", launched.exceptionOrNull())
            lock.notifyAll()
        }
    }

    private fun runWorkerLoop(gen: Long, initialOffset: Long) {
        var fetchOffset = initialOffset
        var consecutiveFailures = 0
        var activeUrl = urlProvider()
        var retriedOriginUrl = false
        val readBuf = ByteArray(UPSTREAM_READ_CHUNK_BYTES)

        try {
            while (fetchOffset < totalLength) {
                synchronized(lock) {
                    if (closed || workerGeneration != gen) return
                }

                // Wait if we are already sufficiently ahead of the reader(s).
                if (!waitForBufferSpace(gen, fetchOffset)) {
                    return
                }

                val reqBuilder = Request.Builder().url(activeUrl)
                headerApplier(reqBuilder)
                reqBuilder.header("Range", "bytes=$fetchOffset-")
                reqBuilder.get()

                val call = httpClient.newCall(reqBuilder.build())
                synchronized(lock) {
                    if (closed || workerGeneration != gen) {
                        runCatching { call.cancel() }
                        return
                    }
                    workerCall = call
                }

                var madeProgressThisCall = false
                try {
                    call.execute().use { resp ->
                        val code = resp.code
                        if ((code == 401 || code == 403 || code == 404 || code == 410) && !retriedOriginUrl) {
                            val refreshed = onUrlExpired(activeUrl)
                            if (refreshed != null && refreshed != activeUrl) {
                                activeUrl = refreshed
                                retriedOriginUrl = true
                                return@use
                            }
                        }

                        if (code == 200 && fetchOffset > 0L) {
                            // Server ignored Range header; do not corrupt offset [fetchOffset] with byte 0.
                            runCatching { call.cancel() }
                            throw RangeNotSupportedByUpstreamException()
                        }

                        if (code != 206 && !(code == 200 && fetchOffset == 0L)) {
                            throw IOException("Upstream HTTP $code at offset $fetchOffset")
                        }

                        if (code == 206) {
                            val actualStart = parseContentRangeStart(resp.header("Content-Range"))
                            if (actualStart != null && actualStart != fetchOffset) {
                                throw IOException(
                                    "Upstream Content-Range start $actualStart != requested $fetchOffset"
                                )
                            }
                        }

                        if (retriedOriginUrl) {
                            val resolved = resp.request.url.toString()
                            activeUrl = resolved
                            onUrlResolved(resolved)
                        }

                        val body = resp.body ?: throw IOException("Empty upstream response body")
                        val stream = body.byteStream()
                        var currentChunkIdx = fetchOffset / chunkSize
                        var currentInChunk = (fetchOffset % chunkSize).toInt()

                        while (fetchOffset < totalLength) {
                            if (!waitForBufferSpace(gen, fetchOffset)) {
                                runCatching { call.cancel() }
                                return
                            }

                            val toRead = minOf(
                                readBuf.size.toLong(),
                                totalLength - fetchOffset,
                            ).toInt()
                            val n = stream.read(readBuf, 0, toRead)
                            if (n == -1) {
                                break
                            }
                            if (n == 0) continue

                            madeProgressThisCall = true
                            consecutiveFailures = 0

                            synchronized(lock) {
                                if (closed || workerGeneration != gen) {
                                    runCatching { call.cancel() }
                                    return
                                }
                                var srcPos = 0
                                var remaining = n
                                while (remaining > 0) {
                                    val chunk = getOrCreateChunkLocked(currentChunkIdx)
                                    val space = chunk.capacity - currentInChunk
                                    val copyLen = minOf(remaining, space)
                                    System.arraycopy(readBuf, srcPos, chunk.data, currentInChunk, copyLen)
                                    if (currentInChunk + copyLen > chunk.filled) {
                                        chunk.filled = currentInChunk + copyLen
                                    }
                                    chunk.lastAccessSeq = ++accessSeq
                                    srcPos += copyLen
                                    remaining -= copyLen
                                    fetchOffset += copyLen
                                    currentInChunk += copyLen
                                    if (currentInChunk >= chunk.capacity) {
                                        currentChunkIdx++
                                        currentInChunk = 0
                                    }
                                }
                                workerCursor = fetchOffset
                                lock.notifyAll()
                            }
                        }

                        if (fetchOffset < totalLength && !madeProgressThisCall) {
                            throw IOException("Upstream EOF with no progress at offset $fetchOffset")
                        }
                    }
                } catch (e: RangeNotSupportedByUpstreamException) {
                    synchronized(lock) {
                        if (workerGeneration == gen) {
                            workerError = e
                            workerActive = false
                            workerCall = null
                            lock.notifyAll()
                        }
                    }
                    return
                } catch (e: IOException) {
                    synchronized(lock) {
                        if (closed || workerGeneration != gen) return
                    }
                    if (!madeProgressThisCall) {
                        consecutiveFailures++
                    } else {
                        // Stream made forward progress before dropping/stalling; reconnect promptly.
                        consecutiveFailures = 1
                    }
                    Log.d(TAG, "Upstream stream interrupted at offset=$fetchOffset (attempt $consecutiveFailures): ${e.message}")
                    if (consecutiveFailures > maxUpstreamRetries) {
                        synchronized(lock) {
                            if (workerGeneration == gen) {
                                workerError = e
                                workerActive = false
                                workerCall = null
                                lock.notifyAll()
                            }
                        }
                        return
                    }
                    sleepInterruptibly(gen, retryBackoffBaseMs * consecutiveFailures)
                } finally {
                    synchronized(lock) {
                        if (workerCall === call) {
                            workerCall = null
                        }
                    }
                }
            }
        } finally {
            synchronized(lock) {
                if (workerGeneration == gen) {
                    workerActive = false
                    workerCall = null
                    lock.notifyAll()
                }
            }
        }
    }

    /**
     * Blocks while the read-ahead buffer is already >= [readAheadBytes] ahead of the reader(s).
     * Returns `false` if the worker should exit (closed, superseded, or TV paused idle too long).
     */
    private fun waitForBufferSpace(gen: Long, fetchOffset: Long): Boolean {
        synchronized(lock) {
            while (true) {
                if (closed || workerGeneration != gen) return false
                val refOffset = referenceReadOffsetLocked()
                val ahead = fetchOffset - refOffset
                if (ahead < readAheadBytes) {
                    return true
                }
                // Buffer is full. If the TV has paused for a long time, close the idle upstream
                // socket cleanly (keeping all cached chunks in RAM); prefetch will auto-resume on read.
                if (nowMs() - lastReadActivityTimeMs >= idleFullCloseMs) {
                    return false
                }
                lock.wait(500L)
            }
        }
    }

    private fun isOffsetNearWorkerLocked(offset: Long): Boolean {
        if (!workerActive || workerCursor < 0L) return true
        val maxBehind = maxCachedChunks.toLong() * chunkSize
        return offset >= workerCursor - maxBehind && offset <= workerCursor + forwardSkipReuseBytes
    }

    private fun referenceReadOffsetLocked(): Long {
        val upperBound = if (workerActive && workerCursor >= 0L) {
            workerCursor + forwardSkipReuseBytes
        } else {
            Long.MAX_VALUE
        }
        val activeMax = activeReaders.values.filter { it <= upperBound }.maxOrNull()
        val lastNear = lastReadActivityOffset.takeIf { it <= upperBound }
        return when {
            activeMax != null && lastNear != null -> maxOf(activeMax, lastNear)
            activeMax != null -> activeMax
            lastNear != null -> lastNear
            else -> workerCursor.coerceAtLeast(0L)
        }
    }

    private fun sleepInterruptibly(gen: Long, durationMs: Long) {
        if (durationMs <= 0L) return
        val deadline = nowMs() + durationMs
        synchronized(lock) {
            while (!closed && workerGeneration == gen) {
                val rem = deadline - nowMs()
                if (rem <= 0L) break
                lock.wait(minOf(rem, 200L))
            }
        }
    }

    private fun getOrCreateChunkLocked(index: Long): Chunk {
        chunks[index]?.let { return it }
        evictIfNeededLocked(protectIndex = index)
        val created = Chunk(index = index, capacity = chunkCapacity(index))
        created.lastAccessSeq = ++accessSeq
        chunks[index] = created
        return created
    }

    private fun evictIfNeededLocked(protectIndex: Long) {
        if (chunks.size < maxCachedChunks) return

        val minReaderChunk = activeReaders.values.minOrNull()?.div(chunkSize)
            ?: (lastReadActivityOffset / chunkSize)
        val maxReaderChunk = activeReaders.values.maxOrNull()?.div(chunkSize)
            ?: minReaderChunk

        var victimKey: Long? = null
        var victimBehindDist = -1L
        var victimSeq = Long.MAX_VALUE

        for ((idx, chunk) in chunks) {
            if (idx == protectIndex) continue
            if (isPinnedChunk(idx)) continue
            if (idx in (minReaderChunk - 1L)..(maxReaderChunk + 2L)) continue

            val behindDist = minReaderChunk - idx
            if (behindDist > 0L) {
                // Strongly prefer evicting chunks furthest behind the reader cursor.
                if (behindDist > victimBehindDist) {
                    victimBehindDist = behindDist
                    victimKey = idx
                }
            } else if (victimBehindDist < 0L && chunk.lastAccessSeq < victimSeq) {
                victimSeq = chunk.lastAccessSeq
                victimKey = idx
            }
        }

        if (victimKey == null) {
            // Fallback: evict oldest non-pinned, non-target chunk if every chunk is in active window.
            for ((idx, chunk) in chunks) {
                if (idx == protectIndex || isPinnedChunk(idx)) continue
                if (chunk.lastAccessSeq < victimSeq) {
                    victimSeq = chunk.lastAccessSeq
                    victimKey = idx
                }
            }
        }

        if (victimKey != null) {
            chunks.remove(victimKey)
        }
    }

    private val pinnedEdgeChunks: Long = if (maxCachedChunks >= 8) 2L else 1L

    private fun isPinnedChunk(idx: Long): Boolean {
        if (idx < pinnedEdgeChunks) return true
        return idx >= (totalChunks - pinnedEdgeChunks).coerceAtLeast(0L)
    }

    private fun pinnedTailStartOffset(): Long {
        val tailStartIdx = (totalChunks - pinnedEdgeChunks).coerceAtLeast(0L)
        return tailStartIdx * chunkSize
    }

    private fun chunkCapacity(idx: Long): Int {
        val start = idx * chunkSize
        return minOf(chunkSize.toLong(), (totalLength - start).coerceAtLeast(0L)).toInt()
    }

    private fun hasCachedByteLocked(offset: Long): Boolean {
        val idx = offset / chunkSize
        val inChunk = (offset % chunkSize).toInt()
        val c = chunks[idx] ?: return false
        return c.filled > inChunk
    }

    private fun storeAlignedRangeIntoChunks(startOffset: Long, bytes: ByteArray) {
        if (startOffset % chunkSize != 0L) return
        synchronized(lock) {
            if (closed) return
            var pos = 0
            var idx = startOffset / chunkSize
            while (pos < bytes.size && idx < totalChunks) {
                val chunk = getOrCreateChunkLocked(idx)
                val copyLen = minOf(chunk.capacity, bytes.size - pos)
                System.arraycopy(bytes, pos, chunk.data, 0, copyLen)
                if (copyLen > chunk.filled) chunk.filled = copyLen
                chunk.lastAccessSeq = ++accessSeq
                pos += copyLen
                idx++
            }
            lock.notifyAll()
        }
    }

    @Throws(IOException::class)
    private fun executeBoundedUpstreamRange(start: Long, end: Long): ByteArray {
        var activeUrl = urlProvider()
        var retriedOrigin = false
        while (true) {
            val reqBuilder = Request.Builder().url(activeUrl)
            headerApplier(reqBuilder)
            reqBuilder.header("Range", "bytes=$start-$end")
            reqBuilder.get()

            val call = httpClient.newCall(reqBuilder.build())
            auxiliaryCalls.add(call)
            try {
                call.execute().use { resp ->
                    val code = resp.code
                    if ((code == 401 || code == 403 || code == 404 || code == 410) && !retriedOrigin) {
                        val refreshed = onUrlExpired(activeUrl)
                        if (refreshed != null && refreshed != activeUrl) {
                            activeUrl = refreshed
                            retriedOrigin = true
                            return@use
                        }
                    }
                    if (code == 200 && start > 0L) {
                        runCatching { call.cancel() }
                        throw RangeNotSupportedByUpstreamException()
                    }
                    if (code != 206 && !(code == 200 && start == 0L)) {
                        throw IOException("Probe upstream HTTP $code for bytes=$start-$end")
                    }
                    if (retriedOrigin) {
                        val resolved = resp.request.url.toString()
                        activeUrl = resolved
                        onUrlResolved(resolved)
                    }
                    val body = resp.body ?: throw IOException("Empty probe body")
                    val expected = (end - start + 1L).toInt()
                    val stream = body.byteStream()
                    val out = ByteArray(expected)
                    var read = 0
                    while (read < expected) {
                        val n = stream.read(out, read, expected - read)
                        if (n == -1) break
                        read += n
                    }
                    return if (read == expected) out else out.copyOf(read)
                }
            } finally {
                auxiliaryCalls.remove(call)
            }
        }
    }

    internal fun cachedChunkCountForTest(): Int = synchronized(lock) { chunks.size }
    internal fun workerCursorForTest(): Long = synchronized(lock) { workerCursor }

    override fun close() {
        val callsToCancel = ArrayList<Call>()
        synchronized(lock) {
            if (closed) return
            closed = true
            workerGeneration++
            workerActive = false
            workerCall?.let { callsToCancel.add(it) }
            workerCall = null
            chunks.clear()
            activeReaders.clear()
            lock.notifyAll()
        }
        callsToCancel.forEach { runCatching { it.cancel() } }
        auxiliaryCalls.forEach { runCatching { it.cancel() } }
        auxiliaryCalls.clear()
    }

    companion object {
        private const val TAG = "DlnaReadAheadBuffer"
        const val DEFAULT_CHUNK_SIZE = 256 * 1024 // 256 KB
        const val DEFAULT_READ_AHEAD_BYTES = 12L * 1024 * 1024 // 12 MB forward buffer
        const val DEFAULT_RESUME_PREFETCH_BYTES = 8L * 1024 * 1024 // resume when < 8 MB ahead
        const val DEFAULT_FORWARD_SKIP_REUSE_BYTES = 2L * 1024 * 1024 // keep warm stream on <= 2 MB skip
        const val DEFAULT_SMALL_PROBE_MAX_BYTES = 512L * 1024 // 512 KB metadata/Cues probes
        const val DEFAULT_IDLE_FULL_CLOSE_MS = 25_000L
        const val DEFAULT_MAX_UPSTREAM_RETRIES = 4
        const val DEFAULT_RETRY_BACKOFF_BASE_MS = 350L
        private const val UPSTREAM_READ_CHUNK_BYTES = 64 * 1024
        private const val SUPERSEDED_READER_TIMEOUT_MS = 2_000L

        internal fun defaultMaxCachedChunks(): Int {
            val maxHeapMb = Runtime.getRuntime().maxMemory() / (1024L * 1024L)
            return if (maxHeapMb in 1..192) 32 else 64 // 8 MB on constrained heaps, 16 MB normally
        }

        internal fun parseContentRangeStart(contentRange: String?): Long? {
            if (contentRange.isNullOrBlank()) return null
            val trimmed = contentRange.trim()
            if (!trimmed.startsWith("bytes ", ignoreCase = true)) return null
            val rangePart = trimmed.substring(6).trim().substringBefore('/')
            return rangePart.substringBefore('-').trim().toLongOrNull()
        }
    }
}

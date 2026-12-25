package com.arflix.tv.ui.screens.player.engine.exoplayer

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Downloads a heavy film (a full 4K disc copy) over several connections at once.
 *
 * One connection to a far-away debrid server, decrypted on the same thread that takes the file
 * apart, cannot keep up with a full 4K disc copy (80+ Mbps) on a TV box, even when the network can.
 * Here the file is fetched in pieces by a few connections, each on its own thread, and handed to
 * the player in order.
 *
 * Every open starts as the ordinary single connection, so headers, redirects and errors behave as
 * before and short reads (file header, index) cost nothing extra. The extra connections start only
 * once such a file is really being read through. What counts is the size for the length: a long
 * film can be a large file and still be easy to keep up with. When a host does not cooperate, the
 * ordinary connection carries on from the same byte and that host is not asked again. A host that
 * says it is asked too much gets the pause it wants first.
 */
@OptIn(UnstableApi::class)
internal class ParallelDownloadDataSource(
    upstreamFactory: DataSource.Factory,
    private val shared: Shared,
    /** Must not put several requests on one connection, as HTTP/2 does. */
    private val pieceFactory: DataSource.Factory = upstreamFactory,
) : DataSource {

    /** Piece buffers and the hosts that refused extra connections, kept for the whole player. */
    class Shared(
        /** TorBox blocks a link used by more than four; a seek overlaps the old ones for a moment. */
        val connections: Int = 3,
        /** Large, so that a film is a few thousand requests and not a hundred thousand. */
        val pieceBytes: Int = 8 * 1024 * 1024,
        val minFileBytes: Long = 15_000_000_000L,
        val heavyMbps: Double = 50.0,
        val startAfterBytes: Int = 384 * 1024,
        /** A link that fails sooner than this did not run out: it was refused. */
        val minBytesPerLink: Long = 1_000_000_000L,
        val firstPieceBytes: Long = 2L * 1024 * 1024,
    ) {
        val piecesAhead = connections + 1

        /** Memory the pieces take while a heavy film plays. */
        val memoryBytes: Int get() = if (isHeavy) piecesAhead * pieceBytes else 0

        /** Size of the file opened last when it is at least [minFileBytes], else 0. */
        @Volatile var largeFileBytes = 0L
            internal set

        /** Length of what is playing, from the player; 0 until it is known. */
        @Volatile var durationUs = 0L
        @Volatile private var redirectsAllowed = true

        /** Whether the film needs nearly all of the network: the only ones handled differently here. */
        val isHeavy: Boolean
            get() {
                val length = durationUs
                return length > 0L && largeFileBytes * 8.0 / length >= heavyMbps
            }

        /** [redirectsAllowed] is off while the request carries credentials meant for the add-on's own host. */
        fun startPlayback(redirectsAllowed: Boolean) {
            this.redirectsAllowed = redirectsAllowed
            largeFileBytes = 0L
            durationUs = 0L
            // The next source is most likely an ordinary one: do not keep the memory for it.
            synchronized(free) { free.clear() }
        }

        fun mayAskDirectly(requested: Uri, answered: Uri): Boolean =
            redirectsAllowed || requested.host.equals(answered.host, ignoreCase = true)

        val refusedHosts: MutableSet<String> = ConcurrentHashMap.newKeySet()
        private val free = ArrayDeque<ByteArray>()

        fun takeBuffer(): ByteArray = synchronized(free) { free.pollFirst() } ?: ByteArray(pieceBytes)

        fun giveBuffer(buffer: ByteArray) {
            synchronized(free) { if (free.size < piecesAhead) free.addFirst(buffer) }
        }
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val shared: Shared = Shared(),
        private val pieceFactory: DataSource.Factory = upstreamFactory,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ParallelDownloadDataSource(upstreamFactory, shared, pieceFactory)
    }

    /** [filled] bytes of [buffer] are ready; guarded by the piece itself. */
    private class Piece(val start: Long, val length: Int, val buffer: ByteArray) {
        @Volatile var filled = 0
        @Volatile var cancelled = false
        var error: IOException? = null
        var workerDone = false
    }

    private val single: DataSource = upstreamFactory.createDataSource()
    private var singleOpen = false
    private var spec: DataSpec? = null

    /** [spec] at the address it redirected to, so a piece never asks the add-on link again. */
    private var pieceSpec: DataSpec? = null
    private var position = 0L
    private var end = C.LENGTH_UNSET.toLong()

    /** Where the ordinary connection stops and the pieces take over; unset while not splitting. */
    private var splitAt = C.INDEX_UNSET.toLong()
    private var mayStartAt = C.INDEX_UNSET.toLong()
    private var workers: ExecutorService? = null
    private val pieces = ArrayDeque<Piece>()
    private var nextPieceStart = 0L
    private var nextRenewalAt = 0L

    /** Set once the host said "too many requests": no request of this read goes out before it. */
    @Volatile private var pauseUntilNs: Long? = null

    override fun addTransferListener(transferListener: TransferListener) =
        single.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        position = dataSpec.position
        splitAt = C.INDEX_UNSET.toLong()
        mayStartAt = C.INDEX_UNSET.toLong()
        nextRenewalAt = 0L
        pauseUntilNs = null
        singleOpen = true
        val length = single.open(dataSpec)
        end = if (length == C.LENGTH_UNSET.toLong()) length else position + length
        shared.largeFileBytes = if (end >= shared.minFileBytes) end else 0L
        if (canSplit(dataSpec)) {
            pieceSpec = dataSpec.withUri(single.uri!!)
            mayStartAt = position + shared.startAfterBytes
        }
        return length
    }

    private fun canSplit(dataSpec: DataSpec): Boolean {
        if (end < shared.minFileBytes || end - position < MIN_REMAINING_PIECES * shared.pieceBytes) return false
        if (dataSpec.httpMethod != DataSpec.HTTP_METHOD_GET) return false
        val uri = single.uri ?: return false
        if (uri.scheme != "http" && uri.scheme != "https") return false
        if (!shared.mayAskDirectly(dataSpec.uri, uri)) return false
        val host = uri.host.orEmpty()
        // A server on this device reads its own source in order; asking for several places only slows it.
        if (host == "127.0.0.1" || host == "localhost" || host in shared.refusedHosts) return false
        // Without range support a piece from the middle would download everything before it.
        return single.responseHeaders.entries.any { (name, values) ->
            name.equals("Content-Range", ignoreCase = true) ||
                name.equals("Accept-Ranges", ignoreCase = true) && values.any { it.equals("bytes", ignoreCase = true) }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (mayStartAt != C.INDEX_UNSET.toLong() && position >= mayStartAt && shared.isHeavy) startSplitting()
        if (splitAt == C.INDEX_UNSET.toLong()) return readSingle(buffer, offset, length)
        if (position < splitAt) {
            return try {
                readSingle(buffer, offset, minOf(length.toLong(), splitAt - position).toInt())
            } catch (e: IOException) {
                if (isCancelled(e)) throw e
                continueSingle(buffer, offset, length)
            }
        }
        if (singleOpen) closeSingle()
        val piece = pieces.peekFirst() ?: return C.RESULT_END_OF_INPUT
        val inPiece = (position - piece.start).toInt()
        if (piece.filled <= inPiece && !awaitBytes(piece, inPiece)) return continueSingle(buffer, offset, length)
        val count = minOf(length, piece.filled - inPiece)
        System.arraycopy(piece.buffer, inPiece, buffer, offset, count)
        position += count
        if (inPiece + count == piece.length) {
            pieces.removeFirst()
            recycle(piece)
            schedulePieces()
        }
        return count
    }

    private fun readSingle(buffer: ByteArray, offset: Int, length: Int): Int {
        val count = single.read(buffer, offset, length)
        if (count > 0) position += count
        return count
    }

    private fun startSplitting() {
        mayStartAt = C.INDEX_UNSET.toLong()
        splitAt = position + shared.firstPieceBytes
        nextPieceStart = splitAt
        workers = Executors.newFixedThreadPool(shared.connections) { Thread(it, "ParallelDownload") }
        schedulePieces()
    }

    private fun schedulePieces() {
        val pool = workers ?: return
        val target = pieceSpec ?: return
        while (pieces.size < shared.piecesAhead && nextPieceStart < end) {
            val length = minOf(shared.pieceBytes.toLong(), end - nextPieceStart).toInt()
            val piece = Piece(nextPieceStart, length, shared.takeBuffer())
            nextPieceStart += length
            pieces.addLast(piece)
            pool.execute { download(piece, target) }
        }
    }

    private fun download(piece: Piece, target: DataSpec) {
        val source = pieceFactory.createDataSource()
        var failure: IOException? = null
        var attempt = 0
        try {
            while (piece.filled < piece.length && !piece.cancelled) {
                if (pauseUntilNs != null) throw IOException("the host asked for a pause")
                try {
                    val from = piece.start + piece.filled
                    source.open(target.buildUpon().setPosition(from).setLength((piece.length - piece.filled).toLong()).build())
                    while (piece.filled < piece.length && !piece.cancelled) {
                        val count = source.read(piece.buffer, piece.filled, piece.length - piece.filled)
                        if (count == C.RESULT_END_OF_INPUT) throw IOException("piece ended early")
                        synchronized(piece) {
                            piece.filled += count
                            (piece as Object).notifyAll()
                        }
                    }
                } catch (e: IOException) {
                    // A server that is silent or gone has cost its full timeout already: do not wait twice.
                    val gone = generateSequence<Throwable>(e) { it.cause }
                        .any { it is SocketTimeoutException || it is ConnectException }
                    if (piece.cancelled || gone || askedToPause(e, target.uri) || ++attempt >= ATTEMPTS) throw e
                    Thread.sleep(RETRY_DELAY_MS)
                } finally {
                    closeQuietly(source)
                }
            }
        } catch (e: IOException) {
            failure = e
        } catch (_: InterruptedException) {
            failure = InterruptedIOException()
        } catch (e: RuntimeException) {
            failure = IOException(e)
        } finally {
            val abandoned = synchronized(piece) {
                piece.error = failure
                piece.workerDone = true
                (piece as Object).notifyAll()
                piece.cancelled
            }
            if (abandoned) shared.giveBuffer(piece.buffer)
        }
    }

    /** Whether the host has had enough requests (429, 503); if so, notes how long it wants to be left alone. */
    private fun askedToPause(e: IOException, asked: Uri): Boolean {
        val answer = e as? HttpDataSource.InvalidResponseCodeException ?: return false
        if (answer.responseCode != 429 && answer.responseCode != 503) return false
        val wanted = answer.headerFields.entries
            .firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }?.value?.firstOrNull()
            ?.let { vodRetryAfterMs(it, System.currentTimeMillis()) } ?: DEFAULT_PAUSE_MS
        asked.host?.let { shared.refusedHosts += it }
        pauseUntilNs = System.nanoTime() + minOf(wanted, MAX_PAUSE_MS) * 1_000_000
        return true
    }

    private fun waitOutPause() {
        val until = pauseUntilNs ?: return
        try {
            Thread.sleep(((until - System.nanoTime()) / 1_000_000).coerceAtLeast(0L))
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException()
        }
    }

    /** Waits until [piece] has more than [inPiece] bytes; false when its download failed. */
    private fun awaitBytes(piece: Piece, inPiece: Int): Boolean = synchronized(piece) {
        while (piece.filled <= inPiece) {
            if (piece.workerDone) return false
            try {
                (piece as Object).wait()
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                throw InterruptedIOException()
            }
        }
        true
    }

    /** Extra connections did not work out: carry on from the same byte over the ordinary one. */
    private fun continueSingle(buffer: ByteArray, offset: Int, length: Int): Int {
        val failedAt = pieceSpec?.uri
        stopPieces()
        splitAt = C.INDEX_UNSET.toLong()
        closeSingle()
        waitOutPause()
        val original = spec!!
        singleOpen = true
        single.open(
            original.buildUpon().setPosition(position)
                .setLength(if (original.length == C.LENGTH_UNSET.toLong()) original.length else original.position + original.length - position)
                .build()
        )
        val answered = single.uri
        val renewed = answered != null && answered != failedAt && position >= nextRenewalAt && pauseUntilNs == null
        if (renewed && canSplit(original)) {
            // The link had run out (they live for hours, long films longer): go on with the new one.
            nextRenewalAt = position + shared.minBytesPerLink
            pieceSpec = original.withUri(answered!!)
            mayStartAt = position + shared.startAfterBytes
        } else {
            // The file answers, so it was the extra connections it did not like.
            answered?.host?.let { shared.refusedHosts += it }
        }
        return readSingle(buffer, offset, length)
    }

    /** The player gave this read up (seek, exit); a network timeout is not that. */
    private fun isCancelled(e: IOException): Boolean =
        Thread.currentThread().isInterrupted || e is InterruptedIOException && e !is SocketTimeoutException

    private fun stopPieces() {
        for (piece in pieces) recycle(piece)
        pieces.clear()
        workers?.shutdownNow()
        workers = null
    }

    /** A buffer goes back only once: here when its download is over, else by the download itself. */
    private fun recycle(piece: Piece) {
        val free = synchronized(piece) {
            piece.cancelled = true
            piece.workerDone
        }
        if (free) shared.giveBuffer(piece.buffer)
    }

    private fun closeSingle() {
        singleOpen = false
        closeQuietly(single)
    }

    private fun closeQuietly(source: DataSource) {
        try {
            source.close()
        } catch (_: IOException) {
        }
    }

    override fun getUri(): Uri? = if (singleOpen) single.uri else spec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = single.responseHeaders

    override fun close() {
        stopPieces()
        splitAt = C.INDEX_UNSET.toLong()
        mayStartAt = C.INDEX_UNSET.toLong()
        spec = null
        pieceSpec = null
        if (singleOpen) {
            singleOpen = false
            single.close()
        }
    }

    private companion object {
        const val MIN_REMAINING_PIECES = 4
        const val ATTEMPTS = 3
        const val RETRY_DELAY_MS = 300L
        const val DEFAULT_PAUSE_MS = 1_000L

        /** Longer than this and the film would stop for good; the ordinary connection asks then. */
        const val MAX_PAUSE_MS = 30_000L
    }
}

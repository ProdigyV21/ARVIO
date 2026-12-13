package com.arflix.tv.data.usenet

import fi.iki.elonen.NanoHTTPD
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask

/**
 * The player's side of Usenet: a small HTTP server on 127.0.0.1 that serves
 * `/usenet/{token}/{name}` with byte ranges. The first request for a token downloads the NZB and
 * lays the video out ([prepare]); every read after that fetches only the articles it needs.
 */
class UsenetStreamServer(
    port: Int,
    private val prepare: (token: String) -> PreparedMedia,
    private val log: (String) -> Unit = {}
) : NanoHTTPD("127.0.0.1", port) {

    private val lock = Any()
    private val prepared = object : LinkedHashMap<String, FutureTask<PreparedMedia>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FutureTask<PreparedMedia>>?): Boolean = size > 3
    }

    val port: Int get() = listeningPort

    fun urlFor(token: String, name: String): String {
        val safe = name.replace(Regex("[^A-Za-z0-9._-]+"), ".").replace(Regex("\\.{2,}"), ".").trim('.').take(120).ifBlank { "video" }
        return "http://127.0.0.1:$listeningPort/usenet/$token/$safe"
    }

    /** Drops cached layouts (settings changed: new server or login). */
    fun reset() = synchronized(lock) { prepared.clear() }

    fun media(token: String): PreparedMedia {
        val task = synchronized(lock) {
            prepared[token] ?: FutureTask { prepare(token) }.also { prepared[token] = it }
        }
        task.run() // no-op if another request already ran it
        return try {
            task.get()
        } catch (e: ExecutionException) {
            synchronized(lock) { if (prepared[token] === task) prepared.remove(token) }
            throw (e.cause as? IOException) ?: IOException(e.cause?.message ?: "Usenet stream failed", e.cause)
        }
    }

    override fun serve(session: IHTTPSession): Response {
        val parts = session.uri.trim('/').split('/')
        if (parts.size < 2 || parts[0] != "usenet") return text(Response.Status.NOT_FOUND, "Not found")
        if (session.method != Method.GET && session.method != Method.HEAD) {
            return text(Response.Status.METHOD_NOT_ALLOWED, "Method not allowed")
        }
        val token = parts[1]
        val media = try {
            media(token)
        } catch (e: Exception) {
            log("prepare failed for $token: ${e.message}")
            val status = if (e is UsenetUnsupportedException) Response.Status.UNSUPPORTED_MEDIA_TYPE else Response.Status.SERVICE_UNAVAILABLE
            return text(status, e.message ?: "Usenet stream failed")
        }
        val size = try { media.source.size } catch (e: IOException) {
            return text(Response.Status.SERVICE_UNAVAILABLE, e.message ?: "Usenet stream failed")
        }
        val range = parseRange(session.headers["range"], size)
        if (range == RANGE_UNSATISFIABLE) {
            return newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "").apply {
                addHeader("Content-Range", "bytes */$size")
            }
        }
        val (start, endInclusive) = range ?: (0L to size - 1)
        val length = endInclusive - start + 1
        val body: InputStream = if (session.method == Method.HEAD) emptyStream() else SourceInputStream(media.source, start, endInclusive + 1)
        val status = if (range != null) Response.Status.PARTIAL_CONTENT else Response.Status.OK
        return newFixedLengthResponse(status, media.mimeType, body, length).apply {
            addHeader("Accept-Ranges", "bytes")
            if (range != null) addHeader("Content-Range", "bytes $start-$endInclusive/$size")
            addHeader("Cache-Control", "no-store")
        }
    }

    private fun text(status: Response.Status, msg: String) = newFixedLengthResponse(status, "text/plain; charset=utf-8", msg)

    /** Reads the source from [start] to [end] (exclusive), keeping read-ahead going. */
    private class SourceInputStream(
        private val source: RandomAccessSource,
        private var pos: Long,
        private val end: Long
    ) : InputStream() {
        private var lastPrefetch = -1L

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (pos >= end) return -1
            if (lastPrefetch < 0 || pos - lastPrefetch >= PREFETCH_STEP) {
                source.prefetch(pos)
                lastPrefetch = pos
            }
            val n = source.read(pos, b, off, minOf(len.toLong(), end - pos).toInt())
            if (n <= 0) return -1
            pos += n
            return n
        }

        override fun available(): Int = 0
    }

    companion object {
        private const val PREFETCH_STEP = 256L * 1024
        private val RANGE_UNSATISFIABLE = -1L to -1L

        /** "bytes=a-b", "bytes=a-", "bytes=-n" -> inclusive range, null when absent. */
        internal fun parseRange(header: String?, size: Long): Pair<Long, Long>? {
            val h = header?.trim()?.lowercase() ?: return null
            if (!h.startsWith("bytes=")) return null
            val spec = h.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash < 0) return null
            val a = spec.substring(0, dash).trim()
            val b = spec.substring(dash + 1).trim()
            val range = when {
                a.isEmpty() -> {
                    val n = b.toLongOrNull() ?: return null
                    (size - n).coerceAtLeast(0) to size - 1
                }
                else -> {
                    val s = a.toLongOrNull() ?: return null
                    val e = b.toLongOrNull()?.coerceAtMost(size - 1) ?: (size - 1)
                    s to e
                }
            }
            if (range.first >= size || range.first > range.second) return RANGE_UNSATISFIABLE
            return range
        }
    }
}

private fun emptyStream(): InputStream = object : InputStream() {
    override fun read(): Int = -1
}

package com.arflix.tv.ui.screens.player

import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.util.ArrayDeque
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request

/** Read ahead in two bounded HTTP byte ranges, delivering bytes in playback order. */
@UnstableApi
internal class ParallelHttpDataSource(
    private val client: OkHttpClient,
    private val upstream: DataSource.Factory,
    private val userAgent: String,
    private val headers: Map<String, String>,
    private val mediaUri: Uri? = null,
    private val chunkBytes: Int = CHUNK_BYTES,
    private val probeBytes: Int = PROBE_BYTES,
) : BaseDataSource(true) {
    private data class Range(val start: Long, val end: Long)
    private data class Pending(val call: Call, val result: Future<Chunk>)
    private class RepresentationChanged : IOException()
    private data class Chunk(
        val bytes: ByteArray,
        val total: Long,
        val uri: HttpUrl,
        val strongEtag: String?,
        val lastModified: String?,
        val headers: Map<String, List<String>>,
    )

    private val pending = ArrayDeque<Pending>()
    private var executor: ExecutorService? = null
    private var spec: DataSpec? = null
    private var bootstrap: Chunk? = null
    private var current = ByteArray(0)
    private var cursor = 0
    private var delivered = 0L
    private var next = 0L
    private var endExclusive = 0L
    private var fallback: DataSource? = null
    private var started = false

    override fun open(dataSpec: DataSpec): Long {
        check(spec == null) { "Close the data source before opening another request" }
        spec = dataSpec
        transferInitializing(dataSpec)
        val length = try {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException("HTTP open interrupted")
            if (dataSpec.httpMethod == DataSpec.HTTP_METHOD_GET &&
                (mediaUri == null || dataSpec.uri == mediaUri)
            ) {
                openParallel(dataSpec)
            } else {
                openSingle(dataSpec)
            }
        } catch (error: Exception) {
            try {
                close()
            } catch (closingError: IOException) {
                error.addSuppressed(closingError)
            }
            throw error
        }
        transferStarted(dataSpec)
        started = true
        return length
    }

    private fun openParallel(dataSpec: DataSpec): Long {
        val requestedEnd = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            Long.MAX_VALUE
        } else {
            dataSpec.position + minOf(dataSpec.length, Long.MAX_VALUE - dataSpec.position)
        }
        if (requestedEnd <= dataSpec.position) return openSingle(dataSpec)
        val probeEnd = dataSpec.position + minOf(probeBytes.toLong(), requestedEnd - dataSpec.position)
        val range = Range(dataSpec.position, probeEnd - 1)
        val first = try {
            queueRange(dataSpec, range, null).await()
        } catch (error: IOException) {
            cancelRanges()
            if (Thread.currentThread().isInterrupted || error is HttpDataSource.InvalidResponseCodeException) throw error
            if (error is RepresentationChanged) throw changedVideo(error)
            Log.w(TAG, "Range probe failed, using one connection")
            return openSingle(dataSpec)
        }
        if (first.strongEtag == null && first.lastModified == null) {
            cancelRanges()
            Log.w(TAG, "Range probe lacks a validator, using one connection")
            return openSingle(dataSpec)
        }
        endExclusive = minOf(requestedEnd, first.total)
        next = dataSpec.position + first.bytes.size
        current = first.bytes
        bootstrap = first
        if (next < endExclusive) {
            fillQueue(dataSpec)
            Log.w(TAG, "Parallel HTTP enabled, connections=$CONNECTIONS chunkBytes=$chunkBytes")
        }
        return endExclusive - dataSpec.position
    }

    private fun fillQueue(dataSpec: DataSpec) {
        val snapshot = checkNotNull(bootstrap)
        while (pending.size < CONNECTIONS && next < endExclusive) {
            val after = next + minOf(chunkBytes.toLong(), endExclusive - next)
            pending.add(queueRange(dataSpec, Range(next, after - 1), snapshot))
            next = after
        }
    }

    private fun queueRange(dataSpec: DataSpec, range: Range, initial: Chunk?): Pending {
        val pool = executor ?: Executors.newFixedThreadPool(CONNECTIONS) { runnable ->
            Thread(runnable, "Arvio HTTP range").apply { isDaemon = true }
        }.also { executor = it }
        val call = newCall(dataSpec, range, initial)
        return Pending(call, pool.submit<Chunk> { fetch(call, dataSpec, range, initial) })
    }

    private fun Pending.await(): Chunk = try {
        result.get()
    } catch (error: InterruptedException) {
        call.cancel()
        result.cancel(true)
        Thread.currentThread().interrupt()
        throw InterruptedIOException("Parallel HTTP read interrupted").apply { initCause(error) }
    } catch (error: ExecutionException) {
        throw (error.cause as? IOException ?: error)
    }

    private fun newCall(dataSpec: DataSpec, range: Range, initial: Chunk?): Call {
        // Reuse the validated CDN URL for this read, so later chunks do not all hit
        // the add-on's redirect. Keep the original URL for custom headers and let
        // OkHttp apply its redirect policy before they can reach another origin.
        val target = initial?.uri?.takeIf {
            headers.keys.all(::isPlainPlaybackHeader) && dataSpec.httpRequestHeaders.keys.all(::isPlainPlaybackHeader)
        }
        val url = target ?: dataSpec.uri.toString().toHttpUrlOrNull()
            ?: throw IOException("Invalid HTTP media URL")
        val request = Request.Builder().url(url)
            .header("User-Agent", userAgent)
        for ((name, value) in headers) request.header(name, value)
        for ((name, value) in dataSpec.httpRequestHeaders) request.header(name, value)
        request.header("Range", "bytes=${range.start}-${range.end}")
        request.header("Accept-Encoding", "identity")
        val validator = initial?.strongEtag ?: initial?.lastModified
        if (validator != null) request.header("If-Range", validator)
        return client.newCall(request.build())
    }

    private fun fetch(call: Call, dataSpec: DataSpec, range: Range, initial: Chunk?): Chunk {
        call.execute().use { response ->
            if (response.code == 429 || response.code == 503) {
                // Keep Retry-After visible to the existing VOD retry policy.
                throw HttpDataSource.InvalidResponseCodeException(
                    response.code, response.message, null, response.headers.toMultimap(), dataSpec, ByteArray(0)
                )
            }
            val match = response.header("Content-Range")?.let(CONTENT_RANGE::matchEntire)
            val first = match?.groupValues?.get(1)?.toLongOrNull()
            val last = match?.groupValues?.get(2)?.toLongOrNull()
            val total = match?.groupValues?.get(3)?.toLongOrNull()
            val body = response.body
            val encoding = response.header("Content-Encoding")
            val etag = response.header("ETag")?.takeIf { it.startsWith('"') && it.endsWith('"') }
            val lastModified = response.header("Last-Modified")
            val uri = response.request.url
            if (initial == null) {
                val requestedValidator = call.request().header("If-Range")
                val returnedValidator = if (requestedValidator?.startsWith('"') == true) etag else lastModified
                if (requestedValidator != null &&
                    ((response.code == 200 && requestedValidator != returnedValidator) ||
                        (response.code == 206 && returnedValidator != null && requestedValidator != returnedValidator))
                ) throw RepresentationChanged()
            }
            if (initial != null && (
                    (total != null && initial.total != total) || !sameLocation(initial, uri, etag) ||
                        (initial.strongEtag != null && etag != null && etag != initial.strongEtag) ||
                        (initial.strongEtag == null && initial.lastModified != null &&
                            lastModified != null && lastModified != initial.lastModified)
                    )
            ) throw RepresentationChanged()
            if (response.code != 206 || body == null || total == null || total <= range.start ||
                first != range.start || last != minOf(range.end, total - 1) ||
                (encoding != null && !encoding.equals("identity", ignoreCase = true)) ||
                response.header("icy-metaint") != null
            ) {
                throw IOException("Server did not return the requested byte range")
            }
            val bytes = ByteArray((checkNotNull(last) - range.start + 1).toInt())
            val stream = DataInputStream(body.byteStream())
            stream.readFully(bytes)
            if (stream.read() != -1) throw IOException("Range response exceeded its stated bounds")
            return Chunk(bytes, total, uri, etag, lastModified, response.headers.toMultimap())
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val dataSpec = checkNotNull(spec)
        val initial = bootstrap
        val available = initial?.let { endExclusive - dataSpec.position - delivered }
        if (available == 0L) return C.RESULT_END_OF_INPUT
        if (fallback == null && cursor == current.size) {
            val first = checkNotNull(pending.peekFirst())
            try {
                current = first.await().bytes
                cursor = 0
                pending.removeFirst()
                fillQueue(dataSpec)
            } catch (error: IOException) {
                cancelRanges()
                if (Thread.currentThread().isInterrupted || error is HttpDataSource.InvalidResponseCodeException) throw error
                if (error is RepresentationChanged) throw changedVideo(error)
                current = ByteArray(0)
                resumeSingle(dataSpec.subrange(delivered, checkNotNull(available)), checkNotNull(initial))
                Log.w(TAG, "Range read failed, resuming with one connection")
            }
        }
        val requested = if (available == null) length else minOf(length.toLong(), available).toInt()
        val count = fallback?.read(buffer, offset, requested) ?: minOf(requested, current.size - cursor).also {
            current.copyInto(buffer, offset, cursor, cursor + it)
            cursor += it
        }
        if (count > 0) {
            delivered += count
            bytesTransferred(count)
        }
        if (count == C.RESULT_END_OF_INPUT && available != null && available > 0) {
            throw EOFException("HTTP video ended before the requested byte range was complete")
        }
        return count
    }

    private fun openSingle(dataSpec: DataSpec): Long {
        val source = upstream.createDataSource()
        fallback = source
        return source.open(dataSpec)
    }

    private fun resumeSingle(dataSpec: DataSpec, initial: Chunk) {
        val condition = when {
            initial.strongEtag != null -> "If-Match" to initial.strongEtag
            initial.lastModified != null -> "If-Unmodified-Since" to initial.lastModified
            else -> throw changedVideo()
        }
        try {
            openSingle(dataSpec.withAdditionalHeaders(mapOf(condition)))
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            if (error.responseCode == 412 || error.responseCode == 416) throw changedVideo(error)
            throw error
        }
        val source = checkNotNull(fallback)
        val validatorName = if (initial.strongEtag != null) "ETag" else "Last-Modified"
        val responseHeaders = source.responseHeaders
        fun header(name: String): String? =
            responseHeaders.entries.firstOrNull { it.key.equals(name, true) }?.value?.firstOrNull()
        val contentRange = header("Content-Range")
        val range = contentRange?.let(CONTENT_RANGE::matchEntire)
        val fullLength = header("Content-Length")?.toLongOrNull()
        val resumedUri = source.uri?.toString()?.toHttpUrlOrNull()
        if (resumedUri == null || !sameLocation(initial, resumedUri, header("ETag")) ||
            header(validatorName) != condition.second ||
            (contentRange != null && (range?.groupValues?.get(1)?.toLongOrNull() != dataSpec.position ||
                range?.groupValues?.get(3)?.toLongOrNull() != initial.total)) ||
            (contentRange == null && fullLength != null && fullLength != initial.total)
        ) throw changedVideo()
    }

    private fun sameLocation(initial: Chunk, uri: HttpUrl, etag: String?): Boolean {
        val original = initial.uri
        return original == uri || (initial.strongEtag != null && initial.strongEtag == etag &&
            original.scheme == uri.scheme && original.host == uri.host && original.port == uri.port &&
            original.encodedPath == uri.encodedPath)
    }

    private fun isPlainPlaybackHeader(name: String): Boolean =
        name.lowercase() in PLAIN_PLAYBACK_HEADERS

    private fun changedVideo(cause: IOException? = null): ParserException =
        ParserException.createForMalformedContainer("Could not safely resume the same HTTP video", cause)

    private fun cancelRanges() {
        pending.forEach {
            it.call.cancel()
            it.result.cancel(true)
        }
        pending.clear()
        executor?.shutdownNow()
        executor = null
    }

    override fun close() {
        cancelRanges()
        val source = fallback
        fallback = null
        spec = null
        bootstrap = null
        current = ByteArray(0)
        cursor = 0
        delivered = 0
        next = 0
        endExclusive = 0
        try {
            source?.close()
        } finally {
            if (started) {
                started = false
                transferEnded()
            }
        }
    }

    override fun getUri(): Uri? = fallback?.uri ?: bootstrap?.uri?.let { Uri.parse(it.toString()) }

    override fun getResponseHeaders(): Map<String, List<String>> =
        fallback?.responseHeaders ?: bootstrap?.headers.orEmpty()

    class Factory(
        client: OkHttpClient,
        private val upstream: DataSource.Factory,
        private val mediaUri: Uri,
        private val userAgent: String,
        private val headers: Map<String, String>,
    ) : DataSource.Factory {
        // HTTP/2 can multiplex both requests on one TCP connection.
        private val rangeClient = client.newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .callTimeout(12, TimeUnit.SECONDS)
            .build()

        // Sidecars can share this factory. Only the selected media URI uses byte ranges.
        override fun createDataSource(): DataSource =
            ParallelHttpDataSource(rangeClient, upstream, userAgent, headers, mediaUri)
    }

    private companion object {
        const val TAG = "ArvioParallel"
        const val CONNECTIONS = 2
        const val CHUNK_BYTES = 4 * 1024 * 1024
        const val PROBE_BYTES = 256 * 1024
        val PLAIN_PLAYBACK_HEADERS = setOf("accept", "accept-encoding", "connection", "user-agent", "icy-metadata", "if-range")
        val CONTENT_RANGE = Regex("bytes (\\d+)-(\\d+)/(\\d+)", RegexOption.IGNORE_CASE)
    }
}

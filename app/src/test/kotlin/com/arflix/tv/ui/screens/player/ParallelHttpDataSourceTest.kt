package com.arflix.tv.ui.screens.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.io.ByteArrayOutputStream
import java.io.InterruptedIOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ParallelHttpDataSourceTest {
    private val media = ByteArray(72) { (it * 7).toByte() }
    private val server = MockWebServer()
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val headers = mapOf("Authorization" to "Bearer synthetic", "Referer" to "https://example.invalid/")
    private val userAgent = "ARVIO test"

    @After
    fun closeServer() {
        server.close()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdownNow()
    }

    @Test
    fun prefetchedRangesOverlapAndReachPlayerInOrder() {
        val overlapping = CountDownLatch(2)
        startServer { request ->
            if (request.getHeader("Range") in setOf("bytes=8-23", "bytes=24-39")) {
                overlapping.countDown()
                if (!overlapping.await(3, TimeUnit.SECONDS)) return@startServer MockResponse().setResponseCode(503)
            }
            rangeResponse(request)
        }
        val source = source()
        try {
            assertEquals(media.size.toLong(), source.open(DataSpec(uri())))
            assertArrayEquals(media, readAll(source))
            assertEquals(0L, overlapping.count)
            assertTrue(requests.size >= 3)
            assertTrue(requests.all { it.getHeader("Authorization") == headers["Authorization"] })
            assertTrue(requests.all { it.getHeader("Referer") == headers["Referer"] })
            assertTrue(requests.drop(1).all { it.getHeader("If-Range") == "\"source-v1\"" })
        } finally {
            source.close()
        }
    }

    @Test
    fun supportsBoundedSeekAndReuse() {
        startServer(::rangeResponse)
        val source = source()
        for (position in listOf(9, 66)) {
            val requested = 21
            try {
                val spec = DataSpec.Builder().setUri(uri()).setPosition(position.toLong())
                    .setLength(requested.toLong()).setHttpRequestHeaders(mapOf("X-Source" to "test")).build()
                val length = minOf(requested, media.size - position)
                assertEquals(length.toLong(), source.open(spec))
                assertArrayEquals(media.copyOfRange(position, position + length), readAll(source))
            } finally {
                source.close()
            }
        }
        assertTrue(requests.all { it.getHeader("X-Source") == "test" })
    }

    @Test
    fun fallsBackWhenServerIgnoresRanges() {
        startServer { MockResponse().setBody(Buffer().write(media)) }
        val source = source()
        try {
            assertEquals(media.size.toLong(), source.open(DataSpec(uri())))
            assertArrayEquals(media, readAll(source))
            assertEquals(listOf("bytes=0-7", null), requests.map { it.getHeader("Range") })
        } finally {
            source.close()
        }
    }

    @Test
    fun usesOneConnectionWhenTheServerCannotIdentifyTheRepresentation() {
        startServer { rangeResponse(it).removeHeader("ETag") }
        val source = source()
        try {
            assertEquals(media.size.toLong(), source.open(DataSpec(uri())))
            assertArrayEquals(media, readAll(source))
            assertEquals(listOf("bytes=0-7", null), requests.map { it.getHeader("Range") })
        } finally {
            source.close()
        }
    }

    @Test
    fun acceptsRotatingRedirectQueriesForTheSameStrongValidator() {
        val number = AtomicInteger()
        startServer { request ->
            if (request.path == "/synthetic.mkv") {
                MockResponse().setResponseCode(302).setHeader("Location", "/video?signature=${number.incrementAndGet()}")
            } else {
                rangeResponse(request)
            }
        }
        val source = source()
        try {
            assertEquals(media.size.toLong(), source.open(DataSpec(uri())))
            assertArrayEquals(media, readAll(source))
            assertTrue(number.get() >= 3)
            assertTrue(requests.none { it.getHeader("Range") == null })
        } finally {
            source.close()
        }
    }

    @Test
    fun plainRangeRequestsReuseTheProbedRedirectTarget() {
        startServer { request ->
            if (request.path == "/synthetic.mkv") {
                MockResponse().setResponseCode(302).setHeader("Location", "/video")
            } else {
                rangeResponse(request)
            }
        }
        val source = source(headers = emptyMap())
        try {
            val spec = DataSpec.Builder().setUri(uri()).setHttpRequestHeaders(
                mapOf("Icy-MetaData" to "1", "If-Range" to "\"source-v1\"")
            ).build()
            assertEquals(media.size.toLong(), source.open(spec))
            assertArrayEquals(media, readAll(source))
            assertEquals(1, requests.count { it.path == "/synthetic.mkv" })
            assertTrue(requests.count { it.path == "/video" } >= 3)
            assertTrue(requests.all { it.getHeader("If-Range") == "\"source-v1\"" })
        } finally {
            source.close()
        }
    }

    @Test
    fun rateLimitedChunksLeaveRetryAfterForThePlaybackPolicy() {
        startServer { request ->
            if (request.getHeader("Range") == "bytes=8-23") {
                MockResponse().setResponseCode(429).setHeader("Retry-After", "3")
            } else {
                rangeResponse(request)
            }
        }
        val source = source()
        try {
            source.open(DataSpec(uri()))
            val buffer = ByteArray(12)
            assertEquals(8, source.read(buffer, 0, buffer.size))
            try {
                source.read(buffer, 0, buffer.size)
                fail("Expected the existing playback retry policy to receive the HTTP error")
            } catch (error: HttpDataSource.InvalidResponseCodeException) {
                assertEquals(429, error.responseCode)
                assertEquals(listOf("3"), error.headerFields.entries.single { it.key.equals("Retry-After", true) }.value)
                assertTrue(requests.none { it.getHeader("If-Match") != null })
            }
        } finally {
            source.close()
        }
    }

    @Test
    fun malformedRangeResumesExactlyAfterTheLastDeliveredByte() {
        startServer { request ->
            if (request.getHeader("Range") == "bytes=8-23") {
                MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 7-23/${media.size}")
                    .setBody(Buffer().write(media, 7, 17))
            } else {
                rangeResponse(request)
            }
        }
        val source = source()
        try {
            assertEquals(media.size.toLong(), source.open(DataSpec(uri())))
            assertArrayEquals(media, readAll(source))
            assertTrue(requests.any { it.getHeader("Range") == "bytes=8-71" && it.getHeader("If-Match") == "\"source-v1\"" })
        } finally {
            source.close()
        }
    }

    @Test
    fun changedRepresentationIsNeverSplicedIntoAnOpenStream() {
        startServer { request ->
            if (request.getHeader("Range") == "bytes=8-23") {
                rangeResponse(request).setHeader("ETag", "\"source-v2\"")
            } else {
                rangeResponse(request)
            }
        }
        val source = source()
        try {
            source.open(DataSpec(uri()))
            val output = ByteArray(32)
            assertEquals(8, source.read(output, 0, output.size))
            try {
                source.read(output, 0, output.size)
                fail("Expected the changed representation to be rejected")
            } catch (_: ParserException) {
                assertTrue(requests.none { it.getHeader("If-Match") != null })
            }
        } finally {
            source.close()
        }
    }

    @Test
    fun interruptCancelsTheInitialRangeWithoutWaitingForTimeout() {
        val probeReceived = CountDownLatch(1)
        startServer {
            probeReceived.countDown()
            MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
        }
        val source = source()
        val failure = AtomicReference<Throwable>()
        val loader = Thread {
            try {
                source.open(DataSpec(uri()))
            } catch (error: Exception) {
                failure.set(error)
            } finally {
                source.close()
            }
        }.apply { isDaemon = true; start() }
        try {
            assertTrue(probeReceived.await(3, TimeUnit.SECONDS))
            loader.interrupt()
            loader.join(1_500)
            assertTrue("Range probe must cancel promptly", !loader.isAlive)
            assertTrue(failure.get() is InterruptedIOException)
            assertEquals(1, requests.size)
        } finally {
            if (loader.isAlive) loader.interrupt()
        }
    }

    private fun startServer(response: (RecordedRequest) -> MockResponse) {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests.add(request)
                return response(request)
            }
        }
        server.start()
    }

    private fun rangeResponse(request: RecordedRequest): MockResponse {
        val range = request.getHeader("Range") ?: return MockResponse().setBody(Buffer().write(media))
        val (first, last) = range.removePrefix("bytes=").split("-", limit = 2)
        val start = first.toInt()
        val end = minOf(last.toIntOrNull() ?: media.lastIndex, media.lastIndex)
        return MockResponse().setResponseCode(206)
            .setHeader("Content-Range", "bytes $start-$end/${media.size}")
            .setHeader("ETag", "\"source-v1\"")
            .setBody(Buffer().write(media, start, end - start + 1))
    }

    private fun source(headers: Map<String, String> = this.headers): ParallelHttpDataSource {
        val original = OkHttpDataSource.Factory(client).setUserAgent(userAgent).setDefaultRequestProperties(headers)
        return ParallelHttpDataSource(client, original, userAgent, headers, chunkBytes = 16, probeBytes = 8)
    }

    private fun uri(): Uri = Uri.parse(server.url("/synthetic.mkv").toString())

    private fun readAll(source: ParallelHttpDataSource): ByteArray {
        val output = ByteArrayOutputStream()
        val next = ByteArray(11)
        while (true) {
            val length = source.read(next, 0, next.size)
            if (length == C.RESULT_END_OF_INPUT) return output.toByteArray()
            assertTrue(length > 0)
            output.write(next, 0, length)
        }
    }
}

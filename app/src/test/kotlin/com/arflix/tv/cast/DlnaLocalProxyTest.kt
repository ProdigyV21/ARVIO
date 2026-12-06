package com.arflix.tv.cast

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class DlnaLocalProxyTest {

    private val cleanups = mutableListOf<() -> Unit>()

    @After
    fun tearDown() {
        cleanups.asReversed().forEach { runCatching { it() } }
        cleanups.clear()
    }

    @Test
    fun findLanIpv4ForPeerPrefersMatchingSubnetAndExcludesVpnAndCellular() {
        val candidates = listOf(
            NetAddrCandidate(
                interfaceName = "tun0",
                address = InetAddress.getByName("10.8.0.2") as Inet4Address,
                prefixLength = 24,
                isUp = true,
                isLoopback = false,
                isPointToPoint = true,
            ),
            NetAddrCandidate(
                interfaceName = "wg0",
                address = InetAddress.getByName("192.168.1.99") as Inet4Address,
                prefixLength = 24,
                isUp = true,
                isLoopback = false,
                isPointToPoint = false,
            ),
            NetAddrCandidate(
                interfaceName = "rmnet_data0",
                address = InetAddress.getByName("10.120.5.4") as Inet4Address,
                prefixLength = 24,
                isUp = true,
                isLoopback = false,
                isPointToPoint = false,
            ),
            NetAddrCandidate(
                interfaceName = "wlan0",
                address = InetAddress.getByName("192.168.1.45") as Inet4Address,
                prefixLength = 24,
                isUp = true,
                isLoopback = false,
                isPointToPoint = false,
            ),
            NetAddrCandidate(
                interfaceName = "eth0",
                address = InetAddress.getByName("192.168.50.10") as Inet4Address,
                prefixLength = 24,
                isUp = true,
                isLoopback = false,
                isPointToPoint = false,
            ),
        )

        val picked = findLanIpv4ForPeer("192.168.50.88", candidates)
        assertEquals("192.168.50.10", picked?.hostAddress)

        val fallbackWifi = findLanIpv4ForPeer("172.16.0.10", candidates)
        assertEquals("192.168.1.45", fallbackWifi?.hostAddress)

        val onlyExcluded = candidates.take(3)
        assertNull(findLanIpv4ForPeer("192.168.1.20", onlyExcluded))
    }

    @Test
    fun headGetRangeRedirectHeadersAndExtensionlessMimeWorkEndToEnd() {
        val payload = ByteArray(256) { ((it * 7 + 13) and 0xFF).toByte() }
        val capturedHeaders = CopyOnWriteArrayList<Map<String, String>>()

        val server = startMockHttpServer { method, target, reqHeaders ->
            capturedHeaders.add(reqHeaders)
            when (target) {
                "/redirect" -> MockHttpResponse(
                    code = 302,
                    reason = "Found",
                    headers = listOf("Location" to "/d/ABC123", "Content-Length" to "0"),
                )
                "/d/ABC123" -> {
                    val range = reqHeaders["range"]
                    if (range != null && range.startsWith("bytes=")) {
                        val spec = range.removePrefix("bytes=")
                        val start = spec.substringBefore('-').toInt()
                        val end = spec.substringAfter('-').takeIf { it.isNotEmpty() }?.toInt()
                            ?: (payload.size - 1)
                        val clampedEnd = end.coerceAtMost(payload.size - 1)
                        val slice = payload.copyOfRange(start, clampedEnd + 1)
                        MockHttpResponse(
                            code = 206,
                            reason = "Partial Content",
                            headers = listOf(
                                "Content-Type" to "video/x-matroska",
                                "Content-Range" to "bytes $start-$clampedEnd/${payload.size}",
                                "Content-Length" to slice.size.toString(),
                                "Accept-Ranges" to "bytes",
                            ),
                            body = if (method == "HEAD") ByteArray(0) else slice,
                        )
                    } else {
                        MockHttpResponse(
                            code = 200,
                            reason = "OK",
                            headers = listOf(
                                "Content-Type" to "video/x-matroska",
                                "Content-Length" to payload.size.toString(),
                                "Accept-Ranges" to "bytes",
                            ),
                            body = if (method == "HEAD") ByteArray(0) else payload,
                        )
                    }
                }
                else -> MockHttpResponse(404, "Not Found", listOf("Content-Length" to "0"))
            }
        }

        val proxy = newLocalProxy()
        val proxied = proxy.startSession(
            upstreamUrl = "${server.baseUrl}/redirect",
            headers = mapOf("Authorization" to "Bearer secret123", "Referer" to "https://addon.example/"),
            fallbackMimeType = "video/mp4",
            peerHost = "127.0.0.1",
        )
        assertNotNull(proxied)
        proxied!!
        assertEquals("video/x-matroska", proxied.resolvedMimeType)
        assertTrue(proxied.proxyUrl.endsWith(".mkv"))
        assertEquals(payload.size.toLong(), proxied.contentLength)
        assertTrue(proxied.supportsRange)

        val client = OkHttpClient()
        // HEAD check
        client.newCall(Request.Builder().url(proxied.proxyUrl).head().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("video/x-matroska", resp.header("Content-Type"))
            assertEquals(payload.size.toString(), resp.header("Content-Length"))
            assertEquals("bytes", resp.header("Accept-Ranges"))
            assertEquals("Streaming", resp.header("transferMode.dlna.org"))
            assertTrue(resp.header("contentFeatures.dlna.org").orEmpty().contains("DLNA.ORG_OP=01"))
        }

        // Full GET check
        client.newCall(Request.Builder().url(proxied.proxyUrl).get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertArrayEquals(payload, resp.body?.bytes())
        }

        // Range GET check
        client.newCall(
            Request.Builder().url(proxied.proxyUrl).header("Range", "bytes=10-29").get().build()
        ).execute().use { resp ->
            assertEquals(206, resp.code)
            assertEquals("bytes 10-29/${payload.size}", resp.header("Content-Range"))
            assertArrayEquals(payload.copyOfRange(10, 30), resp.body?.bytes())
        }

        // Verify custom headers forwarded
        assertTrue(capturedHeaders.any {
            it["authorization"] == "Bearer secret123" && it["referer"] == "https://addon.example/"
        })

        // Wrong token returns 403
        val badUrl = proxied.proxyUrl.replace("/v/", "/v/wrong-")
        client.newCall(Request.Builder().url(badUrl).get().build()).execute().use { resp ->
            assertEquals(403, resp.code)
        }

        proxy.close()
        val afterClose = runCatching {
            client.newCall(Request.Builder().url(proxied.proxyUrl).head().build()).execute().close()
        }
        assertTrue(afterClose.isFailure)
    }

    @Test
    fun headRejectedUpstreamFallsBackToRangeZeroProbeAndSynthesizesHeadOk() {
        val payload = ByteArray(128) { it.toByte() }
        val server = startMockHttpServer { method, _, reqHeaders ->
            if (method == "HEAD") {
                MockHttpResponse(405, "Method Not Allowed", listOf("Content-Length" to "0"))
            } else {
                val range = reqHeaders["range"]
                if (range == "bytes=0-0") {
                    MockHttpResponse(
                        code = 206,
                        reason = "Partial Content",
                        headers = listOf(
                            "Content-Type" to "video/mp4",
                            "Content-Range" to "bytes 0-0/${payload.size}",
                            "Content-Length" to "1",
                            "Accept-Ranges" to "bytes",
                        ),
                        body = byteArrayOf(payload[0]),
                    )
                } else {
                    MockHttpResponse(
                        code = 200,
                        reason = "OK",
                        headers = listOf(
                            "Content-Type" to "video/mp4",
                            "Content-Length" to payload.size.toString(),
                        ),
                        body = payload,
                    )
                }
            }
        }

        val proxy = newLocalProxy()
        val proxied = proxy.startSession("${server.baseUrl}/stream", peerHost = "127.0.0.1")!!
        assertEquals("video/mp4", proxied.resolvedMimeType)
        assertEquals(payload.size.toLong(), proxied.contentLength)
        assertTrue(proxied.supportsRange)

        OkHttpClient().newCall(Request.Builder().url(proxied.proxyUrl).head().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals(payload.size.toString(), resp.header("Content-Length"))
            assertEquals("bytes", resp.header("Accept-Ranges"))
        }
    }

    @Test
    fun hlsPlaylistRewritesSegmentAndKeyUrlsAndPreservesBinarySegments() {
        val binarySegment = byteArrayOf(0x47, 0x40, 0x00, 0x10, 0x00, 0xFF.toByte(), 0x80.toByte(), 0x01)
        val keyBytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val server = startMockHttpServer { _, target, _ ->
            when {
                target == "/live/master.m3u8" -> {
                    val m3u8 = """
                        #EXTM3U
                        #EXT-X-VERSION:3
                        #EXT-X-KEY:METHOD=AES-128,URI="/keys/k1.bin"
                        #EXTINF:4.0,
                        seg1.ts?token=abc
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                    MockHttpResponse(
                        code = 200,
                        reason = "OK",
                        headers = listOf(
                            "Content-Type" to "application/vnd.apple.mpegurl",
                            "Content-Length" to m3u8.size.toString(),
                        ),
                        body = m3u8,
                    )
                }
                target == "/keys/k1.bin" -> MockHttpResponse(
                    code = 200,
                    reason = "OK",
                    headers = listOf(
                        "Content-Type" to "application/octet-stream",
                        "Content-Length" to keyBytes.size.toString(),
                    ),
                    body = keyBytes,
                )
                target == "/live/seg1.ts?token=abc" -> MockHttpResponse(
                    code = 200,
                    reason = "OK",
                    headers = listOf(
                        "Content-Type" to "video/mp2t",
                        "Content-Length" to binarySegment.size.toString(),
                    ),
                    body = binarySegment,
                )
                else -> MockHttpResponse(404, "Not Found", listOf("Content-Length" to "0"))
            }
        }

        val proxy = newLocalProxy()
        val proxied = proxy.startSession("${server.baseUrl}/live/master.m3u8", peerHost = "127.0.0.1")!!
        assertEquals("application/vnd.apple.mpegurl", proxied.resolvedMimeType)
        assertTrue(proxied.proxyUrl.endsWith(".m3u8"))

        val client = OkHttpClient()
        val rewritten = client.newCall(Request.Builder().url(proxied.proxyUrl).get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            resp.body!!.string()
        }
        val lines = rewritten.lines()
        val keyLine = lines.first { it.startsWith("#EXT-X-KEY:") }
        val keyProxyUrl = Regex("""URI="([^"]+)"""").find(keyLine)!!.groupValues[1]
        val segProxyUrl = lines.first { !it.startsWith("#") && it.isNotBlank() }

        assertTrue(keyProxyUrl.contains("/hls?u="))
        assertTrue(URLDecoder.decode(keyProxyUrl.substringAfter("u="), "UTF-8").endsWith("/keys/k1.bin"))
        assertTrue(segProxyUrl.contains("/hls?u="))
        assertTrue(URLDecoder.decode(segProxyUrl.substringAfter("u="), "UTF-8").endsWith("/live/seg1.ts?token=abc"))

        client.newCall(Request.Builder().url(keyProxyUrl).get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertArrayEquals(keyBytes, resp.body?.bytes())
        }
        client.newCall(Request.Builder().url(segProxyUrl).get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertArrayEquals(binarySegment, resp.body?.bytes())
        }
    }

    @Test
    fun sequentialSmallRangeRequestsCoalesceIntoSingleUpstreamStreamAndReuseLanKeepAlive() {
        val totalSize = 256 * 1024 // 256 KB
        val payload = ByteArray(totalSize) { ((it * 31 + 7) and 0xFF).toByte() }
        val upstreamGetCount = AtomicInteger(0)
        val upstreamHeadCount = AtomicInteger(0)

        val server = startMockHttpServer { method, _, reqHeaders ->
            if (method == "HEAD") {
                upstreamHeadCount.incrementAndGet()
                MockHttpResponse(
                    code = 200,
                    reason = "OK",
                    headers = listOf(
                        "Content-Type" to "video/x-matroska",
                        "Content-Length" to payload.size.toString(),
                        "Accept-Ranges" to "bytes",
                    ),
                )
            } else {
                upstreamGetCount.incrementAndGet()
                rangeResponse(payload, reqHeaders["range"])
            }
        }

        val proxy = newLocalProxy(
            readAheadConfig = DlnaReadAheadConfig(
                chunkSize = 16 * 1024,
                maxCachedChunks = 32,
                readAheadBytes = 256 * 1024L,
                resumePrefetchBytes = 128 * 1024L,
            ),
        )
        val proxied = proxy.startSession("${server.baseUrl}/movie.mkv", peerHost = "127.0.0.1")!!
        assertEquals(1, upstreamHeadCount.get())

        val client = OkHttpClient()
        // Repeat HEADs must be answered from probed metadata without hitting upstream again.
        repeat(3) {
            client.newCall(Request.Builder().url(proxied.proxyUrl).head().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals(totalSize.toString(), resp.header("Content-Length"))
                assertEquals("keep-alive", resp.header("Connection")?.lowercase())
            }
        }
        assertEquals(1, upstreamHeadCount.get())

        // Simulate a TV DLNA player reading 16 sequential 16 KB Range chunks.
        val chunk = 16 * 1024
        val reassembled = ByteArray(totalSize)
        var offset = 0
        while (offset < totalSize) {
            val end = (offset + chunk - 1).coerceAtMost(totalSize - 1)
            client.newCall(
                Request.Builder()
                    .url(proxied.proxyUrl)
                    .header("Range", "bytes=$offset-$end")
                    .get()
                    .build()
            ).execute().use { resp ->
                assertEquals(206, resp.code)
                assertEquals("bytes $offset-$end/$totalSize", resp.header("Content-Range"))
                assertEquals("keep-alive", resp.header("Connection")?.lowercase())
                val bytes = resp.body.bytes()
                System.arraycopy(bytes, 0, reassembled, offset, bytes.size)
            }
            offset += chunk
        }

        assertArrayEquals(payload, reassembled)
        assertEquals(
            "16 sequential small Range requests should coalesce into 1 upstream stream",
            1,
            upstreamGetCount.get(),
        )
    }

    @Test
    fun midStreamUpstreamDropAutomaticallyReconnectsWithoutFailingTvResponse() {
        val totalSize = 96 * 1024 // 96 KB
        val payload = ByteArray(totalSize) { ((it * 17 + 3) and 0xFF).toByte() }
        val getAttempts = AtomicInteger(0)

        val server = startRawMockHttpServer { method, _, reqHeaders, output ->
            if (method == "HEAD") {
                writeRawHeaders(
                    output,
                    200,
                    "OK",
                    listOf(
                        "Content-Type" to "video/mp4",
                        "Content-Length" to totalSize.toString(),
                        "Accept-Ranges" to "bytes",
                    ),
                )
                return@startRawMockHttpServer
            }
            val attempt = getAttempts.incrementAndGet()
            val range = reqHeaders["range"].orEmpty().removePrefix("bytes=")
            val start = range.substringBefore('-').toIntOrNull() ?: 0
            val end = range.substringAfter('-', "").toIntOrNull()?.coerceAtMost(totalSize - 1)
                ?: (totalSize - 1)
            val fullLen = end - start + 1
            writeRawHeaders(
                output,
                206,
                "Partial Content",
                listOf(
                    "Content-Type" to "video/mp4",
                    "Content-Range" to "bytes $start-$end/$totalSize",
                    "Content-Length" to fullLen.toString(),
                    "Accept-Ranges" to "bytes",
                ),
            )
            if (attempt == 1) {
                // Intentionally drop TCP socket after sending only 20 KB of the promised 96 KB.
                output.write(payload, start, minOf(20 * 1024, fullLen))
                output.flush()
            } else {
                output.write(payload, start, fullLen)
                output.flush()
            }
        }

        val proxy = newLocalProxy(
            readAheadConfig = DlnaReadAheadConfig(
                chunkSize = 16 * 1024,
                maxCachedChunks = 16,
                readAheadBytes = 96 * 1024L,
                retryBackoffBaseMs = 20L,
            ),
        )
        val proxied = proxy.startSession("${server.baseUrl}/video.mp4", peerHost = "127.0.0.1")!!

        val received = OkHttpClient()
            .newCall(Request.Builder().url(proxied.proxyUrl).get().build())
            .execute().use { resp ->
                assertEquals(200, resp.code)
                resp.body.bytes()
            }

        assertArrayEquals(payload, received)
        assertTrue("Expected upstream reconnect after mid-stream drop", getAttempts.get() >= 2)
    }

    @Test
    fun tailProbeCachesFooterWithoutKillingMainStreamAndBoundedEvictionHoldsCeiling() {
        val totalSize = 192 * 1024 // 12 chunks of 16 KB
        val payload = ByteArray(totalSize) { ((it * 13 + 5) and 0xFF).toByte() }
        val upstreamGetRanges = CopyOnWriteArrayList<String>()

        val server = startMockHttpServer { method, _, reqHeaders ->
            if (method == "HEAD") {
                MockHttpResponse(
                    code = 200,
                    reason = "OK",
                    headers = listOf(
                        "Content-Type" to "video/x-matroska",
                        "Content-Length" to totalSize.toString(),
                        "Accept-Ranges" to "bytes",
                    ),
                )
            } else {
                upstreamGetRanges.add(reqHeaders["range"].orEmpty())
                rangeResponse(payload, reqHeaders["range"])
            }
        }

        val maxChunks = 6
        val proxy = newLocalProxy(
            readAheadConfig = DlnaReadAheadConfig(
                chunkSize = 16 * 1024,
                maxCachedChunks = maxChunks,
                readAheadBytes = 48 * 1024L,
                resumePrefetchBytes = 32 * 1024L,
                forwardSkipReuseBytes = 16 * 1024L,
                smallProbeMaxBytes = 32 * 1024L,
            ),
        )
        val proxied = proxy.startSession("${server.baseUrl}/film.mkv", peerHost = "127.0.0.1")!!
        val client = OkHttpClient()

        // 1. Start reading head (triggers main worker at 0)
        client.newCall(
            Request.Builder().url(proxied.proxyUrl).header("Range", "bytes=0-16383").get().build()
        ).execute().use { resp ->
            assertEquals(206, resp.code)
            assertArrayEquals(payload.copyOfRange(0, 16384), resp.body.bytes())
        }

        // 2. Suffix range probe at EOF (MKV Cues)
        client.newCall(
            Request.Builder().url(proxied.proxyUrl).header("Range", "bytes=-8192").get().build()
        ).execute().use { resp ->
            assertEquals(206, resp.code)
            assertEquals("bytes ${totalSize - 8192}-${totalSize - 1}/$totalSize", resp.header("Content-Range"))
            assertArrayEquals(payload.copyOfRange(totalSize - 8192, totalSize), resp.body.bytes())
        }

        // 3. Repeat EOF probe must hit pinned tail cache in RAM (no extra upstream fetch)
        //    and must not push the main sequential worker past its read-ahead budget.
        val fetchesBeforeRepeatTail = upstreamGetRanges.size
        client.newCall(
            Request.Builder().url(proxied.proxyUrl).header("Range", "bytes=-4096").get().build()
        ).execute().use { resp ->
            assertEquals(206, resp.code)
            assertArrayEquals(payload.copyOfRange(totalSize - 4096, totalSize), resp.body.bytes())
        }
        assertEquals(fetchesBeforeRepeatTail, upstreamGetRanges.size)
        Thread.sleep(60)
        assertTrue(
            "Pinned tail RAM hit must not cause main worker (${proxy.activeWorkerCursorForTest()}) to drain the whole file",
            proxy.activeWorkerCursorForTest() < totalSize.toLong(),
        )

        // 4. Unsatisfiable range returns 416
        client.newCall(
            Request.Builder().url(proxied.proxyUrl).header("Range", "bytes=$totalSize-").get().build()
        ).execute().use { resp ->
            assertEquals(416, resp.code)
            assertEquals("bytes */$totalSize", resp.header("Content-Range"))
        }

        // 5. Stream entire file sequentially and verify chunk count stays within ceiling
        val full = client.newCall(Request.Builder().url(proxied.proxyUrl).get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            resp.body!!.bytes()
        }
        assertArrayEquals(payload, full)
        assertTrue(
            "Cached chunks (${proxy.activeCachedChunkCountForTest()}) must not exceed ceiling ($maxChunks)",
            proxy.activeCachedChunkCountForTest() <= maxChunks,
        )
    }

    @Test
    fun expiredRedirectTargetFallsBackToOriginUrlAndRefreshes() {
        val totalSize = 32 * 1024
        val payload = ByteArray(totalSize) { ((it * 19 + 1) and 0xFF).toByte() }
        val redirectGeneration = AtomicInteger(0)

        val server = startMockHttpServer { method, target, reqHeaders ->
            when (target) {
                "/entry" -> {
                    val gen = redirectGeneration.incrementAndGet()
                    MockHttpResponse(
                        code = 302,
                        reason = "Found",
                        headers = listOf("Location" to "/cdn/v$gen/movie.mp4", "Content-Length" to "0"),
                    )
                }
                "/cdn/v1/movie.mp4" -> {
                    if (method == "HEAD") {
                        MockHttpResponse(
                            code = 200,
                            reason = "OK",
                            headers = listOf(
                                "Content-Type" to "video/mp4",
                                "Content-Length" to totalSize.toString(),
                                "Accept-Ranges" to "bytes",
                            ),
                        )
                    } else {
                        // Simulate signed CDN token expiring right after initial probe.
                        MockHttpResponse(403, "Forbidden", listOf("Content-Length" to "0"))
                    }
                }
                "/cdn/v2/movie.mp4" -> rangeResponse(payload, reqHeaders["range"])
                else -> MockHttpResponse(404, "Not Found", listOf("Content-Length" to "0"))
            }
        }

        val proxy = newLocalProxy(
            readAheadConfig = DlnaReadAheadConfig(
                chunkSize = 16 * 1024,
                maxCachedChunks = 8,
                readAheadBytes = 32 * 1024L,
                retryBackoffBaseMs = 20L,
            ),
        )
        val proxied = proxy.startSession("${server.baseUrl}/entry", peerHost = "127.0.0.1")!!
        val received = OkHttpClient().newCall(Request.Builder().url(proxied.proxyUrl).get().build()).execute().use { resp ->
            assertEquals(200, resp.code)
            resp.body!!.bytes()
        }
        assertArrayEquals(payload, received)
        assertEquals(2, redirectGeneration.get())
    }

    private fun rangeResponse(payload: ByteArray, range: String?): MockHttpResponse {
        if (range != null && range.startsWith("bytes=")) {
            val spec = range.removePrefix("bytes=")
            val start = spec.substringBefore('-').toInt()
            val end = spec.substringAfter('-').takeIf { it.isNotEmpty() }?.toInt()
                ?: (payload.size - 1)
            val clampedEnd = end.coerceAtMost(payload.size - 1)
            val slice = payload.copyOfRange(start, clampedEnd + 1)
            return MockHttpResponse(
                code = 206,
                reason = "Partial Content",
                headers = listOf(
                    "Content-Type" to "video/x-matroska",
                    "Content-Range" to "bytes $start-$clampedEnd/${payload.size}",
                    "Content-Length" to slice.size.toString(),
                    "Accept-Ranges" to "bytes",
                ),
                body = slice,
            )
        }
        return MockHttpResponse(
            code = 200,
            reason = "OK",
            headers = listOf(
                "Content-Type" to "video/x-matroska",
                "Content-Length" to payload.size.toString(),
                "Accept-Ranges" to "bytes",
            ),
            body = payload,
        )
    }

    private fun writeRawHeaders(
        out: java.io.OutputStream,
        code: Int,
        reason: String,
        headers: List<Pair<String, String>>,
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $code $reason\r\n")
        for ((k, v) in headers) sb.append("$k: $v\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun startRawMockHttpServer(
        handler: (method: String, target: String, headers: Map<String, String>, out: java.io.OutputStream) -> Unit,
    ): RunningServer {
        val ss = ServerSocket(0)
        val pool = Executors.newCachedThreadPool()
        val stopped = AtomicBoolean(false)
        Thread {
            while (!stopped.get() && !ss.isClosed) {
                val client: Socket = try {
                    ss.accept()
                } catch (_: IOException) {
                    break
                }
                pool.execute {
                    client.use { s ->
                        val input = BufferedInputStream(s.getInputStream())
                        val reqLine = readLine(input) ?: return@execute
                        val parts = reqLine.split(' ')
                        if (parts.size < 2) return@execute
                        val headers = LinkedHashMap<String, String>()
                        while (true) {
                            val line = readLine(input) ?: break
                            if (line.isEmpty()) break
                            val idx = line.indexOf(':')
                            if (idx > 0) {
                                headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                            }
                        }
                        runCatching { handler(parts[0], parts[1], headers, s.getOutputStream()) }
                    }
                }
            }
        }.apply { isDaemon = true }.start()

        val server = RunningServer("http://127.0.0.1:${ss.localPort}", ss, pool)
        cleanups.add {
            stopped.set(true)
            server.stop()
        }
        return server
    }

    private fun newLocalProxy(
        readAheadConfig: DlnaReadAheadConfig = DlnaReadAheadConfig(),
    ): DlnaLocalProxy {
        val proxy = DlnaLocalProxy(
            httpClient = OkHttpClient.Builder().followRedirects(true).followSslRedirects(true).build(),
            lanIpProvider = { InetAddress.getByName("127.0.0.1") as Inet4Address },
            fallbackUserAgentProvider = { "TestAgent/1.0" },
            readAheadConfig = readAheadConfig,
        )
        cleanups.add { proxy.close() }
        return proxy
    }

    private data class MockHttpResponse(
        val code: Int,
        val reason: String,
        val headers: List<Pair<String, String>>,
        val body: ByteArray = ByteArray(0),
    )

    private class RunningServer(
        val baseUrl: String,
        private val socket: ServerSocket,
        private val pool: java.util.concurrent.ExecutorService,
    ) {
        fun stop() {
            runCatching { socket.close() }
            runCatching { pool.shutdownNow() }
        }
    }

    private fun startMockHttpServer(
        handler: (method: String, target: String, headers: Map<String, String>) -> MockHttpResponse,
    ): RunningServer {
        val ss = ServerSocket(0)
        val pool = Executors.newCachedThreadPool()
        val stopped = AtomicBoolean(false)
        Thread {
            while (!stopped.get() && !ss.isClosed) {
                val client: Socket = try {
                    ss.accept()
                } catch (_: IOException) {
                    break
                }
                pool.execute {
                    client.use { s ->
                        val input = BufferedInputStream(s.getInputStream())
                        val reqLine = readLine(input) ?: return@execute
                        val parts = reqLine.split(' ')
                        if (parts.size < 2) return@execute
                        val headers = LinkedHashMap<String, String>()
                        while (true) {
                            val line = readLine(input) ?: break
                            if (line.isEmpty()) break
                            val idx = line.indexOf(':')
                            if (idx > 0) {
                                headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                            }
                        }
                        val resp = handler(parts[0], parts[1], headers)
                        val out = s.getOutputStream()
                        val sb = StringBuilder()
                        sb.append("HTTP/1.1 ${resp.code} ${resp.reason}\r\n")
                        for ((k, v) in resp.headers) {
                            sb.append("$k: $v\r\n")
                        }
                        sb.append("Connection: close\r\n\r\n")
                        out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                        if (resp.body.isNotEmpty()) out.write(resp.body)
                        out.flush()
                    }
                }
            }
        }.apply { isDaemon = true }.start()

        val server = RunningServer("http://127.0.0.1:${ss.localPort}", ss, pool)
        cleanups.add {
            stopped.set(true)
            server.stop()
        }
        return server
    }

    private fun readLine(input: BufferedInputStream): String? {
        val buf = ByteArray(4096)
        var len = 0
        var prevCr = false
        while (len < buf.size) {
            val b = input.read()
            if (b == -1) return if (len == 0) null else String(buf, 0, len, Charsets.ISO_8859_1)
            if (b == '\n'.code) {
                val end = if (prevCr && len > 0) len - 1 else len
                return String(buf, 0, end, Charsets.ISO_8859_1)
            }
            prevCr = b == '\r'.code
            buf[len++] = b.toByte()
        }
        return String(buf, 0, len, Charsets.ISO_8859_1)
    }
}

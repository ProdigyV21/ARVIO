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

    private fun newLocalProxy(): DlnaLocalProxy {
        val proxy = DlnaLocalProxy(
            httpClient = OkHttpClient.Builder().followRedirects(true).followSslRedirects(true).build(),
            lanIpProvider = { InetAddress.getByName("127.0.0.1") as Inet4Address },
            fallbackUserAgentProvider = { "TestAgent/1.0" },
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

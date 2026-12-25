package com.arflix.tv.cast

import android.util.Log
import com.arflix.tv.network.OkHttpProvider
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal data class NetAddrCandidate(
    val interfaceName: String,
    val address: Inet4Address,
    val prefixLength: Short,
    val isUp: Boolean,
    val isLoopback: Boolean,
    val isPointToPoint: Boolean,
)

internal val DLNA_EXCLUDED_INTERFACE_REGEX = Regex(
    "^(tun|tap|ppp|wg|utun|rmnet|ccmni|pdp|v4-rmnet|dummy|lo|ipsec|sit).*",
    RegexOption.IGNORE_CASE,
)

private val LAN_PREFERRED_INTERFACE_REGEX = Regex(
    "^(wlan|eth|ap|swlan|en).*",
    RegexOption.IGNORE_CASE,
)

/**
 * Selects the phone's Wi-Fi / LAN IPv4 address reachable by [peerHost] (the DLNA TV),
 * ignoring VPN tunnels (tun/wg/ppp) and cellular interfaces (rmnet/ccmni).
 */
internal fun findLanIpv4ForPeer(
    peerHost: String?,
    candidates: List<NetAddrCandidate>,
): Inet4Address? {
    val valid = candidates.filter { c ->
        c.isUp &&
            !c.isLoopback &&
            !c.isPointToPoint &&
            !c.address.isLoopbackAddress &&
            !c.address.isLinkLocalAddress &&
            !c.address.isMulticastAddress &&
            !DLNA_EXCLUDED_INTERFACE_REGEX.matches(c.interfaceName)
    }
    if (valid.isEmpty()) return null

    val peerAddr = peerHost?.trim()?.takeIf { it.isNotEmpty() }?.let { host ->
        runCatching { InetAddress.getByName(host) as? Inet4Address }.getOrNull()
    }
    if (peerAddr != null) {
        valid.firstOrNull { sameIpv4Subnet(it.address, it.prefixLength, peerAddr) }?.let {
            return it.address
        }
    }

    valid.firstOrNull {
        it.address.isSiteLocalAddress && LAN_PREFERRED_INTERFACE_REGEX.matches(it.interfaceName)
    }?.let { return it.address }

    valid.firstOrNull { it.address.isSiteLocalAddress }?.let { return it.address }

    valid.firstOrNull { LAN_PREFERRED_INTERFACE_REGEX.matches(it.interfaceName) }?.let {
        return it.address
    }

    return valid.firstOrNull()?.address
}

internal fun sameIpv4Subnet(a: Inet4Address, prefixLength: Short, b: Inet4Address): Boolean {
    val prefix = prefixLength.toInt()
    if (prefix !in 1..32) return false
    val mask = if (prefix == 32) -1 else (-1 shl (32 - prefix))
    return (ipv4ToInt(a) and mask) == (ipv4ToInt(b) and mask)
}

private fun ipv4ToInt(addr: Inet4Address): Int {
    val bytes = addr.address
    return ((bytes[0].toInt() and 0xFF) shl 24) or
        ((bytes[1].toInt() and 0xFF) shl 16) or
        ((bytes[2].toInt() and 0xFF) shl 8) or
        (bytes[3].toInt() and 0xFF)
}

internal fun enumerateLanCandidates(): List<NetAddrCandidate> {
    val out = ArrayList<NetAddrCandidate>()
    val interfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return out
    while (interfaces.hasMoreElements()) {
        val nif = interfaces.nextElement()
        val up = runCatching { nif.isUp }.getOrDefault(false)
        val loopback = runCatching { nif.isLoopback }.getOrDefault(false)
        val p2p = runCatching { nif.isPointToPoint }.getOrDefault(false)
        val name = nif.name.orEmpty()
        for (ia in nif.interfaceAddresses) {
            val addr = ia.address as? Inet4Address ?: continue
            out.add(
                NetAddrCandidate(
                    interfaceName = name,
                    address = addr,
                    prefixLength = ia.networkPrefixLength,
                    isUp = up,
                    isLoopback = loopback,
                    isPointToPoint = p2p,
                )
            )
        }
    }
    return out
}

internal fun isVpnOrVirtualInterface(nif: NetworkInterface): Boolean {
    val up = runCatching { nif.isUp }.getOrDefault(false)
    val loopback = runCatching { nif.isLoopback }.getOrDefault(false)
    val p2p = runCatching { nif.isPointToPoint }.getOrDefault(false)
    return !up || loopback || p2p || DLNA_EXCLUDED_INTERFACE_REGEX.matches(nif.name.orEmpty())
}

internal data class DlnaReadAheadConfig(
    val chunkSize: Int = DlnaReadAheadBuffer.DEFAULT_CHUNK_SIZE,
    val maxCachedChunks: Int = DlnaReadAheadBuffer.defaultMaxCachedChunks(),
    val readAheadBytes: Long = DlnaReadAheadBuffer.DEFAULT_READ_AHEAD_BYTES,
    val resumePrefetchBytes: Long = DlnaReadAheadBuffer.DEFAULT_RESUME_PREFETCH_BYTES,
    val forwardSkipReuseBytes: Long = DlnaReadAheadBuffer.DEFAULT_FORWARD_SKIP_REUSE_BYTES,
    val smallProbeMaxBytes: Long = DlnaReadAheadBuffer.DEFAULT_SMALL_PROBE_MAX_BYTES,
    val idleFullCloseMs: Long = DlnaReadAheadBuffer.DEFAULT_IDLE_FULL_CLOSE_MS,
    val maxUpstreamRetries: Int = DlnaReadAheadBuffer.DEFAULT_MAX_UPSTREAM_RETRIES,
    val retryBackoffBaseMs: Long = DlnaReadAheadBuffer.DEFAULT_RETRY_BACKOFF_BASE_MS,
)

/**
 * Lightweight local HTTP/1.1 streaming relay running on the phone's Wi-Fi LAN IP.
 *
 * Why this exists:
 * 1. When the phone uses a VPN and the TV does not, sending the upstream Debrid/CDN URL to the TV
 *    fails because the TV cannot reach the URL directly. Relaying through the phone carries all
 *    traffic over the phone's VPN tunnel while serving plain HTTP over the local Wi-Fi to the TV.
 * 2. Smart TVs often reject HTTPS, 302 redirects, custom Request headers (Authorization/Referer),
 *    extensionless URLs (defaulting to video/mp4 for MKVs), or localhost proxy streams.
 * 3. Seekable streams are decoupled through a bounded sliding-window [DlnaReadAheadBuffer] and
 *    HTTP/1.1 keep-alive so small TV Range chunks do not pay a VPN round-trip per chunk.
 */
class DlnaLocalProxy internal constructor(
    private val httpClient: OkHttpClient = defaultStreamingClient(),
    private val lanIpProvider: (String?) -> Inet4Address? = { peerHost ->
        findLanIpv4ForPeer(peerHost, enumerateLanCandidates())
    },
    private val fallbackUserAgentProvider: () -> String = { OkHttpProvider.userAgent },
    private val readAheadConfig: DlnaReadAheadConfig = DlnaReadAheadConfig(),
) : Closeable {

    constructor(
        httpClient: OkHttpClient = defaultStreamingClient(),
        lanIpProvider: (String?) -> Inet4Address? = { peerHost ->
            findLanIpv4ForPeer(peerHost, enumerateLanCandidates())
        },
        fallbackUserAgentProvider: () -> String = { OkHttpProvider.userAgent },
    ) : this(
        httpClient = httpClient,
        lanIpProvider = lanIpProvider,
        fallbackUserAgentProvider = fallbackUserAgentProvider,
        readAheadConfig = DlnaReadAheadConfig(),
    )

    data class ProxiedMedia(
        val proxyUrl: String,
        val resolvedMimeType: String,
        val supportsRange: Boolean,
        val contentLength: Long?,
    )

    private class Session(
        val token: String,
        val originUrl: String,
        @Volatile var upstreamUrl: String,
        val headers: Map<String, String>,
        @Volatile var resolvedMimeType: String,
        @Volatile var probedContentLength: Long?,
        @Volatile var supportsRange: Boolean,
        val isHls: Boolean,
        val proxyBaseUrl: String,
    ) {
        @Volatile var readAheadBuffer: DlnaReadAheadBuffer? = null
        @Volatile var readAheadDisabled: Boolean = false
        private val bufferLock = Any()

        fun getOrCreateBuffer(
            httpClient: OkHttpClient,
            executor: ExecutorService,
            config: DlnaReadAheadConfig,
            headerApplier: (Request.Builder, Map<String, String>) -> Unit,
        ): DlnaReadAheadBuffer? {
            if (isHls || !supportsRange || readAheadDisabled) return null
            val len = probedContentLength?.takeIf { it > 0L } ?: return null
            readAheadBuffer?.let { return it }
            synchronized(bufferLock) {
                if (isHls || !supportsRange || readAheadDisabled) return null
                readAheadBuffer?.let { return it }
                return DlnaReadAheadBuffer(
                    totalLength = len,
                    httpClient = httpClient,
                    executor = executor,
                    urlProvider = { upstreamUrl },
                    onUrlExpired = { failedUrl ->
                        if (failedUrl != originUrl) {
                            upstreamUrl = originUrl
                            originUrl
                        } else {
                            null
                        }
                    },
                    onUrlResolved = { resolvedUrl ->
                        upstreamUrl = resolvedUrl
                    },
                    headerApplier = { builder -> headerApplier(builder, headers) },
                    chunkSize = config.chunkSize,
                    maxCachedChunks = config.maxCachedChunks,
                    readAheadBytes = config.readAheadBytes,
                    resumePrefetchBytes = config.resumePrefetchBytes,
                    forwardSkipReuseBytes = config.forwardSkipReuseBytes,
                    smallProbeMaxBytes = config.smallProbeMaxBytes,
                    idleFullCloseMs = config.idleFullCloseMs,
                    maxUpstreamRetries = config.maxUpstreamRetries,
                    retryBackoffBaseMs = config.retryBackoffBaseMs,
                ).also { readAheadBuffer = it }
            }
        }

        fun disableReadAhead() {
            synchronized(bufferLock) {
                readAheadDisabled = true
                supportsRange = false
                runCatching { readAheadBuffer?.close() }
                readAheadBuffer = null
            }
        }

        fun closeBuffer() {
            synchronized(bufferLock) {
                runCatching { readAheadBuffer?.close() }
                readAheadBuffer = null
            }
        }
    }

    private val closed = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private val activeCalls = ConcurrentHashMap.newKeySet<Call>()
    @Volatile private var activeSession: Session? = null

    fun startSession(
        upstreamUrl: String,
        headers: Map<String, String> = emptyMap(),
        fallbackMimeType: String = "video/mp4",
        peerHost: String? = null,
    ): ProxiedMedia? {
        if (closed.get()) return null
        val lanIp = lanIpProvider(peerHost) ?: return null
        val lanHost = lanIp.hostAddress ?: return null

        val socket = ensureServerSocket()
        val port = socket.localPort
        val token = UUID.randomUUID().toString().replace("-", "")

        val probe = probeUpstream(upstreamUrl, headers, fallbackMimeType)
        val effectiveMime = probe.mimeType
        val isHls = isHlsMimeOrUrl(effectiveMime, probe.effectiveUrl) ||
            isHlsMimeOrUrl(effectiveMime, upstreamUrl)
        val ext = extensionForMimeOrUrl(effectiveMime, probe.dispositionFilename, probe.effectiveUrl)
        val proxyBaseUrl = "http://$lanHost:$port/v/$token"
        val proxyUrl = "$proxyBaseUrl/stream$ext"

        val previous = activeSession
        val newSession = Session(
            token = token,
            originUrl = upstreamUrl,
            upstreamUrl = probe.effectiveUrl,
            headers = sanitizeUpstreamHeaders(headers),
            resolvedMimeType = effectiveMime,
            probedContentLength = probe.contentLength,
            supportsRange = probe.supportsRange,
            isHls = isHls,
            proxyBaseUrl = proxyBaseUrl,
        )
        activeSession = newSession
        previous?.closeBuffer()

        return ProxiedMedia(
            proxyUrl = proxyUrl,
            resolvedMimeType = effectiveMime,
            supportsRange = probe.supportsRange,
            contentLength = probe.contentLength,
        )
    }

    internal fun activeCachedChunkCountForTest(): Int =
        activeSession?.readAheadBuffer?.cachedChunkCountForTest() ?: 0

    internal fun activeWorkerCursorForTest(): Long =
        activeSession?.readAheadBuffer?.workerCursorForTest() ?: -1L

    private fun ensureServerSocket(): ServerSocket {
        serverSocket?.takeIf { !it.isClosed }?.let { return it }
        synchronized(this) {
            serverSocket?.takeIf { !it.isClosed }?.let { return it }
            val ss = ServerSocket(0).apply { reuseAddress = true }
            serverSocket = ss
            val pool = Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "dlna-proxy-worker").apply { isDaemon = true }
            }
            executor = pool
            val acceptor = Thread({
                while (!closed.get() && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: IOException) {
                        break
                    }
                    if (closed.get()) {
                        runCatching { client.close() }
                        break
                    }
                    runCatching {
                        pool.execute { handleClient(client) }
                    }.onFailure {
                        runCatching { client.close() }
                    }
                }
            }, "dlna-proxy-accept").apply { isDaemon = true }
            acceptor.start()
            return ss
        }
    }

    private data class ProbeResult(
        val effectiveUrl: String,
        val mimeType: String,
        val contentLength: Long?,
        val supportsRange: Boolean,
        val dispositionFilename: String?,
    )

    private fun probeUpstream(
        upstreamUrl: String,
        headers: Map<String, String>,
        fallbackMimeType: String,
    ): ProbeResult {
        val looksHls = isHlsMimeOrUrl(fallbackMimeType, upstreamUrl)
        if (looksHls) {
            return ProbeResult(
                effectiveUrl = upstreamUrl,
                mimeType = "application/vnd.apple.mpegurl",
                contentLength = null,
                supportsRange = false,
                dispositionFilename = null,
            )
        }
        val probeClient = httpClient.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

        val cleanedHeaders = sanitizeUpstreamHeaders(headers)

        fun runProbe(method: String, rangeZero: Boolean): ProbeResult? {
            val reqBuilder = Request.Builder().url(upstreamUrl)
            applyUpstreamHeaders(reqBuilder, cleanedHeaders)
            if (rangeZero) reqBuilder.header("Range", "bytes=0-0")
            if (method == "HEAD") reqBuilder.head() else reqBuilder.get()

            val call = probeClient.newCall(reqBuilder.build())
            return try {
                call.execute().use { resp ->
                    val code = resp.code
                    if (method == "HEAD" && (code == 403 || code == 405 || code == 501)) {
                        return null
                    }
                    if (!resp.isSuccessful && code != 206) {
                        return null
                    }
                    val finalUrl = resp.request.url.toString()
                    val dispositionName = parseContentDispositionFilename(resp.header("Content-Disposition"))
                    val headerMime = normalizeMime(resp.header("Content-Type"))
                    val mime = headerMime
                        ?: inferMimeFromPath(dispositionName)
                        ?: inferMimeFromPath(finalUrl)
                        ?: inferMimeFromPath(upstreamUrl)
                        ?: fallbackMimeType
                    val totalLength = parseTotalLength(
                        code = code,
                        contentLengthHeader = resp.header("Content-Length"),
                        contentRangeHeader = resp.header("Content-Range"),
                    )
                    val acceptRanges = resp.header("Accept-Ranges").orEmpty()
                    val supportsRange = when {
                        code == 206 -> true
                        acceptRanges.contains("bytes", ignoreCase = true) -> true
                        acceptRanges.equals("none", ignoreCase = true) -> false
                        else -> true
                    }
                    if (method == "GET" && code == 200) {
                        // Cancel immediately so a full 200 OK body on a large file isn't drained.
                        call.cancel()
                    } else {
                        // Drain 0-1 byte body cleanly so OkHttp keeps the warm TLS/TCP socket pooled.
                        runCatching { resp.body?.bytes() }
                    }
                    ProbeResult(
                        effectiveUrl = finalUrl,
                        mimeType = mime,
                        contentLength = totalLength,
                        supportsRange = supportsRange,
                        dispositionFilename = dispositionName,
                    )
                }
            } catch (_: IOException) {
                runCatching { call.cancel() }
                null
            }
        }

        val headProbe = runProbe("HEAD", rangeZero = false)
        if (headProbe != null && headProbe.contentLength != null) {
            return headProbe
        }
        val rangeProbe = runProbe("GET", rangeZero = true)
        if (rangeProbe != null) {
            return rangeProbe
        }
        return headProbe ?: ProbeResult(
            effectiveUrl = upstreamUrl,
            mimeType = inferMimeFromPath(upstreamUrl) ?: fallbackMimeType,
            contentLength = null,
            supportsRange = true,
            dispositionFilename = null,
        )
    }

    private sealed class ReadAheadServeResult {
        data class Done(val keepAlive: Boolean) : ReadAheadServeResult()
        data object FallbackDirect : ReadAheadServeResult()
    }

    private fun handleClient(socket: Socket) {
        var call: Call? = null
        try {
            socket.tcpNoDelay = true
            runCatching { socket.sendBufferSize = LAN_SEND_BUFFER_BYTES }
            val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
            val output = socket.getOutputStream()

            var handledCount = 0
            while (!closed.get() && handledCount < MAX_KEEP_ALIVE_REQUESTS) {
                socket.soTimeout = KEEP_ALIVE_IDLE_TIMEOUT_MS
                val request = try {
                    readHttpRequest(input)
                } catch (_: SocketTimeoutException) {
                    return
                } ?: return
                handledCount++

                val clientWantsKeepAlive = request.httpVersion.equals("HTTP/1.1", ignoreCase = true) &&
                    !request.headers["connection"].orEmpty().contains("close", ignoreCase = true) &&
                    handledCount < MAX_KEEP_ALIVE_REQUESTS

                if (request.method == "OPTIONS") {
                    writeSimpleStatus(
                        output = output,
                        code = 200,
                        reason = "OK",
                        extra = mapOf("Allow" to "GET, HEAD, OPTIONS", "Content-Length" to "0"),
                        keepAlive = clientWantsKeepAlive,
                    )
                    if (!clientWantsKeepAlive) return
                    continue
                }
                if (request.method != "GET" && request.method != "HEAD") {
                    writeSimpleStatus(
                        output = output,
                        code = 405,
                        reason = "Method Not Allowed",
                        extra = mapOf("Content-Length" to "0"),
                        keepAlive = false,
                    )
                    return
                }

                val session = activeSession
                if (session == null) {
                    writeSimpleStatus(
                        output = output,
                        code = 404,
                        reason = "Not Found",
                        extra = mapOf("Content-Length" to "0"),
                        keepAlive = false,
                    )
                    return
                }

                val pathOnly = request.target.substringBefore('?')
                val query = request.target.substringAfter('?', "")
                val prefix = "/v/${session.token}/"
                if (!pathOnly.startsWith(prefix)) {
                    writeSimpleStatus(
                        output = output,
                        code = 403,
                        reason = "Forbidden",
                        extra = mapOf("Content-Length" to "0"),
                        keepAlive = false,
                    )
                    return
                }
                val subPath = pathOnly.removePrefix(prefix)
                val isMainStream = subPath == "stream" || subPath.startsWith("stream.")

                // Fast-path HEAD for the main stream when metadata was already probed: zero VPN RTT.
                if (request.method == "HEAD" && isMainStream && session.probedContentLength != null) {
                    val keep = clientWantsKeepAlive
                    writeMainMetadataHeaders(output, session, keepAlive = keep)
                    if (!keep) return
                    continue
                }

                // Buffered read-ahead path for seekable progressive main streams (MKV/MP4/TS/etc.).
                val pool = executor
                if (request.method == "GET" && isMainStream && pool != null) {
                    val buffer = session.getOrCreateBuffer(
                        httpClient = httpClient,
                        executor = pool,
                        config = readAheadConfig,
                        headerApplier = ::applyUpstreamHeaders,
                    )
                    val totalLength = session.probedContentLength
                    if (buffer != null && totalLength != null && totalLength > 0L) {
                        when (val parsedRange = parseHttpRange(request.headers["range"], totalLength)) {
                            ParsedRange.Unsatisfiable -> {
                                writeSimpleStatus(
                                    output = output,
                                    code = 416,
                                    reason = "Range Not Satisfiable",
                                    extra = mapOf(
                                        "Content-Range" to "bytes */$totalLength",
                                        "Content-Length" to "0",
                                    ),
                                    keepAlive = clientWantsKeepAlive,
                                )
                                if (!clientWantsKeepAlive) return
                                continue
                            }
                            ParsedRange.MultiRangeUnsupported -> {
                                // Fall through to direct upstream proxy for exotic multipart ranges.
                            }
                            is ParsedRange.Satisfiable -> {
                                // Disable socket read timeout while streaming body so paused TVs do not timeout.
                                socket.soTimeout = 0
                                when (
                                    val res = serveFromReadAhead(
                                        session = session,
                                        buffer = buffer,
                                        range = parsedRange,
                                        totalLength = totalLength,
                                        output = output,
                                        clientWantsKeepAlive = clientWantsKeepAlive,
                                    )
                                ) {
                                    is ReadAheadServeResult.Done -> {
                                        if (!res.keepAlive) return
                                        continue
                                    }
                                    ReadAheadServeResult.FallbackDirect -> {
                                        // Upstream ignored Range; fall through to direct pass-through.
                                    }
                                }
                            }
                        }
                    }
                }

                val targetUrl: String = when {
                    isMainStream -> session.upstreamUrl
                    subPath == "hls" && session.isHls -> {
                        val encoded = query.split('&')
                            .firstOrNull { it.startsWith("u=") }
                            ?.removePrefix("u=")
                            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
                        val parsed = encoded?.toHttpUrlOrNull()
                        if (parsed == null || (parsed.scheme != "http" && parsed.scheme != "https")) {
                            writeSimpleStatus(
                                output = output,
                                code = 400,
                                reason = "Bad Request",
                                extra = mapOf("Content-Length" to "0"),
                                keepAlive = false,
                            )
                            return
                        }
                        parsed.toString()
                    }
                    else -> {
                        writeSimpleStatus(
                            output = output,
                            code = 404,
                            reason = "Not Found",
                            extra = mapOf("Content-Length" to "0"),
                            keepAlive = false,
                        )
                        return
                    }
                }

                // Disable socket read timeout while streaming body so paused TVs do not timeout reads.
                socket.soTimeout = 0

                val keepAliveAfterDirect = proxyDirectUpstream(
                    request = request,
                    session = session,
                    isMainStream = isMainStream,
                    initialTargetUrl = targetUrl,
                    output = output,
                    clientWantsKeepAlive = clientWantsKeepAlive,
                    onActiveCallChanged = { call = it },
                )
                if (!keepAliveAfterDirect) return
            }
        } catch (e: SocketTimeoutException) {
            Log.d(TAG, "Client read timed out: ${e.message}")
        } catch (e: IOException) {
            runCatching { call?.cancel() }
            Log.d(TAG, "Proxy request ended: ${e.message}")
        } catch (t: Throwable) {
            runCatching { call?.cancel() }
            Log.w(TAG, "Proxy request error", t)
        } finally {
            call?.let { activeCalls.remove(it) }
            runCatching { socket.close() }
        }
    }

    private fun writeMainMetadataHeaders(
        output: OutputStream,
        session: Session,
        keepAlive: Boolean,
    ) {
        val headers = ArrayList<Pair<String, String>>(9)
        headers.add("Content-Type" to session.resolvedMimeType)
        session.probedContentLength?.takeIf { it >= 0L }?.let {
            headers.add("Content-Length" to it.toString())
        }
        headers.add("Accept-Ranges" to if (session.supportsRange) "bytes" else "none")
        headers.add("transferMode.dlna.org" to "Streaming")
        headers.add("contentFeatures.dlna.org" to dlnaFeaturesHeader(session.supportsRange))
        headers.add("Cache-Control" to "no-store")
        appendConnectionHeaders(headers, keepAlive)
        writeResponseHeaders(output, 200, "OK", headers)
    }

    private fun serveFromReadAhead(
        session: Session,
        buffer: DlnaReadAheadBuffer,
        range: ParsedRange.Satisfiable,
        totalLength: Long,
        output: OutputStream,
        clientWantsKeepAlive: Boolean,
    ): ReadAheadServeResult {
        val start = range.start
        val end = range.end
        val contentLength = end - start + 1L
        val code = if (range.isPartial) 206 else 200
        val reason = httpReason(code)

        fun buildHeaders(keepAlive: Boolean): List<Pair<String, String>> {
            val headers = ArrayList<Pair<String, String>>(9)
            headers.add("Content-Type" to session.resolvedMimeType)
            headers.add("Content-Length" to contentLength.toString())
            if (range.isPartial) {
                headers.add("Content-Range" to "bytes $start-$end/$totalLength")
            }
            headers.add("Accept-Ranges" to "bytes")
            headers.add("transferMode.dlna.org" to "Streaming")
            headers.add("contentFeatures.dlna.org" to dlnaFeaturesHeader(true))
            headers.add("Cache-Control" to "no-store")
            appendConnectionHeaders(headers, keepAlive)
            return headers
        }

        // Fast small out-of-window probe (e.g. MKV Cues / MP4 trailing moov) without disturbing main worker.
        if (range.isPartial && buffer.shouldServeAsSmallProbe(start, end)) {
            val probeBytes = try {
                buffer.fetchSmallProbe(start, end)
            } catch (_: DlnaReadAheadBuffer.RangeNotSupportedByUpstreamException) {
                session.disableReadAhead()
                return ReadAheadServeResult.FallbackDirect
            } catch (e: IOException) {
                Log.d(TAG, "Small probe fetch failed: ${e.message}")
                writeSimpleStatus(output, 502, "Bad Gateway", mapOf("Content-Length" to "0"), keepAlive = false)
                return ReadAheadServeResult.Done(keepAlive = false)
            }
            val exactMatch = probeBytes.size.toLong() == contentLength
            val keep = clientWantsKeepAlive && exactMatch
            val headers = ArrayList<Pair<String, String>>(9)
            headers.add("Content-Type" to session.resolvedMimeType)
            headers.add("Content-Length" to probeBytes.size.toString())
            if (probeBytes.isNotEmpty()) {
                headers.add("Content-Range" to "bytes $start-${start + probeBytes.size - 1}/$totalLength")
            }
            headers.add("Accept-Ranges" to "bytes")
            headers.add("transferMode.dlna.org" to "Streaming")
            headers.add("contentFeatures.dlna.org" to dlnaFeaturesHeader(true))
            headers.add("Cache-Control" to "no-store")
            appendConnectionHeaders(headers, keep)
            writeResponseHeaders(output, code, reason, headers)
            if (probeBytes.isNotEmpty()) {
                output.write(probeBytes)
                output.flush()
            }
            return ReadAheadServeResult.Done(keepAlive = keep)
        }

        val readerId = buffer.registerReader(start)
        val buf = ByteArray(LAN_WRITE_CHUNK_BYTES)
        var offset = start
        var remaining = contentLength
        var headersSent = false
        try {
            while (remaining > 0L && !closed.get()) {
                val want = minOf(buf.size.toLong(), remaining).toInt()
                val n = try {
                    buffer.read(offset, buf, 0, want, readerId)
                } catch (_: DlnaReadAheadBuffer.RangeNotSupportedByUpstreamException) {
                    session.disableReadAhead()
                    if (!headersSent) {
                        return ReadAheadServeResult.FallbackDirect
                    }
                    return ReadAheadServeResult.Done(keepAlive = false)
                } catch (e: IOException) {
                    if (!headersSent) {
                        Log.d(TAG, "Read-ahead initial read failed at $offset: ${e.message}")
                        writeSimpleStatus(
                            output = output,
                            code = 502,
                            reason = "Bad Gateway",
                            extra = mapOf("Content-Length" to "0"),
                            keepAlive = false,
                        )
                    }
                    return ReadAheadServeResult.Done(keepAlive = false)
                }
                if (n <= 0) break

                if (!headersSent) {
                    writeResponseHeaders(output, code, reason, buildHeaders(clientWantsKeepAlive))
                    headersSent = true
                }
                output.write(buf, 0, n)
                offset += n
                remaining -= n
            }
            if (headersSent) {
                output.flush()
            }
            return ReadAheadServeResult.Done(keepAlive = clientWantsKeepAlive && headersSent && remaining == 0L)
        } finally {
            buffer.unregisterReader(readerId)
        }
    }

    private fun proxyDirectUpstream(
        request: ParsedHttpRequest,
        session: Session,
        isMainStream: Boolean,
        initialTargetUrl: String,
        output: OutputStream,
        clientWantsKeepAlive: Boolean,
        onActiveCallChanged: (Call?) -> Unit,
    ): Boolean {
        var targetUrl = initialTargetUrl
        var retriedOrigin = false

        while (true) {
            val reqBuilder = Request.Builder().url(targetUrl)
            applyUpstreamHeaders(reqBuilder, session.headers)
            val incomingRange = request.headers["range"]
            if (!incomingRange.isNullOrBlank()) {
                reqBuilder.header("Range", incomingRange)
            }
            if (request.method == "HEAD") reqBuilder.head() else reqBuilder.get()

            val activeCall = httpClient.newCall(reqBuilder.build())
            onActiveCallChanged(activeCall)
            activeCalls.add(activeCall)

            try {
                activeCall.execute().use { upstreamResp ->
                    val code = upstreamResp.code
                    if (isMainStream &&
                        (code == 401 || code == 403 || code == 404 || code == 410) &&
                        !retriedOrigin &&
                        targetUrl != session.originUrl
                    ) {
                        targetUrl = session.originUrl
                        session.upstreamUrl = session.originUrl
                        retriedOrigin = true
                        return@use
                    }

                    if (request.method == "HEAD" && isMainStream && (code == 403 || code == 405 || code == 501)) {
                        val keep = clientWantsKeepAlive
                        writeMainMetadataHeaders(output, session, keepAlive = keep)
                        return keep
                    }

                    val upstreamBody = upstreamResp.body
                    val finalUrl = upstreamResp.request.url.toString()
                    if (isMainStream && (upstreamResp.isSuccessful || code == 206)) {
                        session.upstreamUrl = finalUrl
                    }

                    val rawCt = upstreamResp.header("Content-Type")
                    val isPlaylist = request.method == "GET" &&
                        session.isHls &&
                        isLikelyHlsPlaylist(rawCt, finalUrl) &&
                        (upstreamBody?.contentLength() ?: -1L) <= MAX_HLS_PLAYLIST_BYTES

                    if (isPlaylist && upstreamBody != null) {
                        val rawBytes = readLimitedBytes(upstreamBody.byteStream(), MAX_HLS_PLAYLIST_BYTES)
                        if (rawBytes != null && startsWithExtM3u(rawBytes)) {
                            val text = String(rawBytes, Charsets.UTF_8)
                            val rewritten = rewriteHlsPlaylist(
                                playlist = text,
                                baseUrl = finalUrl,
                                proxyHlsEndpoint = "${session.proxyBaseUrl}/hls",
                            )
                            val bytes = rewritten.toByteArray(Charsets.UTF_8)
                            val headers = ArrayList<Pair<String, String>>(6).apply {
                                add("Content-Type" to "application/vnd.apple.mpegurl")
                                add("Content-Length" to bytes.size.toString())
                                add("Cache-Control" to "no-store")
                                appendConnectionHeaders(this, clientWantsKeepAlive)
                            }
                            writeResponseHeaders(output, 200, "OK", headers)
                            output.write(bytes)
                            output.flush()
                            return clientWantsKeepAlive
                        } else if (rawBytes != null) {
                            val mime = normalizeMime(rawCt) ?: session.resolvedMimeType
                            val headers = ArrayList<Pair<String, String>>(5).apply {
                                add("Content-Type" to mime)
                                add("Content-Length" to rawBytes.size.toString())
                                appendConnectionHeaders(this, clientWantsKeepAlive)
                            }
                            writeResponseHeaders(output, code, httpReason(code), headers)
                            output.write(rawBytes)
                            output.flush()
                            return clientWantsKeepAlive
                        }
                    }

                    val effectiveMime = normalizeMime(rawCt)
                        ?: inferMimeFromPath(finalUrl)
                        ?: session.resolvedMimeType
                    val contentLength = upstreamResp.header("Content-Length")?.toLongOrNull()
                        ?: upstreamBody?.contentLength()?.takeIf { it >= 0L }
                    val contentRange = upstreamResp.header("Content-Range")?.takeIf { it.isNotBlank() }
                    val acceptRanges = upstreamResp.header("Accept-Ranges")?.takeIf { it.isNotBlank() }
                        ?: if (session.supportsRange) "bytes" else "none"
                    val rangeCapable = !acceptRanges.equals("none", ignoreCase = true)

                    // Lazily learn total length on first response if startup probe timed out.
                    if (isMainStream && !session.isHls && session.probedContentLength == null) {
                        val discoveredTotal = parseTotalLength(
                            code = code,
                            contentLengthHeader = upstreamResp.header("Content-Length"),
                            contentRangeHeader = contentRange,
                        )
                        if (discoveredTotal != null && discoveredTotal > 0L) {
                            session.probedContentLength = discoveredTotal
                            session.resolvedMimeType = effectiveMime
                            session.supportsRange = rangeCapable
                        }
                    }

                    val canKeepAlive = clientWantsKeepAlive &&
                        (request.method == "HEAD" || (contentLength != null && contentLength >= 0L))

                    val respHeaders = ArrayList<Pair<String, String>>(9)
                    respHeaders.add("Content-Type" to effectiveMime)
                    if (contentLength != null && contentLength >= 0L) {
                        respHeaders.add("Content-Length" to contentLength.toString())
                    }
                    if (contentRange != null) {
                        respHeaders.add("Content-Range" to contentRange)
                    }
                    respHeaders.add("Accept-Ranges" to acceptRanges)
                    respHeaders.add("transferMode.dlna.org" to "Streaming")
                    respHeaders.add("contentFeatures.dlna.org" to dlnaFeaturesHeader(rangeCapable))
                    respHeaders.add("Cache-Control" to "no-store")
                    appendConnectionHeaders(respHeaders, canKeepAlive)

                    writeResponseHeaders(output, code, httpReason(code), respHeaders)

                    if (request.method == "GET" && upstreamBody != null) {
                        val copied = copyStream(upstreamBody.byteStream(), output)
                        return canKeepAlive && contentLength != null && copied == contentLength
                    }
                    return canKeepAlive
                }
            } finally {
                activeCalls.remove(activeCall)
                onActiveCallChanged(null)
            }
        }
    }

    private fun applyUpstreamHeaders(builder: Request.Builder, sessionHeaders: Map<String, String>) {
        var hasUserAgent = false
        for ((k, v) in sessionHeaders) {
            if (k.equals("User-Agent", ignoreCase = true)) hasUserAgent = true
            builder.header(k, v)
        }
        if (!hasUserAgent) {
            builder.header("User-Agent", fallbackUserAgentProvider())
        }
        builder.header("Accept-Encoding", "identity")
    }

    private data class ParsedHttpRequest(
        val method: String,
        val target: String,
        val httpVersion: String,
        val headers: Map<String, String>,
    )

    private fun readHttpRequest(input: BufferedInputStream): ParsedHttpRequest? {
        val requestLine = readAsciiLine(input) ?: return null
        val parts = requestLine.trim().split(' ')
        if (parts.size < 2) return null
        val method = parts[0].uppercase(Locale.US)
        val target = parts[1]
        val httpVersion = parts.getOrNull(2)?.uppercase(Locale.US) ?: "HTTP/1.1"
        val headers = LinkedHashMap<String, String>()
        var headerCount = 0
        while (headerCount < 64) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) {
                val name = line.substring(0, idx).trim().lowercase(Locale.US)
                val value = line.substring(idx + 1).trim()
                headers[name] = value
            }
            headerCount++
        }
        return ParsedHttpRequest(method, target, httpVersion, headers)
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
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
            prevCr = (b == '\r'.code)
            buf[len++] = b.toByte()
        }
        return String(buf, 0, len, Charsets.ISO_8859_1)
    }

    private fun appendConnectionHeaders(
        headers: MutableList<Pair<String, String>>,
        keepAlive: Boolean,
    ) {
        if (keepAlive) {
            headers.add("Connection" to "keep-alive")
            headers.add("Keep-Alive" to "timeout=15, max=$MAX_KEEP_ALIVE_REQUESTS")
        } else {
            headers.add("Connection" to "close")
        }
    }

    private fun writeSimpleStatus(
        output: OutputStream,
        code: Int,
        reason: String,
        extra: Map<String, String>,
        keepAlive: Boolean = false,
    ) {
        val headers = ArrayList<Pair<String, String>>(extra.size + 2)
        for ((k, v) in extra) headers.add(k to v)
        appendConnectionHeaders(headers, keepAlive)
        writeResponseHeaders(output, code, reason, headers)
    }

    private fun writeResponseHeaders(
        output: OutputStream,
        code: Int,
        reason: String,
        headers: List<Pair<String, String>>,
    ) {
        val sb = StringBuilder(256)
        sb.append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
        for ((k, v) in headers) {
            sb.append(k).append(": ").append(v).append("\r\n")
        }
        sb.append("\r\n")
        output.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun copyStream(input: InputStream, output: OutputStream): Long {
        val buf = ByteArray(DIRECT_COPY_BUFFER_BYTES)
        var total = 0L
        while (!closed.get()) {
            val n = input.read(buf)
            if (n == -1) break
            output.write(buf, 0, n)
            total += n
        }
        output.flush()
        return total
    }

    private fun readLimitedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n == -1) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun startsWithExtM3u(bytes: ByteArray): Boolean {
        var i = 0
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) {
            i = 3
        }
        while (i < bytes.size && bytes[i].toInt().toChar().isWhitespace()) i++
        val marker = "#EXTM3U"
        if (bytes.size - i < marker.length) return false
        for (j in marker.indices) {
            if (bytes[i + j].toInt().toChar() != marker[j]) return false
        }
        return true
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val prev = activeSession
        activeSession = null
        prev?.closeBuffer()
        activeCalls.forEach { runCatching { it.cancel() } }
        activeCalls.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { executor?.shutdownNow() }
        executor = null
    }

    internal sealed class ParsedRange {
        data class Satisfiable(val start: Long, val end: Long, val isPartial: Boolean) : ParsedRange()
        data object Unsatisfiable : ParsedRange()
        data object MultiRangeUnsupported : ParsedRange()
    }

    companion object {
        private const val TAG = "DlnaLocalProxy"
        private const val MAX_HLS_PLAYLIST_BYTES = 2 * 1024 * 1024
        private const val LAN_SEND_BUFFER_BYTES = 256 * 1024
        private const val LAN_WRITE_CHUNK_BYTES = 64 * 1024
        private const val DIRECT_COPY_BUFFER_BYTES = 128 * 1024
        private const val KEEP_ALIVE_IDLE_TIMEOUT_MS = 15_000
        private const val MAX_KEEP_ALIVE_REQUESTS = 200

        internal const val DLNA_FLAGS_SEEKABLE =
            "DLNA.ORG_OP=01;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"
        internal const val DLNA_FLAGS_UNSEEKABLE =
            "DLNA.ORG_OP=00;DLNA.ORG_CI=0;DLNA.ORG_FLAGS=01700000000000000000000000000000"

        internal fun dlnaFeaturesHeader(supportsRange: Boolean): String =
            if (supportsRange) DLNA_FLAGS_SEEKABLE else DLNA_FLAGS_UNSEEKABLE

        internal fun parseHttpRange(rangeHeader: String?, totalLength: Long): ParsedRange {
            if (totalLength <= 0L) return ParsedRange.Unsatisfiable
            val raw = rangeHeader?.trim()
            if (raw.isNullOrEmpty()) {
                return ParsedRange.Satisfiable(0L, totalLength - 1L, isPartial = false)
            }
            if (!raw.startsWith("bytes=", ignoreCase = true)) {
                return ParsedRange.Satisfiable(0L, totalLength - 1L, isPartial = false)
            }
            val spec = raw.substring(6).trim()
            if (spec.contains(',')) {
                return ParsedRange.MultiRangeUnsupported
            }
            val dashIdx = spec.indexOf('-')
            if (dashIdx < 0) return ParsedRange.Unsatisfiable
            val startStr = spec.substring(0, dashIdx).trim()
            val endStr = spec.substring(dashIdx + 1).trim()
            return if (startStr.isEmpty()) {
                val suffixLen = endStr.toLongOrNull() ?: return ParsedRange.Unsatisfiable
                if (suffixLen <= 0L) return ParsedRange.Unsatisfiable
                val start = (totalLength - suffixLen).coerceAtLeast(0L)
                ParsedRange.Satisfiable(start, totalLength - 1L, isPartial = true)
            } else {
                val start = startStr.toLongOrNull() ?: return ParsedRange.Unsatisfiable
                if (start < 0L || start >= totalLength) return ParsedRange.Unsatisfiable
                val end = if (endStr.isEmpty()) {
                    totalLength - 1L
                } else {
                    val parsedEnd = endStr.toLongOrNull() ?: return ParsedRange.Unsatisfiable
                    if (parsedEnd < start) return ParsedRange.Unsatisfiable
                    parsedEnd.coerceAtMost(totalLength - 1L)
                }
                ParsedRange.Satisfiable(start, end, isPartial = true)
            }
        }

        private fun defaultStreamingClient(): OkHttpClient =
            OkHttpProvider.playbackClient.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(15, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .cache(null)
                .build()

        internal fun sanitizeUpstreamHeaders(headers: Map<String, String>): Map<String, String> {
            val skip = setOf("host", "range", "connection", "content-length", "accept-encoding")
            val out = LinkedHashMap<String, String>()
            for ((k, v) in headers) {
                val trimmedKey = k.trim()
                if (trimmedKey.isNotEmpty() && trimmedKey.lowercase(Locale.US) !in skip) {
                    out[trimmedKey] = v
                }
            }
            return out
        }

        internal fun parseTotalLength(
            code: Int,
            contentLengthHeader: String?,
            contentRangeHeader: String?,
        ): Long? {
            if (!contentRangeHeader.isNullOrBlank()) {
                val slashIdx = contentRangeHeader.lastIndexOf('/')
                if (slashIdx >= 0) {
                    val total = contentRangeHeader.substring(slashIdx + 1).trim()
                    total.toLongOrNull()?.takeIf { it >= 0L }?.let { return it }
                }
            }
            if (code == 200) {
                return contentLengthHeader?.trim()?.toLongOrNull()?.takeIf { it >= 0L }
            }
            return null
        }

        internal fun parseContentDispositionFilename(header: String?): String? {
            if (header.isNullOrBlank()) return null
            val match = Regex("filename\\*?=(?:UTF-8''|\"?)([^\";\r\n]+)\"?", RegexOption.IGNORE_CASE)
                .find(header) ?: return null
            return runCatching { URLDecoder.decode(match.groupValues[1].trim(), "UTF-8") }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
        }

        internal fun normalizeMime(raw: String?): String? {
            val base = raw?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
            if (base.isEmpty()) return null
            if (base == "application/octet-stream" ||
                base == "binary/octet-stream" ||
                base == "application/force-download"
            ) return null
            return when (base) {
                "video/matroska" -> "video/x-matroska"
                "application/x-mpegurl" -> "application/vnd.apple.mpegurl"
                else -> base
            }
        }

        internal fun inferMimeFromPath(pathOrUrl: String?): String? {
            val clean = pathOrUrl?.substringBefore('?')?.substringBefore('#')?.lowercase(Locale.US).orEmpty()
            return when {
                clean.endsWith(".mkv") -> "video/x-matroska"
                clean.endsWith(".mp4") || clean.endsWith(".m4v") -> "video/mp4"
                clean.endsWith(".webm") -> "video/webm"
                clean.endsWith(".avi") -> "video/x-msvideo"
                clean.endsWith(".ts") || clean.endsWith(".m2ts") -> "video/mp2t"
                clean.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
                else -> null
            }
        }

        private fun isHlsMimeOrUrl(mime: String, url: String): Boolean {
            val m = mime.lowercase(Locale.US)
            val u = url.substringBefore('?').lowercase(Locale.US)
            return m.contains("mpegurl") || u.endsWith(".m3u8")
        }

        private fun isLikelyHlsPlaylist(rawContentType: String?, finalUrl: String): Boolean {
            val ct = rawContentType?.substringBefore(';')?.trim()?.lowercase(Locale.US).orEmpty()
            val u = finalUrl.substringBefore('?').lowercase(Locale.US)
            return ct.contains("mpegurl") || u.endsWith(".m3u8")
        }

        internal fun extensionForMimeOrUrl(
            mime: String,
            dispositionFilename: String?,
            url: String,
        ): String {
            return when (mime.lowercase(Locale.US)) {
                "video/x-matroska" -> ".mkv"
                "video/mp4", "video/x-m4v" -> ".mp4"
                "video/webm" -> ".webm"
                "video/mp2t" -> ".ts"
                "video/x-msvideo", "video/avi" -> ".avi"
                "application/vnd.apple.mpegurl", "application/x-mpegurl" -> ".m3u8"
                else -> {
                    val candidate = dispositionFilename ?: url.substringBefore('?')
                    val ext = candidate.substringAfterLast('/', "").substringAfterLast('.', "")
                        .lowercase(Locale.US)
                    if (ext in setOf("mkv", "mp4", "m4v", "webm", "ts", "m2ts", "avi", "m3u8")) ".$ext"
                    else ".mp4"
                }
            }
        }

        internal fun rewriteHlsPlaylist(
            playlist: String,
            baseUrl: String,
            proxyHlsEndpoint: String,
        ): String {
            val baseHttp = baseUrl.toHttpUrlOrNull() ?: return playlist
            val uriAttrRegex = Regex("""URI="([^"]+)"""")
            return playlist.lines().joinToString("\n") { rawLine ->
                val line = rawLine.trimEnd('\r')
                val trimmed = line.trim()
                when {
                    trimmed.isEmpty() -> line
                    trimmed.startsWith("#") -> uriAttrRegex.replace(line) { m ->
                        val resolved = baseHttp.resolve(m.groupValues[1])?.toString()
                        if (resolved != null) {
                            "URI=\"$proxyHlsEndpoint?u=${URLEncoder.encode(resolved, "UTF-8")}\""
                        } else {
                            m.value
                        }
                    }
                    else -> {
                        val resolved = baseHttp.resolve(trimmed)?.toString()
                        if (resolved != null) {
                            "$proxyHlsEndpoint?u=${URLEncoder.encode(resolved, "UTF-8")}"
                        } else {
                            line
                        }
                    }
                }
            }
        }

        private fun httpReason(code: Int): String = when (code) {
            200 -> "OK"
            206 -> "Partial Content"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            405 -> "Method Not Allowed"
            416 -> "Range Not Satisfiable"
            502 -> "Bad Gateway"
            else -> "OK"
        }
    }
}

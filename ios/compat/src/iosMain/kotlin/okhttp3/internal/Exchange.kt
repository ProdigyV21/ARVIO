@file:Suppress("CONFLICTING_OVERLOADS", "PARAMETER_NAME_CHANGED_ON_OVERRIDE")
package okhttp3.internal
import arvio.compat.text.Regex
import arvio.compat.text.contains
import arvio.compat.text.replaceFirst
import arvio.compat.text.split

import java.io.IOException
import java.nio.charset.toBytes
import java.nio.charset.toNSData
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlinx.cinterop.*
import okhttp3.*
import okio.Buffer
import okio.buffer
import platform.Foundation.*
import platform.darwin.NSObject

/** One request over the network, through iOS' own NSURLSession. Redirects are never followed here. */
internal class Exchange(private val call: RealCall, private val q: Request, private val ct: Int, private val rt: Int) {
    private val lock = ReentrantLock(); private val news = lock.newCondition()
    private var head: NSHTTPURLResponse? = null; private var fail: IOException? = null; private var end = false; private var closed = false
    private val got = ArrayDeque<ByteArray>(); private var held = 0L; private var at = 0; private var paused = false; private var moves = 0L
    private var task: NSURLSessionDataTask? = null
    internal var h2 = false
    /** When the server's certificate came and when it was judged, for the log. */
    @kotlin.concurrent.Volatile internal var asked = 0L
    @kotlin.concurrent.Volatile internal var judged = 0L
    private var began = 0L
    private fun since(t: Long) = if (t == 0L) "-" else "${(t - began) / 1_000_000}ms"
    private fun late() { if (head == null) arvio.compat.note("okhttp: no answer from ${q.url.host} after ${since(System.nanoTime())}, certificate came at ${since(asked)}, judged at ${since(judged)}") }
    private inline fun <T> locked(f: () -> T): T { lock.lock(); try { return f() } finally { lock.unlock() } }

    fun onHead(r: NSHTTPURLResponse) = locked { head = r; moves++; news.signalAll() }
    fun onData(b: ByteArray) = locked { if (!closed && b.isNotEmpty()) { got.addLast(b); held += b.size; moves++; if (held > HIGH && !paused) { paused = true; task?.suspend() }; news.signalAll() } }
    fun onEnd(e: NSError?) = locked { if (e != null && !closed) fail = map(e); end = true; news.signalAll() }
    fun cancel() { locked { if (fail == null && !end) fail = IOException("Canceled"); news.signalAll() }; stop() }
    private fun stop() { val t = task ?: return; if (paused) { paused = false; t.resume() }; t.cancel() }

    private fun map(e: NSError): IOException {
        val m = e.localizedDescription
        if (e.domain != NSURLErrorDomain) return IOException(m)
        return when (e.code) {
            NSURLErrorCancelled -> IOException("Canceled"); NSURLErrorTimedOut -> java.net.SocketTimeoutException("timeout")
            NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed -> java.net.UnknownHostException("Unable to resolve host \"${q.url.host}\": No address associated with hostname")
            NSURLErrorNotConnectedToInternet, NSURLErrorDataNotAllowed, NSURLErrorInternationalRoamingOff -> java.net.UnknownHostException("Unable to resolve host \"${q.url.host}\": no internet connection")
            NSURLErrorCannotConnectToHost -> java.net.ConnectException("Failed to connect to ${q.url.host}:${q.url.port}")
            NSURLErrorNetworkConnectionLost -> if (head == null) java.net.SocketException("Connection reset") else java.net.ProtocolException("unexpected end of stream")
            NSURLErrorSecureConnectionFailed, NSURLErrorServerCertificateHasBadDate, NSURLErrorServerCertificateUntrusted, NSURLErrorServerCertificateHasUnknownRoot, NSURLErrorServerCertificateNotYetValid, NSURLErrorClientCertificateRejected -> javax.net.ssl.SSLHandshakeException(m)
            NSURLErrorBadServerResponse, NSURLErrorCannotParseResponse, NSURLErrorZeroByteResource -> java.net.ProtocolException("Unexpected status line or response: $m")
            NSURLErrorAppTransportSecurityRequiresSecureConnection -> java.net.UnknownServiceException("CLEARTEXT communication to ${q.url.host} not permitted")
            else -> IOException(m)
        }
    }
    /** Waits for the next news; the time limit counts from the last byte, like a socket's. */
    private fun await(limit: Int) {
        var left = if (limit > 0) limit * 1_000_000L else Long.MAX_VALUE
        if (call.deadline > 0) { val d = call.deadline - System.nanoTime(); if (d <= 0) { late(); stop(); throw java.io.InterruptedIOException("timeout") }; left = minOf(left, d) }
        val was = moves
        try { if (left == Long.MAX_VALUE) news.await() else if (!news.await(left, TimeUnit.NANOSECONDS) && was == moves && !end && fail == null) { late(); stop(); if (call.deadline > 0 && System.nanoTime() >= call.deadline) throw java.io.InterruptedIOException("timeout"); throw java.net.SocketTimeoutException("timeout") } } catch (e: java.lang.InterruptedException) { stop(); throw java.io.InterruptedIOException("interrupted") }
    }
    fun start(): Response {
        val u = NSURL.URLWithString(ascii(q.url.toString())) ?: throw IOException("Invalid URL ${q.url.redact()}")
        val r = NSMutableURLRequest(uRL = u)
        r.setHTTPMethod(q.method)
        r.setTimeoutInterval(86400.0)
        r.setHTTPShouldHandleCookies(false)
        for ((n, v) in q.headers) { if (n.equals("Accept-Encoding", true) || n.equals("Connection", true) || n.equals("Content-Length", true)) continue; if (r.valueForHTTPHeaderField(n) == null) r.setValue(v, forHTTPHeaderField = n) else r.addValue(v, forHTTPHeaderField = n) }
        // iOS unpacks gzip by itself. "identity" still has to reach servers that are asked for a part of a file.
        q.header("Accept-Encoding")?.let { if (!it.contains("gzip", true)) r.setValue(it, forHTTPHeaderField = "Accept-Encoding") }
        if (q.header("Accept") == null) r.setValue("*/*", forHTTPHeaderField = "Accept")
        if (q.header("Accept-Language") == null) r.setValue("", forHTTPHeaderField = "Accept-Language")
        val cc = q.cacheControl
        r.setCachePolicy(when { call.client.cache == null || q.method != "GET" || cc.noStore || cc.noCache -> NSURLRequestReloadIgnoringLocalCacheData; cc.onlyIfCached -> NSURLRequestReturnCacheDataDontLoad; else -> NSURLRequestUseProtocolCachePolicy })
        q.body?.let { b ->
            if (b is FileBody) r.setHTTPBodyStream(NSInputStream.inputStreamWithFileAtPath(b.f.absolutePath)) else { val k = Buffer(); b.writeTo(k); r.setHTTPBody(k.readByteArray().toNSData()) }
            if (b is FileBody) r.setValue(b.contentLength().toString(), forHTTPHeaderField = "Content-Length")
        }
        val sent = System.currentTimeMillis()
        val s = Sessions.of(call.client)
        val t = s.add(r, this); task = t
        if (call.isCanceled()) throw IOException("Canceled")
        began = System.nanoTime(); t.resume()
        val h = locked { while (head == null && fail == null && !end) await(if (rt == 0) 0 else ct + rt); fail?.let { throw it }; head ?: throw java.io.EOFException("\\n not found: size=0 content=…") }
        val l = ArrayList<String>()
        var packed = false
        for ((k, v) in h.allHeaderFields) { val n = k.toString(); val x = v.toString(); if (n.equals("Content-Encoding", true) && x.trim().lowercase() in setOf("gzip", "deflate", "br", "x-gzip", "zstd")) { packed = true; continue }; if (n.equals("Set-Cookie", true)) { for (c in x.split(COOKIES)) { l.add("Set-Cookie"); l.add(c.trim()) }; continue }; l.add(n); l.add(x) }
        if (packed) { var i = 0; while (i < l.size) if (l[i].equals("Content-Length", true)) { l.removeAt(i); l.removeAt(i) } else i += 2 }
        val hs = Headers.raw(l)
        val n = if (q.method == "HEAD") 0L else hs["Content-Length"]?.toLongOrNull() ?: -1L
        val code = h.statusCode.toInt()
        val body = object : ResponseBody() { private val src = Body().buffer(); override fun contentType() = hs["Content-Type"]?.let { MediaType.parse(it) }; override fun contentLength() = if (code == 204 || code == 304) 0L else n; override fun source() = src }
        return Response.Builder().request(q).protocol(if (h2) Protocol.HTTP_2 else Protocol.HTTP_1_1).code(code).message(WORDS[code] ?: "").headers(hs).body(body).sentRequestAtMillis(sent).receivedResponseAtMillis(System.currentTimeMillis())
            .handshake(if (q.isHttps) Handshake(TlsVersion.TLS_1_3, null) else null).build().let { it.newBuilder().networkResponse(it.newBuilder().body(null).build()).build() }
    }
    private inner class Body : okio.Source {
        override fun timeout() = okio.Timeout.NONE
        override fun read(sink: Buffer, byteCount: Long): Long = locked {
            if (closed) throw IllegalStateException("closed")
            if (byteCount == 0L) return 0
            while (got.isEmpty() && !end && fail == null) await(rt)
            if (got.isEmpty()) { fail?.let { throw it }; return -1 }
            val b = got.first(); val n = minOf(byteCount, (b.size - at).toLong()).toInt()
            sink.write(b, at, n); at += n; held -= n
            if (at == b.size) { got.removeFirst(); at = 0 }
            if (paused && held < LOW) { paused = false; task?.resume() }
            n.toLong()
        }
        override fun close() { val open = locked { if (closed) return; closed = true; got.clear(); held = 0; !end }; if (open) stop() }
    }
    companion object {
        private const val HIGH = 6L * 1024 * 1024; private const val LOW = 2L * 1024 * 1024
        private val COOKIES = Regex(",(?=\\s*[^;,=\\s]+=)")
        private val WORDS = mapOf(200 to "OK", 201 to "Created", 202 to "Accepted", 204 to "No Content", 206 to "Partial Content", 301 to "Moved Permanently", 302 to "Found", 303 to "See Other", 304 to "Not Modified", 307 to "Temporary Redirect", 308 to "Permanent Redirect", 400 to "Bad Request", 401 to "Unauthorized", 403 to "Forbidden", 404 to "Not Found", 405 to "Method Not Allowed", 409 to "Conflict", 410 to "Gone", 416 to "Range Not Satisfiable", 422 to "Unprocessable Entity", 429 to "Too Many Requests", 500 to "Internal Server Error", 502 to "Bad Gateway", 503 to "Service Unavailable", 504 to "Gateway Timeout")
        /** NSURL refuses some characters that OkHttp sends as they are. */
        internal fun ascii(s: String): String { if (s.none { it in "[]{}|\\^`\"<> " || it > '~' }) return s; val cut = s.indexOf('/', s.indexOf("://") + 3).let { if (it < 0) s.length else it }; val o = StringBuilder(s.substring(0, cut)); for (c in s.substring(cut)) if (c in "[]{}|\\^`\"<> " || c > '~') for (x in c.toString().encodeToByteArray()) o.append('%').append((x.toInt() and 0xff).toString(16).uppercase().padStart(2, '0')) else o.append(c); return o.toString() }
    }
}

internal class Session(cache: Cache?, private val trustAll: Boolean) : NSObject(), NSURLSessionDataDelegateProtocol, NSURLSessionWebSocketDelegateProtocol {
    private val lock = ReentrantLock(); private val calls = HashMap<ULong, Exchange>(); private val sockets = HashMap<ULong, RealWebSocket>()
    private val s: NSURLSession = NSURLSession.sessionWithConfiguration(NSURLSessionConfiguration.ephemeralSessionConfiguration().also {
        it.HTTPCookieStorage = null; it.HTTPShouldSetCookies = false; it.URLCache = cache?.store; it.HTTPMaximumConnectionsPerHost = 32; it.timeoutIntervalForRequest = 86400.0; it.timeoutIntervalForResource = 7 * 86400.0; it.waitsForConnectivity = false; it.URLCredentialStorage = null
    }, this, NSOperationQueue().also { it.maxConcurrentOperationCount = 1; it.qualityOfService = NSQualityOfServiceUserInitiated })
    private fun of(t: NSURLSessionTask): Exchange? { lock.lock(); try { return calls[t.taskIdentifier] } finally { lock.unlock() } }
    private fun ws(t: NSURLSessionTask): RealWebSocket? { lock.lock(); try { return sockets[t.taskIdentifier] } finally { lock.unlock() } }
    fun add(r: NSURLRequest, x: Exchange): NSURLSessionDataTask { lock.lock(); try { return s.dataTaskWithRequest(r).also { calls[it.taskIdentifier] = x } } finally { lock.unlock() } }
    fun socket(r: NSURLRequest, x: RealWebSocket): NSURLSessionWebSocketTask { lock.lock(); try { return s.webSocketTaskWithRequest(r).also { it.maximumMessageSize = 64L * 1024 * 1024; sockets[it.taskIdentifier] = x } } finally { lock.unlock() } }
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveResponse: NSURLResponse, completionHandler: (NSURLSessionResponseDisposition) -> Unit) { val h = didReceiveResponse as? NSHTTPURLResponse; if (h != null) of(dataTask)?.onHead(h); completionHandler(NSURLSessionResponseAllow) }
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) { of(dataTask)?.onData(didReceiveData.toBytes()) }
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, willCacheResponse: NSCachedURLResponse, completionHandler: (NSCachedURLResponse?) -> Unit) { val c = (willCacheResponse.response as? NSHTTPURLResponse)?.statusCode ?: 0; completionHandler(if (c in 200..299) willCacheResponse else null) }
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) { ws(task)?.ended(didCompleteWithError, task.response as? NSHTTPURLResponse); of(task)?.onEnd(didCompleteWithError); lock.lock(); try { calls.remove(task.taskIdentifier); sockets.remove(task.taskIdentifier) } finally { lock.unlock() } }
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse, newRequest: NSURLRequest, completionHandler: (NSURLRequest?) -> Unit) = completionHandler(null)
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didReceiveChallenge: NSURLAuthenticationChallenge, completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit) {
        val p = didReceiveChallenge.protectionSpace
        if (p.authenticationMethod == NSURLAuthenticationMethodServerTrust) { val t = p.serverTrust; if (trustAll && t != null) completionHandler(NSURLSessionAuthChallengeUseCredential, NSURLCredential.credentialForTrust(t)) else if (t == null) completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null) else {
            // iOS judges the certificate, as on Android without looking anything up for it on the internet: that can hold up every request for a minute.
            // It happens next to this queue, so that one slow answer doesn't hold up the others. What doesn't pass gets iOS' full check, which also tells why.
            val x = of(task); x?.asked = System.nanoTime(); x?.judged = 0
            platform.darwin.dispatch_async(platform.darwin.dispatch_get_global_queue(platform.darwin.DISPATCH_QUEUE_PRIORITY_HIGH.toLong(), 0u)) {
                val held = didReceiveChallenge.protectionSpace
                platform.Security.SecTrustSetNetworkFetchAllowed(t, false)
                val ok = platform.Security.SecTrustEvaluateWithError(t, null)
                x?.judged = System.nanoTime()
                if (ok) completionHandler(NSURLSessionAuthChallengeUseCredential, NSURLCredential.credentialForTrust(held.serverTrust ?: t)) else { platform.Security.SecTrustSetNetworkFetchAllowed(t, true); completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null) }
            }
        } }
        // A 401 goes back to the app, which has its own way of signing in.
        else completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
    }
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, webSocketTask: NSURLSessionWebSocketTask, didOpenWithProtocol: String?) { ws(webSocketTask)?.opened(webSocketTask.response as? NSHTTPURLResponse) }
    @ObjCSignatureOverride
    override fun URLSession(session: NSURLSession, webSocketTask: NSURLSessionWebSocketTask, didCloseWithCode: NSURLSessionWebSocketCloseCode, reason: NSData?) { ws(webSocketTask)?.closed(didCloseWithCode.toInt(), reason?.toBytes()?.decodeToString().orEmpty()) }
}
internal object Sessions {
    private val all = HashMap<Pair<String?, Boolean>, Session>(); private val lock = ReentrantLock()
    fun of(c: OkHttpClient): Session { lock.lock(); try { return all.getOrPut(c.cache?.directory?.path to c.trustAll) { Session(c.cache, c.trustAll) } } finally { lock.unlock() } }
}

internal class RealWebSocket(private val c: OkHttpClient, private val q: Request, private val l: WebSocketListener) : WebSocket {
    private var t: NSURLSessionWebSocketTask? = null; private val over = java.util.concurrent.atomic.AtomicBoolean(false); private var queued = java.util.concurrent.atomic.AtomicLong(0); private var open = false
    fun open() {
        // The app's interceptors may change the request; the answer is the one of the handshake.
        val r = NSMutableURLRequest(uRL = NSURL.URLWithString(Exchange.ascii(q.url.toString()).replaceFirst("http", "ws"))!!)
        for ((n, v) in q.headers) r.setValue(v, forHTTPHeaderField = n)
        c.cookieJar.loadForRequest(q.url).takeIf { it.isNotEmpty() }?.let { k -> r.setValue(k.joinToString("; ") { it.name + "=" + it.value }, forHTTPHeaderField = "Cookie") }
        val x = Sessions.of(c).socket(r, this); t = x; x.resume(); read()
    }
    private fun res(h: NSHTTPURLResponse?) = Response.Builder().request(q).protocol(Protocol.HTTP_1_1).code(h?.statusCode?.toInt() ?: 101).message("").also { b -> h?.allHeaderFields?.forEach { b.addHeader(it.key.toString(), it.value.toString()) } }.build()
    fun opened(h: NSHTTPURLResponse?) { open = true; l.onOpen(this, res(h)); if (c.pingIntervalMillis > 0) ping() }
    private fun ping() { platform.darwin.dispatch_after(platform.darwin.dispatch_time(platform.darwin.DISPATCH_TIME_NOW, c.pingIntervalMillis * 1_000_000L), platform.darwin.dispatch_get_global_queue(0, 0u)) { if (!over.get()) { t?.sendPingWithPongReceiveHandler { e -> if (e != null) failed(java.net.SocketTimeoutException("sent ping but didn't receive pong within ${c.pingIntervalMillis}ms"), null) }; ping() } } }
    private fun read() { t?.receiveMessageWithCompletionHandler { m, e -> if (e != null || m == null) { if (e != null && open.not()) {} ; return@receiveMessageWithCompletionHandler }; if (!over.get()) { if (m.type == NSURLSessionWebSocketMessageTypeString) l.onMessage(this, m.string ?: "") else l.onMessage(this, okio.ByteString.run { (m.data?.toBytes() ?: ByteArray(0)).toByteString() }); read() } } }
    fun closed(code: Int, why: String) { if (over.compareAndSet(false, true)) { l.onClosing(this, code, why); l.onClosed(this, code, why) } }
    fun ended(e: NSError?, h: NSHTTPURLResponse?) { if (e != null) failed(IOException(e.localizedDescription), h) else closed(1006, "") }
    private fun failed(e: IOException, h: NSHTTPURLResponse?) { if (over.compareAndSet(false, true)) { l.onFailure(this, e, h?.let { res(it) }); t?.cancel() } }
    private fun out(m: NSURLSessionWebSocketMessage, n: Long): Boolean { if (over.get()) return false; queued.addAndGet(n); t?.sendMessage(m) { e -> queued.addAndGet(-n); if (e != null) failed(IOException(e.localizedDescription), null) }; return true }
    override fun request() = q
    override fun queueSize() = queued.get()
    override fun send(text: String) = out(NSURLSessionWebSocketMessage(string = text), text.length.toLong())
    override fun send(bytes: okio.ByteString) = out(NSURLSessionWebSocketMessage(data = bytes.toByteArray().toNSData()), bytes.size.toLong())
    override fun close(code: Int, reason: String?): Boolean { if (over.get()) return false; t?.cancelWithCloseCode(code.toLong(), reason?.encodeToByteArray()?.toNSData()); if (over.compareAndSet(false, true)) l.onClosed(this, code, reason.orEmpty()); return true }
    override fun cancel() { t?.cancel() }
}

/** The app's choice of DNS provider, for everything iOS looks up in this app. */
internal object SecureDns {
    private var now: String? = null; private val lock = ReentrantLock(); private class Hit(val a: List<java.net.InetAddress>, val t: Long); private val seen = java.util.concurrent.ConcurrentHashMap<Pair<Dns, String>, Hit>()
    fun lookup(d: Dns, h: String): List<java.net.InetAddress> { val k = d to h; seen[k]?.let { if (System.nanoTime() - it.t < 30_000_000_000L) return it.a }; return d.lookup(h).also { if (it.isEmpty()) throw java.net.UnknownHostException("$d returned no addresses for $h"); if (seen.size > 500) seen.clear(); seen[k] = Hit(it, System.nanoTime()) } }
    fun use(url: String?) { lock.lock(); try { if (url == now) return; now = url; seen.clear()
        val c = platform.Network._nw_privacy_context_default_context
        if (url == null) platform.Network.nw_privacy_context_require_encrypted_name_resolution(c, false, null)
        else platform.Network.nw_privacy_context_require_encrypted_name_resolution(c, true, platform.Network.nw_resolver_config_create_https(platform.Network.nw_endpoint_create_url(url)))
        platform.Network.nw_privacy_context_flush_cache(c) } finally { lock.unlock() } }
}

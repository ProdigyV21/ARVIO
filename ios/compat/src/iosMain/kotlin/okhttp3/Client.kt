@file:Suppress("unused")
package okhttp3

import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager
import kotlin.time.Duration

fun interface Interceptor {
    fun intercept(chain: Chain): Response
    interface Chain {
        fun request(): Request
        fun proceed(request: Request): Response
        fun connection(): Connection?
        fun call(): Call
        fun connectTimeoutMillis(): Int; fun withConnectTimeout(n: Int, u: TimeUnit): Chain
        fun readTimeoutMillis(): Int; fun withReadTimeout(n: Int, u: TimeUnit): Chain
        fun writeTimeoutMillis(): Int; fun withWriteTimeout(n: Int, u: TimeUnit): Chain
    }
}
interface Connection { fun route(): Route; fun socket(): java.net.Socket; fun handshake(): Handshake?; fun protocol(): Protocol }
class Route internal constructor(val socketAddress: java.net.InetSocketAddress, val proxy: java.net.Proxy)
fun interface Dns { fun lookup(hostname: String): List<InetAddress>; companion object { val SYSTEM: Dns = Dns { h -> okhttp3.internal.SecureDns.use(null); InetAddress.getAllByName(h).toList() } } }
fun interface Authenticator { fun authenticate(route: Route?, response: Response): Request?; companion object { val NONE = Authenticator { _, _ -> null } } }
class ConnectionPool(maxIdle: Int = 5, keepAlive: Long = 5, unit: TimeUnit = TimeUnit.MINUTES) { fun evictAll() {}; fun connectionCount() = 0; fun idleConnectionCount() = 0 }
class ConnectionSpec { companion object { val MODERN_TLS = ConnectionSpec(); val COMPATIBLE_TLS = ConnectionSpec(); val RESTRICTED_TLS = ConnectionSpec(); val CLEARTEXT = ConnectionSpec() } }
class Cache(val directory: java.io.File, private val max: Long) : java.io.Closeable {
    internal val store by lazy { directory.mkdirs(); platform.Foundation.NSURLCache(memoryCapacity = 4uL * 1024u * 1024u, diskCapacity = max.toULong(), directoryURL = platform.Foundation.NSURL.fileURLWithPath(directory.absolutePath)) }
    fun evictAll() = store.removeAllCachedResponses()
    fun size(): Long = store.currentDiskUsage.toLong()
    fun maxSize() = max
    fun delete() = evictAll()
    fun flush() {}
    override fun close() {}
}
abstract class EventListener {
    open fun callStart(call: Call) {}; open fun dnsStart(call: Call, domainName: String) {}; open fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {}
    open fun connectStart(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy) {}; open fun secureConnectStart(call: Call) {}; open fun secureConnectEnd(call: Call, handshake: Handshake?) {}
    open fun connectEnd(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy, protocol: Protocol?) {}; open fun connectFailed(call: Call, inetSocketAddress: java.net.InetSocketAddress, proxy: java.net.Proxy, protocol: Protocol?, ioe: IOException) {}
    open fun connectionAcquired(call: Call, connection: Connection) {}; open fun connectionReleased(call: Call, connection: Connection) {}
    open fun requestHeadersStart(call: Call) {}; open fun requestHeadersEnd(call: Call, request: Request) {}; open fun requestBodyStart(call: Call) {}; open fun requestBodyEnd(call: Call, byteCount: Long) {}; open fun requestFailed(call: Call, ioe: IOException) {}
    open fun responseHeadersStart(call: Call) {}; open fun responseHeadersEnd(call: Call, response: Response) {}; open fun responseBodyStart(call: Call) {}; open fun responseBodyEnd(call: Call, byteCount: Long) {}; open fun responseFailed(call: Call, ioe: IOException) {}
    open fun callEnd(call: Call) {}; open fun callFailed(call: Call, ioe: IOException) {}; open fun canceled(call: Call) {}
    fun interface Factory { fun create(call: Call): EventListener }
    companion object { val NONE: EventListener = object : EventListener() {} }
}
interface Callback { fun onFailure(call: Call, e: IOException); fun onResponse(call: Call, response: Response) }
interface Call {
    fun request(): Request; fun execute(): Response; fun enqueue(responseCallback: Callback); fun cancel(); fun isExecuted(): Boolean; fun isCanceled(): Boolean; fun timeout(): CallTimeout; fun clone(): Call
    fun interface Factory { fun newCall(request: Request): Call }
}
class Dispatcher(executor: java.util.concurrent.ExecutorService? = null) {
    private val lock = java.util.concurrent.locks.ReentrantLock()
    /** Its own, as on Android: who stops it must not stop the rest of the app. */
    val executorService: java.util.concurrent.ExecutorService by lazy { executor ?: java.util.concurrent.Executors.newCachedThreadPool() }
    var maxRequests = 64
        set(v) { field = v; promote() }
    var maxRequestsPerHost = 5
        set(v) { field = v; promote() }
    var idleCallback: Runnable? = null
    private val ready = ArrayDeque<Pair<RealCall, Callback>>(); private val running = ArrayList<RealCall>(); private val sync = ArrayList<RealCall>()
    internal fun enqueue(c: RealCall, cb: Callback) { lock.lock(); try { ready.addLast(c to cb) } finally { lock.unlock() }; promote() }
    internal fun started(c: RealCall) { lock.lock(); try { sync.add(c) } finally { lock.unlock() } }
    internal fun done(c: RealCall) { lock.lock(); val idle: Boolean; try { if (!sync.remove(c)) running.remove(c); idle = sync.isEmpty() && running.isEmpty() && ready.isEmpty() } finally { lock.unlock() }; promote(); if (idle) idleCallback?.run() }
    private fun promote() {
        val go = ArrayList<Pair<RealCall, Callback>>()
        lock.lock()
        try { val i = ready.iterator(); while (i.hasNext()) { if (running.size >= maxRequests) break; val x = i.next(); if (running.count { it.request().url.host == x.first.request().url.host && !it.socket } >= maxRequestsPerHost) continue; i.remove(); running.add(x.first); go.add(x) } } finally { lock.unlock() }
        for ((c, cb) in go) executorService.execute(Runnable { c.runAsync(cb) })
    }
    fun cancelAll() { (queuedCalls() + runningCalls()).forEach { it.cancel() } }
    fun queuedCalls(): List<Call> { lock.lock(); try { return ready.map { it.first } } finally { lock.unlock() } }
    fun runningCalls(): List<Call> { lock.lock(); try { return running + sync } finally { lock.unlock() } }
    fun queuedCallsCount() = queuedCalls().size
    fun runningCallsCount() = runningCalls().size
}

open class OkHttpClient internal constructor(b: Builder) : Call.Factory, WebSocket.Factory {
    constructor() : this(Builder())
    val interceptors: List<Interceptor> = b.a.toList(); val networkInterceptors: List<Interceptor> = b.n.toList()
    val connectTimeoutMillis = b.ct; val readTimeoutMillis = b.rt; val writeTimeoutMillis = b.wt; val callTimeoutMillis = b.cat; val pingIntervalMillis = b.ping
    val followRedirects = b.fr; val followSslRedirects = b.fs; val retryOnConnectionFailure = b.retry
    val dns = b.dns; val cookieJar = b.jar; val cache = b.cache; val dispatcher = b.disp; val connectionPool = b.pool; val protocols = b.pro; val authenticator = b.auth; val eventListenerFactory = b.ev; val proxy = b.proxy
    val hostnameVerifier = b.hv; val sslSocketFactory: SSLSocketFactory = b.ssl ?: SSLSocketFactory(); internal val trustAll = b.ssl?.trustAll == true || b.hv != null
    override fun newCall(request: Request): Call = RealCall(this, request)
    override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket = okhttp3.internal.RealWebSocket(this, request, listener).also { it.open() }
    fun newBuilder() = Builder(this)
    class Builder() {
        internal var a = ArrayList<Interceptor>(); internal var n = ArrayList<Interceptor>(); internal var ct = 10_000; internal var rt = 10_000; internal var wt = 10_000; internal var cat = 0; internal var ping = 0
        internal var fr = true; internal var fs = true; internal var retry = true; internal var dns: Dns = Dns.SYSTEM; internal var jar: CookieJar = CookieJar.NO_COOKIES; internal var cache: Cache? = null; internal var disp = Dispatcher(); internal var pool = ConnectionPool()
        internal var pro: List<Protocol> = listOf(Protocol.HTTP_2, Protocol.HTTP_1_1); internal var auth: Authenticator = Authenticator.NONE; internal var ev: EventListener.Factory = EventListener.Factory { EventListener.NONE }; internal var hv: HostnameVerifier? = null; internal var ssl: SSLSocketFactory? = null; internal var proxy: java.net.Proxy? = null
        internal constructor(c: OkHttpClient) : this() { a.addAll(c.interceptors); n.addAll(c.networkInterceptors); ct = c.connectTimeoutMillis; rt = c.readTimeoutMillis; wt = c.writeTimeoutMillis; cat = c.callTimeoutMillis; ping = c.pingIntervalMillis; fr = c.followRedirects; fs = c.followSslRedirects; retry = c.retryOnConnectionFailure; dns = c.dns; jar = c.cookieJar; cache = c.cache; disp = c.dispatcher; pool = c.connectionPool; pro = c.protocols; auth = c.authenticator; ev = c.eventListenerFactory; hv = c.hostnameVerifier; ssl = c.sslSocketFactory; proxy = c.proxy }
        private fun ms(n: Long, u: TimeUnit) = u.toMillis(n).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        fun interceptors(): MutableList<Interceptor> = a; fun networkInterceptors(): MutableList<Interceptor> = n
        fun addInterceptor(i: Interceptor) = apply { a.add(i) }; fun addNetworkInterceptor(i: Interceptor) = apply { n.add(i) }
        inline fun addInterceptor(crossinline f: (Interceptor.Chain) -> Response) = addInterceptor(Interceptor { f(it) })
        inline fun addNetworkInterceptor(crossinline f: (Interceptor.Chain) -> Response) = addNetworkInterceptor(Interceptor { f(it) })
        fun connectTimeout(x: Long, u: TimeUnit) = apply { ct = ms(x, u) }; fun readTimeout(x: Long, u: TimeUnit) = apply { rt = ms(x, u) }; fun writeTimeout(x: Long, u: TimeUnit) = apply { wt = ms(x, u) }; fun callTimeout(x: Long, u: TimeUnit) = apply { cat = ms(x, u) }; fun pingInterval(x: Long, u: TimeUnit) = apply { ping = ms(x, u) }
        fun connectTimeout(d: Duration) = connectTimeout(d.inWholeMilliseconds, TimeUnit.MILLISECONDS); fun readTimeout(d: Duration) = readTimeout(d.inWholeMilliseconds, TimeUnit.MILLISECONDS); fun callTimeout(d: Duration) = callTimeout(d.inWholeMilliseconds, TimeUnit.MILLISECONDS)
        fun connectTimeout(d: java.time.Duration) = connectTimeout(d.toMillis(), TimeUnit.MILLISECONDS); fun readTimeout(d: java.time.Duration) = readTimeout(d.toMillis(), TimeUnit.MILLISECONDS); fun callTimeout(d: java.time.Duration) = callTimeout(d.toMillis(), TimeUnit.MILLISECONDS)
        fun followRedirects(x: Boolean) = apply { fr = x }; fun followSslRedirects(x: Boolean) = apply { fs = x }; fun retryOnConnectionFailure(x: Boolean) = apply { retry = x }; fun dns(x: Dns) = apply { dns = x }; fun cookieJar(x: CookieJar) = apply { jar = x }; fun cache(x: Cache?) = apply { cache = x }
        fun dispatcher(x: Dispatcher) = apply { disp = x }; fun connectionPool(x: ConnectionPool) = apply { pool = x }; fun protocols(x: List<Protocol>) = apply { pro = x }; fun authenticator(x: Authenticator) = apply { auth = x }; fun proxy(x: java.net.Proxy?) = apply { proxy = x }; fun connectionSpecs(x: List<ConnectionSpec>) = this; fun fastFallback(x: Boolean) = this
        fun eventListener(x: EventListener) = apply { ev = EventListener.Factory { x } }; fun eventListenerFactory(x: EventListener.Factory) = apply { ev = x }; fun hostnameVerifier(x: HostnameVerifier) = apply { hv = x }; fun sslSocketFactory(x: SSLSocketFactory, t: X509TrustManager) = apply { ssl = x }
        fun build() = OkHttpClient(this)
    }
}
object OkHttp { const val VERSION = "5.3.2"; fun initialize(c: android.content.Context) {} }
/** How long a whole call may take, from start to the last byte. */
interface CallTimeout { fun timeout(timeout: Long, unit: TimeUnit): CallTimeout; fun timeoutNanos(): Long }

internal class RealCall(val client: OkHttpClient, private val original: Request, val socket: Boolean = false) : Call {
    private val ran = java.util.concurrent.atomic.AtomicBoolean(false); private var stop = false
    internal val events = client.eventListenerFactory.create(this)
    internal var exchange: okhttp3.internal.Exchange? = null
    private var span = client.callTimeoutMillis * 1_000_000L
    @kotlin.concurrent.Volatile internal var deadline: Long = if (client.callTimeoutMillis > 0) System.nanoTime() + client.callTimeoutMillis * 1_000_000L else 0L
    override fun request() = original
    override fun isExecuted() = ran.get()
    override fun isCanceled() = stop
    override fun cancel() { if (stop) return; stop = true; exchange?.cancel(); events.canceled(this) }
    override fun clone(): Call = RealCall(client, original)
    override fun timeout() = object : CallTimeout { override fun timeout(timeout: Long, unit: TimeUnit) = apply { deadline = if (timeout > 0) System.nanoTime() + unit.toNanos(timeout) else 0L; span = unit.toNanos(timeout) }; override fun timeoutNanos() = span }
    override fun execute(): Response { check(ran.compareAndSet(false, true)) { "Already Executed" }; client.dispatcher.started(this); events.callStart(this); try { return run() } finally { client.dispatcher.done(this) } }
    override fun enqueue(responseCallback: Callback) { check(ran.compareAndSet(false, true)) { "Already Executed" }; events.callStart(this); client.dispatcher.enqueue(this, responseCallback) }
    internal fun runAsync(cb: Callback) {
        try {
            val r = try { run() } catch (e: IOException) { cb.onFailure(this, e); return } catch (e: Throwable) { cancel(); cb.onFailure(this, IOException("canceled due to $e", e)); throw e }
            try { cb.onResponse(this, r) } catch (e: IOException) { arvio.compat.note("OkHttp callback failure: $e") }
        } finally { client.dispatcher.done(this) }
    }
    private fun run(): Response = try { Chain(0, original, client.connectTimeoutMillis, client.readTimeoutMillis, client.writeTimeoutMillis).proceed(original).also { if (stop) { it.close(); throw IOException("Canceled") } } } catch (e: IOException) { events.callFailed(this, e); throw e }

    /** First the app's interceptors, then redirects and retries, then the network ones. */
    private inner class Chain(val i: Int, val r: Request, val ct: Int, val rt: Int, val wt: Int, val net: Boolean = false) : Interceptor.Chain {
        override fun request() = r; override fun call(): Call = this@RealCall; override fun connection(): Connection? = null
        override fun connectTimeoutMillis() = ct; override fun readTimeoutMillis() = rt; override fun writeTimeoutMillis() = wt
        override fun withConnectTimeout(n: Int, u: TimeUnit) = Chain(i, r, u.toMillis(n.toLong()).toInt(), rt, wt, net); override fun withReadTimeout(n: Int, u: TimeUnit) = Chain(i, r, ct, u.toMillis(n.toLong()).toInt(), wt, net); override fun withWriteTimeout(n: Int, u: TimeUnit) = Chain(i, r, ct, rt, u.toMillis(n.toLong()).toInt(), net)
        override fun proceed(request: Request): Response {
            val l = if (net) client.networkInterceptors else client.interceptors
            if (i < l.size) return l[i].intercept(Chain(i + 1, request, ct, rt, wt, net))
            return if (net) send(request, ct, rt) else follow(request, ct, rt, wt)
        }
    }
    private fun follow(first: Request, ct: Int, rt: Int, wt: Int): Response {
        var q = first; var prior: Response? = null; var n = 0; var tries = 0
        while (true) {
            if (stop) throw IOException("Canceled")
            val b = q.newBuilder()
            q.body?.let { x -> x.contentType()?.let { b.header("Content-Type", it.toString()) } }
            if (q.header("User-Agent") == null) b.header("User-Agent", "okhttp/" + OkHttp.VERSION)
            client.cookieJar.loadForRequest(q.url).takeIf { it.isNotEmpty() }?.let { c -> b.header("Cookie", c.joinToString("; ") { it.name + "=" + it.value }) }
            val s = b.build()
            val r0 = try { Chain(0, s, ct, rt, wt, true).proceed(s) } catch (e: IOException) {
                // A connection the server had already closed is tried once more, as OkHttp does.
                if (!stop && client.retryOnConnectionFailure && tries == 0 && (e is java.net.SocketException || e is java.io.EOFException) && e !is java.net.ConnectException && q.body?.isOneShot() != true) { tries++; continue }
                throw e
            }
            Cookie.parseAll(q.url, r0.headers).takeIf { it.isNotEmpty() }?.let { client.cookieJar.saveFromResponse(q.url, it) }
            val r = r0.newBuilder().request(q).priorResponse(prior?.newBuilder()?.body(null)?.build()).build()
            val next = after(r, q) ?: return r
            r.close()
            if (++n > 20) throw java.net.ProtocolException("Too many follow-up requests: $n")
            q = next; prior = r
        }
    }
    private fun after(r: Response, q: Request): Request? {
        if (r.code == 401) return client.authenticator.authenticate(null, r)
        if (!r.isRedirect || !client.followRedirects) return null
        val u = q.url.resolve(r.header("Location") ?: return null) ?: return null
        if (u.scheme != q.url.scheme && !client.followSslRedirects) return null
        val b = q.newBuilder()
        if (q.method != "GET" && q.method != "HEAD") { val keep = q.method == "PROPFIND" || r.code == 308 || r.code == 307; if (q.method != "PROPFIND" && r.code != 308 && r.code != 307) b.method("GET", null) else b.method(q.method, if (keep) q.body else null); if (!keep) { b.removeHeader("Transfer-Encoding"); b.removeHeader("Content-Length"); b.removeHeader("Content-Type") } }
        if (u.host != q.url.host || u.port != q.url.port || u.scheme != q.url.scheme) b.removeHeader("Authorization")
        return b.url(u).build()
    }
    private fun send(q: Request, ct: Int, rt: Int): Response {
        if (client.dns !== Dns.SYSTEM) { events.dnsStart(this, q.url.host); val a = okhttp3.internal.SecureDns.lookup(client.dns, q.url.host); events.dnsEnd(this, q.url.host, a) }
        val x = okhttp3.internal.Exchange(this, q, ct, rt); exchange = x
        if (stop) throw IOException("Canceled")
        events.requestHeadersStart(this); return x.start().also { events.responseHeadersEnd(this, it) }
    }
}

interface WebSocket {
    fun request(): Request; fun queueSize(): Long; fun send(text: String): Boolean; fun send(bytes: okio.ByteString): Boolean; fun close(code: Int, reason: String?): Boolean; fun cancel()
    fun interface Factory { fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket }
}
abstract class WebSocketListener { open fun onOpen(webSocket: WebSocket, response: Response) {}; open fun onMessage(webSocket: WebSocket, text: String) {}; open fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {}; open fun onClosing(webSocket: WebSocket, code: Int, reason: String) {}; open fun onClosed(webSocket: WebSocket, code: Int, reason: String) {}; open fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {} }

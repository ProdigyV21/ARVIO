@file:Suppress("unused")
package okhttp3
import arvio.compat.text.Regex
import arvio.compat.text.matches
import arvio.compat.text.replace
import arvio.compat.text.split

import java.nio.charset.Charset
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.ByteString
import okio.buffer
import okio.inputStream
import okio.source
import okio.use

class Headers private constructor(private val nv: List<String>) : Iterable<Pair<String, String>> {
    val size get() = nv.size / 2
    fun name(i: Int) = nv[i * 2]
    fun value(i: Int) = nv[i * 2 + 1]
    operator fun get(n: String): String? { var i = nv.size - 2; while (i >= 0) { if (nv[i].equals(n, true)) return nv[i + 1]; i -= 2 }; return null }
    fun getDate(n: String): java.util.Date? = get(n)?.let { try { java.util.Date(java.time.ZonedDateTime.parse(it, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()) } catch (_: Exception) { null } }
    fun names(): Set<String> = java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER).also { s -> for (i in 0 until size) s.add(name(i)) }
    fun values(n: String): List<String> = (0 until size).filter { name(it).equals(n, true) }.map { value(it) }
    fun toMultimap(): Map<String, List<String>> = java.util.TreeMap<String, MutableList<String>>(String.CASE_INSENSITIVE_ORDER).also { m -> for (i in 0 until size) m.getOrPut(name(i).lowercase()) { ArrayList() }.add(value(i)) }
    fun byteCount() = nv.sumOf { it.length.toLong() + 2 }
    fun newBuilder() = Builder().also { it.nv.addAll(nv) }
    override fun iterator() = (0 until size).map { name(it) to value(it) }.iterator()
    override fun equals(other: Any?) = other is Headers && other.nv == nv
    override fun hashCode() = nv.hashCode()
    override fun toString() = buildString { for (i in 0 until size) append(name(i)).append(": ").append(value(i)).append('\n') }
    class Builder {
        internal val nv = ArrayList<String>()
        fun add(l: String) = apply { val i = l.indexOf(':'); require(i != -1) { "Unexpected header: $l" }; add(l.substring(0, i).trim(), l.substring(i + 1)) }
        fun add(n: String, v: String) = apply { check(n, v); nv.add(n); nv.add(v.trim()) }
        fun addUnsafeNonAscii(n: String, v: String) = apply { nv.add(n); nv.add(v.trim()) }
        fun addAll(h: Headers) = apply { h.forEach { addUnsafeNonAscii(it.first, it.second) } }
        fun set(n: String, v: String) = apply { removeAll(n); add(n, v) }
        fun removeAll(n: String) = apply { var i = 0; while (i < nv.size) { if (nv[i].equals(n, true)) { nv.removeAt(i); nv.removeAt(i) } else i += 2 } }
        operator fun get(n: String) = build()[n]
        fun build() = Headers(nv.toList())
    }
    companion object {
        private fun check(n: String, v: String) {
            require(n.isNotEmpty()) { "name is empty" }
            for (i in n.indices) require(n[i] in '!'..'~') { "Unexpected char 0x${n[i].code.toString(16).padStart(2, '0')} at $i in header name: $n" }
            for (i in v.indices) require(v[i] == '\t' || v[i] in ' '..'~') { "Unexpected char 0x${v[i].code.toString(16).padStart(2, '0')} at $i in $n value" }
        }
        val EMPTY = Headers(emptyList())
        fun headersOf(vararg s: String): Headers { require(s.size % 2 == 0) { "Expected alternating header names and values" }; return Builder().also { b -> for (i in s.indices step 2) b.add(s[i].trim(), s[i + 1]) }.build() }
        fun Map<String, String>.toHeaders(): Headers = Builder().also { b -> for ((k, v) in this) b.add(k.trim(), v) }.build()
        internal fun raw(l: List<String>) = Headers(l)
    }
}

class MediaType private constructor(private val s: String, val type: String, val subtype: String, private val p: List<Pair<String, String>>) {
    fun parameter(n: String) = p.firstOrNull { it.first.equals(n, true) }?.second
    fun charset(d: Charset? = null): Charset? = parameter("charset")?.let { try { Charset.forName(it) } catch (_: IllegalArgumentException) { d } } ?: d
    override fun toString() = s
    override fun equals(other: Any?) = other is MediaType && other.s == s
    override fun hashCode() = s.hashCode()
    companion object {
        private val RX = Regex("([a-zA-Z0-9-!#$%&'*+.^_`{|}~]+)/([a-zA-Z0-9-!#$%&'*+.^_`{|}~]+)")
        private val P = Regex(";\\s*(?:([a-zA-Z0-9-!#$%&'*+.^_`{|}~]+)=(?:([a-zA-Z0-9-!#$%&'*+.^_`{|}~]+)|\"([^\"]*)\"))?")
        fun String.toMediaType(): MediaType {
            val m = RX.matchAt(this, 0) ?: throw IllegalArgumentException("No subtype found for: \"$this\"")
            val l = ArrayList<Pair<String, String>>(); var i = m.range.last + 1
            while (i < length) { val x = P.matchAt(this, i) ?: throw IllegalArgumentException("Parameter is not formatted correctly: \"${substring(i)}\" for: \"$this\""); x.groups[1]?.let { n -> val v = x.groups[2]?.value?.let { if (it.length > 2 && it.startsWith("'") && it.endsWith("'")) it.substring(1, it.length - 1) else it } ?: x.groups[3]!!.value; l.add(n.value to v) }; i = x.range.last + 1 }
            return MediaType(this, m.groupValues[1].lowercase(), m.groupValues[2].lowercase(), l)
        }
        fun String.toMediaTypeOrNull(): MediaType? = try { toMediaType() } catch (_: IllegalArgumentException) { null }
        fun get(s: String) = s.toMediaType()
        fun parse(s: String) = s.toMediaTypeOrNull()
    }
}

class CacheControl private constructor(private val v: String) {
    private val m: Map<String, String?> by lazy { v.split(',').map { it.trim() }.filter { it.isNotEmpty() }.associate { val i = it.indexOf('='); if (i < 0) it.lowercase() to null else it.substring(0, i).trim().lowercase() to it.substring(i + 1).trim().trim('"') } }
    val noCache get() = "no-cache" in m; val noStore get() = "no-store" in m; val onlyIfCached get() = "only-if-cached" in m; val isPrivate get() = "private" in m; val isPublic get() = "public" in m; val mustRevalidate get() = "must-revalidate" in m
    val maxAgeSeconds get() = m["max-age"]?.toIntOrNull() ?: -1; val sMaxAgeSeconds get() = m["s-maxage"]?.toIntOrNull() ?: -1; val maxStaleSeconds get() = if ("max-stale" in m) m["max-stale"]?.toIntOrNull() ?: Int.MAX_VALUE else -1
    override fun toString() = v
    class Builder {
        private val l = ArrayList<String>()
        fun noCache() = apply { l.add("no-cache") }; fun noStore() = apply { l.add("no-store") }; fun onlyIfCached() = apply { l.add("only-if-cached") }; fun noTransform() = apply { l.add("no-transform") }; fun immutable() = apply { l.add("immutable") }
        fun maxAge(n: Int, u: java.util.concurrent.TimeUnit) = apply { l.add("max-age=" + u.toSeconds(n.toLong())) }
        fun maxStale(n: Int, u: java.util.concurrent.TimeUnit) = apply { l.add("max-stale=" + u.toSeconds(n.toLong())) }
        fun minFresh(n: Int, u: java.util.concurrent.TimeUnit) = apply { l.add("min-fresh=" + u.toSeconds(n.toLong())) }
        fun build() = CacheControl(l.joinToString(", "))
    }
    companion object { val FORCE_NETWORK = Builder().noCache().build(); val FORCE_CACHE = Builder().onlyIfCached().maxStale(Int.MAX_VALUE, java.util.concurrent.TimeUnit.SECONDS).build(); fun parse(h: Headers) = CacheControl(h.values("Cache-Control").joinToString(", ")) }
}

enum class Protocol(private val s: String) { HTTP_1_0("http/1.0"), HTTP_1_1("http/1.1"), HTTP_2("h2"), H2_PRIOR_KNOWLEDGE("h2_prior_knowledge"), QUIC("quic"), HTTP_3("h3"); override fun toString() = s }

abstract class RequestBody {
    abstract fun contentType(): MediaType?
    open fun contentLength(): Long = -1
    abstract fun writeTo(sink: BufferedSink)
    open fun isOneShot() = false
    open fun isDuplex() = false
    internal class Bytes(private val t: MediaType?, val b: ByteArray, val o: Int, val n: Int) : RequestBody() { override fun contentType() = t; override fun contentLength() = n.toLong(); override fun writeTo(sink: BufferedSink) { sink.write(b, o, n) } }
    companion object {
        val EMPTY: RequestBody = Bytes(null, ByteArray(0), 0, 0)
        fun String.toRequestBody(t: MediaType? = null): RequestBody { var c = Charset.UTF8; var x = t; if (t != null) { val r = t.charset(); if (r == null) x = MediaType.parse("$t; charset=utf-8") else c = r }; val b = c.encodeString(this); return Bytes(x, b, 0, b.size) }
        fun ByteArray.toRequestBody(t: MediaType? = null, offset: Int = 0, byteCount: Int = size): RequestBody = Bytes(t, this, offset, byteCount)
        fun ByteString.toRequestBody(t: MediaType? = null): RequestBody = toByteArray().let { Bytes(t, it, 0, it.size) }
        fun java.io.File.asRequestBody(t: MediaType? = null): RequestBody = FileBody(t, this)
        fun create(t: MediaType?, b: ByteArray): RequestBody = Bytes(t, b, 0, b.size)
        fun create(t: MediaType?, s: String): RequestBody = s.toRequestBody(t)
        fun create(t: MediaType?, f: java.io.File): RequestBody = FileBody(t, f)
    }
}
internal class FileBody(private val t: MediaType?, val f: java.io.File) : RequestBody() { override fun contentType() = t; override fun contentLength() = f.length(); override fun writeTo(sink: BufferedSink) { java.io.FileInputStream(f).source().use { sink.writeAll(it) } } }
class FormBody private constructor(private val e: List<Pair<String, String>>) : RequestBody() {
    private val b = e.joinToString("&") { it.first + "=" + it.second }.encodeToByteArray()
    val size get() = e.size
    fun name(i: Int) = java.net.URLDecoder.decode(e[i].first); fun value(i: Int) = java.net.URLDecoder.decode(e[i].second); fun encodedName(i: Int) = e[i].first; fun encodedValue(i: Int) = e[i].second
    override fun contentType() = MediaType.get("application/x-www-form-urlencoded")
    override fun contentLength() = b.size.toLong()
    override fun writeTo(sink: BufferedSink) { sink.write(b) }
    class Builder(charset: Charset? = null) {
        private val l = ArrayList<Pair<String, String>>()
        private fun q(s: String) = HttpUrl.Builder().addQueryParameter(s, null).let { it.scheme("http").host("a").build().encodedQuery!! }.replace("%20", "+")
        fun add(n: String, v: String) = apply { l.add(q(n) to q(v)) }
        fun addEncoded(n: String, v: String) = apply { l.add(n to v) }
        fun build() = FormBody(l)
    }
}
class MultipartBody private constructor(private val bound: String, private val t: MediaType, val parts: List<Part>) : RequestBody() {
    override fun contentType() = MediaType.parse("$t; boundary=$bound")
    override fun writeTo(sink: BufferedSink) { for (p in parts) { sink.writeUtf8("--$bound\r\n"); p.headers?.forEach { sink.writeUtf8("${it.first}: ${it.second}\r\n") }; p.body.contentType()?.let { sink.writeUtf8("Content-Type: $it\r\n") }; if (p.body.contentLength() >= 0) sink.writeUtf8("Content-Length: ${p.body.contentLength()}\r\n"); sink.writeUtf8("\r\n"); p.body.writeTo(sink); sink.writeUtf8("\r\n") }; sink.writeUtf8("--$bound--\r\n") }
    class Part(val headers: Headers?, val body: RequestBody) { companion object { fun createFormData(n: String, f: String?, b: RequestBody) = Part(Headers.raw(listOf("Content-Disposition", "form-data; name=\"$n\"" + (f?.let { "; filename=\"$it\"" } ?: ""))), b); fun createFormData(n: String, v: String) = createFormData(n, null, RequestBody.create(null, v)) } }
    class Builder(private val b: String = java.util.UUID.randomUUID().toString()) { private var t = MIXED; private val l = ArrayList<Part>(); fun setType(x: MediaType) = apply { t = x }; fun addFormDataPart(n: String, v: String) = apply { l.add(Part.createFormData(n, v)) }; fun addFormDataPart(n: String, f: String?, x: RequestBody) = apply { l.add(Part.createFormData(n, f, x)) }; fun addPart(p: Part) = apply { l.add(p) }; fun addPart(h: Headers?, x: RequestBody) = apply { l.add(Part(h, x)) }; fun build() = MultipartBody(b, t, l) }
    companion object { val MIXED = MediaType.get("multipart/mixed"); val FORM = MediaType.get("multipart/form-data") }
}

class Request internal constructor(val url: HttpUrl, val method: String, val headers: Headers, val body: RequestBody?, internal val tags: Map<kotlin.reflect.KClass<*>, Any>) {
    val isHttps get() = url.isHttps
    fun header(n: String) = headers[n]
    fun headers(n: String) = headers.values(n)
    fun tag(): Any? = tags[Any::class]
    fun <T : Any> tag(c: Class<out T>): T? = tags[c.kclass] as T?
    fun <T : Any> tag(c: kotlin.reflect.KClass<T>): T? = tags[c] as T?
    inline fun <reified T : Any> tag(u: Unit = Unit): T? = tag(T::class)
    val cacheControl by lazy { CacheControl.parse(headers) }
    fun newBuilder() = Builder(this)
    override fun toString() = "Request{method=$method, url=$url}"
    class Builder() {
        private var u: HttpUrl? = null; private var m = "GET"; private var h = Headers.Builder(); private var b: RequestBody? = null; private var t: MutableMap<kotlin.reflect.KClass<*>, Any> = HashMap()
        internal constructor(r: Request) : this() { u = r.url; m = r.method; h = r.headers.newBuilder(); b = r.body; t = HashMap(r.tags) }
        fun url(x: HttpUrl) = apply { u = x }
        fun url(x: String) = apply { u = (if (x.startsWith("ws:", true)) "http:" + x.substring(3) else if (x.startsWith("wss:", true)) "https:" + x.substring(4) else x).toHttpUrl() }
        fun url(x: java.net.URL) = url(x.toString())
        fun header(n: String, v: String) = apply { h.set(n, v) }
        fun addHeader(n: String, v: String) = apply { h.add(n, v) }
        fun removeHeader(n: String) = apply { h.removeAll(n) }
        fun headers(x: Headers) = apply { h = x.newBuilder() }
        fun cacheControl(c: CacheControl) = c.toString().let { if (it.isEmpty()) removeHeader("Cache-Control") else header("Cache-Control", it) }
        fun get() = method("GET", null)
        fun head() = method("HEAD", null)
        fun post(x: RequestBody) = method("POST", x)
        fun put(x: RequestBody) = method("PUT", x)
        fun patch(x: RequestBody) = method("PATCH", x)
        fun delete(x: RequestBody? = RequestBody.EMPTY) = method("DELETE", x)
        fun method(x: String, y: RequestBody?) = apply { require(x.isNotEmpty()) { "method.isEmpty() == true" }; if (y == null) require(x !in setOf("POST", "PUT", "PATCH")) { "method $x must have a request body." } else require(x != "GET" && x != "HEAD") { "method $x must not have a request body." }; m = x; b = y }
        fun tag(x: Any?) = apply { if (x == null) t.remove(Any::class) else t[Any::class] = x }
        fun <T : Any> tag(c: Class<in T>, x: T?) = apply { if (x == null) t.remove(c.kclass) else t[c.kclass] = x }
        fun <T : Any> tag(c: kotlin.reflect.KClass<T>, x: T?) = apply { if (x == null) t.remove(c) else t[c] = x }
        fun build() = Request(u ?: throw IllegalStateException("url == null"), m, h.build(), b, t.toMap())
    }
}

abstract class ResponseBody : java.io.Closeable {
    abstract fun contentType(): MediaType?
    abstract fun contentLength(): Long
    abstract fun source(): BufferedSource
    fun byteStream(): java.io.InputStream = source().inputStream()
    fun bytes(): ByteArray = source().use { s -> val n = contentLength(); val b = s.readByteArray(); if (n != -1L && n != b.size.toLong()) throw java.io.IOException("Content-Length ($n) and stream length (${b.size}) disagree"); b }
    fun byteString(): ByteString = source().use { it.readByteString() }
    fun charStream(): java.io.Reader = java.io.InputStreamReader(byteStream(), contentType()?.charset() ?: Charset.UTF8)
    fun string(): String = source().use { s -> val b = s.readByteArray(); val bom = b.size > 2 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte(); if (bom) b.decodeToString(3, b.size) else (contentType()?.charset() ?: Charset.UTF8).decodeBytes(b, 0, b.size) }
    override fun close() { try { source().close() } catch (e: RuntimeException) { throw e } catch (_: Exception) {} }
    private class Of(private val t: MediaType?, private val n: Long, private val s: BufferedSource) : ResponseBody() { override fun contentType() = t; override fun contentLength() = n; override fun source() = s }
    companion object {
        val EMPTY: ResponseBody get() = ByteArray(0).toResponseBody()
        fun String.toResponseBody(t: MediaType? = null): ResponseBody { val c = t?.charset() ?: Charset.UTF8; val x = if (t != null && t.charset() == null) MediaType.parse("$t; charset=utf-8") else t; val b = c.encodeString(this); return Of(x, b.size.toLong(), Buffer().write(b)) }
        fun ByteArray.toResponseBody(t: MediaType? = null): ResponseBody = Of(t, size.toLong(), Buffer().write(this))
        fun BufferedSource.asResponseBody(t: MediaType? = null, n: Long = -1L): ResponseBody = Of(t, n, this)
        fun create(t: MediaType?, s: String) = s.toResponseBody(t)
        fun create(t: MediaType?, b: ByteArray) = b.toResponseBody(t)
    }
}

class Handshake internal constructor(val tlsVersion: TlsVersion?, val cipherSuite: String?)
enum class TlsVersion(val javaName: String) { TLS_1_3("TLSv1.3"), TLS_1_2("TLSv1.2"), TLS_1_1("TLSv1.1"), TLS_1_0("TLSv1"), SSL_3_0("SSLv3") }

class Response internal constructor(val request: Request, val protocol: Protocol, val message: String, val code: Int, val handshake: Handshake?, val headers: Headers, val body: ResponseBody, val networkResponse: Response?, val cacheResponse: Response?, val priorResponse: Response?, val sentRequestAtMillis: Long, val receivedResponseAtMillis: Long) : java.io.Closeable {
    val isSuccessful get() = code in 200..299
    val isRedirect get() = code in setOf(300, 301, 302, 303, 307, 308)
    fun header(n: String, d: String? = null): String? = headers[n] ?: d
    fun headers(n: String) = headers.values(n)
    val cacheControl by lazy { CacheControl.parse(headers) }
    fun peekBody(n: Long): ResponseBody { val p = body.source().peek(); val b = Buffer(); p.request(n); b.write(p, minOf(n, p.buffer.size)); return okhttp3.ResponseBody.run { (b as BufferedSource).asResponseBody(body.contentType(), b.size) } }
    fun newBuilder() = Builder(this)
    override fun close() = body.close()
    override fun toString() = "Response{protocol=$protocol, code=$code, message=$message, url=${request.url}}"
    class Builder() {
        private var q: Request? = null; private var p: Protocol? = null; private var c = -1; private var m: String? = null; private var k: Handshake? = null; private var h = Headers.Builder(); private var b: ResponseBody = ResponseBody.EMPTY
        private var n: Response? = null; private var ca: Response? = null; private var pr: Response? = null; private var s = 0L; private var r = 0L
        internal constructor(x: Response) : this() { q = x.request; p = x.protocol; c = x.code; m = x.message; k = x.handshake; h = x.headers.newBuilder(); b = x.body; n = x.networkResponse; ca = x.cacheResponse; pr = x.priorResponse; s = x.sentRequestAtMillis; r = x.receivedResponseAtMillis }
        fun request(x: Request) = apply { q = x }; fun protocol(x: Protocol) = apply { p = x }; fun code(x: Int) = apply { c = x }; fun message(x: String) = apply { m = x }; fun handshake(x: Handshake?) = apply { k = x }
        fun header(a: String, v: String) = apply { h.set(a, v) }; fun addHeader(a: String, v: String) = apply { h.add(a, v) }; fun removeHeader(a: String) = apply { h.removeAll(a) }; fun headers(x: Headers) = apply { h = x.newBuilder() }
        fun body(x: ResponseBody?) = apply { b = x ?: ResponseBody.EMPTY }; fun networkResponse(x: Response?) = apply { n = x }; fun cacheResponse(x: Response?) = apply { ca = x }; fun priorResponse(x: Response?) = apply { pr = x }; fun sentRequestAtMillis(x: Long) = apply { s = x }; fun receivedResponseAtMillis(x: Long) = apply { r = x }
        fun build(): Response { check(c >= 0) { "code < 0: $c" }; return Response(checkNotNull(q) { "request == null" }, checkNotNull(p) { "protocol == null" }, checkNotNull(m) { "message == null" }, c, k, h.build(), b, n, ca, pr, s, r) }
    }
}

class Cookie private constructor(val name: String, val value: String, val expiresAt: Long, val domain: String, val path: String, val secure: Boolean, val httpOnly: Boolean, val persistent: Boolean, val hostOnly: Boolean) {
    fun matches(u: HttpUrl): Boolean { if (!(if (hostOnly) u.host == domain else dom(u.host, domain))) return false; val p = u.encodedPath; if (!(p == path || (p.startsWith(path) && (path.endsWith("/") || p[path.length] == '/')))) return false; return !secure || u.isHttps }
    override fun toString() = "$name=$value" + (if (persistent) (if (expiresAt == Long.MIN_VALUE) "; max-age=0" else "; expires=" + HTTP.format(java.time.Instant.ofEpochMilli(expiresAt).atZone(java.time.ZoneOffset.UTC))) else "") + (if (hostOnly) "" else "; domain=$domain") + "; path=$path" + (if (secure) "; secure" else "") + if (httpOnly) "; httponly" else ""
    override fun equals(other: Any?) = other is Cookie && other.toString() == toString()
    override fun hashCode() = toString().hashCode()
    class Builder { private var n = ""; private var v = ""; private var e = MAX; private var d = ""; private var p = "/"; private var s = false; private var h = false; private var k = false; private var o = false
        fun name(x: String) = apply { n = x }; fun value(x: String) = apply { v = x }; fun expiresAt(x: Long) = apply { e = x; k = true }; fun domain(x: String) = apply { d = x; o = false }; fun hostOnlyDomain(x: String) = apply { d = x; o = true }; fun path(x: String) = apply { p = x }; fun secure() = apply { s = true }; fun httpOnly() = apply { h = true }
        fun build() = Cookie(n, v, e, d, p, s, h, k, o) }
    companion object {
        private const val MAX = 253402300799999L
        private val HTTP = java.time.format.DateTimeFormatter.ofPattern("EEE, dd MMM yyyy HH:mm:ss 'GMT'", java.util.Locale.US)
        private fun dom(h: String, d: String) = h == d || (h.endsWith(d) && h[h.length - d.length - 1] == '.' && !h.last().isDigit())
        fun parse(u: HttpUrl, s: String): Cookie? {
            val ps = s.split(';'); val i = ps[0].indexOf('='); if (i < 1) return null
            val n = ps[0].substring(0, i).trim(); val v = ps[0].substring(i + 1).trim(); var exp = MAX; var delta = -1L; var d: String? = null; var p: String? = null; var sec = false; var h = false; var per = false
            for (a in ps.drop(1)) { val k = a.substringBefore('=').trim().lowercase(); val x = a.substringAfter('=', "").trim()
                when (k) { "expires" -> date(x)?.let { exp = it; per = true }; "max-age" -> { x.toLongOrNull()?.let { delta = if (it <= 0) Long.MIN_VALUE else it; per = true } }; "domain" -> if (x.isNotEmpty() && !x.endsWith(".")) d = x.removePrefix(".").lowercase(); "path" -> p = x; "secure" -> sec = true; "httponly" -> h = true } }
            if (delta == Long.MIN_VALUE) exp = Long.MIN_VALUE else if (delta != -1L) exp = minOf(MAX, System.currentTimeMillis() + minOf(delta, MAX / 1000) * 1000)
            if (d != null && !dom(u.host, d!!)) return null
            if (p == null || !p!!.startsWith("/")) p = u.encodedPath.let { it.substring(0, maxOf(it.lastIndexOf('/'), 1)) }
            return Cookie(n, v, exp, d ?: u.host, p!!, sec, h, per, d == null)
        }
        private val D = Regex("(\\d{1,2})[ -]([A-Za-z]{3})[A-Za-z]*[ -](\\d{2,4}) (\\d{1,2}):(\\d{2}):(\\d{2})")
        private fun date(s: String): Long? { val m = D.find(s)?.groupValues ?: return null; val mo = "janfebmaraprmayjunjulaugsepoctnovdec".indexOf(m[2].lowercase()); if (mo < 0) return null; var y = m[3].toInt(); if (y < 70) y += 2000 else if (y < 100) y += 1900; return try { java.time.LocalDateTime.of(y, mo / 3 + 1, m[1].toInt(), m[4].toInt(), m[5].toInt(), m[6].toInt()).toInstant(java.time.ZoneOffset.UTC).toEpochMilli() } catch (_: java.time.DateTimeException) { null } }
        fun parseAll(u: HttpUrl, h: Headers): List<Cookie> = h.values("Set-Cookie").mapNotNull { parse(u, it) }
    }
}
interface CookieJar { fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>); fun loadForRequest(url: HttpUrl): List<Cookie>; companion object { val NO_COOKIES = object : CookieJar { override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {}; override fun loadForRequest(url: HttpUrl) = emptyList<Cookie>() } } }
object Credentials { fun basic(u: String, p: String, c: Charset = Charset.forName("ISO-8859-1")) = "Basic " + kotlin.io.encoding.Base64.encode(c.encodeString("$u:$p")) }

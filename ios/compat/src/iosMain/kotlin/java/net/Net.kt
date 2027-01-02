@file:Suppress("unused")
package java.net
import arvio.compat.text.Regex
import arvio.compat.text.matches
import arvio.compat.text.replace
import arvio.compat.text.split

import java.io.IOException
import java.nio.charset.Charset

open class SocketException(message: String? = null) : IOException(message)
open class ConnectException(message: String? = null) : SocketException(message)
open class NoRouteToHostException(message: String? = null) : SocketException(message)
open class PortUnreachableException(message: String? = null) : SocketException(message)
open class BindException(message: String? = null) : SocketException(message)
open class UnknownHostException(message: String? = null) : IOException(message)
open class SocketTimeoutException(message: String? = null) : java.io.InterruptedIOException(message)
open class ProtocolException(message: String? = null) : IOException(message)
open class MalformedURLException(message: String? = null) : IOException(message)
open class UnknownServiceException(message: String? = null) : IOException(message)
open class URISyntaxException(input: String, reason: String) : Exception("$reason: $input")

object URLEncoder {
    fun encode(s: String?, enc: String): String = encode(s ?: throw NullPointerException(), Charset.forName(enc))
    fun encode(s: String, c: Charset = Charset.UTF8): String {
        val o = StringBuilder(s.length + 16)
        for (b in c.encodeString(s)) {
            val x = b.toInt() and 0xff; val ch = x.toChar()
            if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_' || ch == '.' || ch == '*') o.append(ch)
            else if (ch == ' ') o.append('+')
            else { o.append('%'); o.append("0123456789ABCDEF"[x shr 4]); o.append("0123456789ABCDEF"[x and 15]) }
        }
        return o.toString()
    }
}
object URLDecoder {
    fun decode(s: String, enc: String): String = decode(s, Charset.forName(enc))
    fun decode(s: String, c: Charset = Charset.UTF8): String {
        if ('%' !in s && '+' !in s) return s
        val o = StringBuilder(); var i = 0
        while (i < s.length) {
            when (s[i]) {
                '+' -> { o.append(' '); i++ }
                '%' -> {
                    val b = java.io.ByteArrayOutputStream()
                    while (i < s.length && s[i] == '%') {
                        if (i + 2 >= s.length) throw IllegalArgumentException("URLDecoder: Incomplete trailing escape (%) pattern")
                        b.write(s.substring(i + 1, i + 3).toIntOrNull(16) ?: throw IllegalArgumentException("URLDecoder: Illegal hex characters in escape (%) pattern"))
                        i += 3
                    }
                    val a = b.toByteArray(); o.append(c.decodeBytes(a, 0, a.size))
                }
                else -> o.append(s[i++])
            }
        }
        return o.toString()
    }
}

class URI private constructor(private val t: String, u: Unit) : Comparable<URI> {
    constructor(s: String) : this(check(s), Unit)
    constructor(scheme: String?, host: String?, path: String?, fragment: String?) : this((if (scheme != null) "$scheme:" else "") + (if (host != null) "//$host" else if (scheme == "file") "//" else "") + quote(path ?: "", "/:@!$&'()*+,;=") + (if (fragment != null) "#" + quote(fragment, "/:@!$&'()*+,;=?") else ""), Unit)
    constructor(scheme: String?, userInfo: String?, host: String?, port: Int, path: String?, query: String?, fragment: String?) : this((if (scheme != null) "$scheme:" else "") + (if (host != null) "//" + (if (userInfo != null) quote(userInfo, ":!$&'()*+,;=") + "@" else "") + host + (if (port >= 0) ":$port" else "") else "") + quote(path ?: "", "/:@!$&'()*+,;=") + (if (query != null) "?" + quote(query, "/:@!$&'()*+,;=?") else "") + (if (fragment != null) "#" + quote(fragment, "/:@!$&'()*+,;=?") else ""), Unit)
    constructor(scheme: String?, authority: String?, path: String?, query: String?, fragment: String?) : this((if (scheme != null) "$scheme:" else "") + (if (authority != null) "//$authority" else "") + quote(path ?: "", "/:@!$&'()*+,;=") + (if (query != null) "?" + quote(query, "/:@!$&'()*+,;=?") else "") + (if (fragment != null) "#$fragment" else ""), Unit)
    private val m = RX.matchEntire(t)!!
    val scheme: String? get() = m.groups[2]?.value
    val rawAuthority: String? get() = m.groups[4]?.value?.takeIf { it.isNotEmpty() }
    val authority: String? get() = rawAuthority?.let { dec(it) }
    val rawPath: String? get() = if (isOpaque) null else m.groups[5]?.value
    fun getPath(): String? = rawPath?.let { dec(it) }
    val path: String get() = arvio.compat.plat(getPath())
    val rawQuery: String? get() = m.groups[7]?.value
    val query: String? get() = rawQuery?.let { dec(it) }
    val rawFragment: String? get() = m.groups[9]?.value
    val fragment: String? get() = rawFragment?.let { dec(it) }
    val rawUserInfo: String? get() = rawAuthority?.let { if ('@' in it) it.substringBeforeLast('@') else null }
    val userInfo: String? get() = rawUserInfo?.let { dec(it) }
    private val hp: String? get() = rawAuthority?.substringAfterLast('@')
    val host: String get() = arvio.compat.plat(hostOrNull())
    private fun hostOrNull(): String? = hp?.let { h -> if (h.startsWith("[")) h.substring(0, h.indexOf(']') + 1) else h.substringBefore(':') }?.takeIf { it.isNotEmpty() && it.all { c -> c.isLetterOrDigit() || c in "-._[]:" } && '_' !in it }
    val port: Int get() = hp?.let { h -> (if (h.startsWith("[")) h.substringAfter("]:", "") else h.substringAfter(':', "")).toIntOrNull() } ?: -1
    val isOpaque: Boolean get() = scheme != null && m.groups[3] == null && m.groups[5]?.value?.startsWith("/") != true
    val isAbsolute: Boolean get() = scheme != null
    val schemeSpecificPart: String get() = dec(t.substringAfter(':').substringBefore('#'))
    val rawSchemeSpecificPart: String get() = t.substringAfter(':').substringBefore('#')
    fun resolve(s: String): URI = resolve(URI(s))
    fun resolve(r: URI): URI {
        if (r.scheme != null || isOpaque) return r
        val a = scheme?.let { "$it:" } ?: ""
        if (r.rawAuthority != null) return URI(a + r.t)
        val au = rawAuthority?.let { "//$it" } ?: ""
        val q = (r.rawQuery?.let { "?$it" } ?: "") + (r.rawFragment?.let { "#$it" } ?: "")
        val rp = r.rawPath.orEmpty(); val bp = rawPath.orEmpty()
        if (rp.isEmpty()) return URI(a + au + bp + (if (r.rawQuery == null && rawQuery != null) "?$rawQuery" else "") + q)
        val p = if (rp.startsWith("/")) rp else (if (bp.isEmpty() && au.isNotEmpty()) "/" else bp.substring(0, bp.lastIndexOf('/') + 1)) + rp
        return URI(a + au + norm(p) + q)
    }
    fun normalize(): URI = URI((scheme?.let { "$it:" } ?: "") + (rawAuthority?.let { "//$it" } ?: "") + norm(rawPath.orEmpty()) + (rawQuery?.let { "?$it" } ?: "") + (rawFragment?.let { "#$it" } ?: ""))
    fun toURL() = URL(t)
    fun toASCIIString() = quote(t, "%/:@!$&'()*+,;=?#[]")
    override fun toString() = t
    override fun equals(other: Any?) = other is URI && other.t == t
    override fun hashCode() = t.hashCode()
    override fun compareTo(other: URI) = t.compareTo(other.t)
    companion object {
        private val RX = Regex("^(([A-Za-z][A-Za-z0-9+.-]*):)?(//([^/?#]*))?([^?#]*)(\\?([^#]*))?(#(.*))?$", RegexOption.DOT_MATCHES_ALL)
        fun create(s: String): URI = try { URI(s) } catch (e: URISyntaxException) { throw IllegalArgumentException(e.message) }
        private fun check(s: String): String {
            for (i in s.indices) { val c = s[i]; if (c <= ' ' || c in "<>\"{}|\\^`" || c == '\u007f') throw URISyntaxException(s, "Illegal character at index $i"); if (c == '%' && (i + 2 >= s.length || s.substring(i + 1, i + 3).toIntOrNull(16) == null)) throw URISyntaxException(s, "Malformed escape pair at index $i") }
            if (s.isEmpty()) return s
            if (s.startsWith(":")) throw URISyntaxException(s, "Expected scheme name at index 0")
            if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:(//)?$").matches(s)) throw URISyntaxException(s, "Expected authority")
            return s
        }
        private fun quote(s: String, ok: String): String { val o = StringBuilder(); for (b in s.encodeToByteArray()) { val x = b.toInt() and 0xff; val c = x.toChar(); if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-._~" || c in ok) o.append(c) else { o.append('%'); o.append("0123456789ABCDEF"[x shr 4]); o.append("0123456789ABCDEF"[x and 15]) } }; return o.toString() }
        internal fun dec(s: String): String = if ('%' !in s) s else try { URLDecoder.decode(s.replace("+", "%2B"), Charset.UTF8) } catch (e: IllegalArgumentException) { s }
        internal fun norm(p: String): String { val out = ArrayList<String>(); val segs = p.split('/'); for ((i, s) in segs.withIndex()) when (s) { "." -> if (i == segs.size - 1) out.add(""); ".." -> { if (out.size > 1 || (out.size == 1 && out[0].isNotEmpty())) out.removeAt(out.size - 1); if (i == segs.size - 1) out.add("") }; else -> out.add(s) }; return out.joinToString("/") }
    }
}

class URL(private val t: String) {
    constructor(base: URL, s: String) : this(URI(base.t.replace(" ", "%20")).resolve(URI(s.trim().replace(" ", "%20"))).toString())
    private val s = t.trim()
    init { if (!Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:.*", RegexOption.DOT_MATCHES_ALL).matches(s)) throw MalformedURLException("no protocol: $t"); if (protocol !in setOf("http", "https", "file", "ftp", "jar")) throw MalformedURLException("unknown protocol: $protocol") }
    val protocol: String get() = s.substringBefore(':').lowercase()
    val authority: String? get() = if (s.substringAfter(':').startsWith("//")) s.substringAfter("//").takeWhile { it !in "/?#" } else null
    val userInfo: String? get() = authority?.let { if ('@' in it) it.substringBeforeLast('@') else null }
    val host: String get() = authority.orEmpty().substringAfterLast('@').let { if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':') }
    val port: Int get() = authority.orEmpty().substringAfterLast('@').let { if (it.startsWith("[")) it.substringAfter("]:", "") else it.substringAfter(':', "") }.toIntOrNull() ?: -1
    val defaultPort: Int get() = when (protocol) { "https" -> 443; "http" -> 80; else -> -1 }
    private val rest: String get() = s.substringAfter(':').let { if (it.startsWith("//")) it.substring(2).dropWhile { c -> c !in "/?#" } else it }
    val file: String get() = rest.substringBefore('#')
    val path: String get() = file.substringBefore('?')
    val query: String? get() = if ('?' in file) file.substringAfter('?') else null
    val ref: String? get() = if ('#' in rest) rest.substringAfter('#') else null
    fun toURI() = URI(s)
    fun toExternalForm() = s
    fun openConnection(): HttpURLConnection = HttpsURLConnectionImpl(this)
    fun openStream(): java.io.InputStream = openConnection().inputStream
    fun readText(c: Charset = Charset.UTF8): String = openStream().use { val b = it.readBytes(); c.decodeBytes(b, 0, b.size) }
    override fun toString() = s
    override fun equals(other: Any?) = other is URL && other.s == s
    override fun hashCode() = s.hashCode()
}
typealias URLConnection = HttpURLConnection

/** java.net's own client, on top of the OkHttp one. */
abstract class HttpURLConnection(val url: URL) {
    var requestMethod = "GET"
    var connectTimeout = 0
    var readTimeout = 0
    var instanceFollowRedirects = true
    var doOutput = false
    var doInput = true
    var useCaches = true
    private val headers = ArrayList<Pair<String, String>>()
    private val out = java.io.ByteArrayOutputStream()
    private var r: okhttp3.Response? = null
    fun setRequestProperty(k: String, v: String) { headers.removeAll { it.first.equals(k, true) }; headers.add(k to v) }
    fun addRequestProperty(k: String, v: String) { headers.add(k to v) }
    val outputStream: java.io.OutputStream get() { if (requestMethod == "GET") requestMethod = "POST"; return out }
    fun setFixedLengthStreamingMode(n: Int) {}
    fun setChunkedStreamingMode(n: Int) {}
    private fun go(): okhttp3.Response = r ?: run {
        val q = okhttp3.Request.Builder().url(url.toString())
        headers.forEach { q.addHeader(it.first, it.second) }
        val b = out.toByteArray()
        q.method(requestMethod, if (requestMethod in setOf("POST", "PUT", "PATCH")) okhttp3.RequestBody.create(null, b) else null)
        okhttp3.OkHttpClient.Builder().followRedirects(instanceFollowRedirects).followSslRedirects(false)
            .connectTimeout(connectTimeout.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS).readTimeout(readTimeout.toLong(), java.util.concurrent.TimeUnit.MILLISECONDS).build()
            .newCall(q.build()).execute().also { r = it }
    }
    fun connect() { if (!doOutput) go() }
    val responseCode: Int get() = go().code
    val responseMessage: String get() = go().message
    val inputStream: java.io.InputStream get() { val x = go(); if (x.code >= 400) throw if (x.code == 404) java.io.FileNotFoundException(url.toString()) else IOException("Server returned HTTP response code: ${x.code} for URL: $url"); return x.body.byteStream() }
    val errorStream: java.io.InputStream? get() = go().let { if (it.code >= 400) it.body.byteStream() else null }
    fun getHeaderField(n: String): String? = go().header(n)
    val headerFields: Map<String, List<String>> get() = go().headers.toMultimap()
    val contentType: String? get() = getHeaderField("Content-Type")
    val contentLength: Int get() = contentLengthLong.toInt()
    val contentLengthLong: Long get() = getHeaderField("Content-Length")?.toLongOrNull() ?: -1
    val contentEncoding: String? get() = getHeaderField("Content-Encoding")
    fun disconnect() { r?.close() }
    companion object {
        const val HTTP_OK = 200; const val HTTP_CREATED = 201; const val HTTP_NO_CONTENT = 204; const val HTTP_PARTIAL = 206; const val HTTP_MOVED_PERM = 301; const val HTTP_MOVED_TEMP = 302; const val HTTP_SEE_OTHER = 303; const val HTTP_NOT_MODIFIED = 304
        const val HTTP_BAD_REQUEST = 400; const val HTTP_UNAUTHORIZED = 401; const val HTTP_FORBIDDEN = 403; const val HTTP_NOT_FOUND = 404; const val HTTP_CONFLICT = 409; const val HTTP_INTERNAL_ERROR = 500; const val HTTP_UNAVAILABLE = 503
    }
}
private class HttpsURLConnectionImpl(u: URL) : javax.net.ssl.HttpsURLConnection(u)

class Proxy(val type: Type, val address: SocketAddress?) { enum class Type { DIRECT, HTTP, SOCKS }; fun type() = type; companion object { val NO_PROXY = Proxy(Type.DIRECT, null) } }
open class SocketAddress
open class InetSocketAddress(val hostName: String, val port: Int, private val a: InetAddress? = null) : SocketAddress() {
    constructor(port: Int) : this("0.0.0.0", port)
    constructor(a: InetAddress, port: Int) : this(a.hostAddress ?: "", port, a)
    val hostString: String get() = hostName
    val address: InetAddress? by lazy { a ?: try { InetAddress.getByName(hostName) } catch (e: UnknownHostException) { null } }
    val isUnresolved get() = address == null
}
interface CookieStore
open class CookieManager
object IDN { const val ALLOW_UNASSIGNED = 1; fun toASCII(s: String, f: Int = 0): String = okhttp3.internal.Hosts.ascii(s) }

package okhttp3
import arvio.compat.text.Regex
import arvio.compat.text.replace
import arvio.compat.text.split

import java.net.URLDecoder

/** Same rules as OkHttp's: what it encodes, what it leaves, what it refuses. */
class HttpUrl internal constructor(val scheme: String, val username: String, val password: String, val host: String, val port: Int, val pathSegments: List<String>, private val queryNv: List<String?>?, val fragment: String?, private val url: String) {
    val isHttps get() = scheme == "https"
    private val pathStart get() = url.indexOf('/', scheme.length + 3)
    val encodedUsername: String get() = if (username.isEmpty()) "" else url.substring(scheme.length + 3).takeWhile { it !in ":@" }
    val encodedPassword: String get() = if (password.isEmpty()) "" else url.substring(url.indexOf(':', scheme.length + 3) + 1, url.indexOf('@'))
    val pathSize get() = pathSegments.size
    val encodedPath: String get() = url.substring(pathStart).takeWhile { it != '?' && it != '#' }
    val encodedPathSegments: List<String> get() = encodedPath.substring(1).split('/')
    val encodedQuery: String? get() { if (queryNv == null) return null; val s = url.indexOf('?') + 1; val e = url.indexOf('#', s); return url.substring(s, if (e < 0) url.length else e) }
    val query: String? get() = queryNv?.let { buildString { join(it, this) } }
    val querySize get() = (queryNv?.size ?: 0) / 2
    fun queryParameter(n: String): String? { val q = queryNv ?: return null; for (i in q.indices step 2) if (q[i] == n) return q[i + 1]; return null }
    val queryParameterNames: Set<String> get() = LinkedHashSet<String>().also { s -> queryNv?.let { q -> for (i in q.indices step 2) s.add(q[i]!!) } }
    fun queryParameterValues(n: String): List<String?> = ArrayList<String?>().also { s -> queryNv?.let { q -> for (i in q.indices step 2) if (q[i] == n) s.add(q[i + 1]) } }
    fun queryParameterName(i: Int): String = queryNv!![i * 2]!!
    fun queryParameterValue(i: Int): String? = queryNv!![i * 2 + 1]
    val encodedFragment: String? get() = fragment?.let { url.substring(url.indexOf('#') + 1) }
    fun toUrl() = java.net.URL(url)
    fun toUri(): java.net.URI = try { java.net.URI(newBuilder().strict()) } catch (e: java.net.URISyntaxException) { java.net.URI.create(url.replace(Regex("[\\u0000-\\u001F\\u007F-\\u009F\\p{javaWhitespace}]".replace("\\p{javaWhitespace}", "\\s")), "")) }
    fun redact(): String = newBuilder("/...")!!.username("").password("").build().toString()
    fun resolve(l: String): HttpUrl? = newBuilder(l)?.build()
    fun newBuilder(l: String): Builder? = try { Builder().parse(this, l) } catch (_: IllegalArgumentException) { null }
    fun newBuilder(): Builder = Builder().also { b -> b.scheme = scheme; b.user = encodedUsername; b.pass = encodedPassword; b.host = host; b.port = if (port != defaultPort(scheme)) port else -1; b.path.clear(); b.path.addAll(encodedPathSegments); b.encodedQuery(encodedQuery); b.frag = encodedFragment }
    fun topPrivateDomain(): String? { val p = host.split('.'); if (p.size < 2 || p.last().all { it.isDigit() } || ':' in host) return null; val two = p.size > 2 && p[p.size - 2] in setOf("co", "com", "org", "net", "gov", "edu", "ac") && p.last().length == 2; return p.takeLast(if (two) 3 else 2).joinToString(".") }
    override fun equals(other: Any?) = other is HttpUrl && other.url == url
    override fun hashCode() = url.hashCode()
    override fun toString() = url

    class Builder {
        internal var scheme: String? = null; internal var user = ""; internal var pass = ""; internal var host: String? = null; internal var port = -1
        internal val path = arrayListOf(""); internal var q: MutableList<String?>? = null; internal var frag: String? = null
        fun scheme(s: String) = apply { scheme = when (s.lowercase()) { "http" -> "http"; "https" -> "https"; else -> throw IllegalArgumentException("unexpected scheme: $s") } }
        fun username(s: String) = apply { user = enc(s, USER) }
        fun encodedUsername(s: String) = apply { user = enc(s, USER, true) }
        fun password(s: String) = apply { pass = enc(s, USER) }
        fun encodedPassword(s: String) = apply { pass = enc(s, USER, true) }
        fun host(s: String) = apply { host = okhttp3.internal.Hosts.canonical(dec(s)) ?: throw IllegalArgumentException("unexpected host: $s") }
        fun port(n: Int) = apply { require(n in 1..65535) { "unexpected port: $n" }; port = n }
        fun addPathSegment(s: String) = apply { push(s, false, false) }
        fun addPathSegments(s: String) = apply { segs(s, false) }
        fun addEncodedPathSegment(s: String) = apply { push(s, false, true) }
        fun addEncodedPathSegments(s: String) = apply { segs(s, true) }
        private fun segs(s: String, e: Boolean) { var o = 0; do { val x = s.indexOfAny(charArrayOf('/', '\\'), o).let { if (it < 0) s.length else it }; push(s.substring(o, x), x < s.length, e); o = x + 1 } while (o <= s.length) }
        fun setPathSegment(i: Int, s: String) = apply { val x = enc(s, SEG); require(!dot(x) && !dots(x)) { "unexpected path segment: $s" }; path[i] = x }
        fun setEncodedPathSegment(i: Int, s: String) = apply { path[i] = enc(s, SEG, true) }
        fun removePathSegment(i: Int) = apply { path.removeAt(i); if (path.isEmpty()) path.add("") }
        fun encodedPath(s: String) = apply { require(s.startsWith("/")) { "unexpected encodedPath: $s" }; resolvePath(s, 0, s.length) }
        fun query(s: String?) = apply { q = s?.let { split(enc(it, QUERY, false, plus = true)) } }
        fun encodedQuery(s: String?) = apply { q = s?.let { split(enc(it, QUERY, true, plus = true)) } }
        fun addQueryParameter(n: String, v: String?) = apply { (q ?: ArrayList<String?>().also { q = it }).let { it.add(enc(n, PART, false, plus = true)); it.add(v?.let { x -> enc(x, PART, false, plus = true) }) } }
        fun addEncodedQueryParameter(n: String, v: String?) = apply { (q ?: ArrayList<String?>().also { q = it }).let { it.add(enc(n, PARTE, true, plus = true)); it.add(v?.let { x -> enc(x, PARTE, true, plus = true) }) } }
        fun setQueryParameter(n: String, v: String?) = apply { removeAllQueryParameters(n); addQueryParameter(n, v) }
        fun setEncodedQueryParameter(n: String, v: String?) = apply { removeAllEncodedQueryParameters(n); addEncodedQueryParameter(n, v) }
        fun removeAllQueryParameters(n: String) = apply { drop(enc(n, PART, false, plus = true)) }
        fun removeAllEncodedQueryParameters(n: String) = apply { drop(enc(n, PARTE, true, plus = true)) }
        private fun drop(n: String) { val l = q ?: return; var i = l.size - 2; while (i >= 0) { if (l[i] == n) { l.removeAt(i + 1); l.removeAt(i) }; i -= 2 }; if (l.isEmpty()) q = null }
        fun fragment(s: String?) = apply { frag = s?.let { enc(it, "", false, uni = true) } }
        fun encodedFragment(s: String?) = apply { frag = s?.let { enc(it, "", true, uni = true) } }
        internal fun strict() = build().let { u -> val b = StringBuilder(); for (c in u.toString()) { if (c in "\"<>^`{|}\\[] " || c.code > 126 || c < ' ') for (x in c.toString().encodeToByteArray()) b.append('%').append((x.toInt() and 0xff).toString(16).uppercase().padStart(2, '0')) else b.append(c) }; b.toString() }
        private fun push(s: String, slash: Boolean, e: Boolean) {
            val x = enc(s, SEG, e)
            if (dot(x)) return
            if (dots(x)) { if (path.removeAt(path.size - 1).isEmpty() && path.isNotEmpty()) path[path.size - 1] = "" else path.add(""); return }
            if (path.last().isEmpty()) path[path.size - 1] = x else path.add(x)
            if (slash) path.add("")
        }
        private fun dot(s: String) = s == "." || s.equals("%2e", true)
        private fun dots(s: String) = s == ".." || s.equals("%2e.", true) || s.equals(".%2e", true) || s.equals("%2e%2e", true)
        private fun resolvePath(s: String, from: Int, to: Int) {
            var p = from; if (p == to) return
            if (s[p] == '/' || s[p] == '\\') { path.clear(); path.add(""); p++ } else path[path.size - 1] = ""
            while (p < to) { var e = p; while (e < to && s[e] != '/' && s[e] != '\\') e++; push(s.substring(p, e), e < to, true); p = if (e < to) e + 1 else e }
        }
        internal fun parse(base: HttpUrl?, input: String): Builder {
            val s = input.trim { it == ' ' || it == '\t' || it == '\n' || it == '\r' || it == '\u000C' }
            var p = 0; val n = s.length
            val sm = Regex("^([A-Za-z][A-Za-z0-9+.-]*):").find(s)
            if (sm != null) { when { s.startsWith("https:", true) -> { scheme = "https"; p = 6 }; s.startsWith("http:", true) -> { scheme = "http"; p = 5 }; else -> throw IllegalArgumentException("Expected URL scheme 'http' or 'https' but was '${sm.groupValues[1]}'") } }
            else if (base != null) scheme = base.scheme else throw IllegalArgumentException("Expected URL scheme 'http' or 'https' but no scheme was found for " + if (s.length > 6) s.take(6) + "..." else s)
            var sl = 0; while (p + sl < n && (s[p + sl] == '/' || s[p + sl] == '\\')) sl++
            if (sl >= 2 || base == null || base.scheme != scheme) {
                p += sl
                var hu = false; var hp = false
                while (true) {
                    var e = p; while (e < n && s[e] !in "@/\\?#") e++
                    if (e < n && s[e] == '@') {
                        if (!hp) { val c = s.indexOf(':', p).let { if (it < 0 || it > e) e else it }; val x = enc(s.substring(p, c), USER, true); user = if (hu) "$user%40$x" else x; if (c != e) { hp = true; pass = enc(s.substring(c + 1, e), USER, true) }; hu = true } else pass = pass + "%40" + enc(s.substring(p, e), USER, true)
                        p = e + 1; continue
                    }
                    var c = p; while (c < e && s[c] != ':') { if (s[c] == '[') while (++c < e && s[c] != ']') {}; if (c < e) c++ }
                    host = okhttp3.internal.Hosts.canonical(dec(s.substring(p, c))) ?: throw IllegalArgumentException("Invalid URL host: \"${s.substring(p, c)}\"")
                    if (c + 1 < e) { port = s.substring(c + 1, e).toIntOrNull()?.takeIf { it in 1..65535 } ?: throw IllegalArgumentException("Invalid URL port: \"${s.substring(c + 1, e)}\"") }
                    p = e; break
                }
            } else {
                user = base.encodedUsername; pass = base.encodedPassword; host = base.host; port = if (base.port != defaultPort(base.scheme)) base.port else -1
                path.clear(); path.addAll(base.encodedPathSegments)
                if (p == n || s[p] == '#') encodedQuery(base.encodedQuery)
            }
            var e = p; while (e < n && s[e] != '?' && s[e] != '#') e++
            resolvePath(s, p, e); p = e
            if (p < n && s[p] == '?') { val h = s.indexOf('#', p).let { if (it < 0) n else it }; q = split(enc(s.substring(p + 1, h), QUERY, true, plus = true)); p = h }
            if (p < n && s[p] == '#') frag = enc(s.substring(p + 1), "", true, uni = true)
            return this
        }
        fun build(): HttpUrl {
            val sc = scheme ?: throw IllegalStateException("scheme == null"); val h = host ?: throw IllegalStateException("host == null"); val po = if (port != -1) port else defaultPort(sc)
            return HttpUrl(sc, dec(user), dec(pass), h, po, path.map { dec(it) }, q?.map { it?.let { x -> dec(x, true) } }, frag?.let { dec(it) }, toString())
        }
        override fun toString(): String = buildString {
            append(scheme ?: "").append("://")
            if (user.isNotEmpty() || pass.isNotEmpty()) { append(user); if (pass.isNotEmpty()) append(':').append(pass); append('@') }
            host?.let { if (':' in it) append('[').append(it).append(']') else append(it) }
            if (port != -1 && port != defaultPort(scheme ?: "")) append(':').append(port)
            for (s in path) append('/').append(s)
            q?.let { append('?'); join(it, this) }
            frag?.let { append('#').append(it) }
        }
    }
    companion object {
        private const val USER = " \"':;<=>@[]^`{}|/\\?#"
        private const val SEG = " \"<>^`{}|/\\?#"
        private const val QUERY = " \"'<>#"
        private const val PART = " !\"#$&'(),/:;<=>?@[]\\^`{|}~"
        private const val PARTE = " \"'<>#&="
        fun defaultPort(s: String) = when (s) { "http" -> 80; "https" -> 443; else -> -1 }
        private fun join(q: List<String?>, o: StringBuilder) { for (i in q.indices step 2) { if (i > 0) o.append('&'); o.append(q[i]); q[i + 1]?.let { o.append('=').append(it) } } }
        private fun split(s: String): MutableList<String?> { val r = ArrayList<String?>(); var p = 0; while (p <= s.length) { val a = s.indexOf('&', p).let { if (it < 0) s.length else it }; val e = s.indexOf('=', p); if (e < 0 || e > a) { r.add(s.substring(p, a)); r.add(null) } else { r.add(s.substring(p, e)); r.add(s.substring(e + 1, a)) }; p = a + 1 }; return r }
        private fun dec(s: String, plus: Boolean = false): String {
            if ('%' !in s && !(plus && '+' in s)) return s
            val b = java.io.ByteArrayOutputStream(s.length); var i = 0
            val src = s
            while (i < src.length) { val c = src[i]; if (c == '%' && i + 2 < src.length) { val a = src[i + 1].digitToIntOrNull(16); val d = src[i + 2].digitToIntOrNull(16); if (a != null && d != null) { b.write(a * 16 + d); i += 3; continue } } else if (c == '+' && plus) { b.write(32); i++; continue }; val n = if (c.isHighSurrogate() && i + 1 < src.length) 2 else 1; b.write(src.substring(i, i + n).encodeToByteArray()); i += n }
            return b.toByteArray().decodeToString()
        }
        /** @param done the text is already encoded: only repair it. */
        private fun enc(s: String, set: String, done: Boolean = false, plus: Boolean = false, uni: Boolean = false): String {
            var o: StringBuilder? = null; var i = 0
            while (i < s.length) {
                val c = s[i]; val n = if (c.isHighSurrogate() && i + 1 < s.length) 2 else 1
                val bad = c < ' ' || c == '\u007f' || (c >= '\u0080' && !uni) || c in set || (c == '%' && (!done || !(i + 2 < s.length && s[i + 1].digitToIntOrNull(16) != null && s[i + 2].digitToIntOrNull(16) != null)))
                if (bad || (plus && c == '+' && !done) || (done && c in "\t\n\u000C\r")) {
                    val b = o ?: StringBuilder(s.length + 16).append(s, 0, i).also { o = it }
                    if (done && c in "\t\n\u000C\r") {} else for (x in s.substring(i, i + n).encodeToByteArray()) { b.append('%'); b.append(HEX[x.toInt() shr 4 and 15]); b.append(HEX[x.toInt() and 15]) }
                } else o?.append(s, i, i + n)
                i += n
            }
            return o?.toString() ?: s
        }
        private const val HEX = "0123456789ABCDEF"
        fun String.toHttpUrl(): HttpUrl = Builder().parse(null, this).build()
        fun String.toHttpUrlOrNull(): HttpUrl? = try { toHttpUrl() } catch (_: IllegalArgumentException) { null }
        fun java.net.URL.toHttpUrlOrNull(): HttpUrl? = toString().toHttpUrlOrNull()
        fun java.net.URI.toHttpUrlOrNull(): HttpUrl? = toString().toHttpUrlOrNull()
        fun parse(s: String): HttpUrl? = s.toHttpUrlOrNull()
        fun get(s: String): HttpUrl = s.toHttpUrl()
    }
}

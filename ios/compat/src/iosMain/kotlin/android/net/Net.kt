@file:Suppress("unused")
package android.net

import java.io.File
import platform.Network.*

abstract class Uri : Comparable<Uri>, android.os.Parcelable {
    abstract val scheme: String?; abstract val encodedSchemeSpecificPart: String?; abstract val encodedAuthority: String?; abstract val encodedPath: String?; abstract val encodedQuery: String?; abstract val encodedFragment: String?
    val isHierarchical get() = encodedSchemeSpecificPart?.startsWith("/") == true || scheme == null; val isOpaque get() = !isHierarchical; val isRelative get() = scheme == null; val isAbsolute get() = !isRelative
    val schemeSpecificPart get() = decode(encodedSchemeSpecificPart); val authority get() = decode(encodedAuthority); val path get() = decode(encodedPath); val query get() = decode(encodedQuery); val fragment get() = decode(encodedFragment)
    val encodedUserInfo: String? get() = encodedAuthority?.let { val i = it.lastIndexOf('@'); if (i < 0) null else it.substring(0, i) }; val userInfo get() = decode(encodedUserInfo)
    private val hp get() = encodedAuthority?.substringAfterLast('@'); private fun colon(s: String): Int { val i = s.lastIndexOf(':'); return if (i >= 0 && s.substring(i + 1).all { it.isDigit() } && s.indexOf(']') < i) i else -1 }
    val host: String? get() = hp?.let { val i = colon(it); decode(if (i < 0) it else it.substring(0, i)) }
    val port: Int get() = hp?.let { val i = colon(it); if (i < 0) -1 else it.substring(i + 1).toIntOrNull() } ?: -1
    val pathSegments: List<String> get() = encodedPath?.split('/')?.filter { it.isNotEmpty() }?.map { decode(it)!! }.orEmpty()
    val lastPathSegment: String? get() = pathSegments.lastOrNull()
    private fun pairs() = encodedQuery?.split('&')?.filter { it.isNotEmpty() }?.map { val i = it.indexOf('='); if (i < 0) it to "" else it.substring(0, i) to it.substring(i + 1) }.orEmpty()
    private fun no() { if (isOpaque) throw UnsupportedOperationException("This isn't a hierarchical URI.") }
    fun getQueryParameter(k: String): String? { no(); val e = encode(k); return pairs().firstOrNull { it.first == e || it.first == k }?.second?.let { decode(it.replace('+', ' ')) } }
    fun getQueryParameters(k: String): List<String> { no(); return pairs().filter { it.first == encode(k) }.map { decode(it.second.replace('+', ' '))!! } }
    fun getBooleanQueryParameter(k: String, d: Boolean) = getQueryParameter(k)?.lowercase()?.let { it != "false" && it != "0" } ?: d
    val queryParameterNames: Set<String> get() { no(); return pairs().map { decode(it.first)!! }.toSet() }
    fun normalizeScheme() = parse(toString().let { s -> val i = s.indexOf(':'); if (i > 0 && scheme != null) s.substring(0, i).lowercase() + s.substring(i) else s })
    fun buildUpon() = Builder().also { b -> b.scheme(scheme); if (isOpaque) b.encodedOpaquePart(encodedSchemeSpecificPart) else { b.encodedAuthority(encodedAuthority); b.encodedPath(encodedPath); b.encodedQuery(encodedQuery) }; b.encodedFragment(encodedFragment) }
    override fun compareTo(other: Uri) = toString().compareTo(other.toString()); override fun equals(other: Any?) = other is Uri && other.toString() == toString(); override fun hashCode() = toString().hashCode()
    private class Str(private val s: String) : Uri() {
        private val c = s.indexOf(':').let { i -> if (i > 0 && s.substring(0, i).all { it.isLetterOrDigit() || it in "+-." }) i else -1 }; private val f = s.indexOf('#', c + 1)
        override val scheme = if (c < 0) null else s.substring(0, c); override val encodedSchemeSpecificPart = s.substring(c + 1, if (f < 0) s.length else f); override val encodedFragment = if (f < 0) null else s.substring(f + 1)
        private val ssp = encodedSchemeSpecificPart; private val au = ssp.startsWith("//"); private val ae = if (au) ssp.indexOfAny(charArrayOf('/', '\\', '?'), 2).let { if (it < 0) ssp.length else it } else 0; private val q = ssp.indexOf('?', ae); private val hi = c < 0 || ssp.startsWith("/")
        override val encodedAuthority = if (hi && au) ssp.substring(2, ae) else null; override val encodedPath = if (hi) ssp.substring(ae, if (q < 0) ssp.length else q) else null; override val encodedQuery = if (hi && q >= 0) ssp.substring(q + 1) else null
        override fun toString() = s
    }
    class Builder {
        private var s: String? = null; private var o: String? = null; private var a: String? = null; private var p: String? = null; private var q: String? = null; private var f: String? = null
        fun scheme(x: String?) = apply { s = x }; fun opaquePart(x: String?) = apply { o = encode(x) }; fun encodedOpaquePart(x: String?) = apply { o = x }; fun authority(x: String?) = apply { a = encode(x, "$,;:@&=+") }; fun encodedAuthority(x: String?) = apply { a = x }; fun path(x: String?) = apply { p = encode(x, "/") }; fun encodedPath(x: String?) = apply { p = x }
        fun appendPath(x: String) = appendEncodedPath(encode(x)!!); fun appendEncodedPath(x: String) = apply { p = (p.orEmpty().removeSuffix("/")) + "/" + x.removePrefix("/") }
        fun query(x: String?) = apply { q = encode(x, "&=") }; fun encodedQuery(x: String?) = apply { q = x }; fun clearQuery() = apply { q = null }; fun appendQueryParameter(k: String, v: String?) = apply { val e = encode(k) + "=" + encode(v ?: "null"); q = if (q.isNullOrEmpty()) e else "$q&$e" }; fun fragment(x: String?) = apply { f = encode(x) }; fun encodedFragment(x: String?) = apply { f = x }
        fun build(): Uri = parse(toString())
        override fun toString() = buildString { if (s != null) append(s).append(':'); if (o != null) append(o) else { if (a != null) append("//").append(a); val x = p; if (x != null) { if (x.isNotEmpty() && !x.startsWith("/") && (a != null || s != null)) append('/'); append(x) }; if (q != null) append('?').append(q) }; if (f != null) append('#').append(f) }
    }
    companion object {
        val EMPTY: Uri = Str("")
        fun parse(s: String): Uri = Str(s)
        fun fromFile(f: File): Uri = Str("file://" + encode(f.absolutePath, "/"))
        fun fromParts(s: String, p: String, f: String?): Uri = Str("$s:" + encode(p) + (f?.let { "#" + encode(it) } ?: ""))
        fun withAppendedPath(u: Uri, p: String) = u.buildUpon().appendEncodedPath(p).build()
        fun encode(s: String?, allow: String? = null): String? { if (s == null) return null; var o: StringBuilder? = null; for (i in s.indices) { val c = s[i]; if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "_-!.~'()*" || (allow != null && c in allow)) o?.append(c) else { val b = o ?: StringBuilder(s.length + 16).append(s, 0, i).also { o = it }; if (c.isLowSurrogate() && i > 0 && s[i - 1].isHighSurrogate()) continue; for (x in s.substring(i, if (c.isHighSurrogate() && i + 1 < s.length) i + 2 else i + 1).encodeToByteArray()) b.append('%').append(H[x.toInt() shr 4 and 15]).append(H[x.toInt() and 15]) } }; return o?.toString() ?: s }
        private const val H = "0123456789ABCDEF"
        fun decode(s: String?): String? { if (s == null || '%' !in s) return s; val b = java.io.ByteArrayOutputStream(s.length); var i = 0; while (i < s.length) { val c = s[i]; if (c == '%' && i + 2 < s.length) { val v = s.substring(i + 1, i + 3).toIntOrNull(16); if (v != null) { b.write(v); i += 3; continue } }; val n = if (c.isHighSurrogate() && i + 1 < s.length) 2 else 1; b.write(s.substring(i, i + n).encodeToByteArray()); i += n }; return b.toByteArray().decodeToString() }
    }
}
fun Uri.toFile(): File = File(path!!)

class Network internal constructor(internal val id: Long) { val networkHandle get() = id; override fun toString() = id.toString(); override fun equals(other: Any?) = other is Network && other.id == id; override fun hashCode() = id.toInt(); fun bindSocket(s: Any) {} }
class NetworkCapabilities internal constructor(private val caps: Set<Int>, private val tr: Set<Int>) {
    fun hasCapability(c: Int) = c in caps; fun hasTransport(t: Int) = t in tr; val linkDownstreamBandwidthKbps = if (3 in tr) 1_000_000 else if (1 in tr) 200_000 else 30_000; val linkUpstreamBandwidthKbps = linkDownstreamBandwidthKbps / 4; val transportInfo: Any? = null; val signalStrength = -50
    companion object { const val NET_CAPABILITY_NOT_METERED = 11; const val NET_CAPABILITY_INTERNET = 12; const val NET_CAPABILITY_VALIDATED = 16; const val TRANSPORT_CELLULAR = 0; const val TRANSPORT_WIFI = 1; const val TRANSPORT_BLUETOOTH = 2; const val TRANSPORT_ETHERNET = 3; const val TRANSPORT_VPN = 4 }
}
class NetworkRequest { class Builder { fun addCapability(c: Int) = this; fun addTransportType(t: Int) = this; fun build() = NetworkRequest() } }
class NetworkInfo internal constructor(val isConnected: Boolean) { val isConnectedOrConnecting get() = isConnected; val type = 1; val typeName = "" }
class LinkAddress(val address: java.net.InetAddress)
class LinkProperties { val privateDnsServerName: String? = null; val linkAddresses: List<LinkAddress> = emptyList(); val dnsServers: List<java.net.InetAddress> = emptyList(); val interfaceName: String? = null }
class ConnectivityManager internal constructor() {
    open class NetworkCallback(f: Int = 0) { open fun onAvailable(network: Network) {}; open fun onLost(network: Network) {}; open fun onLosing(network: Network, ms: Int) {}; open fun onUnavailable() {}; open fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {}; open fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {} }
    private val l = java.util.concurrent.CopyOnWriteArrayList<NetworkCallback>(); private var now: Network? = null; private var caps: NetworkCapabilities? = null; private var n = 0L; private val first = java.util.concurrent.CountDownLatch(1); private val q = platform.darwin.dispatch_queue_create("arvio.net", null)
    private val m = nw_path_monitor_create()
    init {
        nw_path_monitor_set_queue(m, q)
        nw_path_monitor_set_update_handler(m) { p ->
            val ok = nw_path_get_status(p) == nw_path_status_satisfied
            if (!ok) { val o = now; now = null; caps = null; if (o != null) for (x in l) x.onLost(o) } else {
                val t = HashSet<Int>(); if (nw_path_uses_interface_type(p, nw_interface_type_wifi)) t.add(1); if (nw_path_uses_interface_type(p, nw_interface_type_cellular)) t.add(0); if (nw_path_uses_interface_type(p, nw_interface_type_wired)) t.add(3); if (nw_path_uses_interface_type(p, nw_interface_type_other)) t.add(4)
                val c = NetworkCapabilities(setOf(12, 16) + (if (nw_path_is_expensive(p)) emptySet() else setOf(11)), t); val new = now == null || (caps?.let { o -> t.any { !o.hasTransport(it) } } == true)
                caps = c; if (new) now = Network(++n); val w = now!!; for (x in l) { if (new) x.onAvailable(w); x.onCapabilitiesChanged(w, c) }
            }
            first.countDown()
        }
        nw_path_monitor_start(m)
    }
    private fun wait() { if (first.count > 0) first.await(300, java.util.concurrent.TimeUnit.MILLISECONDS) }
    val activeNetwork: Network? get() { wait(); return now }
    val activeNetworkInfo: NetworkInfo? get() = activeNetwork?.let { NetworkInfo(true) }
    val allNetworks: Array<Network> get() = listOfNotNull(activeNetwork).toTypedArray()
    val isActiveNetworkMetered: Boolean get() { wait(); return caps?.hasCapability(11) == false }
    fun getNetworkCapabilities(w: Network?): NetworkCapabilities? = if (w == null) null else caps
    fun getLinkProperties(w: Network?): LinkProperties? = null
    fun registerNetworkCallback(r: NetworkRequest, c: NetworkCallback) = registerDefaultNetworkCallback(c)
    fun registerDefaultNetworkCallback(c: NetworkCallback) { platform.darwin.dispatch_async(q) { l.add(c); val w = now; if (w != null) { c.onAvailable(w); caps?.let { c.onCapabilitiesChanged(w, it) } } } }
    fun unregisterNetworkCallback(c: NetworkCallback) { l.remove(c) }
}
class DhcpInfo { val ipAddress = 0; val gateway = 0 }

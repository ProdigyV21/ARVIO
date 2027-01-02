package arvio.compat.player
import arvio.compat.text.Regex
import arvio.compat.text.contains
import arvio.compat.text.replace
import arvio.compat.text.replaceFirst
import arvio.compat.text.split

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DirectFactory
import androidx.media3.datasource.okhttp.OkHttpDataSource
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * How the player gets at a stream. An ordinary address is opened by the player itself. Anything the app reads in a way
 * of its own (kept songs, paused live TV, channels with their own session) is offered to it by a small server inside the app.
 */
internal class Plan(val url: String, val headers: Map<String, String>, val agent: String?, val bridge: Bridged?) {
    /** The address for the one that reads along. */
    val copy: String get() = if (bridge?.share == null) url else Bridge.along(url)
}
/** The newest part of what the player downloaded, for the one that reads along (speech recognition, the dub). */
internal class Share {
    class Part(val url: String, val from: Long) { val blocks = ArrayDeque<ByteArray>(); var first = from; var end = from; var done = false; var type: String? = null; var length = -1L; var touched = 0L }
    private val lock = Any(); private val parts = ArrayList<Part>(); private var size = 0L; private var turn = 0L; @kotlin.concurrent.Volatile private var closed = false
    fun begin(url: String, from: Long, length: Long, type: String?): Part = synchronized(lock) { parts.removeAll { p -> (p.url == url && p.from == from).also { if (it) size -= p.end - p.first } }; Part(url, from).also { it.length = length; it.type = type; it.touched = ++turn; parts.add(it) } }
    fun add(p: Part, b: ByteArray, n: Int) { synchronized(lock) { if (closed || p !in parts) return; p.blocks.addLast(b.copyOf(n)); p.end += n; size += n; p.touched = ++turn
        while (size > MOST) { val x = parts.filter { it.blocks.isNotEmpty() && (it !== p || it.blocks.size > 1) }.minByOrNull { it.touched } ?: break; val k = x.blocks.removeFirst(); x.first += k.size; size -= k.size; if (x !== p && x.blocks.isEmpty()) parts.remove(x) } } }
    fun end(p: Part) { synchronized(lock) { p.done = true } }
    /** The part with this place in it, or where it is about to come. */
    fun find(url: String, at: Long): Part? = synchronized(lock) { parts.lastOrNull { it.url == url && (at in it.first until it.end || at == it.end && !it.done) } }
    /** For a stream without an end: the part that still grows. */
    fun growing(url: String): Part? = synchronized(lock) { parts.lastOrNull { it.url == url && !it.done && it.length < 0 } }
    /** Bytes from a place on: null at the end or when they are gone, empty when they still have to come. */
    fun read(p: Part, at: Long): ByteArray? = synchronized(lock) { if (closed || at < p.first) return@synchronized null; if (at >= p.end) return@synchronized if (p.done) null else NONE; var k = p.first; for (b in p.blocks) { if (at < k + b.size) return@synchronized if (at == k) b else b.copyOfRange((at - k).toInt(), b.size); k += b.size }; NONE }
    fun close() { synchronized(lock) { closed = true; parts.clear(); size = 0 } }
    companion object { private const val MOST = 48L shl 20; val NONE = ByteArray(0) }
}
internal class Bridged(val factory: DataSource.Factory, val hls: Boolean, val share: Share? = null) { @kotlin.concurrent.Volatile var failure: Throwable? = null; @kotlin.concurrent.Volatile var closed = false; val id = Bridge.nextId(); fun close() { closed = true; share?.close(); Bridge.forget(this) } }
/** [share]: keep what is downloaded for a moment, so that a second reader needs no download of its own: see [Plan.copy]. */
internal fun plan(f: DataSource.Factory, uri: Uri, hls: Boolean, share: Boolean = false): Plan {
    if (share && uri.scheme?.startsWith("http") == true) return bridge(f, uri, hls, Share())
    var x: DataSource.Factory? = f; var u = uri; var h: Map<String, String> = emptyMap(); var a: String? = null
    while (x != null) { val d = x as? DirectFactory ?: return bridge(f, uri, hls); if (x is OkHttpDataSource.Factory && x.client !is okhttp3.OkHttpClient) return bridge(f, uri, hls); u = d.rewrite(u); h = d.headers(u) + h; a = d.userAgent() ?: a; x = d.inner }
    if (u.scheme == null || u.scheme == "file") return Plan(u.path ?: "", emptyMap(), null, null)
    if (u.scheme == "content" || u.scheme == "android.resource") return bridge(f, uri, hls)
    return Plan(u.toString(), h, a, null)
}
private fun bridge(f: DataSource.Factory, u: Uri, hls: Boolean, s: Share? = null): Plan { val b = Bridged(f, hls, s); return Plan(Bridge.address(b, u.toString()), emptyMap(), null, b) }

internal object Bridge {
    private val all = HashMap<Int, Bridged>(); private var n = 0; private var server: ServerSocket? = null
    fun nextId() = synchronized(all) { ++n }; fun forget(b: Bridged) { synchronized(all) { all.remove(b.id) } }
    fun address(b: Bridged, u: String): String = synchronized(all) { all[b.id] = b; val s = server ?: ServerSocket(0, 50, InetAddress.getLoopbackAddress()).also { k -> server = k; Thread { accept(k) }.start() }
        val ext = Uri.parse(u).path?.substringAfterLast('.', "")?.takeIf { it.length in 1..5 && it.all { c -> c.isLetterOrDigit() } } ?: if (b.hls) "m3u8" else "bin"; "http://127.0.0.1:${s.localPort}/${b.id}/${hex(u)}/media.$ext" }
    fun along(u: String): String = u.replaceFirst("/media.", "/along.")
    private fun hex(s: String) = s.encodeToByteArray().joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }.decodeToString()
    private fun accept(s: ServerSocket) { while (true) { val c = try { s.accept() } catch (_: IOException) { synchronized(all) { if (server === s) server = null }; return }; Thread { try { c.use { serve(it) } } catch (_: Throwable) {} }.start() } }
    private inline fun Socket.use(f: (Socket) -> Unit) { try { f(this) } finally { close() } }
    private fun serve(c: Socket) {
        val i = c.getInputStream(); val o = c.getOutputStream()
        fun line(): String? { val b = StringBuilder(); while (true) { val x = i.read(); if (x < 0) return if (b.isEmpty()) null else b.toString(); if (x == 10) return b.toString().trimEnd('\r'); b.append(x.toChar()) } }
        while (true) {
            val first = (line() ?: return).split(' '); var range: String? = null; var last = false
            while (true) { val l = line() ?: return; if (l.isEmpty()) break; val k = l.substringBefore(':').lowercase(); val v = l.substringAfter(':').trim(); if (k == "range") range = v else if (k == "connection" && v.equals("close", true)) last = true }
            val p = first.getOrNull(1)?.trim('/')?.split('/') ?: return; val b = synchronized(all) { all[p[0].toIntOrNull() ?: -1] }; if (b == null || p.size < 2) { o.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".encodeToByteArray()); return }
            val u = unhex(p[1]); val from = range?.removePrefix("bytes=")?.substringBefore('-')?.toLongOrNull() ?: 0L; val to = range?.substringAfter('-', "")?.toLongOrNull()
            val share = b.share; val along = p.getOrNull(2)?.startsWith("along") == true
            if (share != null && to == null) { val r = known(share, u, from, along, b, o, range != null); if (r == DONE) { if (last) return else continue }; if (r == CUT) return }
            var part: Share.Part? = null; val d = b.factory.createDataSource(); val spec = DataSpec(Uri.parse(u), from, if (to != null) to - from + 1 else -1L)
            try {
                val n = try { d.open(spec) } catch (e: Throwable) { if (e is androidx.media3.datasource.DataSourceException && e.reason == 2008) { o.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\n\r\n".encodeToByteArray()); continue }; b.failure = e; val s = (e as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode ?: 502; o.write("HTTP/1.1 $s Failed\r\nContent-Length: 0\r\n\r\n".encodeToByteArray()); continue }
                val t = ByteArray(65536); val type = d.responseHeaders.entries.firstOrNull { it.key.equals("content-type", true) }?.value?.firstOrNull()
                if (b.hls && (Uri.parse(u).path?.endsWith(".m3u8", true) == true || type?.contains("mpegurl", true) == true || p[1] == p.getOrNull(1) && type?.startsWith("text/") == true)) {
                    val all = java.io.ByteArrayOutputStream(); while (true) { val k = d.read(t, 0, t.size); if (k < 0) break; all.write(t, 0, k) }; val text = all.toByteArray().decodeToString()
                    if (text.startsWith("#EXTM3U") || text.trimStart('\uFEFF').startsWith("#EXTM3U")) { val body = rewrite(text, d.getUri()?.toString() ?: u, b).let { if (along) along(it) else it }.encodeToByteArray(); o.write("HTTP/1.1 200 OK\r\nContent-Type: application/vnd.apple.mpegurl\r\nContent-Length: ${body.size}\r\n\r\n".encodeToByteArray()); o.write(body) }
                    else { val body = all.toByteArray(); o.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\n\r\n".encodeToByteArray()); o.write(body) }
                    if (last) return else continue
                }
                val head = StringBuilder(if (range != null && n >= 0) "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $from-${from + n - 1}/${if (to == null) (from + n).toString() else "*"}\r\n" else "HTTP/1.1 200 OK\r\n"); if (type != null) head.append("Content-Type: $type\r\n"); head.append("Accept-Ranges: ${if (n >= 0) "bytes" else "none"}\r\n"); if (n >= 0) head.append("Content-Length: $n\r\n") else head.append("Connection: close\r\n"); head.append("\r\n"); o.write(head.toString().encodeToByteArray())
                if (first[0] != "HEAD") { if (share != null && to == null && (!along || b.hls)) part = share.begin(u, from, n, type); while (!b.closed) { val k = try { d.read(t, 0, t.size) } catch (e: Throwable) { if (!along) b.failure = e; return }; if (k < 0) break; part?.let { share?.add(it, t, k) }; o.write(t, 0, k) } }
                if (last || n < 0) return
            } finally { part?.let { share?.end(it) }; try { d.close() } catch (_: Throwable) {} }
        }
    }
    private const val NEW = 0; private const val DONE = 1; private const val CUT = 2
    /** Answers from what was downloaded before, or is being downloaded right now. [NEW]: it has to be fetched. */
    private fun known(s: Share, u: String, from: Long, along: Boolean, b: Bridged, o: java.io.OutputStream, ranged: Boolean): Int {
        // The player itself only takes pieces of a channel that are complete.
        if (!along) { val p = if (b.hls) s.find(u, from) else null; if (p == null || p.from != from || p.first != from || !p.done || p.length < 0 || p.end - p.from != p.length) return NEW }
        var p = s.find(u, from); var wait = 0
        // A channel without an end: join where it is now. A film: wait a moment for the player to get there.
        while (p == null && along && !b.hls && wait < 20 && !b.closed) { p = s.growing(u); if (p == null) { Thread.sleep(100); wait++; p = s.find(u, from) } }
        if (p == null) return NEW
        val endless = p.length < 0; var at = if (endless && from < p.first) p.first else from; val left = if (endless) -1L else p.length - (from - p.from)
        val h = StringBuilder(if (ranged && !endless) "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $from-${from + left - 1}/${from + left}\r\n" else "HTTP/1.1 200 OK\r\n"); p.type?.let { h.append("Content-Type: $it\r\n") }; h.append(if (endless) "Accept-Ranges: none\r\nConnection: close\r\n\r\n" else "Accept-Ranges: bytes\r\nContent-Length: $left\r\n\r\n"); o.write(h.toString().encodeToByteArray())
        while (!b.closed) { val k = s.read(p!!, at); if (k == null) { if (at >= p.end && p.done) return if (!endless && at - from >= left) DONE else CUT; if (endless) { at = p.first; continue }; return CUT }; if (k.isEmpty()) { Thread.sleep(20); continue }; o.write(k, 0, k.size); at += k.size; if (!endless && at - from >= left) return DONE }
        return CUT
    }
    private fun rewrite(s: String, base: String, b: Bridged): String { val u = java.net.URI(base); fun full(x: String) = try { address(b, u.resolve(x).toString()) } catch (_: Exception) { x }
        return s.lineSequence().joinToString("\n") { l -> if (l.startsWith("#")) Regex("URI=\"([^\"]+)\"").replace(l) { m -> if (m.groupValues[1].startsWith("data:")) m.value else "URI=\"${full(m.groupValues[1])}\"" } else if (l.isBlank()) l else full(l.trim()) } }
}

/** Where a stream can be read from by something else than the player. */
class DirectAddress(val url: String, val headers: Map<String, String>, val agent: String?)
fun directAddress(factory: DataSource.Factory, uri: Uri): DirectAddress = plan(factory, uri, false).let { DirectAddress(it.url, it.headers, it.agent) }

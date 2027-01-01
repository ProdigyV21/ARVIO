@file:Suppress("unused", "UNUSED_PARAMETER", "PropertyName")
package fi.iki.elonen

import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder

/** A small web server with the names of the one the Android app uses. */
abstract class NanoHTTPD(private val host: String?, private val port: Int) {
    constructor(port: Int) : this(null, port)
    enum class Method { GET, PUT, POST, DELETE, HEAD, OPTIONS, TRACE, CONNECT, PATCH }
    interface IHTTPSession { val uri: String; val method: Method; val headers: Map<String, String>; val parameters: Map<String, List<String>>; val parms: Map<String, String>; val queryParameterString: String?; val inputStream: InputStream; val remoteIpAddress: String; fun parseBody(files: MutableMap<String, String>) }
    class ResponseException(val status: Response.Status, m: String) : Exception(m)
    class Response internal constructor(val status: IStatus, val mimeType: String?, val data: InputStream?, val length: Long) : Closeable { interface IStatus { val description: String; val requestStatus: Int }
        enum class Status(override val requestStatus: Int, private val t: String) : IStatus { OK(200, "OK"), CREATED(201, "Created"), ACCEPTED(202, "Accepted"), NO_CONTENT(204, "No Content"), PARTIAL_CONTENT(206, "Partial Content"), REDIRECT(301, "Moved Permanently"), FOUND(302, "Found"), NOT_MODIFIED(304, "Not Modified"), BAD_REQUEST(400, "Bad Request"), UNAUTHORIZED(401, "Unauthorized"), FORBIDDEN(403, "Forbidden"), NOT_FOUND(404, "Not Found"), METHOD_NOT_ALLOWED(405, "Method Not Allowed"), UNSUPPORTED_MEDIA_TYPE(415, "Unsupported Media Type"), PAYLOAD_TOO_LARGE(413, "Payload Too Large"), RANGE_NOT_SATISFIABLE(416, "Requested Range Not Satisfiable"), INTERNAL_ERROR(500, "Internal Server Error"), SERVICE_UNAVAILABLE(503, "Service Unavailable"); override val description get() = "$requestStatus $t"; companion object { fun lookup(c: Int): Status = arvio.compat.plat(entries.firstOrNull { it.requestStatus == c }) } }
        internal val extra = ArrayList<Pair<String, String>>(); internal var last = false; /** Hangs up after this answer. */ fun closeConnection(b: Boolean) { last = b }; fun addHeader(k: String, v: String) { extra.add(k to v) }; override fun close() { data?.close() } }
    private class Session(override val uri: String, override val method: Method, override val headers: Map<String, String>, override val queryParameterString: String?, override val inputStream: InputStream, override val remoteIpAddress: String) : IHTTPSession { private val p = LinkedHashMap<String, MutableList<String>>(); override val parameters: Map<String, List<String>> get() = p; override val parms get() = p.mapValues { it.value.first() }; init { fill(queryParameterString) }
        private fun fill(q: String?) { for (x in q.orEmpty().split('&')) if (x.isNotEmpty()) { val i = x.indexOf('='); p.getOrPut(URLDecoder.decode(if (i < 0) x else x.substring(0, i), "UTF-8")) { ArrayList() }.add(if (i < 0) "" else URLDecoder.decode(x.substring(i + 1), "UTF-8")) } }
        override fun parseBody(files: MutableMap<String, String>) { val n = headers["content-length"]?.toIntOrNull() ?: 0; if (n > 16 shl 20) throw IOException("Too large"); val b = ByteArray(n); var k = 0; while (k < n) { val r = inputStream.read(b, k, n - k); if (r < 0) break; k += r }; val s = b.decodeToString(0, k); if (headers["content-type"].orEmpty().startsWith("application/x-www-form-urlencoded")) fill(s) else files["postData"] = s } }
    /** Who is connected, to end them all at once. */
    class Runner { internal val open = HashSet<Socket>(); fun closeAll() { synchronized(open) { open.toList() }.forEach { try { it.close() } catch (_: IOException) {} } } }
    val asyncRunner = Runner(); private var s: ServerSocket? = null; val listeningPort get() = s?.localPort ?: -1; val isAlive get() = s?.isClosed == false; fun wasStarted() = s != null
    abstract fun serve(session: IHTTPSession): Response
    open fun start() = start(5000, true); fun start(timeout: Int) = start(timeout, true)
    fun start(timeout: Int, daemon: Boolean) { val l = ServerSocket(port, 50, host?.let { java.net.InetAddress.getByName(it) }); s = l; Thread { while (!l.isClosed) { val c = try { l.accept() } catch (_: IOException) { if (l.isClosed) break; continue }; synchronized(asyncRunner.open) { asyncRunner.open.add(c) }; Thread { try { c.soTimeout = timeout; talk(c) } catch (_: Exception) {} finally { try { c.close() } catch (_: IOException) {}; synchronized(asyncRunner.open) { asyncRunner.open.remove(c) } } }.start() } }.start() }
    open fun stop() { try { s?.close() } catch (_: IOException) {}; asyncRunner.closeAll() }; fun closeAllConnections() = stop()
    private fun line(i: InputStream): String? { val b = StringBuilder(); while (true) { val c = i.read(); if (c < 0) return if (b.isEmpty()) null else b.toString(); if (c == 10) return b.toString().trimEnd('\r'); b.append(c.toChar()); if (b.length > 65536) throw IOException("Line too long") } }
    private fun talk(c: Socket) { val i = java.io.BufferedInputStream(c.getInputStream()); val o = c.getOutputStream(); while (true) { val first = line(i) ?: return; if (first.isEmpty()) continue; val w = first.split(' '); val h = LinkedHashMap<String, String>(); while (true) { val l = line(i) ?: break; if (l.isEmpty()) break; val k = l.indexOf(':'); if (k > 0) h[l.substring(0, k).trim().lowercase()] = l.substring(k + 1).trim() }
            val m = Method.entries.firstOrNull { it.name == w[0] } ?: return; val path = w.getOrElse(1) { "/" }; val q = path.indexOf('?'); val keep = h["connection"]?.contains("close", true) != true && w.getOrNull(2) != "HTTP/1.0"
            val r = try { serve(Session(URLDecoder.decode(if (q < 0) path else path.substring(0, q), "UTF-8"), m, h, if (q < 0) null else path.substring(q + 1), i, c.inetAddress?.hostAddress ?: "")) } catch (e: Exception) { newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "SERVER INTERNAL ERROR: ${e.message}") }
            val t = StringBuilder("HTTP/1.1 ${r.status.description}\r\n"); r.mimeType?.let { t.append("Content-Type: $it\r\n") }; for ((k, v) in r.extra) t.append("$k: $v\r\n"); val n = if (r.length >= 0) r.length else 0; if (r.extra.none { it.first.equals("content-length", true) } && r.length >= 0) t.append("Content-Length: $n\r\n"); val on = keep && r.length >= 0 && !r.last; t.append("Connection: ${if (on) "keep-alive" else "close"}\r\n\r\n"); o.write(t.toString().encodeToByteArray())
            r.use { if (m != Method.HEAD && r.data != null) { val b = ByteArray(65536); var left = if (r.length >= 0) r.length else Long.MAX_VALUE; while (left > 0) { val k = r.data.read(b, 0, minOf(left, b.size.toLong()).toInt()); if (k < 0) break; o.write(b, 0, k); left -= k }; if (r.length >= 0 && left > 0) return } }; o.flush(); if (!on) return } }
    companion object { const val MIME_PLAINTEXT = "text/plain"; const val MIME_HTML = "text/html"; const val SOCKET_READ_TIMEOUT = 5000
        fun newFixedLengthResponse(status: Response.IStatus, mime: String?, text: String?): Response { val b = text.orEmpty().encodeToByteArray(); return Response(status, mime, ByteArrayInputStream(b), b.size.toLong()) }; fun newFixedLengthResponse(text: String) = newFixedLengthResponse(Response.Status.OK, MIME_HTML, text); fun newFixedLengthResponse(status: Response.IStatus, mime: String?, data: InputStream, total: Long) = Response(status, mime, data, total); fun newChunkedResponse(status: Response.IStatus, mime: String?, data: InputStream) = Response(status, mime, data, -1) }
}

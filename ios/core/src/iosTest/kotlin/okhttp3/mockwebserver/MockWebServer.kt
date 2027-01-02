@file:Suppress("unused")
package okhttp3.mockwebserver

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.Buffer

/** The web server of OkHttp's tests, as far as the app's tests use it. */
class MockWebServer : java.io.Closeable {
    private var socket: ServerSocket? = null
    private val asked = LinkedBlockingQueue<RecordedRequest>()
    private val answers = LinkedBlockingQueue<MockResponse>()
    private val open = java.util.concurrent.CopyOnWriteArrayList<Socket>()
    private val count = AtomicInteger()
    val requestCount: Int get() = count.get()
    val hostName = "127.0.0.1"
    val port: Int get() { if (socket == null) start(); return socket!!.localPort }
    var dispatcher: Dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest): MockResponse = answers.poll(10, TimeUnit.SECONDS) ?: MockResponse().setResponseCode(503) }

    fun enqueue(r: MockResponse) { answers.put(r) }
    fun url(path: String): HttpUrl = "http://$hostName:$port$path".toHttpUrl()
    fun takeRequest(): RecordedRequest = asked.poll(30, TimeUnit.SECONDS) ?: throw AssertionError("no request came")
    fun takeRequest(n: Long, unit: TimeUnit): RecordedRequest? = asked.poll(n, unit)

    fun start(port: Int = 0) {
        val s = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1")); socket = s
        Thread { try { while (true) { val c = s.accept(); open.add(c); Thread { try { serve(c) } catch (_: Exception) {} finally { open.remove(c); try { c.close() } catch (_: Exception) {} } }.start() } } catch (_: Exception) {} }.start()
    }
    fun shutdown() { try { socket?.close() } catch (_: Exception) {}; open.forEach { try { it.close() } catch (_: Exception) {} } }
    override fun close() = shutdown()

    private fun serve(c: Socket) {
        val i = java.io.BufferedInputStream(c.getInputStream()); val o = c.getOutputStream()
        fun line(): String? { val b = Buffer(); while (true) { val x = i.read(); if (x < 0) return if (b.size == 0L) null else b.readUtf8(); if (x == 10) return b.readUtf8().removeSuffix("\r"); b.writeByte(x) } }
        while (true) {
            val first = line() ?: return; if (first.isEmpty()) continue
            val h = Headers.Builder(); while (true) { val l = line() ?: return; if (l.isEmpty()) break; h.add(l.substringBefore(':').trim(), l.substringAfter(':').trim()) }
            val headers = h.build(); val body = Buffer()
            fun take(n: Int) { val b = ByteArray(n); var at = 0; while (at < n) { val k = i.read(b, at, n - at); if (k < 0) throw java.io.EOFException(); at += k }; body.write(b) }
            if (headers["Transfer-Encoding"].equals("chunked", true)) while (true) { val n = line()!!.trim().toInt(16); if (n > 0) take(n); line(); if (n == 0) break } else headers["Content-Length"]?.toIntOrNull()?.let(::take)
            val r = RecordedRequest(first, headers, body, count.getAndIncrement(), this); asked.put(r)
            val a = dispatcher.dispatch(r); if (a.delay > 0) Thread.sleep(a.delay)
            val data = a.body.copy().readByteArray(); val head = StringBuilder("HTTP/1.1 ${a.code} ${if (a.code == 200) "OK" else "Mock"}\r\n")
            for ((k, v) in a.headers) head.append("$k: $v\r\n")
            if (a.headers.none { it.first.equals("Content-Length", true) }) head.append("Content-Length: ${data.size}\r\n")
            o.write(head.append("\r\n").toString().encodeToByteArray())
            if (r.method != "HEAD") o.write(data); o.flush()
        }
    }
}
abstract class Dispatcher { abstract fun dispatch(request: RecordedRequest): MockResponse; open fun peek() = MockResponse(); open fun shutdown() {} }
class RecordedRequest internal constructor(val requestLine: String, val headers: Headers, val body: Buffer, val sequenceNumber: Int, server: MockWebServer) {
    val method: String? = requestLine.substringBefore(' ')
    val path: String? = requestLine.substringAfter(' ').substringBefore(' ')
    val requestUrl: HttpUrl? = "http://${headers["Host"] ?: "127.0.0.1:${server.port}"}$path".toHttpUrl()
    val bodySize: Long = body.size
    fun getHeader(n: String): String? = headers[n]
}
class MockResponse {
    internal var code = 200; internal val headers = ArrayList<Pair<String, String>>(); internal var body = Buffer(); internal var delay = 0L
    fun setResponseCode(c: Int) = apply { code = c }
    fun setBody(s: String) = apply { body = Buffer().writeUtf8(s) }
    fun setBody(b: Buffer) = apply { body = b }
    fun addHeader(n: String, v: Any) = apply { headers.add(n to v.toString()) }
    fun addHeader(l: String) = addHeader(l.substringBefore(':').trim(), l.substringAfter(':').trim())
    fun setHeader(n: String, v: Any) = apply { headers.removeAll { it.first.equals(n, true) }; addHeader(n, v) }
    fun setBodyDelay(n: Long, u: TimeUnit) = apply { delay = u.toMillis(n) }
    fun setHeadersDelay(n: Long, u: TimeUnit) = setBodyDelay(n, u)
}

package io.ktor.server.application
import io.ktor.http.HttpStatusCode
class Headers internal constructor(private val m: Map<String, String>) { operator fun get(k: String): String? = m[k.lowercase()] }
class ApplicationRequest internal constructor(val headers: Headers)
class ApplicationResponse internal constructor() { internal val h = LinkedHashMap<String, String>() }
class ApplicationCall internal constructor(h: Map<String, String>, internal val out: java.io.OutputStream, internal val only: Boolean) { val parameters = HashMap<String, String>(); val request = ApplicationRequest(Headers(h)); val response = ApplicationResponse(); private var sent = false
    internal fun head(s: HttpStatusCode, type: String?) { if (sent) return; sent = true; out.write(buildString { append("HTTP/1.1 ${s.value} ${s.description}\r\n"); type?.let { append("Content-Type: $it\r\n") }; for ((k, v) in response.h) append("$k: $v\r\n"); if ("Content-Length" !in response.h) append("Content-Length: 0\r\n"); append("Connection: close\r\n\r\n") }.encodeToByteArray()) }
    internal fun end() = head(HttpStatusCode.OK, null) }
val io.ktor.server.routing.Context.call: ApplicationCall get() = c

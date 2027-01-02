@file:Suppress("unused", "UNUSED_PARAMETER")
package io.ktor.server.engine

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.cio.CIO
import io.ktor.server.routing.Routing
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class Application { internal val routes = Routing() }
/** One request a connection, which is how a player asks for a film. */
class ApplicationEngine internal constructor(private val port: Int, private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private var s: ServerSocket? = null
    fun start(wait: Boolean = false): ApplicationEngine { val l = ServerSocket(port, 50, java.net.InetAddress.getLoopbackAddress()); s = l; Thread { while (!l.isClosed) { val c = try { l.accept() } catch (_: IOException) { if (l.isClosed) break; continue }; scope.launch { try { one(c) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { android.util.Log.d("Server", "${e.message}") } finally { try { c.close() } catch (_: IOException) {} } } } }.start(); return this }
    fun stop(grace: Long = 0, timeout: Long = 0) { try { s?.close() } catch (_: IOException) {}; scope.cancel() }
    private suspend fun one(c: Socket) { c.soTimeout = 30_000; val i = java.io.BufferedInputStream(c.getInputStream()); fun line(): String { val b = StringBuilder(); while (true) { val x = i.read(); if (x < 0 || x == 10) return b.toString().trimEnd('\r'); b.append(x.toChar()); if (b.length > 65536) throw IOException("Line too long") } }
        val w = line().split(' '); if (w.size < 2) return; val h = HashMap<String, String>(); while (true) { val l = line(); if (l.isEmpty()) break; val k = l.indexOf(':'); if (k > 0) h[l.substring(0, k).trim().lowercase()] = l.substring(k + 1).trim() }
        val path = w[1].substringBefore('?'); val call = ApplicationCall(h, c.getOutputStream(), w[0] == "HEAD"); for ((p, f) in app.routes.list) { val m = match(p, path) ?: continue; call.parameters.putAll(m); f(io.ktor.server.routing.Context(call)); call.end(); return }; call.head(HttpStatusCode.NotFound, null) }
    private fun match(p: String, u: String): Map<String, String>? { val a = p.trim('/').split('/'); val b = u.trim('/').split('/'); if (a.size != b.size) return null; val m = HashMap<String, String>(); for (k in a.indices) if (a[k].startsWith("{")) m[a[k].trim('{', '}')] = java.net.URLDecoder.decode(b[k], "UTF-8") else if (a[k] != b[k]) return null; return m }
}
fun embeddedServer(f: CIO, port: Int = 80, host: String = "0.0.0.0", module: Application.() -> Unit) = ApplicationEngine(port, Application().apply(module))

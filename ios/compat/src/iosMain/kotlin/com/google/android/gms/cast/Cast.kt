@file:Suppress("unused", "UNUSED_PARAMETER")
package com.google.android.gms.cast

import android.os.Handler
import android.os.Looper
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManager
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import org.json.JSONObject

object CastMediaControlIntent { const val DEFAULT_MEDIA_RECEIVER_APPLICATION_ID = "CC1AD845"; fun categoryForCast(id: String) = "com.google.android.gms.cast.CATEGORY_CAST/$id" }
class CastDevice internal constructor(val friendlyName: String?, internal val host: java.net.InetAddress, internal val port: Int)
class MediaMetadata(val mediaType: Int = 0) { internal val m = JSONObject(); fun putString(k: String, v: String) { m.put(k, v) }; companion object { const val MEDIA_TYPE_MOVIE = 1; const val KEY_TITLE = "title"; const val KEY_SUBTITLE = "subtitle" } }
class MediaInfo internal constructor(internal val url: String, internal val type: String, internal val stream: Int, internal val meta: MediaMetadata?, val streamDuration: Long) {
    class Builder(private val u: String) { private var t = ""; private var s = 1; private var m: MediaMetadata? = null; private var d = -1L; fun setStreamType(x: Int) = apply { s = x }; fun setContentType(x: String) = apply { t = x }; fun setMetadata(x: MediaMetadata) = apply { m = x }; fun setStreamDuration(x: Long) = apply { d = x }; fun build() = MediaInfo(u, t, s, m, d) }
    companion object { const val STREAM_TYPE_NONE = 0; const val STREAM_TYPE_BUFFERED = 1; const val STREAM_TYPE_LIVE = 2 }
}
class MediaLoadRequestData internal constructor(internal val info: MediaInfo, internal val at: Long, internal val auto: Boolean) { class Builder { private var i: MediaInfo? = null; private var t = 0L; private var a = true; fun setMediaInfo(x: MediaInfo) = apply { i = x }; fun setCurrentTime(x: Long) = apply { t = x }; fun setAutoplay(x: Boolean) = apply { a = x }; fun build() = MediaLoadRequestData(i!!, t, a) } }
class MediaSeekOptions internal constructor(internal val at: Long) { class Builder { private var t = 0L; fun setPosition(x: Long) = apply { t = x }; fun build() = MediaSeekOptions(t) } }
class CastStatus(val isSuccess: Boolean, private val text: String) { override fun toString() = text }
class CastResult(val status: CastStatus)
class PendingResult { private var r: CastResult? = null; private var f: ((CastResult) -> Unit)? = null; internal fun set(x: CastResult) { if (r == null) { r = x; f?.invoke(x) } }; fun setResultCallback(c: (CastResult) -> Unit) { f = c; r?.let(c) } }

/**
 * Talks to a Chromecast the way Google's own senders do: messages in a secure connection on the home network
 * (the public "Cast V2" protocol), so the app needs no Google library.
 */
internal class CastLink(private val s: CastSession, private val manager: SessionManager, private val d: CastDevice) {
    private val ui = Handler(Looper.getMainLooper()); private val out = java.util.concurrent.Executors.newSingleThreadExecutor(); private var socket: java.net.Socket? = null; private var stream: java.io.OutputStream? = null
    private var id = 0; private var transport: String? = null; private var appSession: String? = null; private var mediaSession = -1; private val waits = HashMap<Int, (JSONObject) -> Unit>(); private var closed = false; private var started = false; private var asked: JSONObject? = null
    private var at = 0L; private var atTime = 0L; private var duration = -1L; var playing = false; private set; private var loaded = false
    val position: Long get() = if (playing) at + (android.os.SystemClock.elapsedRealtime() - atTime) else at; val length get() = if (loaded) duration else -1L
    fun start() { Thread { try { run() } catch (e: Throwable) { ui.post { end(if (started) 0 else 7) } } }.start() }
    private fun run() {
        val any = object : X509TrustManager { override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}; override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}; override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray() }
        val raw = java.net.Socket(); raw.connect(java.net.InetSocketAddress(d.host, d.port), 8000)
        val k = SSLContext.getInstance("TLS").also { it.init(null, arrayOf<javax.net.ssl.TrustManager>(any), null) }.socketFactory.createSocket(raw, d.host.hostAddress ?: "", d.port, true); socket = k; stream = k.getOutputStream()
        ui.post { send("receiver-0", CONNECTION, JSONObject().put("type", "CONNECT")); send("receiver-0", RECEIVER, JSONObject().put("type", "LAUNCH").put("appId", CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)) { m -> if (m.optString("type") == "LAUNCH_ERROR") end(7) }; beat() }
        val i = java.io.DataInputStream(k.getInputStream())
        while (true) { val n = i.readInt(); if (n !in 1..1_000_000) throw java.io.IOException("Bad message"); val b = ByteArray(n); i.readFully(b); val (ns, text) = read(b); val m = try { JSONObject(text) } catch (_: org.json.JSONException) { continue }; ui.post { got(ns, m) } }
    }
    private val beater = object : Runnable { override fun run() { beat() } }
    private fun beat() { if (closed) return; send("receiver-0", HEARTBEAT, JSONObject().put("type", "PING"), false); if (mediaSession >= 0) send(transport!!, MEDIA, JSONObject().put("type", "GET_STATUS")); ui.postDelayed(beater, 5000) }
    private fun got(ns: String, m: JSONObject) { if (closed) return; val t = m.optString("type"); val r = m.optInt("requestId"); waits.remove(r)?.invoke(m)
        when { ns == HEARTBEAT && t == "PING" -> send("receiver-0", HEARTBEAT, JSONObject().put("type", "PONG"), false)
            ns == CONNECTION && t == "CLOSE" && started -> end(0)
            ns == RECEIVER && t == "RECEIVER_STATUS" -> { val a = m.optJSONObject("status")?.optJSONArray("applications"); val app = (0 until (a?.length() ?: 0)).map { a!!.getJSONObject(it) }.firstOrNull { it.optString("appId") == CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID }
                if (app != null && !started && app.optString("transportId").isNotEmpty()) { started = true; transport = app.optString("transportId"); appSession = app.optString("sessionId"); send(transport!!, CONNECTION, JSONObject().put("type", "CONNECT")); manager.started(s, appSession ?: "") } else if (app == null && started) end(0) }
            ns == MEDIA && t == "MEDIA_STATUS" -> m.optJSONArray("status")?.optJSONObject(0)?.let { x -> mediaSession = x.optInt("mediaSessionId", mediaSession); at = (x.optDouble("currentTime", 0.0) * 1000).toLong(); atTime = android.os.SystemClock.elapsedRealtime(); playing = x.optString("playerState") == "PLAYING"; loaded = true; x.optJSONObject("media")?.let { y -> if (y.has("duration") && !y.isNull("duration")) duration = (y.optDouble("duration") * 1000).toLong() }
                if (x.optString("playerState") == "IDLE" && x.optString("idleReason") == "FINISHED") at = maxOf(duration, 0) } } }
    fun load(q: MediaLoadRequestData): PendingResult { val p = PendingResult(); val meta = JSONObject(q.info.meta?.m?.toString() ?: "{}").put("metadataType", q.info.meta?.mediaType ?: 0); val media = JSONObject().put("contentId", q.info.url).put("contentType", q.info.type).put("streamType", if (q.info.stream == 2) "LIVE" else "BUFFERED").put("metadata", meta); at = q.at; duration = -1
        val to = transport ?: return p.also { it.set(CastResult(CastStatus(false, "not connected"))) }
        send(to, MEDIA, JSONObject().put("type", "LOAD").put("media", media).put("autoplay", q.auto).put("currentTime", q.at / 1000.0).put("sessionId", appSession)) { m -> val t = m.optString("type"); p.set(CastResult(CastStatus(t == "MEDIA_STATUS", t))) }; return p }
    fun command(t: String, more: JSONObject = JSONObject()) { if (mediaSession >= 0) transport?.let { send(it, MEDIA, more.put("type", t).put("mediaSessionId", mediaSession)) }; if (t == "PLAY" || t == "PAUSE") { at = position; atTime = android.os.SystemClock.elapsedRealtime(); playing = t == "PLAY" } }
    fun seek(ms: Long) { at = ms; atTime = android.os.SystemClock.elapsedRealtime(); command("SEEK", JSONObject().put("currentTime", ms / 1000.0)) }
    fun stop(stopApp: Boolean) { if (stopApp && appSession != null) send("receiver-0", RECEIVER, JSONObject().put("type", "STOP").put("sessionId", appSession)); ui.postDelayed({ end(0) }, 250) }
    private fun end(e: Int) { if (closed) return; closed = true; ui.removeCallbacks(beater); val k = socket; out.execute { try { k?.close() } catch (_: Exception) {} }; out.shutdown(); manager.ended(s, started, e) }
    private fun send(to: String, ns: String, m: JSONObject, count: Boolean = true, reply: ((JSONObject) -> Unit)? = null) { if (closed) return; if (count && ns != CONNECTION) { m.put("requestId", ++id); if (reply != null) waits[id] = reply }
        val b = java.io.ByteArrayOutputStream(); fun v(x: Int) { var n = x; while (n > 127) { b.write(n and 127 or 128); n = n ushr 7 }; b.write(n) }; fun s(f: Int, t: String) { val x = t.encodeToByteArray(); v(f shl 3 or 2); v(x.size); b.write(x) }
        v(8); v(0); s(2, "sender-0"); s(3, to); s(4, ns); v(40); v(0); s(6, m.toString()); val a = b.toByteArray(); val n = a.size
        out.execute { try { stream?.write(byteArrayOf((n ushr 24).toByte(), (n ushr 16).toByte(), (n ushr 8).toByte(), n.toByte()) + a); stream?.flush() } catch (_: Exception) { ui.post { end(0) } } } }
    private fun read(b: ByteArray): Pair<String, String> { var i = 0; var ns = ""; var t = ""; fun v(): Int { var r = 0; var s = 0; while (i < b.size) { val x = b[i++].toInt(); r = r or (x and 127 shl s); if (x >= 0) break; s += 7 }; return r }
        while (i < b.size) { val k = v(); if (k and 7 == 2) { val n = v(); if (n < 0 || i + n > b.size) break; if (k ushr 3 == 4) ns = b.decodeToString(i, i + n) else if (k ushr 3 == 6) t = b.decodeToString(i, i + n); i += n } else v() }; return ns to t }
    private companion object { const val CONNECTION = "urn:x-cast:com.google.cast.tp.connection"; const val HEARTBEAT = "urn:x-cast:com.google.cast.tp.heartbeat"; const val RECEIVER = "urn:x-cast:com.google.cast.receiver"; const val MEDIA = "urn:x-cast:com.google.cast.media" }
}

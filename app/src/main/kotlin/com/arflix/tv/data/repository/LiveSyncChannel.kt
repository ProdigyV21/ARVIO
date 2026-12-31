package com.arflix.tv.data.repository

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONException
import org.json.JSONObject

/** Where the account's live channel is and the ticket that opens it. */
data class LiveChannelAccess(val url: String, val ticket: String)

internal sealed interface LiveSyncMessage {
    /** A device saved to the account. [origin] is that device's client id. */
    data class Changed(val revision: String?, val origin: String?, val isProgress: Boolean) : LiveSyncMessage

    /** How many other devices are listening. */
    data class Peers(val count: Int) : LiveSyncMessage

    companion object {
        fun parse(text: String): LiveSyncMessage? {
            if (!text.startsWith("{")) return null
            val json = try { JSONObject(text) } catch (_: JSONException) { return null }
            fun value(name: String) = json.optString(name, "").takeIf { it.isNotBlank() && !json.isNull(name) }
            return when (json.optString("type")) {
                "changed" -> Changed(value("revision"), value("origin"), json.optString("kind") == "progress")
                "peers" -> Peers(json.optInt("peers", 1))
                else -> null
            }
        }
    }
}

/**
 * Listens on the account's live channel, which tells within a second that another device saved
 * something. It says that something changed, never what: the device then reads the account itself.
 *
 * [run] keeps one connection open, and comes back after every drop, until it is cancelled.
 */
internal class LiveSyncChannel(
    client: OkHttpClient,
    /** Null when the channel is switched off or nobody is signed in. */
    private val access: suspend () -> LiveChannelAccess?,
    private val onConnected: (Boolean) -> Unit,
    onMessage: (LiveSyncMessage) -> Unit,
    private val clock: () -> Long,
    private val onText: (WebSocket, String) -> Unit = { _, text -> LiveSyncMessage.parse(text)?.let(onMessage) },
) {
    private val client = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        // Also notices a connection that died without a word, such as after a Wi-Fi switch.
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private var ticket: LiveChannelAccess? = null
    private var ticketAt = 0L

    suspend fun run() {
        var failures = 0
        while (true) {
            val end = try {
                val channel = currentTicket()
                if (channel == null) End.SWITCHED_OFF else listen(channel) { failures = 0 }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                End.LOST
            }
            if (end == End.REFUSED) ticket = null
            delay(if (end == End.SWITCHED_OFF) SWITCHED_OFF_RETRY_MS else retryDelayMs(failures))
            failures += 1
        }
    }

    private suspend fun currentTicket(): LiveChannelAccess? {
        ticket?.takeIf { clock() - ticketAt in 0 until TICKET_MAX_AGE_MS }?.let { return it }
        ticketAt = clock()
        return access().also { ticket = it }
    }

    private enum class End { LOST, REFUSED, SWITCHED_OFF }

    private suspend fun listen(channel: LiveChannelAccess, opened: () -> Unit): End {
        val ended = CompletableDeferred<End>()
        val request = Request.Builder().url(channel.url)
            .header("Sec-WebSocket-Protocol", "$PROTOCOL, ${channel.ticket}")
            .build()
        val socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened()
                if (!ended.isCompleted) onConnected(true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!ended.isCompleted) onText(webSocket, text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                ended.complete(End.LOST)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ended.complete(if (response?.code == 401 || response?.code == 403) End.REFUSED else End.LOST)
            }
        })
        try {
            return ended.await()
        } finally {
            ended.cancel()
            if (!socket.close(1000, null)) socket.cancel()
            onConnected(false)
        }
    }

    companion object {
        const val PROTOCOL = "arvio-live"
        const val SWITCHED_OFF_RETRY_MS = 30 * 60 * 1000L
        // The server makes tickets that last a week.
        const val TICKET_MAX_AGE_MS = 6 * 24 * 60 * 60 * 1000L

        /** 1, 2, 4 … 60 seconds, spread so that a restart of the service does not bring everyone back at once. */
        fun retryDelayMs(failures: Int, spread: Double = Math.random()): Long {
            val base = (1_000L shl failures.coerceIn(0, 6)).coerceAtMost(60_000L)
            return (base * (0.75 + spread * 0.5)).toLong()
        }
    }
}

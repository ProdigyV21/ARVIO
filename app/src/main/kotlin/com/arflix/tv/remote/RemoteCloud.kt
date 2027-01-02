package com.arflix.tv.remote

import com.arflix.tv.data.repository.AuthRepository
import com.arflix.tv.data.repository.LiveSyncChannel
import com.arflix.tv.network.OkHttpProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * This device's end of the cloud remote: one connection to the account's relay, on which commands and
 * questions arrive, and answers and, only while a remote is listening, what is playing go out.
 */
class RemoteCloud @Inject constructor(
    private val auth: AuthRepository,
    private val hub: RemoteHub,
) {
    /** Made anew for every count, so that a remote that has just joined is told what plays too. */
    private class Listeners(val socket: WebSocket)

    /** Null while no remote is on the other end. */
    private val listening = MutableStateFlow<Listeners?>(null)

    /** What the cloud calls a channel, and its real id, which can name the add-on it comes from. */
    private val channelIds = ConcurrentHashMap<String, String>()

    suspend fun run(deviceId: String, deviceName: String, desk: RemoteDesk): Unit = coroutineScope {
        launch { report(desk.typing()) }
        try {
            LiveSyncChannel(
                client = OkHttpClient.Builder().dns(OkHttpProvider.dns).build(),
                access = { auth.getLiveChannel()?.let { it.copy(url = relayUrl(it.url, deviceId, deviceName) ?: return@let null) } },
                onConnected = { connected -> if (!connected) listening.value = null },
                onMessage = {},
                clock = ::remoteNow,
                // Undispatched: presses keep their order.
                onText = { socket, text -> if (!isCount(socket, text)) launch(Dispatchers.Default, CoroutineStart.UNDISPATCHED) { answer(text, desk)?.let(socket::send) } },
            ).run()
        } finally {
            listening.value = null
        }
    }

    internal suspend fun report(typing: Flow<Boolean>) = listening.collectLatest { remotes ->
        if (remotes != null) hub.state.combine(typing, ::Pair).collect { (state, typing) -> remotes.socket.send(stateMessage(state, typing, remoteNow())) }
    }

    /** True when [text] was the relay's count of remotes. */
    internal fun isCount(socket: WebSocket, text: String): Boolean {
        val remotes = remoteCount(text) ?: return false
        listening.value = if (remotes > 0) Listeners(socket) else null
        return true
    }

    /** Null when the remote did not ask for an answer: it numbers (`r`) what it wants one to. */
    internal suspend fun answer(text: String, desk: RemoteDesk): String? {
        val request = try { JSONObject(text) } catch (_: JSONException) { return null }
        val answer = when (request.optString("t")) {
            "browse" -> desk.browse(request.optString("what")) { request.opt(it)?.toString() }.also { hideChannelIds(it.body) }
            "channel" -> channelIds[request.optString("id")]?.let { desk.command(request.put("id", it).toString()) } ?: RemoteDesk.refusal(404, "unavailable")
            else -> desk.command(text)
        }
        if (!request.has("r")) return null
        return JSONObject().put("type", "answer").put("to", request.opt("from")).put("r", request.opt("r"))
            .put("status", answer.status).put("body", answer.body).toString()
    }

    private fun hideChannelIds(body: JSONObject) {
        val channels = body.optJSONArray("channels") ?: return
        if (channelIds.size > MAX_CHANNEL_IDS) channelIds.clear()
        for (i in 0 until channels.length()) channels.getJSONObject(i).let {
            val id = it.getString("id")
            val hidden = UUID.nameUUIDFromBytes(id.toByteArray()).toString()
            channelIds[hidden] = id
            it.put("id", hidden)
        }
    }

    companion object {
        private const val MAX_CHANNEL_IDS = 5_000

        internal fun stateMessage(state: RemoteState, typing: Boolean, now: Long): String =
            JSONObject().put("type", "state").put("typing", typing).put("profile", state.isProfileOpen).put("playback", state.playbackJson(now, atHome = false)).toString()

        /** Null when [text] is not the relay's count of remotes. */
        internal fun remoteCount(text: String): Int? = try {
            JSONObject(text).takeIf { it.optString("type") == "remotes" }?.optInt("count", 0)
        } catch (_: JSONException) {
            null
        }

        /** The relay stands next to the account's live channel: wss://host/live -> wss://host/remote/tv. */
        internal fun relayUrl(liveUrl: String, id: String, name: String): String? =
            liveUrl.replaceFirst("ws", "http").toHttpUrlOrNull()?.newBuilder()
                ?.encodedPath("/remote/tv")?.query(null)
                ?.addQueryParameter("id", id)?.addQueryParameter("name", name)
                ?.build()?.toString()
    }
}

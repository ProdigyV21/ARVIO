package com.arflix.tv.remote

import com.arflix.tv.data.repository.AuthRepository
import com.arflix.tv.data.repository.LiveSyncChannel
import com.arflix.tv.network.OkHttpProvider
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject

/**
 * This device's end of the cloud remote: one connection to the account's relay, on which commands
 * arrive and, only while a remote is listening, what is playing goes out.
 */
class RemoteCloud @Inject constructor(
    private val auth: AuthRepository,
    private val hub: RemoteHub,
) {
    /** Made anew for every count, so that a remote that has just joined is told what plays too. */
    private class Listeners(val socket: WebSocket)

    /** Null while no remote is on the other end. */
    private val listening = MutableStateFlow<Listeners?>(null)

    suspend fun run(deviceId: String, deviceName: String): Unit = coroutineScope {
        launch { report() }
        try {
            LiveSyncChannel(
                client = OkHttpClient.Builder().dns(OkHttpProvider.dns).build(),
                access = { auth.getLiveChannel()?.let { it.copy(url = relayUrl(it.url, deviceId, deviceName) ?: return@let null) } },
                onConnected = { connected -> if (!connected) listening.value = null },
                onMessage = {},
                clock = ::remoteNow,
                onText = ::onText,
            ).run()
        } finally {
            listening.value = null
        }
    }

    internal suspend fun report() = listening.collectLatest { remotes ->
        if (remotes != null) hub.state.collect { remotes.socket.send(stateMessage(it, remoteNow())) }
    }

    internal fun onText(socket: WebSocket, text: String) {
        val remotes = remoteCount(text)
        if (remotes == null) hub.submit(text) else listening.value = if (remotes > 0) Listeners(socket) else null
    }

    companion object {
        internal fun stateMessage(state: RemoteState, now: Long): String =
            JSONObject().put("type", "state").put("playback", state.playbackJson(now, atHome = false)).toString()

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

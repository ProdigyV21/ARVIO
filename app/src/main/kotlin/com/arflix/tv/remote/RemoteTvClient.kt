package com.arflix.tv.remote

import com.arflix.tv.R
import com.arflix.tv.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Talks to a TV's [RemoteServer] when the page itself is not on screen. */
internal class RemoteTvClient(private val tv: RemoteTv) {

    /** The TV no longer knows this phone. */
    class Unpaired : IOException()

    /** The TV asks who is watching. */
    private class NoProfile : IOException()

    /** Waits for news after [version]. */
    suspend fun state(version: String): JSONObject = call(Request.Builder().url("http://${tv.address}/state?v=$version"))

    /** Null when it worked, else the text that says why not. */
    suspend fun send(command: JSONObject): Int? = try {
        call(Request.Builder().url("http://${tv.address}/command").post(command.toString().toRequestBody()))
        null
    } catch (_: NoProfile) {
        R.string.remote_no_profile
    } catch (_: IOException) {
        R.string.remote_tvs_unreachable
    }

    private suspend fun call(request: Request.Builder): JSONObject = withContext(Dispatchers.IO) {
        HTTP.newCall(request.header("Authorization", "Bearer ${tv.token}").build()).execute().use { response ->
            if (response.code == 401) throw Unpaired()
            if (response.code == 409) throw NoProfile()
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            runCatching { JSONObject(response.body!!.string()) }.getOrElse { throw IOException(it) }
        }
    }

    companion object {
        /** Longer than the TV holds a request back for news. */
        private val HTTP = OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

        fun key(name: String): JSONObject = JSONObject().put("t", "key").put("k", name)
    }
}

/** Goes on with a title of this phone on a TV. */
internal fun openOnTv(type: MediaType, tmdbId: Int, season: Int?, episode: Int?, positionMs: Long): JSONObject = JSONObject()
    .put("t", "open").put("play", true).put("type", if (type == MediaType.TV) "tv" else "movie").put("id", tmdbId)
    .put("season", season).put("episode", episode).put("at", positionMs.coerceAtLeast(0))

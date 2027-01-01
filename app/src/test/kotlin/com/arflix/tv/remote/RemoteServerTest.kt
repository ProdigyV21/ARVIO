package com.arflix.tv.remote

import android.os.SystemClock
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaType
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RemoteServerTest {
    private val hub = RemoteHub()
    private var token = "secret-token"
    private var typing = false
    private lateinit var server: RemoteServer
    private val client = OkHttpClient()

    @Before
    fun start() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 0
        server = RemoteServer(
            0, hub, { token }, { code -> token.takeIf { code == "123456" } },
            RemoteDesk(hub, { what, parameter -> if (what == "search") JSONObject().put("q", parameter("q")) else null }, { typing }), "tv-1", "Living room", { "<html>remote</html>" }, { byteArrayOf(1).inputStream() }, pollMs = 300,
        )
        server.start(5_000, true)
    }

    @After
    fun stop() {
        server.stop()
        unmockkStatic(SystemClock::class)
    }

    private fun call(path: String, auth: String? = token, body: String? = null): Pair<Int, String> {
        val request = Request.Builder().url("http://127.0.0.1:${server.listeningPort}$path")
        auth?.let { request.header("Authorization", "Bearer $it") }
        body?.let { request.post(it.toRequestBody()) }
        return client.newCall(request.build()).execute().use { it.code to it.body!!.string() }
    }

    @Test
    fun `a phone is told why a title did not open`() = runBlocking {
        val tv = RemoteTv("TV", "127.0.0.1:${server.listeningPort}", token)
        val film = openOnTv(MediaType.MOVIE, 603, null, null, 0)
        assertEquals(R.string.remote_no_profile, RemoteTvClient(tv).send(film))
        hub.isProfileOpen = true
        assertEquals(null, RemoteTvClient(tv).send(film))
        server.stop()
        assertEquals(R.string.remote_tvs_unreachable, RemoteTvClient(tv).send(film))
    }

    @Test
    fun `the page is open but holds no token`() {
        val (code, body) = call("/", auth = null)
        assertEquals(200, code)
        assertFalse(token in body)
    }

    @Test
    fun `nothing else answers without the token`() {
        for (auth in listOf(null, "", "wrong", "secret-toke")) {
            assertEquals(401, call("/state", auth).first)
            assertEquals(401, call("/command", auth, """{"t":"key","k":"ok"}""").first)
            assertEquals(401, call("/browse/search?q=dune", auth).first)
        }
        assertEquals(401, call("/state?token=$token", auth = null).first)
    }

    @Test
    fun `text without a field to type it in goes back to the phone`() {
        assertEquals(409, call("/command", body = """{"t":"text","v":"Dune"}""").first)
        typing = true
        assertEquals(200, call("/command", body = """{"t":"text","v":"Dune"}""").first)
    }

    @Test
    fun `the phone hears that a text field opened on the TV`() {
        val before = JSONObject(call("/state").second)
        assertFalse(before.getBoolean("typing"))
        typing = true
        assertTrue(JSONObject(call("/state?v=${before.getString("v")}").second).getBoolean("typing"))
    }

    @Test
    fun `the code on the TV gives a phone the token`() {
        assertEquals(403, call("/pair", auth = null, body = "000000").first)
        val (code, body) = call("/pair", auth = null, body = "123456")
        assertEquals(200, code)
        assertEquals(token, JSONObject(body).getString("token"))
        assertEquals("tv-1", JSONObject(body).getString("id"))
    }

    @Test
    fun `nothing can be looked through before a profile is chosen`() {
        val open = """{"t":"open","type":"movie","id":603,"play":true}"""
        assertEquals(409, call("/browse/search?q=dune").first)
        assertEquals(409, call("/command", body = open).first)
        val before = JSONObject(call("/state").second)
        assertFalse(before.getBoolean("profile"))
        hub.isProfileOpen = true
        assertTrue(JSONObject(call("/state?v=${before.getString("v")}").second).getBoolean("profile"))
        assertEquals(200, call("/command", body = open).first)
        assertEquals("dune 2", JSONObject(call("/browse/search?q=dune%202").second).getString("q"))
        assertEquals(404, call("/browse/settings").first)
    }

    @Test
    fun `unpairing shuts out a phone at once`() {
        assertEquals(200, call("/state").first)
        val old = token
        token = "another"
        assertEquals(401, call("/state", old).first)
        token = ""
        assertEquals(401, call("/state", "").first)
    }

    @Test
    fun `a command reaches the app and an unknown one is refused`() = runBlocking {
        typing = true
        val received = async(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) { hub.commands.first() }
        assertEquals(200, call("/command", body = """{"t":"text","v":"Amélie"}""").first)
        assertEquals(RemoteCommand.Text("Amélie"), withTimeout(2_000) { received.await() })
        assertEquals(400, call("/command", body = """{"t":"install"}""").first)
        assertEquals(400, call("/command", body = "x".repeat(RemoteCommand.MAX_MESSAGE_CHARS + 1)).first)
    }

    @Test
    fun `state answers at once when it changed and waits when it did not`() {
        hub.publish(this, RemotePlayback("Dune", isPlaying = true))
        val first = JSONObject(call("/state").second)
        assertEquals("Dune", first.getJSONObject("playback").getString("title"))
        val startedAt = System.nanoTime()
        val same = JSONObject(call("/state?v=${first.getString("v")}").second)
        assertTrue((System.nanoTime() - startedAt) / 1_000_000 >= 250)
        assertEquals(first.getString("v"), same.getString("v"))
        hub.publish(this, RemotePlayback("Dune", isLoading = true))
        assertTrue(JSONObject(call("/state?v=${first.getString("v")}").second).getJSONObject("playback").getBoolean("loading"))
        hub.clear(this)
        assertTrue(JSONObject(call("/state?v=${first.getString("v")}").second).isNull("playback"))
    }
}

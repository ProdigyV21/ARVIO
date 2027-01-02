package com.arflix.tv.remote

import android.os.SystemClock
import com.arflix.tv.data.repository.AuthRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.WebSocket
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RemoteHubTest {
    @Before
    fun clock() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } returns 0
    }

    @After
    fun realClock() = unmockkStatic(SystemClock::class)

    @Test
    fun `a closing player does not clear the one that replaced it`() {
        val hub = RemoteHub()
        val old = Any()
        val new = Any()
        hub.publish(old, RemotePlayback("Episode 1"))
        hub.publish(new, RemotePlayback("Episode 2"))
        hub.clear(old)
        assertEquals("Episode 2", hub.state.value.playback?.title)
        hub.clear(new)
        assertNull(hub.state.value.playback)
    }

    @Test
    fun `a film that simply plays on is no news, a jump is`() {
        val hub = RemoteHub()
        val film = RemotePlayback("Dune", isPlaying = true, positionMs = 10_000, durationMs = 60_000)
        hub.publish(this, film, now = 1_000)
        val first = hub.state.value
        hub.publish(this, film.copy(positionMs = 15_200), now = 6_000)
        assertSame(first, hub.state.value)
        assertEquals(15_000, first.positionMs(now = 6_000))
        assertEquals(60_000, first.positionMs(now = 900_000))
        hub.publish(this, film.copy(positionMs = 40_000), now = 7_000)
        assertEquals(40_000, hub.state.value.positionMs(now = 7_000))
        hub.publish(this, film.copy(positionMs = 40_000, isPlaying = false), now = 7_100)
        assertEquals(40_000, hub.state.value.positionMs(now = 90_000))
        val channel = RemotePlayback("News", isLive = true, isPlaying = true)
        hub.publish(this, channel, now = 100_000)
        val live = hub.state.value
        hub.publish(this, channel, now = 160_000)
        assertSame(live, hub.state.value)
    }

    @Test
    fun `sources stay on the home network`() {
        val state = RemoteState(RemotePlayback("Dune", sources = listOf(RemoteTrack("4K · My addon", true))))
        assertTrue("My addon" in state.playbackJson(0, atHome = true).toString())
        assertFalse("My addon" in RemoteCloud.stateMessage(state, false, 0))
    }

    @Test
    fun `a picture that carries the key to a home server is not shown`() {
        fun shown(artwork: String, atHome: Boolean) = "artwork" in RemoteState(RemotePlayback("Dune", artwork = artwork)).playbackJson(0, atHome).toString()
        val tmdb = "https://image.tmdb.org/t/p/w1280/x.jpg"
        assertTrue(shown(tmdb, atHome = true) && shown(tmdb, atHome = false))
        for (key in listOf("X-Plex-Token", "api_key")) assertFalse(shown("https://plex.example/art?$key=secret", atHome = true))
        assertTrue(shown("http://logos.example/one.png", atHome = true))
        assertFalse(shown("http://logos.example/one.png", atHome = false))
    }

    @Test
    fun `every remote that joins is told what plays`() = runBlocking {
        val hub = RemoteHub().apply { publish(this, RemotePlayback("Dune")) }
        val cloud = RemoteCloud(mockk<AuthRepository>(), hub)
        val socket = mockk<WebSocket> { every { send(any<String>()) } returns true }
        val reporting = launch(Dispatchers.Unconfined) { cloud.report(flowOf(false)) }
        cloud.isCount(socket, """{"type":"remotes","count":1}""")
        verify(exactly = 1) { socket.send(match<String> { "Dune" in it }) }
        cloud.isCount(socket, """{"type":"remotes","count":2}""")
        verify(exactly = 2) { socket.send(match<String> { "Dune" in it }) }
        hub.isProfileOpen = true
        verify(exactly = 1) { socket.send(match<String> { "\"profile\":true" in it }) }
        cloud.isCount(socket, """{"type":"remotes","count":0}""")
        hub.publish(this, RemotePlayback("Alien"))
        verify(exactly = 3) { socket.send(any<String>()) }
        reporting.cancel()
    }

    @Test
    fun `the cloud is answered as the home network is, without naming where a channel comes from`() = runBlocking {
        val hub = RemoteHub()
        val cloud = RemoteCloud(mockk<AuthRepository>(), hub)
        val list = """{"channels":[{"id":"addon:com.example.tv:7","name":"News"}]}"""
        val desk = RemoteDesk(hub, { what, q -> if (what == "channels" && q("q") == "new") JSONObject(list) else null }, { false })
        suspend fun ask(text: String) = JSONObject(cloud.answer(text, desk)!!)
        val question = """{"t":"browse","what":"channels","q":"new","r":7,"from":"me"}"""
        assertEquals(409, ask(question).getInt("status"))
        hub.isProfileOpen = true
        val answer = ask(question)
        assertEquals(listOf("answer", "me", 7, 200), listOf("type", "to", "r", "status").map(answer::get))
        assertFalse("example" in answer.toString())
        val id = answer.getJSONObject("body").getJSONArray("channels").getJSONObject(0).getString("id")
        val opened = async(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) { hub.commands.first() }
        assertEquals(200, ask("""{"t":"channel","id":"$id","r":8}""").getInt("status"))
        assertEquals(RemoteCommand.Channel("addon:com.example.tv:7"), opened.await())
        assertEquals(404, ask("""{"t":"channel","id":"addon:com.example.tv:7","r":9}""").getInt("status"))
        assertEquals(409, ask("""{"t":"text","v":"Dune","r":10}""").getInt("status"))
        assertNull(cloud.answer("""{"t":"key","k":"ok"}""", desk))
        assertNull(cloud.answer("nonsense", desk))
    }

    @Test
    fun `a chosen source is the one the remote showed, wherever it is now`() {
        val now = listOf("4K · New", "1080p · A", "1080p · B").map { RemoteTrack(it, false) }
        assertEquals(1, now.chosen(1, "1080p · A"))
        assertEquals(2, now.chosen(1, "1080p · B"))
        assertNull(now.chosen(1, "720p · Gone"))
        assertNull(now.chosen(0, ""))
        assertEquals(0, listOf(RemoteTrack("x".repeat(200), false)).chosen(0, "x".repeat(80)))
    }

    @Test
    fun `the relay stands next to the live channel`() {
        assertEquals("https://resolve.example/remote/tv?id=abc-12345&name=Living%20room%20%26%20co", RemoteCloud.relayUrl("wss://resolve.example/live", "abc-12345", "Living room & co"))
        assertNull(RemoteCloud.relayUrl("nonsense", "abc-12345", "TV"))
        assertEquals(2, RemoteCloud.remoteCount("""{"type":"remotes","count":2}"""))
        assertNull(RemoteCloud.remoteCount("""{"t":"key","k":"up"}"""))
    }

    @Test
    fun `a pairing code counts only on screen and a wrong try costs a second`() {
        var now = 0L
        val pairing = RemotePairing({ now }) { "token" }
        assertNull(pairing.tokenFor(""))
        pairing.open()
        val code = pairing.code.value!!
        assertTrue(Regex("[0-9]{6}").matches(code))
        assertEquals("token", pairing.tokenFor(code))
        assertNull(pairing.tokenFor("wrong"))
        assertNull(pairing.tokenFor(code))
        now = 1_000
        assertEquals("token", pairing.tokenFor(code))
        pairing.close()
        assertNull(pairing.tokenFor(code))
    }

    @Test
    fun `a paired TV is shown once, at the address it was just found at`() {
        // Two of the same model carry the same name, and Android numbers the second one.
        val paired = listOf(RemoteTv("Chromecast", "192.168.1.5:8120", "t1", "a"), RemoteTv("Chromecast", "192.168.1.9:8120", "t2", "b"))
        val found = listOf(RemoteTv("Chromecast (2)", "192.168.1.7:8121", id = "a"), RemoteTv("Chromecast", "192.168.1.8:8120", id = "c"))
        assertEquals(listOf(RemoteTv("Chromecast (2)", "192.168.1.7:8121", "t1", "a"), paired[1], found[1]), mergeTvs(paired, found))
        // Another device that announces the same id gets no token while the TV is where it was.
        assertEquals(paired, mergeTvs(paired, found.take(1) + paired[0].copy(token = "")))
    }

    @Test
    fun `an address can be typed with or without its port`() {
        assertEquals("192.168.1.5:8120", tvAddress(" 192.168.1.5 "))
        assertEquals("192.168.1.5:8122", tvAddress("http://192.168.1.5:8122/#secret"))
        assertEquals("tv.local:8120", tvAddress("tv.local"))
        for (wrong in listOf("", "two words", "192.168.1.5:99999", "https://user@tv")) assertNull(wrong, tvAddress(wrong))
    }

    @Test
    fun `only known commands are taken`() {
        val hub = RemoteHub()
        assertTrue(hub.submit("""{"t":"key","k":"up"}"""))
        assertFalse(hub.submit("""{"t":"nope"}"""))
    }

    @Test
    fun `hundreds of subtitles still fit through the relay`() {
        val state = RemoteState(RemotePlayback("Dune", subtitles = List(2_000) { RemoteTrack("English - ".padEnd(200, 'x'), it == 0) }))
        assertTrue(RemoteCloud.stateMessage(state, false, 0).length < 65_536)
        assertEquals(2_000, (state.playbackJson(0, atHome = true) as JSONObject).getJSONArray("subtitles").length())
    }
}

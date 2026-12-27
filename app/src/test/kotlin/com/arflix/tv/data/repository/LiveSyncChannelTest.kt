package com.arflix.tv.data.repository

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSyncChannelTest {
    private val server = MockWebServer()
    private val connected = LinkedBlockingQueue<Boolean>()
    private val messages = LinkedBlockingQueue<LiveSyncMessage>()
    private val serverSockets = LinkedBlockingQueue<WebSocket>()
    private val closed = LinkedBlockingQueue<Int>()
    private val ticketsMade = AtomicInteger()
    private var job: Job? = null

    @After fun tearDown() {
        runBlocking { job?.cancelAndJoin() }
        server.shutdown()
    }

    private fun start(access: suspend () -> LiveChannelAccess? = {
        LiveChannelAccess(server.url("/live/account").toString(), "ticket${ticketsMade.incrementAndGet()}")
    }) {
        val channel = LiveSyncChannel(OkHttpClient(), access, { connected.add(it) }, { messages.add(it) }, { System.nanoTime() / 1_000_000 })
        job = CoroutineScope(Dispatchers.IO).launch { channel.run() }
    }

    private fun acceptSocket() = server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) { serverSockets.add(webSocket) }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { closed.add(code); webSocket.close(code, null) }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) { closed.add(-1) }
    }))

    private fun <T> LinkedBlockingQueue<T>.next(): T? = poll(10, TimeUnit.SECONDS)

    @Test fun `messages arrive and leaving closes the connection`() {
        acceptSocket()
        start()
        assertEquals(true, connected.next())
        assertEquals("arvio-live, ticket1", server.takeRequest().getHeader("Sec-WebSocket-Protocol"))
        serverSockets.next()!!.send("""{"type":"changed","revision":"7","origin":"tv","kind":"account"}""")
        assertEquals(LiveSyncMessage.Changed("7", "tv", isProgress = false), messages.next())
        runBlocking { job!!.cancelAndJoin() }
        assertEquals(false, connected.next())
        assertEquals(1000, closed.next())
    }

    @Test fun `it comes back after a drop with the same ticket`() {
        acceptSocket()
        acceptSocket()
        start()
        assertEquals(true, connected.next())
        serverSockets.next()!!.close(1001, "restart")
        assertEquals(false, connected.next())
        assertEquals(true, connected.next())
        assertEquals(1, ticketsMade.get())
    }

    @Test fun `a refused ticket is replaced`() {
        server.enqueue(MockResponse().setResponseCode(401))
        acceptSocket()
        start()
        assertEquals(false, connected.next())
        assertEquals(true, connected.next())
        server.takeRequest()
        assertEquals("arvio-live, ticket2", server.takeRequest().getHeader("Sec-WebSocket-Protocol"))
    }

    @Test fun `switched off means no connection at all`() {
        start { ticketsMade.incrementAndGet(); null }
        assertNull(connected.poll(1_500, TimeUnit.MILLISECONDS))
        assertEquals(1, ticketsMade.get())
        assertEquals(0, server.requestCount)
    }

    @Test fun `messages are read safely`() {
        assertEquals(LiveSyncMessage.Changed(null, null, isProgress = true), LiveSyncMessage.parse("""{"type":"changed","revision":null,"origin":null,"kind":"progress"}"""))
        assertEquals(LiveSyncMessage.Peers(2), LiveSyncMessage.parse("""{"type":"peers","peers":2}"""))
        listOf("pong", "", "{broken", """{"type":"later"}""").forEach { assertNull(LiveSyncMessage.parse(it)) }
    }

    @Test fun `retries slow down to a minute`() {
        assertEquals(1_000L, LiveSyncChannel.retryDelayMs(0, spread = 0.5))
        assertEquals(8_000L, LiveSyncChannel.retryDelayMs(3, spread = 0.5))
        assertEquals(60_000L, LiveSyncChannel.retryDelayMs(50, spread = 0.5))
        assertTrue(LiveSyncChannel.retryDelayMs(0, spread = 0.0) >= 750L)
    }
}

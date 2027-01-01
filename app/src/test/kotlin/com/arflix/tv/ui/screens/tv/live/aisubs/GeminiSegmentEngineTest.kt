package com.arflix.tv.ui.screens.tv.live.aisubs

import com.arflix.tv.ui.screens.player.subtitles.GeminiLightModels
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** org.json is part of the Android framework, so these run under Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class GeminiSegmentEngineTest {
    private val server = MockWebServer()
    private val segment = SpeechSegment(startUs = 0L, endUs = 5_000_000L, pcm16k = FloatArray(80_000))
    private val engine by lazy {
        GeminiSegmentEngine(apiKey = { "key" }, models = GeminiLightModels { 0L }, urlOf = { server.url("/$it").toString() })
    }

    @Before fun startServer() = server.start()

    @After fun stopServer() = server.shutdown()

    private fun refuse() = server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"details":[{"retryDelay":"30s"}]}}"""))

    private fun process() = runBlocking { engine.process(segment, emptyList(), "Hebrew", rtl = true) }

    @Test fun `a segment the first model refuses is done by the second one`() {
        refuse()
        server.enqueue(MockResponse().setBody("""{"candidates":[{"content":{"parts":[{"text":"[]"}]},"finishReason":"STOP"}]}"""))
        assertEquals(LiveEngineResult.Cues::class, process()::class)
        assertEquals(GeminiLightModels.MODELS.map { "/$it" }, List(2) { server.takeRequest().path })
    }

    @Test fun `channels pause only when both models refuse`() {
        refuse()
        refuse()
        assertEquals(LiveEngineResult.QuotaExceeded, process())
        assertEquals(2, server.requestCount)
    }
}

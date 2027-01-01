package com.arflix.tv.ui.screens.player.subtitles

import java.time.Instant
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** org.json and Log are part of the Android framework, so these run under Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class GeminiLightModelsTest {
    private val first = GeminiLightModels.MODELS[0]
    private val second = GeminiLightModels.MODELS[1]
    private val dayIsOver = """{"error":{"code":429,"details":[{"quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier"},{"retryDelay":"31s"}]}}"""
    private val tooFast = """{"error":{"code":429,"details":[{"quotaId":"GenerateRequestsPerMinutePerProjectPerModel-FreeTier"},{"retryDelay":"31s"}]}}"""
    private val translated = """{"candidates":[{"content":{"parts":[{"text":"[\"0: אחת\",\"1: שתיים\"]"}]},"finishReason":"STOP"}]}"""

    /** 2027-01-01 at 12:00 in Israel, 02:00 at Google. */
    private var now = Instant.parse("2027-01-01T10:00:00Z").toEpochMilli()
    private val models = GeminiLightModels { now }

    private val server = MockWebServer()
    private val refuses = mutableMapOf<String, String>()
    private val asked = mutableListOf<String>()

    @Before fun startServer() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val model = request.path.orEmpty().substringAfterLast('/').substringBefore('?')
                asked += model
                return refuses[model]?.let { MockResponse().setResponseCode(429).setBody(it) } ?: MockResponse().setBody(translated)
            }
        }
        server.start()
    }

    @After fun stopServer() = server.shutdown()

    private val service = SubtitleTranslationService(
        apiKeyProvider = { "key" },
        modelProvider = { SubtitleAiModel.GEMINI_FLASH_25 },
        geminiModels = models,
        geminiUrlOf = { server.url("/$it").toString() },
    )

    private fun translate() = runBlocking { service.translateBatch(listOf("One", "Two"), "Hebrew") }

    @Test fun `when the day of the first model is over the second one translates the same lines`() {
        refuses[first] = dayIsOver
        val result = translate()
        assertTrue(result.success)
        // Without the marks that keep Hebrew in its direction.
        assertEquals(listOf("אחת", "שתיים"), result.lines.map { line -> line.filter(Char::isLetter) })
        assertEquals(listOf(first, second), asked)
    }

    @Test fun `the first model is not asked again until Google's next day`() {
        refuses[first] = dayIsOver
        translate()
        now += 21 * 60 * 60_000L
        translate()
        assertEquals(listOf(first, second, second), asked)
        refuses.clear()
        now += 60 * 60_000L
        translate()
        assertEquals(first, asked.last())
    }

    @Test fun `a limit per minute is over as soon as Google says`() {
        refuses[first] = tooFast
        assertTrue(translate().success)
        refuses.clear()
        now += 30_000L
        translate()
        now += 1_000L
        translate()
        assertEquals(listOf(first, second, second, first), asked)
    }

    @Test fun `when both are used up it says so, and asks only once each time after that`() {
        refuses[first] = dayIsOver
        refuses[second] = dayIsOver
        assertEquals("RATE_LIMITED", translate().errorMessage)
        assertEquals(listOf(first, second), asked)
        assertFalse(translate().success)
        assertEquals(listOf(first, second, first), asked)
    }

    @Test fun `another key starts with a day of its own`() {
        assertTrue(models.goesOnAfterLimit("key", first, dayIsOver))
        assertEquals(second, models.pick("key"))
        assertEquals(first, models.pick("other"))
    }

    @Test fun `free requests go on with the second model as well`() {
        refuses[first] = dayIsOver
        assertEquals("[\"0: אחת\",\"1: שתיים\"]", runBlocking { service.complete("system", "text") })
        assertEquals(listOf(first, second), asked)
    }

    @Test fun `a refusal without a reason is not taken for a whole day`() {
        assertEquals(10_000L, GeminiLightModels.restMs("", now))
        assertEquals(31_000L, GeminiLightModels.restMs(tooFast, now))
        assertEquals(22 * 60 * 60_000L, GeminiLightModels.restMs(dayIsOver, now))
    }
}

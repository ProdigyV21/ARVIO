package com.arflix.tv.ui.screens.player.subtitles.ai

import com.arflix.tv.ui.screens.player.subtitles.SubtitleTranslationManager
import com.arflix.tv.ui.screens.player.subtitles.SubtitleTranslationService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PremiumAiSubtitlesTest {
    private val server = MockWebServer()
    private val asked = mutableListOf<String>()
    private var now = 1_800_000_000_000L
    private var account: String? = "user-1"
    private var tickets = 0
    private var ticketReply: () -> MockResponse = {
        MockResponse().setBody(
            JSONObject().put("ticket", "ticket-${++tickets}")
                .put("expiresAt", Instant.ofEpochMilli(now + 14 * DAY_MS).toString()).toString()
        )
    }
    private var aiReply: (RecordedRequest) -> MockResponse = { text("""["0: Bonjour"]""") }

    private fun text(text: String) =
        MockResponse().setBody(JSONObject().put("text", text).put("finishReason", "STOP").put("blockReason", "").toString())

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path.orEmpty()
                return if (request.path == "/stream-ticket") ticketReply() else aiReply(request)
            }
        }
        server.start()
    }

    @After fun stop() = server.shutdown()

    private fun premium() = PremiumAiSubtitles(
        context = RuntimeEnvironment.getApplication(),
        baseClient = OkHttpClient(),
        account = { account },
        accessToken = { account?.let { "token-of-$it" } },
        ticketUrl = server.url("/stream-ticket").toString(),
        serverUrl = server.url("").toString().trimEnd('/'),
        now = { now },
    )

    private fun PremiumAi.ask() = runBlocking { translate(listOf("Hello"), "French") }

    @Test fun ticketIsFetchedOnceAndKeptAcrossRestarts() {
        assertTrue(premium().ask() is PremiumAiReply.Text)
        assertTrue(premium().ask() is PremiumAiReply.Text)
        assertEquals(listOf("/stream-ticket", "/ai/subtitles", "/ai/subtitles"), asked)
    }

    @Test fun ticketIsReplacedWhenItRunsOutOrTheAccountChanges() {
        val premium = premium()
        premium.ask()
        now += 14 * DAY_MS
        premium.ask()
        account = "user-2"
        premium.ask()
        assertEquals(3, tickets)
    }

    @Test fun ticketRefusedByTheServerIsReplacedOnce() {
        aiReply = { if (it.getHeader("Authorization") == "Bearer ticket-1") MockResponse().setResponseCode(401) else text("""["0: Bonjour"]""") }
        assertTrue(premium().ask() is PremiumAiReply.Text)
        assertEquals(2, tickets)
        aiReply = { MockResponse().setResponseCode(401) }
        assertEquals(PremiumAiReply.Failed(PremiumAiError.NO_PREMIUM), premium().ask())
        assertEquals(3, tickets)
    }

    @Test fun refusalIsNotAskedAgainUntilItMayHaveChanged() {
        ticketReply = { MockResponse().setResponseCode(403) }
        val premium = premium()
        repeat(3) { assertEquals(PremiumAiReply.Failed(PremiumAiError.NO_PREMIUM), premium.ask()) }
        assertEquals(1, asked.size)
        now += 11 * 60_000L
        premium.ask()
        assertEquals(2, asked.size)
    }

    @Test fun settingsAlwaysAsksAndClearsARefusal() {
        ticketReply = { MockResponse().setResponseCode(403) }
        val premium = premium()
        premium.ask()
        ticketReply = { MockResponse().setBody("""{"ticket":"new","expiresAt":"2099-01-01T00:00:00Z"}""") }
        aiReply = { MockResponse().setBody("""{"available":true,"used":12,"limit":25000}""") }
        assertEquals(PremiumAiStatus.Ready(12, 25_000), runBlocking { premium.status() })
        assertEquals(PremiumAiStatus.Ready(12, 25_000), premium.lastStatus.value)
        aiReply = { text("""["0: Bonjour"]""") }
        assertTrue(premium.ask() is PremiumAiReply.Text)
    }

    @Test fun signedOutNeverReachesTheServer() {
        account = null
        assertEquals(PremiumAiReply.Failed(PremiumAiError.SIGNED_OUT), premium().ask())
        assertTrue(asked.isEmpty())
    }

    @Test fun serverErrorsKeepTheirMeaning() {
        fun codeOf(code: Int): PremiumAiError {
            aiReply = { MockResponse().setResponseCode(code) }
            return (premium().ask() as PremiumAiReply.Failed).error
        }
        assertEquals(PremiumAiError.MONTHLY_LIMIT, codeOf(429))
        assertEquals(PremiumAiError.UNAVAILABLE, codeOf(503))
        assertEquals(PremiumAiError.TOO_LARGE, codeOf(413))
        assertEquals(PremiumAiError.TRANSIENT, codeOf(502))
    }

    @Test fun premiumTranslatesWithoutAKeyOnTheDevice() = runBlocking {
        aiReply = { text("""["0: Bonjour","1: Au revoir"]""") }
        val premium = premium()
        val service = SubtitleTranslationService(apiKeyProvider = { "" }, premiumProvider = { premium })
        assertTrue(service.isConfigured())
        assertEquals(listOf("Bonjour", "Au revoir"), service.translateBatch(listOf("Hello", "Goodbye"), "French").lines)
        assertFalse(SubtitleTranslationService(apiKeyProvider = { "" }).isConfigured())
    }

    @Test fun usedUpAllowanceIsReportedToThePlayer() = runBlocking {
        aiReply = { MockResponse().setResponseCode(429) }
        val premium = premium()
        val service = SubtitleTranslationService(apiKeyProvider = { "" }, premiumProvider = { premium })
        val result = service.translateBatch(listOf("Hello"), "French")
        assertFalse(result.success)
        assertEquals(PremiumAiError.MONTHLY_LIMIT, PremiumAiError.of(result.errorMessage))
    }

    @Test fun batchOverTheServerSizeIsSplit() = runBlocking {
        val long = List(4) { "x".repeat(550) + it }
        val batches = mutableListOf<Int>()
        val premium = object : PremiumAi {
            override suspend fun translate(lines: List<String>, targetLanguage: String): PremiumAiReply {
                batches += lines.size
                return if (lines.size > 2) PremiumAiReply.Failed(PremiumAiError.TOO_LARGE)
                else PremiumAiReply.Text(lines.indices.joinToString(",", "[", "]") { "\"$it: ok$it\"" }, "STOP", "")
            }
            override suspend fun subtitleSpeech(wavBase64: String, context: List<String>, targetLanguage: String) =
                error("not used")
        }
        val service = SubtitleTranslationService(apiKeyProvider = { "" }, premiumProvider = { premium })
        assertEquals(listOf("ok0", "ok1", "ok0", "ok1"), service.translateBatch(long, "French").lines)
        assertEquals(listOf(4, 2, 2), batches)
    }

    /** The player hides a line until its answer is in, so a standing "no" must not hold up the lines after it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun originalLinesKeepComingAfterARefusal() = runTest {
        val refusing = object : PremiumAi {
            override suspend fun translate(lines: List<String>, targetLanguage: String) =
                PremiumAiReply.Failed(PremiumAiError.MONTHLY_LIMIT)
            override suspend fun subtitleSpeech(wavBase64: String, context: List<String>, targetLanguage: String) =
                error("not used")
        }
        val manager = SubtitleTranslationManager(
            SubtitleTranslationService(apiKeyProvider = { "" }, premiumProvider = { refusing }), "French", backgroundScope,
        ).apply { isEnabled = true }
        assertEquals("line 0", manager.translate("line 0"))
        val badge = mutableListOf<Boolean>()
        manager.onTranslatingChanged = { badge += it }
        repeat(3) {
            val asked = currentTime
            assertEquals("next $it", manager.translate("next $it"))
            assertTrue("line held back ${currentTime - asked} ms", currentTime - asked < 1_000)
        }
        assertFalse(manager.isTranslating)
        assertFalse(true in badge)
    }

    private companion object {
        const val DAY_MS = 86_400_000L
    }
}

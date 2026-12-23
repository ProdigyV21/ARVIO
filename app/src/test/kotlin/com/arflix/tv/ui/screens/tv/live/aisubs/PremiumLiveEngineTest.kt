package com.arflix.tv.ui.screens.tv.live.aisubs

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAi
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiError
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiReply
import com.arflix.tv.ui.screens.player.subtitles.ai.SUBTITLE_AI_PREMIUM_KEY
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class PremiumLiveEngineTest {
    private val segment = SpeechSegment(startUs = 0, endUs = 4_000_000, pcm16k = FloatArray(16))
    private val ownResult = LiveEngineResult.Failed("own key was used")
    private val ownKey = object : LiveSubtitleEngine {
        override suspend fun process(segment: SpeechSegment, context: List<String>, targetLanguageName: String, rtl: Boolean) = ownResult
    }

    private class FakePremium(vararg replies: PremiumAiReply) : PremiumAi {
        val left = ArrayDeque(replies.toList())
        override suspend fun translate(lines: List<String>, targetLanguage: String) = left.removeFirst()
        override suspend fun subtitleSpeech(wavBase64: String, context: List<String>, targetLanguage: String) = left.removeFirst()
    }

    private fun run(settings: LiveAiSubsSettings, vararg replies: PremiumAiReply): LiveEngineResult = runBlocking {
        val premium = FakePremium(*replies)
        PremiumLiveEngine({ premium }, { settings }, ownKey).process(segment, emptyList(), "French", rtl = false)
    }

    private val premiumOnly = LiveAiSubsSettings(premium = true)
    private val premiumAndKey = LiveAiSubsSettings(premium = true, apiKey = "key")
    private val speech = PremiumAiReply.Text("""{"lines":[{"text":"Bonjour","startOffsetMs":0}]}""", "STOP", "")

    @Test fun speechIsSubtitledThroughPremium() {
        assertEquals(listOf("Bonjour"), (run(premiumOnly, speech) as LiveEngineResult.Cues).cues.map { it.text })
    }

    @Test fun hiccupIsRetriedOnce() {
        assertTrue(run(premiumOnly, PremiumAiReply.Failed(PremiumAiError.TRANSIENT), speech) is LiveEngineResult.Cues)
    }

    @Test fun withoutPremiumTheOwnKeyIsUsed() {
        assertEquals(ownResult, run(LiveAiSubsSettings(apiKey = "key")))
    }

    @Test fun ownKeyTakesOverWhenTheAllowanceIsUsedUp() {
        assertEquals(ownResult, run(premiumAndKey, PremiumAiReply.Failed(PremiumAiError.MONTHLY_LIMIT)))
        assertEquals(
            LiveEngineResult.PremiumRefused(PremiumAiError.MONTHLY_LIMIT),
            run(premiumOnly, PremiumAiReply.Failed(PremiumAiError.MONTHLY_LIMIT)),
        )
    }

    @Test fun captionErrorsKeepTheirMeaning() {
        assertEquals(LiveEngineResult.PremiumRefused(PremiumAiError.NO_PREMIUM), GeminiCaptionTranslator.errorResult("PREMIUM_REQUIRED"))
        assertEquals(LiveEngineResult.QuotaExceeded, GeminiCaptionTranslator.errorResult("PREMIUM_UNAVAILABLE"))
        assertEquals(LiveEngineResult.InvalidKey, GeminiCaptionTranslator.errorResult("HTTP 403"))
    }

    @Test fun refusalStopsSendingAndTellsTheViewer() {
        val status = LiveAiSubsStatus.PremiumRefused(PremiumAiError.MONTHLY_LIMIT)
        assertTrue(status.blocked)
        assertEquals(com.arflix.tv.R.string.player_ai_premium_limit, status.messageRes)
        assertFalse(LiveAiSubsStatus.QuotaPaused(0).blocked)
        assertFalse(LiveAiSubsStatus.Running.blocked)
    }

    @Test fun premiumCountsAsSomethingToRunOn() {
        assertFalse(LiveAiSubsPrefs.read(mutablePreferencesOf()).hasKey)
        val settings = LiveAiSubsPrefs.read(mutablePreferencesOf(SUBTITLE_AI_PREMIUM_KEY to true, stringPreferencesKey("subtitle_ai_api_key") to "groq"))
        assertTrue(settings.hasKey)
        assertEquals("", settings.apiKey)
    }
}

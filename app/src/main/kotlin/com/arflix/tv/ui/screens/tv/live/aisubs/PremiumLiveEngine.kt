package com.arflix.tv.ui.screens.tv.live.aisubs

import android.content.Context
import android.util.Base64
import com.arflix.tv.ui.screens.player.subtitles.BLOCKED_FINISH_REASONS
import com.arflix.tv.ui.screens.player.subtitles.GEMINI_RETRY_BASE_DELAY_MS
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAi
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiError
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiReply
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiSubtitles
import kotlinx.coroutines.delay

/**
 * Speech through ARVIO's server for ARVIO Premium members: the same model, prompt and reply format
 * as [GeminiSegmentEngine], without a key on the device. When Premium can't run (not a member,
 * allowance used up, server down) and the viewer has their own Gemini key, [ownKey] takes over.
 */
internal class PremiumLiveEngine(
    private val premium: () -> PremiumAi,
    private val settings: () -> LiveAiSubsSettings,
    private val ownKey: LiveSubtitleEngine,
) : LiveSubtitleEngine {

    override suspend fun process(
        segment: SpeechSegment,
        context: List<String>,
        targetLanguageName: String,
        rtl: Boolean,
    ): LiveEngineResult {
        val current = settings()
        if (!current.premium) return ownKey.process(segment, context, targetLanguageName, rtl)
        val audio = Base64.encodeToString(GeminiLiveProtocol.wav16kMono(segment.pcm16k), Base64.NO_WRAP)
        var reply = premium().subtitleSpeech(audio, context, targetLanguageName)
        if (reply == PremiumAiReply.Failed(PremiumAiError.TRANSIENT)) {
            delay(GEMINI_RETRY_BASE_DELAY_MS)
            reply = premium().subtitleSpeech(audio, context, targetLanguageName)
        }
        return when (reply) {
            is PremiumAiReply.Text -> when {
                reply.text.isNotBlank() -> GeminiLiveProtocol.parseLines(reply.text, segment, rtl)
                reply.blockReason.isNotBlank() || reply.finishReason in BLOCKED_FINISH_REASONS ->
                    LiveEngineResult.Failed("blocked")
                else -> LiveEngineResult.Failed("empty reply")
            }
            is PremiumAiReply.Failed ->
                if (current.apiKey.isNotBlank() && reply.error != PremiumAiError.OFFLINE) {
                    ownKey.process(segment, context, targetLanguageName, rtl)
                } else {
                    premiumFailure(reply.error)
                }
        }
    }
}

/** What an ARVIO Premium failure means for a running Live TV session. */
internal fun premiumFailure(error: PremiumAiError): LiveEngineResult = when (error) {
    PremiumAiError.SIGNED_OUT, PremiumAiError.NO_PREMIUM, PremiumAiError.MONTHLY_LIMIT ->
        LiveEngineResult.PremiumRefused(error)
    PremiumAiError.UNAVAILABLE -> LiveEngineResult.QuotaExceeded
    PremiumAiError.OFFLINE -> LiveEngineResult.Offline
    PremiumAiError.TOO_LARGE, PremiumAiError.TRANSIENT -> LiveEngineResult.Failed(error.code)
}

/** The Live TV player's session, using whichever of ARVIO Premium and the own key [settings] has. */
internal fun createLiveSubtitleSession(context: Context, settings: () -> LiveAiSubsSettings): LiveSubtitleSession {
    val premium by lazy { PremiumAiSubtitles.from(context) }
    return LiveSubtitleSession(
        context,
        PremiumLiveEngine({ premium }, settings, GeminiSegmentEngine(apiKey = { settings().apiKey })),
        GeminiCaptionTranslator(
            apiKey = { settings().apiKey },
            premium = { if (settings().premium) premium else null },
        ),
    )
}

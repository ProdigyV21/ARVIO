package com.arflix.tv.ui.screens.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.effectiveSettingsDataStore
import com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel
import com.arflix.tv.ui.screens.player.subtitles.ai.PREMIUM_AI_LIVE_TV_FACTOR
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiError
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiStatus
import com.arflix.tv.ui.screens.player.subtitles.ai.PremiumAiSubtitles
import com.arflix.tv.ui.screens.player.subtitles.ai.SUBTITLE_AI_PREMIUM_KEY
import com.arflix.tv.ui.screens.player.subtitles.ai.premiumAiHours
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import kotlinx.coroutines.flow.map
import java.text.NumberFormat

/*
 * "Included with ARVIO Premium" as a choice of AI model, next to the models that need the user's
 * own key. Read here from its own preference; SettingsViewModel.setSubtitleAiPremium writes it.
 */

@Composable
internal fun rememberPremiumAiSelected(): Boolean {
    val context = LocalContext.current
    val selected by remember(context) { premiumAiSelected(context) }.collectAsState(initial = false)
    return selected
}

private fun premiumAiSelected(context: Context) =
    context.applicationContext.effectiveSettingsDataStore.data.map { it[SUBTITLE_AI_PREMIUM_KEY] ?: false }

/** Value of the "AI Model" row. */
@Composable
internal fun aiModelLabel(model: SubtitleAiModel): String =
    if (rememberPremiumAiSelected()) {
        stringResource(R.string.ai_premium_model)
    } else {
        when (model) {
            SubtitleAiModel.GROQ_LLAMA_70B -> "Groq - GPT-OSS 120B"
            SubtitleAiModel.GEMINI_FLASH_25 -> "Google - Gemini 3.5 Flash Lite"
            SubtitleAiModel.CLAUDE_HAIKU -> "Anthropic - Claude Haiku 5.5"
        }
    }

/** Subtitle of the "AI Model" row: with Premium, what is left of the month or why it can't run. */
@Composable
internal fun aiModelSubtitle(): String {
    if (!rememberPremiumAiSelected()) return stringResource(R.string.ai_model_desc)
    val context = LocalContext.current
    val premium = remember(context) { PremiumAiSubtitles.from(context) }
    val status by premium.lastStatus.collectAsState()
    LaunchedEffect(premium) { premium.status() }
    return when (val current = status) {
        null -> stringResource(R.string.ai_model_desc)
        is PremiumAiStatus.Ready -> {
            val hours = premiumAiHours(current)
            val numbers = NumberFormat.getInstance().apply { maximumFractionDigits = 1 }
            stringResource(R.string.ai_premium_usage, numbers.format(hours.used), numbers.format(hours.included))
        }
        is PremiumAiStatus.NotReady -> stringResource(premiumAiErrorText(current.error))
    }
}

/** The small print under the AI subtitle settings. */
@Composable
internal fun aiModelDisclaimer(model: SubtitleAiModel): String = if (rememberPremiumAiSelected()) {
    stringResource(R.string.ai_premium_disclaimer, PREMIUM_AI_LIVE_TV_FACTOR)
} else stringResource(
    when {
        model == SubtitleAiModel.GROQ_LLAMA_70B -> R.string.ai_groq_disclaimer
        model == SubtitleAiModel.GEMINI_FLASH_25 -> R.string.ai_gemini_disclaimer
        else -> R.string.ai_claude_disclaimer
    }
)

/** The Premium small print under the "AI Model" row on TV, where the other models have none. */
@Composable
internal fun PremiumAiTvNote() {
    if (!rememberPremiumAiSelected()) return
    Text(
        text = stringResource(R.string.ai_premium_disclaimer, PREMIUM_AI_LIVE_TV_FACTOR),
        style = ArflixTypography.caption.copy(fontSize = 11.sp),
        color = TextSecondary.copy(alpha = 0.7f),
        // Continues the card it shares with the rows above and below.
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = 0.05f))
            .padding(start = 15.dp, top = 4.dp, end = 15.dp, bottom = 10.dp)
    )
}

@StringRes
internal fun premiumAiErrorText(error: PremiumAiError): Int = when (error) {
    PremiumAiError.SIGNED_OUT -> R.string.player_ai_premium_sign_in
    PremiumAiError.NO_PREMIUM -> R.string.player_ai_premium_required
    PremiumAiError.MONTHLY_LIMIT -> R.string.player_ai_premium_limit
    PremiumAiError.OFFLINE -> R.string.live_ai_subs_offline
    PremiumAiError.UNAVAILABLE, PremiumAiError.TOO_LARGE, PremiumAiError.TRANSIENT ->
        R.string.player_ai_premium_unavailable
}

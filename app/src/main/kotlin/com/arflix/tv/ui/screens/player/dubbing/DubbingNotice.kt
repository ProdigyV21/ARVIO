package com.arflix.tv.ui.screens.player.dubbing

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.arflix.tv.R
import kotlinx.coroutines.delay

/** A text for the screen, and what to put into it. */
internal class DubMessage(@StringRes val text: Int, vararg val values: Any)

/** What the screen says when Google's dub ended for [reason]. */
@StringRes
internal fun googleFailure(reason: DubFailure): Int = when (reason) {
    DubFailure.KEY -> R.string.player_dubbing_bad_key
    DubFailure.CREDIT -> R.string.player_dubbing_no_credit
    DubFailure.QUOTA -> R.string.player_dubbing_quota
    else -> R.string.player_dubbing_connection
}

/**
 * Says why the film stands still or is heard in its own voices although it is being dubbed.
 * [ending]: the reason why the dub was given up, which matters more than a [gap] in it.
 * [loading]: how much of the local dub's model has been downloaded, in percent, while one waits for it.
 */
@Composable
internal fun DubbingNotice(ending: DubMessage?, gap: DubGap?, loading: Int?) {
    var shown by remember { mutableStateOf<DubGap?>(null) }
    LaunchedEffect(gap) {
        // Most jumps in the film take a moment only, and need no words.
        if (gap != null) delay(BRIEF_MS)
        shown = gap
        if (gap == DubGap.SPEED) {
            delay(HINT_MS)
            shown = null
        }
    }
    val message = ending ?: when (shown) {
        DubGap.WAITING -> DubMessage(R.string.player_dubbing_starting)
        DubGap.LATE -> DubMessage(R.string.player_dubbing_late)
        DubGap.REFUSED -> DubMessage(R.string.player_dubbing_refused)
        DubGap.SPEED -> DubMessage(R.string.player_dubbing_speed)
        null -> DubMessage(R.string.player_dubbing_local_loading, loading ?: return)
    }
    // In a window of its own, because the player screen has no room for more code. It takes no keys.
    Popup(alignment = Alignment.TopCenter) {
        Row(
            modifier = Modifier
                .padding(top = 56.dp, start = 24.dp, end = 24.dp)
                // Why a dub ended, or did not start, is often told over the title and the plot of the film.
                .background(Color.Black.copy(alpha = if (ending == null) 0.72f else 0.94f), RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (ending == null && (shown == DubGap.WAITING || shown == null)) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color(0xFF7EC8F0))
            }
            Text(
                text = stringResource(message.text, *message.values),
                // The player is laid out from left to right in every language, but a sentence is not.
                style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Content),
                color = Color.White.copy(alpha = 0.9f),
            )
        }
    }
}

private const val BRIEF_MS = 600L
private const val HINT_MS = 6_000L

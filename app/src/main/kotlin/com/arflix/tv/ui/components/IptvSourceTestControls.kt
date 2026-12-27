package com.arflix.tv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvSourceDraft
import com.arflix.tv.data.repository.IptvSourceTestResult
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.WarningOrange
import java.text.NumberFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** One try of what the source form holds. A changed form gets a new one, so an old result never stays next to it. */
@Stable
internal class IptvSourceTester(
    private val draft: IptvSourceDraft,
    private val scope: CoroutineScope,
    private val onTest: suspend (IptvSourceDraft) -> IptvSourceTestResult,
) {
    private var job by mutableStateOf<Job?>(null)
    var result by mutableStateOf<IptvSourceTestResult?>(null)
        private set
    val isRunning: Boolean get() = job != null

    fun run() {
        if (job != null) return
        result = null
        job = scope.launch {
            try {
                result = onTest(draft)
            } finally {
                job = null
            }
        }
    }

    fun cancel() {
        job?.cancel()
    }
}

/** Null when the form offers no test. */
@Composable
internal fun rememberIptvSourceTester(
    draft: IptvSourceDraft,
    onTest: (suspend (IptvSourceDraft) -> IptvSourceTestResult)?,
): IptvSourceTester? {
    val scope = rememberCoroutineScope()
    if (onTest == null) return null
    val tester = remember(draft) { IptvSourceTester(draft, scope, onTest) }
    DisposableEffect(tester) { onDispose { tester.cancel() } }
    return tester
}

/** What the test does, or what it found. Always there, so a result does not push the buttons down. */
@Composable
internal fun IptvSourceTestLine(tester: IptvSourceTester, modifier: Modifier = Modifier) {
    val result = tester.result
    val (text, color) = when {
        tester.isRunning -> stringResource(R.string.iptv_test_running) to TextSecondary
        result is IptvSourceTestResult.Works ->
            stringResource(R.string.iptv_test_works, NumberFormat.getIntegerInstance().format(result.channels)) to SuccessGreen
        result == IptvSourceTestResult.Unreachable -> stringResource(R.string.iptv_test_unreachable) to WarningOrange
        result == IptvSourceTestResult.NoChannels -> stringResource(R.string.iptv_test_no_channels) to WarningOrange
        else -> stringResource(R.string.iptv_test_hint) to TextSecondary
    }
    Text(
        text = text,
        style = ArflixTypography.caption,
        color = color,
        textAlign = TextAlign.Center,
        maxLines = 2,
        modifier = modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("iptv_source_test_line"),
    )
}

@Composable
internal fun IptvSourceTestButton(isFocused: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (isFocused) Color.White else Color.Black.copy(alpha = 0.82f), shape)
            .border(1.dp, if (isFocused) Color.White else Color.White.copy(alpha = 0.14f), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.settings_test),
            style = ArflixTypography.button,
            color = if (isFocused) Color.Black else Color.White,
            maxLines = 1,
        )
    }
}

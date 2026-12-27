package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.repository.IptvSourceStatus
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.WarningOrange
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

/** Under a playlist or portal: how many channels it brought and when, and what went wrong at the last refresh. */
@Composable
internal fun IptvSourceStatusLine(status: IptvSourceStatus?, modifier: Modifier = Modifier) {
    if (status == null) return
    val style = ArflixTypography.caption.copy(fontSize = 13.sp)
    val problem = when (status.problem) {
        null -> null
        IptvSourceStatus.PROBLEM_NO_CHANNELS -> stringResource(R.string.iptv_status_no_channels)
        else -> stringResource(R.string.iptv_status_unreachable)
    }
    if (problem != null) {
        Text(problem, style = style, color = WarningOrange, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier.padding(top = 4.dp))
    }
    if (status.loadedAtMs > 0L) {
        val loadedAt = remember(status.loadedAtMs) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(status.loadedAtMs))
        }
        Text(
            stringResource(R.string.iptv_status_loaded, NumberFormat.getIntegerInstance().format(status.channels), loadedAt),
            style = style, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier.padding(top = 4.dp),
        )
    }
}

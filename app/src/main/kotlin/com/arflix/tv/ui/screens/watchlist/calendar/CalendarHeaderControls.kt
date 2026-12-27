package com.arflix.tv.ui.screens.watchlist.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.R
import com.arflix.tv.util.LocalDeviceType

private val PillBackground = Color(0xCC1B1C1E)

/** Coming up or Month, and the filter for both. */
@Composable
internal fun CalendarHeaderControls(viewModel: ReleaseCalendarViewModel, modifier: Modifier = Modifier, spread: Boolean = false) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var filterOpen by remember { mutableStateOf(false) }
    Row(modifier.testTag("calendar-header-controls"), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.clip(CircleShape).background(PillBackground).padding(3.dp)) {
            CalendarPill(stringResource(R.string.calendar_coming_up), state.view == CalendarView.UPCOMING, Modifier.testTag("calendar-view-upcoming"),
                background = Color.Transparent) { viewModel.selectView(CalendarView.UPCOMING) }
            CalendarPill(stringResource(R.string.calendar_month_view), state.view == CalendarView.MONTH, Modifier.testTag("calendar-view-month"),
                background = Color.Transparent) { viewModel.selectView(CalendarView.MONTH) }
        }
        if (spread) Spacer(Modifier.weight(1f))
        CalendarPill(stringResource(R.string.calendar_filter), state.hasFilter, Modifier.testTag("calendar-filter")) { filterOpen = true }
    }
    if (filterOpen) CalendarFilterDialog(state, viewModel::selectSource, viewModel::selectType) { filterOpen = false }
}

@Composable
internal fun CalendarPill(label: String, selected: Boolean, modifier: Modifier = Modifier, background: Color = PillBackground, onClick: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    var focused by remember { mutableStateOf(false) }
    // On TV the chosen view is grey as soon as something else has the focus, so there is one cursor.
    val fill = when {
        focused -> Color.White
        selected -> if (touch) Color.White else Color.White.copy(alpha = 0.24f)
        else -> background
    }
    Box(modifier.onFocusChanged { focused = it.isFocused }.clip(CircleShape).background(fill).clickable(onClick = onClick)
        .semantics { this.selected = selected }
        .heightIn(min = if (touch) 38.dp else 30.dp).padding(horizontal = if (touch) 16.dp else 14.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center) {
        Text(label, color = if (fill == Color.White) Color.Black else Color.White, fontSize = 14.sp, maxLines = 1,
            fontWeight = FontWeight.SemiBold)
    }
}

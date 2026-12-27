package com.arflix.tv.ui.screens.watchlist.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.ReleaseCalendarSource
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.tr
import com.arflix.tv.ui.theme.MotionDialog as Dialog

/** A bottom sheet on touch screens, a small panel in the middle on TV. */
@Composable
internal fun CalendarSheet(title: String, onDismiss: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    // The OK that is still held down from the long press belongs to the page: only a new press picks.
    var armed by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.key != Key.DirectionCenter && event.key != Key.Enter && event.key != Key.NumPadEnter) return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) armed = true
            !armed
        }) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } })
            Column(
                (if (touch) Modifier.align(Alignment.BottomCenter).widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 520.dp)
                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(BackgroundDark)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .padding(horizontal = 20.dp, vertical = 14.dp).navigationBarsPadding()
                else Modifier.align(Alignment.Center).width(340.dp)
                    .clip(RoundedCornerShape(12.dp)).background(BackgroundCard)
                    .padding(14.dp))
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (touch) Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(36.dp).height(4.dp).background(Color.White.copy(alpha = 0.35f), CircleShape))
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = if (touch) 20.sp else 17.sp, maxLines = 2,
                        modifier = Modifier.weight(1f).padding(start = 4.dp))
                    // On TV, Back closes it.
                    if (touch) Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Close, tr("Close"), tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
                content()
            }
        }
    }
}

@Composable
internal fun CalendarSheetRow(label: String, icon: Painter?, modifier: Modifier = Modifier, checked: Boolean = false,
    trailing: String? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val foreground = if (focused) Color.Black else Color.White
    Row(modifier.fillMaxWidth().heightIn(min = 44.dp).onFocusChanged { focused = it.isFocused }.clip(RoundedCornerShape(8.dp))
        .background(if (focused) Color.White else Color.Transparent).clickable(onClick = onClick)
        .semantics { selected = checked }.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) Icon(icon, null, tint = foreground, modifier = Modifier.size(20.dp))
        Text(label, color = foreground, fontSize = 15.sp, maxLines = 2, modifier = Modifier.weight(1f))
        trailing?.let { Text(it, color = foreground.copy(alpha = 0.7f), fontSize = 13.sp) }
        Box(Modifier.size(18.dp)) { if (checked) Icon(Icons.Outlined.Check, tr("Selected"), tint = foreground) }
    }
}

@Composable
internal fun CalendarSheetRow(label: String, icon: ImageVector, modifier: Modifier = Modifier, checked: Boolean = false, onClick: () -> Unit) =
    CalendarSheetRow(label, rememberVectorPainter(icon), modifier, checked, onClick = onClick)

/** Series or films, and which list they come from. Without [onSelectType] only the lists. */
@Composable
internal fun CalendarFilterDialog(state: ReleaseCalendarUiState, onSelectSource: (String) -> Unit, onSelectType: ((MediaType?) -> Unit)?,
    onDismiss: () -> Unit) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!touch) runCatching { initialFocus.requestFocus() } }
    CalendarSheet(stringResource(R.string.calendar_filter), onDismiss, Modifier.testTag("calendar-sources-dialog")) {
        if (onSelectType != null) {
            CalendarSheetHeading(stringResource(R.string.calendar_filter_show))
            listOf(null to R.string.calendar_filter_all, MediaType.TV to R.string.series, MediaType.MOVIE to R.string.movies).forEach { (type, label) ->
                CalendarSheetRow(stringResource(label), null as Painter?, Modifier.testTag("calendar-type-${type ?: "all"}")
                    .then(if (state.typeFilter == type) Modifier.focusRequester(initialFocus) else Modifier),
                    checked = state.typeFilter == type) { onSelectType(type); onDismiss() }
            }
            CalendarSheetHeading(stringResource(R.string.calendar_filter_lists))
        }
        state.sources.forEach { source ->
            val icon = when (source) {
                ReleaseCalendarSource.ALL -> R.drawable.ic_all_watchlists
                ReleaseCalendarSource.ARVIO -> R.drawable.ic_arvio
                ReleaseCalendarSource.TRAKT -> R.drawable.ic_trakt
                ReleaseCalendarSource.SIMKL -> R.drawable.ic_simkl
                ReleaseCalendarSource.MDBLIST -> R.drawable.ic_mdblist
            }
            val checked = source.id == state.selectedSourceId
            CalendarSheetRow(tr(source.label), painterResource(icon), Modifier.testTag("calendar-source-${source.id}")
                .then(if (checked && onSelectType == null) Modifier.focusRequester(initialFocus) else Modifier),
                checked = checked, trailing = state.sourceCounts[source.id]?.toString()) { onSelectSource(source.id); onDismiss() }
        }
    }
}

@Composable
private fun CalendarSheetHeading(text: String) = Text(text, color = TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
    modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp))

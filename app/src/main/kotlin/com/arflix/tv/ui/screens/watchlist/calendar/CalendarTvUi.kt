package com.arflix.tv.ui.screens.watchlist.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.ui.theme.BackgroundCard
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.ui.theme.MotionDialog as Dialog
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

private val LiveRed = Color(0xFFE5484D)

@Composable
private fun clockPattern(): String {
    val context = LocalContext.current
    val is24Hour = remember(context) { android.text.format.DateFormat.is24HourFormat(context) }
    return if (is24Hour) "HH:mm" else "h:mm a"
}

/** "Today 21:00", "Tue 21:00": the day is left out for today. */
@Composable
private fun airingStart(airing: CalendarTvAiring, zone: ZoneId, locale: Locale, withDay: Boolean = true): String {
    val start = Instant.ofEpochMilli(airing.program.startUtcMillis).atZone(zone)
    val time = start.format(DateTimeFormatter.ofPattern(clockPattern(), locale))
    if (!withDay) return time
    val today = LocalDate.now(zone)
    return when (start.toLocalDate()) {
        today -> time
        else -> start.format(DateTimeFormatter.ofPattern("EEE", locale)) + " " + time
    }
}

/** "On TV · Tue 21:00 · Channel", or "On now · Channel". */
@Composable
internal fun calendarAiringLabel(airing: CalendarTvAiring, zone: ZoneId, locale: Locale): String =
    if (airing.isLive(System.currentTimeMillis())) stringResource(R.string.calendar_tv_on_now, airing.channelName)
    else stringResource(R.string.calendar_tv_on_tv, airingStart(airing, zone, locale) + " · " + airing.channelName)

/** The line under a calendar card that says where the title is on TV. */
@Composable
internal fun CalendarOnTvPill(
    airings: List<CalendarTvAiring>,
    remindedIds: Set<String>,
    zone: ZoneId,
    locale: Locale,
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = airings.first()
    val now = System.currentTimeMillis()
    val live = first.isLive(now)
    val reminded = airings.any { it.isReminded(remindedIds) }
    var focused by remember { mutableStateOf(false) }
    val label = calendarAiringLabel(first, zone, locale)
    Row(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(50))
            .background(if (focused) Color.White else Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .heightIn(min = if (compact) 34.dp else 26.dp)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (focused) Color.Black else Color.White
        if (live) Box(Modifier.size(7.dp).clip(CircleShape).background(LiveRed))
        else Icon(Icons.Outlined.LiveTv, null, tint = tint, modifier = Modifier.size(13.dp))
        Text(label, color = tint, fontSize = if (compact) 12.sp else 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 6.dp).weight(1f, fill = false))
        if (reminded) Icon(Icons.Outlined.NotificationsActive, stringResource(R.string.calendar_tv_reminder_on), tint = tint,
            modifier = Modifier.padding(start = 6.dp).size(13.dp))
    }
}

/** Every showing of one calendar release in the guide, with Remind me and Watch. */
@Composable
internal fun CalendarTvDialog(
    release: CalendarRelease,
    airings: List<CalendarTvAiring>,
    remindedIds: Set<String>,
    locale: Locale,
    onToggleReminder: (CalendarTvAiring) -> Unit,
    onWatch: (CalendarTvAiring) -> Unit,
    onDismiss: () -> Unit,
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val zone = remember { ZoneId.systemDefault() }
    val firstAction = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        LaunchedEffect(Unit) {
            if (!touch) { delay(50); runCatching { firstAction.requestFocus() } }
        }
        Box(Modifier.fillMaxSize().testTag("calendar-tv-dialog")) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)).pointerInput(Unit) { detectTapGestures { onDismiss() } })
            Column(
                Modifier
                    .then(
                        if (touch) Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 560.dp)
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(BackgroundDark)
                            .pointerInput(Unit) { detectTapGestures { } }
                            .padding(horizontal = 20.dp, vertical = 14.dp).navigationBarsPadding()
                        else Modifier.align(Alignment.Center).widthIn(max = 560.dp).fillMaxWidth(0.62f)
                            .clip(RoundedCornerShape(10.dp)).background(BackgroundCard)
                            .pointerInput(Unit) { detectTapGestures { } }
                            .padding(18.dp)
                    )
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.calendar_tv_title, release.media.title), color = Color.White,
                        fontWeight = FontWeight.Bold, fontSize = if (touch) 20.sp else 17.sp, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (touch) Box(
                        Modifier.size(32.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.Close, stringResource(R.string.calendar_tv_close), tint = Color.White, modifier = Modifier.size(18.dp)) }
                }
                Text(stringResource(R.string.calendar_tv_hint), color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                Spacer(Modifier.height(2.dp))
                val now = System.currentTimeMillis()
                airings.forEachIndexed { index, airing ->
                    CalendarTvAiringRow(
                        airing = airing,
                        showTitle = release.media.title,
                        reminded = airing.isReminded(remindedIds),
                        live = airing.isLive(now),
                        zone = zone,
                        locale = locale,
                        firstActionModifier = if (index == 0) Modifier.focusRequester(firstAction) else Modifier,
                        onToggleReminder = { onToggleReminder(airing) },
                        onWatch = { onWatch(airing) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarTvAiringRow(
    airing: CalendarTvAiring,
    showTitle: String,
    reminded: Boolean,
    live: Boolean,
    zone: ZoneId,
    locale: Locale,
    firstActionModifier: Modifier,
    onToggleReminder: () -> Unit,
    onWatch: () -> Unit,
) {
    val end = Instant.ofEpochMilli(airing.program.endUtcMillis).atZone(zone).format(DateTimeFormatter.ofPattern(clockPattern(), locale))
    val start = Instant.ofEpochMilli(airing.program.startUtcMillis).atZone(zone)
    val day = if (start.toLocalDate() == LocalDate.now(zone)) stringResource(R.string.calendar_today)
    else start.format(DateTimeFormatter.ofPattern("EEE d MMM", locale))
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.05f))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("calendar-tv-airing"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (live) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(LiveRed))
                Spacer(Modifier.width(6.dp))
            }
            Text("$day · ${airingStart(airing, zone, locale, withDay = false)} – $end", color = Color.White,
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (airing.sameEpisode) {
                Text(stringResource(R.string.calendar_tv_this_episode), color = Color.Black, fontSize = 10.sp,
                    fontWeight = FontWeight.Medium, maxLines = 1,
                    modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White)
                        .padding(horizontal = 6.dp, vertical = 1.dp))
            }
        }
        val others = airing.channelIds.size - 1
        Text(airing.channelName + if (others > 0) "  " + stringResource(R.string.calendar_tv_more_channels, others) else "",
            color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        if (!airing.program.title.equals(showTitle, ignoreCase = true)) {
            Text(airing.program.title, color = TextSecondary.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (live) {
                CalendarTvButton(stringResource(R.string.calendar_tv_watch), Icons.Outlined.LiveTv, primary = true,
                    modifier = firstActionModifier.testTag("calendar-tv-watch"), onClick = onWatch)
            } else {
                CalendarTvButton(
                    stringResource(if (reminded) R.string.calendar_tv_reminder_on else R.string.calendar_tv_remind),
                    if (reminded) Icons.Outlined.NotificationsActive else Icons.Outlined.Notifications,
                    primary = !reminded, modifier = firstActionModifier.testTag("calendar-tv-remind"), onClick = onToggleReminder,
                )
                CalendarTvButton(stringResource(R.string.calendar_tv_open_channel), Icons.Outlined.LiveTv, primary = false,
                    modifier = Modifier.testTag("calendar-tv-open-channel"), onClick = onWatch)
            }
        }
    }
}

@Composable
private fun CalendarTvButton(label: String, icon: ImageVector, primary: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val background = when {
        focused -> Color.White
        primary -> Color.White.copy(alpha = 0.92f)
        else -> Color.White.copy(alpha = 0.10f)
    }
    val content = if (focused || primary) Color.Black else Color.White
    Row(
        modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = content, modifier = Modifier.size(16.dp))
        Text(label, color = content, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            modifier = Modifier.padding(start = 6.dp))
    }
}

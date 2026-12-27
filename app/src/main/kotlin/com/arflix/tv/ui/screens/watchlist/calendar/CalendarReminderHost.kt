package com.arflix.tv.ui.screens.watchlist.calendar

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arflix.tv.data.model.CalendarReminder
import com.arflix.tv.data.model.CalendarReminders
import com.arflix.tv.data.repository.CalendarReminderRepository
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.worker.calendarReminderText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.delay

@HiltViewModel
internal class CalendarReminderHostViewModel @Inject constructor(val repository: CalendarReminderRepository) : ViewModel()

private const val REMINDER_SHOWN_MS = 12_000L

/** Shows due calendar reminders on a TV, one after the other. The card never takes the focus. */
@Composable
internal fun CalendarReminderHost(enabled: Boolean) {
    if (LocalDeviceType.current.isTouchDevice()) return
    val repository = hiltViewModel<CalendarReminderHostViewModel>().repository
    val reminders by repository.reminders.collectAsStateWithLifecycle(initialValue = CalendarReminders())
    var shown by remember { mutableStateOf<CalendarReminder?>(null) }
    // Kept through the fade-out, so the card does not empty while it leaves.
    var last by remember { mutableStateOf<CalendarReminder?>(null) }
    LaunchedEffect(enabled, reminders.scheduled) {
        if (!enabled) return@LaunchedEffect
        val next = reminders.scheduled.minByOrNull { it.at } ?: return@LaunchedEffect
        // Checked by the clock: a TV in standby does not count a long delay.
        while (System.currentTimeMillis() < next.at) delay((next.at - System.currentTimeMillis()).coerceIn(1L, 60_000L))
        try {
            if (System.currentTimeMillis() - next.at <= CalendarReminderRepository.MAX_LATE_MS) {
                last = next
                shown = next
                delay(REMINDER_SHOWN_MS)
            }
        } finally {
            shown = null
        }
        delay(400)
        repository.finish(next)
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        AnimatedVisibility(visible = shown != null, enter = fadeIn(), exit = fadeOut()) {
            val reminder = last ?: return@AnimatedVisibility
            Row(Modifier.padding(28.dp).widthIn(max = 380.dp).testTag("calendar-reminder")
                .clip(RoundedCornerShape(12.dp)).background(Color(0xF2161616))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Notifications, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Column(Modifier.padding(start = 14.dp)) {
                    Text(reminder.title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(calendarReminderText(LocalContext.current, reminder), color = TextSecondary, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

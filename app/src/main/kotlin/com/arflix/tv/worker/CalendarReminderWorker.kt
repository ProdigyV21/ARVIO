package com.arflix.tv.worker

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.arflix.tv.MainActivity
import com.arflix.tv.R
import com.arflix.tv.data.model.CalendarReleaseKind
import com.arflix.tv.data.model.CalendarReminder
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.CalendarReminderRepository
import com.arflix.tv.navigation.PartnerOpenRequest
import com.arflix.tv.util.appString
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Shows the calendar reminders that are due as notifications and plans the next one. */
@HiltWorker
class CalendarReminderWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted parameters: WorkerParameters,
    private val reminders: CalendarReminderRepository,
) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        reminders.takeDue(System.currentTimeMillis()).forEach { notify(applicationContext, it) }
        // Last, because it replaces the work that is running here.
        reminders.schedule()
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "calendar-reminder"
        private const val CHANNEL_ID = "calendar_reminders"

        /** Null cancels the wake-up. WorkManager keeps it across a restart of the device. */
        internal fun schedule(context: Context, delayMs: Long?) {
            val manager = WorkManager.getInstance(context.applicationContext)
            if (delayMs == null) {
                manager.cancelUniqueWork(WORK_NAME)
                return
            }
            manager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<CalendarReminderWorker>().setInitialDelay(delayMs, TimeUnit.MILLISECONDS).build())
        }

        private fun notify(context: Context, reminder: CalendarReminder) {
            val manager = NotificationManagerCompat.from(context)
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.appString(R.string.calendar_reminder_channel)).build()
            )
            // The same link that partner apps use: it opens the title and never plays by itself.
            val link = PartnerOpenRequest(mediaType = reminder.mediaType, tmdbId = reminder.mediaId,
                season = reminder.season, episode = reminder.episode).canonicalUri()
            val id = reminder.key.hashCode()
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(link), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val tap = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(reminder.title)
                .setContentText(calendarReminderText(context, reminder))
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            // Without the permission Android drops it, or throws on some versions.
            runCatching { manager.notify(id, notification) }
        }
    }
}

/** "New episode · S03 E04 · Title", "8 new episodes" or "Digital". */
internal fun calendarReminderText(context: Context, reminder: CalendarReminder): String {
    val marker = if (reminder.season != null && reminder.episode != null) {
        String.format(Locale.ROOT, "S%02d E%02d", reminder.season, reminder.episode)
    } else null
    return when {
        reminder.mediaType == MediaType.MOVIE -> context.appString(when (reminder.kind) {
            CalendarReleaseKind.CINEMA -> R.string.calendar_now_cinema
            else -> R.string.calendar_out_now
        })
        reminder.episodeCount > 1 -> context.appString(R.string.calendar_new_episodes, reminder.episodeCount)
        else -> listOfNotNull(context.appString(R.string.calendar_new_episode), marker, reminder.episodeTitle?.takeIf { it.isNotBlank() })
            .joinToString(" · ")
    }
}

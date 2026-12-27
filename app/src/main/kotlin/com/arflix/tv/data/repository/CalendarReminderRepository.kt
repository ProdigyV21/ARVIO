package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.data.model.CalendarReminder
import com.arflix.tv.data.model.CalendarReminders
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.refreshed
import com.arflix.tv.data.model.toggled
import com.arflix.tv.util.detectDeviceType
import com.arflix.tv.util.settingsDataStore
import com.arflix.tv.worker.CalendarReminderWorker
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/**
 * Reminders for calendar titles, per profile and on this device only. A phone or tablet shows them
 * as a notification, also with ARVIO closed. A TV has no place for notifications: there ARVIO
 * shows them itself while it is open.
 */
@Singleton
class CalendarReminderRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
) {
    private val gson = Gson()

    val reminders: Flow<CalendarReminders> = combine(profileManager.currentProfileId, context.settingsDataStore.data) { profileId, prefs ->
        decode(prefs[key(profileId)])
    }.distinctUntilChanged()

    suspend fun toggle(media: MediaItem, entries: List<CalendarRelease>) =
        change(profileManager.getProfileIdSync()) { it.toggled(media, entries, Instant.now(), ZoneId.systemDefault()) }

    /** Takes over dates that moved or were announced since. */
    suspend fun refresh(entries: List<CalendarRelease>) =
        change(profileManager.getProfileIdSync()) { it.refreshed(entries, Instant.now(), ZoneId.systemDefault()) }

    /** Marks a reminder as shown. */
    suspend fun finish(reminder: CalendarReminder) =
        change(profileManager.getProfileIdSync()) { it.copy(scheduled = it.scheduled - reminder) }

    /** Reminders of every profile whose moment has come; each is handed out once. */
    internal suspend fun takeDue(now: Long): List<CalendarReminder> {
        val due = mutableListOf<CalendarReminder>()
        context.settingsDataStore.edit { prefs ->
            due.clear()
            storedKeys(prefs).forEach { key ->
                val stored = decode(prefs[key])
                val (ready, waiting) = stored.scheduled.partition { it.at <= now }
                if (ready.isNotEmpty()) {
                    due += ready
                    prefs[key] = gson.toJson(stored.copy(scheduled = waiting))
                }
            }
        }
        // A phone that was off for days must not bring up old news.
        return due.filter { now - it.at <= MAX_LATE_MS }.distinctBy { it.key }
    }

    /** Plans one wake-up for the next reminder of any profile. */
    internal suspend fun schedule() {
        if (!detectDeviceType(context).isTouchDevice()) return
        val prefs = context.settingsDataStore.data.first()
        val next = storedKeys(prefs).flatMap { decode(prefs[it]).scheduled }.minOfOrNull { it.at }
        CalendarReminderWorker.schedule(context, next?.let { (it - System.currentTimeMillis()).coerceAtLeast(0L) })
    }

    private suspend fun change(profileId: String, transform: (CalendarReminders) -> CalendarReminders) {
        var changed = false
        context.settingsDataStore.edit { prefs ->
            val current = decode(prefs[key(profileId)])
            val next = transform(current)
            changed = next != current
            if (changed) prefs[key(profileId)] = gson.toJson(next)
        }
        if (changed) schedule()
    }

    private fun key(profileId: String) = stringPreferencesKey("profile_${profileId}$KEY_SUFFIX")

    private fun storedKeys(prefs: Preferences) = prefs.asMap().keys.map { it.name }
        .filter { it.startsWith("profile_") && it.endsWith(KEY_SUFFIX) }.map(::stringPreferencesKey)

    // Gson can leave lists null when the stored text is damaged.
    @Suppress("USELESS_ELVIS")
    private fun decode(json: String?): CalendarReminders = json?.let {
        runCatching { gson.fromJson(it, CalendarReminders::class.java) }.getOrNull()
    }?.let { CalendarReminders(it.follows ?: emptyList(), it.scheduled ?: emptyList()) } ?: CalendarReminders()

    companion object {
        private const val KEY_SUFFIX = "_calendar_reminders_v1"
        val MAX_LATE_MS: Long = TimeUnit.DAYS.toMillis(2)
    }
}

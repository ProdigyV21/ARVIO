package com.arflix.tv.ui.screens.watchlist.calendar

import android.content.Context
import com.arflix.tv.R
import com.arflix.tv.data.model.CalendarCard
import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.data.model.CalendarReleaseKind
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The words of the "Coming up" view; TV and phone say the same thing. */
internal class CalendarUpcomingText(
    private val context: Context,
    private val locale: Locale,
    private val zone: ZoneId,
    private val today: LocalDate,
    /** The user's own region needs no label. */
    private val region: String,
) {
    private val timeFormat = DateTimeFormatter.ofPattern(if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a", locale)
    private val shortDate = DateTimeFormatter.ofPattern("d MMM", locale)

    val outNow: String = context.getString(R.string.calendar_out_now)
    val notWatched: String = context.getString(R.string.calendar_not_watched)
    val notWatchedYet: String = context.getString(R.string.calendar_not_watched_yet)
    val filmsLater: String = context.getString(R.string.calendar_films_later)

    fun day(date: LocalDate): String = when (date) {
        today -> context.getString(R.string.calendar_today)
        today.plusDays(1) -> context.getString(R.string.calendar_tomorrow)
        // Not FULL_STANDALONE: on Android that gives the number of the day in many languages.
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    fun date(date: LocalDate): String = date.format(shortDate)

    private fun time(release: CalendarRelease): String? = release.releaseInstant?.atZone(zone)?.format(timeFormat)

    private fun since(date: LocalDate): String = context.getString(
        R.string.calendar_since,
        if (date > today.minusDays(7)) date.dayOfWeek.getDisplayName(TextStyle.FULL, locale) else date(date),
    )

    /** "New episode", "New season", "8 new episodes", "Digital". */
    private fun headline(card: CalendarCard): String = when {
        !card.isEpisode -> if (card.outNow) outNow else kinds(card)
        card.isNewSeason -> context.getString(R.string.calendar_new_season)
        card.isNewSeries -> context.getString(R.string.calendar_new_series)
        card.episodeCount > 1 -> context.getString(R.string.calendar_new_episodes, card.episodeCount)
        else -> context.getString(R.string.calendar_new_episode)
    }

    /** "New episode · Tomorrow 03:00", the first line under the title of the focused card. */
    fun moment(card: CalendarCard): String {
        val date = card.lead.date
        val moment = when {
            card.outNow -> since(date)
            // A weekday alone says nothing about a day three weeks away.
            date > today.plusDays(6) -> day(date) + " " + date(date)
            else -> day(date)
        }
        return headline(card) + " · " + listOfNotNull(moment, time(card.lead).takeUnless { card.outNow }).joinToString(" ")
    }

    /** "S03 E04 · Episode title · 52 min", or the season and its number of episodes. */
    fun details(card: CalendarCard): String {
        val lead = card.lead
        val runtime = lead.runtimeMinutes?.let { context.getString(R.string.calendar_minutes, it) }
        val parts = when {
            !card.isEpisode -> listOf(kinds(card), runtime)
            card.episodeCount > 1 -> listOf(
                if (card.isWholeSeason) lead.seasonNumber?.let { context.getString(R.string.calendar_season, it) } else episodes(card),
                context.getString(R.string.calendar_episode_count, card.episodeCount),
            )
            else -> listOf(marker(lead), lead.episodeTitle, runtime)
        }
        return parts.filterNot { it.isNullOrBlank() }.joinToString(" · ")
    }

    /** The line on a card: what it is, and when if the day above it does not say so. */
    fun subtitle(card: CalendarCard, withDate: Boolean = false): String {
        val what = when {
            !card.isEpisode -> kinds(card)
            card.isWholeSeason -> context.getString(R.string.calendar_whole_season)
            else -> episodes(card)
        }
        val moment = when {
            card.outNow -> since(card.lead.date)
            withDate -> date(card.lead.date)
            else -> time(card.lead)
        }
        return listOfNotNull(what, moment).joinToString(" · ")
    }

    fun badge(card: CalendarCard): String? = when {
        card.watched -> null
        card.episodeCount > 1 -> context.getString(R.string.calendar_episode_count, card.episodeCount)
        card.isNewSeason -> context.getString(R.string.calendar_new_season)
        card.isNewSeries -> context.getString(R.string.calendar_new_series)
        card.outNow -> notWatched
        else -> null
    }

    private fun kinds(card: CalendarCard): String = card.releases.map { release ->
        val kind = context.getString(when (release.kind) {
            CalendarReleaseKind.CINEMA -> R.string.calendar_in_cinemas
            CalendarReleaseKind.DIGITAL -> R.string.calendar_digital
            CalendarReleaseKind.PHYSICAL -> R.string.calendar_physical
            else -> R.string.calendar_release_film
        })
        listOfNotNull(kind, release.region?.takeUnless { it.equals(region, true) }).joinToString(" ")
    }.distinct().joinToString(" · ")

    private fun marker(release: CalendarRelease): String? =
        if (release.seasonNumber == null || release.episodeNumber == null) null
        else String.format(Locale.ROOT, "S%02d E%02d", release.seasonNumber, release.episodeNumber)

    private fun episodes(card: CalendarCard): String {
        val first = marker(card.lead).orEmpty()
        val last = card.releases.last()
        return when {
            card.releases.size == 1 -> first
            last.seasonNumber == card.lead.seasonNumber -> "$first–${String.format(Locale.ROOT, "%02d", last.episodeNumber)}"
            else -> first + "–" + marker(last)
        }
    }
}

package com.arflix.tv.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Days the "Coming up" view looks back for releases that are out but not watched. */
const val CALENDAR_OUT_NOW_DAYS = 14L
/** A film stays "out now" a little longer than an episode. */
const val CALENDAR_OUT_NOW_FILM_DAYS = 30L
private const val EPISODE_DAYS_AHEAD = 45L
/** Later films get their own row, so one film in March does not follow Friday's episodes. */
private const val FILM_DAYS_AHEAD = 14L
private const val FILM_LATER_DAYS_AHEAD = 180L
/** A day hour for releases of which only the date is known. */
private const val DATE_ONLY_REMINDER_HOUR = 9

fun calendarUpcomingPeriod(today: LocalDate): CalendarPeriod =
    CalendarPeriod(today.minusDays(CALENDAR_OUT_NOW_FILM_DAYS), today.plusDays(FILM_LATER_DAYS_AHEAD))

/** What the profile has watched. Episode keys are "show_tmdb:<show>:<season>:<episode>". */
data class CalendarWatched(val movies: Set<Int> = emptySet(), val episodes: Set<String> = emptySet()) {
    fun isWatched(release: CalendarRelease): Boolean = if (release.media.mediaType == MediaType.MOVIE) {
        release.media.id in movies
    } else {
        release.seasonNumber != null && release.episodeNumber != null &&
            hasWatched(release.media.id, release.seasonNumber, release.episodeNumber)
    }

    fun hasWatched(showId: Int, season: Int, episode: Int): Boolean = "show_tmdb:$showId:$season:$episode" in episodes
}

/** The shows in a set of [CalendarWatched] episode keys. */
internal fun calendarShowIds(episodeKeys: Set<String>): Set<Int> = episodeKeys.mapNotNullTo(LinkedHashSet()) { key ->
    key.takeIf { it.startsWith("show_tmdb:") }?.split(':')?.getOrNull(1)?.toIntOrNull()?.takeIf { it > 0 }
}

/** One card: a film, an episode, or several episodes of one show that belong together. */
data class CalendarCard(
    val releases: List<CalendarRelease>,
    val outNow: Boolean = false,
    val watched: Boolean = false,
    /** Every episode before this one that is already out has been watched. */
    val upToDate: Boolean = false,
) {
    val lead: CalendarRelease get() = releases.first()
    val media: MediaItem get() = lead.media
    val key: String get() = (if (outNow) "now:" else "") + lead.id
    val isEpisode: Boolean get() = lead.kind == CalendarReleaseKind.EPISODE
    val episodeCount: Int get() = if (isEpisode) releases.size else 0
    /** Three or more episodes from the first one on: a season that comes out in one go. */
    val isWholeSeason: Boolean get() = !outNow && episodeCount >= 3 && lead.episodeNumber == 1 &&
        releases.all { it.seasonNumber == lead.seasonNumber }
    val isNewSeason: Boolean get() = isEpisode && lead.episodeNumber == 1 && (lead.seasonNumber ?: 0) > 1
    val isNewSeries: Boolean get() = isEpisode && lead.episodeNumber == 1 && lead.seasonNumber == 1
}

data class CalendarDaySection(val date: LocalDate, val cards: List<CalendarCard>)

data class CalendarAgenda(
    val outNow: List<CalendarCard> = emptyList(),
    val days: List<CalendarDaySection> = emptyList(),
    val laterFilms: List<CalendarCard> = emptyList(),
) {
    val isEmpty: Boolean get() = outNow.isEmpty() && days.isEmpty() && laterFilms.isEmpty()
    val cards: List<CalendarCard> get() = outNow + days.flatMap { it.cards } + laterFilms
}

private val CalendarRelease.titleKey get() = media.mediaType to media.id

/** One card per title for the releases of one day, in release order. */
fun calendarDayCards(releases: List<CalendarRelease>, watched: CalendarWatched = CalendarWatched()): List<CalendarCard> =
    releases.sortedWith(calendarReleaseOrder).groupBy { it.titleKey }.values.map { group ->
        CalendarCard(group, watched = group.all(watched::isWatched))
    }

/** True once the release can be watched. With only a date, the day itself still counts as coming. */
fun CalendarRelease.isOut(today: LocalDate, now: Instant): Boolean = releaseInstant?.let { it <= now } ?: (date < today)

/**
 * The "Coming up" view: what is out and not watched, then day by day, then the films further away.
 * A film in the cinema is never "out now": it cannot be watched at home yet.
 */
fun calendarAgenda(entries: List<CalendarRelease>, watched: CalendarWatched, today: LocalDate, now: Instant): CalendarAgenda {
    val ordered = entries.sortedWith(calendarReleaseOrder)
    val out = ordered.filter { release ->
        val days = if (release.kind == CalendarReleaseKind.EPISODE) CALENDAR_OUT_NOW_DAYS else CALENDAR_OUT_NOW_FILM_DAYS
        release.kind != CalendarReleaseKind.CINEMA && release.date >= today.minusDays(days) && release.isOut(today, now)
    }
    val outNow = out.filterNot(watched::isWatched).groupBy { it.titleKey }.values.map { group ->
        // A film that came out digitally and then on disc is still one film.
        val releases = if (group.first().kind == CalendarReleaseKind.EPISODE) group else group.take(1)
        CalendarCard(releases, outNow = true, upToDate = watched.isUpToDate(releases.first()))
    }.sortedWith(compareByDescending<CalendarCard> { it.upToDate }.thenByDescending { it.releases.last().date })
    val outIds = outNow.flatMap { card -> card.releases.map { it.id } }.toSet()

    val coming = ordered.filter { it.date >= today && it.id !in outIds }
    val waiting = outNow.map { it.lead.titleKey }.toSet()
    // Only the first episode to come can say it: later ones follow episodes that are not out yet.
    val upToDate = coming.filter { it.kind == CalendarReleaseKind.EPISODE && !watched.isWatched(it) }
        .groupBy { it.titleKey }
        .filter { (title, releases) -> title !in waiting && watched.isUpToDate(releases.first()) }.values.map { it.first().id }.toSet()
    val days = coming.filter { release ->
        val ahead = if (release.kind == CalendarReleaseKind.EPISODE) EPISODE_DAYS_AHEAD else FILM_DAYS_AHEAD
        release.date <= today.plusDays(ahead)
    }.groupBy { it.date }.map { (date, releases) ->
        CalendarDaySection(date, calendarDayCards(releases, watched).map { card -> card.copy(upToDate = card.releases.any { it.id in upToDate }) })
    }
    val later = coming.filter { it.kind != CalendarReleaseKind.EPISODE && it.date > today.plusDays(FILM_DAYS_AHEAD) &&
        it.date <= today.plusDays(FILM_LATER_DAYS_AHEAD) }
        .groupBy { Triple(it.media.mediaType, it.media.id, it.date) }.values.map { CalendarCard(it, watched = it.all(watched::isWatched)) }
    return CalendarAgenda(outNow, days, later)
}

private fun CalendarWatched.isUpToDate(release: CalendarRelease): Boolean =
    release.previousEpisode?.let { (season, episode) -> hasWatched(release.media.id, season, episode) } == true

// ── Reminders ──────────────────────────────────────────────────────────────

/** A title the user wants to hear about. For a series that is every new episode. */
data class CalendarFollow(val mediaType: MediaType, val id: Int, val title: String)

/** One notification to come. Several episodes on one day are one notification. */
data class CalendarReminder(
    val key: String,
    val mediaType: MediaType,
    val mediaId: Int,
    val title: String,
    val at: Long,
    val kind: CalendarReleaseKind,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val episodeCount: Int = 0,
)

data class CalendarReminders(val follows: List<CalendarFollow> = emptyList(), val scheduled: List<CalendarReminder> = emptyList()) {
    fun isFollowed(media: MediaItem): Boolean = follows.any { it.mediaType == media.mediaType && it.id == media.id }
}

/** The moments to notify about [media], from [now] on. */
fun calendarRemindersFor(media: MediaItem, entries: List<CalendarRelease>, now: Instant, zone: ZoneId): List<CalendarReminder> =
    entries.filter { it.media.mediaType == media.mediaType && it.media.id == media.id }
        .sortedWith(calendarReleaseOrder).groupBy { it.date }.values.mapNotNull { day ->
            val first = day.first()
            val at = first.releaseInstant ?: first.date.atTime(DATE_ONLY_REMINDER_HOUR, 0).atZone(zone).toInstant()
            if (at <= now) null else CalendarReminder(
                key = first.id, mediaType = media.mediaType, mediaId = media.id, title = first.media.title,
                at = at.toEpochMilli(), kind = first.kind, season = first.seasonNumber, episode = first.episodeNumber,
                episodeTitle = first.episodeTitle, episodeCount = if (first.kind == CalendarReleaseKind.EPISODE) day.size else 0,
            )
        }

fun CalendarReminders.toggled(media: MediaItem, entries: List<CalendarRelease>, now: Instant, zone: ZoneId): CalendarReminders {
    val others = scheduled.filterNot { it.mediaType == media.mediaType && it.mediaId == media.id }
    return if (isFollowed(media)) copy(
        follows = follows.filterNot { it.mediaType == media.mediaType && it.id == media.id }, scheduled = others,
    ) else copy(
        follows = follows + CalendarFollow(media.mediaType, media.id, media.title),
        scheduled = (others + calendarRemindersFor(media, entries, now, zone)).sortedBy { it.at },
    )
}

/**
 * Takes over new and moved dates. A title without dates in [entries] keeps what it had: it may
 * have failed to load. Due reminders stay until they were shown.
 */
fun CalendarReminders.refreshed(entries: List<CalendarRelease>, now: Instant, zone: ZoneId): CalendarReminders {
    val next = follows.flatMap { follow ->
        val old = scheduled.filter { it.mediaType == follow.mediaType && it.mediaId == follow.id }
        val media = entries.firstOrNull { it.media.mediaType == follow.mediaType && it.media.id == follow.id }?.media
        val fresh = media?.let { calendarRemindersFor(it, entries, now, zone) }.orEmpty()
        if (fresh.isEmpty()) old else old.filter { it.at <= now.toEpochMilli() } + fresh
    }.distinctBy { it.key }.sortedBy { it.at }
    return if (next == scheduled) this else copy(scheduled = next)
}

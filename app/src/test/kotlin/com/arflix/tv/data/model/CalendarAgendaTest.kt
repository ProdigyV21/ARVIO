package com.arflix.tv.data.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class CalendarAgendaTest {
    private val utc = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 27)
    private val now = Instant.parse("2026-12-27T12:00:00Z")
    private val show = MediaItem(5, "Show", mediaType = MediaType.TV)
    private val film = MediaItem(9, "Film", mediaType = MediaType.MOVIE)

    private fun episode(number: Int, date: LocalDate, at: String? = null, season: Int = 1, media: MediaItem = show) = CalendarRelease(
        "tv:${media.id}:$season:$number", media, date, at?.let(Instant::parse), CalendarReleaseKind.EPISODE, season, number,
        previousEpisode = if (number > 1) season to number - 1 else null)

    private fun release(kind: CalendarReleaseKind, date: LocalDate, media: MediaItem = film) =
        CalendarRelease("movie:${media.id}:$kind:$date", media, date, kind = kind)

    private fun watched(vararg episodes: Int) = CalendarWatched(episodes = episodes.map { "show_tmdb:5:1:$it" }.toSet())
    private fun agenda(vararg entries: CalendarRelease, watched: CalendarWatched = CalendarWatched()) =
        calendarAgenda(entries.toList(), watched, today, now)

    @Test fun `days run on across the end of the month and the year`() {
        val result = agenda(episode(1, today.plusDays(1)), episode(2, today.plusDays(8)))
        assertTrue(result.outNow.isEmpty())
        assertEquals(listOf(LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 4)), result.days.map { it.date })
    }

    @Test fun `out now holds only what can be watched and is not watched`() {
        val result = agenda(
            episode(1, today.minusDays(9)), episode(2, today.minusDays(2)), episode(3, today, "2026-12-27T09:00:00Z"),
            episode(4, today, "2026-12-27T20:00:00Z"),
            release(CalendarReleaseKind.CINEMA, today.minusDays(3)),
            release(CalendarReleaseKind.DIGITAL, today.minusDays(20), film.copy(id = 10)),
            watched = watched(1),
        )
        assertEquals(listOf(listOf(2, 3), listOf(null)), result.outNow.map { card -> card.releases.map { it.episodeNumber } })
        assertTrue(result.outNow.first().upToDate)
        assertEquals(listOf(4), result.days.single().cards.single().releases.map { it.episodeNumber })
        // Episodes 2 and 3 still wait, so nobody is up to date with episode 4.
        assertFalse(result.days.single().cards.single().upToDate)
    }

    @Test fun `up to date counts for the next episode once everything before it is watched`() {
        val entries = arrayOf(episode(2, today.minusDays(6)), episode(3, today.plusDays(1)))
        assertTrue(agenda(*entries, watched = watched(1, 2)).days.single().cards.single().upToDate)
        val later = agenda(*entries, episode(4, today.plusDays(8)), watched = watched(1, 2)).days.map { it.cards.single().upToDate }
        assertEquals(listOf(true, false), later)
        assertFalse(agenda(*entries, watched = watched(1)).days.single().cards.single().upToDate)
    }

    @Test fun `a season drop is one card`() {
        val drop = (1..8).map { episode(it, today.plusDays(3), season = 2) }
        val card = calendarAgenda(drop, CalendarWatched(), today, now).days.single().cards.single()
        assertEquals(8, card.episodeCount)
        assertTrue(card.isWholeSeason && card.isNewSeason && !card.isNewSeries)
    }

    @Test fun `films further away have their own row`() {
        val result = agenda(release(CalendarReleaseKind.CINEMA, today.plusDays(5)), release(CalendarReleaseKind.DIGITAL, today.plusDays(60)))
        assertEquals(CalendarReleaseKind.CINEMA, result.days.single().cards.single().lead.kind)
        assertEquals(today.plusDays(60), result.laterFilms.single().lead.date)
        val keys = result.cards.map { it.key }
        assertEquals("Lists need unique keys", keys.size, keys.toSet().size)
    }

    @Test fun `a reminder follows every coming episode and moves with its date`() {
        val entries = listOf(episode(1, today.minusDays(1)), episode(2, today.plusDays(1), "2026-12-28T02:00:00Z"), episode(3, today.plusDays(8)))
        val on = CalendarReminders().toggled(show, entries, now, utc)
        assertTrue(on.isFollowed(show))
        assertEquals(listOf("2026-12-28T02:00:00Z", "2027-01-04T09:00:00Z"), on.scheduled.map { Instant.ofEpochMilli(it.at).toString() })

        val moved = on.refreshed(listOf(episode(2, today.plusDays(2)), episode(3, today.plusDays(8)), episode(4, today.plusDays(15))), now, utc)
        assertEquals(listOf(2, 3, 4), moved.scheduled.map { it.episode })
        assertEquals("2026-12-29T09:00:00Z", Instant.ofEpochMilli(moved.scheduled.first().at).toString())
        // A title that failed to load keeps its reminders.
        assertEquals(on, on.refreshed(emptyList(), now, utc))
        assertEquals(CalendarReminders(), on.toggled(show, entries, now, utc))
    }

    @Test fun `episodes of one day are one reminder`() {
        val on = CalendarReminders().toggled(show, (1..8).map { episode(it, today.plusDays(3)) }, now, utc)
        assertEquals(8, on.scheduled.single().episodeCount)
    }

    @Test fun `show ids come from episode keys only`() {
        assertEquals(setOf(5, 7), calendarShowIds(setOf("show_tmdb:5:1:1", "show_tmdb:5:1:2", "show_tmdb:7:2:1", "show_trakt:8:1:1", "x")))
    }
}

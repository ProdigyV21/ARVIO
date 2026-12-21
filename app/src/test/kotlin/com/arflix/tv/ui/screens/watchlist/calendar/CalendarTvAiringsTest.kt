package com.arflix.tv.ui.screens.watchlist.calendar

import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.data.model.CalendarReleaseKind
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarTvAiringsTest {
    private fun matches(guide: String, vararg titles: String) =
        calendarProgrammeMatches(guide, calendarShowKeys(titles.toList()))

    @Test
    fun `guide titles of the show match`() {
        assertTrue(matches("The Last of Us", "The Last of Us"))
        assertTrue(matches("Last of Us", "The Last of Us"))
        assertTrue(matches("Last of Us, The", "The Last of Us"))
        assertTrue(matches("THE LAST OF US: Long, Long Time", "The Last of Us"))
        assertTrue(matches("The Last of Us S02E03", "The Last of Us"))
        assertTrue(matches("The Last of Us - Season 2", "The Last of Us"))
        assertTrue(matches("New: The Last of Us", "The Last of Us"))
        assertTrue(matches("Grey's Anatomy", "Grey’s Anatomy"))
        assertTrue(matches("Greys Anatomy (New)", "Grey's Anatomy"))
        assertTrue(matches("Law and Order: SVU", "Law & Order"))
        assertTrue(matches("Pokemon", "Pokémon"))
        assertTrue(matches("S.W.A.T.", "S.W.A.T."))
        assertTrue(matches("SWAT 7", "S.W.A.T."))
        assertTrue(matches("Haus des Geldes", "Money Heist", "La casa de papel", "Haus des Geldes"))
    }

    @Test
    fun `other programmes do not match`() {
        assertFalse(matches("Doctor Who Confidential", "Doctor Who"))
        assertFalse(matches("The Office Christmas Party", "The Office"))
        assertFalse(matches("Lost in Space", "Lost"))
        assertFalse(matches("The Last Kingdom", "The Last of Us"))
        assertFalse(matches("Inside No. 9", "Doctor Who"))
        assertFalse(matches("", "Doctor Who"))
    }

    @Test
    fun `trailing year in the title is ignored`() {
        assertTrue(matches("Dune: Prophecy", "Dune: Prophecy (2024)"))
    }

    @Test
    fun `like patterns use the words and wildcard other letters`() {
        assertEquals(listOf("%last%of%us%"), calendarGuidePatterns(listOf("The Last of Us")))
        assertEquals(listOf("%pok_mon%"), calendarGuidePatterns(listOf("Pokémon")))
        assertEquals(listOf("%swat%"), calendarGuidePatterns(listOf("S.W.A.T.")))
        assertEquals(listOf("%100%"), calendarGuidePatterns(listOf("100%")))
        assertEquals(listOf("%law%order%"), calendarGuidePatterns(listOf("Law & Order", null)))
    }

    @Test
    fun `same episode is found by number or title`() {
        fun program(title: String, description: String? = null) = IptvProgram(title, description, 0, 1)
        assertTrue(calendarIsSameEpisode(program("Show S02E03"), 2, 3, null))
        assertTrue(calendarIsSameEpisode(program("Show", "Season 2 Episode 3. A storm."), 2, 3, null))
        assertTrue(calendarIsSameEpisode(program("Show", "(2x03) A storm."), 2, 3, null))
        assertTrue(calendarIsSameEpisode(program("Show: The Storm"), 2, 3, "The Storm"))
        assertFalse(calendarIsSameEpisode(program("Show S02E13"), 2, 3, null))
        assertFalse(calendarIsSameEpisode(program("Show", "Episode 3"), 2, 3, "Episode 3"))
    }

    @Test
    fun `airings group copies of a channel and put this episode first`() {
        val zone: ZoneId = ZoneOffset.UTC
        val day = LocalDate.of(2026, 12, 23)
        val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val hour = 60 * 60_000L
        val release = CalendarRelease(
            id = "tv:1:2:3", media = MediaItem(1, "The Show", mediaType = MediaType.TV), date = day,
            kind = CalendarReleaseKind.EPISODE, seasonNumber = 2, episodeNumber = 3,
        )
        val one = IptvChannel("one", "One HD", "u", "General")
        val oneSd = IptvChannel("one-sd", "One SD", "u", "General")
        val two = IptvChannel("two", "Two", "u", "General")
        val adult = IptvChannel("x", "X", "u", "XXX Adult")
        val repeat = IptvProgram("The Show", null, dayStart - 20 * hour, dayStart - 19 * hour)
        val premiere = IptvProgram("The Show", "S02E03", dayStart + 21 * hour, dayStart + 22 * hour)
        val tomorrow = IptvProgram("The Show", null, dayStart + 30 * hour, dayStart + 31 * hour)
        val other = IptvProgram("The Show After Show", null, dayStart + 22 * hour, dayStart + 23 * hour)
        val rows = listOf(two to tomorrow, one to repeat, one to premiere, oneSd to premiere, two to other, adult to premiere)
        val airings = calendarTvAirings(release, rows, now = dayStart - 21 * hour, zone = zone)
        assertEquals(3, airings.size)
        assertEquals(listOf("one", "one-sd"), airings[0].channelIds)
        assertTrue(airings[0].sameEpisode)
        assertEquals(tomorrow, airings[2].program)
        assertEquals(repeat, airings[1].program)
        // Ended showings are dropped.
        assertTrue(calendarTvAirings(release, rows, now = dayStart, zone = zone).none { it.program == repeat })
    }

    @Test
    fun `only upcoming episodes are looked up`() {
        val today = LocalDate.of(2026, 12, 21)
        fun release(kind: CalendarReleaseKind, type: MediaType, date: LocalDate) =
            CalendarRelease("x", MediaItem(1, "T", mediaType = type), date, kind = kind)
        assertTrue(release(CalendarReleaseKind.EPISODE, MediaType.TV, today).canAirOnTv(today))
        assertTrue(release(CalendarReleaseKind.EPISODE, MediaType.TV, today.plusDays(14)).canAirOnTv(today))
        assertFalse(release(CalendarReleaseKind.EPISODE, MediaType.TV, today.plusDays(15)).canAirOnTv(today))
        assertFalse(release(CalendarReleaseKind.EPISODE, MediaType.TV, today.minusDays(1)).canAirOnTv(today))
        assertFalse(release(CalendarReleaseKind.CINEMA, MediaType.MOVIE, today).canAirOnTv(today))
    }
}

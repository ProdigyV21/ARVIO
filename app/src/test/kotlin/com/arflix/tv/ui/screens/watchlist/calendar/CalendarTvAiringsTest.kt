package com.arflix.tv.ui.screens.watchlist.calendar

import com.arflix.tv.data.model.CalendarRelease
import com.arflix.tv.data.model.CalendarReleaseKind
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.ui.screens.tv.live.programmeReminderId
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarTvAiringsTest {
    private val zone: ZoneId = ZoneOffset.UTC
    private val day = LocalDate.of(2026, 12, 23)
    private val dayStart = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private val hour = 60 * 60_000L
    private val release = CalendarRelease(
        id = "tv:1:2:3", media = MediaItem(1, "The Show", mediaType = MediaType.TV), date = day,
        kind = CalendarReleaseKind.EPISODE, seasonNumber = 2, episodeNumber = 3, episodeTitle = "The Long Storm",
    )
    private fun channel(id: String) = IptvChannel(id, id, "u", "General")
    private fun program(startHour: Int, title: String = "The Show", description: String? = null) =
        IptvProgram(title, description, dayStart + startHour * hour, dayStart + (startHour + 1) * hour)

    private fun match(guide: String, vararg titles: String) = calendarProgrammeMatch(guide, calendarShowKeys(titles.toList()))

    @Test
    fun `guide titles of the show match`() {
        for ((guide, title) in listOf(
            "The Last of Us" to "The Last of Us", "Last of Us" to "The Last of Us", "Last of Us, The" to "The Last of Us",
            "The Last of Us S02E03" to "The Last of Us", "The Last of Us - Season 2" to "The Last of Us",
            "New: The Last of Us" to "The Last of Us", "Grey's Anatomy" to "Grey’s Anatomy",
            "Greys Anatomy (New)" to "Grey's Anatomy", "Law and Order" to "Law & Order", "Pokemon" to "Pokémon",
            "S.W.A.T." to "S.W.A.T.", "SWAT 7" to "S.W.A.T.", "Doctor Who (2005)" to "Doctor Who",
        )) assertEquals(guide, GuideTitleMatch.SHOW, match(guide, title))
        assertEquals(GuideTitleMatch.SHOW, match("Haus des Geldes", "Money Heist", "Haus des Geldes"))
    }

    @Test
    fun `a subtitle can be a spin-off and needs other proof`() {
        assertEquals(GuideTitleMatch.SUBTITLE, match("THE LAST OF US: Long, Long Time", "The Last of Us"))
        assertEquals(GuideTitleMatch.SUBTITLE, match("CSI: Miami", "CSI"))
        assertEquals(GuideTitleMatch.SUBTITLE, match("9-1-1: Lone Star", "9-1-1"))
    }

    @Test
    fun `other programmes do not match`() {
        for ((guide, title) in listOf(
            "Doctor Who Confidential" to "Doctor Who", "The Office Christmas Party" to "The Office",
            "Lost in Space" to "Lost", "The Last Kingdom" to "The Last of Us", "" to "Doctor Who",
        )) assertEquals(guide, GuideTitleMatch.NONE, match(guide, title))
    }

    @Test
    fun `trailing year in the title is ignored`() {
        assertEquals(GuideTitleMatch.SHOW, match("Dune: Prophecy", "Dune: Prophecy (2024)"))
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
    fun `the guide text can name this episode, another one or none`() {
        fun names(title: String, description: String? = null) = calendarNamesEpisode(release, program(20, title, description))
        assertEquals(true, names("The Show S02E03"))
        assertEquals(true, names("The Show", "Season 2 Episode 3. A storm."))
        assertEquals(true, names("The Show", "(2x03) A storm."))
        assertEquals(true, names("The Show: The Long Storm"))
        assertEquals(true, names("The Show", "The Long Storm. Ann leaves."))
        assertEquals(false, names("The Show S02E13"))
        assertEquals(false, names("The Show", "S1 Ep3"))
        assertNull(names("The Show", "Ann leaves."))
    }

    @Test
    fun `a short episode title in a description proves nothing`() {
        val home = release.copy(episodeTitle = "Home")
        assertNull(calendarNamesEpisode(home, program(20, description = "Ann stays home.")))
        assertEquals(true, calendarNamesEpisode(home, program(20, description = "Home. Ann stays.")))
        assertNull(calendarNamesEpisode(release.copy(episodeTitle = "The Show"), program(20)))
        assertNull(calendarNamesEpisode(release.copy(episodeTitle = "Episode 3"), program(20, description = "Episode 3")))
    }

    @Test
    fun `reruns and other episodes are not shown as this release`() {
        val rows = listOf(
            program(-4), // the evening before
            program(20, description = "S02E02"), // names another episode
            program(20, "The Show: Miami"), // spin-off
            program(44), // the next day's episode
        ).mapIndexed { index, program -> channel("c$index") to program }
        assertTrue(calendarTvAirings(release, rows, now = dayStart - 10 * hour, zone = zone).isEmpty())
    }

    @Test
    fun `copies of a channel are one showing and named repeats are kept`() {
        val premiere = program(21)
        val repeat = program(70, description = "S02E03")
        val rows = listOf(channel("one") to premiere, channel("one-sd") to premiere, channel("two") to repeat)
        val airings = calendarTvAirings(release, rows, now = dayStart, zone = zone)
        assertEquals(listOf(repeat, premiere), airings.map { it.program })
        assertEquals(listOf(true, false), airings.map { it.sameEpisode })
        assertEquals(listOf("one", "one-sd"), airings[1].channelIds)
        assertEquals(listOf(repeat), calendarTvAirings(release, rows, now = dayStart + 23 * hour, zone = zone).map { it.program })
    }

    @Test
    fun `a known air time narrows the window`() {
        val timed = release.copy(releaseInstant = Instant.ofEpochMilli(dayStart + 20 * hour))
        assertTrue(timed.airsAround(dayStart + 20 * hour, zone))
        assertTrue(timed.airsAround(dayStart + 39 * hour, zone))
        assertFalse(timed.airsAround(dayStart + 44 * hour, zone))
        assertFalse(timed.airsAround(dayStart + 2 * hour, zone))
        // Date only: the day itself and the night after.
        assertTrue(release.airsAround(dayStart + 27 * hour, zone))
        assertFalse(release.airsAround(dayStart + 31 * hour, zone))
    }

    @Test
    fun `a reminder set on another copy of the channel counts`() {
        val airing = CalendarTvAiring(listOf("one", "one-sd"), "One", program(20), sameEpisode = false)
        assertTrue(airing.isReminded(setOf(programmeReminderId("one-sd", airing.program))))
        assertFalse(airing.isReminded(setOf(programmeReminderId("two", airing.program))))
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

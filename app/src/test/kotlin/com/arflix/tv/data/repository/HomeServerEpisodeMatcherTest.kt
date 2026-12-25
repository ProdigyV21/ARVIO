package com.arflix.tv.data.repository

import com.arflix.tv.data.model.Episode
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeServerEpisodeMatcherTest {
    private fun tmdb(season: Int, episode: Int, date: String = "", name: String = "Episode $episode", id: Int = 0) =
        Episode(id = id, episodeNumber = episode, seasonNumber = season, name = name, airDate = date)

    private fun server(id: String, season: Int?, episode: Int?, date: String = "", title: String = "Episode $episode", tmdbId: Int? = null) =
        ServerEpisode(id, season, episode, date, title, tmdbId)

    private fun weekdays(from: String, count: Int): List<String> = generateSequence(LocalDate.parse(from)) { it.plusDays(1) }
        .filter { it.dayOfWeek.value <= 5 }.take(count).map { it.toString() }.toList()

    private fun HomeServerEpisodeMatcher.Assignment.idFor(season: Int, episode: Int) =
        matched[season to episode].orEmpty().map { it.itemId }

    @Test fun `only a show with an episode on most days counts as daily`() {
        assertTrue(HomeServerEpisodeMatcher.airsDaily(weekdays("2024-01-01", 40)))
        assertFalse(HomeServerEpisodeMatcher.airsDaily(List(20) { LocalDate.parse("2024-01-01").plusWeeks(it.toLong()).toString() }))
        assertFalse(HomeServerEpisodeMatcher.airsDaily(List(20) { "2024-01-01" }))
        assertFalse(HomeServerEpisodeMatcher.airsDaily(listOf("", "2024-13-40")))
    }

    @Test fun `a soap numbered by year on the server is paired by air date`() {
        val days = weekdays("2024-01-01", 60)
        val listed = days.mapIndexed { i, day -> tmdb(33, i + 100, day) }
        val files = days.mapIndexed { i, day -> server("p$i", 2024, i + 1, day) }
        val result = HomeServerEpisodeMatcher.assign(listed, files)
        assertEquals(listOf("p0"), result.idFor(33, 100))
        assertEquals(listOf("p59"), result.idFor(33, 159))
        assertTrue(result.unmatched.isEmpty())
    }

    @Test fun `the same number on another day is another episode of a daily show`() {
        val days = weekdays("2024-01-01", 60)
        val listed = days.mapIndexed { i, day -> tmdb(1, i + 1, day) }
        // The server started counting ten episodes later.
        val files = days.drop(10).mapIndexed { i, day -> server("p${i + 10}", 1, i + 1, day) }
        val result = HomeServerEpisodeMatcher.assign(listed, files)
        assertEquals(listOf("p10"), result.idFor(1, 11))
        assertEquals(emptyList<String>(), result.idFor(1, 1))
    }

    @Test fun `files named by air date have no number and still match`() {
        val days = weekdays("2024-01-15", 20)
        val listed = days.mapIndexed { i, day -> tmdb(1, i + 1, day) }
        val files = listOf(server("a", null, null, days[0], "Episode 01-15"), server("b", 2024, null, days[1], "Episode 01-16"))
        val result = HomeServerEpisodeMatcher.assign(listed, files)
        assertEquals(listOf("a"), result.idFor(1, 1))
        assertEquals(listOf("b"), result.idFor(1, 2))
    }

    @Test fun `a running episode number in the title matches without air dates`() {
        val days = weekdays("2024-01-01", 30)
        val listed = days.mapIndexed { i, day -> tmdb(33, i + 1, day, "Folge ${7900 + i}") }
        val result = HomeServerEpisodeMatcher.assign(listed, listOf(server("x", 34, 5, title = "Episode 7903")))
        assertEquals(listOf("x"), result.idFor(33, 4))
    }

    @Test fun `a title that only repeats the number proves nothing`() {
        val days = weekdays("2024-01-01", 30)
        val listed = days.mapIndexed { i, day -> tmdb(1, i + 1, day) }
        val result = HomeServerEpisodeMatcher.assign(listed, listOf(server("x", 7, 5, "2019-05-06")))
        assertTrue(result.matched.isEmpty())
        assertEquals("x", result.unmatched.single().itemId)
    }

    @Test fun `two episodes on one day keep their order`() {
        val days = weekdays("2024-01-01", 20)
        val listed = days.mapIndexed { i, day -> tmdb(1, i + 1, day) } + tmdb(1, 21, days.last())
        val files = listOf(server("late", 9, 502, days.last()), server("early", 9, 501, days.last()))
        val result = HomeServerEpisodeMatcher.assign(listed, files)
        assertEquals(listOf("early"), result.idFor(1, 20))
        assertEquals(listOf("late"), result.idFor(1, 21))
    }

    @Test fun `a weekly show keeps going by number when the dates are a week apart`() {
        val listed = List(12) { tmdb(1, it + 1, LocalDate.parse("2024-01-01").plusWeeks(it.toLong()).toString()) }
        val files = List(12) { server("p${it + 1}", 1, it + 1, LocalDate.parse("2024-01-08").plusWeeks(it.toLong()).toString()) }
        val result = HomeServerEpisodeMatcher.assign(listed, files)
        assertEquals((1..12).map { listOf("p$it") }, (1..12).map { result.idFor(1, it) })
        assertTrue(HomeServerEpisodeMatcher.place(listed, files).isEmpty())
    }

    @Test fun `a season released in one day never plays a neighbour for a missing episode`() {
        val listed = List(9) { tmdb(1, it + 1, "2024-03-01") }
        val files = List(8) { server("p${it + 1}", 1, it + 1, "2024-03-01") }
        assertEquals(emptyList<String>(), HomeServerEpisodeMatcher.assign(listed, files).idFor(1, 9))
    }

    @Test fun `two versions of an episode are both offered`() {
        val listed = listOf(tmdb(1, 1, "2024-01-01"))
        val result = HomeServerEpisodeMatcher.assign(listed, listOf(server("hd", 1, 1), server("uhd", 1, 1)))
        assertEquals(listOf("hd", "uhd"), result.idFor(1, 1))
    }

    @Test fun `the id on the server beats number and date`() {
        val days = weekdays("2024-01-01", 20)
        val listed = days.mapIndexed { i, day -> tmdb(1, i + 1, day, id = 500 + i) }
        val result = HomeServerEpisodeMatcher.assign(listed, listOf(server("x", 1, 3, days[2], tmdbId = 507)))
        assertEquals(listOf("x"), result.idFor(1, 8))
    }

    @Test fun `episodes TMDB lacks keep a free number and extend the seasons`() {
        val listed = List(3) { tmdb(1, it + 1) } + List(2) { tmdb(2, it + 1) }
        val files = List(5) { server("a${it + 1}", 1, it + 1) } + server("b", 3, 1) + server("special", 0, 4)
        val placed = HomeServerEpisodeMatcher.place(listed, files)
        assertEquals(
            listOf(Triple(1, 4, "a4"), Triple(1, 5, "a5"), Triple(3, 1, "b")),
            placed.map { Triple(it.season, it.episode, it.source.itemId) }
        )
    }

    @Test fun `a year season joins the TMDB season it aired in, after every number in use`() {
        val first = weekdays("2023-01-02", 30)
        val second = weekdays("2024-01-01", 30)
        val listed = first.mapIndexed { i, day -> tmdb(1, i + 1, day) } + second.mapIndexed { i, day -> tmdb(2, i + 1, day) }
        val files = second.mapIndexed { i, day -> server("p$i", 2024, i + 1, day) } +
            server("new2", 2024, 32, "2024-02-13") + server("new1", 2024, 31, "2024-02-12") +
            server("old", null, null, "2023-02-13", "Episode 02-13")
        val placed = HomeServerEpisodeMatcher.place(listed, files)
        assertEquals(
            listOf(Triple(1, 31, "old"), Triple(2, 31, "new1"), Triple(2, 32, "new2")),
            placed.map { Triple(it.season, it.episode, it.source.itemId) }
        )
    }

    @Test fun `a daily show with thousands of episodes is compared quickly`() {
        val days = weekdays("1992-05-11", 8000)
        val listed = days.mapIndexed { i, day -> tmdb(i / 250 + 1, i % 250 + 1, day) }
        val files = days.mapIndexed { i, day -> server("p$i", day.take(4).toInt(), i % 260 + 1, day) }
        val start = System.nanoTime()
        assertTrue(HomeServerEpisodeMatcher.place(listed, files.distinctBy { it.season to it.episode }).isEmpty())
        assertTrue((System.nanoTime() - start) / 1_000_000 < 5_000)
    }

    @Test fun `titles compare without their language's word for episode`() {
        assertEquals(HomeServerEpisodeMatcher.titleKey("Folge 7890"), HomeServerEpisodeMatcher.titleKey("Episode 7890"))
        assertNull(HomeServerEpisodeMatcher.titleKey("Episode 01-15"))
        assertNull(HomeServerEpisodeMatcher.titleKey(" "))
    }
}

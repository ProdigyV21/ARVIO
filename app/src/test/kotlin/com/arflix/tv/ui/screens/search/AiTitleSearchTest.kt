package com.arflix.tv.ui.screens.search

import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiTitleSearchTest {

    @Test
    fun `reads a bare JSON reply`() {
        val parsed = parseAiTitleSuggestions(
            """{"summary":"Werewolf movies","results":[
                {"title":"An American Werewolf in London","year":1981,"type":"movie"},
                {"title":"Teen Wolf","year":2011,"type":"tv"}]}"""
        )
        assertEquals("Werewolf movies", parsed.summary)
        assertEquals(
            listOf(
                AiTitleSuggestion("An American Werewolf in London", 1981, MediaType.MOVIE),
                AiTitleSuggestion("Teen Wolf", 2011, MediaType.TV)
            ),
            parsed.titles
        )
    }

    @Test
    fun `reads a fenced reply with text around it and loose fields`() {
        val parsed = parseAiTitleSuggestions(
            "Here you go:\n```json\n{\"summary\":\"\",\"results\":[" +
                "{\"title\":\"Example Film\",\"year\":\"1960-05-01\",\"type\":\"Film\"}," +
                "{\"title\":\"  \",\"year\":1960}," +
                "{\"title\":\"Example Show\",\"type\":\"series\"}]}\n```"
        )
        assertEquals("", parsed.summary)
        assertEquals(
            listOf(
                AiTitleSuggestion("Example Film", 1960, MediaType.MOVIE),
                AiTitleSuggestion("Example Show", null, MediaType.TV)
            ),
            parsed.titles
        )
    }

    @Test
    fun `a reply without titles is an answer that found nothing`() {
        assertEquals(emptyList<AiTitleSuggestion>(), parseAiTitleSuggestions("Sorry, I can't help with that.").titles)
        assertEquals(emptyList<AiTitleSuggestion>(), parseAiTitleSuggestions("""{"summary":"x"""").titles)
        val empty = parseAiTitleSuggestions("""{"summary":"Nothing matches","results":[]}""")
        assertEquals("Nothing matches", empty.summary)
        assertEquals(emptyList<AiTitleSuggestion>(), empty.titles)
    }

    @Test
    fun `keeps at most the title limit and drops repeats`() {
        val items = (1..30).joinToString(",") { """{"title":"Film $it","year":2000,"type":"movie"}""" }
        val parsed = parseAiTitleSuggestions("""{"results":[{"title":"Film 1","year":2000,"type":"movie"},$items]}""")
        assertEquals(AI_SEARCH_MAX_TITLES, parsed.titles.size)
        assertEquals("Film 1", parsed.titles[0].title)
        assertEquals("Film 2", parsed.titles[1].title)
    }

    @Test
    fun `match needs the same type and a year within one`() {
        val remake = item(1, MediaType.MOVIE, "2010")
        val original = item(2, MediaType.MOVIE, "1941")
        val show = item(3, MediaType.TV, "1942")
        val candidates = listOf(remake, show, original)

        assertEquals(original, pickAiMatch(AiTitleSuggestion("The Wolf", 1941, MediaType.MOVIE), candidates))
        assertEquals(original, pickAiMatch(AiTitleSuggestion("The Wolf", 1942, MediaType.MOVIE), candidates))
        assertEquals(show, pickAiMatch(AiTitleSuggestion("The Wolf", 1942, MediaType.TV), candidates))
        assertNull(pickAiMatch(AiTitleSuggestion("The Wolf", 1975, MediaType.MOVIE), candidates))
    }

    @Test
    fun `match without a year or type takes the first fitting result`() {
        val movie = item(1, MediaType.MOVIE, "2010")
        val show = item(2, MediaType.TV, "2012")
        assertEquals(show, pickAiMatch(AiTitleSuggestion("X", null, MediaType.TV), listOf(movie, show)))
        assertEquals(movie, pickAiMatch(AiTitleSuggestion("X", null, null), listOf(movie, show)))
        assertNull(pickAiMatch(AiTitleSuggestion("X", null, MediaType.TV), listOf(movie)))
        assertNull(pickAiMatch(AiTitleSuggestion("X", 2010, null), emptyList()))
    }

    private fun item(id: Int, type: MediaType, year: String) =
        MediaItem(id = id, title = "Title $id", mediaType = type, year = year)
}

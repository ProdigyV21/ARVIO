package com.arflix.tv.data.assistant

import com.arflix.tv.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** org.json is part of the Android framework, so this runs under Robolectric. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class AssistantHistoryTest {
    private fun title(id: Int, state: AssistantTitle.State, type: MediaType = MediaType.TV, name: String = "Title $id") =
        AssistantTitle(id, type, name, 2020, state)

    @Test
    fun aTitleIsSentOnceWithItsMostTellingState() {
        val picked = pickAssistantTitles(
            watching = listOf(title(1, AssistantTitle.State.WATCHING)),
            watched = listOf(title(1, AssistantTitle.State.WATCHED), title(2, AssistantTitle.State.WATCHED), title(3, AssistantTitle.State.WATCHED, name = "")),
            saved = listOf(title(2, AssistantTitle.State.WATCHLIST), title(2, AssistantTitle.State.WATCHLIST, MediaType.MOVIE)),
        )
        assertEquals(
            listOf(AssistantTitle.State.WATCHING, AssistantTitle.State.WATCHED, AssistantTitle.State.WATCHLIST),
            picked.map { it.state },
        )
    }

    @Test
    fun everyKindKeepsRoomWithinTheServersLimit() {
        val many = pickAssistantTitles(
            (1..100).map { title(it, AssistantTitle.State.WATCHING) },
            (1..500).map { title(it, AssistantTitle.State.WATCHED) },
            (1..900).map { title(it, AssistantTitle.State.WATCHLIST) },
        )
        assertEquals(mapOf(AssistantTitle.State.WATCHING to 30, AssistantTitle.State.WATCHED to 80, AssistantTitle.State.WATCHLIST to 40), many.groupingBy { it.state }.eachCount())
    }

    @Test
    fun theServerHearsNamesAndPlaceButNoIds() {
        val row = assistantTitlesJson(listOf(title(1399, AssistantTitle.State.WATCHING).copy(title = "Game of Thrones", season = 2, episode = 3, next = true))).getJSONObject(0)
        assertEquals("w1", row.getString("ref"))
        assertEquals("tv", row.getString("media"))
        assertEquals("watching", row.getString("state"))
        assertEquals(3, row.getInt("episode"))
        assertTrue(row.getBoolean("next"))
        assertEquals("Game of Thrones", row.getString("title"))
        assertTrue("1399" !in row.toString())
    }
}

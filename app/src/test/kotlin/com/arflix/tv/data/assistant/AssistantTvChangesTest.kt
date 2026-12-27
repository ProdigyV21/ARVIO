package com.arflix.tv.data.assistant

import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.IptvGuideFixes
import com.arflix.tv.data.repository.IptvTvArrangement
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class AssistantTvChangesTest {
    private val context = AssistantTvContext(
        playlists = listOf(AssistantTvContext.Playlist("p1", "list_1", "Home"), AssistantTvContext.Playlist("p2", "list_2", "Other")),
        groups = listOf(
            AssistantTvContext.Group("g1", "list_1", "News", "News", 10),
            AssistantTvContext.Group("g2", "list_1", "Sport", "Sport", 20),
            AssistantTvContext.Group("g3", "list_1", "Kids", "Kids", 5),
            AssistantTvContext.Group("g4", "list_2", "News", "News", 8),
        ),
        channels = listOf(
            AssistantTvContext.Channel("h1", "list_1:a", "One", "list_1|News", true),
            AssistantTvContext.Channel("h2", "list_1:b", "Two", "list_1|News", false),
        ),
    )

    private fun apply(before: IptvTvArrangement, vararg changes: AssistantChange) = applyAssistantTvChanges(before, changes.toList(), context)

    @Test
    fun hidesAndShowsCategories() {
        val after = apply(IptvTvArrangement(hiddenGroups = listOf("list_1|News")), AssistantChange("group_hide", listOf("g2")), AssistantChange("group_show", listOf("g1")))
        assertEquals(listOf("list_1|Sport"), after.hiddenGroups)
    }

    @Test
    fun showOnlyHidesTheRestOfThatPlaylist() {
        val after = apply(IptvTvArrangement(hiddenGroups = listOf("list_1|Sport")), AssistantChange("group_show_only", listOf("g2")))
        assertEquals(setOf("list_1|News", "list_1|Kids"), after.hiddenGroups.toSet())
    }

    @Test
    fun ordersCategoriesAndKeepsTheOthersBehindThem() {
        val after = apply(IptvTvArrangement(groupOrder = listOf("list_2|News")), AssistantChange("group_order", listOf("g3")))
        assertEquals(listOf("list_2|News", "list_1|Kids", "list_1|News", "list_1|Sport"), after.groupOrder)
    }

    @Test
    fun changesFavoritesOrderAndGuide() {
        val before = IptvTvArrangement(favoriteChannels = listOf("list_1:a"), favoriteGroups = listOf("Kids"))
        val after = apply(
            before,
            AssistantChange("channel_favorite", listOf("h2")),
            AssistantChange("group_unfavorite", listOf("g3")),
            AssistantChange("channel_order", listOf("h2")),
            AssistantChange("guide_use", listOf("h2"), source = "h1"),
            AssistantChange("guide_none", listOf("h1")),
            AssistantChange("guide_offset", listOf("p1"), minutes = 60),
        )
        assertEquals(listOf("list_1:b", "list_1:a"), after.favoriteChannels)
        assertEquals(emptyList<String>(), after.favoriteGroups)
        assertEquals(mapOf("list_1|News" to listOf("list_1:b")), after.channelOrder)
        assertEquals(mapOf("list_1:b" to "list_1:a", "list_1:a" to IptvGuideFixes.GUIDE_SOURCE_NONE), after.guideSources)
        assertEquals(mapOf("list_1" to 60), after.guideOffsets)
    }

    @Test
    fun unknownReferencesAndTypesDoNothing() {
        val before = IptvTvArrangement(hiddenGroups = listOf("list_1|News"))
        assertEquals(before, apply(before, AssistantChange("group_show_only", listOf("g99")), AssistantChange("delete_everything", listOf("g1"))))
    }

    @Test
    fun readsTheServersAnswer() {
        val catalog = ArvioAssistant.catalogOf(
            JSONObject("""{"title":"Romance","sourceRef":"tmdb:titles:t1","count":1,"live":false,"preview":[{"id":7,"type":"tv","title":"A","year":2011,"poster":"/a.jpg","rating":"8.1","why":"Short"}],"notFound":["B"]}""")
        )
        assertEquals("Romance", catalog.title)
        assertEquals(AssistantCatalog.Title(7, MediaType.TV, "A", 2011, "/a.jpg", "8.1", "Short"), catalog.preview.single())
        assertEquals(listOf("B"), catalog.notFound)
        assertFalse(catalog.live)
        val change = ArvioAssistant.changeOf(JSONObject("""{"type":"catalog_move","targets":["c2"],"position":1}"""))
        assertEquals(AssistantChange("catalog_move", listOf("c2"), position = 1), change)
        assertTrue(change.isCatalogChange)
    }
}

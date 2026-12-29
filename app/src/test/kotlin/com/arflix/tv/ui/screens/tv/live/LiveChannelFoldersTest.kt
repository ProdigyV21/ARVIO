package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.PlaylistGroupKey
import com.arflix.tv.data.repository.IptvChannelEdits
import com.arflix.tv.data.repository.IptvChannelFolder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveChannelFoldersTest {
    private fun channel(id: String, group: String = "General") =
        IptvChannel(id, "NL| Channel $id HD", "https://example.invalid/$id", group).enrichForFastStartup(1)

    private val empty = LiveSection("x", "X", emptyList())
    private val tree = LiveCategoryTree(
        top = listOf(
            LiveCategory("fav", "Favorites", 9, CategoryIcon.Favorite),
            LiveCategory("recent", "Recently Watched", 9, CategoryIcon.Recent),
            LiveCategory("all", "All Channels", 50, CategoryIcon.All),
        ),
        global = empty, countries = empty, adult = empty,
    )

    @After fun forget() = IptvChannelEdits.show(emptyMap(), emptyList())

    @Test fun aFolderShowsItsChannelsInItsOwnOrderFromAnyGroupButNotALockedOne() {
        val channels = listOf(channel("a"), channel("b"), channel("hidden", "Hidden"), channel("locked", "Locked"))
        val rows = quickGuideChannels(
            channels, favorites = listOf("hidden"), recents = emptyList(),
            hidden = setOf(PlaylistGroupKey.build(channelPlaylistId("hidden"), "Hidden")),
            restricted = setOf(PlaylistGroupKey.build(channelPlaylistId("locked"), "Locked")),
            collapseVariants = true,
            folders = listOf(IptvChannelFolder("f1", "Mine", listOf("hidden", "b", "gone", "locked", "a")), IptvChannelFolder("f2", "Empty")),
        )
        assertEquals(listOf("hidden", "b", "a"), rows.getValue("folder:f1").map { it.id })
        assertEquals(emptyList<String>(), rows.getValue("folder:f2").map { it.id })
        assertEquals(emptyList<String>(), rows.getValue("fav").map { it.id })
    }

    @Test fun aFolderNumbersItsChannelsInItsOwnOrderUnlessTheListsNumbersAreKept() {
        val channels = listOf("a", "b", "c").mapIndexed { index, id -> channel(id).copy(number = 100 + index) }
        val rows = quickGuideChannels(
            channels = channels, favorites = listOf("b"), recents = emptyList(), hidden = emptySet(), restricted = emptySet(),
            collapseVariants = false,
            folders = listOf(IptvChannelFolder("f1", "Mine", listOf("c", "gone", "a")),
                IptvChannelFolder("f2", "Lists", listOf("c", "a"), listNumbers = true)),
        )
        val mine = rows.getValue("folder:f1")
        assertEquals(listOf("c" to 1, "a" to 2), mine.map { it.id to it.number })
        assertEquals(listOf(102, 100), rows.getValue("folder:f2").map { it.number })
        assertEquals(listOf(101), rows.getValue("fav").map { it.number })
        // The player shows the folder's number only while that folder is open.
        assertEquals(1, channels[2].numberedAsIn("folder:f1", mine).number)
        assertEquals(102, channels[2].numberedAsIn("all", mine).number)
        assertEquals(101, channels[1].numberedAsIn("folder:f1", mine).number)
    }

    @Test fun aTypedNumberMeansTheOpenFolderFirstAndWaitsWhileALongerOneIsPossible() {
        val all = (1..230).map { channel("n$it").copy(number = it) }
        val mine = (1..12).map { channel("f$it").copy(number = it) }
        fun tuned(typed: String, category: String, done: Boolean) =
            channelForTypedNumber(typed, channelsForTypedNumber(typed, category, mine, all), done)?.id
        assertEquals("f3", tuned("3", "folder:f1", done = false))
        assertNull(tuned("1", "folder:f1", done = false))
        assertEquals("f1", tuned("1", "folder:f1", done = true))
        assertEquals("f12", tuned("12", "folder:f1", done = false))
        assertEquals("n110", tuned("110", "folder:f1", done = false))
        assertNull(tuned("12", "all", done = false))
        assertEquals("n12", tuned("12", "all", done = true))
        assertNull(tuned("999", "all", done = true))
        assertNull(tuned("", "all", done = true))
    }

    @Test fun theMenuListsFoldersUnderRecentlyWatchedWithWhatTheyCanShow() {
        val folders = listOf(IptvChannelFolder("f1", "Mine", listOf("a", "gone")), IptvChannelFolder("f2", "Kids", listOf("b")))
        val menu = tree.withChannelLists(mapOf("fav" to listOf(channel("a")), "folder:f1" to listOf(channel("a"))), folders)
        assertEquals(listOf("fav", "recent", "folder:f1", "folder:f2", "all"), menu.top.map { it.id })
        assertEquals(listOf(1, 9, 1, 1, 50), menu.top.map { it.count })
        assertEquals(tree.top.map { it.id }, tree.withChannelLists(emptyMap(), emptyList()).top.map { it.id })
    }

    @Test fun aFolderIsFoundUntilItIsDeleted() {
        IptvChannelEdits.show(emptyMap(), listOf(IptvChannelFolder("f1", "Mine", listOf("a"))))
        assertEquals("Mine", tree.byId("folder:f1")?.label)
        assertTrue(isChannelListCategory("folder:f1"))
        IptvChannelEdits.show(emptyMap(), emptyList())
        assertNull(tree.byId("folder:f1"))
    }

    @Test fun anOwnNameIsShownAsTypedAndThePlaylistsNameStaysForMatching() {
        val channel = channel("a")
        assertEquals("Channel a", guideName(channel).text)
        IptvChannelEdits.show(mapOf("a" to "UK| Mine HD"), emptyList())
        assertEquals("UK| Mine HD", channel.name)
        assertEquals("UK| Mine HD", guideName(channel).text)
        assertNull(guideName(channel).tag)
        assertEquals("NL| Channel a HD", channel.source.name)
    }
}

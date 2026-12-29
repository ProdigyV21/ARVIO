package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class IptvChannelEditsTest {
    private val start = IptvTvArrangement(
        channelFolders = listOf(
            IptvChannelFolder("f1", "Evening", listOf("a", "gone", "b", "c")),
            IptvChannelFolder("f2", "Kids"),
        ),
    )

    private fun IptvTvArrangement.channels(id: String) = channelFolders.first { it.id == id }.channels

    @Test fun aChannelGetsItsOwnNameAndABlankOneBringsThePlaylistsBack() {
        val named = start.withChannelName("a", "  My   channel ")
        assertEquals(mapOf("a" to "My channel"), named.channelNames)
        assertEquals(emptyMap<String, String>(), named.withChannelName("a", " ").channelNames)
    }

    @Test fun oneChannelCanBeInSeveralFoldersAndIsAddedOnce() {
        val both = start.withChannelInFolder("f2", "a", inside = true).withChannelInFolder("f2", "a", inside = true)
        assertEquals(listOf("a"), both.channels("f2"))
        assertEquals(listOf("a", "gone", "b", "c"), both.channels("f1"))
        assertEquals(listOf("gone", "b", "c"), both.withChannelInFolder("f1", "a", inside = false).channels("f1"))
    }

    @Test fun oneMoveIsOneRowOnScreenAlsoPastAChannelThatIsNoLongerThere() {
        val shown = setOf("a", "b", "c")
        assertEquals(listOf("gone", "b", "a", "c"), start.withChannelMoved("f1", "a", down = true, shown = shown).channels("f1"))
        assertEquals(listOf("b", "a", "gone", "c"), start.withChannelMoved("f1", "b", down = false, shown = shown).channels("f1"))
        assertEquals(start, start.withChannelMoved("f1", "a", down = false, shown = shown))
        assertEquals(start, start.withChannelMoved("f1", "c", down = true, shown = shown))
    }

    @Test fun foldersCanBeMadeRenamedMovedAndDeleted() {
        val made = start.withNewFolder("f3", " News ", "a")
        assertEquals(IptvChannelFolder("f3", "News", listOf("a")), made.channelFolders.last())
        assertEquals(start, start.withNewFolder("f3", "  ", "a"))
        assertEquals("Late", made.withFolderName("f3", "Late").channelFolders.last().name)
        assertEquals(listOf("f1", "f3", "f2"), made.withFolderMoved("f3", down = false).channelFolders.map { it.id })
        assertEquals(made, made.withFolderMoved("f3", down = true))
        assertEquals(listOf("f2", "f3"), made.withoutFolder("f1").channelFolders.map { it.id })
    }

    @Test fun theChoiceForTheListsNumbersStaysWithTheFolder() {
        val kept = start.withFolderListNumbers("f1", listNumbers = true)
        assertEquals(listOf(true, false), kept.channelFolders.map { it.listNumbers })
        assertEquals(kept.channelFolders, normalizeIptvChannelFolders(kept.channelFolders))
        assertEquals(start, kept.withFolderListNumbers("f1", listNumbers = false))
    }

    @Test fun damagedSavedDataIsCleanedUp() {
        assertEquals(mapOf("a" to "A"), normalizeIptvChannelNames(mapOf("a" to " A ", "" to "x", "b" to " ", "c" to null)))
        assertEquals(
            listOf(IptvChannelFolder("f1", "One", listOf("a", "b"))),
            normalizeIptvChannelFolders(listOf(
                IptvChannelFolder(" f1 ", " One ", listOf("a", " ", "b", "a")), null,
                IptvChannelFolder("f1", "Twice"), IptvChannelFolder("", "No id"), IptvChannelFolder("f2", " "),
            )),
        )
        assertEquals(emptyList<IptvChannelFolder>(), normalizeIptvChannelFolders(null))
    }
}

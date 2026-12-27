package com.arflix.tv.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import org.junit.Assert.assertEquals
import org.junit.Test

class SourceMenuTest {
    private fun action(title: String, enabled: Boolean = true) = SourceAction(Icons.Default.Delete, title, enabled = enabled) {}

    @Test fun `the remote passes over what cannot be used`() {
        val actions = listOf(action("a"), action("b", enabled = false), action("c"))
        assertEquals(2, nextSourceAction(actions, 0, down = true))
        assertEquals(0, nextSourceAction(actions, 2, down = false))
        assertEquals(2, nextSourceAction(actions, 2, down = true))
        assertEquals(0, nextSourceAction(actions, 0, down = false))
    }

    @Test fun `the rows of a page follow each other without gaps`() {
        val lists = TvListRows(3)
        val listRows = listOf(lists.add) + List(3) { lists.rowOf(it) } + listOf(lists.channelOrder, lists.favoritesOnHome, lists.refresh, lists.moreOptions)
        assertEquals((0..lists.last).toList(), listRows)
        assertEquals(listOf(null, 0, 1, 2, null), (0..4).map(lists::listAt))
        val addons = AddonRows(2)
        assertEquals((0..addons.last).toList(), listOf(addons.add, addons.community, addons.rowOf(0), addons.rowOf(1), addons.refresh))
        assertEquals(listOf(null, null, 0, 1, null), (0..4).map(addons::addonAt))
    }
}

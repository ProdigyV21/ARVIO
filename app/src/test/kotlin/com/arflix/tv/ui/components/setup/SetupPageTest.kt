package com.arflix.tv.ui.components.setup

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupPageTest {
    private val page = SetupPage(
        id = "page", label = "", step = 1, title = "",
        fields = listOf(SetupField("address", "", "") {}, SetupField("user", "", "") {}),
        rows = listOf(SetupRow.Switch("films", "", true) {}),
        buttons = listOf(SetupButton("check", "") {}, SetupButton("more", "") {}),
    )
    private val lines = setupLines(page)

    private fun walk(from: String?, vararg moves: SetupMove): String? = moves.fold(from) { at, move -> nextSetupFocus(lines, at, move) }

    @Test
    fun `the remote goes through every line and stops at the edges`() {
        assertEquals(listOf(listOf("address"), listOf("user"), listOf("films"), listOf("check", "more")), lines)
        assertEquals("check", walk("address", SetupMove.DOWN, SetupMove.DOWN, SetupMove.DOWN))
        assertEquals("more", walk("check", SetupMove.RIGHT, SetupMove.RIGHT, SetupMove.DOWN))
        assertEquals("films", walk("more", SetupMove.UP))
        assertEquals("address", walk("address", SetupMove.UP, SetupMove.LEFT))
    }

    @Test
    fun `a focus that is gone starts at the top`() {
        assertEquals("address", walk("removed", SetupMove.DOWN))
        assertEquals("address", walk(null, SetupMove.DOWN))
    }
}

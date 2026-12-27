package com.arflix.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeldSourceTest {
    private val rows = listOf("a", "b", "c", "d")

    @Test fun `a held row moves on the page and stops at the ends`() {
        val held = HeldSource("b", rows)
        val down = held.moved(down = true, within = rows.indices)!!
        assertEquals(listOf("a", "c", "b", "d"), rows.withHeld(down) { it })
        val last = down.moved(down = true, within = rows.indices)!!
        assertEquals(listOf("a", "c", "d", "b"), rows.withHeld(last) { it })
        assertNull(last.moved(down = true, within = rows.indices))
        assertEquals(rows, rows.withHeld(last.moved(down = false, within = rows.indices)!!.moved(down = false, within = rows.indices)) { it })
    }

    @Test fun `it stays among its own kind`() {
        assertNull(HeldSource("b", rows).moved(down = true, within = 0..1))
    }

    @Test fun `once the new order is saved it does not move twice`() {
        val held = HeldSource("a", rows, steps = 1, released = true)
        assertEquals(listOf("b", "a", "c", "d"), rows.withHeld(held) { it })
        assertEquals(listOf("b", "a", "c", "d"), listOf("b", "a", "c", "d").withHeld(held) { it })
    }

    @Test fun `a row that is gone cannot be moved`() {
        assertNull(HeldSource("x", rows).moved(down = true, within = rows.indices))
    }
}

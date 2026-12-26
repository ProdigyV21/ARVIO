package com.arflix.tv.ui.screens.tv.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsBoardStateTest {
    private fun card(key: String) = SportsBoardCard(key, "20:45", false, null, null, emptyList(), key, false)
    private fun row(id: String, count: Int, big: Boolean = false, from: Int = 0) =
        SportsBoardRow(id, id, count, big, (from until from + count).map { card("$id$it") })

    private val pills = listOf("day", "all", "live", "football").map { SportsBoardPill(it, it, selected = it == "all") } +
        SportsBoardPill("multiview", "Multiview", tool = true)
    private val rows = listOf(row("live", 7, big = true), row("soon", 9), row("football", 3), row("tennis", 6))
    private fun content(rows: List<SportsBoardRow> = this.rows, view: String = "all") = SportsBoardContent(view, pills, rows, loading = false)

    private fun state(rows: List<SportsBoardRow> = this.rows) = SportsBoardState().apply {
        // Filters of 100 wide from the left, the tool at the far end.
        measurePills = { pills, _ -> SportsPillLayout(FloatArray(pills.size) { if (pills[it].tool) 850f else 28f + it * 106f }, FloatArray(pills.size) { 100f }, 820f) }
        resize(960f, 466f)
        update(content(rows))
    }
    private val SportsBoardState.at get() = card()?.key ?: pill()?.key

    @Test fun `a page that is built again keeps its rows and cursor while it loads`() {
        val state = state()
        repeat(2) { state.moveRows(1) }
        assertEquals("football0", state.at)
        state.update(SportsBoardContent("all", pills, emptyList(), loading = true))
        assertEquals("football0", state.at)
        // First only part of the page comes back, then the row of the cursor.
        state.update(content(rows.take(2)))
        state.update(content())
        assertEquals("football0", state.at)
        state.startOver()
        assertEquals("live0", state.at)
        assertEquals(0f, state.scrollTarget, 0f)
    }

    @Test fun `the cursor stays on a game that moves to another row`() {
        fun row(id: String, vararg games: String) = SportsBoardRow(id, id, games.size, false, games.map { card("$id|$it") })
        val state = state(listOf(row("live", "a", "b"), row("soon", "c", "d"), row("football", "e", "f", "g")))
        repeat(2) { state.moveRows(1) }
        state.moveColumns(1)
        assertEquals("football|f", state.at)
        // Its team is followed now, which also puts a new row above everything.
        state.update(content(listOf(row("mine", "x", "f"), row("live", "a", "b"), row("soon", "c", "d"), row("football", "e", "g"))))
        assertEquals("mine|f", state.at)
        assertEquals(0f, state.scrollTarget, 0f)
        // Not followed any more: back to its own row.
        state.update(content(listOf(row("live", "a", "b"), row("soon", "c", "d"), row("football", "e", "f", "g"))))
        assertEquals("football|f", state.at)
    }

    @Test fun `a new first row comes in above without a cut off edge`() {
        val state = state()
        state.moveColumns(1)
        state.update(content(listOf(row("mine", 2)) + rows))
        assertEquals("live1", state.at)
        assertEquals(0f, state.scrollTarget, 0f)
        // Further down the page a row above it moves the page to the start of a row.
        repeat(3) { state.moveRows(1) }
        state.update(content(listOf(row("extra", 2), row("mine", 2)) + rows))
        assertTrue(state.content!!.rows.indices.any { kotlin.math.abs(state.top(it) - 6f - state.scrollTarget) < 0.01f })
    }

    @Test fun `the page opens on the first game`() = assertEquals("live0", state().at)

    @Test fun `up and down go to the card right above or below`() {
        val state = state()
        repeat(2) { state.moveColumns(1) }
        // Three large cards stand above four smaller ones: the last above the last.
        assertTrue(state.moveRows(1))
        assertEquals("soon3", state.at)
        state.moveColumns(1)
        state.moveRows(1)
        assertEquals("football2", state.at)
    }

    @Test fun `a row that was scrolled keeps its place`() {
        val state = state()
        repeat(5) { state.moveColumns(1) }
        assertEquals("live5", state.at)
        state.moveRows(1)
        assertEquals("soon3", state.at)
        state.moveRows(-1)
        // The row still shows its games 3 to 5.
        assertEquals("live5", state.at)
    }

    @Test fun `left at the start of a row asks for the menu and right stops at the end`() {
        val state = state()
        assertFalse(state.moveColumns(-1))
        repeat(20) { assertTrue(state.moveColumns(1)) }
        assertEquals("live6", state.at)
    }

    @Test fun `up from the games reaches the filters and then leaves the page`() {
        val state = state()
        assertTrue(state.moveRows(-1))
        assertEquals("day", state.at)
        assertFalse(state.moveRows(-1))
        assertTrue(state.moveRows(1))
        assertEquals("live0", state.at)
    }

    @Test fun `a refresh keeps the cursor on its game`() {
        val state = state()
        state.moveRows(1)
        repeat(2) { state.moveColumns(1) }
        assertEquals("soon2", state.at)
        // The first game started, and a row came in above.
        state.update(content(listOf(row("mine", 2), row("live", 8, big = true), row("soon", 8, from = 1), rows[2], rows[3])))
        assertEquals("soon2", state.at)
        // The game itself is gone: the cursor stays in the row.
        state.update(content(listOf(rows[0], row("soon", 6, from = 3))))
        assertEquals("soon", state.content!!.rows[state.row].id)
    }

    @Test fun `rows that come in before a key is pressed do not move the cursor down`() {
        val state = state(listOf(rows[2]))
        assertEquals("football0", state.at)
        state.update(content())
        assertEquals("live0", state.at)
    }

    @Test fun `choosing a filter stays on the filter`() {
        val state = state()
        state.moveTo(SportsBoardState.Pills, 3)
        state.update(content(listOf(rows[2]), view = "football"))
        assertEquals("football", state.at)
        state.moveRows(1)
        assertEquals("football1", state.at)
    }

    @Test fun `without games the cursor is on the filters`() {
        val state = state()
        state.moveRows(1)
        state.update(content(emptyList(), view = "mine"))
        assertEquals("all", state.at)
        assertTrue(state.moveRows(1))
        assertEquals("all", state.at)
    }

    @Test fun `the page only scrolls when the row does not fit and then shows whole rows`() {
        val state = state()
        assertEquals(0f, state.scrollTarget, 0f)
        state.moveRows(1)
        assertEquals(0f, state.scrollTarget, 0f)
        val stops = rows.indices.map { state.top(it) - 6f }
        repeat(2) {
            state.moveRows(1)
            assertTrue(state.scrollTarget == 0f || state.scrollTarget in stops)
            val bottom = state.top(state.row) + SportsBoardDims.RowTitle + SportsBoardDims.SmallHeight
            assertTrue(bottom - state.scrollTarget <= 466f)
        }
        state.moveTo(0, 0)
        assertEquals(0f, state.scrollTarget, 0f)
    }

    @Test fun `a row that disappears never scrolls above the top`() {
        val state = state()
        state.moveRows(1)
        state.update(content(listOf(rows[1], rows[2])))
        assertEquals("soon0", state.at)
        assertTrue(state.scrollTarget >= 0f)
    }
}

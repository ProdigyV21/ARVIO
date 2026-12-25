package com.arflix.tv.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NetflixWindowGeometryTest {
    private val card = 295f
    private val wide = 786f
    private val gap = 24f
    private val last = 5
    private val geometry = NetflixWindowGeometry(card, wide, gap, lastTitle = last)

    /** Where the rail lays out a card's slot, from the start of the row. */
    private fun slot(index: Int, position: Float) = (index - position) * geometry.slot

    private val steps = (0..20).map { 2f + it / 20f }

    @Test fun theWindowStandsStillWhileTheRailMoves() {
        steps.forEach { position ->
            listOf(2, 3).forEach { index ->
                assertEquals(0f, slot(index, position) + geometry.windowShift(index, position), 0.01f)
            }
        }
    }

    @Test fun theNextPictureCrossesTheWindowAndCoversTheOneBefore() {
        assertEquals(wide, geometry.pictureShift(3, 2f), 0.01f)
        assertEquals(0f, geometry.pictureShift(3, 3f), 0.01f)
        steps.forEach { position ->
            val before = geometry.pictureShift(2, position) + wide
            assertTrue("no hole between the pictures at $position", before >= geometry.pictureShift(3, position) - 0.01f)
        }
        assertEquals(0f, geometry.pictureShade(3, 2.5f), 0f)
        assertTrue(geometry.pictureShade(2, 2.5f) > 0f)
    }

    @Test fun postersNeverTouchTheWindow() {
        steps.forEach { position ->
            (0..last).forEach { index ->
                val left = slot(index, position) + geometry.posterShift(index, position)
                val start = geometry.posterStart(index, position)
                val end = geometry.posterEnd(index, position)
                if (end > start) {
                    if (index > position) assertTrue("$index at $position", left + start >= wide + gap - 0.01f)
                    else assertTrue("$index at $position", left + end <= -gap + 0.01f)
                }
            }
        }
        // At rest the title in the window has no poster beside it, and its neighbours are whole.
        assertEquals(0f, geometry.posterEnd(2, 2f), 0f)
        assertEquals(0f, geometry.posterStart(3, 2f), 0f)
        assertEquals(card, geometry.posterEnd(1, 2f), 0.01f)
    }

    @Test fun theWindowScrollsOffForTheViewAllCard() {
        val viewAll = last + 1
        listOf(0f, 0.25f, 0.5f, 1f).forEach { step ->
            val position = last + step
            val card = slot(viewAll, position) + geometry.posterShift(viewAll, position)
            val window = slot(last, position) + geometry.windowShift(last, position)
            assertEquals("the card follows the window's end", window + wide + gap, card, 0.05f)
            assertEquals(0f, geometry.posterStart(viewAll, position), 0f)
            assertEquals("the whole card stays visible, also once it has landed",
                geometry.slot - gap, geometry.posterEnd(viewAll, position), 0f)
        }
        assertEquals(0f, slot(viewAll, viewAll.toFloat()) + geometry.posterShift(viewAll, viewAll.toFloat()), 0.01f)
    }

    @Test fun theWindowKnowsWhichTitlesItShows() {
        val rail = NetflixRailPosition(4)
        assertEquals(4 to 4, rail.from to rail.to)
        rail.moveTo(4.2f)
        assertEquals(4 to 5, rail.from to rail.to)
        rail.moveTo(5f)
        assertEquals(5 to 5, rail.from to rail.to)
    }
}

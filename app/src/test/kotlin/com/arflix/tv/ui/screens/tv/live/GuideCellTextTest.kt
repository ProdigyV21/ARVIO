package com.arflix.tv.ui.screens.tv.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideCellTextTest {
    // Inter, in em: the title reaches from its ascent to its descent, digits are as high as capitals.
    private val ascent = 0.97f
    private val descent = 0.24f
    private val capHeight = 0.73f

    @Test fun titleAndTimeFitUnderEachOtherAtEveryRowHeight() {
        for (height in (24..56).map { it.toFloat() } + listOf(30.5f, 31.5f)) {
            val text = guideCellText(height)
            val titleBottom = text.insetDp + (ascent + descent) * text.title
            val timeTop = height - text.insetDp - text.timeLiftDp - (descent + capHeight) * text.time
            assertTrue("$height", titleBottom <= timeTop)
        }
    }

    @Test fun sixRowsKeepTheTextOfTheAutomaticHeight() {
        assertEquals(guideCellText(LiveDims.EpgRowHeight.value), guideCellText(31f))
    }

    @Test fun theTimeStaysAboveTheProgressBar() {
        val barTop = LiveProgressBottom.value + LiveProgressHeight.value
        for (text in GuideCellText.entries) {
            val baseline = text.insetDp + text.timeLiftDp + descent * text.time
            assertTrue("$text", baseline >= barTop + 1f)
        }
    }

    @Test fun aNarrowCellGetsTwoTitleLinesOnlyWhereTheyFit() {
        assertEquals(1, guideCellTitleLines(widthDp = 200f, rowHeightDp = 56f))
        assertEquals(2, guideCellTitleLines(widthDp = 80f, rowHeightDp = LiveDims.EpgRowHeight.value))
        assertEquals(1, guideCellTitleLines(widthDp = 80f, rowHeightDp = 24f))
    }

    @Test fun theNormalGuideUsesReadableSizes() {
        assertEquals(GuideCellText.NORMAL, guideCellText(LiveDims.EpgRowHeight.value))
        assertTrue(GuideCellText.NORMAL.time >= 10)
    }
}

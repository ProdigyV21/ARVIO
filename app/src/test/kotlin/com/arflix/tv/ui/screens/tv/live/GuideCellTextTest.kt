package com.arflix.tv.ui.screens.tv.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideCellTextTest {
    @Test fun titleAndTimeFitUnderEachOtherAtEveryRowHeight() {
        for (height in 24..56) {
            val text = guideCellText(height.toFloat())
            assertTrue("$height", text.titleLine + text.timeLine + 2 * text.insetDp <= height)
        }
    }

    @Test fun theTimeStaysAboveTheProgressBar() {
        val barTop = LiveProgressBottom.value + LiveProgressHeight.value
        for (text in GuideCellText.entries) {
            // Digits stand on the baseline; the room below it is the font's descent (Inter: 0.24 em).
            val baseline = text.insetDp + text.timeLiftDp + 0.24f * text.time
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

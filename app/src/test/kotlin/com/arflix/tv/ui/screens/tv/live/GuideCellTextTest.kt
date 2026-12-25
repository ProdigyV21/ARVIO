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

    @Test fun theNormalGuideUsesReadableSizes() {
        assertEquals(GuideCellText.NORMAL, guideCellText(LiveDims.EpgRowHeight.value))
        assertTrue(GuideCellText.NORMAL.time >= 10)
    }
}

package com.arflix.tv.ui.screens.tv.live

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideNowLineTest {
    @Test fun lineIsMeasuredFromTheSideTheTimesStartAt() {
        assertEquals(300f, guideLeft(300f, 2f, 1000f, isRtl = false), 0f)
        assertEquals(698f, guideLeft(300f, 2f, 1000f, isRtl = true), 0f)
    }

    @Test fun playedPartOfAShowGrowsFromTheSideItStartsAt() {
        assertEquals(4f, guideLeft(4f, 30f, 108f, isRtl = false), 0f)
        assertEquals(74f, guideLeft(4f, 30f, 108f, isRtl = true), 0f)
    }
}

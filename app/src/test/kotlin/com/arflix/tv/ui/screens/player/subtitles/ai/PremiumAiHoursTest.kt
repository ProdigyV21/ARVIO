package com.arflix.tv.ui.screens.player.subtitles.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class PremiumAiHoursTest {
    private fun hours(used: Int, limit: Int = 25_000) = premiumAiHours(PremiumAiStatus.Ready(used, limit))

    @Test fun theAllowanceIsThirtyHoursAndHalfOfThatForARegionalPass() {
        assertEquals(PremiumAiHours(0.0, 30), hours(0))
        assertEquals(PremiumAiHours(0.0, 15), hours(0, limit = 12_500))
    }

    @Test fun littleUseShowsTenthsAndMuchUseWholeHours() {
        assertEquals(0.1, hours(1).used, 0.0)
        assertEquals(1.7, hours(1_458).used, 0.0)
        assertEquals(12.0, hours(10_500).used, 0.0)
    }

    @Test fun allHoursShowAsUsedOnlyWhenNoFullRequestFits() {
        assertEquals(29.0, hours(24_960).used, 0.0)
        assertEquals(30.0, hours(24_961).used, 0.0)
        assertEquals(30.0, hours(25_000).used, 0.0)
        assertEquals(15.0, hours(13_000, limit = 12_500).used, 0.0)
        assertEquals(0.0, hours(0, limit = 0).used, 0.0)
    }
}

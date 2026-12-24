package com.arflix.tv.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleColorsTest {
    private fun shares(vararg colors: Pair<Int, Int>) = colors.map { (rgb, population) -> ColorShare(rgb, population) }

    @Test fun aRedLogoOnTransparentPixelsGivesRed() {
        val colors = pickTitleColors(shares(0x000000 to 4000, 0xE50914 to 700, 0xF0F0F0 to 100), 0.18f)
        assertNotNull(colors)
        assertTrue(colors!!.ring.red > colors.ring.blue + 0.2f && colors.ring.red > colors.ring.green + 0.2f)
    }

    @Test fun aWhiteLogoWithAColouredSpeckGivesNothing() {
        assertNull(pickTitleColors(shares(0x000000 to 4000, 0xFFFFFF to 900, 0x1E90FF to 40), 0.18f))
    }

    @Test fun blackAndWhiteArtGivesNothing() {
        assertNull(pickTitleColors(shares(0x101010 to 2000, 0x808080 to 1500, 0xF5F5F5 to 500), 0.02f))
        assertNull(pickTitleColors(emptyList(), 0.02f))
        assertNull(pickTitleColors(shares(0x000000 to 5184), 0.02f))
    }

    @Test fun aFaceDoesNotOutvoteThePostersColour() {
        val colors = pickTitleColors(shares(0xB08060 to 2200, 0x0E5FB5 to 1100, 0x181818 to 1800), 0.02f)!!
        assertTrue("blue wins over skin", colors.ring.blue > colors.ring.red)
    }

    @Test fun theRingIsAlwaysBrightAndTheLightDeeper() {
        listOf(0x200060, 0xFFE070, 0x0B6B3A).forEach { rgb ->
            val colors = pickTitleColors(shares(rgb to 1000), 0.02f)!!
            assertEquals(0.68f, lightness(colors.ring), 0.02f)
            assertEquals(0.45f, lightness(colors.light), 0.02f)
        }
    }

    private fun lightness(color: Color) =
        (maxOf(color.red, color.green, color.blue) + minOf(color.red, color.green, color.blue)) / 2f
}

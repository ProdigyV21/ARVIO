package com.arflix.tv.ui.screens.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleEdgeStyleTest {
    @Test fun regularStyleIsRegularWeightWithAnOutline() {
        assertFalse(SubtitleEdgeStyle.isBold("Regular"))
        assertTrue(SubtitleEdgeStyle.hasOutline("Regular"))
        // What older builds saved as "Outline" keeps its bold look.
        assertTrue(SubtitleEdgeStyle.isBold("Outline"))
        assertTrue(SubtitleEdgeStyle.isBold("Bold"))
        assertTrue(SubtitleEdgeStyle.hasOutline("Bold"))
        assertFalse(SubtitleEdgeStyle.hasOutline("Normal"))
        assertFalse(SubtitleEdgeStyle.hasOutline("Background"))
        assertTrue(SubtitleEdgeStyle.isBold("Background"))
    }

    @Test fun styleAndColourCycles() {
        assertEquals("Regular", SubtitleEdgeStyle.nextStyle("Bold"))
        assertEquals("Normal", SubtitleEdgeStyle.nextStyle("Regular"))
        assertEquals("Bold", SubtitleEdgeStyle.nextStyle("Background"))
        assertEquals("Regular", SubtitleEdgeStyle.nextStyle(null))
        assertEquals("Gray", SubtitleEdgeStyle.nextOutlineColor("Black"))
        assertEquals("Black", SubtitleEdgeStyle.nextOutlineColor("White"))
    }

    @Test fun missingOutlineColourStaysBlack() {
        assertEquals("#000000", SubtitleEdgeStyle.outlineHex(null))
        assertEquals("#FFD400", SubtitleEdgeStyle.outlineHex("Yellow"))
    }
}

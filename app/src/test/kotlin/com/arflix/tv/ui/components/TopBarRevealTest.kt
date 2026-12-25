package com.arflix.tv.ui.components

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopBarRevealTest {
    @Test
    fun `going down puts the bar away and going up brings it back`() {
        val bar = TopBarReveal()
        bar.onKeyDown(Key.DirectionDown, barFocused = false)
        assertFalse(bar.shown)
        bar.onKeyDown(Key.DirectionRight, barFocused = false)
        assertFalse(bar.shown)
        bar.onKeyDown(Key.DirectionUp, barFocused = false)
        assertTrue(bar.shown)
    }

    @Test
    fun `stepping from the bar onto the page keeps it`() {
        val bar = TopBarReveal()
        bar.onKeyDown(Key.DirectionDown, barFocused = true)
        assertTrue(bar.shown)
    }

    @Test
    fun `a long list only brings it back at its top but Back always does`() {
        val bar = TopBarReveal()
        bar.onKeyDown(Key.DirectionDown, barFocused = false, showOnUp = false)
        bar.onKeyDown(Key.DirectionUp, barFocused = false, showOnUp = false)
        assertFalse(bar.shown)
        bar.onKeyDown(Key.Back, barFocused = false, showOnUp = false)
        assertTrue(bar.shown)
    }

    @Test
    fun `a page that returns without its bar starts lifted`() {
        assertEquals(1f, TopBarReveal(initiallyShown = false).lifted)
        assertTrue(TopBarReveal(initiallyShown = false).extended)
        assertEquals(0f, TopBarReveal().lifted)
        assertFalse(TopBarReveal().extended)
    }
}

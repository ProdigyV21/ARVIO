package com.arflix.tv.ui.components

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopBarRevealTest {
    @Test
    fun `going up only brings the bar back at the top of the page`() {
        val bar = TopBarReveal()
        bar.onKeyDown(Key.DirectionDown, barFocused = false)
        assertFalse(bar.shown)
        bar.onKeyDown(Key.DirectionRight, barFocused = false)
        assertFalse(bar.shown)
        bar.onKeyDown(Key.DirectionUp, barFocused = false, reachesTop = false)
        assertFalse(bar.shown)
        bar.onKeyDown(Key.DirectionUp, barFocused = false, reachesTop = true)
        assertTrue(bar.shown)
    }

    @Test
    fun `focus on the top row only counts after going up`() {
        val bar = TopBarReveal(initiallyShown = false)
        bar.onTopRowFocused()
        assertFalse(bar.shown)
        bar.onKeyDown(Key.DirectionUp, barFocused = false)
        assertFalse(bar.shown)
        bar.onTopRowFocused()
        assertTrue(bar.shown)
    }

    @Test
    fun `stepping from the bar onto the page keeps it`() {
        val bar = TopBarReveal()
        bar.onKeyDown(Key.DirectionDown, barFocused = true)
        assertTrue(bar.shown)
    }

    @Test
    fun `going down from the top row hides the bar only when the cursor leaves it`() {
        val bar = TopBarReveal()
        bar.onTopRowFocusChanged(true)
        bar.onKeyDown(Key.DirectionDown, barFocused = false)
        assertTrue(bar.shown)
        bar.onTopRowFocusChanged(false)
        assertFalse(bar.shown)
        bar.onKeyDown(Key.DirectionUp, barFocused = false)
        bar.onTopRowFocusChanged(true)
        assertTrue(bar.shown)
    }

    @Test
    fun `leaving the top row sideways or to the bar keeps it`() {
        val bar = TopBarReveal()
        bar.onTopRowFocusChanged(true)
        bar.onKeyDown(Key.DirectionUp, barFocused = false)
        bar.onTopRowFocusChanged(false)
        assertTrue(bar.shown)
    }

    @Test
    fun `Back brings it back from anywhere`() {
        val bar = TopBarReveal()
        bar.onKeyDown(Key.DirectionDown, barFocused = false)
        bar.onKeyDown(Key.Back, barFocused = false)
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

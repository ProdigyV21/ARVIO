package com.arflix.tv.ui.screens.player.engine.exoplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NextLinesToTranslateTest {
    private val window = (1..80).map { "line $it" }

    private fun next(buffered: List<String>, ready: Collection<String>) =
        nextLinesToTranslate(buffered) { it in ready }

    @Test fun nothingReadyAsksForEverythingBuffered() {
        assertEquals(window, next(window, emptySet()))
        assertEquals(listOf("only"), next(listOf("only"), emptySet()))
    }

    @Test fun waitsWhileMoreThanHalfOfTheBufferIsReady() {
        assertTrue(next(window, window).isEmpty())
        assertTrue(next(window, window.take(79)).isEmpty())
        assertTrue(next(window, window.take(41)).isEmpty())
        assertEquals(window.drop(40), next(window, window.take(40)))
    }

    @Test fun aShortBufferNeverRunsDry() {
        val short = window.take(10)
        assertEquals(short.drop(7), next(short, short.take(7)))
        assertTrue(next(short, short.take(8)).isEmpty())
    }

    @Test fun aGapNearThePlayheadIsFilledAtOnce() {
        assertEquals(listOf("line 3"), next(window, window - "line 3"))
    }

    /** 20 lines buffered at a time, watched from start to end: fewer requests, no line too late. */
    @Test fun aFilmIsTranslatedInBundles() {
        val film = (1..1_250).map { "line $it" }
        val ready = HashSet<String>()
        var requests = 0
        for (position in film.indices) {
            val asked = next(film.drop(position).take(20), ready)
            if (asked.isNotEmpty()) requests++
            ready += asked
            assertTrue(film[position] in ready)
        }
        assertEquals(film.size, ready.size)
        assertTrue("requests: $requests", requests <= 130)
    }
}

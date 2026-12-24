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

    /** A whole film's subtitles buffered, watched from start to end: full requests, none missed. */
    @Test fun aFilmIsTranslatedInFullRequests() {
        val film = (1..1_250).map { "line $it" }
        val ready = HashSet<String>()
        val requests = mutableListOf<Int>()
        for (position in film.indices) {
            val asked = next(film.drop(position).take(80), ready)
            if (asked.isNotEmpty()) requests += asked.size
            ready += asked
            assertTrue(film[position] in ready)
        }
        assertEquals(film.size, ready.size)
        assertTrue("requests: ${requests.size}", requests.size <= 35)
    }
}

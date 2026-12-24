package com.arflix.tv.ui.screens.player.engine.exoplayer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NextLinesToTranslateTest {
    private val lines = (0..79).map { "line $it" }

    /** Line n appears at n * 4.5 s. */
    private fun next(buffered: List<String>, ready: Collection<String>, positionMs: Long = 0L) =
        nextLinesToTranslate(buffered, { it in ready }, { it.removePrefix("line ").toLong() * 4_500L - positionMs })

    @Test fun asksForEverythingWhenTheFirstLineIsNearlyDue() {
        assertEquals(lines, next(lines, emptySet()))
        assertEquals(lines.subList(3, 9), next(lines.take(9), lines.take(3)))
    }

    @Test fun waitsWhileTheNextLineIsNotDueYet() {
        assertTrue(next(lines, lines).isEmpty())
        assertTrue(next(lines.take(9), lines.take(4)).isEmpty())
    }

    @Test fun aFullRequestDoesNotWait() {
        assertEquals(lines.drop(40), next(lines, lines.take(40)))
        assertTrue(next(lines, lines.take(41)).isEmpty())
    }

    @Test fun aGapNearThePlayheadIsFilledAtOnce() {
        assertEquals(listOf("line 2"), next(lines, lines - "line 2"))
    }

    @Test fun nothingWaitsWhenTheTimesAreUnknown() {
        assertEquals(listOf("line 79"), nextLinesToTranslate(lines, { it != "line 79" }, { null }))
    }

    /** Five minutes at the pace seen on a TV with a slowly loading film: 30 s buffered, a check every 5 s. */
    @Test fun aSlowlyLoadingFilmTakesFewRequestsAndNoLineIsLate() {
        val film = (0..99).map { "line $it" }
        val ready = HashSet<String>()
        var requests = 0
        for (positionMs in 0L..300_000L step 5_000L) {
            val buffered = film.filter { it.removePrefix("line ").toLong() * 4_500L in positionMs..positionMs + 30_000L }
            val asked = next(buffered, ready, positionMs)
            if (asked.isNotEmpty()) requests++
            ready += asked
            // Everything due before the next check has at least one more check's time to arrive.
            assertTrue(buffered.filter { it.removePrefix("line ").toLong() * 4_500L <= positionMs + 10_000L }.all { it in ready })
        }
        assertTrue("requests: $requests", requests <= 25)
    }
}

package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyAccountOrFailureTest {
    private val outage = IllegalStateException("Netlify cloud sync failed (503)")

    @Test fun aSourceThatAnsweredWithNothingMeansAnEmptyAccount() {
        val result = emptyAccountOrFailure<String>(listOf(Result.success(null)))
        assertTrue(result.isSuccess)
        assertNull(result.getOrNull())
    }

    @Test fun aSourceThatCouldNotBeReachedIsNotAnEmptyAccount() {
        // Reported as "no backup", this made a device signing in during an outage upload its own state.
        val result = emptyAccountOrFailure<String>(listOf(Result.failure<String?>(outage)))
        assertEquals(outage, result.exceptionOrNull())
    }

    @Test fun oneAnswerAmongFailedFallbacksIsEnough() {
        val result = emptyAccountOrFailure<String>(listOf(Result.failure<String?>(outage), Result.success(null)))
        assertTrue(result.isSuccess)
    }
}

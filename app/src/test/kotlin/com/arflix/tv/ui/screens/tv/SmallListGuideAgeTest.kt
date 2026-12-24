package com.arflix.tv.ui.screens.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class SmallListGuideAgeTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val never = Long.MAX_VALUE

    @Test
    fun shortEpgRefreshDoesNotKeepAnOldXmltvGuideFresh() {
        // #701: short EPG ran 5 minutes ago, the full XMLTV guide loaded 30 hours ago.
        val age = SmallListGuideAge.ageMs(
            xmltvGuide = true, cachedEpgAgeMs = 5 * minute, fullGuideAgeMs = 30 * hour, xmltvFailureAgeMs = never,
        )
        assertEquals(30 * hour, age)
    }

    @Test
    fun xmltvGuideThatNeverCompletedLoadsOnFirstUse() {
        val age = SmallListGuideAge.ageMs(
            xmltvGuide = true, cachedEpgAgeMs = 5 * minute, fullGuideAgeMs = never, xmltvFailureAgeMs = never,
        )
        assertEquals(never, age)
    }

    @Test
    fun recentFullGuideLoadIsKept() {
        val age = SmallListGuideAge.ageMs(
            xmltvGuide = true, cachedEpgAgeMs = 5 * minute, fullGuideAgeMs = 2 * hour, xmltvFailureAgeMs = never,
        )
        assertEquals(2 * hour, age)
    }

    @Test
    fun withoutXmltvTheShortEpgAgeDecides() {
        val age = SmallListGuideAge.ageMs(
            xmltvGuide = false, cachedEpgAgeMs = 5 * minute, fullGuideAgeMs = never, xmltvFailureAgeMs = never,
        )
        assertEquals(5 * minute, age)
    }

    @Test
    fun recentFailureFallsBackToShortEpgAgeInsteadOfRetryingAtOnce() {
        val age = SmallListGuideAge.ageMs(
            xmltvGuide = true, cachedEpgAgeMs = 5 * minute, fullGuideAgeMs = never, xmltvFailureAgeMs = 10 * minute,
        )
        assertEquals(5 * minute, age)
    }

    @Test
    fun failureOlderThanTheRetryWindowRetries() {
        val age = SmallListGuideAge.ageMs(
            xmltvGuide = true, cachedEpgAgeMs = 5 * minute, fullGuideAgeMs = never,
            xmltvFailureAgeMs = SmallListGuideAge.FailedXmltvRetryMs,
        )
        assertEquals(never, age)
    }

    @Test
    fun successAfterAFailureUsesTheSuccessfulLoad() {
        val age = SmallListGuideAge.ageMs(
            xmltvGuide = true, cachedEpgAgeMs = 5 * minute, fullGuideAgeMs = 3 * minute, xmltvFailureAgeMs = 10 * minute,
        )
        assertEquals(3 * minute, age)
    }
}

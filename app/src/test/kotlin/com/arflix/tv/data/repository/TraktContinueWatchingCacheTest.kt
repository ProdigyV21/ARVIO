package com.arflix.tv.data.repository

import org.junit.Assert.*
import org.junit.Test

class TraktContinueWatchingCacheTest {
    @Test fun cooldownDoesNotDependOnHavingCachedItems() {
        val backoff = TraktRequestBackoff()
        assertFalse(backoff.isOpen(1_000L))
        assertEquals(60_000L, backoff.rateLimited(1_000L))
        assertTrue(backoff.isOpen(60_999L))
        assertFalse(backoff.isOpen(61_000L))
    }

    @Test fun respectsServerRetryAfterInsteadOfRetryingInFiveSeconds() {
        val backoff = TraktRequestBackoff()
        assertEquals(120_000L, backoff.rateLimited(1_000L, 120L))
        assertTrue(backoff.isOpen(120_999L))
        assertFalse(backoff.isOpen(121_000L))
    }

    @Test fun repeatedRefusalsBackOffAndSuccessResets() {
        val backoff = TraktRequestBackoff()
        assertEquals(60_000L, backoff.rateLimited(1_000L))
        assertEquals(120_000L, backoff.rateLimited(61_000L))
        backoff.reset()
        assertFalse(backoff.isOpen(61_001L))
        assertEquals(60_000L, backoff.rateLimited(61_001L))
    }
}

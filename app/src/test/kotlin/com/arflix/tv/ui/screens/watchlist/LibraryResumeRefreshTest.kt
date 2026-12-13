package com.arflix.tv.ui.screens.watchlist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryResumeRefreshTest {
    @Test
    fun neverRefreshedSourceRefreshes() {
        assertTrue(libraryResumeRefreshDue(null, 1_000L))
    }

    @Test
    fun returningFromDetailsSoonAfterLoadSkipsNetwork() {
        assertFalse(libraryResumeRefreshDue(10_000L, 10_000L + 30_000L))
        assertFalse(libraryResumeRefreshDue(10_000L, 10_000L + LIBRARY_RESUME_REFRESH_INTERVAL_MS - 1))
    }

    @Test
    fun staleSourceRefreshesAgain() {
        assertTrue(libraryResumeRefreshDue(10_000L, 10_000L + LIBRARY_RESUME_REFRESH_INTERVAL_MS))
    }
}

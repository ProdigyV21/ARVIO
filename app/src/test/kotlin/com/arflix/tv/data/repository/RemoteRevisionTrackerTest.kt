package com.arflix.tv.data.repository

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteRevisionTrackerTest {
    @Test fun `nothing is known before the first read`() {
        assertFalse(RemoteRevisionTracker().isKnown("r1"))
    }

    @Test fun `only the revision this device read or wrote is known`() {
        val tracker = RemoteRevisionTracker()
        tracker.rebase("r1")
        assertTrue(tracker.isKnown("r1"))
        assertFalse(tracker.isKnown("r2"))
        tracker.rebase("r2")
        assertTrue(tracker.isKnown("r2"))
        assertFalse(tracker.isKnown("r1"))
    }

    @Test fun `a missing or blank revision is never known and keeps what was`() {
        val tracker = RemoteRevisionTracker()
        tracker.rebase("r1")
        tracker.rebase(null)
        tracker.rebase("")
        assertFalse(tracker.isKnown(null))
        assertFalse(tracker.isKnown(""))
        assertTrue(tracker.isKnown("r1"))
    }
}

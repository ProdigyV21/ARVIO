package com.arflix.tv.data.repository

import com.arflix.tv.data.model.HomeServerPlaybackSession
import com.arflix.tv.data.repository.HomeServerSessionEvent.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeServerSessionTrackerTest {
    private val session = HomeServerPlaybackSession(
        serverUrl = "http://jf.local:8096", itemId = "item1", mediaSourceId = "ms1",
        playSessionId = "ps1", playMethod = "DirectPlay"
    )

    @Test
    fun startsOnlyOncePlaying_thenHeartbeatsEveryInterval() {
        val tracker = HomeServerSessionTracker(progressIntervalMs = 10_000L)
        assertTrue(tracker.onTick(session, 0L, isPlaying = false, nowMs = 0L).isEmpty())
        val start = tracker.onTick(session, 1_000L, isPlaying = true, nowMs = 1_000L)
        assertEquals(listOf(Type.START), start.map { it.type })
        assertTrue(tracker.onTick(session, 4_000L, isPlaying = true, nowMs = 4_000L).isEmpty())
        val beat = tracker.onTick(session, 11_000L, isPlaying = true, nowMs = 11_000L)
        assertEquals(listOf(Type.PROGRESS), beat.map { it.type })
        assertEquals("timeupdate", beat.single().eventName)
        assertEquals(11_000L * 10_000L, beat.single().body().get("PositionTicks").asLong)
    }

    @Test
    fun pauseAndResumeAreReportedRightAway() {
        val tracker = HomeServerSessionTracker()
        tracker.onTick(session, 0L, true, 0L)
        val pause = tracker.onTick(session, 2_000L, false, 2_000L).single()
        assertEquals("pause", pause.eventName)
        assertTrue(pause.body().get("IsPaused").asBoolean)
        assertEquals("unpause", tracker.onTick(session, 2_000L, true, 3_000L).single().eventName)
    }

    @Test
    fun stopUsesLastPositionAndHappensOnce() {
        val tracker = HomeServerSessionTracker()
        tracker.onTick(session, 0L, true, 0L)
        tracker.onTick(session, 60_000L, true, 60_000L)
        val stop = tracker.onStop(null).single()
        assertEquals(Type.STOP, stop.type)
        assertEquals(60_000L * 10_000L, stop.body().get("PositionTicks").asLong)
        assertEquals("ps1", stop.body().get("PlaySessionId").asString)
        assertTrue(tracker.onStop(70_000L).isEmpty())
    }

    @Test
    fun switchingSourceStopsTheOldSessionAndStartsTheNew() {
        val tracker = HomeServerSessionTracker()
        tracker.onTick(session, 0L, true, 0L)
        tracker.onTick(session, 5_000L, true, 5_000L)
        val next = session.copy(mediaSourceId = "ms2", playSessionId = "ps2")
        val events = tracker.onTick(next, 5_000L, true, 6_000L)
        assertEquals(listOf(Type.STOP, Type.START), events.map { it.type })
        assertEquals("ps1", events[0].session.playSessionId)
        assertEquals("ps2", events[1].session.playSessionId)
        // A non-home-server source closes the session.
        assertEquals(listOf(Type.STOP), tracker.onTick(null, 7_000L, true, 7_000L).map { it.type })
    }

    @Test
    fun missingPlaySessionIdGetsOneForTheWholePlay() {
        val tracker = HomeServerSessionTracker(newPlaySessionId = { "generated" })
        val legacy = session.copy(playSessionId = "")
        assertEquals("generated", tracker.onTick(legacy, 0L, true, 0L).single().session.playSessionId)
        assertTrue(tracker.onTick(legacy, 1_000L, true, 1_000L).isEmpty())
        assertEquals("generated", tracker.onStop(1_000L).single().session.playSessionId)
    }

    @Test
    fun playMethodFollowsTheNegotiatedUrl() {
        assertEquals("DirectPlay", homeServerPlayMethod("http://jf/Videos/1/stream.mkv?Static=true&MediaSourceId=1"))
        assertEquals("DirectStream", homeServerPlayMethod("http://jf/Videos/1/stream.mkv?Static=false"))
        assertEquals("Transcode", homeServerPlayMethod("http://jf/videos/1/master.m3u8?PlaySessionId=x"))
    }

    @Test
    fun plexTimelineCarriesStateTimeAndDuration() {
        val plex = HomeServerPlaybackSession(
            serverUrl = "http://plex.local:32400", isPlex = true, itemId = "42", mediaSourceId = "7",
            playSessionId = "", playMethod = "DirectPlay"
        )
        val tracker = HomeServerSessionTracker(newPlaySessionId = { "sess" })
        val start = tracker.onTick(plex, 0L, true, 0L, durationMs = 120_000L).single().plexTimelineQuery()
        assertEquals("playing", start["state"])
        assertEquals("/library/metadata/42", start["key"])
        assertEquals("120000", start["duration"])
        assertEquals("paused", tracker.onTick(plex, 5_000L, false, 5_000L).single().plexTimelineQuery()["state"])
        val stop = tracker.onStop(9_000L).single()
        assertEquals("stopped", stop.plexTimelineQuery()["state"])
        assertEquals("9000", stop.plexTimelineQuery()["time"])
        assertEquals("120000", stop.plexTimelineQuery()["duration"])
        assertEquals("sess", stop.session.playSessionId)
    }
}

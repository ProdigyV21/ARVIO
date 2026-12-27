package com.arflix.tv.ui.screens.settings

import com.arflix.tv.data.repository.IptvAccountBadge
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.IptvSourceStatus
import com.arflix.tv.data.repository.StalkerPortalEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvListStateTest {
    private val works = IptvSourceStatus(channels = 100, loadedAtMs = 1_000L)

    @Test fun `a list that is off says so before anything else`() {
        val expired = IptvAccountBadge.Expired(null)
        assertEquals(TvListCondition.OFF, tvListCondition(false, true, works, expired))
        assertEquals(TvListCondition.REFRESHING, tvListCondition(true, true, works, expired))
        assertEquals(TvListCondition.EXPIRED, tvListCondition(true, false, works, expired))
    }

    @Test fun `the last problem wins from the channels of before`() {
        assertEquals(TvListCondition.NO_ANSWER, tvListCondition(true, false, works.copy(problem = IptvSourceStatus.PROBLEM_UNREACHABLE), null))
        assertEquals(TvListCondition.SENT_NOTHING, tvListCondition(true, false, works.copy(problem = IptvSourceStatus.PROBLEM_NO_CHANNELS), null))
    }

    @Test fun `a list that was never loaded is not called working`() {
        assertEquals(TvListCondition.WORKS, tvListCondition(true, false, works, null))
        assertEquals(TvListCondition.UNKNOWN, tvListCondition(true, false, null, null))
        assertEquals(TvListCondition.UNKNOWN, tvListCondition(true, false, IptvSourceStatus(), null))
    }

    @Test fun `only the server name is shown, never the login`() {
        assertEquals("tv.example.com", hostOf("http://tv.example.com:8080/get.php?username=demo&password=secret"))
        assertEquals("tv.example.com", hostOf("http://demo:secret@tv.example.com/live"))
        assertEquals("tv.example.com", hostOf("tv.example.com:8080/get.php?username=demo&password=a b"))
        assertEquals("", hostOf(""))
        assertEquals("", hostOf("%%%"))
    }

    @Test fun `playlists come before portals`() {
        val lists = tvLists(
            listOf(IptvPlaylistEntry("a", "A", "http://a.example/x.m3u"), IptvPlaylistEntry("b", "B", "http://b.example/x.m3u", importVod = false, importSeries = false)),
            listOf(StalkerPortalEntry("p", "P", "http://p.example/c/", "00:1A:79:00:00:01")),
        )
        assertEquals(listOf("a", "b", "p"), lists.map { it.id })
        assertTrue(lists[0].films)
        assertFalse(lists[1].films)
        assertEquals(0..1, lists.rangeOf("b"))
        assertEquals(2..2, lists.rangeOf("p"))
        assertTrue(lists.rangeOf("gone").isEmpty())
    }
}

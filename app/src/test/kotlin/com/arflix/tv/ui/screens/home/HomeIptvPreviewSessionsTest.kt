package com.arflix.tv.ui.screens.home

import androidx.media3.common.Player
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.IptvConnectionLimit
import com.arflix.tv.data.repository.ResolvedIptvChannelPolicy
import com.arflix.tv.data.repository.iptvStreamPolicy
import com.arflix.tv.network.IptvAccountUsage
import com.arflix.tv.network.IptvProviderAccount
import com.arflix.tv.network.IptvStreamSessionTable
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeIptvPreviewSessionsTest {
    private val alice = IptvProviderAccount.xtream("http://panel.test", "alice", "pass")!!
    private val player = mockk<Player>(relaxed = true)
    private val autoUnknown = ResolvedIptvChannelPolicy(iptvStreamPolicy(alice, IptvConnectionLimit.AUTO, null))
    private val twoUnknown = ResolvedIptvChannelPolicy(iptvStreamPolicy(alice, IptvConnectionLimit.TWO, null))
    private val autoUnread = ResolvedIptvChannelPolicy(iptvStreamPolicy(alice, IptvConnectionLimit.AUTO, null, unansweredPanel = true))
    private val autoReliable = ResolvedIptvChannelPolicy(iptvStreamPolicy(alice, IptvConnectionLimit.AUTO, 1))
    private val noPanel: suspend (IptvProviderAccount) -> IptvAccountUsage? = { error("must not ask the panel") }

    private fun TestScope.table() = IptvStreamSessionTable({ testScheduler.currentTime }, StandardTestDispatcher(testScheduler))

    @Test fun aFullAccountOpensNoPreviewAndIsAskedOnceThenNotAgainForAMinute() = runTest {
        val table = table()
        var now = 0L
        var checks = 0
        val preview = HomeIptvPreviewSessions(table, { now }) { checks++; IptvAccountUsage(2, 2) }
        assertNull(preview.admit(player) { autoReliable })
        assertEquals("asked once, never polled", 1, checks)
        assertEquals(0L, currentTime)
        now = DEFAULT_IPTV_PREVIEW_REFUSAL_MS - 1
        repeat(5) { assertNull(preview.admit(player) { autoReliable }) }
        assertEquals("no request for further cards on a refused account", 1, checks)
        now = DEFAULT_IPTV_PREVIEW_REFUSAL_MS
        assertNull(preview.admit(player) { autoReliable })
        assertEquals(2, checks)
        assertEquals(0, table.openCount())
    }

    @Test fun theChannelJustLeftNeverPlaysAgainWhileTheHeroStillShowsIt() {
        val left = MediaItem(id = 1, title = "One", mediaType = MediaType.TV, status = "iptv:list:1")
        val focused = MediaItem(id = 2, title = "Two", mediaType = MediaType.TV, status = "iptv:list:2")
        assertNull(homeIptvPreviewItemId(isMobile = false, hero = left, focused = focused))
        assertNull(homeIptvPreviewItemId(isMobile = false, hero = left, focused = null))
        assertEquals(2, homeIptvPreviewItemId(isMobile = false, hero = focused, focused = focused))
        assertEquals("a phone has no focused card", 1, homeIptvPreviewItemId(isMobile = true, hero = left, focused = null))
    }

    @Test fun leavingALimitedPreviewStopsItsStreamAndClosesItsSession() = runTest {
        val table = table()
        val preview = HomeIptvPreviewSessions(table) { IptvAccountUsage(0, 1) }
        val session = preview.admit(player) { autoReliable }!!.session!!
        assertEquals(1, table.openCount(alice))
        assertTrue("a session always stops on leave", preview.leave(player, stopOnLeave = false))
        verifyOrder {
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
        }
        assertTrue(session.isClosed)
        assertEquals(0, table.openCount(alice))
    }

    @Test fun noLimitKeepsTodaysUntaggedPreview() = runTest {
        val table = table()
        val preview = HomeIptvPreviewSessions(table, checkAccount = noPanel)
        assertNull(preview.admit(player) { ResolvedIptvChannelPolicy(null) }!!.session)
        assertFalse("pauses as today", preview.leave(player, stopOnLeave = false))
        verify(exactly = 0) { player.stop() }
        assertEquals(0, table.openCount())
    }

    @Test fun unknownOwnersAndUnresponsivePanelsDoNotPreview() = runTest {
        val table = table()
        var checks = 0
        val preview = HomeIptvPreviewSessions(table) {
            checks++
            delay(10_000)
            IptvAccountUsage(0, 1)
        }
        assertNull(preview.admit(player) { null })
        assertNull(preview.admit(player) { autoReliable })
        assertEquals(1, checks)
        assertEquals(0, table.openCount())
    }

    @Test fun anAccountWithNoPanelToAskPreviewsAsThisDevicesOnlyStream() = runTest {
        val table = table()
        val preview = HomeIptvPreviewSessions(table, checkAccount = noPanel)
        val session = preview.admit(player) { autoUnknown }!!.session!!
        assertEquals("counted like any playback", 1, table.openCount(alice))
        assertTrue("stops rather than pauses", preview.leave(player, stopOnLeave = true))
        assertTrue(session.isClosed)
        session.close().join()

        val m3u = IptvProviderAccount.m3u("http://lists.test/playlist.m3u")!!
        val m3uAuto = ResolvedIptvChannelPolicy(iptvStreamPolicy(m3u, IptvConnectionLimit.AUTO, null))
        val lists = HomeIptvPreviewSessions(table, checkAccount = noPanel)
        assertNotNull("a plain M3U has no panel at all", lists.admit(player) { m3uAuto }!!.session)
        assertEquals(1, table.openCount(m3u))
    }

    @Test fun anXtreamLoginNeverReadBeforeIsAskedTheFirstTimeToo() = runTest {
        val table = table()
        var now = 0L
        var checks = 0
        var usage: IptvAccountUsage? = IptvAccountUsage(1, 1)
        val preview = HomeIptvPreviewSessions(table, { now }) { checks++; usage }
        assertNull("someone else is watching", preview.admit(player) { autoUnread })
        assertEquals(1, checks)
        now += DEFAULT_IPTV_PREVIEW_REFUSAL_MS
        usage = null
        assertNull("no answer confirms nothing", preview.admit(player) { autoUnread })
        now += DEFAULT_IPTV_PREVIEW_REFUSAL_MS
        usage = IptvAccountUsage(0, 1)
        assertNotNull(preview.admit(player) { autoUnread }!!.session)
        assertEquals(3, checks)
        assertEquals(1, table.openCount(alice))
    }

    @Test fun onlyALoginNeverReadIsAskedForItsAllowanceAndTheAnswerCounts() = runTest {
        var asked = 0
        val one = ResolvedIptvChannelPolicy(iptvStreamPolicy(alice, IptvConnectionLimit.ONE, null, unansweredPanel = true))
        for (known in listOf(autoReliable, autoUnknown, one, ResolvedIptvChannelPolicy(null), null)) {
            assertEquals(known, homeIptvPreviewPolicy({ known }) { asked++ })
        }
        assertEquals(0, asked)
        var stored = autoUnread
        assertEquals(autoReliable, homeIptvPreviewPolicy({ stored }) { asked++; stored = autoReliable })
        assertEquals(1, asked)
    }

    @Test fun theSwitchOffLeavesNoCardAllowedToPlay() = runTest {
        val gate = readHomeIptvPreviewGate(1) { null }
        assertFalse(gate.allows(1))
        assertTrue("one that plays stops", gate.stopOnLeave)
        assertNull(homeIptvPreviewUrl(1, gate) { "http://cdn.test/1.ts" })
    }

    @Test fun anAccountWithNoPanelDoesNotPreviewBesideOtherPlayback() = runTest {
        val table = table()
        val preview = HomeIptvPreviewSessions(table, checkAccount = noPanel)
        val playback = mutableListOf(table.open(alice, 2))
        assertNull("Auto counts one stream", preview.admit(player) { autoUnknown })
        playback += table.open(alice, 2)
        assertNull(preview.admit(player) { twoUnknown })
        assertTrue(playback.none { it.isClosed })
        assertEquals(2, table.openCount(alice))
    }

    @Test fun anAddonPreviewIsStoppedOnLeaveWithoutASession() = runTest {
        val addon = ResolvedIptvChannelPolicy(limit = null, stopsOnLeave = true)
        val preview = HomeIptvPreviewSessions(table(), checkAccount = noPanel)
        assertNull(preview.admit(player) { addon }!!.session)
        assertTrue(readHomeIptvPreviewGate(1) { addon }.stopOnLeave)
        assertFalse(readHomeIptvPreviewGate(1) { ResolvedIptvChannelPolicy(null) }.stopOnLeave)
    }

    @Test fun anExplicitLimitOfOneNeverPreviews() = runTest {
        val table = table()
        val one = ResolvedIptvChannelPolicy(iptvStreamPolicy(alice, IptvConnectionLimit.ONE, null))
        assertNull(HomeIptvPreviewSessions(table, checkAccount = noPanel).admit(player) { one })
        assertEquals(0, table.openCount())
    }

    @Test fun aRecentlyClosedSessionDoesNotBypassAFullAccountCheck() = runTest {
        val table = table()
        table.open(alice, 1).close().join()
        assertFalse(table.isColdStart(alice))
        var checks = 0
        val preview = HomeIptvPreviewSessions(table) { checks++; IptvAccountUsage(1, 1) }
        assertNull(preview.admit(player) { autoReliable })
        assertEquals(1, checks)
        assertEquals(0, table.openCount())
    }

    @Test fun playbackTakingTheLastSlotDuringTheCheckWinsOverThePreview() = runTest {
        val table = table()
        val playback = table.open(alice, 1)
        val preview = HomeIptvPreviewSessions(table, checkAccount = { error("local slot is occupied") })
        assertNull(preview.admit(player) { autoReliable })
        assertFalse(playback.isClosed)
        playback.close().join()
        val racedPlayback = HomeIptvPreviewSessions(table) {
            table.open(alice, 1)
            IptvAccountUsage(0, 1)
        }
        assertNull(racedPlayback.admit(player) { autoReliable })
        assertEquals(1, table.openCount(alice))
    }
}

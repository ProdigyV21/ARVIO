package com.arflix.tv.ui.screens.tv.live

import androidx.compose.ui.graphics.Color
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideSurfaceStateTest {
    private val hour = 3_600_000L
    private val base = 1_800_000_000_000L - 1_800_000_000_000L % (24 * hour)
    private fun at(h: Int, m: Int = 0) = base + h * hour + m * GuideMinuteMs
    private val now = at(20, 24)

    private fun channel(id: String, name: String = id, catchupDays: Int = 0, xtream: Int? = null) = EnrichedChannel(
        IptvChannel(id, name, "https://example.com/$id", "Group", catchupDays = catchupDays, xtreamStreamId = xtream),
        number = 1, country = null, genre = Genre.General, quality = Quality.HD, lang = "", brandBg = Color.Black, brandFg = Color.White, isAdult = false)
    private fun show(title: String, start: Long, end: Long) = IptvProgram(title, startUtcMillis = start, endUtcMillis = end)
    private fun guide(vararg shows: IptvProgram) = IptvNowNext(upcoming = shows.toList())

    private val channels = (0 until 40).map { channel("c$it") }
    private val guides = mapOf(
        "c0" to guide(show("Past", at(19), at(20, 20)), show("On air", at(20, 20), at(21, 15)), show("Next", at(21, 15), at(22)), show("Late", at(22), at(23))),
        "c1" to guide(show("Long", at(20), at(23)), show("Night", at(23), at(24))),
        "c2" to guide(show("Early", at(19), at(20, 10)), show("Tonight", at(21), at(22))),
    )
    private fun content(list: List<EnrichedChannel> = channels, key: String = "all", time: Long = now, data: Map<String, IptvNowNext> = guides) =
        GuideContent(list, key, time, { data[it.id] }, emptySet(), emptySet(), { false }, null)

    private fun state() = GuideSurfaceState(now).apply { update(content(), "c0") }
    private val GuideSurfaceState.title get() = selection()?.program?.title

    @Test fun `a channel without a guide is one open cell that can be watched`() {
        val cell = guideCells(channel("x"), null, now).single()
        assertNull(cell.program)
        assertTrue(cell.live && cell.focusable)
    }

    @Test fun `a hole in the guide is only open around now`() {
        val cells = guideCells(channel("x"), guides["c2"], now)
        assertEquals(listOf("Early", null, "Tonight"), cells.map { it.program?.title })
        assertEquals(at(20, 10) to at(21), cells[1].start to cells[1].end)
        assertEquals(1, cells.count { it.live })
    }

    @Test fun `earlier programmes need an archive the provider confirms`() {
        assertFalse(guideCells(channel("x", xtream = 5), guides["c0"], now).first().focusable)
        assertTrue(guideCells(channel("x", catchupDays = 3), guides["c0"], now).first().focusable)
    }

    @Test fun `Up and Back leave a group without channels`() {
        val state = state()
        state.moveLater()
        state.update(content(list = emptyList(), key = "empty"), null)
        assertFalse(state.moveRows(-1))
        assertTrue(state.moveRows(1))
        assertFalse(state.moveEarlier())
        assertFalse(state.backToNow())
    }

    @Test fun `right goes later and left ends at now`() {
        val state = state()
        assertEquals("On air", state.title)
        state.moveLater()
        assertEquals("Next", state.title)
        state.moveLater()
        state.moveLater()
        assertEquals("Late", state.title)
        assertTrue(state.moveEarlier() && state.moveEarlier())
        assertEquals("On air", state.title)
        // Nothing earlier: the page opens the category menu.
        assertFalse(state.moveEarlier())
    }

    @Test fun `up and down stay in the time column`() {
        val state = state()
        state.moveLater()
        state.moveLater()
        assertEquals("Late", state.title)
        val view = state.viewStart
        state.moveRows(1)
        assertEquals("Long", state.title)
        assertEquals(view, state.viewStart)
        state.moveRows(1)
        assertEquals("Tonight", state.title)
        state.moveRows(-2)
        assertEquals("Late", state.title)
        assertTrue(state.backToNow())
        assertEquals("On air", state.title)
        assertFalse(state.backToNow())
    }

    @Test fun `left on a long programme that is on air first returns to now`() {
        val state = state()
        state.moveLater()
        state.moveLater()
        state.moveRows(1)
        assertTrue(state.moveEarlier())
        assertEquals(guideHalfHour(now), state.viewStart)
        assertFalse(state.moveEarlier())
    }

    @Test fun `the list only moves near its edge and stops at both ends`() {
        val state = state()
        repeat(6) { state.moveRows(1) }
        assertEquals(0, state.top)
        state.moveRows(1)
        assertEquals(1, state.top)
        assertTrue(state.moveRows(100))
        assertEquals(39 to 32, state.row to state.top)
        assertTrue(state.moveRows(1))
        state.moveRows(-39)
        assertEquals(0 to 0, state.row to state.top)
        assertFalse(state.moveRows(-1))
    }

    @Test fun `new or removed channels leave the cursor on its channel`() {
        val state = state()
        state.moveRows(10)
        val top = state.top
        state.update(content(listOf(channel("new1"), channel("new2")) + channels), "c0")
        assertEquals("c10", state.selection()?.channel?.id)
        assertEquals(top + 2, state.top)
        state.update(content(channels.filter { it.id != "c10" }), "c0")
        assertEquals(12, state.row)
    }

    @Test fun `every group keeps its own place`() {
        val state = state()
        state.moveRows(20)
        state.update(content(channels.takeLast(5), key = "news"), null)
        assertEquals("c35", state.selection()?.channel?.id)
        state.update(content(), null)
        assertEquals("c20", state.selection()?.channel?.id)
    }

    @Test fun `a channel that is not loaded yet gets the cursor when it arrives`() {
        val state = GuideSurfaceState(now).apply { update(content(channels.take(10)), "c0") }
        state.jumpTo("c30")
        assertEquals(0, state.row)
        state.update(content(), "c0")
        assertEquals(30, state.row)
    }

    @Test fun `the start channel is followed until the viewer moves`() {
        val state = GuideSurfaceState(now).apply { update(content(), null) }
        state.update(content(), "c12")
        assertEquals(12, state.row)
        state.moveRows(1)
        state.update(content(), "c3")
        assertEquals(13, state.row)
    }

    @Test fun `the timeline moves along with the clock`() {
        val state = state()
        state.update(content(time = at(20, 31)), "c0")
        assertEquals(at(20, 30), state.viewStart)
        assertEquals("On air", state.title)
        state.update(content(time = at(21, 16)), "c0")
        assertEquals("Next", state.title)
    }

    @Test fun `a refresh with the same programmes keeps the drawn row`() {
        val state = state()
        val before = state.cells(channels[0])
        state.update(content(data = guides.mapValues { (_, value) -> value.copy() }), "c0")
        assertSame(before, state.cells(channels[0]))
    }

    @Test fun `names lose the country and the quality`() {
        assertEquals("NPO 1", guideName("NL| NPO 1 HD").text)
        assertEquals("HD", guideName("NL| NPO 1 HD").tag)
        assertEquals("BVN", guideName("NL - BVN [FHD]").text)
        assertEquals("Eurosport 1", guideName("UK: Eurosport 1 4K HEVC").text)
        assertEquals("4K HEVC", guideName("UK: Eurosport 1 4K HEVC").tag)
        assertEquals("MTV: Hits", guideName("MTV: Hits").text)
        assertEquals("RTL 4", guideName("RTL 4").text)
        assertEquals("HD", guideName("HD").text)
        assertEquals("NL|", guideName("NL|").text)
    }
}

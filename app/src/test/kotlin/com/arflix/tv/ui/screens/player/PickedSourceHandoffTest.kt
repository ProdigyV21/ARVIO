package com.arflix.tv.ui.screens.player

import com.arflix.tv.data.model.StreamBehaviorHints
import com.arflix.tv.data.model.StreamSource
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PickedSourceHandoffTest {
    private fun stream(name: String, url: String?, filename: String? = null) = StreamSource(
        source = name,
        addonName = "Addon",
        quality = "1080p",
        size = "",
        url = url,
        behaviorHints = StreamBehaviorHints(notWebReady = true, filename = filename),
    )

    private val hls = stream("hls", "https://addon.example/play/a1", "Movie.mkv|^|1080pHLSBluRay")
    private val mp4 = stream("mp4", "https://addon.example/play/b2")
    private val noUrl = stream("pending", null)

    @After
    fun tearDown() = PickedSourceHandoff.clear()

    @Test
    fun `the picked source keeps its hints and its list`() {
        PickedSourceHandoff.put(hls, listOf(mp4, hls, noUrl), nowMs = 1_000L)
        val picked = PickedSourceHandoff.take(" https://addon.example/play/a1 ", nowMs = 2_000L)!!
        assertSame(hls, picked.stream)
        assertEquals(listOf(mp4, hls), picked.streams)
        assertTrue(streamHintsDeclareHls(picked.stream.url!!, picked.stream))
    }

    @Test
    fun `a handoff is taken once`() {
        PickedSourceHandoff.put(hls, listOf(hls, mp4), nowMs = 0L)
        PickedSourceHandoff.take(hls.url, nowMs = 0L)
        assertNull(PickedSourceHandoff.take(hls.url, nowMs = 0L))
    }

    @Test
    fun `another url or a stale handoff is ignored`() {
        PickedSourceHandoff.put(hls, listOf(hls, mp4), nowMs = 0L)
        assertNull(PickedSourceHandoff.take(mp4.url, nowMs = 0L))
        PickedSourceHandoff.put(hls, listOf(hls, mp4), nowMs = 0L)
        assertNull(PickedSourceHandoff.take(hls.url, nowMs = PickedSourceHandoff.MAX_AGE_MS + 1))
    }

    @Test
    fun `a picked source missing from the list is put first`() {
        PickedSourceHandoff.put(hls, listOf(mp4), nowMs = 0L)
        assertEquals(listOf(hls, mp4), PickedSourceHandoff.take(hls.url, nowMs = 0L)!!.streams)
    }

    @Test
    fun `the resolved copy replaces the picked entry in place`() {
        PickedSourceHandoff.put(hls, listOf(mp4, hls), nowMs = 0L)
        val picked = PickedSourceHandoff.take(hls.url, nowMs = 0L)!!
        val resolved = hls.copy(url = "https://cdn.example/master.m3u8")
        assertEquals(listOf(mp4, resolved), pickedSourceListFor(picked, resolved))
    }
}

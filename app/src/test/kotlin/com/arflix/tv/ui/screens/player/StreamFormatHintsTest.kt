package com.arflix.tv.ui.screens.player

import com.arflix.tv.data.model.StreamBehaviorHints
import com.arflix.tv.data.model.StreamSource
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamFormatHintsTest {
    private val proxyUrl = "https://addon.example/play/AbC123?psig=1.x%3Ay"

    private fun stream(filename: String? = null, description: String? = null) = StreamSource(
        source = "src",
        addonName = "Addon",
        quality = "1080p",
        size = "",
        url = proxyUrl,
        behaviorHints = StreamBehaviorHints(notWebReady = true, filename = filename),
        description = description,
    )

    @Test
    fun `format tag after the filename separator marks an extensionless link as hls`() {
        val s = stream(filename = "Movie.2160p.UHD.BluRay.x265.mkv|^|1080pHLSBluRayHEVC~1.9Mbps.pad-Src")
        assertTrue(streamHintsDeclareHls(proxyUrl, s))
    }

    @Test
    fun `hls as a word in the description counts`() {
        val s = stream(description = "Movie (1994)\n4K • HLS • BluRay • HEVC\nSource: X")
        assertTrue(streamHintsDeclareHls(proxyUrl, s))
    }

    @Test
    fun `progressive sources stay progressive`() {
        assertFalse(streamHintsDeclareHls(proxyUrl, stream(
            filename = "Movie.1080p.BluRay.H264.mp4|^|1080pMP4BluRayx264~2.6Mbps.pad-Src",
            description = "Movie\n1080p • MP4 • BluRay"
        )))
        assertFalse(streamHintsDeclareHls(proxyUrl, stream(filename = "Movie.HLS.Edition.mkv")))
        assertFalse(streamHintsDeclareHls(proxyUrl, stream(description = "HLS and MKV mirror")))
        assertFalse(streamHintsDeclareHls(proxyUrl, null))
    }

    @Test
    fun `a link with a file extension is never overridden`() {
        val s = stream(filename = "x|^|1080pHLS", description = "• HLS •")
        assertFalse(streamHintsDeclareHls("https://cdn.example/movie.mkv", s))
    }
}

package com.arflix.tv.util

import com.arflix.tv.data.api.StremioStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoResolutionTest {
    @Test fun aRemasterFrom4kKeepsItsOwnSize() {
        listOf(
            "Fixture.1940.RM4k.1080p.BluRay.x265.mkv",
            "Fixture 1940 4K Remastered 1080p BluRay",
            "Fixture.1940.4K.Restoration.1080p.mkv",
            "Fixture (Mastered in 4K) 1080p",
            "Fixture.1999.1080p.UHD.BluRay.x265.mkv"
        ).forEach { assertEquals(it, "1080p", videoResolution(it)) }
        assertEquals("720p", videoResolution("Fixture.4K.Remaster.720p.mkv"))
    }

    @Test fun real4kIsStill4k() {
        listOf(
            "Fixture.2160p.WEB-DL.mkv", "Fixture 4K HDR", "[4K]", "4k DV", "4KLight", "Fixture.RM4K.2160p.mkv",
            "Fixture.4K.Remastered.mkv", "Fixture.UHD.BluRay.REMUX.mkv", "3840x2160", "Torrentio\n4k HDR", "2160P"
        ).forEach { assertEquals(it, "4K", videoResolution(it)) }
    }

    @Test fun otherSizesAndPlainText() {
        assertEquals("1080p", videoResolution("Fixture.1080P.mkv"))
        assertEquals("480p", videoResolution("480p"))
        assertNull(videoResolution("Fixture.RM4k.BluRay.mkv"))
        assertNull(videoResolution("Unknown"))
        assertNull(videoResolution("Fixture 21600"))
    }

    @Test fun addonStreamsUseTheSameRule() {
        assertEquals("1080p", StremioStream(name = "Addon", title = "Fixture.RM4k.1080p.BluRay.mkv").getQuality())
        assertEquals("4K", StremioStream(name = "Addon\n4K", title = "Fixture.mkv").getQuality())
        assertEquals("WEB", StremioStream(title = "Fixture\nWEB").getQuality())
    }
}

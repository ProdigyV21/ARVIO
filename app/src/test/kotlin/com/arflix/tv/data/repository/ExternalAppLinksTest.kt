package com.arflix.tv.data.repository

import com.arflix.tv.data.api.StremioStream
import com.arflix.tv.ui.components.sourceAttributionLabels
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalAppLinksTest {
    // As WatchHub answers.
    private val primeVideo = Gson().fromJson(
        """{"name":"Amazon Prime Video","title":"Subscription, Rent, Buy",
            "externalUrl":"https://app.primevideo.com/detail?gti=amzn1.dv.gti.1",
            "rokuUrl":"launch/13?contentID=amzn1.dv.gti.1&MediaType=movie",
            "androidUrl":"https://app.primevideo.com/detail?gti=amzn1.dv.gti.1",
            "androidTvUrl":"intent://app.primevideo.com/watch?asin=amzn1.dv.gti.1&time=0#Intent;package=com.amazon.amazonvideo.livingroom;scheme=https;end",
            "fireTvUrl":"intent://com.amazon.tv.launcher/detail?provider=aiv#Intent;package=com.amazon.tv.launcher;scheme=amzn;end",
            "vidaaOsUrl":null}""",
        StremioStream::class.java
    )

    private fun links(vararg streams: StremioStream) = externalAppLinks(streams.toList(), "watchhub", "WatchHub")

    @Test
    fun `a link to another app is not a playable source`() {
        assertNull(primeVideo.getStreamUrl())
        assertFalse(primeVideo.hasPlayableLink())
        val link = links(primeVideo).single()
        assertTrue(link.opensOtherApp)
        assertEquals("Amazon Prime Video", link.title)
        assertEquals("Subscription, Rent, Buy", link.message)
    }

    @Test
    fun `playable sources are not links`() {
        val direct = primeVideo.copy(url = "https://example.com/video")
        val torrent = primeVideo.copy(infoHash = "0123456789012345678901234567890123456789")
        val videoFile = StremioStream(name = "File", externalUrl = "https://example.com/a/video.mkv?key=1")
        assertEquals(emptyList<AddonNotice>(), links(direct, torrent, videoFile))
        assertEquals("https://example.com/a/video.mkv?key=1", videoFile.getStreamUrl())
    }

    @Test
    fun `a site whose name ends like a video file is a web page`() {
        val site = StremioStream(name = "Site", externalUrl = "https://example.mov")
        assertNull(site.getStreamUrl())
        assertEquals(1, links(site).size)
    }

    @Test
    fun `an empty url does not hide the link`() {
        assertEquals(1, links(primeVideo.copy(url = "")).size)
    }

    @Test
    fun `github pages stay out of the list`() {
        val statistics = StremioStream(name = "Statistics", externalUrl = "https://github.com/Viren070/AIOStreams")
        assertEquals(emptyList<AddonNotice>(), links(statistics))
    }

    @Test
    fun `a tv tries the links of its apps before the web page`() {
        val notices = links(primeVideo)
        val tvRow = addonNoticeRows(notices, "Opens in its own app", isTv = true).single()
        val phoneRow = addonNoticeRows(notices, "Opens in its own app", isTv = false).single()
        assertEquals(listOf(primeVideo.androidTvUrl, primeVideo.fireTvUrl, primeVideo.externalUrl), externalLinksOf(tvRow))
        assertEquals(listOf(primeVideo.externalUrl), externalLinksOf(phoneRow))
        assertEquals(listOf("Subscription, Rent, Buy", "Opens in its own app"), sourceAttributionLabels(tvRow, "WatchHub"))
        assertTrue(isExternalLinkRow(tvRow))
        assertFalse(isAddonNoticeRow(tvRow))
    }

    @Test
    fun `messages keep their own row`() {
        val message = AddonNotice("aio", "AIOStreams", "Comet", "Invalid API key")
        val row = addonNoticeRows(listOf(message), "Opens in its own app", isTv = true).single()
        assertTrue(isAddonNoticeRow(row))
        assertEquals(emptyList<String>(), externalLinksOf(row))
    }
}

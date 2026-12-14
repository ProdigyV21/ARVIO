package com.arflix.tv.data.repository

import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.AddonCatalogExtra
import com.arflix.tv.data.model.AddonManifest
import com.arflix.tv.data.model.AddonResource
import com.arflix.tv.data.model.AddonType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonLiveChannelsTest {
    private val paging = listOf(AddonCatalogExtra("search"), AddonCatalogExtra("skip"))
    private fun addon(
        catalogs: List<AddonCatalog>,
        streamTypes: List<String> = listOf("movie", "series", "tv"),
        enabled: Boolean = true,
    ) = Addon(
        id = "com.example.live", name = "Example Live", version = "1.0.0", description = "",
        isInstalled = true, isEnabled = enabled, type = AddonType.CUSTOM,
        url = "https://addon.example/token/manifest.json",
        manifest = AddonManifest(
            id = "com.example.live", name = "Example Live", version = "1.0.0",
            types = listOf("movie", "series", "tv"),
            resources = listOf(AddonResource("stream", streamTypes), AddonResource("catalog", listOf("tv"))),
            catalogs = catalogs,
        ),
    )

    @Test
    fun `tv catalogs of an add-on that streams tv are channel catalogs`() {
        val channels = AddonCatalog("tv", "live-channels", "Channels - TV", extra = paging)
        val movies = AddonCatalog("movie", "top", "Top movies")
        val needsSearch = AddonCatalog("tv", "search", "Search", extra = listOf(AddonCatalogExtra("search", isRequired = true)))
        assertEquals(listOf(channels), AddonLiveChannels.channelCatalogs(addon(listOf(channels, movies, needsSearch))))
        assertTrue(AddonLiveChannels.channelCatalogs(addon(listOf(channels), streamTypes = listOf("movie"))).isEmpty())
        assertTrue(AddonLiveChannels.channelCatalogs(addon(listOf(channels), enabled = false)).isEmpty())
    }

    @Test
    fun `channel catalogs stay out of Home rows and the Library lists`() {
        val channels = AddonCatalog("tv", "live-channels", "NL Nederland HD - TV", extra = paging)
        val movies = AddonCatalog("movie", "top", "Top movies")
        val pengu = addon(listOf(channels, movies))
        assertTrue(AddonLiveChannels.isChannelCatalog(pengu, channels))
        assertFalse(AddonLiveChannels.isChannelCatalog(pengu, movies))
        // Without tv streams the add-on's tv catalog is no Live TV source, so it may stay a list.
        assertFalse(AddonLiveChannels.isChannelCatalog(addon(listOf(channels), streamTypes = listOf("movie")), channels))
    }

    @Test
    fun `round the clock items are channels and dated items are events`() {
        assertTrue(AddonLiveChannels.isChannelItem("pp-live:a1_1", "📺 NL┃ NPO 1 HD", "24/7", null, "Broadcasting 24/7"))
        assertTrue(AddonLiveChannels.isChannelItem("ch:bbc1", "BBC One", null, null, null))
        assertFalse(AddonLiveChannels.isChannelItem("pp-live:a2_9", "🔴 LIVE: ITALIA vs BRASIL", "Dec 7, 14:45", null, "Kickoff: Dec 7, 14:45"))
        assertFalse(AddonLiveChannels.isChannelItem("ev:1", "Final", null, null, "Kickoff: Dec 7, 16:00"))
        assertFalse(AddonLiveChannels.isChannelItem("ev:2", "Game", "LIVE", null, null))
        assertFalse(AddonLiveChannels.isChannelItem("ev:3", "Game", null, "2026-12-07T15:00:00Z", null))
        assertFalse(AddonLiveChannels.isChannelItem("leaf:1", "Leaf", "24/7", null, null))
        assertFalse(AddonLiveChannels.isChannelItem("", "No id", "24/7", null, null))
        assertFalse(AddonLiveChannels.isChannelItem("pp-live:a1_1332", "📺 ☰☰☰☰ NL┃ FILM EN SERIE PAKKET HD ☰☰☰☰", "24/7", null, null))
        assertFalse(AddonLiveChannels.isChannelItem("x:1", "#### SPORT ####", null, null, null))
        assertTrue(AddonLiveChannels.isChannelItem("x:2", "NL| RTL 4 HD", "24/7", null, null))
    }

    @Test
    fun `names lose decoration and use a plain bar after the country`() {
        assertEquals("NL| NPO 1 HD", AddonLiveChannels.cleanName("📺 NL┃ NPO 1 HD"))
        assertEquals("[FR] MELODY", AddonLiveChannels.cleanName("📺 [FR] MELODY"))
        assertEquals("BBC One", AddonLiveChannels.cleanName("BBC One"))
        assertEquals("NL| NEDERLAND HD", AddonLiveChannels.groupFor(listOf("📺 NL┃ NEDERLAND HD"), AddonCatalog("tv", "x", "Ignored - TV")))
        assertEquals("NL Nederland 4K Ultra", AddonLiveChannels.groupFor(null, AddonCatalog("tv", "x", "NL Nederland 4K Ultra - TV")))
        assertEquals("Channels", AddonLiveChannels.groupFor(emptyList(), AddonCatalog("tv", "x", "Channels - TV")))
    }

    @Test
    fun `stream markers round trip ids with colons and slashes`() {
        val marker = AddonLiveChannels.streamMarker("com.penguplay", "tv", "pp-live:pengutv~a1_701736/x")
        assertEquals(
            AddonLiveChannels.Marker("com.penguplay", "tv", "pp-live:pengutv~a1_701736/x"),
            AddonLiveChannels.parseStreamMarker(marker),
        )
        assertNull(AddonLiveChannels.parseStreamMarker("https://example.com/live/1.m3u8"))
    }

    @Test
    fun `channel ids carry the add-on source like playlist ids`() {
        val source = AddonLiveChannels.playlistId("com.PenguPlay")
        assertEquals("addon~com.penguplay", source)
        val id = AddonLiveChannels.channelId(source, "pp-live:pengutv~a1_1")
        assertEquals(source, id.substringBefore(':'))
        assertTrue(AddonLiveChannels.isAddonChannelId(id))
        assertFalse(AddonLiveChannels.isAddonChannelId("list_1:abc"))
    }

    @Test
    fun `quality comes from the channel name`() {
        assertEquals("4K", AddonLiveChannels.qualityLabel("NL| CANAL+ ACTION 4K"))
        assertEquals("HD", AddonLiveChannels.qualityLabel("NL| NPO 1 HD"))
        assertNull(AddonLiveChannels.qualityLabel("BBC One"))
    }
}

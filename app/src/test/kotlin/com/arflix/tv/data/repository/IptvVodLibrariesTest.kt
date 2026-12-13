package com.arflix.tv.data.repository

import com.arflix.tv.data.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which IPTV sources the Library offers as their own movie / series library (#1176). */
class IptvVodLibrariesTest {

    @Test fun `xtream playlists and stalker portals become libraries per media type`() {
        val xtream = IptvPlaylistEntry(
            id = "x", name = "My Provider",
            m3uUrl = "http://panel.example:8080/get.php?username=u&password=p&type=m3u_plus"
        )
        val seriesOnly = xtream.copy(
            id = "y", name = "Second",
            m3uUrl = "http://other.example/get.php?username=a&password=b", importVod = false
        )
        val plainM3u = IptvPlaylistEntry(id = "z", name = "Plain", m3uUrl = "https://lists.example/tv.m3u")
        val disabled = xtream.copy(id = "off", m3uUrl = "http://off.example/get.php?username=c&password=d", enabled = false)
        val portal = StalkerPortalEntry(
            id = "s", name = "Portal", portalUrl = "http://portal.example/c/",
            macAddress = "00:1A:79:00:00:01", importSeries = false
        )
        val config = IptvConfig(
            m3uUrl = xtream.m3uUrl,
            playlists = listOf(xtream, seriesOnly, plainM3u, disabled),
            stalkerPortals = listOf(portal)
        )

        val libraries = newRepository().vodLibrariesOf(config)

        assertEquals(
            listOf(
                IptvRepository.VodLibrary("iptv_playlist:x", "My Provider", MediaType.MOVIE),
                IptvRepository.VodLibrary("iptv_playlist:x", "My Provider", MediaType.TV),
                IptvRepository.VodLibrary("iptv_playlist:y", "Second", MediaType.TV),
                IptvRepository.VodLibrary("iptv_stalker:s", "Portal", MediaType.MOVIE)
            ),
            libraries
        )
    }

    private fun newRepository(): IptvRepository = IptvRepository(
        io.mockk.mockk(relaxed = true),
        io.mockk.mockk(relaxed = true),
        io.mockk.mockk(relaxed = true),
        io.mockk.mockk(relaxed = true)
    )
}

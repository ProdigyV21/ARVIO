package com.arflix.tv.remote

import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.Episode
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.CatalogRepository
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.KidsContentFilter
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.TraktRepository
import com.arflix.tv.data.repository.WatchlistRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteBrowserTest {
    @Test
    fun `no list carries the key to a home server`() = runBlocking {
        val picture = "https://plex.example/library/1?X-Plex-Token=secret"
        val film = MediaItem(id = 1, title = "Dune", image = picture, backdrop = "https://ann:secret@nas.example/1.jpg", mediaType = MediaType.TV)
        val media = mockk<MediaRepository> {
            coEvery { getHomeCategories() } returns listOf(Category("trending", "Trending", listOf(film)))
            coEvery { search(any()) } returns listOf(film)
            coEvery { getSeasonEpisodes(1, 1) } returns listOf(Episode(1, 1, 1, "Dune", stillPath = picture))
            coEvery { getTvDetails(1) } returns film
        }
        val iptv = mockk<IptvRepository>(relaxed = true) {
            every { observeFavoriteChannels() } returns flowOf(emptyList())
            every { observeHiddenGroups() } returns flowOf(emptyList())
            every { observeLockedGroups() } returns flowOf(emptyList())
            coEvery { getMemoryCachedSnapshot() } returns null
        }
        coEvery { iptv.pagedSearchChannels(any(), any()) } returns listOf(IptvChannel("m3u:1", "Dune", "http://tv.example/1", "News", logo = picture))
        val kids = mockk<KidsContentFilter> {
            coEvery { activeLevel() } returns null
            coEvery { isAllowed(any(), any()) } returns true
            every { state } returns MutableStateFlow(KidsContentFilter.State(null, "US", emptyMap()))
            every { filter(any(), any()) } answers { firstArg() }
        }
        val watchlist = mockk<WatchlistRepository> { coEvery { getLocalWatchlistItems() } returns listOf(film) }
        val browser = RemoteBrowser({ media }, { mockk<CatalogRepository>(relaxed = true) }, { mockk<TraktRepository>(relaxed = true) }, { watchlist }, { iptv }, { kids })
        val asked = mapOf("q" to "dune", "id" to "1", "season" to "1")
        for (list in listOf("home", "search", "episodes", "channels")) {
            val answer = browser.browse(list, asked::get).toString()
            assertTrue("$list: $answer", "Dune" in answer)
            assertFalse("$list: $answer", "secret" in answer)
        }
    }
}

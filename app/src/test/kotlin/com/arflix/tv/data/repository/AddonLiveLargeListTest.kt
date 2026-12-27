package com.arflix.tv.data.repository

import android.app.Application
import com.arflix.tv.data.api.StremioCatalogResponse
import com.arflix.tv.data.api.StremioMetaPreview
import com.arflix.tv.data.api.StreamApi
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.AddonCatalogExtra
import com.arflix.tv.data.model.AddonManifest
import com.arflix.tv.data.model.AddonResource
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.data.model.IptvChannel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Add-ons with far more channels than one page: issue 1233, where a list ended at 5,000. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class AddonLiveLargeListTest {
    private val source = "addon~com.example.live"
    private val everything = AddonCatalog("tv", "all", "Channels - TV", extra = listOf(AddonCatalogExtra("skip")))
    private val addon = Addon(
        id = "com.example.live", name = "Example Live", version = "1.0.0", description = "",
        isInstalled = true, isEnabled = true, type = AddonType.CUSTOM,
        url = "https://addon.example/token/manifest.json",
        manifest = AddonManifest(
            id = "com.example.live", name = "Example Live", version = "1.0.0", types = listOf("tv"),
            resources = listOf(AddonResource("stream", listOf("tv")), AddonResource("catalog", listOf("tv"))),
            catalogs = listOf(everything),
        ),
    )
    private val total = 13_050
    private fun item(index: Int) =
        StremioMetaPreview(id = "ch$index", type = "tv", name = "Channel $index", releaseInfo = "24/7", genres = listOf("Group ${index / 500}"))

    private fun repository(page: suspend (skip: Int) -> List<StremioMetaPreview>): AddonLiveChannelRepository {
        val streams = mockk<StreamRepository>()
        every { streams.installedAddons } returns flowOf(listOf(addon))
        val api = mockk<StreamApi>()
        coEvery { api.getAddonCatalog(any()) } coAnswers {
            StremioCatalogResponse(metas = page(Regex("skip=(\\d+)").find(firstArg<String>())!!.groupValues[1].toInt()))
        }
        return AddonLiveChannelRepository(RuntimeEnvironment.getApplication(), streams, api)
    }

    private fun pageOf(skip: Int) = (skip until minOf(skip + 200, total)).map(::item)

    @Test
    fun `a list of more than 5000 channels loads completely with all its groups`() = runBlocking {
        val channels = repository(::pageOf).loadChannels()
        assertEquals(total, channels.size)
        assertEquals((0 until total).map { "$source:ch$it" }, channels.map { it.id })
        assertEquals(27, channels.map { it.group }.distinct().size)
    }

    @Test
    fun `a page that fails once is asked again`() = runBlocking {
        val failures = ConcurrentHashMap<Int, AtomicInteger>()
        val repository = repository { skip ->
            if (skip == 6_000 && failures.getOrPut(skip) { AtomicInteger() }.getAndIncrement() == 0) error("502")
            pageOf(skip)
        }
        assertEquals(total, repository.loadChannels().size)
        assertEquals(2, failures.getValue(6_000).get())
        assertFalse(repository.hasIncompleteLoad())
    }

    @Test
    fun `a slow list shows its first part, keeps known channels and reports the rest`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repository = repository { skip -> if (skip >= 2_000) gate.await(); pageOf(skip) }
        repository.firstPartMs = 1_500L
        val known = listOf(IptvChannel(id = "$source:ch9000", name = "Channel 9000", streamUrl = "arvio-addon://x/tv/ch9000", group = "Group 18"))
        val part = repository.loadChannels(stored = { known })
        assertTrue("first part was ${part.size}", part.size in 200..2_001)
        assertEquals("$source:ch9000", part.last().id)
        assertFalse(repository.listsChanged.value)

        gate.complete(Unit)
        withTimeout(20_000) { repository.listsChanged.first { it } }
        assertEquals(total, repository.peekChannels(setOf(source))?.size)
        assertFalse(repository.listsChanged.value)
        assertEquals(total, repository.loadChannels().size)
    }

    @Test
    fun `an add-on that does not answer does not hold up a new list`() = runBlocking {
        val silent = addon.copy(id = "com.example.silent", url = "https://silent.example/token/manifest.json")
        val streams = mockk<StreamRepository>()
        every { streams.installedAddons } returns flowOf(listOf(silent, addon))
        val api = mockk<StreamApi>()
        coEvery { api.getAddonCatalog(any()) } coAnswers {
            val url = firstArg<String>()
            if ("silent" in url) kotlinx.coroutines.awaitCancellation()
            StremioCatalogResponse(metas = pageOf(Regex("skip=(\\d+)").find(url)!!.groupValues[1].toInt()))
        }
        val repository = AddonLiveChannelRepository(RuntimeEnvironment.getApplication(), streams, api)
        val channels = withTimeout(20_000) { repository.loadChannels(isNew = { true }) }
        assertTrue(channels.isNotEmpty())
        assertTrue(channels.all { it.id.startsWith("$source:") })
    }

    @Test
    fun `a list the channel store holds is read back from there`() = runBlocking {
        val requests = AtomicInteger()
        val repository = repository { skip -> requests.incrementAndGet(); pageOf(skip) }
        val channels = repository.loadChannels()
        val asked = requests.get()

        // Rows are missing from the store: memory stays the only complete copy.
        repository.releaseStored(channels.drop(1).mapTo(HashSet()) { it.id })
        assertFalse(repository.areStored(setOf(source)))
        repository.releaseStored(channels.mapTo(HashSet()) { it.id })
        assertTrue(repository.areStored(setOf(source)))
        assertEquals(channels, repository.loadChannels(stored = { channels }))
        assertEquals(asked, requests.get())

        // The stored rows are gone: ask the add-on again.
        repository.releaseStored(emptySet())
        assertFalse(repository.areStored(setOf(source)))
        assertNull(repository.peekChannels(setOf(source)))
        assertEquals(total, repository.loadChannels().size)
        assertTrue(requests.get() > asked)
    }

    @Test
    fun `short and lost pages do not end a catalog`() = runBlocking {
        val seen = ArrayList<String>()
        suspend fun read(page: (Int) -> List<StremioMetaPreview>?): Boolean? {
            seen.clear()
            return AddonLiveChannels.readCatalog(true, 100_000, 4, { page(it!!) }) { metas -> metas.forEach { seen += it.id!! }; seen.size }
        }
        // The add-on dropped one item from the second page.
        assertEquals(true, read { skip -> pageOf(skip).filterNot { it.id == "ch250" } })
        assertEquals(total - 1, seen.size)
        assertEquals(false, read { skip -> if (skip == 400) null else pageOf(skip) })
        assertEquals(total - 200, seen.size)
        assertNull(read { null })
        // An add-on without real paging repeats its list.
        assertEquals(true, read { pageOf(0) })
        assertEquals(200, seen.size)
    }

    @Test
    fun `a channel without a group is filed under its smallest catalog`() {
        fun entry(id: String, group: String, own: Boolean = false) =
            AddonCatalogChannel(IptvChannel(id = id, name = id, streamUrl = "x", group = group), own)
        val all = AddonCatalogChannels(listOf(entry("a", "Channels"), entry("b", "Channels"), entry("c", "News", own = true)))
        val sport = AddonCatalogChannels(listOf(entry("b", "Sport"), entry("c", "Sport")))
        val merged = AddonLiveChannels.mergeCatalogs(listOf(all, sport), 100)
        assertEquals(listOf("a" to "Channels", "b" to "Sport", "c" to "News"), merged.map { it.id to it.group })
        assertEquals(2, AddonLiveChannels.mergeCatalogs(listOf(all, sport), 2).size)
    }

    @Test
    fun `an unfinished load keeps known channels except in groups that did load`() {
        fun channel(id: String, group: String) = IptvChannel(id = id, name = id, streamUrl = "x", group = group)
        val previous = listOf(channel("1", "Sport"), channel("2", "Sport"), channel("3", "News"))
        val loaded = listOf(channel("1", "Sport"), channel("4", "Sport"))
        assertEquals(listOf("1", "4", "3"), AddonLiveChannels.keepMissing(loaded, previous, setOf("Sport")).map { it.id })
        assertEquals(listOf("1", "4", "2", "3"), AddonLiveChannels.keepMissing(loaded, previous, emptySet()).map { it.id })
    }

    @Test
    fun `favorite channels are known after a restart without loading the list`() = runBlocking {
        val requests = AtomicInteger()
        val first = repository(::pageOf)
        val channels = first.loadChannels().take(2)
        first.rememberFavorites(channels + IptvChannel(id = "list:1", name = "Playlist", streamUrl = "http://x/1", group = ""))

        val restarted = repository { skip -> requests.incrementAndGet(); pageOf(skip) }
        assertEquals(channels, restarted.rememberedFavorites(channels.map { it.id } + listOf("list:1", "$source:ch9")))
        assertEquals(0, requests.get())
    }

    @Test
    fun `a favorite of an add-on that is gone is not used`() = runBlocking {
        val gone = IptvChannel(id = "addon~gone:ch1", name = "Gone", streamUrl = "arvio-addon://gone/tv/ch1", group = "")
        val repository = repository(::pageOf)
        repository.rememberFavorites(listOf(gone))
        assertTrue(repository.rememberedFavorites(listOf(gone.id)).isEmpty())
    }
}

package com.arflix.tv.data.repository

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.api.StreamApi
import com.arflix.tv.data.api.StremioCatalogResponse
import com.arflix.tv.data.api.StremioMetaPreview
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.AddonCatalogExtra
import com.arflix.tv.data.model.AddonManifest
import com.arflix.tv.data.model.AddonResource
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.util.settingsDataStore
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** A long add-on list next to a short playlist, and on its own, across loads and restarts (issue 1233). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class AddonLiveStoredListTest {
    private val source = "addon~com.example.live"
    private val total = 13_050
    private val lastGroup = "Group 26"
    private val playlist = IptvPlaylistEntry("list_1", "Playlist", "https://example.invalid/list.m3u")
    private val addon = Addon(
        id = "com.example.live", name = "Example Live", version = "1.0.0", description = "",
        isInstalled = true, isEnabled = true, type = AddonType.CUSTOM,
        url = "https://addon.example/token/manifest.json",
        manifest = AddonManifest(
            id = "com.example.live", name = "Example Live", version = "1.0.0", types = listOf("tv"),
            resources = listOf(AddonResource("stream", listOf("tv")), AddonResource("catalog", listOf("tv"))),
            catalogs = listOf(AddonCatalog("tv", "all", "Channels - TV", extra = listOf(AddonCatalogExtra("skip")))),
        ),
    )
    private val installed = MutableStateFlow(listOf(addon))
    private lateinit var profiles: ProfileManager

    /** What one app start holds. */
    private inner class App(gate: CompletableDeferred<Unit>? = null, total: Int = this@AddonLiveStoredListTest.total) {
        val addons = AddonLiveChannelRepository(
            RuntimeEnvironment.getApplication(),
            mockk<StreamRepository> { every { installedAddons } returns installed },
            mockk<StreamApi> {
                coEvery { getAddonCatalog(any()) } coAnswers {
                    val skip = Regex("skip=(\\d+)").find(firstArg<String>())!!.groupValues[1].toInt()
                    if (skip >= 2_000) gate?.await()
                    StremioCatalogResponse(metas = (skip until minOf(skip + 200, total)).map {
                        StremioMetaPreview(id = "ch$it", type = "tv", name = "Channel $it", releaseInfo = "24/7", genres = listOf("Group ${it / 500}"))
                    })
                }
            },
        )
        val iptv = IptvRepository(
            RuntimeEnvironment.getApplication(), playlistClient(), profiles, CloudSyncInvalidationBus(),
            addonLiveChannelsProvider = dagger.Lazy { addons },
        )

        init {
            // A slow test machine must not get the first part of a list where the test expects all of it.
            addons.newListPartMs = addons.firstPartMs
        }

        fun assertHolds(playlistChannels: Int, addonChannels: Int) {
            assertEquals(playlistChannels + addonChannels, iptv.pagedChannelStoreCount())
            assertEquals(addonChannels, iptv.pagedChannelCount(source, null))
            assertEquals(50, iptv.pagedChannelCount(source, lastGroup))
        }
    }

    private fun playlistClient() = OkHttpClient.Builder().addInterceptor { chain ->
        val body = "#EXTM3U\n" + (0 until 300).joinToString("\n") {
            "#EXTINF:-1 group-title=\"News\",Playlist $it\nhttps://streams.example.invalid/$it.m3u8"
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(body.toResponseBody()).build()
    }.build()

    @Before
    fun setup() {
        val state = MutableStateFlow(emptyPreferences())
        val lock = Mutex()
        val store = object : DataStore<Preferences> {
            override val data = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                lock.withLock { transform(state.value).also { state.value = it } }
        }
        mockkStatic("com.arflix.tv.util.DataStoresKt")
        every { any<Context>().settingsDataStore } returns store
        profiles = mockk()
        every { profiles.activeProfileId } returns MutableStateFlow("main")
        every { profiles.getProfileIdSync() } returns "main"
        every { profiles.profileStringKey(any()) } answers { stringPreferencesKey("main:${firstArg<String>()}") }
        every { profiles.profileStringKeyFor(any(), any()) } answers { stringPreferencesKey("${firstArg<String>()}:${secondArg<String>()}") }
    }

    @After
    fun cleanup() = unmockkStatic("com.arflix.tv.util.DataStoresKt")

    @Test
    fun `next to a playlist every channel stays after a new visit and a restart, and goes with the add-on`() = runBlocking {
        val first = App()
        first.iptv.savePlaylists(listOf(playlist))
        val loaded = first.iptv.loadSnapshot(forcePlaylistReload = true, allowBroadShortEpg = false)
        assertEquals(300 + total, loaded.totalChannelCount)
        first.assertHolds(300, total)

        first.iptv.loadSnapshot(allowBroadShortEpg = false)
        first.assertHolds(300, total)

        // A restart holds the first rows in memory only, and asks the add-on in the background.
        val second = App()
        val warm = second.iptv.loadSnapshot(allowBroadShortEpg = false)
        assertTrue("warm window was ${warm.channels.size}", warm.channels.size < 1_000)
        second.assertHolds(300, total)
        withTimeout(30_000) { while (second.addons.peekChannels(setOf(source)) == null) delay(50) }
        second.iptv.loadSnapshot(allowBroadShortEpg = false)
        second.assertHolds(300, total)

        // Memory holds the first 240 rows of the playlist; the other 60 must survive this.
        installed.value = emptyList()
        val without = second.iptv.loadSnapshot(allowBroadShortEpg = false)
        assertEquals(300, without.channels.size)
        assertEquals(300, second.iptv.pagedChannelStoreCount())
        assertEquals(0, second.iptv.pagedChannelCount(source, null))
    }

    @Test
    fun `next to a playlist a slow list is completed by the load that follows`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val app = App(gate)
        app.addons.firstPartMs = 1_500L
        app.iptv.savePlaylists(listOf(playlist))
        val part = app.iptv.loadSnapshot(forcePlaylistReload = true, allowBroadShortEpg = false)
        assertTrue("first part was ${part.channels.size}", part.channels.size in 500..2_301)

        gate.complete(Unit)
        withTimeout(30_000) { app.iptv.observeAddonListsChanged().first { it } }
        app.iptv.loadSnapshot(allowBroadShortEpg = false)
        app.assertHolds(300, total)
    }

    @Test
    fun `without a playlist the list is stored, shows at once after a restart and goes with the add-on`() = runBlocking {
        val first = App()
        val loaded = first.iptv.loadSnapshot(forcePlaylistReload = true)
        assertEquals(total, loaded.totalChannelCount)
        first.assertHolds(0, total)
        first.iptv.loadSnapshot()
        first.assertHolds(0, total)

        // The add-on does not answer beyond its first pages: the saved list shows and stays.
        val second = App(CompletableDeferred())
        second.addons.firstPartMs = 1_500L
        val shown = ArrayList<Int>()
        val warm = second.iptv.loadSnapshot(forcePlaylistReload = true) { shown += it.size }
        assertEquals(listOf(240), shown)
        assertEquals(total, warm.totalChannelCount)
        second.assertHolds(0, total)

        installed.value = emptyList()
        assertTrue(second.iptv.loadSnapshot().channels.isEmpty())
        assertEquals(0, second.iptv.pagedChannelStoreCount())
    }

    @Test
    fun `without a playlist a short list shows at once after a restart too`() = runBlocking {
        val first = App(total = 900)
        assertEquals(900, first.iptv.loadSnapshot().channels.size)
        assertEquals(900, first.iptv.pagedChannelStoreCount())

        val second = App(total = 950)
        second.iptv.warmupFromCacheOnly()
        assertEquals(900, second.iptv.getMemoryCachedSnapshot()?.channels?.size)
        assertTrue(second.iptv.savedAddonListUnchecked)
        // Live TV asks the add-on again behind the saved list.
        assertEquals(950, second.iptv.loadSnapshot().channels.size)
        assertFalse(second.iptv.savedAddonListUnchecked)
        assertEquals(950, App(total = 950).iptv.getCachedSnapshotOrNull()?.channels?.size)

        // A profile without the add-on does not see its channels.
        installed.value = emptyList()
        val other = App(total = 950)
        other.iptv.warmupFromCacheOnly()
        assertNull(other.iptv.getMemoryCachedSnapshot())
        assertEquals(0, other.iptv.getCachedSnapshotOrNull()?.channels?.size)
    }

    @Test
    fun `with add-ons only, a restarted app knows the favorite channels before Live TV opens`() = runBlocking {
        val first = App()
        first.iptv.toggleFavoriteChannel("$source:ch7")
        first.iptv.loadSnapshot(allowBroadShortEpg = false)
        // Starred with the list in memory, and one that only the channel store still holds.
        first.iptv.setFavoriteChannel("$source:ch8", true)
        first.iptv.setFavoriteChannel("$source:ch13000", true)

        val favorites = listOf("$source:ch7", "$source:ch8", "$source:ch13000")
        val restarted = App()
        val found = HashMap<String, com.arflix.tv.data.model.IptvChannel>()
        restarted.iptv.completeAddonChannels(found, favorites + "$source:ch9" + "list_1:1")
        assertEquals(favorites.toSet(), found.keys)
        assertEquals("Channel 7", found.getValue("$source:ch7").name)
    }
}

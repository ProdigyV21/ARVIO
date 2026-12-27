package com.arflix.tv.data.repository

import android.app.Application
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.util.settingsDataStore
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.IOException
import java.net.ProtocolException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** What a second download of the channel lists does to the ones that are saved. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
class IptvListReloadTest {
    private lateinit var profiles: ProfileManager

    /** Body per host; a host that is missing does not answer. */
    private val answers = ConcurrentHashMap<String, String>()

    /** How many of the next answers of a host stop before the end. */
    private val cutsLeft = ConcurrentHashMap<String, Int>()
    private fun cutOffBody() = object : ForwardingSource(Buffer()) {
        override fun read(sink: Buffer, byteCount: Long): Long = throw ProtocolException("unexpected end of stream")
    }.buffer().asResponseBody()

    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val host = chain.request().url.host
        val body = answers[host] ?: throw IOException("no answer")
        val cut = (cutsLeft[host] ?: 0) > 0
        if (cut) cutsLeft.computeIfPresent(host) { _, left -> left - 1 }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .body(if (cut) cutOffBody() else body.toResponseBody()).build()
    }.build()

    private val one = IptvPlaylistEntry("list_a", "One", "http://one.example/list.m3u")
    private val two = IptvPlaylistEntry("list_b", "Two", "http://two.example/list.m3u")

    private fun list(host: String, count: Int) = buildString {
        append("#EXTM3U\n")
        repeat(count) { append("#EXTINF:-1 group-title=\"G${it % 5}\",$host $it\nhttp://$host/$it.ts\n") }
    }

    private fun repository() = IptvRepository(RuntimeEnvironment.getApplication(), client, profiles, CloudSyncInvalidationBus())

    @Before fun setup() {
        val state = MutableStateFlow(emptyPreferences())
        val lock = Mutex()
        val store = object : DataStore<Preferences> {
            override val data = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                lock.withLock { transform(state.value).toPreferences().also { state.value = it } }
        }
        mockkStatic("com.arflix.tv.util.DataStoresKt")
        every { any<Context>().settingsDataStore } returns store
        profiles = mockk()
        every { profiles.activeProfileId } returns MutableStateFlow("main")
        every { profiles.getProfileIdSync() } returns "main"
        every { profiles.profileStringKey(any()) } answers { stringPreferencesKey("main:${firstArg<String>()}") }
        every { profiles.profileStringKeyFor(any(), any()) } answers { stringPreferencesKey("${firstArg<String>()}:${secondArg<String>()}") }
    }

    @After fun cleanup() { unmockkStatic("com.arflix.tv.util.DataStoresKt") }

    private fun IptvRepository.storedCount() = channelStore.count(currentEpgIndexKey)

    @Test fun aLargeListThatGetsShorterIsSaved() = runBlocking {
        val repository = repository()
        repository.savePlaylists(listOf(one))
        answers["one.example"] = list("one.example", 10_500)
        repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)
        assertEquals(10_500, repository.storedCount())

        answers["one.example"] = list("one.example", 10_200)
        repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)
        assertEquals(10_200, repository.storedCount())
    }

    @Test fun aListThatDoesNotAnswerKeepsItsChannels() = runBlocking {
        val repository = repository()
        repository.savePlaylists(listOf(one, two))
        answers["one.example"] = list("one.example", 5)
        answers["two.example"] = list("two.example", 7)
        assertEquals(12, repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false).channels.size)

        answers["one.example"] = list("one.example", 6)
        answers.remove("two.example")
        val snapshot = repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)
        assertEquals(6, snapshot.channels.count { it.id.startsWith("list_a:") })
        assertEquals(7, snapshot.channels.count { it.id.startsWith("list_b:") })
        assertEquals(13, repository.storedCount())
        assertEquals(listOf("Two"), repository.unreachableSources.value)

        val status = repository.observeSourceStatuses().first()
        assertEquals(6, status.getValue("list_a").channels)
        assertNull(status.getValue("list_a").problem)
        assertEquals(7, status.getValue("list_b").channels)
        assertEquals(IptvSourceStatus.PROBLEM_UNREACHABLE, status.getValue("list_b").problem)
        assertTrue(status.getValue("list_b").loadedAtMs > 0L)
    }

    @Test fun aRefreshThatIsReplacedByANewerOneLeavesNoFailure() = runBlocking {
        val repository = repository()
        repository.savePlaylists(listOf(one))
        answers["one.example"] = list("one.example", 5)
        repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)

        // The setup changes and the refresh of the old one is cut off, as when Refresh is pressed right after saving.
        repository.savePlaylists(listOf(one, two))
        answers["two.example"] = list("two.example", 7)
        val first = launch(Dispatchers.IO) { repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false) }
        repository.purgeAllIptvSourceCaches(preserveLiveSnapshot = true)
        first.cancelAndJoin()
        repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)

        val status = repository.observeSourceStatuses().first()
        assertEquals(mapOf("list_a" to 5, "list_b" to 7), status.mapValues { it.value.channels })
        assertTrue(status.values.all { it.problem == null })
    }

    @Test fun anErrorPageLeavesTheSavedListAlone() = runBlocking {
        val repository = repository()
        repository.savePlaylists(listOf(one))
        answers["one.example"] = list("one.example", 5)
        repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)
        answers["one.example"] = "<html>\n<p>Your subscription has expired</p>\n</html>"
        try {
            repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)
            fail("An error page is not a channel list")
        } catch (_: IptvNotAPlaylistException) {
        }
        assertEquals(5, repository.storedCount())
        assertEquals(IptvSourceStatus.PROBLEM_NO_CHANNELS, repository.observeSourceStatuses().first().getValue("list_a").problem)
    }

    @Test fun savedListsAreOldAfterADayAndAFailedOneWaits() = runBlocking {
        val repository = repository()
        repository.savePlaylists(listOf(one))
        assertTrue("never downloaded", repository.savedChannelListsAreOld())
        answers["one.example"] = list("one.example", 5)
        repository.loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)
        assertFalse(repository.savedChannelListsAreOld())

        val now = 1_800_000_000_000L
        val hour = 60 * 60_000L
        assertTrue(IptvSourceAge.isDue(IptvSourceStatus(5, now - 25 * hour, now - 25 * hour), now))
        assertFalse(IptvSourceAge.isDue(IptvSourceStatus(5, now - 23 * hour, now - 23 * hour), now))
        assertFalse(IptvSourceAge.isDue(IptvSourceStatus(5, now - 30 * hour, now - hour, "unreachable"), now))
        assertTrue(IptvSourceAge.isDue(IptvSourceStatus(5, now + 48 * hour, now + 48 * hour), now))
    }

    @Test fun portalChannelsShowAtTheNextStartAndStayWhenThePortalIsDown() = runBlocking {
        val portal = StalkerPortalEntry("stalker1", "Portal", "http://portal.invalid/c", "00:1A:79:00:00:01")
        fun channels(count: Int) = (1..count).map {
            IptvChannel(id = "stalker:stalker1:$it", name = "Channel $it", streamUrl = "http://portal.invalid/$it", group = "News")
        }
        val first = repository()
        first.saveStalkerPortals(listOf(portal))
        // The portal's answer; the load below shares it instead of asking again.
        first.loadStalkerChannels(listOf(portal)) {
            IptvRepository.StalkerPortalChannels(it.id, mockk(relaxed = true), channels(4))
        }
        assertEquals(4, first.loadSnapshot(allowNetworkEpgFetch = false).channels.size)
        assertEquals(4, first.storedCount())
        assertFalse(first.savedPortalListUnchecked())

        val second = repository()
        second.warmupFromCacheOnly()
        assertEquals(4, second.getMemoryCachedSnapshot()?.channels?.size)
        assertTrue(second.savedPortalListUnchecked())
        // Nothing answers at this address now.
        assertEquals(4, second.loadSnapshot(allowNetworkEpgFetch = false).channels.size)
        assertEquals(listOf("Portal"), second.unreachableSources.value)
        assertEquals(4, second.storedCount())
    }

    @Test fun testingASourceSavesNothing() = runBlocking {
        val repository = repository()
        answers["one.example"] = list("one.example", 3)
        answers["two.example"] = "<!DOCTYPE html><html><body>Login</body></html>"
        fun draft(url: String, backups: String = "") = IptvSourceDraft.playlist(url, "", "", backups)

        assertEquals(3, (repository.testSource(draft(one.m3uUrl)) as IptvSourceTestResult.Works).contents.channels)
        assertEquals(IptvSourceTestResult.NotAList, repository.testSource(draft(two.m3uUrl)))
        assertEquals(IptvSourceTestResult.Unreachable, repository.testSource(draft("http://gone.example/list.m3u")))
        assertEquals(IptvSourceTestResult.Unreachable, repository.testSource(draft("")))
        // A backup that works is good enough.
        val viaBackup = repository.testSource(draft("http://gone.example/list.m3u", one.m3uUrl))
        assertEquals(3, (viaBackup as IptvSourceTestResult.Works).contents.channels)
        assertTrue(repository.observeConfig().first().playlists.isEmpty())
        assertEquals(0, repository.storedCount())
        assertTrue(repository.activeSourceUrls.isEmpty())
    }

    private suspend fun IptvRepository.reload() = loadSnapshot(forcePlaylistReload = true, allowNetworkEpgFetch = false)
    private fun List<IptvChannel>.of(listId: String) = count { it.id.startsWith("$listId:") }

    @Test fun removingAListKeepsTheOthersThatDoNotAnswer() = runBlocking {
        val three = IptvPlaylistEntry("list_c", "Three", "http://three.example/list.m3u")
        val repository = repository()
        repository.savePlaylists(listOf(one, two, three))
        answers["one.example"] = list("one.example", 5)
        answers["two.example"] = list("two.example", 7)
        answers["three.example"] = list("three.example", 3)
        repository.reload()

        answers.remove("two.example")
        repository.savePlaylists(listOf(two, three))
        val channels = repository.reload().channels
        assertEquals(listOf(0, 7, 3), listOf("list_a", "list_b", "list_c").map { channels.of(it) })
        assertEquals(10, repository.storedCount())
        assertEquals(7, repository.observeSourceStatuses().first().getValue("list_b").channels)

        // The next start reads the same list from the disk.
        val second = repository()
        second.warmupFromCacheOnly()
        assertEquals(7, second.getMemoryCachedSnapshot()?.channels?.of("list_b"))
    }

    @Test fun twoChangesInARowKeepTheChannelsAlsoWhenNothingAnswers() = runBlocking {
        val repository = repository()
        repository.savePlaylists(listOf(one))
        answers["one.example"] = list("one.example", 5)
        repository.reload()

        answers.clear()
        repository.savePlaylists(listOf(one, two))
        repository.savePlaylists(listOf(one.copy(name = "Renamed"), two))
        assertEquals(5, repository.reload().channels.of("list_a"))
        assertEquals(listOf("Renamed", "Two"), repository.unreachableSources.value)
        assertEquals(5, repository.storedCount())
        assertEquals("only the list in use is left", 1, repository.channelStore.sourceUpdatedTimes().size)
    }

    @Test fun aListWithAnotherAddressDoesNotKeepTheOldChannels() = runBlocking {
        val repository = repository()
        repository.savePlaylists(listOf(one, two))
        answers["one.example"] = list("one.example", 5)
        answers["two.example"] = list("two.example", 7)
        repository.reload()

        repository.savePlaylists(listOf(one.copy(m3uUrl = "http://gone.example/list.m3u"), two))
        val channels = repository.reload().channels
        assertEquals(0, channels.of("list_a"))
        assertEquals(7, channels.of("list_b"))
    }

    @Test fun aListThatIsCutOffOnceStillWorks() = runBlocking {
        val repository = repository()
        val draft = IptvSourceDraft.playlist(one.m3uUrl, "", "", "")
        answers["one.example"] = list("one.example", 3)

        cutsLeft["one.example"] = 1
        assertEquals(3, (repository.testSource(draft) as IptvSourceTestResult.Works).contents.channels)
        cutsLeft["one.example"] = 2
        assertEquals(IptvSourceTestResult.Unreachable, repository.testSource(draft))
        assertEquals(0, cutsLeft["one.example"])
    }
}

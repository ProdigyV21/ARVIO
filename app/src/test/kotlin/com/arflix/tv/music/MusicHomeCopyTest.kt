package com.arflix.tv.music

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MusicHomeCopyTest {
    @get:Rule val temp = TemporaryFolder()

    private fun album(id: String) = MusicAlbum(id, "Album $id", "Band", "band", "https://img/$id")
    private fun home(id: String) = MusicHomeCopy.Home(
        listOf(MusicShelf("0/NEWEST", listOf(album(id)), AlbumShelf.NEWEST)),
        listOf(MusicTrack("t", "Song", "Band", "", null, 200, null, MusicMatch.uri("Song", "Band", 200))),
        chartsPlayable = false,
    )

    @Test fun thePageIsBackAfterARestartForItsOwnerOnly() {
        val file = File(temp.root, "home.json")
        MusicHomeCopy(file).save("me", home("a"))
        assertEquals(home("a"), MusicHomeCopy(file).load("me"))
        assertNull(MusicHomeCopy(file).load("someone else"))
        assertEquals(listOf("home.json"), temp.root.list()!!.toList())
    }

    @Test fun anEmptyPageDoesNotReplaceTheCopy() {
        val copy = MusicHomeCopy(File(temp.root, "home.json"))
        copy.save("me", home("a"))
        copy.save("me", MusicHomeCopy.Home())
        assertEquals(home("a"), copy.load("me"))
    }

    @Test fun aDamagedOrOlderCopyCountsAsNone() {
        val file = File(temp.root, "home.json")
        assertNull(MusicHomeCopy(file).load("me"))
        file.writeText("""{"owner":"me","home":{"shel""")
        assertNull(MusicHomeCopy(file).load("me"))
        file.writeText("""{"owner":"me","home":{"shelves":[{"key":"0/NEWEST","albums":[{"id":"a"}]}],"topSongs":[]}}""")
        assertNull(MusicHomeCopy(file).load("me"))
    }

    @Test fun theUsersOwnRowsDoNotWaitForTheCharts() = runBlocking {
        val shown = CountDownLatch(1)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                shown.await(10, TimeUnit.SECONDS)
                return MockResponse().setBody("""{"data":[]}""")
            }
        }
        server.start()
        try {
            val own = object : MusicSource {
                override suspend fun shelves() = listOf(MusicShelf("NEWEST", listOf(album("a"))))
                override suspend fun albums(shelf: AlbumShelf, size: Int) = emptyList<MusicAlbum>()
                override suspend fun artists() = emptyList<MusicArtist>()
                override suspend fun artistAlbums(artistId: String) = emptyList<MusicAlbum>()
                override suspend fun albumTracks(albumId: String) = emptyList<MusicTrack>()
                override suspend fun search(query: String) = MusicSearchResult()
                override suspend fun reportPlayed(trackId: String) = Unit
            }
            val charts = ChartsSource(OkHttpClient(), "en-US", baseUrl = server.url("/").toString().trimEnd('/'))
            val early = CompletableDeferred<List<MusicShelf>>()
            val all = CompositeMusicSource(listOf(own, charts), listOf("mine", ChartsSource.KEY)).shelves {
                early.complete(it)
                shown.countDown()
            }
            assertTrue(early.isCompleted)
            assertEquals(listOf("mine~a"), early.await().single().albums.map { it.id })
            assertEquals(early.await(), all)
        } finally {
            server.shutdown()
        }
    }

    @Test fun onlyTheCataloguesOwnCoversGetLarger() {
        assertEquals(
            "https://cdn-images.dzcdn.net/images/cover/abc/1000x1000-000000-80-0-0.jpg",
            MusicCovers.large("https://cdn-images.dzcdn.net/images/cover/abc/500x500-000000-80-0-0.jpg"),
        )
        assertEquals("https://my.server/500x500-1.jpg", MusicCovers.large("https://my.server/500x500-1.jpg"))
        assertNull(MusicCovers.large(null))
    }
}

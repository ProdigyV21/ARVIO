package com.arflix.tv.music

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

class MusicMatchTest {
    private fun track(title: String, stream: String = "https://stream/$title") =
        MusicTrack(title, title, "Band", "", null, 200, null, stream)

    /** Has only the songs named in [has]; counts how often it is asked. */
    private class Source(private val has: Set<String>, private val failure: Exception? = null) : MusicSource {
        val asked = AtomicInteger()
        override suspend fun albums(shelf: AlbumShelf, size: Int) = emptyList<MusicAlbum>()
        override suspend fun artists() = emptyList<MusicArtist>()
        override suspend fun artistAlbums(artistId: String) = emptyList<MusicAlbum>()
        override suspend fun albumTracks(albumId: String) = emptyList<MusicTrack>()
        override suspend fun search(query: String): MusicSearchResult {
            asked.incrementAndGet()
            delay(20)
            failure?.let { throw it }
            return MusicSearchResult(tracks = has.filter { query.endsWith(it) }.map {
                MusicTrack(it, it, "Band", "", null, 200, null, "https://stream/$it")
            })
        }
        override suspend fun reportPlayed(trackId: String) = Unit
    }

    private fun song(title: String) = MusicMatch.Song(title, "Band", 200)

    @Test fun aMissingSongIsAskedForOnlyOnce() = runBlocking {
        val source = Source(emptySet())
        repeat(3) { assertFalse(MusicMatch.isAvailable(source, song("Nowhere"))) }
        assertEquals(1, source.asked.get())
        assertTrue(MusicMatch.isMissing(MusicMatch.missing.value, track("Nowhere", MusicMatch.uri("Nowhere", "Band", 200))))
        // A song with a stream of its own is never missing, whatever its name.
        assertFalse(MusicMatch.isMissing(MusicMatch.missing.value, track("Nowhere")))
    }

    @Test fun twoAtTheSameTimeShareOneSearch() = runBlocking {
        val source = Source(setOf("Here"))
        val found = List(5) { async { MusicMatch.find(source, "Here", "Band", 200).id } }.awaitAll()
        assertEquals(List(5) { "Here" }, found)
        assertEquals(1, source.asked.get())
    }

    @Test fun otherSourcesStartWithACleanSlate() = runBlocking {
        assertFalse(MusicMatch.isAvailable(Source(emptySet()), song("Moved")))
        assertTrue(MusicMatch.isAvailable(Source(setOf("Moved")), song("Moved")))
        assertTrue(MusicMatch.missing.value.isEmpty())
    }

    @Test fun findsTheFirstSongTheSourcesHave() = runBlocking {
        val source = Source(setOf("s8", "s9"))
        assertEquals(8, MusicMatch.firstAvailable(source, List(20) { song("s$it") }, batch = 6))
        // Two batches of six were enough; the rest was not asked for.
        assertEquals(12, source.asked.get())
        assertNull(MusicMatch.firstAvailable(Source(emptySet()), List(9) { song("x$it") }))
        // null is a song with its own stream, which always plays.
        assertEquals(1, MusicMatch.firstAvailable(Source(emptySet()), listOf(song("y"), null, song("z"))))
    }

    @Test fun aLostConnectionIsNotAMissingSong() = runBlocking {
        val offline = Source(emptySet(), UnknownHostException("resolve.arvio.tv"))
        try {
            MusicMatch.find(offline, "Any", "Band", 200)
            fail("expected the connection error")
        } catch (_: UnknownHostException) {
        }
        assertTrue(MusicMatch.isAvailable(offline, song("Any")))
        assertTrue(MusicMatch.missing.value.isEmpty())
        // Another kind of failure skips the song, but does not hold it against it.
        val broken = Source(emptySet(), MusicServerException("HTTP 500"))
        assertFalse(MusicMatch.isAvailable(broken, song("Any")))
        assertTrue(MusicMatch.missing.value.isEmpty())
    }

    @Test fun compositeTellsAFailureFromNothingFound() = runBlocking {
        val offline = Source(emptySet(), UnknownHostException("a"))
        assertEquals(listOf("1~Here"), CompositeMusicSource(listOf(offline, Source(setOf("Here")))).searchTracks("Band Here").map { it.id })
        try {
            CompositeMusicSource(listOf(offline, offline)).searchTracks("Band Here")
            fail("expected the connection error")
        } catch (_: UnknownHostException) {
        }
    }
}

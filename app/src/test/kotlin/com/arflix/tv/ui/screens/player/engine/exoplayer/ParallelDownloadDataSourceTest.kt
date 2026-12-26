package com.arflix.tv.ui.screens.player.engine.exoplayer

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.IOException
import java.util.Collections
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
@ConscryptMode(ConscryptMode.Mode.OFF)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class ParallelDownloadDataSourceTest {

    private val content = ByteArray(1_500_000).also { Random(7).nextBytes(it) }
    private val opens: MutableList<DataSpec> = Collections.synchronizedList(ArrayList())
    private val threads: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val openNow = AtomicInteger()
    private val mostOpen = AtomicInteger()
    private var ranges = true
    private val expired: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private var redirectTo = "https://cdn.example/film.mkv"
    /** Fails the n-th open or a read, as a host that dislikes extra connections would. */
    private var failOpen: (DataSpec) -> Boolean = { false }
    private var failRead: (Long) -> Boolean = { false }

    private inner class FakeHttp(
        private val jitter: Random = Random(opens.size.toLong()),
        private val resolve: () -> String = { redirectTo },
    ) : DataSource {
        private var at = 0L
        private var end = 0L
        private var uri: Uri? = null
        override fun addTransferListener(transferListener: TransferListener) = Unit
        override fun open(dataSpec: DataSpec): Long {
            opens += dataSpec
            val now = openNow.incrementAndGet()
            mostOpen.accumulateAndGet(now) { a, b -> maxOf(a, b) }
            counted = true
            threads += Thread.currentThread().name
            uri = if (dataSpec.uri.toString() == ADDON_LINK) Uri.parse(resolve()) else dataSpec.uri
            if (failOpen(dataSpec) || uri.toString() in expired) throw IOException("refused")
            at = dataSpec.position
            end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) content.size.toLong() else at + dataSpec.length
            return end - at
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (at >= end) return C.RESULT_END_OF_INPUT
            if (failRead(at) || uri.toString() in expired) throw IOException("connection lost")
            if (jitter.nextInt(40) == 0) Thread.sleep(1)
            val n = minOf(length.toLong(), end - at, 1L + jitter.nextInt(3_000)).toInt()
            System.arraycopy(content, at.toInt(), buffer, offset, n)
            at += n
            return n
        }
        override fun getUri(): Uri? = uri
        override fun getResponseHeaders(): Map<String, List<String>> =
            if (ranges) mapOf("Accept-Ranges" to listOf("bytes")) else emptyMap()
        override fun close() {
            uri = null
            if (counted) openNow.decrementAndGet()
            counted = false
        }
        private var counted = false
    }

    private fun shared(minFile: Long = 1_000_000L) = ParallelDownloadDataSource.Shared(
        connections = 3, pieceBytes = 16_000, minFileBytes = minFile, startAfterBytes = 10_000, minBytesPerLink = 400_000L, firstPieceBytes = 40_000L
    ).apply { durationUs = 1L }

    private fun source(shared: ParallelDownloadDataSource.Shared = shared()) =
        ParallelDownloadDataSource({ FakeHttp() }, shared)

    private fun spec(position: Long = 0, length: Long = C.LENGTH_UNSET.toLong()) =
        DataSpec.Builder().setUri(ADDON_LINK).setPosition(position).setLength(length).build()

    private fun DataSource.readBytes(count: Int, random: Random = Random(3)): ByteArray {
        val out = ByteArray(count)
        var done = 0
        while (done < count) {
            val n = read(out, done, minOf(count - done, 1 + random.nextInt(9_000)))
            if (n == C.RESULT_END_OF_INPUT) return out.copyOf(done)
            done += n
        }
        return out
    }

    private fun expected(from: Int, count: Int) = content.copyOfRange(from, minOf(content.size, from + count))

    @Test
    fun `a large film arrives byte for byte over several connections`() {
        val source = source()
        assertEquals(content.size.toLong(), source.open(spec()))
        assertArrayEquals(content, source.readBytes(content.size + 10))
        assertEquals(C.RESULT_END_OF_INPUT, source.read(ByteArray(10), 0, 10))
        source.close()
        assertTrue("used $threads", threads.count { it == "ParallelDownload" } == 1 && opens.size > 50)
    }

    @Test
    fun `seeking around never mixes up pieces of an abandoned read`() {
        val shared = shared()
        val random = Random(11)
        repeat(150) {
            val from = random.nextInt(1_200_000)
            val count = 1 + random.nextInt(250_000)
            val source = source(shared)
            source.open(spec(from.toLong()))
            assertArrayEquals("read $it at $from", expected(from, count), source.readBytes(count, random))
            source.close()
        }
    }

    @Test
    fun `an open with an end stops there`() {
        val source = source(shared(minFile = 500_000L))
        source.open(spec(100_000, 700_000))
        assertArrayEquals(expected(100_000, 700_000), source.readBytes(900_000))
        source.close()
        assertTrue(opens.all { it.position + maxOf(0, it.length) <= 800_000 })
    }

    @Test
    fun `short reads and ordinary files stay on one connection`() {
        source().run { open(spec()); assertArrayEquals(expected(0, 9_000), readBytes(9_000)); close() }
        assertEquals(1, opens.size)
        opens.clear()
        source(shared(minFile = 2_000_000L)).run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertEquals(1, opens.size)
    }

    @Test
    fun `a file that is easy for its length, or of unknown length, stays on one connection`() {
        // 1.5 MB in half a second is 24 Mbps; in 0.2 seconds 60.
        for ((lengthUs, expectSplit) in listOf(500_000L to false, 0L to false, 200_000L to true)) {
            opens.clear()
            source(shared().apply { durationUs = lengthUs })
                .run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
            assertEquals("length $lengthUs", expectSplit, opens.size > 1)
        }
    }

    @Test
    fun `a host without range support is never asked for a piece`() {
        ranges = false
        source().run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertEquals(1, opens.size)
    }

    @Test
    fun `a host that refuses extra connections plays on over one and is left alone`() {
        val shared = shared()
        failOpen = { it.length != C.LENGTH_UNSET.toLong() }
        source(shared).run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertEquals(setOf("cdn.example"), shared.refusedHosts.toSet())
        opens.clear()
        source(shared).run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertEquals(1, opens.size)
    }

    /** The host turns extra connections away with [code]; returns how long the film was held up by it. */
    private fun playPastBusyHost(shared: ParallelDownloadDataSource.Shared, code: Int, headers: Map<String, List<String>>): Long {
        val busySince = AtomicLong()
        val resumed = AtomicLong()
        failOpen = { spec ->
            if (spec.length != C.LENGTH_UNSET.toLong()) {
                if (spec.position >= 300_000L) {
                    busySince.compareAndSet(0L, System.nanoTime())
                    throw HttpDataSource.InvalidResponseCodeException(code, null, null, headers, spec, ByteArray(0))
                }
            } else if (busySince.get() != 0L) {
                resumed.compareAndSet(0L, System.nanoTime())
            }
            false
        }
        source(shared).run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        return (resumed.get() - busySince.get()) / 1_000_000
    }

    @Test
    fun `a host that asks for a pause gets it and is not asked for pieces again`() {
        val shared = shared()
        val waited = playPastBusyHost(shared, 429, mapOf("retry-after" to listOf("2")))
        assertTrue("waited $waited ms", waited in 1_950L..10_000L)
        val turnedAway = opens.count { it.length != C.LENGTH_UNSET.toLong() && it.position >= 300_000L }
        // One per connection at most: those that were on their way already.
        assertTrue("asked $turnedAway times", turnedAway in 1..3)
        assertEquals(setOf("cdn.example"), shared.refusedHosts.toSet())
        assertEquals(2, opens.count { it.length == C.LENGTH_UNSET.toLong() })
    }

    @Test
    fun `a busy host that names no time gets a second`() {
        val waited = playPastBusyHost(shared(), 503, emptyMap())
        assertTrue("waited $waited ms", waited in 950L..9_000L)
    }

    @Test
    fun `leaving the film does not wait for the pause to end`() {
        val shared = shared()
        val failed = AtomicReference<Throwable>()
        val player = Thread {
            failed.set(runCatching { playPastBusyHost(shared, 429, mapOf("Retry-After" to listOf("25"))) }.exceptionOrNull())
        }
        player.start()
        while (shared.refusedHosts.isEmpty()) Thread.sleep(5)
        Thread.sleep(300)
        player.interrupt()
        player.join(3_000)
        assertTrue("${failed.get()}", failed.get() is java.io.InterruptedIOException)
    }

    @Test
    fun `pieces use their own connections`() {
        val byPieces = AtomicInteger()
        val source = ParallelDownloadDataSource({ FakeHttp() }, shared(), { byPieces.incrementAndGet(); FakeHttp() })
        source.open(spec())
        assertArrayEquals(content, source.readBytes(content.size))
        source.close()
        assertEquals(opens.size - 1, byPieces.get())
    }

    @Test
    fun `a piece that breaks off continues where it stopped`() {
        val failures = AtomicInteger()
        failRead = { at -> at in 300_000L..600_000L && at % 13 == 0L && failures.incrementAndGet() <= 2 }
        val shared = shared()
        source(shared).run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertTrue(shared.refusedHosts.isEmpty())
    }

    @Test
    fun `pieces go to the file itself and not through the add-on link`() {
        source().run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertEquals(1, opens.count { it.uri.toString() == ADDON_LINK })
        assertTrue(opens.count { it.uri.toString() == redirectTo } > 50)
    }

    @Test
    fun `credentials for the add-on are not taken to another host`() {
        val shared = shared().apply { startPlayback(redirectsAllowed = false); durationUs = 1L }
        source(shared).run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertEquals(1, opens.size)
        opens.clear()
        redirectTo = "https://addon.example/files/film.mkv"
        source(shared).run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertTrue(opens.size > 50)
    }

    @Test
    fun `a link that runs out halfway is renewed and the extra connections come back`() {
        val shared = shared()
        val source = source(shared)
        source.open(spec())
        val first = source.readBytes(500_000)
        expired += redirectTo
        redirectTo = "https://cdn2.example/film.mkv"
        opens.clear()
        val rest = source.readBytes(content.size)
        source.close()
        assertArrayEquals(content, first + rest)
        assertTrue(shared.refusedHosts.isEmpty())
        assertTrue(opens.count { it.uri.toString() == redirectTo } > 20)
    }

    @Test
    fun `links that keep failing end in one ordinary connection`() {
        val shared = shared()
        val asked = AtomicInteger()
        // Every new link works for one connection only.
        failOpen = { it.length != C.LENGTH_UNSET.toLong() }
        val source = ParallelDownloadDataSource({ FakeHttp(resolve = { "https://cdn.example/${asked.incrementAndGet()}/film.mkv" }) }, shared)
        source.open(spec())
        assertArrayEquals(content, source.readBytes(content.size))
        source.close()
        assertTrue("links asked for: $asked", asked.get() <= 3)
        assertEquals(setOf("cdn.example"), shared.refusedHosts.toSet())
    }

    @Test
    fun `never more than four connections at once`() {
        source().run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertTrue("open at once: $mostOpen", mostOpen.get() in 2..4)
    }

    @Test
    fun `a server on this device keeps one connection`() {
        redirectTo = "http://127.0.0.1:8080/film.mkv"
        source().run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertEquals(1, opens.size)
    }

    @Test
    fun `a connection that goes silent is not waited for twice`() {
        val silent = AtomicInteger()
        failRead = { at -> if (at in 300_000L..316_000L && Thread.currentThread().name == "ParallelDownload") { silent.incrementAndGet(); throw java.net.SocketTimeoutException() } else false }
        source().run { open(spec()); assertArrayEquals(content, readBytes(content.size)); close() }
        assertTrue("timeouts $silent", silent.get() in 1..2)
    }

    @Test
    fun `a lost network is reported and does not blame the host`() {
        val shared = shared()
        var down = false
        failOpen = { down }
        failRead = { down }
        val source = source(shared)
        source.open(spec())
        source.readBytes(200_000)
        down = true
        val failed = runCatching { source.readBytes(content.size) }.exceptionOrNull()
        assertTrue("$failed", failed is IOException)
        source.close()
        assertTrue(shared.refusedHosts.isEmpty())
    }

    private companion object {
        const val ADDON_LINK = "https://addon.example/resolve/film"
    }
}

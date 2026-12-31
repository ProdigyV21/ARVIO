package com.arflix.tv.ui.screens.player.dubbing

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.RandomAccessFile
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin

class DubShelfTest {
    @get:Rule val folder = TemporaryFolder()

    private val writer = Executors.newSingleThreadExecutor()
    private var now = 1_000_000_000_000L
    private var free = Long.MAX_VALUE / 2

    private fun shelf(limit: Long = DubShelf.LIMIT_BYTES) =
        DubShelf(folder.root, limit, { free }, writer, { now.also { now += 10_000 } }, {})

    private fun written() = writer.submit {}.get()

    @After
    fun tearDown() {
        writer.shutdownNow()
    }

    /** Speech-like sound between the given frames of the segment, silence elsewhere. */
    private fun segment(from: Int, to: Int, speech: IntRange = 0 until to - from) = DubSegment(
        from = from,
        to = to,
        samples = ShortArray((to - from) * DubArchive.SAMPLES_PER_FRAME) { i ->
            if (i / DubArchive.SAMPLES_PER_FRAME !in speech) return@ShortArray 0
            val t = i / 24_000.0
            (6_000 * sin(2 * PI * 180 * t) + 2_500 * sin(2 * PI * 1_100 * t) + 900 * sin(2 * PI * 3_300 * t)).toInt().toShort()
        },
        voices = BooleanArray(to - from) { it % 3 == 0 },
    )

    private fun assertSounds(expected: ShortArray, actual: ShortArray) {
        assertEquals(expected.size, actual.size)
        var signal = 0.0
        var noise = 0.0
        for (i in expected.indices) {
            signal += expected[i].toDouble() * expected[i]
            noise += (actual[i] - expected[i]).toDouble().let { it * it }
        }
        val db = 10 * log10(signal / noise.coerceAtLeast(1.0))
        assertTrue("only $db dB", db > 25)
    }

    @Test
    fun `a dub is there again after the app was closed`() {
        val first = shelf().open("film", "track")
        first.save(segment(100, 260))
        first.save(segment(260, 420))
        first.close()

        val again = shelf().open("film", "track")
        assertEquals(420, again.missingFrom(100))
        assertEquals(99, again.missingFrom(99))
        assertEquals(100, again.nextKept(0))
        assertEquals(100, again.stretchStart(300))
        assertEquals(listOf(100, 260), again.segments(200, 300))
        val piece = again.load(260)!!
        assertSounds(segment(260, 420).samples, piece.samples)
        assertArrayEquals(segment(260, 420).voices, piece.voices)
        again.close()
        written()
    }

    @Test
    fun `all of it can be deleted`() {
        listOf("film", "other film").forEach { film -> shelf().open(film, "track").apply { save(segment(0, 40)) }.close() }
        written()
        assertTrue(shelf().has("film") && shelf().has("other film"))
        shelf().clear()
        assertFalse(shelf().has("film") || shelf().has("other film"))
        assertEquals(0L, folder.root.walkTopDown().filter { it.isFile }.sumOf { it.length() })
    }

    @Test
    fun `it can be read before it is written`() {
        val gate = java.util.concurrent.CountDownLatch(1)
        val archive = shelf().open("film", "track")
        writer.execute { gate.await() }
        archive.save(segment(0, 160))
        assertTrue(archive.covers(0, 160))
        assertNotNull(archive.load(0))
        gate.countDown()
        archive.close()
        written()
    }

    @Test
    fun `silence takes no room`() {
        val archive = shelf().open("film", "track")
        archive.save(DubSegment(0, 160, DubArchive.NO_SAMPLES, BooleanArray(160)))
        archive.save(segment(160, 320, speech = 50..59))
        written()
        val bytes = folder.root.listFiles()!!.single().length()
        assertTrue("$bytes", bytes < 9_000)
        assertEquals(0, archive.load(0)!!.samples.size)
        val piece = archive.load(160)!!.samples
        assertTrue(piece.take(40 * DubArchive.SAMPLES_PER_FRAME).all { it.toInt() == 0 })
        assertTrue(piece.drop(55 * DubArchive.SAMPLES_PER_FRAME).take(100).any { abs(it.toInt()) > 1_000 })
        archive.close()
        written()
    }

    @Test
    fun `a piece that was cut short is dropped and the rest stays`() {
        val archive = shelf().open("film", "track")
        archive.save(segment(0, 160))
        archive.save(segment(160, 320))
        archive.close()
        written()
        val file = folder.root.listFiles()!!.single()
        RandomAccessFile(file, "rw").use { it.setLength(it.length() - 500) }

        val again = shelf().open("film", "track")
        assertEquals(160, again.missingFrom(0))
        again.save(segment(160, 320))
        again.close()
        val third = shelf().open("film", "track")
        assertEquals(320, third.missingFrom(0))
        assertNotNull(third.load(160))
        third.close()
        written()
    }

    @Test
    fun `a damaged piece is not played but dubbed again`() {
        val archive = shelf().open("film", "track")
        archive.save(segment(0, 160))
        archive.save(segment(160, 320))
        archive.close()
        written()
        RandomAccessFile(folder.root.listFiles()!!.single(), "rw").use {
            it.seek(5_000)
            it.write(ByteArray(50) { 77 })
        }
        val again = shelf().open("film", "track")
        assertNull(again.load(0))
        assertEquals(0, again.missingFrom(0))
        assertEquals(160, again.nextKept(0))
        again.save(segment(0, 160))
        again.close()

        val third = shelf().open("film", "track")
        assertEquals(320, third.missingFrom(0))
        assertNotNull(third.load(0))
        assertNotNull(third.load(160))
        third.close()
        written()
    }

    @Test
    fun `the film not watched for the longest goes first`() {
        val each = 60_000L // about one segment
        val shelf = shelf(limit = each * 3 + each / 2 + 8_000)
        for (film in listOf("a", "b", "c")) {
            val archive = shelf.open(film, "track")
            archive.save(segment(0, 160))
            archive.close()
            written()
            folder.root.listFiles()!!.maxByOrNull { it.lastModified() }!!.setLastModified(now.also { now += 10_000 })
        }
        shelf.open("a", "track").close()
        val archive = shelf.open("d", "track")
        archive.save(segment(0, 160))
        written()
        assertFalse(shelf.has("b"))
        assertTrue(shelf.has("a"))
        assertTrue(shelf.has("c"))
        assertTrue(shelf.has("d"))
        assertTrue(folder.root.listFiles()!!.sumOf { it.length() } <= each * 3 + each / 2 + 8_000)
        archive.close()
        written()
    }

    @Test
    fun `a full device keeps nothing and says so`() {
        free = 0
        val archive = shelf().open("film", "track")
        archive.save(segment(0, 160))
        written()
        assertFalse(archive.covers(0))
        assertFalse(shelf().has("film"))
        archive.close()
        written()
    }

    @Test
    fun `forgetting takes every audio track of the film and nothing else`() {
        val shelf = shelf()
        for ((film, track) in listOf("film" to "1", "film" to "2", "other" to "1")) {
            shelf.open(film, track).run {
                save(segment(0, 160))
                close()
            }
        }
        shelf.forget("film")
        written()
        assertFalse(shelf.has("film"))
        assertTrue(shelf.has("other"))
        assertFalse(shelf.open("film", "1").also { it.close() }.covers(0))
        written()
    }

    @Test
    fun `no click where one piece follows another in the middle of a word`() {
        val whole = segment(0, 320)
        val half = whole.samples.size / 2
        val archive = shelf().open("film", "track")
        archive.save(DubSegment(0, 160, whole.samples.copyOfRange(0, half), BooleanArray(160)))
        archive.save(DubSegment(160, 320, whole.samples.copyOfRange(half, whole.samples.size), BooleanArray(160)))
        written()
        val second = archive.load(160)!!.samples
        for (i in 0 until 200) assertTrue("$i", abs(second[i] - whole.samples[half + i]) < 900)
        archive.close()
        written()
    }
}

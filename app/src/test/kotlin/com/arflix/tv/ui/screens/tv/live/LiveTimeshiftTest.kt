package com.arflix.tv.ui.screens.tv.live

import android.net.Uri
import androidx.media3.datasource.DataSpec
import io.mockk.mockk
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class LiveTimeshiftTest {
    @get:Rule val folder = TemporaryFolder()

    private var now = 1_000_000L

    private fun buffer(maxAgeMs: Long = 60_000L) =
        TimeshiftBuffer(folder.newFolder(), maxAgeMs, chunkBytes = 16, minFreeBytes = 0L, clock = { now })

    private fun spec(position: Long = 0L) = DataSpec.Builder().setUri(mockk<Uri>(relaxed = true)).setPosition(position).build()

    private fun bytes(from: Int, count: Int) = ByteArray(count) { (from + it).toByte() }

    private fun readAll(source: TimeshiftDataSource, count: Int): ByteArray {
        val out = ByteArray(count)
        var done = 0
        while (done < count) done += source.read(out, done, count - done)
        return out
    }

    @Test
    fun `reads what was recorded across chunk files`() {
        val buffer = buffer()
        buffer.append(bytes(0, 40), 0, 40)
        val source = TimeshiftDataSource(buffer, 0L)
        source.open(spec())
        assertArrayEquals(bytes(0, 40), readAll(source, 40))
        source.close()
    }

    @Test
    fun `starts at the base offset`() {
        val buffer = buffer()
        buffer.append(bytes(0, 40), 0, 40)
        val source = TimeshiftDataSource(buffer, 20L)
        source.open(spec(5L))
        assertArrayEquals(bytes(25, 10), readAll(source, 10))
    }

    @Test
    fun `old chunks are dropped and a reader behind them skips ahead`() {
        val buffer = buffer(maxAgeMs = 10_000L)
        buffer.append(bytes(0, 16), 0, 16) // chunk 0
        now += 1_000L
        buffer.append(bytes(16, 16), 0, 16) // chunk 1
        now += 60_000L
        buffer.append(bytes(32, 16), 0, 16) // chunk 2
        now += 1_000L
        buffer.append(bytes(48, 16), 0, 16) // chunk 3: chunk 0 and 1 are too old now
        assertTrue(buffer.startOffset >= 16L)
        assertFalse(buffer.chunkFile(0).exists())
        val source = TimeshiftDataSource(buffer, 0L)
        source.open(spec())
        val first = ByteArray(1)
        source.read(first, 0, 1)
        assertEquals(buffer.startOffset.toByte(), first[0])
    }

    @Test
    fun `wall time maps to offsets and back`() {
        val buffer = buffer()
        buffer.append(bytes(0, 10), 0, 10)
        now += 5_000L
        buffer.append(bytes(10, 10), 0, 10)
        assertEquals(0L, buffer.offsetAt(now - 1L))
        assertEquals(10L, buffer.offsetAt(now))
        assertEquals(now, buffer.timeAt(15L))
        assertEquals(now - 5_000L, buffer.timeAt(5L))
        assertEquals(now - 5_000L, buffer.startTimeMs)
    }

    @Test
    fun `a failed recording ends the reader after the recorded data`() {
        val buffer = buffer()
        buffer.append(bytes(0, 4), 0, 4)
        buffer.fail(LiveCleanEofException())
        val source = TimeshiftDataSource(buffer, 0L)
        source.open(spec())
        assertArrayEquals(bytes(0, 4), readAll(source, 4))
        try {
            source.read(ByteArray(4), 0, 4)
            fail("expected the recorder's error")
        } catch (e: IOException) {
            assertTrue(e is LiveCleanEofException)
        }
    }

    @Test
    fun `a reader waits for the live edge`() {
        val buffer = buffer()
        val source = TimeshiftDataSource(buffer, 0L)
        source.open(spec())
        val writer = Thread {
            Thread.sleep(100)
            buffer.append(bytes(7, 3), 0, 3)
        }
        writer.start()
        assertArrayEquals(bytes(7, 3), readAll(source, 3))
        writer.join()
    }

    @Test
    fun `released buffer deletes its files`() {
        val buffer = buffer()
        buffer.append(bytes(0, 20), 0, 20)
        buffer.release()
        assertFalse(buffer.chunkFile(0).exists())
    }
}

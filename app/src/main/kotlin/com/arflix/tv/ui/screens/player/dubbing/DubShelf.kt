package com.arflix.tv.ui.screens.player.dubbing

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.TreeMap
import java.util.concurrent.Callable
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.zip.CRC32
import kotlin.math.abs

/** A finished piece of a dub: the frames [from, to) of the film. */
internal class DubSegment(
    val from: Int,
    val to: Int,
    /** The dub, [DubArchive.SAMPLES_PER_FRAME] samples of 24 kHz mono a frame. Empty: it is silent. */
    val samples: ShortArray,
    /** Where the film itself has speech, so that the original voices can be taken out again. */
    val voices: BooleanArray,
)

/**
 * Finished dubs on this device, so that a film that was dubbed once is neither translated nor paid
 * for again. One file for each film (in one language) and audio track. Together they stay below
 * [limitBytes]; the film that was not watched for the longest time goes first.
 *
 * Files are only written and deleted on one background thread, in the order asked for.
 */
internal class DubShelf(
    private val directory: File,
    private val limitBytes: Long = LIMIT_BYTES,
    private val freeBytes: () -> Long = { directory.usableSpace },
    private val writer: ExecutorService = sharedWriter,
    private val nowMs: () -> Long = System::currentTimeMillis,
    internal val log: (String) -> Unit = DubLog::w,
) {
    /** What is kept of [film], to read from and add to. Waits for what is still being written. */
    fun open(film: String, track: String): DubArchive = writer.submit(
        Callable {
            val file = File(directory, "${nameOf(film)}-${nameOf(track)}$EXTENSION")
            if (file.exists()) file.setLastModified(nowMs())
            DubArchive(file, this, writer)
        },
    ).get()

    /** Whether anything is kept of [film]. */
    fun has(film: String): Boolean = filesOf(film).isNotEmpty()

    fun forget(film: String) {
        writer.execute { filesOf(film).forEach { it.delete() } }
    }

    /** Deletes every kept dub, and waits until that is done. */
    fun clear() {
        writer.submit { directory.listFiles().orEmpty().forEach { it.delete() } }.get()
    }

    /** Whether [bytes] more fit into [growing], after dropping older films if that takes it. */
    internal fun makeRoom(growing: File, bytes: Int): Boolean {
        directory.mkdirs()
        val others = directory.listFiles().orEmpty().filter { it != growing }.sortedBy { it.lastModified() }.toMutableList()
        var total = others.sumOf { it.length() } + growing.length() + bytes
        while (total > limitBytes || freeBytes() < KEEP_FREE_BYTES + bytes) {
            val oldest = others.removeFirstOrNull() ?: return false
            total -= oldest.length()
            oldest.delete()
        }
        return true
    }

    private fun filesOf(film: String): List<File> {
        val start = nameOf(film) + "-"
        return directory.listFiles { _, name -> name.startsWith(start) && name.endsWith(EXTENSION) }.orEmpty().toList()
    }

    private fun nameOf(key: String): String =
        MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    companion object {
        const val LIMIT_BYTES = 300L * 1024 * 1024

        fun directory(context: Context): File = File(context.noBackupFilesDir, "dubs")

        /** The device keeps at least this much for everything else. */
        private const val KEEP_FREE_BYTES = 150L * 1024 * 1024
        private const val EXTENSION = ".voices"

        private val sharedWriter: ExecutorService by lazy {
            Executors.newSingleThreadExecutor { Thread(it, "DubShelf").apply { isDaemon = true } }
        }
    }
}

/**
 * The kept dub of one film: a file that only grows, one record for each [DubSegment]. A record cut
 * short (the device was switched off) is dropped when the file is opened again. Thread-safe.
 */
internal class DubArchive(
    private val file: File,
    private val shelf: DubShelf,
    private val writer: ExecutorService,
) {
    /** Either still to be written ([segment]) or in the file. */
    private class Entry(val to: Int, var segment: DubSegment? = null, var offset: Long = 0L, var bytes: Int = 0)

    private val entries = TreeMap<Int, Entry>()
    /** Beginning to end of every stretch without a gap. */
    private val stretches = TreeMap<Int, Int>()
    private var access: RandomAccessFile? = null
    private var end = MAGIC.size.toLong()

    init {
        if (file.exists()) runCatching { scan() }.onFailure { shelf.log("kept dub not readable: $it") }
        rebuild()
    }

    /** The first frame at or after [frame] that is not kept. */
    @Synchronized
    fun missingFrom(frame: Int): Int = stretches.floorEntry(frame)?.value?.takeIf { it > frame } ?: frame

    /** Where the first kept stretch at or after [frame] begins; null when there is none. */
    @Synchronized
    fun nextKept(frame: Int): Int? = if (missingFrom(frame) > frame) frame else stretches.ceilingKey(frame)

    /** Whether everything in [from, to) is kept. */
    fun covers(from: Int, to: Int = from + 1): Boolean = missingFrom(from) >= to

    /** Where the kept stretch around [frame] begins; [frame] itself when it is not kept. */
    @Synchronized
    fun stretchStart(frame: Int): Int = stretches.floorEntry(frame)?.takeIf { it.value > frame }?.key ?: frame

    /** The beginnings of the kept segments that have a part in [from, to). */
    @Synchronized
    fun segments(from: Int, to: Int): List<Int> {
        val first = entries.floorEntry(from)?.takeIf { it.value.to > from }?.key ?: from
        return if (first >= to) emptyList() else entries.subMap(first, to).keys.toList()
    }

    /** Null when it is not kept, or not readable any more. */
    @Synchronized
    fun load(start: Int): DubSegment? {
        val entry = entries[start] ?: return null
        entry.segment?.let { return it }
        return runCatching {
            val record = ByteArray(entry.bytes)
            val access = checkNotNull(access) { "closed" }
            access.seek(entry.offset)
            access.readFully(record)
            decode(record)
        }.onFailure {
            shelf.log("kept dub at $start is damaged: $it")
            entries.remove(start)
            rebuild()
        }.getOrNull()
    }

    /** Keeps [segment], which must not overlap what is there. */
    @Synchronized
    fun save(segment: DubSegment) {
        if (segment.to <= segment.from || segments(segment.from, segment.to).isNotEmpty()) return
        val entry = Entry(segment.to, segment)
        entries[segment.from] = entry
        extend(segment.from, segment.to)
        writer.execute { write(segment, entry) }
    }

    /** Lets go of the file once everything is written. */
    fun close() {
        writer.execute {
            synchronized(this) {
                runCatching { access?.close() }
                access = null
            }
        }
    }

    private fun write(segment: DubSegment, entry: Entry) {
        val written = runCatching {
            val record = encode(segment)
            shelf.makeRoom(file, record.size) && synchronized(this) {
                val target = access ?: RandomAccessFile(file, "rw").also { access = it }
                if (target.length() < MAGIC.size) {
                    target.seek(0)
                    target.write(MAGIC)
                }
                target.seek(end)
                target.write(record)
                entry.offset = end
                entry.bytes = record.size
                entry.segment = null
                end += record.size
                true
            }
        }.onFailure { shelf.log("the dub could not be kept: $it") }.getOrDefault(false)
        if (!written) {
            synchronized(this) {
                entries.remove(segment.from)
                rebuild()
            }
        }
    }

    private fun rebuild() {
        stretches.clear()
        for ((from, entry) in entries) extend(from, entry.to)
    }

    private fun extend(from: Int, to: Int) {
        val before = stretches.floorEntry(from)?.takeIf { it.value == from }?.key ?: from
        stretches[before] = stretches.remove(to) ?: to
    }

    private fun scan() {
        val source = RandomAccessFile(file, "rw")
        access = source
        val magic = ByteArray(MAGIC.size)
        val length = source.length()
        if (length < MAGIC.size || !source.run { readFully(magic); magic.contentEquals(MAGIC) }) {
            source.setLength(0)
            return
        }
        val header = ByteArray(HEADER_BYTES)
        while (end + HEADER_BYTES <= length) {
            source.seek(end)
            source.readFully(header)
            val fields = ByteBuffer.wrap(header)
            if (fields.getInt() != RECORD) break
            val from = fields.getInt()
            val to = fields.getInt()
            val bytes = HEADER_BYTES + fields.getInt()
            if (from < 0 || to <= from || to - from > MAX_SEGMENT || bytes < HEADER_BYTES || end + bytes > length) break
            // Written again after the first copy turned out to be damaged: the later one counts.
            while (true) {
                val clash = entries.lowerEntry(to)?.takeIf { it.value.to > from } ?: break
                entries.remove(clash.key)
            }
            entries[from] = Entry(to, offset = end, bytes = bytes)
            end += bytes
        }
        if (end < length) source.setLength(end)
    }

    companion object {
        /** 32 ms at 24 kHz. */
        const val SAMPLES_PER_FRAME = (DubAudioStore.FRAME_US * DubTimeline.RATE / 1_000_000L).toInt()

        val NO_SAMPLES = ShortArray(0)

        private val MAGIC = "ARVIODB2".toByteArray()
        private const val RECORD = 0x44554231
        private const val HEADER_BYTES = 20
        private const val MAX_SEGMENT = 4_000
        /** Below this (-36 dB) the service only sends near-silence. */
        private const val SILENT = 500
        /** This much around speech is kept too, for its quiet beginnings and ends. */
        private const val AROUND = 4
        /** 4 ms, so that a piece does not begin or end with a click. */
        private const val RAMP = 96

        /** Header, speech of the film, where the dub speaks, and those parts at 4 bits a sample. */
        internal fun encode(segment: DubSegment): ByteArray {
            val frames = segment.to - segment.from
            val loud = BooleanArray(frames) { frame ->
                if (segment.samples.isEmpty()) return@BooleanArray false
                val base = frame * SAMPLES_PER_FRAME
                (base until base + SAMPLES_PER_FRAME).any { segment.samples[it] >= SILENT || segment.samples[it] <= -SILENT }
            }
            val kept = BooleanArray(frames) { frame ->
                (maxOf(0, frame - AROUND)..minOf(frames - 1, frame + AROUND)).any { loud[it] }
            }
            val runs = runs(kept)
            val maskBytes = (frames + 7) / 8
            val size = 2 * maskBytes + runs.sumOf { Adpcm.bytes((it.last - it.first + 1) * SAMPLES_PER_FRAME) }
            val out = ByteBuffer.allocate(HEADER_BYTES + size)
            out.position(HEADER_BYTES)
            out.put(bits(segment.voices)).put(bits(kept))
            for (run in runs) {
                val first = run.first * SAMPLES_PER_FRAME
                val count = (run.last - run.first + 1) * SAMPLES_PER_FRAME
                val piece = segment.samples.copyOfRange(first, first + count)
                if (run.first > 0) for (i in 0 until RAMP) piece[i] = (piece[i] * i / RAMP).toShort()
                if (run.last < frames - 1) for (i in 0 until RAMP) piece[count - 1 - i] = (piece[count - 1 - i] * i / RAMP).toShort()
                Adpcm.encode(piece, out)
            }
            val checksum = CRC32().apply { update(out.array(), HEADER_BYTES, size) }.value.toInt()
            out.putInt(0, RECORD).putInt(4, segment.from).putInt(8, segment.to).putInt(12, size).putInt(16, checksum)
            return out.array()
        }

        internal fun decode(record: ByteArray): DubSegment {
            val source = ByteBuffer.wrap(record)
            check(source.getInt() == RECORD) { "no record" }
            val from = source.getInt()
            val to = source.getInt()
            val size = source.getInt()
            val checksum = source.getInt()
            check(size == record.size - HEADER_BYTES) { "wrong size" }
            check(CRC32().apply { update(record, HEADER_BYTES, size) }.value.toInt() == checksum) { "wrong checksum" }
            val frames = to - from
            val voices = flags(source, frames)
            val kept = flags(source, frames)
            val runs = runs(kept)
            val samples = if (runs.isEmpty()) NO_SAMPLES else ShortArray(frames * SAMPLES_PER_FRAME)
            for (run in runs) {
                Adpcm.decode(source, samples, run.first * SAMPLES_PER_FRAME, (run.last - run.first + 1) * SAMPLES_PER_FRAME)
            }
            return DubSegment(from, to, samples, voices)
        }

        private fun runs(flags: BooleanArray): List<IntRange> {
            val found = ArrayList<IntRange>()
            var start = -1
            for (i in 0..flags.size) {
                val on = i < flags.size && flags[i]
                if (on && start < 0) start = i
                if (!on && start >= 0) {
                    found += start until i
                    start = -1
                }
            }
            return found
        }

        private fun bits(flags: BooleanArray) = ByteArray((flags.size + 7) / 8).also { out ->
            for (i in flags.indices) if (flags[i]) out[i / 8] = (out[i / 8].toInt() or (1 shl (i % 8))).toByte()
        }

        private fun flags(source: ByteBuffer, count: Int): BooleanArray {
            val bytes = ByteArray((count + 7) / 8).also { source.get(it) }
            return BooleanArray(count) { bytes[it / 8].toInt() shr (it % 8) and 1 == 1 }
        }
    }
}

/**
 * IMA ADPCM: 4 bits a sample, 12 kB for a second of the dub. Speech keeps 30 dB above the noise it
 * adds, and unlike a real audio codec it is the same on every device and exact to the sample.
 */
internal object Adpcm {
    private val STEPS = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17, 19, 21, 23, 25, 28, 31, 34, 37, 41, 45, 50, 55, 60, 66, 73, 80, 88, 97, 107,
        118, 130, 143, 157, 173, 190, 209, 230, 253, 279, 307, 337, 371, 408, 449, 494, 544, 598, 658, 724, 796, 876, 963,
        1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066, 2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358, 5894,
        6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899, 15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794,
        32767,
    )
    private val MOVES = intArrayOf(-1, -1, -1, -1, 2, 4, 6, 8)

    /** Room for [count] samples, which must be an even number. */
    fun bytes(count: Int): Int = 3 + count / 2

    /** The step to begin with, so that a piece that begins in the middle of a word does not click. */
    private fun firstStep(samples: ShortArray): Int {
        var steepest = 0
        for (i in 1 until minOf(samples.size, 48)) steepest = maxOf(steepest, abs(samples[i] - samples[i - 1]))
        return STEPS.indexOfFirst { it >= steepest }.coerceAtLeast(0)
    }

    fun encode(samples: ShortArray, out: ByteBuffer) {
        var value = samples[0].toInt()
        var index = firstStep(samples)
        out.putShort(samples[0]).put(index.toByte())
        var low = 0
        for (i in samples.indices) {
            val step = STEPS[index]
            var rest = samples[i] - value
            var code = 0
            if (rest < 0) {
                code = 8
                rest = -rest
            }
            if (rest >= step) {
                code = code or 4
                rest -= step
            }
            if (rest >= step shr 1) {
                code = code or 2
                rest -= step shr 1
            }
            if (rest >= step shr 2) code = code or 1
            value = next(value, step, code)
            index = (index + MOVES[code and 7]).coerceIn(0, STEPS.size - 1)
            if (i % 2 == 0) low = code else out.put((low or (code shl 4)).toByte())
        }
    }

    fun decode(source: ByteBuffer, out: ShortArray, offset: Int, count: Int) {
        var value = source.getShort().toInt()
        var index = source.get().toInt().coerceIn(0, STEPS.size - 1)
        var both = 0
        for (i in 0 until count) {
            if (i % 2 == 0) both = source.get().toInt()
            val code = if (i % 2 == 0) both and 15 else both shr 4 and 15
            value = next(value, STEPS[index], code)
            index = (index + MOVES[code and 7]).coerceIn(0, STEPS.size - 1)
            out[offset + i] = value.toShort()
        }
    }

    private fun next(value: Int, step: Int, code: Int): Int {
        var change = step shr 3
        if (code and 4 != 0) change += step
        if (code and 2 != 0) change += step shr 1
        if (code and 1 != 0) change += step shr 2
        return (if (code and 8 != 0) value - change else value + change).coerceIn(-32_768, 32_767)
    }
}

package com.arflix.tv.data.usenet

import com.arflix.tv.R
import com.arflix.tv.util.uiText
import java.io.IOException
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.FutureTask

/**
 * Fetches and decodes articles, at most once each: callers that ask for an article already on its
 * way wait for that download. Decoded articles stay in a small LRU so the player's re-reads (and
 * its parallel range requests) don't download twice.
 */
class SegmentFetcher(
    private val pool: NntpArticleSource,
    private val executor: ExecutorService,
    private val cacheBudgetBytes: Long = 48L * 1024 * 1024
) {
    private val lock = Any()
    private val done = object : LinkedHashMap<String, YencPart>(64, 0.75f, true) {}
    private var doneBytes = 0L
    private val running = HashMap<String, Future<YencPart>>()

    /** Articles downloaded so far (for logs and tests). */
    @Volatile var fetchCount = 0
        private set

    fun get(messageId: String): YencPart {
        val future = request(messageId)
        return try {
            future.get()
        } catch (e: ExecutionException) {
            throw (e.cause as? IOException) ?: IOException(e.cause?.message ?: "Article download failed", e.cause)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("Interrupted")
        }
    }

    fun prefetch(messageIds: List<String>) {
        messageIds.forEach { request(it) }
    }

    fun isCached(messageId: String): Boolean = synchronized(lock) { done.containsKey(messageId) }

    private fun request(messageId: String): Future<YencPart> {
        synchronized(lock) {
            done[messageId]?.let { return completed(it) }
            running[messageId]?.let { return it }
            val task = FutureTask {
                try {
                    val body = pool.body(messageId)
                    fetchCount++
                    val part = Yenc.decode(body)
                    synchronized(lock) {
                        done[messageId] = part
                        doneBytes += part.data.size
                        trim()
                    }
                    part
                } finally {
                    synchronized(lock) { running.remove(messageId) }
                }
            }
            running[messageId] = task
            executor.execute(task)
            return task
        }
    }

    private fun trim() {
        val it = done.entries.iterator()
        while (doneBytes > cacheBudgetBytes && done.size > 4 && it.hasNext()) {
            val e = it.next()
            doneBytes -= e.value.data.size
            it.remove()
        }
    }

    private fun completed(part: YencPart): Future<YencPart> = FutureTask { part }.also { it.run() }
}

/** Something the player can read at any offset. */
interface RandomAccessSource {
    val size: Long
    /** Reads at most [len] bytes at [offset]; returns how many (> 0 unless at the end). */
    fun read(offset: Long, dst: ByteArray, dstOff: Int, len: Int): Int
    /** Starts downloading what a reader at [offset] needs next. */
    fun prefetch(offset: Long) {}

    fun readFully(offset: Long, len: Int): ByteArray {
        val want = minOf(len.toLong(), (size - offset).coerceAtLeast(0)).toInt()
        val out = ByteArray(want)
        var got = 0
        while (got < want) {
            val n = read(offset + got, out, got, want - got)
            if (n <= 0) break
            got += n
        }
        return if (got == want) out else out.copyOf(got)
    }
}

/**
 * One posted file read as a byte range. Article k is assumed to hold bytes
 * [k * partSize, (k + 1) * partSize) — what every common posting tool produces — and each fetched
 * article's own `=ypart begin` is checked, so an odd post is walked to the right article instead
 * of returning wrong bytes.
 */
class NzbFileReader(
    val file: NzbFile,
    private val fetcher: SegmentFetcher,
    private val readAhead: Int = 8,
    knownSize: Long? = null,
    partSizeHint: Long? = null
) : RandomAccessSource {
    private val segments = file.segments
    @Volatile private var fileSize: Long = knownSize ?: -1L
    @Volatile private var partSize: Long = partSizeHint ?: -1L

    /** Fetches the first article when size or part size isn't known yet. */
    fun ensureLayout() {
        if (fileSize >= 0 && partSize > 0) return
        val first = fetcher.get(segments.first().messageId)
        if (fileSize < 0) fileSize = first.fileSize
        if (partSize <= 0) partSize = if (segments.size == 1) first.fileSize.coerceAtLeast(1) else first.data.size.toLong().coerceAtLeast(1)
    }

    override val size: Long get() { ensureLayout(); return fileSize }

    /** Decoded bytes per article, once known. */
    val partBytes: Long get() { ensureLayout(); return partSize }

    fun head(len: Int): ByteArray = readFully(0, len)

    private fun estimateIndex(offset: Long): Int =
        (offset / partSize).toInt().coerceIn(0, segments.lastIndex)

    /** The article holding [offset]. A missing article becomes zeros so playback can go on. */
    private fun partAt(offset: Long): YencPart {
        ensureLayout()
        var k = estimateIndex(offset)
        var steps = 0
        while (true) {
            val part = try {
                fetcher.get(segments[k].messageId)
            } catch (e: NntpArticleMissingException) {
                val begin = k * partSize
                val end = if (k == segments.lastIndex) fileSize else minOf(fileSize, begin + partSize)
                if (offset < begin || offset >= end) throw e
                YencPart(file.fileName, fileSize, k + 1, begin, ByteArray((end - begin).toInt()), null)
            }
            when {
                offset < part.begin && k > 0 && steps < 64 -> k--
                offset >= part.end && k < segments.lastIndex && steps < 64 -> k++
                offset < part.begin || offset >= part.end -> throw IOException("Article layout of ${file.fileName} does not cover byte $offset")
                else -> return part
            }
            steps++
        }
    }

    override fun read(offset: Long, dst: ByteArray, dstOff: Int, len: Int): Int {
        if (len <= 0 || offset >= size) return 0
        val part = partAt(offset)
        val inPart = (offset - part.begin).toInt()
        val n = minOf(len, part.data.size - inPart)
        System.arraycopy(part.data, inPart, dst, dstOff, n)
        return n
    }

    override fun prefetch(offset: Long) {
        if (fileSize < 0 || partSize <= 0 || offset >= fileSize) return
        val k = estimateIndex(offset)
        val ids = (k until minOf(segments.size, k + 1 + readAhead)).map { segments[it].messageId }
        fetcher.prefetch(ids)
    }

    /** Message ids spread over the file, for a quick "is it all still there" check. */
    fun sampleIds(count: Int): List<String> {
        if (segments.size <= count) return segments.map { it.messageId }
        return (0 until count).map { i -> segments[(i.toLong() * segments.lastIndex / (count - 1)).toInt()].messageId }.distinct()
    }
}

/** Byte ranges of several sources played as one (a file stored across RAR volumes). */
class ConcatSource(private val pieces: List<Piece>) : RandomAccessSource {
    data class Piece(val source: RandomAccessSource, val start: Long, val length: Long)

    private val starts = LongArray(pieces.size)
    override val size: Long

    init {
        var total = 0L
        pieces.forEachIndexed { i, p -> starts[i] = total; total += p.length }
        size = total
    }

    private fun pieceIndex(offset: Long): Int {
        var lo = 0
        var hi = pieces.lastIndex
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= offset) lo = mid else hi = mid - 1
        }
        return lo
    }

    override fun read(offset: Long, dst: ByteArray, dstOff: Int, len: Int): Int {
        if (len <= 0 || offset >= size || pieces.isEmpty()) return 0
        val i = pieceIndex(offset)
        val p = pieces[i]
        val within = offset - starts[i]
        val n = minOf(len.toLong(), p.length - within).toInt()
        return p.source.read(p.start + within, dst, dstOff, n)
    }

    override fun prefetch(offset: Long) {
        if (offset >= size || pieces.isEmpty()) return
        val i = pieceIndex(offset)
        val p = pieces[i]
        p.source.prefetch(p.start + (offset - starts[i]))
        // Near the end of a volume, warm the next one too.
        if (i + 1 < pieces.size && p.length - (offset - starts[i]) < 8L * 1024 * 1024) {
            pieces[i + 1].source.prefetch(pieces[i + 1].start)
        }
    }
}

class UsenetUnsupportedException(message: String) : IOException(message)

/** What will be played out of an NZB. */
class PreparedMedia(val fileName: String, val source: RandomAccessSource) {
    val mimeType: String get() = UsenetMedia.mimeFor(fileName)
}

/**
 * Picks the video in an NZB and lays it out for streaming: a plain video file as is, a file split
 * into .001/.002 parts concatenated, or a file *stored* in a RAR set read out of its volumes.
 */
class UsenetMediaPreparer(
    private val fetcher: SegmentFetcher,
    private val pool: NntpArticleSource,
    private val readAhead: Int = 8
) {
    /**
     * Helper threads for the steps that wait on several downloads at once. Not the fetcher's own
     * executor: these tasks wait on fetcher downloads, and waiting inside that pool can starve it.
     */
    private val helpers: ExecutorService = Executors.newFixedThreadPool(8) { r -> Thread(r, "usenet-prepare").apply { isDaemon = true } }

    fun prepare(nzb: Nzb): PreparedMedia = try {
        prepareInner(nzb)
    } finally {
        helpers.shutdown()
    }

    private fun prepareInner(nzb: Nzb): PreparedMedia {
        val files = nzb.files.filterNot { UsenetMedia.isJunk(it) }
        if (files.isEmpty()) throw UsenetUnsupportedException(uiText("No playable video found in this NZB", R.string.usenet_err_no_video))

        val videos = files.filter { it.extension in UsenetMedia.VIDEO_EXTENSIONS }
        val rarGroups = UsenetMedia.rarGroups(files)
        val splitGroups = UsenetMedia.splitGroups(files)
        val bestVideo = videos.filterNot { UsenetMedia.isSample(it.fileName) }.maxByOrNull { it.encodedBytes }
            ?: videos.maxByOrNull { it.encodedBytes }
        val bestRar = rarGroups.maxByOrNull { g -> g.sumOf { it.encodedBytes } }
        val bestSplit = splitGroups.maxByOrNull { g -> g.sumOf { it.encodedBytes } }

        val candidates = listOfNotNull(
            bestVideo?.let { it.encodedBytes to { prepareDirect(it) } },
            bestRar?.let { g -> g.sumOf { it.encodedBytes } to { prepareRar(g) } },
            bestSplit?.let { g -> g.sumOf { it.encodedBytes } to { prepareSplit(g) } }
        )
        val chosen = candidates.maxByOrNull { it.first }
        if (chosen != null) {
            val media = chosen.second()
            checkHealth(media)
            return media
        }
        // Obfuscated names: look at what the biggest files really are.
        return prepareByContent(files).also { checkHealth(it) }
    }

    private val healthSamples = ArrayList<String>()

    private fun reader(file: NzbFile, size: Long? = null, partSize: Long? = null) =
        NzbFileReader(file, fetcher, readAhead, size, partSize).also {
            synchronized(healthSamples) { healthSamples += it.sampleIds(4) }
        }

    private fun prepareDirect(file: NzbFile): PreparedMedia {
        val r = reader(file)
        r.ensureLayout()
        return PreparedMedia(file.fileName, r)
    }

    private fun prepareSplit(parts: List<NzbFile>): PreparedMedia {
        val first = reader(parts.first()).also { it.ensureLayout() }
        if (parts.size == 1) return PreparedMedia(UsenetMedia.splitBaseName(parts.first().fileName), first)
        val last = reader(parts.last()).also { it.ensureLayout() }
        val readers = parts.mapIndexed { i, f ->
            when (i) {
                0 -> first
                parts.lastIndex -> last
                else -> reader(f, first.size, first.partBytes)
            }
        }
        return PreparedMedia(
            UsenetMedia.splitBaseName(parts.first().fileName),
            ConcatSource(readers.map { ConcatSource.Piece(it, 0, it.size) })
        )
    }

    private fun prepareRar(volumes: List<NzbFile>): PreparedMedia {
        val first = reader(volumes.first()).also { it.ensureLayout() }
        val firstVol = parseVolume(first)
        val entry = firstVol.entries.firstOrNull { !it.directory }
            ?: throw UsenetUnsupportedException(uiText("The RAR archive could not be read", R.string.usenet_err_rar))
        checkEntry(entry, firstVol)
        val fileName = entry.name.substringAfterLast('/').substringAfterLast('\\')
        if (!entry.continuesInNext || volumes.size == 1) {
            return PreparedMedia(fileName, ConcatSource(listOf(ConcatSource.Piece(first, entry.dataOffset, entry.dataSize))))
        }
        val n = volumes.size
        val second = reader(volumes[1]).also { it.ensureLayout() }
        val e2 = parseVolume(second).entries.firstOrNull() ?: throw IOException(uiText("The RAR archive could not be read", R.string.usenet_err_rar))
        val lastReader = if (n > 2) reader(volumes.last()).also { it.ensureLayout() } else second
        val eLast = if (n > 2) parseVolume(lastReader).entries.firstOrNull() ?: throw IOException(uiText("The RAR archive could not be read", R.string.usenet_err_rar)) else e2
        val uniformTotal = entry.dataSize + (n - 2).coerceAtLeast(0) * e2.dataSize + (if (n > 2) eLast.dataSize else 0L)
        val middleSegments = volumes.subList(1, (n - 1).coerceAtLeast(1)).map { it.segments.size }.distinct()
        val pieces: List<ConcatSource.Piece> = if (uniformTotal == entry.unpackedSize && middleSegments.size <= 1) {
            volumes.mapIndexed { i, f ->
                when (i) {
                    0 -> ConcatSource.Piece(first, entry.dataOffset, entry.dataSize)
                    1 -> ConcatSource.Piece(second, e2.dataOffset, e2.dataSize)
                    n - 1 -> ConcatSource.Piece(lastReader, eLast.dataOffset, eLast.dataSize)
                    else -> ConcatSource.Piece(reader(f, second.size, second.partBytes), e2.dataOffset, e2.dataSize)
                }
            }
        } else {
            // Volumes of different sizes: read every volume's header (one article each, in parallel).
            val readers = volumes.map { reader(it) }
            val futures = readers.map { r -> helpers.submit<RarStore.Entry> { r.ensureLayout(); parseVolume(r).entries.first() } }
            val entries = futures.map { f ->
                try { f.get() } catch (e: ExecutionException) { throw (e.cause as? IOException) ?: IOException(e.cause) }
            }
            readers.indices.map { i -> ConcatSource.Piece(readers[i], entries[i].dataOffset, entries[i].dataSize) }
        }
        val source = ConcatSource(pieces)
        if (source.size < entry.unpackedSize) {
            throw UsenetUnsupportedException(uiText("RAR set is incomplete (%1\$d volumes)", R.string.usenet_err_incomplete, volumes.size))
        }
        return PreparedMedia(fileName, source)
    }

    private fun parseVolume(r: NzbFileReader): RarStore.Volume =
        RarStore.parseVolume(r.size, maxEntries = 1) { off, len -> r.readFully(off, len) }

    private fun checkEntry(entry: RarStore.Entry, volume: RarStore.Volume) {
        if (volume.headersEncrypted || entry.encrypted) throw UsenetUnsupportedException(uiText("Archive is password protected", R.string.usenet_err_password))
        if (!entry.stored) throw UsenetUnsupportedException(uiText("Archive is compressed; only stored RAR can be streamed", R.string.usenet_err_compressed))
    }

    private fun prepareByContent(files: List<NzbFile>): PreparedMedia {
        val ordered = files.sortedWith(compareBy<NzbFile> { UsenetMedia.subjectCounter(it.subject) ?: Int.MAX_VALUE })
        val big = files.sortedByDescending { it.encodedBytes }.take(3)
        for (f in big) {
            val r = reader(f)
            val head = r.head(16)
            when {
                RarStore.isRar(head) -> {
                    val sizeOfBig = f.encodedBytes
                    // The volumes: files of about this size (the last one smaller), in posting order.
                    val volumes = ordered.filter { it.encodedBytes <= sizeOfBig * 11 / 10 && it.encodedBytes >= sizeOfBig / 1000 }
                    return prepareRar(volumes.ifEmpty { listOf(f) })
                }
                UsenetMedia.looksLikeVideo(head) -> {
                    r.ensureLayout()
                    return PreparedMedia(f.fileName.ifBlank { "video" } + UsenetMedia.extensionFor(head), r)
                }
            }
        }
        throw UsenetUnsupportedException(uiText("No playable video found in this NZB", R.string.usenet_err_no_video))
    }

    private fun checkHealth(media: PreparedMedia) {
        val all = synchronized(healthSamples) { healthSamples.distinct() }
        val ids = if (all.size <= 24) all else (0 until 24).map { all[it * all.lastIndex / 23] }.distinct()
        if (ids.isEmpty()) return
        val futures = ids.filterNot { fetcher.isCached(it) }.map { id -> helpers.submit<Boolean> { pool.stat(id) } }
        var missing = 0
        futures.forEach { f -> if (runCatching { f.get() }.getOrDefault(true) == false) missing++ }
        if (missing > 0) {
            throw UsenetUnsupportedException(uiText("%1\$d of %2\$d checked articles are gone from your provider", R.string.usenet_err_gone, missing, ids.size))
        }
        media.source.prefetch(0)
    }
}

object UsenetMedia {
    val VIDEO_EXTENSIONS = setOf("mkv", "mp4", "m4v", "avi", "ts", "m2ts", "mts", "webm", "mov", "wmv", "mpg", "mpeg", "vob", "flv")
    private val JUNK_EXTENSIONS = setOf("par2", "nfo", "sfv", "srr", "nzb", "jpg", "jpeg", "png", "txt", "url", "srt", "sub", "idx", "md5", "exe", "db")
    private val NEW_RAR = Regex("""^(.*)\.part(\d+)\.rar$""", RegexOption.IGNORE_CASE)
    private val OLD_RAR_FIRST = Regex("""^(.*)\.rar$""", RegexOption.IGNORE_CASE)
    private val OLD_RAR_NEXT = Regex("""^(.*)\.r(\d{2,3})$""", RegexOption.IGNORE_CASE)
    private val SPLIT = Regex("""^(.*\.(?:${VIDEO_EXTENSIONS.joinToString("|")}))\.(\d{3})$""", RegexOption.IGNORE_CASE)
    private val COUNTER = Regex("""[\[(](\d+)\s*/\s*\d+[\])]""")

    fun isJunk(f: NzbFile): Boolean = f.extension in JUNK_EXTENSIONS || f.fileName.lowercase(Locale.US).contains(".vol") && f.fileName.lowercase(Locale.US).endsWith(".par2")
    fun isSample(name: String): Boolean = Regex("""(^|[\W_])sample([\W_]|$)""", RegexOption.IGNORE_CASE).containsMatchIn(name)

    /** RAR sets, each sorted in volume order. */
    fun rarGroups(files: List<NzbFile>): List<List<NzbFile>> {
        val groups = LinkedHashMap<String, MutableList<Pair<Int, NzbFile>>>()
        files.forEach { f ->
            val name = f.fileName
            NEW_RAR.matchEntire(name)?.let { m ->
                groups.getOrPut(m.groupValues[1].lowercase(Locale.US)) { mutableListOf() } += m.groupValues[2].toInt() to f
                return@forEach
            }
            OLD_RAR_NEXT.matchEntire(name)?.let { m ->
                groups.getOrPut(m.groupValues[1].lowercase(Locale.US)) { mutableListOf() } += (m.groupValues[2].toInt() + 1) to f
                return@forEach
            }
            OLD_RAR_FIRST.matchEntire(name)?.let { m ->
                groups.getOrPut(m.groupValues[1].lowercase(Locale.US)) { mutableListOf() } += 0 to f
            }
        }
        return groups.values.map { g -> g.sortedBy { it.first }.map { it.second } }
    }

    fun splitGroups(files: List<NzbFile>): List<List<NzbFile>> {
        val groups = LinkedHashMap<String, MutableList<Pair<Int, NzbFile>>>()
        files.forEach { f ->
            SPLIT.matchEntire(f.fileName)?.let { m ->
                groups.getOrPut(m.groupValues[1].lowercase(Locale.US)) { mutableListOf() } += m.groupValues[2].toInt() to f
            }
        }
        return groups.values.map { g -> g.sortedBy { it.first }.map { it.second } }
    }

    fun splitBaseName(name: String): String = SPLIT.matchEntire(name)?.groupValues?.get(1) ?: name

    fun subjectCounter(subject: String): Int? = COUNTER.find(subject)?.groupValues?.get(1)?.toIntOrNull()

    fun looksLikeVideo(head: ByteArray): Boolean = extensionFor(head).isNotEmpty()

    fun extensionFor(head: ByteArray): String {
        fun at(i: Int) = if (i < head.size) head[i].toInt() and 0xff else -1
        return when {
            at(0) == 0x1A && at(1) == 0x45 && at(2) == 0xDF && at(3) == 0xA3 -> ".mkv"
            at(4) == 'f'.code && at(5) == 't'.code && at(6) == 'y'.code && at(7) == 'p'.code -> ".mp4"
            at(0) == 'R'.code && at(1) == 'I'.code && at(2) == 'F'.code && at(3) == 'F'.code -> ".avi"
            else -> ""
        }
    }

    fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.US)) {
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mp4", "m4v", "mov" -> "video/mp4"
        "avi" -> "video/x-msvideo"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "mpg", "mpeg", "vob" -> "video/mpeg"
        "wmv" -> "video/x-ms-wmv"
        "flv" -> "video/x-flv"
        else -> "application/octet-stream"
    }
}

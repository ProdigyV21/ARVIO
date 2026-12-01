package com.arflix.tv.data.usenet

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class UsenetEngineTest {
    private lateinit var nntp: FakeNntpServer
    private lateinit var executor: ExecutorService
    private val pools = mutableListOf<NntpPool>()

    @Before fun setUp() {
        nntp = FakeNntpServer(username = "user", password = "secret")
        executor = Executors.newFixedThreadPool(6)
    }

    @After fun tearDown() {
        pools.forEach { it.close() }
        executor.shutdownNow()
        nntp.close()
    }

    private fun pool(connections: Int = 4, password: String = "secret") = NntpPool(
        UsenetServerConfig("127.0.0.1", nntp.port, ssl = false, username = "user", password = password, connections = connections)
    ).also { pools += it }

    private fun video(size: Int, seed: Int = 1): ByteArray {
        val data = Random(seed).nextBytes(size)
        // A Matroska signature so content sniffing sees a video.
        byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte()).copyInto(data)
        // Bytes yEnc must escape, and NNTP must dot-stuff, at awkward places.
        for (i in 0 until size step 997) data[i] = listOf(0xD6, 0xE0, 0xE3, 0x13, 0x04, 0xDF, 0x00).random(Random(i)).toByte()
        return data
    }

    private fun preparer(p: NntpPool, readAhead: Int = 4): UsenetMediaPreparer =
        UsenetMediaPreparer(SegmentFetcher(p, executor), p, readAhead)

    // ---- codecs ---------------------------------------------------------------------------------

    @Test fun yencRoundTripWithEscapesAndCrc() {
        val data = ByteArray(5000) { (it * 31 + 7).toByte() }
        val encoded = UsenetTestKit.yencEncode(data.copyOfRange(1000, 3000), "a b.mkv", 5000, part = 2, total = 3, begin = 1000)
        val part = Yenc.decode(encoded)
        assertEquals("a b.mkv", part.name)
        assertEquals(5000L, part.fileSize)
        assertEquals(1000L, part.begin)
        assertArrayEquals(data.copyOfRange(1000, 3000), part.data)
        assertEquals(true, part.crcOk)
    }

    @Test fun nzbParserReadsFilesAndNames() {
        val f = UsenetTestKit.post(nntp, "Movie.2020.1080p.mkv", video(1000), 400)
        val nzb = NzbParser.parse(UsenetTestKit.nzbXml(listOf(f)))
        assertEquals(1, nzb.files.size)
        assertEquals("Movie.2020.1080p.mkv", nzb.files[0].fileName)
        assertEquals(3, nzb.files[0].segments.size)
        assertEquals("Test", nzb.meta["title"])
        assertEquals("x.part01.rar", NzbFile.fileNameFromSubject("[01/57] - \"x.part01.rar\" yEnc (1/80)"))
        assertEquals("x.r00", NzbFile.fileNameFromSubject("x.r00 yEnc (1/80)"))
    }

    @Test fun rarStoreParsesRar4AndRar5() {
        val data = video(3000)
        for ((label, vols) in listOf("rar4" to UsenetTestKit.rar4Volumes("Movie.mkv", data, 1200), "rar5" to UsenetTestKit.rar5Volumes("Movie.mkv", data, 1200))) {
            assertEquals(label, 3, vols.size)
            var joined = ByteArray(0)
            vols.forEachIndexed { i, v ->
                val vol = RarStore.parseVolume(v.size.toLong()) { off, len -> v.copyOfRange(off.toInt(), minOf(v.size, off.toInt() + len)) }
                val e = vol.entries.single()
                assertEquals(label, "Movie.mkv", e.name)
                assertTrue(label, e.stored)
                assertFalse(label, e.encrypted)
                assertEquals(label, 3000L, e.unpackedSize)
                assertEquals(label, i > 0, e.continuesFromPrevious)
                assertEquals(label, i < 2, e.continuesInNext)
                joined += v.copyOfRange(e.dataOffset.toInt(), (e.dataOffset + e.dataSize).toInt())
            }
            assertArrayEquals(label, data, joined)
        }
    }

    // ---- NNTP -----------------------------------------------------------------------------------

    @Test fun nntpLoginStatAndBody() {
        val f = UsenetTestKit.post(nntp, "a.mkv", video(2000), 1000)
        val p = pool()
        assertTrue(p.stat(f.segments[0].messageId))
        assertFalse(p.stat("missing@test"))
        val part = Yenc.decode(p.body(f.segments[1].messageId))
        assertEquals(1000L, part.begin)
        try { p.body("missing@test"); fail() } catch (_: NntpArticleMissingException) { }
    }

    @Test fun nntpWrongPasswordIsAnAuthError() {
        val p = pool(password = "nope")
        try { p.stat("x@test"); fail() } catch (_: NntpAuthException) { }
    }

    // ---- streaming ------------------------------------------------------------------------------

    private fun checkReads(media: PreparedMedia, data: ByteArray) {
        assertEquals(data.size.toLong(), media.source.size)
        val rnd = Random(9)
        repeat(40) {
            val off = rnd.nextInt(data.size)
            val len = rnd.nextInt(1, 70_000)
            val got = media.source.readFully(off.toLong(), len)
            assertArrayEquals("at $off+$len", data.copyOfRange(off, minOf(data.size, off + len)), got)
        }
        assertArrayEquals(data, media.source.readFully(0, data.size))
    }

    @Test fun plainVideoStreams() {
        val data = video(600_000)
        val nzb = NzbParser.parse(UsenetTestKit.nzbXml(listOf(
            UsenetTestKit.post(nntp, "Movie.2020.mkv", data, 50_000),
            UsenetTestKit.post(nntp, "Movie.2020.par2", ByteArray(100), 50_000)
        )))
        val media = preparer(pool()).prepare(nzb)
        assertEquals("Movie.2020.mkv", media.fileName)
        assertEquals("video/x-matroska", media.mimeType)
        checkReads(media, data)
    }

    @Test fun storedRar5SetStreamsWithoutReadingEveryVolumeFirst() {
        val data = video(1_000_000, seed = 3)
        val vols = UsenetTestKit.rar5Volumes("Show.S01E02.mkv", data, 120_000)
        val files = vols.mapIndexed { i, v -> UsenetTestKit.post(nntp, "Show.S01E02.part%02d.rar".format(i + 1), v, 30_000) }
        val p = pool()
        val media = preparer(p).prepare(NzbParser.parse(UsenetTestKit.nzbXml(files.shuffled(Random(1)))))
        assertEquals("Show.S01E02.mkv", media.fileName)
        // Prepare reads volume 1, 2 and the last one (plus read-ahead) — not all nine.
        assertTrue("fetched ${nntp.bodyRequests.get()}", nntp.bodyRequests.get() <= 3 + 4 + 2)
        checkReads(media, data)
    }

    @Test fun storedRar4OldNamingStreams() {
        val data = video(500_000, seed = 4)
        val vols = UsenetTestKit.rar4Volumes("Film.avi", data, 150_000)
        val names = listOf("film.rar", "film.r00", "film.r01", "film.r02")
        val files = vols.mapIndexed { i, v -> UsenetTestKit.post(nntp, names[i], v, 40_000) }
        val media = preparer(pool()).prepare(NzbParser.parse(UsenetTestKit.nzbXml(files.reversed())))
        assertEquals("Film.avi", media.fileName)
        checkReads(media, data)
    }

    @Test fun obfuscatedRarIsFoundByContent() {
        val data = video(400_000, seed = 5)
        val vols = UsenetTestKit.rar5Volumes("Movie.mkv", data, 100_000)
        val files = vols.mapIndexed { i, v ->
            val f = UsenetTestKit.post(nntp, "a8f3k2j${i}x", v, 30_000)
            f.copy(subject = "[${i + 1}/${vols.size}] - \"a8f3k2j${i}x\" yEnc (1/${f.segments.size})")
        }
        val media = preparer(pool()).prepare(NzbParser.parse(UsenetTestKit.nzbXml(files)))
        checkReads(media, data)
    }

    @Test fun compressedRarIsReportedUnsupported() {
        val vols = UsenetTestKit.rar4Volumes("Film.mkv", video(10_000), 20_000, compressed = true)
        val files = vols.mapIndexed { i, v -> UsenetTestKit.post(nntp, "film.part${i + 1}.rar", v, 40_000) }
        try {
            preparer(pool()).prepare(NzbParser.parse(UsenetTestKit.nzbXml(files)))
            fail()
        } catch (e: UsenetUnsupportedException) {
            assertTrue(e.message!!.contains("compressed"))
        }
    }

    @Test fun missingArticlesFailFastAtPrepare() {
        val data = video(300_000)
        val f = UsenetTestKit.post(nntp, "Movie.mkv", data, 20_000)
        nntp.articles.remove(f.segments[7].messageId)
        nntp.articles.remove(f.segments.last().messageId)
        try {
            preparer(pool()).prepare(NzbParser.parse(UsenetTestKit.nzbXml(listOf(f))))
            fail()
        } catch (e: UsenetUnsupportedException) {
            assertTrue(e.message, e.message!!.contains("gone"))
        }
    }

    @Test fun httpServerServesRanges() {
        val data = video(800_000, seed = 7)
        val f = UsenetTestKit.post(nntp, "Movie.mkv", data, 64_000)
        val nzb = NzbParser.parse(UsenetTestKit.nzbXml(listOf(f)))
        val p = pool(connections = 3)
        val server = UsenetStreamServer(0, prepare = { preparer(p, readAhead = 6).prepare(nzb) })
        server.start(5000, true)
        try {
            val http = OkHttpClient.Builder().readTimeout(20, TimeUnit.SECONDS).build()
            val url = server.urlFor("tok123", "Movie 2020 (1080p).mkv")
            assertTrue(url, url.endsWith("/usenet/tok123/Movie.2020.1080p.mkv"))
            http.newCall(Request.Builder().url(url).header("Range", "bytes=100000-299999").build()).execute().use { r ->
                assertEquals(206, r.code)
                assertEquals("bytes 100000-299999/800000", r.header("Content-Range"))
                assertArrayEquals(data.copyOfRange(100000, 300000), r.body!!.bytes())
            }
            http.newCall(Request.Builder().url(url).header("Range", "bytes=-1000").build()).execute().use { r ->
                assertEquals(206, r.code)
                assertArrayEquals(data.copyOfRange(799_000, 800_000), r.body!!.bytes())
            }
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                assertEquals(200, r.code)
                assertEquals("800000", r.header("Content-Length"))
                assertNotNull(r.header("Accept-Ranges"))
                assertArrayEquals(data, r.body!!.bytes())
            }
            http.newCall(Request.Builder().url(url).header("Range", "bytes=900000-").build()).execute().use { r ->
                assertEquals(416, r.code)
            }
            assertTrue("pool used ${nntp.maxConnections.get()} connections", nntp.maxConnections.get() <= 3)
        } finally {
            server.stop()
        }
    }

    // ---- indexer ---------------------------------------------------------------------------------

    @Test fun newznabResultsAndErrors() {
        val indexer = NewznabIndexer("i1", "Geek", "https://indexer.example", "key")
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:newznab="http://www.newznab.com/DTD/2010/feeds/attributes/">
            <channel><title>x</title>
            <item><title>Movie.2020.2160p.WEB-DL.mkv</title><link>https://indexer.example/getnzb/abc.nzb&amp;i=1&amp;r=key</link>
              <enclosure url="https://indexer.example/getnzb/abc.nzb" length="123" type="application/x-nzb"/>
              <newznab:attr name="size" value="8000000000"/><newznab:attr name="grabs" value="12"/></item>
            <item><title>Locked.2020.1080p</title><link>https://x/y.nzb</link><newznab:attr name="password" value="1"/></item>
            </channel></rss>""".toByteArray()
        val results = NewznabClient.parse(xml, indexer)
        assertEquals(1, results.size)
        assertEquals("https://indexer.example/getnzb/abc.nzb", results[0].nzbUrl)
        assertEquals(8_000_000_000L, results[0].sizeBytes)
        assertEquals(12, results[0].grabs)
        try {
            NewznabClient.parse("""<?xml version="1.0"?><error code="100" description="Incorrect user credentials"/>""".toByteArray(), indexer)
            fail()
        } catch (e: NewznabException) {
            assertTrue(e.message!!.contains("API key"))
        }
        val client = NewznabClient(OkHttpClient())
        assertEquals("https://indexer.example/api", client.apiUrl(indexer).toString())
        assertEquals("https://indexer.example/api", client.apiUrl(indexer.copy(url = "indexer.example/api?x=1")).toString())
    }

    @Test fun releaseMatching() {
        assertTrue(UsenetReleaseMatch.episodeMatches("Show.S01E02.1080p", 1, 2))
        assertTrue(UsenetReleaseMatch.episodeMatches("Show.S01E01E02.1080p", 1, 2))
        assertFalse(UsenetReleaseMatch.episodeMatches("Show.S01E12.1080p", 1, 2))
        assertTrue(UsenetReleaseMatch.titleMatches("The.Movie.2020.1080p", "The Movie", 2020))
        assertFalse(UsenetReleaseMatch.titleMatches("The.Movie.2008.1080p", "The Movie", 2020))
        assertFalse(UsenetReleaseMatch.titleMatches("The.Movies.2020", "The Movie", 2020))
        assertEquals("4K", UsenetReleaseMatch.quality("Movie.2020.2160p.UHD"))
    }
}

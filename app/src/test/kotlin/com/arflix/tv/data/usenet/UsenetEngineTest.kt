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

    private fun preparer(p: NntpArticleSource, readAhead: Int = 4): UsenetMediaPreparer =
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

    // ---- several providers ----------------------------------------------------------------------

    @Test fun backupProviderFillsMissingArticles() {
        FakeNntpServer().use { backupServer ->
            val data = video(300_000, seed = 7)
            val f = UsenetTestKit.post(nntp, "Movie.mkv", data, 20_000)
            UsenetTestKit.post(backupServer, "Movie.mkv", data, 20_000)
            val gone = listOf(f.segments[3].messageId, f.segments[7].messageId, f.segments.last().messageId)
            gone.forEach { nntp.articles.remove(it) }
            val backup = NntpPool(UsenetServerConfig("127.0.0.1", backupServer.port, ssl = false, connections = 2, backup = true)).also { pools += it }
            // Backup listed first on purpose: it still comes after the main provider.
            val group = NntpProviderGroup(listOf(backup, pool()))
            assertEquals(nntp.port, group.pools.first().config.port)
            val media = preparer(group).prepare(NzbParser.parse(UsenetTestKit.nzbXml(listOf(f))))
            checkReads(media, data)
            // The block account was only asked for the missing articles.
            assertTrue("backup served ${backupServer.bodyRequests.get()}", backupServer.bodyRequests.get() in 1..gone.size)
            assertTrue(group.stat(gone[0]))
            assertFalse(group.stat("nowhere@test"))
            try { group.body("nowhere@test"); fail() } catch (_: NntpArticleMissingException) { }
        }
    }

    @Test fun deadProviderIsSkipped() {
        val dead = java.net.ServerSocket(0).let { val port = it.localPort; it.close(); port }
        val deadPool = NntpPool(UsenetServerConfig("127.0.0.1", dead, ssl = false, connections = 2)).also { pools += it }
        val f = UsenetTestKit.post(nntp, "a.mkv", video(2000), 500)
        var now = 0L
        val group = NntpProviderGroup(listOf(deadPool, pool()), downForMs = 60_000, clock = { now })
        Yenc.decode(group.body(f.segments[0].messageId))
        // Marked down: the next articles go straight to the working provider.
        val started = System.nanoTime()
        f.segments.drop(1).forEach { Yenc.decode(group.body(it.messageId)) }
        assertTrue(System.nanoTime() - started < TimeUnit.SECONDS.toNanos(5))
        now = 61_000
        assertTrue(group.stat(f.segments[0].messageId))
    }

    private fun backupOf(server: FakeNntpServer) =
        NntpPool(UsenetServerConfig("127.0.0.1", server.port, ssl = false, connections = 2, backup = true)).also { pools += it }

    private fun fetchAll(source: NntpArticleSource, ids: List<String>, threads: Int) {
        val ex = Executors.newFixedThreadPool(threads)
        try {
            ids.map { id -> ex.submit { Yenc.decode(source.body(id)) } }.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            ex.shutdownNow()
        }
    }

    @Test fun idleConnectionsDroppedByTheServerDoNotCostBlockData() {
        FakeNntpServer().use { backupServer ->
            val f = UsenetTestKit.post(nntp, "a.mkv", video(40_000), 1000)
            UsenetTestKit.post(backupServer, "a.mkv", video(40_000), 1000)
            val group = NntpProviderGroup(listOf(pool(connections = 8), backupOf(backupServer)))
            fetchAll(group, f.segments.map { it.messageId }, threads = 8)
            nntp.dropConnections() // paused for a while
            Thread.sleep(200)
            fetchAll(group, f.segments.map { it.messageId }, threads = 8)
            assertEquals(0, backupServer.bodyRequests.get())
        }
    }

    @Test fun tooManyConnectionsConfiguredDoesNotCostBlockData() {
        FakeNntpServer().use { backupServer ->
            nntp.maxLogins = 3
            val f = UsenetTestKit.post(nntp, "a.mkv", video(60_000), 1000)
            UsenetTestKit.post(backupServer, "a.mkv", video(60_000), 1000)
            val group = NntpProviderGroup(listOf(pool(connections = 12), backupOf(backupServer)))
            Yenc.decode(group.body(f.segments[0].messageId))
            fetchAll(group, f.segments.map { it.messageId }, threads = 12)
            assertEquals(0, backupServer.bodyRequests.get())
        }
    }

    @Test fun articleIsNotCalledGoneWhileAMainProviderIsUnreachable() {
        val dead = java.net.ServerSocket(0).let { val port = it.localPort; it.close(); port }
        val deadMain = NntpPool(UsenetServerConfig("127.0.0.1", dead, ssl = false)).also { pools += it }
        val group = NntpProviderGroup(listOf(deadMain, pool()))
        // The second time the dead provider is skipped; the answer must stay the same.
        repeat(2) {
            try { group.body("only-on-dead@test"); fail() } catch (e: java.io.IOException) {
                assertFalse("$e", e is NntpArticleMissingException)
            }
        }
        // An unreachable backup doesn't hold up the verdict of the main provider.
        val deadBackup = NntpPool(UsenetServerConfig("127.0.0.1", dead, ssl = false, backup = true)).also { pools += it }
        assertFalse(NntpProviderGroup(listOf(pool(), deadBackup)).stat("gone@test"))
    }

    @Test fun unreachableProviderIsTriedLessAndLess() {
        var opened = 0
        val broken = NntpPool(UsenetServerConfig("127.0.0.1", 1, ssl = false)) { opened++; throw java.net.SocketTimeoutException() }
        val f = UsenetTestKit.post(nntp, "a.mkv", video(500), 500)
        var now = 0L
        val group = NntpProviderGroup(listOf(broken, pool()), downForMs = 60_000, clock = { now })
        val attemptsAt = mutableListOf<Long>()
        for (second in 0..600 step 10) {
            now = second * 1000L
            val before = opened
            group.body(f.segments[0].messageId)
            if (opened > before) attemptsAt += now / 1000
        }
        assertEquals(listOf(0L, 60L, 180L, 420L), attemptsAt)
        // Reachable again: back in use at once after a successful try.
        assertTrue(group.stat(f.segments[0].messageId))
    }

    @Test fun searchRevisionFollowsQualityAndIndexersOnly() {
        val ready = UsenetSettings(
            servers = listOf(UsenetServerConfig("news.example")),
            indexers = listOf(NewznabIndexer("1", "a", "https://a.example", "secretkey"))
        )
        assertEquals("", UsenetSettings().searchRevision)
        assertEquals("", ready.copy(enabled = false).searchRevision)
        assertEquals(ready.searchRevision, ready.copy(servers = ready.servers + UsenetServerConfig("b.example")).searchRevision)
        assertFalse(ready.searchRevision == ready.copy(quality = UsenetQualityFilter(maxResolution = "1080p")).searchRevision)
        assertFalse(ready.searchRevision == ready.copy(indexers = ready.indexers + ready.indexers).searchRevision)
    }

    @Test fun oldSingleProviderSettingsStillLoad() {
        val gson = com.google.gson.Gson()
        val old = gson.fromJson(
            """{"enabled":true,"server":{"host":"news.example","port":563,"ssl":true,"username":"u","password":"p","connections":20},"indexers":[]}""",
            UsenetSettings::class.java
        )
        assertEquals(listOf("news.example"), old.providers.map { it.host })
        assertFalse(old.providers.single().backup)
        assertEquals(UsenetQualityFilter(), old.quality)
        val migrated = old.withProviders(old.providers + UsenetServerConfig("block.example", backup = true))
        val back = gson.fromJson(gson.toJson(migrated), UsenetSettings::class.java)
        assertEquals(listOf("news.example", "block.example"), back.providers.map { it.host })
        assertTrue(back.providers[1].backup)
    }

    @Test fun qualityFilterAndSort() {
        val gb = 1L shl 30
        val releases = listOf(
            "Movie.2020.2160p.UHD.BluRay.REMUX.HEVC" to 60 * gb,
            "Movie.2020.2160p.WEB-DL.DDP5.1" to 15 * gb,
            "Movie.2020.1080p.BluRay.x264" to 10 * gb,
            "Movie.2020.1080p.WEBRip.x265" to 2 * gb,
            "Movie.2020.720p.HDTV" to 1 * gb,
            "Movie.2020.HDCAM" to gb / 2,
            "Movie.2020.Release" to 3 * gb
        )
        fun run(f: UsenetQualityFilter) = f.sorted(releases.filter { f.accepts(it.first, it.second) }, { it.first }, { it.second }).map { it.first }

        val default = run(UsenetQualityFilter())
        assertFalse(default.any { "HDCAM" in it })
        assertEquals("Movie.2020.2160p.UHD.BluRay.REMUX.HEVC", default.first())
        assertEquals("Movie.2020.Release", default.last()) // unknown resolution last, but kept

        val capped = run(UsenetQualityFilter(maxResolution = "1080p", minResolution = "1080p"))
        assertEquals(listOf("Movie.2020.1080p.BluRay.x264", "Movie.2020.1080p.WEBRip.x265", "Movie.2020.Release"), capped)

        val web = run(UsenetQualityFilter(preferredSource = UsenetSource.WEB_DL))
        assertEquals("Movie.2020.2160p.WEB-DL.DDP5.1", web.first())

        val sized = run(UsenetQualityFilter(maxSizeMb = 20 * 1024, minSizeMb = 1024, sort = UsenetQualityFilter.SORT_SIZE_ASC))
        assertEquals(listOf("Movie.2020.720p.HDTV", "Movie.2020.1080p.WEBRip.x265", "Movie.2020.Release", "Movie.2020.1080p.BluRay.x264", "Movie.2020.2160p.WEB-DL.DDP5.1"), sized)

        assertEquals(UsenetSource.REMUX, UsenetReleaseMatch.source("Movie.2020.1080p.BluRay.REMUX.AVC"))
        assertEquals(UsenetSource.WEB_DL, UsenetReleaseMatch.source("Show.S01E01.1080p.AMZN.WEB-DL.DDP5.1"))
        assertEquals(UsenetSource.WEBRIP, UsenetReleaseMatch.source("Show.S01E01.1080p.WEBRip.x264"))
        assertEquals("", UsenetReleaseMatch.source("Movie.2020.1080p.DTS-HD.MA"))
        assertEquals("SD", UsenetReleaseMatch.quality("Movie.2004.DVDRip.XviD"))
    }

    @Test fun releaseSourceIgnoresTheTitle() {
        fun src(s: String) = UsenetReleaseMatch.source(s)
        assertEquals(UsenetSource.WEB_DL, src("Show.S01E01.1080p.WEB.H264-GRP"))
        assertEquals(UsenetSource.WEB_DL, src("Show.S01E01E02.1080p.WEB.H264-GRP"))
        assertEquals("", src("Cam.2018.1080p.x264-GRP"))
        assertEquals("", src("Movie.2020.1080p.x264.ts"))
        assertEquals(UsenetSource.CAM, src("Madame.Web.2024.HDTS.x264-GRP"))
        assertEquals(UsenetSource.CAM, src("Movie.2024.1080p.HDCAM.x264"))
        assertEquals(UsenetSource.BLURAY, src("Blade.Runner.2049.2017.2160p.UHD.BluRay.x265"))
        assertEquals(UsenetSource.HDTV, src("Show.S02E05.The.Cam.720p.HDTV.x264"))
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

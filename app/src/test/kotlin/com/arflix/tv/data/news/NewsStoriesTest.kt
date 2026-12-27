package com.arflix.tv.data.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsStoriesTest {
    private val now = 1_800_000_000_000L
    private val hour = 60 * 60_000L

    private fun a(id: String, provider: String, title: String, hoursAgo: Double? = 1.0, summary: String = "", image: String? = "https://x.test/$id.jpg") =
        NewsArticle(link = "https://x.test/$id", title = title, summary = summary, imageUrl = image,
            publishedAt = hoursAgo?.let { now - (it * hour).toLong() }, providerId = provider)

    private val subjects = listOf("Fietsbrug Utrecht geopend", "Trein ontspoord Zwolle", "Belasting groente omlaag", "Museum krijgt schilderij",
        "Walvis strandt Texel", "Bakker wint loterij", "Kasteel verkocht miljoen", "Orkaan nadert Cuba", "Schaatser breekt record", "Vulkaan spuwt lava")

    private fun build(vararg feeds: List<NewsArticle>) =
        NewsStories.build(feeds.toList(), { if (it.providerId == "bbc") "en" else "nl" }, now)

    /** Enough other stories for common words to count as common. */
    private fun others(provider: String) = listOf("Gemeente Utrecht opent nieuwe fietsbrug", "Trein ontspoord bij Zwolle zonder gewonden",
        "Minister wil lagere belasting op groente", "Museum krijgt verloren schilderij terug").mapIndexed { i, t -> a("$provider$i", provider, "$t $provider", 5.0 + i) }

    @Test fun oneEventOfTwoOutletsIsOneStoryInTheSameLanguageOnly() {
        val stories = build(
            listOf(a("n1", "nos", "Uitzonderlijk warme kerst, alleen 2015 was nog zachter", image = null)) + others("nos"),
            listOf(a("u1", "nunl", "Alleen in 2015 was het warmer tijdens kerst dan dit jaar")) + others("nunl"),
            listOf(a("b1", "bbc", "Warmest kerst since 2015 alleen in Nederland")),
        )
        val merged = stories.first { it.others.isNotEmpty() }
        // The one with a picture is shown.
        assertEquals("nunl", merged.article.providerId)
        assertEquals(listOf("nos"), merged.others.map { it.providerId })
        assertTrue(stories.any { it.link.endsWith("b1") })
    }

    @Test fun oneSharedNameDoesNotMakeOneEvent() {
        val stories = build(
            listOf(a("n1", "nos", "Trump ontvangt Zelensky in Florida")),
            listOf(a("u1", "nunl", "Trump wil belasting op films verhogen")),
        )
        assertEquals(2, stories.size)
    }

    @Test fun newestFirstAndOldPiecesOnlyWhenThereIsLittleElse() {
        val fresh = (1..7).map { a("f$it", "nos", subjects[it], it.toDouble()) }
        val old = a("old", "nunl", "Terugblik zomerfestival Lowlands", 60 * 24.0)
        val stories = build(fresh.reversed(), listOf(old))
        assertFalse(stories.any { it.link.endsWith("old") })
        assertTrue(build(fresh.take(2), listOf(old)).any { it.link.endsWith("old") })
        assertTrue(stories.indexOfFirst { it.link.endsWith("f1") } < stories.indexOfFirst { it.link.endsWith("f6") })
    }

    @Test fun oneOutletNeverHasThreeInARowWhileAnotherHasSomething() {
        val nos = (1..6).map { a("n$it", "nos", subjects[it], 0.1) }
        val nu = (1..3).map { a("u$it", "nunl", subjects[6 + it], 9.0) }
        val ids = build(nos, nu).map { it.article.providerId }
        assertEquals(listOf("nos", "nos", "nunl", "nos", "nos", "nunl"), ids.take(6))
    }

    @Test fun picturesGetTheirLargeAddress() {
        assertEquals("https://ichef.bbci.co.uk/ace/standard/1024/cpsprodpb/a.jpg", NewsPictures.large("https://ichef.bbci.co.uk/ace/standard/240/cpsprodpb/a.jpg"))
        assertEquals("https://images.nu.nl/m/abc_wd1280/996/9/3639/3639/x.jpg", NewsPictures.large("https://images.nu.nl/m/abc_sqr256/996/9/3639/3639/x.jpg"))
        assertEquals("https://www.rappler.com/tachyon/a.jpg?w=1280", NewsPictures.large("https://www.rappler.com/tachyon/a.jpg?resize=75%2C75&crop_strategy=attention"))
        assertEquals("https://example.com/240/a.jpg", NewsPictures.large("https://example.com/240/a.jpg"))
    }

    @Test fun readStoriesKeepTheNewestMarks() {
        var raw: String? = null
        (1..450).forEach { raw = NewsReadStories.add(raw, listOf("https://x.test/$it")) }
        val read = NewsReadStories.decode(raw)
        assertEquals(400, read.size)
        assertTrue(NewsReadStories.markOf("https://x.test/450") in read)
        assertFalse(NewsReadStories.markOf("https://x.test/1") in read)
        assertEquals(raw, NewsReadStories.add(raw, listOf("https://x.test/450")))
    }

    @Test fun savedHeadlinesComeBackAsTheyWere() {
        val dir = java.nio.file.Files.createTempDirectory("news").toFile()
        val store = NewsFeedStore(dir)
        assertNull(store.read("nos|a"))
        val article = a("1", "nos", "Kop met \"aanhalingstekens\"", summary = "é", hoursAgo = 2.0).copy(smallImageUrl = "https://x.test/s.jpg", categories = listOf("sport", "nba"), author = "A. B.")
        store.write("nos|a", listOf(article, a("2", "nos", "Zonder datum", hoursAgo = null, image = null)), System.currentTimeMillis())
        val back = store.read("nos|a")!!.articles
        assertEquals(article, back[0])
        assertNull(back[1].publishedAt)
        assertNull(back[1].imageUrl)
        dir.deleteRecursively()
    }
}

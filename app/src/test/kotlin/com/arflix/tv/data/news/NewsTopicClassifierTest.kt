package com.arflix.tv.data.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewsTopicClassifierTest {
    private fun a(link: String, vararg categories: String) =
        NewsArticle(link = link, title = "t", providerId = "p", categories = categories.toList())

    @Test fun urlSectionsAndCategoryLabelsInSeveralLanguagesGiveTopics() {
        assertEquals(setOf(NewsTopic.SPORTS), NewsTopicClassifier.topicsOf(a("https://www.nu.nl/voetbal/6370001/ajax-wint.html")))
        assertEquals(setOf(NewsTopic.TECH), NewsTopicClassifier.topicsOf(a("https://www.spiegel.de/netzwelt/apps/some-story-a-123")))
        assertTrue(NewsTopicClassifier.matches(a("https://example.com/2026/11/29/story", "Science & Environment"), NewsTopic.SCIENCE))
        assertTrue(NewsTopicClassifier.matches(a("https://example.com/x/story", "Deportes"), NewsTopic.SPORTS))
    }

    @Test fun wordsMatchWholeOnlyAndTheSlugIsIgnored() {
        assertFalse(NewsTopicClassifier.matches(a("https://example.com/transport/story"), NewsTopic.SPORTS))
        // The last segment is the story's own slug: "sport" there is not a section.
        assertFalse(NewsTopicClassifier.matches(a("https://example.com/news/sport"), NewsTopic.SPORTS))
        assertTrue(NewsTopicClassifier.topicsOf(a("not a url")).isEmpty())
    }

    @Test fun filmNewsIsFoundInSectionsAndInCultureHeadlines() {
        assertTrue(NewsTopicClassifier.matches(a("https://www.nu.nl/film/6370001/story.html"), NewsTopic.FILM))
        val culture = NewsArticle(link = "https://nos.nl/artikel/1-x", title = "Nederlandse speelfilm wint prijs", providerId = "nos")
        assertTrue(NewsTopicClassifier.matches(culture, NewsTopic.FILM))
        assertFalse(NewsTopicClassifier.matches(culture.copy(title = "Dodgers win the World Series"), NewsTopic.FILM))
        // A section that covers more is narrowed; one of its own is taken whole.
        val nos = NewsProviders.presets.first { it.id == "nos" }.sourceFor(NewsTopic.FILM)!!
        assertTrue(nos.narrowTo == NewsTopic.FILM && nos.feedUrls.single().endsWith("cultuurenmedia"))
        assertTrue(NewsProviders.presets.first { it.id == "nunl" }.sourceFor(NewsTopic.FILM)!!.let { it.narrowTo == null && it.feedUrls.size == 2 })
    }
}

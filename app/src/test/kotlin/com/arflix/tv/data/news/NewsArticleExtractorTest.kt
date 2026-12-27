package com.arflix.tv.data.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Synthetic pages shaped like real news sites: a story among menus, share bars, ads and related links. */
class NewsArticleExtractorTest {
    private val para = "The council voted on Tuesday to expand the cycling network, adding forty kilometres of lanes, " +
        "three new bridges and a bike-share scheme that officials say will cut car trips in the centre."

    private fun page(body: String, head: String = "") = """
        <html><head><title>Story</title><meta property="og:image" content="/img/hero.jpg">$head</head><body>
        <header class="site-header"><nav><a href="/">Home</a><a href="/world">World</a><a href="/sport">Sport</a></nav></header>
        <div class="page has-sidebar">
          $body
          <aside class="sidebar"><h3>Most read</h3><ul><li><a href="/1">Another very long headline about something else entirely</a></li></ul></aside>
        </div>
        <div class="newsletter-signup"><p>Sign up for our newsletter to get the best stories every morning in your inbox.</p></div>
        <footer><p>Copyright 2026 Example News. All rights reserved. Terms, privacy and cookies.</p></footer>
        </body></html>
    """.trimIndent()

    @Test fun keepsTheStoryAndDropsBoilerplate() {
        val html = page("""
            <article>
              <h1>Big cycling plan</h1>
              <div class="share-bar"><a href="#">Share on X</a><a href="#">Facebook</a></div>
              <div class="text-block"><p>$para</p></div>
              <figure><img src="/img/inline.jpg" width="800" height="450"><figcaption>The new bridge</figcaption></figure>
              <div class="text-block"><p>$para Second.</p></div>
              <h2>What happens next</h2>
              <blockquote><p>"This is the biggest change to the city in decades," the mayor said.</p></blockquote>
              <div class="ad-slot"><p>Advertisement</p></div>
              <div class="text-block"><p>$para Third.</p></div>
              <ul><li>Forty kilometres of new protected lanes</li><li>Three bridges over the river by 2028</li></ul>
              <div class="related-stories"><p><a href="/a">Related: an older story about cycling in the city centre</a></p></div>
            </article>
        """.trimIndent())
        val article = NewsArticleExtractor.extract(html, "https://news.example.com/city/story", "Big cycling plan")
        assertNotNull(article)
        val blocks = article!!.blocks
        val paragraphs = blocks.filterIsInstance<ArticleBlock.Paragraph>().map { it.text }
        assertEquals(listOf(para, "$para Second.", "$para Third."), paragraphs)
        assertTrue(blocks.contains(ArticleBlock.Heading("What happens next")))
        assertTrue(blocks.any { it is ArticleBlock.Quote && it.text.contains("biggest change") })
        assertEquals(2, blocks.count { it is ArticleBlock.ListItem })
        assertEquals(ArticleBlock.Image("https://news.example.com/img/inline.jpg", "The new bridge"),
            blocks.first { it is ArticleBlock.Image })
        assertEquals("https://news.example.com/img/hero.jpg", article.imageUrl)
        val all = blocks.joinToString(" ") { it.toString() }
        assertFalse(all.contains("newsletter") || all.contains("Copyright") || all.contains("Most read") || all.contains("Share on"))
        assertFalse("the repeated title is dropped", blocks.any { it is ArticleBlock.Heading && it.text == "Big cycling plan" })
    }

    @Test fun teasersAndConsentWallsGiveNothing() {
        val html = page("<div class=\"consent\"><p>We use cookies. Accept all to continue reading this website.</p></div><p>Short teaser.</p>")
        assertNull(NewsArticleExtractor.extract(html, "https://news.example.com/x"))
    }

    @Test fun structuredArticleBodyIsTheFallbackForScriptRenderedPages() {
        val body = List(6) { "Sentence number $it of a story that is only in the structured data, long enough to count." }.joinToString(" ")
        val ld = """<script type="application/ld+json">{"@context":"https://schema.org","@graph":[{"@type":"WebPage"},
            {"@type":"NewsArticle","headline":"H","articleBody":"$body"}]}</script>"""
        val article = NewsArticleExtractor.extract(page("<div id=\"root\"></div>", ld), "https://news.example.com/x")
        assertNotNull(article)
        assertTrue(article!!.blocks.all { it is ArticleBlock.Paragraph })
        assertEquals(body.length, article.blocks.joinToString(" ") { (it as ArticleBlock.Paragraph).text }.length)
    }

    @Test fun lazyImagesUseTheirRealSourceAndTinyOnesAreSkipped() {
        val html = page("""
            <article>
              <p>$para</p><p>$para Two.</p><p>$para Three.</p>
              <figure><img src="data:image/gif;base64,R0lGOD" data-src="https://cdn.example.com/real.jpg"></figure>
              <img src="https://cdn.example.com/icon.png" width="20" height="20">
            </article>
        """.trimIndent())
        val images = NewsArticleExtractor.extract(html, "https://news.example.com/x")!!.blocks.filterIsInstance<ArticleBlock.Image>()
        assertEquals(listOf("https://cdn.example.com/real.jpg"), images.map { it.url })
    }

    @Test fun fullTextFeedContentNeedsNoPage() {
        val content = "<p>$para</p><p>$para Again.</p><p>$para And again.</p><p>The post Story appeared first on Example.</p>"
        val article = NewsArticleExtractor.fromFeedContent(content, "https://news.example.com/x")
        assertEquals(3, article!!.blocks.size)
        assertNull(NewsArticleExtractor.fromFeedContent("<p>Only a teaser.</p>", "https://news.example.com/x"))
    }

    @Test fun aStoryInBoxesWithinBoxesIsKeptWhole() {
        fun block(vararg texts: String) = texts.joinToString("", "<div class=\"a1\"><div class=\"b2\">", "</div></div>") { "<p>$it</p>" }
        val html = page("<article>" + block("The start. $para") + block("The middle. $para", "$para More.", "$para Even more.", "$para Most.") +
            block("The end. $para") + "</article>")
        val texts = NewsArticleExtractor.extract(html, "https://news.example.com/x")!!.blocks.filterIsInstance<ArticleBlock.Paragraph>().map { it.text }
        assertEquals(6, texts.size)
        assertTrue(texts.first().startsWith("The start.") && texts.last().startsWith("The end."))
    }

    @Test fun aSlideShowGivesPicturesInsteadOfBulletsAndLinksLoseTheirNote() {
        val html = page("""
            <article>
              <p>$para</p><p>$para Two.</p><p>See <a href="/x">the plan (opent in nieuw venster)</a> for the details of this.</p>
              <ul><li><figure><img src="https://cdn.example.com/one.jpg"><figcaption>The first bridge in the sun</figcaption></figure></li></ul>
            </article>
        """.trimIndent())
        val blocks = NewsArticleExtractor.extract(html, "https://news.example.com/x")!!.blocks
        assertTrue(blocks.none { it is ArticleBlock.ListItem })
        assertEquals(ArticleBlock.Image("https://cdn.example.com/one.jpg", "The first bridge in the sun"), blocks.last())
        assertTrue(ArticleBlock.Paragraph("See the plan for the details of this.") in blocks)
    }
}

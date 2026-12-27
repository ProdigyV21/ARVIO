package com.arflix.tv.data.news

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure parsing, kept free of networking so it can be tested against saved feeds. */
object NewsParsers {
    private const val MAX_ARTICLES = 60
    private const val MAX_PARAGRAPHS = 80
    private const val FUTURE_DATE_TOLERANCE_MS = 60 * 60_000L
    private const val MIN_FULL_CONTENT_CHARS = 1_200
    private const val MAX_CONTENT_CHARS = 200_000

    fun parseFeed(xml: String, provider: NewsProvider, now: Long = System.currentTimeMillis()): List<NewsArticle> {
        val doc = Jsoup.parse(xml, provider.url, Parser.xmlParser())
        // RSS 2.0 and RDF use <item>, Atom uses <entry>.
        val items = doc.select("item").ifEmpty { doc.select("entry") }
        return items.asSequence().mapNotNull { parseItem(it, provider, now) }
            .distinctBy { it.link }.take(MAX_ARTICLES).toList()
    }

    private fun parseItem(item: Element, provider: NewsProvider, now: Long): NewsArticle? {
        val title = plainText(item.childText("title"))
        val links = item.children().filter { it.tagName() == "link" }
        // Atom lists several links (enclosures, replies); the story is the alternate one.
        val link = (links.firstOrNull { it.attr("rel").let { rel -> rel.isBlank() || rel == "alternate" } } ?: links.firstOrNull())?.let { linkElement ->
            linkElement.attr("href").ifBlank { linkElement.text() }
        }?.trim().orEmpty().ifBlank { item.childText("guid").trim() }
        if (title.isBlank() || !link.startsWith("http")) return null

        val descriptionHtml = item.childText("description").ifBlank { item.childText("summary") }
        val contentHtml = item.childText("content:encoded").ifBlank {
            item.children().firstOrNull { it.tagName() == "content" && it.attr("type") != "text" }?.text().orEmpty()
        }
        // Only a summary is kept: the feed's description, else the first paragraph of its content.
        val summary = plainText(descriptionHtml)
            .ifBlank { if (contentHtml.isNotBlank()) htmlParagraphs(contentHtml).firstOrNull().orEmpty() else "" }
            .let { if (it == title) "" else it }

        // Feeds such as the Guardian list the same picture at several sizes, smallest first.
        val media = item.children().flatMap { child ->
            if (child.tagName() == "media:group") child.children() else listOf(child)
        }.filter { it.tagName() == "media:content" || it.tagName() == "media:thumbnail" }
            .filter {
                it.attr("url").startsWith("http") &&
                    it.attr("medium").let { m -> m.isBlank() || m == "image" } &&
                    it.attr("type").let { t -> t.isBlank() || t.startsWith("image") }
            }
        val image = media.maxByOrNull { it.attr("width").toIntOrNull() ?: 0 }?.attr("url")
            ?: enclosedImage(item)
            ?: firstImage(descriptionHtml, provider.url) ?: firstImage(contentHtml, provider.url)

        val date = listOf("pubDate", "published", "updated", "dc:date")
            .firstNotNullOfOrNull { parseDate(item.childText(it)) }
            // Fox pins a promoted story dated days ahead: it has no real publish time to show.
            ?.takeIf { it - now <= FUTURE_DATE_TOLERANCE_MS }?.coerceAtMost(now)

        val categories = item.children().filter { it.tagName() == "category" || it.tagName() == "dc:subject" }
            .map { it.attr("term").ifBlank { it.text() }.let(::plainText).lowercase() }
            .filter { it.isNotBlank() && it.length <= 60 }.distinct().take(12)
        val author = (item.children().firstOrNull { it.tagName() == "dc:creator" }?.text()
            ?: item.children().firstOrNull { it.tagName() == "author" }?.let { a -> a.children().firstOrNull { it.tagName() == "name" }?.text() ?: a.text() })
            ?.let(::plainText)?.takeIf { it.isNotBlank() && it.length <= 80 && !it.contains('@') }
        // Kept only when it is a real story, not a teaser: the reader then needs no page fetch.
        val fullContent = contentHtml.takeIf { it.length in MIN_FULL_CONTENT_CHARS..MAX_CONTENT_CHARS }

        val largeImage = image?.let(NewsPictures::large)
        return NewsArticle(
            link = link,
            title = title,
            summary = summary,
            imageUrl = largeImage,
            smallImageUrl = image?.takeIf { it != largeImage },
            publishedAt = date,
            providerId = provider.id,
            categories = categories,
            contentHtml = fullContent,
            author = author,
        )
    }

    /** The feed's own name, used to label a custom feed the user added by URL. */
    fun feedTitle(xml: String): String? {
        val doc = Jsoup.parse(xml, "", Parser.xmlParser())
        return (doc.selectFirst("channel > title") ?: doc.selectFirst("feed > title"))
            ?.text()?.let(::plainText)?.takeIf { it.isNotBlank() }
    }

    fun htmlParagraphs(html: String): List<String> {
        val body = Jsoup.parseBodyFragment(html).body()
        body.select("script, style, figure, iframe").remove()
        val blocks = body.select("p, h2, h3, li").map { it.text().trim() }.filter { it.isNotBlank() }
        return blocks.ifEmpty { listOf(body.text().trim()).filter { it.isNotBlank() } }.take(MAX_PARAGRAPHS)
    }

    /** Feed text may be HTML, entity-encoded HTML, or both (Fox double-escapes apostrophes). */
    fun plainText(raw: String): String {
        var text = raw
        repeat(2) { text = Jsoup.parse(text).text() }
        return text.trim()
    }

    private fun firstImage(html: String, baseUrl: String): String? {
        if (html.isBlank() || !html.contains("<img", ignoreCase = true)) return null
        return Jsoup.parseBodyFragment(html, baseUrl).select("img[src]").firstOrNull { !isCounter(it) }?.absUrl("src")?.takeIf { it.startsWith("http") }
    }

    /** The largest attached picture. Some feeds attach two sizes, and a few do it with an Atom-style link. */
    private fun enclosedImage(item: Element): String? = item.children().mapNotNull { child ->
        val url = when {
            child.tagName() == "enclosure" -> child.attr("url")
            child.tagName() == "link" && child.attr("rel") == "enclosure" -> child.attr("href")
            else -> return@mapNotNull null
        }
        val type = child.attr("type")
        val isImage = type.startsWith("image") || type.isBlank() && imageFile.containsMatchIn(url)
        if (isImage && url.startsWith("http")) url to (child.attr("length").toLongOrNull() ?: 0L) else null
    }.maxByOrNull { it.second }?.first

    /** An invisible picture that only counts readers. */
    private fun isCounter(img: Element): Boolean =
        counterAddress.containsMatchIn(img.attr("src")) || listOf("width", "height").any { name -> img.attr(name).toIntOrNull()?.let { it <= 3 } == true }

    private val counterAddress = Regex("(rss|feed|tracking|counter)[-_]?pixel|/pixel\\.|/tracking/|spacer\\.|blank\\.gif", RegexOption.IGNORE_CASE)

    private val imageFile = Regex("\\.(jpe?g|png|webp)(\\?|$)", RegexOption.IGNORE_CASE)

    private val rfc822Lenient = DateTimeFormatter.ofPattern("EEE, d MMM yyyy HH:mm[:ss] [Z][z]", Locale.ENGLISH)

    fun parseDate(raw: String): Long? {
        val value = raw.trim().replace(Regex("\\s+"), " ")
        if (value.isEmpty()) return null
        return runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }
            .recoverCatching { ZonedDateTime.parse(value, rfc822Lenient).toInstant().toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }
            .getOrNull()
    }

    private fun Element.childText(tag: String): String =
        children().firstOrNull { it.tagName() == tag }?.text().orEmpty()
}

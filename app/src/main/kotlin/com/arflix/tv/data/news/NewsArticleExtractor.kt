package com.arflix.tv.data.news

import com.google.gson.JsonElement
import com.google.gson.JsonParser
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

/** One piece of a story as the reader shows it. */
sealed interface ArticleBlock {
    data class Paragraph(val text: String) : ArticleBlock
    data class Heading(val text: String) : ArticleBlock
    data class Quote(val text: String) : ArticleBlock
    data class ListItem(val text: String) : ArticleBlock
    data class Image(val url: String, val caption: String? = null) : ArticleBlock
}

data class ExtractedArticle(
    val blocks: List<ArticleBlock>,
    val imageUrl: String? = null,
    val author: String? = null,
) {
    val textLength: Int get() = blocks.sumOf { textOf(it).length }
    val wordCount: Int get() = blocks.sumOf { b -> textOf(b).split(' ').count { it.isNotBlank() } }

    private fun textOf(block: ArticleBlock) = when (block) {
        is ArticleBlock.Paragraph -> block.text
        is ArticleBlock.Heading -> block.text
        is ArticleBlock.Quote -> block.text
        is ArticleBlock.ListItem -> block.text
        is ArticleBlock.Image -> ""
    }
}

/**
 * Reader view of a publisher's article page: finds the element that holds the story's paragraphs and
 * keeps its text, sub-headings, quotes, lists and pictures, dropping navigation, ads, share bars and
 * "related" boxes. Falls back to the page's structured data (schema.org `articleBody`) when the markup
 * gives too little. Pure (no networking) so it can be tested against saved pages.
 */
object NewsArticleExtractor {
    /** Below this the page is a teaser, paywall or consent wall: the reader shows the feed text instead. */
    const val MIN_TEXT_CHARS = 400
    private const val MAX_BLOCKS = 400
    private const val MIN_PARAGRAPH_CHARS = 25

    private val STRIP_TAGS = "script, style, noscript, iframe, form, button, input, select, textarea, svg, canvas, " +
        "nav, footer, aside, template, dialog, object, embed, video, audio, link, meta"

    /** Class/id words of boilerplate containers. */
    private val NEGATIVE = Regex(
        "(^|[\\s_-])(comment|comments|share|sharing|social|related|promo|newsletter|subscribe|subscription|" +
            "advert|advertisement|ad|ads|adslot|dfp|sponsor|sponsored|cookie|consent|gdpr|banner|breadcrumb|" +
            "breadcrumbs|footer|sidebar|widget|popup|modal|outbrain|taboola|recommended|recommendations|" +
            "nav|navbar|navigation|menu|skip|toolbar|signup|trending|most-read|mostread|" +
            "more-stories|read-more|readmore|tags|tag-list|author-bio|byline-bio|disclaimer|correction-box|" +
            "masthead|header|topbar|login|visually-hidden|sr-only|print-only)" +
            "($|[\\s_-])",
        RegexOption.IGNORE_CASE,
    )
    private val STRONG_NEGATIVE = Regex("comment|outbrain|taboola|related|recommend|newsletter|promo", RegexOption.IGNORE_CASE)
    private val POSITIVE = Regex(
        "(^|[\\s_-])(article|articlebody|article-body|article-content|story|story-body|storybody|" +
            "entry-content|post-content|post-body|content-body|body-text|text-block|richtext|rich-text|" +
            "main-content|article-text|paywall-content)($|[\\s_-])",
        RegexOption.IGNORE_CASE,
    )
    private val BOILERPLATE_LINE = Regex(
        "^(advertisement|read more|related:|see also|sign up|subscribe|follow us|share this|click here|" +
            "listen to this article|lees ook|lees meer|mehr zum thema|lire aussi|leer más|leggi anche|" +
            "te puede interesar|the post .* appeared first on|for the latest from|download our app)\\b.*",
        RegexOption.IGNORE_CASE,
    )

    /** Headings of what comes under a story. */
    private val AFTER_STORY = Regex(
        "(related( (topics|stories|articles|content))?|more on this story|more from .*|get in touch|read more|recommended( stories)?|lees ook|meer over .*|" +
            "mehr zum thema|lesen sie auch|(à )?lire aussi|sur le même sujet|relaterat|så arbetar vi|relacionad[oa]s?|te puede interesar|leggi anche|leia também|les også|læs også|lue myös):?",
        RegexOption.IGNORE_CASE,
    )

    fun extract(html: String, baseUrl: String, title: String? = null): ExtractedArticle? =
        extract(Jsoup.parse(html, baseUrl), title)

    /** Note: cleans [doc] in place. */
    fun extract(doc: Document, title: String? = null): ExtractedArticle? {
        val metaImage = meta(doc, "og:image", "twitter:image")?.let { absolute(doc, it) }
        val metaAuthor = meta(doc, "author", "article:author", "parsely-author")?.takeIf { !it.startsWith("http") }
        val structured = structuredBody(doc)

        cleanUp(doc)
        val container = bestContainer(doc)
        val domBlocks = container?.let { collectBlocks(it, title) }.orEmpty()
        val dom = ExtractedArticle(domBlocks, metaImage, metaAuthor)

        val chosen = when {
            structured == null -> dom
            dom.textLength >= structured.length * 0.6 -> dom
            else -> ExtractedArticle(structuredBlocks(structured, title), metaImage, metaAuthor)
        }
        return chosen.takeIf { it.textLength >= MIN_TEXT_CHARS }?.let { finish(it) }
    }

    /** A feed that carries the whole story (content:encoded) needs no page fetch. */
    fun fromFeedContent(contentHtml: String, baseUrl: String, title: String? = null): ExtractedArticle? {
        val body = Jsoup.parseBodyFragment(contentHtml, baseUrl).body()
        body.select(STRIP_TAGS).remove()
        val article = ExtractedArticle(collectBlocks(body, title))
        return article.takeIf { it.textLength >= MIN_TEXT_CHARS }?.let { finish(it) }
    }

    private fun finish(article: ExtractedArticle): ExtractedArticle {
        val blocks = article.blocks
        // The hero picture is shown above the title: don't repeat it as the first inline picture.
        val firstImage = blocks.firstOrNull() as? ArticleBlock.Image
        val hero = article.imageUrl ?: firstImage?.url
        val trimmed = if (firstImage != null && sameImage(firstImage.url, hero)) blocks.drop(1) else blocks
        // The links to other stories below it are gone by now; so must their headings.
        val end = trimmed.withIndex().indexOfFirst { (i, b) -> i > trimmed.size / 2 && b is ArticleBlock.Heading && AFTER_STORY.matches(b.text) }
        val story = (if (end >= 0) trimmed.take(end) else trimmed).dropLastWhile { it is ArticleBlock.Heading }
        return article.copy(blocks = story.take(MAX_BLOCKS), imageUrl = hero)
    }

    private fun sameImage(a: String, b: String?): Boolean {
        if (b == null) return false
        fun key(u: String) = u.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
        return a == b || key(a) == key(b)
    }

    // ---- cleaning ----

    private fun cleanUp(doc: Document) {
        // Pictures that open large when pressed.
        doc.select("button:has(img)").unwrap()
        doc.select(STRIP_TAGS).remove()
        doc.select("[hidden], [aria-hidden=true], [role=navigation], [role=complementary], [role=banner], " +
            "[role=contentinfo], [role=dialog], [role=alert]").remove()
        doc.select("header").forEach { header ->
            // A header inside the article holds its title and byline, which the reader shows itself.
            header.remove()
        }
        val totalText = (paragraphText(doc.body()) + looseText(doc.body())).coerceAtLeast(1)
        val unlikely = doc.body().select("*").filter { el ->
            val tag = el.tagName()
            if (tag == "body" || tag == "html" || tag == "article" || tag == "main" || tag == "p") return@filter false
            val words = el.className() + " " + el.id()
            if (words.isBlank()) return@filter false
            NEGATIVE.containsMatchIn(words) && !POSITIVE.containsMatchIn(words) &&
                el.attr("itemprop") != "articleBody" &&
                // A layout wrapper ("has-sidebar") that holds the story itself must stay.
                (STRONG_NEGATIVE.containsMatchIn(words) || paragraphText(el) < totalText * 0.4)
        }
        unlikely.forEach { it.remove() }
        // Text set straight in a div with <br>s (older CMSes) becomes paragraphs, so it can be scored.
        for (div in doc.body().select("div")) {
            if (div.select("br").isEmpty() || div.children().any { it.tagName() in BLOCK_TAGS }) continue
            if (div.textNodes().sumOf { it.text().trim().length } < 100) continue
            val parts = looseParagraphs(div)
            div.empty()
            parts.forEach { div.appendElement("p").text(it) }
        }
    }

    private val BLOCK_TAGS = setOf("p", "div", "table", "ul", "ol", "section", "article", "h1", "h2", "h3", "h4",
        "blockquote", "figure", "pre", "main", "aside")

    // ---- finding the story ----

    private fun bestContainer(doc: Document): Element? {
        doc.selectFirst("[itemprop=articleBody]")?.takeIf { paragraphText(it) >= MIN_TEXT_CHARS }?.let { return it }

        val scores = HashMap<Element, Double>()
        for (p in doc.body().select("p, pre, td")) {
            val text = p.text()
            if (text.length < MIN_PARAGRAPH_CHARS) continue
            val score = 1.0 + text.count { it == ',' || it == '،' || it == '，' } + minOf(text.length / 100.0, 3.0)
            var ancestor = p.parent()
            var level = 0
            while (ancestor != null && level < 3 && ancestor.tagName() != "html") {
                val divider = when (level) { 0 -> 1.0; 1 -> 2.0; else -> 6.0 }
                scores[ancestor] = (scores[ancestor] ?: initialScore(ancestor)) + score / divider
                ancestor = ancestor.parent()
                level++
            }
        }
        if (scores.isEmpty()) return null
        fun adjusted(el: Element) = (scores[el] ?: 0.0) * (1 - linkDensity(el))
        // A class bonus must not let a one-paragraph box beat the element that holds the story's text.
        val text = scores.keys.associateWith(::paragraphText)
        val most = text.values.maxOrNull() ?: 0
        var top = scores.keys.filter { (text[it] ?: 0) >= most * 0.3 }.maxByOrNull(::adjusted) ?: return null
        // A story split into sibling blocks (one per paragraph group) lives in their common parent. The
        // blocks are often wrapped in boxes of their own, which are passed on the way up.
        var from = top
        repeat(6) {
            if (from.tagName() == "article" || from.tagName() == "main") return top
            val parent = from.parent() ?: return top
            if (parent.tagName() == "body" || parent.tagName() == "html") return top
            val threshold = adjusted(top) * 0.4
            val own = paragraphText(top)
            val beside = parent.children().filter { it !== from }
            val more = beside.any { adjusted(it) >= threshold } ||
                beside.filter { linkDensity(it) < 0.3 }.sumOf(::paragraphText) >= own * 0.25
            if (more) top = parent
            from = parent
        }
        return top
    }

    private fun initialScore(el: Element): Double {
        var score = when (el.tagName()) {
            "article" -> 10.0
            "main", "section" -> 5.0
            "div" -> 3.0
            "pre", "td", "blockquote" -> 3.0
            "ol", "ul", "dl", "form", "li" -> -3.0
            "h1", "h2", "h3", "h4", "h5", "h6", "th" -> -5.0
            else -> 0.0
        }
        val words = el.className() + " " + el.id()
        if (POSITIVE.containsMatchIn(words)) score += 25
        if (el.attr("itemprop") == "articleBody") score += 50
        return score
    }

    private fun paragraphText(el: Element) = el.select("p").sumOf { it.text().length }

    private fun looseText(el: Element) = el.select("div:has(br)").sumOf { d -> d.textNodes().sumOf { it.text().trim().length } }

    private fun linkDensity(el: Element): Double {
        val total = el.text().length.takeIf { it > 0 } ?: return 1.0
        val linked = el.select("a").sumOf { it.text().length }
        return linked.toDouble() / total
    }

    // ---- turning it into blocks ----

    private fun collectBlocks(root: Element, title: String?): List<ArticleBlock> {
        val out = ArrayList<ArticleBlock>()
        walk(root, out)
        val normalizedTitle = title?.trim()?.lowercase()
        return out.filterIndexed { index, block ->
            // Drop a repeated title and consecutive duplicates (mobile/desktop copies of one paragraph).
            !(index < 3 && block is ArticleBlock.Heading && block.text.lowercase() == normalizedTitle) &&
                !(index < 3 && block is ArticleBlock.Paragraph && block.text.lowercase() == normalizedTitle) &&
                (index == 0 || out[index - 1] != block)
        }.distinctBy { if (it is ArticleBlock.Image) it.url else it }
    }

    private fun walk(el: Element, out: MutableList<ArticleBlock>) {
        for (child in el.children()) {
            when (child.tagName()) {
                "p" -> {
                    child.select("img").forEach { img -> image(img, null)?.let(out::add) }
                    paragraph(child)?.let(out::add)
                }
                "h1", "h2", "h3", "h4", "h5" -> clean(child.text()).takeIf { it.length in 2..200 }
                    ?.let { out += ArticleBlock.Heading(it) }
                "blockquote" -> if (!isEmbed(child)) clean(child.text()).takeIf { it.length >= 10 }
                    ?.let { out += ArticleBlock.Quote(it) }
                "ul", "ol" -> if (linkDensity(child) < 0.5) {
                    child.children().filter { it.tagName() == "li" }.forEach { li ->
                        // A slide show is a list too: its items are pictures with their captions.
                        val picture = li.selectFirst("img")
                        if (picture != null && li.text().length > 300) walk(li, out)
                        else if (picture != null) image(picture, clean((li.select("figcaption, p").lastOrNull() ?: li).text()).ifBlank { null })?.let(out::add)
                        else clean(li.text()).takeIf { it.length >= 15 }?.let { out += ArticleBlock.ListItem(it) }
                    }
                }
                "figure", "picture" -> {
                    val caption = child.selectFirst("figcaption")?.text()?.let(::clean)?.takeIf { it.isNotBlank() }
                    child.selectFirst("img")?.let { image(it, caption) }?.let(out::add)
                }
                "img" -> image(child, null)?.let(out::add)
                "table" -> if (child.select("p").isNotEmpty()) walk(child, out)
                "pre" -> clean(child.text()).takeIf { it.isNotBlank() }?.let { out += ArticleBlock.Paragraph(it) }
                else -> {
                    // Text sitting directly in a div (with <br>s) instead of in paragraphs.
                    val looseText = child.textNodes().joinToString(" ") { it.text() }.let(::clean)
                    if (looseText.length >= 80 && child.children().none { it.tagName() == "p" }) {
                        looseParagraphs(child).forEach { out += ArticleBlock.Paragraph(it) }
                    } else {
                        walk(child, out)
                    }
                }
            }
        }
    }

    private fun paragraph(p: Element): ArticleBlock.Paragraph? {
        val text = clean(p.text())
        // Escaped block-editor comments leak into some feeds' content as text.
        if (text.isEmpty() || text.startsWith("<!--") || BOILERPLATE_LINE.matches(text)) return null
        if (text.length < 140 && linkDensity(p) > 0.6) return null
        return ArticleBlock.Paragraph(text)
    }

    private fun looseParagraphs(el: Element): List<String> {
        val parts = ArrayList<String>()
        val current = StringBuilder()
        for (node in el.childNodes()) {
            when {
                node is TextNode -> current.append(node.text())
                node is Element && node.tagName() == "br" -> { parts += current.toString(); current.clear() }
                node is Element -> current.append(node.text())
            }
        }
        parts += current.toString()
        return parts.map(::clean).filter { it.length >= MIN_PARAGRAPH_CHARS && !BOILERPLATE_LINE.matches(it) }
    }

    private fun isEmbed(el: Element): Boolean {
        val cls = el.className()
        return cls.contains("twitter") || cls.contains("instagram") || cls.contains("tiktok") || cls.contains("embed")
    }

    private fun image(img: Element, caption: String?): ArticleBlock.Image? {
        val candidates = listOf("data-src", "data-original", "data-lazy-src", "data-url", "src")
            .map { img.absUrl(it) }.filter { it.startsWith("http") }
        val fromSrcset = (img.attr("data-srcset").ifBlank { img.attr("srcset") }).let { largestFromSrcset(img, it) }
        val url = fromSrcset ?: candidates.firstOrNull() ?: return null
        if (url.endsWith(".svg") || url.endsWith(".gif") || url.contains("pixel") || url.contains("spacer")) return null
        val width = img.attr("width").toIntOrNull()
        val height = img.attr("height").toIntOrNull()
        if ((width != null && width < 200) || (height != null && height < 120)) return null
        return ArticleBlock.Image(url, caption?.take(300))
    }

    private fun largestFromSrcset(img: Element, srcset: String): String? {
        if (srcset.isBlank()) return null
        val best = srcset.split(',').mapNotNull { entry ->
            val parts = entry.trim().split(Regex("\\s+"))
            val url = parts.firstOrNull()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val size = parts.getOrNull(1)?.dropLast(1)?.toDoubleOrNull() ?: 1.0
            url to size
        }.filter { it.second <= 1600 }.maxByOrNull { it.second }?.first ?: return null
        return runCatching { java.net.URL(java.net.URL(img.baseUri()), best).toString() }.getOrNull()
    }

    private fun clean(text: String): String =
        text.replace('\u00a0', ' ').replace(NEW_WINDOW, "").replace(Regex("\\s+"), " ").trim()

    /** What sites add to their links for screen readers. */
    private val NEW_WINDOW = Regex(
        "\\s*[(\\[](opens? in (a )?new (window|tab)|(link )?opent in (een )?nieuw (venster|tabblad)|öffnet in (einem )?neuen (fenster|tab)|" +
            "(s'ouvre dans une |ouvre une )?nouvelle fenêtre|se abre en (una )?(ventana nueva|nueva ventana)|external|externe link)[)\\]]",
        RegexOption.IGNORE_CASE,
    )

    // ---- structured data ----

    /** schema.org Article/NewsArticle `articleBody` from the page's JSON-LD, when it has one. */
    private fun structuredBody(doc: Document): String? {
        val bodies = doc.select("script[type=application/ld+json]").mapNotNull { script ->
            runCatching { JsonParser.parseString(script.data()) }.getOrNull()?.let(::findArticleBody)
        }
        return bodies.maxByOrNull { it.length }?.takeIf { it.length >= MIN_TEXT_CHARS }
    }

    private fun findArticleBody(element: JsonElement): String? = when {
        element.isJsonArray -> element.asJsonArray.firstNotNullOfOrNull(::findArticleBody)
        element.isJsonObject -> {
            val obj = element.asJsonObject
            obj.get("articleBody")?.takeIf { it.isJsonPrimitive }?.asString
                ?: obj.get("@graph")?.let(::findArticleBody)
                ?: obj.get("mainEntity")?.let(::findArticleBody)
        }
        else -> null
    }

    private fun structuredBlocks(body: String, title: String?): List<ArticleBlock> {
        // articleBody is plain text; it may still carry HTML on some sites.
        val text = if (body.contains("</p>")) Jsoup.parseBodyFragment(body).body().select("p").joinToString("\n") { it.text() } else body
        val lines = text.split(Regex("\\n+")).map(::clean).filter { it.isNotBlank() }
        val paragraphs = if (lines.size > 1) lines else sentenceChunks(lines.firstOrNull().orEmpty())
        return paragraphs.filterNot { it.equals(title, ignoreCase = true) }.map { ArticleBlock.Paragraph(it) }
    }

    /** One long run of text reads better split into paragraphs of a few sentences. */
    private fun sentenceChunks(text: String): List<String> {
        val sentences = text.split(Regex("(?<=[.!?。])\\s+"))
        val out = ArrayList<String>()
        val current = StringBuilder()
        for (sentence in sentences) {
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
            if (current.length >= 350) { out += current.toString(); current.clear() }
        }
        if (current.isNotBlank()) out += current.toString()
        return out
    }

    private fun meta(doc: Document, vararg names: String): String? = names.firstNotNullOfOrNull { name ->
        doc.selectFirst("meta[property=$name], meta[name=$name]")?.attr("content")?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun absolute(doc: Document, url: String): String? =
        runCatching { java.net.URL(java.net.URL(doc.location().ifBlank { doc.baseUri() }), url).toString() }.getOrNull()
            ?.takeIf { it.startsWith("http") }
}

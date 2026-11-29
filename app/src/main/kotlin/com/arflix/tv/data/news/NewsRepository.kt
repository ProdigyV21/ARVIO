package com.arflix.tv.data.news

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NewsRepository @Inject constructor(okHttpClient: OkHttpClient) {
    // News sites are slow at times; never let one stall the shared client's queue for long.
    private val client = okHttpClient.newBuilder()
        .dispatcher(okhttp3.Dispatcher())
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private data class CachedFeed(val articles: List<NewsArticle>, val fetchedAt: Long)

    private val feeds = HashMap<String, CachedFeed>()

    suspend fun headlines(provider: NewsProvider, forceRefresh: Boolean = false): List<NewsArticle> {
        val cacheKey = provider.id + "|" + provider.url
        val cached = synchronized(feeds) { feeds[cacheKey] }
        if (!forceRefresh && cached != null && System.currentTimeMillis() - cached.fetchedAt < FEED_TTL_MS) {
            return cached.articles
        }
        val articles = NewsParsers.parseFeed(fetch(provider.url), provider)
        if (articles.isEmpty()) throw IOException("No articles in ${provider.url}")
        synchronized(feeds) { feeds[cacheKey] = CachedFeed(articles, System.currentTimeMillis()) }
        return articles
    }

    /**
     * The provider's stories on [topics], merged; with no topics (or a user-added feed) its main feed.
     * A topic comes from the provider's section feed when it has one, else from its main feed narrowed by
     * URL section or by [NewsTopicClassifier]. Fails only when every source of the provider failed.
     */
    suspend fun headlines(provider: NewsProvider, topics: List<NewsTopic>, forceRefresh: Boolean): List<NewsArticle> {
        if (topics.isEmpty() || provider.isCustom) return headlines(provider, forceRefresh)
        val sources = topics.mapNotNull { topic -> provider.sourceFor(topic)?.let { topic to it } }
        if (sources.isEmpty()) return emptyList()
        val feedUrls = sources.mapNotNull { it.second.feedUrl }.distinct()
        val sectionSource = NewsTopicSource(pathSections = sources.flatMap { it.second.pathSections }.distinct())
        val classifiedTopics = sources.filter { it.second.classify }.map { it.first }.toSet()
        val results = coroutineScope {
            val feedCalls = feedUrls.map { url ->
                async { runCatching { headlines(provider.copy(url = url), forceRefresh) } }
            }
            // All path-based and classified topics share one read of the main feed.
            val mainCall = if (sectionSource.pathSections.isNotEmpty() || classifiedTopics.isNotEmpty()) {
                async {
                    runCatching {
                        headlines(provider, forceRefresh).filter { a ->
                            sectionSource.matches(a.link) ||
                                classifiedTopics.isNotEmpty() && NewsTopicClassifier.topicsOf(a).any { it in classifiedTopics }
                        }
                    }
                }
            } else null
            (feedCalls + listOfNotNull(mainCall)).awaitAll()
        }
        results.firstOrNull { it.isFailure }?.takeIf { results.all { r -> r.isFailure } }?.getOrThrow()
        return NewsMerge.interleave(results.map { it.getOrNull().orEmpty() })
    }

    private val articles = object : LinkedHashMap<String, ExtractedArticle>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ExtractedArticle>?) = size > ARTICLE_CACHE_SIZE
    }

    /**
     * The whole story for the reader: from the feed when it carries the full text, else read from the
     * publisher's page (like a browser's reader view). Null when neither gives more than a teaser.
     */
    suspend fun fullArticle(article: NewsArticle): ExtractedArticle? {
        synchronized(articles) { articles[article.link] }?.let { return it }
        val fromFeed = article.contentHtml?.let { html ->
            withContext(Dispatchers.Default) { NewsArticleExtractor.fromFeedContent(html, article.link, article.title) }
        }
        val extracted = fromFeed ?: run {
            val page = fetchPage(article.link)
            withContext(Dispatchers.Default) { NewsArticleExtractor.extract(page, article.title) }
        } ?: return null
        synchronized(articles) { articles[article.link] = extracted }
        return extracted
    }

    /**
     * Reads an article page. It identifies as a reader app first: several news CDNs refuse a browser user
     * agent that does not come with a browser's TLS fingerprint, yet serve an honest client. A few only
     * serve browsers, so a refusal is retried once as a mobile browser.
     */
    private suspend fun fetchPage(url: String): org.jsoup.nodes.Document = withContext(Dispatchers.IO) {
        runCatching { fetchPageAs(url, READER_UA) }.getOrElse { first ->
            if (first is RefusedException) fetchPageAs(url, FALLBACK_BROWSER_UA) else throw first
        }
    }

    private class RefusedException(message: String) : IOException(message)

    private fun fetchPageAs(url: String, userAgent: String): org.jsoup.nodes.Document {
        val request = Request.Builder().url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", java.util.Locale.getDefault().toLanguageTag() + ",en;q=0.7")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code in REFUSED_CODES) throw RefusedException("HTTP ${response.code} for $url")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            val body = response.body ?: throw IOException("Empty page $url")
            val bytes = readCapped(body.byteStream(), MAX_PAGE_BYTES)
            // Jsoup reads the page's own <meta charset> when the server sends none.
            val charset = body.contentType()?.charset()?.name()
            return org.jsoup.Jsoup.parse(bytes.inputStream(), charset, response.request.url.toString())
        }
    }

    private fun readCapped(input: java.io.InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        input.use {
            while (out.size() < max) {
                val read = it.read(buffer, 0, minOf(buffer.size, max - out.size()))
                if (read < 0) break
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    /**
     * Reads a user-entered address once before it is saved, so a typo or a web page that is not a
     * feed is rejected up front. @return the feed's title, or null when it has none.
     */
    suspend fun probeFeed(provider: NewsProvider): String? {
        val xml = fetch(provider.url)
        val articles = NewsParsers.parseFeed(xml, provider)
        if (articles.isEmpty()) throw IOException("No articles in ${provider.url}")
        synchronized(feeds) { feeds[provider.id + "|" + provider.url] = CachedFeed(articles, System.currentTimeMillis()) }
        return NewsParsers.feedTitle(xml)
    }

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url)
            // Some feed servers answer unknown clients with a 403.
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            response.body?.string().orEmpty()
        }
    }

    private companion object {
        const val FEED_TTL_MS = 5 * 60_000L
        const val ARTICLE_CACHE_SIZE = 30
        const val MAX_PAGE_BYTES = 4 * 1024 * 1024
        const val READER_UA = "ARVIO (Linux; Android) news reader (+https://arvio.tv)"
        const val FALLBACK_BROWSER_UA = "Mozilla/5.0 (Android 14; Mobile; rv:133.0) Gecko/133.0 Firefox/133.0"
        val REFUSED_CODES = setOf(401, 402, 403, 406, 429)
        const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    }
}

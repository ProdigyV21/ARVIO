package com.arflix.tv.data.news

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NewsRepository @Inject constructor(@ApplicationContext context: Context, okHttpClient: OkHttpClient) {
    // News sites are slow at times; never let one stall the shared client's queue for long.
    private val client = okHttpClient.newBuilder()
        .dispatcher(okhttp3.Dispatcher())
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private data class CachedFeed(val articles: List<NewsArticle>, val fetchedAt: Long)

    private val feeds = HashMap<String, CachedFeed>()
    private val saved = NewsFeedStore(java.io.File(context.cacheDir, "news"))
    /** Topics without a feed of their own all read the main feed, at about the same moment. */
    private val feedLocks = HashMap<String, Mutex>()

    private fun keyOf(provider: NewsProvider) = provider.id + "|" + provider.url

    suspend fun headlines(provider: NewsProvider, forceRefresh: Boolean = false): List<NewsArticle> {
        val key = keyOf(provider)
        val asked = System.currentTimeMillis()
        val lock = synchronized(feedLocks) { feedLocks.getOrPut(key) { Mutex() } }
        return lock.withLock {
            val cached = synchronized(feeds) { feeds[key] }
            // Someone else may have refreshed it while this call was waiting.
            val fresh = cached != null && (cached.fetchedAt >= asked || !forceRefresh && asked - cached.fetchedAt < FEED_TTL_MS)
            if (fresh) cached.articles else {
                val articles = withContext(Dispatchers.Default) { NewsParsers.parseFeed(fetch(provider.url), provider) }
                if (articles.isEmpty()) throw IOException("No articles in ${provider.url}")
                keep(key, articles)
                articles
            }
        }
    }

    private suspend fun keep(key: String, articles: List<NewsArticle>) {
        val now = System.currentTimeMillis()
        synchronized(feeds) { feeds[key] = CachedFeed(articles, now) }
        withContext(Dispatchers.IO) { saved.write(key, articles, now) }
    }

    /** What this feed had last time, however old; reads no network. */
    private suspend fun savedHeadlines(provider: NewsProvider): List<NewsArticle> {
        val key = keyOf(provider)
        synchronized(feeds) { feeds[key] }?.let { return it.articles }
        val stored = withContext(Dispatchers.IO) { saved.read(key) } ?: return emptyList()
        synchronized(feeds) { if (key !in feeds) feeds[key] = CachedFeed(stored.articles, stored.fetchedAt) }
        return stored.articles
    }

    /**
     * The provider's stories on [topics], merged; with no topics (or a user-added feed) its main feed.
     * A topic comes from the provider's section feeds when it has them, else from its main feed narrowed by
     * URL section or by [NewsTopicClassifier]. Fails only when every source of the provider failed.
     */
    suspend fun headlines(provider: NewsProvider, topics: List<NewsTopic>, forceRefresh: Boolean): List<NewsArticle> =
        collect(provider, topics) { headlines(it, forceRefresh) }

    /** The same from what was read before, for the moment until the new headlines are in. Empty when there is nothing. */
    suspend fun savedHeadlines(provider: NewsProvider, topics: List<NewsTopic>): List<NewsArticle> =
        collect(provider, topics) { savedHeadlines(it) }

    private suspend fun collect(
        provider: NewsProvider,
        topics: List<NewsTopic>,
        read: suspend (NewsProvider) -> List<NewsArticle>,
    ): List<NewsArticle> {
        if (topics.isEmpty() || provider.isCustom) return read(provider)
        val sources = topics.mapNotNull { topic -> provider.sourceFor(topic)?.let { topic to it } }
        if (sources.isEmpty()) return emptyList()
        // A feed that serves one topic whole is not cut down for another.
        val sectionFeeds = sources.flatMap { (_, source) -> source.feedUrls.map { it to source.narrowTo } }
            .groupBy({ it.first }, { it.second }).mapValues { (_, narrow) -> if (null in narrow) null else narrow.first() }
        val sectionSource = NewsTopicSource(pathSections = sources.flatMap { it.second.pathSections }.distinct())
        val classifiedTopics = sources.filter { it.second.classify }.map { it.first }.toSet()
        val results = coroutineScope {
            val feedCalls = sectionFeeds.map { (url, narrowTo) ->
                async {
                    attempt {
                        val articles = read(provider.copy(url = url))
                        if (narrowTo == null) articles else articles.filter { NewsTopicClassifier.isAbout(it, narrowTo) }
                    }
                }
            }
            // All path-based and classified topics share one read of the main feed.
            val mainCall = if (sectionSource.pathSections.isNotEmpty() || classifiedTopics.isNotEmpty()) {
                async {
                    attempt {
                        read(provider).filter { a ->
                            sectionSource.matches(a.link) || classifiedTopics.any { NewsTopicClassifier.matches(a, it) }
                        }
                    }
                }
            } else null
            (feedCalls + listOfNotNull(mainCall)).awaitAll()
        }
        results.firstOrNull { it.isFailure }?.takeIf { results.all { r -> r.isFailure } }?.getOrThrow()
        return NewsMerge.interleave(results.map { it.getOrNull().orEmpty() })
    }

    private inline fun <T> attempt(block: () -> T): Result<T> =
        runCatching(block).onFailure { if (it is CancellationException) throw it }

    private val pictures = HashMap<String, String>()
    private val pictureSlots = Semaphore(PICTURE_LOOKUPS)

    /** The picture the story's own page gives for sharing, for feeds that carry none. Null when it has none either. */
    suspend fun pagePicture(article: NewsArticle): String? {
        synchronized(pictures) { pictures[article.link] }?.let { return it.ifEmpty { null } }
        val found = pictureSlots.withPermit {
            attempt { withContext(Dispatchers.IO) { pictureIn(fetchPageAs(article.link, READER_UA, MAX_HEAD_BYTES)) } }
        }
        // A page that could not be read is asked again another time.
        val url = found.getOrElse { return null }
        synchronized(pictures) { pictures[article.link] = url.orEmpty() }
        return url
    }

    private fun pictureIn(page: org.jsoup.nodes.Document): String? =
        page.select("meta[property=og:image], meta[name=og:image], meta[name=twitter:image]").asSequence()
            .map { it.absUrl("content") }.firstOrNull { it.startsWith("http") }?.let(NewsPictures::large)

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

    private fun fetchPageAs(url: String, userAgent: String, maxBytes: Int = MAX_PAGE_BYTES): org.jsoup.nodes.Document {
        val request = Request.Builder().url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", java.util.Locale.getDefault().toLanguageTag() + ",en;q=0.7")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code in REFUSED_CODES) throw RefusedException("HTTP ${response.code} for $url")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            val body = response.body ?: throw IOException("Empty page $url")
            val bytes = readCapped(body.byteStream(), maxBytes)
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
        keep(keyOf(provider), articles)
        return NewsParsers.feedTitle(xml)
    }

    /**
     * Some feed servers answer unknown clients with a 403, others exactly the ones that claim to be a
     * browser (The Guardian, FAZ, New Scientist): a refusal is asked once more as what this is.
     */
    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
        try {
            fetchAs(url, BROWSER_UA)
        } catch (e: RefusedException) {
            fetchAs(url, READER_UA)
        } catch (e: java.net.ProtocolException) {
            // Sent round in circles until OkHttp gave up.
            fetchAs(url, READER_UA)
        }
    }

    private fun fetchAs(url: String, userAgent: String): String {
        val request = Request.Builder().url(url)
            .header("User-Agent", userAgent)
            .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.8")
            .build()
        return client.newCall(request).execute().use { response ->
            if (response.code in REFUSED_CODES) throw RefusedException("HTTP ${response.code} for $url")
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            val text = response.body?.string().orEmpty()
            // A bot check or consent page in place of the feed.
            if (text.trimStart().take(15).lowercase().let { it.startsWith("<!doctype html") || it.startsWith("<html") }) throw RefusedException("A web page instead of a feed at $url")
            text
        }
    }

    private companion object {
        const val FEED_TTL_MS = 5 * 60_000L
        const val ARTICLE_CACHE_SIZE = 30
        const val MAX_PAGE_BYTES = 4 * 1024 * 1024
        /** Enough of a page for the picture in its head. */
        const val MAX_HEAD_BYTES = 120 * 1024
        const val PICTURE_LOOKUPS = 3
        const val READER_UA = "ARVIO (Linux; Android) news reader (+https://arvio.tv)"
        const val FALLBACK_BROWSER_UA = "Mozilla/5.0 (Android 14; Mobile; rv:133.0) Gecko/133.0 Firefox/133.0"
        val REFUSED_CODES = setOf(401, 402, 403, 406, 429)
        const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    }
}

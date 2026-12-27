package com.arflix.tv.data.news

import kotlin.math.exp
import kotlin.math.ln

/** One event on the News page: the article that is shown, and what other outlets wrote about it. */
data class NewsStory(val article: NewsArticle, val others: List<NewsArticle> = emptyList()) {
    /** The shown article's link; also the story's identity. */
    val link: String get() = article.link
}

/** Turns the feeds of several outlets into one list of stories, the most important first. Pure. */
object NewsStories {
    private const val MAX_STORIES = 40
    private const val HOUR_MS = 60 * 60_000L
    /** Two outlets write about one event within this time of each other. */
    private const val SAME_EVENT_HOURS = 30
    /** How much of two headlines has to agree. Higher for one outlet, whose follow-ups look alike. */
    private const val SAME_EVENT = 0.42
    private const val SAME_EVENT_ONE_OUTLET = 0.55
    /** One rare name in common is not enough: many stories are about the same country. */
    private const val MIN_SHARED_WORDS = 3
    private const val SUMMARY_CHARS = 220
    private const val MIN_WORD = 4
    private const val STEM = 5
    private const val UNKNOWN_AGE_HOURS = 14.0
    private const val OLD_HOURS = 14 * 24.0
    private const val KEEP_AT_LEAST = 6

    /**
     * [feeds] holds each outlet's articles in its own order; [languageOf] keeps a Dutch and an English
     * headline from being compared, which would only match on names.
     */
    fun build(feeds: List<List<NewsArticle>>, languageOf: (NewsArticle) -> String, now: Long = System.currentTimeMillis()): List<NewsStory> {
        val rank = HashMap<String, Int>()
        feeds.forEach { feed -> feed.forEachIndexed { index, article -> rank.merge(article.link, index, ::minOf) } }
        val articles = NewsMerge.interleave(feeds).let { all ->
            // Some section feeds keep pieces of months ago; they only stay when there is little else.
            val recent = all.filter { ageHours(it, now) <= OLD_HOURS }
            if (recent.size >= KEEP_AT_LEAST) recent else all
        }
        return group(articles, languageOf).map { event ->
            // The outlet the viewer reads the event from: with a picture first, then the newest.
            val shown = event.sortedWith(compareByDescending<NewsArticle> { it.imageUrl != null }.thenByDescending { it.publishedAt ?: 0L }).first()
            val others = event.filter { it.link != shown.link }
            val score = event.maxOf { recency(it, now) } +
                0.35 * (event.distinctBy { it.providerId }.size - 1).coerceAtMost(3) +
                0.35 * (1.0 - event.minOf { rank[it.link] ?: 20 }.coerceAtMost(20) / 20.0)
            NewsStory(shown, others) to score
        }.sortedByDescending { it.second }.map { it.first }.let(::spread).take(MAX_STORIES)
    }

    private fun ageHours(article: NewsArticle, now: Long): Double =
        article.publishedAt?.let { ((now - it).coerceAtLeast(0L)).toDouble() / HOUR_MS } ?: UNKNOWN_AGE_HOURS

    /** 1 when just published, half of that after about eight hours. */
    private fun recency(article: NewsArticle, now: Long): Double = exp(-ageHours(article, now) / 12.0)

    /** No more than two stories of one outlet in a row, as long as another one has something. */
    private fun spread(stories: List<NewsStory>): List<NewsStory> {
        val left = stories.toMutableList()
        val out = ArrayList<NewsStory>(stories.size)
        while (left.isNotEmpty()) {
            val last = out.lastOrNull()?.article?.providerId
            val full = last != null && out.size >= 2 && out[out.size - 2].article.providerId == last
            val next = if (full) left.indexOfFirst { it.article.providerId != last }.coerceAtLeast(0) else 0
            out += left.removeAt(next)
        }
        return out
    }

    private class Words(val article: NewsArticle, val language: String, val title: Set<String>, val all: Set<String>)

    private fun group(articles: List<NewsArticle>, languageOf: (NewsArticle) -> String): List<List<NewsArticle>> {
        val words = articles.map { a ->
            val title = wordsOf(a.title)
            Words(a, languageOf(a).substringBefore('-'), title, title + wordsOf(a.summary.take(SUMMARY_CHARS)))
        }
        // A word most stories use says little about which event a story is about.
        val frequency = words.groupBy { it.language }.mapValues { (_, list) ->
            HashMap<String, Int>().also { count -> list.forEach { w -> w.all.forEach { count.merge(it, 1, Int::plus) } } } to list.size
        }
        val groups = ArrayList<MutableList<Words>>()
        for (word in words) {
            val (count, total) = frequency.getValue(word.language)
            fun weight(w: String) = ln((total + 1.0) / (count[w] ?: 1))
            val group = groups.firstOrNull { group -> group.all { sameEvent(it, word, ::weight) } }
            if (group != null) group += word else groups += mutableListOf(word)
        }
        return groups.map { group -> group.map { it.article } }
    }

    private fun sameEvent(a: Words, b: Words, weight: (String) -> Double): Boolean {
        if (a.language != b.language || a.title.isEmpty() || b.title.isEmpty()) return false
        val timeA = a.article.publishedAt
        val timeB = b.article.publishedAt
        if (timeA != null && timeB != null && kotlin.math.abs(timeA - timeB) > SAME_EVENT_HOURS * HOUR_MS) return false
        val inB = a.title.filter { it in b.all }
        val inA = b.title.filter { it in a.all }
        if ((inA + inB).toSet().size < MIN_SHARED_WORDS) return false
        val shared = inB.sumOf(weight) + inA.sumOf(weight)
        val total = a.title.sumOf(weight) + b.title.sumOf(weight)
        val needed = if (a.article.providerId == b.article.providerId) SAME_EVENT_ONE_OUTLET else SAME_EVENT
        return total > 0 && shared / total >= needed
    }

    private val splitter = Regex("[^\\p{L}\\p{N}]+")
    private val marks = Regex("\\p{Mn}+")

    /** The words that say something, cut to their stem so that "warme" and "warmer" agree. */
    internal fun wordsOf(text: String): Set<String> =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(marks, "")
            .split(splitter).filter { it.length >= MIN_WORD || it.length >= 2 && it.all(Char::isDigit) }.mapTo(LinkedHashSet()) { it.take(STEM) }
}

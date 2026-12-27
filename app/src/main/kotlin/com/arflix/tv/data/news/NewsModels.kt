package com.arflix.tv.data.news

/** A news source; [url] is always an RSS 2.0, RDF or Atom feed that the publisher offers for reading. */
data class NewsProvider(
    val id: String,
    val name: String,
    val url: String,
    /** BCP-47 language of the provider's content, used for text direction and defaults. */
    val language: String,
    val isCustom: Boolean = false,
    /** Where this provider's stories on each topic come from, when it has a dedicated source for it. */
    val topics: Map<NewsTopic, NewsTopicSource> = emptyMap(),
    /** ISO 3166 country the provider is from, or [NewsProviders.INTERNATIONAL]; groups the sources picker. */
    val country: String = NewsProviders.INTERNATIONAL,
    /**
     * Topics without a dedicated source are picked out of the main feed by each story's categories and
     * URL path. Off for feeds that carry neither (breaking-news tickers).
     */
    val classifies: Boolean = true,
) {
    val isRtl: Boolean get() = language.substringBefore('-') in RTL_LANGUAGES

    /** How this provider covers [topic]: its own source, the classified main feed, or not at all. */
    fun sourceFor(topic: NewsTopic): NewsTopicSource? =
        topics[topic] ?: when {
            // Film news is a part of a provider's entertainment section, where it has one.
            topic == NewsTopic.FILM && topics[NewsTopic.ENTERTAINMENT]?.feedUrl != null ->
                topics.getValue(NewsTopic.ENTERTAINMENT).copy(narrowTo = NewsTopic.FILM)
            classifies && !isCustom -> NewsTopicSource(classify = true)
            else -> null
        }

    private companion object {
        val RTL_LANGUAGES = setOf("he", "iw", "ar", "fa", "ur")
    }
}

/** Interests a profile can narrow the News page to, stored by [id]. Declaration order is display order. */
enum class NewsTopic(val id: String) {
    FILM("film"),
    WORLD("world"),
    NATIONAL("national"),
    POLITICS("politics"),
    BUSINESS("business"),
    TECH("tech"),
    SCIENCE("science"),
    HEALTH("health"),
    CLIMATE("climate"),
    SPORTS("sports"),
    ENTERTAINMENT("entertainment"),
    GAMING("gaming");

    companion object {
        fun fromId(id: String): NewsTopic? = entries.firstOrNull { it.id == id }
    }
}

/**
 * A topic comes from the provider's own section feed, from its main feed narrowed to the stories whose
 * URL path has one of [pathSections] as a segment, or (with [classify]) from its main feed narrowed by
 * [NewsTopicClassifier]. A section feed that also covers other things is cut down to [narrowTo].
 */
data class NewsTopicSource(
    val feedUrl: String? = null,
    val pathSections: List<String> = emptyList(),
    val classify: Boolean = false,
    /** Further section feeds on the same topic. */
    val moreFeedUrls: List<String> = emptyList(),
    val narrowTo: NewsTopic? = null,
) {
    val feedUrls: List<String> get() = listOfNotNull(feedUrl) + moreFeedUrls

    fun matches(link: String): Boolean {
        val path = runCatching { java.net.URI(link).path }.getOrNull() ?: return false
        return pathSections.any { path.contains("/$it/") }
    }
}

data class NewsArticle(
    /** The article's canonical link; also its identity. */
    val link: String,
    val title: String,
    val summary: String = "",
    val imageUrl: String? = null,
    /** The feed's own, smaller picture when [imageUrl] is an enlarged one; for when that fails to load. */
    val smallImageUrl: String? = null,
    /** Epoch millis, or null when the feed gives no usable date. */
    val publishedAt: Long? = null,
    val providerId: String,
    /** The feed's own category labels for the story, lowercased. */
    val categories: List<String> = emptyList(),
    /** Full story HTML when the feed carries it (content:encoded / Atom content); used by the reader. */
    val contentHtml: String? = null,
    val author: String? = null,
)

object NewsMerge {
    /** Round-robin across lists: each keeps its own editorial order and none drowns the rest. */
    fun interleave(lists: List<List<NewsArticle>>): List<NewsArticle> {
        val out = ArrayList<NewsArticle>(lists.sumOf { it.size })
        val longest = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until longest) lists.forEach { list -> list.getOrNull(i)?.let(out::add) }
        // A main feed and its breaking-news feed often carry the same story under different links.
        return out.distinctBy { it.link }.distinctBy { it.title.trim().lowercase() }
    }
}

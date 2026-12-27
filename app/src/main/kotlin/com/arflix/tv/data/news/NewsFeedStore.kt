package com.arflix.tv.data.news

import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import java.io.File

/**
 * The last headlines of every feed, one small file each, so that the News page has something to show
 * the moment it opens and while a source is down. Full story texts are not kept.
 */
class NewsFeedStore(private val directory: File) {
    class Saved(val articles: List<NewsArticle>, val fetchedAt: Long)

    fun read(key: String, now: Long = System.currentTimeMillis()): Saved? = runCatching {
        val file = fileOf(key)
        if (!file.exists() || now - file.lastModified() > KEEP_MS) return null
        JsonReader(file.bufferedReader()).use { json ->
            var fetchedAt = 0L
            val articles = ArrayList<NewsArticle>()
            json.beginObject()
            while (json.hasNext()) when (json.nextName()) {
                "at" -> fetchedAt = json.nextLong()
                "articles" -> {
                    json.beginArray()
                    while (json.hasNext()) readArticle(json)?.let(articles::add)
                    json.endArray()
                }
                else -> json.skipValue()
            }
            json.endObject()
            Saved(articles, fetchedAt).takeIf { articles.isNotEmpty() }
        }
    }.getOrNull()

    fun write(key: String, articles: List<NewsArticle>, fetchedAt: Long) {
        runCatching {
            directory.mkdirs()
            val file = fileOf(key)
            val temporary = File.createTempFile("feed", ".tmp", directory)
            JsonWriter(temporary.bufferedWriter()).use { json ->
                json.beginObject()
                json.name("at").value(fetchedAt)
                json.name("articles").beginArray()
                articles.forEach { writeArticle(json, it) }
                json.endArray()
                json.endObject()
            }
            if (!temporary.renameTo(file)) temporary.delete()
            prune(fetchedAt)
        }
    }

    private fun prune(now: Long) {
        val files = directory.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        files.forEachIndexed { index, file -> if (index >= MAX_FILES || now - file.lastModified() > KEEP_MS) file.delete() }
    }

    private fun writeArticle(json: JsonWriter, article: NewsArticle) {
        json.beginObject()
        json.name("link").value(article.link)
        json.name("title").value(article.title)
        json.name("summary").value(article.summary)
        article.imageUrl?.let { json.name("image").value(it) }
        article.smallImageUrl?.let { json.name("small").value(it) }
        article.publishedAt?.let { json.name("date").value(it) }
        json.name("provider").value(article.providerId)
        article.author?.let { json.name("author").value(it) }
        json.name("categories").beginArray()
        article.categories.forEach(json::value)
        json.endArray()
        json.endObject()
    }

    private fun readArticle(json: JsonReader): NewsArticle? {
        var link = ""; var title = ""; var summary = ""; var provider = ""
        var image: String? = null; var small: String? = null; var author: String? = null
        var date: Long? = null
        val categories = ArrayList<String>()
        json.beginObject()
        while (json.hasNext()) {
            val name = json.nextName()
            when {
                name == "categories" && json.peek() == JsonToken.BEGIN_ARRAY -> {
                    json.beginArray()
                    while (json.hasNext()) categories += json.nextString()
                    json.endArray()
                }
                name == "date" -> date = json.nextLong()
                json.peek() != JsonToken.STRING -> json.skipValue()
                else -> json.nextString().let { value ->
                    when (name) {
                        "link" -> link = value
                        "title" -> title = value
                        "summary" -> summary = value
                        "image" -> image = value
                        "small" -> small = value
                        "provider" -> provider = value
                        "author" -> author = value
                    }
                }
            }
        }
        json.endObject()
        if (link.isBlank() || title.isBlank()) return null
        return NewsArticle(link = link, title = title, summary = summary, imageUrl = image, smallImageUrl = small,
            publishedAt = date, providerId = provider, categories = categories, author = author)
    }

    private fun fileOf(key: String): File {
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return File(directory, hash.take(12).joinToString("") { "%02x".format(it) } + ".json")
    }

    private companion object {
        const val KEEP_MS = 3 * 24 * 60 * 60_000L
        const val MAX_FILES = 150
    }
}

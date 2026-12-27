package com.arflix.tv.data.repository

import android.util.Log
import com.arflix.tv.BuildConfig
import com.arflix.tv.data.api.TraktComment
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.model.Review
import com.arflix.tv.data.model.ReviewPage
import com.arflix.tv.data.model.ReviewSummary
import com.arflix.tv.network.OkHttpProvider
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Whose reviews: a film, a whole series, or one episode in TMDB numbering. */
data class ReviewTarget(
    val mediaType: MediaType,
    val tmdbId: Int,
    val imdbId: String?,
    val season: Int? = null,
    val episode: Int? = null
)

/**
 * Reviews for the details page. ARVIO's server picks the most liked ones from Trakt (and TMDB),
 * adds the summary and translates them, so the app and the web show the same. When it can't be
 * reached, or the title has no IMDb id, the app reads Trakt and TMDB itself: without a summary
 * and in the language people wrote in.
 */
@Singleton
class ReviewsRepository internal constructor(
    private val traktRepository: TraktRepository,
    private val mediaRepository: MediaRepository,
    private val serverUrl: String,
    private val httpClient: () -> OkHttpClient
) {
    @Inject
    constructor(traktRepository: TraktRepository, mediaRepository: MediaRepository) : this(
        traktRepository,
        mediaRepository,
        BuildConfig.PREMIUM_AI_URL,
        { OkHttpProvider.client.newBuilder().readTimeout(TRANSLATE_SECONDS, TimeUnit.SECONDS).callTimeout(TRANSLATE_SECONDS, TimeUnit.SECONDS).build() }
    )

    private val client by lazy(httpClient)

    suspend fun load(target: ReviewTarget): ReviewPage =
        fromServer(target, translate = false) ?: ReviewPage(reviews = fromTraktAndTmdb(target))

    /** The same page in the app's language, or null when that didn't work. Takes a few seconds the first time. */
    suspend fun translate(target: ReviewTarget): ReviewPage? = fromServer(target, translate = true)

    private suspend fun fromServer(target: ReviewTarget, translate: Boolean): ReviewPage? {
        val imdbId = target.imdbId?.takeIf { IMDB_ID.matches(it) } ?: return null
        val path = buildString {
            append(if (target.mediaType == MediaType.TV) "show" else "movie").append('/').append(imdbId)
            if (target.season != null && target.episode != null) append('/').append(target.season).append('/').append(target.episode)
        }
        val url = "${serverUrl.trimEnd('/')}/reviews/$path".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("lang", mediaRepository.contentLanguage)
            ?.apply { if (translate) addQueryParameter("translate", "1") }
            ?.build() ?: return null
        return try {
            runInterruptible(Dispatchers.IO) {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.isSuccessful) parseReviewPage(JSONObject(response.body?.string().orEmpty())) else {
                        Log.w(TAG, "HTTP ${response.code}")
                        null
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "network: ${e.javaClass.simpleName}")
            null
        } catch (e: JSONException) {
            Log.w(TAG, "unexpected answer")
            null
        }
    }

    private suspend fun fromTraktAndTmdb(target: ReviewTarget): List<Review> {
        val id = target.imdbId?.takeIf { IMDB_ID.matches(it) } ?: target.tmdbId.toString()
        val comments = when {
            target.mediaType != MediaType.TV -> traktRepository.getMovieComments(id, page = 1, limit = 60, sort = "likes")
            target.season != null && target.episode != null ->
                traktRepository.getEpisodeComments(id, target.season, target.episode, page = 1, limit = 60, sort = "likes")
            else -> traktRepository.getShowComments(id, page = 1, limit = 60, sort = "likes")
        }
        val reviews = pickReviews(comments.filter { it.parentId == null && !it.spoiler }.map { it.toReview() })
        if (reviews.isNotEmpty() || target.season != null) return reviews
        return pickReviews(mediaRepository.getReviews(target.mediaType, target.tmdbId))
    }

    private companion object {
        const val TAG = "Reviews"
        const val TRANSLATE_SECONDS = 45L
        val IMDB_ID = Regex("tt\\d{5,10}")
    }
}

private fun TraktComment.toReview() = Review(
    id = "trakt-$id",
    author = user?.name?.trim()?.takeIf { it.isNotEmpty() } ?: user?.username?.trim()?.takeIf { it.isNotEmpty() } ?: "Trakt",
    authorUsername = user?.username.orEmpty(),
    content = comment,
    rating = userStats?.rating?.takeIf { it in 1..10 }?.toFloat(),
    createdAt = createdAt,
    likes = likes
)

private const val MAX_REVIEWS = 10
private const val MIN_CHARS = 40
private const val MIN_WORDS = 6
private const val MAX_CHARS = 3_000

/** The most liked reviews, long or short, one per person. */
internal fun pickReviews(reviews: List<Review>): List<Review> = reviews
    .map { it.copy(content = cleanReviewText(it.content)) }
    .filter { isWorthShowing(it.content) }
    .sortedWith(compareByDescending<Review> { it.likes }.thenByDescending { it.createdAt })
    .distinctBy { it.authorUsername.ifBlank { it.author } }
    .distinctBy { it.content.lowercase(Locale.US).take(140) }
    .take(MAX_REVIEWS)

internal fun cleanReviewText(raw: String): String {
    val text = raw
        .replace(ReviewRegexes.markdownLink, "$1")
        .replace(ReviewRegexes.htmlTag, " ")
        .replace(ReviewRegexes.emphasis, "$2")
        .replace(ReviewRegexes.emphasis, "$2")
        .replace(ReviewRegexes.quoteOrHeading, "")
        .replace(ReviewRegexes.spaces, " ")
        .replace(ReviewRegexes.lineBreaks, "\n\n")
        .trim()
    return if (text.length <= MAX_CHARS) text else text.take(MAX_CHARS).substringBeforeLast(' ') + " …"
}

/** Whether there is enough to read once the hidden parts are out of sight. */
private fun isWorthShowing(text: String): Boolean {
    if (ReviewRegexes.spam.containsMatchIn(text)) return false
    if (text.count { it == '$' } > 2 || text.count { it == '!' } > 6) return false
    val visible = reviewParts(text).filterNot { it.isSpoiler }.joinToString(" ") { it.text }
    val filled = visible.count { !it.isWhitespace() }
    return visible.length >= MIN_CHARS &&
        visible.split(ReviewRegexes.anySpace).count { it.length > 1 } >= MIN_WORDS &&
        visible.count { it.isLetter() } >= filled * 0.45f
}

internal data class ReviewPart(val text: String, val isSpoiler: Boolean)

/** [text] cut at its `[spoiler]` tags. A part that is never closed runs to the end. */
internal fun reviewParts(text: String): List<ReviewPart> {
    val parts = mutableListOf<ReviewPart>()
    var start = 0
    var hidden = false
    fun add(end: Int) {
        if (end > start) parts += ReviewPart(text.substring(start, end), hidden)
    }
    ReviewRegexes.spoilerTag.findAll(text).forEach { tag ->
        add(tag.range.first)
        hidden = tag.groupValues[1].isEmpty()
        start = tag.range.last + 1
    }
    add(text.length)
    return parts
}

internal fun parseReviewPage(json: JSONObject): ReviewPage {
    val points = json.optJSONObject("points")
    return ReviewPage(
        reviews = json.optJSONArray("reviews").mapObjects { review ->
            Review(
                id = review.getString("id"),
                author = review.getString("author"),
                content = review.getString("text"),
                rating = review.optInt("rating").takeIf { it in 1..10 }?.toFloat(),
                createdAt = review.optString("date"),
                likes = review.optInt("likes"),
                language = review.optString("language"),
                isSpoiler = review.optBoolean("spoiler"),
                translation = review.optString("translation").takeIf { it.isNotBlank() }
            )
        },
        summary = json.optJSONObject("summary")?.let { summary ->
            val votes = summary.optJSONArray("distribution")
            ReviewSummary(
                votes = summary.optInt("votes"),
                positivePercent = summary.optInt("positive"),
                distribution = List(10) { votes?.optInt(it) ?: 0 }
            )
        },
        liked = points?.optJSONArray("good").strings(),
        criticised = points?.optJSONArray("bad").strings(),
        canTranslate = json.optBoolean("pending")
    )
}

private fun JSONArray?.mapObjects(transform: (JSONObject) -> Review): List<Review> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }.map(transform)

private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { optString(it) }.filter { it.isNotBlank() }

private object ReviewRegexes {
    val markdownLink = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    val htmlTag = Regex("<[^>]*>")
    /** *bold*, _italic_, ~~struck~~ and `code` around whole words; "s***" and "snake_case" stay as they are. */
    val emphasis = Regex("(?<![\\p{L}\\p{N}])(\\*{1,3}|_{1,3}|~~|`)([^\\s*_~`](?:[^\\n]*?[^\\s*_~`])?)\\1(?![\\p{L}\\p{N}])")
    val quoteOrHeading = Regex("^[ \\t]*[>#]+[ \\t]*", RegexOption.MULTILINE)
    val spaces = Regex("[^\\S\\n]+")
    val lineBreaks = Regex("\\s*\\n\\s*\\n\\s*")
    val anySpace = Regex("\\s+")
    val spoilerTag = Regex("\\[(/?)spoilers?]", RegexOption.IGNORE_CASE)
    val spam = Regex(
        "\\b(?:https?://|www\\.|discord\\.gg|t\\.me/|telegram|whatsapp|onlyfans|casino|betting|viagra|loan|crypto|airdrop|" +
            "promo\\s+code|coupon|download\\s+now|watch\\s+(?:free|online)|free\\s+stream)|" +
            "\\b[a-z0-9-]+\\.(?:com|net|org|xyz|top|click|link|site|online|shop|info)\\b",
        RegexOption.IGNORE_CASE
    )
}

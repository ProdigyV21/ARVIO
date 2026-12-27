package com.arflix.tv.data.news

import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.api.TmdbMediaItem
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.WatchHistoryRepository
import com.arflix.tv.data.repository.WatchlistRepository
import com.arflix.tv.util.Constants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.time.Year
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The films and series a story can link to: what the profile saved or is watching, and what everyone
 * is watching this week. A title a headline names itself is looked up when somebody gets to that story.
 */
@Singleton
class NewsTitleFinder @Inject constructor(
    private val watchlist: WatchlistRepository,
    private val history: WatchHistoryRepository,
    private val media: MediaRepository,
    private val tmdb: TmdbApi,
) {
    private var popular: List<NewsTitle> = emptyList()
    private var popularAt = 0L
    private var popularLanguage = ""
    private val looked = HashMap<String, NewsTitle?>()

    /** The profile's own titles come first: of two that fit equally well, that one is meant. */
    suspend fun knownTitles(): List<NewsTitle> = coroutineScope {
        val saved = async { attempt { watchlist.getLocalWatchlistItems().map { it.toTitle(NewsTitleSource.WATCHLIST) } } }
        val watching = async {
            attempt {
                history.getContinueWatching().mapNotNull { entry ->
                    val name = entry.title?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    NewsTitle(entry.show_tmdb_id, entry.media_type == "tv", name, NewsTitleSource.WATCHING)
                }
            }
        }
        val trending = async { attempt { popularTitles() } }
        listOf(watching, saved, trending).awaitAll().flatten().filter { it.id > 0 }.distinctBy { it.id to it.isSeries }
    }

    private suspend fun popularTitles(): List<NewsTitle> = coroutineScope {
        val language = media.contentLanguage
        val now = System.currentTimeMillis()
        if (popular.isNotEmpty() && language == popularLanguage && now - popularAt < POPULAR_TTL_MS) return@coroutineScope popular
        val found = listOf("movie", "tv").flatMap { type -> (1..2).map { type to it } }.map { (type, page) ->
            async {
                attempt {
                    tmdb.getTrending(type, "week", Constants.TMDB_API_KEY, language = language, page = page).results.mapNotNull { it.toTitle(type == "tv") }
                }
            }
        }.awaitAll().flatten()
        if (found.isNotEmpty()) { popular = found; popularAt = now; popularLanguage = language }
        found
    }

    /** The title [article]'s headline names itself, when TMDB has a recent one of exactly that name. */
    suspend fun lookUp(article: NewsArticle): NewsTitle? {
        val name = NewsTitleMatcher.namedTitle(article.title) ?: return null
        synchronized(looked) { if (name in looked) return looked[name] }
        val results = try { media.search(name) } catch (e: CancellationException) { throw e } catch (_: Exception) { return null }
        val thisYear = Year.now().value
        val found = results.filter { item ->
            val names = listOfNotNull(item.title, item.originalTitle)
            names.any { NewsTitleMatcher.sameName(it, name) } &&
                item.releaseYear()?.let { it in thisYear - RECENT_YEARS..thisYear + 2 } == true
        // Two recent titles of one name: no telling which.
        }.singleOrNull()?.toTitle(NewsTitleSource.POPULAR)
        synchronized(looked) { looked[name] = found }
        return found
    }

    private fun MediaItem.releaseYear(): Int? = (year.ifBlank { releaseDate.orEmpty() }).take(4).toIntOrNull()

    private fun MediaItem.toTitle(source: NewsTitleSource) =
        NewsTitle(id, mediaType == MediaType.TV, title, source, listOfNotNull(originalTitle?.takeIf { it != title }))

    private fun TmdbMediaItem.toTitle(isSeries: Boolean): NewsTitle? {
        val name = (title ?: name)?.takeIf { it.isNotBlank() } ?: return null
        val original = (originalTitle ?: originalName)?.takeIf { it.isNotBlank() && it != name }
        return NewsTitle(id, isSeries, name, NewsTitleSource.POPULAR, listOfNotNull(original))
    }

    private inline fun attempt(block: () -> List<NewsTitle>): List<NewsTitle> =
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }

    private companion object {
        const val POPULAR_TTL_MS = 3 * 60 * 60_000L
        const val RECENT_YEARS = 3
    }
}

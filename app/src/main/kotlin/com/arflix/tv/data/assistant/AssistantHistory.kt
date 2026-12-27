package com.arflix.tv.data.assistant

import android.content.Context
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.TraktRepository
import com.arflix.tv.data.repository.WatchHistoryRepository
import com.arflix.tv.data.repository.WatchlistRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** A title of the profile's own, as the assistant is told about it. */
internal data class AssistantTitle(
    val id: Int,
    val type: MediaType,
    val title: String,
    val year: Int,
    val state: State,
    val season: Int = 0,
    val episode: Int = 0,
    /** [season] and [episode] are the next one to watch, not the one in progress. */
    val next: Boolean = false,
) {
    enum class State { WATCHING, WATCHED, WATCHLIST }
}

/**
 * What the profile watched and saved, for suggestions and recaps. Only when the profile switched
 * that on ([isShared]): until then the server hears nothing about it. The switch belongs to this
 * profile on this device.
 */
@Singleton
class AssistantHistory @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
    private val traktRepository: TraktRepository,
    private val watchHistoryRepository: WatchHistoryRepository,
    private val watchlistRepository: WatchlistRepository,
    private val mediaRepository: MediaRepository,
) {
    private val prefs by lazy { context.getSharedPreferences("assistant", Context.MODE_PRIVATE) }
    private val films = ConcurrentHashMap<Int, AssistantTitle>()

    val isShared: Boolean get() = prefs.getBoolean(key(), false)

    fun setShared(on: Boolean) = prefs.edit().putBoolean(key(), on).apply()

    private fun key() = "share_history_${profileManager.getProfileIdSync()}"

    /** The rows for the server, or null while the switch is off. */
    internal suspend fun titlesJson(): JSONArray? = if (isShared) assistantTitlesJson(titles()) else null

    private suspend fun titles(): List<AssistantTitle> {
        val entries = watchHistoryRepository.getWatchHistory()
        val watching = traktRepository.getCachedContinueWatching().ifEmpty { traktRepository.loadPersistedContinueWatchingForStartup() }
            // Without a tracker or cloud history the series in progress are only on this device, as on Home.
            .ifEmpty {
                if (entries.isEmpty()) traktRepository.filterDismissedContinueWatchingItems(traktRepository.getLocalContinueWatchingSnapshot()) else emptyList()
            }
            .map { item ->
                AssistantTitle(
                    item.id, item.mediaType, item.title, yearOf(item.year), AssistantTitle.State.WATCHING,
                    item.season ?: 0, item.episode ?: 0, item.isUpNext,
                )
            }
        val history = entries.sortedByDescending { it.updated_at.orEmpty() }.map { entry ->
            val type = if (entry.media_type == "movie") MediaType.MOVIE else MediaType.TV
            AssistantTitle(
                entry.show_tmdb_id, type, entry.title.orEmpty(), yearOf(mediaRepository.getCachedItem(type, entry.show_tmdb_id)?.year.orEmpty()),
                AssistantTitle.State.WATCHED, entry.season ?: 0, entry.episode ?: 0,
            )
        }
        // Films marked as watched, here or at a tracker, are stored as numbers only. The newest are at the end.
        val named = history.filter { it.type == MediaType.MOVIE }.mapTo(HashSet()) { it.id }
        val films = filmsOf(traktRepository.getWatchedMoviesFromCache().toList().asReversed().filter { it !in named }.take(MAX_FILM_LOOKUPS))
        val saved = watchlistRepository.getCachedItems().ifEmpty { watchlistRepository.getLocalWatchlistItems() }
            .map { AssistantTitle(it.id, it.mediaType, it.title, yearOf(it.year), AssistantTitle.State.WATCHLIST) }
        return pickAssistantTitles(watching, history + films, saved)
    }

    /** [ids] with their names, as far as those are found within a moment; the rest follows with a later question. */
    private suspend fun filmsOf(ids: List<Int>): List<AssistantTitle> {
        val missing = ids.filterNot(films::containsKey)
        withTimeoutOrNull(FILM_LOOKUP_MS) {
            val slots = Semaphore(8)
            coroutineScope {
                missing.forEach { id ->
                    launch {
                        val film = slots.withPermit { mediaRepository.getLightweightMovie(id) } ?: return@launch
                        films[id] = AssistantTitle(id, MediaType.MOVIE, film.title, yearOf(film.year), AssistantTitle.State.WATCHED)
                    }
                }
            }
        }
        return ids.mapNotNull { films[it] }
    }

    private fun yearOf(text: String): Int = text.take(4).toIntOrNull() ?: 0
}

private const val MAX_FILM_LOOKUPS = 60
private const val FILM_LOOKUP_MS = 4_000L

/** Every title once, the most telling state first, and room for each kind within the server's limit. */
internal fun pickAssistantTitles(watching: List<AssistantTitle>, watched: List<AssistantTitle>, saved: List<AssistantTitle>): List<AssistantTitle> {
    val seen = HashSet<Pair<MediaType, Int>>()
    fun pick(titles: List<AssistantTitle>, max: Int) =
        titles.asSequence().filter { it.title.isNotBlank() && seen.add(it.type to it.id) }.take(max).toList()
    return pick(watching, 30) + pick(watched, 80) + pick(saved, 40)
}

internal fun assistantTitlesJson(titles: List<AssistantTitle>) = JSONArray(titles.mapIndexed { index, title ->
    JSONObject()
        .put("ref", "w${index + 1}")
        .put("title", title.title)
        .put("year", title.year)
        .put("media", if (title.type == MediaType.TV) "tv" else "movie")
        .put("state", title.state.name.lowercase())
        .put("season", title.season)
        .put("episode", title.episode)
        .put("next", title.next)
})

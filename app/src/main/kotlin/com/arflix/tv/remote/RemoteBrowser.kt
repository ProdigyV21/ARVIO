package com.arflix.tv.remote

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.CatalogRepository
import com.arflix.tv.data.repository.IptvChannelEdits
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.KidsContentFilter
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.TraktRepository
import com.arflix.tv.data.repository.WatchlistRepository
import com.arflix.tv.ui.screens.tv.live.isAdultGroup
import com.arflix.tv.ui.screens.tv.live.isRestrictedPlaylistGroup
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject

/** What a remote can look through: the profile that is open on the TV, nothing else. */
class RemoteBrowser @Inject constructor(
    private val media: Lazy<MediaRepository>,
    private val catalogs: Lazy<CatalogRepository>,
    private val trakt: Lazy<TraktRepository>,
    private val watchlist: Lazy<WatchlistRepository>,
    private val iptv: Lazy<IptvRepository>,
    private val kids: Lazy<KidsContentFilter>,
) {
    /** Null for a list that does not exist. For [atHome] see [pictureForRemote]. */
    suspend fun browse(what: String, atHome: Boolean, parameter: (String) -> String?): JSONObject? = withContext(Dispatchers.IO) {
        when (what) {
            "home" -> home(atHome)
            "search" -> parameter("q")?.trim()?.takeIf { it.length in 2..100 }?.let { query ->
                val found = media.get().search(query)
                // A kids profile hides what it has no age rating for yet. The phone asks only once, so wait for those.
                kids.get().filter(found)
                withTimeoutOrNull(4_000) { kids.get().state.first { ages -> found.none(ages::isUnknown) } }
                JSONObject().put("items", titles(found, atHome))
            }
            "episodes" -> episodes(parameter("id")?.toIntOrNull(), parameter("season")?.toIntOrNull(), atHome)
            "channels" -> channels(parameter("q")?.trim().orEmpty().take(100), atHome)
            else -> null
        }
    }

    private suspend fun home(atHome: Boolean) = coroutineScope {
        // One list that cannot be loaded must not take the other with it.
        val watching = async { runCatching { trakt.get().getContinueWatching().map { it.toMediaItem() } }.getOrDefault(emptyList()) }
        val saved = async { runCatching { watchlist.get().getLocalWatchlistItems() }.getOrDefault(emptyList()) }
        // The built-in rows as this profile arranged them on Home, without those it removed.
        val rows = async {
            runCatching {
                val builtIn = media.get().getHomeCategories().associateBy { it.id }
                catalogs.get().getCatalogs().mapNotNull { row -> builtIn[row.id]?.run { copy(title = row.customTitle ?: title) } }
            }.getOrDefault(emptyList())
        }
        JSONObject().put("watching", titles(watching.await(), atHome)).put("saved", titles(saved.await(), atHome)).put(
            "rows", JSONArray(rows.await().map { JSONObject().put("title", it.title).put("items", titles(it.items, atHome)) }),
        )
    }

    private suspend fun episodes(id: Int?, season: Int?, atHome: Boolean): JSONObject? {
        if (id == null || season == null || !kids.get().isAllowed(MediaType.TV, id)) return null
        val list = JSONArray()
        media.get().getSeasonEpisodes(id, season).forEach { episode ->
            list.put(JSONObject().put("season", episode.seasonNumber).put("episode", episode.episodeNumber)
                .put("title", episode.name).put("image", pictureForRemote(episode.stillPath, atHome)).put("watched", episode.isWatched))
        }
        return JSONObject().put("episodes", list).put("seasons", media.get().getTvDetails(id).seasonCount)
    }

    /** Favourites first; with a [query] the whole list is searched. */
    private suspend fun channels(query: String, atHome: Boolean): JSONObject {
        val repository = iptv.get()
        val favorites = repository.observeFavoriteChannels().first()
        val guide = repository.getMemoryCachedSnapshot()?.nowNext.orEmpty()
        val found = when {
            query.isNotEmpty() -> repository.pagedSearchChannels(query, MAX_CHANNELS)
            else -> {
                val order = favorites.withIndex().associate { (index, id) -> id to index }
                val first = repository.pagedChannelsByIds(favorites).sortedBy { order[it.id] }
                first + repository.pagedChannelWindow(null, null, 0, MAX_CHANNELS, shutGroups()).filterNot { it.id in order }
            }
        }
        val list = JSONArray()
        visible(found).take(MAX_CHANNELS).forEach { channel ->
            val now = guide[channel.id]?.now
            list.put(JSONObject().put("id", channel.id).put("name", IptvChannelEdits.names[channel.id] ?: channel.name).put("group", channel.group)
                .put("logo", pictureForRemote(channel.logo, atHome)).put("favorite", channel.id in favorites)
                .put("now", now?.title).put("from", now?.startUtcMillis).put("until", now?.endUtcMillis))
        }
        return JSONObject().put("channels", list)
    }

    /** The channel [id], unless the open profile may not see it. */
    suspend fun visibleChannel(id: String): IptvChannel? = withContext(Dispatchers.IO) { visible(iptv.get().pagedChannelsByIds(listOf(id))).firstOrNull() }

    /** Without hidden, PIN-locked and adult groups; a kids profile has no Live TV at all. */
    private suspend fun visible(channels: List<IptvChannel>): List<IptvChannel> {
        if (kids.get().activeLevel() != null) return emptyList()
        val shut = shutGroups()
        return channels.filterNot { isAdultGroup(it.group, it.name) || isRestrictedPlaylistGroup(it, shut) }
    }

    private suspend fun shutGroups(): Set<String> = iptv.get().run { observeHiddenGroups().first() + observeLockedGroups().first() }.toSet()

    private fun titles(items: List<MediaItem>, atHome: Boolean) = JSONArray().apply {
        // Only what TMDB knows can be opened by its number.
        kids.get().filter(items).filter { it.id > 0 && !it.isPlaceholder }.take(MAX_TITLES).forEach { item ->
            put(JSONObject().put("type", if (item.mediaType == MediaType.TV) "tv" else "movie").put("id", item.id)
                .put("title", item.title).put("year", item.year).put("overview", item.overview.take(400))
                .put("image", pictureForRemote(item.image, atHome)).put("backdrop", pictureForRemote(item.backdrop, atHome)).put("progress", item.progress)
                .put("season", item.nextEpisode?.seasonNumber).put("episode", item.nextEpisode?.episodeNumber))
        }
    }

    private companion object {
        const val MAX_TITLES = 60
        const val MAX_CHANNELS = 200
    }
}

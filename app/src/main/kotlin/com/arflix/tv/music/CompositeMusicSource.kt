package com.arflix.tv.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * All the user's music sources (their server and any addons) as one library. Every id is
 * prefixed with its source's key ("server~abc", "tv.arvio.music.audius~xyz"), so a later call
 * goes back to the source the item came from, also for favourites saved before another source
 * was added or removed. [keys] defaults to the sources' positions.
 *
 * The answers can be long (the charts are thousands of titles), so they are worked through on a
 * background thread, whatever thread asks.
 */
class CompositeMusicSource(
    private val sources: List<MusicSource>,
    keys: List<String> = sources.indices.map { it.toString() },
) : MusicSource {

    private val keys: List<String> = keys.map { it.replace(SEPARATOR, "_") }

    private fun tag(index: Int, id: String) = "${keys[index]}$SEPARATOR$id"
    private fun tagOrNull(index: Int, id: String?) = id?.let { tag(index, it) }

    /** The position of the source an id belongs to, and the id as that source knows it. */
    private fun route(id: String): Pair<Int, String>? {
        val index = keys.indexOf(id.substringBefore(SEPARATOR, "")).takeIf { it >= 0 } ?: return null
        return index to id.substringAfter(SEPARATOR)
    }

    private fun MusicAlbum.tagged(i: Int) = copy(id = tag(i, id), artistId = tagOrNull(i, artistId))
    private fun MusicArtist.tagged(i: Int) = copy(id = tag(i, id))
    private fun MusicTrack.tagged(i: Int) = copy(id = tag(i, id), albumId = tagOrNull(i, albumId))

    /** Runs [block] on every source at once; a source that fails is left out. */
    private suspend fun <T> each(block: suspend (Int, MusicSource) -> List<T>): List<T> = withContext(Dispatchers.Default) {
        sources.mapIndexed { i, source -> async { runCatching { block(i, source) }.getOrDefault(emptyList()) } }
            .flatMap { it.await() }
    }

    override suspend fun shelves(): List<MusicShelf> = shelves {}

    override suspend fun shelves(own: (List<MusicShelf>) -> Unit): List<MusicShelf> = withContext(Dispatchers.Default) {
        if (sources.size == 1) return@withContext sources[0].shelves().map { it.copy(albums = it.albums.map { a -> a.tagged(0) }) }
        // With several sources a failing one is skipped; with all failing the error still surfaces.
        val shelves = coroutineScope {
            val parts = sources.mapIndexed { i, source ->
                source to async {
                    runCatching { source.shelves().map { it.copy(key = "$i/${it.key}", albums = it.albums.map { a -> a.tagged(i) }) } }
                        .getOrDefault(emptyList())
                }
            }
            val (charts, theirs) = parts.partition { it.first is ChartsSource }
            val first = theirs.flatMap { it.second.await() }
            if (first.isNotEmpty() && charts.any { !it.second.isCompleted }) own(first)
            parts.flatMap { it.second.await() }
        }
        if (shelves.isEmpty()) return@withContext sources.first().shelves().map { it.copy(albums = it.albums.map { a -> a.tagged(0) }) }
        shelves
    }

    override suspend fun albums(shelf: AlbumShelf, size: Int): List<MusicAlbum> =
        each { i, source -> source.albums(shelf, size).map { it.tagged(i) } }
            .let { albums -> if (shelf == AlbumShelf.ALPHABETICAL) albums.sortedBy { it.name.lowercase() } else albums }

    override suspend fun artists(): List<MusicArtist> =
        each { i, source -> source.artists().map { it.tagged(i) } }.sortedBy { it.name.lowercase() }

    override suspend fun artistAlbums(artistId: String): List<MusicAlbum> = withContext(Dispatchers.Default) {
        val (index, id) = route(artistId) ?: return@withContext emptyList()
        sources[index].artistAlbums(id).map { it.tagged(index) }
    }

    override suspend fun albumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.Default) {
        val (index, id) = route(albumId) ?: return@withContext emptyList()
        sources[index].albumTracks(id).map { it.tagged(index) }
    }

    override suspend fun search(query: String): MusicSearchResult = withContext(Dispatchers.Default) {
        val parts = sources.mapIndexed { i, source ->
            async { i to runCatching { source.search(query) }.getOrDefault(MusicSearchResult()) }
        }.map { it.await() }
        MusicSearchResult(
            artists = parts.flatMap { (i, r) -> r.artists.map { it.tagged(i) } },
            albums = parts.flatMap { (i, r) -> r.albums.map { it.tagged(i) } },
            tracks = parts.flatMap { (i, r) -> r.tracks.map { it.tagged(i) } },
            playlists = parts.flatMap { (i, r) -> r.playlists.map { it.tagged(i) } },
        )
    }

    /** Unlike [search] this tells a failure apart from nothing found, when no source could answer. */
    override suspend fun searchTracks(query: String): List<MusicTrack> = withContext(Dispatchers.Default) {
        val answers = sources.withIndex().filter { it.value !is ChartsSource }
            .map { (i, source) -> async { runCatching { source.searchTracks(query).map { it.tagged(i) } } } }
            .map { it.await() }
        if (answers.isNotEmpty() && answers.all { it.isFailure }) answers.first().getOrThrow()
        answers.flatMap { it.getOrDefault(emptyList()) }
    }

    /** The seed's own source first (a server knows its own songs best), then the others in order. */
    override suspend fun radio(seed: MusicTrack): List<MusicTrack> = withContext(Dispatchers.Default) {
        val owner = route(seed.id)
        val order = listOfNotNull(owner?.first) + sources.indices.filter { it != owner?.first }
        for (i in order) {
            val own = if (owner != null && i == owner.first) seed.copy(id = owner.second) else seed
            val tracks = runCatching { sources[i].radio(own) }.getOrDefault(emptyList())
                .filter { it.id != own.id }
            if (tracks.isNotEmpty()) return@withContext tracks.map { it.tagged(i) }
        }
        emptyList()
    }

    override suspend fun reportPlayed(trackId: String) {
        val (index, id) = route(trackId) ?: return
        sources[index].reportPlayed(id)
    }

    companion object {
        const val SEPARATOR = "~"
    }
}

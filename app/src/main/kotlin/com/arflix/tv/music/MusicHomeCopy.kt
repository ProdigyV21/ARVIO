package com.arflix.tv.music

import com.google.gson.Gson
import java.io.File

/**
 * The Music start page as it was last time, so it opens at once and is refreshed behind it.
 * One file: a copy belongs to one profile, language and set of sources, and another one replaces it.
 */
class MusicHomeCopy(private val file: File) {
    data class Home(
        val shelves: List<MusicShelf> = emptyList(),
        val topSongs: List<MusicTrack> = emptyList(),
        val chartsPlayable: Boolean? = null,
    )

    private data class Stored(val owner: String? = null, val home: Home? = null)

    private var latest: Stored? = null

    /** Null when the copy is someone else's, or there is none. Reads the disk only the first time. */
    @Synchronized
    fun load(owner: String): Home? {
        val stored = latest ?: runCatching { Gson().fromJson(file.readText(), Stored::class.java) }.getOrNull()?.also { latest = it }
        return stored?.takeIf { it.owner == owner }?.home?.takeIf(::isWhole)
    }

    @Synchronized
    fun save(owner: String, home: Home) {
        if (home.shelves.isEmpty()) return
        val stored = Stored(owner, home)
        if (stored == latest) return
        latest = stored
        runCatching {
            // Written beside it first: the app may be closed halfway.
            val part = File(file.path + ".part")
            part.writeText(Gson().toJson(stored))
            if (!part.renameTo(file)) part.delete()
        }
    }

    /** A copy of an older version of the app may miss fields that are never null in the code. */
    @Suppress("SENSELESS_COMPARISON")
    private fun isWhole(home: Home) = !home.shelves.isNullOrEmpty() && home.topSongs != null &&
        home.shelves.all { shelf -> shelf.key != null && shelf.albums != null && shelf.albums.all { it.id != null && it.name != null && it.artist != null } } &&
        home.topSongs.all { it.id != null && it.title != null && it.artist != null && it.album != null && it.streamUrl != null }
}

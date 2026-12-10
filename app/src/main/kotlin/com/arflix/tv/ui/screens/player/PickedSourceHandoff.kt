package com.arflix.tv.ui.screens.player

import com.arflix.tv.data.model.StreamSource

/**
 * Carries the source a user picked on the details screen, and the list it came from, into the
 * player. The player route only holds the URL, so without this the player rebuilt a bare source
 * from that URL: the add-on's format hints were gone (an extensionless HLS link was opened as a
 * progressive file and failed once with 3003), and the source list was empty until a fresh
 * search finished, so a dead source had nothing to fail over to.
 */
internal object PickedSourceHandoff {
    // A handoff older than this belongs to an earlier navigation and is ignored.
    internal const val MAX_AGE_MS = 2 * 60_000L

    internal data class Picked(val stream: StreamSource, val streams: List<StreamSource>)

    private data class Entry(val picked: Picked, val atMs: Long)

    @Volatile
    private var entry: Entry? = null

    fun put(stream: StreamSource, streams: List<StreamSource>, nowMs: Long = System.currentTimeMillis()) {
        val url = stream.url?.trim().orEmpty()
        if (url.isBlank()) {
            entry = null
            return
        }
        val playable = streams.filter { !it.url.isNullOrBlank() || !it.infoHash.isNullOrBlank() }
        entry = Entry(Picked(stream, if (playable.any { it === stream }) playable else listOf(stream) + playable), nowMs)
    }

    /** The picked source for [url], once: a later player opened with the same URL starts clean. */
    fun take(url: String?, nowMs: Long = System.currentTimeMillis()): Picked? {
        val wanted = url?.trim().orEmpty()
        val current = entry ?: return null
        entry = null
        if (wanted.isBlank()) return null
        if (nowMs - current.atMs !in 0..MAX_AGE_MS) return null
        if (current.picked.stream.url?.trim() != wanted) return null
        return current.picked
    }

    internal fun clear() {
        entry = null
    }
}

/** The picked list with the picked entry swapped for its resolved copy, which the player plays. */
internal fun pickedSourceListFor(picked: PickedSourceHandoff.Picked, resolved: StreamSource): List<StreamSource> {
    var replaced = false
    val list = picked.streams.map {
        if (!replaced && it === picked.stream) {
            replaced = true
            resolved
        } else {
            it
        }
    }
    return if (replaced) list else listOf(resolved) + list
}

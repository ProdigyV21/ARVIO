package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.media3.common.C
import androidx.media3.common.Tracks

/**
 * The number of the film's own subtitle track that is on, for the Matroska extractor: after a jump
 * it first brings back the subtitle that was already on screen, and only for this track.
 */
internal class SelectedEmbeddedSubtitle {
    @Volatile
    var trackNumber: Int = C.INDEX_UNSET
        private set

    fun update(tracks: Tracks) {
        trackNumber = tracks.groups
            .filter { it.type == C.TRACK_TYPE_TEXT }
            .firstNotNullOfOrNull { group ->
                (0 until group.length).firstOrNull(group::isTrackSelected)
                    ?.let { embeddedTrackNumber(group.getTrackFormat(it).id) }
            } ?: C.INDEX_UNSET
    }
}

/**
 * The track number in a format id. The film itself is the first source of a merge ("0:3"); anything
 * else was side-loaded.
 */
internal fun embeddedTrackNumber(formatId: String?): Int? =
    formatId?.trim()?.let(EMBEDDED_TRACK_ID::matchEntire)?.groupValues?.get(1)?.toIntOrNull()

private val EMBEDDED_TRACK_ID = Regex("""(?:0:)*(\d+)""")

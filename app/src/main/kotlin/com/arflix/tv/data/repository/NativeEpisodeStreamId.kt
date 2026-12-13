package com.arflix.tv.data.repository

import com.arflix.tv.data.api.StremioMetaPreview

/** Addon video IDs are opaque, not necessarily showId:season:episode. */
internal fun nativeEpisodeStreamId(
    meta: StremioMetaPreview?,
    season: Int,
    episode: Int,
    singleVideoId: String? = null
): String? {
    val videos = meta?.videos.orEmpty()
    videos.firstOrNull { it.season == season && it.episode == episode }
        ?.id?.takeIf { it.isNotBlank() }?.let { return it }
    // No episode list (or the meta failed): the item is one video, played by its own id.
    return if (videos.isEmpty() && season == 1 && episode == 1) singleVideoId?.takeIf { it.isNotBlank() } else null
}

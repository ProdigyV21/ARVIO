package com.arflix.tv.data.repository

import android.net.Uri
import com.arflix.tv.data.model.MediaType
import javax.inject.Inject
import javax.inject.Singleton

data class LauncherContinueWatchingRequest(
    val mediaType: MediaType,
    val mediaId: Int,
    val season: Int? = null,
    val episode: Int? = null,
    val startPositionMs: Long? = null
)

/** Rows on the home screen of an Android TV. iPhone and iPad have no such place. */
@Singleton
class LauncherContinueWatchingRepository @Inject constructor() {
    suspend fun refreshForCurrentProfile() = Unit
    suspend fun clearPublishedPrograms() = Unit
}

fun LauncherContinueWatchingRequest.toUri(): Uri {
    return Uri.Builder()
        .scheme("arvio")
        .authority("continue")
        .appendPath(mediaType.name.lowercase())
        .appendPath(mediaId.toString())
        .apply {
            season?.let { appendQueryParameter("season", it.toString()) }
            episode?.let { appendQueryParameter("episode", it.toString()) }
            startPositionMs?.let { appendQueryParameter("startPositionMs", it.toString()) }
        }
        .build()
}

fun Uri.toLauncherContinueWatchingRequest(): LauncherContinueWatchingRequest? {
    if (scheme != "arvio" || authority != "continue") return null
    val typeSegment = pathSegments.getOrNull(0) ?: return null
    val mediaId = pathSegments.getOrNull(1)?.toIntOrNull() ?: return null
    val mediaType = if (typeSegment.equals("tv", ignoreCase = true)) MediaType.TV else MediaType.MOVIE
    return LauncherContinueWatchingRequest(
        mediaType = mediaType,
        mediaId = mediaId,
        season = getQueryParameter("season")?.toIntOrNull(),
        episode = getQueryParameter("episode")?.toIntOrNull(),
        startPositionMs = getQueryParameter("startPositionMs")?.toLongOrNull()
    )
}

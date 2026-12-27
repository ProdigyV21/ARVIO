package com.arflix.tv.data.repository

import com.arflix.tv.data.model.MediaType
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContinueWatchingMergeTest {
    private val remote = ContinueWatchingItem(
        id = 10, title = "Tracker show", mediaType = MediaType.TV, progress = 0,
        season = 2, episode = 3, isUpNext = true, updatedAtMs = 100
    )
    private val vod = ContinueWatchingItem(
        id = 20, title = "IPTV movie", mediaType = MediaType.MOVIE, progress = 15,
        resumePositionSeconds = 900, durationSeconds = 6_000,
        streamAddonId = "iptv_xtream_vod", streamKey = "vod-source",
        streamTitle = "IPTV VOD", posterPath = "https://example.test/poster.jpg",
        updatedAtMs = 200
    )

    @Test
    fun trackerRefreshDoesNotRemoveSavedIptvMovie() {
        val refreshed = ContinueWatchingMerge.merge(listOf(remote), listOf(vod))
        assertEquals(listOf(20, 10), refreshed.map { it.id })
        assertEquals(vod, refreshed.first())
        assertEquals(refreshed, ContinueWatchingMerge.merge(listOf(remote), listOf(vod)))
    }

    @Test fun newerLocalPlaybackReplacesTheSavedEpisodeOfTheSameShow() {
        val saved = listOf(remote.copy(posterPath = "poster"), vod.copy(updatedAtMs = 90))
        val played = remote.copy(episode = 4, isUpNext = false, progress = 20,
            resumePositionSeconds = 300, posterPath = null, updatedAtMs = 500)
        val startup = ContinueWatchingMerge.preferNewerLocalPlayback(saved, savedAtMs = 200, localItems = listOf(played))
        assertEquals(listOf(10, 20), startup.map { it.id })
        assertEquals(4, startup.first().episode)
        assertEquals(300L, startup.first().resumePositionSeconds)
        assertEquals("poster", startup.first().posterPath)
    }

    @Test fun localPlaybackOlderThanTheSavedRowIsLeftToTheTracker() {
        val saved = listOf(remote)
        val older = remote.copy(episode = 2, isUpNext = false, progress = 40, updatedAtMs = 150)
        assertEquals(saved, ContinueWatchingMerge.preferNewerLocalPlayback(saved, savedAtMs = 200, localItems = listOf(older)))
    }

    @Test fun aTitleFirstPlayedAfterTheSavedRowIsAddedInFront() {
        val movie = vod.copy(id = 30, streamAddonId = null, updatedAtMs = 300)
        val startup = ContinueWatchingMerge.preferNewerLocalPlayback(listOf(remote), savedAtMs = 200, localItems = listOf(movie))
        assertEquals(listOf(30, 10), startup.map { it.id })
    }

    @Test fun anEmptySavedRowStillShowsWhatWasPlayedSince() {
        val movie = vod.copy(updatedAtMs = 300)
        assertEquals(listOf(movie), ContinueWatchingMerge.preferNewerLocalPlayback(emptyList(), 200, listOf(movie, remote)))
    }

    @Test fun progressOnTitlesTheTrackerCannotRecordIsKept() {
        val paused = remote.copy(id = 30, title = "Untracked series", isUpNext = false, progress = 40,
            resumePositionSeconds = 1_200, updatedAtMs = 300)
        val next = remote.copy(id = 31, title = "Untracked next", isUpNext = true, progress = 0, updatedAtMs = 250)
        val merged = ContinueWatchingMerge.merge(
            listOf(remote), listOf(paused, next),
            untrackedTitles = setOf(MediaType.TV to 30, MediaType.TV to 31)
        )
        assertEquals(listOf(30, 31, 10), merged.map { it.id })
    }

    @Test fun localProgressOnATrackedTitleStillDefersToTheTracker() {
        val local = remote.copy(id = 30, isUpNext = false, progress = 40, resumePositionSeconds = 1_200, updatedAtMs = 300)
        assertEquals(listOf(10), ContinueWatchingMerge.merge(listOf(remote), listOf(local)).map { it.id })
        assertEquals(listOf(10), ContinueWatchingMerge.merge(
            listOf(remote), listOf(local), untrackedTitles = setOf(MediaType.MOVIE to 30)
        ).map { it.id })
    }

    @Test fun playbackUpdateMovesTheShowToTheFrontKeepingOneEntryAndItsArtwork() {
        val row = listOf(vod, remote.copy(posterPath = "poster"))
        val next = remote.copy(episode = 4, posterPath = null, updatedAtMs = 900)
        val updated = ContinueWatchingMerge.upsertIntoRow(row, next)
        assertEquals(listOf(10, 20), updated.map { it.id })
        assertEquals(4, updated.first().episode)
        assertEquals("poster", updated.first().posterPath)
    }

    @Test fun removalDropsOnlyTheNamedEpisode() {
        val row = listOf(remote, vod)
        assertEquals(row, ContinueWatchingMerge.removeFromRow(row, MediaType.TV, 10, 2, 4))
        assertEquals(listOf(vod), ContinueWatchingMerge.removeFromRow(row, MediaType.TV, 10, 2, 3))
        assertEquals(listOf(remote), ContinueWatchingMerge.removeFromRow(row, null, 20, null, null))
    }

    @Test
    fun emptyTrackerResponseKeepsPersistedIptvProgressAfterRestart() {
        assertEquals(listOf(vod), ContinueWatchingMerge.merge(emptyList(), listOf(vod)))
    }

    @Test fun authoritativeEmptyTrackerDoesNotResurrectOldEpisodeHistory() {
        val stale = remote.copy(isUpNext = false, progress = 40, resumePositionSeconds = 900)
        assertTrue(ContinueWatchingMerge.merge(emptyList(), listOf(stale), listOf(stale)).isEmpty())
    }

    @Test
    fun persistedStalkerVodProgressIsKeptAlongsideXtreamVod() {
        val stalkerVod = vod.copy(streamAddonId = "iptv_stalker_vod")
        assertEquals(listOf(stalkerVod), ContinueWatchingMerge.merge(emptyList(), listOf(stalkerVod)))
    }

    @Test
    fun partialHistoryDoesNotHideOtherPersistedIptvMovies() {
        assertEquals(listOf(20, 10), ContinueWatchingMerge.merge(listOf(remote), listOf(vod), listOf(remote)).map { it.id })
    }

    @Test
    fun matchingRemoteMovieIsNotDuplicatedAndKeepsItsSource() {
        val remoteMovie = vod.copy(progress = 10, resumePositionSeconds = 0, streamAddonId = null, streamKey = null)
        val merged = ContinueWatchingMerge.merge(listOf(remoteMovie), listOf(vod)).single()
        assertEquals(900L, merged.resumePositionSeconds)
        assertEquals("iptv_xtream_vod", merged.streamAddonId)
        assertEquals("vod-source", merged.streamKey)
    }

    @Test
    fun oldIptvEpisodeDoesNotOverrideTrackersNextEpisode() {
        val previous = vod.copy(id = remote.id, mediaType = MediaType.TV, season = 2, episode = 2)
        assertEquals(listOf(remote), ContinueWatchingMerge.merge(listOf(remote), listOf(previous)))
    }

    @Test
    fun unrelatedLocalHistoryIsNotImportedIntoSelectedTrackerList() {
        val addonMovie = vod.copy(streamAddonId = "torrentio")
        assertEquals(listOf(remote), ContinueWatchingMerge.merge(listOf(remote), listOf(addonMovie)))
    }

    @Test
    fun completedUnstartedAndLiveItemsAreNotAdded() {
        val items = listOf(
            vod.copy(progress = 90),
            vod.copy(id = 21, progress = 0, resumePositionSeconds = 0),
            vod.copy(id = 22, streamAddonId = "iptv_live"),
            vod.copy(id = -23),
            vod.copy(id = 24, progress = 1, resumePositionSeconds = 20),
            vod.copy(id = 25, progress = 0, resumePositionSeconds = 5_900)
        )
        assertEquals(listOf(remote), ContinueWatchingMerge.merge(listOf(remote), items))
    }

    @Test
    fun meaningfulProgressOnLongMovieStillAppearsBelowThreePercent() {
        val longMovie = vod.copy(progress = 1, resumePositionSeconds = 90, durationSeconds = 10_000)
        assertTrue(ContinueWatchingMerge.merge(listOf(remote), listOf(longMovie)).contains(longMovie))
    }

    @Test
    fun latestLocalEpisodeWinsWhenTrackerHasNoEntryForTheShow() {
        val first = vod.copy(mediaType = MediaType.TV, season = 1, episode = 1)
        val second = first.copy(episode = 2, updatedAtMs = 300)
        val merged = ContinueWatchingMerge.merge(listOf(remote), listOf(first), listOf(second))
        assertEquals(listOf(second, remote), merged)
    }

    @Test
    fun newerCompletionDoesNotResurrectOlderHistory() {
        val completed = vod.copy(progress = 95, updatedAtMs = 300)
        assertFalse(ContinueWatchingMerge.merge(listOf(remote), listOf(completed), listOf(vod)).any { it.id == vod.id })
    }

    @Test
    fun historyMappingKeepsSourceAndExactResumePosition() {
        val entry = WatchHistoryEntry(
            user_id = "account", profile_id = "profile-a", media_type = "movie", show_tmdb_id = vod.id,
            title = vod.title, progress = .15f, position_seconds = 900, duration_seconds = 6_000,
            stream_addon_id = vod.streamAddonId, stream_key = vod.streamKey, stream_title = vod.streamTitle,
            poster_path = vod.posterPath, updated_at = "invalid", paused_at = "2026-09-07T12:00:00Z"
        )
        val mapped = ContinueWatchingMerge.fromHistory(entry)
        assertEquals(900L, mapped.resumePositionSeconds)
        assertEquals(vod.streamAddonId, mapped.streamAddonId)
        assertEquals(vod.streamKey, mapped.streamKey)
        assertEquals(vod.streamTitle, mapped.streamTitle)
        assertEquals(15, mapped.progress)
        assertTrue(mapped.updatedAtMs > 0)
        assertEquals(mapped, ContinueWatchingMerge.merge(listOf(remote), emptyList(), listOf(mapped)).first())
    }

    @Test
    fun persistedSnapshotSurvivesCachedThenFreshTrackerRefresh() {
        val gson = Gson()
        val type = object : TypeToken<List<ContinueWatchingItem>>() {}.type
        val persisted: List<ContinueWatchingItem> = gson.fromJson(gson.toJson(listOf(vod)), type)
        val cached = ContinueWatchingMerge.merge(listOf(remote), persisted)
        val fresh = ContinueWatchingMerge.merge(listOf(remote.copy(title = "Refreshed show")), persisted)
        assertEquals(vod, cached.first())
        assertEquals(vod, fresh.first())
        assertEquals(2, fresh.size)
        // A refresh for another profile gets only that profile's supplied snapshot.
        assertEquals(listOf(remote), ContinueWatchingMerge.merge(listOf(remote), emptyList()))
    }

    @Test
    fun newerHistoryWithoutSourceMetadataRetainsSavedVodOrigin() {
        val history = vod.copy(streamAddonId = null, streamKey = null, streamTitle = null, updatedAtMs = 300)
        val merged = ContinueWatchingMerge.merge(listOf(remote), listOf(vod), listOf(history)).first()
        assertEquals(vod.streamAddonId, merged.streamAddonId)
        assertEquals(300L, merged.updatedAtMs)
    }

    // ── A tracker advanced by a client that writes no position ──

    private val episodeRemote = ContinueWatchingItem(
        id = 30, title = "Show", mediaType = MediaType.TV, progress = 60,
        season = 6, episode = 4, durationSeconds = 2_700, updatedAtMs = 10_000_000
    )
    private val episodeLocal = episodeRemote.copy(
        progress = 2, resumePositionSeconds = 63, durationSeconds = 2_700
    )

    @Test
    fun trackerWellAheadOfSavedPositionDropsTheStalePosition() {
        val staleLocal = episodeLocal.copy(updatedAtMs = episodeRemote.updatedAtMs - 10 * 60_000L)
        val merged = ContinueWatchingMerge.merge(listOf(episodeRemote), listOf(staleLocal)).first()
        assertEquals(0L, merged.resumePositionSeconds)
        assertEquals(60, merged.progress)
    }

    @Test
    fun savedPositionWinsWhenTheTrackerIsNotMeaningfullyNewer() {
        // Same device writing a heartbeat and its local save seconds apart.
        val freshLocal = episodeLocal.copy(updatedAtMs = episodeRemote.updatedAtMs - 5_000L)
        val merged = ContinueWatchingMerge.merge(listOf(episodeRemote), listOf(freshLocal)).first()
        assertEquals(63L, merged.resumePositionSeconds)
    }

    @Test
    fun savedPositionWinsWhenItIsTheNewerOfTheTwo() {
        val newerLocal = episodeLocal.copy(updatedAtMs = episodeRemote.updatedAtMs + 60_000L)
        val merged = ContinueWatchingMerge.merge(listOf(episodeRemote), listOf(newerLocal)).first()
        assertEquals(63L, merged.resumePositionSeconds)
    }

    @Test
    fun entryWithoutTimestampsIsNeverJudgedStale() {
        val undated = episodeLocal.copy(updatedAtMs = 0)
        assertFalse(ContinueWatchingMerge.isLocalPositionStale(episodeRemote, undated))
        assertFalse(ContinueWatchingMerge.isLocalPositionStale(episodeRemote.copy(updatedAtMs = 0), episodeLocal))
    }

    // ── What a home server remembers ──

    private fun onServer(episode: Int, positionMs: Long, at: Long, id: Int = 30) = HomeServerWatchEntry(
        mediaType = MediaType.TV, tmdbId = id, title = "Show", year = 2020, season = 6, episode = episode,
        episodeTitle = "Episode", positionMs = positionMs, durationMs = 2_700_000, lastPlayedAtMs = at
    ).toContinueWatchingItem()

    private val minute = 60_000L

    private fun mergeServer(
        local: List<ContinueWatchingItem>,
        server: List<ContinueWatchingItem>,
        finished: Map<ContinueWatchingMerge.WatchedTitle, Long> = emptyMap(),
        isComplete: Boolean = true
    ) = ContinueWatchingMerge.mergeHomeServerProgress(local, server, finished, isComplete)

    @Test
    fun serverProgressBecomesAResumePositionUnlessItIsNearlyDone() {
        val item = onServer(4, positionMs = 1_350_000, at = 5)!!
        assertEquals(50, item.progress)
        assertEquals(1_350L, item.resumePositionSeconds)
        assertTrue(onServer(5, positionMs = 0, at = 5)!!.isUpNext)
        assertEquals(null, onServer(4, positionMs = 2_690_000, at = 5))
        assertEquals(null, onServer(4, positionMs = 10_000, at = 5))
    }

    @Test
    fun serverProgressReplacesOwnProgressOnlyWhenWatchedLater() {
        val own = episodeLocal.copy(streamAddonId = "addon", streamKey = "source", streamTitle = "Source")
        val sameTime = onServer(4, 1_350_000, own.updatedAtMs + minute)!!
        assertEquals(listOf(own), mergeServer(listOf(own), listOf(sameTime)))

        val later = mergeServer(listOf(own), listOf(sameTime.copy(updatedAtMs = own.updatedAtMs + 5 * minute))).single()
        assertEquals(1_350L, later.resumePositionSeconds)
        // Resuming goes on with the source it was started with here.
        assertEquals("source", later.streamKey)
        assertEquals("addon", later.streamAddonId)

        val nextEpisode = onServer(5, 1_350_000, own.updatedAtMs + 5 * minute)!!
        assertEquals(listOf(nextEpisode), mergeServer(listOf(own), listOf(nextEpisode)))
    }

    @Test
    fun titleFinishedOnTheServerLeavesTheRow() {
        val title = ContinueWatchingMerge.WatchedTitle(MediaType.TV, 30, 6, 4)
        assertEquals(
            emptyList<ContinueWatchingItem>(),
            mergeServer(listOf(episodeLocal), emptyList(), mapOf(title to episodeLocal.updatedAtMs + 1))
        )
        // Started again here after it was finished there.
        assertEquals(
            listOf(episodeLocal),
            mergeServer(listOf(episodeLocal), emptyList(), mapOf(title to episodeLocal.updatedAtMs - 1))
        )
    }

    @Test
    fun entryGoneFromTheServerIsKeptWhileAServerDidNotAnswer() {
        val saved = onServer(4, 1_350_000, 5)!!
        assertEquals(listOf(saved), mergeServer(listOf(saved), emptyList(), isComplete = false))
        assertEquals(emptyList<ContinueWatchingItem>(), mergeServer(listOf(saved), emptyList(), isComplete = true))
        assertEquals(listOf(episodeLocal), mergeServer(listOf(episodeLocal), emptyList(), isComplete = true))
    }

    @Test
    fun serverProgressShowsNextToATracker() {
        val other = onServer(1, 1_350_000, episodeRemote.updatedAtMs - minute, id = 31)!!
        val next = onServer(2, 0, episodeRemote.updatedAtMs - 2 * minute, id = 32)!!
        assertEquals(
            listOf(30, 31, 32),
            ContinueWatchingMerge.merge(listOf(episodeRemote), listOf(other, next)).map { it.id }
        )
    }

    @Test
    fun laterEpisodeOnTheServerReplacesTheOneOfTheTracker() {
        val ahead = onServer(5, 1_350_000, episodeRemote.updatedAtMs + 5 * minute)!!
        assertEquals(5, ContinueWatchingMerge.merge(listOf(episodeRemote), listOf(ahead)).single().episode)
        val behind = onServer(3, 1_350_000, episodeRemote.updatedAtMs - 5 * minute)!!
        assertEquals(4, ContinueWatchingMerge.merge(listOf(episodeRemote), listOf(behind)).single().episode)
    }
}

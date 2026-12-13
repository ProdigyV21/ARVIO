package com.arflix.tv.data.repository

import com.arflix.tv.data.api.TraktIds
import com.arflix.tv.data.api.TraktShowInfo
import com.arflix.tv.data.api.TraktWatchedEpisode
import com.arflix.tv.data.api.TraktWatchedSeason
import com.arflix.tv.data.api.TraktWatchedShow
import com.arflix.tv.data.model.MediaType
import com.arflix.tv.data.repository.TraktShowProgressCache.Use
import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TraktShowProgressCacheTest {
    private val candidate = ContinueWatchingCandidate(
        ContinueWatchingItem(id = 10, title = "Show", mediaType = MediaType.TV,
            progress = 50, season = 1, episode = 2, isUpNext = true),
        "2026-09-23T10:00:00Z"
    )

    private fun entry(
        watchedKey: String = "k",
        signature: String? = "sig",
        fetchedAtMs: Long = 1_000L,
        answer: ContinueWatchingCandidate? = candidate
    ) = TraktShowProgressCache.Entry(10, watchedKey, signature, fetchedAtMs, answer)

    private fun cacheWith(vararg entries: TraktShowProgressCache.Entry) =
        TraktShowProgressCache(freshMs = 100L).apply { load("p", false, entries.toList()) }

    @Test fun recentAnswerForAnUnchangedShowIsReused() {
        val (use, reused) = cacheWith(entry()).decide(10, "k", "sig", 1_050L, requireFresh = false)
        assertEquals(Use.REUSE, use)
        assertEquals(candidate, reused?.candidate)
    }

    @Test fun anyChangeToTheShowsWatchedRecordReadsItAgain() {
        assertEquals(Use.FETCH, cacheWith(entry()).decide(10, "k2", "sig", 1_050L, false).first)
        assertEquals(Use.FETCH, cacheWith(entry()).decide(11, "k", "sig", 1_050L, false).first)
    }

    @Test fun withoutAnActivitySignatureEveryShowIsRead() {
        assertEquals(Use.FETCH, cacheWith(entry()).decide(10, "k", null, 1_050L, false).first)
    }

    @Test fun agedAnswersAndAnswersFromOtherActivityAreServedThenReadAgain() {
        val cache = cacheWith(entry())
        assertEquals(Use.REUSE_AND_REVALIDATE, cache.decide(10, "k", "sig", 1_100L, false).first)
        assertEquals(Use.REUSE_AND_REVALIDATE, cache.decide(10, "k", "sig2", 1_050L, false).first)
        assertEquals(Use.REUSE_AND_REVALIDATE, cache.decide(10, "k", "sig", 999L, false).first)
    }

    @Test fun anExplicitFreshSyncReadsAgedAnswersNow() {
        val cache = cacheWith(entry())
        assertEquals(Use.FETCH, cache.decide(10, "k", "sig", 1_100L, requireFresh = true).first)
        assertEquals(Use.REUSE, cache.decide(10, "k", "sig", 1_050L, requireFresh = true).first)
    }

    @Test fun answersForAnotherProfileOrSpecialsSettingAreNotStored() {
        val cache = cacheWith(entry())
        cache.put("other", false, entry(watchedKey = "other"))
        cache.put("p", true, entry(watchedKey = "specials"))
        assertEquals("k", cache.entry(10)?.watchedKey)
        cache.put("p", false, entry(watchedKey = "new"))
        assertEquals("new", cache.entry(10)?.watchedKey)
    }

    @Test fun showsNoLongerWatchedAreDropped() {
        val cache = cacheWith(entry(), entry().copy(traktId = 11))
        cache.retainOnly(setOf(11))
        assertEquals(listOf(11), cache.snapshot().map { it.traktId })
    }

    @Test fun savedAnswersSurviveARoundTripAndBrokenRecordsAreSkipped() {
        val gson = Gson()
        val saved = listOf(entry(), entry(answer = null).copy(traktId = 11))
        assertEquals(saved, decodeTraktShowProgress(encodeTraktShowProgress(saved, gson), gson))
        assertTrue(decodeTraktShowProgress("""[{"traktId":5}]""", gson).isEmpty())
        assertTrue(decodeTraktShowProgress("""[{"traktId":5,"watchedKey":"k","fetchedAtMs":1,"candidate":{"lastActivityAt":"x"}}]""", gson).isEmpty())
        assertTrue(decodeTraktShowProgress("not json", gson).isEmpty())
    }

    @Test fun watchedKeyChangesWithAnyPlayMarkOrRemoval() {
        val show = TraktShowInfo("Show", 2026, TraktIds(trakt = 10, tmdb = 10))
        fun record(lastWatched: String, lastUpdated: String, plays: Int, episodes: Int) = TraktWatchedShow(
            plays, lastWatched, lastUpdated, show,
            listOf(TraktWatchedSeason(1, (1..episodes).map { TraktWatchedEpisode(it, 1, lastWatched) }))
        )
        val base = traktWatchedShowKey(record("a", "b", 2, 2))
        assertEquals(base, traktWatchedShowKey(record("a", "b", 2, 2)))
        assertNotEquals(base, traktWatchedShowKey(record("c", "b", 2, 2)))
        assertNotEquals(base, traktWatchedShowKey(record("a", "c", 2, 2)))
        assertNotEquals(base, traktWatchedShowKey(record("a", "b", 3, 2)))
        assertNotEquals(base, traktWatchedShowKey(record("a", "b", 2, 3)))
    }
}

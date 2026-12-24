package com.arflix.tv.data.repository
import androidx.annotation.Keep
import com.arflix.tv.data.api.AniSkipApi
import com.arflix.tv.data.api.ArmApi
import com.arflix.tv.data.api.IntroDbApi
import com.arflix.tv.data.api.IntroHaterApi
import com.arflix.tv.data.api.IntroHaterSegment
import com.arflix.tv.data.api.SkipDbApi
import com.arflix.tv.data.api.SkipDbSegment
import com.arflix.tv.data.api.SkipDbSegments
import com.arflix.tv.data.api.TmdbApi
import com.arflix.tv.data.api.TmdbKeywordsResponse
import com.arflix.tv.util.Constants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import retrofit2.HttpException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Keep
data class SkipInterval(
    val startMs: Long,
    val endMs: Long,
    val type: String,      // "intro", "recap", "outro", "op", "ed", "mixed-op", "mixed-ed", ...
    val provider: String,  // "introdb", "aniskip", "introhater" or "skipdb"
    // False when a scene may play during or after the credits: the button still shows, but the
    // automatic credits skip leaves the choice to the viewer.
    val autoSkip: Boolean = true
)

@Singleton
class SkipIntroRepository @Inject constructor(
    private val introDbApi: IntroDbApi,
    private val aniSkipApi: AniSkipApi,
    private val armApi: ArmApi,
    private val introHaterApi: IntroHaterApi,
    private val skipDbApi: SkipDbApi,
    private val tmdbApi: TmdbApi
) {
    private val cache = ConcurrentHashMap<String, List<SkipInterval>>()
    private val malIdCache = ConcurrentHashMap<String, String>()

    suspend fun getSkipIntervals(imdbId: String?, season: Int, episode: Int): List<SkipInterval> {
        if (imdbId.isNullOrBlank()) return emptyList()

        val cacheKey = "$imdbId:$season:$episode"
        cache[cacheKey]?.let { return it }

        // 1) IntroDB (shows)
        val introDb = fetchFromIntroDb(imdbId, season, episode)
        if (introDb.isNotEmpty()) {
            cache[cacheKey] = introDb
            return introDb
        }

        // 2) AniSkip (anime) via ARM (IMDB -> MAL)
        val malId = resolveMalId(imdbId)
        if (malId != null) {
            val aniSkip = fetchFromAniSkip(malId, episode)
            if (aniSkip.isNotEmpty()) {
                cache[cacheKey] = aniSkip
                return aniSkip
            }
        }

        // 3) IntroHater, only when the other two have nothing. A failed or slow request is not
        // remembered, so the next playback of this episode asks again.
        val introHater = fetchFromIntroHater(cacheKey) ?: return emptyList()
        cache[cacheKey] = introHater
        return introHater
    }

    /**
     * Skip times for a movie. Movies circulate in several cuts, so the length of the file that is
     * playing decides which times apply. A failed request is not remembered.
     */
    suspend fun getMovieSkipIntervals(imdbId: String?, tmdbId: Int, durationMs: Long): List<SkipInterval> {
        if (imdbId == null || !imdbId.startsWith("tt") || durationMs < SKIPDB_MIN_MOVIE_MS) return emptyList()
        val durationSeconds = (durationMs + 500L) / 1000L
        val cacheKey = "$imdbId:movie:$durationSeconds"
        cache[cacheKey]?.let { return it }

        val intervals = try {
            skipDbIntervals(skipDbApi.getMovieSegments(imdbId, durationSeconds).segments, durationMs)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return emptyList()
        }
        if (intervals.none { it.type == "outro" }) {
            cache[cacheKey] = intervals
            return intervals
        }
        val creditsScene = mayHaveCreditsScene(tmdbId)
        val result = intervals.map { if (it.type == "outro") it.copy(autoSkip = creditsScene == false) else it }
        if (creditsScene != null) cache[cacheKey] = result
        return result
    }

    /** Null when TMDB did not answer. */
    private suspend fun mayHaveCreditsScene(tmdbId: Int): Boolean? {
        if (tmdbId <= 0) return null
        return try {
            withTimeoutOrNull(TMDB_KEYWORDS_TIMEOUT_MS) {
                hasCreditsScene(tmdbApi.getMovieKeywords(tmdbId, Constants.TMDB_API_KEY))
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }

    /** Null when IntroHater did not answer. */
    private suspend fun fetchFromIntroHater(videoId: String): List<SkipInterval>? {
        return try {
            withTimeoutOrNull(INTROHATER_TIMEOUT_MS) { introHaterApi.getSegments(videoId) }
                ?.let(::introHaterIntervals)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            null
        }
    }

    private suspend fun fetchFromIntroDb(imdbId: String, season: Int, episode: Int): List<SkipInterval> {
        return try {
            val body = introDbApi.getSegments(imdbId, season, episode)

            val out = mutableListOf<SkipInterval>()

            fun addIfValid(type: String, startMsRaw: Long, endMsRaw: Long, startSec: Double?, endSec: Double?) {
                val startMs = if (startMsRaw > 0L) startMsRaw else ((startSec ?: 0.0) * 1000.0).toLong()
                val endMs = if (endMsRaw > 0L) endMsRaw else ((endSec ?: 0.0) * 1000.0).toLong()
                if (endMs > startMs && startMs >= 0 && endMs >= 0) {
                    out += SkipInterval(
                        startMs = startMs,
                        endMs = endMs,
                        type = type,
                        provider = "introdb"
                    )
                }
            }

            body.recap?.let { addIfValid("recap", it.startMs, it.endMs, it.startSec, it.endSec) }
            body.intro?.let { addIfValid("intro", it.startMs, it.endMs, it.startSec, it.endSec) }
            body.outro?.let { addIfValid("outro", it.startMs, it.endMs, it.startSec, it.endSec) }

            out.sortedBy { it.startMs }
        } catch (_: HttpException) {
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            emptyList()
        }
    }

    private suspend fun fetchFromAniSkip(malId: String, episode: Int): List<SkipInterval> {
        return try {
            val types = listOf("op", "ed", "recap", "mixed-op", "mixed-ed")
            val body = aniSkipApi.getSkipTimes(malId, episode, types)
            if (!body.found) return emptyList()

            body.results
                .orEmpty()
                .mapNotNull { r ->
                    val startMs = (r.interval.startTime * 1000.0).toLong()
                    val endMs = (r.interval.endTime * 1000.0).toLong()
                    if (endMs > startMs) {
                        SkipInterval(
                            startMs = startMs,
                            endMs = endMs,
                            type = r.skipType,
                            provider = "aniskip"
                        )
                    } else null
                }
                .sortedBy { it.startMs }
        } catch (_: HttpException) {
            emptyList()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            emptyList()
        }
    }

    private suspend fun resolveMalId(imdbId: String): String? {
        val cached = malIdCache[imdbId]
        if (cached != null) return cached.takeIf { it != NO_MAL_ID }

        val malId = try {
            armApi.resolve(imdbId).firstOrNull()?.myanimelist?.toString()
        } catch (_: HttpException) {
            null
        } catch (_: Exception) {
            null
        }

        malIdCache[imdbId] = malId ?: NO_MAL_ID
        return malId
    }

    private companion object {
        private const val NO_MAL_ID = "__none__"

        // On a first lookup the service asks other databases itself, for up to 12 s.
        private const val INTROHATER_TIMEOUT_MS = 15_000L
        private const val TMDB_KEYWORDS_TIMEOUT_MS = 5_000L
    }
}

private const val INTROHATER_GUESSED_INTRO_MS = 90_000L
private const val INTROHATER_MIN_MS = 3_000L
private const val INTROHATER_MAX_INTRO_MS = 180_000L
private const val INTROHATER_MAX_RECAP_MS = 300_000L
private const val INTROHATER_MAX_OUTRO_MS = 900_000L

/**
 * Keeps the IntroHater times that are safe to skip. Intros of exactly 90 seconds are mostly a
 * default length rather than a measured one: 12 of 25 disagreed with IntroDB (Dec 2026), against
 * 8 of 58 for every other length. Skipping such a guess would jump over part of the episode.
 */
internal fun introHaterIntervals(segments: List<IntroHaterSegment>): List<SkipInterval> =
    segments.mapNotNull { segment ->
        val type = when (segment.label?.lowercase()) {
            "intro", "op" -> "intro"
            "recap" -> "recap"
            "outro", "credits", "ed" -> "outro"
            else -> return@mapNotNull null
        }
        val startMs = ((segment.start ?: return@mapNotNull null) * 1000.0).toLong()
        val endMs = ((segment.end ?: return@mapNotNull null) * 1000.0).toLong()
        val lengthMs = endMs - startMs
        val maxMs = when (type) {
            "intro" -> INTROHATER_MAX_INTRO_MS
            "recap" -> INTROHATER_MAX_RECAP_MS
            else -> INTROHATER_MAX_OUTRO_MS
        }
        val guessed = type == "intro" && lengthMs == INTROHATER_GUESSED_INTRO_MS
        if (startMs < 0 || lengthMs !in INTROHATER_MIN_MS..maxMs || guessed || (segment.votes ?: 0) < 0) {
            null
        } else {
            SkipInterval(startMs = startMs, endMs = endMs, type = type, provider = "introhater")
        }
    }.sortedBy { it.startMs }

// Shorter than any movie: trailers and an addon's stand-in clips.
private const val SKIPDB_MIN_MOVIE_MS = 20 * 60_000L
private const val SKIPDB_MIN_MS = 5_000L
private const val SKIPDB_MAX_INTRO_MS = 300_000L
private const val SKIPDB_MAX_OUTRO_MS = 900_000L

/**
 * Keeps the SkipDB times that belong to a file of this length. Times stored for a clearly longer
 * or shorter cut ("out-of-range") are dropped, since skipping on those could jump over the ending.
 */
internal fun skipDbIntervals(segments: SkipDbSegments?, durationMs: Long): List<SkipInterval> {
    if (segments == null) return emptyList()

    fun SkipDbSegment.fits() = match == "exact" || match == "shifted"

    fun interval(type: String, segment: SkipDbSegment?, maxMs: Long, endLimitMs: Long = durationMs): SkipInterval? {
        if (segment == null || !segment.fits()) return null
        // Shifting can move a start before the beginning; credits without an end run to the end.
        val startMs = (segment.startMs ?: return null).coerceAtLeast(0L)
        val endMs = (segment.endMs ?: if (type == "outro") durationMs else return null).coerceAtMost(endLimitMs)
        if (endMs - startMs !in SKIPDB_MIN_MS..maxMs) return null
        return SkipInterval(startMs = startMs, endMs = endMs, type = type, provider = "skipdb")
    }

    // "preview" can be a scene inside the credits: then the skip stops where that scene starts.
    val outroStartMs = segments.outro?.startMs ?: 0L
    val sceneStartMs = segments.preview?.takeIf { it.fits() }?.startMs?.takeIf { it > outroStartMs }

    return listOfNotNull(
        interval("intro", segments.intro, SKIPDB_MAX_INTRO_MS),
        interval("recap", segments.recap, SKIPDB_MAX_INTRO_MS),
        interval("outro", segments.outro, SKIPDB_MAX_OUTRO_MS, minOf(durationMs, sceneStartMs ?: durationMs))
            ?.takeIf { it.startMs >= durationMs / 2 }
    ).sortedBy { it.startMs }
}

/** TMDB tags movies that have a scene during ("duringcreditsstinger") or after the credits. */
internal fun hasCreditsScene(response: TmdbKeywordsResponse): Boolean =
    response.keywords.orEmpty().any { it.name?.contains("creditsstinger", ignoreCase = true) == true }

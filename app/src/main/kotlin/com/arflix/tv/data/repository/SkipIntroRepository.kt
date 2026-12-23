package com.arflix.tv.data.repository
import androidx.annotation.Keep
import com.arflix.tv.data.api.AniSkipApi
import com.arflix.tv.data.api.ArmApi
import com.arflix.tv.data.api.IntroDbApi
import com.arflix.tv.data.api.IntroHaterApi
import com.arflix.tv.data.api.IntroHaterSegment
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
    val provider: String   // "introdb", "aniskip" or "introhater"
)

@Singleton
class SkipIntroRepository @Inject constructor(
    private val introDbApi: IntroDbApi,
    private val aniSkipApi: AniSkipApi,
    private val armApi: ArmApi,
    private val introHaterApi: IntroHaterApi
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

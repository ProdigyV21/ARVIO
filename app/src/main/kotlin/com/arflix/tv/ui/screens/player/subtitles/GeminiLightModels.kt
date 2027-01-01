package com.arflix.tv.ui.screens.player.subtitles

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap

// gemini-2.5-flash was retired by Google (HTTP 404 "no longer available", July 2026).
// gemini-3.5-flash-lite: ~2x throughput (350 vs 165 tok/s) and ~3.5x cheaper than 3.5-flash,
// positioned by Google for high-volume translation. Same v1beta API + thinkingLevel field.
internal const val GEMINI_MODEL_ID = "gemini-3.5-flash-lite"

/** Where [model] takes a `generateContent` request. */
internal fun geminiUrl(model: String): String =
    "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"

/**
 * The light Google models that write AI subtitles, the usual one first. A key without billing has a
 * limit for each of them, per minute and per day, so when one is used up the other goes on with the
 * same key.
 */
class GeminiLightModels(private val nowMs: () -> Long = System::currentTimeMillis) {
    private val restsUntil = ConcurrentHashMap<Pair<String, String>, Long>()

    /** The first one that isn't used up. When all are, the first: its limit may have been raised. */
    fun pick(apiKey: String): String = MODELS.firstOrNull { isReady(apiKey, it) } ?: MODELS.first()

    /**
     * To be called when [model] refused a request because of a limit (HTTP 429), with the [answer].
     * True when another model can take that request now.
     */
    fun goesOnAfterLimit(apiKey: String, model: String, answer: String): Boolean {
        val now = nowMs()
        restsUntil[apiKey to model] = now + restMs(answer, now)
        return MODELS.any { isReady(apiKey, it) }
    }

    private fun isReady(apiKey: String, model: String): Boolean = nowMs() >= (restsUntil[apiKey to model] ?: 0L)

    companion object {
        internal val MODELS = listOf(GEMINI_MODEL_ID, "gemini-3.1-flash-lite")

        /** One for the whole app, because a limit belongs to the key and not to the screen that met it. */
        val shared = GeminiLightModels()

        private const val SHORTEST_REST_MS = 10_000L
        private const val MINUTE_MS = 60_000L

        /** Google counts a day from midnight there. */
        private val GOOGLE_DAY: ZoneId = ZoneId.of("America/Los_Angeles")

        /** How long a model that refused with [answer] is left alone. */
        internal fun restMs(answer: String, nowMs: Long): Long {
            if (answer.contains("PerDay")) {
                val today = Instant.ofEpochMilli(nowMs).atZone(GOOGLE_DAY).truncatedTo(ChronoUnit.DAYS)
                return today.plusDays(1).toInstant().toEpochMilli() - nowMs
            }
            val seconds = Regex("\"retryDelay\"\\s*:\\s*\"([0-9.]+)s\"").find(answer)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
            return (seconds * 1_000).toLong().coerceIn(SHORTEST_REST_MS, MINUTE_MS)
        }
    }
}

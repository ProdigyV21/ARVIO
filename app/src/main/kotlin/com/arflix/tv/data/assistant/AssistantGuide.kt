package com.arflix.tv.data.assistant

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A programme the assistant was told about. [channelIds] holds the channel and its copies (HD/SD, other playlists). */
data class AssistantProgramme(
    val ref: String,
    val program: IptvProgram,
    val channelIds: List<String>,
    val channelName: String,
)

/** The stretch of the guide the assistant asked for, in real time. */
internal data class AssistantGuideWindow(val startMs: Long, val endMs: Long)

private val LOCAL_MINUTE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

internal fun assistantLocalTime(ms: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(ms).atZone(zone).format(LOCAL_MINUTE)

/** From the server's local times: never before [now], at most a week ahead, four hours when no end was given. */
internal fun assistantGuideWindow(from: String, to: String, now: Long, zone: ZoneId): AssistantGuideWindow {
    fun ms(text: String): Long? = runCatching { LocalDateTime.parse(text.take(16), LOCAL_MINUTE).atZone(zone).toInstant().toEpochMilli() }.getOrNull()
    val last = now + GUIDE_AHEAD_MS
    val start = (ms(from) ?: now).coerceIn(now, last - HOUR_MS)
    val end = (ms(to)?.takeIf { it > start } ?: (start + 4 * HOUR_MS)).coerceAtMost(last)
    return AssistantGuideWindow(start, end)
}

/**
 * Guide rows as the assistant gets them: one per programme with every channel that shows it, in time
 * order. With more programmes than [limit], every channel keeps its longest ones, so films and
 * matches stay in and short bulletins go first. [rows] are in the member's own channel order.
 */
internal fun assistantProgrammes(rows: List<Pair<IptvChannel, IptvProgram>>, limit: Int): List<AssistantProgramme> {
    val programmes = rows
        .groupBy { (_, program) -> program.startUtcMillis to program.title.trim().lowercase() }
        .values.map { copies ->
            val channels = copies.map { it.first }.distinctBy { it.id }
            AssistantProgramme("", copies.first().second, channels.map { it.id }.take(MAX_COPIES), channels.first().name)
        }
    val kept = if (programmes.size <= limit) programmes else {
        val perChannel = programmes.groupBy { it.channelIds.first() }.values
            .map { list -> list.sortedByDescending { it.program.endUtcMillis - it.program.startUtcMillis } }
        // Round by round, so a playlist with many channels still gets one programme from each.
        generateSequence(0) { it + 1 }.takeWhile { round -> perChannel.any { round < it.size } }
            .flatMap { round -> perChannel.asSequence().mapNotNull { it.getOrNull(round) } }
            .take(limit).toList()
    }
    return kept.sortedBy { it.program.startUtcMillis }.mapIndexed { index, programme -> programme.copy(ref = "e${index + 1}") }
}

/** SQL LIKE patterns for the words of a title. SQLite folds case for ASCII only, so other letters match any character. */
internal fun assistantGuidePatterns(words: List<String>): List<String> = words.mapNotNull { word ->
    val parts = word.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() }
    parts.takeIf { it.isNotEmpty() }?.joinToString("%", "%", "%") { part -> part.map { if (it.code < 128) it else '_' }.joinToString("") }
}.distinct()

private const val HOUR_MS = 60 * 60 * 1000L
private const val GUIDE_AHEAD_MS = 7 * 24 * HOUR_MS
private const val MAX_COPIES = 8

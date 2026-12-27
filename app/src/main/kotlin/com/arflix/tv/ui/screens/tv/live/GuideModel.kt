package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvGuideHistory
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.repository.IptvChannelEdits

/*
 * The TV guide as plain data: which cells a channel has, where the cursor goes and which part of
 * the list and the timeline is on screen. No Compose here, so all of it is unit tested.
 */

internal const val GuideMinuteMs = 60_000L
internal const val GuideHalfHourMs = 30L * GuideMinuteMs
internal const val GuidePastMs = 2L * 60L * GuideMinuteMs
internal const val GuideFutureMs = 10L * 60L * GuideMinuteMs

internal fun guideHalfHour(millis: Long): Long = millis - Math.floorMod(millis, GuideHalfHourMs)

/**
 * One block in a channel's row. [program] is null where the channel is on air without guide data:
 * that part can still be watched, so the cursor can stand on it.
 */
internal class GuideCell(
    val program: IptvProgram?,
    val start: Long,
    val end: Long,
    val live: Boolean,
    val focusable: Boolean,
)

/** The cells of one channel, in order. There is always exactly one that covers [now]. */
internal fun guideCells(
    channel: EnrichedChannel,
    guide: IptvNowNext?,
    now: Long,
    windowStart: Long = guideHalfHour(now) - GuidePastMs,
    windowEnd: Long = guideHalfHour(now) + GuideFutureMs,
): List<GuideCell> {
    val cells = ArrayList<GuideCell>(16)
    var covered = windowStart
    var hasNow = false
    // Without data the stretch around now is one open cell between its neighbours.
    fun addOpenCell(until: Long) {
        if (hasNow || now < covered || now >= until) return
        cells += GuideCell(null, covered, until, live = true, focusable = true)
        hasNow = true
    }
    for (program in guidePrograms(guide, windowStart, windowEnd)) {
        val start = maxOf(program.startUtcMillis, covered)
        val end = minOf(program.endUtcMillis, windowEnd)
        if (end <= start) continue
        addOpenCell(until = start)
        val live = now in start until end
        if (live) hasNow = true
        val replayable = end <= now && program.hasConfirmedArchive(channel, now)
        cells += GuideCell(program, start, end, live, focusable = live || start > now || replayable)
        covered = end
    }
    addOpenCell(until = windowEnd)
    return cells
}

private fun guidePrograms(guide: IptvNowNext?, start: Long, end: Long): List<IptvProgram> {
    if (guide == null) return emptyList()
    val found = ArrayList<IptvProgram>(16)
    fun add(program: IptvProgram?) {
        if (program != null && program.endUtcMillis > start && program.startUtcMillis < end) found += program
    }
    guide.recent.forEach(::add)
    add(guide.now)
    add(guide.next)
    add(guide.later)
    guide.upcoming.forEach(::add)
    // The repository hands these over sorted; only an old snapshot can be out of order.
    for (i in 1 until found.size) if (found[i - 1].startUtcMillis > found[i].startUtcMillis) return found.sortedBy { it.startUtcMillis }
    return found
}

/**
 * Left of the programme on air is the category menu, so earlier programmes are only in between
 * when the provider says it keeps them. A mere guess (any Xtream channel) is not enough.
 */
private fun IptvProgram.hasConfirmedArchive(channel: EnrichedChannel, now: Long): Boolean {
    if (!IptvGuideHistory.canReplay(channel.source, this, now)) return false
    val source = channel.source
    return catchupAvailable == true || source.catchupDays > 0 ||
        !source.catchupType.isNullOrBlank() || !source.catchupSource.isNullOrBlank()
}

internal fun List<GuideCell>.sameAs(other: List<GuideCell>): Boolean = size == other.size && indices.all { index ->
    val a = this[index]
    val b = other[index]
    a.start == b.start && a.end == b.end && a.live == b.live && a.focusable == b.focusable && a.program == b.program
}

/** The cell the cursor lands on for a moment in time; null means now. */
internal fun List<GuideCell>.cellAt(anchor: Long?): Int {
    if (anchor == null) return indexOfFirst { it.live }
    var best = -1
    var bestDistance = Long.MAX_VALUE
    forEachIndexed { index, cell ->
        if (!cell.focusable) return@forEachIndexed
        val distance = when {
            anchor < cell.start -> cell.start - anchor
            // Half-open: at 19:30 the 19:00-19:30 programme must lose from the one that starts then.
            anchor >= cell.end -> anchor - cell.end + 1
            else -> 0L
        }
        if (distance < bestDistance) {
            best = index
            bestDistance = distance
        }
    }
    return best
}

internal fun List<GuideCell>.nextFocusable(from: Int, step: Int): Int {
    var index = from + step
    while (index in indices) {
        if (this[index].focusable) return index
        index += step
    }
    return -1
}

/**
 * Start of the visible timeline once the cursor is on [cell]. It moves in half hours and only when
 * the cell would otherwise not be readable, so the times above the guide stay where they are.
 */
internal fun guideViewStart(
    current: Long,
    cell: GuideCell,
    followsNow: Boolean,
    now: Long,
    span: Long,
): Long {
    if (followsNow) return guideHalfHour(now)
    val windowStart = guideHalfHour(now) - GuidePastMs
    val windowEnd = guideHalfHour(now) + GuideFutureMs
    val latest = guideHalfHour(windowEnd - span + GuideHalfHourMs - 1)
    val readable = 45L * GuideMinuteMs
    return when {
        // Part of it is on screen and starts before it: the title sticks to the left edge.
        cell.start < current && cell.end - current >= minOf(readable, cell.end - cell.start) -> current
        cell.start < current -> guideHalfHour(cell.start).coerceAtLeast(windowStart)
        minOf(cell.end, cell.start + readable) > current + span - 10L * GuideMinuteMs ->
            (guideHalfHour(cell.start) - GuideHalfHourMs).coerceAtMost(latest).coerceAtLeast(windowStart)
        else -> current
    }
}

/** First visible row for a cursor on [row]: the list only moves when fewer than one row is left to see. */
internal fun guideTopRow(current: Int, row: Int, count: Int, fullRows: Int): Int {
    val last = (count - fullRows).coerceAtLeast(0)
    val ahead = if (fullRows >= 4) 1 else 0
    val top = when {
        row < current + ahead -> row - ahead
        row > current + fullRows - 1 - ahead -> row - fullRows + 1 + ahead
        else -> current
    }
    return top.coerceIn(0, last)
}

/** A channel name without what every channel around it has too, and the part that was left out. */
internal class GuideName(val text: String, val tag: String?)

private val GuideNamePrefix = Regex("""^\s*[\[(|┃]?\s*([A-Z]{2,3})\s*(?:[|:\])┃│]|\s[-–]\s|-\s)\s*""")
private val GuideNameRegions = KNOWN_COUNTRIES + setOf("NLD", "DEU", "GER", "FRA", "ITA", "ESP", "POR", "ENG", "BEL", "LAT", "EU", "VIP")
private val GuideNameSuffix = Regex(
    """\s*[\[(|]?\s*\b(?:SD|HD|FHD|UHD|4K|8K|HDR|HEVC|H\.?26[45]|RAW|(?:720|1080|2160)[pi]?|(?:25|50|60)\s?FPS)\b\s*[\])|]?\s*$""",
    RegexOption.IGNORE_CASE,
)

/** A name the user typed is shown exactly like that. */
internal fun guideName(channel: EnrichedChannel): GuideName =
    IptvChannelEdits.names[channel.id]?.let { GuideName(it, null) } ?: guideName(channel.source.name)

internal fun guideName(raw: String): GuideName {
    // Only a country goes: "RTL: 4" or "MTV | Hits" start with the channel itself.
    var text = GuideNamePrefix.find(raw)?.takeIf { it.groupValues[1] in GuideNameRegions }
        ?.let { raw.substring(it.range.last + 1) } ?: raw
    val tags = ArrayList<String>(2)
    while (true) {
        val match = GuideNameSuffix.find(text) ?: break
        if (match.range.first == 0) break
        tags.add(0, match.value.trim { !it.isLetterOrDigit() })
        text = text.substring(0, match.range.first)
    }
    text = text.trim()
    if (text.isEmpty()) return GuideName(raw.trim(), null)
    return GuideName(text, tags.joinToString(" ").uppercase().takeIf { it.isNotEmpty() })
}

/** "20:20", in the device's time zone. The guide draws many of these, so no String.format. */
internal class GuideClock(private val zone: java.util.TimeZone = java.util.TimeZone.getDefault()) {
    fun label(millis: Long): String {
        val minutes = Math.floorMod(Math.floorDiv(millis + zone.getOffset(millis), GuideMinuteMs), 1_440L).toInt()
        val hour = minutes / 60
        val minute = minutes % 60
        return buildString(5) {
            append('0' + hour / 10).append('0' + hour % 10).append(':')
            append('0' + minute / 10).append('0' + minute % 10)
        }
    }

    fun range(start: Long, end: Long): String = "${label(start)} – ${label(end)}"
}

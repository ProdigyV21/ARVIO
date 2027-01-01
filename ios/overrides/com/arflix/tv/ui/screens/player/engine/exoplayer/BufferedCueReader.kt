package com.arflix.tv.ui.screens.player.engine.exoplayer

import androidx.media3.exoplayer.text.TimedCues
import com.arflix.tv.ui.screens.player.subtitles.SubtitleSyncMatcher

/** Where the lines come from that are still to be shown. */
internal class ComingLines { @Volatile var next: () -> List<TimedCues> = { emptyList() } }

/** The lines the player has read but not shown yet. */
internal object BufferedCueReader {
    private val BRACKET_REGEX = Regex("""\[.*?\]""")
    private val MUSIC_REGEX = Regex("[♪♫]+")

    fun intervals(lines: ComingLines, maxCount: Int): List<Pair<Long, Long>> = timedCues(lines, maxCount).map { it.startMs to it.endMs }

    fun timedCues(lines: ComingLines, maxCount: Int, alreadyHave: (Long) -> Boolean = { false }): List<SubtitleSyncMatcher.TimedCue> =
        lines.next().asSequence().filter { it.endUs > it.startUs && !alreadyHave(it.startUs / 1000L) && it.text.isNotBlank() }
            .map { SubtitleSyncMatcher.TimedCue(it.startUs / 1000L, it.endUs / 1000L, it.text) }.take(maxCount).toList()

    fun allCueTexts(lines: ComingLines, removeHI: Boolean, maxCount: Int = Int.MAX_VALUE): List<String> =
        lines.next().asSequence().map { translationKey(it.text, removeHI) }.filter { it.isNotBlank() }.distinct().take(maxCount).toList()

    fun msUntilShown(lines: ComingLines, text: String, removeHI: Boolean, positionUs: Long): Long? =
        lines.next().firstOrNull { translationKey(it.text, removeHI) == text }?.let { (it.startUs - positionUs) / 1000L }

    fun translationKey(text: String, removeHI: Boolean): String = if (removeHI) stripHI(text) else text

    private fun stripHI(text: String): String = text.replace(BRACKET_REGEX, "").replace(MUSIC_REGEX, "").trim()
}

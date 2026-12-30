package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubLine
import com.arflix.tv.ui.screens.player.dubbing.DubListener
import com.arflix.tv.ui.screens.player.dubbing.DubVoice

/**
 * Whether a line is said to a man or to a woman, which in Hebrew changes how "you" is said and not
 * how it is written. Its words may tell; otherwise it is said to whoever else is heard nearest to it.
 */
internal object HebrewListener {
    /** [lines] with whom each is said to. [before]: what was said just before them. */
    fun found(lines: List<DubLine>, before: List<DubLine>): List<DubLine> {
        val talk = before + lines
        return lines.map { line -> line.copy(listener = HebrewSpeaker.isToMan(line.text)?.let(::listener) ?: nearest(line, talk)) }
    }

    private fun nearest(line: DubLine, talk: List<DubLine>): DubListener? {
        var found: DubListener? = null
        var nearestUs = NEAR_US + 1
        for (other in talk) {
            val gapUs = maxOf(other.startUs - line.endUs, line.startUs - other.endUs, 0L)
            if (gapUs >= nearestUs) continue
            // Somebody else is the one spoken to. The same person may have just shown who that is.
            val listener = if (other.speaker != line.speaker) listener(other.voice.isMan) else HebrewSpeaker.isToMan(other.text)?.let(::listener)
            found = listener ?: continue
            nearestUs = gapUs
        }
        return found
    }

    private fun listener(isMan: Boolean) = if (isMan) DubListener.MAN else DubListener.WOMAN

    /** After a longer silence the talk may be another one. */
    private const val NEAR_US = 10_000_000L
}

internal val DubVoice.isMan: Boolean get() = this == DubVoice.MAN || this == DubVoice.BOY

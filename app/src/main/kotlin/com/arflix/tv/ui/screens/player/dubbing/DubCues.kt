package com.arflix.tv.ui.screens.player.dubbing

import java.util.TreeMap

/**
 * The subtitles of the film as far as they were seen. The player forgets the ones it has shown, and
 * all of them when subtitles are turned off, while a dub that reads them aloud goes on.
 */
internal class DubCues {
    private var source: String? = null
    private val seen = TreeMap<Long, List<DubCue>>()

    /** [now]: what the player has of the subtitles called [source] at the moment, some part of them or all. */
    @Synchronized
    fun update(source: String, now: List<DubCue>) {
        if (now.isEmpty()) return
        if (source != this.source) {
            this.source = source
            seen.clear()
        }
        // Whatever was there before may be another version of the same.
        seen.subMap(now.minOf { it.startMs }, true, now.maxOf { it.startMs }, true).clear()
        seen.putAll(now.groupBy { it.startMs })
    }

    @Synchronized
    fun clear() {
        source = null
        seen.clear()
    }

    /** Everything that ends after [fromMs], in order. */
    @Synchronized
    fun after(fromMs: Long): List<DubCue> = seen.values.flatten().filter { it.endMs > fromMs }

    companion object {
        /** Whether these are written in Hebrew, as far as they are there yet. Null: nothing to tell by. */
        fun areHebrew(cues: List<DubCue>): Boolean? {
            val letters = cues.asSequence().flatMap { it.text.orEmpty().asSequence() }.filter { it.isLetter() }.take(ENOUGH_LETTERS).toList()
            return if (letters.isEmpty()) null else letters.count { it in 'א'..'ת' } > letters.size / 2
        }

        private const val ENOUGH_LETTERS = 2_000
    }
}

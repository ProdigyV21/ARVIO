package com.arflix.tv.ui.screens.player.dubbing

/**
 * Hands the finished dub over to the [archive], a piece at a time, and brings kept pieces back into
 * the [timeline] before the film gets there. Belongs to one [DubLoop], under its lock; only
 * [originalSpeaks] is for any thread.
 */
internal class DubKeeper(private val store: DubAudioStore, private val timeline: DubTimeline) {
    /** The kept dub of this film; null while it is not known which one, or when nothing is kept. */
    var archive: DubArchive? = null

    /** From here on the dub is still to be handed over. */
    private var from = NONE
    /** Whether [from] is a good place for a kept stretch to begin. */
    private var cut = false

    private class Voices(val from: Int, val to: Int, val speaks: BooleanArray)

    /** The kept pieces that are in the timeline. */
    @Volatile private var present: List<Voices> = emptyList()
    private var emptyFirst = false

    fun covers(frame: Int): Boolean = archive?.covers(frame) == true

    fun missingFrom(frame: Int): Int = archive?.missingFrom(frame) ?: frame

    fun nextKept(frame: Int): Int? = archive?.nextKept(frame)

    /** Whether the original has speech in the frames [from, to). */
    fun originalSpeaks(from: Int, to: Int): Boolean = !store.isQuiet(from, to) || present.any { piece ->
        (maxOf(from, piece.from) until minOf(to, piece.to)).any { piece.speaks[it - piece.from] }
    }

    /** The dub goes on without a hole from [frame]. [cut]: a kept stretch ends there. */
    fun begin(frame: Int, cut: Boolean) {
        from = frame
        this.cut = cut
    }

    val isKeeping: Boolean get() = from != NONE

    /** Everything before [until] is final. [last]: and nothing follows it without a hole. */
    fun keep(until: Int, last: Boolean = false) {
        val archive = archive
        if (archive != null && from != NONE) {
            var pieces = 0
            while (last || pieces++ < PIECES_AT_ONCE) {
                from = archive.missingFrom(from)
                if (from >= until) break
                val kept = archive.nextKept(from)?.takeIf { it <= until }
                val end = kept ?: until
                if (!cut) {
                    from = firstCut(from, end) ?: if (end - from > LONGEST_LINE) from else if (kept != null) end else break
                    cut = true
                    continue
                }
                // Always up to a pause, because this may turn out to be all there is.
                val limit = minOf(end, from + LONGEST_LINE)
                val to = when {
                    limit == kept -> limit
                    limit - from < PIECE && !last -> break
                    else -> lastCut(from, limit) ?: if (limit < from + LONGEST_LINE) break else limit
                }
                if (last && kept == null && to - from < SHORTEST && !archive.covers(from - 1)) break
                val start = from
                val voices = BooleanArray(to - start) { store.isSpeech(start + it) }
                archive.save(DubSegment(start, to, timeline.copy(start, to), voices))
                present = present + Voices(start, to, voices)
                from = to
            }
        }
        if (last) from = NONE
    }

    /** The film goes on somewhere else. [kept]: where the dub is kept, so that [load] can replace it all at once. */
    fun leave(kept: Boolean) {
        from = NONE
        present = emptyList()
        emptyFirst = kept
        if (!kept) timeline.clear()
    }

    /** Has the kept dub around [play] in the timeline. False when some of it turned out to be damaged. */
    fun load(play: Int): Boolean {
        val archive = archive ?: return true
        val wanted = archive.segments(play - BEHIND, play + AHEAD)
        val here = present.filter { it.to > play - 2 * BEHIND }
        val missing = wanted.filter { start -> here.none { it.from == start } }
        if (missing.isEmpty() && !emptyFirst) {
            if (here.size != present.size) present = here
            return true
        }
        val pieces = missing.mapNotNull { archive.load(it) }
        timeline.put(pieces, emptyFirst, timeline.dubbedFromUs)
        emptyFirst = false
        present = here + pieces.map { Voices(it.from, it.to, it.voices) }
        return pieces.size == missing.size
    }

    /** The first place in [from, to) where neither the film nor the dub is in the middle of a line. */
    private fun firstCut(from: Int, to: Int): Int? =
        if (from + START_QUIET <= to && store.isQuiet(from, from + START_QUIET)) from else (from + 1 until to - AROUND).firstOrNull(::isCut)

    private fun lastCut(from: Int, to: Int): Int? = (to - AROUND downTo from + 1).firstOrNull(::isCut)

    /** The translation of a line starts at most half a second after it, so a longer silence is enough. */
    private fun isCut(frame: Int): Boolean = store.isQuiet(frame - LINE_OVER, frame + AROUND) &&
        !timeline.speaks((frame - AROUND) * DubAudioStore.FRAME_US, (frame + AROUND) * DubAudioStore.FRAME_US)

    companion object {
        private const val NONE = DubAudioStore.NONE

        /** How far ahead of the film its kept dub is ready. */
        const val AHEAD = 625 // 20 s

        // In frames of 32 ms.
        private const val BEHIND = 94 // 3 s
        /** A piece is this long or longer, up to [LONGEST_LINE]. */
        private const val PIECE = 160 // 5 s
        /** Not worth a connection less, on its own between two that are not kept. */
        private const val SHORTEST = 94 // 3 s
        /** Somebody who speaks longer than this without a pause is cut off in the middle. */
        private const val LONGEST_LINE = 312 // 10 s
        private const val LINE_OVER = 25 // 0.8 s
        private const val START_QUIET = 6
        private const val AROUND = 3
        private const val PIECES_AT_ONCE = 4
    }
}

package com.arflix.tv.ui.screens.player.dubbing

import androidx.media3.exoplayer.VoiceOver

/** Puts the dub into the sound of the film. The player asks it what to play, and where the original has to make room. */
internal class DubMixer(private val timeline: DubTimeline) : VoiceOver {
    @Volatile override var enabled = false
    @Volatile var originalSpeaks: (fromUs: Long, toUs: Long) -> Boolean = { _, _ -> false }
    @Volatile var onFlush: () -> Unit = {}
    @Volatile var waits: () -> Boolean = { false }
    @Volatile var stopsFilm: () -> Boolean = { false }

    /** The dub from [positionUs] on, one channel at [DubTimeline.RATE]. */
    override fun read(positionUs: Long, count: Int): FloatArray {
        val out = FloatArray(count)
        timeline.read(positionUs * DubTimeline.RATE / 1_000_000.0, 1.0, count, out)
        return out
    }

    /** True where the original voices should make room for the dub. */
    internal fun dubHolds(timeUs: Long): Boolean {
        // Before the first dubbed line the original goes on until that line, without a hole between them.
        if (timeUs < timeline.dubbedFromUs) return timeline.speaks(timeUs, timeUs + FIRST_LINE_AHEAD_US)
        return timeline.speaks(timeUs - DUB_HOLD_US, timeUs + DUB_AHEAD_US) ||
            (originalSpeaks(timeUs - SPEECH_MARGIN_US, timeUs + SPEECH_MARGIN_US) &&
                timeline.speaks(timeUs - LINE_REACH_US, timeUs + LINE_REACH_US))
    }

    override val rate get() = DubTimeline.RATE
    override fun holds(timeUs: Long) = dubHolds(timeUs)
    override val stops get() = stopsFilm()
    override fun onJump() = onFlush()

    companion object {
        private const val DUB_AHEAD_US = 500_000L
        private const val DUB_HOLD_US = 250_000L
        private const val FIRST_LINE_AHEAD_US = 100_000L
        private const val SPEECH_MARGIN_US = 350_000L
        private const val LINE_REACH_US = 2_500_000L
    }
}

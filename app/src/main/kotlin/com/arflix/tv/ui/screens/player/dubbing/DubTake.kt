@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.player.dubbing

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** A line as it was spoken, 24 kHz mono, on its way to its place in the film. */
internal class DubTake(private val samples: ShortArray) {
    /** For every 10 ms: whether there is a voice. */
    private val loud: BooleanArray
    private val first: Int
    private val last: Int

    /** Loudness of the voice, 0..1. */
    val level: Float

    init {
        val levels = FloatArray(samples.size / STEP) { step ->
            var energy = 0f
            for (i in step * STEP until (step + 1) * STEP) energy += samples[i].toFloat() * samples[i]
            sqrt(energy / STEP) / 32_768f
        }
        val floor = maxOf(QUIET, (levels.maxOrNull() ?: 0f) * QUIET_PART)
        loud = BooleanArray(levels.size) { levels[it] > floor }
        first = loud.indexOfFirst { it }
        last = loud.indexOfLast { it }
        val voiced = levels.filterIndexed { step, _ -> loud[step] }
        level = if (voiced.isEmpty()) 0f else sqrt(voiced.sumOf { (it * it).toDouble() } / voiced.size).toFloat()
    }

    /** Whether this can be all of [text] and nothing else, by how long it takes to say. */
    fun says(text: String): Boolean {
        val letters = text.count { it.isLetterOrDigit() }
        if (first < 0 || letters == 0) return false
        val seconds = (last - first + 1) / 100f
        return seconds > letters / FASTEST && seconds < letters / SLOWEST + LONGEST_EXTRA
    }

    /**
     * The line without the silence around it. When it takes longer than [roomUs], its pauses are
     * shortened, and then it is spoken faster, up to where that would be noticed.
     */
    fun fit(roomUs: Long): ShortArray {
        if (first < 0) return ShortArray(0)
        val room = (roomUs * DubTimeline.RATE / 1_000_000L).toInt().coerceAtLeast(1)
        val from = (first - BEFORE).coerceAtLeast(0)
        val to = (last + 1 + AFTER).coerceAtMost(loud.size)
        var line = samples.copyOfRange(from * STEP, to * STEP)
        if (line.size > room) line = withShortPauses(from, to)
        if (line.size > room) line = faster(line, (line.size.toFloat() / room).coerceAtMost(MAX_SPEED))
        for (i in 0 until minOf(FADE, line.size / 2)) {
            line[i] = (line[i] * i / FADE).toShort()
            line[line.size - 1 - i] = (line[line.size - 1 - i] * i / FADE).toShort()
        }
        return line
    }

    private fun withShortPauses(from: Int, to: Int): ShortArray {
        val out = ShortArray((to - from) * STEP)
        var size = 0
        var step = from
        while (step < to) {
            val end = (step until to).firstOrNull { loud[it] != loud[step] } ?: to
            val cut = if (loud[step] || step == from || end == to) 0 else (end - step - PAUSE).coerceAtLeast(0)
            // The middle of a pause is taken out, where it is quietest.
            val head = if (cut == 0) end else step + PAUSE / 2
            samples.copyInto(out, size, step * STEP, head * STEP)
            size += (head - step) * STEP
            if (cut > 0) {
                samples.copyInto(out, size, (head + cut) * STEP, end * STEP)
                size += (end - head - cut) * STEP
            }
            step = end
        }
        return out.copyOf(size)
    }

    private fun faster(line: ShortArray, speed: Float): ShortArray {
        val sonic = SonicAudioProcessor()
        sonic.setSpeed(speed)
        sonic.configure(AudioProcessor.AudioFormat(DubTimeline.RATE, 1, C.ENCODING_PCM_16BIT))
        sonic.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input = ByteBuffer.allocateDirect(line.size * 2).order(ByteOrder.nativeOrder())
        input.asShortBuffer().put(line)
        sonic.queueInput(input)
        sonic.queueEndOfStream()
        val out = ShortArray(line.size)
        var size = 0
        while (!sonic.isEnded) {
            val part = sonic.output.asShortBuffer()
            if (!part.hasRemaining()) break
            val count = minOf(part.remaining(), out.size - size)
            part.get(out, size, count)
            size += count
        }
        return out.copyOf(size)
    }

    companion object {
        const val MAX_SPEED = 1.3f

        /** 10 ms. */
        private const val STEP = 240
        /** Below this there is no voice: about -46 dB, or 30 dB below the loudest part of the line. */
        private const val QUIET = 0.005f
        private const val QUIET_PART = 0.03f
        /** Kept around the voice, for the soft sounds a line begins and ends with. */
        private const val BEFORE = 3
        private const val AFTER = 8
        private const val PAUSE = 16
        /** 5 ms. */
        private const val FADE = 120

        // Letters a second.
        private const val FASTEST = 28f
        private const val SLOWEST = 4f
        private const val LONGEST_EXTRA = 2.5f
    }
}

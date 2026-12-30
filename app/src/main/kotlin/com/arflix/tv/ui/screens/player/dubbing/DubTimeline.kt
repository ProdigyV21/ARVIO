package com.arflix.tv.ui.screens.player.dubbing

import kotlin.math.abs

/**
 * The dubbed speech on the film's own timeline: 24 kHz mono around the playhead. Lines are added
 * as they arrive (the end of one may overlap the start of the next) and read by the audio output.
 * Thread-safe.
 */
internal class DubTimeline(seconds: Int = 100) {
    private val blockCount = seconds * RATE / BLOCK
    /** 5 MB, so only there while something is dubbed. */
    private var samples = NO_SAMPLES
    private val blocks = LongArray(blockCount) { NONE }
    private val peaks = ShortArray(blockCount)

    /** From here on the film is dubbed; before it, its own voices are all there is. */
    @Volatile var dubbedFromUs = NOT_DUBBED

    /** Adds [count] samples starting at absolute sample [start] of the media timeline. */
    @Synchronized
    fun add(start: Long, data: ShortArray, count: Int, gain: Float) {
        if (samples.isEmpty()) samples = ShortArray(blockCount * BLOCK)
        for (i in 0 until count) {
            val position = start + i
            if (position < 0) continue
            val block = position / BLOCK
            val slot = (block % blockCount).toInt()
            if (blocks[slot] != block) {
                // A line still arriving for a place long gone must not wipe what is there now.
                if (blocks[slot] > block) continue
                blocks[slot] = block
                peaks[slot] = 0
                samples.fill(0, slot * BLOCK, (slot + 1) * BLOCK)
            }
            val index = slot * BLOCK + (position % BLOCK).toInt()
            val mixed = (samples[index] + data[i] * gain).toInt().coerceIn(-32_767, 32_767)
            samples[index] = mixed.toShort()
            val level = abs(mixed)
            if (level > peaks[slot]) peaks[slot] = level.toShort()
            if (level >= AUDIBLE && block * BLOCK_US < dubbedFromUs) dubbedFromUs = block * BLOCK_US
        }
    }

    /** Puts [pieces] in their places, instead of what is there. [emptyFirst]: nothing else stays. */
    @Synchronized
    fun put(pieces: List<DubSegment>, emptyFirst: Boolean, dubbedFromUs: Long) {
        if (emptyFirst) {
            blocks.fill(NONE)
            peaks.fill(0)
        }
        if (samples.isEmpty()) samples = ShortArray(blockCount * BLOCK)
        for (piece in pieces) {
            val start = piece.from.toLong() * DubArchive.SAMPLES_PER_FRAME
            val count = (piece.to - piece.from) * DubArchive.SAMPLES_PER_FRAME
            var done = 0
            while (done < count) {
                val block = (start + done) / BLOCK
                val slot = (block % blockCount).toInt()
                val offset = ((start + done) % BLOCK).toInt()
                val length = minOf(BLOCK - offset, count - done)
                if (blocks[slot] != block) samples.fill(0, slot * BLOCK, (slot + 1) * BLOCK)
                if (blocks[slot] != block || length == BLOCK) peaks[slot] = 0
                blocks[slot] = block
                val target = slot * BLOCK + offset
                if (piece.samples.isEmpty()) {
                    samples.fill(0, target, target + length)
                } else {
                    piece.samples.copyInto(samples, target, done, done + length)
                    for (i in target until target + length) {
                        val level = abs(samples[i].toInt())
                        if (level > peaks[slot]) peaks[slot] = minOf(level, 32_767).toShort()
                    }
                }
                done += length
            }
        }
        this.dubbedFromUs = dubbedFromUs
    }

    /** The dub of the frames [from, to), or no samples at all when it is silent there. */
    @Synchronized
    fun copy(from: Int, to: Int): ShortArray {
        if (!speaks(from * DubAudioStore.FRAME_US, to * DubAudioStore.FRAME_US)) return DubArchive.NO_SAMPLES
        val start = from.toLong() * DubArchive.SAMPLES_PER_FRAME
        return ShortArray((to - from) * DubArchive.SAMPLES_PER_FRAME) { sample(start + it).toShort() }
    }

    /**
     * Reads [count] samples into [out] (-1..1), the first at fractional position [position] and
     * each [step] further on, interpolated.
     */
    @Synchronized
    fun read(position: Double, step: Double, count: Int, out: FloatArray) {
        var at = position
        for (i in 0 until count) {
            val base = Math.floor(at).toLong()
            val fraction = (at - base).toFloat()
            val first = sample(base)
            out[i] = (first + (sample(base + 1) - first) * fraction) / 32_768f
            at += step
        }
    }

    /** Whether the dub speaks anywhere in the media time [fromUs, toUs). */
    @Synchronized
    fun speaks(fromUs: Long, toUs: Long): Boolean {
        val first = (fromUs.coerceAtLeast(0L)) / BLOCK_US
        val last = toUs / BLOCK_US
        for (block in first..last) {
            val slot = (block % blockCount).toInt()
            if (blocks[slot] == block && peaks[slot] >= AUDIBLE) return true
        }
        return false
    }

    @Synchronized
    fun clear() {
        blocks.fill(NONE)
        peaks.fill(0)
        samples = NO_SAMPLES
        dubbedFromUs = NOT_DUBBED
    }

    private fun sample(position: Long): Int {
        if (position < 0) return 0
        val block = position / BLOCK
        val slot = (block % blockCount).toInt()
        return if (blocks[slot] == block) samples[slot * BLOCK + (position % BLOCK).toInt()].toInt() else 0
    }

    companion object {
        const val RATE = 24_000
        const val NOT_DUBBED = Long.MAX_VALUE
        /** 10 ms. */
        private const val BLOCK = 240
        private const val BLOCK_US = 10_000L
        private const val NONE = -1L
        private val NO_SAMPLES = ShortArray(0)
        /** Peak above which a block is speech rather than the model's near-silence (about -36 dB). */
        private const val AUDIBLE = 500

        fun sampleAt(timeUs: Long): Long = timeUs * 24L / 1_000L
    }
}

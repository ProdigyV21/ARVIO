package com.arflix.tv.ui.screens.player.dubbing

import com.arflix.tv.ui.screens.player.audiosync.SileroVad
import com.arflix.tv.ui.screens.player.audiosync.SpeechTimeline
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/**
 * The film's own audio ahead of playback: 16 kHz mono in 32 ms frames of the media timeline, each
 * with the chance that somebody speaks in it.
 *
 * The player can hold up to 15 minutes of film. That much sound does not belong on the heap of a
 * TV box, so it lives in a memory-mapped file that is unlinked at once and disappears with the
 * mapping. Thread-safe: the decoder writes, the dubbing loop reads.
 */
internal class DubAudioStore(private val capacityFrames: Int, private val pcm: ByteBuffer) {
    private val frames = IntArray(capacityFrames) { NONE }
    private val speech = FloatArray(capacityFrames)
    private val levels = FloatArray(capacityFrames)

    /** The frame stored last, or [NONE] when none arrived since the player started reading elsewhere. */
    @Volatile var newestFrame: Int = NONE
        private set

    @Synchronized
    fun put(frame: Int, chunk: FloatArray, speechProbability: Float) {
        if (frame < 0) return
        val slot = frame % capacityFrames
        var energy = 0f
        val base = slot * FRAME_BYTES
        for (i in 0 until FRAME_SAMPLES) {
            val sample = chunk[i]
            energy += sample * sample
            pcm.putShort(base + i * 2, (sample.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort())
        }
        frames[slot] = frame
        speech[slot] = speechProbability
        levels[slot] = sqrt(energy / FRAME_SAMPLES)
        newestFrame = frame
    }

    /** Little-endian 16-bit samples of [frame] into [out]; silence (and false) when it is unknown. */
    @Synchronized
    fun read(frame: Int, out: ByteArray, offset: Int): Boolean {
        val slot = slotOf(frame)
        if (slot < 0) {
            out.fill(0, offset, offset + FRAME_BYTES)
            return false
        }
        val base = slot * FRAME_BYTES
        for (i in 0 until FRAME_BYTES) out[offset + i] = pcm.get(base + i)
        return true
    }

    @Synchronized
    fun has(frame: Int): Boolean = slotOf(frame) >= 0

    @Synchronized
    fun isSpeech(frame: Int): Boolean = slotOf(frame).let { it >= 0 && speech[it] >= SPEECH }

    /** True when nobody speaks in any known frame of [from, to). */
    @Synchronized
    fun isQuiet(from: Int, to: Int): Boolean {
        for (frame in from until to) {
            val slot = slotOf(frame)
            if (slot >= 0 && speech[slot] >= SPEECH) return false
        }
        return true
    }

    /**
     * The first frame at or after [from] where somebody speaks. An unknown frame counts as speech:
     * it may be, and treating it as silence would lose a line. Null when everything known is quiet.
     */
    @Synchronized
    fun nextSpeech(from: Int): Int? {
        val end = newestFrame
        for (frame in from..end) {
            val slot = slotOf(frame)
            if (slot < 0 || speech[slot] >= SPEECH) return frame
        }
        return null
    }

    /** The first frame at or after [from] where somebody is known to speak. */
    @Synchronized
    fun nextHeard(from: Int): Int? = (from..newestFrame).firstOrNull { frame ->
        val slot = slotOf(frame)
        slot >= 0 && speech[slot] >= SPEECH
    }

    /** True when all of [from, to) is known and nobody speaks in it. */
    @Synchronized
    fun isSilence(from: Int, to: Int): Boolean = to <= from || (nextSpeech(from) ?: (newestFrame + 1)) >= to

    /** Where the known sound from [from] on ends, [until] at the latest. Holes of up to [hole] frames don't count. */
    @Synchronized
    fun knownUntil(from: Int, until: Int, hole: Int): Int {
        var end = from
        for (frame in from until until) {
            if (slotOf(frame) >= 0) end = frame + 1 else if (frame - end >= hole) break
        }
        return end
    }

    /** Loudness of the speech in [from, to), or null when there is none. */
    @Synchronized
    fun speechLevel(from: Int, to: Int): Float? {
        var energy = 0f
        var count = 0
        for (frame in from until to) {
            val slot = slotOf(frame)
            if (slot < 0 || speech[slot] < SPEECH) continue
            energy += levels[slot] * levels[slot]
            count++
        }
        return if (count == 0) null else sqrt(energy / count)
    }

    /** The player reads on from another place (a seek); what is stored stays valid. */
    @Synchronized
    fun restart() {
        newestFrame = NONE
    }

    @Synchronized
    fun clear() {
        frames.fill(NONE)
        newestFrame = NONE
    }

    private fun slotOf(frame: Int): Int {
        if (frame < 0) return -1
        val slot = frame % capacityFrames
        return if (frames[slot] == frame) slot else -1
    }

    companion object {
        const val NONE = -1
        const val FRAME_SAMPLES = SileroVad.CHUNK_SAMPLES
        const val FRAME_BYTES = FRAME_SAMPLES * 2
        const val FRAME_US = SpeechTimeline.FRAME_DURATION_US
        private const val SPEECH = 0.5f

        /** 16 minutes: more than the largest playback buffer the settings offer. */
        private const val FILE_FRAMES = 30_000

        fun frameAt(timeUs: Long): Int = Math.floorDiv(timeUs, FRAME_US).toInt()

        fun fileBacked(directory: File): DubAudioStore {
            val file = File.createTempFile("dub", ".pcm", directory)
            try {
                RandomAccessFile(file, "rw").use { access ->
                    val bytes = FILE_FRAMES.toLong() * FRAME_BYTES
                    access.setLength(bytes)
                    val mapped = access.channel.map(FileChannel.MapMode.READ_WRITE, 0L, bytes)
                    return DubAudioStore(FILE_FRAMES, mapped.order(ByteOrder.LITTLE_ENDIAN))
                }
            } finally {
                file.delete()
            }
        }
    }
}

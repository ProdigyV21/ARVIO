@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.player.dubbing

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Puts the dub into the player's own sound: the original voices are taken down where the dub
 * speaks, and the dub is mixed in at the same media time, so pause, seek and the audio delay keep
 * working by themselves.
 *
 * Surround sound keeps its music and effects, because film dialogue sits in the centre channel and
 * only that one is taken out, with what other channels repeat of it. Stereo has no such channel:
 * what both sides share (the voices, but also part of the music) is taken out instead.
 *
 * Taken out means completely: even a tenth of the original voices can be followed in the pauses.
 */
internal class DubMixer(private val timeline: DubTimeline) {
    @Volatile var enabled = false

    /** Whether the original has speech at a media time (from the look-ahead analysis). */
    @Volatile var originalSpeaks: (fromUs: Long, toUs: Long) -> Boolean = { _, _ -> false }

    /** The output is emptied: the film starts from another place. */
    @Volatile var onFlush: () -> Unit = {}

    /** The film waits for its dub. What the output took now would be mixed without it. */
    @Volatile var waits: () -> Boolean = { false }

    /** The film has to stop in the middle, or stay there, until its dub has caught up. */
    @Volatile var stopsFilm: () -> Boolean = { false }

    private var nextTimeUs = C.TIME_UNSET

    val processor: AudioProcessor = Processor()

    fun wrapSink(sink: AudioSink): AudioSink = object : ForwardingAudioSink(sink) {
        private var streamOffsetUs = 0L
        private var refused = false

        override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
            streamOffsetUs = outputStreamOffsetUs
            super.setOutputStreamOffsetUs(outputStreamOffsetUs)
        }

        override fun flush() {
            super.flush()
            refused = false
            onFlush()
        }

        // Sound that only waits for its dub is ready to be played; without it the player never starts.
        override fun hasPendingData(): Boolean = refused || super.hasPendingData()

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            refused = waits()
            if (refused) return false
            // The processor runs inside this call and has no other way to know the media time.
            nextTimeUs = presentationTimeUs - streamOffsetUs
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
    }

    /** True where the original voices should make room for the dub. */
    internal fun dubHolds(timeUs: Long): Boolean {
        // Before the first dubbed line the original goes on until that line, without a hole between them.
        if (timeUs < timeline.dubbedFromUs) return timeline.speaks(timeUs, timeUs + FIRST_LINE_AHEAD_US)
        return timeline.speaks(timeUs - DUB_HOLD_US, timeUs + DUB_AHEAD_US) ||
            // The original line may start earlier or run longer than its translation. Speech with no
            // dub anywhere near it (a song, a shout, another language) is left alone.
            (originalSpeaks(timeUs - SPEECH_MARGIN_US, timeUs + SPEECH_MARGIN_US) &&
                timeline.speaks(timeUs - LINE_REACH_US, timeUs + LINE_REACH_US))
    }

    private inner class Processor : BaseAudioProcessor() {
        /** Media position of the next input frame, in samples of the dub. */
        private var position = 0.0
        private var positioned = false
        /** 0: the original as it is, 1: the original voices are down. */
        private var depth = 0f
        private var dub = FloatArray(0)
        private var frameIn = FloatArray(0)

        // How much of the voices each channel carries, measured over the last half second.
        private var shared = FloatArray(0)
        private var carried = FloatArray(0)
        private var voicePower = 0f

        override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
            val usable = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT || inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
            return if (enabled && usable) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
        }

        override fun onFlush() {
            positioned = false
            shared = FloatArray(inputAudioFormat.channelCount.coerceAtLeast(0))
            carried = FloatArray(shared.size)
            frameIn = FloatArray(shared.size)
            voicePower = 0f
        }

        override fun queueInput(inputBuffer: ByteBuffer) {
            val size = inputBuffer.remaining()
            if (size == 0) return
            val input = inputBuffer.order(ByteOrder.nativeOrder())
            val output = replaceOutputBuffer(size)
            if (!enabled) {
                output.put(input).flip()
                return
            }
            val format = inputAudioFormat
            val frames = size / format.bytesPerFrame
            val step = DubTimeline.RATE.toDouble() / format.sampleRate
            val timeUs = nextTimeUs
            if (timeUs != C.TIME_UNSET) {
                val expected = timeUs * DubTimeline.RATE / 1_000_000.0
                // Timestamps are rounded; following each one would click. Only a real jump moves it.
                if (!positioned || abs(expected - position) > RESYNC_SAMPLES) position = expected
                positioned = true
                nextTimeUs = C.TIME_UNSET
            }
            if (dub.size < frames) dub = FloatArray(frames)
            timeline.read(position, step, frames, dub)
            val hop = format.sampleRate / 100
            var frame = 0
            while (frame < frames) {
                val end = minOf(frames, frame + hop)
                val hopTimeUs = ((position + frame * step) * 1_000_000.0 / DubTimeline.RATE).toLong()
                val target = if (dubHolds(hopTimeUs)) 1f else 0f
                measureVoices(format.channelCount)
                val change = (if (target > depth) DOWN_PER_SECOND else UP_PER_SECOND) / format.sampleRate
                while (frame < end) {
                    depth = if (target > depth) minOf(target, depth + change) else maxOf(target, depth - change)
                    mixFrame(input, output, format, dub[frame])
                    frame++
                }
            }
            position += frames * step
            inputBuffer.position(inputBuffer.limit())
            output.flip()
        }

        private fun mixFrame(input: ByteBuffer, output: ByteBuffer, format: AudioProcessor.AudioFormat, voice: Float) {
            val float = format.encoding == C.ENCODING_PCM_FLOAT
            val channels = format.channelCount
            val sound = frameIn
            for (channel in 0 until channels) sound[channel] = input.sample(float)
            val centred = hasCentre(channels)
            val voices = when {
                centred -> sound[CENTRE]
                channels == 1 -> sound[0]
                else -> (sound[0] + sound[1]) / 2f
            }
            val fade = 1f / (MEASURE_SECONDS * format.sampleRate)
            voicePower += (voices * voices - voicePower) * fade
            for (channel in 0 until channels) shared[channel] += (sound[channel] * voices - shared[channel]) * fade
            for (channel in 0 until channels) {
                val rest = sound[channel] - depth * carried[channel] * voices
                output.putSample(
                    when {
                        centred -> if (channel == CENTRE) rest + voice * CENTER_VOICE else rest
                        // What is left of the two sides is their difference: wide music, and the echo of the voices.
                        channel < 2 -> rest * (1f - depth * SIDES_CUT) + voice
                        else -> rest
                    },
                    float,
                )
            }
        }

        /** Decides how much of the voices to take out of each channel. */
        private fun measureVoices(channels: Int) {
            val centred = hasCentre(channels)
            for (channel in 0 until channels) {
                val part = if (voicePower > MIN_POWER) (shared[channel] / voicePower).coerceIn(-1.5f, 1.5f) else 0f
                carried[channel] = when {
                    channels == 1 || (centred && channel == CENTRE) -> 1f
                    centred -> beyondChance(part)
                    channel < 2 -> 1f + beyondChance(part - 1f)
                    else -> 0f
                }
            }
        }

        /** Music and effects can look a little like the voices by chance; that much is ignored. */
        private fun beyondChance(part: Float): Float = when {
            abs(part) < CHANCE -> 0f
            abs(part) < 2 * CHANCE -> 2 * (part - if (part > 0) CHANCE else -CHANCE)
            else -> part
        }

        /** FL FR FC ... for 3, 5, 6 and 8 channels; four are normally left/right front and back. */
        private fun hasCentre(channels: Int) = channels >= 3 && channels != 4
    }

    private fun ByteBuffer.sample(float: Boolean): Float = if (float) getFloat() else getShort() / 32_768f

    private fun ByteBuffer.putSample(value: Float, float: Boolean) {
        if (float) putFloat(value) else putShort(Math.round(value * 32_768f).coerceIn(-32_768, 32_767).toShort())
    }

    companion object {
        /** The original goes down this long before the dub speaks, since its line often starts first. */
        private const val DUB_AHEAD_US = 500_000L
        private const val DUB_HOLD_US = 250_000L
        /** Just the time the original needs to fade. */
        private const val FIRST_LINE_AHEAD_US = 100_000L
        private const val SPEECH_MARGIN_US = 350_000L
        private const val LINE_REACH_US = 2_500_000L
        private const val DOWN_PER_SECOND = 10f
        private const val UP_PER_SECOND = 4f
        /** 10 ms of the dub. */
        private const val RESYNC_SAMPLES = 240.0
        private const val CENTRE = 2
        /** The look-ahead analysis hears the centre at 0.7, and the dub is matched to that level. */
        private const val CENTER_VOICE = 1.4f
        private const val SIDES_CUT = 0.4f
        private const val MEASURE_SECONDS = 0.5f
        private const val MIN_POWER = 1e-8f
        private const val CHANCE = 0.15f
    }
}

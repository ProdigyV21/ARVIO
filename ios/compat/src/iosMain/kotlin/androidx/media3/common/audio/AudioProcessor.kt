@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.common.audio

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

interface AudioProcessor {
    data class AudioFormat(val sampleRate: Int, val channelCount: Int, val encoding: Int) {
        val bytesPerFrame: Int get() = channelCount * if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        companion object { val NOT_SET = AudioFormat(-1, -1, 0) }
    }
    class StreamMetadata(val positionOffsetUs: Long = 0) { companion object { val DEFAULT = StreamMetadata() } }
    class UnhandledAudioFormatException(message: String?) : Exception(message) { constructor(f: AudioFormat) : this("Unhandled input format: $f") }

    fun configure(inputAudioFormat: AudioFormat): AudioFormat
    fun isActive(): Boolean
    fun queueInput(inputBuffer: ByteBuffer)
    fun queueEndOfStream()
    val output: ByteBuffer
    val isEnded: Boolean
    fun flush(streamMetadata: StreamMetadata)
    fun flush() = flush(StreamMetadata.DEFAULT)
    fun reset()
}

/** Changes the speed and the pitch of speech, each by itself. Takes and gives 16 bit sound. */
class SonicAudioProcessor : AudioProcessor {
    private var speed = 1f
    private var pitch = 1f
    private var format = AudioProcessor.AudioFormat.NOT_SET
    private var taken = ShortArray(0)
    private var count = 0
    private var out: ByteBuffer = EMPTY
    private var ended = false

    fun setSpeed(speed: Float) { this.speed = speed }
    fun setPitch(pitch: Float) { this.pitch = pitch }
    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        format = inputAudioFormat
        return inputAudioFormat
    }
    override fun isActive() = format.sampleRate > 0 && (abs(speed - 1f) >= 1e-4f || abs(pitch - 1f) >= 1e-4f)
    override fun flush(streamMetadata: AudioProcessor.StreamMetadata) { count = 0; out = EMPTY; ended = false }
    override fun reset() { flush(AudioProcessor.StreamMetadata.DEFAULT); speed = 1f; pitch = 1f; format = AudioProcessor.AudioFormat.NOT_SET }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val s = inputBuffer.asShortBuffer()
        val n = s.remaining()
        if (count + n > taken.size) taken = taken.copyOf(max(count + n, taken.size * 2))
        s.get(taken, count, n)
        count += n
        inputBuffer.position(inputBuffer.limit())
    }
    override fun queueEndOfStream() {
        val channels = max(1, format.channelCount)
        val sound = taken.copyOf(count)
        count = 0
        val stretched = stretch(sound, channels, format.sampleRate, speed / pitch)
        val done = if (abs(pitch - 1f) < 1e-4f) stretched else resample(stretched, channels, pitch)
        val b = ByteBuffer.allocateDirect(done.size * 2).order(ByteOrder.nativeOrder())
        b.asShortBuffer().put(done)
        out = b
        ended = true
    }
    override val output: ByteBuffer get() { val o = out; out = EMPTY; return o }
    override val isEnded: Boolean get() = ended && !out.hasRemaining()

    private companion object {
        val EMPTY: ByteBuffer get() = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
        const val LOWEST_VOICE = 65
        const val HIGHEST_VOICE = 400

        /** Plays [x] [speed] times as fast at the same pitch: whole waves of the voice are left out or said twice, blended into each other. */
        fun stretch(x: ShortArray, channels: Int, rate: Int, speed: Float): ShortArray {
            if (abs(speed - 1f) < 1e-4f || x.isEmpty()) return x
            val frames = x.size / channels
            val shortest = rate / HIGHEST_VOICE
            val longest = rate / LOWEST_VOICE
            var out = ShortArray((x.size / speed).toInt() + 4 * longest * channels)
            var size = 0
            fun room(n: Int) { if (size + n > out.size) out = out.copyOf(max(size + n, out.size * 3 / 2)) }
            fun copy(from: Int, n: Int) { room(n * channels); x.copyInto(out, size, from * channels, (from + n) * channels); size += n * channels }
            fun blend(n: Int, down: Int, up: Int) {
                room(n * channels)
                for (i in 0 until n) for (c in 0 until channels) out[size++] = ((x[(down + i) * channels + c] * (n - i) + x[(up + i) * channels + c] * i) / n).toShort()
            }
            val mono = if (channels == 1) x else ShortArray(frames) { i -> var s = 0; for (c in 0 until channels) s += x[i * channels + c]; (s / channels).toShort() }
            var at = 0
            var plain = 0
            while (at + 2 * longest <= frames) {
                if (plain > 0) { val n = min(plain, frames - at); copy(at, n); at += n; plain -= n; continue }
                val p = period(mono, at, shortest, longest)
                if (speed > 1f) {
                    val n: Int
                    if (speed >= 2f) n = max(1, (p / (speed - 1f)).toInt()) else { n = p; plain = (p * (2f - speed) / (speed - 1f)).toInt() }
                    blend(n, at, at + p)
                    at += p + n
                } else {
                    val n: Int
                    if (speed < 0.5f) n = max(1, (p * speed / (1f - speed)).toInt()) else { n = p; plain = (p * (2f * speed - 1f) / (1f - speed)).toInt() }
                    copy(at, p)
                    blend(n, at + p, at)
                    at += n
                }
            }
            if (at < frames) copy(at, frames - at)
            return out.copyOf(size)
        }

        /** The length of one wave of the voice at [at]: where the sound looks most like itself a moment later. */
        fun period(x: ShortArray, at: Int, shortest: Int, longest: Int): Int {
            val coarse = max(1, shortest / 10)
            fun difference(p: Int, step: Int): Float { var d = 0L; var i = 0; while (i < p) { d += abs(x[at + i] - x[at + i + p]); i += step }; return d.toFloat() / p * step }
            var best = shortest
            var least = Float.MAX_VALUE
            var p = shortest
            while (p <= longest) { val d = difference(p, coarse); if (d < least) { least = d; best = p }; p += coarse }
            least = Float.MAX_VALUE
            val from = max(shortest, best - coarse)
            val to = min(longest, best + coarse)
            for (q in from..to) { val d = difference(q, 1); if (d < least) { least = d; best = q } }
            return best
        }

        /** Plays [x] [factor] times as fast, which makes it higher as well. */
        fun resample(x: ShortArray, channels: Int, factor: Float): ShortArray {
            val frames = x.size / channels
            val n = (frames / factor).toInt()
            return ShortArray(n * channels) { k ->
                val at = (k / channels) * factor.toDouble()
                val i = at.toInt()
                val f = at - i
                val a = x[min(i, frames - 1) * channels + k % channels]
                val b = x[min(i + 1, frames - 1) * channels + k % channels]
                (a * (1 - f) + b * f).toInt().toShort()
            }
        }
    }
}

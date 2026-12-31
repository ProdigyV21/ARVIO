@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.arflix.tv.ui.screens.player.dubbing.local

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import com.arflix.tv.ui.screens.player.dubbing.DubLine
import com.arflix.tv.ui.screens.player.dubbing.DubLog
import com.arflix.tv.ui.screens.player.dubbing.DubTimeline
import org.json.JSONObject
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

/**
 * Speaks on this device, one language at a time: BlueTTS after a [Pronouncer].
 *
 * The voice grows out of noise in a number of steps. More of them sound better and take longer, so
 * a slow device takes fewer. Any thread may have it [speak], but only while nobody opens it, closes it
 * or sets its language. Opening it takes seconds.
 */
internal class LocalVoice(private val files: File, private val threads: Int, linesAtOnce: Int) : Closeable {
    private val opened = ArrayList<Closeable>()
    private fun <T : Closeable> open(model: T): T = model.also { opened += it }
    private fun model(name: String, threads: Int) = open(OnnxModel(File(files, name), threads))

    private var pronouncer: Pronouncer? = null
    var languageCode = ""
        private set
    private val durations: OnnxModel
    private val texts: OnnxModel
    private val shaper: OnnxModel
    private val vocoder: OnnxModel
    private val phonetics = PhoneticText(File(files, VOCABULARY).readText())
    private val speakers = ConcurrentHashMap<String, Speaker>()
    private val pace = Pace(linesAtOnce)

    init {
        try {
            durations = model(DURATIONS, threads)
            texts = model(TEXTS, threads)
            shaper = model(SHAPER, threads)
            vocoder = model(VOCODER, threads)
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    /** From now on it speaks this language. The first time takes a while. */
    fun setLanguage(code: String) {
        if (code == languageCode) return
        // The one for Hebrew takes 320 MB.
        pronouncer?.close()
        pronouncer = null
        languageCode = ""
        pronouncer = Pronouncer.of(code, files, threads)
        languageCode = code
    }

    /**
     * [line] in the voice of [actor], 24 kHz mono, in the time it has if that takes no hurry.
     * Null when it is no longer [wanted].
     */
    fun speak(line: DubLine, actor: String, wanted: () -> Boolean): ShortArray? {
        val roomSeconds = (line.endUs - line.startUs) / 1e6
        val startedAtMs = SystemClock.elapsedRealtime()
        val (name, raise) = actor.split('+').let { it[0] to (it.getOrNull(1)?.toFloat() ?: 0f) }
        val speaker = speakers.getOrPut(name) { Speaker(JSONObject(File(files, "$name.json").readText())) }
        val sounds = checkNotNull(pronouncer).let { synchronized(it) { it.pronounce(line.text, line.voice, line.listener) } }
        val ids = phonetics.encode(sounds, languageCode).let { Tensor.of(it, 1, it.size) }
        if (!wanted()) return null
        val textMask = Tensor.ones(1, 1, ids.shape[1].toInt())
        val natural = durations.run(mapOf("text_ids" to ids, "style_dp" to speaker.rhythm, "text_mask" to textMask), "duration")[0].value() / speaker.speed(languageCode)
        val speed = (natural / roomSeconds).coerceIn(1.0, MAX_SPEED)
        val meaning = texts.run(mapOf("text_ids" to ids, "style_ttl" to speaker.sound, "text_mask" to textMask), "text_emb")[0]
        val frames = ceil((natural / speed * RATE).toInt() / FRAME.toDouble()).toInt().coerceAtLeast(3)
        // The same line sounds the same every time.
        val random = Random(line.text.hashCode().toLong())
        var sound = Tensor.of(FloatArray(CHANNELS * frames) { random.nextGaussian().toFloat() }, 1, CHANNELS, frames)
        val soundMask = Tensor.ones(1, 1, frames)
        val steps = pace.steps
        for (step in 0 until steps) {
            if (!wanted()) return null
            sound = shaper.run(
                mapOf(
                    "noisy_latent" to sound, "text_emb" to meaning, "style_ttl" to speaker.sound, "latent_mask" to soundMask, "text_mask" to textMask,
                    "current_step" to Tensor.of(floatArrayOf(step.toFloat()), 1), "total_step" to Tensor.of(floatArrayOf(steps.toFloat()), 1),
                    "cfg_scale" to Tensor.of(floatArrayOf(GUIDANCE), 1),
                ),
                "denoised_latent",
            )[0]
        }
        val shapedAtMs = SystemClock.elapsedRealtime()
        val wave = checkNotNull(vocoder.run(mapOf("latent" to sound), "waveform")[0].floats)
        // A frame at either end is only there for the ones between.
        val samples = toDubRate(wave, FRAME, wave.size - FRAME)
        val seconds = samples.size.toDouble() / DubTimeline.RATE
        val tookMs = SystemClock.elapsedRealtime() - startedAtMs
        pace.onSpoken(seconds, tookMs, tookMs - (SystemClock.elapsedRealtime() - shapedAtMs), steps)
        DubLog.i("$name spoke %.1fs in %.1fs, %d steps, speed %.2f".format(seconds, tookMs / 1_000.0, steps, speed))
        return if (raise == 0f) samples else raised(samples, 1f + raise / 100f)
    }

    private fun Tensor.value() = checkNotNull(floats)[0].toDouble()

    override fun close() {
        pronouncer?.close()
        opened.asReversed().forEach { runCatching { it.close() } }
        opened.clear()
    }

    /** What makes one voice different from another. */
    private class Speaker(json: JSONObject) {
        val sound = style(json.getJSONObject("style_ttl"))
        val rhythm = style(json.getJSONObject("style_dp"))
        /** How much faster it naturally talks than the model says. */
        fun speed(languageCode: String): Double = speeds?.optDouble(languageCode, 1.0) ?: 1.0

        private val speeds = json.optJSONObject("speed_scale")

        private fun style(json: JSONObject): Tensor {
            val shape = json.getJSONArray("dims")
            val values = ArrayList<Float>()
            fun read(data: org.json.JSONArray) {
                for (i in 0 until data.length()) data.optJSONArray(i)?.let(::read) ?: values.add(data.getDouble(i).toFloat())
            }
            read(json.getJSONArray("data"))
            return Tensor.of(values.toFloatArray(), 1, shape.getInt(1), shape.getInt(2))
        }
    }

    /** Finds the number of steps this device has the time for when it says [linesAtOnce]. */
    internal class Pace(private val linesAtOnce: Int) {
        /** Seconds of work for a second of speech: for one step, and for all the rest. */
        private var step = 0.0
        private var rest = 0.0
        @Volatile var steps = BEST_STEPS
            private set

        @Synchronized
        fun onSpoken(seconds: Double, tookMs: Long, shapingMs: Long, steps: Int) {
            // Very short lines take longer than their length accounts for.
            if (seconds < SHORT) return
            val newStep = shapingMs / 1_000.0 / linesAtOnce / seconds / steps
            val newRest = (tookMs - shapingMs) / 1_000.0 / linesAtOnce / seconds
            val part = if (step == 0.0) 1.0 else CHANGE
            step += (newStep - step) * part
            rest += (newRest - rest) * part
            this.steps = ((AFFORDABLE - rest) / step).toInt().coerceIn(FEWEST_STEPS, BEST_STEPS)
        }
    }

    companion object {
        const val PRONOUNCER = "pronouncer.onnx"
        const val DURATIONS = "duration.onnx"
        const val TEXTS = "text.onnx"
        const val SHAPER = "shaper.onnx"
        const val VOCODER = "vocoder.onnx"
        const val VOCABULARY = "vocabulary.json"

        private const val RATE = 44_100
        private const val FRAME = 3_072
        private const val CHANNELS = 144
        private const val GUIDANCE = 4f
        private const val MAX_SPEED = 1.25

        /** What its makers recommend; twice as many are hardly better. */
        private const val BEST_STEPS = 8
        /** With fewer the words become unclear. */
        private const val FEWEST_STEPS = 4
        /** Seconds of work for a second of speech. People speak less than half the time in a film, but not evenly. */
        private const val AFFORDABLE = 0.8
        private const val CHANGE = 0.3
        private const val SHORT = 0.7

        // 44.1 kHz to 24 kHz: 80 samples for every 147, each a weighted sum of those around its place.
        private const val UP = 80
        private const val DOWN = 147
        private const val REACH = 32
        private val filter: Array<FloatArray> by lazy {
            val cutoff = UP.toDouble() / DOWN * 0.94
            Array(UP) { phase ->
                val place = phase.toDouble() / UP
                val weights = DoubleArray(2 * REACH) { tap ->
                    val x = tap - (REACH - 1) - place
                    val window = if (abs(x) >= REACH) 0.0 else 0.5 + 0.5 * cos(PI * x / REACH)
                    val y = PI * x * cutoff
                    window * if (abs(y) < 1e-9) 1.0 else sin(y) / y
                }
                val sum = weights.sum()
                FloatArray(weights.size) { (weights[it] / sum).toFloat() }
            }
        }

        /** The part of [wave] between two samples, from 44.1 to 24 kHz. A voice that is too loud to be written down is turned down as a whole. */
        internal fun toDubRate(wave: FloatArray, from: Int, until: Int): ShortArray {
            val count = (until - from).coerceAtLeast(0)
            var peak = 0f
            for (i in from until until) peak = maxOf(peak, abs(wave[i]))
            val scale = if (peak > LOUDEST) LOUDEST / peak else 1f
            return ShortArray((count.toLong() * UP / DOWN).toInt()) { i ->
                val place = i.toLong() * DOWN
                val at = from + (place / UP).toInt() - (REACH - 1)
                val weights = filter[(place % UP).toInt()]
                var sum = 0f
                for (tap in weights.indices) sum += weights[tap] * wave.getOrElse(at + tap) { 0f }
                ((sum * scale).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
            }
        }

        private const val LOUDEST = 0.95f

        /** A higher voice that takes as long. */
        private fun raised(samples: ShortArray, pitch: Float): ShortArray {
            val sonic = SonicAudioProcessor()
            sonic.setPitch(pitch)
            sonic.configure(AudioProcessor.AudioFormat(DubTimeline.RATE, 1, C.ENCODING_PCM_16BIT))
            sonic.flush(AudioProcessor.StreamMetadata.DEFAULT)
            val input = ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder())
            input.asShortBuffer().put(samples)
            sonic.queueInput(input)
            sonic.queueEndOfStream()
            val out = ShortArray(samples.size + DubTimeline.RATE / 10)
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
    }
}

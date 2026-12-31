package com.arflix.tv.ui.screens.player.dubbing.local

import com.k2fsa.sherpa.onnx.AudioTagging
import com.k2fsa.sherpa.onnx.AudioTaggingConfig
import com.k2fsa.sherpa.onnx.AudioTaggingModelConfig
import java.io.Closeable
import java.io.File
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Whether a man or a woman speaks, by how the voice sounds. How high it is does not tell: a man who
 * shouts or laughs is as high as a woman. From a model that knows hundreds of sounds, CED (Apache-2.0).
 */
internal class ManOrWoman(model: File, sounds: File) : Closeable {
    private val tagger = AudioTagging(config = AudioTaggingConfig(AudioTaggingModelConfig(ced = model.path, numThreads = 1), sounds.path, SOUNDS))

    /** [samples]: 16 kHz. Above 0 for a man and below 0 for a woman, the further the surer. */
    fun of(samples: FloatArray): Float {
        val loudness = sqrt(samples.sumOf { (it * it).toDouble() } / samples.size.coerceAtLeast(1)).toFloat()
        val louder = LOUDNESS / loudness.coerceAtLeast(SILENCE)
        val stream = tagger.createStream()
        try {
            stream.acceptWaveform(FloatArray(samples.size) { samples[it] * louder }, RATE)
            val sounds = tagger.compute(stream, SOUNDS)
            return odds(sounds.firstOrNull { it.index == MAN }?.prob) - odds(sounds.firstOrNull { it.index == WOMAN }?.prob)
        } finally {
            stream.release()
        }
    }

    override fun close() = tagger.release()

    private fun odds(probability: Float?): Float {
        val known = (probability ?: 0f).coerceIn(LEAST, 1 - LEAST)
        return ln(known / (1 - known))
    }

    private companion object {
        const val RATE = 16_000
        /** All that the model knows, and where "Male speech, man speaking" and "Female speech, woman speaking" are among them. */
        const val SOUNDS = 527
        const val MAN = 1
        const val WOMAN = 2
        const val LOUDNESS = 0.1f
        const val SILENCE = 1e-4f
        const val LEAST = 1e-6f
    }
}

package com.arflix.tv.ui.screens.player.dubbing.local

import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.Closeable
import java.io.File

/** Numbers that are alike for two pieces of the same voice, from a model of sherpa-onnx (Apache-2.0). */
internal class SpeakerPrint(model: File) : Closeable {
    private val extractor = SpeakerEmbeddingExtractor(config = SpeakerEmbeddingExtractorConfig(model.path, 1, false, "cpu"))

    /** [samples]: 16 kHz. Null when there are too few. */
    fun of(samples: FloatArray): FloatArray? {
        val stream = extractor.createStream()
        try {
            stream.acceptWaveform(samples, 16_000)
            stream.inputFinished()
            return if (extractor.isReady(stream)) extractor.compute(stream) else null
        } finally {
            stream.release()
        }
    }

    override fun close() = extractor.release()
}

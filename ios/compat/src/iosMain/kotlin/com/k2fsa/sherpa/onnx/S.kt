@file:Suppress("unused", "UNUSED_PARAMETER", "ArrayInDataClass")
package com.k2fsa.sherpa.onnx

import arvio.compat.host.*

class FeatureConfig(val sampleRate: Int = 16000, val featureDim: Int = 80, val dither: Float = 0f)
class OfflineTransducerModelConfig(val encoder: String = "", val decoder: String = "", val joiner: String = "")
class OfflineModelConfig(val transducer: OfflineTransducerModelConfig = OfflineTransducerModelConfig(), val tokens: String = "", val numThreads: Int = 1, val debug: Boolean = false, val provider: String = "cpu", val modelType: String = "")
class OfflineRecognizerConfig(val featConfig: FeatureConfig = FeatureConfig(), val modelConfig: OfflineModelConfig = OfflineModelConfig(), val decodingMethod: String = "greedy_search")
private fun speech() = Hosts.speech ?: throw UnsatisfiedLinkError("No speech library")
/** Holds the sound until the engine is asked about it. */
class OfflineStream internal constructor() { internal var s = FloatArray(0); internal var rate = 16000; internal var heard: HeardText? = null; fun acceptWaveform(samples: FloatArray, sampleRate: Int) { s = if (s.isEmpty()) samples else s + samples; rate = sampleRate }; fun inputFinished() {}; fun release() { s = FloatArray(0); heard = null } }
typealias OnlineStream = OfflineStream
class OfflineRecognizerResult(val text: String, val tokens: Array<String>, val timestamps: FloatArray)
class OfflineRecognizer(assetManager: Any? = null, config: OfflineRecognizerConfig) { private val h = config.modelConfig.let { speech().text(it.transducer.encoder, it.transducer.decoder, it.transducer.joiner, it.tokens, it.numThreads) } ?: throw IllegalStateException("Speech model not loaded"); fun createStream() = OfflineStream(); fun decode(s: OfflineStream) { s.heard = h.hear(s.s.bytes(), s.rate) }; fun getResult(s: OfflineStream) = s.heard.let { OfflineRecognizerResult(it?.tokens?.joinToString("").orEmpty(), it?.tokens?.toTypedArray() ?: emptyArray(), it?.times?.floats() ?: FloatArray(0)) }; fun release() = h.close() }
class SpeakerEmbeddingExtractorConfig(val model: String, val numThreads: Int = 1, val debug: Boolean = false, val provider: String = "cpu")
class SpeakerEmbeddingExtractor(assetManager: Any? = null, config: SpeakerEmbeddingExtractorConfig) { private val h = speech().voice(config.model) ?: throw IllegalStateException("Voice model not loaded"); private var last: FloatArray? = null; fun createStream() = OfflineStream(); fun isReady(s: OfflineStream): Boolean { last = h.print(s.s.bytes(), s.rate)?.floats(); return last != null }; fun compute(s: OfflineStream): FloatArray = last ?: h.print(s.s.bytes(), s.rate)?.floats() ?: FloatArray(0); fun release() = h.close() }
class AudioTaggingModelConfig(val ced: String = "", val numThreads: Int = 1, val debug: Boolean = false, val provider: String = "cpu")
class AudioTaggingConfig(val model: AudioTaggingModelConfig = AudioTaggingModelConfig(), val labels: String = "", val topK: Int = 5)
class AudioEvent(val name: String, val index: Int, val prob: Float)
class AudioTagging(assetManager: Any? = null, config: AudioTaggingConfig) { private val h = speech().sounds(config.model.ced, config.labels, config.topK) ?: throw IllegalStateException("Sound model not loaded"); fun createStream() = OfflineStream(); fun compute(s: OfflineStream, topK: Int = -1): ArrayList<AudioEvent> = h.hear(s.s.bytes(), s.rate, topK).mapTo(ArrayList()) { AudioEvent(it.name, it.index, it.probability) }; fun release() = h.close() }

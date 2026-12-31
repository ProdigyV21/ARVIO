package com.arflix.tv.ui.screens.player.dubbing.local

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** Numbers going into or coming out of a model. */
internal class Tensor(val shape: LongArray, val floats: FloatArray? = null, val longs: LongArray? = null) {
    companion object {
        fun of(values: FloatArray, vararg shape: Int) = Tensor(shape.map { it.toLong() }.toLongArray(), floats = values)
        fun of(values: LongArray, vararg shape: Int) = Tensor(shape.map { it.toLong() }.toLongArray(), longs = values)
        fun ones(vararg shape: Int) = of(FloatArray(shape.reduce(Int::times)) { 1f }, *shape)
    }
}

/**
 * A model file that runs on this device's processor, with the engine that comes with sherpa-onnx.
 *
 * Its threads inherit the priority of the one that opens it, and must not stand in the way of the
 * film: open it from a thread that has a low one.
 */
internal class OnnxModel(file: File, threads: Int) : Closeable {
    private val environment = OrtEnvironment.getEnvironment()
    private val session: OrtSession = OrtSession.SessionOptions().use { options ->
        options.setIntraOpNumThreads(threads)
        options.setInterOpNumThreads(1)
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        // Otherwise the threads keep the processor busy between two runs.
        options.addConfigEntry("session.intra_op.allow_spinning", "0")
        // Every line has another length: memory kept for one is of no use for the next.
        options.setMemoryPatternOptimization(false)
        environment.createSession(file.path, options)
    }

    val metadata: Map<String, String> by lazy { session.metadata.customMetadata }

    fun run(inputs: Map<String, Tensor>, vararg outputs: String): List<Tensor> {
        val tensors = LinkedHashMap<String, OnnxTensor>()
        try {
            for ((name, value) in inputs) {
                tensors[name] = value.longs?.let { OnnxTensor.createTensor(environment, LongBuffer.wrap(it), value.shape) }
                    ?: OnnxTensor.createTensor(environment, FloatBuffer.wrap(value.floats), value.shape)
            }
            session.run(tensors, outputs.toSet()).use { result ->
                return outputs.indices.map { index ->
                    val tensor = result.get(index) as OnnxTensor
                    val buffer = tensor.floatBuffer
                    Tensor(tensor.info.shape, floats = FloatArray(buffer.remaining()).also(buffer::get))
                }
            }
        } finally {
            tensors.values.forEach { it.close() }
        }
    }

    override fun close() = session.close()
}

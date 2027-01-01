@file:Suppress("unused", "UNUSED_PARAMETER")
package ai.onnxruntime

import arvio.compat.host.*
import java.nio.FloatBuffer
import java.nio.LongBuffer

class OrtException(m: String) : Exception(m)
class TensorInfo(val shape: LongArray)
abstract class OnnxValue : AutoCloseable { override fun close() {} }
class OnnxTensor internal constructor(val info: TensorInfo, internal val f: FloatArray?, internal val l: LongArray?) : OnnxValue() { val floatBuffer: FloatBuffer get() = FloatBuffer.wrap(f ?: FloatArray(0)); val longBuffer: LongBuffer get() = LongBuffer.wrap(l ?: LongArray(0))
    companion object { fun createTensor(e: OrtEnvironment, b: FloatBuffer, shape: LongArray): OnnxTensor { val a = FloatArray(b.remaining()); b.duplicate().get(a); return OnnxTensor(TensorInfo(shape), a, null) }; fun createTensor(e: OrtEnvironment, b: LongBuffer, shape: LongArray): OnnxTensor { val a = LongArray(b.remaining()); b.duplicate().get(a); return OnnxTensor(TensorInfo(shape), null, a) } } }
class OnnxModelMetadata(val customMetadata: Map<String, String>)
class OrtEnvironment private constructor() { fun createSession(path: String, o: OrtSession.SessionOptions) = OrtSession((Hosts.onnx ?: throw UnsatisfiedLinkError("No model library")).open(path, o.threads) ?: throw OrtException("Could not open $path")); companion object { private val one = OrtEnvironment(); fun getEnvironment() = one } }
class OrtSession internal constructor(private val h: OnnxModelHandle) : AutoCloseable {
    class SessionOptions : AutoCloseable { enum class OptLevel { NO_OPT, BASIC_OPT, EXTENDED_OPT, ALL_OPT }; internal var threads = 1; fun setIntraOpNumThreads(n: Int) { threads = n }; fun setInterOpNumThreads(n: Int) {}; fun setOptimizationLevel(l: OptLevel) {}; fun addConfigEntry(k: String, v: String) {}; fun setMemoryPatternOptimization(b: Boolean) {}; override fun close() {} }
    class Result internal constructor(private val l: List<OnnxTensor>) : AutoCloseable { fun get(i: Int): OnnxValue = l[i]; fun size() = l.size; override fun close() {} }
    val metadata get() = OnnxModelMetadata(h.metadata)
    fun run(inputs: Map<String, OnnxTensor>, outputs: Set<String>): Result = Result((h.run(inputs.map { (k, v) -> arvio.compat.host.OnnxValue(k, v.info.shape.toList(), v.l != null, v.l?.bytes() ?: v.f!!.bytes()) }, outputs.toList()) ?: throw OrtException(h.error ?: "The model failed")).map { OnnxTensor(TensorInfo(it.shape.toLongArray()), if (it.whole) null else it.data.floats(), if (it.whole) it.data.longs() else null) })
    override fun close() = h.close()
}

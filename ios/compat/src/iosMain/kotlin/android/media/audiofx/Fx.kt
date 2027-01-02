@file:Suppress("unused", "UNUSED_PARAMETER")
package android.media.audiofx

import java.util.Locale

/** Sound effects become filters of the player whose sound session they name. */
object Effects {
    private val on = LinkedHashMap<Int, LinkedHashMap<AudioEffect, String>>()
    /** Set by the player: session and its filters, in order. */
    var listener: (Int, String) -> Unit = { _, _ -> }
    fun of(s: Int): String = synchronized(on) { on[s]?.values?.joinToString(",") ?: "" }
    internal fun set(e: AudioEffect, f: String?) { synchronized(on) { val m = on.getOrPut(e.session) { LinkedHashMap() }; if (f == null) m.remove(e) else m[e] = f; if (m.isEmpty()) on.remove(e.session) }; listener(e.session, of(e.session)) }
}
abstract class AudioEffect internal constructor(internal val session: Int) {
    internal abstract fun filter(): String?
    private var on = false; private var gone = false
    var enabled: Boolean get() = on; set(v) { on = v; changed() }
    fun setEnabled(v: Boolean): Int { enabled = v; return 0 }
    internal fun changed() { if (!gone) Effects.set(this, if (on) filter() else null) }
    fun hasControl() = !gone
    fun release() { Effects.set(this, null); gone = true }
}
private fun lin(db: Float) = String.format(Locale.ROOT, "%.5f", kotlin.math.exp(db / 20.0 * kotlin.math.ln(10.0)))
class LoudnessEnhancer(s: Int) : AudioEffect(s) { private var mb = 0; fun setTargetGain(g: Int) { mb = g; changed() }; val targetGain get() = mb.toFloat(); override fun filter() = if (mb == 0) null else "volume=${lin(mb / 100f)},alimiter=limit=0.95:level=false" }
class DynamicsProcessing(p: Int, s: Int, private val c: Config) : AudioEffect(s) {
    override fun filter(): String { val b = c.band; val l = c.limiter; val x = ArrayList<String>()
        if (b != null) x += "acompressor=threshold=${lin(b.threshold)}:ratio=${b.ratio}:attack=${b.attackTime}:release=${b.releaseTime}:knee=${b.kneeWidth.coerceIn(1f, 8f)}:makeup=${lin(b.postGain.coerceIn(0f, 36f))}"
        if (l != null) x += "alimiter=limit=${lin(l.threshold)}:attack=${l.attackTime}:release=${l.releaseTime}:level=false"
        return x.joinToString(",") }
    class Config internal constructor() { internal var band: MbcBand? = null; internal var limiter: Limiter? = null; fun setMbcBandByChannelIndex(c: Int, i: Int, b: MbcBand) { band = b }; fun setLimiterByChannelIndex(c: Int, l: Limiter) { limiter = l }
        class Builder(v: Int, ch: Int, a: Boolean, an: Int, b: Boolean, bn: Int, c: Boolean, cn: Int, d: Boolean) { fun build() = Config(); fun setPreferredFrameDuration(f: Float) = this } }
    class MbcBand(e: Boolean, f: Float, val attackTime: Float, val releaseTime: Float, val ratio: Float, val threshold: Float, val kneeWidth: Float, n: Float, x: Float, val preGain: Float, val postGain: Float)
    class Limiter(u: Boolean, e: Boolean, g: Int, val attackTime: Float, val releaseTime: Float, val ratio: Float, val threshold: Float, val postGain: Float)
    companion object { const val VARIANT_FAVOR_FREQUENCY_RESOLUTION = 0; const val VARIANT_FAVOR_TIME_RESOLUTION = 1 }
}

package androidx.media3.exoplayer

import kotlinx.cinterop.get
import kotlinx.cinterop.set
import platform.AVFAudio.*

/** Plays the dub beside the film, in step with its clock, and says how far the original voices have to go down. */
internal class VoicePlayer(private val lower: (Float) -> Unit) {
    private var engine: AVAudioEngine? = null; private var node: AVAudioPlayerNode? = null; private var pace: AVAudioUnitTimePitch? = null; private var format: AVAudioFormat? = null
    private var baseUs = 0L; private var nextUs = 0L; private var running = false; private var depth = 0f; private var checked = 0L; private var rate = 24_000

    fun step(v: VoiceOver, positionUs: Long, playing: Boolean, speed: Float, volume: Float) {
        if (!v.enabled) { if (engine != null) stop(); fade(0f); return }
        fade(if (v.holds(positionUs + EARLY_US)) 1f else 0f)
        if (!playing) { if (running) { node?.stop(); running = false }; return }
        if (engine == null && !open(v.rate)) return
        val n = node ?: return; n.volume = volume; pace?.rate = speed
        if (running) { val at = heardUs(speed); val t = android.os.SystemClock.elapsedRealtime(); if (at != null && kotlin.math.abs(at - positionUs) > 90_000 && t - checked > 700) { checked = t; n.stop(); running = false } }
        if (!running) { baseUs = positionUs + (AVAudioSession.sharedInstance().outputLatency * 1e6 * speed).toLong(); nextUs = baseUs; running = true; fill(v, n); n.play(); return }
        fill(v, n)
    }
    private fun fill(v: VoiceOver, n: AVAudioPlayerNode) { val f = format ?: return; val end = (heardUs(1f) ?: baseUs) + AHEAD_US
        while (nextUs < end) { val c = rate / 10; val s = v.read(nextUs, c); val b = AVAudioPCMBuffer(f, c.toUInt()); b.frameLength = c.toUInt(); val o = b.floatChannelData?.get(0) ?: return; for (i in 0 until c) o[i] = s[i]; n.scheduleBuffer(b, null); nextUs += 100_000 } }
    /** Where in the film the node is; it counts what it played, whatever the speed. */
    private fun heardUs(speed: Float): Long? { val n = node ?: return null; val t = n.lastRenderTime ?: return null; val p = n.playerTimeForNodeTime(t) ?: return null; return baseUs + (p.sampleTime * 1e6 / p.sampleRate).toLong() - (AVAudioSession.sharedInstance().outputLatency * 1e6 * speed).toLong() }
    private fun fade(to: Float) { if (to == depth) return; depth = if (to > depth) minOf(to, depth + 0.5f) else maxOf(to, depth - 0.2f); lower(depth) }
    private fun open(r: Int): Boolean { rate = r; val e = AVAudioEngine(); val n = AVAudioPlayerNode(); val t = AVAudioUnitTimePitch(); val f = AVAudioFormat(standardFormatWithSampleRate = r.toDouble(), channels = 1u)
        e.attachNode(n); e.attachNode(t); e.connect(n, t, f); e.connect(t, e.mainMixerNode, f); if (!e.startAndReturnError(null)) return false; engine = e; node = n; pace = t; format = f; return true }
    fun stop() { node?.stop(); engine?.stop(); engine = null; node = null; pace = null; running = false }
    private companion object { /** The player has this much sound in hand that can't be changed any more. */ const val EARLY_US = 250_000L; const val AHEAD_US = 500_000L }
}

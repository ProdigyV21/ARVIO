package androidx.media3.exoplayer

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.extractor.LineTap
import androidx.media3.extractor.SoundTap
import arvio.compat.host.Hosts
import arvio.compat.host.SoundReader
import arvio.compat.host.samplesOf
import arvio.compat.player.Plan
import kotlin.concurrent.Volatile

/**
 * Reads the sound (and the subtitle lines) of what plays, ahead of the player, for whoever asked for it: subtitles by
 * ear, the dub, the timing of subtitles. Reads nothing while nobody wants it.
 */
internal class Hearing(
    private val plan: Plan, private val source: String, private val live: Boolean, private val startUs: Long, private val format: Format, private val stream: Int,
    private val sound: List<SoundTap>, private val lines: () -> List<LineTap>, private val now: () -> ((ByteArray, Long) -> Unit)?, private val onRefused: () -> Unit,
) {
    @Volatile var positionUs = 0L
    @Volatile var loadedUs = 0L
    @Volatile private var closed = false
    @Volatile private var jump = true
    @Volatile private var reader: SoundReader? = null
    private val due = ArrayDeque<Pair<Long, ByteArray>>()

    fun start() = Thread { try { run() } catch (e: Throwable) { android.util.Log.w("Hearing", "stopped: $e") } finally { reader?.close(); reader = null } }.start()
    fun jumped(toUs: Long) { positionUs = toUs; loadedUs = toUs; jump = true }
    fun close() { closed = true; reader?.stop() }
    fun wanted(): Boolean = sound.any { it.wants(format) } || lines().isNotEmpty() || now() != null

    private fun run() {
        var readUs = 0L; var refused = 0; var told = emptyList<LineTap>()
        while (!closed) {
            val want = wanted()
            val r = reader ?: run {
                if (!want) { rest(200); return@run null }
                val x = Hosts.sound?.open(if (live) plan.copy else plan.url, plan.headers, plan.agent, stream, if (live) startUs else -1L)
                if (closed) { x?.close(); return@run null }
                if (x == null) { refused++; if (refused >= 3) { onRefused(); closed = true } else rest(1000L * refused) } else { reader = x; told = emptyList(); jump = true }
                x
            } ?: continue
            if (!want && !live) { rest(200); continue }
            // After a seek, or a while of nobody listening, it goes on from where the player is.
            if (!live && (jump || readUs < positionUs - 2_000_000L)) { jump = false; readUs = positionUs; due.clear(); if (positionUs > 1_000_000L || readUs > 0) r.seek(positionUs / 1000); sound.forEach { it.onJump() } }
            else if (live && jump) { jump = false; due.clear(); sound.forEach { it.onJump() } }
            if (!live && readUs > maxOf(loadedUs, positionUs + AHEAD_US)) { rest(100); continue }
            val p = r.read()
            if (p == null) { if (closed) break; r.failure?.let { android.util.Log.w("Hearing", it) }; if (live) { r.close(); reader = null; rest(1000) } else while (!closed && !jump) rest(200); continue }
            refused = 0
            val s = p.samplesOf(); readUs = p.positionUs + s.size * 1_000_000L / RATE
            if (s.isNotEmpty()) { for (t in sound) if (!closed && !jump && t.wants(format)) t.onSound(format, p.positionUs, s, s.size, RATE)
                if (now() != null) { due.addLast(p.positionUs to pcm(s)); while (due.size > 400) due.removeFirst() } }
            val l = lines()
            if (l.isNotEmpty()) { if (l.size != told.size) { told = l; for (k in r.tracks) for (t in l) t.onTrack(source, k.stream + 1, Format.Builder().setId((k.stream + 1).toString()).setLanguage(k.language).setLabel(k.title).setSampleMimeType(k.codec).setSelectionFlags(if (k.forced) C.SELECTION_FLAG_FORCED else 0).build()) }
                for (x in p.lines) for (t in l) t.onLine(source, x.stream + 1, x.startUs, x.endUs, x.text) }
            play()
        }
    }
    /** What has to arrive while it is heard waits until the player gets there. */
    private fun play() { val f = now(); if (f == null) { due.clear(); return }; while (due.isNotEmpty() && due.first().first <= positionUs) { val (t, b) = due.removeFirst(); if (t > positionUs - 3_000_000L) f(b, t / 1000) } }
    private fun rest(ms: Long) { var left = ms; while (left > 0 && !closed) { play(); Thread.sleep(minOf(left, 50L)); left -= 50 } }
    private fun pcm(s: FloatArray): ByteArray { val o = ByteArray(s.size * 2); for (i in s.indices) { val v = (s[i] * 32767f).toInt().coerceIn(-32768, 32767); o[i * 2] = v.toByte(); o[i * 2 + 1] = (v shr 8).toByte() }; return o }
    private companion object { const val RATE = 16_000; const val AHEAD_US = 40_000_000L }
}

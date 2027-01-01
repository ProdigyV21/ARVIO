@file:Suppress("UNUSED_PARAMETER")
package androidx.media3.extractor.mp4

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.container.Mp4Box
import androidx.media3.extractor.GaplessInfoHolder

class Track(val id: Int, val type: Int, val timescale: Long, val durationUs: Long, val format: Format)
class TrackSampleTable(val track: Track, val sizes: IntArray, val timestampsUs: LongArray, val durationUs: Long) { val sampleCount get() = sizes.size }

/** Reads what the film's index says of each track: which it is, and when each of its samples shows. Made for subtitle tracks. */
object BoxParser {
    private class At(val b: ByteArray, var i: Int) {
        fun u8() = b[i++].toInt() and 0xff
        fun i32() = (u8() shl 24) or (u8() shl 16) or (u8() shl 8) or u8()
        fun u32() = i32().toLong() and 0xffffffffL
        fun i64() = (i32().toLong() shl 32) or u32()
    }
    /** Past the header, with the version in hand. */
    private fun open(l: Mp4Box.LeafBox): Pair<At, Int> { val a = At(l.data.data, 0); val n = a.u32(); a.i = if (n == 1L) 16 else 8; val v = a.u8(); a.i += 3; return a to v }

    fun parseTraks(moov: Mp4Box.ContainerBox, gapless: GaplessInfoHolder, duration: Long, drm: Any?, ignoreEdits: Boolean, quickTime: Boolean, change: com.google.common.base.Function<Track?, Track?>, omitTable: Boolean): List<TrackSampleTable> {
        val movieScale = moov.leaf(Mp4Box.TYPE_mvhd)?.let { val (a, v) = open(it); a.i += if (v == 1) 16 else 8; a.u32() } ?: 1000L
        return moov.containerChildren.filter { it.type == Mp4Box.TYPE_trak }.mapNotNull { trak(it, movieScale, ignoreEdits, change) }
    }
    private fun trak(t: Mp4Box.ContainerBox, movieScale: Long, ignoreEdits: Boolean, change: com.google.common.base.Function<Track?, Track?>): TrackSampleTable? {
        val mdia = t.box(Mp4Box.TYPE_mdia) ?: return null; val stbl = mdia.box(Mp4Box.TYPE_minf)?.box(Mp4Box.TYPE_stbl) ?: return null
        val (h, hv) = open(t.leaf(Mp4Box.TYPE_tkhd) ?: return null)
        h.i += if (hv == 1) 16 else 8
        val id = h.i32()
        val (m, mv) = open(mdia.leaf(Mp4Box.TYPE_mdhd) ?: return null)
        m.i += if (mv == 1) 16 else 8
        val scale = m.u32(); val length = if (mv == 1) m.i64() else m.u32()
        if (scale <= 0) return null
        val l = m.u8() shl 8 or m.u8()
        val lang = "" + (((l shr 10) and 31) + 0x60).toChar() + (((l shr 5) and 31) + 0x60).toChar() + ((l and 31) + 0x60).toChar()
        val (d, _) = open(stbl.leaf(Mp4Box.TYPE_stsd) ?: return null)
        if (d.i32() < 1) return null
        d.i += 4
        val mime = when (d.i32()) { 0x74783367, 0x74657874 -> MimeTypes.APPLICATION_TX3G; 0x77767474 -> MimeTypes.APPLICATION_MP4VTT; 0x73747070 -> MimeTypes.APPLICATION_TTML; 0x63363038 -> MimeTypes.APPLICATION_MP4CEA608; else -> null }
        val durationUs = us(length, scale)
        val f = Format.Builder().setId("$id").setSampleMimeType(mime).setLanguage(lang.takeIf { it.all { c -> c in 'a'..'z' } }).setSelectionFlags(0).build()
        val track = change.apply(Track(id, if (mime != null) C.TRACK_TYPE_TEXT else C.TRACK_TYPE_UNKNOWN, scale, durationUs, f)) ?: return null

        val sizes = sizes(stbl) ?: return null
        val times = LongArray(sizes.size)
        open(stbl.leaf(Mp4Box.TYPE_stts) ?: return null).first.let { a -> var k = 0; var at = 0L; repeat(a.i32()) { val n = a.i32(); val step = a.u32(); for (x in 0 until n) { if (k >= times.size) break; times[k++] = at; at += step } } }
        stbl.leaf(Mp4Box.TYPE_ctts)?.let { open(it).first.let { a -> var k = 0; repeat(a.i32()) { val n = a.i32(); val o = a.i32(); for (x in 0 until n) { if (k >= times.size) break; times[k++] += o } } } }
        // An edit list tells from where in the track it is shown, and how long it waits before that.
        var wait = 0L; var from = 0L
        if (!ignoreEdits) t.box(Mp4Box.TYPE_edts)?.leaf(Mp4Box.TYPE_elst)?.let { val (a, v) = open(it); val n = a.i32()
            for (x in 0 until n) { val len = if (v == 1) a.i64() else a.u32(); val at = if (v == 1) a.i64() else a.i32().toLong(); a.i += 4; if (at < 0) wait += us(len, movieScale) else { from = at; break } } }
        val shown = LongArray(times.size) { wait + us(times[it] - from, scale) }
        return TrackSampleTable(track, sizes, shown, durationUs)
    }
    private fun sizes(stbl: Mp4Box.ContainerBox): IntArray? {
        stbl.leaf(Mp4Box.TYPE_stsz)?.let { val a = open(it).first; val one = a.i32(); val n = a.i32(); if (n < 0 || one == 0 && n > (a.b.size - a.i) / 4) return null; return IntArray(n) { if (one != 0) one else a.i32() } }
        val a = open(stbl.leaf(Mp4Box.TYPE_stz2) ?: return null).first; a.i += 3; val bits = a.u8(); val n = a.i32(); val s = a.i
        return IntArray(n) { when (bits) { 4 -> { val x = a.b[s + it / 2].toInt() and 0xff; if (it % 2 == 0) x shr 4 else x and 15 }; 8 -> a.u8(); else -> a.u8() shl 8 or a.u8() } }
    }
    private fun us(t: Long, scale: Long) = t / scale * 1_000_000 + t % scale * 1_000_000 / scale
}

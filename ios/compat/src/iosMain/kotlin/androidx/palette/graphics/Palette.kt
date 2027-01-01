@file:Suppress("unused")
/*
 * Port of androidx.palette (Copyright 2014 The Android Open Source Project, Apache License 2.0): same quantizer, targets and
 * scores, so that a picture gives the same colours as on Android.
 */
package androidx.palette.graphics

import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import kotlin.math.abs

class Palette internal constructor(val swatches: List<Swatch>, targets: List<Target>) {
    class Swatch(val rgb: Int, val population: Int) { val hsl: FloatArray by lazy { FloatArray(3).also { ColorUtils.colorToHSL(rgb, it) } } }
    fun interface Filter { fun isAllowed(rgb: Int, hsl: FloatArray): Boolean }
    private val used = HashSet<Int>(); private val chosen = HashMap<Target, Swatch?>()
    val dominantSwatch: Swatch? = swatches.maxByOrNull { it.population }
    init { for (t in targets) chosen[t] = pick(t) }
    fun getSwatchForTarget(t: Target) = chosen[t]
    val vibrantSwatch get() = chosen[Target.VIBRANT]; val lightVibrantSwatch get() = chosen[Target.LIGHT_VIBRANT]; val darkVibrantSwatch get() = chosen[Target.DARK_VIBRANT]; val mutedSwatch get() = chosen[Target.MUTED]; val lightMutedSwatch get() = chosen[Target.LIGHT_MUTED]; val darkMutedSwatch get() = chosen[Target.DARK_MUTED]
    fun getDominantColor(d: Int) = dominantSwatch?.rgb ?: d; fun getVibrantColor(d: Int) = vibrantSwatch?.rgb ?: d; fun getMutedColor(d: Int) = mutedSwatch?.rgb ?: d; fun getDarkVibrantColor(d: Int) = darkVibrantSwatch?.rgb ?: d; fun getDarkMutedColor(d: Int) = darkMutedSwatch?.rgb ?: d
    private fun pick(t: Target): Swatch? { var best: Swatch? = null; var score = 0f
        for (s in swatches) { val h = s.hsl; if (h[1] < t.s0 || h[1] > t.s2 || h[2] < t.l0 || h[2] > t.l2 || s.rgb in used) continue
            val n = .24f * (1f - abs(h[1] - t.s1)) + .52f * (1f - abs(h[2] - t.l1)) + .24f * s.population / (dominantSwatch?.population ?: 1); if (best == null || n > score) { best = s; score = n } }
        best?.let { used.add(it.rgb) }; return best }
    class Builder(private val b: Bitmap) {
        private var max = 16; private var area = 112 * 112; private val filters = arrayListOf<Filter>(Default); private val targets = arrayListOf(Target.LIGHT_VIBRANT, Target.VIBRANT, Target.DARK_VIBRANT, Target.LIGHT_MUTED, Target.MUTED, Target.DARK_MUTED)
        fun maximumColorCount(n: Int) = apply { max = n }; fun clearFilters() = apply { filters.clear() }; fun addFilter(f: Filter?) = apply { if (f != null) filters.add(f) }; fun resizeBitmapArea(a: Int) = apply { area = a }; fun clearTargets() = apply { targets.clear() }; fun addTarget(t: Target) = apply { if (t !in targets) targets.add(t) }
        fun generate(): Palette { val a = b.width * b.height; val s = if (area > 0 && a > area) kotlin.math.sqrt(area / a.toDouble()) else -1.0; val x = if (s <= 0) b else Bitmap.createScaledBitmap(b, kotlin.math.ceil(b.width * s).toInt(), kotlin.math.ceil(b.height * s).toInt(), false)
            val p = IntArray(x.width * x.height); x.getPixels(p, 0, x.width, 0, 0, x.width, x.height); return Palette(Quantizer(p, max, filters).out, targets) }
    }
    private object Default : Filter { override fun isAllowed(rgb: Int, hsl: FloatArray) = hsl[2] < 0.95f && hsl[2] > 0.05f && !(hsl[0] in 10f..37f && hsl[1] <= 0.82f) }
    companion object { fun from(b: Bitmap) = Builder(b) }
}
class Target private constructor(internal val s0: Float, internal val s1: Float, internal val s2: Float, internal val l0: Float, internal val l1: Float, internal val l2: Float) { companion object { val LIGHT_VIBRANT = Target(.35f, 1f, 1f, .55f, .74f, 1f); val VIBRANT = Target(.35f, 1f, 1f, .3f, .5f, .7f); val DARK_VIBRANT = Target(.35f, 1f, 1f, 0f, .26f, .45f); val LIGHT_MUTED = Target(0f, .3f, .4f, .55f, .74f, 1f); val MUTED = Target(0f, .3f, .4f, .3f, .5f, .7f); val DARK_MUTED = Target(0f, .3f, .4f, 0f, .26f, .45f) } }

private class Quantizer(px: IntArray, max: Int, private val filters: List<Palette.Filter>) {
    private val hist = IntArray(1 shl 15); private val colors: IntArray; val out: List<Palette.Swatch>; private val hsl = FloatArray(3)
    private fun r(c: Int) = c shr 10 and 31; private fun g(c: Int) = c shr 5 and 31; private fun b(c: Int) = c and 31
    private fun up(v: Int) = (v shl 3) and 255; private fun rgb(r: Int, g: Int, b: Int) = Color.rgb(up(r), up(g), up(b)); private fun rgb(c: Int) = rgb(r(c), g(c), b(c))
    private fun skip(c: Int): Boolean { if (filters.isEmpty()) return false; ColorUtils.colorToHSL(c, hsl); return filters.any { !it.isAllowed(c, hsl) } }
    init {
        for (c in px) hist[((c shr 19 and 31) shl 10) or ((c shr 11 and 31) shl 5) or (c shr 3 and 31)]++
        for (c in hist.indices) if (hist[c] > 0 && skip(rgb(c))) hist[c] = 0
        colors = hist.indices.filter { hist[it] > 0 }.toIntArray()
        out = if (colors.size <= max) colors.map { Palette.Swatch(rgb(it), hist[it]) } else cut(max)
    }
    private fun cut(max: Int): List<Palette.Swatch> {
        val q = java.util.PriorityQueue<Box>(max) { a, b -> b.volume - a.volume }; q.offer(Box(0, colors.size - 1))
        while (q.size < max) { val x = q.poll(); if (x != null && x.canSplit) { q.offer(x.split()); q.offer(x) } else { if (x != null) q.offer(x); break } }
        return q.toList().map { it.average() }.filter { !skip(it.rgb) }
    }
    private inner class Box(private val lo: Int, private var hi: Int) {
        private var n = 0; private var r0 = 0; private var r1 = 0; private var g0 = 0; private var g1 = 0; private var b0 = 0; private var b1 = 0
        init { fit() }
        val volume get() = (r1 - r0 + 1) * (g1 - g0 + 1) * (b1 - b0 + 1); val canSplit get() = hi > lo
        private fun fit() { r0 = 99; g0 = 99; b0 = 99; r1 = -1; g1 = -1; b1 = -1; n = 0; for (i in lo..hi) { val c = colors[i]; n += hist[c]; r0 = minOf(r0, r(c)); r1 = maxOf(r1, r(c)); g0 = minOf(g0, g(c)); g1 = maxOf(g1, g(c)); b0 = minOf(b0, b(c)); b1 = maxOf(b1, b(c)) } }
        fun split(): Box { val p = point(); val o = Box(p + 1, hi); hi = p; fit(); return o }
        private fun point(): Int { val rl = r1 - r0; val gl = g1 - g0; val bl = b1 - b0; val key: (Int) -> Int = if (rl >= gl && rl >= bl) { c -> c } else if (gl >= rl && gl >= bl) { c -> (g(c) shl 10) or (r(c) shl 5) or b(c) } else { c -> (b(c) shl 10) or (g(c) shl 5) or r(c) }
            val s = colors.copyOfRange(lo, hi + 1).sortedBy(key); for (i in s.indices) colors[lo + i] = s[i]
            val mid = n / 2; var c = 0; for (i in lo..hi) { c += hist[colors[i]]; if (c >= mid) return minOf(hi - 1, i) }; return lo }
        fun average(): Palette.Swatch { var r = 0; var g = 0; var b = 0; var t = 0; for (i in lo..hi) { val c = colors[i]; val p = hist[c]; t += p; r += p * r(c); g += p * g(c); b += p * b(c) }; fun m(v: Int) = (v / t.toFloat() + .5f).toInt()
            return Palette.Swatch(rgb(m(r), m(g), m(b)), t) }
    }
}

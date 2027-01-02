@file:Suppress("unused")
package android.graphics

import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Bitmap as SkBitmap
import org.jetbrains.skia.Canvas as SkCanvas
import org.jetbrains.skia.Image as SkImage
import org.jetbrains.skia.Paint as SkPaint
import org.jetbrains.skia.Rect as SkRect

object Color {
    const val BLACK = -0x1000000; const val WHITE = -1; const val TRANSPARENT = 0; const val GRAY = -0x777778; const val DKGRAY = -0xbbbbbc; const val LTGRAY = -0x333334; const val RED = -0x10000; const val GREEN = -0xff0100; const val BLUE = -0xffff01; const val YELLOW = -0x100; const val CYAN = -0xff0001; const val MAGENTA = -0xff01
    fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b; fun argb(a: Float, r: Float, g: Float, b: Float) = argb((a * 255 + .5f).toInt(), (r * 255 + .5f).toInt(), (g * 255 + .5f).toInt(), (b * 255 + .5f).toInt()); fun rgb(r: Int, g: Int, b: Int) = argb(255, r, g, b); fun alpha(c: Int) = c ushr 24; fun red(c: Int) = c shr 16 and 255; fun green(c: Int) = c shr 8 and 255; fun blue(c: Int) = c and 255
    fun luminance(c: Int): Float { fun l(v: Int): Double { val x = v / 255.0; return if (x <= 0.03928) x / 12.92 else kotlin.math.exp(2.4 * kotlin.math.ln((x + 0.055) / 1.055)) }; return (0.2126 * l(red(c)) + 0.7152 * l(green(c)) + 0.0722 * l(blue(c))).toFloat() }
    private val names = mapOf("black" to BLACK, "white" to WHITE, "red" to RED, "green" to GREEN, "blue" to BLUE, "yellow" to YELLOW, "cyan" to CYAN, "magenta" to MAGENTA, "gray" to GRAY, "grey" to GRAY, "lightgray" to LTGRAY, "darkgray" to DKGRAY, "transparent" to 0)
    fun parseColor(s: String): Int { if (!s.startsWith("#")) return names[s.lowercase()] ?: throw IllegalArgumentException("Unknown color"); val v = s.substring(1).toLongOrNull(16) ?: throw IllegalArgumentException("Unknown color"); return when (s.length) { 7 -> (v or 0xff000000L).toInt(); 9 -> v.toInt(); 4 -> { val r = (v shr 8 and 15).toInt(); val g = (v shr 4 and 15).toInt(); val b = (v and 15).toInt(); rgb(r * 17, g * 17, b * 17) }; else -> throw IllegalArgumentException("Unknown color") } }
    fun colorToHSV(c: Int, o: FloatArray) { val r = red(c) / 255f; val g = green(c) / 255f; val b = blue(c) / 255f; val x = maxOf(r, g, b); val n = minOf(r, g, b); val d = x - n; var h = if (d == 0f) 0f else if (x == r) ((g - b) / d) % 6 else if (x == g) (b - r) / d + 2 else (r - g) / d + 4; h *= 60; if (h < 0) h += 360; o[0] = h; o[1] = if (x == 0f) 0f else d / x; o[2] = x }
    fun HSVToColor(h: FloatArray) = HSVToColor(255, h); fun HSVToColor(a: Int, h: FloatArray): Int { val c = h[2] * h[1]; val x = c * (1 - kotlin.math.abs((h[0] / 60) % 2 - 1)); val m = h[2] - c; val (r, g, b) = when ((h[0] / 60).toInt() % 6) { 0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x); 3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x) }; return argb(a, ((r + m) * 255 + .5f).toInt(), ((g + m) * 255 + .5f).toInt(), ((b + m) * 255 + .5f).toInt()) }
}
class Point(var x: Int = 0, var y: Int = 0)
class PointF(var x: Float = 0f, var y: Float = 0f)
class Rect(var left: Int = 0, var top: Int = 0, var right: Int = 0, var bottom: Int = 0) { constructor(r: Rect) : this(r.left, r.top, r.right, r.bottom); fun set(l: Int, t: Int, r: Int, b: Int) { left = l; top = t; right = r; bottom = b }; fun set(r: Rect) = set(r.left, r.top, r.right, r.bottom); fun width() = right - left; fun height() = bottom - top; fun isEmpty() = left >= right || top >= bottom; val isEmpty get() = isEmpty(); fun centerX() = (left + right) / 2; fun centerY() = (top + bottom) / 2; fun exactCenterX() = (left + right) / 2f; fun exactCenterY() = (top + bottom) / 2f; fun contains(x: Int, y: Int) = x in left until right && y in top until bottom; fun flattenToString() = "$left $top $right $bottom"; override fun equals(other: Any?) = other is Rect && other.left == left && other.top == top && other.right == right && other.bottom == bottom; override fun hashCode() = ((left * 31 + top) * 31 + right) * 31 + bottom; override fun toString() = "Rect($left, $top - $right, $bottom)" }
class RectF(var left: Float = 0f, var top: Float = 0f, var right: Float = 0f, var bottom: Float = 0f) { constructor(r: Rect) : this(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat()); fun set(l: Float, t: Float, r: Float, b: Float) { left = l; top = t; right = r; bottom = b }; fun width() = right - left; fun height() = bottom - top; fun centerX() = (left + right) / 2; fun centerY() = (top + bottom) / 2; internal val sk get() = SkRect.makeLTRB(left, top, right, bottom) }
class Matrix { internal var m = org.jetbrains.skia.Matrix33.IDENTITY; private fun then(x: org.jetbrains.skia.Matrix33) { m = x.makeConcat(m) }; fun reset() { m = org.jetbrains.skia.Matrix33.IDENTITY }; fun setScale(x: Float, y: Float) { m = org.jetbrains.skia.Matrix33.makeScale(x, y) }; fun postScale(x: Float, y: Float): Boolean { then(org.jetbrains.skia.Matrix33.makeScale(x, y)); return true }; fun postRotate(d: Float): Boolean { then(org.jetbrains.skia.Matrix33.makeRotate(d)); return true }; fun setRotate(d: Float) { m = org.jetbrains.skia.Matrix33.makeRotate(d) }; fun postTranslate(x: Float, y: Float): Boolean { then(org.jetbrains.skia.Matrix33.makeTranslate(x, y)); return true }; fun setTranslate(x: Float, y: Float) { m = org.jetbrains.skia.Matrix33.makeTranslate(x, y) }; fun preScale(x: Float, y: Float): Boolean { m = m.makeConcat(org.jetbrains.skia.Matrix33.makeScale(x, y)); return true } }

class Bitmap private constructor(val sk: SkBitmap, val config: Config, private val mutable: Boolean) {
    enum class Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888, RGBA_F16, HARDWARE }
    enum class CompressFormat(internal val f: org.jetbrains.skia.EncodedImageFormat) { JPEG(org.jetbrains.skia.EncodedImageFormat.JPEG), PNG(org.jetbrains.skia.EncodedImageFormat.PNG), WEBP(org.jetbrains.skia.EncodedImageFormat.WEBP), WEBP_LOSSY(org.jetbrains.skia.EncodedImageFormat.WEBP), WEBP_LOSSLESS(org.jetbrains.skia.EncodedImageFormat.WEBP) }
    private var gone = false; private var w = sk.width; private var h = sk.height
    val width get() = w; val height get() = h; val isRecycled get() = gone; val isMutable get() = mutable; val byteCount get() = w * h * 4; val allocationByteCount get() = byteCount; val rowBytes get() = w * 4; val generationId get() = sk.generationId; var density = 0; fun hasAlpha() = !sk.isOpaque; fun setHasAlpha(b: Boolean) {}; fun prepareToDraw() {}
    fun recycle() { gone = true }
    fun getPixel(x: Int, y: Int): Int = sk.getColor(x, y)
    fun setPixel(x: Int, y: Int, c: Int) { sk.erase(c, org.jetbrains.skia.IRect.makeXYWH(x, y, 1, 1)) }
    fun getPixels(o: IntArray, off: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) { val b = sk.readPixels(info(w, h, ColorAlphaType.UNPREMUL), w * 4, x, y) ?: return; for (j in 0 until h) for (i in 0 until w) { val p = (j * w + i) * 4; o[off + j * stride + i] = (b[p].toInt() and 255) or (b[p + 1].toInt() and 255 shl 8) or (b[p + 2].toInt() and 255 shl 16) or (b[p + 3].toInt() and 255 shl 24) } }
    fun setPixels(o: IntArray, off: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) { val b = bytes(o, off, stride, w, h); if (x == 0 && y == 0 && w == this.w && h == this.h) sk.installPixels(info(w, h, ColorAlphaType.UNPREMUL), b, w * 4) else SkCanvas(sk).drawImage(SkImage.makeRaster(info(w, h, ColorAlphaType.UNPREMUL), b, w * 4), x.toFloat(), y.toFloat()) }
    fun eraseColor(c: Int) { sk.erase(c) }
    fun copy(c: Config, m: Boolean): Bitmap = createBitmap(w, h, c).also { b -> SkCanvas(b.sk).drawImage(SkImage.makeFromBitmap(sk), 0f, 0f) }
    fun compress(f: CompressFormat, q: Int, o: java.io.OutputStream): Boolean { val d = SkImage.makeFromBitmap(sk).encodeToData(f.f, if (f == CompressFormat.WEBP_LOSSLESS) 100 else q) ?: return false; o.write(d.bytes); return true }
    fun sameAs(o: Bitmap?) = o != null && o.w == w && o.h == h && o.sk.readPixels().contentEquals(sk.readPixels())
    companion object {
        /** Red, green, blue and alpha of every dot, one byte each. */
        fun fromRgba(b: ByteArray, w: Int, h: Int): Bitmap { val s = SkBitmap(); val i = org.jetbrains.skia.ImageInfo(w, h, org.jetbrains.skia.ColorType.RGBA_8888, org.jetbrains.skia.ColorAlphaType.UNPREMUL); s.allocPixels(i); s.installPixels(i, b, w * 4); return Bitmap(s, Config.ARGB_8888, true) }
        internal fun info(w: Int, h: Int, a: ColorAlphaType = ColorAlphaType.PREMUL) = ImageInfo(w, h, ColorType.BGRA_8888, a, org.jetbrains.skia.ColorSpace.sRGB)
        private fun bytes(o: IntArray, off: Int, stride: Int, w: Int, h: Int): ByteArray { val b = ByteArray(w * h * 4); for (j in 0 until h) for (i in 0 until w) { val c = o[off + j * stride + i]; val p = (j * w + i) * 4; b[p] = c.toByte(); b[p + 1] = (c shr 8).toByte(); b[p + 2] = (c shr 16).toByte(); b[p + 3] = (c shr 24).toByte() }; return b }
        fun createBitmap(w: Int, h: Int, c: Config): Bitmap { require(w > 0 && h > 0) { "width and height must be > 0" }; val s = SkBitmap(); s.allocPixels(info(w, h)); s.erase(0); return Bitmap(s, c, true) }
        fun createBitmap(w: Int, h: Int, c: Config, alpha: Boolean) = createBitmap(w, h, c)
        fun createBitmap(p: IntArray, w: Int, h: Int, c: Config): Bitmap = createBitmap(w, h, c).also { it.setPixels(p, 0, w, 0, 0, w, h) }
        fun createBitmap(b: Bitmap): Bitmap = b.copy(b.config, true)
        fun createBitmap(b: Bitmap, x: Int, y: Int, w: Int, h: Int): Bitmap = createBitmap(w, h, b.config).also { SkCanvas(it.sk).drawImage(SkImage.makeFromBitmap(b.sk), -x.toFloat(), -y.toFloat()) }
        fun createBitmap(b: Bitmap, x: Int, y: Int, w: Int, h: Int, m: Matrix?, f: Boolean): Bitmap { if (m == null) return createBitmap(b, x, y, w, h); val a = m.m.mat; var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var bo = -Float.MAX_VALUE; for ((px, py) in listOf(0f to 0f, w.toFloat() to 0f, 0f to h.toFloat(), w.toFloat() to h.toFloat())) { val qx = a[0] * px + a[1] * py + a[2]; val qy = a[3] * px + a[4] * py + a[5]; l = minOf(l, qx); r = maxOf(r, qx); t = minOf(t, qy); bo = maxOf(bo, qy) }; val o = createBitmap(maxOf(1, kotlin.math.round(r - l).toInt()), maxOf(1, kotlin.math.round(bo - t).toInt()), b.config); val c = SkCanvas(o.sk); c.translate(-l, -t); c.concat(m.m); draw(c, createBitmap(b, x, y, w, h), SkRect.makeWH(w.toFloat(), h.toFloat()), f); return o }
        fun createScaledBitmap(b: Bitmap, w: Int, h: Int, f: Boolean): Bitmap = if (b.width == w && b.height == h) b else createBitmap(w, h, b.config).also { draw(SkCanvas(it.sk), b, SkRect.makeWH(w.toFloat(), h.toFloat()), f) }
        internal fun draw(c: SkCanvas, b: Bitmap, d: SkRect, smooth: Boolean, p: SkPaint? = null, src: SkRect? = null) = c.drawImageRect(SkImage.makeFromBitmap(b.sk), src ?: SkRect.makeWH(b.width.toFloat(), b.height.toFloat()), d, if (smooth) org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.LINEAR) else org.jetbrains.skia.SamplingMode.DEFAULT, p, true)
        fun of(s: SkBitmap) = Bitmap(s, Config.ARGB_8888, false)
        fun of(i: SkImage, w: Int = i.width, h: Int = i.height, c: Config = Config.ARGB_8888): Bitmap = createBitmap(w, h, c).also { o -> SkCanvas(o.sk).drawImageRect(i, SkRect.makeWH(i.width.toFloat(), i.height.toFloat()), SkRect.makeWH(w.toFloat(), h.toFloat()), org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.LINEAR), null, true) }
    }
}
object BitmapFactory {
    class Options { var inJustDecodeBounds = false; var inSampleSize = 1; var outWidth = -1; var outHeight = -1; var outMimeType: String? = null; var inPreferredConfig: Bitmap.Config? = Bitmap.Config.ARGB_8888; var inMutable = false; var inScaled = true; var inBitmap: Bitmap? = null; var inDensity = 0; var inTargetDensity = 0; var inPremultiplied = true }
    fun decodeByteArray(b: ByteArray, o: Int, n: Int, op: Options? = null): Bitmap? = try {
        val d = if (o == 0 && n == b.size) b else b.copyOfRange(o, o + n)
        if (op?.inJustDecodeBounds == true) { val c = org.jetbrains.skia.Codec.makeFromData(org.jetbrains.skia.Data.makeFromBytes(d)); op.outWidth = c.width; op.outHeight = c.height; op.outMimeType = "image/" + c.encodedImageFormat.name.lowercase(); null }
        else { val i = SkImage.makeFromEncoded(d); val s = maxOf(1, op?.inSampleSize ?: 1); op?.outWidth = i.width / s; op?.outHeight = i.height / s; Bitmap.of(i, maxOf(1, i.width / s), maxOf(1, i.height / s), op?.inPreferredConfig ?: Bitmap.Config.ARGB_8888) }
    } catch (e: Exception) { op?.outWidth = -1; op?.outHeight = -1; null }
    fun decodeStream(s: java.io.InputStream?, r: Rect? = null, o: Options? = null): Bitmap? = s?.readBytes()?.let { decodeByteArray(it, 0, it.size, o) }
    fun decodeFile(p: String, o: Options? = null): Bitmap? = try { java.io.File(p).readBytes().let { decodeByteArray(it, 0, it.size, o) } } catch (_: java.io.IOException) { null }
    fun decodeResource(r: android.content.res.Resources, id: Int, o: Options? = null): Bitmap? = decodeStream(r.openRawResource(id), null, o)
}
class BitmapRegionDecoder private constructor(private val i: SkImage) { val width get() = i.width; val height get() = i.height; var isRecycled = false; private set; fun recycle() { isRecycled = true }
    fun decodeRegion(r: Rect, o: BitmapFactory.Options?): Bitmap { val s = maxOf(1, o?.inSampleSize ?: 1); val w = maxOf(1, r.width() / s); val h = maxOf(1, r.height() / s); return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { SkCanvas(it.sk).drawImageRect(i, SkRect.makeLTRB(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat()), SkRect.makeWH(w.toFloat(), h.toFloat()), org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.NONE), null, true) } }
    companion object { fun newInstance(b: ByteArray, o: Int, n: Int, s: Boolean = false) = BitmapRegionDecoder(SkImage.makeFromEncoded(b.copyOfRange(o, o + n))); fun newInstance(b: ByteArray, o: Int, n: Int) = newInstance(b, o, n, false); fun newInstance(p: String, s: Boolean = false) = java.io.File(p).readBytes().let { newInstance(it, 0, it.size) }; fun newInstance(i: java.io.InputStream, s: Boolean = false) = i.readBytes().let { newInstance(it, 0, it.size) } } }
open class Shader(internal val sk: org.jetbrains.skia.Shader) { enum class TileMode { CLAMP, REPEAT, MIRROR } }
class LinearGradient(x0: Float, y0: Float, x1: Float, y1: Float, c: IntArray, p: FloatArray?, t: TileMode) : Shader(org.jetbrains.skia.Shader.makeLinearGradient(x0, y0, x1, y1, c, p)) { constructor(x0: Float, y0: Float, x1: Float, y1: Float, a: Int, b: Int, t: TileMode) : this(x0, y0, x1, y1, intArrayOf(a, b), null, t) }
open class Typeface internal constructor(internal val sk: org.jetbrains.skia.Typeface?, val style: Int = 0, internal val family: String? = null) {
    val isBold get() = style and 1 != 0; val isItalic get() = style and 2 != 0; val weight get() = if (isBold) 700 else 400
    companion object { const val NORMAL = 0; const val BOLD = 1; const val ITALIC = 2; const val BOLD_ITALIC = 3; val DEFAULT = Typeface(null); val DEFAULT_BOLD = Typeface(null, 1); val SANS_SERIF = DEFAULT; val SERIF = Typeface(null, 0, "serif"); val MONOSPACE = Typeface(null, 0, "monospace")
        fun create(f: String?, s: Int) = Typeface(null, s, f); fun create(f: Typeface?, s: Int) = Typeface(f?.sk, s, f?.family); fun create(f: Typeface?, w: Int, i: Boolean) = Typeface(f?.sk, (if (w >= 600) 1 else 0) or (if (i) 2 else 0), f?.family); fun createFromFile(f: java.io.File) = Typeface(org.jetbrains.skia.FontMgr.default.makeFromData(org.jetbrains.skia.Data.makeFromBytes(f.readBytes()))); fun createFromFile(p: String) = createFromFile(java.io.File(p)) }
    internal fun font(size: Float): org.jetbrains.skia.Font { val f = sk ?: org.jetbrains.skia.FontMgr.default.matchFamilyStyle(if (family == "serif") "Times New Roman" else if (family == "monospace") "Menlo" else "Helvetica Neue", if (isBold && isItalic) org.jetbrains.skia.FontStyle.BOLD_ITALIC else if (isBold) org.jetbrains.skia.FontStyle.BOLD else if (isItalic) org.jetbrains.skia.FontStyle.ITALIC else org.jetbrains.skia.FontStyle.NORMAL); return org.jetbrains.skia.Font(f, size) }
}
/** The same letters for Compose. */
internal fun composeFont(t: Typeface): androidx.compose.ui.text.font.FontFamily? = t.sk?.let { androidx.compose.ui.text.font.FontFamily(androidx.compose.ui.text.platform.Typeface(it)) } ?: when (t.family) { "serif" -> androidx.compose.ui.text.font.FontFamily.Serif; "monospace", "sans-serif-monospace" -> androidx.compose.ui.text.font.FontFamily.Monospace; "cursive" -> androidx.compose.ui.text.font.FontFamily.Cursive; else -> null }
open class Paint(f: Int = 0) {
    enum class Style { FILL, STROKE, FILL_AND_STROKE }; enum class Align { LEFT, CENTER, RIGHT }; enum class Cap { BUTT, ROUND, SQUARE }; enum class Join { MITER, ROUND, BEVEL }
    internal val sk = SkPaint().also { it.isAntiAlias = f and 1 != 0 }
    var color: Int
        get() = sk.color
        set(v) { sk.color = v }
    var alpha: Int
        get() = sk.alpha
        set(v) { sk.alpha = v }
    var isAntiAlias: Boolean
        get() = sk.isAntiAlias
        set(v) { sk.isAntiAlias = v }
    var strokeWidth: Float
        get() = sk.strokeWidth
        set(v) { sk.strokeWidth = v }
    var style = Style.FILL
        set(v) { field = v; sk.mode = if (v == Style.FILL) org.jetbrains.skia.PaintMode.FILL else if (v == Style.STROKE) org.jetbrains.skia.PaintMode.STROKE else org.jetbrains.skia.PaintMode.STROKE_AND_FILL }
    var strokeCap = Cap.BUTT
        set(v) { field = v; sk.strokeCap = org.jetbrains.skia.PaintStrokeCap.valueOf(v.name) }
    var strokeJoin = Join.MITER
        set(v) { field = v; sk.strokeJoin = org.jetbrains.skia.PaintStrokeJoin.valueOf(v.name) }
    var shader: Shader? = null
        set(v) { field = v; sk.shader = v?.sk }
    var textSize = 12f; var typeface: Typeface? = null; var textAlign = Align.LEFT; var isFilterBitmap = f and 2 != 0; var isDither = false; var letterSpacing = 0f; var xfermode: Any? = null; var isFakeBoldText = false; var isSubpixelText = false
    internal fun font() = (typeface ?: Typeface.DEFAULT).font(textSize)
    fun measureText(s: String) = font().measureTextWidth(s, sk); fun getTextBounds(s: String, a: Int, b: Int, r: Rect) { val x = font().measureText(s.substring(a, b), sk); r.set(kotlin.math.floor(x.left).toInt(), kotlin.math.floor(x.top).toInt(), kotlin.math.ceil(x.right).toInt(), kotlin.math.ceil(x.bottom).toInt()) }
    class FontMetrics { var top = 0f; var ascent = 0f; var descent = 0f; var bottom = 0f; var leading = 0f }; val fontMetrics: FontMetrics get() = font().metrics.let { m -> FontMetrics().also { it.top = m.top; it.ascent = m.ascent; it.descent = m.descent; it.bottom = m.bottom; it.leading = m.leading } }; fun ascent() = font().metrics.ascent; fun descent() = font().metrics.descent
    fun setShadowLayer(r: Float, x: Float, y: Float, c: Int) {}
    companion object { const val ANTI_ALIAS_FLAG = 1; const val FILTER_BITMAP_FLAG = 2; const val DITHER_FLAG = 4 }
}
class Path { enum class Direction(internal val d: org.jetbrains.skia.PathDirection) { CW(org.jetbrains.skia.PathDirection.CLOCKWISE), CCW(org.jetbrains.skia.PathDirection.COUNTER_CLOCKWISE) }
    private var b = org.jetbrains.skia.PathBuilder(); internal val sk: org.jetbrains.skia.Path get() = b.snapshot()
    fun moveTo(x: Float, y: Float) { b.moveTo(x, y) }; fun lineTo(x: Float, y: Float) { b.lineTo(x, y) }; fun quadTo(a: Float, c: Float, d: Float, e: Float) { b.quadTo(a, c, d, e) }; fun cubicTo(a: Float, c: Float, d: Float, e: Float, f: Float, g: Float) { b.cubicTo(a, c, d, e, f, g) }; fun close() { b.closePath() }; fun reset() { b = org.jetbrains.skia.PathBuilder() }; fun addCircle(x: Float, y: Float, r: Float, d: Direction) { b.addCircle(x, y, r, d.d) }; fun addRoundRect(r: RectF, x: Float, y: Float, d: Direction) { b.addRRect(org.jetbrains.skia.RRect.makeLTRB(r.left, r.top, r.right, r.bottom, x, y), d.d) }; fun addRect(r: RectF, d: Direction) { b.addRect(r.sk, d.d) }; fun addOval(r: RectF, d: Direction) { b.addOval(r.sk, d.d) } }
class Canvas(private val b: Bitmap) { internal val sk = SkCanvas(b.sk); val width get() = b.width; val height get() = b.height
    fun drawColor(c: Int) { sk.drawRect(SkRect.makeWH(width.toFloat(), height.toFloat()), SkPaint().also { it.color = c }) }; fun drawBitmap(x: Bitmap, l: Float, t: Float, p: Paint?) = sk.drawImage(SkImage.makeFromBitmap(x.sk), l, t, p?.sk); fun drawBitmap(x: Bitmap, s: Rect?, d: RectF, p: Paint?) { Bitmap.draw(sk, x, d.sk, true, p?.sk, s?.let { RectF(it).sk }) }; fun drawBitmap(x: Bitmap, s: Rect?, d: Rect, p: Paint?) = drawBitmap(x, s, RectF(d), p); fun drawBitmap(x: Bitmap, m: Matrix, p: Paint?) { sk.save(); sk.concat(m.m); Bitmap.draw(sk, x, SkRect.makeWH(x.width.toFloat(), x.height.toFloat()), true, p?.sk); sk.restore() }
    fun drawRect(l: Float, t: Float, r: Float, b: Float, p: Paint) { sk.drawRect(SkRect.makeLTRB(l, t, r, b), p.sk) }; fun drawRect(r: RectF, p: Paint) { sk.drawRect(r.sk, p.sk) }; fun drawRect(r: Rect, p: Paint) { sk.drawRect(RectF(r).sk, p.sk) }; fun drawRoundRect(r: RectF, x: Float, y: Float, p: Paint) { sk.drawRRect(org.jetbrains.skia.RRect.makeLTRB(r.left, r.top, r.right, r.bottom, x, y), p.sk) }; fun drawCircle(x: Float, y: Float, r: Float, p: Paint) { sk.drawCircle(x, y, r, p.sk) }; fun drawLine(a: Float, b: Float, c: Float, d: Float, p: Paint) { sk.drawLine(a, b, c, d, p.sk) }; fun drawPath(x: Path, p: Paint) { sk.drawPath(x.sk, p.sk) }; fun drawOval(r: RectF, p: Paint) { sk.drawOval(r.sk, p.sk) }
    fun drawText(s: String, x: Float, y: Float, p: Paint) { val f = p.font(); val w = if (p.textAlign == Paint.Align.LEFT) 0f else f.measureTextWidth(s, p.sk); sk.drawString(s, when (p.textAlign) { Paint.Align.LEFT -> x; Paint.Align.CENTER -> x - w / 2; Paint.Align.RIGHT -> x - w }, y, f, p.sk) }
    fun save() = sk.save(); fun restore() { sk.restore() }; fun restoreToCount(n: Int) { sk.restoreToCount(n) }; fun translate(x: Float, y: Float) { sk.translate(x, y) }; fun scale(x: Float, y: Float) { sk.scale(x, y) }; fun rotate(d: Float) { sk.rotate(d) }; fun rotate(d: Float, x: Float, y: Float) { sk.rotate(d, x, y) }; fun clipPath(p: Path): Boolean { sk.clipPath(p.sk, org.jetbrains.skia.ClipMode.INTERSECT, true); return true }; fun clipRect(l: Float, t: Float, r: Float, b: Float): Boolean { sk.clipRect(SkRect.makeLTRB(l, t, r, b)); return true }; fun clipRect(r: RectF) = clipRect(r.left, r.top, r.right, r.bottom) }
class SurfaceTexture(i: Int = 0) { constructor(b: Boolean) : this(0); fun setDefaultBufferSize(w: Int, h: Int) {}; fun release() {} }
object ImageFormat { const val JPEG = 256 }
enum class PorterDuff { ; enum class Mode { SRC_IN, SRC_OVER, CLEAR, DST_IN } }
class ColorFilter; class RenderEffect
object PixelFormat { const val TRANSLUCENT = -3; const val OPAQUE = -1 }

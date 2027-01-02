@file:Suppress("unused")
package androidx.core.graphics
import android.graphics.Bitmap
class Insets(val left: Int, val top: Int, val right: Int, val bottom: Int)
object ColorUtils {
    fun setAlphaComponent(c: Int, a: Int) = (c and 0xffffff) or (a shl 24)
    fun calculateLuminance(c: Int): Double = android.graphics.Color.luminance(c).toDouble()
    fun blendARGB(a: Int, b: Int, r: Float): Int { fun m(s: Int) = ((a ushr s and 255) * (1 - r) + (b ushr s and 255) * r).toInt() shl s
        return m(24) or m(16) or m(8) or m(0) }
    fun colorToHSL(c: Int, o: FloatArray) { val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f; val x = maxOf(r, g, b); val n = minOf(r, g, b); val d = x - n; val l = (x + n) / 2
        var h = 0f; var s = 0f; if (x != n) { h = if (x == r) ((g - b) / d) % 6f else if (x == g) (b - r) / d + 2f else (r - g) / d + 4f; s = d / (1f - kotlin.math.abs(2f * l - 1f)) }; h = h * 60f % 360f; if (h < 0) h += 360f; o[0] = h.coerceIn(0f, 360f); o[1] = s.coerceIn(0f, 1f); o[2] = l.coerceIn(0f, 1f) }
}
fun createBitmap(w: Int, h: Int, c: Bitmap.Config = Bitmap.Config.ARGB_8888): Bitmap = Bitmap.createBitmap(w, h, c)
fun Bitmap.scale(w: Int, h: Int, f: Boolean = true): Bitmap = Bitmap.createScaledBitmap(this, w, h, f)
fun String.toColorInt(): Int = android.graphics.Color.parseColor(this)
operator fun Bitmap.get(x: Int, y: Int) = getPixel(x, y)

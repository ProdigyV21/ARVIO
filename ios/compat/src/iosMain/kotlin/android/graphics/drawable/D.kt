@file:Suppress("unused")
package android.graphics.drawable
import android.graphics.Bitmap
abstract class Drawable { open val intrinsicWidth get() = -1; open val intrinsicHeight get() = -1; var alpha = 255; open val opacity: Int get() = android.graphics.PixelFormat.TRANSLUCENT; fun setBounds(l: Int, t: Int, r: Int, b: Int) {}; open fun draw(c: android.graphics.Canvas) {} }
class ColorDrawable(val color: Int = 0) : Drawable()
class BitmapDrawable(r: android.content.res.Resources?, val bitmap: Bitmap) : Drawable() { override val intrinsicWidth get() = bitmap.width; override val intrinsicHeight get() = bitmap.height }
class GradientDrawable : Drawable() { var cornerRadius = 0f; fun setColor(c: Int) {}; fun setStroke(w: Int, c: Int) {} }
class Icon private constructor(val res: Int, val bitmap: Bitmap?) { companion object { fun createWithResource(c: android.content.Context, r: Int) = Icon(r, null); fun createWithBitmap(b: Bitmap) = Icon(0, b) } }
interface Animatable { fun start(); fun stop(); fun isRunning(): Boolean }

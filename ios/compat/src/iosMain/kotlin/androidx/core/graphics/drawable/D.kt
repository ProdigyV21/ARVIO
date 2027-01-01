package androidx.core.graphics.drawable
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
fun Drawable.toBitmap(width: Int = intrinsicWidth, height: Int = intrinsicHeight, config: Bitmap.Config? = null): Bitmap { if (this is BitmapDrawable) { val b = bitmap; if (b != null) return if (width == intrinsicWidth && height == intrinsicHeight) b else Bitmap.createScaledBitmap(b, width, height, true) }; val o = Bitmap.createBitmap(maxOf(1, width), maxOf(1, height), config ?: Bitmap.Config.ARGB_8888); setBounds(0, 0, width, height); draw(Canvas(o)); return o }
fun Bitmap.toDrawable(r: android.content.res.Resources) = BitmapDrawable(r, this)
fun Int.toDrawable() = android.graphics.drawable.ColorDrawable(this)

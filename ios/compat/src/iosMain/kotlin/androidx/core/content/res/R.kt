package androidx.core.content.res
object ResourcesCompat { fun getFont(c: android.content.Context, i: Int): android.graphics.Typeface? = c.resources.getFont(i); fun getColor(r: android.content.res.Resources, i: Int, t: Any?) = r.getColor(i, null); fun getDrawable(r: android.content.res.Resources, i: Int, t: Any?): android.graphics.drawable.Drawable? = null }

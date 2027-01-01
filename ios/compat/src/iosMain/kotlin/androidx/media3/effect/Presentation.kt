@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.media3.effect
/** The size a picture from a film is wanted in. */
class Presentation private constructor(val width: Int, val height: Int) { companion object { const val LAYOUT_SCALE_TO_FIT = 0; const val LAYOUT_SCALE_TO_FIT_WITH_CROP = 1; const val LAYOUT_STRETCH_TO_FIT = 2; fun createForWidthAndHeight(w: Int, h: Int, layout: Int) = Presentation(w, h) } }

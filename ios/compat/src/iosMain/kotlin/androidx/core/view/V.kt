@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.core.view

import android.view.View
import android.view.ViewGroup
import android.view.Window

/** Which bars the page wants to see; the app shell shows and hides them. */
object SystemBars { var listener: ((Boolean) -> Unit)? = null; var hidden = false; internal fun set(h: Boolean) { if (h != hidden) { hidden = h; listener?.invoke(h) } } }
class WindowInsetsControllerCompat(w: Window, v: View) { var systemBarsBehavior = 1; var isAppearanceLightStatusBars = false; var isAppearanceLightNavigationBars = false; fun hide(t: Int) { if (t and WindowInsetsCompat.Type.systemBars() != 0) SystemBars.set(true); if (t and WindowInsetsCompat.Type.ime() != 0) android.view.inputmethod.InputMethodManager().hideSoftInputFromWindow(null, 0) }; fun show(t: Int) { if (t and WindowInsetsCompat.Type.systemBars() != 0) SystemBars.set(false) }
    companion object { const val BEHAVIOR_DEFAULT = 1; const val BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE = 2 } }
object WindowCompat { fun setDecorFitsSystemWindows(w: Window, b: Boolean) {}; fun getInsetsController(w: Window, v: View) = WindowInsetsControllerCompat(w, v); fun enableEdgeToEdge(w: Window) {} }
class WindowInsetsCompat internal constructor() { fun isVisible(t: Int) = if (t and Type.ime() != 0) arvio.compat.ui.Keyboard.visible else !SystemBars.hidden
    fun getInsets(t: Int) = androidx.core.graphics.Insets(0, 0, 0, 0)
    object Type { fun statusBars() = 1; fun navigationBars() = 2; fun captionBar() = 4; fun ime() = 8; fun systemBars() = 7; fun displayCutout() = 128 } }
object ViewCompat { fun getRootWindowInsets(v: View): WindowInsetsCompat? = WindowInsetsCompat(); fun setOnApplyWindowInsetsListener(v: View, l: ((View, WindowInsetsCompat) -> WindowInsetsCompat)?) {}; fun requestApplyInsets(v: View) {} }
var View.isVisible: Boolean get() = visibility == View.VISIBLE; set(v) { visibility = if (v) View.VISIBLE else View.GONE }
var View.isGone: Boolean get() = visibility == View.GONE; set(v) { visibility = if (v) View.GONE else View.VISIBLE }
inline fun View.doOnAttach(crossinline a: (View) -> Unit) = a(this)
val ViewGroup.children: Sequence<View> get() = (0 until childCount).asSequence().mapNotNull { getChildAt(it) }

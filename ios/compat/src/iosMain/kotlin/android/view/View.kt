@file:Suppress("unused", "UNCHECKED_CAST", "PropertyName")
package android.view

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.cinterop.useContents
import platform.UIKit.*

interface ViewParent { val parent: ViewParent? }
/** An Android view: what it shows is drawn by Compose in [Content]. */
open class View(val context: Context) : ViewParent {
    constructor(c: Context, a: Any?) : this(c)
    constructor(c: Context, a: Any?, s: Int) : this(c)
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    val resources get() = context.resources
    override var parent: ViewParent? = null
        internal set
    open val rootView: View get() = (parent as? View)?.rootView ?: this
    var id = NO_ID; var tag: Any? = null; private val tags = HashMap<Int, Any?>()
    fun getTag(k: Int): Any? = tags[k]; fun setTag(k: Int, v: Any?) { tags[k] = v }
    var width by mutableStateOf(0); var height by mutableStateOf(0); val measuredWidth get() = width; val measuredHeight get() = height; val left = 0; val top = 0; val right get() = width; val bottom get() = height
    open var visibility by mutableStateOf(VISIBLE); var isVisible: Boolean
        get() = visibility == VISIBLE
        set(v) { visibility = if (v) VISIBLE else GONE }
    var alpha by mutableStateOf(1f); var scaleX by mutableStateOf(1f); var scaleY by mutableStateOf(1f); var translationX by mutableStateOf(0f); var translationY by mutableStateOf(0f); var rotation by mutableStateOf(0f); var elevation = 0f
    var background: Drawable? by mutableStateOf(null); private var bg by mutableStateOf(0); fun setBackgroundColor(c: Int) { bg = c }; fun setBackgroundResource(r: Int) {}
    var contentDescription: CharSequence? = null; var isEnabled by mutableStateOf(true); var isFocusable = true; var isFocusableInTouchMode = false; var isClickable = false; var isLongClickable = false; var isSelected = false; var isActivated = false; var importantForAccessibility = 0; var importantForAutofill = 0; var layoutDirection = 0; var fitsSystemWindows = false; var clipToOutline = false; var filterTouchesWhenObscured = false; var defaultFocusHighlightEnabled = false; var isHapticFeedbackEnabled = true; var isSoundEffectsEnabled = true; var overScrollMode = 0; var systemUiVisibility = 0; var isSaveEnabled = true; var keepsScreenOn = false
    open var layoutParams: ViewGroup.LayoutParams? = null
    var paddingLeft by mutableStateOf(0); var paddingTop by mutableStateOf(0); var paddingRight by mutableStateOf(0); var paddingBottom by mutableStateOf(0)
    open fun setPadding(l: Int, t: Int, r: Int, b: Int) { paddingLeft = l; paddingTop = t; paddingRight = r; paddingBottom = b }; fun setPaddingRelative(l: Int, t: Int, r: Int, b: Int) = setPadding(l, t, r, b)
    private var awake = false
    var keepScreenOn: Boolean
        get() = awake
        set(v) { if (v != awake) { awake = v; if (isAttachedToWindow) ScreenOn.add(if (v) 1 else -1) } }
    var isAttachedToWindow = false; internal set
    val windowToken: Any? get() = this; val applicationWindowToken: Any? get() = this; val display: Display? get() = Display.main; val isInTouchMode get() = true; val viewTreeObserver = ViewTreeObserver(); val rootWindowInsets: Any? get() = null; val handler get() = ui; val isShown get() = isAttachedToWindow && visibility == VISIBLE; val isLaidOut get() = width > 0
    internal val focus = FocusRequester(); internal var focused by mutableStateOf(false); private var onFocus: ((View, Boolean) -> Unit)? = null; var onKey: ((View, Int, KeyEvent) -> Boolean)? = null; internal var onClick: ((View) -> Unit)? = null; private val attach = ArrayList<OnAttachStateChangeListener>()
    val isFocused get() = focused; open fun hasFocus() = focused
    open fun requestFocus(): Boolean = try { focus.requestFocus() } catch (_: IllegalStateException) { false }
    fun requestFocus(direction: Int): Boolean = requestFocus()
    fun requestFocusFromTouch() = requestFocus()
    open fun findFocus(): View? = if (focused) this else null
    fun hasWindowFocus(): Boolean = isAttachedToWindow
    open fun onCheckIsTextEditor(): Boolean = false
    open fun onCreateInputConnection(i: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection? = null
    fun getWindowVisibleDisplayFrame(r: android.graphics.Rect) { val m = android.content.res.Screen.metrics(); r.set(0, 0, m.widthPixels, m.heightPixels) }
    open fun clearFocus() { try { focus.freeFocus() } catch (_: IllegalStateException) {}; blur?.invoke() }
    internal var blur: (() -> Unit)? = null
    internal fun focusNow(f: Boolean) { if (f != focused) { focused = f; onFocus?.invoke(this, f) } }
    fun setOnFocusChangeListener(l: ((View, Boolean) -> Unit)?) { onFocus = l }; fun setOnKeyListener(l: ((View, Int, KeyEvent) -> Boolean)?) { onKey = l }; fun setOnClickListener(l: ((View) -> Unit)?) { onClick = l }; fun setOnLongClickListener(l: ((View) -> Boolean)?) {}; fun setOnTouchListener(l: ((View, MotionEvent) -> Boolean)?) {}; fun performClick(): Boolean { onClick?.invoke(this); return onClick != null }
    fun post(r: () -> Unit) = ui.post(r); fun post(r: Runnable) = ui.post(r); fun postDelayed(r: () -> Unit, ms: Long) = ui.postDelayed(r, ms); fun postDelayed(r: Runnable, ms: Long) = ui.postDelayed(r, ms); fun removeCallbacks(r: Runnable): Boolean { ui.removeCallbacks(r); return true }; fun removeCallbacks(r: () -> Unit): Boolean { ui.removeCallbacks(r); return true }; fun postOnAnimation(r: Runnable) { ui.postDelayed(r, 16) }; fun postInvalidate() {}; open fun invalidate() {}; open fun requestLayout() {}; fun bringToFront() {}
    fun performHapticFeedback(k: Int): Boolean { UISelectionFeedbackGenerator().selectionChanged(); return true }; fun performHapticFeedback(k: Int, f: Int) = performHapticFeedback(k); fun playSoundEffect(k: Int) {}
    open fun <T : View> findViewById(i: Int): T? = if (i == id) this as T else null
    fun getLocationInWindow(o: IntArray) { o[0] = 0; o[1] = 0 }; fun getLocationOnScreen(o: IntArray) { o[0] = 0; o[1] = 0 }; fun getGlobalVisibleRect(r: android.graphics.Rect): Boolean { r.set(0, 0, width, height); return width > 0 }
    open fun dispatchKeyEvent(event: KeyEvent): Boolean = onKey?.invoke(this, event.keyCode, event) ?: false; open fun onTouchEvent(event: MotionEvent) = false; open fun onKeyDown(k: Int, e: KeyEvent) = false
    fun setLayerType(t: Int, p: Any?) {}; fun animate() = ViewPropertyAnimator(this); fun sendAccessibilityEvent(t: Int) {}; fun announceForAccessibility(t: CharSequence) { UIAccessibilityPostNotification(UIAccessibilityAnnouncementNotification, t.toString()) }; fun setAccessibilityDelegate(d: Any?) {}; fun cancelPendingInputEvents() {}; fun setOnApplyWindowInsetsListener(l: Any?) {}
    interface OnAttachStateChangeListener { fun onViewAttachedToWindow(v: View); fun onViewDetachedFromWindow(v: View) }
    fun addOnAttachStateChangeListener(l: OnAttachStateChangeListener) { attach.add(l) }; fun removeOnAttachStateChangeListener(l: OnAttachStateChangeListener) { attach.remove(l) }
    fun addOnLayoutChangeListener(l: (View, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit) { layoutL.add(l) }; private val layoutL = ArrayList<(View, Int, Int, Int, Int, Int, Int, Int, Int) -> Unit>()
    internal fun sized(w: Int, h: Int) { if (w != width || h != height) { val ow = width; val oh = height; width = w; height = h; onSizeChanged(w, h, ow, oh); for (l in layoutL.toList()) l(this, 0, 0, w, h, 0, 0, ow, oh) } }
    protected open fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {}; protected open fun onAttachedToWindow() {}; protected open fun onDetachedFromWindow() {}; protected open fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {}; protected open fun onMeasure(w: Int, h: Int) {}
    internal open fun attached(on: Boolean) { if (on == isAttachedToWindow) return; isAttachedToWindow = on; if (awake) ScreenOn.add(if (on) 1 else -1); if (on) { onAttachedToWindow(); attach.toList().forEach { it.onViewAttachedToWindow(this) } } else { onDetachedFromWindow(); attach.toList().forEach { it.onViewDetachedFromWindow(this) } } }
    @Composable open fun Content(modifier: Modifier) { Box(modifier) }
    /** The look every view has: hidden, see-through, moved, with a background. */
    @Composable fun Draw(modifier: Modifier) {
        if (visibility == GONE) return
        val b = (background as? android.graphics.drawable.ColorDrawable)?.color ?: bg
        Content(modifier.then(if (visibility != VISIBLE || alpha != 1f || scaleX != 1f || scaleY != 1f || translationX != 0f || translationY != 0f || rotation != 0f) Modifier.graphicsLayer { this.alpha = if (visibility == VISIBLE) this@View.alpha else 0f; scaleX = this@View.scaleX; scaleY = this@View.scaleY; translationX = this@View.translationX; translationY = this@View.translationY; rotationZ = this@View.rotation } else Modifier)
            .then(if (b != 0) Modifier.backgroundOf(b) else Modifier))
    }
    companion object { const val NO_ID = -1; const val VISIBLE = 0; const val INVISIBLE = 4; const val GONE = 8; const val LAYER_TYPE_NONE = 0; const val LAYER_TYPE_SOFTWARE = 1; const val LAYER_TYPE_HARDWARE = 2; const val IMPORTANT_FOR_ACCESSIBILITY_NO = 2; const val IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS = 4; const val IMPORTANT_FOR_ACCESSIBILITY_YES = 1; const val IMPORTANT_FOR_ACCESSIBILITY_AUTO = 0; const val FOCUS_DOWN = 130; const val FOCUS_UP = 33; const val FOCUS_LEFT = 17; const val FOCUS_RIGHT = 66; const val OVER_SCROLL_NEVER = 2; const val LAYOUT_DIRECTION_LTR = 0; const val LAYOUT_DIRECTION_RTL = 1; const val TEXT_ALIGNMENT_CENTER = 4; const val SYSTEM_UI_FLAG_FULLSCREEN = 4; fun generateViewId(): Int = ++ids; private var ids = 1 }
}
private fun Modifier.backgroundOf(c: Int): Modifier = background(androidx.compose.ui.graphics.Color(c))
class ViewPropertyAnimator(private val v: View) { fun alpha(x: Float) = apply { v.alpha = x }; fun setDuration(x: Long) = this; fun translationY(x: Float) = apply { v.translationY = x }; fun start() {}; fun cancel() {}; fun withEndAction(r: () -> Unit) = apply { r() } }
/** The screen stays on as long as one view on it asks for that. */
internal object ScreenOn { private var n = 0; private var w = false; fun add(d: Int) { n += d; set() }; fun window(b: Boolean) { w = b; set() }; private fun set() { val on = n > 0 || w; platform.darwin.dispatch_async(platform.darwin.dispatch_get_main_queue()) { UIApplication.sharedApplication.idleTimerDisabled = on } } }

open class ViewGroup(c: Context) : View(c) {
    constructor(c: Context, a: Any?) : this(c)
    private val kids = mutableStateListOf<View>(); var descendantFocusability = 0; var clipChildren = true; var clipToPadding = true; var isMotionEventSplittingEnabled = true
    open fun addView(v: View) { addView(v, v.layoutParams) }; open fun addView(v: View, p: LayoutParams?) = addView(v, kids.size, p); open fun addView(v: View, i: Int) = addView(v, i, v.layoutParams); open fun addView(v: View, i: Int, p: LayoutParams?) { (v.parent as? ViewGroup)?.removeView(v); v.layoutParams = p; v.parent = this; kids.add(if (i < 0) kids.size else i, v); if (isAttachedToWindow) v.attached(true) }; fun addView(v: View, w: Int, h: Int) = addView(v, LayoutParams(w, h))
    open fun removeView(v: View?) { if (v != null && kids.remove(v)) { v.attached(false); v.parent = null } }; fun removeViewAt(i: Int) = removeView(kids[i]); open fun removeAllViews() { kids.toList().forEach { removeView(it) } }; fun getChildAt(i: Int): View = arvio.compat.plat(kids.getOrNull(i)); override fun findFocus(): View? = super.findFocus() ?: kids.firstNotNullOfOrNull { it.findFocus() }; val childCount get() = kids.size; fun indexOfChild(v: View) = kids.indexOf(v); val children: List<View> get() = kids
    override fun <T : View> findViewById(i: Int): T? { if (i == id) return this as T; for (k in kids) k.findViewById<T>(i)?.let { return it }; return null }
    override fun attached(on: Boolean) { super.attached(on); kids.toList().forEach { it.attached(on) } }
    @Composable override fun Content(modifier: Modifier) { Box(modifier) { for (k in kids) key(k) { k.Draw(Modifier.fillMaxSize()) } } }
    open class LayoutParams(var width: Int, var height: Int) { companion object { const val MATCH_PARENT = -1; const val WRAP_CONTENT = -2 } }
    open class MarginLayoutParams(w: Int, h: Int) : LayoutParams(w, h) { var leftMargin = 0; var topMargin = 0; var rightMargin = 0; var bottomMargin = 0; var marginStart = 0; var marginEnd = 0; fun setMargins(l: Int, t: Int, r: Int, b: Int) { leftMargin = l; topMargin = t; rightMargin = r; bottomMargin = b } }
    companion object { const val FOCUS_BLOCK_DESCENDANTS = 393216; const val FOCUS_BEFORE_DESCENDANTS = 131072; const val FOCUS_AFTER_DESCENDANTS = 262144 }
}
class LayoutInflater private constructor(private val c: Context) { fun inflate(id: Int, p: ViewGroup?): View = (makers[id] ?: throw android.content.res.Resources.NotFoundException("layout $id"))(c); fun inflate(id: Int, p: ViewGroup?, a: Boolean) = inflate(id, p); companion object { /** Layout files of Android as code. */ val makers = HashMap<Int, (Context) -> View>(); fun from(c: Context) = LayoutInflater(c) } }
class ViewTreeObserver { val isAlive get() = true; fun interface OnPreDrawListener { fun onPreDraw(): Boolean }; fun interface OnGlobalLayoutListener { fun onGlobalLayout() }; fun interface OnWindowFocusChangeListener { fun onWindowFocusChanged(hasFocus: Boolean) }; fun addOnWindowFocusChangeListener(l: OnWindowFocusChangeListener) {}; fun removeOnWindowFocusChangeListener(l: OnWindowFocusChangeListener) {}; fun interface OnGlobalFocusChangeListener { fun onGlobalFocusChanged(a: View?, b: View?) }; fun addOnPreDrawListener(l: OnPreDrawListener) { var n = 0; fun go() { android.os.Handler().postDelayed({ if (l !in gone && !l.onPreDraw() && n++ < 600) go() }, 16) }; go() }; private val gone = HashSet<OnPreDrawListener>(); fun removeOnPreDrawListener(l: OnPreDrawListener) { gone.add(l) }; fun addOnGlobalLayoutListener(l: OnGlobalLayoutListener) {}; fun removeOnGlobalLayoutListener(l: OnGlobalLayoutListener) {}; fun addOnGlobalFocusChangeListener(l: OnGlobalFocusChangeListener) {}; fun removeOnGlobalFocusChangeListener(l: OnGlobalFocusChangeListener) {}; fun addOnWindowFocusChangeListener(l: Any) {}; fun removeOnWindowFocusChangeListener(l: Any) {} }

open class InputEvent { open val eventTime: Long = android.os.SystemClock.uptimeMillis(); val source = 0; val deviceId = 0; val device: InputDevice? get() = null }
class InputDevice { val name = ""; val isVirtual = false; val sources = 0; val keyboardType = 0; companion object { fun getDevice(i: Int): InputDevice? = null; fun getDeviceIds() = IntArray(0); const val SOURCE_DPAD = 513; const val SOURCE_KEYBOARD = 257; const val KEYBOARD_TYPE_ALPHABETIC = 2 } }
object KeyCharacterMap { const val VIRTUAL_KEYBOARD = -1; const val COMBINING_ACCENT = -0x80000000; fun load(i: Int) = this; fun deviceHasKey(k: Int) = false; fun getEvents(c: CharArray): Array<KeyEvent>? = null }
class KeyEvent(val downTime: Long, override val eventTime: Long, val action: Int, val keyCode: Int, val repeatCount: Int = 0, val metaState: Int = 0) : InputEvent() {
    constructor(down: Long, at: Long, a: Int, k: Int, r: Int, m: Int, device: Int, scan: Int, flags: Int, source: Int) : this(down, at, a, k, r, m)
    constructor(a: Int, k: Int) : this(android.os.SystemClock.uptimeMillis(), android.os.SystemClock.uptimeMillis(), a, k)
    internal var char = 0; val unicodeChar get() = char; val flags = 0; val isLongPress get() = repeatCount == 10; val isCanceled = false; val isShiftPressed get() = metaState and 1 != 0; val isCtrlPressed get() = metaState and 0x1000 != 0; val isAltPressed get() = metaState and 2 != 0; val scanCode = 0; val isTracking = false; val number: Char get() = char.toChar(); fun startTracking() {}; val characters: String? get() = null; val isPrintingKey get() = char > 32
    companion object {
        const val ACTION_DOWN = 0; const val ACTION_UP = 1; const val ACTION_MULTIPLE = 2; const val FLAG_FROM_SYSTEM = 8; const val FLAG_LONG_PRESS = 128; const val FLAG_CANCELED = 32; const val META_SHIFT_ON = 1; const val META_ALT_ON = 2; const val META_CTRL_ON = 0x1000
        const val KEYCODE_UNKNOWN = 0; const val KEYCODE_HOME = 3; const val KEYCODE_BACK = 4; const val KEYCODE_0 = 7; const val KEYCODE_1 = 8; const val KEYCODE_2 = 9; const val KEYCODE_3 = 10; const val KEYCODE_4 = 11; const val KEYCODE_5 = 12; const val KEYCODE_6 = 13; const val KEYCODE_7 = 14; const val KEYCODE_8 = 15; const val KEYCODE_9 = 16; const val KEYCODE_DPAD_UP = 19; const val KEYCODE_DPAD_DOWN = 20; const val KEYCODE_DPAD_LEFT = 21; const val KEYCODE_DPAD_RIGHT = 22; const val KEYCODE_DPAD_CENTER = 23; const val KEYCODE_VOLUME_UP = 24; const val KEYCODE_VOLUME_DOWN = 25; const val KEYCODE_A = 29; const val KEYCODE_TAB = 61; const val KEYCODE_SPACE = 62; const val KEYCODE_ENTER = 66; const val KEYCODE_DEL = 67; const val KEYCODE_MENU = 82; const val KEYCODE_SEARCH = 84; const val KEYCODE_MEDIA_PLAY_PAUSE = 85; const val KEYCODE_MEDIA_STOP = 86; const val KEYCODE_MEDIA_NEXT = 87; const val KEYCODE_MEDIA_PREVIOUS = 88; const val KEYCODE_MEDIA_REWIND = 89; const val KEYCODE_MEDIA_FAST_FORWARD = 90; const val KEYCODE_MUTE = 91; const val KEYCODE_PAGE_UP = 92; const val KEYCODE_PAGE_DOWN = 93; const val KEYCODE_BUTTON_A = 96; const val KEYCODE_ESCAPE = 111; const val KEYCODE_FORWARD_DEL = 112; const val KEYCODE_MEDIA_PLAY = 126; const val KEYCODE_MEDIA_PAUSE = 127; const val KEYCODE_NUMPAD_0 = 144; const val KEYCODE_NUMPAD_1 = 145; const val KEYCODE_NUMPAD_2 = 146; const val KEYCODE_NUMPAD_3 = 147; const val KEYCODE_NUMPAD_4 = 148; const val KEYCODE_NUMPAD_5 = 149; const val KEYCODE_NUMPAD_6 = 150; const val KEYCODE_NUMPAD_7 = 151; const val KEYCODE_NUMPAD_8 = 152; const val KEYCODE_NUMPAD_9 = 153; const val KEYCODE_NUMPAD_ENTER = 160; const val KEYCODE_VOLUME_MUTE = 164; const val KEYCODE_INFO = 165; const val KEYCODE_CHANNEL_UP = 166; const val KEYCODE_CHANNEL_DOWN = 167; const val KEYCODE_TV = 170; const val KEYCODE_GUIDE = 172; const val KEYCODE_CAPTIONS = 175; const val KEYCODE_SETTINGS = 176; const val KEYCODE_LAST_CHANNEL = 229; const val KEYCODE_SLEEP = 223; const val KEYCODE_MEDIA_RECORD = 130; const val KEYCODE_BOOKMARK = 174; const val KEYCODE_PROG_RED = 183; const val KEYCODE_PROG_GREEN = 184; const val KEYCODE_PROG_YELLOW = 185; const val KEYCODE_PROG_BLUE = 186; const val KEYCODE_MEDIA_AUDIO_TRACK = 222; const val KEYCODE_MEDIA_SKIP_FORWARD = 272; const val KEYCODE_MEDIA_SKIP_BACKWARD = 273
        fun keyCodeToString(k: Int) = "KEYCODE_$k"; fun isMediaKey(k: Int) = k in 85..91 || k == 126 || k == 127; fun changeTimeRepeat(e: KeyEvent, t: Long, r: Int) = KeyEvent(e.downTime, t, e.action, e.keyCode, r, e.metaState)
    }
}
class MotionEvent(val action: Int, val x: Float = 0f, val y: Float = 0f) : InputEvent() { val actionMasked get() = action; val rawX get() = x; val rawY get() = y; val pointerCount = 1; companion object { const val ACTION_DOWN = 0; const val ACTION_UP = 1; const val ACTION_MOVE = 2; const val ACTION_CANCEL = 3 } }
object Gravity { const val NO_GRAVITY = 0; const val CENTER_HORIZONTAL = 1; const val CENTER_VERTICAL = 16; const val CENTER = 17; const val TOP = 48; const val BOTTOM = 80; const val LEFT = 3; const val RIGHT = 5; const val START = 0x800003; const val END = 0x800005; const val FILL = 119 }
object HapticFeedbackConstants { const val LONG_PRESS = 0; const val VIRTUAL_KEY = 1; const val KEYBOARD_TAP = 3; const val KEYBOARD_PRESS = 3; const val CLOCK_TICK = 4; const val CONTEXT_CLICK = 6; const val CONFIRM = 16; const val REJECT = 17 }
object SoundEffectConstants { const val CLICK = 0; const val NAVIGATION_UP = 2; const val NAVIGATION_DOWN = 4; const val NAVIGATION_LEFT = 1; const val NAVIGATION_RIGHT = 3 }

class Display internal constructor() {
    private val s get() = UIScreen.mainScreen
    class Mode(val modeId: Int, val physicalWidth: Int, val physicalHeight: Int, val refreshRate: Float) { val alternativeRefreshRates = FloatArray(0) }
    class HdrCapabilities internal constructor(val supportedHdrTypes: IntArray, val desiredMaxLuminance: Float) { companion object { const val HDR_TYPE_DOLBY_VISION = 1; const val HDR_TYPE_HDR10 = 2; const val HDR_TYPE_HLG = 3; const val HDR_TYPE_HDR10_PLUS = 4 } }
    val displayId = 0; val name = "iOS"; val rotation: Int get() = android.content.res.Screen.configuration().let { if (it.orientation == 2) Surface.ROTATION_90 else Surface.ROTATION_0 }
    val refreshRate: Float get() = s.maximumFramesPerSecond.toFloat(); val supportedRefreshRates get() = floatArrayOf(refreshRate)
    val mode: Mode get() = Mode(1, s.nativeBounds.useContents { size.width.toInt() }, s.nativeBounds.useContents { size.height.toInt() }, refreshRate)
    fun getMode() = mode; val supportedModes: Array<Mode> get() = arrayOf(mode)
    val isHdr get() = s.potentialEDRHeadroom > 1.0; val isWideColorGamut get() = true
    val hdrCapabilities: HdrCapabilities? get() = HdrCapabilities(if (s.potentialEDRHeadroom > 1.0) intArrayOf(1, 2, 3) else IntArray(0), 1000f)
    fun getRealSize(p: android.graphics.Point) { p.x = mode.physicalWidth; p.y = mode.physicalHeight }; fun getMetrics(m: android.util.DisplayMetrics) {}; fun getRealMetrics(m: android.util.DisplayMetrics) { val x = android.content.res.Screen.metrics(); m.density = x.density; m.densityDpi = x.densityDpi; m.widthPixels = x.widthPixels; m.heightPixels = x.heightPixels }
    companion object { const val DEFAULT_DISPLAY = 0; val main = Display() }
}

class Surface(internal val of: Any? = null) { constructor(t: android.graphics.SurfaceTexture) : this(t as Any?); val isValid get() = true; fun release() {}; fun setFrameRate(r: Float, c: Int) {}; fun setFrameRate(r: Float, c: Int, s: Int) {}; companion object { const val ROTATION_0 = 0; const val ROTATION_90 = 1; const val ROTATION_180 = 2; const val ROTATION_270 = 3; const val FRAME_RATE_COMPATIBILITY_FIXED_SOURCE = 1; const val FRAME_RATE_COMPATIBILITY_DEFAULT = 0; const val CHANGE_FRAME_RATE_ALWAYS = 1; const val CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS = 0 } }
class SurfaceHolder(private val v: View) { interface Callback { fun surfaceCreated(holder: SurfaceHolder); fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int); fun surfaceDestroyed(holder: SurfaceHolder) }; val surface = Surface(v); val surfaceFrame get() = android.graphics.Rect(0, 0, v.width, v.height); fun addCallback(c: Callback) { c.surfaceCreated(this) }; fun removeCallback(c: Callback) {}; fun setFixedSize(w: Int, h: Int) {}; fun setSizeFromLayout() {}; fun setFormat(f: Int) {} }
open class SurfaceView(c: Context) : View(c) { val holder by lazy { SurfaceHolder(this) }; fun setZOrderMediaOverlay(b: Boolean) {}; fun setZOrderOnTop(b: Boolean) {}; fun setSecure(b: Boolean) {} }
open class TextureView(c: Context) : View(c) { var surfaceTextureListener: SurfaceTextureListener? = null; val bitmap: android.graphics.Bitmap? get() = null; fun getBitmap(w: Int, h: Int): android.graphics.Bitmap? = null; var isOpaque = true; val surfaceTexture: android.graphics.SurfaceTexture? = null; val isAvailable get() = false; interface SurfaceTextureListener { fun onSurfaceTextureAvailable(s: android.graphics.SurfaceTexture, w: Int, h: Int); fun onSurfaceTextureSizeChanged(s: android.graphics.SurfaceTexture, w: Int, h: Int); fun onSurfaceTextureDestroyed(s: android.graphics.SurfaceTexture): Boolean; fun onSurfaceTextureUpdated(s: android.graphics.SurfaceTexture) } }
/** Takes a picture of what the video view shows. */
object PixelCopy { const val SUCCESS = 0; const val ERROR_UNKNOWN = 1; fun interface OnPixelCopyFinishedListener { fun onPixelCopyFinished(r: Int) }
    var grab: ((Any?, android.graphics.Bitmap) -> Boolean)? = null
    fun request(v: SurfaceView, b: android.graphics.Bitmap, l: OnPixelCopyFinishedListener, h: android.os.Handler) { val ok = grab?.invoke(v, b) == true; h.post { l.onPixelCopyFinished(if (ok) SUCCESS else ERROR_UNKNOWN) } }
    fun request(v: Surface, b: android.graphics.Bitmap, l: OnPixelCopyFinishedListener, h: android.os.Handler) { val ok = grab?.invoke(v.of, b) == true; h.post { l.onPixelCopyFinished(if (ok) SUCCESS else ERROR_UNKNOWN) } }
    fun request(v: SurfaceView, r: android.graphics.Rect?, b: android.graphics.Bitmap, l: OnPixelCopyFinishedListener, h: android.os.Handler) = request(v, b, l, h) }

interface WindowManager { val defaultDisplay: Display get() = Display.main; val currentWindowMetrics: WindowMetrics get() = WindowMetrics(); val maximumWindowMetrics: WindowMetrics get() = WindowMetrics()
    class LayoutParams : ViewGroup.LayoutParams(-1, -1) { var flags = 0; var screenBrightness: Float = -1f; var dimAmount = 0f; var gravity = 0; var format = 0; var softInputMode = 0; var preferredDisplayModeId = 0; var preferredRefreshRate = 0f; var windowAnimations = 0; var layoutInDisplayCutoutMode = 0
        companion object { const val FLAG_FULLSCREEN = 1024; const val FLAG_DIM_BEHIND = 2; const val FLAG_BLUR_BEHIND = 4; const val FLAG_KEEP_SCREEN_ON = 128; const val FLAG_SECURE = 8192; const val FLAG_LAYOUT_NO_LIMITS = 512; const val BRIGHTNESS_OVERRIDE_NONE = -1f; const val SOFT_INPUT_ADJUST_RESIZE = 16; const val SOFT_INPUT_ADJUST_NOTHING = 48; const val SOFT_INPUT_ADJUST_PAN = 32; const val SOFT_INPUT_STATE_ALWAYS_VISIBLE = 5; const val SOFT_INPUT_STATE_HIDDEN = 2; const val LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES = 1; const val LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS = 3; const val MATCH_PARENT = -1; const val WRAP_CONTENT = -2; const val FLAG_NOT_FOCUSABLE = 8 } } }
class WindowMetrics { val bounds: android.graphics.Rect get() = android.content.res.Screen.metrics().let { android.graphics.Rect(0, 0, it.widthPixels, it.heightPixels) } }
/** The app has one window; a dialog gets one of its own that does nothing. */
open class Window(val context: Context, private val main: Boolean = false) {
    interface Callback
    val decorView: View = ViewGroup(context)
    private var p = WindowManager.LayoutParams(); private var old = -1.0
    var callback: Any? = null; val windowManager: WindowManager = object : WindowManager {}
    var attributes: WindowManager.LayoutParams
        get() = p
        set(v) { p = v; if (main) { val b = v.screenBrightness; val s = UIScreen.mainScreen; if (b >= 0) { if (old < 0) old = s.brightness; s.brightness = b.toDouble() } else if (old >= 0) { s.brightness = old; old = -1.0 } } }
    fun addFlags(f: Int) { p.flags = p.flags or f; if (main && f and 128 != 0) ScreenOn.window(true) }; fun clearFlags(f: Int) { p.flags = p.flags and f.inv(); if (main && f and 128 != 0) ScreenOn.window(false) }; fun setFlags(f: Int, m: Int) { if (f and m != 0) addFlags(f and m) else clearFlags(m) }
    var navigationBarColor = 0; var statusBarColor = 0; var isNavigationBarContrastEnforced = false; var isStatusBarContrastEnforced = false; var colorMode = 0; var sustainedPerformanceMode = false
    fun setBackgroundDrawable(d: Drawable?) {}; fun setBackgroundDrawableResource(r: Int) {}; fun setDimAmount(f: Float) {}; fun setLayout(w: Int, h: Int) {}; fun setGravity(g: Int) {}; fun setSoftInputMode(m: Int) { p.softInputMode = m }; fun setWindowAnimations(a: Int) {}; fun requestFeature(f: Int) = true; fun setFormat(f: Int) {}; fun <T : View> findViewById(i: Int): T? = decorView.findViewById(i); val insetsController: Any? get() = null; fun getCurrentFocus(): View? = null; val currentFocus: View? get() = null; fun setBackgroundBlurRadius(r: Int) {}; fun peekDecorView() = decorView
    fun dispatchKeyEvent(e: KeyEvent) = false
}
object Choreographer { fun interface FrameCallback { fun doFrame(t: Long) }; fun getInstance() = this; fun postFrameCallback(c: FrameCallback) { android.os.Handler().postDelayed({ c.doFrame(System.nanoTime()) }, 16) }; fun removeFrameCallback(c: FrameCallback) {} }
class ViewConfiguration { val scaledTouchSlop = 24; companion object { fun get(c: Context) = ViewConfiguration(); fun getLongPressTimeout() = 500; fun getDoubleTapTimeout() = 300; fun getKeyRepeatTimeout() = 400 } }
class ContextThemeWrapper(b: Context, t: Int) : android.content.ContextWrapper(b)

@file:Suppress("unused", "UNUSED_PARAMETER")
package androidx.activity

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.activity.compose.Root
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher

/** Runs the Back handler that is on top, the same ones the swipe from the edge runs. */
class OnBackPressedDispatcher {
    private var d: NavigationEventDispatcher? = null; private var i: DirectNavigationEventInput? = null; private val waiting = ArrayList<OnBackPressedCallback>()
    /** The app shell gives the way in which the swipe from the edge is told. */
    fun use(x: NavigationEventDispatcher) { if (x === d) return; d = x; i = DirectNavigationEventInput().also { x.addInput(it) }; waiting.forEach { x.addHandler(it.h) }; waiting.clear() }
    fun onBackPressed() { i?.backCompleted() }
    fun hasEnabledCallbacks() = true
    fun addCallback(c: OnBackPressedCallback) { val x = d; if (x == null) waiting.add(c) else x.addHandler(c.h) }
    fun addCallback(o: LifecycleOwner, c: OnBackPressedCallback) = addCallback(c)
}
abstract class OnBackPressedCallback(enabled: Boolean) {
    internal val h = object : androidx.navigationevent.NavigationEventHandler<androidx.navigationevent.NavigationEventInfo>(androidx.navigationevent.NavigationEventInfo.None, enabled) { override fun onBackCompleted() = handleOnBackPressed(); override fun onBackCancelled() = handleOnBackCancelled() }
    var isEnabled: Boolean get() = h.isBackEnabled; set(v) { h.isBackEnabled = v }
    abstract fun handleOnBackPressed(); open fun handleOnBackCancelled() {}; fun remove() = h.remove()
}
interface OnBackPressedDispatcherOwner : LifecycleOwner { val onBackPressedDispatcher: OnBackPressedDispatcher }
/** The dispatcher of the screen that is in front. */
internal object BackOwners { var top: OnBackPressedDispatcherOwner? = null }
fun View.findViewTreeOnBackPressedDispatcherOwner(): OnBackPressedDispatcherOwner? = BackOwners.top
class BackEventCompat(val touchX: Float, val touchY: Float, val progress: Float, val swipeEdge: Int) { companion object { const val EDGE_LEFT = 0; const val EDGE_RIGHT = 1; const val EDGE_NONE = 2 } }

open class ComponentActivity : Activity(), LifecycleOwner, ViewModelStoreOwner, OnBackPressedDispatcherOwner {
    private val reg = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = reg
    /** What a screen keeps when it is built anew goes along to the next one. */
    var kept = ViewModelStore()
    override val viewModelStore get() = kept
    override val onBackPressedDispatcher = OnBackPressedDispatcher()
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); reg.handleLifecycleEvent(Lifecycle.Event.ON_CREATE) }
    override fun onStart() { super.onStart(); reg.handleLifecycleEvent(Lifecycle.Event.ON_START) }
    override fun onResume() { super.onResume(); BackOwners.top = this; reg.handleLifecycleEvent(Lifecycle.Event.ON_RESUME) }
    override fun onPause() { reg.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE); super.onPause() }
    override fun onStop() { reg.handleLifecycleEvent(Lifecycle.Event.ON_STOP); super.onStop() }
    override fun onDestroy() { reg.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY); if (!isChangingConfigurations) kept.clear(); super.onDestroy() }
    /** What the app shell puts on the screen. */
    internal var page: Root? = null
    val root: Root? get() = page
    fun addOnPictureInPictureModeChangedListener(l: (PipInfo) -> Unit) {}
    fun addOnNewIntentListener(l: (android.content.Intent) -> Unit) {}
}
class PipInfo(val isInPictureInPictureMode: Boolean)
inline fun <reified V : ViewModel> ComponentActivity.viewModels(): Lazy<V> = lazy { androidx.hilt.navigation.compose.HiltViewModels.get(this, V::class, null) }
class SystemBarStyle { companion object { fun dark(c: Int) = SystemBarStyle(); fun light(a: Int, b: Int) = SystemBarStyle(); fun auto(a: Int, b: Int, f: (android.content.res.Resources) -> Boolean = { true }) = SystemBarStyle() } }
/** iOS always draws under the bars. */
fun ComponentActivity.enableEdgeToEdge(statusBarStyle: SystemBarStyle = SystemBarStyle(), navigationBarStyle: SystemBarStyle = SystemBarStyle()) {}

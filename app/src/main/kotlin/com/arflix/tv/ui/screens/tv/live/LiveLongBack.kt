package com.arflix.tv.ui.screens.tv.live

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent as NativeKeyEvent
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalContext

/** How long Back has to be held before it counts as a long press. */
internal const val LIVE_LONG_BACK_MS = 500L

/**
 * Long press Back on the remote switches Live TV between the fullscreen player and the
 * mini-player in the guide. A short press keeps doing whatever Back did before.
 *
 * Back reaches the app two different ways, so both are covered:
 * - Android 14+ with predictive back (the manifest opts in): KEYCODE_BACK never reaches
 *   Compose key events. The system calls onBackStarted on key down and onBackInvoked on
 *   key up, so the hold is timed between those two. The callback is registered straight
 *   on the window at overlay priority, so it is ahead of every androidx Back handler no
 *   matter in which order those were composed. Android 13 only sends onBackInvoked, so
 *   there nothing is registered and Back works as before.
 * - Older Android: the key events do arrive, so [onKeyEvent] times the hold itself.
 *
 * A short press is handed to the normal androidx Back handlers, so all existing Back
 * handling (HUD, catch-up, guide, categories, leaving Live TV) stays exactly as it was.
 * Nothing is intercepted while [armed] is false (menus, search, multiview, touch).
 */
internal class LiveLongBackGesture(private val longPressMs: Long = LIVE_LONG_BACK_MS) {
    var armed = false
    var onLongPress: () -> Unit = {}
    internal var dispatcher: OnBackPressedDispatcher? = null

    private val handler = Handler(Looper.getMainLooper())
    private var longFired = false
    private var keyTracking = false
    private val fireLongPress = Runnable {
        if (armed) {
            longFired = true
            onLongPress()
        }
    }

    // Window callback path (Android 14+).
    fun onStarted() {
        handler.removeCallbacks(fireLongPress)
        longFired = false
        handler.postDelayed(fireLongPress, longPressMs)
    }

    fun onCancelled() {
        handler.removeCallbacks(fireLongPress)
        longFired = false
    }

    fun onInvoked() {
        handler.removeCallbacks(fireLongPress)
        if (longFired) {
            longFired = false
            return
        }
        runNormalBack()
    }

    /** Old-Android path, called from the screen's onPreviewKeyEvent. True = consumed. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val native = event.nativeKeyEvent
        if (native.keyCode != NativeKeyEvent.KEYCODE_BACK) return false
        when (native.action) {
            NativeKeyEvent.ACTION_DOWN -> {
                if (native.repeatCount == 0) {
                    if (!armed) return false
                    keyTracking = true
                    longFired = false
                    return true
                }
                if (!keyTracking) return false
                if (!longFired && native.eventTime - native.downTime >= longPressMs && armed) {
                    longFired = true
                    onLongPress()
                }
                return true
            }
            NativeKeyEvent.ACTION_UP -> {
                if (!keyTracking) return false
                keyTracking = false
                if (longFired) {
                    longFired = false
                } else if (!native.isCanceled) {
                    // The down was consumed here, so the activity will not turn this into
                    // a Back press itself: run the normal Back handlers now.
                    runNormalBack()
                }
                return true
            }
        }
        return false
    }

    fun reset() {
        handler.removeCallbacks(fireLongPress)
        longFired = false
        keyTracking = false
    }

    private fun runNormalBack() {
        dispatcher?.onBackPressed()
    }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private class LiveLongBackWindowCallback(private val gesture: LiveLongBackGesture) : OnBackAnimationCallback {
    override fun onBackStarted(backEvent: BackEvent) = gesture.onStarted()
    override fun onBackProgressed(backEvent: BackEvent) = Unit
    override fun onBackCancelled() = gesture.onCancelled()
    override fun onBackInvoked() = gesture.onInvoked()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
internal fun rememberLiveLongBack(): LiveLongBackGesture = remember { LiveLongBackGesture() }

/**
 * Arms the long-press Back toggle while [armed] is true. Keep [armed] stable across the
 * toggle itself (true both in fullscreen and in the guide), so the window callback is
 * not swapped out in the middle of a hold.
 */
@Composable
internal fun LiveLongBackRegistration(
    gesture: LiveLongBackGesture,
    armed: Boolean,
    onLongPress: () -> Unit,
) {
    SideEffect {
        gesture.armed = armed
        gesture.onLongPress = onLongPress
    }
    gesture.dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val activity = LocalContext.current.findActivity()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && activity != null) {
        DisposableEffect(activity, armed) {
            if (!armed) return@DisposableEffect onDispose { }
            val callback = LiveLongBackWindowCallback(gesture)
            activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                callback,
            )
            onDispose {
                activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback)
                gesture.onCancelled()
            }
        }
    }
    DisposableEffect(gesture) { onDispose { gesture.reset() } }
}

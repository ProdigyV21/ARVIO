package com.arflix.tv.ui.screens.tv.live

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.lifecycle.compose.LocalLifecycleOwner

/** How long Back has to be held before it counts as a long press. */
internal const val LIVE_LONG_BACK_MS = 500L

/**
 * Long press Back on the remote switches Live TV between the fullscreen player and the
 * mini-player in the guide. A short press keeps doing whatever Back did before.
 *
 * Back reaches the app two different ways, so both are covered:
 * - Android 13+ with predictive back (the manifest opts in): KEYCODE_BACK never reaches
 *   Compose key events. The system calls onBackStarted on key down and onBackInvoked on
 *   key up (Android 14+), so the hold is timed between those two callbacks. Android 13
 *   only sends onBackInvoked, so there a press is always a short press.
 * - Older Android: the key events do arrive, so [onKeyEvent] times the hold itself.
 *
 * A short press is handed on to the next Back handler in line, so all the existing Back
 * handling (HUD, catch-up, guide, categories, leaving Live TV) stays exactly as it was.
 */
internal class LiveLongBackGesture(private val longPressMs: Long = LIVE_LONG_BACK_MS) {
    var eligible: () -> Boolean = { false }
    var onLongPress: () -> Unit = {}
    internal var dispatcher: OnBackPressedDispatcher? = null

    private val handler = Handler(Looper.getMainLooper())
    private var longFired = false
    private var keyTracking = false
    private val fireLongPress = Runnable {
        if (eligible()) {
            longFired = true
            onLongPress()
        }
    }

    val callback = object : OnBackPressedCallback(false) {
        override fun handleOnBackStarted(backEvent: BackEventCompat) {
            handler.removeCallbacks(fireLongPress)
            longFired = false
            handler.postDelayed(fireLongPress, longPressMs)
        }

        override fun handleOnBackCancelled() {
            // Keep longFired: re-registering the callback after the toggle (to stay on top
            // of handlers the toggle just composed) cancels the gesture, and the release
            // that follows must still be swallowed.
            handler.removeCallbacks(fireLongPress)
        }

        override fun handleOnBackPressed() {
            handler.removeCallbacks(fireLongPress)
            if (longFired) {
                longFired = false
                return
            }
            passToNextHandler()
        }
    }

    /** Old-Android path, called from the screen's onPreviewKeyEvent. True = consumed. */
    fun onKeyEvent(event: KeyEvent): Boolean {
        val native = event.nativeKeyEvent
        if (native.keyCode != NativeKeyEvent.KEYCODE_BACK || !callback.isEnabled) return false
        when (native.action) {
            NativeKeyEvent.ACTION_DOWN -> {
                if (native.repeatCount == 0) {
                    // Leave Back alone where long press means nothing (menus, multiview).
                    if (!eligible()) return false
                    keyTracking = true
                    longFired = false
                    return true
                }
                if (!keyTracking) return false
                if (!longFired && native.eventTime - native.downTime >= longPressMs && eligible()) {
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
                    passToNextHandler()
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

    private fun passToNextHandler() {
        val target = dispatcher ?: return
        val wasEnabled = callback.isEnabled
        callback.isEnabled = false
        try {
            target.onBackPressed()
        } finally {
            callback.isEnabled = wasEnabled
        }
    }
}

@Composable
internal fun rememberLiveLongBack(): LiveLongBackGesture = remember { LiveLongBackGesture() }

/**
 * Registers the long-press Back handler. Call it after every other Back handler of the
 * screen: the newest enabled handler gets Back first. [topKey] should change whenever a
 * handler is composed later (e.g. the fullscreen player's), so this one re-registers on top.
 */
@Composable
internal fun LiveLongBackRegistration(
    gesture: LiveLongBackGesture,
    enabled: Boolean,
    topKey: Any?,
    eligible: () -> Boolean,
    onLongPress: () -> Unit,
) {
    SideEffect {
        gesture.eligible = eligible
        gesture.onLongPress = onLongPress
        gesture.callback.isEnabled = enabled
    }
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(dispatcher, lifecycleOwner, topKey) {
        gesture.dispatcher = dispatcher
        dispatcher?.addCallback(lifecycleOwner, gesture.callback)
        onDispose { gesture.callback.remove() }
    }
    DisposableEffect(gesture) { onDispose { gesture.reset() } }
}

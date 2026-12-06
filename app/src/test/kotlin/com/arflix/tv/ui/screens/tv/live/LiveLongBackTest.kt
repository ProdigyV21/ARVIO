package com.arflix.tv.ui.screens.tv.live

import android.os.Looper
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.ui.input.key.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class LiveLongBackTest {

    private val dispatcher = OnBackPressedDispatcher()
    private var normalBacks = 0
    private var longPresses = 0
    private var eligible = true
    private val gesture = LiveLongBackGesture()

    @Before
    fun setUp() {
        dispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { normalBacks++ }
        })
        gesture.eligible = { eligible }
        gesture.onLongPress = { longPresses++ }
        gesture.dispatcher = dispatcher
        gesture.callback.isEnabled = true
        dispatcher.addCallback(gesture.callback)
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun startGesture() = dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))

    @Test
    fun shortPressViaCallbackRunsNormalBack() {
        startGesture()
        idle(100)
        dispatcher.onBackPressed()
        assertEquals(1, normalBacks)
        assertEquals(0, longPresses)
        assertTrue(gesture.callback.isEnabled)
    }

    @Test
    fun pressWithoutStartIsShort() {
        dispatcher.onBackPressed()
        assertEquals(1, normalBacks)
        assertEquals(0, longPresses)
    }

    @Test
    fun longPressViaCallbackTogglesOnceAndSwallowsRelease() {
        startGesture()
        idle(LIVE_LONG_BACK_MS + 50)
        assertEquals(1, longPresses)
        idle(1_000)
        assertEquals(1, longPresses)
        dispatcher.onBackPressed()
        assertEquals(0, normalBacks)
        // Next short press behaves normally again.
        startGesture()
        dispatcher.onBackPressed()
        assertEquals(1, normalBacks)
    }

    @Test
    fun releaseAfterReRegistrationMidHoldIsStillSwallowed() {
        startGesture()
        idle(LIVE_LONG_BACK_MS + 50)
        gesture.callback.remove()
        dispatcher.addCallback(gesture.callback)
        dispatcher.onBackPressed()
        assertEquals(1, longPresses)
        assertEquals(0, normalBacks)
    }

    @Test
    fun longPressWhenNotEligibleActsAsNormalBack() {
        eligible = false
        startGesture()
        idle(LIVE_LONG_BACK_MS + 50)
        dispatcher.onBackPressed()
        assertEquals(0, longPresses)
        assertEquals(1, normalBacks)
    }

    private fun key(action: Int, repeat: Int, eventTime: Long, canceled: Boolean = false): KeyEvent {
        val flags = if (canceled) NativeKeyEvent.FLAG_CANCELED else 0
        return KeyEvent(NativeKeyEvent(0L, eventTime, action, NativeKeyEvent.KEYCODE_BACK, repeat, 0, 0, 0, flags))
    }

    @Test
    fun shortPressViaKeysRunsNormalBackOnRelease() {
        assertTrue(gesture.onKeyEvent(key(NativeKeyEvent.ACTION_DOWN, 0, 0)))
        assertEquals(0, normalBacks)
        assertTrue(gesture.onKeyEvent(key(NativeKeyEvent.ACTION_UP, 0, 120)))
        assertEquals(1, normalBacks)
        assertEquals(0, longPresses)
    }

    @Test
    fun longPressViaKeysTogglesOnceAndSwallowsRelease() {
        gesture.onKeyEvent(key(NativeKeyEvent.ACTION_DOWN, 0, 0))
        gesture.onKeyEvent(key(NativeKeyEvent.ACTION_DOWN, 1, 400))
        assertEquals(0, longPresses)
        gesture.onKeyEvent(key(NativeKeyEvent.ACTION_DOWN, 2, 520))
        gesture.onKeyEvent(key(NativeKeyEvent.ACTION_DOWN, 3, 570))
        assertEquals(1, longPresses)
        assertTrue(gesture.onKeyEvent(key(NativeKeyEvent.ACTION_UP, 0, 900)))
        assertEquals(0, normalBacks)
    }

    @Test
    fun keysLeftAloneWhenNotEligibleOrDisabled() {
        eligible = false
        assertFalse(gesture.onKeyEvent(key(NativeKeyEvent.ACTION_DOWN, 0, 0)))
        assertFalse(gesture.onKeyEvent(key(NativeKeyEvent.ACTION_UP, 0, 100)))
        eligible = true
        gesture.callback.isEnabled = false
        assertFalse(gesture.onKeyEvent(key(NativeKeyEvent.ACTION_DOWN, 0, 0)))
        assertEquals(0, normalBacks)
    }
}

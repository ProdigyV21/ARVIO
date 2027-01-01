package com.arflix.tv.remote

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.findViewTreeOnBackPressedDispatcherOwner
import androidx.annotation.MainThread
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Presses keys and types in this app's own windows.
 *
 * Android lets an app inject input only with a system permission, so a key goes straight to the
 * window that has focus instead. That is a dialog's window while one is open, which the activity
 * itself would never see. Nothing outside ARVIO can be reached this way.
 */
@MainThread
object RemoteInput {
    private val VOLUME = mapOf(
        KeyEvent.KEYCODE_VOLUME_UP to AudioManager.ADJUST_RAISE,
        KeyEvent.KEYCODE_VOLUME_DOWN to AudioManager.ADJUST_LOWER,
        KeyEvent.KEYCODE_VOLUME_MUTE to AudioManager.ADJUST_TOGGLE_MUTE,
    )

    /** False when no window of the app has focus, such as while another app is in front. */
    fun press(context: Context, keyCode: Int): Boolean {
        VOLUME[keyCode]?.let { direction ->
            (context.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
                .adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
            return true
        }
        val window = focusedWindow() ?: return false
        // The keyboard on the TV takes the first Back, as it does with the TV's own remote.
        if (keyCode == KeyEvent.KEYCODE_BACK && ViewCompat.getRootWindowInsets(window)?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
            context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(window.windowToken, 0)
            return true
        }
        // From Android 13 on, Back is no key press for an app that takes part in predictive back.
        if (keyCode == KeyEvent.KEYCODE_BACK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            window.findViewTreeOnBackPressedDispatcherOwner()?.let { owner ->
                owner.onBackPressedDispatcher.onBackPressed()
                return true
            }
        }
        val downAt = SystemClock.uptimeMillis()
        window.dispatchKeyEvent(event(downAt, KeyEvent.ACTION_DOWN, keyCode))
        // The press can have closed that window; the release then belongs to nobody.
        if (window.isAttachedToWindow) window.dispatchKeyEvent(event(downAt, KeyEvent.ACTION_UP, keyCode))
        return true
    }

    /** Whether a text field is being edited. */
    fun canType(): Boolean = textField() != null

    /** False when no text field has focus. */
    fun type(text: String): Boolean {
        val field = textField() ?: return false
        val connection = field.onCreateInputConnection(EditorInfo()) ?: return false
        // The TV's keyboard may still treat the last word as unfinished, and a commit replaces an unfinished word.
        connection.finishComposingText()
        return connection.commitText(text, 1)
    }

    private fun textField(): View? = focusedWindow()?.findFocus()?.takeIf(View::onCheckIsTextEditor)

    private fun event(downAt: Long, action: Int, keyCode: Int) = KeyEvent(
        downAt, SystemClock.uptimeMillis(), action, keyCode, 0, 0,
        KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_DPAD or InputDevice.SOURCE_KEYBOARD
    )

    private fun focusedWindow(): View? = windows().lastOrNull(View::hasWindowFocus)

    private fun windows(): List<View> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WindowInspector.getGlobalWindowViews() else windowsBeforeQ()

    /** The list [WindowInspector] reads, which had no public way in before Android 10. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun windowsBeforeQ(): List<View> = runCatching {
        val global = Class.forName("android.view.WindowManagerGlobal")
        val views = global.getDeclaredField("mViews").apply { isAccessible = true }
            .get(global.getMethod("getInstance").invoke(null))
        (views as List<*>).filterIsInstance<View>()
    }.getOrDefault(emptyList())
}

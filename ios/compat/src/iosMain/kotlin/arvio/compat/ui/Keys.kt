package arvio.compat.ui

import android.view.KeyEvent as AKey
import androidx.compose.ui.input.key.*

private val codes: Map<Key, Int> by lazy { buildMap {
    put(Key.DirectionUp, AKey.KEYCODE_DPAD_UP); put(Key.DirectionDown, AKey.KEYCODE_DPAD_DOWN); put(Key.DirectionLeft, AKey.KEYCODE_DPAD_LEFT); put(Key.DirectionRight, AKey.KEYCODE_DPAD_RIGHT); put(Key.DirectionCenter, AKey.KEYCODE_DPAD_CENTER); put(Key.Enter, AKey.KEYCODE_ENTER); put(Key.NumPadEnter, AKey.KEYCODE_NUMPAD_ENTER); put(Key.Escape, AKey.KEYCODE_BACK); put(Key.Back, AKey.KEYCODE_BACK); put(Key.Backspace, AKey.KEYCODE_DEL); put(Key.Delete, AKey.KEYCODE_FORWARD_DEL); put(Key.Tab, AKey.KEYCODE_TAB); put(Key.Spacebar, AKey.KEYCODE_SPACE); put(Key.PageUp, AKey.KEYCODE_PAGE_UP); put(Key.PageDown, AKey.KEYCODE_PAGE_DOWN)
    put(Key.MediaPlayPause, AKey.KEYCODE_MEDIA_PLAY_PAUSE); put(Key.MediaPlay, AKey.KEYCODE_MEDIA_PLAY); put(Key.MediaPause, AKey.KEYCODE_MEDIA_PAUSE); put(Key.MediaNext, AKey.KEYCODE_MEDIA_NEXT); put(Key.MediaPrevious, AKey.KEYCODE_MEDIA_PREVIOUS); put(Key.MediaFastForward, AKey.KEYCODE_MEDIA_FAST_FORWARD); put(Key.MediaRewind, AKey.KEYCODE_MEDIA_REWIND); put(Key.VolumeUp, AKey.KEYCODE_VOLUME_UP); put(Key.VolumeDown, AKey.KEYCODE_VOLUME_DOWN)
    listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine).forEachIndexed { i, k -> put(k, AKey.KEYCODE_0 + i) }
    listOf(Key.NumPad0, Key.NumPad1, Key.NumPad2, Key.NumPad3, Key.NumPad4, Key.NumPad5, Key.NumPad6, Key.NumPad7, Key.NumPad8, Key.NumPad9).forEachIndexed { i, k -> put(k, AKey.KEYCODE_NUMPAD_0 + i) }
    listOf(Key.A, Key.B, Key.C, Key.D, Key.E, Key.F, Key.G, Key.H, Key.I, Key.J, Key.K, Key.L, Key.M, Key.N, Key.O, Key.P, Key.Q, Key.R, Key.S, Key.T, Key.U, Key.V, Key.W, Key.X, Key.Y, Key.Z).forEachIndexed { i, k -> put(k, AKey.KEYCODE_A + i) }
} }
private val down = HashMap<Int, Pair<Long, Int>>()
private var last: Any? = null; private var made: AKey? = null
/** A key of a connected keyboard as Android reports it, with its repeat count. */
fun androidKey(e: KeyEvent): AKey {
    if (last != null && last == e.nativeKeyEvent) return made!!
    val c = codes[e.key] ?: AKey.KEYCODE_UNKNOWN; val now = android.os.SystemClock.uptimeMillis(); val up = e.type == KeyEventType.KeyUp
    val b = down[c]
    val k = AKey(b?.first ?: now, now, if (up) AKey.ACTION_UP else AKey.ACTION_DOWN, c, if (up || b == null) 0 else b.second + 1, (if (e.isShiftPressed) 1 else 0) or (if (e.isAltPressed) 2 else 0) or (if (e.isCtrlPressed) 0x1000 else 0))
    k.char = e.utf16CodePoint
    if (up) down.remove(c) else down[c] = k.downTime to k.repeatCount
    last = e.nativeKeyEvent; made = k
    return k
}
/** `nativeKeyEvent` of the Android sources. */
val KeyEvent.androidEvent: AKey get() = androidKey(this)

package android.view.inputmethod
import android.view.View
class EditorInfo { var inputType = 0; var imeOptions = 0; companion object { const val IME_ACTION_UNSPECIFIED = 0; const val IME_ACTION_NONE = 1; const val IME_ACTION_GO = 2; const val IME_ACTION_SEARCH = 3; const val IME_ACTION_SEND = 4; const val IME_ACTION_NEXT = 5; const val IME_ACTION_DONE = 6; const val IME_ACTION_PREVIOUS = 7; const val IME_MASK_ACTION = 255; const val IME_FLAG_NO_EXTRACT_UI = 0x10000000; const val IME_FLAG_NO_FULLSCREEN = 0x2000000 } }
interface InputConnection { fun commitText(t: CharSequence?, at: Int): Boolean; fun finishComposingText(): Boolean }
class InputMethodManager { val isAcceptingText = false; val isActive get() = false; fun isActive(v: View) = v.isFocused
    fun showSoftInput(v: View, f: Int): Boolean { if (!v.isFocused) v.requestFocus(); return true }
    fun hideSoftInputFromWindow(t: Any?, f: Int): Boolean { (t as? View)?.takeIf { it.isFocused }?.clearFocus(); return true }
    fun restartInput(v: View) {}; fun toggleSoftInput(a: Int, b: Int) {}
    companion object { const val SHOW_IMPLICIT = 1; const val SHOW_FORCED = 2; const val HIDE_IMPLICIT_ONLY = 1; const val HIDE_NOT_ALWAYS = 2 } }

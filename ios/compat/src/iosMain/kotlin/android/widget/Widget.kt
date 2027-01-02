@file:Suppress("unused")
package android.widget

import android.content.Context
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.sp

open class FrameLayout(c: Context) : ViewGroup(c) { constructor(c: Context, a: Any?) : this(c); class LayoutParams(w: Int, h: Int, var gravity: Int = 0) : ViewGroup.MarginLayoutParams(w, h) { companion object { const val MATCH_PARENT = -1; const val WRAP_CONTENT = -2 } } }
open class LinearLayout(c: Context) : ViewGroup(c) { var orientation = 0; companion object { const val VERTICAL = 1; const val HORIZONTAL = 0 } }
open class TextView(c: Context) : View(c) {
    internal var value by mutableStateOf(TextFieldValue("")); private var color by mutableStateOf(-1); private var hintColor by mutableStateOf(0x80ffffff.toInt()); internal var size by mutableStateOf(14f); private val after = ArrayList<(CharSequence?) -> Unit>(); private var action: ((TextView, Int, android.view.KeyEvent?) -> Boolean)? = null
    open val text: CharSequence get() = value.text
    fun setText(s: CharSequence?) { val t = s?.toString().orEmpty(); if (t != value.text) { value = TextFieldValue(t, TextRange(value.selection.end.coerceAtMost(t.length))); tell() } }
    fun setText(r: Int) = setText(context.getString(r))
    var hint: CharSequence? by mutableStateOf(null); fun setHint(h: CharSequence?) { hint = h }; fun setTextColor(c: Int) { color = c }; fun setHintTextColor(c: Int) { hintColor = c }; fun setTextSize(u: Int, v: Float) { size = v }
    var textSize: Float
        get() = size
        set(v) { size = v }
    var gravity by mutableStateOf(0); var isSingleLine by mutableStateOf(false); var maxLines by mutableStateOf(Int.MAX_VALUE); var minLines = 1; var inputType by mutableStateOf(InputType.TYPE_CLASS_TEXT); var imeOptions by mutableStateOf(0); var transformationMethod: android.text.method.TransformationMethod? by mutableStateOf(null); var filters: Array<out android.text.InputFilter> = emptyArray(); var typeface: android.graphics.Typeface? = null; var textAlignment = 0; var isCursorVisible = true; var letterSpacing = 0f; var includeFontPadding = true; var ellipsize: android.text.TextUtils.TruncateAt? = null; var privateImeOptions: String? = null; var highlightColor = 0; var isAllCaps = false; fun setRawInputType(t: Int) { inputType = t }; fun setShadowLayer(r: Float, x: Float, y: Float, c: Int) {}; fun setSelectAllOnFocus(b: Boolean) {}; fun setCompoundDrawables(a: Any?, b: Any?, c: Any?, d: Any?) {}; fun setLineSpacing(a: Float, b: Float) {}
    val selectionStart get() = value.selection.start; val selectionEnd get() = value.selection.end; fun length() = value.text.length
    fun setSelection(i: Int) { value = value.copy(selection = TextRange(i.coerceIn(0, value.text.length))) }; fun setSelection(a: Int, b: Int) { value = value.copy(selection = TextRange(a, b)) }; fun selectAll() = setSelection(0, value.text.length)
    fun setOnEditorActionListener(l: ((TextView, Int, android.view.KeyEvent?) -> Boolean)?) { action = l }
    internal fun onAfter(l: (CharSequence?) -> Unit) { after.add(l) }
    private fun tell() { for (l in after.toList()) l(value.text) }
    internal open val editable get() = false
    @Composable override fun Content(modifier: Modifier) {
        val d = LocalDensity.current; val fm = LocalFocusManager.current; val one = isSingleLine
        SideEffect { blur = { fm.clearFocus() } }
        val style = TextStyle(color = Color(color), fontSize = size.sp)
        val hidden = transformationMethod != null || inputType and InputType.TYPE_MASK_CLASS == 1 && inputType and InputType.TYPE_MASK_VARIATION == 128 || inputType and InputType.TYPE_MASK_CLASS == 2 && inputType and InputType.TYPE_MASK_VARIATION == 16
        val pad = with(d) { PaddingValues(paddingLeft.toDp(), paddingTop.toDp(), paddingRight.toDp(), paddingBottom.toDp()) }
        if (!editable) { Text(value.text, modifier.padding(pad), style = style, maxLines = if (one) 1 else maxLines); return }
        val cls = inputType and InputType.TYPE_MASK_CLASS; val v = inputType and InputType.TYPE_MASK_VARIATION; val act = imeOptions and EditorInfo.IME_MASK_ACTION
        fun go(a: Int) { if (action?.invoke(this, a, null) != true && a != EditorInfo.IME_ACTION_NEXT) fm.clearFocus() }
        BasicTextField(
            value, { n -> val max = filters.firstNotNullOfOrNull { (it as? android.text.InputFilter.LengthFilter)?.max }; if (max == null || n.text.length <= max || n.text.length < value.text.length) { val ch = n.text != value.text; value = n; if (ch) tell() } },
            modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focusNow(it.isFocused) }.onPreviewKeyEvent { e -> val k = arvio.compat.ui.androidKey(e); onKey?.invoke(this, k.keyCode, k) ?: false },
            enabled = isEnabled, textStyle = style, singleLine = one, maxLines = if (one) 1 else maxLines, cursorBrush = SolidColor(Color(color)),
            visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                capitalization = if (inputType and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0) KeyboardCapitalization.Characters else if (inputType and InputType.TYPE_TEXT_FLAG_CAP_WORDS != 0) KeyboardCapitalization.Words else if (inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES != 0) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
                autoCorrectEnabled = inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS == 0 && !hidden && v != 16,
                keyboardType = if (cls == 2) (if (hidden) KeyboardType.NumberPassword else KeyboardType.Number) else if (hidden) KeyboardType.Password else if (v == 16) KeyboardType.Uri else if (v == 32) KeyboardType.Email else KeyboardType.Text,
                imeAction = when (act) { EditorInfo.IME_ACTION_GO -> ImeAction.Go; EditorInfo.IME_ACTION_SEARCH -> ImeAction.Search; EditorInfo.IME_ACTION_SEND -> ImeAction.Send; EditorInfo.IME_ACTION_NEXT -> ImeAction.Next; EditorInfo.IME_ACTION_DONE -> ImeAction.Done; else -> ImeAction.Default }),
            keyboardActions = KeyboardActions(onDone = { go(6) }, onGo = { go(2) }, onNext = { go(5) }, onSearch = { go(3) }, onSend = { go(4) }),
            decorationBox = { f -> Box(Modifier.padding(pad), contentAlignment = if (gravity and 112 == 48) Alignment.TopStart else Alignment.CenterStart) { if (value.text.isEmpty() && hint != null) Text(hint.toString(), style = style.copy(color = Color(hintColor)), maxLines = if (one) 1 else maxLines); f() } })
    }
}
open class EditText(c: Context) : TextView(c) { override val editable get() = true }
open class ImageView(c: Context) : View(c) { enum class ScaleType { CENTER_CROP, FIT_CENTER, FIT_XY }; var scaleType = ScaleType.FIT_CENTER; fun setImageBitmap(b: android.graphics.Bitmap?) {} }
open class ProgressBar(c: Context) : View(c)
open class Button(c: Context) : TextView(c)
/** Short messages at the bottom of the screen; the app shell draws [current]. */
class Toast private constructor(val text: String, val long: Boolean) { fun show() { android.os.Handler().post { current = this; val me = this; android.os.Handler().postDelayed({ if (current === me) current = null }, if (long) 3500 else 2000) } }; fun cancel() { android.os.Handler().post { if (current === this) current = null } }; fun setGravity(a: Int, b: Int, c: Int) {}
    companion object { const val LENGTH_SHORT = 0; const val LENGTH_LONG = 1; var current: Toast? by mutableStateOf(null); fun makeText(c: Context?, s: CharSequence?, d: Int) = Toast(s?.toString().orEmpty(), d == 1); fun makeText(c: Context, r: Int, d: Int) = Toast(c.getString(r), d == 1) } }

package com.arflix.tv.ui.components.setup

import android.content.Context
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary

/** The text fields of the page that is shown, and which one has the keyboard. */
@Stable
internal class SetupInputs {
    private val views = HashMap<String, EditText>()

    /** The field that is being typed in. */
    var editing by mutableStateOf<String?>(null)
        private set

    internal fun register(id: String, view: EditText) {
        views[id] = view
    }

    internal fun forget(id: String, view: EditText) {
        if (views[id] === view) views.remove(id)
        if (editing == id) editing = null
    }

    internal fun focusChanged(id: String, hasFocus: Boolean) {
        if (hasFocus) editing = id else if (editing == id) editing = null
    }

    fun edit(id: String) {
        val view = views[id] ?: return
        view.post {
            view.requestFocus()
            view.setSelection(view.text.length)
            val keyboard = keyboard(view)
            if (keyboard?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT) != true) {
                @Suppress("DEPRECATION")
                keyboard?.showSoftInput(view, InputMethodManager.SHOW_FORCED)
            }
        }
    }

    fun close() {
        val view = views[editing] ?: return
        keyboard(view)?.hideSoftInputFromWindow(view.windowToken, 0)
        view.clearFocus()
        editing = null
    }

    private fun keyboard(view: EditText) = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
}

/**
 * The text of [field]. It is a native text field: with a remote the keyboard of many TVs only works
 * well with that. [onLeave] is called when the keyboard is done (null) or Up or Down leaves the field.
 */
@Composable
internal fun SetupTextInput(field: SetupField, inputs: SetupInputs, isLast: Boolean, onLeave: (SetupMove?) -> Unit, modifier: Modifier = Modifier) {
    val latestField by rememberUpdatedState(field)
    val latestLeave by rememberUpdatedState(onLeave)
    val id = remember { field.id }
    AndroidView(
        factory = { context ->
            EditText(context).apply {
                inputs.register(id, this)
                setTextColor(TextPrimary.toArgb())
                setHintTextColor(TextSecondary.copy(alpha = 0.55f).toArgb())
                hint = field.hint
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                background = null
                gravity = if (field.multiline) Gravity.TOP or Gravity.START else Gravity.CENTER_VERTICAL or Gravity.START
                setPadding(0, 0, 0, 0)
                isSingleLine = !field.multiline
                maxLines = if (field.multiline) 3 else 1
                imeOptions = (if (isLast) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT) or EditorInfo.IME_FLAG_NO_EXTRACT_UI
                showText(field)
                setText(field.value)
                doAfterTextChanged { latestField.onChange(it?.toString().orEmpty()) }
                setOnFocusChangeListener { _, hasFocus -> inputs.focusChanged(id, hasFocus) }
                setOnKeyListener { _, keyCode, event ->
                    val move = when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> SetupMove.UP
                        KeyEvent.KEYCODE_DPAD_DOWN -> SetupMove.DOWN
                        else -> return@setOnKeyListener false
                    }
                    if (event.action == KeyEvent.ACTION_DOWN) latestLeave(move)
                    true
                }
                setOnEditorActionListener { _, action, _ ->
                    val done = action == EditorInfo.IME_ACTION_DONE || action == EditorInfo.IME_ACTION_NEXT
                    if (done) latestLeave(null)
                    done
                }
            }
        },
        modifier = modifier.testTag("setup_field_$id"),
        onRelease = { inputs.forget(id, it) },
        update = { view ->
            view.showText(field)
            if (view.text?.toString().orEmpty() != field.value) {
                view.setText(field.value)
                view.setSelection(view.text.length)
            }
        },
    )
}

/** Whether the keyboard is on the screen; the one of some TVs floats and takes no room. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun keyboardIsOpen(): Boolean = WindowInsets.isImeVisible || WindowInsets.ime.getBottom(LocalDensity.current) > 0

/** Dots or plain text, and the keyboard that fits what is typed. */
private fun EditText.showText(field: SetupField) {
    val variation = when {
        field.hidden -> InputType.TYPE_TEXT_VARIATION_PASSWORD
        field.kind == SetupTextKind.ADDRESS -> InputType.TYPE_TEXT_VARIATION_URI
        // No suggestions and no capital letters in a name or password someone has to type exactly.
        else -> InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }
    val type = if (field.kind == SetupTextKind.NUMBER) InputType.TYPE_CLASS_NUMBER
        else InputType.TYPE_CLASS_TEXT or variation or if (field.multiline) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
    if (inputType == type) return
    val cursor = selectionEnd
    inputType = type
    transformationMethod = if (field.hidden) PasswordTransformationMethod.getInstance() else null
    if (cursor in 0..text.length) setSelection(cursor)
}

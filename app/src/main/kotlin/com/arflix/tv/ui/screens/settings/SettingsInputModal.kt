package com.arflix.tv.ui.screens.settings

import android.content.Context
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.server.PhoneInputServer
import com.arflix.tv.ui.components.PhoneInputButton
import com.arflix.tv.ui.components.PhoneInputPanel
import com.arflix.tv.ui.focus.isRtlLayout
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType
import com.arflix.tv.util.tr

/**
 * Data class for input field
 */
data class InputField(
    val label: String,
    val value: String,
    val placeholder: String = "",
    val helper: String = "",
    val isSecret: Boolean = false,
    val singleLine: Boolean = true,
    // Digits-only field (port, connection count): TV keyboard opens as a number pad.
    val numeric: Boolean = false,
    val onValueChange: (String) -> Unit
)

data class ToggleField(
    val label: String,
    val value: Boolean,
    val onValueChange: (Boolean) -> Unit
)

/**
 * Input modal for text entry (custom addon URL, API keys, etc.)
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InputModalLegacy(
    title: String,
    fields: List<InputField>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isRtl = isRtlLayout()
    // Track which element is focused: 0 to fields.size-1 = text fields, fields.size = paste button, fields.size+1 = cancel, fields.size+2 = confirm
    var focusedIndex by remember { mutableIntStateOf(0) } // Start on first text field
    val totalItems = fields.size + 3 // fields + paste + cancel + confirm

    // Create focus requesters for each text field
    val fieldFocusRequesters = remember { fields.map { FocusRequester() } }

    // Clipboard manager for paste functionality
    val clipboardManager = LocalClipboardManager.current

    // Request focus on first field when modal opens
    LaunchedEffect(Unit) {
        if (fieldFocusRequesters.isNotEmpty()) {
            fieldFocusRequesters[0].requestFocus()
        }
    }

    // Request focus when focusedIndex changes to a text field
    LaunchedEffect(focusedIndex) {
        if (focusedIndex < fields.size && focusedIndex >= 0) {
            fieldFocusRequesters[focusedIndex].requestFocus()
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler {
            onDismiss()
        }
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .width(550.dp)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(32.dp)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key.mirrorHorizontalForRtl(isRtl)) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionUp -> {
                                    if (focusedIndex > 0) {
                                        focusedIndex--
                                    }
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (focusedIndex < totalItems - 1) {
                                        focusedIndex++
                                    }
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (focusedIndex == fields.size + 2) {
                                        focusedIndex = fields.size + 1
                                    }
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (focusedIndex == fields.size + 1) {
                                        focusedIndex = fields.size + 2
                                    }
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    when {
                                        focusedIndex == fields.size -> {
                                            val clipboardText = clipboardManager.getText()?.text
                                            // Paste into URL field (index 1) when available
                                            val targetIndex = if (fields.size > 1) 1 else 0
                                            if (clipboardText != null && fields.size > targetIndex) {
                                                fields[targetIndex].onValueChange(clipboardText)
                                            }
                                            true
                                        }
                                        focusedIndex == fields.size + 1 -> {
                                            onDismiss()
                                            true
                                        }
                                        focusedIndex == fields.size + 2 -> {
                                            onConfirm()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                else -> false
                            }
                        } else false
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            Text(
                text = title,
                style = ArflixTypography.sectionTitle,
                color = TextPrimary,
                modifier = Modifier.padding(bottom = 24.dp)
            )

            // Input fields
            fields.forEachIndexed { index, field ->
                val isFocused = focusedIndex == index

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = field.label,
                        style = ArflixTypography.caption,
                        color = if (isFocused) Pink else TextSecondary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    androidx.compose.material3.TextField(
                        value = field.value,
                        onValueChange = field.onValueChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                text = stringResource(R.string.settings_enter_field, field.label.lowercase()),
                                color = TextSecondary.copy(alpha = 0.5f)
                            )
                        },
                        textStyle = ArflixTypography.body.copy(color = TextPrimary),
                        colors = androidx.compose.material3.TextFieldDefaults.colors(
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = Color.White.copy(alpha = 0.1f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                            focusedIndicatorColor = Pink,
                            unfocusedIndicatorColor = Color.Transparent,
                            cursorColor = Pink
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(fieldFocusRequesters[index])
                            .border(
                                width = if (isFocused) 2.dp else 1.dp,
                                color = if (isFocused) resolveAccentColor(fallback = Pink) else Color.White.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(8.dp)
                            )
                    )
                }

                if (index < fields.size - 1) {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Paste button
            val isPasteFocused = focusedIndex == fields.size
            val pasteFocusRingColor = resolveAccentColor(fallback = Pink)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = if (isPasteFocused) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(8.dp)
                    )
                    .border(
                        width = if (isPasteFocused) 2.dp else 0.dp,
                        color = if (isPasteFocused) pasteFocusRingColor else Color.Transparent,
                        shape = RoundedCornerShape(8.dp)
                    )
                    .padding(vertical = 12.dp, horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ContentPaste,
                    contentDescription = stringResource(R.string.settings_cd_paste),
                    tint = if (isPasteFocused) Pink else TextSecondary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_paste_from_clipboard),
                    style = ArflixTypography.button,
                    color = if (isPasteFocused) Pink else TextSecondary
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Buttons row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Cancel button
                val isCancelFocused = focusedIndex == fields.size + 1
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            color = if (isCancelFocused) Color.White.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (isCancelFocused) 2.dp else 0.dp,
                            color = if (isCancelFocused) Pink else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Cancel"),
                        style = ArflixTypography.button,
                        color = if (isCancelFocused) TextPrimary else TextSecondary
                    )
                }

                // Confirm button
                val isConfirmFocused = focusedIndex == fields.size + 2
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            color = if (isConfirmFocused) SuccessGreen else Pink.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(8.dp)
                        )
                        .border(
                            width = if (isConfirmFocused) 2.dp else 0.dp,
                            color = if (isConfirmFocused) SuccessGreen.copy(alpha = 0.5f) else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Confirm"),
                        style = ArflixTypography.button,
                        color = Color.White
                    )
                }
            }

            // Hint text, only for a remote
            if (!LocalDeviceType.current.isTouchDevice()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.settings_hint_enter_dpad),
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.5f)
                )
            }
            }
        }
    }
}

/**
 * TV IME-safe input modal.
 * - D-pad navigation is handled by the dialog container
 * - Keyboard opens only on OK/Click on a field
 * - Back closes the keyboard first (doesn't dismiss), second Back dismisses
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun InputModal(
    title: String,
    supportingText: String? = null,
    fields: List<InputField>,
    toggleFields: List<ToggleField> = emptyList(),
    // On a TV: a "Use your phone" button beside Paste reveals a QR code to fill the fields from the phone.
    phoneInput: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isRtl = isRtlLayout()
    if (LocalDeviceType.current.isTouchDevice()) {
        MobileConnectionForm(title, supportingText, fields, toggleFields, onConfirm, onDismiss)
        return
    }
    var focusedIndex by remember(title, fields.size) { mutableIntStateOf(0) }
    // The paste row holds "Use your phone" on its right; Left/Right move between the two.
    val phoneEnabled = phoneInput && fields.isNotEmpty()
    var phoneSlotFocused by remember(title) { mutableStateOf(false) }
    var phoneRevealed by remember(title) { mutableStateOf(false) }
    var lastFocusedFieldIndex by remember(title, fields.size) { mutableStateOf<Int?>(null) }
    val totalItems = fields.size + toggleFields.size + 3 // inputs + toggles + paste + cancel + confirm
    val isTouchDevice = LocalDeviceType.current.isTouchDevice()
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val maxDialogHeight = (screenHeightDp * 0.88f).coerceAtMost(if (isTouchDevice) 620.dp else 660.dp)

    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val view = LocalView.current
    val modalFocusRequester = remember { FocusRequester() }
    val formScrollState = rememberScrollState()

    val editTextRefs = remember { MutableList<EditText?>(fields.size) { null } }

    fun anyEditTextFocused(): Boolean = editTextRefs.any { it?.hasFocus() == true }

    fun pasteTargetIndex(): Int {
        if (focusedIndex in 0 until fields.size) return focusedIndex
        lastFocusedFieldIndex?.takeIf { it in 0 until fields.size }?.let { return it }
        return fields.indexOfFirst { field ->
            field.label.contains("url", ignoreCase = true) ||
                field.label.contains("server", ignoreCase = true) ||
                field.label.contains("host", ignoreCase = true)
        }.takeIf { it >= 0 } ?: if (fields.size > 1) 1 else 0
    }

    fun pasteClipboardIntoTarget() {
        val clipboardText = clipboardManager.getText()?.text ?: return
        val targetIndex = pasteTargetIndex()
        val target = fields.getOrNull(targetIndex) ?: return
        target.onValueChange(clipboardText)
        editTextRefs.getOrNull(targetIndex)?.let { edit ->
            edit.setText(clipboardText)
            edit.setSelection(edit.text?.length ?: 0)
            edit.clearFocus()
        }
        modalFocusRequester.requestFocus()
    }

    fun hideKeyboardAll() {
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        editTextRefs.forEach { edit ->
            if (edit != null) {
                imm?.hideSoftInputFromWindow(edit.windowToken, 0)
                edit.clearFocus()
                // A closed field may not take focus again on its own: when Android hands focus to
                // "the first focusable view" after clearFocus(), that used to be another field and
                // made Up/Down jump around. Only showKeyboardFor() opens a field.
                edit.isFocusable = false
                edit.isFocusableInTouchMode = false
                runCatching { imm?.restartInput(edit) }
            }
        }
        runCatching { modalFocusRequester.requestFocus() }
    }

    // Snapshot of what the dialog opened with, so Back can tell whether anything would be lost.
    val initialValues = remember(title) { fields.map { it.value } + toggleFields.map { it.value.toString() } }
    fun hasUnsavedChanges(): Boolean =
        (fields.map { it.value } + toggleFields.map { it.value.toString() }) != initialValues
    var confirmDiscard by remember(title) { mutableStateOf(false) }
    var discardFocused by remember(title) { mutableStateOf(false) }

    // Back, a click outside or the system dismiss: never throw typed input away silently.
    fun requestClose() {
        hideKeyboardAll()
        if (hasUnsavedChanges()) {
            discardFocused = false
            confirmDiscard = true
        } else {
            onDismiss()
        }
    }

    // A key can reach both the field's own key listener and the dialog's handler; act on it once.
    val lastNavKey = remember { longArrayOf(Long.MIN_VALUE, 0L) }
    fun alreadyHandled(eventTime: Long, keyCode: Int): Boolean {
        if (lastNavKey[0] == eventTime && lastNavKey[1] == keyCode.toLong()) return true
        lastNavKey[0] = eventTime
        lastNavKey[1] = keyCode.toLong()
        return false
    }

    fun showKeyboardFor(index: Int) {
        val edit = editTextRefs.getOrNull(index) ?: return
        val imm = context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        edit.isFocusable = true
        edit.isFocusableInTouchMode = true
        edit.post {
            edit.requestFocus()
            // Type after what's already there, not in front of it.
            edit.setSelection(edit.text?.length ?: 0)
            val shown = imm?.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT) ?: false
            if (!shown) imm?.showSoftInput(edit, InputMethodManager.SHOW_FORCED)
        }
    }

    // Keyboard "Next"/Enter in a field: straight into the next field with the keyboard open;
    // after the last field the keyboard closes and Save is highlighted.
    fun advanceFrom(index: Int) {
        phoneSlotFocused = false
        if (index < fields.size - 1) {
            hideKeyboardAll()
            focusedIndex = index + 1
            showKeyboardFor(index + 1)
        } else {
            hideKeyboardAll()
            focusedIndex = fields.size + toggleFields.size + 2
        }
    }

    fun moveFocus(delta: Int) {
        phoneSlotFocused = false
        val target = (focusedIndex + delta).coerceIn(0, totalItems - 1)
        if (target != focusedIndex) {
            if (anyEditTextFocused()) hideKeyboardAll()
            focusedIndex = target
        }
    }

    LaunchedEffect(title, fields.size) {
        // Ensure D-pad events always start from the dialog on all TV devices.
        modalFocusRequester.requestFocus()
    }

    // Auto-scroll the form so the focused field stays in view when D-pad navigates.
    // Each field is ~86dp tall (label 22dp + spacer 6dp + edittext 48dp + spacing 12dp).
    // Scroll so the focused field stays in view. Distribute proportionally across the actual
    // scroll range so the calculation works at any screen density and form height.
    LaunchedEffect(focusedIndex) {
        if (focusedIndex in 0 until fields.size) {
            lastFocusedFieldIndex = focusedIndex
            val maxScroll = formScrollState.maxValue
            if (maxScroll > 0 && fields.size > 1) {
                val targetScroll = (focusedIndex.toFloat() / (fields.size - 1) * maxScroll).toInt()
                runCatching { formScrollState.animateScrollTo(targetScroll) }
            }
        } else if (focusedIndex >= fields.size) {
            // Focused on paste/cancel/confirm — scroll form to end so it's not blocking
            runCatching { formScrollState.animateScrollTo(formScrollState.maxValue) }
        }
    }

    com.arflix.tv.ui.theme.MotionDialog(
        onDismissRequest = { if (confirmDiscard) confirmDiscard = false else requestClose() },
        properties = androidx.compose.ui.window.DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        BackHandler {
            if (confirmDiscard) confirmDiscard = false else requestClose()
        }
        ModalScrim(
            onDismiss = { if (confirmDiscard) confirmDiscard = false else requestClose() }
        ) {
            Column(
                modifier = Modifier
                    .then(
                        if (isTouchDevice) Modifier.fillMaxWidth(0.92f).widthIn(max = 640.dp)
                        else Modifier.width(620.dp)
                    )
                    .navigationBarsPadding()
                    .imePadding()
                    .heightIn(max = maxDialogHeight)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                    .padding(horizontal = if (isTouchDevice) 16.dp else 20.dp, vertical = 18.dp)
                    .focusRequester(modalFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && confirmDiscard) {
                            // "Discard your changes?" is up: Left/Right pick, OK acts, Back keeps editing.
                            when (event.key.mirrorHorizontalForRtl(isRtl)) {
                                Key.DirectionLeft -> discardFocused = false
                                Key.DirectionRight -> discardFocused = true
                                Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                                    confirmDiscard = false
                                    if (discardFocused) onDismiss()
                                }
                                Key.Back, Key.Escape -> confirmDiscard = false
                                else -> Unit
                            }
                            true
                        } else if (event.type == KeyEventType.KeyDown) {
                            if (alreadyHandled(event.nativeKeyEvent.eventTime, event.nativeKeyEvent.keyCode)) return@onPreviewKeyEvent true
                            when (event.key.mirrorHorizontalForRtl(isRtl)) {
                                Key.Back, Key.Escape -> {
                                    // First Back closes the keyboard / leaves the field, the next one asks
                                    // before throwing typed input away.
                                    if (anyEditTextFocused()) hideKeyboardAll() else requestClose()
                                    true
                                }
                                Key.DirectionUp -> {
                                    moveFocus(-1)
                                    true
                                }
                                Key.DirectionDown -> {
                                    moveFocus(1)
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (phoneEnabled && focusedIndex == fields.size + toggleFields.size) phoneSlotFocused = false
                                    if (focusedIndex == fields.size + toggleFields.size + 2) focusedIndex = fields.size + toggleFields.size + 1
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (phoneEnabled && focusedIndex == fields.size + toggleFields.size) phoneSlotFocused = true
                                    if (focusedIndex == fields.size + toggleFields.size + 1) focusedIndex = fields.size + toggleFields.size + 2
                                    true
                                }
                                Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                                    when {
                                        focusedIndex in 0 until fields.size -> {
                                            // Enter while typing in a one-line field moves on; otherwise OK opens the field.
                                            if (anyEditTextFocused() && event.key != Key.DirectionCenter &&
                                                fields[focusedIndex].singleLine
                                            ) advanceFrom(focusedIndex) else showKeyboardFor(focusedIndex)
                                            true
                                        }
                                        focusedIndex in fields.size until (fields.size + toggleFields.size) -> {
                                            val toggle = toggleFields[focusedIndex - fields.size]
                                            toggle.onValueChange(!toggle.value)
                                            true
                                        }
                                        focusedIndex == fields.size + toggleFields.size -> {
                                            if (phoneEnabled && phoneSlotFocused) phoneRevealed = !phoneRevealed
                                            else pasteClipboardIntoTarget()
                                            true
                                        }
                                        focusedIndex == fields.size + toggleFields.size + 1 -> {
                                            hideKeyboardAll()
                                            onDismiss()
                                            true
                                        }
                                        focusedIndex == fields.size + toggleFields.size + 2 -> {
                                            hideKeyboardAll()
                                            onConfirm()
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                else -> false
                            }
                        } else false
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Text(
                    text = if (LocalDeviceType.current.isTouchDevice()) {
                        stringResource(R.string.settings_modal_hint_touch)
                    } else {
                        stringResource(R.string.settings_modal_hint_tv)
                    },
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.75f),
                    modifier = Modifier.padding(top = 2.dp, bottom = if (supportingText == null) 12.dp else 4.dp)
                )
                if (supportingText != null) {
                    Text(
                        text = supportingText,
                        style = ArflixTypography.caption,
                        color = TextSecondary.copy(alpha = 0.68f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                }
                // On a TV, once "Use your phone" is chosen: fill these fields from the phone.
                // An empty phone field leaves the TV's as it is.
                if (phoneEnabled && phoneRevealed) {
                    PhoneInputPanel(
                        title = title,
                        fields = fields.map { PhoneInputServer.Field(it.label, it.value, it.isSecret, !it.singleLine) },
                        onValues = { values ->
                            values.forEachIndexed { i, v -> if (v.isNotEmpty()) fields.getOrNull(i)?.onValueChange?.invoke(v) }
                        },
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(formScrollState)
                ) {
                    fields.forEachIndexed { index, field ->
                        val isFocused = focusedIndex == index

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .background(
                                            if (isFocused) Pink.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f),
                                            RoundedCornerShape(12.dp)
                                        )
                                        .border(
                                            1.dp,
                                            if (isFocused) Pink else Color.White.copy(alpha = 0.12f),
                                            RoundedCornerShape(12.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${index + 1}",
                                        style = ArflixTypography.caption,
                                        color = if (isFocused) Pink else TextSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = field.label,
                                    style = ArflixTypography.caption,
                                    color = if (isFocused) Pink else TextSecondary
                                )
                            }
                            if (field.helper.isNotBlank()) {
                                Text(
                                    text = field.helper,
                                    style = ArflixTypography.caption.copy(fontSize = 12.sp),
                                    color = TextSecondary.copy(alpha = 0.68f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 30.dp, bottom = 6.dp)
                                )
                            }

                            val enterFieldHint = stringResource(R.string.settings_input_hint_enter, field.label)
                            val regexFieldFocusColor = resolveAccentColor(fallback = Pink)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                    .border(
                                        width = if (isFocused) 2.dp else 1.dp,
                                        color = if (isFocused) regexFieldFocusColor else Color.White.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .padding(2.dp)
                            ) {
                                AndroidView(
                                    factory = { ctx ->
                                        EditText(ctx).apply {
                                            editTextRefs[index] = this
                                            setText(field.value)
                                            setTextColor(android.graphics.Color.WHITE)
                                            setHintTextColor(android.graphics.Color.GRAY)
                                            hint = field.placeholder.ifBlank { enterFieldHint }
                                            textSize = 16f
                                            background = null
                                            setPadding(20, 14, 20, 14)
                                            isSingleLine = field.singleLine
                                            setHorizontallyScrolling(field.singleLine)
                                            minLines = if (field.singleLine) 1 else 3
                                            maxLines = if (field.singleLine) 1 else 5
                                            // Not focusable until OK opens it (see hideKeyboardAll / showKeyboardFor).
                                            isFocusable = false
                                            isFocusableInTouchMode = false
                                            setOnClickListener {
                                                focusedIndex = index
                                                showKeyboardFor(index)
                                            }
                                            if (field.singleLine) {
                                                // The keyboard's action key says "Next" and moves on; the last field says "Done".
                                                imeOptions = (if (index < fields.size - 1) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE) or
                                                    EditorInfo.IME_FLAG_NO_EXTRACT_UI
                                            } else {
                                                imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
                                            }

                                            val isPasswordField = field.isSecret || field.label.contains("password", ignoreCase = true)
                                            val isLikelyUrlField =
                                                field.label.contains("url", ignoreCase = true) ||
                                                    field.label.contains("m3u", ignoreCase = true) ||
                                                    field.label.contains("epg", ignoreCase = true) ||
                                                    field.label.contains("server", ignoreCase = true)
                                            inputType = if (field.numeric) {
                                                InputType.TYPE_CLASS_NUMBER
                                            } else if (isPasswordField) {
                                                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                                            } else if (isLikelyUrlField) {
                                                (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) or
                                                    if (field.singleLine) 0 else InputType.TYPE_TEXT_FLAG_MULTI_LINE
                                            } else {
                                                InputType.TYPE_CLASS_TEXT or
                                                    if (field.singleLine) 0 else InputType.TYPE_TEXT_FLAG_MULTI_LINE
                                            }
                                            if (isPasswordField) {
                                                transformationMethod = PasswordTransformationMethod.getInstance()
                                            }

                                            doAfterTextChanged { editable ->
                                                field.onValueChange(editable?.toString() ?: "")
                                            }

                                            // Sync Compose focusedIndex when this EditText gains native focus
                                            // (prevents Bug 25: clicking one field opens another)
                                            setOnFocusChangeListener { _, hasFocus ->
                                                if (hasFocus && focusedIndex != index) {
                                                    focusedIndex = index
                                                }
                                                if (hasFocus) {
                                                    lastFocusedFieldIndex = index
                                                }
                                            }

                                            // Forward D-pad events to Compose navigation instead of letting EditText consume them
                                            setOnKeyListener { _, keyCode, event ->
                                                if (event.action == android.view.KeyEvent.ACTION_DOWN) {
                                                    when (keyCode) {
                                                        android.view.KeyEvent.KEYCODE_DPAD_DOWN,
                                                        android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                                            if (!alreadyHandled(event.eventTime, keyCode)) {
                                                                focusedIndex = index
                                                                moveFocus(if (keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) 1 else -1)
                                                                hideKeyboardAll()
                                                            }
                                                            true
                                                        }
                                                        android.view.KeyEvent.KEYCODE_BACK -> {
                                                            // Keyboard already closed by the IME's own Back: leave the field, keep the text.
                                                            alreadyHandled(event.eventTime, keyCode)
                                                            hideKeyboardAll()
                                                            true
                                                        }
                                                        android.view.KeyEvent.KEYCODE_ENTER,
                                                        android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                                                            if (!field.singleLine) return@setOnKeyListener false
                                                            if (!alreadyHandled(event.eventTime, keyCode)) advanceFrom(index)
                                                            true
                                                        }
                                                        else -> false
                                                    }
                                                } else false
                                            }

                                            setOnEditorActionListener { _, actionId, _ ->
                                                when (actionId) {
                                                    EditorInfo.IME_ACTION_NEXT,
                                                    EditorInfo.IME_ACTION_DONE,
                                                    EditorInfo.IME_ACTION_GO,
                                                    EditorInfo.IME_NULL -> {
                                                        advanceFrom(index)
                                                        true
                                                    }
                                                    else -> false
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    update = { editText ->
                                        editText.hint = field.placeholder.ifBlank { enterFieldHint }
                                        val current = editText.text?.toString().orEmpty()
                                        if (current != field.value) {
                                            editText.setText(field.value)
                                            editText.setSelection(field.value.length)
                                        }
                                    }
                                )
                            }

                            if (index < fields.size - 1) {
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        }
                    }
                }
                if (toggleFields.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    toggleFields.forEachIndexed { toggleIndex, toggle ->
                        val absoluteIndex = fields.size + toggleIndex
                        val isFocused = focusedIndex == absoluteIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                .border(
                                    width = if (isFocused) 2.dp else 1.dp,
                                    color = if (isFocused) resolveAccentColor(fallback = Pink) else Color.White.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { toggle.onValueChange(!toggle.value) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = toggle.label,
                                style = ArflixTypography.caption,
                                color = if (isFocused) Pink else TextSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(24.dp)
                                    .background(
                                        color = if (toggle.value) SuccessGreen else Color.White.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(3.dp),
                                contentAlignment = if (toggle.value) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Box(modifier = Modifier.size(18.dp).background(color = Color.White, shape = RoundedCornerShape(12.dp)))
                            }
                        }
                        if (toggleIndex < toggleFields.size - 1) {
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))

                val isPasteRowFocused = focusedIndex == fields.size + toggleFields.size
                val isPasteFocused = isPasteRowFocused && !(phoneEnabled && phoneSlotFocused)
                val fieldFallbackLabel = stringResource(R.string.settings_field_fallback)
                val pasteTargetLabel = fields.getOrNull(pasteTargetIndex())
                    ?.label
                    ?.substringBefore("(")
                    ?.trim()
                    ?.ifBlank { fieldFallbackLabel }
                    ?: fieldFallbackLabel
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            color = if (isPasteFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .border(
                            width = 1.dp,
                            color = if (isPasteFocused) Color.White else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable {
                            pasteClipboardIntoTarget()
                        }
                        .padding(vertical = 11.dp, horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentPaste,
                        contentDescription = stringResource(R.string.settings_cd_paste),
                        tint = if (isPasteFocused) Color.Black else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_paste_into, pasteTargetLabel),
                        style = ArflixTypography.button,
                        color = if (isPasteFocused) Color.Black else Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (phoneEnabled) {
                    PhoneInputButton(
                        revealed = phoneRevealed,
                        onClick = { phoneRevealed = !phoneRevealed },
                        focused = isPasteRowFocused && phoneSlotFocused
                    )
                }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (confirmDiscard) InputModalDiscardPrompt(
                    discardFocused = discardFocused,
                    onKeepEditing = { confirmDiscard = false },
                    onDiscard = {
                        confirmDiscard = false
                        onDismiss()
                    }
                ) else Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    val isCancelFocused = focusedIndex == fields.size + toggleFields.size + 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                color = if (isCancelFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isCancelFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                hideKeyboardAll()
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Cancel"),
                            style = ArflixTypography.button,
                            color = if (isCancelFocused) Color.Black else Color.White
                        )
                    }

                    val isConfirmFocused = focusedIndex == fields.size + toggleFields.size + 2
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                color = if (isConfirmFocused) Color.White else Color.Black.copy(alpha = 0.82f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .border(
                                width = 1.dp,
                                color = if (isConfirmFocused) Color.White else Color.White.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable {
                                hideKeyboardAll()
                                onConfirm()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = tr("Confirm"),
                            style = ArflixTypography.button,
                            color = if (isConfirmFocused) Color.Black else Color.White
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (LocalDeviceType.current.isTouchDevice()) stringResource(R.string.settings_modal_footer_touch) else stringResource(R.string.settings_modal_footer_tv),
                    style = ArflixTypography.caption,
                    color = TextSecondary.copy(alpha = 0.56f)
                    )
            }
        }
    }
}

/** "Discard your changes?" in place of Cancel/Confirm; the dialog's key handler drives it on a TV. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InputModalDiscardPrompt(
    discardFocused: Boolean,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.settings_discard_changes_title),
            style = ArflixTypography.button,
            color = TextPrimary,
            modifier = Modifier.padding(bottom = 10.dp)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                Triple(stringResource(R.string.settings_keep_editing), !discardFocused, onKeepEditing),
                Triple(stringResource(R.string.settings_discard), discardFocused, onDiscard)
            ).forEach { (label, focused, action) ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (focused) Color.White else Color.Black.copy(alpha = 0.82f), RoundedCornerShape(12.dp))
                        .border(1.dp, if (focused) Color.White else Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                        .clickable { action() }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = label, style = ArflixTypography.button, color = if (focused) Color.Black else Color.White)
                }
            }
        }
    }
}

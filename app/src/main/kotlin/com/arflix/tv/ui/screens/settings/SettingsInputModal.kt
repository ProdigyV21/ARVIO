package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.ui.components.setup.SetupButton
import com.arflix.tv.ui.components.setup.SetupField
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.components.setup.SetupMood
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupPhoneCard
import com.arflix.tv.ui.components.setup.SetupRow
import com.arflix.tv.ui.components.setup.SetupScreen
import com.arflix.tv.ui.components.setup.SetupTextKind
import com.arflix.tv.ui.components.setup.SINGLE_PAGE
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalDeviceType

data class InputField(
    val label: String,
    val value: String,
    val placeholder: String = "",
    val helper: String = "",
    val isSecret: Boolean = false,
    val singleLine: Boolean = true,
    // Digits-only field (port, connection count): the keyboard opens as a number pad.
    val numeric: Boolean = false,
    val onValueChange: (String) -> Unit
)

data class ToggleField(
    val label: String,
    val value: Boolean,
    val onValueChange: (Boolean) -> Unit
)

/** One page to type in, in the look of the step-by-step forms. Leaving it asks first when something was typed. */
@Composable
internal fun InputModal(
    title: String,
    supportingText: String? = null,
    fields: List<InputField>,
    toggleFields: List<ToggleField> = emptyList(),
    /** What was wrong with the last try. */
    problem: String? = null,
    /** What was typed is being checked. */
    busy: Boolean = false,
    saveLabel: String = stringResource(R.string.save),
    onRemove: (() -> Unit)? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val touch = LocalDeviceType.current.isTouchDevice()
    val inputs = remember { SetupInputs() }
    val clipboard = LocalClipboardManager.current
    val typed = fields.map { it.value } + toggleFields.map { it.value.toString() }
    val opened = remember { typed }
    var leaving by remember { mutableStateOf(false) }
    val back: () -> Unit = {
        // An open keyboard takes the first Back itself, so this one is meant for the page.
        inputs.close()
        when {
            leaving -> leaving = false
            typed != opened -> leaving = true
            else -> onDismiss()
        }
    }
    MotionDialog(
        onDismissRequest = back,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val page = when {
            leaving -> SetupPage(
                id = "leave", label = "", step = SINGLE_PAGE,
                title = stringResource(R.string.settings_discard_changes_title),
                buttons = listOf(
                    SetupButton("stay", stringResource(R.string.settings_keep_editing), main = true) { leaving = false },
                    SetupButton("discard", stringResource(R.string.settings_discard), onClick = onDismiss),
                ),
            )
            busy -> SetupPage(
                id = "busy", label = "", step = SINGLE_PAGE, title = title, mood = SetupMood.BUSY,
                buttons = listOf(SetupButton("cancel", stringResource(R.string.cancel), onClick = onDismiss)),
            )
            else -> SetupPage(
                id = "fields", label = "", step = SINGLE_PAGE, title = title,
                mood = if (problem == null) SetupMood.NONE else SetupMood.PROBLEM,
                about = problem ?: supportingText.orEmpty(),
                fields = fields.mapIndexed { index, field ->
                    SetupField(
                        id = "field$index", label = field.label, value = field.value, hint = field.placeholder,
                        kind = when {
                            field.numeric -> SetupTextKind.NUMBER
                            "://" in field.placeholder -> SetupTextKind.ADDRESS
                            else -> SetupTextKind.TEXT
                        },
                        hidden = field.isSecret, multiline = !field.singleLine, help = field.helper, onChange = field.onValueChange,
                    )
                },
                rows = toggleFields.mapIndexed { index, toggle ->
                    SetupRow.Switch("switch$index", toggle.label, toggle.value) { toggle.onValueChange(!toggle.value) }
                },
                buttons = listOfNotNull(
                    SetupButton("save", saveLabel, main = true) {
                        inputs.close()
                        onConfirm()
                    },
                    // A phone pastes in the field itself.
                    fields.singleOrNull()?.takeIf { !touch && clipboard.hasText() }?.let { field ->
                        SetupButton("paste", stringResource(R.string.setup_paste)) { field.onValueChange(clipboard.getText()?.text.orEmpty().trim()) }
                    },
                    onRemove?.let { SetupButton("remove", stringResource(R.string.delete), onClick = it) },
                ),
            )
        }
        SetupScreen(
            page = page,
            touch = touch,
            inputs = inputs,
            onBack = back,
            backLabel = stringResource(R.string.back),
            side = if (touch) null else { modifier ->
                SetupPhoneCard(page = page, messageLabel = null, onMessage = { false }, modifier = modifier)
            },
        )
    }
}

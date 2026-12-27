package com.arflix.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.arflix.tv.R
import com.arflix.tv.data.model.QualityFilterConfig
import com.arflix.tv.ui.components.setup.SetupButton
import com.arflix.tv.ui.components.setup.SetupInputs
import com.arflix.tv.ui.components.setup.SetupPage
import com.arflix.tv.ui.components.setup.SetupRow
import com.arflix.tv.ui.components.setup.SetupScreen
import com.arflix.tv.ui.components.setup.SINGLE_PAGE
import com.arflix.tv.ui.theme.MotionDialog
import com.arflix.tv.util.LocalDeviceType

/** The filters that hide sources on this device; one opens to change it, switch it off or remove it. */
@Composable
internal fun QualityFiltersModal(
    filters: List<QualityFilterConfig>,
    /** Saves a new filter (no id) or a changed one; false when the text can't be used. */
    onSave: (id: String?, name: String, pattern: String, on: Boolean) -> Boolean,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf<QualityFilterDraft?>(null) }
    val inputs = remember { SetupInputs() }
    MotionDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        SetupScreen(
            page = SetupPage(
                id = "filters-${filters.size}", label = "", step = SINGLE_PAGE,
                title = stringResource(R.string.setting_hide_qualities),
                about = stringResource(if (filters.isEmpty()) R.string.quality_filter_none else R.string.quality_filter_about),
                rows = filters.map { filter ->
                    SetupRow.Choice(
                        filter.id, filter.deviceName.ifBlank { filter.regexPattern },
                        stringResource(if (filter.enabled) R.string.on else R.string.off),
                    ) { editing = QualityFilterDraft(filter.id, filter.deviceName, filter.regexPattern) }
                },
                buttons = listOf(
                    SetupButton("add", stringResource(R.string.settings_add_filter), main = filters.isEmpty()) { editing = QualityFilterDraft(null, "", "") },
                    SetupButton("done", stringResource(R.string.setup_done), main = filters.isNotEmpty(), onClick = onDismiss),
                ),
            ),
            touch = LocalDeviceType.current.isTouchDevice(),
            inputs = inputs,
            onBack = onDismiss,
            backLabel = stringResource(R.string.back),
            hasFocus = editing == null,
        )
    }
    editing?.let { draft ->
        QualityFilterForm(
            draft = draft,
            enabled = filters.firstOrNull { it.id == draft.id }?.enabled,
            onSave = onSave,
            onDelete = onDelete,
            onClose = { editing = null },
        )
    }
}

private class QualityFilterDraft(val id: String?, val name: String, val pattern: String)

@Composable
private fun QualityFilterForm(
    draft: QualityFilterDraft,
    /** Null for a new filter. */
    enabled: Boolean?,
    onSave: (id: String?, name: String, pattern: String, on: Boolean) -> Boolean,
    onDelete: (String) -> Unit,
    onClose: () -> Unit,
) {
    var name by remember { mutableStateOf(draft.name) }
    var pattern by remember { mutableStateOf(draft.pattern) }
    var on by remember { mutableStateOf(enabled ?: true) }
    var refused by remember { mutableStateOf(false) }
    InputModal(
        title = stringResource(if (draft.id == null) R.string.settings_add_quality_filter else R.string.settings_edit_quality_filter),
        supportingText = stringResource(R.string.quality_filter_form_about),
        fields = listOf(
            InputField(stringResource(R.string.quality_filter_text), pattern, placeholder = "CAM|HDTS") {
                pattern = it
                refused = false
            },
            InputField(stringResource(R.string.quality_filter_name), name) { name = it },
        ),
        toggleFields = if (draft.id == null) emptyList() else listOf(ToggleField(stringResource(R.string.quality_filter_use), on) { on = it }),
        problem = if (refused) stringResource(R.string.quality_filter_wrong) else null,
        onRemove = draft.id?.let { id ->
            {
                onDelete(id)
                onClose()
            }
        },
        onConfirm = {
            if (onSave(draft.id, name, pattern, on)) onClose() else refused = true
        },
        onDismiss = onClose,
    )
}

package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.arflix.tv.R
import com.arflix.tv.data.model.QualityFilterConfig
import com.arflix.tv.ui.components.settingsFocusOutline
import com.arflix.tv.ui.focus.isRtlLayout
import com.arflix.tv.ui.focus.mirrorHorizontalForRtl
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.util.LocalDeviceType

@Composable
internal fun QualityFiltersModal(
    filters: List<QualityFilterConfig>,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (QualityFilterConfig) -> Unit,
    onToggle: (String) -> Unit,
    onDelete: (String) -> Unit,
    focusedFilterIndex: Int = -1,
    onFocusedFilterIndexChange: (Int) -> Unit = {},
    focusedActionIndex: Int = -1,
    onFocusedActionIndexChange: (Int) -> Unit = {}
) {
    val isRtl = isRtlLayout()
    val modalFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val hasFilters = filters.isNotEmpty()
    var isFooterFocused by remember(filters) { mutableStateOf(!hasFilters) }
    var selectedFooterAction by remember { mutableIntStateOf(1) } // 0 = Close, 1 = Add
    var selectedFilterIndex by remember(filters, focusedFilterIndex) {
        mutableIntStateOf(
            if (hasFilters) focusedFilterIndex.coerceIn(0, filters.lastIndex).takeIf { it >= 0 } ?: 0 else -1
        )
    }
    var selectedFilterAction by remember(filters, focusedActionIndex) {
        mutableIntStateOf(
            if (hasFilters) focusedActionIndex.coerceIn(0, 2).takeIf { it >= 0 } ?: 0 else 0
        )
    }

    LaunchedEffect(hasFilters) {
        if (!hasFilters) {
            isFooterFocused = true
            selectedFilterIndex = -1
        } else if (selectedFilterIndex !in filters.indices) {
            selectedFilterIndex = 0
        }
    }

    LaunchedEffect(selectedFilterIndex, isFooterFocused, hasFilters) {
        if (hasFilters && !isFooterFocused && selectedFilterIndex in filters.indices) {
            listState.animateScrollToItem(selectedFilterIndex)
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
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .then(rememberSettingsInputFocusModifier(modalFocusRequester, enabled = true, blocked = false))
                    .width(760.dp)
                    .heightIn(max = 760.dp)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(24.dp)
                    .focusRequester(modalFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key.mirrorHorizontalForRtl(isRtl)) {
                            Key.Back, Key.Escape -> {
                                onDismiss()
                                true
                            }
                            Key.DirectionUp -> {
                                if (isFooterFocused) {
                                    if (hasFilters) isFooterFocused = false
                                } else if (selectedFilterIndex > 0) {
                                    selectedFilterIndex--
                                }
                                true
                            }
                            Key.DirectionDown -> {
                                if (!isFooterFocused) {
                                    if (selectedFilterIndex < filters.lastIndex) {
                                        selectedFilterIndex++
                                    } else {
                                        isFooterFocused = true
                                    }
                                }
                                true
                            }
                            Key.DirectionLeft -> {
                                if (isFooterFocused) {
                                    if (selectedFooterAction > 0) selectedFooterAction--
                                } else if (selectedFilterAction > 0) {
                                    selectedFilterAction--
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                if (isFooterFocused) {
                                    if (selectedFooterAction < 1) selectedFooterAction++
                                } else if (selectedFilterAction < 2) {
                                    selectedFilterAction++
                                }
                                true
                            }
                            Key.Enter, Key.DirectionCenter -> {
                                if (isFooterFocused || !hasFilters) {
                                    if (selectedFooterAction == 0) onDismiss() else onAdd()
                                } else {
                                    val selectedFilter = filters.getOrNull(selectedFilterIndex)
                                    if (selectedFilter != null) {
                                        when (selectedFilterAction) {
                                            0 -> onToggle(selectedFilter.id)
                                            1 -> onEdit(selectedFilter)
                                            2 -> onDelete(selectedFilter.id)
                                        }
                                    }
                                }
                                true
                            }
                            else -> false
                        }
                    }
            ) {
                Text(
                    text = stringResource(R.string.setting_hide_qualities),
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_quality_filters_subtitle),
                    style = ArflixTypography.caption,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(16.dp))

                if (filters.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_no_filters_yet),
                        style = ArflixTypography.body,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 460.dp)
                    ) {
                        itemsIndexed(filters, contentType = { _, _ -> "SettingsScreen.filters" }) { index, filter ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = filter.deviceName.ifBlank { stringResource(R.string.settings_unnamed_device) },
                                        style = ArflixTypography.body,
                                        color = TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = filter.regexPattern,
                                        style = ArflixTypography.caption,
                                        color = TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                CatalogActionChip(
                                    icon = if (filter.enabled) Icons.Default.Check else Icons.Default.VisibilityOff,
                                    isFocused = !isFooterFocused && selectedFilterIndex == index && selectedFilterAction == 0,
                                    onClick = { onToggle(filter.id) }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                CatalogActionChip(
                                    icon = Icons.Default.Edit,
                                    isFocused = !isFooterFocused && selectedFilterIndex == index && selectedFilterAction == 1,
                                    onClick = { onEdit(filter) }
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                CatalogActionChip(
                                    icon = Icons.Default.Delete,
                                    isFocused = !isFooterFocused && selectedFilterIndex == index && selectedFilterAction == 2,
                                    isDestructive = true,
                                    onClick = { onDelete(filter.id) }
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsChip(
                        label = stringResource(R.string.close),
                        enabled = true,
                        onClick = onDismiss,
                        isFocused = isFooterFocused && selectedFooterAction == 0,
                        modifier = Modifier.weight(1f)
                    )
                    SettingsChip(
                        label = stringResource(R.string.settings_add_filter),
                        enabled = true,
                        onClick = onAdd,
                        isFocused = isFooterFocused && selectedFooterAction == 1,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    isFocused: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    !enabled -> Color.White.copy(alpha = 0.06f)
                    else -> Color.White.copy(alpha = 0.12f)
                }
            )
            .settingsFocusOutline(isFocused, cornerRadius = 12.dp)
            .clickable(enabled = enabled) { onClick() }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = ArflixTypography.button,
            color = when {
                !enabled -> TextSecondary
                else -> TextPrimary
            }
        )
    }
}

@Composable
internal fun QualityFilterEditorModal(
    title: String,
    deviceName: String,
    regexPattern: String,
    onDeviceNameChange: (String) -> Unit,
    onRegexPatternChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: () -> Unit
) {
    val isRtl = isRtlLayout()
    // Focus order: 0 device name, 1 regex, 2 cancel, 3 save
    var focusedIndex by remember { mutableIntStateOf(0) }
    val totalItems = 4
    val modalFocusRequester = remember { FocusRequester() }
    val deviceNameRequester = remember { FocusRequester() }
    val regexPatternRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { modalFocusRequester.requestFocus() }
    LaunchedEffect(focusedIndex) {
        when (focusedIndex) {
            0 -> deviceNameRequester.requestFocus()
            1 -> regexPatternRequester.requestFocus()
            else -> modalFocusRequester.requestFocus()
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
        ModalScrim(onDismiss = onDismiss) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(if (LocalDeviceType.current.isTouchDevice()) 0.92f else 1f)
                    .widthIn(max = 760.dp)
                    .background(BackgroundElevated, RoundedCornerShape(16.dp))
                    .padding(if (LocalDeviceType.current.isTouchDevice()) 20.dp else 24.dp)
                    .focusRequester(modalFocusRequester)
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            when (event.key.mirrorHorizontalForRtl(isRtl)) {
                                Key.Back, Key.Escape -> {
                                    onDismiss()
                                    true
                                }
                                Key.DirectionUp -> {
                                    if (focusedIndex > 0) focusedIndex--
                                    true
                                }
                                Key.DirectionDown -> {
                                    if (focusedIndex < totalItems - 1) focusedIndex++
                                    true
                                }
                                Key.DirectionLeft -> {
                                    if (focusedIndex == 3) focusedIndex = 2
                                    true
                                }
                                Key.DirectionRight -> {
                                    if (focusedIndex == 2) focusedIndex = 3
                                    true
                                }
                                Key.Enter, Key.DirectionCenter -> {
                                    when (focusedIndex) {
                                        0 -> deviceNameRequester.requestFocus()
                                        1 -> regexPatternRequester.requestFocus()
                                        2 -> onDismiss()
                                        3 -> if (regexPattern.trim().isNotBlank()) onSave()
                                    }
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            ) {
                Text(
                    text = title,
                    style = ArflixTypography.sectionTitle,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(12.dp))
                androidx.compose.material3.TextField(
                    value = deviceName,
                    onValueChange = onDeviceNameChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_label_device_preset_name)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(deviceNameRequester)
                        .onFocusChanged {
                            if (it.hasFocus) focusedIndex = 0
                        }
                )
                Spacer(modifier = Modifier.height(12.dp))
                androidx.compose.material3.TextField(
                    value = regexPattern,
                    onValueChange = onRegexPatternChange,
                    singleLine = false,
                    minLines = 3,
                    label = { Text(stringResource(R.string.settings_label_regex_pattern)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(regexPatternRequester)
                        .onFocusChanged {
                            if (it.hasFocus) focusedIndex = 1
                        }
                )
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SettingsChip(
                        label = stringResource(R.string.cancel),
                        enabled = true,
                        onClick = onDismiss,
                        isFocused = focusedIndex == 2,
                        modifier = Modifier.weight(1f)
                    )
                    SettingsChip(
                        label = stringResource(R.string.save),
                        enabled = regexPattern.trim().isNotBlank(),
                        onClick = onSave,
                        isFocused = focusedIndex == 3,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

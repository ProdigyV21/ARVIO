package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary

/** One value to pick. [swatch] is shown as a dot before it, for a setting that is a colour. */
internal data class ChoiceOption(val value: String, val label: String, val swatch: Color? = null, val about: String = "")

/** One setting with its values, as the panel shows it. */
internal data class ChoiceSetting(
    val id: Int,
    val title: String,
    val about: String,
    val options: List<ChoiceOption>,
    val selected: String,
) {
    val selectedOption: ChoiceOption? get() = options.firstOrNull { it.value.equals(selected, ignoreCase = true) }
}

/** What the panel lists: the name of a setting that is closed or open, or a value of the open one. */
internal sealed interface ChoiceRow {
    data class Header(val setting: ChoiceSetting, val open: Boolean) : ChoiceRow
    data class Value(val setting: ChoiceSetting, val option: ChoiceOption) : ChoiceRow
}

internal fun choiceRows(settings: List<ChoiceSetting>, openId: Int): List<ChoiceRow> = settings.flatMap { setting ->
    val open = setting.id == openId
    val header = if (settings.size > 1) listOf(ChoiceRow.Header(setting, open)) else emptyList()
    header + if (open) setting.options.map { ChoiceRow.Value(setting, it) } else emptyList()
}

/** The row the panel starts on: the value that is set now. */
internal fun startRow(rows: List<ChoiceRow>): Int = rows.indexOfFirst {
    it is ChoiceRow.Value && it.option == it.setting.selectedOption
}.takeIf { it >= 0 } ?: rows.indexOfFirst { it is ChoiceRow.Value }.coerceAtLeast(0)

/** The next row the remote can stand on from [from]; the name of the open setting is only a heading. */
internal fun nextChoiceRow(rows: List<ChoiceRow>, from: Int, down: Boolean): Int {
    val order = if (down) (from + 1)..rows.lastIndex else (from - 1) downTo 0
    return order.firstOrNull { (rows[it] as? ChoiceRow.Header)?.open != true } ?: from
}

/**
 * The values of a setting as a list: from the side on TV, from the bottom on a phone. With more
 * than one setting they stand under each other and one is open. [example] shows what the value
 * under the focus looks like and is given that value for the open setting.
 */
@Composable
internal fun SettingChoicePanel(
    title: String,
    settings: List<ChoiceSetting>,
    openId: Int,
    touch: Boolean,
    onOpen: (Int) -> Unit,
    onSelect: (ChoiceSetting, String) -> Unit,
    onDismiss: () -> Unit,
    example: (@Composable (settingId: Int, value: String?, modifier: Modifier) -> Unit)? = null,
) {
    val rows = choiceRows(settings, openId)
    var focused by remember(openId, rows.size) { mutableIntStateOf(startRow(rows)) }
    val safeFocused = focused.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    val panelFocus = remember { FocusRequester() }
    LaunchedEffect(panelFocus) { panelFocus.requestFocus() }

    val exampleValue = if (touch) null else (rows.getOrNull(safeFocused) as? ChoiceRow.Value)?.option?.value
    val activate = { row: ChoiceRow ->
        when (row) {
            is ChoiceRow.Header -> onOpen(row.setting.id)
            is ChoiceRow.Value -> onSelect(row.setting, row.option.value)
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = if (example != null && !touch) 0.94f else 0.66f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .focusRequester(panelFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // An OK that is still held from opening the panel must not pick its first value.
                if (isRepeatedSettingsSelect(event)) return@onPreviewKeyEvent true
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Back, Key.Escape -> { onDismiss(); true }
                    Key.DirectionUp -> { focused = nextChoiceRow(rows, safeFocused, down = false); true }
                    Key.DirectionDown -> { focused = nextChoiceRow(rows, safeFocused, down = true); true }
                    Key.DirectionLeft, Key.DirectionRight -> true
                    Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> { rows.getOrNull(safeFocused)?.let(activate); true }
                    else -> false
                }
            },
    ) {
        val swallowTaps = Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = {})
        if (touch) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .fillMaxHeight(0.88f),
                verticalArrangement = Arrangement.Bottom,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(BackgroundElevated)
                        .then(swallowTaps)
                        .navigationBarsPadding(),
                ) {
                    Box(
                        Modifier.padding(top = 10.dp).size(width = 36.dp, height = 4.dp)
                            .background(Color.White.copy(alpha = 0.22f), CircleShape).align(Alignment.CenterHorizontally)
                    )
                    PanelTitle(title, settings, Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 10.dp))
                    example?.invoke(openId, null, Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(bottom = 10.dp).aspectRatio(16f / 8f))
                    ChoiceList(rows, -1, touch = true, activate, Modifier.weight(1f, fill = false).padding(horizontal = 12.dp).padding(bottom = 14.dp))
                }
            }
        } else {
            if (example != null) {
                Column(
                    modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(0.64f).padding(start = 44.dp, end = 38.dp),
                ) {
                    PanelTitle(title, emptyList())
                    Spacer(Modifier.height(16.dp))
                    example(openId, exampleValue, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                }
            }
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(if (example != null) 330.dp else 360.dp)
                    .background(BackgroundElevated)
                    .then(swallowTaps)
                    .padding(horizontal = 20.dp)
                    .padding(top = if (example != null) 24.dp else 40.dp),
            ) {
                if (example == null) PanelTitle(title, settings, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp))
                ChoiceList(rows, safeFocused, touch = false, activate, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PanelTitle(title: String, settings: List<ChoiceSetting>, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = ArflixTypography.sectionTitle.copy(fontFamily = InterHeadingFontFamily, letterSpacing = 0.sp), color = TextPrimary)
        val about = settings.singleOrNull()?.about.orEmpty()
        if (about.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(about, style = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 17.sp, letterSpacing = 0.sp), color = TextSecondary)
        }
    }
}

@Composable
private fun ChoiceList(
    rows: List<ChoiceRow>,
    focused: Int,
    touch: Boolean,
    onActivate: (ChoiceRow) -> Unit,
    modifier: Modifier,
) {
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (startRow(rows) - 3).coerceAtLeast(0))
    LaunchedEffect(focused) {
        if (focused < 0) return@LaunchedEffect
        val info = state.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == focused }
        // The neighbour stays in view as well, so it shows that the list goes on.
        val margin = (item?.size ?: 0)
        if (item == null || item.offset - margin < info.viewportStartOffset || item.offset + item.size + margin > info.viewportEndOffset) {
            val size = item?.size ?: info.visibleItemsInfo.lastOrNull()?.size ?: 0
            state.animateScrollToItem(focused, centeredScrollOffset(info.viewportEndOffset - info.viewportStartOffset, size))
        }
    }
    LazyColumn(state = state, modifier = modifier, contentPadding = PaddingValues(bottom = if (touch) 0.dp else 28.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(rows, contentType = { _, row -> row is ChoiceRow.Header }) { index, row ->
            when (row) {
                is ChoiceRow.Header -> ChoiceHeader(row, index == focused, touch) { onActivate(row) }
                is ChoiceRow.Value -> ChoiceValue(row, index == focused, touch) { onActivate(row) }
            }
        }
    }
}

@Composable
private fun ChoiceHeader(row: ChoiceRow.Header, focused: Boolean, touch: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .choiceSurface(focused)
            .clickable(enabled = !row.open, onClick = onClick)
            .heightIn(min = if (touch) 48.dp else 40.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            row.setting.title,
            style = if (row.open) ArflixTypography.cardTitle.copy(fontFamily = InterHeadingFontFamily, fontSize = 14.sp) else ArflixTypography.body,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!row.open) {
            Text(
                row.setting.selectedOption?.label ?: row.setting.selected,
                style = ArflixTypography.body.copy(fontSize = 13.sp),
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 10.dp).widthIn(max = 150.dp),
            )
            Icon(Icons.Default.KeyboardArrowDown, null, tint = TextSecondary, modifier = Modifier.padding(start = 6.dp).size(18.dp))
        }
    }
}

@Composable
private fun ChoiceValue(row: ChoiceRow.Value, focused: Boolean, touch: Boolean, onClick: () -> Unit) {
    val selected = row.option == row.setting.selectedOption
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .choiceSurface(focused)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = if (touch) 50.dp else 42.dp)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        row.option.swatch?.let {
            Box(Modifier.size(16.dp).background(it, CircleShape).border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                row.option.label,
                style = ArflixTypography.body.copy(fontSize = if (touch) 15.sp else 14.sp),
                color = if (focused || selected || touch) TextPrimary else TextPrimary.copy(alpha = 0.78f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.option.about.isNotEmpty()) {
                Text(row.option.about, style = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp), color = TextSecondary)
            }
        }
        if (selected) Icon(Icons.Default.Check, null, tint = SuccessGreen, modifier = Modifier.padding(start = 10.dp).size(20.dp))
    }
}

/** The look of a row in a side panel; the same frame as the rows of the settings pages. */
@Composable
internal fun Modifier.choiceSurface(focused: Boolean): Modifier {
    val shape = RoundedCornerShape(12.dp)
    val accent = resolveAccentColor(fallback = Pink)
    return clip(shape)
        .background(if (focused) Color.White.copy(alpha = 0.10f) else Color.Transparent)
        .then(if (focused) Modifier.border(2.dp, accent, shape) else Modifier)
}

package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.components.setup.SetupSwitch
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.BackgroundDark
import com.arflix.tv.ui.theme.BackgroundElevated
import com.arflix.tv.ui.theme.InterHeadingFontFamily
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary

/**
 * One thing to do with a source. [checked] makes it a switch, [opens] shows that more follows.
 * [leaves] closes the menu first, for something that is shown on the page behind it.
 */
internal data class SourceAction(
    val icon: ImageVector,
    val title: String,
    val about: String? = null,
    val value: String? = null,
    val checked: Boolean? = null,
    val opens: Boolean = false,
    val danger: Boolean = false,
    val enabled: Boolean = true,
    val leaves: Boolean = false,
    val run: () -> Unit,
)

/** What can be done with one source, in groups that belong together. */
internal data class SourceMenu(
    val title: String,
    val state: SourceState? = null,
    /** More about the source than its row says, such as how long the subscription still runs. */
    val detail: String? = null,
    val groups: List<List<SourceAction>>,
) {
    val actions: List<SourceAction> = groups.flatten()
}

/** The next action the remote can stand on from [from]; the ones that cannot be used are passed over. */
internal fun nextSourceAction(actions: List<SourceAction>, from: Int, down: Boolean): Int {
    val order = if (down) (from + 1)..actions.lastIndex else (from - 1) downTo 0
    return order.firstOrNull { actions[it].enabled } ?: from
}

/** [menu] from the side on TV, as a page of its own on a phone. */
@Composable
internal fun SourceMenuPanel(menu: SourceMenu, touch: Boolean, backLabel: String, onDismiss: () -> Unit) {
    val run = { action: SourceAction ->
        if (action.leaves) onDismiss()
        action.run()
    }
    if (touch) TouchSourceMenu(menu, backLabel, run, onDismiss) else TvSourceMenu(menu, run, onDismiss)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvSourceMenu(menu: SourceMenu, run: (SourceAction) -> Unit, onDismiss: () -> Unit) {
    val actions = menu.actions
    var focused by remember { mutableIntStateOf(nextSourceAction(actions, -1, down = true)) }
    val safeFocused = focused.coerceIn(0, actions.lastIndex.coerceAtLeast(0))
    val panelFocus = remember { FocusRequester() }
    LaunchedEffect(panelFocus) { panelFocus.requestFocus() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.66f))
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
            .focusRequester(panelFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                // An OK that is still held from opening the menu must not pick its first action.
                if (isRepeatedSettingsSelect(event)) return@onPreviewKeyEvent true
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Back, Key.Escape -> { onDismiss(); true }
                    Key.DirectionUp -> { focused = nextSourceAction(actions, safeFocused, down = false); true }
                    Key.DirectionDown -> { focused = nextSourceAction(actions, safeFocused, down = true); true }
                    Key.DirectionLeft, Key.DirectionRight -> true
                    Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> { actions.getOrNull(safeFocused)?.takeIf { it.enabled }?.let(run); true }
                    else -> false
                }
            },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(380.dp)
                .background(BackgroundElevated)
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {})
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 36.dp),
        ) {
            MenuHeading(menu, Modifier.padding(start = 14.dp, end = 14.dp, bottom = 16.dp), size = 22)
            var index = 0
            menu.groups.filter { it.isNotEmpty() }.forEachIndexed { groupIndex, group ->
                if (groupIndex > 0) GroupLine(Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                group.forEach { action ->
                    val lit = index == safeFocused
                    index++
                    val reveal = remember { BringIntoViewRequester() }
                    LaunchedEffect(lit) { if (lit) reveal.bringIntoView() }
                    MenuAction(action, Modifier.bringIntoViewRequester(reveal).choiceSurface(lit), touch = false) { run(action) }
                }
            }
        }
    }
}

@Composable
private fun TouchSourceMenu(menu: SourceMenu, backLabel: String, run: (SourceAction) -> Unit, onDismiss: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark)
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {})
            .systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.padding(start = 6.dp, end = 18.dp, top = 6.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = backLabel, onClick = onDismiss), contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, backLabel, tint = TextPrimary, modifier = Modifier.size(24.dp))
                }
                MenuHeading(menu, Modifier.weight(1f).padding(start = 4.dp, top = 10.dp), size = 21)
            }
            menu.groups.filter { it.isNotEmpty() }.forEach { group ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))) {
                    group.forEachIndexed { index, action ->
                        if (index > 0) GroupLine(Modifier.padding(start = 54.dp))
                        MenuAction(action, Modifier, touch = true) { run(action) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuHeading(menu: SourceMenu, modifier: Modifier, size: Int) {
    Column(modifier) {
        Text(
            menu.title,
            style = ArflixTypography.sectionTitle.copy(fontFamily = InterHeadingFontFamily, fontSize = size.sp, letterSpacing = 0.sp),
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        menu.state?.let { SourceStateLine(it, Modifier.padding(top = 6.dp), maxLines = 3) }
        menu.detail?.let {
            Text(
                it,
                style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp),
                color = TextSecondary,
                modifier = Modifier.padding(start = if (menu.state != null) 16.dp else 0.dp, top = 4.dp),
            )
        }
    }
}

@Composable
private fun GroupLine(modifier: Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.07f)))
}

@Composable
private fun MenuAction(action: SourceAction, modifier: Modifier, touch: Boolean, onClick: () -> Unit) {
    val color = if (action.danger) DangerText else TextPrimary
    val press = if (action.checked != null) {
        Modifier.toggleable(action.checked, enabled = action.enabled, role = Role.Switch) { onClick() }
    } else {
        Modifier.clickable(enabled = action.enabled, role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(press)
            .alpha(if (action.enabled) 1f else 0.4f)
            .heightIn(min = if (touch) 56.dp else 46.dp)
            .padding(horizontal = if (touch) 16.dp else 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(action.icon, null, tint = if (action.danger) DangerText else TextSecondary, modifier = Modifier.size(if (touch) 22.dp else 20.dp))
        Spacer(Modifier.width(if (touch) 16.dp else 14.dp))
        Column(Modifier.weight(1f)) {
            Text(action.title, style = ArflixTypography.body.copy(fontSize = if (touch) 15.sp else 14.sp), color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
            action.about?.let {
                Text(it, style = ArflixTypography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.sp), color = TextSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        action.value?.let {
            Text(it, style = ArflixTypography.body.copy(fontSize = 13.sp), color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp).widthIn(max = 140.dp))
        }
        if (action.checked != null) {
            Spacer(Modifier.width(12.dp))
            SetupSwitch(action.checked)
        }
        if (action.opens) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
}

/** Light enough to read on the dark panel; the red of a button is not. */
/** Text of a choice that removes something. */
internal val DangerText = Color(0xFFFF8A80)

package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.R
import com.arflix.tv.ui.skin.resolveAccentColor
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.Pink
import com.arflix.tv.ui.theme.SuccessGreen
import com.arflix.tv.ui.theme.TextPrimary
import com.arflix.tv.ui.theme.TextSecondary
import com.arflix.tv.ui.theme.WarningOrange

/** GOOD works, ATTENTION needs a look, BUSY is being checked, OFF is switched off or not known yet. */
internal enum class SourceTone { GOOD, ATTENTION, BUSY, OFF }

/** How a TV list, home server or add-on is doing, in one line. [note] follows it when something is coming up. */
internal data class SourceState(val tone: SourceTone, val text: String, val note: String? = null)

/** The dot and the words of [state], under the name of a source and at the top of its menu. */
@Composable
internal fun SourceStateLine(state: SourceState, modifier: Modifier = Modifier, maxLines: Int = 1) {
    val style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp)
    val attention = state.tone == SourceTone.ATTENTION
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(8.dp).background(
                    when (state.tone) {
                        SourceTone.GOOD -> SuccessGreen
                        SourceTone.ATTENTION -> WarningOrange
                        SourceTone.BUSY -> Color.White
                        SourceTone.OFF -> Color.White.copy(alpha = 0.28f)
                    },
                    CircleShape,
                )
            )
            Spacer(Modifier.width(8.dp))
            Text(state.text, style = style, color = if (attention) WarningOrange else TextSecondary, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
        }
        state.note?.let {
            Text(it, style = style, color = WarningOrange, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 16.dp, top = 2.dp))
        }
    }
}

@Composable
private fun SourceAbout(text: String, maxLines: Int) {
    if (text.isEmpty()) return
    Text(text, style = ArflixTypography.caption.copy(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp), color = TextSecondary, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

/** A source on TV. OK opens its menu; while it is [held] the arrows carry it through the list. */
@Composable
internal fun SourceRow(
    name: String,
    state: SourceState?,
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    held: Boolean = false,
    /** Shown instead of a state, for something that cannot fail. */
    about: String = "",
    icon: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val accent = resolveAccentColor(fallback = Pink)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = if (held) 0.14f else 0.05f), shape)
            .then(if (focused) Modifier.border(2.dp, accent, shape) else Modifier)
            .clickable(onClick = onClick)
            .heightIn(min = 62.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name,
                style = ArflixTypography.cardTitle.copy(fontSize = 16.sp),
                color = if (focused) TextPrimary else TextPrimary.copy(alpha = 0.82f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(3.dp))
            if (held) {
                Text(stringResource(R.string.source_move_hint), style = ArflixTypography.caption.copy(fontSize = 13.sp, letterSpacing = 0.sp), color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                if (state != null) SourceStateLine(state) else SourceAbout(about, maxLines = 1)
            }
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            if (held) Icons.Default.UnfoldMore else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            null,
            tint = if (focused) TextPrimary else TextSecondary,
            modifier = Modifier.size(22.dp),
        )
    }
}

/**
 * A source on a phone. [selected] is null unless several are being picked. [end] is the handle
 * to drag it by.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MobileSourceRow(
    name: String,
    state: SourceState?,
    onClick: () -> Unit,
    about: String = "",
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    icon: @Composable () -> Unit,
    end: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected == true) Pink.copy(alpha = 0.15f) else Color.Transparent)
            .combinedClickable(
                onClickLabel = stringResource(R.string.settings_source_menu_open),
                onLongClickLabel = onLongClick?.let { stringResource(R.string.settings_source_menu_select) },
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .heightIn(min = 60.dp)
            .padding(start = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            when (selected) {
                null -> icon()
                true -> Icon(Icons.Default.CheckCircle, null, tint = Pink, modifier = Modifier.size(24.dp))
                false -> Icon(Icons.Default.RadioButtonUnchecked, null, tint = TextSecondary, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = ArflixTypography.cardTitle.copy(fontSize = 16.sp), color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (state != null) SourceStateLine(state, Modifier.padding(top = 3.dp), maxLines = 2) else SourceAbout(about, maxLines = 2)
        }
        if (selected == null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = TextSecondary, modifier = Modifier.padding(start = 6.dp).size(20.dp))
            end?.invoke()
        }
    }
}

/** The icon of a source that has no logo of its own. */
@Composable
internal fun SourceIcon(icon: ImageVector) {
    Icon(icon, null, tint = TextSecondary, modifier = Modifier.size(24.dp))
}

/** Between two sources on a phone. */
@Composable
internal fun MobileSourceDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).padding(start = 46.dp).background(Color.White.copy(alpha = 0.05f)))
}

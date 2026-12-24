package com.arflix.tv.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arflix.tv.ui.theme.ArflixTypography
import com.arflix.tv.ui.theme.InterHeadingFontFamily

/** Where a TV settings row sits in the card it shares with the rows around it. */
@Immutable
data class SettingsRowPlacement(val first: Boolean, val last: Boolean)

/**
 * Set around rows that share one card (TV Settings): they are lower, separated by a hairline, and
 * only the focused one explains itself. Null keeps the stand-alone row with its own card.
 */
val LocalSettingsRowPlacement = staticCompositionLocalOf<SettingsRowPlacement?> { null }

private val GroupCorner = 10.dp

/** Card, focus outline and inner padding of a settings row, on its own or as part of a shared card. */
internal fun Modifier.settingsRowSurface(isFocused: Boolean, placement: SettingsRowPlacement?): Modifier {
    if (placement == null) {
        return background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(8.dp))
            .settingsFocusOutline(isFocused)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    }
    return background(Color.White.copy(alpha = 0.05f), placement.shape())
        .then(
            when {
                isFocused -> Modifier.background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(GroupCorner))
                placement.first -> Modifier
                else -> Modifier.drawBehind {
                    val inset = 15.dp.toPx()
                    drawRect(
                        Color.White.copy(alpha = 0.07f),
                        topLeft = Offset(inset, 0f),
                        size = Size((size.width - inset * 2).coerceAtLeast(0f), 1.dp.toPx())
                    )
                }
            }
        )
        .settingsFocusOutline(isFocused, cornerRadius = GroupCorner)
        .heightIn(min = 40.dp)
        .padding(horizontal = 15.dp, vertical = 8.dp)
}

private fun SettingsRowPlacement.shape(): RoundedCornerShape {
    val top = if (first) GroupCorner else 0.dp
    val bottom = if (last) GroupCorner else 0.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

/** Dims a row that has no effect right now, while the card it shares with its neighbours stays even. */
@Composable
internal fun Modifier.dimmedSettingsRow(dimmed: Boolean): Modifier {
    if (!dimmed) return this
    val placement = LocalSettingsRowPlacement.current ?: return alpha(0.4f)
    return background(Color.White.copy(alpha = 0.03f), placement.shape()).alpha(0.4f)
}

/** Heading above a card of settings rows. */
@Composable
internal fun SettingsGroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = ArflixTypography.caption.copy(fontFamily = InterHeadingFontFamily, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        color = Color.White.copy(alpha = 0.5f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 2.dp, bottom = 6.dp)
    )
}

/**
 * Lets a scrolling column dissolve into [color], the screen's background, on the sides where there
 * is more to scroll to. Put it before the scroll modifier. Only the draw phase reads the position.
 */
internal fun Modifier.scrollEdgeFade(state: ScrollState, color: Color, height: Dp = 24.dp): Modifier =
    drawWithCache {
        val fade = height.toPx().coerceAtMost(size.height / 2f)
        val clear = color.copy(alpha = 0f)
        val top = Brush.verticalGradient(listOf(color, clear), startY = 0f, endY = fade)
        val bottom = Brush.verticalGradient(listOf(clear, color), startY = size.height - fade, endY = size.height)
        onDrawWithContent {
            drawContent()
            if (state.canScrollBackward) drawRect(top, size = Size(size.width, fade))
            if (state.canScrollForward) {
                drawRect(bottom, topLeft = Offset(0f, size.height - fade), size = Size(size.width, fade))
            }
        }
    }

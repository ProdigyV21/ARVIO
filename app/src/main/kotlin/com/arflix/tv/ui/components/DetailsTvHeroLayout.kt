package com.arflix.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.MutableFloatState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Measures the hero first so the second child (the scrolling rails) cannot cover it. */
@Composable
internal fun DetailsTvHeroLayout(
    restingRowsHeight: Dp,
    expandedRowsHeight: Dp,
    expansionProgress: Float,
    heroGap: Dp = 12.dp,
    /** Receives how far the hero has moved, for [fadeUnderTopBar]. */
    heroOffset: MutableFloatState? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val hero = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val bounds = resolveDetailsTvHeroBounds(
            containerHeightPx = constraints.maxHeight,
            heroHeightPx = hero.height,
            restingRowsHeightPx = restingRowsHeight.roundToPx(),
            expandedRowsHeightPx = expandedRowsHeight.roundToPx(),
            expansionProgress = expansionProgress,
            gapPx = heroGap.toPx(),
        )
        val rows = measurables[1].measure(
            constraints.copy(minHeight = bounds.rowsHeightPx, maxHeight = bounds.rowsHeightPx)
        )

        layout(constraints.maxWidth, constraints.maxHeight) {
            heroOffset?.floatValue = bounds.heroOffsetYPx.toFloat()
            hero.placeRelativeWithLayer(0, 0) {
                translationY = bounds.heroOffsetYPx.toFloat()
            }
            rows.placeRelative(0, constraints.maxHeight - rows.height)
        }
    }
}

/**
 * Fades the hero out where it slides behind the top bar, so its title and text never shine
 * through the menu. Needs an offscreen layer around it. [heroOffset] is 0 while the hero rests
 * below the bar, and nothing extra is drawn then.
 */
internal fun Modifier.fadeUnderTopBar(heroOffset: FloatState, reveal: TopBarReveal? = null): Modifier = drawWithContent {
    drawContent()
    val offset = heroOffset.floatValue
    if (offset < 0f) {
        // With the bar away the hero may use its space, up to the edge of the screen.
        val barBottom = AppTopBarHeight.toPx() * (1f - (reveal?.lifted ?: 0f)) - offset
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.Transparent,
                1f to Color.Black,
                startY = barBottom - 12.dp.toPx(),
                endY = barBottom + 12.dp.toPx(),
            ),
            blendMode = BlendMode.DstIn,
        )
    }
}

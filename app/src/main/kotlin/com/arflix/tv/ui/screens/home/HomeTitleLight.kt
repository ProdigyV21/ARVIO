package com.arflix.tv.ui.screens.home

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.ui.skin.LocalTitleRingColor
import com.arflix.tv.ui.theme.LocalOledBlackBackground
import com.arflix.tv.ui.theme.Motion
import com.arflix.tv.ui.theme.loadTitleColors
import com.arflix.tv.ui.theme.titleColorsEnabled
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Focus must rest on a title this long before its colour is looked up: longer than a held step. */
private const val TITLE_COLOR_SETTLE_MS = NETFLIX_HOLD_STEP_MS + 40L
private const val TITLE_COLOR_FADE_MS = 420

/** Strength of the light at its centre, below the rows. */
private const val TITLE_LIGHT_ALPHA = 0.36f

/**
 * Gives the TV Home the colour of the title in focus: a soft light behind the rows, and the focus
 * ring of the cards in [content]. Only the draw phase reads the colours, so a new title redraws the
 * light and one ring but recomposes nothing.
 *
 * @param showLight false while a video plays behind the rows, so it keeps its own colours.
 */
@Composable
internal fun HomeTitleLight(
    item: MediaItem?,
    logoUrl: String?,
    enabled: Boolean,
    showLight: Boolean,
    content: @Composable () -> Unit
) {
    if (!enabled || !titleColorsEnabled()) {
        content()
        return
    }
    val context = LocalContext.current
    val ring = remember { Animatable(Color.White) }
    val light = remember { Animatable(Color.Transparent) }
    val picture = item?.let { it.image.ifBlank { it.backdrop.orEmpty() } }
    LaunchedEffect(item?.mediaType, item?.id, logoUrl, picture) {
        delay(TITLE_COLOR_SETTLE_MS)
        val colors = item?.takeUnless { it.isPlaceholder }?.let { loadTitleColors(context, logoUrl, picture) }
        coroutineScope {
            launch { ring.animateTo(colors?.ring ?: Color.White, Motion.move(TITLE_COLOR_FADE_MS)) }
            launch { light.animateTo(colors?.light ?: light.value.copy(alpha = 0f), Motion.move(TITLE_COLOR_FADE_MS)) }
        }
    }
    // An OLED black background is chosen for pixels that are off: the light would switch them on.
    if (!LocalOledBlackBackground.current) {
        val shown = animateFloatAsState(if (showLight) 1f else 0f, Motion.move(TITLE_COLOR_FADE_MS), label = "homeTitleLight")
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val start = if (layoutDirection == LayoutDirection.Rtl) 0.68f else 0.32f
                val center = Offset(size.width * start, size.height)
                val radius = size.width * 0.72f
                val flatten = size.height * 0.68f / radius
                onDrawBehind {
                    val color = light.value
                    val alpha = color.alpha * shown.value * TITLE_LIGHT_ALPHA
                    if (alpha < 0.005f) return@onDrawBehind
                    scale(1f, flatten, center) {
                        drawCircle(
                            Brush.radialGradient(
                                0f to color.copy(alpha = alpha),
                                0.35f to color.copy(alpha = alpha * 0.62f),
                                0.7f to color.copy(alpha = alpha * 0.17f),
                                1f to color.copy(alpha = 0f),
                                center = center,
                                radius = radius
                            ),
                            radius = radius,
                            center = center
                        )
                    }
                }
            }
        )
    }
    val ringColor = remember(ring) { { ring.value } }
    CompositionLocalProvider(LocalTitleRingColor provides ringColor, content = content)
}

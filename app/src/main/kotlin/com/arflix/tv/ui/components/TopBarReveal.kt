package com.arflix.tv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Whether the TV top bar is on screen. It floats above the page: going down puts it away and
 * gives its space to the page. It comes back at the very top of the page, or with Back.
 *
 * Both movements are springs, so a key pressed halfway turns them around without a jump, and
 * both are read only while drawing: no recomposition per frame.
 */
@Stable
class TopBarReveal(initiallyShown: Boolean = true) {
    var shown by mutableStateOf(initiallyShown)
        private set

    /** The bar itself; may pass 1 a little as it drops into place. */
    private val bar = Animatable(if (initiallyShown) 1f else 0f)

    /** The page under it; settles without passing its mark. */
    private val page = Animatable(if (initiallyShown) 1f else 0f)

    /** 0 while the bar is on screen, 1 when the page has taken its space. */
    val lifted: Float get() = 1f - page.value.coerceIn(0f, 1f)

    /** The page needs its extra height: from the first frame up until it is all the way down again. */
    internal val extended by derivedStateOf { !shown || page.value < 1f }

    fun show() { shown = true }

    fun hide() { shown = false }

    /** The last key: focus that lands on the top row after Up was brought there by the viewer. */
    private var lastKey: Key? = null

    private var onTopRow = false

    /**
     * Call for every key press the page handles. [barFocused]: the first Down steps from the bar
     * onto the page, which has not scrolled then. [reachesTop]: this step up ends on the first row
     * of the page. With rows still above it the bar stays away. A page that only knows afterwards
     * where the cursor went calls [onTopRowFocused] instead.
     */
    fun onKeyDown(key: Key, barFocused: Boolean, reachesTop: Boolean = false) {
        lastKey = key
        when (key) {
            // From the top row it leaves together with the cursor: there may be nothing below.
            Key.DirectionDown -> if (!barFocused && !onTopRow) hide()
            Key.DirectionUp -> if (reachesTop || barFocused) show()
            Key.Back, Key.Escape -> show()
            else -> Unit
        }
    }

    /**
     * The page's top row got the cursor. Only counts after Up: a page that opens again also puts
     * its focus there for a moment before going back to the title it was left on.
     */
    fun onTopRowFocused() {
        if (lastKey == Key.DirectionUp) show()
    }

    /** The same for a top row that stays on the page and also reports when the cursor leaves it. */
    fun onTopRowFocusChanged(focused: Boolean) {
        if (focused == onTopRow) return
        onTopRow = focused
        if (focused) onTopRowFocused() else if (lastKey == Key.DirectionDown) hide()
    }

    /**
     * Follows [shown] for as long as the page is there. One collector for every turn: a new
     * animateTo takes over the speed of the one it interrupts, which a restarted effect would lose.
     */
    internal suspend fun run(): Unit = coroutineScope {
        snapshotFlow { shown }.collect { show ->
            val target = if (show) 1f else 0f
            launch {
                bar.animateTo(
                    target,
                    if (show) spring(dampingRatio = 0.72f, stiffness = 380f)
                    else spring(dampingRatio = 1f, stiffness = 520f),
                )
            }
            launch {
                page.animateTo(target, spring(dampingRatio = 1f, stiffness = 340f, visibilityThreshold = 0.002f))
            }
        }
    }

    internal fun GraphicsLayerScope.placeBar() {
        val progress = bar.value
        // Nothing is drawn at 0, so a hidden bar costs nothing.
        alpha = (progress * 1.4f).coerceIn(0f, 1f)
        translationY = (progress - 1f) * BAR_TRAVEL.toPx()
        val size = 0.94f + 0.06f * progress.coerceAtMost(1f)
        scaleX = size
        scaleY = size
        transformOrigin = TransformOrigin(0.5f, 0f)
    }

    companion object {
        private val BAR_TRAVEL = 64.dp

        val Saver: Saver<TopBarReveal, Boolean> = Saver(save = { it.shown }, restore = { TopBarReveal(it) })
    }
}

/** [barFocused]: a bar that holds the cursor is always on screen. */
@Composable
fun rememberTopBarReveal(barFocused: Boolean): TopBarReveal {
    val reveal = rememberSaveable(saver = TopBarReveal.Saver) { TopBarReveal() }
    AnimateTopBar(reveal, barFocused)
    return reveal
}

/** Runs the movement of [reveal], for a page that keeps it in its own state. */
@Composable
fun AnimateTopBar(reveal: TopBarReveal, barFocused: Boolean) {
    LaunchedEffect(reveal, barFocused) { if (barFocused) reveal.show() }
    LaunchedEffect(reveal) { reveal.run() }
}

/**
 * Slides the page up by [lift] while the top bar is away, and makes it that much taller so it
 * still reaches the bottom of the screen. Put it before the page's own size and padding.
 *
 * The page is measured once when the bar leaves and once when it is back; in between only its
 * layer moves. [resizeEachFrame] is for pages with something at their bottom edge that must stay
 * there: those are laid out along with the movement, so only use it where that is cheap.
 */
fun Modifier.slideWithTopBar(
    reveal: TopBarReveal,
    lift: Dp,
    resizeEachFrame: Boolean = false,
): Modifier = layout { measurable, constraints ->
    if (!constraints.hasBoundedHeight) {
        val placeable = measurable.measure(constraints)
        return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }
    val liftPx = lift.toPx()
    val extra = when {
        resizeEachFrame -> (liftPx * reveal.lifted).roundToInt()
        reveal.extended -> liftPx.roundToInt()
        else -> 0
    }
    val placeable = measurable.measure(
        constraints.copy(
            minHeight = if (constraints.hasFixedHeight) constraints.maxHeight + extra else constraints.minHeight,
            maxHeight = constraints.maxHeight + extra,
        )
    )
    layout(placeable.width, (placeable.height - extra).coerceIn(constraints.minHeight, constraints.maxHeight)) {
        if (resizeEachFrame) placeable.place(0, -extra)
        else placeable.placeWithLayer(0, 0) { translationY = -liftPx * reveal.lifted }
    }
}


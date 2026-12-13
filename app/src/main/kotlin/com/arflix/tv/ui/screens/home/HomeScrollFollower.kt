package com.arflix.tv.ui.screens.home

import android.os.SystemClock
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlin.math.exp

/**
 * Moves a Home list so that [index] lands at [scrollOffset], as one continuous motion.
 *
 * The motion is a critically damped spring that reads the live layout on every frame:
 * - a key press during a running scroll bends the current motion towards the new item
 *   and keeps its speed, instead of cancelling and starting again from zero;
 * - an item that changes width while the list moves (a focused card folding open or shut)
 *   is followed, so the list never needs a corrective jump at the end.
 *
 * One follower per list keeps the speed across the LaunchedEffect restarts that every
 * focus change causes.
 */
internal class HomeScrollFollower(
    /** Roughly how long a single step takes to come to rest. */
    settleMillis: Int = 240,
) {
    // A critically damped spring is 99% at rest after about 6.6 / omega seconds.
    private val omega = 6.6f / (settleMillis / 1000f)

    /** Scroll speed in px/s at the last frame, carried into the next scroll. */
    private var velocity = 0f
    private var lastFrameAtMs = 0L

    suspend fun scrollTo(state: LazyListState, index: Int, scrollOffset: Int = 0) {
        val now = SystemClock.elapsedRealtime()
        // Only keep the speed of a scroll that was still moving a moment ago.
        if (now - lastFrameAtMs > 64L) velocity = 0f
        state.scroll(MutatePriority.PreventUserInput) {
            var lastNanos = -1L
            var elapsedMs = 0f
            while (true) {
                val frameNanos = withFrameNanos { it }
                val dt = if (lastNanos < 0L) 1f / 60f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = frameNanos
                elapsedMs += dt * 1000f
                lastFrameAtMs = SystemClock.elapsedRealtime()

                val remaining = state.remainingScrollTo(index, scrollOffset)
                if ((abs(remaining) < 0.5f && abs(velocity) < 30f) || elapsedMs > 1_200f) {
                    if (abs(remaining) >= 0.01f) scrollBy(remaining)
                    velocity = 0f
                    break
                }
                // Analytic step of a critically damped spring on the remaining distance e:
                // e(t) = (e0 + (de0 + w e0) t) e^(-wt), with de0 = -velocity.
                val e0 = remaining
                val de0 = -velocity
                val decay = exp(-omega * dt)
                val e1 = (e0 + (de0 + omega * e0) * dt) * decay
                val de1 = (de0 - omega * (de0 + omega * e0) * dt) * decay
                val step = e0 - e1
                val consumed = scrollBy(step)
                velocity = -de1
                if (abs(step) > 0.5f && abs(consumed) < abs(step) * 0.5f) {
                    // Reached the end of the list: nothing left to move.
                    velocity = 0f
                    break
                }
            }
        }
        // When a newer target cancels this scroll, it carries on from the speed kept above.
    }
}

/** Pixels the list still has to scroll forward to put [index] at [scrollOffset]. */
private fun LazyListState.remainingScrollTo(index: Int, scrollOffset: Int): Float {
    if (firstVisibleItemIndex == index) {
        return (scrollOffset - firstVisibleItemScrollOffset).toFloat()
    }
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    visible.firstOrNull { it.index == index }?.let { return (it.offset + scrollOffset).toFloat() }
    if (visible.isEmpty()) return 0f
    // Not laid out yet: estimate from the average item span on screen.
    val span = visible.sumOf { it.size }.toFloat() / visible.size + info.mainAxisItemSpacing
    return (index - firstVisibleItemIndex) * span - firstVisibleItemScrollOffset + scrollOffset
}

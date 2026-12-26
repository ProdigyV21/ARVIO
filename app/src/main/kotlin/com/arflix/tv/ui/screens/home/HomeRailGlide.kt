package com.arflix.tv.ui.screens.home

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlinx.coroutines.currentCoroutineContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sign

/** Stiffness (1/s) of the spring that lands a rail: a single step is at rest after about 240 ms. */
private const val RAIL_SPRING = 27.5f

/** Upper limit for the stiffness when a fast glide is released close to its target. */
private const val RAIL_SPRING_MAX = 60f

/** Time constant (s) with which a held rail picks up its cruising speed. */
private const val RAIL_CRUISE_EASE = 0.04f

/** A held rail aims to cover the distance to the newest card in this time. Longer than the time
 *  between two held steps, so the next step always arrives before the rail comes to rest. */
private const val RAIL_CRUISE_MS = NETFLIX_HOLD_STEP_MS + 40L

/** A glide that stood still for this long starts again from rest. */
private const val RAIL_KEEP_SPEED_NANOS = 64_000_000L

/**
 * The motion of one rail towards its focused card, as the distance [position] (px) still to go.
 *
 * The speed belongs to the rail, not to one step: a key press during a running glide bends the
 * motion towards the new card and keeps its speed. While a key is held the rail cruises at a
 * constant speed that follows the pace of the steps; on release, and for single presses, a
 * critically damped spring brings it to rest without passing the card.
 */
internal class RailMotion(private val spring: Float = RAIL_SPRING) {
    var position = 0f
        private set

    /** px/s; negative while [position] shrinks from a card further on. */
    var velocity = 0f
        private set
    private var cruise = 0f
    private var held = false
    private var stiffness = spring

    val atRest: Boolean get() = position == 0f && velocity == 0f

    fun rest() {
        position = 0f
        velocity = 0f
    }

    fun retarget(distance: Float, held: Boolean, keepSpeed: Boolean) {
        position = distance
        this.held = held
        if (!keepSpeed) velocity = 0f
        cruise = abs(distance) * 1000f / RAIL_CRUISE_MS
        if (!held && distance != 0f && velocity * distance < 0f) {
            // Already on its way: land with the speed it has, without overshooting the card.
            stiffness = (abs(velocity) / abs(distance)).coerceIn(spring, RAIL_SPRING_MAX)
            velocity = -sign(distance) * min(abs(velocity), stiffness * abs(distance))
        } else {
            stiffness = spring
        }
    }

    /** Advances the motion by [dt] seconds. */
    fun advance(dt: Float) {
        if (held) advanceHeld(dt) else advanceSpring(dt)
        if (abs(position) < 0.5f && abs(velocity) < 30f) rest()
    }

    private fun advanceHeld(dt: Float) {
        if (position == 0f) return rest()
        val direction = -sign(position)
        val eased = velocity + (direction * cruise - velocity) * (1f - exp(-dt / RAIL_CRUISE_EASE))
        // Slows down only when no further step follows, as at the end of a row.
        velocity = if (eased * direction > 0f) direction * min(abs(eased), spring * abs(position)) else eased
        val next = position + velocity * dt
        position = if (next * position < 0f) 0f else next
    }

    private fun advanceSpring(dt: Float) {
        val decay = exp(-stiffness * dt)
        val pull = velocity + stiffness * position
        position = (position + pull * dt) * decay
        velocity = (velocity - stiffness * pull * dt) * decay
    }
}

/** Runs a [RailMotion] frame by frame. One per list, so the speed survives effect restarts. */
internal class RailGlide(spring: Float = RAIL_SPRING) {
    private val motion = RailMotion(spring)
    private var lastFrameNanos = 0L

    /** A glide is under way, or was cut short by a newer target. */
    val moving: Boolean get() = !motion.atRest

    fun stop() = motion.rest()

    /** Glides from [distance] px away to the card; [place] puts the list at the remaining distance. */
    suspend fun run(distance: Float, held: Boolean, place: (Float) -> Unit) {
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
            motion.rest()
            place(0f)
            return
        }
        place(distance)
        var first = true
        while (true) {
            val now = withFrameNanos { it }
            val since = now - lastFrameNanos
            val running = since in 1..RAIL_KEEP_SPEED_NANOS
            if (first) motion.retarget(distance, held, keepSpeed = running && moving)
            // A glide that takes over a running one continues from that one's last frame.
            val dt = if (first && !running) 1f / 60f else (since / 1_000_000_000f).coerceIn(0f, 0.05f)
            first = false
            lastFrameNanos = now
            motion.advance(dt)
            place(motion.position)
            if (motion.atRest) return
        }
    }
}

/** Where [index] stands: the pixels it must still travel to the start of the list. */
internal class RevealedItem(val item: LazyListItemInfo, private val scrolled: Float) {
    val distance: Float get() = item.offset + scrolled
}

/**
 * Finds [index] in the laid-out part of the list. An item just outside it is laid out first, by
 * scrolling the few pixels that bring it in; the returned distance counts those pixels back, so a
 * glide that starts from it continues from what was on screen. Null when it is too far away.
 */
internal suspend fun LazyListState.revealItem(index: Int, maxSteps: Int = 4): RevealedItem? {
    var scrolled = 0f
    repeat(maxSteps + 1) { attempt ->
        val info = layoutInfo
        info.visibleItemsInfo.firstOrNull { it.index == index }?.let { return RevealedItem(it, scrolled) }
        if (attempt == maxSteps) return null
        val first = info.visibleItemsInfo.firstOrNull() ?: return null
        val last = info.visibleItemsInfo.last()
        val nudge = when {
            index < first.index -> (first.offset - info.viewportStartOffset - info.mainAxisItemSpacing - 1).toFloat()
            else -> (last.offset + last.size + info.mainAxisItemSpacing - info.viewportEndOffset + 1).toFloat()
        }
        val consumed = scrollBy(nudge)
        if (consumed == 0f) return null
        scrolled += consumed
    }
    return null
}

package com.arflix.tv.ui.screens.settings

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import com.arflix.tv.ui.components.LocalSettingsRowPlacement
import com.arflix.tv.ui.components.SettingsRowPlacement
import com.arflix.tv.util.LocalDeviceType

/**
 * Per-section registry of [BringIntoViewRequester]s keyed by the row's
 * `contentFocusIndex`. Rows register via [settingsFocusSlot]; the scroll
 * effect invokes `bringIntoView()` on the requester for the focused index.
 *
 * This is Compose's native mechanism for nested-scroll focus-follow; it
 * correctly handles variable-height rows and arbitrary nesting depth
 * between the slot and the scrollable ancestor, replacing the old ratio
 * heuristic which failed on variable heights (the root cause of the
 * "focus moves but screen doesn't scroll" bug, e.g. reaching "Account").
 */
@OptIn(ExperimentalFoundationApi::class)
class SettingsFocusTracker {
    // Registration is only consumed by the focus coroutine on the main thread.
    // Keeping this as a regular map avoids invalidating the whole settings tree
    // once for every row that registers during composition.
    val requesters = mutableMapOf<Int, BringIntoViewRequester>()
    val coordinates = mutableMapOf<Int, androidx.compose.ui.layout.LayoutCoordinates>()
    var viewport: androidx.compose.ui.layout.LayoutCoordinates? = null

    /** Scroll distance that shows row [index] with [margin] px of what is around it. */
    fun revealDelta(index: Int, margin: Float = 0f): Float? {
        val parent = viewport?.takeIf { it.isAttached } ?: return null
        val child = coordinates[index]?.takeIf { it.isAttached } ?: return null
        return runCatching {
            val bounds = parent.localBoundingBoxOf(child, clipBounds = false)
            com.arflix.tv.ui.focus.focusRevealDelta(bounds.top - margin, bounds.bottom + margin, parent.size.height.toFloat())
        }.getOrNull()
    }
}

val LocalSettingsFocusTracker = compositionLocalOf<SettingsFocusTracker?> { null }

internal fun isRepeatedSettingsSelect(event: androidx.compose.ui.input.key.KeyEvent): Boolean =
    event.type == KeyEventType.KeyDown &&
        (event.key == Key.Enter || event.key == Key.DirectionCenter || event.key == Key.NumPadEnter) &&
        event.nativeKeyEvent.repeatCount > 0

/**
 * Gives [content] its own recompose scope, so state it reads (the selected section)
 * restarts only this block instead of the whole SettingsScreen body.
 */
@Composable
internal fun SettingsRecomposeScope(content: @Composable () -> Unit) = content()

/** The same for one row of a shared settings card, which draws itself by its [placement]. */
@Composable
internal fun SettingsRecomposeScope(placement: SettingsRowPlacement, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalSettingsRowPlacement provides placement, content = content)

/**
 * Scroll offset that puts a row in the MIDDLE of a lazy list instead of flush
 * against its top edge.
 *
 * `animateScrollToItem(index)` aligns the row with the top, which leaves no
 * context above it - on the categories screen that means a group being moved
 * around is always the topmost visible row. A negative offset pushes it down by
 * half the remaining viewport. LazyColumn clamps at both ends by itself, so the
 * first and last rows still sit flush and nothing scrolls into empty space.
 *
 * Returns 0 while the list has not been measured yet ([viewportSize] or
 * [itemSize] still 0), which falls back to the old top alignment for one frame.
 */
internal fun centeredScrollOffset(viewportSize: Int, itemSize: Int): Int =
    if (viewportSize <= 0 || itemSize <= 0 || itemSize >= viewportSize) 0
    else -((viewportSize - itemSize) / 2)

/**
 * Attach to the outermost modifier of a focusable settings row so that when
 * it gains focus the scroll container brings it fully into view. Pass the
 * same [index] the parent uses as its `focusedIndex == N` comparator.
 *
 * Sections that don't adopt this modifier fall back to the legacy ratio
 * scroll — this modifier is purely additive, non-regressive.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.settingsFocusSlot(index: Int): Modifier {
    val tracker = LocalSettingsFocusTracker.current ?: return this
    if (!LocalDeviceType.current.isTouchDevice()) {
        val owner = remember(tracker, index) { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        DisposableEffect(tracker, index) {
            onDispose { if (tracker.coordinates[index] === owner[0]) tracker.coordinates.remove(index) }
        }
        return this.testTag("settings-focus-$index").onGloballyPositioned {
            owner[0] = it
            tracker.coordinates[index] = it
        }
    }
    val requester = remember(index) { BringIntoViewRequester() }
    DisposableEffect(tracker, index, requester) {
        tracker.requesters[index] = requester
        onDispose {
            if (tracker.requesters[index] === requester) {
                tracker.requesters.remove(index)
            }
        }
    }
    return this.bringIntoViewRequester(requester)
}

internal enum class Zone {
    SIDEBAR, SECTION, CONTENT
}

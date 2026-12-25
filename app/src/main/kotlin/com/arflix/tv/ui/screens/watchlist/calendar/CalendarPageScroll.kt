package com.arflix.tv.ui.screens.watchlist.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.snapshots.Snapshot

/**
 * Vertical scrolling of the calendar page on TV. Compose's own TV rule moves whatever has focus
 * to 30% of the screen, which pushed the month name out of view as soon as a day got focus.
 */
@OptIn(ExperimentalFoundationApi::class)
internal class CalendarPageBringIntoViewSpec(private val scroll: ScrollState) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        // Also called while measuring: the page must not be measured again for every scrolled pixel.
        calendarPageScrollDistance(offset, size, containerSize, Snapshot.withoutReadObservation { scroll.value })
}

/**
 * Anything that fits on screen with the page at its top shows the page from the top, month name
 * included. Lower items, the releases of the day, scroll the page only as far as they need.
 */
internal fun calendarPageScrollDistance(offset: Float, size: Float, containerSize: Float, scrolled: Int): Float {
    val bottomOnPage = scrolled + offset + size
    if (bottomOnPage <= containerSize) return -scrolled.toFloat()
    return when {
        size > containerSize || offset < 0f -> offset
        offset + size > containerSize -> offset + size - containerSize
        else -> 0f
    }
}

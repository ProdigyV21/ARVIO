package com.arflix.tv.ui.screens.settings

import com.arflix.tv.util.withItemMoved

/**
 * A row that is carried through its list with the arrows. Only the page shows the new place while
 * it is held; it is saved once, when it is let go. [order] is the list as it was picked up.
 */
internal data class HeldSource(val id: String, val order: List<String>, val steps: Int = 0, val released: Boolean = false) {
    private val from: Int get() = order.indexOf(id)
    val position: Int get() = from + steps

    /** One place further, or null at the end of what it may move through. */
    fun moved(down: Boolean, within: IntRange): HeldSource? =
        copy(steps = steps + if (down) 1 else -1).takeIf { from >= 0 && it.position in within }
}

/**
 * [this] with [held] at its new place. Once the saved order has changed it is used as it is, so a
 * row that was let go neither jumps back nor moves twice.
 */
internal fun <T> List<T>.withHeld(held: HeldSource?, id: (T) -> String): List<T> {
    if (held == null || held.steps == 0 || map(id) != held.order) return this
    return withItemMoved(held.order.indexOf(held.id), held.position)
}

/** Playlists and portals are saved apart, so a list stays among its own kind. */
internal fun List<TvList>.rangeOf(id: String): IntRange {
    val section = firstOrNull { it.id == id }?.section ?: return IntRange.EMPTY
    return indexOfFirst { it.section == section }..indexOfLast { it.section == section }
}

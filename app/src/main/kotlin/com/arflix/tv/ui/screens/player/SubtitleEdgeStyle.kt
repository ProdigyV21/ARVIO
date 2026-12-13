package com.arflix.tv.ui.screens.player

/**
 * Subtitle style ("Bold", "Regular", "Normal", "Background") and outline colour, shared by the
 * player, Live TV, the settings and the previews.
 *
 * - Bold: bold text with an outline. Older builds also saved this look as "Outline".
 * - Regular: regular weight with an outline, readable over bright scenes without a box
 *   (shown as "Outline" in the settings).
 * - Normal: regular weight, nothing around it.
 * - Background: bold text on a dark box.
 */
object SubtitleEdgeStyle {
    const val DEFAULT_OUTLINE_COLOR = "Black"

    /** Settings cycle order. "Black" first, so a missing preference keeps today's look. */
    val OUTLINE_COLORS = listOf("Black", "Gray", "Blue", "Red", "Yellow", "White")

    const val REGULAR_OUTLINE = "Regular"

    private val STYLES = listOf("Bold", REGULAR_OUTLINE, "Normal", "Background")

    fun nextStyle(current: String?): String {
        val index = STYLES.indexOfFirst { it.equals(current, ignoreCase = true) }.coerceAtLeast(0)
        return STYLES[(index + 1).mod(STYLES.size)]
    }

    fun nextOutlineColor(current: String?): String {
        val index = OUTLINE_COLORS.indexOfFirst { it.equals(current, ignoreCase = true) }.coerceAtLeast(0)
        return OUTLINE_COLORS[(index + 1).mod(OUTLINE_COLORS.size)]
    }

    fun isBold(style: String?): Boolean =
        !style.equals("Normal", ignoreCase = true) && !style.equals(REGULAR_OUTLINE, ignoreCase = true)

    fun hasOutline(style: String?): Boolean =
        !style.equals("Normal", ignoreCase = true) && !style.equals("Background", ignoreCase = true)

    fun hasBackground(style: String?): Boolean = style.equals("Background", ignoreCase = true)

    /** ARGB of the outline; unknown values fall back to black. */
    fun outlineArgb(preference: String?): Int = when (preference?.lowercase()) {
        "gray", "grey" -> 0xFF4A4A4A.toInt()
        "blue" -> 0xFF0D3B8C.toInt()
        "red" -> 0xFF9B1111.toInt()
        "yellow" -> 0xFFFFD400.toInt()
        "white" -> 0xFFFFFFFF.toInt()
        else -> 0xFF000000.toInt()
    }

    fun outlineHex(preference: String?): String = String.format("#%06X", outlineArgb(preference) and 0xFFFFFF)
}

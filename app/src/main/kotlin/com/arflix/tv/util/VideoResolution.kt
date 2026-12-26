package com.arflix.tv.util

private val uhdLines = Regex("(?<!\\d)2160(?!\\d)")
private val uhdToken = Regex("(?<![\\p{L}\\p{N}])(?:4K(?!\\d)|UHD(?!\\d))", RegexOption.IGNORE_CASE)

/** "4K Remaster", "4K.Restored", "Mastered in 4K": where the picture came from, not its size. */
private val uhdMaster = Regex(
    "(?<![\\p{L}\\p{N}])(?:4K[\\s._-]*(?:digital(?:ly)?[\\s._-]*)?(?:re-?master|restor|scan|transfer)\\p{L}*" +
        "|(?:re-?)?mastered[\\s._-]*(?:in|from)[\\s._-]*4K)",
    RegexOption.IGNORE_CASE
)
private val hdLines = listOf("1080p", "720p", "480p")

/**
 * The picture size that a file name or label states: "4K", "1080p", "720p", "480p", or null.
 *
 * "4K" only counts as a word of its own. In "RM4k.1080p" and "4K Remastered 1080p" it says that a
 * 1080p file was made from a 4K master, and "1080p UHD BluRay" is made from a 4K disc.
 */
internal fun videoResolution(text: String): String? {
    if (uhdLines.containsMatchIn(text)) return "4K"
    val stated = hdLines.firstOrNull { text.contains(it, ignoreCase = true) }
    if (stated == null) return if (uhdToken.containsMatchIn(text)) "4K" else null
    val withoutMaster = uhdMaster.replace(text, " ")
    val uhd = uhdToken.findAll(withoutMaster).any { it.value.equals("4K", ignoreCase = true) }
    return if (uhd) "4K" else stated
}

internal fun isUhdVideo(text: String): Boolean = videoResolution(text) == "4K"

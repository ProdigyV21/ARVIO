package com.arflix.tv.data.download

import java.util.Locale

/**
 * Wraps [text] in a left-to-right isolate, so a size like "3.2 GB" or a "S01E02" code keeps its
 * order inside a right-to-left (Hebrew) sentence.
 */
internal fun ltrIsolate(text: String): String = "\u2066$text\u2069"

/**
 * A storage size as the Downloads screen and its messages show it (1024-based, so the free space
 * a message reports matches the screen's header), already isolated with [ltrIsolate]. The
 * no-break space keeps the number and its unit on one line when a message wraps.
 */
internal fun formatDownloadBytes(bytes: Long): String {
    if (bytes <= 0L) return ltrIsolate("0\u00A0MB")
    val gb = bytes / 1024.0 / 1024.0 / 1024.0
    if (gb >= 1.0) return ltrIsolate(String.format(Locale.US, "%.1f\u00A0GB", gb))
    val mb = bytes / 1024.0 / 1024.0
    return ltrIsolate(String.format(Locale.US, "%.0f\u00A0MB", mb))
}

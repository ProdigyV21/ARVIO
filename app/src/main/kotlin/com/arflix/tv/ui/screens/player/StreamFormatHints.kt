package com.arflix.tv.ui.screens.player

import com.arflix.tv.data.model.StreamSource
import java.util.Locale

private val PROGRESSIVE_EXTENSIONS = listOf(
    ".mkv", ".mp4", ".m4v", ".avi", ".mov", ".webm", ".ts", ".mpd", ".flv", ".wmv"
)

// "HLS" as its own word in an add-on's description ("4K • HLS • BluRay").
private val HLS_WORD_REGEX = Regex("(?<![A-Za-z0-9])HLS(?![A-Za-z0-9])", RegexOption.IGNORE_CASE)

// Some add-ons append a format tag after "|^|" in behaviorHints.filename, run together:
// "Movie.2160p.mkv|^|1080pHLSBluRayHEVC~1.9Mbps…". Only the upper-case tag counts there.
private const val FILENAME_TAG_SEPARATOR = "|^|"

/**
 * Whether an add-on says this stream is HLS while its address doesn't show it.
 *
 * Aggregators hand out an extensionless proxy link (`https://host/play/<id>?sig=…`) that
 * redirects to a playlist. ExoPlayer can't tell from that address that it is HLS, opens it as
 * a progressive file and fails with "unrecognized input format" (3003) on every source.
 */
internal fun streamHintsDeclareHls(url: String, stream: StreamSource?): Boolean {
    if (stream == null) return false
    val path = runCatching { java.net.URI(url.trim()).path }.getOrNull().orEmpty().lowercase(Locale.US)
    if (PROGRESSIVE_EXTENSIONS.any { path.endsWith(it) }) return false

    val filename = stream.behaviorHints?.filename.orEmpty()
    val tag = filename.substringAfter(FILENAME_TAG_SEPARATOR, missingDelimiterValue = "")
    if (tag.contains("HLS")) return true

    val texts = listOf(stream.description, stream.rawLabel, stream.addonTitle)
    if (texts.any { !it.isNullOrBlank() && HLS_WORD_REGEX.containsMatchIn(it) }) {
        // A description that names a progressive container too is not trusted.
        val combined = texts.filterNotNull().joinToString(" ").lowercase(Locale.US)
        val namesProgressive = Regex("(?<![a-z0-9])(mkv|mp4)(?![a-z0-9])").containsMatchIn(combined)
        return !namesProgressive
    }
    return false
}

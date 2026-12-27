package com.arflix.tv.music

/** Rows and lists use covers of 500 pixels; only the full player shows one large enough to need more. */
object MusicCovers {
    /** The same cover at 1000 pixels where the catalogue has it, otherwise [url] itself. */
    fun large(url: String?): String? =
        if (url != null && DEEZER_IMAGES in url) url.replace("/500x500-", "/1000x1000-") else url

    private const val DEEZER_IMAGES = ".dzcdn.net/images/"
}

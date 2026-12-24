package com.arflix.tv.ui.screens.tv

/**
 * How old the full guide of a playlist with at most 10,000 channels is, for the
 * "keep the cached guide or load the full one again" decision (#701).
 *
 * With an XMLTV guide this is the time since the last completed XMLTV load. The cached
 * EPG age is not usable for that: every short EPG refresh resets it, so it rarely
 * reached 24 hours and the full guide was never loaded again. Without XMLTV the
 * short EPG is the whole guide, so its age stays the right one.
 */
internal object SmallListGuideAge {
    /** After an XMLTV load that parsed nothing, wait this long before the next automatic try. */
    const val FailedXmltvRetryMs = 60 * 60_000L

    fun ageMs(
        xmltvGuide: Boolean,
        cachedEpgAgeMs: Long,
        fullGuideAgeMs: Long,
        xmltvFailureAgeMs: Long,
    ): Long {
        if (!xmltvGuide) return cachedEpgAgeMs
        // A recent failed load, with no successful one since: use the short EPG age as
        // before, so a broken guide URL is not downloaded again on every Live TV visit.
        if (xmltvFailureAgeMs < FailedXmltvRetryMs && xmltvFailureAgeMs < fullGuideAgeMs) {
            return cachedEpgAgeMs
        }
        return fullGuideAgeMs
    }
}

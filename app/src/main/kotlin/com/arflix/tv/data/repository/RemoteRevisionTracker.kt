package com.arflix.tv.data.repository

/**
 * The revision of the account document this device has read or written completely. The server gives
 * every save a new one, so any other revision holds something this device has not seen.
 */
internal class RemoteRevisionTracker {
    @Volatile private var known: String? = null

    fun isKnown(revision: String?): Boolean = !revision.isNullOrBlank() && revision == known

    fun rebase(revision: String?) {
        if (!revision.isNullOrBlank()) known = revision
    }
}

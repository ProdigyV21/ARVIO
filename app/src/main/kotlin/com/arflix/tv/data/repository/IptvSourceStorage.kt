package com.arflix.tv.data.repository

/**
 * How stored IPTV channel lists and guides are keyed and when an old copy may go.
 *
 * A stored key is "<owner>|<source signature>". Older builds used the profile id as owner, so
 * every profile with the same playlist downloaded and kept its own multi-GB copy of the guide.
 * Profiles now share one copy per identical source: an existing per-profile copy is adopted as
 * the shared one (nothing is downloaded again) and the other copies are removed by maintenance.
 */
internal object IptvSourceStorage {
    const val SHARED_OWNER = "shared"
    /** A source nobody refreshed for this long has no guide left in its ±7 day window. */
    const val STALE_AFTER_MS = 14L * 24L * 60L * 60_000L

    fun sharedKey(signature: String): String = "$SHARED_OWNER|$signature"

    fun signatureOf(key: String): String = key.substringAfter('|', "")

    /**
     * The key a source signature uses: the shared key once it exists, otherwise the most
     * recently refreshed per-profile copy (guide first, it is the large part), otherwise a new
     * shared key.
     */
    fun chooseKey(signature: String, channelSources: Map<String, Long>, guideSources: Map<String, Long>): String {
        val shared = sharedKey(signature)
        if (shared in guideSources || shared in channelSources) return shared
        return (guideSources.keys + channelSources.keys)
            .filter { signatureOf(it) == signature }
            .maxWithOrNull(compareBy<String>({ guideSources[it] ?: 0L }, { channelSources[it] ?: 0L }))
            ?: shared
    }

    /**
     * Stored keys that can be deleted: other copies of a source that is in use, and sources
     * that were not refreshed for [STALE_AFTER_MS]. Keys in [inUse] always stay.
     */
    fun keysToDelete(stored: Map<String, Long>, inUse: Set<String>, nowMs: Long): Set<String> {
        val signaturesInUse = inUse.mapTo(HashSet()) { signatureOf(it) }
        return stored.filter { (key, updatedMs) ->
            key !in inUse && (signatureOf(key) in signaturesInUse || nowMs - updatedMs > STALE_AFTER_MS)
        }.keys
    }
}

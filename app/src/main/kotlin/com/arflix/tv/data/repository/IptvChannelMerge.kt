package com.arflix.tv.data.repository

import java.util.Locale

/**
 * Finds channels that several sources (playlists or portals) carry, so Live TV can show
 * each of them once.
 *
 * Two channels are the same channel when they share a guide id (tvg-id), or, without
 * one, the same tvg-name. That is the same identity the source picker and the automatic
 * failover already use, so a merged row's picker always lists every copy it hides.
 *
 * The first source that carries a channel (the source order in Settings) keeps its rows.
 * A later source's copy is hidden behind that row. Rows of one source are never merged
 * with each other: a provider's HD/SD/backup rows stay as the provider listed them.
 */
internal object IptvChannelMerge {

    /** Guide ids some providers put on every channel without a real guide. */
    private val placeholderKeys = setOf("none", "null", "nil", "dummy", "0", "-", "n/a", "na", "no epg", "noepg", "unknown")

    /** The identity two copies of a channel share, or null when the channel has none. */
    fun key(epgId: String?, tvgName: String?): String? {
        fun normalize(value: String?): String? =
            value?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() && it !in placeholderKeys }
        return normalize(epgId) ?: normalize(tvgName)
    }

    /**
     * For each row (in store order), the index of the row it is merged into, or -1 when the
     * row stays visible.
     */
    inline fun <T> primaryIndices(
        rows: List<T>,
        sourceOf: (T) -> String,
        keyOf: (T) -> String?,
    ): IntArray {
        val result = IntArray(rows.size) { -1 }
        // key -> first row carrying it. Its source owns the key.
        val firstRow = HashMap<String, Int>()
        val firstSource = HashMap<String, String>()
        for (index in rows.indices) {
            val row = rows[index]
            val key = keyOf(row) ?: continue
            val source = sourceOf(row)
            val owner = firstSource[key]
            if (owner == null) {
                firstSource[key] = source
                firstRow[key] = index
            } else if (owner != source) {
                result[index] = firstRow.getValue(key)
            }
        }
        return result
    }
}

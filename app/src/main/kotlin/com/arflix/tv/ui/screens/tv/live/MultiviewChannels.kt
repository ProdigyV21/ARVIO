package com.arflix.tv.ui.screens.tv.live

import java.text.Normalizer

/** Longest list one picker tab shows; search narrows anything bigger. */
internal const val MULTIVIEW_PICKER_LIMIT = 300

/**
 * What the Live TV multiview picker can offer: every channel the guide can show (hidden and
 * locked groups are already gone), the favourites, and the group that is open in the guide.
 */
internal class MultiviewChannelCatalog(
    val channels: List<EnrichedChannel>,
    val favoriteIds: List<String>,
    val groupChannels: List<EnrichedChannel>,
    val nowTitle: (String) -> String?,
) {
    fun tile(channel: EnrichedChannel): MultiviewTile = channelMultiviewTile(channel.source, subtitle = nowTitle(channel.id))
}

internal data class MultiviewGroup(val name: String, val count: Int)

/** Favourites in their own order. */
internal fun multiviewFavoriteChannels(channels: List<EnrichedChannel>, favoriteIds: List<String>): List<EnrichedChannel> {
    if (favoriteIds.isEmpty()) return emptyList()
    val order = HashMap<String, Int>(favoriteIds.size * 2)
    favoriteIds.forEachIndexed { index, id -> order.putIfAbsent(id, index) }
    return channels.filter { it.id in order }.distinctBy { it.id }.sortedBy { order[it.id] }
}

/** The playlist's groups in playlist order, with how many channels each has. */
internal fun multiviewGroups(channels: List<EnrichedChannel>): List<MultiviewGroup> {
    val counts = LinkedHashMap<String, Int>()
    channels.forEach { channel ->
        val group = channel.source.group.trim()
        if (group.isNotEmpty()) counts[group] = (counts[group] ?: 0) + 1
    }
    return counts.map { (name, count) -> MultiviewGroup(name, count) }
}

internal fun multiviewChannelsInGroup(channels: List<EnrichedChannel>, group: String, limit: Int = MULTIVIEW_PICKER_LIMIT): List<EnrichedChannel> {
    val out = ArrayList<EnrichedChannel>()
    for (channel in channels) {
        if (out.size >= limit) break
        if (channel.source.group.trim() == group) out += channel
    }
    return out
}

/** Lower case without accents, so "Canal+ Sport" finds "canal+ sport" and "Télé" finds "tele". */
internal fun foldForMultiviewSearch(value: String): String =
    Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).filterNot { Character.getType(it) == Character.NON_SPACING_MARK.toInt() }

/**
 * Every word of the query must appear in the name (or, for a game, its title). Names that start
 * with the query come first, then names with a word that starts with it, then the rest.
 */
internal fun <T> multiviewSearch(items: List<T>, query: String, limit: Int = MULTIVIEW_PICKER_LIMIT, text: (T) -> String): List<T> {
    val folded = foldForMultiviewSearch(query).trim()
    if (folded.isEmpty()) return emptyList()
    val words = folded.split(' ').filter { it.isNotEmpty() }
    val starts = ArrayList<T>()
    val wordStarts = ArrayList<T>()
    val contains = ArrayList<T>()
    for (item in items) {
        val name = foldForMultiviewSearch(text(item))
        if (!words.all { name.contains(it) }) continue
        when {
            name.startsWith(folded) -> starts += item
            name.contains(" $folded") -> wordStarts += item
            else -> contains += item
        }
        if (starts.size >= limit) break
    }
    return (starts + wordStarts + contains).take(limit)
}

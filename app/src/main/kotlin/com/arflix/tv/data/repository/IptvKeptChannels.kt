package com.arflix.tv.data.repository

import android.content.Context
import com.arflix.tv.data.model.IptvChannel
import kotlinx.coroutines.flow.first

/**
 * Where the channels from before a change of the setup are. Every setup has its own saved list, so
 * adding or removing one source starts an empty one. Until that is filled, a source that is still
 * the same and does not answer is shown from the list before it.
 */
internal class IptvKeptChannelsStore(private val context: Context) {
    /** [idPrefixes] are what the channel ids of the sources that did not change start with. */
    data class Kept(val listKey: String, val idPrefixes: Set<String>)

    private val prefs get() = context.getSharedPreferences("iptv_kept_channels", Context.MODE_PRIVATE)

    fun read(listKey: String): Kept? {
        val lines = prefs.getString(listKey, null)?.split('\n') ?: return null
        return Kept(lines.first(), lines.drop(1).toSet())
    }

    fun write(listKey: String, kept: Kept?) {
        val editor = prefs.edit()
        if (kept == null) editor.remove(listKey)
        else editor.putString(listKey, (listOf(kept.listKey) + kept.idPrefixes).joinToString("\n"))
        editor.apply()
    }
}

/** Source id to channel id prefix, for the sources that are the same in both setups. */
internal fun IptvRepository.unchangedSources(previous: IptvConfig, next: IptvConfig): Map<String, String> {
    val playlistAddresses = activePlaylists(previous).associate { it.id to it.m3uUrl.trim() }
    val portals = activeStalkerLiveTvPortals(previous).associate { it.id to (it.portalUrl.trim() to it.macAddress.trim()) }
    return activePlaylists(next).filter { playlistAddresses[it.id] == it.m3uUrl.trim() }.associate { it.id to "${it.id}:" } +
        activeStalkerLiveTvPortals(next).filter { portals[it.id] == (it.portalUrl.trim() to it.macAddress.trim()) }
            .associate { it.id to "stalker:${it.id}:" }
}

private fun guideSetup(playlist: IptvPlaylistEntry) =
    Triple(playlist.epgUrl.trim(), playlist.epgUrls.orEmpty().map { it.trim() }, playlist.epgEnabled ?: true)

/** Called once the setup is no longer [previous]: remembers where the channels of its unchanged sources are. */
internal suspend fun IptvRepository.keepChannelsOfUnchangedSources(previous: IptvConfig) {
    val next = observeConfig().first()
    val from = sourceStatusKey(previous)
    val to = sourceStatusKey(next)
    if (from == to) return
    val same = unchangedSources(previous, next)
    sourceStatusStore.copy(from, to, same.keys)
    // Their guide shows at once as well, unless it now comes from somewhere else.
    val guides = activePlaylists(previous).associate { it.id to guideSetup(it) }
    val sameGuide = same - activePlaylists(next).filter { it.id in same && guides[it.id] != guideSetup(it) }.map { it.id }.toSet()
    runCatching { epgIndex.carryOver(from, to, sameGuide.values.toSet(), System.currentTimeMillis()) }
    val prefixes = same.values.toSet()
    // Changed twice before the new list was filled: the channels are still in the one before that.
    val older = keptChannels.read(from)
    val kept = if (older == null || prefixes.any { channelStore.idsWithPrefix(from, it).isNotEmpty() }) {
        IptvKeptChannelsStore.Kept(from, prefixes)
    } else {
        older.copy(idPrefixes = older.idPrefixes intersect prefixes)
    }
    keptChannels.write(from, null)
    keptChannels.write(to, kept.takeIf { it.listKey != to && it.idPrefixes.isNotEmpty() })
    if (older != null && older.listKey != kept.listKey && older.listKey != to) channelStore.deleteSource(older.listKey)
}

/** The setup is no longer [previous]: its saved list goes, unless the new one still needs channels from it. */
internal suspend fun IptvRepository.replaceSavedSources(previous: IptvConfig) {
    runCatching { keepChannelsOfUnchangedSources(previous) }
    val from = sourceStatusKey(previous)
    val keptKey = keptChannels.read(sourceStatusKey(observeConfig().first()))?.listKey
    deletePersistedSourceCaches(from, keepChannels = keptKey == from)
}

/** Every source of [config] was asked and the list is saved, so the one before it is no longer needed. */
internal fun IptvRepository.releaseKeptChannels(config: IptvConfig) {
    val key = currentEpgIndexKey(config)
    val kept = keptChannels.read(key) ?: return
    if (runCatching { channelStore.count(key) }.getOrDefault(0) == 0) return
    keptChannels.write(key, null)
    runCatching { channelStore.deleteSource(kept.listKey) }
}

internal fun IptvRepository.keptChannelsOf(listKey: String, idPrefix: String): List<IptvChannel> {
    val kept = keptChannels.read(listKey)?.takeIf { idPrefix in it.idPrefixes } ?: return emptyList()
    return runCatching { channelStore.channelsWithPrefix(kept.listKey, idPrefix) }.getOrDefault(emptyList())
}

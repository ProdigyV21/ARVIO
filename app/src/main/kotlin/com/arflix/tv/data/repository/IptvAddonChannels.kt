package com.arflix.tv.data.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvSnapshot
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val LargeIptvListChannelCount = 10_000
private const val ADDON_GUIDE_FILES_KEY = "addon_guide_files"

/** Add-on channels for the active list; null when the load itself failed. */
internal suspend fun IptvRepository.loadAddonLiveChannels(maxAgeMs: Long? = null): List<IptvChannel>? {
    val repository = addonLiveChannelsProvider?.get() ?: return emptyList()
    return try {
        (if (maxAgeMs == null) repository.loadChannels(stored = { storedAddonChannels(it) })
            else repository.loadChannels(maxAgeMs, { storedAddonChannels(it) }))
            .also {
                noteAddonGuideChannels(it, complete = true)
                rememberAddonFavorites(it, observeFavoriteChannels().first())
            }
    } catch (error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) throw error
        System.err.println("[AddonLive] load failed: ${error.message}")
        null
    }
}

/**
 * Keeps the [favoriteIds] among the add-on [channels] for Home, which has no other way to know
 * them after a restart when no playlist is set up. Done when a list comes in and when a channel
 * is starred, so it does not depend on Home rebuilding its row before the app is closed.
 */
private fun IptvRepository.rememberAddonFavorites(channels: List<IptvChannel>, favoriteIds: Collection<String>) {
    val wanted = favoriteIds.filterTo(HashSet()) { AddonLiveChannels.isAddonChannelId(it) }
    if (wanted.isEmpty()) return
    addonLiveChannelsProvider?.get()?.rememberFavorites(channels.filter { it.id in wanted })
}

/** [channelId] was just starred or unstarred; see [rememberAddonFavorites]. */
internal suspend fun IptvRepository.rememberStarredAddonChannel(channelId: String) {
    if (!AddonLiveChannels.isAddonChannelId(channelId)) return
    withContext(Dispatchers.IO) {
        val channel = cachedChannels.firstOrNull { it.id == channelId }
            ?: pagedChannelsByIds(listOf(channelId)).firstOrNull()
            ?: return@withContext
        rememberAddonFavorites(listOf(channel), listOf(channelId))
    }
}

private fun IptvRepository.storedAddonChannels(sourceId: String): List<IptvChannel> =
    runCatching { channelStore.channelsWithPrefix(currentEpgIndexKey, "$sourceId:") }.getOrDefault(emptyList())

/** Lets go of add-on lists in memory once a large channel store holds them. */
internal fun IptvRepository.releaseStoredAddonChannels(key: String) {
    val repository = addonLiveChannelsProvider?.get() ?: return
    runCatching {
        val storeIsLarge = channelStore.count(key) > LargeIptvListChannelCount
        repository.releaseStored(if (storeIsLarge) channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX) else emptySet())
    }
}

private fun IptvRepository.addonGuidePrefs() = context.getSharedPreferences("arvio_iptv_prefs", Context.MODE_PRIVATE)

internal fun IptvRepository.addonGuideFiles(): List<String> {
    addonGuideFilesCache?.let { return it }
    val saved = runCatching { addonGuidePrefs().getString(ADDON_GUIDE_FILES_KEY, null) }.getOrNull()
        ?.split(',')?.filter { it.isNotBlank() }.orEmpty()
    addonGuideFilesCache = saved
    return saved
}

/**
 * Picks the public guides for the add-on channels in [channels]. A list without add-on
 * rows only clears them when it is the add-ons' [complete] answer, because the in-memory
 * channels of a large playlist are a window that may hold none.
 */
internal fun IptvRepository.noteAddonGuideChannels(channels: List<IptvChannel>, complete: Boolean = false) {
    val addonRows = channels.asSequence().filter { AddonLiveChannels.isAddonChannelId(it.id) }
    if (!complete && addonRows.none()) return
    val guides = AddonGuideRegions.guidesFor(addonRows.map { it.name to it.group }, AddonGuideRegions.deviceGuide())
    if (guides == addonGuideFiles()) return
    addonGuideFilesCache = guides
    runCatching { addonGuidePrefs().edit().putString(ADDON_GUIDE_FILES_KEY, guides.joinToString(",")).apply() }
    System.err.println("[EPG] Add-on channel guides: $guides")
}

/**
 * [cached] with its add-on channels brought up to date: kept as they are while every
 * add-on source still has channels there, reloaded when a source was added or removed.
 * Null when nothing changed.
 */
internal suspend fun IptvRepository.refreshAddonChannelsIn(cached: List<IptvChannel>, config: IptvConfig): List<IptvChannel>? {
    val repository = addonLiveChannelsProvider?.get() ?: return null
    val sourceIds = runCatching { repository.sources() }.getOrElse {
        if (it is kotlinx.coroutines.CancellationException) throw it
        return null
    }.mapTo(HashSet()) { it.id }
    // A large playlist is held in memory as a startup window only; its add-on channels
    // sit at the end of the channel store, which the paged guide reads. Compare with the
    // store then, or the add-on would look new on every start and never reach the guide.
    val key = currentEpgIndexKey(config)
    val storeIsLarge = runCatching { channelStore.count(key) }.getOrDefault(0) > LargeIptvListChannelCount
    val cachedChannelIds: Set<String> = if (storeIsLarge) {
        runCatching { channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX) }.getOrDefault(emptySet())
    } else {
        cached.asSequence().filter { AddonLiveChannels.isAddonChannelId(it.id) }.map { it.id }.toHashSet()
    }
    val hasAddonChannels = cachedChannelIds.isNotEmpty()
    val cachedIds = cachedChannelIds.mapTo(HashSet()) { it.substringBefore(':') }
    if (sourceIds.isEmpty() && !hasAddonChannels) return null
    repository.noteCachedSources(cachedIds.filterTo(HashSet()) { it in sourceIds })
    fun merged(addonChannels: List<IptvChannel>): List<IptvChannel> {
        addonStoreSyncPending = true
        return cached.filterNot { AddonLiveChannels.isAddonChannelId(it.id) } + addonChannels
    }
    if (cachedIds == sourceIds && !repository.hasIncompleteLoad()) {
        // The store already has the latest lists; nothing to read back and compare.
        if (storeIsLarge && repository.areStored(sourceIds)) return null
        // Same sources: keep the cached channels now and refresh them in the background,
        // so a warm start never waits on an add-on. A newer list goes in on a later load.
        val known = repository.peekChannels(sourceIds, { storedAddonChannels(it) })
        if (known == null) {
            if (addonBackgroundRefresh.compareAndSet(false, true)) {
                iptvCacheScope.launch {
                    try { loadAddonLiveChannels() } finally { addonBackgroundRefresh.set(false) }
                }
            }
            return null
        }
        if (known.size == cachedChannelIds.size && known.all { it.id in cachedChannelIds }) {
            releaseStoredAddonChannels(key)
            return null
        }
        return merged(known)
    }
    val fresh = loadAddonLiveChannels() ?: return null
    if (!hasAddonChannels && fresh.isEmpty()) return null
    // An add-on with games only never shows up in the cache; that alone is no change.
    if (fresh.size == cachedChannelIds.size && fresh.all { it.id in cachedChannelIds }) return null
    return merged(fresh)
}

/**
 * A large playlist's guide reads the channel store, and the open Live TV screen reads it
 * when the published channels change. Swap the add-on rows in before those channels are
 * published, or the screen keeps the old total and providers until the next start.
 * Returns the list to go on with: when the store is no longer large (a long add-on list
 * is gone or got short), that is the whole stored list. [channels] holds only the first
 * rows of the playlist then, and saving those would drop the rest of it.
 */
internal fun IptvRepository.syncLargeStoreAddonRows(config: IptvConfig, channels: List<IptvChannel>): List<IptvChannel> {
    runCatching {
        val key = currentEpgIndexKey(config)
        val existingCount = channelStore.count(key)
        if (existingCount <= LargeIptvListChannelCount) return channels
        val addonChannels = channels.filter { AddonLiveChannels.isAddonChannelId(it.id) }
        val storedAddonIds = channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX)
        if (addonChannels.mapTo(HashSet()) { it.id } == storedAddonIds) return channels
        channelStore.replaceChannelsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX, addonChannels, System.currentTimeMillis())
        invalidatePagedChannelStoreCount()
        System.err.println("[IPTV-Paged] Add-on rows ${storedAddonIds.size} -> ${addonChannels.size} before publishing ($existingCount)")
        if (channelStore.count(key) <= LargeIptvListChannelCount) return channelStore.loadAll(key)
    }.onFailure { System.err.println("[IPTV-Paged] add-on row sync failed: ${it.message}") }
    return channels
}

/**
 * Live TV with add-on channels only: no playlist or portal to take a guide from.
 * A long list goes into the channel store and is paged from there, like a large
 * playlist; the snapshot then holds its first rows only.
 */
internal suspend fun IptvRepository.loadAddonOnlySnapshot(
    config: IptvConfig,
    forceReload: Boolean,
    allowNetworkEpgFetch: Boolean,
    addonChannels: suspend () -> List<IptvChannel>?,
    onChannelsReady: suspend (List<IptvChannel>) -> Unit,
): IptvSnapshot? {
    val key = currentEpgIndexKey(config)
    val storedCount = runCatching { channelStore.count(key) }.getOrDefault(0)
    if (storedCount > LargeIptvListChannelCount) {
        val repository = addonLiveChannelsProvider?.get()
        val sourceIds = runCatching { repository?.sources() }.getOrNull().orEmpty().mapTo(HashSet()) { it.id }
        if (!forceReload && cachedChannels.isNotEmpty() && repository?.areStored(sourceIds) == true) {
            return addonOnlySnapshot(config, cachedChannels, storedCount, allowNetworkEpgFetch)
        }
        if (cachedChannels.isEmpty() && sourceIds.isNotEmpty()) {
            // A long list saved earlier shows at once, while the add-ons are asked again.
            val window = runCatching { channelStore.window(key, 0, LargeListMemoryChannelLimit) }.getOrDefault(emptyList())
            if (window.isNotEmpty()) runCatching { onChannelsReady(window) }
        }
    }
    val channels = addonChannels() ?: return null
    if (channels.isEmpty()) {
        // The last add-on with channels is gone; its saved list must not stay in the guide.
        runCatching {
            if (storedCount > 0 && channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX).size == storedCount) {
                channelStore.deleteSource(key)
                invalidatePagedChannelStoreCount()
            }
        }
        return null
    }
    val paged = storeAddonOnlyChannels(key, channels) && channels.size > LargeIptvListChannelCount
    val shown = if (paged) channels.take(LargeListMemoryChannelLimit) else channels
    return addonOnlySnapshot(config, shown, channels.size, allowNetworkEpgFetch)
}

private suspend fun IptvRepository.addonOnlySnapshot(
    config: IptvConfig,
    channels: List<IptvChannel>,
    totalCount: Int,
    allowNetworkEpgFetch: Boolean,
): IptvSnapshot {
    cachedChannels = channels
    cachedGroupedChannels = buildGroupedChannels(channels)
    cachedPlaylistAt = System.currentTimeMillis()
    System.err.println("[AddonLive] add-on only snapshot channels=$totalCount network=$allowNetworkEpgFetch")
    val nowNext = runCatching {
        epgIndex.loadNowNext(currentEpgIndexKey(config), channels.asSequence().map { it.id }.toSet())
    }.getOrDefault(emptyMap())
    return IptvSnapshot(
        channels = channels,
        grouped = cachedGroupedChannels,
        nowNext = nowNext,
        favoriteGroups = observeFavoriteGroups().first(),
        favoriteChannels = observeFavoriteChannels().first(),
        hiddenGroups = observeHiddenGroups().first(),
        groupOrder = observeGroupOrder().first(),
        totalChannelCount = totalCount,
        loadedAt = Instant.now()
    )
}

/** Saves an add-on-only list when it is long, or when an earlier one was. True when the store holds it. */
private fun IptvRepository.storeAddonOnlyChannels(key: String, channels: List<IptvChannel>): Boolean = runCatching {
    val existingCount = channelStore.count(key)
    if (existingCount == 0 && channels.size <= LargeIptvListChannelCount) return false
    val storedIds = channelStore.idsWithPrefix(key, AddonLiveChannels.SOURCE_PREFIX)
    val unchanged = existingCount == channels.size && storedIds.size == channels.size && channels.all { it.id in storedIds }
    if (!unchanged) {
        channelStore.replaceAll(key, channels, System.currentTimeMillis())
        invalidatePagedChannelStoreCount()
        System.err.println("[IPTV-Paged] Add-on only store $existingCount -> ${channels.size}")
    }
    releaseStoredAddonChannels(key)
    true
}.getOrElse {
    System.err.println("[IPTV-Paged] add-on only store failed: ${it.message}")
    false
}

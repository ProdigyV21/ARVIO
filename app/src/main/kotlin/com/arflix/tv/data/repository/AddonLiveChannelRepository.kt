package com.arflix.tv.data.repository

import com.arflix.tv.data.api.StreamApi
import com.arflix.tv.data.api.StremioMetaPreview
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.IptvChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Loads the 24/7 channels of installed add-ons for Live TV and asks the add-on for a
 * channel's stream when it is tuned. See [AddonLiveChannels] for the id scheme.
 */
@Singleton
class AddonLiveChannelRepository @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val streams: StreamRepository,
    private val api: StreamApi,
) {
    private companion object {
        const val PAGE_WAVE = 4
        /** Per catalog. A catalog past this is an "everything" dump; its first pages still show. */
        const val MAX_CATALOG_CHANNELS = 5_000
        const val MAX_ADDON_CHANNELS = 12_000
        const val CACHE_MS = 6 * 60 * 60_000L
        const val STREAM_CACHE_MS = 10 * 60_000L
        /** An add-on that had games only is asked again after this long. */
        const val NO_CHANNELS_RECHECK_MS = 24 * 60 * 60_000L
    }

    // Add-ons whose catalogs held no channels at all (sports add-ons with games only), so a
    // warm Live TV start does not wait on them to find that out again.
    private val noChannelPrefs by lazy { context.getSharedPreferences("addon_live_channels", android.content.Context.MODE_PRIVATE) }

    private fun knownWithoutChannels(addon: Addon): Boolean {
        val at = noChannelPrefs.getLong(signature(addon), 0L)
        return at > 0L && System.currentTimeMillis() - at in 0..NO_CHANNELS_RECHECK_MS
    }

    private fun rememberChannelCount(addon: Addon, count: Int) {
        val key = signature(addon)
        noChannelPrefs.edit().apply {
            if (count == 0) putLong(key, System.currentTimeMillis()) else remove(key)
        }.apply()
        channelCountsVersion.update { it + 1 }
    }

    private val permits = Semaphore(5)
    private val loadMutex = Mutex()
    private data class Cached(val signature: String, val at: Long, val channels: List<IptvChannel>)
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Cached>()

    private data class ResolvedStreams(val at: Long, val streams: List<AddonLiveStream>, var index: Int = 0)
    private val streamCache = LinkedHashMap<String, ResolvedStreams>()

    // Sources that had channels in their last load (or in the channel cache at start).
    private val sourcesWithChannels = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
    // Bumped whenever an add-on turns out to have games only (or channels again).
    private val channelCountsVersion = kotlinx.coroutines.flow.MutableStateFlow(0)

    /**
     * Add-ons that put channels into Live TV, in install order. An add-on counts until a
     * load finds it has games only; from then on it stays a Sports source (rechecked daily).
     */
    fun observeSources(): Flow<List<AddonLiveSource>> =
        kotlinx.coroutines.flow.combine(streams.installedAddons, sourcesWithChannels, channelCountsVersion) { addons, withChannels, _ ->
            candidates(addons)
                .filter { (id, addon) -> id in withChannels || !knownWithoutChannels(addon) }
                .map { (id, addon) -> AddonLiveSource(id, addon.name.ifBlank { addon.id }) }
        }.distinctUntilChanged().flowOn(Dispatchers.IO)

    /** Sources the channel cache already holds channels of, before any add-on was asked. */
    fun noteCachedSources(sourceIds: Set<String>) {
        sourcesWithChannels.update { it + sourceIds }
    }

    /** Sources expected to have channels: add-ons last seen with games only are left out. */
    suspend fun sources(): List<AddonLiveSource> = withContext(Dispatchers.IO) {
        candidates(streams.installedAddons.first())
            .filterNot { (_, addon) -> knownWithoutChannels(addon) }
            .map { (id, addon) -> AddonLiveSource(id, addon.name.ifBlank { addon.id }) }
    }

    private fun candidates(addons: List<Addon>): List<Pair<String, Addon>> =
        addons.filter(AddonLiveChannels::isCandidate)
            .map { AddonLiveChannels.playlistId(it.id) to it }
            .distinctBy { it.first }

    private fun signature(addon: Addon): String =
        "${addon.id}|${addon.version}|${addon.url ?: addon.transportUrl}|" +
            AddonLiveChannels.channelCatalogs(addon).joinToString(",") { "${it.type}/${it.id}" }

    /**
     * Channels of every add-on source. A result younger than [maxAgeMs] is reused, so the
     * add-ons are not asked again on every Live TV load. An add-on that fails keeps its
     * last channels.
     */
    suspend fun loadChannels(maxAgeMs: Long = CACHE_MS): List<IptvChannel> = withContext(Dispatchers.IO) {
        val sources = candidates(streams.installedAddons.first()).filterNot { (_, addon) -> knownWithoutChannels(addon) }
        if (sources.isEmpty()) return@withContext emptyList()
        loadMutex.withLock {
            coroutineScope {
                sources.map { (sourceId, addon) -> async {
                    val signature = signature(addon)
                    val now = System.currentTimeMillis()
                    val cached = cache[sourceId]?.takeIf { it.signature == signature }
                    if (cached != null && now - cached.at in 0..maxAgeMs) return@async cached.channels
                    val startedAt = android.os.SystemClock.elapsedRealtime()
                    val loaded = runCatching { loadAddon(sourceId, addon) }.getOrElse { error ->
                        if (error is CancellationException) throw error
                        System.err.println("[AddonLive] ${addon.id} failed: ${error.message}")
                        null
                    }
                    System.err.println("[AddonLive] ${addon.id} channels=${loaded?.size} elapsed=${android.os.SystemClock.elapsedRealtime() - startedAt}ms")
                    if (loaded == null) return@async cached?.channels ?: cache[sourceId]?.channels.orEmpty()
                    cache[sourceId] = Cached(signature, now, loaded)
                    rememberChannelCount(addon, loaded.size)
                    sourcesWithChannels.update { if (loaded.isEmpty()) it - sourceId else it + sourceId }
                    loaded
                } }.awaitAll().flatten()
            }
        }
    }

    private suspend fun loadAddon(sourceId: String, addon: Addon): List<IptvChannel>? = coroutineScope {
        val catalogs = AddonLiveChannels.channelCatalogs(addon)
        var anyAnswered = false
        val perCatalog = catalogs.map { catalog -> async { loadCatalog(addon, catalog) } }.awaitAll()
        val result = LinkedHashMap<String, IptvChannel>()
        perCatalog.forEachIndexed { index, metas ->
            if (metas == null) return@forEachIndexed
            anyAnswered = true
            val catalog = catalogs[index]
            for (meta in metas) {
                if (result.size >= MAX_ADDON_CHANNELS) break
                val channel = meta.toChannel(sourceId, addon, catalog) ?: continue
                result.putIfAbsent(channel.id, channel)
            }
        }
        if (!anyAnswered && catalogs.isNotEmpty()) null else result.values.toList()
    }

    /** Channel items of one catalog; null when the add-on did not answer at all. */
    private suspend fun loadCatalog(addon: Addon, catalog: AddonCatalog): List<StremioMetaPreview>? {
        val paginated = catalog.extra.orEmpty().any { it.name == "skip" }
        suspend fun page(skip: Int?): List<StremioMetaPreview>? {
            val url = AddonLiveChannels.addonUrl(addon, "catalog", catalog.type, catalog.id, skip) ?: return emptyList()
            return permits.withPermit {
                try { withTimeoutOrNull(10_000) { api.getAddonCatalog(url) } }
                catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            }?.let { it.metas ?: it.items ?: emptyList() }
        }
        fun channelsOf(metas: List<StremioMetaPreview>) = metas.filter {
            AddonLiveChannels.isChannelItem(it.id, it.name, it.releaseInfo, it.released, it.description)
        }
        val first = page(if (paginated) 0 else null) ?: return null
        val channels = channelsOf(first).toMutableList()
        // A catalog of games and events: leave it to the Sports hub.
        if (channels.isEmpty() || !paginated || first.isEmpty()) return channels
        val seen = first.mapNotNullTo(HashSet()) { it.id }
        val pageSize = first.size
        var nextPage = 1
        var more = true
        while (more && channels.size < MAX_CATALOG_CHANNELS) {
            val wave = (nextPage until nextPage + PAGE_WAVE).toList()
            val pages = coroutineScope { wave.map { index -> async { page(index * pageSize) } }.awaitAll() }
            nextPage += wave.size
            for (metas in pages) {
                if (metas == null || metas.isEmpty()) { more = false; break }
                val fresh = metas.filter { it.id != null && seen.add(it.id) }
                if (fresh.isEmpty()) { more = false; break }
                channels += channelsOf(fresh)
                if (metas.size < pageSize) { more = false; break }
            }
        }
        return channels.take(MAX_CATALOG_CHANNELS)
    }

    private fun StremioMetaPreview.toChannel(sourceId: String, addon: Addon, catalog: AddonCatalog): IptvChannel? {
        val metaId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val rawName = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val displayName = AddonLiveChannels.cleanName(rawName)
        val itemType = type?.takeIf { AddonLiveChannels.isLiveType(it) } ?: catalog.type
        return IptvChannel(
            id = AddonLiveChannels.channelId(sourceId, metaId),
            name = displayName,
            streamUrl = AddonLiveChannels.streamMarker(addon.id, itemType, metaId),
            group = AddonLiveChannels.groupFor(genres, catalog),
            logo = (logo ?: poster)?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
            rawTitle = displayName,
            qualityLabel = AddonLiveChannels.qualityLabel(displayName),
        )
    }

    /**
     * A playable address for an add-on channel. Answers are kept for a few minutes;
     * [nextSource] moves on to the add-on's next stream after the current one failed.
     */
    suspend fun resolveStream(channel: IptvChannel, nextSource: Boolean = false): AddonLiveStream? = withContext(Dispatchers.IO) {
        val marker = AddonLiveChannels.parseStreamMarker(channel.streamUrl) ?: return@withContext null
        val now = System.currentTimeMillis()
        synchronized(streamCache) {
            streamCache[channel.id]?.takeIf { now - it.at in 0..STREAM_CACHE_MS && it.streams.isNotEmpty() }?.let { cached ->
                if (!nextSource) return@withContext cached.streams[cached.index]
                if (cached.index + 1 < cached.streams.size) {
                    cached.index += 1
                    return@withContext cached.streams[cached.index]
                }
            }
        }
        val addon = streams.installedAddons.first().firstOrNull {
            it.isInstalled && it.isEnabled && it.id == marker.addonId
        } ?: return@withContext null
        val url = AddonLiveChannels.addonUrl(addon, "stream", marker.type, marker.metaId) ?: return@withContext null
        val response = withTimeout(15_000) { api.getAddonStreams(url) }
        val playable = response.streams.orEmpty().mapNotNull { stream ->
            val target = stream.url?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?: return@mapNotNull null
            AddonLiveStream(
                name = stream.name ?: stream.title ?: addon.name,
                url = target,
                headers = stream.headers.orEmpty() + stream.behaviorHints?.headers.orEmpty() +
                    stream.behaviorHints?.proxyHeaders?.request.orEmpty(),
            )
        }.distinctBy { it.url }
        synchronized(streamCache) {
            if (playable.isEmpty()) streamCache.remove(channel.id)
            else streamCache[channel.id] = ResolvedStreams(now, playable)
            while (streamCache.size > 100) streamCache.remove(streamCache.keys.first())
        }
        playable.firstOrNull()
    }
}

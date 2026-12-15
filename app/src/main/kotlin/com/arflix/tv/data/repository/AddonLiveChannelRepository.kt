package com.arflix.tv.data.repository

import com.arflix.tv.data.api.StreamApi
import com.arflix.tv.data.api.StremioMetaPreview
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.IptvChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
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
        /** Background stream lookups at once; a tune never waits on these. */
        const val PREFETCH_PARALLEL = 2
        const val STREAM_PREFS_KEY = "stream_cache_v1"
        /** A load where some catalogs did not answer is tried again this soon. */
        const val INCOMPLETE_CACHE_MS = 2 * 60_000L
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
    private data class Cached(val signature: String, val at: Long, val channels: List<IptvChannel>, val complete: Boolean)
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Cached>()

    // Stream answers per channel, kept on disk so the last channels start at once after a restart.
    private val streamCache = AddonLiveStreamCache()
    private val streamPrefs by lazy { context.getSharedPreferences("addon_live_streams", android.content.Context.MODE_PRIVATE) }
    @Volatile private var streamCacheRestored = false
    // One add-on request per channel at a time: a tune joins a prefetch that is already running.
    private val inFlight = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<List<AddonLiveStream>>>()
    private val backgroundScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private val prefetchPermits = Semaphore(PREFETCH_PARALLEL)
    // The channels the latest prefetch call asked for; queued older ones are dropped.
    @Volatile private var wantedPrefetch: Set<String> = emptySet()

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
                    val maxAge = if (cached?.complete == false) minOf(maxAgeMs, INCOMPLETE_CACHE_MS) else maxAgeMs
                    if (cached != null && now - cached.at in 0..maxAge) return@async cached.channels
                    val startedAt = android.os.SystemClock.elapsedRealtime()
                    val loaded = runCatching { loadAddon(sourceId, addon) }.getOrElse { error ->
                        if (error is CancellationException) throw error
                        System.err.println("[AddonLive] ${addon.id} failed: ${error.message}")
                        null
                    }
                    System.err.println("[AddonLive] ${addon.id} channels=${loaded?.channels?.size} complete=${loaded?.complete} elapsed=${android.os.SystemClock.elapsedRealtime() - startedAt}ms")
                    if (loaded == null) return@async cached?.channels ?: cache[sourceId]?.channels.orEmpty()
                    // Catalogs that did not answer this time keep their channels from the last load.
                    val previous = cache[sourceId]?.channels.orEmpty()
                    val channels = if (loaded.complete || previous.isEmpty()) loaded.channels else {
                        val ids = loaded.channels.mapTo(HashSet()) { it.id }
                        loaded.channels + previous.filter { it.id !in ids && it.group !in loaded.groups }
                    }
                    cache[sourceId] = Cached(signature, now, channels, loaded.complete)
                    if (loaded.complete) {
                        rememberChannelCount(addon, channels.size)
                        sourcesWithChannels.update { if (channels.isEmpty()) it - sourceId else it + sourceId }
                    } else if (channels.isNotEmpty()) {
                        sourcesWithChannels.update { it + sourceId }
                    }
                    channels
                } }.awaitAll().flatten()
            }
        }
    }

    /**
     * The last loaded channels of [sourceIds] while all of them are younger than
     * [CACHE_MS], without asking any add-on; null when one is missing or old.
     */
    fun peekChannels(sourceIds: Set<String>): List<IptvChannel>? {
        val now = System.currentTimeMillis()
        return sourceIds.flatMap { id ->
            cache[id]?.takeIf { now - it.at in 0..CACHE_MS }?.channels ?: return null
        }
    }

    /** True while a recent load missed catalogs and is due to be asked again. */
    fun hasIncompleteLoad(): Boolean {
        val now = System.currentTimeMillis()
        return cache.values.any { !it.complete && now - it.at > INCOMPLETE_CACHE_MS }
    }

    private class AddonLoad(val channels: List<IptvChannel>, val complete: Boolean, val groups: Set<String>)

    private suspend fun loadAddon(sourceId: String, addon: Addon): AddonLoad? = coroutineScope {
        val catalogs = AddonLiveChannels.channelCatalogs(addon)
        var anyAnswered = false
        var allAnswered = true
        val perCatalog = catalogs.map { catalog -> async { loadCatalog(addon, catalog) } }.awaitAll()
        val result = LinkedHashMap<String, IptvChannel>()
        perCatalog.forEachIndexed { index, metas ->
            if (metas == null) { allAnswered = false; return@forEachIndexed }
            anyAnswered = true
            val catalog = catalogs[index]
            for (meta in metas) {
                if (result.size >= MAX_ADDON_CHANNELS) break
                val channel = meta.toChannel(sourceId, addon, catalog) ?: continue
                result.putIfAbsent(channel.id, channel)
            }
        }
        if (!anyAnswered && catalogs.isNotEmpty()) null
        else AddonLoad(result.values.toList(), allAnswered, result.values.mapTo(HashSet()) { it.group })
    }

    /** Channel items of one catalog; null when the add-on did not answer at all. */
    private suspend fun loadCatalog(addon: Addon, catalog: AddonCatalog): List<StremioMetaPreview>? {
        val paginated = catalog.extra.orEmpty().any { it.name == "skip" }
        suspend fun page(skip: Int?): List<StremioMetaPreview>? {
            val url = AddonLiveChannels.addonUrl(addon, "catalog", catalog.type, catalog.id, skip) ?: return emptyList()
            return permits.withPermit {
                // Slow add-ons build big catalogs on demand: the first page can take a while.
                try { withTimeoutOrNull(25_000) { api.getAddonCatalog(url) } }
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
     * A playable address for an add-on channel. Answers are kept until their signed address
     * expires (see [AddonLiveStreamCache]); [nextSource] moves on to the add-on's next stream
     * after the current one failed, or asks the add-on again when the answer is older.
     */
    suspend fun resolveStream(channel: IptvChannel, nextSource: Boolean = false): AddonLiveStream? = withContext(Dispatchers.IO) {
        if (AddonLiveChannels.parseStreamMarker(channel.streamUrl) == null) return@withContext null
        restoreStreamCache()
        val now = System.currentTimeMillis()
        var failedUrl: String? = null
        synchronized(streamCache) {
            if (!nextSource) {
                streamCache.current(channel.id, now)?.let { return@withContext it }
            } else {
                streamCache.next(channel.id, now)?.let {
                    persistStreamCache()
                    return@withContext it
                }
                failedUrl = streamCache.currentUrl(channel.id)
                streamCache.remove(channel.id)
            }
        }
        val playable = fetchStreams(channel, avoidUrl = failedUrl, joinRunning = !nextSource).await()
        synchronized(streamCache) { streamCache.current(channel.id, System.currentTimeMillis()) }
            ?: playable.firstOrNull()
    }

    /**
     * Asks the add-ons for these channels' streams in the background, nearest first, so a
     * later tune starts at once. A newer call replaces the queue; running lookups finish.
     * [onResolved] runs for each first stream (used to warm the player's format probe).
     */
    fun prefetchStreams(channels: List<IptvChannel>, onResolved: (suspend (IptvChannel, AddonLiveStream) -> Unit)? = null) {
        val targets = channels.asSequence()
            .filter { AddonLiveChannels.isAddonChannelId(it.id) && AddonLiveChannels.parseStreamMarker(it.streamUrl) != null }
            .distinctBy { it.id }
            .toList()
        wantedPrefetch = targets.mapTo(HashSet()) { it.id }
        if (targets.isEmpty()) return
        backgroundScope.launch {
            restoreStreamCache()
            for (channel in targets) {
                launch {
                    prefetchPermits.withPermit {
                        if (channel.id !in wantedPrefetch) return@withPermit
                        val cached = synchronized(streamCache) { streamCache.current(channel.id, System.currentTimeMillis()) }
                        if (cached != null) {
                            if (onResolved != null) runCatching { onResolved(channel, cached) }
                            return@withPermit
                        }
                        val streams = runCatching { fetchStreams(channel, avoidUrl = null, joinRunning = true).await() }
                            .getOrDefault(emptyList())
                        val first = streams.firstOrNull() ?: return@withPermit
                        if (onResolved != null) runCatching { onResolved(channel, first) }
                    }
                }
            }
        }
    }

    private fun fetchStreams(channel: IptvChannel, avoidUrl: String?, joinRunning: Boolean): kotlinx.coroutines.Deferred<List<AddonLiveStream>> {
        synchronized(inFlight) {
            if (joinRunning) inFlight[channel.id]?.takeIf { it.isActive }?.let { return it }
            var self: kotlinx.coroutines.Deferred<List<AddonLiveStream>>? = null
            val deferred = backgroundScope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
                try {
                    requestStreams(channel).also { playable ->
                        synchronized(streamCache) {
                            streamCache.put(channel.id, playable, System.currentTimeMillis(), avoidUrl)
                            persistStreamCache()
                        }
                    }
                } finally {
                    self?.let { inFlight.remove(channel.id, it) }
                }
            }
            self = deferred
            inFlight[channel.id] = deferred
            deferred.start()
            return deferred
        }
    }

    private suspend fun requestStreams(channel: IptvChannel): List<AddonLiveStream> {
        val marker = AddonLiveChannels.parseStreamMarker(channel.streamUrl) ?: return emptyList()
        val addon = streams.installedAddons.first().firstOrNull {
            it.isInstalled && it.isEnabled && it.id == marker.addonId
        } ?: return emptyList()
        val url = AddonLiveChannels.addonUrl(addon, "stream", marker.type, marker.metaId) ?: return emptyList()
        // Not a timeout exception: that is a cancellation, which the tune would swallow silently.
        val response = withTimeoutOrNull(15_000) { api.getAddonStreams(url) }
            ?: throw IllegalStateException("${addon.name.ifBlank { addon.id }} did not answer in time")
        return response.streams.orEmpty().mapNotNull { stream ->
            val target = stream.url?.trim()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?: return@mapNotNull null
            AddonLiveStream(
                name = stream.name ?: stream.title ?: addon.name,
                url = target,
                headers = stream.headers.orEmpty() + stream.behaviorHints?.headers.orEmpty() +
                    stream.behaviorHints?.proxyHeaders?.request.orEmpty(),
            )
        }.distinctBy { it.url }
    }

    private fun restoreStreamCache() {
        if (streamCacheRestored) return
        val json = runCatching { streamPrefs.getString(STREAM_PREFS_KEY, null) }.getOrNull()
        synchronized(streamCache) {
            if (streamCacheRestored) return
            streamCache.restore(json, System.currentTimeMillis())
            streamCacheRestored = true
        }
    }

    /** Caller holds the streamCache lock. */
    private fun persistStreamCache() {
        val json = streamCache.toJson(System.currentTimeMillis())
        streamPrefs.edit().putString(STREAM_PREFS_KEY, json).apply()
    }
}

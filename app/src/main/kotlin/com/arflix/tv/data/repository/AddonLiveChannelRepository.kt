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
        const val PAGE_ATTEMPTS = 3
        /**
         * Only there to stop an add-on whose catalog never ends. Real lists run to 70,000+
         * channels, as long as the largest IPTV playlists, and are shown completely.
         */
        const val MAX_ADDON_CHANNELS = 150_000
        /** Live TV waits this long for an add-on; what a long list has by then shows first. */
        const val FIRST_PART_MS = 15_000L
        /** The same for a list that nothing is known of yet, while the screen has nothing else to show. */
        const val NEW_LIST_PART_MS = 2_500L
        const val CACHE_MS = 6 * 60 * 60_000L
        /** Background stream lookups at once; a tune never waits on these. */
        const val PREFETCH_PARALLEL = 2
        const val STREAM_PREFS_KEY = "stream_cache_v1"
        const val FAVORITES_PREFS_KEY = "favorite_channels_v1"
        const val MAX_REMEMBERED_FAVORITES = 300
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

    /** Shortened by tests. */
    internal var firstPartMs = FIRST_PART_MS
    internal var newListPartMs = NEW_LIST_PART_MS

    private val permits = Semaphore(5)
    private val loadMutex = Mutex()
    /** [channels] is null when the channel store holds the list and memory does not. */
    private class Cached(val signature: String, val at: Long, val channels: List<IptvChannel>?, val complete: Boolean)
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Cached>()
    // Guarded by itself.
    private val running = HashMap<String, RunningLoad>()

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

    private val favoriteLock = Any()
    // Guarded by favoriteLock; null until read from disk.
    private var rememberedFavorites: Map<String, IptvChannel>? = null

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
     *
     * A long list does not hold this up: after [FIRST_PART_MS] the channels that are in are
     * returned, completed with the last known ones, and the rest keeps loading. [listsChanged]
     * turns true when it is done; calling this or [peekChannels] then gives the whole list.
     *
     * [stored] reads a source's channels back from the channel store; lists that are kept
     * there are not held in memory (see [releaseStored]).
     *
     * [isNew] says that nothing is saved for a source. It is given when Live TV has no other
     * channels: a new list then hands out its first part much sooner, and an add-on that does
     * not answer no longer holds up the ones that do.
     */
    suspend fun loadChannels(
        maxAgeMs: Long = CACHE_MS,
        stored: (sourceId: String) -> List<IptvChannel> = { emptyList() },
        isNew: ((sourceId: String) -> Boolean)? = null,
    ): List<IptvChannel> = withContext(Dispatchers.IO) {
        listsChanged.value = false
        val sources = candidates(streams.installedAddons.first()).filterNot { (_, addon) -> knownWithoutChannels(addon) }
        if (sources.isEmpty()) return@withContext emptyList()
        val anyChannels = isNew?.let { kotlinx.coroutines.Job() }
        loadMutex.withLock {
            coroutineScope {
                sources.map { (sourceId, addon) ->
                    async {
                        loadSource(sourceId, addon, maxAgeMs, stored, isNew?.invoke(sourceId) == true, anyChannels)
                            .also { if (it.isNotEmpty()) anyChannels?.complete() }
                    }
                }.awaitAll().flatten()
            }
        }
    }

    private suspend fun loadSource(
        sourceId: String,
        addon: Addon,
        maxAgeMs: Long,
        stored: (String) -> List<IptvChannel>,
        isNew: Boolean,
        anyChannels: kotlinx.coroutines.CompletableJob?,
    ): List<IptvChannel> {
        val signature = signature(addon)
        val cached = cache[sourceId]?.takeIf { it.signature == signature }
        val maxAge = if (cached?.complete == false) minOf(maxAgeMs, INCOMPLETE_CACHE_MS) else maxAgeMs
        if (cached != null && System.currentTimeMillis() - cached.at in 0..maxAge) {
            (cached.channels ?: stored(sourceId)).takeIf { it.isNotEmpty() || cached.channels != null }?.let { return it }
        }
        fun previous() = cache[sourceId]?.channels ?: stored(sourceId)
        val load = synchronized(running) {
            running[sourceId]?.takeIf { it.signature == signature && it.job.isActive } ?: run {
                running.remove(sourceId)?.job?.cancel()
                RunningLoad(signature, AddonLiveChannels.channelCatalogs(addon)).also { load ->
                    load.job = backgroundScope.async { finishLoad(sourceId, addon, load, ::previous) }
                    running[sourceId] = load
                }
            }
        }
        withTimeoutOrNull(if (isNew) minOf(newListPartMs, firstPartMs) else firstPartMs) { load.job.join() }
        // Nothing in yet: an empty Live TV helps nobody, so wait for the first channels.
        if (load.job.isActive) {
            kotlinx.coroutines.selects.select<Unit> {
                load.job.onJoin { }
                load.hasChannels.onJoin { }
                if (anyChannels != null) anyChannels.onJoin { }
            }
        }
        val partial = synchronized(load) {
            if (load.finished || !load.job.isActive) null else {
                load.handedOutPart = true
                load.progress()
            }
        }
        if (partial == null) {
            return cache[sourceId]?.takeIf { it.signature == signature }?.channels ?: previous()
        }
        System.err.println("[AddonLive] ${addon.id} first part=${partial.channels.size}, loading the rest")
        val channels = AddonLiveChannels.keepMissing(partial.channels, previous(), partial.finishedGroups)
        if (channels.isNotEmpty()) sourcesWithChannels.update { it + sourceId }
        return channels
    }

    /** Runs a load to its end, independent of the screen that asked for it. */
    private suspend fun finishLoad(sourceId: String, addon: Addon, load: RunningLoad, previous: () -> List<IptvChannel>) {
        val startedAt = android.os.SystemClock.elapsedRealtime()
        val loaded = try {
            loadAddon(sourceId, addon, load)
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            System.err.println("[AddonLive] ${addon.id} failed: ${error.message}")
            null
        }
        System.err.println("[AddonLive] ${addon.id} channels=${loaded?.channels?.size} complete=${loaded?.complete} elapsed=${android.os.SystemClock.elapsedRealtime() - startedAt}ms")
        if (loaded != null) {
            // Catalogs that did not answer this time keep their channels from the last load.
            val channels = if (loaded.complete) loaded.channels
                else AddonLiveChannels.keepMissing(loaded.channels, previous(), loaded.finishedGroups)
            cache[sourceId] = Cached(load.signature, System.currentTimeMillis(), channels, loaded.complete)
            if (loaded.complete) {
                rememberChannelCount(addon, channels.size)
                sourcesWithChannels.update { if (channels.isEmpty()) it - sourceId else it + sourceId }
            } else if (channels.isNotEmpty()) {
                sourcesWithChannels.update { it + sourceId }
            }
        }
        val announce = synchronized(load) { load.finished = true; load.handedOutPart }
        synchronized(running) { if (running[sourceId] === load) running.remove(sourceId) }
        if (announce && loaded != null) listsChanged.value = true
    }

    /** True once a list that was handed out in part has loaded further; false after the next [loadChannels]. */
    val listsChanged = kotlinx.coroutines.flow.MutableStateFlow(false)

    /**
     * The last loaded channels of [sourceIds] while all of them are younger than
     * [CACHE_MS], without asking any add-on; null when one is missing or old.
     */
    fun peekChannels(sourceIds: Set<String>, stored: (sourceId: String) -> List<IptvChannel> = { emptyList() }): List<IptvChannel>? {
        listsChanged.value = false
        val now = System.currentTimeMillis()
        val fresh = sourceIds.map { id -> cache[id]?.takeIf { now - it.at in 0..CACHE_MS } ?: return null }
        return sourceIds.zip(fresh).flatMap { (id, cached) -> cached.channels ?: stored(id) }
    }

    /** True when the channel store holds the latest list of all [sourceIds], so there is nothing to compare. */
    fun areStored(sourceIds: Set<String>): Boolean {
        val now = System.currentTimeMillis()
        return sourceIds.isNotEmpty() && sourceIds.all { id ->
            cache[id]?.let { it.channels == null && now - it.at in 0..CACHE_MS } == true
        }
    }

    /** Drops lists from memory that the channel store holds completely ([storedIds]). */
    fun releaseStored(storedIds: Set<String>) {
        for ((sourceId, cached) in cache) {
            val channels = cached.channels
            if (channels == null) {
                // Its rows were replaced, e.g. by another profile's add-ons: load it again.
                if (storedIds.none { it.startsWith("$sourceId:") }) cache.remove(sourceId, cached)
                continue
            }
            if (!cached.complete || channels.isEmpty() || channels.any { it.id !in storedIds }) continue
            cache.replace(sourceId, cached, Cached(cached.signature, cached.at, null, true))
        }
    }

    /** True while a recent load missed catalogs and is due to be asked again. */
    fun hasIncompleteLoad(): Boolean {
        val now = System.currentTimeMillis()
        return cache.values.any { !it.complete && now - it.at > INCOMPLETE_CACHE_MS }
    }

    private class AddonLoad(val channels: List<IptvChannel>, val complete: Boolean, val finishedGroups: Set<String>)

    /** A load in progress; its catalogs fill up page by page. */
    private inner class RunningLoad(val signature: String, val catalogs: List<AddonCatalog>) {
        lateinit var job: kotlinx.coroutines.Deferred<Unit>
        val hasChannels = kotlinx.coroutines.Job()
        // Guarded by this load.
        var finished = false
        var handedOutPart = false
        private val items = List(catalogs.size) { ArrayList<AddonCatalogChannel>() }
        private val answers = arrayOfNulls<Boolean>(catalogs.size)
        private val groupNames = HashMap<String, String>()

        fun add(catalog: Int, channels: List<AddonCatalogChannel>): Int = synchronized(this) {
            for (item in channels) {
                // A long list has few groups: share their names instead of keeping one per channel.
                val group = groupNames.getOrPut(item.channel.group) { item.channel.group }
                items[catalog] += if (group === item.channel.group) item else AddonCatalogChannel(item.channel.copy(group = group), item.hasOwnGroup)
            }
            if (channels.isNotEmpty()) hasChannels.complete()
            items[catalog].size
        }

        fun answered(catalog: Int, complete: Boolean) = synchronized(this) { answers[catalog] = complete }

        fun progress(): AddonLoad = synchronized(this) {
            val done = catalogs.indices.filter { answers[it] == true }
            AddonLoad(
                channels = AddonLiveChannels.mergeCatalogs(items.map { AddonCatalogChannels(it) }, MAX_ADDON_CHANNELS),
                complete = done.size == catalogs.size,
                finishedGroups = done.flatMapTo(HashSet()) { index -> items[index].map { it.channel.group } } -
                    (catalogs.indices - done.toSet()).flatMapTo(HashSet()) { index -> items[index].map { it.channel.group } },
            )
        }
    }

    private suspend fun loadAddon(sourceId: String, addon: Addon, load: RunningLoad): AddonLoad? = coroutineScope {
        val answers = load.catalogs.mapIndexed { index, catalog -> async {
            AddonLiveChannels.readCatalog(
                paginated = catalog.extra.orEmpty().any { it.name == "skip" },
                limit = MAX_ADDON_CHANNELS,
                pagesAtOnce = PAGE_WAVE,
                page = { skip -> catalogPage(addon, catalog, skip) },
                onItems = { metas -> load.add(index, metas.mapNotNull { it.toCatalogChannel(sourceId, addon, catalog) }) },
            ).also { load.answered(index, it == true) }
        } }.awaitAll()
        if (load.catalogs.isNotEmpty() && answers.all { it == null }) null else load.progress()
    }

    private suspend fun catalogPage(addon: Addon, catalog: AddonCatalog, skip: Int?): List<StremioMetaPreview>? {
        val url = AddonLiveChannels.addonUrl(addon, "catalog", catalog.type, catalog.id, skip) ?: return emptyList()
        // A long list takes hundreds of requests: one that fails is asked again before its
        // channels are given up. The first page is not, or a dead add-on would take twice as long.
        repeat(if ((skip ?: 0) > 0) PAGE_ATTEMPTS else 1) { attempt ->
            if (attempt > 0) kotlinx.coroutines.delay(1_000L * attempt)
            val response = permits.withPermit {
                // Slow add-ons build big catalogs on demand: the first page can take a while.
                try { withTimeoutOrNull(25_000) { api.getAddonCatalog(url) } }
                catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            }
            if (response != null) return response.metas ?: response.items ?: emptyList()
        }
        return null
    }

    private fun StremioMetaPreview.toCatalogChannel(sourceId: String, addon: Addon, catalog: AddonCatalog): AddonCatalogChannel? {
        if (!AddonLiveChannels.isChannelItem(id, name, releaseInfo, released, description)) return null
        return toChannel(sourceId, addon, catalog)?.let { AddonCatalogChannel(it, AddonLiveChannels.hasOwnGroup(genres)) }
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

    /**
     * Keeps favorite channels on disk, so Home can play them after a restart without loading the
     * add-on's whole list. Holds no playable address: a channel's own is only a marker.
     */
    fun rememberFavorites(channels: Collection<IptvChannel>) {
        val addonChannels = channels.filter { AddonLiveChannels.isAddonChannelId(it.id) }
        if (addonChannels.isEmpty()) return
        synchronized(favoriteLock) {
            val known = readFavorites()
            val updated = LinkedHashMap(known)
            addonChannels.forEach { updated[it.id] = it }
            while (updated.size > MAX_REMEMBERED_FAVORITES) updated.remove(updated.keys.first())
            if (updated == known) return
            rememberedFavorites = updated
            noChannelPrefs.edit().putString(FAVORITES_PREFS_KEY, addonChannelsToJson(updated.values)).apply()
        }
    }

    /** The remembered channels of [ids] whose add-on is still installed and switched on. */
    suspend fun rememberedFavorites(ids: Collection<String>): List<IptvChannel> = withContext(Dispatchers.IO) {
        val known = synchronized(favoriteLock) { readFavorites() }
        val channels = ids.mapNotNull { known[it] }
        if (channels.isEmpty()) return@withContext emptyList()
        val active = sources().mapTo(HashSet()) { it.id }
        channels.filter { it.id.substringBefore(':') in active }
    }

    /** Caller holds [favoriteLock]. */
    private fun readFavorites(): Map<String, IptvChannel> = rememberedFavorites
        ?: addonChannelsFromJson(runCatching { noChannelPrefs.getString(FAVORITES_PREFS_KEY, null) }.getOrNull())
            .associateBy { it.id }.also { rememberedFavorites = it }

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

internal fun addonChannelsToJson(channels: Collection<IptvChannel>): String =
    org.json.JSONArray().apply {
        channels.forEach { channel ->
            put(org.json.JSONObject().put("id", channel.id).put("name", channel.name).put("stream", channel.streamUrl)
                .put("group", channel.group).putOpt("logo", channel.logo).putOpt("quality", channel.qualityLabel))
        }
    }.toString()

internal fun addonChannelsFromJson(json: String?): List<IptvChannel> = runCatching {
    val array = org.json.JSONArray(json ?: return emptyList())
    (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        fun text(key: String) = item.optString(key).takeIf { it.isNotBlank() }
        val name = text("name") ?: return@mapNotNull null
        IptvChannel(
            id = text("id") ?: return@mapNotNull null,
            name = name,
            streamUrl = text("stream") ?: return@mapNotNull null,
            group = item.optString("group"),
            logo = text("logo"),
            qualityLabel = text("quality"),
        )
    }
}.getOrDefault(emptyList())

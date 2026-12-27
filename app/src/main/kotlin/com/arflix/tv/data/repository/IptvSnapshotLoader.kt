package com.arflix.tv.data.repository

import com.arflix.tv.R
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import com.arflix.tv.data.model.IptvSnapshot
import com.arflix.tv.data.repository.IptvRepository.EpgNotModifiedException
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.appString
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val staleAfterMs = 24 * 60 * 60_000L
private val playlistCacheMs = staleAfterMs
private const val epgEmptyRetryMs = 30_000L
private val completeEpgCoverageTarget = 0.98f
internal const val startupShortEpgChannelLimit = 24

internal fun buildGroupedChannels(channels: List<IptvChannel>): Map<String, List<IptvChannel>> =
    channels.groupBy { it.group.ifBlank { "Uncategorized" } }

internal suspend fun IptvRepository.loadSnapshotImpl(
    forcePlaylistReload: Boolean,
    forceEpgReload: Boolean,
    allowNetworkEpgFetch: Boolean,
    allowBroadShortEpg: Boolean,
    onProgress: (IptvLoadProgress) -> Unit,
    onChannelsReady: suspend (List<IptvChannel>) -> Unit,
): IptvSnapshot {
    // Taken before the lock on purpose: it is the moment this caller asked
    // for data, not the moment it got its turn. A forced reload uses it to
    // tell "the list is from before I asked" from "someone downloaded it
    // while I was waiting" — the second entry point reacting to a single
    // configuration change is the latter, and must not download again.
    val requestedAtMs = System.currentTimeMillis()
    return withContext(Dispatchers.IO) {
        loadMutex.withLock {
        cleanupStaleEpgTempFiles()
        onProgress(IptvLoadProgress(context.appString(R.string.iptv_starting_load), 2))
        val now = System.currentTimeMillis()
        val config = observeConfig().first()
        val profileId = profileManager.getProfileIdSync()
        ensureCacheOwnership(profileId, config)
        cleanupIptvCacheDirectory()
        val activePlaylists = activePlaylists(config)
        // Channel loading only: a portal switched off for live TV keeps
        // serving movies and series, it just contributes no channels here.
        val stalkerPortals = activeStalkerLiveTvPortals(config)
        // Add-on channels load next to the playlists; started on demand, because a warm start keeps
        // the ones in the channel cache and must not wait for the add-ons.
        var addonChannelsJob: kotlinx.coroutines.Deferred<List<IptvChannel>?>? = null
        fun addonChannelsAsync() = addonChannelsJob ?: async {
            loadAddonLiveChannels(
                maxAgeMs = if (forcePlaylistReload) 10 * 60_000L else null,
                addonsOnly = activePlaylists.isEmpty() && stalkerPortals.isEmpty(),
            )
        }.also { addonChannelsJob = it }
        if (activePlaylists.isEmpty() && stalkerPortals.isEmpty()) {
            loadAddonOnlySnapshot(config, forcePlaylistReload, allowNetworkEpgFetch, { addonChannelsAsync().await() }, onChannelsReady)
                ?.let { return@withContext it }
            return@withContext IptvSnapshot(
                channels = emptyList(),
                grouped = emptyMap(),
                nowNext = emptyMap(),
                favoriteGroups = observeFavoriteGroups().first(),
                favoriteChannels = observeFavoriteChannels().first(),
                loadedAt = Instant.now()
            )
        }

        // ── Stalker Portal path ──
        // Load every enabled Stalker portal in parallel with M3U/Xtream
        // playlists when both are configured (hybrid mode). Stalker-only
        // (no playlists) keeps the legacy early-return behavior.
        // A forced reload asks for data that is newer than the request, so
        // a list remembered from before it is skipped — but one downloaded
        // while this caller waited for the lock counts, and a download that
        // is already running is shared. Skipping every remembered list
        // instead made two entry points reacting to the same configuration
        // change pull the full channel list twice (measured: 2 x 27.67 MB
        // on every playlist toggle).
        val stalkerChannelsDeferred = if (stalkerPortals.isNotEmpty()) {
            async {
                onProgress(IptvLoadProgress(context.appString(R.string.iptv_connecting_stalker), 10))
                loadStalkerChannels(
                    stalkerPortals,
                    freshSinceMs = if (forcePlaylistReload) requestedAtMs else 0L
                ).also { (_, portalChannels) ->
                    // Told as soon as it is known: a slow playlist next to it may take a minute more.
                    // A refresh that was replaced by a newer one says nothing.
                    currentCoroutineContext().ensureActive()
                    recordPortalStatuses(config, stalkerPortals, portalChannels)
                }
            }
        } else {
            null
        }

        // Stalker-only mode: no playlists configured → return Stalker channels directly.
        if (activePlaylists.isEmpty() && stalkerPortals.isNotEmpty()) {
            addonChannelsAsync()
            // A list saved earlier shows at once, while the portals are asked again.
            if (cachedChannels.isEmpty()) {
                readChannelCache(config)?.channels?.takeIf { it.isNotEmpty() }?.let { saved -> runCatching { onChannelsReady(saved) } }
            }
            val (stalkerApis, portalChannels) = stalkerChannelsDeferred?.await()
                ?: (emptyMap<String, com.arflix.tv.data.api.StalkerApi>() to emptyList<IptvChannel>())
            unreachableSourceNames.value = stalkerPortals.filter { it.id !in stalkerApis.keys }.map { it.name.ifBlank { it.id } }
            // A portal that is down keeps the channels it had.
            val keptPortalChannels = stalkerPortals
                .filter { portal -> portalChannels.none { it.id.startsWith("stalker:${portal.id}:") } }
                .flatMap { savedChannelsOf(config, "stalker:${it.id}:") }
            val stalkerChannels = portalChannels + keptPortalChannels + addonChannelsAsync().await().orEmpty()
            if (stalkerChannels.isEmpty()) {
                return@withContext IptvSnapshot(
                    epgWarning = "Stalker handshake failed. Check Portal URL and MAC.",
                    loadedAt = Instant.now()
                )
            }
            onProgress(IptvLoadProgress(context.appString(R.string.iptv_loaded_channels, stalkerChannels.size), 80))
            // A long list is paged from the store, like a large playlist.
            val isPaged = storeWholeList(currentEpgIndexKey(config), stalkerChannels) &&
                stalkerChannels.size > LargeIptvListChannelCount
            releaseKeptChannels(config)
            val shownChannels = if (isPaged) stalkerChannels.take(LargeListMemoryChannelLimit) else stalkerChannels
            val grouped = buildGroupedChannels(shownChannels)
            val favGroups = observeFavoriteGroups().first()
            val favChannels = observeFavoriteChannels().first()
            val hiddenGroups = observeHiddenGroups().first()
            val groupOrder = observeGroupOrder().first()
            cachedChannels = shownChannels
            cachedGroupedChannels = grouped
            cachedPlaylistAt = System.currentTimeMillis()
            cachedStalkerApis = stalkerApis
            System.err.println(
                "[EPG] loadSnapshot Stalker-only: allowNetworkEpgFetch=$allowNetworkEpgFetch " +
                    "apis=${stalkerApis.keys} channels=${stalkerChannels.size}"
            )
            val stalkerNowNext = if (allowNetworkEpgFetch) {
                val fresh = runCatching {
                    fetchStalkerEpgForActivePortals(stalkerApis, stalkerChannels)
                }.getOrDefault(emptyMap())
                if (fresh.isNotEmpty()) persistEpgIndexChannels(config, fresh, System.currentTimeMillis())
                fresh
            } else {
                runCatching {
                    epgIndex.loadNowNext(currentEpgIndexKey(config), stalkerChannels.asSequence().map { it.id }.toSet())
                }.getOrDefault(emptyMap())
            }
            val snapshot = IptvSnapshot(
                channels = shownChannels,
                grouped = grouped,
                nowNext = if (isPaged) retainGuideForMemory(shownChannels, stalkerNowNext, favChannels) else stalkerNowNext,
                favoriteGroups = favGroups,
                favoriteChannels = favChannels,
                hiddenGroups = hiddenGroups,
                groupOrder = groupOrder,
                totalChannelCount = stalkerChannels.size,
                loadedAt = Instant.now()
            )
            onProgress(IptvLoadProgress(context.appString(R.string.done), 100))
            return@withContext snapshot
        }

        val cachedChannelsFromDisk = if (cachedChannels.isEmpty()) readChannelCache(config) else null
        val cachedChannelsAreLarge = cachedChannelsFromDisk?.let { cached ->
            isLargePersistedChannelSnapshot(config, cached.channels.size)
        } ?: false
        val cachedGuideFromDisk = if (cachedChannelsFromDisk != null && !cachedChannelsAreLarge) {
            readCache(config)
        } else {
            null
        }
        if (cachedChannelsFromDisk != null) {
            cachedChannels = cachedChannelsFromDisk.channels
            cachedGroupedChannels = buildGroupedChannels(cachedChannelsFromDisk.channels)
            cachedNowNext = ConcurrentHashMap(cachedGuideFromDisk?.nowNext.orEmpty())
            cachedPlaylistAt = cachedChannelsFromDisk.loadedAtEpochMs
            cachedEpgAt = cachedGuideFromDisk?.loadedAtEpochMs ?: cachedChannelsFromDisk.loadedAtEpochMs
            if (!cachedChannelsAreLarge) {
                reDeriveCachedNowNext(cachedChannelsFromDisk.channels.asSequence().map { it.id }.toSet())
            } else {
                System.err.println(
                    "[EPG-Memory] large playlist warm start uses indexed guide only; " +
                        "window=${cachedChannelsFromDisk.channels.size}"
                )
            }
        }

        var playlistChanged = false
        // Every source was asked, and one that failed kept its saved channels: this list may
        // replace the saved one, also when it is shorter.
        var listIsComplete = false
        val channels = if (!forcePlaylistReload && cachedChannels.isNotEmpty()) {
            val isFresh = now - cachedPlaylistAt < playlistCacheMs
            onProgress(
                IptvLoadProgress(
                    if (isFresh) {
                        "Using cached playlist (${cachedChannels.size} channels)"
                    } else {
                        "Using cached playlist (${cachedChannels.size} channels, stale)"
                    },
                    80
                )
            )
            refreshAddonChannelsIn(cachedChannels, config)?.let { refreshed ->
                val merged = syncLargeStoreAddonRows(config, refreshed)
                cachedChannels = merged
                cachedGroupedChannels = buildGroupedChannels(merged)
                playlistChanged = true
            }
            // If Stalker is configured but not yet in cache, await and merge.
            if (stalkerChannelsDeferred != null) {
                val (stalkerApis, stalkerChannels) = stalkerChannelsDeferred.await()
                if (stalkerApis.isNotEmpty()) {
                    cachedStalkerApis = stalkerApis
                }
                if (stalkerChannels.isNotEmpty()) {
                    // cachedChannels may already contain Stalker entries merged by a
                    // previous load (memory) or read from the disk cache — drop those
                    // first so repeated cached loads don't duplicate them.
                    // A portal that did not answer now keeps the channels it had.
                    val silentPortals = stalkerPortals.filter { portal -> stalkerChannels.none { it.id.startsWith("stalker:${portal.id}:") } }
                        .map { "stalker:${it.id}:" }
                    (cachedChannels.filterNot { channel ->
                        channel.id.startsWith("stalker:") && silentPortals.none { channel.id.startsWith(it) }
                    } + stalkerChannels).also { merged ->
                        cachedChannels = merged
                        cachedGroupedChannels = buildGroupedChannels(merged)
                        playlistChanged = true
                    }
                } else {
                    cachedChannels
                }
            } else {
                cachedChannels
            }
        } else {
            var failedPlaylistNames = emptyList<String>()
            addonChannelsAsync()
            coroutineScope {
                val playlistResults = Array<MutableList<IptvChannel>?>(activePlaylists.size) { null }
                val playlistErrors = arrayOfNulls<Throwable>(activePlaylists.size)
                val playlistResultsLock = Any()
                activePlaylists.mapIndexed { playlistIndex, playlist ->
                    async {
                        val playlistChannels = try {
                            fetchChannelsForPlaylistWithRetries(playlist, onProgress)
                                .map { channel ->
                                    channel.copy(
                                        id = "${playlist.id}:${channel.id}",
                                        group = channel.group,
                                        catchupDays = if (playlist.catchupEnabled == false) 0 else channel.catchupDays,
                                        catchupType = if (playlist.catchupEnabled == false) "none" else channel.catchupType,
                                        catchupSource = if (playlist.catchupEnabled == false) null else channel.catchupSource
                                    )
                                }
                        } catch (error: Throwable) {
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            // A request that was cut off by a newer refresh is no failure of the list.
                            currentCoroutineContext().ensureActive()
                            synchronized(playlistResultsLock) {
                                playlistErrors[playlistIndex] = error
                            }
                            System.err.println(
                                "IptvRepository: playlist ${playlist.id} failed without blocking other providers: " +
                                    error.message
                            )
                            emptyList()
                        }
                        if (playlist.importLiveTv != false) {
                            val error = synchronized(playlistResultsLock) { playlistErrors[playlistIndex] }
                            sourceStatusStore.record(
                                sourceStatusKey(config),
                                mapOf(playlist.id to (error?.let(::sourceFailed) ?: sourceLoaded(playlistChannels.size))),
                            )
                        }
                        if (playlistChannels.isNotEmpty()) {
                            val currentList = synchronized(playlistResultsLock) {
                                playlistResults[playlistIndex] = playlistChannels.toMutableList()
                                ArrayList<IptvChannel>().apply {
                                    playlistResults.forEach { result ->
                                        if (!result.isNullOrEmpty()) addAll(result)
                                    }
                                }
                            }
                            runCatching { onChannelsReady(currentList) }
                        } else {
                            synchronized(playlistResultsLock) {
                                playlistResults[playlistIndex] = mutableListOf()
                            }
                        }
                    }
                }.awaitAll()
                synchronized(playlistResultsLock) {
                    failedPlaylistNames = activePlaylists.filterIndexed { index, _ -> playlistErrors[index] != null }
                        .map { it.name.ifBlank { it.id } }
                    if (playlistResults.all { it.isNullOrEmpty() } && stalkerPortals.isEmpty()) {
                        unreachableSourceNames.value = emptyList()
                        // After a change of the setup nothing else holds the channels from before it.
                        val hasKept = activePlaylists.any { keptChannelsOf(currentEpgIndexKey(config), "${it.id}:").isNotEmpty() }
                        if (!hasKept) playlistErrors.firstOrNull { it != null }?.let { throw it }
                    }
                    activePlaylists.indices.flatMap { index ->
                        if (playlistErrors[index] == null) playlistResults[index].orEmpty()
                        else savedChannelsOf(config, "${activePlaylists[index].id}:")
                    }
                }
            }.let { playlistChannels ->
                // Merge Stalker channels (if configured) into the final list.
                val (stalkerApis, stalkerChannels) = stalkerChannelsDeferred?.await()
                    ?: (emptyMap<String, com.arflix.tv.data.api.StalkerApi>() to emptyList<IptvChannel>())
                if (stalkerApis.isNotEmpty()) {
                    cachedStalkerApis = stalkerApis
                }
                // A portal that answered has a session; one without did not answer.
                val failedPortalNames = stalkerPortals.filter { it.id !in stalkerApis.keys }
                    .map { it.name.ifBlank { it.portalUrl } }
                unreachableSourceNames.value = failedPlaylistNames + failedPortalNames
                val addonChannels = addonChannelsAsync().await()
                if (addonChannels != null) addonStoreSyncPending = true
                val keptPortalChannels = stalkerPortals
                    .filter { portal -> stalkerChannels.none { it.id.startsWith("stalker:${portal.id}:") } }
                    .flatMap { savedChannelsOf(config, "stalker:${it.id}:") }
                val merged = playlistChannels + stalkerChannels + keptPortalChannels + addonChannels.orEmpty()
                listIsComplete = true
                cachedChannels = merged
                cachedGroupedChannels = buildGroupedChannels(merged)
                cachedPlaylistAt = System.currentTimeMillis()
                playlistChanged = true
                merged
            }
        }

        // Publish channels immediately so the UI can show them while EPG loads.
        // Uses cached nowNext if available to paint initial EPG state.
        runCatching { onChannelsReady(channels) }
        if (playlistChanged && channels.isNotEmpty()) {
            val immediateNowNext = if (channels.size > LargeIptvListChannelCount) {
                emptyMap()
            } else {
                reDeriveCachedNowNext(channels.asSequence().map { it.id }.toSet()).orEmpty()
            }
            writeCache(
                config = config,
                channels = channels,
                nowNext = immediateNowNext,
                loadedAtMs = System.currentTimeMillis(),
                persistChannels = true,
                listIsComplete = listIsComplete,
            )
            if (listIsComplete) releaseKeptChannels(config)
        }

        if (allowNetworkEpgFetch) {
            discoverEmbeddedEpgSourcesIfNeeded(activePlaylists)
        }
        noteAddonGuideChannels(channels)
        val epgCandidates = resolveScopedEpgCandidates(config)
        val largePersistedPlaylist = isLargePersistedChannelSnapshot(config, channels.size)
        var epgUpdated = false
        val cachedHasPrograms = hasAnyProgramData(cachedNowNext)
        val shouldUseCachedEpg = !forceEpgReload && (
            cachedHasPrograms ||
                (!cachedHasPrograms && now - cachedEpgAt < epgEmptyRetryMs)
            )
        var epgFailureMessage: String? = null

        // Check if this is an Xtream provider (can use fast short EPG API)
        val xtreamProviderGroups = groupXtreamChannelsByCredentials(config, channels)
        val hasXtreamChannels = xtreamProviderGroups.isNotEmpty()
        val shouldFetchBroadShortEpg = channels.size <= startupShortEpgChannelLimit &&
            (allowBroadShortEpg || epgCandidates.none { it.addonGuide == null })
        System.err.println("[EPG] loadSnapshot: forceEpgReload=$forceEpgReload shouldUseCachedEpg=$shouldUseCachedEpg cachedHasPrograms=$cachedHasPrograms xtreamProviders=${xtreamProviderGroups.size} hasXtreamChannels=$hasXtreamChannels epgCandidates=${epgCandidates.size} broadShort=$shouldFetchBroadShortEpg")
        val cachedFallbackNowNext = if (channels.size > LargeIptvListChannelCount) {
            emptyMap()
        } else {
            reDeriveCachedNowNext(channels.asSequence().map { it.id }.toSet()) ?: cachedNowNext
        }
        val nowNext = if (shouldUseCachedEpg) {
            onProgress(IptvLoadProgress(context.appString(R.string.epg_using_cached), 92))
            System.err.println("[EPG] Using cached EPG (${cachedNowNext.size} channels, age=${(now - cachedEpgAt)/1000}s)")
            cachedFallbackNowNext
        } else if (!allowNetworkEpgFetch) {
            if (cachedFallbackNowNext.isNotEmpty()) {
                onProgress(IptvLoadProgress(context.appString(R.string.epg_using_cached), 92))
                System.err.println("[EPG] Skipping broad network EPG fetch and using cached fallback (${cachedFallbackNowNext.size} channels)")
                cachedFallbackNowNext
            } else {
                System.err.println("[EPG] Skipping broad network EPG fetch until category-scoped guide request")
                emptyMap()
            }
        } else if (epgCandidates.isEmpty() && !hasXtreamChannels) {
            if (cachedFallbackNowNext.isNotEmpty()) {
                onProgress(IptvLoadProgress(context.appString(R.string.epg_using_cached), 92))
                System.err.println("[EPG] No active EPG source, keeping cached EPG fallback (${cachedFallbackNowNext.size} channels)")
                cachedFallbackNowNext
            } else {
                onProgress(IptvLoadProgress(context.appString(R.string.epg_no_url), 90))
                System.err.println("[EPG] No EPG URL and no Xtream creds - skipping EPG")
                emptyMap()
            }
        } else {
            var resolvedNowNext: Map<String, IptvNowNext> = emptyMap()
            var resolved = false

            // Collect EPG from multiple sources and merge them all.
            // Short EPG is fast (~10s) but only covers channels that have data.
            // XMLTV is slow (~60s) but comprehensive. Both run, results are merged.
            var shortEpgResult: Map<String, IptvNowNext>? = null

            // ── Fast path: Xtream short EPG API ──
            if (hasXtreamChannels && shouldFetchBroadShortEpg) {
                System.err.println("[EPG] Attempting provider-scoped Xtream short EPG (${xtreamProviderGroups.size} providers)")
                val shortEpgAttempt = runCatching {
                    fetchXtreamShortEpgForActiveProviders(config, channels, onProgress)
                }
                if (shortEpgAttempt.isSuccess) {
                    val parsed = shortEpgAttempt.getOrNull()
                    val parsedHasData = parsed != null && hasAnyProgramData(parsed)
                    System.err.println("[EPG] Xtream short EPG result: ${parsed?.size ?: 0} channels, hasData=$parsedHasData")
                    if (parsed != null && parsedHasData) {
                        shortEpgResult = parsed
                        // Provide immediate results: merge short EPG with cached data (no stale removal)
                        cachedNowNext.putAll(parsed) // Short EPG data takes priority (fresher)
                        resolvedNowNext = cachedNowNext
                        cachedEpgAt = System.currentTimeMillis()
                        persistEpgIndexChannels(config, parsed, cachedEpgAt)
                        epgUpdated = true
                        resolved = true
                        System.err.println("[EPG] Xtream short EPG SUCCESS: ${parsed.size} fresh, ${cachedNowNext.size} total cached")
                    }
                } else {
                    System.err.println("[EPG] Xtream short EPG FAILED: ${shortEpgAttempt.exceptionOrNull()?.message}")
                }
            } else if (hasXtreamChannels) {
                System.err.println("[EPG] Skipping broad Xtream short EPG so full XMLTV can backfill ${channels.size} channels first")
            }

            // ── Slow path: XMLTV download. On large lists normal startup keeps first paint fast
            // by skipping this after short EPG; forced/background refreshes still run it.
            val skipXmlTvAfterXtreamShort = hasXtreamChannels &&
                !forceEpgReload &&
                channels.size > LargeIptvListChannelCount &&
                shortEpgResult != null &&
                hasAnyProgramData(shortEpgResult)
            if (skipXmlTvAfterXtreamShort) {
                System.err.println(
                    "[EPG] Skipping XMLTV after large-list Xtream sweep; " +
                        "provider short/simple APIs already returned ${shortEpgResult?.size ?: 0} channels"
                )
            } else if (epgCandidates.isNotEmpty()) {
                val epgCandidatesToTry = epgCandidates
                var bestCoverage = epgCoverageRatio(channels, resolvedNowNext)
                val mergedXmlNowNext = ConcurrentHashMap(resolvedNowNext)
                var xmltvChanged = false
                val indexedXmlPlaylists = HashSet<String?>()
                val completedXmlUrls = HashSet<String>()
                val xmlChannels = if (largePersistedPlaylist) {
                    channelStore.loadAll(currentEpgIndexKey(config))
                } else channels
                for ((index, candidate) in epgCandidatesToTry.withIndex()) {
                    if (candidate.providerFallback && candidate.playlistId in indexedXmlPlaylists) continue
                    val epgUrl = candidate.url
                    val candidateChannels = channelsForScopedEpgCandidate(candidate, xmlChannels, config)
                    if (candidateChannels.isEmpty()) continue
                    val pct = (90 + ((index * 8) / epgCandidatesToTry.size.coerceAtLeast(1))).coerceIn(90, 98)
                    onProgress(IptvLoadProgress(context.appString(R.string.iptv_progress_loading_full_epg, index + 1, epgCandidatesToTry.size), pct))
                    val attempt = runCatching {
                        // 300 s: some providers (like TX-4K) serve a 100 MB
                        // XMLTV dump that needs 2-3 min on a TV's WiFi.
                        // 90 s was aborting before the file finished.
                        withTimeoutOrNull(300_000L) {
                            val jobContext = currentCoroutineContext()
                            runInterruptible(Dispatchers.IO) {
                                fetchAndParseEpg(epgUrl, candidateChannels) { jobContext.ensureActive() }
                            }
                        }
                            ?: throw java.util.concurrent.TimeoutException(context.appString(R.string.epg_timeout, epgUrl.take(80)))
                    }
                    if (attempt.isSuccess) {
                        val parsed = attempt.getOrDefault(emptyMap())
                        val parsedHasPrograms = hasAnyProgramData(parsed)
                        if (parsedHasPrograms) {
                            completedXmlUrls.add(epgUrl)
                            // Auto-discovered Xtream URLs are alternatives to the same feed.
                            indexedXmlPlaylists.add(candidate.playlistId)
                            xmltvChanged = true
                            parsed.forEach { (channelId, nowNext) ->
                                val current = mergedXmlNowNext[channelId]
                                if (!hasProgramData(current) && hasProgramData(nowNext)) {
                                    mergedXmlNowNext[channelId] = nowNext
                                } else if (current == null) {
                                    mergedXmlNowNext[channelId] = nowNext
                                }
                            }
                            val coverage = epgCoverageRatio(channels, mergedXmlNowNext)
                            if (coverage >= bestCoverage) {
                                bestCoverage = coverage
                            }
                            resolved = true
                            System.err.println("[EPG] XMLTV candidate ${index + 1} merged coverage=${(coverage * 100).toInt()}%")
                            if (!largePersistedPlaylist && coverage >= completeEpgCoverageTarget) {
                                System.err.println("[EPG] XMLTV coverage target reached; skipping remaining EPG candidates")
                                break
                            }
                        }
                    } else {
                        val exception = attempt.exceptionOrNull()
                        if (exception is kotlinx.coroutines.CancellationException) throw exception
                        if (exception is EpgNotModifiedException) {
                            completedXmlUrls.add(epgUrl)
                            indexedXmlPlaylists.add(candidate.playlistId)
                            System.err.println("[EPG] XMLTV candidate ${index + 1} is unchanged (HTTP 304). Loading existing index...")
                            val existing = runCatching {
                                epgIndex.loadNowNext(
                                    sourceKey = currentEpgIndexKey(config),
                                    // The full guide is already indexed. Do not hydrate tens
                                    // of thousands of schedules after a cheap HTTP 304.
                                    channelIds = (if (largePersistedPlaylist) candidateChannels.take(16) else candidateChannels)
                                        .map { it.id }.toSet()
                                )
                            }.getOrDefault(emptyMap())
                            existing.forEach { (channelId, nowNext) ->
                                val current = mergedXmlNowNext[channelId]
                                if (!hasProgramData(current) && hasProgramData(nowNext)) {
                                    mergedXmlNowNext[channelId] = nowNext
                                } else if (current == null) {
                                    mergedXmlNowNext[channelId] = nowNext
                                }
                            }
                            resolved = true
                        } else {
                            epgFailureMessage = exception?.message
                            System.err.println("[EPG] XMLTV attempt ${index + 1} failed: ${epgFailureMessage}")
                            if (largePersistedPlaylist && (exception is java.util.concurrent.TimeoutException ||
                                    exception is java.io.InterruptedIOException)) break
                        }
                    }
                }
                if (!largePersistedPlaylist && completedXmlUrls.isEmpty()) {
                    smallListXmltvFailedAt = System.currentTimeMillis()
                }
                if (resolved) {
                    shortEpgResult?.let { mergedXmlNowNext.putAll(it) } // Short EPG wins for channels it covers
                    resolvedNowNext = mergedXmlNowNext
                    val refreshedAt = System.currentTimeMillis()
                    if (largePersistedPlaylist && epgCandidatesToTry.all {
                            it.url in completedXmlUrls || it.addonGuide != null ||
                                (it.providerFallback && it.playlistId in indexedXmlPlaylists)
                        }) {
                        epgIndex.markFullRefreshComplete(currentEpgIndexKey(config), refreshedAt)
                        scheduleStorageMaintenance()
                    }
                    if (xmltvChanged) {
                        // Persist first. If Live TV became interactive while this
                        // large parse ran, cancellation keeps the previous compact
                        // in-memory/indexed guide instead of retaining a 50k map.
                        persistEpgIndexAll(config, mergedXmlNowNext, refreshedAt)
                    } else {
                        System.err.println("[EPG] Skipping persistEpgIndexAll because XMLTV index is unchanged")
                    }
                    if (!largePersistedPlaylist && completedXmlUrls.isNotEmpty()) {
                        // Small lists record the completed XMLTV load too, after the index
                        // write so the source row exists. Short EPG refreshes keep this
                        // time, so the full guide reloads once it is 24 hours old (#701).
                        runCatching { epgIndex.markFullRefreshComplete(currentEpgIndexKey(config), refreshedAt) }
                            .onFailure { System.err.println("[EPG-Index] Failed to record full guide load: ${it.message}") }
                    }
                    cachedNowNext = mergedXmlNowNext
                    cachedEpgAt = refreshedAt
                    epgUpdated = true
                    System.err.println("[EPG] Final merged EPG coverage=${(epgCoverageRatio(channels, mergedXmlNowNext) * 100).toInt()}% for ${channels.size} channels")
                }
            }

            val currentCoverage = epgCoverageRatio(channels, resolvedNowNext)
            if (
                resolved &&
                currentCoverage < completeEpgCoverageTarget &&
                !shouldFetchBroadShortEpg &&
                hasXtreamChannels && !largePersistedPlaylist
            ) {
                val missingXtreamChannels = channels.filter { channel ->
                    resolveXtreamStreamId(channel) != null && !hasProgramData(resolvedNowNext[channel.id])
                }
                if (missingXtreamChannels.isNotEmpty()) {
                    System.err.println(
                        "[EPG] XMLTV coverage ${(currentCoverage * 100).toInt()}%; " +
                            "backfilling ${missingXtreamChannels.size} missing Xtream channels"
                    )
                    val shortEpgAttempt = runCatching {
                        fetchXtreamShortEpgForActiveProviders(config, missingXtreamChannels, onProgress)
                    }
                    if (shortEpgAttempt.isSuccess) {
                        val parsed = shortEpgAttempt.getOrNull()
                        if (parsed != null && hasAnyProgramData(parsed)) {
                            val merged = ConcurrentHashMap(resolvedNowNext)
                            merged.putAll(parsed)
                            resolvedNowNext = merged
                            cachedNowNext = ConcurrentHashMap(merged)
                            cachedEpgAt = System.currentTimeMillis()
                            persistEpgIndexChannels(config, parsed, cachedEpgAt)
                            epgUpdated = true
                            val backfilledCoverage = epgCoverageRatio(channels, merged)
                            System.err.println(
                                "[EPG] Missing-channel Xtream backfill added ${parsed.size} channels; " +
                                    "coverage=${(backfilledCoverage * 100).toInt()}%"
                            )
                        }
                    } else {
                        epgFailureMessage = shortEpgAttempt.exceptionOrNull()?.message
                        System.err.println("[EPG] Missing-channel Xtream backfill failed: $epgFailureMessage")
                    }
                }
            }

            if (!resolved && !shouldFetchBroadShortEpg && hasXtreamChannels &&
                channels.size <= startupShortEpgChannelLimit) {
                System.err.println("[EPG] XMLTV did not resolve; falling back to full Xtream guide API")
                val fullEpgAttempt = runCatching {
                    fetchXtreamFullEpgForActiveProviders(config, channels, onProgress)
                }
                if (fullEpgAttempt.isSuccess) {
                    val parsed = fullEpgAttempt.getOrNull()
                    if (parsed != null && hasAnyProgramData(parsed)) {
                        cachedNowNext.putAll(parsed)
                        resolvedNowNext = cachedNowNext
                        cachedEpgAt = System.currentTimeMillis()
                        persistEpgIndexChannels(config, parsed, cachedEpgAt)
                        epgUpdated = true
                        resolved = true
                        System.err.println("[EPG] Full Xtream fallback SUCCESS: ${parsed.size} fresh, ${cachedNowNext.size} total cached")
                    }
                } else {
                    epgFailureMessage = fullEpgAttempt.exceptionOrNull()?.message
                    System.err.println("[EPG] Full Xtream fallback failed: $epgFailureMessage")
                }
                if (!resolved) {
                    System.err.println("[EPG] Full Xtream fallback did not resolve; falling back to broad Xtream short EPG")
                    val shortEpgAttempt = runCatching {
                        fetchXtreamShortEpgForActiveProviders(config, channels, onProgress)
                    }
                    if (shortEpgAttempt.isSuccess) {
                        val parsed = shortEpgAttempt.getOrNull()
                        if (parsed != null && hasAnyProgramData(parsed)) {
                            cachedNowNext.putAll(parsed)
                            resolvedNowNext = cachedNowNext
                            cachedEpgAt = System.currentTimeMillis()
                            persistEpgIndexChannels(config, parsed, cachedEpgAt)
                            epgUpdated = true
                            resolved = true
                            System.err.println("[EPG] Broad Xtream fallback SUCCESS: ${parsed.size} fresh, ${cachedNowNext.size} total cached")
                        }
                    } else {
                        epgFailureMessage = shortEpgAttempt.exceptionOrNull()?.message
                        System.err.println("[EPG] Broad Xtream fallback failed: $epgFailureMessage")
                    }
                }
            }

            if (!resolved) {
                if (cachedFallbackNowNext.isNotEmpty()) {
                    resolvedNowNext = cachedFallbackNowNext
                    System.err.println("[EPG] Keeping stale cached EPG fallback after refresh failure (${cachedFallbackNowNext.size} channels)")
                } else {
                    // Throttle repeated failures to avoid refetching every open.
                    cachedNowNext = ConcurrentHashMap()
                    cachedEpgAt = System.currentTimeMillis()
                    epgUpdated = true
                }
            }
            resolvedNowNext
        }

        // Stalker channels never had an epgCandidate/Xtream path above, so merge
        // their now/next data in here — additive only, never overwrites data the
        // M3U/Xtream/XMLTV resolution above already found for a channel (C1/C4/C6).
        val stalkerChannelsInSnapshot = if (stalkerPortals.isNotEmpty()) {
            channels.filter { StalkerPortalSupport.portalIdFromChannelId(it.id) != null }
        } else {
            emptyList()
        }
        val stalkerNowNextHybrid = if (stalkerChannelsInSnapshot.isNotEmpty()) {
            if (allowNetworkEpgFetch) {
                val fresh = runCatching {
                    fetchStalkerEpgForActivePortals(cachedStalkerApis, stalkerChannelsInSnapshot)
                }.getOrDefault(emptyMap())
                if (fresh.isNotEmpty()) {
                    persistEpgIndexChannels(config, fresh, System.currentTimeMillis())
                    epgUpdated = true
                }
                fresh
            } else {
                runCatching {
                    epgIndex.loadNowNext(
                        currentEpgIndexKey(config),
                        stalkerChannelsInSnapshot.asSequence().map { it.id }.toSet()
                    )
                }.getOrDefault(emptyMap())
            }
        } else {
            emptyMap()
        }
        val finalNowNext = if (stalkerNowNextHybrid.isEmpty()) {
            nowNext
        } else {
            HashMap(nowNext).apply {
                stalkerNowNextHybrid.forEach { (channelId, value) ->
                    if (!hasProgramData(this[channelId])) this[channelId] = value
                }
            }
        }

        val epgFailure = epgFailureMessage
        val epgWarning = if (epgCandidates.any { it.addonGuide == null } && nowNext.isEmpty()) {
            if (!epgFailure.isNullOrBlank()) {
                "EPG unavailable right now (${epgFailure.take(120)})."
            } else {
                "EPG unavailable for this source right now."
            }
        } else null

        val favoriteGroups = observeFavoriteGroups().first()
        val favoriteChannels = observeFavoriteChannels().first()
        val isLargePagedSnapshot = channels.size > LargeIptvListChannelCount
        val retainedChannels = if (isLargePagedSnapshot) {
            channels.take(LargeListMemoryChannelLimit)
        } else {
            channels
        }
        val retainedNowNext = if (isLargePagedSnapshot) {
            retainGuideForMemory(
                channels = retainedChannels,
                nowNext = finalNowNext,
                priorityChannelIds = favoriteChannels
            )
        } else {
            finalNowNext
        }
        val grouped = if (!isLargePagedSnapshot && cachedChannels === channels && cachedGroupedChannels.isNotEmpty()) {
            cachedGroupedChannels
        } else {
            buildGroupedChannels(retainedChannels)
        }

        if (isLargePagedSnapshot) {
            cachedChannels = retainedChannels
            cachedGroupedChannels = grouped
            cachedNowNext = ConcurrentHashMap(retainedNowNext)
            System.err.println(
                "[IPTV-Memory] retained channels=${retainedChannels.size}/${channels.size} " +
                    "guide=${retainedNowNext.size}/${finalNowNext.size}; full snapshots remain indexed"
            )
        }

        val loadedAtMillis = if (cachedPlaylistAt > 0L) cachedPlaylistAt else now
        val loadedAtInstant = Instant.ofEpochMilli(loadedAtMillis)

        val hiddenGroups = observeHiddenGroups().first()
        val groupOrder = observeGroupOrder().first()

        // Totals over the FULL catalog, before the large-list memory cap
        // trims channels/guide above. Settings + status reports must use
        // these — snapshot.channels/nowNext may be a 240-item window.
        // Coverage for large lists comes from the SQLite index: the
        // in-memory map intentionally holds only a sample window, so
        // counting it would report ~0% on a healthy 17k-channel guide.
        // After a restart [channels] is only the first window of a large list.
        val fullChannelCount = if (largePersistedPlaylist) {
            maxOf(channels.size, runCatching { channelStore.count(currentEpgIndexKey(config)) }.getOrDefault(0))
        } else channels.size
        val memoryCoveredCount = channels.count { hasProgramData(finalNowNext[it.id]) }
        val fullEpgCoveredCount = if (largePersistedPlaylist) {
            maxOf(memoryCoveredCount, countIndexedGuideChannels()).coerceAtMost(fullChannelCount)
        } else {
            memoryCoveredCount
        }
        IptvSnapshot(
            channels = retainedChannels,
            grouped = grouped,
            nowNext = retainedNowNext,
            favoriteGroups = favoriteGroups,
            favoriteChannels = favoriteChannels,
            hiddenGroups = hiddenGroups,
            groupOrder = groupOrder,
            epgWarning = epgWarning,
            totalChannelCount = fullChannelCount,
            epgCoveredCount = fullEpgCoveredCount,
            loadedAt = loadedAtInstant
        ).also {
            if (playlistChanged || forceEpgReload || epgUpdated) {
                writeCache(
                    config = config,
                    channels = channels,
                    nowNext = retainedNowNext,
                    loadedAtMs = System.currentTimeMillis(),
                    // A changed playlist was already committed as soon as it
                    // became available. This final pass only persists guide
                    // metadata and must not rewrite all 50k channel rows again.
                    persistChannels = false
                )
            }
            onProgress(IptvLoadProgress(context.appString(R.string.iptv_loaded_channels, channels.size), 100))
        }
        }
    }
}

internal suspend fun IptvRepository.warmupFromCacheOnlyImpl() {
    withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val config = observeConfig().first()
            val profileId = profileManager.getProfileIdSync()
            ensureCacheOwnership(profileId, config)
            if (cachedChannels.isNotEmpty()) return@withLock
            if (hasAddonChannelsOnly(config)) {
                useSavedAddonOnlyChannels(config)
                return@withLock
            }
            if (!hasAnyConfiguredSource(config)) return@withLock

            val cached = readChannelCache(config) ?: return@withLock
            cachedChannels = cached.channels
            cachedGroupedChannels = buildGroupedChannels(cached.channels)
            cachedPlaylistAt = cached.loadedAtEpochMs
            val cachedChannelsAreLarge = isLargePersistedChannelSnapshot(config, cached.channels.size)
            val guideCache = if (!cachedChannelsAreLarge) {
                readCache(config)
                    ?.takeIf { it.nowNext.isNotEmpty() && hasAnyProgramData(it.nowNext) }
            } else {
                null
            }
            if (guideCache != null) {
                cachedNowNext = ConcurrentHashMap(guideCache.nowNext)
                cachedEpgAt = guideCache.loadedAtEpochMs
                // The JSON warm cache is a slimmed copy of the guide (few descriptions,
                // short history). Only seed the SQLite index from it when the index is
                // empty; otherwise it would overwrite the full rows written by the last
                // EPG fetch and the info bar loses its programme descriptions.
                if (countIndexedGuidePrograms() == 0) {
                    persistEpgIndexChannels(config, guideCache.nowNext, cachedEpgAt)
                }
                val indexedChannels = countIndexedGuideChannels()
                val indexedPrograms = countIndexedGuidePrograms()
                AppLogger.d(
                    "EPG",
                    "Warm cache loaded ${guideCache.nowNext.size} guide channels from disk; " +
                        "index=$indexedChannels channels/$indexedPrograms programs"
                )
            } else {
                cachedNowNext = ConcurrentHashMap()
                cachedEpgAt = cached.loadedAtEpochMs
                if (cachedChannelsAreLarge) {
                    AppLogger.d(
                        "EPG-Memory",
                        "warm cache skipped full guide hydration; window=${cached.channels.size}"
                    )
                }
            }
        }
    }
}

internal suspend fun IptvRepository.getCachedSnapshotOrNullImpl(): IptvSnapshot? {
    return withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val config = observeConfig().first()
            val profileId = profileManager.getProfileIdSync()
            ensureCacheOwnership(profileId, config)

            val addonsOnly = hasAddonChannelsOnly(config)
            if (addonsOnly && cachedChannels.isEmpty()) useSavedAddonOnlyChannels(config)
            if (cachedChannels.isEmpty() && (addonsOnly || !hasAnyConfiguredSource(config))) {
                return@withLock IptvSnapshot(
                    channels = emptyList(),
                    grouped = emptyMap(),
                    nowNext = emptyMap(),
                    favoriteGroups = observeFavoriteGroups().first(),
                    favoriteChannels = observeFavoriteChannels().first(),
                    loadedAt = Instant.now()
                )
            }

            if (cachedChannels.isEmpty()) {
                val cached = readChannelCache(config) ?: return@withLock null
                val cachedChannelsAreLarge = isLargePersistedChannelSnapshot(config, cached.channels.size)
                val guideCache = if (!cachedChannelsAreLarge) {
                    readCache(config)
                } else {
                    null
                }
                cachedChannels = cached.channels
                cachedGroupedChannels = buildGroupedChannels(cached.channels)
                cachedNowNext = ConcurrentHashMap(guideCache?.nowNext.orEmpty())
                cachedPlaylistAt = cached.loadedAtEpochMs
                cachedEpgAt = guideCache?.loadedAtEpochMs ?: cached.loadedAtEpochMs
                if (cachedChannelsAreLarge) {
                    AppLogger.d(
                        "EPG-Memory",
                        "cached snapshot skipped full guide hydration; window=${cached.channels.size}"
                    )
                }
            }

            val favoriteGroups = observeFavoriteGroups().first()
            val favoriteChannels = observeFavoriteChannels().first()
            val hiddenGroups = observeHiddenGroups().first()
            val groupOrder = observeGroupOrder().first()
            val grouped = cachedGroupedChannels.ifEmpty {
                buildGroupedChannels(cachedChannels).also { cachedGroupedChannels = it }
            }
            val loadedAtMillis = if (cachedPlaylistAt > 0L) cachedPlaylistAt else System.currentTimeMillis()

            IptvSnapshot(
                channels = cachedChannels,
                grouped = grouped,
                nowNext = cachedNowNext,
                favoriteGroups = favoriteGroups,
                favoriteChannels = favoriteChannels,
                hiddenGroups = hiddenGroups,
                groupOrder = groupOrder,
                epgWarning = null,
                loadedAt = Instant.ofEpochMilli(loadedAtMillis)
            )
        }
    }
}

internal suspend fun IptvRepository.getMemoryCachedSnapshotImpl(): IptvSnapshot? {
    if (cacheOwnerProfileId != profileManager.getProfileIdSync()) return null
    val channels = cachedChannels
    if (channels.isEmpty()) return null
    val favoriteGroups = observeFavoriteGroups().first()
    val favoriteChannels = observeFavoriteChannels().first()
    val hiddenGroups = observeHiddenGroups().first()
    val groupOrder = observeGroupOrder().first()
    val grouped = cachedGroupedChannels.ifEmpty {
        buildGroupedChannels(channels).also { cachedGroupedChannels = it }
    }
    val loadedAtMillis = if (cachedPlaylistAt > 0L) cachedPlaylistAt else System.currentTimeMillis()
    return IptvSnapshot(
        channels = channels,
        grouped = grouped,
        nowNext = cachedNowNext,
        favoriteGroups = favoriteGroups,
        favoriteChannels = favoriteChannels,
        hiddenGroups = hiddenGroups,
        groupOrder = groupOrder,
        epgWarning = null,
        loadedAt = Instant.ofEpochMilli(loadedAtMillis)
    )
}

private suspend fun IptvRepository.fetchFreshChannelsForStartup(config: IptvConfig): Pair<List<IptvChannel>, Map<String, com.arflix.tv.data.api.StalkerApi>>? {
    val activeLists = activePlaylists(config)
    val stalkerPortals = activeStalkerLiveTvPortals(config)
    if (activeLists.isEmpty() && stalkerPortals.isEmpty()) return null

    // Stalker-only mode: no playlists configured.
    if (activeLists.isEmpty() && stalkerPortals.isNotEmpty()) {
        val (apis, channels) = loadStalkerChannels(stalkerPortals)
        return if (channels.isNotEmpty()) channels to apis else null
    }

    // Load playlists and Stalker in parallel when both are configured.
    val (playlistChannels, stalkerApis, stalkerChannels) = coroutineScope {
        val stalkerDeferred = if (stalkerPortals.isNotEmpty()) {
            async { loadStalkerChannels(stalkerPortals) }
        } else {
            null
        }
        val playlists = activeLists.map { playlist ->
            async {
                try {
                    fetchChannelsForPlaylistWithRetries(playlist) { }
                        .also {
                            if (playlist.importLiveTv != false) {
                                sourceStatusStore.record(sourceStatusKey(config), mapOf(playlist.id to sourceLoaded(it.size)))
                            }
                        }
                        .map { channel ->
                            channel.copy(
                                id = "${playlist.id}:${channel.id}",
                                group = channel.group
                            )
                        }
                } catch (error: Throwable) {
                    if (error is kotlinx.coroutines.CancellationException) throw error
                    System.err.println(
                        "IptvRepository: startup prefetch skipped failed playlist ${playlist.id}: ${error.message}"
                    )
                    savedChannelsOf(config, "${playlist.id}:")
                }
            }
        }.awaitAll().flatten()
        val (sa, sc) = stalkerDeferred?.await()
            ?: (emptyMap<String, com.arflix.tv.data.api.StalkerApi>() to emptyList<IptvChannel>())
        Triple(playlists, sa, sc)
    }

    val keptPortalChannels = stalkerPortals
        .filter { portal -> stalkerChannels.none { it.id.startsWith("stalker:${portal.id}:") } }
        .flatMap { savedChannelsOf(config, "stalker:${it.id}:") }
    val merged = playlistChannels + stalkerChannels + keptPortalChannels
    return if (merged.isNotEmpty()) merged to stalkerApis else null
}

private fun IptvRepository.recordPortalStatuses(
    config: IptvConfig,
    portals: List<StalkerPortalEntry>,
    channels: List<IptvChannel>,
) = sourceStatusStore.record(
    sourceStatusKey(config),
    portals.associate { portal ->
        val count = channels.count { it.id.startsWith("stalker:${portal.id}:") }
        portal.id to if (count > 0) sourceLoaded(count) else sourceFailed(null)
    },
)

private suspend fun IptvRepository.storeStartupChannels(
    config: IptvConfig,
    channels: List<IptvChannel>,
    stalkerApis: Map<String, com.arflix.tv.data.api.StalkerApi>
) {
    loadMutex.withLock {
        cachedChannels = channels
        cachedGroupedChannels = buildGroupedChannels(channels)
        cachedPlaylistAt = System.currentTimeMillis()
        if (stalkerApis.isNotEmpty()) {
            cachedStalkerApis = stalkerApis
        }
        val validIds = channels.asSequence().map { it.id }.toSet()
        if (cachedNowNext.isNotEmpty()) {
            cachedNowNext.keys.retainAll(validIds)
        }
        persistCurrentCacheSnapshot(config, cachedPlaylistAt)
    }
}

internal suspend fun IptvRepository.prefetchFreshStartupDataImpl() {
    if (!startupPrefetchInFlight.compareAndSet(false, true)) return
    try {
        warmupFromCacheOnly()
        val config = observeConfig().first()
        if (hasAddonChannelsOnly(config)) {
            // Nothing saved yet, or an add-on is new: have its channels ready before Live TV opens.
            if (addonSourcesDifferFromCache(cachedChannels)) loadSnapshot()
            return
        }
        if (!hasAnyConfiguredSource(config)) return

        val cached = getMemoryCachedSnapshot() ?: getCachedSnapshotOrNull()
        if (cached == null || cached.channels.isEmpty()) {
            val fresh = withTimeoutOrNull(25_000L) {
                fetchFreshChannelsForStartup(config)
            }
            if (fresh != null) {
                storeStartupChannels(config, fresh.first, fresh.second)
            }
            return
        }
        // An add-on installed after the playlist was saved: its channels belong in that list.
        if (addonSourcesDifferFromCache(cached.channels)) loadSnapshot()
    } finally {
        startupPrefetchInFlight.set(false)
    }
}

package com.arflix.tv.data.repository

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.repository.IptvRepository.StalkerCategoryStoreEntry
import com.arflix.tv.data.repository.IptvRepository.StalkerPortalChannels
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.withLock

internal suspend fun IptvRepository.getOrCreateStalkerApi(
    portal: StalkerPortalEntry,
    initializeProfile: Boolean = false,
): com.arflix.tv.data.api.StalkerApi? {
    cachedStalkerApis[portal.id]?.let { return it }
    return stalkerApiMutex.withLock {
        cachedStalkerApis[portal.id]?.let { return it }
        com.arflix.tv.data.api.StalkerApi(portal.portalUrl, portal.macAddress)
            .takeIf { it.handshake() }
            ?.also { api ->
                if (initializeProfile) api.getProfile()
                cachedStalkerApis = cachedStalkerApis + (portal.id to api)
            }
    }
}

/** Enabled Stalker portals with a non-blank URL — the ones that load channels. */
internal fun activeStalkerPortals(config: IptvConfig): List<StalkerPortalEntry> =
    config.stalkerPortals.filter { it.enabled && it.portalUrl.isNotBlank() }

/**
 * Identifies one configured portal for [stalkerChannelListLoader]. Hashed so
 * the portal URL and MAC address never travel further than this function.
 */
private fun stalkerPortalKey(portal: StalkerPortalEntry): String {
    val raw = listOf(portal.id.trim(), portal.portalUrl.trim(), portal.macAddress.trim())
        .joinToString("|")
    return MessageDigest.getInstance("SHA-256")
        .digest(raw.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}

/** The loader keys of the portals [config] currently has enabled. */
internal fun activeStalkerPortalKeys(config: IptvConfig): Set<String> =
    activeStalkerPortals(config).map { stalkerPortalKey(it) }.toSet()

/**
 * Downloads every enabled portal's channel list, each portal at most once
 * per freshness window, and merges the answers.
 *
 * This is the only place that opens portal sessions for the channel list —
 * the startup prefetch, the live TV snapshot load and the guide backfill
 * load all come through here, so a start costs one download instead of one
 * per entry point (measured before: 3 x 29 MB in 17 seconds). Sharing and
 * the freshness window live in [StalkerChannelListLoader].
 *
 * Each portal is loaded under its own key, so a portal that fails is
 * retried by the next ordinary load while the portals that answered keep
 * their lists. Merging is the only thing that happens here, and it happens
 * after the decision what may be remembered — that decision is per portal.
 *
 * Channel ids are prefixed with `stalker:<portalId>:<origId>` so playback
 * can route back to the portal that owns them.
 *
 * `internal` so a test can drive the real merge and the real loader keys
 * with [fetchPortal] standing in for the network; production never passes
 * it.
 *
 * @param freshSinceMs the moment the caller decided it needed fresh data;
 *   `0` accepts any list inside the freshness window. See
 *   [StalkerChannelListLoader.load].
 */
internal suspend fun IptvRepository.loadStalkerChannels(
    portals: List<StalkerPortalEntry>,
    freshSinceMs: Long = 0L,
    fetchPortal: suspend (StalkerPortalEntry) -> StalkerPortalChannels = { fetchStalkerChannels(it) }
): Pair<Map<String, com.arflix.tv.data.api.StalkerApi>, List<IptvChannel>> = coroutineScope {
    if (portals.isEmpty()) {
        return@coroutineScope emptyMap<String, com.arflix.tv.data.api.StalkerApi>() to emptyList()
    }
    val answers = portals
        .map { portal ->
            async {
                stalkerChannelListLoader.load(stalkerPortalKey(portal), freshSinceMs) {
                    fetchPortal(portal)
                }
            }
        }
        .awaitAll()
    val apis = LinkedHashMap<String, com.arflix.tv.data.api.StalkerApi>()
    val channels = ArrayList<IptvChannel>()
    val categories = LinkedHashMap<String, StalkerCategoryStoreEntry>()
    val portalsById = portals.associateBy { it.id }
    val fetchedAt = System.currentTimeMillis()
    for (answer in answers) {
        channels.addAll(answer.channels)
        answer.api?.let { apis[answer.portalId] = it }
        // Only a portal that actually answered writes an entry. Null means
        // "no answer", and storing that as an empty list would tell the
        // settings screen the portal has no categories.
        val movies = answer.movieCategories
        val series = answer.seriesCategories
        if (movies == null && series == null) continue
        val portal = portalsById[answer.portalId] ?: continue
        val fingerprint = stalkerPortalFingerprint(portal)
        categories[answer.portalId] = StalkerCategoryStoreEntry(
            fingerprint = fingerprint,
            fetchedAtMs = fetchedAt,
            movies = movies,
            series = series
        )
    }
    writeStalkerCategoryStore(categories)
    apis.toMap() to channels.toList()
}

/**
 * Opens one portal's session and downloads its channels. A portal that does
 * not answer returns no session and no channels, which is what keeps its
 * failure out of [stalkerChannelListLoader]'s memory.
 */
private suspend fun fetchStalkerChannels(portal: StalkerPortalEntry): StalkerPortalChannels =
    runCatching {
        val stalker = com.arflix.tv.data.api.StalkerApi(portal.portalUrl, portal.macAddress)
        if (!stalker.handshake()) {
            return@runCatching StalkerPortalChannels(portal.id, null, emptyList())
        }
        stalker.getProfile()
        val channels = stalker.getChannels().map { it.copy(id = "stalker:${portal.id}:${it.id}") }
        // Asked here, not from the settings screen. A portal keeps an idle
        // connection for a matter of seconds, so a request sent minutes
        // later travels a socket the portal has already closed and is lost
        // without an answer - measured on this portal at ten seconds flat.
        // Inside this session the connection is seconds old and warm, which
        // is exactly why the live TV group names have always been reliable:
        // they arrive on the channels fetched right above.
        StalkerPortalChannels(
            portalId = portal.id,
            api = stalker,
            channels = channels,
            movieCategories = stalker.getVodCategories(),
            seriesCategories = stalker.getSeriesCategories()
        )
    }.getOrElse { error ->
        if (error is CancellationException) throw error
        StalkerPortalChannels(portal.id, null, emptyList())
    }

/**
 * The portals that actually contribute channels. Mirrors what
 * [fetchChannelsForPlaylistWithRetries] does for M3U playlists, where an
 * `importLiveTv == false` entry stays configured but yields no channels:
 * the portal keeps working as a VOD source, it just stops filling the guide.
 */
internal fun IptvRepository.activeStalkerLiveTvPortals(config: IptvConfig): List<StalkerPortalEntry> =
    activeStalkerPortals(config).filter { it.importLiveTv ?: true }

/** The channels on screen come from an earlier start: the portals, which are all there is, were not asked yet. */
internal suspend fun IptvRepository.savedPortalListUncheckedImpl(): Boolean {
    val config = observeConfig().first()
    return activePlaylists(config).isEmpty() && activeStalkerLiveTvPortals(config).isNotEmpty() && cachedStalkerApis.isEmpty()
}

/**
 * The portal sessions that can answer for the guide of [channels]. Channels that were saved by an
 * earlier start show before their portal was asked for anything, so its session is opened here. A
 * portal that is down is left alone for a while: the guide asks again with every row that is shown.
 */
internal suspend fun IptvRepository.stalkerSessionsFor(
    config: IptvConfig,
    channels: List<IptvChannel>,
): Map<String, com.arflix.tv.data.api.StalkerApi> {
    val portalIds = channels.mapNotNullTo(HashSet()) { StalkerPortalSupport.portalIdFromChannelId(it.id) }
    val now = System.currentTimeMillis()
    activeStalkerPortals(config).filter { it.id in portalIds && it.id !in cachedStalkerApis.keys }.forEach { portal ->
        val failedAt = stalkerGuideFailedAt[portal.id]
        if (failedAt != null && now - failedAt in 0 until STALKER_GUIDE_RETRY_MS) return@forEach
        if (getOrCreateStalkerApi(portal, initializeProfile = true) == null) stalkerGuideFailedAt[portal.id] = now
        else stalkerGuideFailedAt.remove(portal.id)
    }
    return cachedStalkerApis
}

private const val STALKER_GUIDE_RETRY_MS = 5 * 60_000L

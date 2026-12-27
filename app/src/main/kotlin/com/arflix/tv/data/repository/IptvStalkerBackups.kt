package com.arflix.tv.data.repository

import com.arflix.tv.data.api.StalkerApi
import com.arflix.tv.data.model.IptvChannel
import kotlinx.coroutines.flow.first

/** One address a portal can be asked at, with the MAC address it knows. */
internal data class StalkerServer(val portalUrl: String, val macAddress: String)

/**
 * Backup addresses of a Stalker portal, the counterpart of [IptvSourceFailover]: the main address
 * stays what is saved and what channel ids are built from, a backup is only a choice of this session.
 */
internal object StalkerBackups {
    private val WHITESPACE = Regex("\\s+")
    private val MAC_ADDRESS = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")

    /** The main address first. A backup line is an address, or an address and its own MAC address. */
    fun servers(portal: StalkerPortalEntry): List<StalkerServer> {
        val main = StalkerServer(portal.portalUrl.trim().trimEnd('/'), portal.macAddress.trim().uppercase())
        return (listOf(main) + portal.backupUrls.orEmpty().mapNotNull { serverOf(it, main.macAddress) }).distinct()
    }

    private fun serverOf(line: String, mainMac: String): StalkerServer? {
        val parts = line.trim().split(WHITESPACE)
        val url = parts.first().trimEnd('/').takeIf { it.isNotEmpty() } ?: return null
        val mac = parts.drop(1).firstOrNull { MAC_ADDRESS.matches(it) }?.uppercase() ?: mainMac
        return StalkerServer(if ("://" in url) url else "http://$url", mac)
    }

    /** Lines of the form or of a synced profile as they are saved; null when there are none. */
    fun normalize(lines: List<String>?): List<String>? {
        @Suppress("UNNECESSARY_SAFE_CALL")
        return lines.orEmpty()
            .mapNotNull { line -> line?.trim()?.replace(WHITESPACE, " ")?.takeIf { it.isNotEmpty() } }
            .distinct()
            .take(IptvSourceFailover.MAX_BACKUP_URLS)
            .ifEmpty { null }
    }

    fun fromFormInput(text: String): List<String>? = normalize(text.split('\n', '\r'))

    /** [url], with or without a player command in front, on [target]; an address of another host stays as it is. */
    fun moved(url: String, servers: List<StalkerServer>, target: StalkerServer): String {
        val command = url.substringBeforeLast(' ', missingDelimiterValue = "")
        val address = IptvSourceFailover.rewrite(url.substringAfterLast(' '), servers.map { it.portalUrl }, target.portalUrl)
            ?: return url
        return if (command.isEmpty()) address else "$command $address"
    }
}

/** The first of [servers] that lets the box in, with its session. */
internal suspend fun openFirstStalkerServer(
    servers: List<StalkerServer>,
    open: (StalkerServer) -> StalkerApi = { StalkerApi(it.portalUrl, it.macAddress) },
): Pair<StalkerServer, StalkerApi>? {
    servers.forEachIndexed { index, server ->
        val api = open(server)
        if (api.handshake()) return server to api
        if (index < servers.lastIndex) System.err.println("[Stalker] server $index did not answer; trying the next one")
    }
    return null
}

/**
 * Opens a session for [portal]. [fromCurrent] starts at the server this session already moved to;
 * a channel load starts at the main address, so the portal returns there once it works again.
 */
internal suspend fun IptvRepository.openStalkerPortal(portal: StalkerPortalEntry, fromCurrent: Boolean): StalkerApi? {
    val servers = StalkerBackups.servers(portal)
    val start = if (fromCurrent) servers.indexOf(stalkerServersInUse[portal.id]).coerceAtLeast(0) else 0
    val (server, api) = openFirstStalkerServer(servers.drop(start) + servers.take(start)) ?: return null
    if (server == servers.first()) stalkerServersInUse.remove(portal.id) else stalkerServersInUse[portal.id] = server
    return api
}

/** Drops the open sessions of portals that use one of [macAddresses]; the next request opens a new one. */
internal suspend fun IptvRepository.forgetStalkerSessions(macAddresses: Set<String>) {
    val ids = configuredPortals()
        .filter { portal -> StalkerBackups.servers(portal).any { it.macAddress in macAddresses } }
        .mapTo(HashSet()) { it.id }
    cachedStalkerApis = cachedStalkerApis.filterKeys { it !in ids }
}

internal suspend fun IptvRepository.configuredPortals(): List<StalkerPortalEntry> = observeConfig().first().stalkerPortals

private suspend fun IptvRepository.stalkerPortalOf(channel: IptvChannel): StalkerPortalEntry? =
    if (!channel.id.startsWith("stalker:")) null else StalkerPortalSupport.portalForChannel(channel.id, configuredPortals())

/** Servers the portal of [channel] can play from, or null when it is no portal channel. */
internal suspend fun IptvRepository.stalkerServerCount(channel: IptvChannel): Int? =
    if (!channel.id.startsWith("stalker:")) null else stalkerPortalOf(channel)?.let { StalkerBackups.servers(it).size } ?: 0

/** After playback failed on every retry: the portal of [channel] continues on its next server. */
internal suspend fun IptvRepository.switchToNextStalkerServer(channel: IptvChannel): Boolean {
    val portal = stalkerPortalOf(channel) ?: return false
    val servers = StalkerBackups.servers(portal)
    if (servers.size < 2) return false
    val next = servers[(servers.indexOf(stalkerServersInUse[portal.id]).coerceAtLeast(0) + 1) % servers.size]
    if (next == servers.first()) stalkerServersInUse.remove(portal.id) else stalkerServersInUse[portal.id] = next
    cachedStalkerApis = cachedStalkerApis - portal.id
    System.err.println("[Stalker] playback for ${portal.id} moved to server ${servers.indexOf(next)}")
    return true
}

/** A ready-to-play address the portal lists, moved from whichever of its servers sent it onto the one in use. */
internal suspend fun IptvRepository.onStalkerServerInUse(channel: IptvChannel, url: String): String {
    val portal = stalkerPortalOf(channel)?.takeIf { !it.backupUrls.isNullOrEmpty() } ?: return url
    val servers = StalkerBackups.servers(portal)
    val target = stalkerServersInUse[portal.id] ?: servers.first()
    return StalkerBackups.moved(url, servers, target)
}

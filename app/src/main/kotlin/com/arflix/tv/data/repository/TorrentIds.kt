package com.arflix.tv.data.repository

import com.arflix.tv.data.model.StreamSource
import java.net.URLDecoder

/**
 * Catalog items whose id *is* a torrent: a magnet URI, a bare btih hash (40 hex or 32
 * base32), "urn:btih:<hash>", or an addon prefix followed by one ("xxx:<hash>",
 * "torrent:magnet:?xt=..."). Such ids never match TMDB, so they are shown natively and
 * played straight through TorrServer when no installed addon answers for them.
 */
internal object TorrentIds {
    private val HASH = Regex("^([0-9a-fA-F]{40}|[A-Za-z2-7]{32})$")
    private val BTIH_IN_MAGNET = Regex("(?i)xt=urn:btih:([0-9a-z]{32,40})")
    private val PREFIXED_HASH = Regex("^[A-Za-z0-9_.\\-]{1,32}[:|/]((?:urn:)?(?:btih:)?([0-9a-fA-F]{40}|[A-Za-z2-7]{32}))$")

    /** The magnet link this id stands for, or null when it isn't a torrent id. */
    fun magnetFor(rawId: String?): String? {
        val id = rawId?.trim().orEmpty()
        if (id.isEmpty()) return null
        val decoded = if (id.contains("%3A", true) || id.contains("%3F", true)) {
            runCatching { URLDecoder.decode(id, "UTF-8") }.getOrDefault(id)
        } else id
        val magnetStart = decoded.indexOf("magnet:?", ignoreCase = true)
        if (magnetStart >= 0) {
            val magnet = decoded.substring(magnetStart)
            return magnet.takeIf { BTIH_IN_MAGNET.containsMatchIn(it) }
        }
        val bare = decoded.removePrefix("urn:btih:").removePrefix("btih:")
        if (HASH.matches(bare)) return "magnet:?xt=urn:btih:${bare.lowercase()}"
        PREFIXED_HASH.matchEntire(decoded)?.let { m ->
            return "magnet:?xt=urn:btih:${m.groupValues[2].lowercase()}"
        }
        return null
    }

    fun isTorrentId(rawId: String?): Boolean = magnetFor(rawId) != null

    /** True when the id is nothing but the torrent itself (no addon prefix to route by). */
    fun isPureTorrentId(rawId: String?): Boolean {
        val id = rawId?.trim().orEmpty()
        if (id.startsWith("magnet:", true)) return magnetFor(id) != null
        return HASH.matches(id.removePrefix("urn:btih:").removePrefix("btih:"))
    }

    /** One playable source for a torrent id; playback hands the magnet to TorrServer. */
    fun stream(rawId: String?, title: String = ""): StreamSource? {
        // No torrent sources while "P2P torrents" is off.
        if (!com.arflix.tv.p2p.P2pSettings.isEnabled) return null
        val magnet = magnetFor(rawId) ?: return null
        val hash = BTIH_IN_MAGNET.find(magnet)?.groupValues?.get(1)?.lowercase()
        val label = title.trim().ifBlank { "Torrent" }
        return StreamSource(
            source = label,
            addonName = "Torrent",
            addonId = "torrent-id",
            quality = "P2P",
            size = "",
            url = magnet,
            infoHash = hash?.takeIf { it.length == 40 },
            rawLabel = "P2P",
            addonTitle = label
        )
    }
}

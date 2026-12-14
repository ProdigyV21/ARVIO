package com.arflix.tv.data.repository

import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonCatalog
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.Locale

/**
 * Round-the-clock TV channels that installed add-ons list in their catalogs, shown in
 * Live TV next to IPTV channels.
 *
 * Every add-on is its own source there, with the id [playlistId]. Channel ids follow the
 * IPTV shape `<sourceId>:<rest>`, so hidden groups, favourites, the provider filter and the
 * channel store treat the add-on like any other playlist. A channel's [IptvChannel.streamUrl]
 * is a marker ([streamMarker]) and never a playable address: add-on stream links are signed
 * and expire, so the stream is asked from the add-on only when the channel is tuned.
 */
data class AddonLiveSource(val id: String, val name: String)

/** One stream the add-on answered for a channel. */
data class AddonLiveStream(val name: String, val url: String, val headers: Map<String, String>)

internal object AddonLiveChannels {
    const val SOURCE_PREFIX = "addon~"
    private const val MARKER_SCHEME = "arvio-addon://"

    private val liveTypes = setOf("tv", "channel", "channels", "live", "livetv", "live_tv", "tvchannel", "tvchannels")

    fun isAddonChannelId(channelId: String?): Boolean = channelId?.startsWith(SOURCE_PREFIX) == true

    fun isAddonSourceId(sourceId: String?): Boolean = sourceId?.removePrefix("source:")?.startsWith(SOURCE_PREFIX) == true

    /** Source id of an add-on; the add-on id keeps favourites stable when its config URL changes. */
    fun playlistId(addonId: String): String =
        SOURCE_PREFIX + addonId.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9._-]"), "_").ifBlank { "addon" }

    fun channelId(playlistId: String, metaId: String): String = "$playlistId:$metaId"

    fun streamMarker(addonId: String, type: String, metaId: String): String =
        MARKER_SCHEME + listOf(addonId, type, metaId).joinToString("/") { URLEncoder.encode(it, "UTF-8") }

    data class Marker(val addonId: String, val type: String, val metaId: String)

    fun parseStreamMarker(url: String?): Marker? {
        val value = url?.trim()?.takeIf { it.startsWith(MARKER_SCHEME) } ?: return null
        val parts = value.removePrefix(MARKER_SCHEME).split('/')
        if (parts.size != 3) return null
        val decoded = parts.map { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() ?: return null }
        if (decoded.any { it.isBlank() }) return null
        return Marker(decoded[0], decoded[1], decoded[2])
    }

    fun isLiveType(type: String?): Boolean = type?.trim()?.lowercase(Locale.ROOT) in liveTypes

    /** The add-on answers stream requests for [type] (the resource lists it, or lists no types). */
    fun servesStreams(addon: Addon, type: String): Boolean {
        val manifest = addon.manifest ?: return false
        val resources = runCatching { manifest.resources }.getOrNull().orEmpty()
        return resources.any { resource ->
            val name = runCatching { resource.name }.getOrNull().orEmpty()
            if (!name.equals("stream", true) && !name.equals("streams", true)) return@any false
            val types = runCatching { resource.types }.getOrNull().orEmpty()
            types.isEmpty() || types.any { it.equals(type, true) }
        }
    }

    /** A catalog of 24/7 channels: a live type the add-on streams, nothing required but paging. */
    fun isChannelCatalog(addon: Addon, catalog: AddonCatalog): Boolean =
        isLiveType(catalog.type) && servesStreams(addon, catalog.type) &&
            catalog.extra.orEmpty().none { it.isRequired && it.name != "skip" }

    /** Catalogs that can hold channels. */
    fun channelCatalogs(addon: Addon): List<AddonCatalog> {
        if (!addon.isInstalled || !addon.isEnabled) return emptyList()
        if ((addon.url ?: addon.transportUrl).isNullOrBlank()) return emptyList()
        val catalogs = runCatching { addon.manifest?.catalogs }.getOrNull().orEmpty()
        return catalogs.filter { catalog -> isChannelCatalog(addon, catalog) }
    }

    fun isCandidate(addon: Addon): Boolean = channelCatalogs(addon).isNotEmpty()

    // Provider section headers such as "☰☰☰☰ NL┃ FILM EN SERIE PAKKET HD ☰☰☰☰" or "#### SPORT ####".
    private val separatorName = Regex("([☰≡═━─=#*~]\\s*){3,}")

    private val eventDescription = Regex("\\b(kickoff|kick-off|starts \\w{3} \\d)", RegexOption.IGNORE_CASE)

    /**
     * A catalog item that is a channel rather than a game or event. Events carry a date or
     * status in `releaseInfo` ("Dec 7, 14:45", "LIVE"), channels nothing or "24/7"; events
     * stay in the Sports hub.
     */
    fun isChannelItem(id: String?, name: String?, releaseInfo: String?, released: String?, description: String?): Boolean {
        val metaId = id?.trim().orEmpty()
        if (metaId.isEmpty() || name.isNullOrBlank()) return false
        if (metaId.startsWith("leaf:") || metaId.startsWith("recap:")) return false
        if (separatorName.containsMatchIn(name)) return false
        val info = releaseInfo?.trim().orEmpty()
        if (info.contains("24/7")) return true
        if (info.isNotEmpty() || !released.isNullOrBlank()) return false
        return !eventDescription.containsMatchIn(description.orEmpty())
    }

    private val leadingSymbols = Regex("^[^\\p{L}\\p{N}\\[(]+")
    private val heavyBar = Regex("\\s*[┃│｜]\\s*")

    /**
     * Readable channel name. Leading decoration ("📺 ") goes; the heavy bar some
     * providers put after the country code becomes "|", so "NL| NPO 1" matches a guide
     * the same way the identical IPTV channel name does.
     */
    fun cleanName(raw: String): String =
        raw.trim().replace(leadingSymbols, "").replace(heavyBar, "| ").trim().ifBlank { raw.trim() }

    private val catalogTypeSuffix = Regex("\\s*[-–·|]\\s*(tv|channels?|live tv|live)\\s*$", RegexOption.IGNORE_CASE)

    fun catalogLabel(catalog: AddonCatalog): String {
        val name = catalog.name.trim().ifBlank { catalog.id }
        return name.replace(catalogTypeSuffix, "").trim().ifBlank { name }
    }

    /** The provider's own group (the item's first genre), else the catalog's name. */
    fun groupFor(genres: List<String>?, catalog: AddonCatalog): String =
        genres.orEmpty().firstOrNull { it.isNotBlank() }?.let(::cleanName)?.takeIf { it.isNotBlank() }
            ?: catalogLabel(catalog)

    fun qualityLabel(name: String): String? {
        val upper = name.uppercase(Locale.ROOT)
        return when {
            Regex("\\b(4K|8K|UHD|2160P)\\b").containsMatchIn(upper) -> "4K"
            Regex("\\b(FHD|1080P)\\b").containsMatchIn(upper) -> "FHD"
            Regex("\\b(HD|720P)\\b").containsMatchIn(upper) -> "HD"
            else -> null
        }
    }

    fun addonUrl(addon: Addon, resource: String, type: String, id: String, skip: Int? = null): String? =
        com.arflix.tv.data.model.sportsAddonUrl(addon, resource, type, id, skip)
}

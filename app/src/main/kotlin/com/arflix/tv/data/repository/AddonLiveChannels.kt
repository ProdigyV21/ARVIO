package com.arflix.tv.data.repository

import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.api.StremioMetaPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

/** A channel from an add-on catalog; [hasOwnGroup] is false when its group is the catalog's name. */
internal class AddonCatalogChannel(val channel: IptvChannel, val hasOwnGroup: Boolean)

/** What one catalog gave so far. */
internal class AddonCatalogChannels(val items: List<AddonCatalogChannel>)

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

    /** True when the add-on itself names a group for the item (see [groupFor]). */
    fun hasOwnGroup(genres: List<String>?): Boolean =
        genres.orEmpty().firstOrNull { it.isNotBlank() }?.let(::cleanName)?.isNotBlank() == true

    /**
     * One list out of an add-on's catalogs, in catalog order and without doubles. A channel
     * without a group of its own that sits in several catalogs is filed under the smallest
     * one: an "all channels" catalog says less about it than "Sport".
     */
    fun mergeCatalogs(catalogs: List<AddonCatalogChannels>, limit: Int): List<IptvChannel> {
        val result = LinkedHashMap<String, IptvChannel>()
        val namedByCatalogOfSize = HashMap<String, Int>()
        for (catalog in catalogs) {
            for (item in catalog.items) {
                val id = item.channel.id
                val known = result[id]
                if (known == null) {
                    if (result.size >= limit) continue
                    result[id] = item.channel
                    if (!item.hasOwnGroup) namedByCatalogOfSize[id] = catalog.items.size
                } else {
                    val size = namedByCatalogOfSize[id] ?: continue
                    if (!item.hasOwnGroup && catalog.items.size < size) {
                        result[id] = known.copy(group = item.channel.group)
                        namedByCatalogOfSize[id] = catalog.items.size
                    }
                }
            }
        }
        return result.values.toList()
    }

    /**
     * [loaded] from a load that is still running or missed pages, completed with the channels
     * of the [previous] list it did not get to. Groups of catalogs that did load completely
     * ([finishedGroups]) are taken from [loaded] alone, so channels that left them go.
     */
    fun keepMissing(loaded: List<IptvChannel>, previous: List<IptvChannel>, finishedGroups: Set<String>): List<IptvChannel> {
        if (previous.isEmpty()) return loaded
        val ids = loaded.mapTo(HashSet(loaded.size * 2)) { it.id }
        return loaded + previous.filter { it.id !in ids && it.group !in finishedGroups }
    }

    /**
     * Reads one catalog page by page until the add-on has no more. [page] answers null when a
     * request failed; [onItems] receives the items not seen before and returns how many
     * channels the catalog holds so far. True when every page answered, false when some are
     * missing, null when the add-on did not answer at all.
     */
    suspend fun readCatalog(
        paginated: Boolean,
        limit: Int,
        pagesAtOnce: Int,
        page: suspend (skip: Int?) -> List<StremioMetaPreview>?,
        onItems: (List<StremioMetaPreview>) -> Int,
    ): Boolean? = coroutineScope {
        val first = page(if (paginated) 0 else null) ?: return@coroutineScope null
        var count = onItems(first)
        // A catalog of games and events: leave it to the Sports hub.
        if (count == 0 || !paginated) return@coroutineScope true
        val seen = first.mapNotNullTo(HashSet()) { it.id }
        val pageSize = first.size
        var nextPage = 1
        var complete = true
        while (count < limit) {
            val pages = (nextPage until nextPage + pagesAtOnce).map { index -> async { page(index * pageSize) } }.awaitAll()
            nextPage += pagesAtOnce
            if (pages.all { it == null }) return@coroutineScope false
            for (metas in pages) {
                // One lost page does not end the list; the channels after it still show.
                if (metas == null) { complete = false; continue }
                val fresh = metas.filter { it.id != null && seen.add(it.id) }
                // Past the end, or an add-on that ignores paging and repeats itself. A page
                // that is merely short is not the end: add-ons drop items from a page.
                if (fresh.isEmpty()) return@coroutineScope complete
                count = onItems(fresh)
            }
        }
        complete
    }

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

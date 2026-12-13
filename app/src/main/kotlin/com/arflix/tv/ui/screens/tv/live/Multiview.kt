package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.SportsAddonEvent
import com.arflix.tv.data.repository.SportsAddonStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Never more than this many live streams at once, whatever the device can decode. */
internal const val MULTIVIEW_MAX_TILES = 4

/**
 * One stream in multiview. [alternates] are the game's other channels, best first: a tile whose
 * channel fails moves on to the next one, as the single player's sports failover does.
 */
internal data class MultiviewTile(
    val key: String,
    val title: String,
    val channel: IptvChannel,
    val alternates: List<IptvChannel> = emptyList(),
    /** A second line for the picker, such as the show on now. */
    val subtitle: String? = null,
    /**
     * Sports add-on listings of the same game. Their streams are fetched when the tile starts
     * (a game only an add-on carries) or once every IPTV channel has failed.
     */
    val addonSources: List<SportsAddonEvent> = emptyList(),
)

/** Prefix of the stand-in channel a tile holds until its add-on streams are fetched. */
private const val MULTIVIEW_ADDON_PENDING = "sports-addon-pending:"

/** True while the tile only knows its game from a sports add-on and has nothing to play yet. */
internal val IptvChannel.isMultiviewAddonPlaceholder: Boolean get() = streamUrl.isBlank()

/**
 * A Sports game as a tile: its IPTV channels best first, and the add-ons that list it. A game
 * that only a sports add-on carries still gets a tile; its stream is fetched when it starts.
 */
internal fun sportsMultiviewTile(event: SportsGuideEvent, channels: List<IptvChannel>, now: Long): MultiviewTile? {
    val ordered = channels.distinctBy { it.id }
    // The same choice as the Watch button: what is on now, else whatever the add-ons list.
    val addons = event.addonSources.filter { it.isLive(now) || it.startsAt == null || it.startsAt <= now }
        .ifEmpty { event.addonSources }
    val first = ordered.firstOrNull()
        ?: addons.firstOrNull()?.let { IptvChannel("$MULTIVIEW_ADDON_PENDING${event.id}", event.title, "", it.addonName, logo = it.artwork) }
        ?: return null
    return MultiviewTile(
        key = "game:${event.id}",
        title = event.title,
        channel = first,
        alternates = ordered.drop(1).take(4),
        // An add-on-only game says where it comes from in the picker.
        subtitle = if (ordered.isEmpty()) addons.firstOrNull()?.addonName else null,
        addonSources = addons,
    )
}

/** An add-on stream as a playable channel, as the Sports Watch button plays it full screen. */
internal fun sportsAddonChannel(source: SportsAddonEvent, stream: SportsAddonStream, index: Int = 0): IptvChannel =
    IptvChannel(
        id = if (index == 0) "sports-addon:${source.key}" else "sports-addon:${source.key}#$index",
        name = source.title,
        streamUrl = stream.url,
        group = source.addonName,
        logo = source.artwork,
        requestHeaders = stream.headers,
    )

/**
 * Every stream the add-ons offer for a tile, playable ones only, best first. Add-ons are asked
 * at the same time so a tile does not wait on them one by one.
 */
internal suspend fun multiviewAddonChannels(
    sources: List<SportsAddonEvent>,
    resolve: suspend (SportsAddonEvent) -> List<SportsAddonStream>,
    limit: Int = 6,
): List<IptvChannel> = coroutineScope {
    sources.distinctBy { it.key }.take(4).map { source ->
        async {
            val streams = try { resolve(source) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            sportsPlayableStreams(streams).mapIndexed { index, stream -> sportsAddonChannel(source, stream, index) }
        }
    }.awaitAll().flatten().distinctBy { it.streamUrl }.take(limit)
}

/** A plain Live TV channel as a tile; [copies] are its other versions (HD/SD, other playlists) for failover. */
internal fun channelMultiviewTile(channel: IptvChannel, copies: List<IptvChannel> = emptyList(), subtitle: String? = null) =
    MultiviewTile(
        key = "channel:${channel.id}",
        title = channel.name,
        channel = channel,
        alternates = copies.filter { it.id != channel.id }.distinctBy { it.id }.take(4),
        subtitle = subtitle?.takeIf { it.isNotBlank() },
    )

/**
 * Adding a channel from the guide. When multiview is still empty, the channel that was playing
 * goes in first, so the first add already shows both side by side instead of one lone tile.
 */
internal fun List<MultiviewTile>.addingChannel(tile: MultiviewTile, playing: MultiviewTile?, capacity: Int): MultiviewAddResult {
    val seeded = if (isEmpty() && playing != null && playing.channel.id != tile.channel.id && capacity >= 2) listOf(playing) else this
    return seeded.adding(tile, capacity)
}

internal sealed class MultiviewAddResult {
    data class Added(val tiles: List<MultiviewTile>) : MultiviewAddResult()
    data class AlreadyThere(val index: Int) : MultiviewAddResult()
    data object Full : MultiviewAddResult()
}

/** A tile is one game (or one channel without a game): the same game twice would only cost a connection. */
internal fun List<MultiviewTile>.adding(tile: MultiviewTile, capacity: Int): MultiviewAddResult {
    val existing = indexOfFirst { it.key == tile.key || it.channel.id == tile.channel.id }
    if (existing >= 0) return MultiviewAddResult.AlreadyThere(existing)
    if (size >= capacity.coerceIn(1, MULTIVIEW_MAX_TILES)) return MultiviewAddResult.Full
    return MultiviewAddResult.Added(this + tile)
}

/**
 * How many tiles this device can run. Every tile holds its own hardware video decoder, so a
 * decoder that reports fewer instances caps it; only a low-RAM stick (Android's own flag, about
 * 1 GB or less) is held to two. Anything else gets the full four: the Live TV player is suspended
 * while multiview is open, so it does not count against the decoder.
 */
internal fun multiviewCapacity(decoderInstances: Int?, isLowRamDevice: Boolean): Int {
    val byMemory = if (isLowRamDevice) 2 else MULTIVIEW_MAX_TILES
    val byDecoder = decoderInstances?.takeIf { it > 0 } ?: MULTIVIEW_MAX_TILES
    return minOf(byMemory, byDecoder, MULTIVIEW_MAX_TILES).coerceAtLeast(1)
}

/** A tile's place on screen as fractions of the multiview area. */
internal data class MultiviewCell(val x: Float, val y: Float, val width: Float, val height: Float)

/**
 * One tile fills the screen, two sit side by side, three put the first one large on the left
 * with two stacked on the right, four make a 2×2 grid.
 */
internal fun multiviewCells(count: Int, portrait: Boolean = false): List<MultiviewCell> {
    val n = count.coerceIn(0, MULTIVIEW_MAX_TILES)
    // A phone held upright: full-width games stacked, which keeps each one wide.
    if (portrait) return List(n) { i -> MultiviewCell(0f, i.toFloat() / n, 1f, 1f / n) }
    return landscapeMultiviewCells(n)
}

private fun landscapeMultiviewCells(count: Int): List<MultiviewCell> = when (count) {
    0 -> emptyList()
    1 -> listOf(MultiviewCell(0f, 0f, 1f, 1f))
    2 -> listOf(MultiviewCell(0f, .25f, .5f, .5f), MultiviewCell(.5f, .25f, .5f, .5f))
    3 -> listOf(
        MultiviewCell(0f, 0f, 2f / 3f, 1f),
        MultiviewCell(2f / 3f, 0f, 1f / 3f, .5f),
        MultiviewCell(2f / 3f, .5f, 1f / 3f, .5f),
    )
    else -> listOf(
        MultiviewCell(0f, 0f, .5f, .5f), MultiviewCell(.5f, 0f, .5f, .5f),
        MultiviewCell(0f, .5f, .5f, .5f), MultiviewCell(.5f, .5f, .5f, .5f),
    )
}

internal enum class MultiviewDirection { Left, Right, Up, Down }

/**
 * The tile the D-pad lands on: the nearest cell whose centre lies in that direction, or the
 * same tile at an edge.
 */
internal fun multiviewNeighbour(index: Int, direction: MultiviewDirection, count: Int, portrait: Boolean = false): Int {
    val cells = multiviewCells(count, portrait)
    val from = cells.getOrNull(index) ?: return index.coerceIn(0, (count - 1).coerceAtLeast(0))
    val fx = from.x + from.width / 2
    val fy = from.y + from.height / 2
    var best = index
    var bestScore = Float.MAX_VALUE
    cells.forEachIndexed { i, cell ->
        if (i == index) return@forEachIndexed
        val cx = cell.x + cell.width / 2
        val cy = cell.y + cell.height / 2
        val dx = cx - fx
        val dy = cy - fy
        val (along, across) = when (direction) {
            MultiviewDirection.Left -> -dx to dy
            MultiviewDirection.Right -> dx to dy
            MultiviewDirection.Up -> -dy to dx
            MultiviewDirection.Down -> dy to dx
        }
        if (along <= 0.01f) return@forEachIndexed
        val score = along + 2 * kotlin.math.abs(across)
        if (score < bestScore) {
            bestScore = score
            best = i
        }
    }
    return best
}

/**
 * The largest picture a tile asks for. The tile with sound gets full HD while it is big enough
 * to show it; the others take a lower rendition, which on adaptive (HLS) channels saves
 * bandwidth and decoder load. Single-rendition channels simply play what they have.
 */
internal fun multiviewMaxVideoHeight(hasAudio: Boolean, count: Int): Int = when {
    count <= 1 -> Int.MAX_VALUE
    hasAudio && count == 2 -> 1080
    hasAudio -> 720
    count == 2 -> 720
    else -> 540
}

/** Removing a tile keeps the sound on the same game, or on the tile that took its place. */
internal fun multiviewAudioAfterRemoval(audioIndex: Int, removed: Int, remaining: Int): Int = when {
    remaining <= 0 -> 0
    removed < audioIndex -> audioIndex - 1
    removed == audioIndex -> removed.coerceAtMost(remaining - 1)
    else -> audioIndex
}.coerceIn(0, (remaining - 1).coerceAtLeast(0))

/**
 * The next channel to try for a failed tile, or null once every alternate has had its turn.
 * [addonChannels] are the add-on streams, tried after the IPTV channels.
 */
internal fun MultiviewTile.nextChannelAfter(failedId: String, tried: Set<String>, addonChannels: List<IptvChannel> = emptyList()): IptvChannel? =
    (listOf(channel) + alternates + addonChannels).filterNot { it.isMultiviewAddonPlaceholder }.distinctBy { it.id }
        .firstOrNull { it.id != failedId && it.id !in tried }

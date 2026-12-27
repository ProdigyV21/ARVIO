package com.arflix.tv.music

/** One row of the Music start page; [key] keeps its place (and the remote's focus) between updates. */
sealed interface MusicHomeRow {
    val key: String

    /** "Surprise me", liked songs and the pins. */
    data object SpeedDial : MusicHomeRow { override val key = "speed-dial" }

    /** The first songs of the country's chart, numbered; named after that list, as the row of lists has the country's name. */
    data class TopSongs(val title: String, val tracks: List<MusicTrack>) : MusicHomeRow { override val key = "top-songs" }

    /** The songs heard last. */
    data class Recent(val tracks: List<MusicTrack>) : MusicHomeRow { override val key = "jump-back-in" }

    data class Favorites(val albums: List<MusicAlbum>) : MusicHomeRow { override val key = "favorites" }

    /** A row of covers; [round] for mixes that carry an artist's picture. */
    data class Covers(val shelf: MusicShelf, val round: Boolean = false) : MusicHomeRow { override val key = shelf.key }

    /** Whole rows as one tile each; a tile opens its row as a page. */
    data class Tiles(val shelves: List<MusicShelf>) : MusicHomeRow { override val key = "tiles" }
}

/**
 * Puts the Music start page together. The charts come as thirty-odd rows of playlists; shown as
 * rows they bury everything else, so only the country's own stays a row and the rest become tiles.
 *
 * Plain data in, plain data out, so the order is tested without a device.
 */
object MusicHome {
    const val TOP_SONGS = 10
    /** With fewer of the chart's first songs in the user's sources, the charts are no start page for them. */
    const val MIN_PLAYABLE = 4

    /** Whether the sources have enough of the chart to lead with it; [missing] of [checked] songs were not found. */
    fun chartsPlayable(checked: Int, missing: Int): Boolean = checked - missing >= minOf(MIN_PLAYABLE, checked)

    /** [chartsPlayable] false puts the user's own sources first and leaves the charts to the tiles; null is unknown. */
    fun rows(
        shelves: List<MusicShelf>,
        collections: MusicCollections,
        taste: MusicTaste,
        topSongs: List<MusicTrack>,
        chartsPlayable: Boolean?,
    ): List<MusicHomeRow> {
        val charts = shelves.filter { ChartsSource.isChartShelf(it.key) && !ChartsSource.isPersonalShelf(it.key) }
        val personal = shelves.filter { ChartsSource.isPersonalShelf(it.key) }.map { covers(it) }
        val own = shelves.filterNot { ChartsSource.isChartShelf(it.key) }.map { covers(it) }
        val lead = if (chartsPlayable != false) charts.firstOrNull() else null
        val tiles = charts.filter { it !== lead }
        return buildList {
            add(MusicHomeRow.SpeedDial)
            if (taste.recent.isNotEmpty()) add(MusicHomeRow.Recent(taste.recent))
            if (chartsPlayable == false) addAll(own)
            if (lead != null && topSongs.isNotEmpty()) add(MusicHomeRow.TopSongs(topList(shelves)?.name ?: lead.title.orEmpty(), topSongs))
            if (collections.favoriteAlbums.isNotEmpty()) add(MusicHomeRow.Favorites(collections.favoriteAlbums))
            addAll(personal)
            lead?.let { add(covers(it)) }
            if (chartsPlayable != false) addAll(own)
            if (tiles.isNotEmpty()) add(MusicHomeRow.Tiles(tiles))
        }
    }

    private fun covers(shelf: MusicShelf) = MusicHomeRow.Covers(shelf, round = shelf.albums.isNotEmpty() && shelf.albums.all { isMix(it) })

    private fun isMix(album: MusicAlbum) = album.id.substringAfter(CompositeMusicSource.SEPARATOR).startsWith(ChartsSource.MIX)

    /** The large card on top: the country's chart, or something of the user's own sources that changes by [day]. */
    fun featured(shelves: List<MusicShelf>, chartsPlayable: Boolean?, day: Long): Pair<MusicShelf, MusicAlbum>? {
        val charts = shelves.firstOrNull { ChartsSource.isChartShelf(it.key) && !ChartsSource.isPersonalShelf(it.key) }
        val own = shelves.firstOrNull { !ChartsSource.isChartShelf(it.key) && it.albums.any { a -> a.coverUrl != null } }
        val shelf = (if (chartsPlayable != false) charts ?: own else own ?: charts) ?: return null
        val candidates = shelf.albums.filter { it.coverUrl != null }.ifEmpty { shelf.albums }
        val album = if (shelf === charts) candidates.firstOrNull()
        else candidates.take(FEATURED_POOL).let { it.getOrNull(Math.floorMod(day, it.size.coerceAtLeast(1).toLong()).toInt()) }
        return album?.let { shelf to it }
    }

    /** The chart list whose first songs make the top songs row. */
    fun topList(shelves: List<MusicShelf>): MusicAlbum? =
        shelves.firstOrNull { ChartsSource.isChartShelf(it.key) && !ChartsSource.isPersonalShelf(it.key) }?.albums?.firstOrNull()

    /** The rows that show as tiles, for the search page's "browse" part. */
    fun genres(shelves: List<MusicShelf>): List<MusicShelf> =
        shelves.filter { ChartsSource.isChartShelf(it.key) && !ChartsSource.isPersonalShelf(it.key) }.drop(1)

    /** The artists behind [albums], for sources that have no list of artists themselves. */
    fun artistsOf(albums: List<MusicAlbum>): List<MusicArtist> = albums
        .filter { !it.artistId.isNullOrBlank() && it.artist.isNotBlank() }
        .groupBy { it.artistId!! }
        .map { (id, theirs) -> MusicArtist(id, theirs.first().artist, theirs.firstNotNullOfOrNull { it.coverUrl }) }
        .sortedBy { it.name.lowercase() }

    private const val FEATURED_POOL = 5
}

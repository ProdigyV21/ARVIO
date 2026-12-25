package com.arflix.tv.music

import com.google.gson.JsonObject

/** A playlist from Deezer with who made it: Deezer's charts account, another trusted maker, or anyone else. */
internal data class FoundPlaylist(val album: MusicAlbum, val charts: Boolean, val trusted: Boolean, val fans: Int)

/**
 * Picks the playlists of the Music home rows. Deezer's search lists every playlist called
 * "Top Netherlands", most of them made by ordinary users; these rules put the official charts and
 * the editors' playlists first and show one playlist per title. Same rules as the web app
 * (web/lib/music/deezer.ts).
 */
internal object ChartPlaylists {
    /** Deezer's own account with the daily top 100 per country. */
    const val CHARTS_USER = 637006841L

    /** With this many playlists from trusted makers a row does without everyone else's. */
    private const val ENOUGH_TRUSTED = 4

    /** Makers to trust whose name does not say so: two Deezer accounts, the Dutch Top 40, Topsify (2x), Digster, uDiscover. */
    private val TRUSTED = setOf(1687950L, 4036701362L, 537654895L, 665194731L, 643790541L, 198225115L, 594680711L)

    /** Makers who work for one part of the world, by name, and the countries they are for. */
    private val REGIONS = listOf(
        "benelux|nederland" to "NL BE LU SR AW CW",
        "deutschland|germany" to "DE AT CH LU LI",
        "fran[c\u00e7]" to "FR BE CH LU MC CA DZ MA TN SN CI",
        "bra[sz]il" to "BR PT",
        "latam" to "ES MX AR CO CL PE EC VE UY BO PY GT HN CR SV NI PA DO PR",
        "denmark" to "DK",
        "balkan" to "RS HR BA SI ME MK",
        "japan" to "JP",
    ).map { (pattern, countries) -> Regex(pattern, RegexOption.IGNORE_CASE) to countries.split(' ').toSet() }

    private val DEEZER = Regex("\\bdeezer\\b", RegexOption.IGNORE_CASE)
    private val EDITOR = Regex("\\bedit(or|ora|ores|rice)\\b", RegexOption.IGNORE_CASE)
    private val ARTIST = Regex("\\bartist\\b", RegexOption.IGNORE_CASE)
    private val CHART_NAME = Regex("^(.*?)(?: (\\d{4}))?$")
    private val OTHER_CHART = Regex("\\d{4}$|\\b(women|femmes|mujeres|mulheres|songcatcher)\\b", RegexOption.IGNORE_CASE)

    /**
     * Anyone can call a playlist "Top Netherlands" or themselves "Deezer Charts", so the charts
     * account goes by id. Editors are named like "Rod - Deezer Rock Editor"; the "Deezer Artist
     * Editor" only makes one-artist lists ("100% ..."), which search returns for any similar word.
     */
    fun parse(o: JsonObject, album: MusicAlbum): FoundPlaylist {
        val user = o.obj("user").takeIf { it.size() > 0 } ?: o.obj("creator")
        val id = user.str("id")?.toLongOrNull()
        val name = user.str("name").orEmpty()
        val editor = DEEZER.containsMatchIn(name) && EDITOR.containsMatchIn(name) && !ARTIST.containsMatchIn(name)
        val charts = id == CHARTS_USER
        return FoundPlaylist(album, charts, charts || id in TRUSTED || editor, o.int("fans") ?: 0)
    }

    fun titleKey(name: String): String = SpotifyImport.normalize(name).ifEmpty { name.trim().lowercase() }

    fun onePerTitle(playlists: List<FoundPlaylist>): List<FoundPlaylist> = playlists.distinctBy { titleKey(it.album.name) }

    /**
     * The search results worth a place in a row: trusted makers first, one playlist per title, and
     * other people's playlists only when there are few trusted ones. Search is fuzzy, so in the rows
     * about one country a playlist must answer the query or come from that country's editors.
     * [lead]: playlists that go first whatever the search said.
     */
    fun rank(row: ChartCatalog.Row, country: String, playlists: List<FoundPlaylist>, lead: List<FoundPlaylist> = emptyList()): List<FoundPlaylist> {
        val words = SpotifyImport.normalize(row.query).split(' ').filter { it.isNotEmpty() }
        val national = row.key == "country"
        val local = national || row.key.startsWith("local")
        fun rankOf(p: FoundPlaylist): Int? {
            val title = SpotifyImport.normalize(p.album.name)
            val matches = words.all { it in title }
            if (!p.trusted) return if (matches) 3 else if (local) null else 5
            val region = REGIONS.firstOrNull { (pattern, _) -> pattern.containsMatchIn(p.album.artist) }?.second
            return when {
                region != null && country !in region -> if (local) null else 4
                matches -> 0
                !local -> 2
                region != null && !national -> 1
                else -> null
            }
        }
        val ranked = playlists.mapNotNull { p -> rankOf(p)?.let { it to p } }.sortedBy { it.first }
        val trusted = onePerTitle(lead + ranked.filter { it.first <= 2 }.map { it.second })
        return if (trusted.size >= ENOUGH_TRUSTED) trusted else onePerTitle(lead + ranked.map { it.second })
    }

    /** The country's current chart, then its year lists, newest first. */
    fun ofCountry(names: List<String>, charts: List<FoundPlaylist>): List<FoundPlaylist> {
        val wanted = names.map { it.lowercase() }
        return charts.mapNotNull { p ->
            val (name, year) = CHART_NAME.find(p.album.name.trim().lowercase())?.destructured ?: return@mapNotNull null
            if (name in wanted) (year.toIntOrNull() ?: 9999) to p else null
        }.sortedByDescending { it.first }.map { it.second }
    }

    /** The current charts to browse: worldwide, the user's own country, then the most followed ones. */
    fun ofTheWorld(chart: String?, charts: List<FoundPlaylist>): List<FoundPlaylist> {
        val own = chart?.let { ofCountry(listOf(it), charts).firstOrNull() }
        return charts.filter { it.album.name.startsWith("Top ") && !OTHER_CHART.containsMatchIn(it.album.name) }
            .sortedWith(
                compareBy<FoundPlaylist> { if (it.album.name == "Top Worldwide") 0 else if (it.album.id == own?.album?.id) 1 else 2 }
                    .thenByDescending { it.fans },
            )
    }
}

package com.arflix.tv.data.usenet

import com.arflix.tv.R
import com.arflix.tv.util.uiText
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** A Newznab-compatible indexer (the API nearly every Usenet indexer speaks). */
data class NewznabIndexer(
    val id: String,
    val name: String,
    val url: String,
    val apiKey: String,
    val enabled: Boolean = true
)

/** One search hit: an NZB to fetch from [nzbUrl]. */
data class NewznabResult(
    val title: String,
    val nzbUrl: String,
    val sizeBytes: Long,
    val indexerId: String,
    val indexerName: String,
    val grabs: Int? = null,
    val pubDate: String? = null,
    val category: String? = null
)

class NewznabException(message: String) : IOException(message) {
    /** The indexer turned the key down, so another search with it fails the same way. */
    val keyRefused: Boolean get() = message == indexerKeyRefused() || message?.contains("credentials", true) == true
}

private fun indexerKeyRefused(): String =
    uiText("Indexer refused the API key (incorrect user credentials)", R.string.usenet_err_key)

class NewznabClient(private val http: OkHttpClient) {

    /** "https://indexer.tld" or ".../api" -> the API endpoint. */
    fun apiUrl(indexer: NewznabIndexer): HttpUrl {
        val raw = indexer.url.trim().let { if ("://" in it) it else "https://$it" }
        val base = raw.toHttpUrlOrNull() ?: throw NewznabException(uiText("Invalid indexer URL", R.string.usenet_err_indexer_url))
        val segments = base.pathSegments.filter { it.isNotEmpty() }
        return if (segments.lastOrNull()?.equals("api", ignoreCase = true) == true) {
            base.newBuilder().query(null).build()
        } else {
            base.newBuilder().query(null).addPathSegment("api").build()
        }
    }

    fun searchMovie(indexer: NewznabIndexer, imdbId: String?, title: String, year: Int?): List<NewznabResult> {
        val imdbDigits = imdbId?.removePrefix("tt")?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
        if (imdbDigits != null) {
            val byId = runCatching { query(indexer, mapOf("t" to "movie", "imdbid" to imdbDigits, "cat" to "2000")) }
            byId.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
            byId.exceptionOrNull()?.let { if (it is NewznabException && it.keyRefused) throw it }
        }
        if (title.isBlank()) return emptyList()
        val q = listOfNotNull(title, year?.toString()).joinToString(" ")
        return query(indexer, mapOf("t" to "search", "q" to q, "cat" to "2000"))
            .filter { UsenetReleaseMatch.titleMatches(it.title, title, year) }
    }

    fun searchEpisode(indexer: NewznabIndexer, imdbId: String?, tvdbId: Int?, title: String, season: Int, episode: Int): List<NewznabResult> {
        val base = mapOf("t" to "tvsearch", "season" to season.toString(), "ep" to episode.toString(), "cat" to "5000")
        val imdbDigits = imdbId?.removePrefix("tt")?.takeIf { it.isNotBlank() && it.all(Char::isDigit) }
        val idQueries = buildList {
            if (imdbDigits != null) add(base + ("imdbid" to imdbDigits))
            if (tvdbId != null && tvdbId > 0) add(base + ("tvdbid" to tvdbId.toString()))
        }
        for (params in idQueries) {
            val r = runCatching { query(indexer, params) }
            r.exceptionOrNull()?.let { if (it is NewznabException && it.keyRefused) throw it }
            val hits = r.getOrNull().orEmpty().filter { UsenetReleaseMatch.episodeMatches(it.title, season, episode) }
            if (hits.isNotEmpty()) return hits
        }
        if (title.isBlank()) return emptyList()
        return query(indexer, base + ("q" to title))
            .filter { UsenetReleaseMatch.episodeMatches(it.title, season, episode) && UsenetReleaseMatch.titleMatches(it.title, title, null) }
    }

    /** A cheap call that proves URL and key work: the capabilities document, then a tiny search. */
    fun test(indexer: NewznabIndexer): Int {
        return query(indexer, mapOf("t" to "search", "q" to "", "cat" to "2000", "limit" to "5")).size
    }

    fun query(indexer: NewznabIndexer, params: Map<String, String>): List<NewznabResult> {
        val url = apiUrl(indexer).newBuilder().apply {
            params.forEach { (k, v) -> addQueryParameter(k, v) }
            if ("limit" !in params) addQueryParameter("limit", "100")
            addQueryParameter("extended", "1")
            addQueryParameter("apikey", indexer.apiKey.trim())
        }.build()
        val request = Request.Builder().url(url).header("Accept", "application/rss+xml, application/xml, text/xml").build()
        http.newCall(request).execute().use { resp ->
            val body = resp.body?.bytes() ?: ByteArray(0)
            if (!resp.isSuccessful) {
                parseError(body)?.let { throw NewznabException(it) }
                throw NewznabException(uiText("Indexer answered HTTP %1\$d", R.string.usenet_err_indexer_http, resp.code))
            }
            return parse(body, indexer)
        }
    }

    companion object {
        fun parse(body: ByteArray, indexer: NewznabIndexer): List<NewznabResult> {
            parseError(body)?.let { throw NewznabException(it) }
            val doc = try {
                xmlFactory().newDocumentBuilder().parse(ByteArrayInputStream(body))
            } catch (e: Exception) {
                throw NewznabException(uiText("Indexer sent no valid results", R.string.usenet_err_indexer_results))
            }
            val items = doc.getElementsByTagName("item")
            val out = ArrayList<NewznabResult>()
            for (i in 0 until items.length) {
                val item = items.item(i) as? Element ?: continue
                val title = item.child("title")?.textContent?.trim().orEmpty()
                val enclosure = item.child("enclosure")
                val link = enclosure?.getAttribute("url")?.takeIf { it.isNotBlank() }
                    ?: item.child("link")?.textContent?.trim().orEmpty()
                if (title.isEmpty() || link.isEmpty()) continue
                val attrs = HashMap<String, String>()
                val nodes = item.childNodes
                for (k in 0 until nodes.length) {
                    val n = nodes.item(k) as? Element ?: continue
                    if (n.tagName.substringAfter(':') == "attr") {
                        attrs[n.getAttribute("name").lowercase(Locale.US)] = n.getAttribute("value")
                    }
                }
                val size = attrs["size"]?.toLongOrNull()
                    ?: enclosure?.getAttribute("length")?.toLongOrNull()
                    ?: item.child("size")?.textContent?.trim()?.toLongOrNull()
                    ?: 0L
                if (attrs["password"] == "1" || attrs["password"] == "2") continue
                out += NewznabResult(
                    title = title,
                    nzbUrl = link,
                    sizeBytes = size,
                    indexerId = indexer.id,
                    indexerName = indexer.name,
                    grabs = attrs["grabs"]?.toIntOrNull(),
                    pubDate = item.child("pubDate")?.textContent?.trim(),
                    category = attrs["category"]
                )
            }
            return out
        }

        /** `<error code="100" description="Incorrect user credentials"/>` -> its description. */
        fun parseError(body: ByteArray): String? {
            val head = String(body, 0, minOf(body.size, 2048), Charsets.UTF_8)
            if (!head.contains("<error", ignoreCase = true)) return null
            val code = Regex("""code="(\d+)"""").find(head)?.groupValues?.get(1)
            val desc = Regex("""description="([^"]*)"""").find(head)?.groupValues?.get(1)
            return when (code) {
                "100", "101", "102" -> indexerKeyRefused()
                else -> desc?.takeIf { it.isNotBlank() } ?: uiText("Indexer error %1\$s", R.string.usenet_err_indexer_code, code.orEmpty())
            }
        }

        private fun xmlFactory() = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isExpandEntityReferences = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }

        private fun Element.child(name: String): Element? {
            val nodes = childNodes
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                if (n is Element && n.tagName.equals(name, ignoreCase = true)) return n
            }
            return null
        }
    }
}

/** Loose checks that a release name is the asked-for title / episode (for text searches). */
object UsenetReleaseMatch {
    private fun norm(s: String) = s.lowercase(Locale.US)
        .replace("&", "and")
        .replace(Regex("[^a-z0-9]+"), " ")
        .trim()

    fun titleMatches(release: String, title: String, year: Int?): Boolean {
        val r = " ${norm(release)} "
        val t = norm(title)
        if (t.isEmpty()) return true
        if (!r.contains(" $t ")) return false
        if (year != null) {
            val years = Regex("""\b(19|20)\d{2}\b""").findAll(release).map { it.value.toInt() }.toList()
            if (years.isNotEmpty() && years.none { kotlin.math.abs(it - year) <= 1 }) return false
        }
        return true
    }

    fun episodeMatches(release: String, season: Int, episode: Int): Boolean {
        val r = release.lowercase(Locale.US)
        val sxe = Regex("""s(\d{1,2})[ ._-]?e(\d{1,3})(?:[ ._-]?e?(\d{1,3}))?""")
        sxe.findAll(r).forEach { m ->
            val s = m.groupValues[1].toInt()
            val e1 = m.groupValues[2].toInt()
            val e2 = m.groupValues[3].toIntOrNull() ?: e1
            if (s == season && episode in e1..maxOf(e1, e2)) return true
        }
        Regex("""\b(\d{1,2})x(\d{2,3})\b""").findAll(r).forEach { m ->
            if (m.groupValues[1].toInt() == season && m.groupValues[2].toInt() == episode) return true
        }
        return false
    }

    fun quality(name: String): String {
        val n = name.lowercase(Locale.US)
        return when {
            "2160p" in n || Regex("""\b4k\b""").containsMatchIn(n) || "uhd" in n -> "4K"
            "1080p" in n || "1080i" in n -> "1080p"
            "720p" in n -> "720p"
            "576p" in n || "480p" in n || "dvdrip" in n -> "SD"
            else -> ""
        }
    }

    /**
     * Release source, best first: Remux, BluRay, WEB-DL, WEBRip, HDTV, DVD, CAM; "" when unknown.
     * Only the part after the title counts: "Cam (2018)" or "Madame Web" is not a source.
     */
    fun source(name: String): String {
        val tags = name.lowercase(Locale.US).replace(EXTENSION, "").let { n -> n.substring(titleEnd(n)) }
        val n = " " + tags.replace(Regex("[^a-z0-9]+"), " ").trim() + " "
        fun has(vararg words: String) = words.any { " $it " in n }
        return when {
            has("remux", "bdremux") -> UsenetSource.REMUX
            has("bluray", "blu ray", "bdrip", "brrip") -> UsenetSource.BLURAY
            has("webrip", "web rip") -> UsenetSource.WEBRIP
            // Scene releases tag an untouched web download as plain "WEB".
            has("web dl", "webdl", "web") -> UsenetSource.WEB_DL
            has("hdtv", "pdtv", "dsr", "tvrip") -> UsenetSource.HDTV
            has("dvdrip", "dvd", "dvdr", "dvd5", "dvd9") -> UsenetSource.DVD
            has("cam", "camrip", "hdcam", "ts", "hdts", "telesync", "tsrip", "tc", "hdtc", "telecine", "scr", "screener", "dvdscr") -> UsenetSource.CAM
            else -> ""
        }
    }

    /** Where the title stops and the release tags start: after SxxEyy, else the last year, else at the resolution. */
    private fun titleEnd(n: String): Int =
        (EPISODE.find(n) ?: YEAR.findAll(n).lastOrNull())?.let { it.range.last + 1 }
            ?: RESOLUTION.find(n)?.range?.first
            ?: 0

    private val EPISODE = Regex("""(?<![a-z0-9])s\d{1,2}[ ._-]?e\d{1,3}(?:[ ._-]?e?\d{1,3})?(?![a-z0-9])""")
    private val EXTENSION = Regex("""\.(mkv|mp4|avi|ts|m2ts)$""")
    private val YEAR = Regex("""(?<![a-z0-9])(19|20)\d{2}(?![a-z0-9])""")
    private val RESOLUTION = Regex("""(?<![a-z0-9])(2160p|1080[pi]|720p|576p|480p)(?![a-z0-9])""")
}

object UsenetSource {
    const val REMUX = "Remux"
    const val BLURAY = "BluRay"
    const val WEB_DL = "WEB-DL"
    const val WEBRIP = "WEBRip"
    const val HDTV = "HDTV"
    const val DVD = "DVD"
    const val CAM = "CAM"
    val ALL = listOf(REMUX, BLURAY, WEB_DL, WEBRIP, HDTV, DVD, CAM)
    fun rank(source: String): Int = when (source) {
        REMUX -> 7; BLURAY -> 6; WEB_DL -> 5; WEBRIP -> 4; HDTV -> 3; DVD -> 2; "" -> 1; else -> 0 // CAM last
    }
}

/**
 * How Usenet results are filtered and ordered. Resolutions are "4K", "1080p", "720p", "SD" or ""
 * (unknown); [minResolution]/[maxResolution] "" means no limit. Sizes in MB, 0 = no limit.
 */
data class UsenetQualityFilter(
    val minResolution: String = "",
    val maxResolution: String = "",
    val preferredSource: String = "",
    val hideCam: Boolean = true,
    val minSizeMb: Int = 0,
    val maxSizeMb: Int = 0,
    val sort: String = SORT_QUALITY
) {
    companion object {
        const val SORT_QUALITY = "quality"
        const val SORT_SIZE_DESC = "size_desc"
        const val SORT_SIZE_ASC = "size_asc"
        val RESOLUTIONS = listOf("4K", "1080p", "720p", "SD")

        fun resolutionRank(q: String) = when (q) { "4K" -> 4; "1080p" -> 3; "720p" -> 2; "SD" -> 1; else -> 0 }
    }

    fun accepts(title: String, sizeBytes: Long): Boolean {
        val res = UsenetReleaseMatch.quality(title)
        val rank = resolutionRank(res)
        // An unknown resolution passes the limits: a wrong guess shouldn't hide a release.
        if (res.isNotEmpty()) {
            if (minResolution.isNotEmpty() && rank < resolutionRank(minResolution)) return false
            if (maxResolution.isNotEmpty() && rank > resolutionRank(maxResolution)) return false
        }
        if (hideCam && UsenetReleaseMatch.source(title) == UsenetSource.CAM) return false
        val mb = sizeBytes / (1024 * 1024)
        if (sizeBytes > 0) {
            if (minSizeMb > 0 && mb < minSizeMb) return false
            if (maxSizeMb > 0 && mb > maxSizeMb) return false
        }
        return true
    }

    fun <T> sorted(items: List<T>, title: (T) -> String, size: (T) -> Long): List<T> {
        val bySize = compareByDescending<T> { size(it) }
        fun sourceScore(t: T): Int {
            val src = UsenetReleaseMatch.source(title(t))
            return if (preferredSource.isNotEmpty() && src == preferredSource) 100 else UsenetSource.rank(src)
        }
        val cmp = when (sort) {
            SORT_SIZE_DESC -> bySize
            SORT_SIZE_ASC -> compareBy<T> { size(it).takeIf { s -> s > 0 } ?: Long.MAX_VALUE }
            else -> compareByDescending<T> { resolutionRank(UsenetReleaseMatch.quality(title(it))) }
                .thenByDescending { sourceScore(it) }
                .then(bySize)
        }
        return items.sortedWith(cmp)
    }
}

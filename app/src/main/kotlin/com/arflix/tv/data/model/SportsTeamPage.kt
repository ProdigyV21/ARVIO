package com.arflix.tv.data.model

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** One game on a followed team's page: an upcoming game, or a result with [result] W, D or L. */
data class SportsTeamGame(
    val id: String,
    val startsAt: Long,
    val homeTeam: String,
    val awayTeam: String,
    val home: Boolean,
    val homeBadge: String?,
    val awayBadge: String?,
    val league: String?,
    val venue: String?,
    val homeScore: Int? = null,
    val awayScore: Int? = null,
    val result: String? = null,
) {
    val opponent: String get() = if (home) awayTeam else homeTeam
    val opponentBadge: String? get() = if (home) awayBadge else homeBadge
}

data class SportsTeamStanding(
    val rank: Int,
    val team: String,
    val badge: String?,
    val played: Int?,
    val won: Int?,
    val drawn: Int?,
    val lost: Int?,
    val difference: Int?,
    val points: Int?,
    val form: String?,
    val highlight: Boolean,
)

/** A followed team's page: its league table, next games and last results. Every part may be empty. */
data class SportsTeamPage(
    val found: Boolean,
    val name: String,
    val badge: String?,
    val sport: String?,
    val country: String?,
    val league: String?,
    val standingsTitle: String?,
    val standings: List<SportsTeamStanding>,
    val next: List<SportsTeamGame>,
    val last: List<SportsTeamGame>,
) {
    val position: SportsTeamStanding? get() = standings.firstOrNull { it.highlight }
    /** Newest result last, so it reads left to right like a form guide. */
    val form: List<String> get() = last.mapNotNull { it.result }.take(5).reversed()
}

private fun JsonObject.text(key: String, max: Int = 120): String? =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }?.take(max)

private fun JsonObject.int(key: String): Int? =
    get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble.toInt() }.getOrNull() }

private fun JsonObject.long(key: String): Long? =
    get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asDouble.toLong() }.getOrNull() }

private fun JsonObject.bool(key: String): Boolean = get(key)?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asBoolean }.getOrNull() } == true

private fun JsonElement?.objects(limit: Int): List<JsonObject> =
    if (this != null && isJsonArray) asJsonArray.take(limit).mapNotNull { it.takeIf { e -> e.isJsonObject }?.asJsonObject } else emptyList()

/** Only TheSportsDB image URLs reach the image loader. */
internal fun sportsBadgeUrl(value: String?): String? {
    val url = value?.takeIf { it.length <= 2048 } ?: return null
    val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return null
    return url.takeIf { uri.scheme == "https" && (uri.host == "www.thesportsdb.com" || uri.host == "r2.thesportsdb.com") &&
        uri.rawPath?.startsWith("/images/media/") == true && uri.rawQuery == null }
}

private val formResults = setOf("W", "D", "L")

fun parseSportsTeamPage(body: String): SportsTeamPage? = runCatching {
    val root = JsonParser.parseString(body).asJsonObject
    if (root.int("version") != 1) return null
    fun games(key: String) = root.get(key).objects(8).mapNotNull { g ->
        SportsTeamGame(
            id = g.text("id") ?: return@mapNotNull null,
            startsAt = g.long("startsAt") ?: return@mapNotNull null,
            homeTeam = g.text("homeTeam") ?: return@mapNotNull null,
            awayTeam = g.text("awayTeam") ?: return@mapNotNull null,
            home = g.bool("home"),
            homeBadge = sportsBadgeUrl(g.text("homeBadge", 2048)),
            awayBadge = sportsBadgeUrl(g.text("awayBadge", 2048)),
            league = g.text("league"),
            venue = g.text("venue", 160),
            homeScore = g.int("homeScore"),
            awayScore = g.int("awayScore"),
            result = g.text("result")?.takeIf { it in formResults },
        )
    }
    SportsTeamPage(
        found = root.bool("found"),
        name = root.text("name") ?: return null,
        badge = sportsBadgeUrl(root.text("badge", 2048)),
        sport = root.text("sport"),
        country = root.text("country"),
        league = root.text("league"),
        standingsTitle = root.text("standingsTitle"),
        standings = root.get("standings").objects(40).mapIndexedNotNull { index, row ->
            SportsTeamStanding(row.int("rank") ?: (index + 1), row.text("team") ?: return@mapIndexedNotNull null,
                sportsBadgeUrl(row.text("badge", 2048)), row.int("played"), row.int("won"), row.int("drawn"), row.int("lost"),
                row.int("difference"), row.int("points"), row.text("form")?.filter { it in "WDL" }?.takeLast(5), row.bool("highlight"))
        },
        next = games("next"),
        last = games("last"),
    )
}.getOrNull()

/** The table rows worth showing on a team page: the whole table when short, else the rows around the team. */
fun List<SportsTeamStanding>.aroundTeam(limit: Int = 7): List<SportsTeamStanding> {
    if (size <= limit) return this
    val at = indexOfFirst { it.highlight }.takeIf { it >= 0 } ?: return take(limit)
    val start = (at - limit / 2).coerceIn(0, size - limit)
    return subList(start, start + limit)
}

/** Badges answer: team name -> URL, or null when the club has none. Names left out are still unknown. */
fun parseSportsBadges(body: String): Map<String, String?>? = runCatching {
    val root = JsonParser.parseString(body).asJsonObject
    if (root.int("version") != 1) return null
    val badges = root.getAsJsonObject("badges") ?: return null
    badges.entrySet().take(64).associate { (name, value) ->
        name.take(60) to (if (value.isJsonPrimitive) sportsBadgeUrl(value.asString) else null)
    }
}.getOrNull()

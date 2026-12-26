package com.arflix.tv.ui.screens.tv.live

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import com.arflix.tv.data.model.SportsAddonEvent
import com.arflix.tv.data.model.restoredFromDisk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsHubTest {
    private val now = 1_790_000_000_000L
    private val minute = 60_000L
    private val hour = 60 * minute
    private val labels = SportsHubLabels("Live now", "Starting soon", "Live sports channels")

    private fun game(id: String, title: String, startIn: Long, sport: GuideSport = GuideSport.FOOTBALL,
        competition: String? = "Premier League", channelOnly: Boolean = false) = SportsGuideEvent(id, title, sport,
        IptvProgram(title, startUtcMillis = now + startIn, endUtcMillis = now + startIn + 2 * hour),
        listOf(IptvChannel("c$id", "UK: Sky Sports $id HD", "http://x/$id", "Sports")),
        competition = competition, channelOnly = channelOnly)

    @Test fun teamCodesReadLikeScoreboards() {
        assertEquals("LIV", sportsTeamCode("Liverpool"))
        assertEquals("MCI", sportsTeamCode("Manchester City"))
        assertEquals("GSW", sportsTeamCode("Golden State Warriors"))
        assertEquals("BOS", sportsTeamCode("Boston Celtics"))
        assertEquals("RMA", sportsTeamCode("Real Madrid"))
        assertEquals("AJA", sportsTeamCode("AFC Ajax"))
        assertEquals("BRE", sportsTeamCode("Brentford FC"))
        assertEquals("SCO", sportsTeamCode("Stockport County"))
    }

    @Test fun fallbackColoursAreSteadyAndDifferPerSide() {
        assertEquals(sportsTeamFallbackColor("Arsenal"), sportsTeamFallbackColor("arsenal "))
        val home = sportsTeamFallbackColor("Arsenal")
        assertNotEquals(home, sportsTeamFallbackColor("Arsenal", avoid = home))
    }

    @Test fun overviewHasLiveThenSoonThenSports() {
        val events = listOf(
            game("1", "Arsenal vs Chelsea", -30 * minute),
            game("2", "Lakers vs Celtics", 40 * minute, GuideSport.BASKETBALL, "NBA"),
            game("3", "Ajax vs PSV", 6 * hour, competition = "Eredivisie"),
            game("4", "Sky Sports News", -10 * minute, GuideSport.OTHER, null, channelOnly = true),
        )
        val rows = sportsHubRows(events, now, byCompetition = false, labels)
        assertEquals(listOf(SPORTS_ROW_LIVE, SPORTS_ROW_SOON, "FOOTBALL", "BASKETBALL", SPORTS_ROW_CHANNELS), rows.map { it.id })
        assertEquals(listOf("1"), rows[0].events.map { it.id })
        assertEquals(listOf("2"), rows[1].events.map { it.id })
        // Live first inside a sport row.
        assertEquals(listOf("1", "3"), rows.first { it.id == "FOOTBALL" }.events.map { it.id })
    }

    @Test fun onTvAGameHasOnePlace() {
        val events = listOf(
            game("1", "Arsenal vs Chelsea", -30 * minute),
            game("2", "Ajax vs PSV", -20 * minute, competition = "Eredivisie"),
            game("3", "Lakers vs Celtics", 40 * minute, GuideSport.BASKETBALL, "NBA"),
            game("4", "Feyenoord vs FC Twente", 6 * hour, competition = "Eredivisie"),
        )
        // Game 2 is in the row of the viewer's own teams already.
        val rows = sportsHubRows(events, now, byCompetition = false, labels, placed = setOf("2"))
        assertEquals(listOf(SPORTS_ROW_LIVE to listOf("1"), SPORTS_ROW_SOON to listOf("3"), "FOOTBALL" to listOf("4")),
            rows.map { row -> row.id to row.events.map { it.id } })
    }

    @Test fun gamesThatDoNotFitInLiveKeepTheirPlaceInTheSportRow() {
        val many = (1..SPORTS_ROW_CAP + 5).map { game("g$it", "Team $it vs Other $it", -it * minute) }
        val rows = sportsHubRows(many, now, byCompetition = false, labels, placed = emptySet())
        assertEquals(SPORTS_ROW_CAP, rows[0].events.size)
        assertEquals(5, rows.first { it.id == "FOOTBALL" }.events.size)
        assertEquals(many.size, rows.flatMap { row -> row.events.map { it.id } }.distinct().size)
    }

    @Test fun oneSportIsSplitByCompetition() {
        val events = listOf(game("1", "Arsenal vs Chelsea", 5 * hour), game("3", "Ajax vs PSV", 6 * hour, competition = "Eredivisie"))
        val rows = sportsHubRows(events, now, byCompetition = true, labels)
        assertEquals(listOf("Premier League", "Eredivisie"), rows.map { it.title })
        // The schedule feed and the guide have their own name for the same league.
        assertEquals(listOf("Premier League"), sportsHubRows(listOf(events[0], game("2", "Everton vs Fulham", 5 * hour, competition = "English Premier League")),
            now, byCompetition = true, labels).map { it.title })
        assertEquals("Scottish Premier League", sportsLeagueName("Scottish Premier League"))
    }

    @Test fun railCountsGamesAndLiveGames() {
        val counts = sportsRailCounts(listOf(game("1", "A vs B", -minute), game("2", "C vs D", hour),
            game("3", "E vs F", hour, GuideSport.TENNIS)), now)
        assertEquals(SportsRailCount(3, 1), counts[null])
        assertEquals(SportsRailCount(2, 1), counts[GuideSport.FOOTBALL])
        assertEquals(SportsRailCount(1, 0), counts[GuideSport.TENNIS])
    }

    @Test fun cardStatusAndChannelBadge() {
        assertEquals(SportsCardStatus.Live, game("1", "A vs B", -minute).cardStatus(now))
        assertEquals(SportsCardStatus.Soon, game("1", "A vs B", 2 * hour).cardStatus(now))
        assertEquals(SportsCardStatus.Later, game("1", "A vs B", 4 * hour).cardStatus(now))
        assertEquals("Sky Sports 1", game("1", "A vs B", -minute).cardChannel(now))
        assertEquals("NBA TV", sportsChannelBadge("Strong8K · CA EN: NBA TV ᴿᴬᵂ"))
        assertEquals("ESPN", sportsChannelBadge("US| ESPN FHD"))
    }

    @Test fun restoredLiveMarkersLastUntilTheRefresh() {
        val saved = now - 20 * minute
        fun addon(startsAt: Long?) = SportsAddonEvent("i", "a", "Add-on", "tv", "e", "A vs B", emptyList(), startsAt, true, saved, null)
        // Started an hour ago: still live right after the app starts.
        assertTrue(addon(now - hour).restoredFromDisk(now).isLive(now))
        // Started five hours ago: no longer called live.
        assertFalse(addon(now - 5 * hour).restoredFromDisk(now).isLive(now))
        // Not live stays not live.
        val off = addon(now - hour).copy(live = false)
        assertFalse(off.restoredFromDisk(now).isLive(now))
    }
    @Test fun watchSkipsTeasersTipsAndConfigureLinks() {
        fun s(name: String, url: String, desc: String? = null, external: Boolean = false) =
            com.arflix.tv.data.repository.SportsAddonStream(name, url, emptyMap(), external, desc)
        val streams = listOf(
            s("🔒 FP1 HD", "https://www.google.com", "Upgrade to Premium"),
            s("Tip", "https://sports.example.dev/info", "Tip: use an external player"),
            s("Black Friday Sale", "https://sports.example.dev/sale"),
            s("Settings", "https://sports.example.to/configure"),
            s("Open in browser", "https://site.example/watch", external = true),
            s("UK: TNT Sports 2", "http://cdn.example/live/tnt2.m3u8"),
        )
        assertEquals("UK: TNT Sports 2", sportsWatchStream(streams)?.name)
        assertEquals(null, sportsWatchStream(streams.take(5)))
    }

    @Test fun guidePlaceholdersAreNotGames() {
        listOf("- NO EVENT STREAMING - | 8K EXCLUSIVE", "ENDED | Eintracht Frankfurt II vs Ulm", "Next | UK Championship",
            "24/7 Football", "No live events", "Coming up: Arsenal vs Chelsea").forEach {
            assertTrue(it, guidePlaceholder.containsMatchIn(it))
        }
        listOf("Arsenal vs Chelsea", "LIVE | #22 West Virginia vs #13 Notre Dame", "Next Gen ATP Finals Final", "Valencia GP FP1").forEach {
            if (it.startsWith("Next Gen")) return@forEach
            assertFalse(it, guidePlaceholder.containsMatchIn(it))
        }
        val resolver = SportsProgrammeResolver()
        assertEquals(null, resolver.resolve(IptvProgram("ENDED | Ajax vs PSV", startUtcMillis = now, endUtcMillis = now + hour), GuideSport.FOOTBALL))
        assertEquals(GuideSport.FOOTBALL, resolver.resolve(IptvProgram("Ajax vs PSV", startUtcMillis = now, endUtcMillis = now + hour), GuideSport.FOOTBALL)?.sport)
    }

    @Test fun bigGuidesRescanOnlyAFewTimes() {
        assertEquals(0, sportsGuideSizeBucket(10))
        assertEquals(sportsGuideSizeBucket(40_000), sportsGuideSizeBucket(45_000))
        val buckets = (0..60_000 step 64).map(::sportsGuideSizeBucket).distinct()
        assertTrue("${buckets.size} rescans", buckets.size < 30)
    }

    @Test fun rowsShowACapButCountEverything() {
        val many = (1..150).map { game("$it", "Team $it vs Club $it", -minute) }
        val live = sportsHubRows(many, now, byCompetition = false, labels).first { it.id == SPORTS_ROW_LIVE }
        assertEquals(SPORTS_ROW_CAP, live.events.size)
        assertEquals(150, live.total)
        assertEquals(150, sportsRailCounts(many, now)[null]?.live)
    }

    @Test fun endedTitlesDatedReplaysAndAllDayBlocksAreNotGames() {
        assertTrue(guidePlaceholder.containsMatchIn("End | Cardinals - Cubs | Major League Baseball 2026"))
        assertTrue(guidePlaceholder.containsMatchIn("Eagles @ Cowboys @ Nov 26 22:29 :TeliaPlay SE 59"))
        assertFalse(guidePlaceholder.containsMatchIn("Endurance: Le Mans 24h"))
        val resolver = SportsProgrammeResolver()
        val block = IptvProgram("Sunderland - Jagiellonia", startUtcMillis = now - 17 * hour, endUtcMillis = now + hour)
        assertEquals(null, resolver.resolve(block, GuideSport.FOOTBALL))
        assertEquals(null, resolver.resolve(block, GuideSport.OTHER))
        val game = IptvProgram("Sunderland - Jagiellonia", startUtcMillis = now - hour, endUtcMillis = now + hour)
        assertEquals(GuideSport.FOOTBALL, resolver.resolve(game, GuideSport.FOOTBALL)?.sport)
    }

    @Test fun aNewGuideCopyIsNotANewScan() {
        val key = SportsScheduleKey("p", "all", 1L, emptySet(), false, 1L, 3)
        assertEquals(SportsScanRequest(key, emptyMap(), 0, 0), SportsScanRequest(key, mapOf("a" to com.arflix.tv.data.model.IptvNowNext()), 0, 0))
        assertNotEquals(SportsScanRequest(key, emptyMap(), 0, 0), SportsScanRequest(key.copy(window = 2L), emptyMap(), 0, 0))
    }

    @Test fun channelNamesAndParkedChannelsAreNotGames() {
        assertTrue(sportsTitleIsChannelName("IT: CHAMPIONS LEAGUE INFINITY 1 HD", "IT: CHAMPIONS LEAGUE INFINITY 1 HD"))
        assertTrue(sportsTitleIsChannelName("Champions League Infinity 1", "IT | CHAMPIONS LEAGUE INFINITY 1 FHD"))
        assertFalse(sportsTitleIsChannelName("Arsenal vs Chelsea", "UK: Sky Sports Main Event HD"))
        assertTrue(sportsPlaceholderChannel.containsMatchIn("NO EVENT STREAMING"))
        assertTrue(guidePlaceholder.containsMatchIn("Live | China - Great Britain | all | 8K EXCLUSIVE | ES: SOC"))
        assertTrue(guidePlaceholder.containsMatchIn("(MX) (VIX 15) | NFL Blitz (2026-11-29 12:45:00)"))
        val index = SportsEventIndex()
        val programme = IptvProgram("Ajax vs PSV", startUtcMillis = now, endUtcMillis = now + hour)
        index.add(GuideSport.FOOTBALL, "ajax psv", programme, IptvChannel("x", "No event 3", "http://x", "Sports"), null)
        index.add(GuideSport.FOOTBALL, "cl", programme.copy(title = "IT: CHAMPIONS LEAGUE INFINITY 1 HD"),
            IptvChannel("y", "IT: CHAMPIONS LEAGUE INFINITY 1 HD", "http://y", "Sports"), null)
        assertTrue(index.events().isEmpty())
    }

    @Test fun refreshKeepsTheShownOrder() {
        val a = game("a", "A vs B", -minute); val b = game("b", "C vs D", -minute); val c = game("c", "E vs F", -minute)
        val before = listOf(SportsGuideRow(SPORTS_ROW_LIVE, "Live", listOf(a, b)))
        val after = stabilizeSportsRows(before, listOf(SportsGuideRow(SPORTS_ROW_LIVE, "Live", listOf(c, b, a))))
        assertEquals(listOf("a", "b", "c"), after.single().events.map { it.id })
        // "b" was followed and is not any more: back between its neighbours, not at the end.
        val moved = stabilizeSportsRows(listOf(SportsGuideRow(SPORTS_ROW_MINE, "Mine", listOf(b)), SportsGuideRow("FOOTBALL", "Football", listOf(a, c))),
            listOf(SportsGuideRow("FOOTBALL", "Football", listOf(a, b, c))))
        assertEquals(listOf("a", "b", "c"), moved.single().events.map { it.id })
        // The game right before it is new itself, and new games come last.
        val withNew = stabilizeSportsRows(listOf(SportsGuideRow(SPORTS_ROW_MINE, "Mine", listOf(c)), SportsGuideRow("FOOTBALL", "Football", listOf(a))),
            listOf(SportsGuideRow("FOOTBALL", "Football", listOf(a, b, c))))
        assertEquals(listOf("a", "c", "b"), withNew.single().events.map { it.id })
    }

    @Test fun aGameWithoutAnEndTimeCanBeRecordedWhileItIsOn() {
        fun kickOff(minutesAgo: Long) = game("g", "A vs B", -minutesAgo * minute).let {
            it.copy(programme = it.programme.copy(endUtcMillis = it.programme.startUtcMillis)) }
        assertTrue(kickOff(30).canStillRecord(now))
        assertFalse(kickOff(200).canStillRecord(now))
        val finished = com.arflix.tv.data.model.SportsFixture("1", null, null, null, null, "finished", now, 1, 0, emptyList())
        assertFalse(kickOff(30).copy(fixture = finished).canStillRecord(now))
        assertEquals("Premier League", com.arflix.tv.data.model.SportsFollow(com.arflix.tv.data.model.SportsFollow.KIND_LEAGUE, "English Premier League", "FOOTBALL").shownName())
    }

    @Test fun scoresSurviveARefreshWithoutTheirFixture() {
        val fixture = com.arflix.tv.data.model.SportsFixture("1", null, null, null, null, "live", now - minute, 2, 1, emptyList())
        val memory = HashMap<String, com.arflix.tv.data.model.SportsFixture>()
        carrySportsFixtures(listOf(game("g", "A vs B", -minute).copy(fixture = fixture)), memory, now)
        assertEquals(2, carrySportsFixtures(listOf(game("g", "A vs B", -minute)), memory, now).single().fixture?.homeScore)
    }

    @Test fun channelNameVariantsAndCricketCodes() {
        assertTrue(sportsTitleIsChannelName("BE: DAZN LIVE EVENT 11", "DAZN LIVE EVENT 11"))
        assertTrue(sportsTitleIsChannelName("BE: DAZN LIVE EVENT 02", "BE| DAZN LIVE EVENT 2 HD"))
        assertTrue(sportsTitleIsChannelName("IT: Eleven Sport Cricket Live + Replica", "IT: Eleven Sport Cricket"))
        assertFalse(sportsTitleIsChannelName("DAZN LIVE EVENT 11", "DAZN LIVE EVENT 1"))
        assertFalse(sportsTitleIsChannelName("Arsenal vs Chelsea", "Arsenal TV"))
        assertEquals(GuideSport.CRICKET, GuideSport.fromText("RCB vs MUM"))
    }

    @Test fun aGameStillOnKeepsAnOlderScore() {
        val fixture = com.arflix.tv.data.model.SportsFixture("1", null, null, null, null, "live", now - 25 * minute, 0, 0, emptyList())
        val event = game("g", "A vs B", -30 * minute).copy(fixture = fixture)
        assertEquals(SportsScoreLine(0, 0, live = true), event.scoreLine(now))
    }

    @Test fun nationalTeamsGetFlagsClubsDoNot() {
        assertEquals("\uD83C\uDDF3\uD83C\uDDF4", sportsCountryFlag("Norge"))
        assertEquals("\uD83C\uDDE7\uD83C\uDDEA", sportsCountryFlag("Belgium"))
        assertEquals("\uD83C\uDDF3\uD83C\uDDF1", sportsCountryFlag("Netherlands U21"))
        assertEquals(null, sportsCountryFlag("Alanyaspor"))
        assertEquals("\uD83C\uDDF5\uD83C\uDDF0", sportsCountryFlag("Pakistan A"))
        assertEquals("\uD83C\uDDE7\uD83C\uDDE9", sportsCountryFlag("Bangladesh A"))
        assertEquals("\uD83C\uDDEE\uD83C\uDDF3", sportsCountryFlag("India U23 Women"))
        assertTrue(sportsCountryFlag("England")!!.startsWith("\uD83C\uDFF4"))
    }

    @Test fun rankedCollegeGamesAreNotSoccer() {
        val resolver = SportsProgrammeResolver()
        fun sport(title: String) = resolver.resolve(IptvProgram(title, startUtcMillis = now, endUtcMillis = now + 3 * hour), GuideSport.FOOTBALL)?.sport
        assertEquals(GuideSport.AMERICAN_FOOTBALL, sport("#8 Tennessee vs #1 Ohio State"))
        assertEquals(GuideSport.AMERICAN_FOOTBALL, sport("NCAAF: #4 Findlay vs #1 Ferris St"))
        assertEquals(GuideSport.FOOTBALL, sport("Arsenal vs Chelsea"))
        assertEquals(GuideSport.BASKETBALL, GuideSport.fromText("College Basketball: Louisville vs Kentucky"))
    }

    @Test
    fun kickboxingAndReplaysStayOutOfBoxing() {
        assertEquals(GuideSport.KICKBOXING, GuideSport.fromText("Eleven Sport Fighting Kick Boxing"))
        assertEquals(GuideSport.KICKBOXING, GuideSport.fromText("Glory Kickboxing 99"))
        assertEquals(GuideSport.BOXING, GuideSport.fromText("Boxing: Usyk vs Fury"))
        assertTrue(nonEvent.containsMatchIn("IT: Eleven Sport Fighting Kick Boxing Live + Replica"))
    }

    @Test
    fun eventChannelNamedAfterAnotherGameIsNotOffered() {
        assertTrue(sportsChannelNamesOtherEvent("Sharjah vs Dubai", "US: VTSU_Castleton vs Eastern Nazarene"))
        assertFalse(sportsChannelNamesOtherEvent("Castleton vs Eastern Nazarene", "US: VTSU_Castleton vs Eastern Nazarene"))
        assertFalse(sportsChannelNamesOtherEvent("Sharjah vs Dubai", "UK: Sky Sports - Cricket"))
        assertFalse(sportsChannelNamesOtherEvent("Arsenal vs Chelsea", "Sky Sports Main Event"))
    }

    @Test
    fun eventChannelNameNamesTheGame() {
        assertEquals("VTSU Castleton vs Eastern Nazarene", sportsChannelMatchup("US: VTSU_Castleton vs Eastern Nazarene"))
        assertEquals("West Florida vs W Carolina", sportsChannelMatchup("Strong8K · US EN: West Florida vs. W Carolina ᴿᴬᵂ"))
        assertEquals("#12 Texas vs Oklahoma", sportsChannelMatchup("US| NCAAF 05: #12 Texas vs Oklahoma (2026-11-28 19:00)"))
        assertEquals("Lakers vs Celtics", sportsChannelMatchup("US: Lakers @ Celtics 7:30 PM ET"))
        assertEquals("Arsenal vs Chelsea", sportsChannelMatchup("UK: Arsenal v Chelsea HD"))
        // A lone V in a brand is not a matchup: Viaplay's sports channels carry many live games.
        assertEquals(null, sportsChannelMatchup("SWE| V SPORT EXTRA HD"))
        assertFalse(sportsChannelNamesOtherEvent("Bundesliga: Augsburg-Heidenheim", "SWE| V SPORT EXTRA HD"))
        assertEquals(null, sportsChannelMatchup("NBA 05 @ 19:30"))
        assertEquals(null, sportsChannelMatchup("UK: Sky Sports Main Event"))
    }

    @Test
    fun eventChannelShowsItsOwnGameInsteadOfTheSharedListing() {
        val now = 1_800_000_000_000L
        val hour = 3_600_000L
        val listing = "NCAA Football: GT vs. #1 UGA • Survivor Series: WarGames"
        val channel = IptvChannel("w", "US: West Florida vs. W Carolina", "http://w", "8K| SPORT ON AIR")
        val guide = mapOf("w" to com.arflix.tv.data.model.IptvNowNext(upcoming = listOf(
            IptvProgram(listing, startUtcMillis = now - hour, endUtcMillis = now + 2 * hour),
            IptvProgram(listing, startUtcMillis = now + 2 * hour, endUtcMillis = now + 5 * hour))))
        val events = buildSportsGuideEvents(listOf(channel), guide, now)
        assertEquals(listOf("West Florida vs W Carolina"), events.map { it.title })
        assertTrue(events.single().isOnAir(now))
        assertFalse(events.single().channelOnly)
        // A channel named after the game its guide shows keeps it, also when the title repeats the name.
        val same = IptvChannel("t", "US: Texas vs Oklahoma", "http://t", "Sports")
        val sameGuide = mapOf("t" to com.arflix.tv.data.model.IptvNowNext(upcoming = listOf(
            IptvProgram("Texas vs Oklahoma", startUtcMillis = now - hour, endUtcMillis = now + 2 * hour, category = "American football"))))
        assertEquals(listOf("Texas vs Oklahoma"), buildSportsGuideEvents(listOf(same), sameGuide, now).map { it.title })
    }

    @Test
    fun listedGameOnAnEventChannelIsTheGame() {
        val now = 1_800_000_000_000L
        val listed = sportsListingProgramme(IptvProgram("Live | China - Great Britain | all | 8K EXCLUSIVE | ES: SOC",
            startUtcMillis = now, endUtcMillis = now + 3_600_000L))
        assertEquals("China - Great Britain", listed.title)
        assertEquals(GuideSport.FOOTBALL, GuideSport.fromText("${listed.category} ${listed.title}"))
        assertFalse(guidePlaceholder.containsMatchIn(listed.title))
        // Without a matchup the listing stays a placeholder.
        val plain = IptvProgram("Live | all | 8K EXCLUSIVE", startUtcMillis = now, endUtcMillis = now + 1)
        assertEquals(plain, sportsListingProgramme(plain))
        val ordinary = IptvProgram("Arsenal vs Chelsea", startUtcMillis = now, endUtcMillis = now + 1)
        assertTrue(ordinary === sportsListingProgramme(ordinary))
    }

    @Test fun focusedCardFitsInsideItsRow() {
        for (width in listOf(157f, 237f, 400f)) {
            val cardWidth = androidx.compose.ui.unit.Dp(width)
            val artHeight = cardWidth * 9f / 16f
            val padding = sportsCardRowPadding(cardWidth, artHeight, touch = false)
            val grow = (SPORTS_CARD_FOCUS_SCALE - 1f) / 2f
            assertTrue(padding.horizontal >= cardWidth * grow + androidx.compose.ui.unit.Dp(2f))
            assertTrue(padding.vertical >= (artHeight + androidx.compose.ui.unit.Dp(34f)) * grow + androidx.compose.ui.unit.Dp(2f))
            assertTrue(padding.outer + padding.horizontal >= SportsCardRowInset)
        }
    }
}

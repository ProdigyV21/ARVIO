package com.arflix.tv.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SportsTeamPageTest {
    private val badge = "https://r2.thesportsdb.com/images/media/team/badge/alpha.png"

    @Test fun parsesTeamPage() {
        val page = parseSportsTeamPage("""
            {"version":1,"found":true,"name":"Alpha","badge":"$badge","league":"Premier League","country":"England",
             "standingsTitle":"Premier League","standings":[
               {"rank":1,"team":"Beta","badge":"https://evil.example/x.png","points":30},
               {"rank":2,"team":"Alpha","badge":"$badge","points":27,"difference":11,"highlight":true}],
             "next":[{"id":"1","startsAt":1764700000000,"homeTeam":"Alpha","awayTeam":"Gamma","home":true,"league":"Cup"}],
             "last":[{"id":"0","startsAt":1764000000000,"homeTeam":"Alpha","awayTeam":"Beta","home":true,"homeScore":1,"awayScore":2,"result":"L"},
                     {"id":"9","startsAt":1763000000000,"homeTeam":"Delta","awayTeam":"Alpha","home":false,"homeScore":0,"awayScore":3,"result":"W"}]}
        """.trimIndent())!!
        assertTrue(page.found)
        assertEquals(badge, page.badge)
        assertNull("only TheSportsDB images", page.standings[0].badge)
        assertEquals(2, page.position?.rank)
        assertEquals("Gamma", page.next[0].opponent)
        assertEquals(listOf("W", "L"), page.form)
        assertEquals("Delta", page.last[1].opponent)
    }

    @Test fun rejectsOtherVersions() {
        assertNull(parseSportsTeamPage("""{"version":2,"name":"x"}"""))
        assertNull(parseSportsTeamPage("not json"))
    }

    @Test fun tableAroundTheTeam() {
        val rows = (1..20).map { SportsTeamStanding(it, "T$it", null, null, null, null, null, null, null, null, it == 15) }
        assertEquals((12..18).toList(), rows.aroundTeam(7).map { it.rank })
        assertEquals((14..20).toList(), rows.map { it.copy(highlight = it.rank == 20) }.aroundTeam(7).map { it.rank })
        assertEquals((1..7).toList(), rows.map { it.copy(highlight = false) }.aroundTeam(7).map { it.rank })
    }

    @Test fun parsesBadges() {
        val badges = parseSportsBadges("""{"version":1,"badges":{"Ajax":"$badge","Nobody":null,"Bad":"http://x/y.png"}}""")!!
        assertEquals(badge, badges["Ajax"])
        assertTrue(badges.containsKey("Nobody") && badges["Nobody"] == null)
        assertNull(badges["Bad"])
    }
}

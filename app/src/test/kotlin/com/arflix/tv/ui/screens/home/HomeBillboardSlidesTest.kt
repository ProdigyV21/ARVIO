package com.arflix.tv.ui.screens.home

import com.arflix.tv.data.model.Category
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.model.SportsEventArtwork
import com.arflix.tv.data.model.SportsFixture
import com.arflix.tv.data.model.SportsFollow
import com.arflix.tv.data.model.SportsReminder
import com.arflix.tv.data.news.NewsArticle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeBillboardSlidesTest {
    private fun title(id: Int) = MediaItem(id, "Title $id", backdrop = "https://img/$id.jpg")
    private val watching = Category("continue_watching", "Continue Watching", listOf(title(1), title(2), title(3)))
    private val watchlist = Category(HOME_WATCHLIST_ROW_ID, "Watchlist", listOf(title(1), title(4)))
    private val popular = listOf(title(10), title(11), title(12), title(13))
    private val now = 1_800_000_000_000L
    private fun game(home: String, away: String, startsAt: Long, league: String? = null, status: String = "scheduled") =
        SportsEventArtwork("$home vs $away", "https://img/bg.jpg", emptyList(), startsAt = startsAt,
            homeTeam = home, awayTeam = away,
            fixture = SportsFixture("${home.hashCode()}", league, null, null, null, status, 0L, 1, 0, emptyList()))
    private val article = NewsArticle(link = "https://news/1", title = "Story", imageUrl = "https://img/n.jpg", providerId = "nos")

    @Test fun `default mix takes one of each kind first and keeps the kind order`() {
        val slides = buildHomeBillboardSlides(HomeBillboardConfig.DEFAULT, listOf(watching, watchlist), popular,
            games = emptyList(), headlines = listOf(article), watchlist = emptyList(), isSpecialItem = { false })
        assertEquals(HOME_BILLBOARD_MAX_SLIDES, slides.size)
        assertEquals(
            listOf(HomeBillboardKind.CONTINUE, HomeBillboardKind.CONTINUE, HomeBillboardKind.NEWS,
                HomeBillboardKind.WATCHLIST, HomeBillboardKind.POPULAR, HomeBillboardKind.POPULAR),
            slides.map { it.kind }
        )
        // Title 1 is in Continue Watching and the watchlist: shown once, as Continue Watching.
        assertEquals(listOf(1, 2, 4, 10, 11), slides.mapNotNull { it.item?.id })
    }

    @Test fun `the slide on screen stays when others load around it`() {
        fun slides(headlines: List<NewsArticle>, categories: List<Category>) = buildHomeBillboardSlides(
            HomeBillboardConfig.DEFAULT, categories, popular, games = emptyList(), headlines = headlines,
            watchlist = emptyList()) { false }
        val first = slides(emptyList(), emptyList())
        val shown = first[billboardSlideIndex(first, null)]
        assertEquals(10, shown.item?.id)
        val later = slides(listOf(article), listOf(watching))
        assertTrue(later.first().key != shown.key)
        assertEquals(shown.key, later[billboardSlideIndex(later, shown.key)].key)
        // Gone (a kids profile, a title that was removed): start at the first one again.
        assertEquals(0, billboardSlideIndex(later, "gone"))
        assertEquals(0, billboardSlideIndex(emptyList(), shown.key))
    }

    @Test fun `switched off kinds are left out and the order follows the setting`() {
        val config = HomeBillboardConfig.DEFAULT.toggled(HomeBillboardKind.CONTINUE).moved(HomeBillboardKind.POPULAR, -5)
        val slides = buildHomeBillboardSlides(config, listOf(watching, watchlist), popular, emptyList(), emptyList(), emptyList()) { false }
        assertEquals(HomeBillboardKind.POPULAR, slides.first().kind)
        assertTrue(slides.none { it.kind == HomeBillboardKind.CONTINUE })
    }

    @Test fun `a short mix fills up with popular titles`() {
        val config = HomeBillboardConfig(HomeBillboardKind.entries, setOf(HomeBillboardKind.WATCHLIST, HomeBillboardKind.POPULAR))
        val slides = buildHomeBillboardSlides(config, emptyList(), popular, emptyList(), emptyList(), emptyList()) { false }
        assertEquals(4, slides.size)
    }

    @Test fun `watchlist slides come from the library even without a watchlist row on Home`() {
        val config = HomeBillboardConfig(HomeBillboardKind.entries, setOf(HomeBillboardKind.WATCHLIST))
        val slides = buildHomeBillboardSlides(config, emptyList(), emptyList(), games = emptyList(), headlines = emptyList(), watchlist = listOf(title(7))) { false }
        assertEquals(listOf(7), slides.mapNotNull { it.item?.id })
    }

    @Test fun `config survives a round trip and appends unknown kinds`() {
        val config = HomeBillboardConfig.DEFAULT.toggled(HomeBillboardKind.NEWS).moved(HomeBillboardKind.TEAM, 1)
        assertEquals(config, HomeBillboardConfig.decode(config.encode()))
        val partial = HomeBillboardConfig.decode("-news,popular,bogus")
        assertEquals(HomeBillboardKind.NEWS, partial.order.first())
        assertTrue(HomeBillboardKind.NEWS !in partial.enabled)
        assertEquals(HomeBillboardKind.entries.toSet(), partial.order.toSet())
    }

    @Test fun `followed games are live or within a day, live first, with a reminder's channels`() {
        val follows = listOf(SportsFollow(SportsFollow.KIND_TEAM, "Ajax"), SportsFollow(SportsFollow.KIND_LEAGUE, "Premier League"))
        val events = listOf(
            game("Ajax", "PSV", now + 3_600_000L),
            game("Arsenal", "Chelsea", now - 1_800_000L, league = "English Premier League", status = "live"),
            game("Ajax", "Feyenoord", now + 3 * 86_400_000L),
            game("Ajax", "AZ", now - 7_200_000L, status = "finished"),
            game("Real Madrid", "Barcelona", now),
        )
        val reminders = listOf(SportsReminder("sportsdb:1", "Ajax vs PSV", now + 3_600_000L, listOf("ch1"), auto = true))
        val games = followedBillboardGames(events, follows, reminders, now)
        assertEquals(listOf("Arsenal", "Ajax"), games.map { it.event.homeTeam })
        assertTrue(games.first().isLive(now))
        assertEquals(listOf("ch1"), games[1].channelIds)
        assertEquals("sportsdb:1", games[1].eventId)
    }
}

package com.arflix.tv.ui.screens.details

import com.arflix.tv.data.model.Review
import com.arflix.tv.data.model.ReviewPage
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailsReviewsTest {
    private val review = Review("1", "Mara", content = "Good [spoiler]he dies[/spoiler] film", language = "en")

    @Test fun hiddenPartsShowOnlyWhenAskedFor() {
        assertEquals("Good \u00A0spoiler\u00A0 film", reviewText(review.content, false, "spoiler").text)
        assertEquals("Good he dies film", reviewText(review.content, true, "spoiler").text)
        assertTrue(hasHiddenParts(review))
        assertFalse(hasHiddenParts(review.copy(content = "Good film")))
    }

    @Test fun datesAreShortAndInTheAppsLanguage() {
        assertEquals("Jul 2026", reviewDate("2026-07-14T10:00:00.000Z", Locale.US))
        assertEquals("Dec 2014", reviewDate("2014-12-30", Locale.US))
        assertEquals("", reviewDate("", Locale.US))
    }

    @Test fun numbersKeepTheirPercentSignAndDigitsInArabic() {
        assertEquals("96%", reviewPercent(96, Locale.US))
        assertEquals("96%", reviewPercent(96, Locale.forLanguageTag("ar")))
        assertTrue(reviewCount(43527, Locale.forLanguageTag("ar")).all { it in '0'..'9' || it == ',' })
    }

    @Test fun longPointsGetTwoLinesInsteadOfAThirdPoint() {
        val short = listOf("Acting", "Music", "Pace")
        assertEquals(short, pointsForTv(short))
        assertEquals(2, pointsForTv(short.dropLast(1) + "Visually and technically stunning masterpiece").size)
    }

    @Test fun translationOfAnEpisodeLeavesTheSeriesPageAlone() {
        val title = ReviewPage(listOf(review), canTranslate = true)
        val episode = ReviewEpisode(1, 9, 1, 9)
        val shown = ReviewsState(page = title, titlePage = title, episode = episode, isTranslating = true)
        val translated = ReviewPage(listOf(review.copy(translation = "Goed")), canTranslate = true)

        val after = shown.withTranslation(translated)
        assertEquals("Goed", after.page.reviews.single().translation)
        assertFalse(after.page.canTranslate)
        assertFalse(after.isTranslating)
        assertEquals(title, after.titlePage)

        // Nothing came back: the original stays and isn't asked for again.
        val failed = shown.copy(episode = null).withTranslation(null)
        assertEquals(listOf(review), failed.titlePage.reviews)
        assertFalse(failed.titlePage.canTranslate)
    }

    @Test fun choiceOfEpisodeNeedsReviewsOfTheSeries() {
        val episodes = listOf(ReviewEpisode(1, 1, 1, 1))
        assertEquals(0, DetailsReviews(episodes = episodes).scopeCount)
        val page = ReviewPage(listOf(review))
        assertEquals(2, DetailsReviews(ReviewsState(page, page), episodes).scopeCount)
        assertEquals(0, DetailsReviews(ReviewsState(page, page)).scopeCount)
    }
}

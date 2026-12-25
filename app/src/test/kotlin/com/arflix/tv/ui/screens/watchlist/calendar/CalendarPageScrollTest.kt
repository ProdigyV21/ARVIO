package com.arflix.tv.ui.screens.watchlist.calendar

import org.junit.Assert.assertEquals
import org.junit.Test

/** Sizes of a five-week month on a 960 x 540 dp TV: 412 dp of screen for a 475 dp page. */
class CalendarPageScrollTest {
    private val screen = 412f

    @Test fun openingOnADayInTheLastWeeksKeepsTheMonthNameInView() {
        assertEquals(0f, calendarPageScrollDistance(offset = 204f, size = 52f, containerSize = screen, scrolled = 0), 0f)
    }

    @Test fun theReleasesOfTheDayScrollOnlyAsFarAsNeeded() {
        assertEquals(51f, calendarPageScrollDistance(offset = 337f, size = 126f, containerSize = screen, scrolled = 0), 0f)
        assertEquals(0f, calendarPageScrollDistance(offset = 286f, size = 126f, containerSize = screen, scrolled = 51), 0f)
    }

    @Test fun goingBackUpToADayShowsThePageFromTheTop() {
        assertEquals(-51f, calendarPageScrollDistance(offset = 205f, size = 52f, containerSize = screen, scrolled = 51), 0f)
    }

    @Test fun aRowThatNeverFitsFromTheTopIsStillReachable() {
        // Focus moves up to something above the screen that lies below the first screenful.
        assertEquals(-40f, calendarPageScrollDistance(offset = -40f, size = 52f, containerSize = 200f, scrolled = 300), 0f)
    }
}

package com.arflix.tv.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchTitleTest {
    @Test fun splitsATrailingYear() {
        val expected = TitleYearQuery("The Matrix", "1999")
        listOf("The Matrix 1999", "The Matrix (1999)", " The Matrix, 1999 ", "The Matrix [1999]").forEach {
            assertEquals(it, expected, splitTitleYear(it))
        }
        assertEquals(TitleYearQuery("מטריקס", "1999"), splitTitleYear("מטריקס 1999"))
        assertEquals(TitleYearQuery("1917", "2019"), splitTitleYear("1917 2019"))
    }

    @Test fun aNumberThatIsTheWholeTitleIsLeftAlone() {
        listOf("2012", "1917", "Fixture 3000", "Fixture 19990", "Fixture2019", "1999 Fixture", "").forEach {
            assertNull(it, splitTitleYear(it))
        }
    }
}

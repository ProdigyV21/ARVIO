package com.arflix.tv.data.news

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewsTitleMatcherTest {
    private fun t(name: String, vararg other: String, id: Int = name.hashCode()) = NewsTitle(id, false, name, NewsTitleSource.POPULAR, other.toList())
    private val titles = listOf(t("Wicked"), t("Wicked: For Good"), t("Stranger Things"), t("Home"), t("It"), t("Harry Potter and the Philosopher's Stone"),
        t("Harry Potter"), t("De Slimste Mens", "The Smartest Person"), t("One Battle After Another"), t("Alien"))

    private fun find(headline: String, summary: String = "") = NewsTitleMatcher.find(headline, summary, titles)?.name

    @Test fun aNameOfSeveralWordsIsRecognisedInTheHeadline() {
        assertEquals("Stranger Things", find("Final Stranger Things episode crashes Netflix"))
        assertEquals("Harry Potter", find("First look at the new Harry Potter series"))
        assertEquals("One Battle After Another", find("Awards race opens", "Paul Thomas Anderson's One Battle After Another leads the field"))
        assertEquals("De Slimste Mens", find("Finale van 'The Smartest Person' trekt miljoenen"))
    }

    @Test fun aSingleWordNeedsQuotesOrAReview() {
        assertNull(find("Wicked weather hits the coast"))
        assertNull(find("It was a good year for Home cinema"))
        assertEquals("Wicked", find("\u2018Wicked\u2019 wins the weekend"))
        assertEquals("Home", find("Home review \u2013 a quiet drama"))
        assertEquals("Wicked: For Good", find("Zangeres over \u201eWicked: For Good\u201d: 'Zwaar'"))
        // Part of a word or in lower case is not a title.
        assertNull(find("Aliens spotted, says man"))
        assertNull(find("stranger things have happened"))
    }

    @Test fun aHeadlineCanNameATitleItself() {
        assertEquals("Hamnet", NewsTitleMatcher.namedTitle("Hamnet review \u2013 Jessie Buckley is astonishing"))
        assertEquals("The Secret Agent", NewsTitleMatcher.namedTitle("Brazil picks \u2018The Secret Agent\u2019 for the Oscars"))
        assertNull(NewsTitleMatcher.namedTitle("Minister: 'We moeten dit nu echt gaan oplossen'"))
        assertNull(NewsTitleMatcher.namedTitle("Minister announces review of policy"))
        assertNull(NewsTitleMatcher.namedTitle("The government\u2019s plan and the opposition\u2019s answer"))
    }
}

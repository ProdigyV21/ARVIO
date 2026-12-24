package com.arflix.tv.ui.screens.home

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCardMenuPlaceTest {
    private fun place(card: Rect?, height: Int = 800) =
        placeCardMenu(card, width = 648, height = height, screenWidth = 1920, screenHeight = 1080, gap = 36, margin = 40)

    @Test fun opensToTheRightOfTheCardLevelWithItsMiddle() {
        val place = place(Rect(80f, 400f, 920f, 872f), height = 600)
        assertEquals(956, place.x)
        assertEquals(336, place.y)
        assertTrue(place.cardOnLeft)
    }

    @Test fun opensToTheLeftWhenTheCardIsAtTheRightEdge() {
        val place = place(Rect(1500f, 400f, 1880f, 900f))
        assertEquals(1500 - 36 - 648, place.x)
        assertFalse(place.cardOnLeft)
    }

    @Test fun staysOnScreenBesideACardNearTheBottom() {
        assertEquals(1080 - 40 - 800, place(Rect(80f, 900f, 420f, 1300f)).y)
        assertEquals(40, place(Rect(80f, 0f, 420f, 200f)).y)
        assertEquals(40, place(Rect(80f, 0f, 420f, 200f), height = 1300).y)
    }

    @Test fun withoutACardOrRoomItSitsInTheMiddle() {
        assertEquals(CardMenuPlace((1920 - 648) / 2, 140, true), place(null))
        assertEquals((1920 - 648) / 2, place(Rect(300f, 100f, 1700f, 900f)).x)
    }
}

package com.arflix.tv.ui.screens.watchlist

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryGridSnapTest {
    @Test
    fun mostlyVisibleRowStays() {
        assertEquals(4, libraryGridSnapTarget(rowStart = 4, columns = 4, offset = 40, rowHeight = 200, total = 20))
    }

    @Test
    fun mostlyHiddenRowGivesWayToTheNext() {
        assertEquals(8, libraryGridSnapTarget(rowStart = 4, columns = 4, offset = 150, rowHeight = 200, total = 20))
    }

    @Test
    fun neverPastTheLastItem() {
        assertEquals(6, libraryGridSnapTarget(rowStart = 4, columns = 4, offset = 150, rowHeight = 200, total = 7))
    }
}

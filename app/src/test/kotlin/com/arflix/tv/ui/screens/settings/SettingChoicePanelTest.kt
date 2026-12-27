package com.arflix.tv.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingChoicePanelTest {
    private fun setting(id: Int, selected: String, vararg values: String) =
        ChoiceSetting(id, "setting $id", "", values.map { ChoiceOption(it, it) }, selected)

    private val size = setting(1, "Large", "Small", "Medium", "Large")
    private val color = setting(2, "White", "White", "Yellow")

    @Test fun oneSettingShowsOnlyItsValuesAndStartsOnTheOneThatIsSet() {
        val rows = choiceRows(listOf(size), openId = 1)
        assertEquals(3, rows.size)
        assertTrue(rows.all { it is ChoiceRow.Value })
        assertEquals(2, startRow(rows))
    }

    @Test fun aStoredValueInOtherCapitalsIsStillTheOneThatIsSet() {
        assertEquals(2, startRow(choiceRows(listOf(size.copy(selected = "large")), 1)))
    }

    @Test fun anUnknownValueStartsOnTheFirst() {
        assertEquals(0, startRow(choiceRows(listOf(size.copy(selected = "Huge")), 1)))
    }

    @Test fun ofSeveralSettingsOneIsOpen() {
        val rows = choiceRows(listOf(size, color), openId = 2)
        // Size (closed), Color (open), White, Yellow
        assertEquals(4, rows.size)
        assertEquals(2, startRow(rows))
    }

    @Test fun theRemoteSkipsTheNameOfTheOpenSetting() {
        val rows = choiceRows(listOf(size, color), openId = 2)
        assertEquals(0, nextChoiceRow(rows, from = 2, down = false))
        assertEquals(2, nextChoiceRow(rows, from = 0, down = true))
        assertEquals(3, nextChoiceRow(rows, from = 3, down = true))
        val first = choiceRows(listOf(size, color), openId = 1)
        // Above the first value is only the heading, so the focus stays.
        assertEquals(1, nextChoiceRow(first, from = 1, down = false))
        assertEquals(4, nextChoiceRow(first, from = 3, down = true))
    }

    @Test fun aPartOfTheSubtitleLookOpensAllOfIt() {
        for (part in SUBTITLE_LOOK_SETTINGS) assertEquals(SUBTITLE_LOOK_SETTINGS, choiceGroup(part))
        assertEquals(listOf(7), choiceGroup(7))
    }
}

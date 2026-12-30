package com.arflix.tv.ui.screens.player.dubbing.local

import org.junit.Assert.assertEquals
import org.junit.Test

class HebrewSpeakerTest {
    private fun check(expected: Boolean?, vararg texts: String) = texts.forEach { assertEquals(it, expected, HebrewSpeaker.isMan(it)) }

    @Test
    fun `a woman says it of herself`() = check(
        false,
        "אני חושבת שכן.", "ואני לא מתכוונת לוותר", "אני ממש לא מרגישה טוב", "אמרתי לך שאני צריכה עזרה", "אני כל כך שמחה!", "אני... לא בטוחה",
    )

    @Test
    fun `a man says it of himself`() = check(
        true,
        "אני חושב שכן.", "אני בכלל לא מאמין שזה קורה", "אני אוהב את זה.\nאני רוצה עוד", "כשאני עייף", "אני צריך ללכת", "אני מעדיף קפה",
    )

    @Test
    fun `most words do not tell`() = check(
        null,
        "אני רוצה עוד", "אני אלך מחר", "אני באמת", "אני מעיר קטנה", "אני מעין שליח", "היא חושבת שאתה צודק", "את צריכה לבוא", "אני", "", "אני מקווה", "אני רואה",
        // Two people in one line.
        "אני חושב כך. ואני חושבת אחרת.",
    )
}

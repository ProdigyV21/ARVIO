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

    private fun checkTo(expected: Boolean?, vararg texts: String) = texts.forEach { assertEquals(it, expected, HebrewSpeaker.isToMan(it)) }

    @Test
    fun `it is said to a woman`() = checkTo(
        false,
        "לא, תני לי להסביר לך.", "את יודעת מה?", "חשבתי שאת צריכה עזרה", "את לא נראית טוב", "את בסדר?", "בואי הנה", "תגידי, מה שלומך?",
    )

    @Test
    fun `it is said to a man`() = checkTo(true, "אתה בסדר?", "ידעתי שאתה כאן.", "תן לי את זה.", "בוא הנה", "קח את הספר", "תגיד, מה שלומך?")

    @Test
    fun `most words do not tell to whom`() = checkTo(
        null,
        "מה איתך?", "אני אוהב אותך", "ראיתי את הבית", "הבאת את זה?", "אני מכיר את הילדה", "את", "", "היא יודעת",
        // Two people in one line.
        "אתה בא? ואת יודעת?",
    )
}

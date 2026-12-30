package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Test

class HebrewYouTest {
    private fun toHer(text: String) = HebrewYou.said(text, DubListener.WOMAN)
    private fun toHim(text: String) = HebrewYou.said(text, DubListener.MAN)

    @Test
    fun `you is said differently to him and to her`() {
        assertEquals("מה אית\u05B8ך\u05B0?", toHer("מה איתך?"))
        assertEquals("מה אית\u05B0ך\u05B8?", toHim("מה איתך?"))
        assertEquals("בשביל\u05B5ך\u05B0, לא בשבילי", toHer("בשבילך, לא בשבילי"))
        assertEquals("בשביל\u05B0ך\u05B8, לא בשבילי", toHim("בשבילך, לא בשבילי"))
        assertEquals("אני בא אל\u05B7י\u05B4ך\u05B0.", toHer("אני בא אליך."))
        assertEquals("אני בא אל\u05B6יך\u05B8.", toHim("אני בא אליך."))
        assertEquals("מה עשית\u05B0?", toHer("מה עשית?"))
        assertEquals("מה עשית\u05B8?", toHim("מה עשית?"))
    }

    @Test
    fun `small words in front of it change nothing`() {
        assertEquals("כשראית\u05B0 את זה ושל\u05B8ך\u05B0", toHer("כשראית את זה ושלך"))
        assertEquals("ואות\u05B0ך\u05B8", toHim("ואותך"))
    }

    @Test
    fun `go is not to you`() {
        assertEquals("לך הביתה, יש לך אורחים", toHim("לך הביתה, יש לך אורחים"))
        assertEquals("יש ל\u05B8ך\u05B0 אורחים", toHer("יש לך אורחים"))
    }

    @Test
    fun `other words are left alone`() {
        val text = "הדרך של המלך ארוכה, צריך ללכת בשבת אל הבית. באמת? אהבת חיי, אלייך"
        assertEquals(text, toHer(text))
        assertEquals(text, toHim(text))
        assertEquals("אִתָּךְ", toHer("אִתָּךְ"))
    }
}

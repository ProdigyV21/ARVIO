package com.arflix.tv.ui.screens.player.dubbing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DubCastTest {
    private fun line(speaker: String, voice: DubVoice) = DubLine(0, 1_000_000, speaker, voice, "", "text")

    @Test
    fun `everybody has a voice of their own that fits them`() {
        val cast = DubCast(GeminiDubStudio.ACTORS)
        val men = (1..8).map { cast.actorFor(line("man $it", DubVoice.MAN)) }
        assertEquals(8, men.toSet().size)
        val women = (1..8).map { cast.actorFor(line("woman $it", DubVoice.WOMAN)) }
        val children = listOf(cast.actorFor(line("Tom", DubVoice.BOY)), cast.actorFor(line("Eve", DubVoice.GIRL)))
        assertEquals(18, (men + women + children).toSet().size)
        assertEquals(men, (1..8).map { cast.actorFor(line("Man $it", DubVoice.MAN)) })
    }

    @Test
    fun `the same name gets the same voice when the film goes on another day`() {
        val today = DubCast(GeminiDubStudio.ACTORS).actorFor(line("Walter", DubVoice.MAN))
        val other = DubCast(GeminiDubStudio.ACTORS)
        other.actorFor(line("Skyler", DubVoice.WOMAN))
        assertEquals(today, other.actorFor(line("walter", DubVoice.MAN)))
    }

    @Test
    fun `with more people than voices the one not heard for longest is given away`() {
        val cast = DubCast(GeminiDubStudio.ACTORS)
        val first = (1..8).map { cast.actorFor(line("man $it", DubVoice.MAN)) }
        cast.actorFor(line("man 1", DubVoice.MAN))
        assertEquals(first[1], cast.actorFor(line("man 9", DubVoice.MAN)))
        assertEquals("man 9", cast.latest(3).first().name)
        assertTrue(cast.latest(3).size == 3)
    }

    @Test
    fun `no voice is used for two kinds of people`() {
        val all = GeminiDubStudio.ACTORS.values.flatten()
        assertEquals(all.size, all.toSet().size)
    }
}

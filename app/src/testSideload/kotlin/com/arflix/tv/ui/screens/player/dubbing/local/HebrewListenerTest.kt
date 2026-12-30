package com.arflix.tv.ui.screens.player.dubbing.local

import com.arflix.tv.ui.screens.player.dubbing.DubLine
import com.arflix.tv.ui.screens.player.dubbing.DubListener
import com.arflix.tv.ui.screens.player.dubbing.DubListener.MAN
import com.arflix.tv.ui.screens.player.dubbing.DubListener.WOMAN
import com.arflix.tv.ui.screens.player.dubbing.DubVoice
import org.junit.Assert.assertEquals
import org.junit.Test

class HebrewListenerTest {
    private fun line(from: Double, until: Double, who: String, voice: DubVoice, text: String = "מה איתך?") =
        DubLine((from * 1e6).toLong(), (until * 1e6).toLong(), who, voice, "", text)

    private fun check(expected: List<DubListener?>, vararg lines: DubLine, before: List<DubLine> = emptyList()) =
        assertEquals(expected, HebrewListener.found(lines.toList(), before).map { it.listener })

    @Test
    fun `a man and a woman talk to each other`() =
        check(listOf(WOMAN, MAN), line(0.0, 1.0, "1", DubVoice.MAN), line(1.5, 2.5, "2", DubVoice.WOMAN))

    @Test
    fun `two men talk to each other, and so do two women`() {
        check(listOf(MAN, MAN), line(0.0, 1.0, "1", DubVoice.MAN), line(1.5, 2.5, "2", DubVoice.MAN))
        check(listOf(WOMAN, WOMAN), line(0.0, 1.0, "1", DubVoice.WOMAN), line(1.5, 2.5, "2", DubVoice.WOMAN))
    }

    @Test
    fun `children are spoken to as he and she`() {
        check(listOf(MAN, WOMAN), line(0.0, 1.0, "1", DubVoice.WOMAN), line(1.5, 2.5, "2", DubVoice.BOY))
        check(listOf(WOMAN, MAN), line(0.0, 1.0, "1", DubVoice.MAN), line(1.5, 2.5, "2", DubVoice.GIRL))
    }

    @Test
    fun `of several people the nearest one is meant`() = check(
        listOf(MAN, WOMAN, MAN),
        line(0.0, 1.0, "1", DubVoice.WOMAN), line(1.2, 2.0, "2", DubVoice.MAN), line(5.0, 6.0, "3", DubVoice.MAN),
    )

    @Test
    fun `the words say it before the voices do`() = check(
        listOf(WOMAN, MAN),
        line(0.0, 1.0, "1", DubVoice.MAN, "תגידי, מה שלומך?"), line(1.5, 2.5, "2", DubVoice.MAN),
    )

    @Test
    fun `what somebody says next tells who they talk to`() = check(
        listOf(WOMAN, WOMAN, MAN),
        line(0.0, 1.0, "1", DubVoice.MAN), line(1.2, 2.0, "1", DubVoice.MAN, "את יודעת."), line(6.0, 7.0, "2", DubVoice.MAN),
    )

    @Test
    fun `the scene before counts too`() =
        check(listOf(WOMAN), line(10.0, 11.0, "1", DubVoice.MAN), before = listOf(line(8.0, 9.5, "2", DubVoice.WOMAN)))

    @Test
    fun `nobody near means it is not known`() {
        check(listOf(null), line(0.0, 1.0, "1", DubVoice.MAN))
        check(listOf(null, null), line(0.0, 1.0, "1", DubVoice.MAN), line(11.5, 12.5, "2", DubVoice.WOMAN))
    }
}

package com.arflix.tv.data.assistant

import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvProgram
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class AssistantGuideTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
    private val now = at("2026-12-27T18:00")
    private val hour = 3_600_000L

    private fun channel(id: String) = IptvChannel(id, "Channel $id", "", "News")
    private fun program(title: String, start: Long, hours: Double) = IptvProgram(title, startUtcMillis = start, endUtcMillis = start + (hours * hour).toLong())

    @Test
    fun theAskedStretchIsReadInLocalTime() {
        assertEquals(AssistantGuideWindow(at("2026-12-27T20:00"), at("2026-12-28T00:30")), assistantGuideWindow("2026-12-27T20:00", "2026-12-28T00:30", now, zone))
        assertEquals("2026-12-27T18:00", assistantLocalTime(now, zone))
    }

    @Test
    fun aStrangeStretchStaysBetweenNowAndAWeek() {
        assertEquals(AssistantGuideWindow(now, now + 4 * hour), assistantGuideWindow("", "", now, zone))
        assertEquals(AssistantGuideWindow(now, now + 4 * hour), assistantGuideWindow("2020-01-01T00:00", "2020-01-02T00:00", now, zone))
        val far = assistantGuideWindow("2027-06-01T20:00", "2028-01-01T00:00", now, zone)
        assertEquals(now + 7 * 24 * hour, far.endMs)
        assertEquals(far.endMs - hour, far.startMs)
    }

    @Test
    fun copiesOfAChannelAreOneProgramme() {
        val rows = listOf(
            channel("b") to program("Late film", now + 2 * hour, 2.0),
            channel("a") to program("News", now, 0.5),
            channel("a-hd") to program("news ", now, 0.5),
        )
        val programmes = assistantProgrammes(rows, 10)
        assertEquals(listOf("e1", "e2"), programmes.map { it.ref })
        assertEquals(listOf("a", "a-hd"), programmes.first().channelIds)
        assertEquals("Channel b", programmes.last().channelName)
    }

    @Test
    fun withTooManyProgrammesEveryChannelKeepsItsLongest() {
        val rows = (0..5).map { channel("a") to program("Bulletin $it", now + it * hour, 0.1 + it * 0.1) } +
            (channel("b") to program("Quiz", now, 0.2))
        assertEquals(listOf("Quiz", "Bulletin 5"), assistantProgrammes(rows, 2).map { it.program.title })
    }

    @Test
    fun wordsBecomePatternsWithoutWildcardsOfTheirOwn() {
        assertEquals(listOf("%ajax%psv%", "%caf_%"), assistantGuidePatterns(listOf("Ajax - PSV", "Café", "%", "ajax psv")))
    }
}

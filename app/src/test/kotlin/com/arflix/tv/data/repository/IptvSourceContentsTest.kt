package com.arflix.tv.data.repository

import com.google.gson.JsonParser
import java.io.IOException
import java.io.StringReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IptvSourceContentsTest {
    private val now = 1_800_000_000_000L
    private fun failed(result: IptvSourceTestResult) = XtreamLoginAnswer.Failed(result)

    @Test
    fun `the login answer tells what is wrong`() {
        val refused = failed(IptvSourceTestResult.LoginRefused)
        assertEquals(refused, readXtreamLogin(200, """{"user_info":{"auth":0}}""", now))
        assertEquals(refused, readXtreamLogin(401, "", now))
        assertEquals(refused, readXtreamLogin(403, "<html>", now))
        assertEquals(failed(IptvSourceTestResult.Paused), readXtreamLogin(429, "", now))
        assertEquals(
            failed(IptvSourceTestResult.Ended(1_700_000_000_000L)),
            readXtreamLogin(200, """{"user_info":{"auth":1,"status":"Expired","exp_date":"1700000000"}}""", now),
        )
        // Switched off by the provider before its end date.
        assertEquals(
            failed(IptvSourceTestResult.Ended(null)),
            readXtreamLogin(200, """{"user_info":{"auth":1,"status":"Banned","exp_date":"1900000000"}}""", now),
        )
        assertEquals(XtreamLoginAnswer.Unknown, readXtreamLogin(200, "<html>", now))
        assertEquals(XtreamLoginAnswer.Unknown, readXtreamLogin(500, "", now))
        val accepted = readXtreamLogin(200, """{"user_info":{"auth":1,"status":"Active","exp_date":"1900000000","max_connections":"2"}}""", now)
        assertEquals(2, (accepted as XtreamLoginAnswer.Accepted).info.maxConnections)
    }

    @Test
    fun `a failed download tells what is wrong with the address`() {
        fun status(code: Int) = sourceTestFailure(IllegalStateException(IptvPlaylistStatusException(code, "")))
        assertEquals(IptvSourceTestResult.LoginRefused, status(403))
        assertEquals(IptvSourceTestResult.NotAList, status(404))
        assertEquals(IptvSourceTestResult.Unreachable, status(502))
        assertEquals(IptvSourceTestResult.NotAList, sourceTestFailure(IptvNotAPlaylistException("")))
        assertEquals(IptvSourceTestResult.Unreachable, sourceTestFailure(IOException()))
        assertEquals(IptvSourceTestResult.NoChannels, sourceTestFailure(IllegalStateException()))
    }

    @Test
    fun `catalog entries are counted in both shapes`() {
        assertEquals(2, countJsonEntries(StringReader("""[{"a":[1,2]},{"b":{}}]""")))
        assertEquals(2, countJsonEntries(StringReader("""{"0":{"a":1},"1":{"a":2}}""")))
        assertEquals(0, countJsonEntries(StringReader("""{"error":"no"}""")))
        assertEquals(0, countJsonEntries(StringReader("[]")))
    }

    @Test
    fun `the guide length is the last end time`() {
        fun guide(vararg endMs: Long) = JsonParser.parseString(
            """{"epg_listings":[${endMs.joinToString { """{"stop_timestamp":"${it / 1000}"}""" }}]}"""
        ).asJsonObject
        val day = 86_400_000L
        assertEquals(7, guideDaysAhead(guide(now + day, now + 7 * day - 3_600_000), now))
        assertEquals(1, guideDaysAhead(guide(now + 3_600_000), now))
        assertNull(guideDaysAhead(guide(now - day), now))
        assertNull(guideDaysAhead(null, now))
        assertTrue(guideDaysAhead(guide(), now) == null)
    }
}

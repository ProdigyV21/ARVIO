package com.arflix.tv.data.repository

import android.content.Context
import com.arflix.tv.data.model.IptvChannel
import com.arflix.tv.data.model.IptvNowNext
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class IptvXmlCancellationTest {
    private fun repository() = IptvRepository(
        mockk<Context>(relaxed = true), mockk<OkHttpClient>(relaxed = true),
        mockk<ProfileManager>(relaxed = true), mockk<CloudSyncInvalidationBus>(relaxed = true),
    )

    private fun xml(count: Int): String {
        val now = OffsetDateTime.now(ZoneOffset.UTC)
        val format = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
        val start = now.minusMinutes(5).format(format)
        val end = now.plusHours(1).format(format)
        return buildString {
            append("<tv><channel id=\"wanted\"><display-name>Wanted</display-name></channel>")
            repeat(count) {
                append("<programme channel=\"wanted\" start=\"$start\" stop=\"$end\"><title>Programme $it</title></programme>")
            }
            append("</tv>")
        }
    }

    private fun parse(xml: String, checkActive: () -> Unit): Map<String, IptvNowNext> {
        val channels = listOf(IptvChannel("source:1", "Wanted", "https://example.test/live", group = "News", epgId = "wanted"))
        return repository().parseXmlTvNowNextWithSax(xml.byteInputStream(), channels, checkActive)
    }

    @Test fun saxFallbackStillParsesMatchingProgramme() {
        val result = parse(xml(1)) {}
        assertEquals("Programme 0", result["source:1"]?.now?.title)
    }

    @Test fun saxFallbackStopsWhenViewportRequestIsCancelled() {
        var checks = 0
        try {
            parse(xml(10_000)) { if (++checks == 2) throw CancellationException("obsolete viewport") }
            fail("Cancelled XMLTV work must not run to the end")
        } catch (_: CancellationException) {
            assertEquals(2, checks)
        }
    }
}

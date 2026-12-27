package com.arflix.tv.data.repository

import android.app.Application
import com.arflix.tv.data.model.IptvChannel
import io.mockk.mockk
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Playlists and guides as providers really write them, mistakes included. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class IptvListFormatsTest {
    private val repository = IptvRepository(
        RuntimeEnvironment.getApplication(), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
    )

    private fun channels(text: String) = repository.parseM3u(text.byteInputStream(), {})

    @Test fun commaInsideAQuotedGroupIsNotTheStartOfTheName() {
        val channel = channels("#EXTM3U\n#EXTINF:-1 tvg-id=\"a\" group-title=\"News, Sports\",Channel A, live\nhttp://s.example/a.ts\n").single()
        assertEquals("Channel A, live", channel.name)
        assertEquals("News, Sports", channel.group)
    }

    @Test fun byteOrderMarkKeepsTheGuideAddress() {
        val list = channels("\uFEFF#EXTM3U url-tvg=\"http://g.example/epg.xml\"\n#EXTINF:-1,A\nhttp://s.example/a.ts\n")
        assertEquals(listOf("A"), list.map { it.name })
        assertTrue("http://g.example/epg.xml" in repository.discoveredM3uEpgUrls)
    }

    @Test fun aWebPageHasNoChannels() {
        val page = "<!DOCTYPE html>\n<html>\n<p>Your subscription has expired</p>\n</html>\n"
        assertEquals(0, channels(page).size)
        assertTrue(looksLikeWebPage(ByteArrayInputStream(page.toByteArray())))
        assertTrue(looksLikeWebPage(ByteArrayInputStream("\uFEFF {\"error\":1}".toByteArray())))
        assertFalse(looksLikeWebPage(ByteArrayInputStream("#EXTM3U\n".toByteArray())))
    }

    @Test fun plainAddressesWithoutAChannelLineStayChannels() {
        assertEquals(2, channels("http://s.example/a.ts\nrtmp://s.example/b\nnot an address\n").size)
    }

    @Test fun groupLineIsUsedWhenTheChannelNamesNoGroup() {
        val list = channels(
            "#EXTM3U\n#EXTINF:-1,A\n#EXTGRP:News\nhttp://s.example/a.ts\n#EXTINF:-1 group-title=\"Kids\",B\nhttp://s.example/b.ts\n"
        )
        assertEquals(listOf("News", "Kids"), list.map { it.group })
    }

    @Test fun headersBehindTheAddressGoToTheRequest() {
        val channel = channels("#EXTM3U\n#EXTINF:-1,A\nhttp://s.example/a.m3u8|User-Agent=Foo%2F1&Referer=http://r.example/\n").single()
        assertEquals("http://s.example/a.m3u8", channel.streamUrl)
        assertEquals(mapOf("User-Agent" to "Foo/1", "Referer" to "http://r.example/"), channel.requestHeaders)
    }

    @Test fun optionsAboveTheChannelLineCountForThatChannelOnly() {
        val list = channels(
            "#EXTM3U\n#KODIPROP:inputstream.adaptive.license_type=clearkey\n#KODIPROP:inputstream.adaptive.license_key=aa:bb\n" +
                "#EXTINF:-1,A\nhttp://s.example/a.mpd\n#EXTINF:-1,B\nhttp://s.example/b.mpd\n"
        )
        assertEquals("aa:bb", list[0].drmInfo?.licenseUrl)
        assertNull(list[1].drmInfo)
    }

    @Test fun catchupOfTheWholeListAppliesUnlessAChannelSaysOtherwise() {
        val list = channels(
            "#EXTM3U url-tvg=\"http://g.example/x\" catchup=\"append\" catchup-days=\"7\" catchup-source=\"?utc={utc}\"\n" +
                "#EXTINF:-1,A\nhttp://s.example/a.m3u8\n#EXTINF:-1 catchup=\"shift\" tvg-rec=\"3\",B\nhttp://s.example/b.m3u8\n"
        )
        assertEquals(listOf("append", "shift"), list.map { it.catchupType })
        assertEquals(listOf(7, 3), list.map { it.catchupDays })
        assertEquals("?utc={utc}", list[0].catchupSource)
    }

    @Test fun aChannelInTwoGroupsShowsInBothAndKeepsItsFirstId() {
        fun entry(group: String) = "#EXTINF:-1 tvg-id=\"a\" group-title=\"$group\",A\nhttp://s.example/a.ts\n"
        val once = channels("#EXTM3U\n" + entry("Top"))
        val list = channels("#EXTM3U\n" + entry("Top") + entry("Sports") + entry("Top") + entry("Sports"))
        assertEquals(listOf("Top", "Sports"), list.map { it.group })
        assertEquals(once.single().id, list[0].id)
        // ARVIO Web builds the same id, so a favorite made there works here.
        assertEquals("m3u:a:21-80d930cee1a58248~g2fec45a4", list[1].id)
    }

    @Test fun namesInOtherScriptsAreNotOneChannel() {
        val list = channels("#EXTM3U\n#EXTINF:-1 group-title=\"TV\",Первый канал\nhttp://s.example/1\n#EXTINF:-1 group-title=\"TV\",Культура\nhttp://s.example/2\n")
        assertNotEquals(list[0].variantKey, list[1].variantKey)
        assertEquals("telequebec", normalizeLooseKey("Télé Québec"))
        assertEquals("npo1", normalizeLooseKey("NPO 1 ᴴᴰ"))
    }

    // ── Guide ──

    private val format = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z").withZone(ZoneOffset.UTC)
    private fun at(minutes: Long) = format.format(Instant.now().plusSeconds(minutes * 60))
    private fun programme(start: Long, stop: Long?, body: String) =
        "<programme channel=\"a\" start=\"${at(start)}\"${stop?.let { " stop=\"${at(it)}\"" }.orEmpty()}>$body</programme>"
    private val channel = IptvChannel(id = "c", name = "A", epgId = "a", group = "G", streamUrl = "http://s.example/a")
    private fun repaired(xml: String) = GuideTextRepairInputStream(xml.byteInputStream())
    private fun guide(xml: String, keepPartial: Boolean = false) =
        repository.parseXmlTvNowNext(repaired(xml), listOf(channel), keepPartial = keepPartial)["c"]

    @Test fun looseCharactersDoNotCostTheGuide() {
        val xml = "<tv>${programme(-10, 20, "<title>Tom & Jerry &eacute; 5 < 6</title><desc><![CDATA[a & b <i>]]></desc>")}${programme(20, 50, "<title>Next</title>")}</tv>"
        val result = guide(xml)
        assertEquals("Tom & Jerry é 5 < 6", result?.now?.title)
        assertEquals("a & b <i>", result?.now?.description)
        assertEquals("Next", result?.next?.title)
        val sax = repository.parseXmlTvNowNextWithSax(repaired(xml), listOf(channel))["c"]
        assertEquals("Tom & Jerry é 5 < 6", sax?.now?.title)
    }

    @Test fun repairGivesTheSameTextForEveryReadSize() {
        val text = "<a>x & y &amp; &#233; &nope; <![CDATA[&]]> 1 < 2</a>&"
        val expected = "<a>x &amp; y &amp; &#233; &amp;nope; <![CDATA[&]]> 1 &lt; 2</a>&amp;"
        for (size in listOf(1, 2, 5, 9, 1_000)) {
            val slow = object : FilterInputStream(text.byteInputStream()) {
                override fun read(b: ByteArray, off: Int, len: Int) = super.read(b, off, minOf(len, size))
            }
            assertEquals(expected, String(GuideTextRepairInputStream(slow).readBytes()))
        }
    }

    @Test fun aDamagedGuideGivesWhatItHasOnTheLastTry() {
        val damaged = "<tv>${programme(-10, 20, "<title>Now</title>")}${programme(20, 50, "<title>Next</wrong>")}"
        assertThrows(Exception::class.java) { guide(damaged) }
        assertEquals("Now", guide(damaged, keepPartial = true)?.now?.title)
    }

    @Test fun programmesWithoutAnEndLastUntilTheNextOne() {
        val xml = "<tv>${programme(-10, null, "<title>Now</title>")}${programme(20, null, "<title>Next</title>")}</tv>"
        for (result in listOf(guide(xml), repository.parseXmlTvNowNextWithSax(repaired(xml), listOf(channel))["c"])) {
            assertEquals("Now", result?.now?.title)
            assertEquals(result?.next?.startUtcMillis, result?.now?.endUtcMillis)
            assertEquals(60 * 60_000L, result!!.next!!.let { it.endUtcMillis - it.startUtcMillis })
        }
    }

    @Test fun titleInTheAppLanguageWins() {
        val before = Locale.getDefault()
        val xml = "<tv>${programme(-10, 20, "<title lang=\"en\">News</title><title lang=\"nl\">Journaal</title><title lang=\"de\">Nachrichten</title>")}</tv>"
        try {
            Locale.setDefault(Locale("nl"))
            assertEquals("Journaal", guide(xml)?.now?.title)
            Locale.setDefault(Locale("sv"))
            assertEquals("News", guide(xml)?.now?.title)
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun timesWithoutSecondsAreRead() {
        assertEquals(parseFixedXmlTvDate("20260903214500 +0000"), parseFixedXmlTvDate("202609032145 +0000"))
        assertNull(parseFixedXmlTvDate("2026090321"))
    }

    @Test fun theEpisodeStandsInFrontOfTheDescription() {
        val episode = "<sub-title>The party</sub-title><episode-num system=\"xmltv_ns\">1.4.0/2</episode-num>"
        val xml = "<tv>${programme(-10, 20, "<title>Show</title>$episode<desc>A surprise.</desc>")}${programme(20, 50, "<title>Film</title><desc>Plain.</desc>")}</tv>"
        for (result in listOf(guide(xml), repository.parseXmlTvNowNextWithSax(repaired(xml), listOf(channel))["c"])) {
            assertEquals("S2 E5 · The party. A surprise.", result?.now?.description)
            assertEquals("Plain.", result?.next?.description)
        }
    }

    @Test fun episodeNumbersInTheirUsualForms() {
        assertEquals("S2 E5", GuideEpisode.episodeNumber("1 . 4 . ", "xmltv_ns"))
        assertEquals("E13", GuideEpisode.episodeNumber(".12.", "xmltv_ns"))
        assertNull(GuideEpisode.episodeNumber("1..", "xmltv_ns"))
        assertEquals("S2 E5", GuideEpisode.episodeNumber("S02E05", "onscreen"))
        assertEquals("S2 E5", GuideEpisode.episodeNumber("2x05", null))
        assertEquals("E7", GuideEpisode.episodeNumber("Episode 7", "onscreen"))
        assertNull(GuideEpisode.episodeNumber("EP01234567.0005", "dd_progid"))
    }

    @Test fun anEpisodeThatTheDescriptionNamesIsNotRepeated() {
        val episode = GuideEpisode()
        episode.offerNumber("S02E05", "onscreen")
        episode.offerTitle("The party", null)
        assertEquals("The party. S2 E5: a surprise", episode.inFrontOf("S2 E5: a surprise"))
        assertEquals("S2 E5. The party goes on", episode.inFrontOf("The party goes on"))
        assertEquals("S2 E5 · The party", episode.inFrontOf(null))
        episode.clear()
        assertNull(episode.inFrontOf(null))
    }
}

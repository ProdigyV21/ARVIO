package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AddonGuideRegionsTest {
    @Test
    fun `country prefixes in channel names pick the guide`() {
        assertEquals("NL1", AddonGuideRegions.guideFor("NL| NPO 1 HD", "Entertainment", null))
        assertEquals("UK1", AddonGuideRegions.guideFor("UK: BBC One", "", null))
        assertEquals("DE1", AddonGuideRegions.guideFor("[DE] ZDF", "", null))
        assertEquals("BE2", AddonGuideRegions.guideFor("BE - VRT 1", "", null))
        assertEquals("AE1", AddonGuideRegions.guideFor("AR| MBC 1", "", null))
    }

    @Test
    fun `group names and words pick the guide when the name has no prefix`() {
        assertEquals("NL1", AddonGuideRegions.guideFor("NPO 1", "NL| FILM EN SERIE PAKKET HD", null))
        assertEquals("NL1", AddonGuideRegions.guideFor("NPO 1", "Netherlands", null))
        assertEquals("UK1", AddonGuideRegions.guideFor("Sky News", "United Kingdom", null))
        assertEquals("AR1", AddonGuideRegions.guideFor("TN", "Argentina", null))
    }

    @Test
    fun `no country falls back, unknown codes do not count`() {
        assertEquals("NL1", AddonGuideRegions.guideFor("ESPN: Live", "Sports", "NL1"))
        assertNull(AddonGuideRegions.guideFor("CNN International", "News", null))
        assertNull(AddonGuideRegions.guideFor("Netflix Original", "Movies", null))
    }

    @Test
    fun `device country maps, Argentina is not Arabic`() {
        assertEquals("NL1", AddonGuideRegions.deviceGuide(Locale("nl", "NL")))
        assertEquals("AR1", AddonGuideRegions.deviceGuide(Locale("es", "AR")))
        assertEquals("UK1", AddonGuideRegions.deviceGuide(Locale("en", "GB")))
        assertNull(AddonGuideRegions.deviceGuide(Locale("en")))
    }

    @Test
    fun `only the biggest countries are fetched, the device's first`() {
        val channels = buildList {
            repeat(50) { add("UK: Channel $it" to "") }
            repeat(30) { add("DE: Kanal $it" to "") }
            repeat(20) { add("FR: Chaîne $it" to "") }
            repeat(10) { add("IT: Canale $it" to "") }
            repeat(2) { add("NL| Zender $it" to "") }
        }
        assertEquals(listOf("NL1", "UK1", "DE1"), AddonGuideRegions.guidesFor(channels.asSequence(), "NL1"))
        assertEquals(listOf("UK1", "DE1", "FR1"), AddonGuideRegions.guidesFor(channels.asSequence(), "ES1"))
        assertTrue(AddonGuideRegions.guidesFor(emptySequence(), "NL1").isEmpty())
    }

    @Test
    fun `guide urls are the public per-country files`() {
        assertEquals("https://epgshare01.online/epgshare01/epg_ripper_NL1.xml.gz", AddonGuideRegions.url("NL1"))
        assertTrue(AddonGuideRegions.isAddonGuideUrl(AddonGuideRegions.url("UK1")))
    }
}

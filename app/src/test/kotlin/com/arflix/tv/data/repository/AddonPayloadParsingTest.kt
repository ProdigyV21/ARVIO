package com.arflix.tv.data.repository

import com.arflix.tv.data.model.AddonType
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class AddonPayloadParsingTest {
    private val gson = Gson()

    // An entry as an older web app wrote it: no description, isInstalled, type or url.
    private val webOnly = """{"id":"duck","name":"Duck Streams","version":"2.38.1","description":null,
        "manifestUrl":"https://duck.example/abc/manifest.json","enabled":true,
        "resources":["stream"],"catalogs":[]}"""

    private val full = """{"id":"comet","name":"Comet","version":"2.0.0","description":"d","isInstalled":true,
        "isEnabled":false,"type":"COMMUNITY","url":"https://comet.example/manifest.json",
        "manifest":{"id":"comet","name":"Comet","version":"2.0.0","resources":["stream",{"name":"meta","types":["movie"]}],
        "catalogs":[{"type":"movie","id":"top","extra":[{"name":"skip"}]},{"type":"movie"}]}}"""

    @Test fun `web-only entry gets safe Android defaults`() {
        val addon = parseAddonListJson(gson, "[$webOnly]")!!.single()
        assertEquals("", addon.description)
        assertTrue(addon.isInstalled)
        assertTrue(addon.isEnabled)
        assertEquals(AddonType.CUSTOM, addon.type)
        assertEquals("https://duck.example/abc/manifest.json", addon.url)
        // The merge step called description.ifBlank and threw on null before.
        mergeAddonPreservingSetupAndMetadata(addon, addon, preferIncomingOnTie = false)
    }

    @Test fun `plain string resources and incomplete catalogs are tolerated`() {
        val addon = parseAddonListJson(gson, "[$full]")!!.single()
        assertFalse(addon.isEnabled)
        assertEquals(listOf("stream", "meta"), addon.manifest!!.resources.map { it.name })
        assertEquals(listOf("top"), addon.manifest!!.catalogs.map { it.id })
        assertEquals("", addon.manifest!!.description)
    }

    @Test fun `one broken entry does not drop the others`() {
        val parsed = parseAddonListJson(gson, """[$webOnly, {"id":5,"manifest":"oops"}, "x", null, $full]""")!!
        assertEquals(listOf("duck", "comet"), parsed.map { it.id })
    }

    @Test fun `addons by profile parse per profile`() {
        val map = parseAddonsByProfileJson(gson, """{"p1":[$webOnly],"p2":"bad","p3":[$full]}""")
        assertEquals(listOf("duck"), map["p1"]!!.map { it.id })
        assertEquals(emptyList<String>(), map["p2"]!!.map { it.id })
        assertEquals(listOf("comet"), map["p3"]!!.map { it.id })
    }
}

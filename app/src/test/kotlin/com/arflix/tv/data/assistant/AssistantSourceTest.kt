package com.arflix.tv.data.assistant

import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogSourceType
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantSourceTest {
    private fun source(type: CatalogSourceType, url: String? = null, ref: String? = null, id: String = "row") =
        ArvioAssistant.sourceOf(CatalogConfig(id, "Row", type, sourceUrl = url, sourceRef = ref, addonName = "Cinemeta"))

    @Test
    fun aRowIsDescribedWithoutAddressesOrMakers() {
        assertEquals("MDBList list trending-anime-shows", source(CatalogSourceType.MDBLIST, "https://mdblist.com/lists/someone/trending-anime-shows/"))
        assertEquals("Trakt list best-of", source(CatalogSourceType.TRAKT, "https://trakt.tv/users/someone/lists/best-of?sort=rank"))
        assertEquals("add-on Cinemeta", source(CatalogSourceType.ADDON, "https://host/secret/manifest.json"))
        assertEquals("live TMDB list tv?sort_by=trending.day", source(CatalogSourceType.TMDB, ref = "tmdb:discover:tv?sort_by=trending.day"))
        assertEquals("fixed list", source(CatalogSourceType.TMDB, ref = "tmdb:titles:t1,t2"))
        assertEquals("the member's favourite Live TV channels", source(CatalogSourceType.PREINSTALLED, id = "favorite_tv"))
    }
}

package com.arflix.tv.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultCatalogOrderTest {
    @Test
    fun trendingDefaultsLeadTheCompleteCatalogue() {
        val ids = MediaRepository.buildPreinstalledDefaults().map { it.id }

        // The personal "Based on what you've watched" row leads, then trending.
        assertEquals(MediaRepository.BASED_ON_WATCHED_CATALOG_ID, ids.first())
        assertEquals(listOf("trending_movies", "trending_tv", "trending_anime"), ids.drop(1).take(3))
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(ids.indexOf("favorite_tv") > ids.indexOf("trending_anime"))
    }
}

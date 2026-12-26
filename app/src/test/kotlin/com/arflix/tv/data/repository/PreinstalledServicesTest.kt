package com.arflix.tv.data.repository

import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CollectionGroupKind
import com.arflix.tv.data.model.CollectionSourceKind
import com.arflix.tv.ui.screens.collections.ServiceHome
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PreinstalledServicesTest {
    private fun tiles(group: CollectionGroupKind) = MediaRepository.buildPreinstalledDefaults()
        .filter { it.kind == CatalogKind.COLLECTION && it.collectionGroup == group }

    @Test fun `services keep the ids a profile may have hidden before`() {
        val slugs = listOf("netflix", "disneyplus", "apple_tvplus", "prime_video", "hbo_max", "hulu",
            "paramountplus", "peacock", "starz", "shudder", "mgmplus", "discoveryplus", "crunchyroll")
        val ids = tiles(CollectionGroupKind.SERVICE).map { it.id }
        assertTrue(ids.containsAll(slugs.map { "collection_service_$it" }))
    }

    @Test fun `every service has what it offers without an addon`() {
        // Criterion and Mubi are film services, Hayu has series only.
        val moviesOnly = setOf("collection_service_criterion", "collection_service_mubi")
        val seriesOnly = setOf("collection_service_hayu")
        tiles(CollectionGroupKind.SERVICE).forEach {
            val types = it.collectionSources.map { s -> s.mediaType }.toSet()
            assertEquals(it.id, it.id !in seriesOnly, "movie" in types)
            assertEquals(it.id, it.id !in moviesOnly, "tv" in types)
            assertTrue(it.id, it.requiredAddonUrls.isEmpty())
        }
    }

    @Test fun `a tile with several catalogs opens as rows with a name each`() {
        val newMovies = tiles(CollectionGroupKind.FEATURED).first { it.title == "New Movies" }
        val rows = ServiceHome.rows(newMovies, LocalDate.now())
        assertTrue(rows.size > 10)
        assertTrue("New Action Movies" in rows.map { it.title })
        assertEquals(rows.size, rows.map { it.title }.distinct().size)
    }

    @Test fun `genre collections retain direct TMDB queries for both types`() {
        val action = tiles(CollectionGroupKind.GENRE).first { it.title == "Action" }
        assertTrue(action.collectionSources.all { it.kind == CollectionSourceKind.TMDB_DISCOVER })
        assertTrue(action.collectionSources.any { it.mediaType == "movie" && it.discoverParams?.get("with_genres") == "28" })
        assertTrue(action.collectionSources.any { it.mediaType == "tv" && it.discoverParams?.get("with_genres") == "10759" })
    }
}

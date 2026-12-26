package com.arflix.tv.data.repository

import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CollectionSourceConfig
import java.io.File
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ArvioCollectionsTest {
    private val pack: List<CustomCollectionRail> by lazy {
        val root = sequenceOf(File("."), File("..")).first { File(it, "collections").isDirectory }
        CustomCollections.parse(File(root, "collections/kaptain-arvio-trimmed.json").readText(), "https://example.com/pack.json")
            .getOrThrow()
    }

    /** A source apart from its name and from the dates that move along with today. */
    private fun CollectionSourceConfig.query() = copy(title = null, discoverParams = discoverParams
        ?.filterKeys { "date" !in it && "year" !in it })

    @Test fun `the built-in set is the whole pack with each query of a tile once`() {
        val rails = ArvioCollections.rails
        assertEquals(15, rails.size)
        assertEquals(pack.map { it.title }.toSet(), rails.map { it.title }.toSet())
        assertEquals(pack.sumOf { it.entries.size }, ArvioCollections.entries.size)
        rails.forEach { rail ->
            val original = pack.first { it.title == rail.title }
            assertEquals(original.entries.map { it.title }, rail.entries.map { it.title })
            original.entries.zip(rail.entries).forEach { (before, now) ->
                assertEquals(before.coverImageUrl, now.coverImageUrl)
                assertEquals(before.clearLogoUrl, now.clearLogoUrl)
                assertEquals(now.id, before.sources.map { it.query() }.toSet(), now.sources.map { it.query() }.toSet())
                assertEquals("${now.id} repeats a row", now.sources.size, now.sources.map { it.copy(title = null) }.distinct().size)
                assertEquals("${now.id} repeats a name", now.sources.size, now.sources.mapNotNull { it.title }.distinct().size)
            }
        }
    }

    @Test fun `top of the year covers the past twelve months`() {
        val sources = ArvioCollections.entries.flatMap { it.sources }.filter { it.title!!.startsWith("Top of the Year") }
        assertTrue(sources.isNotEmpty())
        sources.forEach { source ->
            val dates = source.discoverParams!!.filterKeys { "date" in it }
            assertEquals(1, dates.size)
            assertTrue(LocalDate.parse(dates.values.single()) >= LocalDate.now().minusYears(1).minusDays(1))
        }
    }

    @Test fun `every default is valid and has its own id`() {
        val defaults = MediaRepository.buildPreinstalledDefaults()
        assertTrue(defaults.all(CollectionTemplateManifest::isValidCollectionConfig))
        assertEquals(defaults.size, defaults.map { it.id }.distinct().size)
        assertTrue(ArvioCollections.entries.all { it.coverImageUrl.startsWith("https://") && it.sources.isNotEmpty() })
        assertTrue(ArvioCollections.entries.all { ArvioCollections.isBuiltInId(it.id) })
    }

    @Test fun `tiles are left out of storage and come back with their row`() {
        val defaults = MediaRepository.buildPreinstalledDefaults()
        val saved = ArvioCollections.withoutTiles(defaults)
        assertTrue(saved.none { it.kind == CatalogKind.COLLECTION })
        assertEquals(defaults, ArvioCollections.withTiles(saved, emptySet()))
        val hidden = "collection_service_netflix"
        assertEquals(defaults.filterNot { it.id == hidden }, ArvioCollections.withTiles(saved, setOf(hidden)))
        val withoutServices = ArvioCollections.withTiles(saved.filterNot { it.id == "collection_rail_service" }, emptySet())
        assertTrue(withoutServices.none { it.id.startsWith("collection_service_") })
    }

    @Test fun `an import of the same pack replaces the built-in rows and gets its row names back`() {
        val catalogs = CustomCollections.catalogs(pack)
        assertEquals(ArvioCollections.railCatalogs.map { it.id }.toSet(), ArvioCollections.importedRails(catalogs))
        assertEquals(catalogs, ArvioCollections.nameImportedSources(catalogs))
        assertEquals(catalogs, ArvioCollections.withoutTiles(catalogs))

        val nameless = catalogs.map { it.copy(collectionSources = it.collectionSources.map { s -> s.copy(title = null) }) }
        val repaired = ArvioCollections.nameImportedSources(nameless)
        assertEquals(nameless.map { it.id }, repaired.map { it.id })
        val newMovies = repaired.first { it.kind == CatalogKind.COLLECTION && it.title == "New Movies" }
        assertTrue("New Action Movies" in newMovies.collectionSources.map { it.title })
        assertTrue(repaired.filter { it.collectionSources.size > 1 }.all { it.collectionSources.all { s -> s.title != null } })
    }

    @Test fun `global disabled choice also hides new rows without hiding custom collections`() {
        val old = setOf("collection_rail_service", "collection_rail_genre", "collection_rail_franchise") +
            listOf("netflix", "disneyplus", "apple_tvplus", "prime_video", "hbo_max", "hulu", "paramountplus", "peacock",
                "starz", "shudder", "mgmplus", "discoveryplus", "crunchyroll").map { "collection_service_$it" }
        val migrated = ArvioCollections.preserveDisabledDefaults(old)
        assertTrue(migrated.containsAll(ArvioCollections.railCatalogs.map(CatalogConfig::id)))
        assertTrue(ArvioCollections.DISABLED_MARKER in migrated)
        assertFalse(migrated.any { it.startsWith("custom_") })
        assertEquals(migrated, ArvioCollections.preserveDisabledDefaults(migrated))
        assertTrue(ArvioCollections.preserveDisabledDefaults(emptySet()).isEmpty())
        val individuallyHidden = setOf("collection_rail_service")
        assertEquals(individuallyHidden, ArvioCollections.preserveDisabledDefaults(individuallyHidden))
    }

    @Test fun `hiding the five earlier rows one by one also counts for the new ones, once`() {
        val (extra, core) = ArvioCollections.railCatalogs.map { it.id }.partition(ArvioCollections::isExtraRail)
        assertEquals(5, core.size)
        assertEquals((core + extra).toSet(), ArvioCollections.preserveDisabledDefaults(core.toSet(), "[]"))
        val savedSince = """[{"id":"${extra.first()}"}]"""
        assertEquals(core.toSet(), ArvioCollections.preserveDisabledDefaults(core.toSet(), savedSince))
    }
}

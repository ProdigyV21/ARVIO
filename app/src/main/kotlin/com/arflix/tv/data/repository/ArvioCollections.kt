package com.arflix.tv.data.repository

import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogSourceType
import com.arflix.tv.data.model.CollectionGroupKind
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import java.time.LocalDate
import java.util.Locale

/** One built-in Home row of designed tiles. */
internal data class BuiltInCollectionRail(
    val catalogId: String,
    val title: String,
    val group: CollectionGroupKind,
    /** Null for the five rows that carry on under the ids of the earlier defaults. */
    val railKey: String?,
    /** The row's id in the pack it comes from; importing that pack brings the same row. */
    val packCollectionId: String,
    val entries: List<CollectionTemplateEntry>
)

/**
 * The collections every profile starts with: Kaptain's designed rows, also used by the web app.
 * scripts/build-default-collections.py builds the file from collections/kaptain-arvio-trimmed.json.
 *
 * Only the rows are saved with a profile. The tiles come from the app itself: they are left out of
 * storage and cloud sync ([withoutTiles]) and added back on every read ([withTiles]).
 */
internal object ArvioCollections {
    const val DISABLED_MARKER = "collection_defaults_disabled"
    const val PACK_NAME = "Kaptain"
    private const val RESOURCE = "/default-collections.json"
    /** Starts the id of every row the earlier defaults did not have. */
    private const val EXTRA_RAIL_PREFIX = "collection_rail_kaptain_"
    private val TILE_ID = Regex("^collection_(featured|service|genre|franchise|decade|network|kaptain)_.+")
    private val IMPORTED_RAIL_KEY = Regex("^custom_${CustomCollections.PACK_ID_PREFIX}[0-9a-f]+_(.+)$")

    val rails: List<BuiltInCollectionRail> by lazy(::load)
    val entries: List<CollectionTemplateEntry> by lazy { rails.flatMap { it.entries } }

    val railCatalogs: List<CatalogConfig> by lazy {
        rails.map { rail ->
            CatalogConfig(
                id = rail.catalogId, title = rail.title, sourceType = CatalogSourceType.PREINSTALLED,
                isPreinstalled = true, kind = CatalogKind.COLLECTION_RAIL, collectionGroup = rail.group,
                collectionRailKey = rail.railKey, packName = rail.railKey?.let { PACK_NAME }
            )
        }
    }

    private val tilesByRail: Map<String, List<CatalogConfig>> by lazy {
        rails.associate { rail ->
            rail.catalogId to rail.entries.map { entry ->
                CatalogConfig(
                    id = entry.id, title = entry.title, sourceType = CatalogSourceType.PREINSTALLED,
                    isPreinstalled = true, kind = CatalogKind.COLLECTION, collectionGroup = entry.group,
                    collectionRailKey = entry.railKey, packName = entry.packName,
                    collectionDescription = entry.description, collectionCoverImageUrl = entry.coverImageUrl,
                    // The cover stays while focused: no second download for every tile passed.
                    collectionFocusGifUrl = entry.coverImageUrl, collectionHeroImageUrl = entry.heroImageUrl,
                    collectionHeroVideoUrl = entry.heroVideoUrl, collectionClearLogoUrl = entry.clearLogoUrl,
                    collectionTileShape = entry.tileShape, collectionHideTitle = entry.hideTitle,
                    collectionSources = entry.sources
                )
            }
        }
    }

    val tileCatalogs: List<CatalogConfig> by lazy { tilesByRail.values.flatten() }

    private val railIds: Set<String> by lazy { rails.mapTo(linkedSetOf()) { it.catalogId } }
    private val importedIdToRail: Map<String, String> by lazy {
        rails.associate { CustomCollections.slugify(it.packCollectionId) to it.catalogId }
    }

    /** A row the earlier defaults did not have. */
    fun isExtraRail(catalogId: String): Boolean = catalogId.startsWith(EXTRA_RAIL_PREFIX)

    /** A built-in row or tile, tiles of the earlier defaults included. */
    fun isBuiltInId(catalogId: String): Boolean = catalogId in railIds || TILE_ID.matches(catalogId)

    private fun isTile(catalog: CatalogConfig): Boolean =
        catalog.kind == CatalogKind.COLLECTION && (catalog.isPreinstalled || TILE_ID.matches(catalog.id))

    /** [catalogs] as they are saved and synced. */
    fun withoutTiles(catalogs: List<CatalogConfig>): List<CatalogConfig> = catalogs.filterNot(::isTile)

    /** Saved [catalogs] with the tiles of the built-in rows among them. */
    fun withTiles(catalogs: List<CatalogConfig>, hidden: Set<String>): List<CatalogConfig> {
        val saved = withoutTiles(catalogs)
        return saved + saved.flatMap { tilesByRail[it.id].orEmpty() }.filterNot { it.id in hidden }
    }

    /**
     * Built-in rows that the profile also has from an import of the original pack. The import wins,
     * so no row shows twice; without the import the built-in row is back.
     */
    fun importedRails(catalogs: List<CatalogConfig>): Set<String> = catalogs.mapNotNullTo(hashSetOf()) { catalog ->
        if (catalog.kind == CatalogKind.COLLECTION_RAIL) builtInRailOfImport(catalog) else null
    }

    private fun builtInRailOfImport(catalog: CatalogConfig): String? {
        if (!CustomCollections.isCustom(catalog)) return null
        return IMPORTED_RAIL_KEY.find(catalog.collectionRailKey.orEmpty())?.groupValues?.get(1)?.let(importedIdToRail::get)
    }

    /**
     * Imports made before sources kept their names (and every import made on the web) list each source
     * under the tile's name: "New Movies" nineteen times. The same tile here has the names.
     */
    fun nameImportedSources(catalogs: List<CatalogConfig>): List<CatalogConfig> = catalogs.map { catalog ->
        if (catalog.kind != CatalogKind.COLLECTION || catalog.collectionSources.size < 2 ||
            catalog.collectionSources.any { !it.title.isNullOrBlank() }) return@map catalog
        val rail = builtInRailOfImport(catalog) ?: return@map catalog
        val sources = tilesByRail[rail].orEmpty().firstOrNull { it.title == catalog.title }?.collectionSources
        if (sources == null) catalog else catalog.copy(collectionSources = sources)
    }

    /**
     * What stays hidden for a profile that hid the built-in collections before these rows existed.
     * [savedCatalogs] is the profile's saved list: once it holds one of the newer rows, the hidden
     * ids are a choice about every row and are left alone.
     */
    fun preserveDisabledDefaults(hidden: Set<String>, savedCatalogs: String? = null): Set<String> {
        // The old global switch hid every tile as well as its rail. Hiding just rails is not enough.
        val disabled = DISABLED_MARKER in hidden || hidden.containsAll(LEGACY_DISABLED_IDS)
        if (disabled) return hidden + DISABLED_MARKER + railIds
        val (extra, core) = railIds.partition(::isExtraRail)
        val hidBeforeExtras = hidden.containsAll(core) && extra.none { it in hidden } &&
            savedCatalogs?.contains("\"$EXTRA_RAIL_PREFIX") != true
        return if (hidBeforeExtras) hidden + extra else hidden
    }

    private val LEGACY_DISABLED_IDS = setOf("collection_rail_service", "collection_rail_genre", "collection_rail_franchise") +
        listOf("netflix", "disneyplus", "apple_tvplus", "prime_video", "hbo_max", "hulu", "paramountplus", "peacock",
            "starz", "shudder", "mgmplus", "discoveryplus", "crunchyroll").map { "collection_service_$it" }

    private fun load(): List<BuiltInCollectionRail> {
        val stream = requireNotNull(ArvioCollections::class.java.getResourceAsStream(RESOURCE)) { "$RESOURCE is missing" }
        val text = stream.bufferedReader().use { it.readText() }
            .replace("{yearAgo}", LocalDate.now().minusYears(1).toString())
        val collections = JsonParser.parseString(text).asJsonObject.getAsJsonArray("collections")
        return collections.map { element ->
            val json = element.asJsonObject
            val group = CollectionGroupKind.valueOf(json.get("group").asString.uppercase(Locale.US))
            val railKey = json.get("railKey")?.asString
            BuiltInCollectionRail(
                catalogId = json.get("id").asString,
                title = json.get("title").asString,
                group = group,
                railKey = railKey,
                packCollectionId = json.get("packCollectionId").asString,
                entries = (json.getAsJsonArray("folders") ?: JsonArray()).mapIndexedNotNull { index, folder ->
                    CustomCollections.parseFolder(folder.asJsonObject, index, railKey.orEmpty(), "", PACK_NAME)
                        ?.copy(id = folder.asJsonObject.get("id").asString, group = group, railKey = railKey, packId = null)
                }
            )
        }
    }
}

package com.arflix.tv.data.repository

import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CollectionGroupKind
import com.arflix.tv.data.model.CollectionSourceConfig
import com.arflix.tv.data.model.CollectionTileShape

internal data class CollectionSourceListMetadata(
    val sourceCatalogId: String,
    val sourceAddonId: String?,
    val sourceName: String,
    val sourceLabel: String,
    val mediaType: String?,
    val itemCount: Int?,
    val author: String?,
    val url: String?
)

internal data class CollectionTemplateEntry(
    val id: String,
    val title: String,
    val group: CollectionGroupKind,
    val coverImageUrl: String,
    val tileShape: CollectionTileShape,
    val hideTitle: Boolean,
    val heroVideoUrl: String?,
    val sources: List<CollectionSourceConfig>,
    val listMetadata: List<CollectionSourceListMetadata>,
    // Only set for user-imported collections (see CustomCollections).
    val railKey: String? = null,
    val description: String? = null,
    val heroImageUrl: String? = null,
    val focusGifUrl: String? = null,
    val clearLogoUrl: String? = null,
    val packId: String? = null,
    val packName: String? = null
)

internal object CollectionTemplateManifest {
    private const val STREAMING_ADDON_URL = "https://7a82163c306e-stremio-netflix-catalog-addon.baby-beamup.club/bmZ4LGRucCxhbXAsYXRwLGhibSxwbXAscGNwLGhsdSxzdHo6OlVTOjE3NzYzMjQxMDg4OTM6MDowOkdU/manifest.json"
    private const val MARVEL_ADDON_URL = "https://addon-marvel.onrender.com/catalog/marvel-mcu/manifest.json"
    private const val DC_ADDON_URL = "https://addon-dc-cq85.onrender.com/catalog/dc-chronological/manifest.json"
    private const val STAR_WARS_ADDON_URL = "https://addon-star-wars-u9e3.onrender.com/catalog/sw-movies-series-chronological/manifest.json"

    private val builtInEntriesById: Map<String, CollectionTemplateEntry> by lazy {
        ArvioCollections.entries.associateBy { it.id }
    }

    private val builtInRailIds: Set<String> by lazy { ArvioCollections.rails.mapTo(hashSetOf()) { it.catalogId } }

    fun entryForCatalog(catalogId: String?): CollectionTemplateEntry? {
        val id = catalogId ?: return null
        return builtInEntriesById[id]
    }

    fun listMetadataFor(catalogId: String?): List<CollectionSourceListMetadata> =
        entryForCatalog(catalogId)?.listMetadata.orEmpty()

    fun isValidCollectionConfig(config: CatalogConfig): Boolean = when (config.kind) {
        CatalogKind.COLLECTION -> entryForCatalog(config.id) != null ||
            (CustomCollections.isCustom(config) && config.collectionSources.isNotEmpty())
        CatalogKind.COLLECTION_RAIL -> config.id in builtInRailIds || CustomCollections.isCustom(config)
        else -> true
    }

    fun requiredAddonUrlsFor(entry: CollectionTemplateEntry): List<String> {
        val addonIds = entry.sources.mapNotNull { it.addonId }.toSet()
        return buildList {
            if (addonIds.contains("pw.ers.netflix-catalog")) add(STREAMING_ADDON_URL)
            if (addonIds.contains("com.joaogonp.marveladdon.custom.marvel-mcu")) add(MARVEL_ADDON_URL)
            if (addonIds.contains("com.btmv.addon.dcuniverse.custom.dc-chronological")) add(DC_ADDON_URL)
            if (addonIds.contains("com.starwars.addon.custom.sw-movies-series-chronological")) add(STAR_WARS_ADDON_URL)
        }
    }

    fun autoInstalledAddonUrls(): List<String> = listOf(
        STREAMING_ADDON_URL,
        MARVEL_ADDON_URL,
        DC_ADDON_URL,
        STAR_WARS_ADDON_URL
    )
}

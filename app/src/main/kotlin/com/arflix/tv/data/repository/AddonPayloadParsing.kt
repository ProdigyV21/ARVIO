package com.arflix.tv.data.repository

import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonBehaviorHints
import com.arflix.tv.data.model.AddonCatalog
import com.arflix.tv.data.model.AddonCatalogExtra
import com.arflix.tv.data.model.AddonInstallSource
import com.arflix.tv.data.model.AddonManifest
import com.arflix.tv.data.model.AddonResource
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.data.model.RuntimeKind
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser

/*
 * Null-safe parsing of addon entries from local storage and from the account sync document.
 *
 * Gson ignores Kotlin defaults and nullability: a field missing from the JSON becomes null
 * (or false) even when the Kotlin type says otherwise. Addons installed on the web app can
 * lack `description`, `isInstalled`, `type` or `url` (the web keeps `manifestUrl`). Parsed
 * straight into [Addon], one such entry made the merge step throw on `description.ifBlank`,
 * which aborted the whole addon apply, so none of the web addons reached the Android app;
 * a missing `isInstalled` also hid an addon from sources and catalogs. Every entry is
 * parsed on its own here, so one bad entry can never drop the others.
 */

internal data class StoredAddonPayload(
    val id: String? = null,
    val name: String? = null,
    val version: String? = null,
    val description: String? = null,
    val isInstalled: Boolean? = null,
    val isEnabled: Boolean? = null,
    /** Web app field, mirrors [isEnabled]. */
    val enabled: Boolean? = null,
    val type: AddonType? = null,
    val runtimeKind: RuntimeKind? = null,
    val installSource: AddonInstallSource? = null,
    val url: String? = null,
    /** Web app field: the addon's manifest link, used when [url] is missing. */
    val manifestUrl: String? = null,
    val logo: String? = null,
    val manifest: ManifestPayload? = null,
    val transportUrl: String? = null,
    val configureUrl: String? = null,
    val setupUpdatedAt: Long? = null,
    val metadataUpdatedAt: Long? = null
)

internal data class ManifestPayload(
    val id: String? = null,
    val name: String? = null,
    val version: String? = null,
    val description: String? = null,
    val logo: String? = null,
    val background: String? = null,
    val types: List<String?>? = null,
    /** Objects, or plain names ("stream") as some manifests use. */
    val resources: List<JsonElement?>? = null,
    val catalogs: List<CatalogPayload?>? = null,
    val idPrefixes: List<String?>? = null,
    val behaviorHints: AddonBehaviorHints? = null
)

private fun JsonElement.stringList(): List<String>? =
    takeIf { it.isJsonArray }?.asJsonArray?.mapNotNull { item ->
        item.takeIf { it.isJsonPrimitive }?.asString
    }

private fun JsonElement.toResourceOrNull(): AddonResource? = runCatching {
    when {
        isJsonPrimitive -> asString.trim().takeIf { it.isNotBlank() }?.let { AddonResource(name = it) }
        isJsonObject -> {
            val obj = asJsonObject
            val name = obj.get("name")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            if (name.isBlank()) null
            else AddonResource(
                name = name,
                types = obj.get("types")?.stringList().orEmpty(),
                idPrefixes = obj.get("idPrefixes")?.stringList()
            )
        }
        else -> null
    }
}.getOrNull()

internal data class CatalogPayload(
    val type: String? = null,
    val id: String? = null,
    val name: String? = null,
    val genres: List<String?>? = null,
    val extra: List<ExtraPayload?>? = null,
    val clientDelegate: String? = null,
    val clientFilter: String? = null
)

internal data class ExtraPayload(
    val name: String? = null,
    val isRequired: Boolean? = null,
    val options: List<String?>? = null
)

internal fun ManifestPayload.toManifest(fallbackId: String = "", fallbackName: String = ""): AddonManifest =
    AddonManifest(
        id = this.id?.trim().orEmpty().ifBlank { fallbackId },
        name = this.name?.trim().orEmpty().ifBlank { fallbackName },
        version = this.version?.trim().orEmpty().ifBlank { "1.0.0" },
        description = this.description.orEmpty(),
        logo = this.logo,
        background = this.background,
        types = this.types.orEmpty().filterNotNull(),
        resources = this.resources.orEmpty().mapNotNull { it?.toResourceOrNull() },
        catalogs = this.catalogs.orEmpty().mapNotNull { catalog ->
            val id = catalog?.id?.trim().orEmpty()
            if (catalog == null || id.isBlank()) null
            else AddonCatalog(
                type = catalog.type?.trim().orEmpty().ifBlank { "movie" },
                id = id,
                name = catalog.name.orEmpty(),
                genres = catalog.genres?.filterNotNull(),
                extra = catalog.extra?.mapNotNull { extra ->
                    val extraName = extra?.name?.trim().orEmpty()
                    if (extraName.isBlank()) null
                    else AddonCatalogExtra(
                        name = extraName,
                        isRequired = extra?.isRequired == true,
                        options = extra?.options?.filterNotNull()
                    )
                },
                clientDelegate = catalog.clientDelegate,
                clientFilter = catalog.clientFilter
            )
        },
        idPrefixes = this.idPrefixes?.filterNotNull(),
        behaviorHints = this.behaviorHints
    )

internal fun StoredAddonPayload.toAddonOrNull(): Addon? {
    val addonId = this.id?.trim().orEmpty()
    val addonName = this.name?.trim().orEmpty()
    val addonVersion = this.version?.trim().orEmpty()
        .ifBlank { this.manifest?.version?.trim().orEmpty() }
    if (addonId.isBlank() || addonName.isBlank() || addonVersion.isBlank()) return null
    val addonUrl = this.url?.takeIf { it.isNotBlank() } ?: this.manifestUrl?.takeIf { it.isNotBlank() }
    if (addonUrl.isNullOrBlank() && this.transportUrl.isNullOrBlank() && this.manifest == null &&
        addonId != "opensubtitles"
    ) return null
    return Addon(
        id = addonId,
        name = addonName,
        version = addonVersion,
        description = this.description.orEmpty(),
        isInstalled = this.isInstalled ?: true,
        isEnabled = this.isEnabled ?: this.enabled ?: true,
        type = this.type ?: AddonType.CUSTOM,
        runtimeKind = this.runtimeKind ?: RuntimeKind.STREMIO,
        installSource = this.installSource ?: AddonInstallSource.DIRECT_URL,
        url = addonUrl,
        logo = this.logo,
        manifest = this.manifest?.toManifest(fallbackId = addonId, fallbackName = addonName),
        transportUrl = this.transportUrl,
        configureUrl = this.configureUrl,
        setupUpdatedAt = this.setupUpdatedAt ?: 0L,
        metadataUpdatedAt = this.metadataUpdatedAt ?: 0L
    )
}

/** One addon entry, or null when it is unusable. Never throws. */
internal fun parseAddonEntry(gson: Gson, element: JsonElement?): Addon? {
    if (element == null || !element.isJsonObject) return null
    return runCatching { gson.fromJson(element, StoredAddonPayload::class.java)?.toAddonOrNull() }.getOrNull()
}

/**
 * Parses a JSON array of addons entry by entry, keeping the last entry per id.
 * Returns null only when [json] is not a JSON array at all.
 */
internal fun parseAddonListJson(gson: Gson, json: String?): List<Addon>? {
    if (json.isNullOrBlank()) return null
    val array = runCatching { JsonParser.parseString(json) }.getOrNull()
        ?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
    return array.mapNotNull { parseAddonEntry(gson, it) }
        .fold(LinkedHashMap<String, Addon>()) { acc, addon -> acc[addon.id] = addon; acc }
        .values.toList()
}

/** Parses `addonsByProfile` ({ profileId: [addon, …] }) entry by entry. */
internal fun parseAddonsByProfileJson(gson: Gson, json: String?): Map<String, List<Addon>> {
    if (json.isNullOrBlank()) return emptyMap()
    val obj = runCatching { JsonParser.parseString(json) }.getOrNull()
        ?.takeIf { it.isJsonObject }?.asJsonObject ?: return emptyMap()
    return obj.entrySet().associate { (profileId, value) ->
        profileId to (parseAddonListJson(gson, value.toString()) ?: emptyList())
    }
}

/** A manifest object from the sync document, or null when it is unusable. Never throws. */
internal fun parseAddonManifestJson(gson: Gson, json: String?): AddonManifest? {
    if (json.isNullOrBlank()) return null
    return runCatching {
        gson.fromJson(json, ManifestPayload::class.java)?.toManifest()
    }.getOrNull()?.takeIf { it.id.isNotBlank() }
}

package com.arflix.tv.data.repository

import com.arflix.tv.data.api.LenientIntAdapter
import com.arflix.tv.data.api.LenientStringAdapter
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import kotlin.jvm.Transient

internal data class XtreamCredentials(
    val baseUrl: String,
    val username: String,
    val password: String
)

internal data class XtreamLiveCategory(
    @SerializedName("category_id") val categoryId: String? = null,
    @SerializedName("category_name") val categoryName: String? = null
)

internal data class XtreamLiveStream(
    @SerializedName("stream_id") @JsonAdapter(LenientIntAdapter::class) val streamId: Int? = null,
    @SerializedName("num") val providerNumber: String? = null,
    val name: String? = null,
    @SerializedName("stream_icon") val streamIcon: String? = null,
    @SerializedName("epg_channel_id") val epgChannelId: String? = null,
    @SerializedName("category_id") val categoryId: String? = null,
    @SerializedName("container_extension") val containerExtension: String? = null,
    @SerializedName("tv_archive") @JsonAdapter(LenientIntAdapter::class) val tvArchive: Int? = null,
    @SerializedName("tv_archive_duration") @JsonAdapter(LenientIntAdapter::class) val tvArchiveDuration: Int? = null
)

// Lenient field adapters: one oddly typed entry must not empty a provider's whole library.
internal data class XtreamVodStream(
    @SerializedName("stream_id") @JsonAdapter(LenientIntAdapter::class) val streamId: Int? = null,
    @SerializedName("name") @JsonAdapter(LenientStringAdapter::class) val name: String? = null,
    @SerializedName("year") @JsonAdapter(LenientStringAdapter::class) val year: String? = null,
    @SerializedName("container_extension") @JsonAdapter(LenientStringAdapter::class) val containerExtension: String? = null,
    @SerializedName(value = "imdb", alternate = ["imdb_id", "imdbid"]) @JsonAdapter(LenientStringAdapter::class) val imdb: String? = null,
    @SerializedName(value = "tmdb", alternate = ["tmdb_id", "tmdbid"]) @JsonAdapter(LenientStringAdapter::class) val tmdb: String? = null,
    @SerializedName("category_id") @JsonAdapter(LenientStringAdapter::class) val categoryId: String? = null,
    @SerializedName("added") @JsonAdapter(LenientStringAdapter::class) val added: String? = null
)

internal data class XtreamSeriesItem(
    @SerializedName(value = "series_id", alternate = ["seriesid", "id"]) @JsonAdapter(LenientIntAdapter::class) val seriesId: Int? = null,
    @SerializedName("name") @JsonAdapter(LenientStringAdapter::class) val name: String? = null,
    @SerializedName("year") @JsonAdapter(LenientStringAdapter::class) val year: String? = null,
    @SerializedName(value = "imdb", alternate = ["imdb_id", "imdbid"]) @JsonAdapter(LenientStringAdapter::class) val imdb: String? = null,
    @SerializedName(value = "tmdb", alternate = ["tmdb_id", "tmdbid"]) @JsonAdapter(LenientStringAdapter::class) val tmdb: String? = null,
    @SerializedName("category_id") @JsonAdapter(LenientStringAdapter::class) val categoryId: String? = null,
    @SerializedName("last_modified") @JsonAdapter(LenientStringAdapter::class) val lastModified: String? = null
)

internal data class XtreamSeriesEpisode(
    val id: Int,
    val season: Int,
    val episode: Int,
    val title: String,
    val containerExtension: String?
)

/**
 * An Xtream provider together with the name the user typed for it in the
 * settings. [XtreamCredentials] deliberately carries only host and login -
 * it is a cache key and a request builder - so the playlist name, the only
 * thing that tells two providers apart on screen, used to be dropped the
 * moment credentials were resolved. It is kept beside them instead.
 */
internal data class XtreamVodProvider(
    val creds: XtreamCredentials,
    val name: String,
    val sourceId: String
)

// ── Disk cache helpers for Xtream VOD / Series catalogs ──────────────
// Persists catalogs to JSON files so they survive app restarts, avoiding
// 15-28 s re-downloads on cold start for large providers.

internal data class XtreamDiskCache<T>(val savedAtMs: Long, val items: List<T>)

// ── Xtream Short EPG (instant loading) ─────────────────────────────

/**
 * Data class for a single EPG listing returned by the Xtream short EPG APIs.
 * Fields like `title` and `description` are base64-encoded by the server.
 */
internal data class XtreamEpgListing(
    val id: String? = null,
    @SerializedName("epg_id") val epgId: String? = null,
    val title: String? = null,
    val lang: String? = null,
    val start: String? = null,
    val end: String? = null,
    val description: String? = null,
    @SerializedName("channel_id") val channelId: String? = null,
    @SerializedName("start_timestamp") val startTimestamp: String? = null,
    @SerializedName("stop_timestamp") val stopTimestamp: String? = null,
    @SerializedName("stream_id") val streamId: String? = null,
    @SerializedName("has_archive") @JsonAdapter(LenientIntAdapter::class) val hasArchive: Int? = null,
    // Memoized window millis. @Transient so Gson ignores them; data class
    // copy() still carries them, so trim-then-build resolves timestamps
    // once per listing instead of twice (250k+ listings per full fetch).
    @Transient val resolvedStartMs: Long? = null,
    @Transient val resolvedStopMs: Long? = null
)

internal data class XtreamEpgResponse(
    @SerializedName("epg_listings") val epgListings: List<XtreamEpgListing>? = null
)

// ── Private wire models for categories ──────────────────────────────────

internal data class XtreamVodCategoryWire(
    @SerializedName("category_id") @JsonAdapter(LenientStringAdapter::class) val categoryId: String? = null,
    @SerializedName("category_name") @JsonAdapter(LenientStringAdapter::class) val categoryName: String? = null
)

internal data class XtreamSeriesCategoryWire(
    @SerializedName("category_id") @JsonAdapter(LenientStringAdapter::class) val categoryId: String? = null,
    @SerializedName("category_name") @JsonAdapter(LenientStringAdapter::class) val categoryName: String? = null
)

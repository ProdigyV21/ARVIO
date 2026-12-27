package com.arflix.tv.data.model

import androidx.compose.runtime.Immutable
import java.io.Serializable

/**
 * Media item - represents a movie or TV show
 * Matches webapp's MediaItem type
 */
@Immutable
data class MediaItem(
    val id: Int,
    val title: String,
    val subtitle: String = "",
    val overview: String = "",
    val year: String = "",
    val releaseDate: String? = null,
    val rating: String = "",
    // Age certification, already labelled for display ("FSK 16", "R", "US · R").
    // Null when TMDB has none for the content country or the US fallback.
    val contentRating: String? = null,
    val duration: String = "",
    val imdbRating: String = "",
    val tmdbRating: String = "",
    val mediaType: MediaType = MediaType.MOVIE,
    val image: String = "",
    val backdrop: String? = null,
    // Episode-specific landscape artwork for Continue Watching cards. Keeping
    // it separate prevents episode stills from replacing series hero artwork.
    val episodeStill: String? = null,
    val progress: Int = 0,
    val isWatched: Boolean = false,
    val traktId: Int? = null,
    val badge: String? = null,
    val genreIds: List<Int> = emptyList(),
    val originalLanguage: String? = null,
    // The native TMDB name, kept next to the localized [title] because some
    // providers list a title only under its original name. Null when TMDB has
    // none, and null on items restored from an older JSON cache - every reader
    // must treat it as "unknown", never as "same as the title".
    val originalTitle: String? = null,
    val primaryNetworkLogo: String? = null,
    val isOngoing: Boolean = false,
    // Aired episodes and how many of them are watched (Continue Watching, trackers).
    val totalEpisodes: Int? = null,
    val watchedEpisodes: Int? = null,
    // Regular seasons of a series, without specials. Null until its details load, and on items
    // cached before it existed.
    val seasonCount: Int? = null,
    val nextEpisode: NextEpisode? = null,
    // Additional movie-specific fields
    val budget: Long? = null,
    val revenue: Long? = null,
    // Studios (movies) or networks (series) from the title's TMDB details, comma-joined.
    // Null until details load, and on items cached before it existed.
    val studio: String? = null,
    // Year a finished series last aired; null for movies and running series.
    val endYear: String? = null,
    // The series' first TV network logo from TMDB (not a streaming provider's). Null for movies.
    val networkLogo: String? = null,
    // TV show status
    val status: String? = null, // "Returning Series", "Ended", "Canceled"
    val collectionGroup: CollectionGroupKind? = null,
    val collectionTileShape: CollectionTileShape? = null,
    val collectionHideTitle: Boolean = false,
    // Character name (for person filmography / known for)
    val character: String = "",
    // Popularity score from TMDB (higher = more mainstream content)
    val popularity: Float = 0f,
    // Source-specific added timestamp, used for exact newest-first watchlist ordering.
    val addedAt: Long = 0L,
    // Explicit source order when a remote list already gives the correct order.
    val sourceOrder: Int = Int.MAX_VALUE,
    // Placeholder card - shows skeleton loading animation
    val isPlaceholder: Boolean = false,
    // Continue Watching: whole minutes left in the current movie/episode; null under a minute.
    // The card words it in the user's language, long or short for its width.
    val timeRemainingMinutes: Int? = null,
    // Continue Watching: true only when progress represents current movie/episode playback.
    val showPlaybackProgress: Boolean = true,
    // Native home-server identity. The TMDB id remains `id` when available;
    // unmatched server items use a stable negative id and still render/open.
    val isHomeServer: Boolean = false,
    val homeServerItemId: String? = null,
    val homeServerSourceRef: String? = null,
    val homeServerProvider: String? = null,
    val homeServerImdbId: String? = null,
    // Native addon identity: an addon catalog item with no TMDB/IMDb id whose addon serves
    // its own metadata (e.g. a broadcaster VOD addon). `id` is then a stable negative
    // number; details, episodes and streams come from the addon by this id.
    val addonNativeId: String? = null,
    val addonNativeAddonId: String? = null,
    // The addon's own type for that id ("Podcasts", "tv"); its /meta and /stream route by it.
    val addonNativeType: String? = null,
) : Serializable {
    val isAddonNative: Boolean get() = !addonNativeId.isNullOrBlank()

    /** True when the item can be opened: it has a TMDB id or is a native addon item. */
    val hasOpenableId: Boolean get() = id > 0 || (id < 0 && isAddonNative)
}

enum class MediaType {
    @com.google.gson.annotations.SerializedName(value = "MOVIE", alternate = ["movie"])
    MOVIE,
    @com.google.gson.annotations.SerializedName(value = "TV", alternate = ["tv"])
    TV
}

/**
 * Next episode to watch
 */
@Immutable
data class NextEpisode(
    val id: Int,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String = "",
    // Presentation numbers can differ from the canonical episode used for playback (anime).
    val displaySeason: Int? = null,
    val displayEpisode: Int? = null
) : Serializable

/**
 * Episode details
 */
@Immutable
data class EpisodeIdentity(
    val displaySeason: Int,
    val displayEpisode: Int,
    val tmdbSeason: Int,
    val tmdbEpisode: Int,
    val kitsuId: Int? = null,
    val kitsuEpisode: Int? = null,
    val armEpisodeId: Int? = null
) : Serializable {
    val kitsuQuery: String?
        get() = kitsuId?.let { id -> kitsuEpisode?.let { episode -> "kitsu:$id:$episode" } }

    companion object {
        fun canonical(season: Int, episode: Int) = EpisodeIdentity(
            displaySeason = season,
            displayEpisode = episode,
            tmdbSeason = season,
            tmdbEpisode = episode
        )
    }
}

@Immutable
data class Episode(
    val id: Int,
    val episodeNumber: Int,
    val seasonNumber: Int,
    val name: String,
    val overview: String = "",
    val stillPath: String? = null,
    val voteAverage: Float = 0f,
    val imdbRating: String = "",
    val runtime: Int = 0,
    val airDate: String = "",
    val isWatched: Boolean = false,
    /** Single source of truth for display, TMDB and anime-provider coordinates. */
    val identity: EpisodeIdentity = EpisodeIdentity.canonical(seasonNumber, episodeNumber)
) : Serializable {
    val tmdbSeasonNumber: Int get() = identity.tmdbSeason
    val tmdbEpisodeNumber: Int get() = identity.tmdbEpisode
    val kitsuId: Int? get() = identity.kitsuId
    val kitsuEpisodeNumber: Int? get() = identity.kitsuEpisode
}

/**
 * Cast member
 */
@Immutable
data class CastMember(
    val id: Int,
    val name: String,
    val character: String = "",
    val profilePath: String? = null
) : Serializable

/**
 * Community review shown on details pages. Parts of [content] and [translation] can sit between
 * `[spoiler]` and `[/spoiler]`; they stay hidden until the person asks for them.
 */
@Immutable
data class Review(
    val id: String,
    val author: String,
    val authorUsername: String = "",
    val content: String,
    /** 1 to 10, or null when the writer gave none. */
    val rating: Float? = null,
    val createdAt: String = "",
    val likes: Int = 0,
    /** Two-letter code of the language [content] is written in; blank when unknown. */
    val language: String = "",
    /** The writer marked the whole review as a spoiler. */
    val isSpoiler: Boolean = false,
    /** [content] in the app's language, when it was written in another one. */
    val translation: String? = null
) : Serializable

/** How people rated a title: [distribution] holds the number of votes for 1 up to 10. */
@Immutable
data class ReviewSummary(
    val votes: Int,
    val positivePercent: Int,
    val distribution: List<Int>
)

/** The reviews of a title or of one episode, with what stands above them. */
@Immutable
data class ReviewPage(
    val reviews: List<Review> = emptyList(),
    val summary: ReviewSummary? = null,
    val liked: List<String> = emptyList(),
    val criticised: List<String> = emptyList(),
    /** Some of it is not in the app's language yet and can be translated. */
    val canTranslate: Boolean = false
)

/**
 * Person details (for cast modal)
 */
@Immutable
data class PersonDetails(
    val id: Int,
    val name: String,
    val biography: String = "",
    val placeOfBirth: String? = null,
    val birthday: String? = null,
    val profilePath: String? = null,
    val knownFor: List<MediaItem> = emptyList()
) : Serializable

/**
 * Category/Row of media items
 */
@Immutable
data class Category(
    val id: String,
    val title: String,
    val items: List<MediaItem>
) : Serializable

fun Category.isPortrait(globalPosterMode: Boolean): Boolean {
    val isCollectionRow = id.startsWith("collection_row_")
    return if (isCollectionRow) {
        items.firstOrNull()?.collectionTileShape == CollectionTileShape.POSTER
    } else {
        globalPosterMode
    }
}

/**
 * Stream source from addons - enhanced with behavior hints.
 *
 * Marked @Immutable so Compose can skip recomposition on stable list renders
 * in the source picker. All fields are read-only primitives or nested
 * immutable types (StreamBehaviorHints is also @Immutable; subtitles/sources
 * lists are constructed once and treated as immutable by convention).
 */
@Immutable
data class StreamSource(
    val source: String,
    val addonName: String,
    val addonId: String = "",
    val quality: String,
    val size: String,
    val sizeBytes: Long? = null,
    val url: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val behaviorHints: StreamBehaviorHints? = null,
    val subtitles: List<Subtitle> = emptyList(),
    // Stremio "sources" are commonly tracker URLs. Keeping them helps P2P playback (TorrServer) work
    // across more addons.
    val sources: List<String> = emptyList(),
    val description: String? = null,
    // Raw Stremio "name" field (e.g. AIOStreams' "2160p (4k) [TB]\nRemux\nExtended"). Carries
    // clean, delimited quality tags that garbage filenames run together ("4Kremux") — used for
    // chip/label detection in the source menu.
    val rawLabel: String? = null,
    // Original Stremio title. Some addons use it for source/indexer details
    // that are intentionally separate from behaviorHints.filename.
    val addonTitle: String? = null,
    // Explicit source metadata only; discovery is deferred until a preview is requested.
    val preview: StreamPreviewMetadata? = null,
    // Ephemeral resolved YouTube tracks, never persisted as collection URLs.
    val youTubeAudioUrl: String? = null,
    val youTubeFallbackUrl: String? = null,
    // The playlist or portal an IPTV VOD source came from; the URL that plays can't tell.
    val iptvSourceId: String? = null,
    // Jellyfin/Emby/Plex only: what the player reports to the server so the play shows as a session.
    val homeServerSession: HomeServerPlaybackSession? = null
) : Serializable

enum class StreamPreviewKind { JELLYFIN, PLEX, EMBY, WEBVTT, IMAGE_HLS, BIF }

/**
 * Identifies existing source-owned images, never a request to generate them. Server/item/version
 * and account scope must survive playback URL rotation. Generic tracks must be explicitly supplied;
 * no addon storyboard convention is inferred. Headers are secrets, not cache-key material.
 */
@Immutable
data class StreamPreviewMetadata(
    val kind: StreamPreviewKind,
    val serverId: String = "",
    val accountId: String = "",
    val itemId: String = "",
    val mediaSourceId: String = "",
    val mediaVersion: String = "",
    val mediaETag: String = "",
    val serverUrl: String? = null,
    val manifestUrl: String? = null,
    val userId: String = "",
    val headers: Map<String, String> = emptyMap(),
    val durationMs: Long = 0L,
    // Original media time = player time + offset. Resume alone does not change this offset.
    val timelineOffsetMs: Long = 0L
) : Serializable

/**
 * A Jellyfin/Emby/Plex stream as the server knows it. The player reports start, progress and stop
 * with these ids (Jellyfin/Emby POST /Sessions/Playing..., Plex /:/timeline), so the play shows in
 * the server's dashboard and in tools that read its sessions. Headers carry the user's token: never log or persist them.
 */
@Immutable
data class HomeServerPlaybackSession(
    val serverUrl: String,
    // Plex reports through GET /:/timeline instead of the Jellyfin/Emby /Sessions/Playing calls.
    val isPlex: Boolean = false,
    val itemId: String,
    val mediaSourceId: String,
    val playSessionId: String,
    val playMethod: String,
    val headers: Map<String, String> = emptyMap()
) : Serializable

/**
 * Stream behavior hints - all primitive / immutable fields, safe for
 * @Immutable so it composes stably inside a StreamSource list.
 */
@Immutable
data class StreamBehaviorHints(
    val notWebReady: Boolean = false,
    val cached: Boolean? = null,
    val bingeGroup: String? = null,
    val countryWhitelist: List<String>? = null,
    val proxyHeaders: ProxyHeaders? = null,
    val videoHash: String? = null,
    val videoSize: Long? = null,
    val filename: String? = null,
    val provider: String? = null,
    val providerCode: String? = null,
    val sourceLabel: String? = null,
    val indexer: String? = null,
    val indexerCode: String? = null,
    val language: String? = null
) : Serializable

data class ProxyHeaders(
    val request: Map<String, String>? = null,
    val response: Map<String, String>? = null
) : Serializable

/**
 * Subtitle track
 */
data class Subtitle(
    val id: String,
    val url: String,
    val lang: String,
    val label: String,
    val provider: String = "",
    val isEmbedded: Boolean = false,
    val groupIndex: Int? = null,
    val trackIndex: Int? = null,
    val isForced: Boolean = false,
    // True only when the CONTAINER marked the track forced (C.SELECTION_FLAG_FORCED).
    // [isForced] is deliberately broader — it also trusts a "forced" name hint — so the two
    // must stay separate: a genuinely flagged track outranks one that merely says "forced".
    // Addon subtitles never carry the flag, so this is false for all of them.
    val hasForcedFlag: Boolean = false,
    // True for image-based subtitle tracks (PGS/VOBSUB/DVB). These carry no text and
    // therefore cannot be used as an AI translation source.
    val isBitmap: Boolean = false,
) : Serializable

/**
 * Stremio Addon Manifest - full support for any Stremio addon
 * Based on: https://github.com/Stremio/stremio-addon-sdk/blob/master/docs/api/responses/manifest.md
 */
data class AddonManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val logo: String? = null,
    val background: String? = null,
    val types: List<String> = emptyList(),         // ["movie", "series", "channel", "tv"]
    val resources: List<AddonResource> = emptyList(),
    val catalogs: List<AddonCatalog> = emptyList(),
    val idPrefixes: List<String>? = null,          // ["tt"] for IMDB, ["kitsu:"] for Kitsu
    val behaviorHints: AddonBehaviorHints? = null
) : Serializable

/**
 * Addon resource descriptor
 */
data class AddonResource(
    val name: String,                              // "stream", "meta", "catalog", "subtitles"
    val types: List<String> = emptyList(),         // ["movie", "series"]
    val idPrefixes: List<String>? = null           // ID prefix filter
) : Serializable

/**
 * Addon catalog descriptor
 */
data class AddonCatalog(
    val type: String,                              // "movie", "series"
    val id: String,                                // catalog ID
    val name: String = "",
    val genres: List<String>? = null,
    val extra: List<AddonCatalogExtra>? = null,
    val clientDelegate: String? = null,
    val clientFilter: String? = null
) : Serializable

data class AddonCatalogExtra(
    val name: String,                              // "search", "genre", "skip"
    val isRequired: Boolean = false,
    val options: List<String>? = null
) : Serializable

data class AddonBehaviorHints(
    val adult: Boolean = false,
    val p2p: Boolean = false,
    val configurable: Boolean = false,
    val configurationRequired: Boolean = false
) : Serializable

/**
 * Installed addon with manifest data
 */
data class Addon(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val isInstalled: Boolean,
    val isEnabled: Boolean = true,
    val type: AddonType,
    val runtimeKind: RuntimeKind = RuntimeKind.STREMIO,
    val installSource: AddonInstallSource = AddonInstallSource.DIRECT_URL,
    val url: String? = null,
    val logo: String? = null,
    val manifest: AddonManifest? = null,           // Full manifest for advanced filtering
    val transportUrl: String? = null,              // Base URL for API calls (without manifest.json)
    // The addon's own settings page. Kept separately from the manifest because a configured
    // addon usually stops advertising `configurable` (see AddonSetup.kt).
    val configureUrl: String? = null,
    val setupUpdatedAt: Long = 0L,
    val metadataUpdatedAt: Long = 0L
)

enum class AddonType {
    OFFICIAL, COMMUNITY, SUBTITLE, METADATA, CUSTOM
}

enum class RuntimeKind {
    STREMIO, TELEGRAM
}

enum class AddonInstallSource {
    DIRECT_URL
}

/**
 * Stream fetch result with addon info for callback-based fetching
 */
data class AddonStreamResult(
    val streams: List<StreamSource>,
    val addonId: String,
    val addonName: String,
    val error: Exception? = null
) : Serializable

/**
 * Quality filter entry - device-scoped regex patterns to exclude quality tiers.
 * These filters apply to ALL profiles on this device (e.g., 1080p TV always excludes 4K)
 * regardless of which profile is logged in. This ensures device capabilities limit quality,
 * not user profiles.
 *
 * Example: 1080p TV with regex "4K|2160p" excludes 4K streams for all users
 */
@Immutable
data class QualityFilterConfig(
    val id: String = "", // UUID for unique identification
    val deviceName: String = "", // Display name (e.g., "Living Room TV", "Bedroom Fire TV")
    val regexPattern: String = "", // Regex pattern to EXCLUDE matching qualities (e.g., "4K|2160p")
    val enabled: Boolean = true, // Enable/disable filter without deleting
    val createdAt: Long = System.currentTimeMillis()
) : Serializable

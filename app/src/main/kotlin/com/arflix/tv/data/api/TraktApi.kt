package com.arflix.tv.data.api

import com.arflix.tv.util.Constants
import com.google.gson.annotations.SerializedName
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.Response

/**
 * Trakt.tv API interface
 */
interface TraktApi {

    /** Public episode metadata; no tracking account is required. */
    @GET("shows/{id}/seasons/{season}")
    suspend fun getCalendarSeasonEpisodes(
        @Header("trakt-api-key") clientId: String,
        @Path("id") showId: Int,
        @Path("season") season: Int,
        @Header("trakt-api-version") version: String = "2",
        @Query("extended") extended: String = "full"
    ): List<TraktCalendarEpisode>

    // ========== Authentication ==========

    @POST(Constants.TRAKT_AUTH_URL + "oauth/device/code")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getDeviceCode(
        @Body request: DeviceCodeRequest
    ): TraktDeviceCode

    @POST(Constants.TRAKT_AUTH_URL + "oauth/device/token")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun pollToken(
        @Body request: TokenPollRequest
    ): TraktToken

    @POST(Constants.TRAKT_AUTH_URL + "oauth/token")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun refreshToken(
        @Body request: RefreshTokenRequest
    ): TraktToken

    // ========== Sync ==========

    @GET("sync/last_activities")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getLastActivities(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2"
    ): TraktLastActivities

    @GET("sync/watched/movies")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getWatchedMovies(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("page") page: Int? = null,
        @Query("limit") limit: Int? = null,
        @Query("extended") extended: String? = null
    ): List<TraktWatchedMovie>

    @GET("sync/watched/shows")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getWatchedShows(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("page") page: Int? = null,
        @Query("limit") limit: Int? = null,
        @Query("extended") extended: String? = null
    ): List<TraktWatchedShow>

    @GET("sync/playback")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getPlaybackProgress(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("type") type: String? = null,
        @Query("page") page: Int? = null,
        @Query("limit") limit: Int? = null,
        @Query("extended") extended: String? = null
    ): List<TraktPlaybackItem>

    /**
     * What this account is scrobbling right now. Trakt moves an item out of
     * sync/playback for the whole duration of a scrobble session, so this is the
     * only place an actively-playing title can be read from. Returns 204 with an
     * empty body when nothing is playing, hence the raw [retrofit2.Response].
     */
    @GET("users/me/watching")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getWatchingNow(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("extended") extended: String? = null
    ): retrofit2.Response<TraktWatchingItem>

    @DELETE("sync/playback/{id}")
    suspend fun removePlaybackItem(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("id") id: Long
    )

    @POST("sync/history")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun addToHistory(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktHistoryBody
    ): TraktSyncResponse

    @POST("sync/history/remove")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun removeFromHistory(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktHistoryBody
    ): TraktSyncResponse

    @POST("scrobble/start")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun scrobbleStart(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktScrobbleBody
    ): TraktScrobbleResponse

    @POST("scrobble/pause")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun scrobblePause(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktScrobbleBody
    ): TraktScrobbleResponse

    @POST("scrobble/stop")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun scrobbleStop(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktScrobbleBody
    ): TraktScrobbleResponse

    // ========== Search ==========

    @GET("search/tmdb/{id}")
    suspend fun searchByTmdb(
        @Header("trakt-api-key") clientId: String,
        @Path("id") tmdbId: Int,
        @Query("type") type: String
    ): List<TraktSearchResult>

    @GET("search/list")
    suspend fun searchLists(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("query") query: String,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20,
        @Query("extended") extended: String = "full"
    ): List<TraktListSearchResult>

    // ========== Collection ==========

    @GET("sync/collection/movies")
    suspend fun getCollectionMovies(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("extended") extended: String = "full"
    ): List<TraktCollectionMovie>

    @GET("sync/collection/shows")
    suspend fun getCollectionShows(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("extended") extended: String = "full"
    ): List<TraktCollectionShow>

    @POST("sync/collection")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun addToCollection(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktCollectionBody
    ): TraktSyncResponse

    @POST("sync/collection/remove")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun removeFromCollection(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktCollectionBody
    ): TraktSyncResponse

    // ========== Ratings ==========

    @GET("sync/ratings/movies")
    suspend fun getRatingsMovies(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2"
    ): List<TraktRatingItem>

    @GET("sync/ratings/shows")
    suspend fun getRatingsShows(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2"
    ): List<TraktRatingItem>

    @GET("sync/ratings/episodes")
    suspend fun getRatingsEpisodes(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2"
    ): List<TraktRatingItem>

    @POST("sync/ratings")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun addRating(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktRatingBody
    ): TraktSyncResponse

    @POST("sync/ratings/remove")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun removeRating(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktRatingBody
    ): TraktSyncResponse

    // ========== Comments ==========

    @GET("movies/{id}/comments/{sort}")
    suspend fun getMovieComments(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("id") movieId: String,
        @Path("sort") sort: String = "newest",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 10
    ): List<TraktComment>

    @GET("shows/{id}/comments/{sort}")
    suspend fun getShowComments(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("id") showId: String,
        @Path("sort") sort: String = "newest",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 10
    ): List<TraktComment>

    @GET("shows/{id}/seasons/{season}/comments/{sort}")
    suspend fun getSeasonComments(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("id") showId: String,
        @Path("season") season: Int,
        @Path("sort") sort: String = "newest",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 10
    ): List<TraktComment>

    @GET("shows/{id}/seasons/{season}/episodes/{episode}/comments/{sort}")
    suspend fun getEpisodeComments(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("id") showId: String,
        @Path("season") season: Int,
        @Path("episode") episode: Int,
        @Path("sort") sort: String = "newest",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 10
    ): List<TraktComment>

    // ========== History ==========

    @GET("users/me/history/movies")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getHistoryMovies(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20,
        @Query("start_at") startAt: String? = null
    ): List<TraktHistoryItem>

    @GET("users/me/history/episodes")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getHistoryEpisodes(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 20,
        @Query("start_at") startAt: String? = null
    ): List<TraktHistoryItem>

    @POST("sync/history/remove")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun removeFromHistoryByIds(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktHistoryRemoveBody
    ): TraktSyncResponse

    // ========== Watchlist ==========

    @GET("users/me/watchlist")
    suspend fun getWatchlist(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("type") type: String? = null,
        @Query("extended") extended: String = "full"
    ): List<TraktWatchlistItem>

    @GET("users/me/watchlist")
    suspend fun getWatchlistPage(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("type") type: String? = null,
        @Query("extended") extended: String = "full",
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): Response<List<TraktWatchlistItem>>

    @GET("users/me/watchlist/{type}/added")
    suspend fun getWatchlistAddedPage(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("type") type: String,
        @Query("extended") extended: String = "full",
        @Query("page") page: Int,
        @Query("limit") limit: Int
    ): Response<List<TraktWatchlistItem>>

    @POST("sync/watchlist")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun addToWatchlist(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktWatchlistBody
    ): TraktSyncResponse

    @POST("sync/watchlist/remove")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun removeFromWatchlist(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Body body: TraktWatchlistBody
    ): TraktSyncResponse

    // ========== Up Next ==========

    @GET("shows/{id}/progress/watched")
    suspend fun getShowProgress(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("id") showId: String,
        @Query("hidden") hidden: String = "false",
        @Query("specials") specials: String = "false",
        @Query("count_specials") countSpecials: String = "false"
    ): TraktShowProgress

    // ========== Hidden Items ==========

    @GET("users/hidden/progress_watched")
    suspend fun getHiddenProgressShows(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("type") type: String = "show",
        @Query("limit") limit: Int = 100,
        @Query("page") page: Int? = null
    ): List<TraktHiddenItem>

    @GET("users/hidden/dropped")
    suspend fun getDroppedShows(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Query("type") type: String = "show",
        @Query("limit") limit: Int = 100,
        @Query("page") page: Int? = null
    ): List<TraktHiddenItem>

    // ========== Anime (Custom Lists) ==========

    @GET("lists/anime-streaming/anime-trending/items")
    suspend fun getTrendingAnime(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2"
    ): List<TraktListItem>

    // ========== Public Lists ==========

    @GET("users/me/lists")
    suspend fun getMyLists(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2"
    ): List<TraktSearchList>

    /** Adds titles to one of the user's own lists; same body shape as the watchlist. */
    @POST("users/me/lists/{listId}/items")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun addToMyList(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("listId") listId: String,
        @Body body: TraktWatchlistBody
    ): TraktSyncResponse

    @POST("users/me/lists/{listId}/items/remove")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun removeFromMyList(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("listId") listId: String,
        @Body body: TraktWatchlistBody
    ): TraktSyncResponse

    @GET("users/me/lists/{listId}/items/{type}")
    suspend fun getMyListItems(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("listId") listId: String,
        @Path("type") type: String,
        @Query("extended") extended: String = "full",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 100
    ): List<TraktPublicListItem>

    @GET("users/{username}/lists/{listId}")
    suspend fun getUserListSummary(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("username") username: String,
        @Path("listId") listId: String
    ): TraktPublicListSummary

    @GET("users/{username}/lists/{listId}/items/{type}")
    suspend fun getUserListItems(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("username") username: String,
        @Path("listId") listId: String,
        @Path("type") type: String,
        @Query("extended") extended: String = "full",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 100,
        /** See listFreshnessMarker: keeps a day-long cache lifetime from hiding list edits. */
        @Query("_") freshness: Long? = null
    ): List<TraktPublicListItem>

    @GET("lists/{listId}")
    suspend fun getListSummary(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("listId") listId: String
    ): TraktPublicListSummary

    @GET("lists/{listId}/items/{type}")
    suspend fun getListItems(
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2",
        @Path("listId") listId: String,
        @Path("type") type: String,
        @Query("extended") extended: String = "full",
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 100,
        /** See listFreshnessMarker: keeps a day-long cache lifetime from hiding list edits. */
        @Query("_") freshness: Long? = null
    ): List<TraktPublicListItem>

    // ========== User Profile ==========

    @GET("users/me")
    @retrofit2.http.Headers("Content-Type: application/json")
    suspend fun getMe(
        @Header("Authorization") auth: String,
        @Header("trakt-api-key") clientId: String,
        @Header("trakt-api-version") version: String = "2"
    ): TraktUserProfile
}

// ========== Request Bodies ==========

data class DeviceCodeRequest(
    @SerializedName("client_id") val clientId: String
)

data class TokenPollRequest(
    @SerializedName("code") val code: String,
    @SerializedName("client_id") val clientId: String,
    @SerializedName("client_secret") val clientSecret: String
)

data class RefreshTokenRequest(
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("client_id") val clientId: String,
    /** Left out of the request while null. */
    @SerializedName("client_secret") val clientSecret: String? = null,
    @SerializedName("grant_type") val grantType: String = "refresh_token"
)

data class TraktHistoryBody(
    val movies: List<TraktMovieId>? = null,
    val shows: List<TraktHistoryShowWithSeasons>? = null,
    val episodes: List<TraktEpisodeId>? = null
)

// For adding shows/episodes to history
// - With seasons: marks specific episodes
// - Without seasons (null): marks entire show
data class TraktHistoryShowWithSeasons(
    val ids: TraktIds,
    val seasons: List<TraktHistorySeason>? = null
)

data class TraktHistorySeason(
    val number: Int,
    val episodes: List<TraktHistoryEpisodeNumber>
)

data class TraktHistoryEpisodeNumber(
    val number: Int
)

data class TraktWatchlistBody(
    val movies: List<TraktMovieId>? = null,
    val shows: List<TraktShowId>? = null
)

data class TraktScrobbleBody(
    val movie: TraktMovieId? = null,
    val episode: TraktEpisodeId? = null,
    val show: TraktShowId? = null,
    val progress: Float
)

data class TraktMovieId(
    val ids: TraktIds
)

data class TraktShowId(
    val ids: TraktIds
)

data class TraktEpisodeId(
    val ids: TraktIds? = null,
    val season: Int? = null,
    val number: Int? = null
)

data class TraktIds(
    val trakt: Int? = null,
    val tmdb: Int? = null,
    val tvdb: Int? = null,
    val imdb: String? = null,
    val slug: String? = null
)

// ========== Response Models ==========

data class TraktDeviceCode(
    @SerializedName("device_code") val deviceCode: String,
    @SerializedName("user_code") val userCode: String,
    @SerializedName("verification_url") val verificationUrl: String,
    @SerializedName("expires_in") val expiresIn: Int,
    val interval: Int
)

data class TraktToken(
    @SerializedName("access_token") val accessToken: String,
    @SerializedName("refresh_token") val refreshToken: String,
    @SerializedName("expires_in") val expiresIn: Int,
    @SerializedName("created_at") val createdAt: Long,
    @SerializedName("token_type") val tokenType: String
)

/**
 * Last activities response for incremental sync
 * Each timestamp indicates when that activity type was last updated
 */
data class TraktLastActivities(
    val all: String?, // Overall last activity
    val movies: TraktActivityTimestamps?,
    val episodes: TraktActivityTimestamps?,
    val shows: TraktShowActivityTimestamps?,
    val seasons: TraktActivityTimestamps?,
    val comments: TraktActivityTimestamps?,
    val lists: TraktActivityTimestamps?,
    val watchlist: TraktActivityTimestamps?,
    val favorites: TraktActivityTimestamps?,
    val recommendations: TraktActivityTimestamps?,
    val collaborations: TraktActivityTimestamps?,
    val account: TraktActivityTimestamps?,
    @SerializedName("saved_filters") val savedFilters: TraktActivityTimestamps?
)

data class TraktActivityTimestamps(
    @SerializedName("watched_at") val watchedAt: String? = null,
    @SerializedName("collected_at") val collectedAt: String? = null,
    @SerializedName("rated_at") val ratedAt: String? = null,
    @SerializedName("watchlisted_at") val watchlistedAt: String? = null,
    @SerializedName("favorited_at") val favoritedAt: String? = null,
    @SerializedName("commented_at") val commentedAt: String? = null,
    @SerializedName("paused_at") val pausedAt: String? = null,
    @SerializedName("hidden_at") val hiddenAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null
)

data class TraktShowActivityTimestamps(
    @SerializedName("watched_at") val watchedAt: String? = null,
    @SerializedName("collected_at") val collectedAt: String? = null,
    @SerializedName("rated_at") val ratedAt: String? = null,
    @SerializedName("watchlisted_at") val watchlistedAt: String? = null,
    @SerializedName("favorited_at") val favoritedAt: String? = null,
    @SerializedName("commented_at") val commentedAt: String? = null,
    @SerializedName("hidden_at") val hiddenAt: String? = null
)

data class TraktWatchedMovie(
    val plays: Int,
    @SerializedName("last_watched_at") val lastWatchedAt: String?,
    @SerializedName("last_updated_at") val lastUpdatedAt: String?,
    val movie: TraktMovieInfo
)

data class TraktWatchedShow(
    val plays: Int,
    @SerializedName("last_watched_at") val lastWatchedAt: String?,
    @SerializedName("last_updated_at") val lastUpdatedAt: String?,
    val show: TraktShowInfo,
    val seasons: List<TraktWatchedSeason>?
)

data class TraktWatchedSeason(
    val number: Int,
    val episodes: List<TraktWatchedEpisode>
)

data class TraktWatchedEpisode(
    val number: Int,
    val plays: Int,
    @SerializedName("last_watched_at") val lastWatchedAt: String?
)

data class TraktPlaybackItem(
    val id: Long,
    val progress: Float,
    @SerializedName("paused_at") val pausedAt: String?,
    val type: String,
    val movie: TraktMovieInfo?,
    val episode: TraktEpisodeInfo?,
    val show: TraktShowInfo?
)

data class TraktMovieInfo(
    val title: String,
    val year: Int?,
    val ids: TraktIds,
    /** Minutes; only populated with extended=full. */
    val runtime: Int? = null
)

/**
 * A live scrobble session. Trakt reports no progress here, only the window the
 * session covers: [startedAt] plus the title's runtime equals [expiresAt], so
 * the elapsed share of that window is the progress.
 */
data class TraktWatchingItem(
    @SerializedName("expires_at") val expiresAt: String?,
    @SerializedName("started_at") val startedAt: String?,
    val action: String?,
    val type: String?,
    val movie: TraktMovieInfo?,
    val episode: TraktEpisodeInfo?,
    val show: TraktShowInfo?
)

data class TraktCalendarEpisode(
    val season: Int = 0,
    val number: Int = 0,
    val title: String? = null,
    @SerializedName("first_aired") val firstAired: String? = null
)

data class TraktShowInfo(
    val title: String,
    val year: Int?,
    val ids: TraktIds
)

data class TraktHiddenItem(
    @SerializedName("hidden_at") val hiddenAt: String?,
    val type: String?,
    val show: TraktShowInfo?
)

data class TraktEpisodeInfo(
    val season: Int,
    val number: Int,
    val title: String?,
    val ids: TraktIds,
    /** Minutes; only populated with extended=full. */
    val runtime: Int? = null
)

data class TraktWatchlistItem(
    val rank: Int,
    @SerializedName("listed_at") val listedAt: String,
    val type: String,
    val movie: TraktMovieInfo?,
    val show: TraktShowInfo?
)

data class TraktShowProgress(
    val aired: Int,
    val completed: Int,
    @SerializedName("last_watched_at") val lastWatchedAt: String?,
    @SerializedName("reset_at") val resetAt: String?,
    @SerializedName("next_episode") val nextEpisode: TraktNextEpisode?,
    val seasons: List<TraktProgressSeason>?
)

data class TraktNextEpisode(
    val season: Int,
    val number: Int,
    val title: String?,
    val ids: TraktIds
)

data class TraktProgressSeason(
    val number: Int,
    val aired: Int,
    val completed: Int,
    val episodes: List<TraktProgressEpisode>?
)

data class TraktProgressEpisode(
    val number: Int,
    val completed: Boolean,
    @SerializedName("last_watched_at") val lastWatchedAt: String?
)

data class TraktListItem(
    val rank: Int,
    val type: String,
    val show: TraktShowInfo?
)

data class TraktPublicListSummary(
    val name: String,
    val description: String? = null
)

data class TraktPublicListItem(
    val rank: Int? = null,
    val type: String,
    val movie: TraktMovieInfo? = null,
    val show: TraktShowInfo? = null
)

data class TraktSyncResponse(
    val added: TraktSyncCounts?,
    val deleted: TraktSyncCounts?,
    val existing: TraktSyncCounts?,
    @SerializedName("not_found") val notFound: TraktSyncNotFound?
)

data class TraktSyncCounts(
    val movies: Int = 0,
    val shows: Int = 0,
    val episodes: Int = 0
)

data class TraktSyncNotFound(
    val movies: List<TraktMovieId>?,
    val shows: List<TraktShowId>?,
    val episodes: List<TraktEpisodeId>?
)

data class TraktScrobbleResponse(
    val id: Long,
    val action: String,
    val progress: Float,
    val movie: TraktMovieInfo?,
    val episode: TraktEpisodeInfo?,
    val show: TraktShowInfo?
)

// ========== Search Models ==========

data class TraktSearchResult(
    val type: String,
    val score: Float?,
    val movie: TraktMovieInfo?,
    val show: TraktShowInfo?
)

data class TraktListSearchResult(
    val type: String,
    val score: Float?,
    val list: TraktSearchList?
)

data class TraktSearchList(
    val name: String? = null,
    val description: String? = null,
    val privacy: String? = null,
    val type: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
    @SerializedName("item_count") val itemCount: Int? = null,
    val likes: Int? = null,
    val ids: TraktSearchListIds? = null,
    val user: TraktSearchListUser? = null,
    val images: TraktSearchListImages? = null
)

data class TraktSearchListIds(
    val trakt: Int? = null,
    val slug: String? = null
)

data class TraktSearchListUser(
    val username: String? = null,
    val name: String? = null,
    val ids: TraktSearchListUserIds? = null
)

data class TraktSearchListUserIds(
    val slug: String? = null,
    val trakt: Int? = null
)

data class TraktSearchListImages(
    val posters: List<String> = emptyList()
)

// ========== Collection Models ==========

data class TraktCollectionBody(
    val movies: List<TraktMovieId>? = null,
    val shows: List<TraktShowId>? = null
)

data class TraktCollectionMovie(
    @SerializedName("collected_at") val collectedAt: String?,
    @SerializedName("updated_at") val updatedAt: String?,
    val movie: TraktMovieInfo
)

data class TraktCollectionShow(
    @SerializedName("collected_at") val collectedAt: String?,
    @SerializedName("updated_at") val updatedAt: String?,
    val show: TraktShowInfo,
    val seasons: List<TraktCollectionSeason>?
)

data class TraktCollectionSeason(
    val number: Int,
    val episodes: List<TraktCollectionEpisode>
)

data class TraktCollectionEpisode(
    val number: Int,
    @SerializedName("collected_at") val collectedAt: String?
)

// ========== Rating Models ==========

data class TraktRatingBody(
    val movies: List<TraktRatingMovieItem>? = null,
    val shows: List<TraktRatingShowItem>? = null,
    val episodes: List<TraktRatingEpisodeItem>? = null
)

data class TraktRatingMovieItem(
    val rating: Int,
    @SerializedName("rated_at") val ratedAt: String? = null,
    val ids: TraktIds
)

data class TraktRatingShowItem(
    val rating: Int,
    @SerializedName("rated_at") val ratedAt: String? = null,
    val ids: TraktIds
)

data class TraktRatingEpisodeItem(
    val rating: Int,
    @SerializedName("rated_at") val ratedAt: String? = null,
    val ids: TraktIds? = null,
    val season: Int? = null,
    val number: Int? = null
)

data class TraktRatingItem(
    @SerializedName("rated_at") val ratedAt: String?,
    val rating: Int,
    val type: String,
    val movie: TraktMovieInfo?,
    val show: TraktShowInfo?,
    val episode: TraktEpisodeInfo?
)

// ========== Comment Models ==========

data class TraktComment(
    val id: Long,
    @SerializedName("parent_id") val parentId: Long?,
    val comment: String,
    val spoiler: Boolean,
    val review: Boolean,
    val replies: Int,
    val likes: Int,
    @SerializedName("user_stats") val userStats: TraktCommentUserStats?,
    @SerializedName("created_at") val createdAt: String,
    @SerializedName("updated_at") val updatedAt: String?,
    val user: TraktUser?
)

data class TraktCommentUserStats(
    val rating: Int?,
    @SerializedName("play_count") val playCount: Int?,
    @SerializedName("completed_count") val completedCount: Int?
)

data class TraktUser(
    val username: String,
    val private: Boolean,
    val name: String?,
    val vip: Boolean?,
    @SerializedName("vip_ep") val vipEp: Boolean?,
    val ids: TraktUserIds?
)

data class TraktUserIds(
    val slug: String?
)

// ========== History Models ==========

data class TraktHistoryItem(
    val id: Long,
    @SerializedName("watched_at") val watchedAt: String,
    val action: String,
    val type: String,
    val movie: TraktMovieInfo?,
    val show: TraktShowInfo?,
    val episode: TraktEpisodeInfo?
)

data class TraktHistoryRemoveBody(
    val ids: List<Long>? = null,
    val movies: List<TraktMovieId>? = null,
    val shows: List<TraktShowId>? = null,
    val episodes: List<TraktEpisodeId>? = null,
    val seasons: List<TraktSeasonId>? = null
)

data class TraktSeasonId(
    val ids: TraktIds? = null,
    val seasons: List<TraktSeasonNumber>? = null
)

data class TraktSeasonNumber(
    val number: Int,
    val episodes: List<TraktEpisodeNumber>? = null
)

data class TraktEpisodeNumber(
    val number: Int
)

// ========== Bulk Watch Models ==========

data class TraktBulkShowBody(
    val shows: List<TraktBulkShowItem>
)

data class TraktBulkShowItem(
    val ids: TraktIds,
    val seasons: List<TraktBulkSeasonItem>? = null
)

data class TraktBulkSeasonItem(
    val number: Int,
    val episodes: List<TraktBulkEpisodeItem>? = null
)

data class TraktBulkEpisodeItem(
    val number: Int,
    @SerializedName("watched_at") val watchedAt: String? = null
)

// ========== User Profile ==========

data class TraktUserProfile(
    val username: String? = null,
    val name: String? = null
)

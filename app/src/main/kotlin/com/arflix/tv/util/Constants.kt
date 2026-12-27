package com.arflix.tv.util

import com.arflix.tv.BuildConfig

/**
 * Application constants.
 *
 * API keys come from ignored local secrets or CI environment values, not from
 * committed source.
 */
object Constants {
    // Supabase - keys from BuildConfig (secrets.properties).
    val SUPABASE_URL: String get() = BuildConfig.SUPABASE_URL
    val SUPABASE_ANON_KEY: String get() = BuildConfig.SUPABASE_ANON_KEY
    val APP_ANON_KEY: String get() = BuildConfig.APP_ANON_KEY
    val NETLIFY_BACKEND_URL: String
        get() = BuildConfig.NETLIFY_BACKEND_URL.trim().trimEnd('/')
    val USE_NETLIFY_CLOUD_SYNC: Boolean
        get() = BuildConfig.ENABLE_NETLIFY_CLOUD_SYNC && (NETLIFY_BACKEND_URL.startsWith("https://") || NETLIFY_BACKEND_URL.startsWith("http://"))

    // Edge Function proxy URLs used by backend/proxy-capable flows.
    val TMDB_PROXY_URL: String get() = "$NETLIFY_BACKEND_URL/tmdb-proxy"
    val SIMKL_PROXY_URL: String get() = "$NETLIFY_BACKEND_URL/simkl-proxy"
    val TV_AUTH_START_URL: String get() = "$NETLIFY_BACKEND_URL/tv-auth-start"
    val TV_AUTH_STATUS_URL: String get() = "$NETLIFY_BACKEND_URL/tv-auth-status"
    val TV_AUTH_POLL_URL: String get() = "$NETLIFY_BACKEND_URL/tv-auth-poll"
    val TV_AUTH_COMPLETE_URL: String get() = "$NETLIFY_BACKEND_URL/tv-auth-complete"
    val DISCORD_AUTH_START_URL: String get() = "$NETLIFY_BACKEND_URL/discord-auth-start"
    val DISCORD_AUTH_STATUS_URL: String get() = "$NETLIFY_BACKEND_URL/discord-auth-status"
    val AUTH_LOGIN_URL: String get() = "$NETLIFY_BACKEND_URL/auth-login"
    val AUTH_REFRESH_URL: String get() = "$NETLIFY_BACKEND_URL/auth-refresh"
    val AUTH_PASSWORD_START_URL: String get() = "$NETLIFY_BACKEND_URL/auth-password-start"
    val CLOUD_AUTH_EMAIL_URL: String get() = "$NETLIFY_BACKEND_URL/cloud-auth-email"
    val NETLIFY_ACCOUNT_SYNC_PULL_URL: String get() = "$NETLIFY_BACKEND_URL/account-sync-pull"
    val NETLIFY_ACCOUNT_SYNC_PUSH_URL: String get() = "$NETLIFY_BACKEND_URL/account-sync-push"
    val NETLIFY_ACCOUNT_SYNC_CURSOR_URL: String get() = "$NETLIFY_BACKEND_URL/account-sync-cursor"
    val ACCOUNT_LIVE_URL: String get() = "$NETLIFY_BACKEND_URL/account-live"
    val NETLIFY_ACCOUNT_SYNC_DELTA_URL: String get() = "$NETLIFY_BACKEND_URL/account-sync-delta"
    val APP_USAGE_EVENT_URL: String get() = "$NETLIFY_BACKEND_URL/app-usage-event"

    // API base URLs.
    const val TMDB_BASE_URL = "https://api.themoviedb.org/3/"
    const val TRAKT_API_URL = "https://api.trakt.tv/"
    // Sign-in and token renewal only. Trakt stops serving these on api.trakt.tv on 1 February 2027.
    const val TRAKT_AUTH_URL = "https://auth.trakt.tv/"
    const val SIMKL_BASE_URL = "https://api.simkl.com/"
    // MDBList is an optional per-profile tracking and ratings integration. Auth is a static
    // API key passed as an `?apikey=` query parameter (no OAuth), so no client
    // secret needs to ship in the APK.
    const val MDBLIST_API_URL = "https://api.mdblist.com/"

    private fun usableSecret(value: String): String =
        value.takeUnless { candidate ->
            candidate.isBlank() || candidate.startsWith("your-", ignoreCase = true)
        } ?: ""

    // Optional local direct-call credentials. Release builds should use the Edge
    // Function proxies so these values do not have to be shipped in the client.
    val TMDB_API_KEY: String get() = usableSecret(BuildConfig.TMDB_API_KEY)
    val TRAKT_CLIENT_ID: String get() = usableSecret(BuildConfig.TRAKT_CLIENT_ID)
    val TRAKT_CLIENT_SECRET: String
        get() = usableSecret(BuildConfig.TRAKT_CLIENT_SECRET)
    val SIMKL_CLIENT_ID: String get() = usableSecret(BuildConfig.SIMKL_CLIENT_ID)
    val SIMKL_V2_CLIENT_ID: String get() = usableSecret(BuildConfig.SIMKL_V2_CLIENT_ID)
    val MDBLIST_CLIENT_ID: String get() = usableSecret(BuildConfig.MDBLIST_CLIENT_ID)

    // Image URLs - tuned for TV quality with smooth scrolling/perf.
    const val IMAGE_BASE = "https://image.tmdb.org/t/p/w780"
    const val IMAGE_BASE_LARGE = "https://image.tmdb.org/t/p/w1280"
    const val BACKDROP_BASE = "https://image.tmdb.org/t/p/w1280"
    // Full quality for hero and detail backdrops; loading speed is handled by
    // preloading and disk caching instead of resolution downgrade.
    const val BACKDROP_BASE_LARGE = "https://image.tmdb.org/t/p/original"
    const val LOGO_BASE = "https://image.tmdb.org/t/p/w500"
    const val LOGO_BASE_LARGE = "https://image.tmdb.org/t/p/original"

    // Google Sign-In - key from BuildConfig (secrets.properties).
    val GOOGLE_WEB_CLIENT_ID: String get() = BuildConfig.GOOGLE_WEB_CLIENT_ID

    // Progress thresholds.
    const val WATCHED_THRESHOLD = 90
    const val MIN_PROGRESS_THRESHOLD = 3
    const val MAX_PROGRESS_ENTRIES = 50
    const val MAX_CONTINUE_WATCHING = 50

    /**
     * How far ahead of a saved position a tracker has to be before that position
     * is treated as stale.
     *
     * A saved position is exact and normally beats the tracker's percentage. But
     * clients that are not ARVIO — Plex, Infuse, Trakt's own apps — move the
     * tracker on without writing one, so a position left here by an earlier
     * session can be far behind what every other client shows. Recency decides
     * it, with a margin comfortably wider than the gap between a playback
     * heartbeat and the local save it accompanies, so a device writing both
     * never invalidates its own position.
     */
    const val TRACKER_OVERRIDES_LOCAL_POSITION_AFTER_MS = 2 * 60_000L

    // Preferences keys.
    const val PREFS_NAME = "arflix_prefs"
    const val PREF_DEFAULT_SUBTITLE = "default_subtitle"
    const val PREF_AUTO_PLAY_NEXT = "auto_play_next"
    const val PREF_TRAKT_TOKEN = "trakt_token"
}

/**
 * Language code mappings.
 */
object LanguageMap {
    private val ISO_LANG_MAP = mapOf(
        "ar" to "Arabic", "ara" to "Arabic",
        "bn" to "Bengali", "ben" to "Bengali",
        "zh" to "Chinese", "chi" to "Chinese", "zho" to "Chinese",
        "nl" to "Dutch", "nld" to "Dutch", "dut" to "Dutch",
        "en" to "English", "eng" to "English",
        "fr" to "French", "fre" to "French", "fra" to "French",
        "de" to "German", "ger" to "German", "deu" to "German",
        "gu" to "Gujarati", "guj" to "Gujarati",
        "hi" to "Hindi", "hin" to "Hindi",
        "it" to "Italian", "ita" to "Italian",
        "ja" to "Japanese", "jpn" to "Japanese",
        "kn" to "Kannada", "kan" to "Kannada",
        "ko" to "Korean", "kor" to "Korean",
        "ml" to "Malayalam", "mal" to "Malayalam",
        "mr" to "Marathi", "mar" to "Marathi",
        "pl" to "Polish", "pol" to "Polish",
        "pt" to "Portuguese", "por" to "Portuguese",
        "pa" to "Punjabi", "pan" to "Punjabi",
        "ru" to "Russian", "rus" to "Russian",
        "es" to "Spanish", "spa" to "Spanish",
        "sv" to "Swedish", "swe" to "Swedish",
        "ta" to "Tamil", "tam" to "Tamil",
        "te" to "Telugu", "tel" to "Telugu",
        "th" to "Thai", "tha" to "Thai",
        "tr" to "Turkish", "tur" to "Turkish"
    )

    fun getLanguageName(code: String): String {
        return ISO_LANG_MAP[code.lowercase()] ?: code.uppercase()
    }
}

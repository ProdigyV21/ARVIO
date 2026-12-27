package com.arflix.tv.data.usenet

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.arflix.tv.R
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.AddonManifest
import com.arflix.tv.data.model.AddonResource
import com.arflix.tv.data.model.AddonType
import com.arflix.tv.data.model.StreamBehaviorHints
import com.arflix.tv.data.model.StreamSource
import com.arflix.tv.util.uiText
import com.google.gson.Gson
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the user set up for Usenet. Device-local: it holds a password and API keys. */
data class UsenetSettings(
    val enabled: Boolean = true,
    /** Single provider from before multi-provider support; read through [providers]. */
    val server: UsenetServerConfig? = null,
    val indexers: List<NewznabIndexer> = emptyList(),
    /** Providers in priority order; backups (block accounts) are only asked for missing articles. */
    val servers: List<UsenetServerConfig> = emptyList(),
    val quality: UsenetQualityFilter = UsenetQualityFilter()
) {
    val providers: List<UsenetServerConfig> get() = servers.ifEmpty { listOfNotNull(server) }
    val activeProviders: List<UsenetServerConfig> get() = providers.filter { it.isComplete }
    val isReady: Boolean get() = enabled && activeProviders.isNotEmpty() && indexers.any { it.enabled && it.url.isNotBlank() }

    /**
     * Changes whenever a search would give another list, "" when Usenet is off: saved source lists
     * carry it, so new quality settings apply right away. A hash, since the settings hold API keys.
     */
    val searchRevision: String get() = if (!isReady) "" else sha1("$indexers|$quality").take(16)

    /** The same settings with [list] as the providers, in the current format. */
    fun withProviders(list: List<UsenetServerConfig>): UsenetSettings = copy(server = null, servers = list)
}

private val Context.usenetDataStore: DataStore<Preferences> by preferencesDataStore(name = "usenet_prefs")

/**
 * Usenet as a source: searches the user's Newznab indexers for a title, lists each NZB as a
 * source, and streams the chosen one through [UsenetStreamServer] from the user's news server.
 */
@Singleton
class UsenetRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient
) {
    companion object {
        private const val TAG = "Usenet"
        const val ADDON_ID = "usenet_native"
        const val ADDON_NAME = "Usenet"
        private val SETTINGS_KEY = stringPreferencesKey("settings_json")
        private const val TOKENS_PREFS = "usenet_stream_tokens"
        private const val MAX_TOKENS = 400
        private const val MAX_RESULTS = 60
        private const val SEARCH_TIMEOUT_MS = 15_000L
        private val PREFERRED_PORTS = 47_630..47_639

        fun isUsenetAddon(addon: Addon): Boolean = addon.id == ADDON_ID

        /** How the source list sees Usenet: a stream-only "addon" for IMDb movies and series. */
        val sourceAddon: Addon = Addon(
            id = ADDON_ID,
            name = ADDON_NAME,
            version = "1.0",
            description = "Usenet (NZB) via your own provider and indexers",
            isInstalled = true,
            isEnabled = true,
            type = AddonType.COMMUNITY,
            url = "arvio-usenet://local",
            manifest = AddonManifest(
                id = ADDON_ID,
                name = ADDON_NAME,
                version = "1.0",
                types = listOf("movie", "series"),
                resources = listOf(AddonResource("stream", listOf("movie", "series"), listOf("tt"))),
                idPrefixes = listOf("tt")
            )
        )
    }

    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
    private val newznab = NewznabClient(http)

    val settings: StateFlow<UsenetSettings> = context.usenetDataStore.data
        .map { prefs -> decode(prefs[SETTINGS_KEY]) }
        .stateIn(scope, SharingStarted.Eagerly, UsenetSettings())

    private fun decode(json: String?): UsenetSettings =
        json?.let { runCatching { gson.fromJson(it, UsenetSettings::class.java) }.getOrNull() }
            ?.let { s ->
                // Gson may leave nulls for lists and objects missing from older saved settings.
                s.copy(
                    indexers = s.indexers.orEmpty().filterNotNull(),
                    servers = (s.servers ?: emptyList()).filterNotNull(),
                    quality = s.quality ?: UsenetQualityFilter()
                )
            }
            ?: UsenetSettings()

    suspend fun currentSettings(): UsenetSettings = decode(context.usenetDataStore.data.first()[SETTINGS_KEY])

    /** Changes the saved settings in one step, so quick taps after each other all count. */
    suspend fun updateSettings(change: (UsenetSettings) -> UsenetSettings) {
        var settings = UsenetSettings()
        context.usenetDataStore.edit { prefs ->
            settings = change(decode(prefs[SETTINGS_KEY]))
            prefs[SETTINGS_KEY] = gson.toJson(settings)
        }
        synchronized(engineLock) {
            if (engine?.configs != settings.activeProviders) closeEngine()
        }
        server?.reset()
    }

    suspend fun isActive(): Boolean = currentSettings().isReady

    // ---- search -----------------------------------------------------------------------------

    suspend fun resolveMovie(imdbId: String, title: String, year: Int?): List<StreamSource> =
        search(imdbId) { idx -> newznab.searchMovie(idx, imdbId, title, year) }

    suspend fun resolveEpisode(imdbId: String, tvdbId: Int?, title: String, season: Int, episode: Int): List<StreamSource> =
        search(imdbId) { idx -> newznab.searchEpisode(idx, imdbId, tvdbId, title, season, episode) }

    private suspend fun search(imdbId: String, query: (NewznabIndexer) -> List<NewznabResult>): List<StreamSource> {
        val s = currentSettings()
        if (!s.isReady) return emptyList()
        if (imdbId.isNotBlank() && !imdbId.startsWith("tt")) return emptyList()
        val results = withContext(Dispatchers.IO) {
            withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                coroutineScope {
                    s.indexers.filter { it.enabled && it.url.isNotBlank() }.map { idx ->
                        async {
                            try {
                                query(idx)
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                Log.w(TAG, "Indexer ${idx.name} search failed: ${e.message}")
                                emptyList()
                            }
                        }
                    }.awaitAll().flatten()
                }
            }.orEmpty()
        }
        val filter = s.quality
        val unique = results.distinctBy { it.title.lowercase(Locale.US) + "|" + (it.sizeBytes / (1024 * 1024)) }
        val kept = unique.filter { filter.accepts(it.title, it.sizeBytes) }
        if (kept.size < unique.size) Log.i(TAG, "Quality settings hid ${unique.size - kept.size} of ${unique.size} results")
        return filter.sorted(kept, { it.title }, { it.sizeBytes })
            .take(MAX_RESULTS)
            .map { toStreamSource(it) }
    }

    private fun toStreamSource(r: NewznabResult): StreamSource {
        val token = register(r)
        val quality = UsenetReleaseMatch.quality(r.title).ifBlank { "Unknown" }
        val releaseSource = UsenetReleaseMatch.source(r.title)
        return StreamSource(
            source = r.title,
            addonName = "$ADDON_NAME · ${r.indexerName}",
            addonId = ADDON_ID,
            quality = quality,
            size = formatBytes(r.sizeBytes),
            sizeBytes = r.sizeBytes.takeIf { it > 0 },
            url = streamUrl(token, r.title),
            behaviorHints = StreamBehaviorHints(
                notWebReady = false,
                filename = r.title,
                videoSize = r.sizeBytes.takeIf { it > 0 },
                indexer = r.indexerName
            ),
            description = listOfNotNull(
                r.indexerName,
                releaseSource.ifBlank { null },
                r.grabs?.let { "$it grabs" }
            ).joinToString(" · "),
            addonTitle = r.title
        )
    }

    // ---- NZB tokens -------------------------------------------------------------------------

    private data class NzbRef(val nzbUrl: String = "", val title: String = "", val indexerId: String = "", val at: Long = 0)

    private val tokenPrefs by lazy { context.getSharedPreferences(TOKENS_PREFS, Context.MODE_PRIVATE) }

    /** A short stable id for an NZB link; the link itself (with the API key) stays on the device. */
    private fun register(r: NewznabResult): String {
        val token = sha1(r.nzbUrl).take(24)
        val prefs = tokenPrefs
        if (!prefs.contains(token)) {
            val all = prefs.all
            val editor = prefs.edit()
            if (all.size >= MAX_TOKENS) {
                all.entries
                    .sortedBy { e -> runCatching { gson.fromJson(e.value as String, NzbRef::class.java).at }.getOrDefault(0L) }
                    .take(all.size - MAX_TOKENS + 50)
                    .forEach { editor.remove(it.key) }
            }
            editor.putString(token, gson.toJson(NzbRef(r.nzbUrl, r.title, r.indexerId, System.currentTimeMillis())))
            editor.apply()
        }
        return token
    }

    private fun lookup(token: String): NzbRef? =
        tokenPrefs.getString(token, null)?.let { runCatching { gson.fromJson(it, NzbRef::class.java) }.getOrNull() }

    // ---- streaming engine -------------------------------------------------------------------

    private class Engine(val configs: List<UsenetServerConfig>) {
        val pool = NntpProviderGroup(configs.map { NntpPool(it) })
        /** Connections of the main providers: they serve nearly every article. */
        val mainConnections = pool.pools.filterNot { it.config.backup }.sumOf { it.config.connections }
            .takeIf { it > 0 } ?: pool.pools.first().config.connections
        val executor: ExecutorService = Executors.newFixedThreadPool(mainConnections.coerceIn(1, 50), daemonFactory("usenet-fetch"))
        val fetcher = SegmentFetcher(
            pool, executor,
            cacheBudgetBytes = minOf(64L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 6)
        )
        fun close() {
            pool.close()
            executor.shutdownNow()
        }
    }

    private val engineLock = Any()
    private var engine: Engine? = null
    @Volatile private var server: UsenetStreamServer? = null
    private val nzbCache = object : LinkedHashMap<String, Nzb>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Nzb>?) = size > 6
    }

    private fun closeEngine() {
        engine?.close()
        engine = null
    }

    private fun engineFor(configs: List<UsenetServerConfig>): Engine = synchronized(engineLock) {
        engine?.takeIf { it.configs == configs } ?: run {
            closeEngine()
            Engine(configs).also { engine = it }
        }
    }

    private fun streamUrl(token: String, title: String): String = ensureServer().urlFor(token, title)

    private fun ensureServer(): UsenetStreamServer {
        server?.let { if (it.isAlive) return it }
        synchronized(this) {
            server?.let { if (it.isAlive) return it }
            // A fixed port when free, so source lists saved earlier still point at us after a restart.
            val candidates = PREFERRED_PORTS.toList() + 0
            for (port in candidates) {
                val s = UsenetStreamServer(port, prepare = ::prepare, log = { Log.w(TAG, it) })
                try {
                    s.start(15_000, true)
                    server = s
                    Log.i(TAG, "Stream server on 127.0.0.1:${s.port}")
                    return s
                } catch (e: IOException) {
                    Log.w(TAG, "Port $port busy: ${e.message}")
                }
            }
            throw IOException(uiText("Could not start the Usenet stream server", R.string.usenet_err_start))
        }
    }

    private fun prepare(token: String): PreparedMedia {
        val ref = lookup(token) ?: throw IOException(uiText("This Usenet source has expired; search again", R.string.usenet_err_expired))
        val settings = kotlinx.coroutines.runBlocking { currentSettings() }
        val configs = settings.activeProviders.ifEmpty { throw IOException(uiText("No Usenet provider set up", R.string.usenet_err_no_provider)) }
        val nzb = synchronized(nzbCache) { nzbCache[token] } ?: downloadNzb(ref.nzbUrl).also { synchronized(nzbCache) { nzbCache[token] = it } }
        val e = engineFor(configs)
        val started = System.currentTimeMillis()
        val media = UsenetMediaPreparer(e.fetcher, e.pool, readAhead = (e.mainConnections * 2).coerceIn(4, 40)).prepare(nzb)
        Log.i(TAG, "Prepared '${ref.title}' -> ${media.fileName} (${media.source.size} bytes) in ${System.currentTimeMillis() - started} ms")
        return media
    }

    private fun downloadNzb(url: String): Nzb {
        val req = Request.Builder().url(url).header("Accept", "application/x-nzb, */*").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException(uiText("Indexer refused the NZB (HTTP %1\$d)", R.string.usenet_err_nzb_refused, resp.code))
            val bytes = resp.body?.bytes() ?: throw IOException(uiText("This NZB file is not valid", R.string.usenet_err_nzb))
            NewznabClient.parseError(bytes)?.let { throw IOException(it) }
            return NzbParser.parse(bytes)
        }
    }

    // ---- connection tests -------------------------------------------------------------------

    /** Logs in to the news server. Returns null when it works, else what went wrong. */
    suspend fun testServer(config: UsenetServerConfig): String? = withContext(Dispatchers.IO) {
        try {
            NntpConnection(config).use { c ->
                c.connect()
                // Any id: a 430 answer proves the login works.
                c.stat("arvio-connection-test@invalid")
                c.quit()
            }
            null
        } catch (e: NntpAuthException) {
            uiText("Login refused: check username and password", R.string.usenet_err_login_check)
        } catch (e: javax.net.ssl.SSLException) {
            uiText("Secure connection failed (%1\$s). Check the port and the SSL setting.", R.string.usenet_err_ssl, e.message ?: e.javaClass.simpleName)
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    /** Asks the indexer for a few results. Returns null when it works, else what went wrong. */
    suspend fun testIndexer(indexer: NewznabIndexer): String? = withContext(Dispatchers.IO) {
        try {
            newznab.test(indexer)
            null
        } catch (e: Exception) {
            e.message ?: e.javaClass.simpleName
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> String.format(Locale.US, "%.0f MB", bytes / (1L shl 20).toDouble())
        else -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    }
}

private fun sha1(s: String): String =
    MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

private fun daemonFactory(name: String): ThreadFactory {
    val n = AtomicInteger()
    return ThreadFactory { r -> Thread(r, "$name-${n.incrementAndGet()}").apply { isDaemon = true } }
}

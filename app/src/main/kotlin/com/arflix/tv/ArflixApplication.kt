package com.arflix.tv

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.SvgDecoder
import coil.disk.DiskCache
import coil.imageLoader
import coil.memory.MemoryCache
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.data.repository.AppUsageAnalyticsRepository
import com.arflix.tv.data.repository.AuthRepository
import com.arflix.tv.data.repository.AuthState
import com.arflix.tv.data.repository.CloudSyncCoordinator
import com.arflix.tv.data.repository.CloudSyncRepository
import com.arflix.tv.data.repository.RealtimeSyncManager
import com.arflix.tv.data.repository.WatchlistRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.DiagnosticsManager
import com.arflix.tv.util.DeviceType
import com.arflix.tv.util.detectDeviceType
import com.arflix.tv.worker.TraktSyncWorker
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.arflix.tv.util.settingsDataStore
import com.arflix.tv.util.profilesDataStore
import com.arflix.tv.data.repository.effectiveSettingsDataStore
import com.arflix.tv.ui.components.CustomPosters
import com.arflix.tv.util.CustomPosterTemplate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * ARVIO TV Application class
 */
@HiltAndroidApp
class ArflixApplication : Application(), Configuration.Provider, ImageLoaderFactory {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile
    private var appImageLoader: ImageLoader? = null

    @Inject
    lateinit var workerFactory: HiltWorkerFactory
    // Everything below is injected as dagger.Lazy and first resolved on a background thread.
    // Hilt injects these fields inside super.onCreate() on the main thread, so eager
    // injection built the whole repository graph (cloud sync, Telegram, IPTV, Gson, Ktor)
    // there on every process start, including starts for a WorkManager job or a
    // TIME_SET broadcast. That was the main source of startup ANRs on Google Play.
    @Inject
    lateinit var profileManagerLazy: dagger.Lazy<ProfileManager>
    @Inject
    lateinit var authRepositoryLazy: dagger.Lazy<AuthRepository>
    @Inject
    lateinit var cloudSyncRepositoryLazy: dagger.Lazy<CloudSyncRepository>
    @Inject
    lateinit var cloudSyncCoordinatorLazy: dagger.Lazy<CloudSyncCoordinator>
    @Inject
    lateinit var realtimeSyncManagerLazy: dagger.Lazy<RealtimeSyncManager>
    @Inject
    lateinit var watchlistRepositoryLazy: dagger.Lazy<WatchlistRepository>
    @Inject
    lateinit var appUsageAnalyticsRepositoryLazy: dagger.Lazy<AppUsageAnalyticsRepository>
    @Inject
    lateinit var kidsStarterCatalogsLazy: dagger.Lazy<com.arflix.tv.data.repository.KidsStarterCatalogs>

    private val profileManager get() = profileManagerLazy.get()
    private val authRepository get() = authRepositoryLazy.get()
    private val cloudSyncRepository get() = cloudSyncRepositoryLazy.get()
    private val cloudSyncCoordinator get() = cloudSyncCoordinatorLazy.get()
    private val realtimeSyncManager get() = realtimeSyncManagerLazy.get()
    private val watchlistRepository get() = watchlistRepositoryLazy.get()
    private val appUsageAnalyticsRepository get() = appUsageAnalyticsRepositoryLazy.get()
    private val kidsStarterCatalogs get() = kidsStarterCatalogsLazy.get()

    /**
     * [OkHttpProvider.init] must run before *anything* first touches [OkHttpProvider.client]:
     * the client is built once, lazily, and keeps whatever cache it had at that moment — with no
     * app context there is no disk cache, for the whole process lifetime.
     *
     * `onCreate()` is too late. Hilt performs this Application's field injection inside
     * `super.onCreate()`, and those injected repositories construct Retrofit — and therefore the
     * OkHttpClient — before the first line of our own `onCreate()` body runs. `attachBaseContext`
     * is the first callback where a context exists, so the cache is configured from here.
     */
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(base)
        com.arflix.tv.util.AppText.init(this)
        OkHttpProvider.init(this)
        // The per-device P2P switch must be readable before anything lists sources.
        com.arflix.tv.p2p.P2pSettings.init(this)
    }

    override fun onCreate() {
        // The bound thumbnail process owns no application services. Deliberately skip
        // Hilt's generated super.onCreate injection here: it would start another sync,
        // player repository and analytics stack alongside the native worker.
        if (currentProcessName()?.endsWith(":seek_preview") == true) return
        val crashProcess = currentProcessName()?.endsWith(":crash") == true
        if (!crashProcess) DiagnosticsManager.initialize(this)
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val prefs = getSharedPreferences("arvio_crash_store", android.content.Context.MODE_PRIVATE)
                val reference = java.util.UUID.randomUUID().toString()
                AppLogger.setCrashContext("arvio_report_id", reference)
                prefs.edit()
                    .putString("last_crash_id", reference)
                    .putString("last_crash_provider", "firebase")
                    .putString("last_crash_msg", AppLogger.sanitize("${throwable::class.java.simpleName}: ${throwable.message.orEmpty()}").take(200))
                    .putLong("last_crash_time", System.currentTimeMillis())
                    .putString("last_crash_version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    .putBoolean("has_pending_crash_report", true)
                    .commit()
            } catch (_: Throwable) {
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
                    ?: android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
        com.arflix.tv.network.initializeNetworkPlatform(this)
        super.onCreate()
        instance = this
        if (crashProcess) return
        com.arflix.tv.util.AppForeground.register(this)

        // Initialize global DNS provider and user agent from DataStore before network calls.
        appScope.launch(Dispatchers.IO) {
            val prefs = settingsDataStore.data.first()
            val dnsKey = androidx.datastore.preferences.core.stringPreferencesKey(OkHttpProvider.DNS_PROVIDER_PREF_KEY)
            val dnsPref = prefs[dnsKey]
            val provider = OkHttpProvider.parseDnsProvider(dnsPref)
            OkHttpProvider.setDnsProvider(provider)

            val uaKey = androidx.datastore.preferences.core.stringPreferencesKey(OkHttpProvider.USER_AGENT_PREF_KEY)
            val savedUserAgent = prefs[uaKey].orEmpty()
            OkHttpProvider.setCustomUserAgent(savedUserAgent)

            try {
                OkHttpProvider.dns.lookup("image.tmdb.org")
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.recordException(e)
            }
        }

        // The active profile's custom poster template (issue #1209), read by every title card.
        appScope.launch {
            val activeProfileKey = androidx.datastore.preferences.core.stringPreferencesKey("active_profile_id")
            try {
                combine(profilesDataStore.data, effectiveSettingsDataStore.data) { profiles, settings ->
                    val profileId = profiles[activeProfileKey].orEmpty().ifBlank { "default" }
                    settings[androidx.datastore.preferences.core.stringPreferencesKey(
                        "profile_${profileId}_${CustomPosterTemplate.PREF_NAME}"
                    )].orEmpty()
                }.distinctUntilChanged().collect { template ->
                    withContext(Dispatchers.Main) { CustomPosters.applyTemplate(template) }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.recordException(e)
            }
        }

        // Initialize active profile asynchronously to avoid blocking cold start.
        // Wire realtime push notification when realtime is enabled. The first get() below
        // builds the repository graph, off the main thread.
        appScope.launch {
            try {
                cloudSyncRepository.onPushCompleted = { behind -> realtimeSyncManager.onPushed(behind) }
            } catch (e: Exception) {
                AppLogger.recordException(e)
            }
            try {
                profileManager.initialize()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.recordException(e)
            }
            // Preload watchlist cache in background for instant display
            try {
                watchlistRepository.getWatchlistItems()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                AppLogger.recordException(e)
            }
            delay(2_500L)
            cloudSyncCoordinator.start()
            if (!authRepository.getCurrentUserId().isNullOrBlank()) {
                if (BuildConfig.ENABLE_REALTIME_CLOUD_SYNC) {
                    realtimeSyncManager.start()
                }
                // Pull early enough that reopening the app feels like an actual
                // sync, while still letting the first frame and profile bootstrap land.
                delay(3_000L)
                try {
                    cloudSyncRepository.pullFromCloud()
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    AppLogger.recordException(e)
                }
            }
            // After the first cloud pull: a kids profile synced from another device brings its
            // "starter rows added" flag along, so rows removed there are not added back here.
            kidsStarterCatalogs.start()
        }

        appScope.launch {
            // Wait for first navigation/auth restore work to start so the
            // event can include account context without delaying app launch.
            delay(3_000L)
            try {
                appUsageAnalyticsRepository.recordAppOpen()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("ArflixApplication", "Failed to record app open analytics", e)
            }
        }

        // Observe auth state: start realtime on login, stop on logout
        appScope.launch {
            authRepository.authState.collectLatest { state ->
                when (state) {
                    is AuthState.Authenticated -> {
                        delay(2_000L)
                        if (!authRepository.getCurrentUserId().isNullOrBlank()) {
                            cloudSyncCoordinator.start()
                            if (BuildConfig.ENABLE_REALTIME_CLOUD_SYNC) {
                                realtimeSyncManager.start()
                            }
                            try {
                                cloudSyncRepository.pullFromCloud()
                            } catch (e: Exception) {
                                if (e is kotlinx.coroutines.CancellationException) throw e
                                AppLogger.recordException(e)
                            }
                        }
                    }
                    AuthState.NotAuthenticated -> {
                        realtimeSyncManager.stop()
                        cloudSyncCoordinator.stop()
                    }
                    is AuthState.Error -> {
                        realtimeSyncManager.stop()
                        cloudSyncCoordinator.stop()
                    }
                    AuthState.Loading -> Unit
                }
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        val isTvDevice = detectDeviceType(this) == DeviceType.TV
        val isLowRamDevice = isLowRamDevice()
        return ImageLoader.Builder(this)
            // Use the dedicated Coil HTTP client instead of the main API client.
            // Avoids logging interceptor overhead and connection pool contention.
            .okHttpClient(OkHttpProvider.coilClient)
            .memoryCache {
                MemoryCache.Builder(this)
                    // The 2 GB Android TV dump showed Arvio spending most of
                    // its memory in native bitmap/texture allocations
                    // (255 MB native heap, 77 MB GPU cache). Use a fixed TV
                    // image budget instead of a percent of largeHeap memory so
                    // low-RAM TVs do not drift into zram pressure while rows
                    // are being scrolled.
                    .maxSizeBytes(minOf(com.arflix.tv.util.playbackMemoryBudget(this).artworkBytes,
                        when {
                            isTvDevice && isLowRamDevice -> 32 * 1024 * 1024
                            isTvDevice -> 48 * 1024 * 1024
                            else -> 64 * 1024 * 1024
                        }
                    ))
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(if (isTvDevice) 128L * 1024L * 1024L else 96L * 1024L * 1024L)
                    .build()
            }
            .crossfade(false)
            .respectCacheHeaders(false)
            .allowRgb565(true)
            // Hardware bitmaps: the decoded image lives only on the GPU. A global RGB_565
            // config silently disabled them for every request (allowHardware(true) has no
            // effect then), so every new poster or logo was uploaded to the GPU on the
            // RenderThread during the frame that first drew it: "slow bitmap uploads"
            // and dropped frames on every row scroll on TV boxes. It also kept a second
            // copy of each bitmap in the native heap. Requests that read pixels opt out.
            .bitmapConfig(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Bitmap.Config.HARDWARE else Bitmap.Config.RGB_565)
            // No global placeholder — card composables use their own surface
            // background color as the visual placeholder. A global placeholder
            // causes a dark-rectangle flash behind transparent clearlogo PNGs
            // on the home hero. Error = transparent so failed loads are invisible
            // (the card surface background is the fallback visual).
            .error(android.R.color.transparent)
            .components {
                add(SvgDecoder.Factory())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
            .also { appImageLoader = it }
    }

    private fun currentProcessName(): String? = if (Build.VERSION.SDK_INT >= 28) {
        getProcessName()
    } else {
        (getSystemService(ACTIVITY_SERVICE) as? ActivityManager)?.runningAppProcesses
            ?.firstOrNull { it.pid == android.os.Process.myPid() }?.processName
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE
        ) {
            clearImageMemoryCaches()
            if (currentProcessName()?.endsWith(":seek_preview") != true) {
                if (level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                    com.arflix.tv.ui.components.TrailerPlaybackPool.background()
                } else com.arflix.tv.ui.components.TrailerPlaybackPool.releaseIdle()
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        clearImageMemoryCaches()
        if (currentProcessName()?.endsWith(":seek_preview") != true) {
            com.arflix.tv.ui.components.TrailerPlaybackPool.releaseIdle()
        }
    }

    private fun clearImageMemoryCaches() {
        // The thumbnail worker has no Coil UI. Do not create a loader when Android
        // asks that lightweight process to release memory.
        if (currentProcessName()?.endsWith(":seek_preview") == true) return
        appImageLoader?.memoryCache?.clear()
        // Settings can replace Coil's global loader after DNS changes; clear the
        // active loader too so memory-pressure callbacks always affect what UI uses.
        try {
            imageLoader.memoryCache?.clear()
        } catch (e: Exception) {
            AppLogger.recordException(e)
        }
    }

    private fun isLowRamDevice(): Boolean {
        val activityManager = getSystemService(ACTIVITY_SERVICE) as? ActivityManager
        return activityManager?.isLowRamDevice == true
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .setMinimumLoggingLevel(android.util.Log.ASSERT)
            .build()

    /**
     * Schedule periodic Trakt data sync
     */
    fun scheduleTraktSyncIfNeeded() {
        // Use INCREMENTAL sync on startup for fast app launch
        // Full sync only happens on periodic schedule or explicit user action
        val oneTimeRequest = OneTimeWorkRequestBuilder<TraktSyncWorker>()
            // Defer startup sync to keep first-run navigation and scrolling smooth.
            .setInitialDelay(2, TimeUnit.MINUTES)
            .setInputData(
                workDataOf(TraktSyncWorker.INPUT_SYNC_MODE to TraktSyncWorker.SYNC_MODE_INCREMENTAL)
            )
            .addTag(TraktSyncWorker.TAG)
            .build()

        val syncRequest = PeriodicWorkRequestBuilder<TraktSyncWorker>(
            TraktSyncWorker.SYNC_INTERVAL_HOURS, TimeUnit.HOURS
        )
            .addTag(TraktSyncWorker.TAG)
            .build()

        WorkManager.getInstance(this).enqueueUniqueWork(
            TraktSyncWorker.WORK_NAME_ON_OPEN,
            ExistingWorkPolicy.KEEP,
            oneTimeRequest
        )

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            TraktSyncWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            syncRequest
        )
    }

    companion object {
        lateinit var instance: ArflixApplication
            private set

        fun trimImageMemory() {
            if (::instance.isInitialized) {
                instance.clearImageMemoryCaches()
            }
        }
    }
}

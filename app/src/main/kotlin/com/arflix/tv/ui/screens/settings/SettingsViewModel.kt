package com.arflix.tv.ui.screens.settings
import com.arflix.tv.ui.screens.player.preview.SEEK_THUMBNAILS_PREF
import com.arflix.tv.ui.screens.player.SECONDARY_AUDIO_LANGUAGE_PREF
import com.arflix.tv.ui.screens.player.AUTO_SOURCE_FAILOVER_PREF
import com.arflix.tv.data.model.AnimeStructuringStyle
import com.arflix.tv.data.model.AutoplayLimits

import android.content.Context
import android.graphics.Bitmap
import coil.Coil
import androidx.annotation.StringRes
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arflix.tv.R
import com.arflix.tv.server.AiKeyConfigServer
import com.arflix.tv.ui.screens.player.SubtitleFontOption
import com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel
import com.arflix.tv.ui.screens.player.subtitles.ai.CustomAiConfigStore
import com.arflix.tv.ui.screens.player.subtitles.ai.SUBTITLE_AI_PREMIUM_KEY
import com.arflix.tv.util.AppLogger
import com.arflix.tv.util.Constants
import com.arflix.tv.util.DeviceIpAddress
import com.arflix.tv.util.DiagnosticsManager
import com.arflix.tv.util.QrCodeGenerator
import com.arflix.tv.data.api.StalkerApi
import com.arflix.tv.data.api.TraktDeviceCode
import com.arflix.tv.data.model.Addon
import com.arflix.tv.data.model.needsConfiguration
import com.arflix.tv.data.model.isRemovable
import com.arflix.tv.data.model.CommunityAddon
import com.arflix.tv.data.model.CatalogConfig
import com.arflix.tv.data.model.CatalogDiscoveryResult
import com.arflix.tv.data.model.CatalogKind
import com.arflix.tv.data.model.CatalogPackManifest
import com.arflix.tv.util.CatalogUrlParser
import com.arflix.tv.data.model.Profile
import com.arflix.tv.data.model.QualityFilterConfig
import com.arflix.tv.data.model.StalkerCatalogKind
import com.arflix.tv.data.model.StreamIntegrationConfig
import com.arflix.tv.data.model.StreamIntegrationType
import com.arflix.tv.data.model.StreamProviderItem
import com.arflix.tv.data.repository.AuthRepository
import com.arflix.tv.data.repository.YouTubeCollection
import com.arflix.tv.data.repository.AuthState
import com.arflix.tv.data.repository.CatalogDiscoveryRepository
import com.arflix.tv.data.repository.CatalogRepository
import com.arflix.tv.data.repository.CollectionTemplateManifest
import com.arflix.tv.data.repository.CloudSyncRepository
import com.arflix.tv.data.repository.CommunityAddonRepository
import com.arflix.tv.data.repository.HomeServerConnection
import com.arflix.tv.data.repository.HomeServerRepository
import com.arflix.tv.data.repository.PlexPinAuthSession
import com.arflix.tv.data.repository.IptvAccountInfo
import com.arflix.tv.data.repository.IptvAccountInfoParser
import com.arflix.tv.data.repository.IptvConnectionLimit
import com.arflix.tv.data.repository.IptvConnectionLimitState
import com.arflix.tv.data.repository.IptvConfig
import com.arflix.tv.data.repository.IptvRepository
import com.arflix.tv.data.repository.MAX_STALKER_PORTALS
import com.arflix.tv.data.repository.normalizeIptvSortOrder
import com.arflix.tv.data.repository.IptvPlaylistEntry
import com.arflix.tv.data.repository.StalkerPortalEntry
import com.arflix.tv.data.repository.StalkerPortalSupport
import com.arflix.tv.data.repository.LauncherContinueWatchingRepository
import com.arflix.tv.data.repository.MdbListDeviceError
import com.arflix.tv.data.repository.parseMdbListDeviceError
import com.arflix.tv.data.repository.MediaRepository
import com.arflix.tv.data.repository.ProfileManager
import com.arflix.tv.data.repository.ProfileRepository
import com.arflix.tv.data.model.StreamSearchMode
import com.arflix.tv.data.repository.StreamIntegrationRepository
import com.arflix.tv.data.repository.StreamRepository
import com.arflix.tv.core.plugin.PluginManager
import com.arflix.tv.data.telegram.TelegramAuthState
import com.arflix.tv.data.telegram.TelegramRepository
import com.arflix.tv.data.repository.TvDeviceAuthRepository
import com.arflix.tv.data.repository.TvDeviceAuthSession
import com.arflix.tv.data.repository.TvDeviceAuthStatusType
import com.arflix.tv.data.repository.TraktRepository
import com.arflix.tv.data.repository.TraktSyncService
import com.arflix.tv.data.repository.WatchlistRepository
import com.arflix.tv.network.OkHttpProvider
import com.arflix.tv.data.repository.CatalogException
import com.arflix.tv.data.repository.KidsContentFilter
import com.arflix.tv.data.repository.KidsListApprovalSession
import com.arflix.tv.data.repository.KidsTrustedTitles
import com.arflix.tv.data.repository.KidsTrustedCatalogs
import com.arflix.tv.data.model.MediaItem
import com.arflix.tv.data.repository.SyncProgress
import com.arflix.tv.data.repository.SyncStatus
import com.arflix.tv.data.repository.SyncResult
import com.arflix.tv.ui.components.CARD_LAYOUT_MODE_LANDSCAPE
import com.arflix.tv.ui.components.normalizeCardLayoutMode
import com.arflix.tv.updater.ApkDownloader
import com.arflix.tv.updater.ApkInstaller
import com.arflix.tv.updater.AppUpdate
import com.arflix.tv.updater.AppUpdateRepository
import com.arflix.tv.updater.UpdatePreferences
import com.arflix.tv.updater.VersionUtils
import com.arflix.tv.updater.installableApk
import com.arflix.tv.util.AuthEmailValidator
import com.arflix.tv.util.LAST_APP_LANGUAGE_KEY
import com.arflix.tv.util.resolveAppLanguage
import com.arflix.tv.util.IPTV_EPG_VOD_ACTIONS_ENABLED_KEY
import com.arflix.tv.util.IPTV_VOD_SEARCH_ENABLED_KEY
import com.arflix.tv.util.IPTV_FALLBACK_LOGOS_ENABLED_KEY
import com.arflix.tv.data.repository.effectiveSettingsDataStore as settingsDataStore
import com.arflix.tv.util.withItemMoved
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import javax.inject.Inject

enum class ToastType {
    SUCCESS, ERROR, INFO
}

/**
 * Terminal state of a device-code activation, shown inside the dialog instead of letting it
 * disappear behind a toast.
 */
enum class TraktAuthOutcome {
    CONNECTED, EXPIRED
}

internal data class SettingsIptvRefreshPolicy(
    val forcePlaylistReload: Boolean,
    val forceEpgReload: Boolean,
    val allowNetworkEpgFetch: Boolean,
)

internal fun settingsIptvRefreshPolicy(force: Boolean): SettingsIptvRefreshPolicy =
    SettingsIptvRefreshPolicy(
        forcePlaylistReload = force,
        forceEpgReload = force,
        allowNetworkEpgFetch = force,
    )

/**
 * A user-facing settings message, kept as a resource reference until a composable renders it.
 * A ViewModel only has the application context, whose resources follow the SYSTEM language
 * instead of the language selected in the app, so resolving here would show the wrong
 * language whenever the two differ. Mirrors [com.arflix.tv.ui.screens.player.PlayerMessage].
 */
sealed interface SettingsMessage {
    /** A localizable message. [formatArgs] may itself contain [SettingsMessage] entries. */
    data class Res(
        @param:StringRes val resourceId: Int,
        val formatArgs: List<Any> = emptyList()
    ) : SettingsMessage

    /** Text without a resource (e.g. a platform exception message); shown as it is. */
    data class Raw(val text: String) : SettingsMessage
}

/** Wraps a non-null error text from a repository/exception into a [SettingsMessage]. */
private fun String?.orMessage(fallback: SettingsMessage): SettingsMessage =
    this?.takeIf { it.isNotBlank() }?.let { SettingsMessage.Raw(it) } ?: fallback

/**
 * Turns a catalog failure into a [SettingsMessage]. A [CatalogException] carries the
 * string resource rather than a finished text, so it stays in the language selected
 * in the app; anything else falls back to its platform message.
 */
private fun Throwable.orCatalogMessage(fallback: SettingsMessage): SettingsMessage =
    when (this) {
        is CatalogException -> SettingsMessage.Res(messageRes, formatArgs)
        else -> message.orMessage(fallback)
    }

data class AiKeyServerState(
    val isActive: Boolean = false,
    val serverUrl: String? = null,
    val qrBitmap: Bitmap? = null,
    val keyReceived: Boolean = false
)

/**
 * The three lists the IPTV categories page can show.
 *
 * [LIVE] is the page as it always was - channel groups, hideable and
 * reorderable. The other two exist only for a Stalker portal and pick the
 * catalog categories its movie resp. series lookups are allowed to search.
 */
enum class StalkerCategoryTab { LIVE, MOVIES, SERIES }

/** The catalog half a tab configures, or null for the live TV tab. */
fun StalkerCategoryTab.catalogKind(): StalkerCatalogKind? = when (this) {
    StalkerCategoryTab.LIVE -> null
    StalkerCategoryTab.MOVIES -> StalkerCatalogKind.MOVIES
    StalkerCategoryTab.SERIES -> StalkerCatalogKind.SERIES
}

/**
 * An addon fetched but not installed yet, waiting for the user to confirm.
 * [existing] holds installed setups of the same addon (same manifest id, other settings).
 */
data class PendingAddonInstall(
    val addon: Addon,
    val existing: List<Addon> = emptyList(),
    val fromLink: Boolean = false
)

/** The accent colours, in the order the setting walks them. */
internal val ACCENT_COLORS =
    listOf("White", "Red", "Coral", "Orange", "Amber", "Yellow", "Green", "Teal", "Cyan", "Blue", "Indigo", "Violet", "Pink")

data class SettingsUiState(
    val defaultSubtitle: String = "Off",
    val subtitleOptions: List<String> = emptyList(),
    val defaultAudioLanguage: String = "Auto (Original)",
    val secondaryAudioLanguage: String = "Off",
    /** Custom poster URL template for title cards (issue #1209); "" when off. */
    val customPosterTemplate: String = "",
    val audioLanguageOptions: List<String> = emptyList(),
    val cardLayoutMode: String = CARD_LAYOUT_MODE_LANDSCAPE,
    val frameRateMatchingMode: String = "Off",
    val autoPlayNext: Boolean = true,
    val seekThumbnailsEnabled: Boolean = true,
    val autoSourceFailover: Boolean = true,
    val externalPlayer: Boolean = false,
    val autoPlaySingleSource: Boolean = true,
    val autoPlayMinQuality: String = "Any",
    val autoPlayMaxQuality: String = "Unlimited",
    val autoPlayMaxSizeGb: Int = 0,
    val dnsProvider: String = "System DNS",
    val dnsProviderOptions: List<String> = listOf("System DNS", "Cloudflare", "Google", "AdGuard"),
    val customUserAgent: String = "",
    val subtitleSize: String = "Medium",
    val subtitleColor: String = "White",
    val subtitleStyle: String = "Bold",
    val subtitleOutlineColor: String = com.arflix.tv.ui.screens.player.SubtitleEdgeStyle.DEFAULT_OUTLINE_COLOR,
    val subtitleFont: String = SubtitleFontOption.DefaultPreference,
    val subtitleOffset: String = "Bottom",
    val subtitleStylized: Boolean = true,
    val filterSubtitlesByLanguage: Boolean = true,
    val useForcedSubtitles: Boolean = false,
    val secondarySubtitle: String = "Off",
    val trailerAutoPlay: Boolean = true,
    val trailerSoundEnabled: Boolean = false,
    val showAddonStreamDetails: Boolean = false,
    val trailerDelaySeconds: Int = com.arflix.tv.ui.screens.home.DEFAULT_TRAILER_DELAY_SECONDS,
    /** 0 keeps the fixed row height; 6..10 divides the TV guide into that many rows. */
    val guideRowCount: Int = 0,
    val trailerInCards: Boolean = true,
    val netflixHomeStyle: Boolean = true,
    val netflixHomeBackdrop: Boolean = true,
    val homeBillboard: com.arflix.tv.ui.screens.home.HomeBillboardConfig = com.arflix.tv.ui.screens.home.HomeBillboardConfig.DEFAULT,
    val watchlistOnHome: Boolean = false,
    val comingUpOnHome: Boolean = false,
    val hiddenNavigationSections: Set<String> = emptySet(),
    val showBudget: Boolean = true,
    val showEpisodeRatings: Boolean = false,
    val animeStructuringStyle: AnimeStructuringStyle = AnimeStructuringStyle.BROADCAST,
    /** Pin the IPTV "Favorite TV" row to the top of the home screen. */
    val iptvFavoritesOnHome: Boolean = true,
    /** Open the app straight into the last watched channel (synced with the profile's Live TV settings). */
    val iptvStartLastChannel: Boolean = false,
    val iptvMergeSourceChannels: Boolean = true,
    // Volume boost in decibels (0 = off, up to 15 dB). Applied via system LoudnessEnhancer
    // attached to the ExoPlayer audio session. Issue #88.
    val volumeBoostDb: Int = 0,
    // On-disk playback cache (per device, see player/cache/PlaybackCache): the user's size limit,
    // what it holds now, and the most the free space allows (0 = not measured yet).
    val playbackCacheLimitGb: Int = com.arflix.tv.player.cache.PlaybackCache.DEFAULT_LIMIT_GB,
    val playbackCacheUsedBytes: Long = 0L,
    val playbackCacheMaxBytes: Long = 0L,
    // Settings > Storage overview: null until measured; the part being cleared right now.
    val storageUsage: StorageUsage? = null,
    val storageClearing: StoragePart? = null,
    val showLoadingStats: Boolean = true,
    val diagnosticsSharingEnabled: Boolean = true,
    val usageStatisticsEnabled: Boolean = false,
    val includeSpecials: Boolean = false,
    val isLoggedIn: Boolean = false,
    val accountEmail: String? = null,
    val showCloudPairDialog: Boolean = false,
    val cloudUserCode: String? = null,
    val cloudVerificationUrl: String? = null,
    val showCloudEmailPasswordDialog: Boolean = false,
    val isCloudAuthWorking: Boolean = false,
    val isForceCloudSyncing: Boolean = false,
    val lastCloudSyncStatus: SettingsMessage? = null,
    val shouldSwitchProfile: Boolean = false,
    val watchlistCount: Int = 0,
    val historyCount: Int = 0,
    // Trakt
    val isTraktAuthenticated: Boolean = false,
    val traktReconnectRequired: Boolean = false,
    /** Stored session exists but Trakt could not confirm it (offline, server error, expired token). */
    val traktUnavailable: Boolean = false,
    val traktCode: TraktDeviceCode? = null,
    /** Wall clock time the current activation code dies, so the dialog can count down. */
    val traktCodeExpiresAtMillis: Long? = null,
    /** Set once the activation finished, so the dialog can report it before closing. */
    val traktAuthOutcome: TraktAuthOutcome? = null,
    val isTraktAuthStarting: Boolean = false,
    val isTraktPolling: Boolean = false,
    val traktExpiration: String? = null,
    val traktUsername: String? = null,
    // MDBList (alternative remote sync provider)
    val isMdbListConnected: Boolean = false,
    val isMdbListAuthStarting: Boolean = false,
    val isMdbListPolling: Boolean = false,
    val mdbListCode: String? = null,
    val mdbListUrl: String? = null,
    val mdbListUsername: String? = null,
    /** MDBList rejected the stored credential; the user has to connect it again. */
    val mdbListReconnectRequired: Boolean = false,
    /** Stored credential exists but MDBList could not confirm it (offline, server error). */
    val mdbListUnavailable: Boolean = false,
    val showMdbListApiKeyDialog: Boolean = false,
    val mdbListConnecting: Boolean = false,
    // Simkl (alternative remote sync provider)
    val isWeTrakrConnected: Boolean = false,
    val weTrakrBusy: Boolean = false,
    val weTrakrCode: com.arflix.tv.data.repository.wetrakr.WeTrakrDeviceCode? = null,
    val trackingWriteToWeTrakr: Boolean = false,
    val isSimklConnected: Boolean = false,
    val isSimklAuthStarting: Boolean = false,
    val isSimklPolling: Boolean = false,
    val isSimklV2Connected: Boolean = false,
    val simklUserCode: String? = null,
    val simklVerificationUrl: String? = null,
    val simklCodeExpiresAtMillis: Long? = null,
    val simklUsername: String? = null,
    val trackingWatchlistReadMode: com.arflix.tv.data.repository.sync.TrackingReadMode =
        com.arflix.tv.data.repository.sync.TrackingReadMode.AUTO,
    val trackingContinueReadMode: com.arflix.tv.data.repository.sync.TrackingReadMode =
        com.arflix.tv.data.repository.sync.TrackingReadMode.AUTO,
    val trackingWatchedReadMode: com.arflix.tv.data.repository.sync.TrackingReadMode =
        com.arflix.tv.data.repository.sync.TrackingReadMode.AUTO,
    val trackingWriteToTrakt: Boolean = false,
    val trackingWriteToSimkl: Boolean = false,
    // Trakt Sync
    val isSyncing: Boolean = false,
    val syncProgress: SyncProgress = SyncProgress(),
    val lastSyncTime: String? = null,
    val syncedMovies: Int = 0,
    val syncedEpisodes: Int = 0,
    // IPTV
    val iptvM3uUrl: String = "",
    val iptvEpgUrl: String = "",
    val iptvPlaylists: List<IptvPlaylistEntry> = emptyList(),
    val iptvStalkerPortals: List<StalkerPortalEntry> = emptyList(),
    /** Subscription end and stream limit per playlist / portal id, as last asked. */
    val iptvAccountInfo: Map<String, IptvAccountInfo> = emptyMap(),
    /** Channel count, last refresh and last problem per playlist or portal id. */
    val iptvSourceStatuses: Map<String, com.arflix.tv.data.repository.IptvSourceStatus> = emptyMap(),
    val iptvConnectionLimits: Map<String, IptvConnectionLimitState> = emptyMap(),
    /** Source ids whose account details are being asked right now. */
    val iptvAccountInfoRefreshing: Set<String> = emptySet(),
    val iptvSortOrder: String = "provider",
    val iptvChannelCount: Int = 0,
    val isIptvLoading: Boolean = false,
    val iptvError: SettingsMessage? = null,
    val iptvStatusMessage: SettingsMessage? = null,
    val iptvStatusType: ToastType = ToastType.INFO,
    val iptvProgressText: String? = null,
    val iptvProgressPercent: Int = 0,
    val iptvSelectedPlaylistId: String? = null,
    val iptvAvailableGroups: List<String> = emptyList(),
    val iptvHiddenGroups: List<String> = emptyList(),
    val iptvGroupOrder: List<String> = emptyList(),
    /** True while the open categories page belongs to a Stalker portal. */
    val iptvSelectedHasCatalogTabs: Boolean = false,
    val iptvCategoryTab: StalkerCategoryTab = StalkerCategoryTab.LIVE,
    val iptvStalkerVodCategories: List<StalkerApi.StalkerCategory> = emptyList(),
    val iptvStalkerSeriesCategories: List<StalkerApi.StalkerCategory> = emptyList(),
    val iptvHiddenVodCategories: List<String> = emptyList(),
    val iptvHiddenSeriesCategories: List<String> = emptyList(),
    val isIptvStalkerCategoriesLoading: Boolean = false,
    /**
     * False while the open portal has no stored category names yet, which is
     * not the same as a portal that answered with none. An empty list under
     * false means "not fetched yet", under true it means "this portal has no
     * categories" - two different sentences on screen.
     */
    val iptvStalkerCategoriesLoaded: Boolean = false,
    val vodSearchEnabled: Boolean = true,
    val epgVodActionsEnabled: Boolean = true,
    val fallbackChannelLogosEnabled: Boolean = false,
    // App updates
    val isSelfUpdateSupported: Boolean = true,
    val quietUpdateNotifications: Boolean = false,
    val updateStatus: com.arflix.tv.updater.UpdateStatus = com.arflix.tv.updater.UpdateStatus.Idle,
    val showAppUpdateDialog: Boolean = false,
    val showUnknownSourcesDialog: Boolean = false,
    // Catalogs
    val catalogs: List<CatalogConfig> = emptyList(),
    val isKidsProfile: Boolean = false,
    val kidsListApproval: KidsListApprovalUi? = null,
    /** A parent approving (or un-approving) a whole addon catalog for this kids profile. */
    val kidsCatalogApproval: KidsCatalogApprovalUi? = null,
    val pendingYouTubeUrl: String? = null,
    val youTubeApprovalProfileId: String? = null,
    val youTubeApprovalError: SettingsMessage? = null,
    val youTubeApprovalFailures: Int = 0,
    val catalogSearchQuery: String = "",
    val catalogSearchResults: List<CatalogDiscoveryResult> = emptyList(),
    val isCatalogSearching: Boolean = false,
    val catalogSearchError: SettingsMessage? = null,
    val pendingPackManifest: CatalogPackManifest? = null,
    val pendingPackUrl: String? = null,
    val isPackLoading: Boolean = false,
    val packError: SettingsMessage? = null,
    val builtInCollectionsEnabled: Boolean = true,
    // Addons
    val addons: List<Addon> = emptyList(),
    val isRefreshingAddons: Boolean = false,
    val isAddonInstallLoading: Boolean = false,
    val pendingAddonInstall: PendingAddonInstall? = null,
    // Community addon catalog
    val communityAddons: List<CommunityAddon> = emptyList(),
    val isCommunityAddonsLoading: Boolean = false,
    val communityAddonsFailed: Boolean = false,
    /** Transport URLs of community addons being installed or removed right now. */
    val communityAddonBusyUrls: Set<String> = emptySet(),
    val torrServerBaseUrl: String = "",
    val homeServerConnection: HomeServerConnection? = null,
    val homeServerConnections: List<HomeServerConnection> = emptyList(),
    val isHomeServerConnecting: Boolean = false,
    val homeServerError: SettingsMessage? = null,
    val plexHomeServerAuth: PlexPinAuthSession? = null,
    val isPlexHomeServerPolling: Boolean = false,
    // Content language (TMDB metadata)
    val contentLanguage: String = "en-US",
    // Device mode override
    val deviceModeOverride: String = "auto",
    // Skip profile selection
    val skipProfileSelection: Boolean = false,
    val oledBlackBackground: Boolean = false,
    val clockFormat: String = "24h",
    val qualityFilters: List<QualityFilterConfig> = emptyList(),
    // Spoiler blur â€” blur unwatched episode card images and hide synopsis
    val spoilerBlurEnabled: Boolean = false,
    // Accent color — user-selectable theme colour for focus rings, buttons, and selected items
    val accentColor: String = "White",
    val qualityFilterPresetLabel: String = "OFF",
    // Toast
    val toastMessage: SettingsMessage? = null,
    val toastType: ToastType = ToastType.INFO,
    // AI Subtitles
    val subtitleAiEnabled: Boolean = false,
    val subtitleAiAutoSelect: Boolean = false,
    val subtitleAiFindBestMatch: Boolean = false,
    /** Sync by hearing after an unverified scan (the setting exists in the sideload build only). */
    val subtitleHearingSync: Boolean = true,
    /** Below 2.5 GB of RAM sync by hearing is off unless the user turns it on. */
    val subtitleHearingSyncLowMemory: Boolean = false,
    val subtitlePreloadEnabled: Boolean = true,
    val dolbyVisionCompatEnabled: Boolean = true,
    val subtitleAiApiKey: String = "",
    val subtitleAiModel: SubtitleAiModel = SubtitleAiModel.GROQ_LLAMA_70B,
    val subtitleRemoveHearingImpaired: Boolean = true,
    val aiKeyServerState: AiKeyServerState = AiKeyServerState(),
    val smoothScrolling: Boolean = true,
    // Stream Integrations
    val streamIntegrations: List<StreamIntegrationConfig> = emptyList(),
    val streamProviderItems: List<StreamProviderItem> = emptyList(),
    val streamSearchMode: StreamSearchMode = StreamSearchMode.PARALLEL,
    val pluginsCount: Int = 0,
    val isTelegramConnected: Boolean = false,
    val telegramUserName: String? = null
)

/** See [com.arflix.tv.data.repository.KidsTrustedCatalogs]. */
data class KidsCatalogApprovalUi(
    val profileId: String,
    val catalog: CatalogConfig,
    val catalogKeys: List<String>,
    val approved: Boolean,
    val needsPin: Boolean = false,
    val pinAttempts: Int = 0,
    val saving: Boolean = false,
    val error: SettingsMessage? = null
)

data class KidsListApprovalUi(
    val profileId: String,
    val catalog: CatalogConfig,
    val needsPin: Boolean = true,
    val pinAttempts: Int = 0,
    val loading: Boolean = false,
    val items: List<MediaItem> = emptyList(),
    val nextOffset: Int? = null,
    val error: SettingsMessage? = null
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
    private val traktRepository: TraktRepository,
    private val streamRepository: StreamRepository,
    private val mediaRepository: MediaRepository,
    private val catalogRepository: CatalogRepository,
    private val catalogDiscoveryRepository: CatalogDiscoveryRepository,
    private val iptvRepository: IptvRepository,
    private val homeServerRepository: HomeServerRepository,
    private val watchlistRepository: WatchlistRepository,
    private val authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
    private val tvDeviceAuthRepository: TvDeviceAuthRepository,
    private val traktSyncService: TraktSyncService,
    private val cloudSyncRepository: CloudSyncRepository,
    private val launcherContinueWatchingRepository: LauncherContinueWatchingRepository,
    private val appUpdateRepository: AppUpdateRepository,
    private val updatePreferences: UpdatePreferences,
    private val apkDownloader: ApkDownloader,
    private val updateStatusManager: com.arflix.tv.updater.UpdateStatusManager,
    private val mdbListRepository: com.arflix.tv.data.repository.MdbListRepository,
    private val syncProviderStore: com.arflix.tv.data.repository.sync.SyncProviderStore,
    private val watchHistoryRepository: com.arflix.tv.data.repository.WatchHistoryRepository,
    private val weTrakr: com.arflix.tv.data.repository.wetrakr.WeTrakrRepository,
    private val simklAuthManager: com.arflix.tv.data.repository.simkl.SimklAuthManager,
    private val simklSyncService: com.arflix.tv.data.repository.simkl.SimklSyncService,
    private val streamIntegrationRepository: StreamIntegrationRepository,
    private val pluginManager: PluginManager,
    private val telegramRepository: TelegramRepository,
    private val communityAddonRepository: CommunityAddonRepository,
    private val traktManualSync: com.arflix.tv.data.repository.TraktManualSync,
    private val partnerDelivery: dagger.Lazy<com.arflix.tv.data.repository.PartnerDeliveryRepository>? = null,
    private val kidsContentFilter: KidsContentFilter? = null
) : ViewModel() {
    private fun visibleCatalogs(catalogs: List<CatalogConfig>): List<CatalogConfig> {
        return catalogs.filter { config ->
            when (config.kind) {
                CatalogKind.COLLECTION -> false
                CatalogKind.COLLECTION_RAIL -> CollectionTemplateManifest.isValidCollectionConfig(config)
                else -> true
            }
        }
    }

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    /**
     * Whether the active profile is a kids profile, kept apart from [_uiState]: many updates
     * build a copy of the state around a suspending call and write it back, and such a stale
     * copy put back `isKidsProfile = false` on a kids profile — hiding its kids-only options
     * (list and catalog approvals) for good. See [observeProfileChanges], which repairs it.
     */
    private val activeProfileIsKids = MutableStateFlow(false)
    /** The active profile's hidden nav sections as stored; null until first read. */
    private val storedHiddenNavigationSections = MutableStateFlow<Set<String>?>(null)
    /** The active profile's IPTV lists as stored; null until first read. See [observeIptvConfig]. */
    private val storedIptvConfig = MutableStateFlow<IptvConfig?>(null)
    private var kidsListApprovalJob: Job? = null
    private var kidsListApprovalSession: KidsListApprovalSession? = null
    private fun managedPermissions() = if (com.arflix.tv.BuildConfig.PARTNER_MANAGEMENT_ENABLED)
        partnerDelivery?.get()?.activeDelivery()?.permissions else null

    /** An administrator decides about this device's settings, so the assistant only explains them. */
    val isManaged: Boolean get() = managedPermissions() != null

    private fun canManage(permission: String): Boolean {
        val permissions = managedPermissions() ?: return true
        val allowed = when (permission) {
            "catalogs" -> permissions.editCatalogs
            "connections" -> permissions.addConnections
            "appearance" -> permissions.editAppearance
            "metadata" -> permissions.editMetadata
            else -> permissions.editPlayback
        }
        if (!allowed) _uiState.value = _uiState.value.copy(
            toastMessage = SettingsMessage.Raw("This setting is managed by your administrator."), toastType = ToastType.ERROR)
        return allowed
    }
    private val preferenceWriter by lazy {
        SettingsPreferenceWriter(context.settingsDataStore, _uiState, viewModelScope,
            profileId = profileManager::getProfileIdSync,
            onSaved = { syncLocalStateToCloud(silent = true) },
            onFailure = { error ->
                AppLogger.recordException(error, mapOf("error_area" to "Settings", "action" to "savePreference"))
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_preference_save_failed),
                    toastType = ToastType.ERROR)
            },
            onSyncFailure = { error ->
                AppLogger.recordException(error, mapOf("error_area" to "Settings", "action" to "syncPreference"))
            },
            onCommitted = cloudSyncRepository::markLocalStateDirty)
    }
    private var settingsCloudSyncJob: Job? = null

    private fun contentLanguageKey() = profileManager.profileStringKey("content_language")

    private fun defaultSubtitleKey() = profileManager.profileStringKey("default_subtitle")
    private fun defaultSubtitleKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "default_subtitle")
    private fun subtitleSettingsUpdatedAtKey() = profileManager.profileStringKey("subtitle_settings_updated_at")
    private fun defaultAudioLanguageKey() = profileManager.profileStringKey("default_audio_language")
    private fun defaultAudioLanguageKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "default_audio_language")
    private fun subtitleUsageKey() = profileManager.profileStringKey("subtitle_usage_v1")
    private fun cardLayoutModeKey() = profileManager.profileStringKey("card_layout_mode")
    private fun cardLayoutModeKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "card_layout_mode")
    private fun frameRateMatchingModeKey() = profileManager.profileStringKey("frame_rate_matching_mode")
    private fun frameRateMatchingModeKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "frame_rate_matching_mode")
    private fun autoPlayNextKey() = profileManager.profileBooleanKey("auto_play_next")
    private fun seekThumbnailsKey() = profileManager.profileBooleanKey(SEEK_THUMBNAILS_PREF)
    private fun secondaryAudioLanguageKey() = profileManager.profileStringKey(SECONDARY_AUDIO_LANGUAGE_PREF)
    private fun customPosterTemplateKey() = profileManager.profileStringKey(com.arflix.tv.util.CustomPosterTemplate.PREF_NAME)
    private fun autoSourceFailoverKey() = profileManager.profileBooleanKey(AUTO_SOURCE_FAILOVER_PREF)
    private fun externalPlayerKey() = profileManager.profileBooleanKey(com.arflix.tv.ui.screens.player.EXTERNAL_PLAYER_PREF)
    private fun autoPlayNextKeyFor(profileId: String) = profileManager.profileBooleanKeyFor(profileId, "auto_play_next")
    private fun autoPlaySingleSourceKey() = profileManager.profileBooleanKey("auto_play_single_source")
    private fun autoPlaySingleSourceKeyFor(profileId: String) = profileManager.profileBooleanKeyFor(profileId, "auto_play_single_source")
    private fun autoPlayMinQualityKey() = profileManager.profileStringKey("auto_play_min_quality")
    private fun autoPlayMinQualityKeyFor(profileId: String) = profileManager.profileStringKeyFor(profileId, "auto_play_min_quality")
    private fun trailerAutoPlayKey() = profileManager.profileBooleanKey("trailer_auto_play")
    private fun trailerSoundEnabledKey() = profileManager.profileBooleanKey("trailer_sound_enabled")
    private fun addonStreamDetailsKey() = com.arflix.tv.util.addonStreamDetailsKey(profileManager.getProfileIdSync())
    private fun trailerDelayKey() = profileManager.profileStringKey("trailer_delay_seconds")
    private fun guideRowCountKey() = profileManager.profileStringKey("guide_row_count")
    private fun trailerInCardsKey() = profileManager.profileBooleanKey("trailer_in_cards")
    private fun netflixHomeStyleKey() = profileManager.profileBooleanKey(com.arflix.tv.ui.screens.home.NETFLIX_HOME_STYLE_KEY)
    private fun netflixHomeBackdropKey() = profileManager.profileBooleanKey(com.arflix.tv.ui.screens.home.NETFLIX_HOME_BACKDROP_KEY)
    private fun watchlistOnHomeKey() = profileManager.profileBooleanKey(com.arflix.tv.util.WATCHLIST_ON_HOME)
    private fun homeBillboardKey() = profileManager.profileStringKey(com.arflix.tv.ui.screens.home.HOME_BILLBOARD_KEY)
    private fun comingUpOnHomeKey() = profileManager.profileBooleanKey(com.arflix.tv.ui.screens.home.COMING_UP_ON_HOME)
    private fun showBudgetKey() = profileManager.profileBooleanKey("show_budget_on_home")
    private fun showEpisodeRatingsKey() = profileManager.profileBooleanKey("show_episode_ratings")
    private fun animeStructuringStyleKey() = profileManager.profileStringKey(AnimeStructuringStyle.PREFERENCE_KEY)
    private fun iptvFavoritesOnHomeKey() =
        profileManager.profileBooleanKey(com.arflix.tv.util.IPTV_FAVORITES_ON_HOME)
    private fun clockFormatKey() = profileManager.profileStringKey("clock_format")
    private fun smoothScrollingKey() = profileManager.profileBooleanKey("smooth_scrolling")
    private fun spoilerBlurKey() = profileManager.profileBooleanKey("spoiler_blur")
    // Stored as a string because ProfileManager has no int helper and we only persist
    // a handful of discrete dB values. Parsed back to Int on read.
    private fun volumeBoostDbKey() = profileManager.profileStringKey("volume_boost_db")
    private fun showLoadingStatsKey() = profileManager.profileBooleanKey("show_loading_stats")

    private fun subtitleSizeKey() = profileManager.profileStringKey("subtitle_size")
    private fun subtitleColorKey() = profileManager.profileStringKey("subtitle_color")
    private fun subtitleOffsetKey() = profileManager.profileStringKey("subtitle_offset")
    private fun subtitleStyleKey() = profileManager.profileStringKey("subtitle_style")
    private fun subtitleOutlineColorKey() = profileManager.profileStringKey("subtitle_outline_color")
    private fun subtitleFontKey() = profileManager.profileStringKey("subtitle_font")
    private fun subtitleStylizedKey() = profileManager.profileBooleanKey("subtitle_stylized")
    private fun filterSubtitlesByLanguageKey() = profileManager.profileBooleanKey("filter_subtitles_by_lang")
    private fun useForcedSubtitlesKey() = profileManager.profileBooleanKey("use_forced_subtitles")
    private fun secondarySubtitleKey() = profileManager.profileStringKey("secondary_subtitle")
    private val dnsProviderKey = stringPreferencesKey(OkHttpProvider.DNS_PROVIDER_PREF_KEY)
    private val customUserAgentKey = stringPreferencesKey(OkHttpProvider.USER_AGENT_PREF_KEY)
    private fun includeSpecialsKey() = profileManager.profileBooleanKey("include_specials")
    private val qualityFiltersKey = stringPreferencesKey("quality_filters")

    // Global (non-profile-scoped) AI subtitle settings â€” device-wide, not per-profile
    private val subtitleAiEnabledKey = booleanPreferencesKey("subtitle_ai_enabled")
    private val subtitleAiAutoSelectKey = booleanPreferencesKey("subtitle_ai_auto_select")
    private val subtitleAiFindBestMatchKey = booleanPreferencesKey("subtitle_ai_find_best_match")
    private val subtitleHearingSyncKey = booleanPreferencesKey("subtitle_hearing_sync_v2")
    private val hearingLowMemory by lazy { com.arflix.tv.ui.screens.player.audiosync.SpotConnections.isLowMemoryTv(context) }
    private val subtitlePreloadEnabledKey = booleanPreferencesKey("subtitle_preload_enabled")
    private val dolbyVisionCompatKey = booleanPreferencesKey("dolby_vision_compat")
    private val subtitleAiApiKeyKey = stringPreferencesKey("subtitle_ai_api_key")
    private val subtitleAiModelKey = stringPreferencesKey("subtitle_ai_model")
    private val subtitleRemoveHearingImpairedKey = booleanPreferencesKey("subtitle_remove_hearing_impaired")
    private fun includeSpecialsKeyFor(profileId: String) = profileManager.profileBooleanKeyFor(profileId, "include_specials")
    private val gson = Gson()
    private var lastObservedIptvM3u: String = ""
    private var lastObservedStalkerUrl: String = ""

    private var traktPollingJob: Job? = null
    private var simklPollingJob: Job? = null
    private var mdbListPollingJob: Job? = null
    private var traktStartupJob: Job? = null
    private var loadSettingsJob: Job? = null
    private var integrationMetadataJob: Job? = null
    private var syncSummaryJob: Job? = null
    private var plexHomeServerPollingJob: Job? = null
    private var plexHomeServerUrl: String? = null
    private var plexHomeServerDisplayName: String? = null
    private var iptvLoadJob: Job? = null
    private var catalogSearchJob: Job? = null
    private var aiKeyServer: AiKeyConfigServer? = null
    private var lastCloudSyncedUserId: String? = null
    private var cloudDeviceCode: String? = null
    private var cloudUserCode: String? = null
    private var cloudVerificationUrl: String? = null
    private var cloudPollIntervalMs: Long = 800L
    private var cloudExpiresAtMs: Long = 0L
    private var cloudPollingJob: Job? = null
    private var pendingProfileSwitchAfterCloudLogin: Boolean = false
    private var observedProfileId: String? = null
    private var hasObservedIptvConfig: Boolean = false
    private var lastObservedIptvConfigSignature: String? = null

    private enum class CloudRestoreResult {
        RESTORED,
        NO_BACKUP,
        FAILED
    }

    private enum class QualityFilterPreset(
        val label: String,
        val filterId: String?,
        val regexPattern: String?
    ) {
        OFF(label = "OFF", filterId = null, regexPattern = null),
        HD_1080_PLUS(
            label = "1080p+",
            filterId = "preset_quality_1080_plus",
            regexPattern = "(?:360|480|576|720)p|cam|hdcam|hdts|hdtc|telesync|telecine|ts|tc|screener|scr|sd"
        ),
        HD_1080_ONLY(
            label = "1080p only",
            filterId = "preset_quality_1080_only",
            regexPattern = "(?:2160|4k|uhd)|(?:360|480|576|720)p|cam|hdcam|hdts|hdtc|telesync|telecine|ts|tc|screener|scr|sd"
        ),
        HD_720_PLUS(
            label = "720p+",
            filterId = "preset_quality_720_plus",
            regexPattern = "(?:360|480|576)p|cam|hdcam|hdts|hdtc|telesync|telecine|ts|tc|screener|scr|sd"
        ),
        CUSTOM(label = "CUSTOM", filterId = null, regexPattern = null);

        fun toFilters(): List<QualityFilterConfig> {
            if (this == OFF || this == CUSTOM || filterId == null || regexPattern == null) return emptyList()
            return listOf(
                QualityFilterConfig(
                    id = filterId,
                    deviceName = "Preset: $label",
                    regexPattern = regexPattern,
                    enabled = true
                )
            )
        }
    }

    init {
        // Live TV AI subtitles settings are written by their own rows (LiveAiSubsSettingsRows);
        // push them to the cloud like every other setting, once they settle.
        viewModelScope.launch {
            com.arflix.tv.ui.screens.tv.live.aisubs.LiveAiSubsPrefs.flow(context)
                .map { listOf(it.enabled, it.autoStart) }
                .distinctUntilChanged()
                .drop(1)
                .collect { syncLocalStateToCloud(silent = true) }
        }
        _uiState.value = _uiState.value.copy(
            diagnosticsSharingEnabled = DiagnosticsManager.isReportingEnabled(context),
            usageStatisticsEnabled = DiagnosticsManager.isUsageEnabled(context)
        )
        loadSettings()
        observeProfileChanges()
        observeAddons()
        observeTorrServer()
        observeHomeServer()
        observeSyncState()
        observeTraktConnection()
        observeMdbListConnection()
        observeAuthState()
        observeIptvConfig()
        observeIptvGroupPrefs()
        initializeCatalogs()
        observeCatalogs()
        observeStreamIntegrations()
        initializeUpdaterState()
        checkForAppUpdates(force = false, showNoUpdateFeedback = false)
        refreshPlaybackCacheInfo()
    }

    /** Re-reads the playback cache's limit, usage and the space available for it. */
    fun refreshPlaybackCacheInfo() {
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching {
                    val cache = com.arflix.tv.player.cache.PlaybackCache
                    cache.get(context)
                    Triple(cache.limitGb(context), cache.usedBytes(context), cache.maxAllowedBytes(context))
                }.getOrNull()
            } ?: return@launch
            _uiState.value = _uiState.value.copy(
                playbackCacheLimitGb = info.first,
                playbackCacheUsedBytes = info.second,
                playbackCacheMaxBytes = info.third
            )
        }
    }

    /** Steps the playback cache size to the next choice that fits the free space, and applies it at once. */
    fun cyclePlaybackCacheSize() {
        val state = _uiState.value
        setPlaybackCacheSize(com.arflix.tv.player.cache.PlaybackCache.nextLimitGb(state.playbackCacheLimitGb, state.playbackCacheMaxBytes))
    }

    fun setPlaybackCacheSize(next: Int) {
        _uiState.value = _uiState.value.copy(playbackCacheLimitGb = next)
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { com.arflix.tv.player.cache.PlaybackCache.setLimitGb(context, next) }
            }
            refreshPlaybackCacheInfo()
        }
    }

    /** Deletes everything in the playback cache. */
    fun clearPlaybackCache() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { com.arflix.tv.player.cache.PlaybackCache.clear(context) }
            }
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.playback_cache_cleared),
                toastType = ToastType.SUCCESS
            )
            refreshPlaybackCacheInfo()
        }
    }

    /** Measures every part of the storage overview (Settings > Storage). */
    fun refreshStorageUsage() {
        viewModelScope.launch {
            val usage = withContext(Dispatchers.IO) {
                runCatching { AppStorageUsage.measure(context, iptvRepository) }.getOrNull()
            } ?: return@launch
            _uiState.value = _uiState.value.copy(storageUsage = usage)
        }
    }

    /** Clears one part of the storage overview, then measures again. */
    fun clearStoragePart(part: StoragePart) {
        if (_uiState.value.storageClearing != null) return
        _uiState.value = _uiState.value.copy(storageClearing = part)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    runCatching { AppStorageUsage.clear(context, iptvRepository, part) }
                }
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.storage_cleared, listOf(SettingsMessage.Res(part.label))),
                    toastType = ToastType.SUCCESS
                )
            } finally {
                _uiState.value = _uiState.value.copy(storageClearing = null)
            }
            refreshStorageUsage()
            if (part == StoragePart.PLAYBACK_CACHE) refreshPlaybackCacheInfo()
        }
    }

    private fun observeIptvGroupPrefs() {
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                iptvRepository.observeHiddenGroups(),
                iptvRepository.observeGroupOrder()
            ) { hidden, order -> Pair(hidden, order) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .collect { (hidden, order) ->
                _uiState.value = _uiState.value.copy(
                    iptvHiddenGroups = hidden,
                    iptvGroupOrder = order
                )
            }
        }
        viewModelScope.launch {
            iptvRepository.observeStartLastChannel().collect { enabled ->
                _uiState.value = _uiState.value.copy(iptvStartLastChannel = enabled)
            }
        }
        viewModelScope.launch {
            iptvRepository.observeMergeSourceChannels().collect { enabled ->
                _uiState.value = _uiState.value.copy(iptvMergeSourceChannels = enabled)
            }
        }
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                iptvRepository.observeHiddenStalkerCategories(StalkerCatalogKind.MOVIES),
                iptvRepository.observeHiddenStalkerCategories(StalkerCatalogKind.SERIES)
            ) { movies, series -> Pair(movies, series) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
            .collect { (movies, series) ->
                _uiState.value = _uiState.value.copy(
                    iptvHiddenVodCategories = movies,
                    iptvHiddenSeriesCategories = series
                )
            }
        }
    }

    private fun initializeUpdaterState() {
        _uiState.value = _uiState.value.copy(
            isSelfUpdateSupported = appUpdateRepository.supportsSelfUpdate()
        )
        // If the app was updated to a new version, clear any previously ignored tag
        // so future updates are shown again.
        viewModelScope.launch {
            val ignoredTag = updatePreferences.ignoredTag.first()
            if (ignoredTag != null) {
                val installedVersion = appUpdateRepository.getInstalledVersionName()
                val ignoredNormalized = com.arflix.tv.updater.VersionUtils.normalize(ignoredTag)
                val installedNormalized = com.arflix.tv.updater.VersionUtils.normalize(installedVersion)
                if (ignoredNormalized == installedNormalized || !com.arflix.tv.updater.VersionUtils.isRemoteNewer(ignoredTag, installedVersion)) {
                    updatePreferences.setIgnoredTag(null)
                }
            }
        }

        viewModelScope.launch {
            updateStatusManager.status.collect { status ->
                _uiState.value = _uiState.value.copy(
                    updateStatus = status
                )
            }
        }

        viewModelScope.launch {
            updatePreferences.quietNotifications.collect { quiet ->
                _uiState.value = _uiState.value.copy(quietUpdateNotifications = quiet)
            }
        }
    }

    fun setQuietUpdateNotifications(enabled: Boolean) {
        viewModelScope.launch { updatePreferences.setQuietNotifications(enabled) }
    }

    fun setDiagnosticsSharingEnabled(enabled: Boolean) {
        DiagnosticsManager.setReportingEnabled(context, enabled)
        _uiState.value = _uiState.value.copy(diagnosticsSharingEnabled = enabled)
    }

    fun setUsageStatisticsEnabled(enabled: Boolean) {
        DiagnosticsManager.setUsageEnabled(context, enabled)
        _uiState.value = _uiState.value.copy(usageStatisticsEnabled = enabled)
    }

    /** For a screen that comes back on top: settings may have been changed on another one meanwhile. */
    fun reloadSettings() = loadSettings()

    private fun loadSettings() {
        loadSettingsJob?.cancel()
        integrationMetadataJob?.cancel()
        syncSummaryJob?.cancel()
        loadSettingsJob = viewModelScope.launch {
            val loadProfileId = profileManager.getProfileIdSync()
            // Load local preferences first
            val prefs = context.settingsDataStore.data.first()
            var defaultSub = prefs[defaultSubtitleKey()] ?: "Off"
            val defaultAudio = prefs[defaultAudioLanguageKey()] ?: "Auto (Original)"
            val cardLayoutMode = normalizeCardLayoutMode(prefs[cardLayoutModeKey()])
            val frameRateMode = normalizeFrameRateMode(prefs[frameRateMatchingModeKey()])
            val deviceModeOverride = prefs[com.arflix.tv.util.DEVICE_MODE_OVERRIDE_KEY] ?: "auto"
            val skipProfileSelection = prefs[com.arflix.tv.util.SKIP_PROFILE_SELECTION_KEY] ?: false
            val oledBlackBackground = prefs[com.arflix.tv.util.OLED_BLACK_BACKGROUND_KEY] ?: false
            val contentLang = resolveAppLanguage(prefs, loadProfileId)
            // Apply content language to MediaRepository immediately
            mediaRepository.contentLanguage = contentLang
            var autoPlay = prefs[autoPlayNextKey()] ?: true
            val seekThumbnailsEnabled = prefs[seekThumbnailsKey()] ?: true
            val secondaryAudio = prefs[secondaryAudioLanguageKey()]?.trim()?.takeIf { it.isNotBlank() } ?: "Off"
            val customPosterTemplate = prefs[customPosterTemplateKey()]?.trim().orEmpty()
            val autoSourceFailover = prefs[autoSourceFailoverKey()] ?: true
            val externalPlayer = prefs[externalPlayerKey()] ?: false
            var autoPlaySingleSource = prefs[autoPlaySingleSourceKey()] ?: true
            // Ensure defaults are persisted on first launch so they're never ambiguous
            if (prefs[autoPlaySingleSourceKey()] == null) {
                autoPlaySingleSource = true
                context.settingsDataStore.edit { it[autoPlaySingleSourceKey()] = true }
            }
            if (prefs[autoPlayNextKey()] == null) {
                context.settingsDataStore.edit { it[autoPlayNextKey()] = true }
            }
            val autoPlayMinQuality = normalizeAutoPlayMinQuality(prefs[autoPlayMinQualityKey()])
            val autoPlayMaxQuality = AutoplayLimits.normalizeQuality(prefs[profileManager.profileStringKey("auto_play_max_quality")])
            val autoPlayMaxSizeGb = AutoplayLimits.normalizeSizeGb(prefs[profileManager.profileIntKey("auto_play_max_size_gb")] ?: 0)
            val trailerAutoPlay = prefs[trailerAutoPlayKey()] ?: true
            val trailerSoundEnabled = prefs[trailerSoundEnabledKey()] ?: false
            val showAddonStreamDetails = prefs[addonStreamDetailsKey()] ?: false
            val trailerDelaySeconds = prefs[trailerDelayKey()]?.toIntOrNull() ?: com.arflix.tv.ui.screens.home.DEFAULT_TRAILER_DELAY_SECONDS
            val guideRowCount = prefs[guideRowCountKey()]?.toIntOrNull()
                ?.takeIf { it in 6..10 } ?: 0
            val trailerInCards = prefs[trailerInCardsKey()] ?: true
            val netflixHomeStyle = prefs[netflixHomeStyleKey()] ?: true
            val netflixHomeBackdrop = prefs[netflixHomeBackdropKey()] ?: true
            val watchlistOnHome = prefs[watchlistOnHomeKey()] ?: false
            val comingUpOnHome = prefs[comingUpOnHomeKey()] ?: false
            val homeBillboard = com.arflix.tv.ui.screens.home.HomeBillboardConfig.decode(
                com.arflix.tv.ui.screens.home.storedHomeBillboard(prefs, profileManager.getProfileIdSync())
            )
            val spoilerBlurEnabled = prefs[spoilerBlurKey()] ?: false
            val showBudget = prefs[showBudgetKey()] ?: true
            val showEpisodeRatings = prefs[showEpisodeRatingsKey()] ?: false
            val animeStructuringStyle = AnimeStructuringStyle.fromId(prefs[animeStructuringStyleKey()])
            val iptvFavoritesOnHome = prefs[iptvFavoritesOnHomeKey()] ?: true
            val clockFormat = prefs[clockFormatKey()] ?: "24h"
            // One-time migration: read old "focus_border_color" key if new "accent_color" is absent
            val OLD_FOCUS_BORDER_COLOR_KEY = stringPreferencesKey("focus_border_color")
            val legacyColor = prefs[OLD_FOCUS_BORDER_COLOR_KEY]
            val accentColor = prefs[com.arflix.tv.util.ACCENT_COLOR_KEY] ?: legacyColor ?: "White"
            // Schedule async migration to copy old key → new key and delete old
            if (legacyColor != null) {
                viewModelScope.launch {
                    context.settingsDataStore.edit {
                        val old = it[OLD_FOCUS_BORDER_COLOR_KEY] ?: return@edit
                        it[com.arflix.tv.util.ACCENT_COLOR_KEY] = old
                        it.remove(OLD_FOCUS_BORDER_COLOR_KEY)
                    }
                }
            }
            val volumeBoostDb = prefs[volumeBoostDbKey()]?.toIntOrNull()?.coerceIn(0, 15) ?: 0
            val showLoadingStats = prefs[showLoadingStatsKey()] ?: true
            val smoothScrolling = prefs[smoothScrollingKey()] ?: true
            val vodSearchEnabled = prefs[IPTV_VOD_SEARCH_ENABLED_KEY] ?: true
            val epgVodActionsEnabled = prefs[IPTV_EPG_VOD_ACTIONS_ENABLED_KEY] ?: true

            val subtitleSize = prefs[subtitleSizeKey()] ?: "Medium"
            val subtitleColor = prefs[subtitleColorKey()] ?: "White"
            val subtitleStyle = prefs[subtitleStyleKey()] ?: "Bold"
            val subtitleOutlineColor = prefs[subtitleOutlineColorKey()]
                ?: com.arflix.tv.ui.screens.player.SubtitleEdgeStyle.DEFAULT_OUTLINE_COLOR
            val subtitleFont = SubtitleFontOption.fromPreference(prefs[subtitleFontKey()]).preferenceValue
            val subtitleOffset = prefs[subtitleOffsetKey()] ?: "Bottom"
            val subtitleStylized = prefs[subtitleStylizedKey()] ?: true
            val filterSubtitlesByLanguage = prefs[filterSubtitlesByLanguageKey()] ?: true
            val useForcedSubtitles = prefs[useForcedSubtitlesKey()] ?: false
            val secondarySubtitle = prefs[secondarySubtitleKey()]?.trim()?.takeIf { it.isNotBlank() } ?: "Off"
            val dnsProviderValue = normalizeDnsProviderValue(prefs[dnsProviderKey])
            val customUserAgent = prefs[customUserAgentKey].orEmpty().trim()
            OkHttpProvider.setCustomUserAgent(customUserAgent)
            val includeSpecials = prefs[includeSpecialsKey()] ?: false
            val qualityFilters = runCatching {
                val json = prefs[qualityFiltersKey].orEmpty()
                if (json.isBlank()) {
                    emptyList()
                } else {
                    gson.fromJson<List<QualityFilterConfig>>(
                        json,
                        TypeToken.getParameterized(List::class.java, QualityFilterConfig::class.java).type
                    ).orEmpty()
                }
            }.getOrDefault(emptyList())

            val subtitleAiEnabled = prefs[subtitleAiEnabledKey] ?: false
            val subtitleAiAutoSelect = prefs[subtitleAiAutoSelectKey] ?: false
            val subtitleAiFindBestMatch = prefs[subtitleAiFindBestMatchKey] ?: false
            val subtitleHearingSync = prefs[subtitleHearingSyncKey] ?: !hearingLowMemory
            val subtitlePreloadEnabled = prefs[subtitlePreloadEnabledKey] ?: true
            val dolbyVisionCompatEnabled = prefs[dolbyVisionCompatKey] ?: true
            val subtitleAiApiKey = prefs[subtitleAiApiKeyKey] ?: ""
            val subtitleAiModel = runCatching {
                SubtitleAiModel.valueOf(prefs[subtitleAiModelKey] ?: SubtitleAiModel.GROQ_LLAMA_70B.name)
            }.getOrDefault(SubtitleAiModel.GROQ_LLAMA_70B)
            val subtitleRemoveHearingImpaired = prefs[subtitleRemoveHearingImpairedKey] ?: true

            // Check auth statuses
            val authState = authRepository.authState.first()
            val isLoggedIn = authState is AuthState.Authenticated
            val accountEmail = (authState as? AuthState.Authenticated)?.email
            val isTrakt = traktRepository.hasTrakt()
            val isMdbList = mdbListRepository.isConnected()
            val isSimkl = simklAuthManager.isConnected()
            val trackingPreferences = syncProviderStore.getTrackingPreferences()

            if (profileManager.getProfileIdSync() != loadProfileId) return@launch

            // Get Trakt expiration if authenticated
            var traktExpiration: String? = null
            if (isTrakt) {
                traktExpiration = traktRepository.getTokenExpirationDate()
            }

            val subtitleOptions = loadSubtitleOptions(defaultSub)
            val audioLanguageOptions = loadAudioLanguageOptions(defaultAudio)
            withContext(Dispatchers.Default) {
                catalogRepository.ensurePreinstalledDefaults(mediaRepository.getDefaultCatalogConfigs())
            }
            val watchlistCount = try {
                withContext(Dispatchers.IO) { watchlistRepository.getLocalWatchlistItems().size }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                0
            }
            val historyCount = try {
                withContext(Dispatchers.IO) { watchHistoryRepository.getContinueWatching().size }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                0
            }

            if (profileManager.getProfileIdSync() != loadProfileId) return@launch
            val traktConnection = traktRepository.connection.first()
            if (traktConnection.profileId != loadProfileId) return@launch
            val currentState = _uiState.value
            _uiState.value = currentState.copy(
                defaultSubtitle = defaultSub,
                subtitleOptions = subtitleOptions,
                defaultAudioLanguage = defaultAudio,
                audioLanguageOptions = audioLanguageOptions,
                cardLayoutMode = cardLayoutMode,
                frameRateMatchingMode = frameRateMode,
                autoPlayNext = autoPlay,
                seekThumbnailsEnabled = seekThumbnailsEnabled,
                secondaryAudioLanguage = secondaryAudio,
                customPosterTemplate = customPosterTemplate,
                autoSourceFailover = autoSourceFailover,
                externalPlayer = externalPlayer,
                autoPlaySingleSource = autoPlaySingleSource,
                autoPlayMinQuality = autoPlayMinQuality,
                autoPlayMaxQuality = autoPlayMaxQuality,
                autoPlayMaxSizeGb = autoPlayMaxSizeGb,
                trailerAutoPlay = trailerAutoPlay,
                trailerSoundEnabled = trailerSoundEnabled,
                showAddonStreamDetails = showAddonStreamDetails,
                trailerDelaySeconds = trailerDelaySeconds,
                guideRowCount = guideRowCount,
                trailerInCards = trailerInCards,
                netflixHomeStyle = netflixHomeStyle,
                netflixHomeBackdrop = netflixHomeBackdrop,
                watchlistOnHome = watchlistOnHome,
                comingUpOnHome = comingUpOnHome,
                homeBillboard = homeBillboard,
                showBudget = showBudget,
                showEpisodeRatings = showEpisodeRatings,
                animeStructuringStyle = animeStructuringStyle,
                iptvFavoritesOnHome = iptvFavoritesOnHome,
                volumeBoostDb = volumeBoostDb,
                showLoadingStats = showLoadingStats,

                subtitleSize = subtitleSize,
                subtitleColor = subtitleColor,
                subtitleStyle = subtitleStyle,
                subtitleOutlineColor = subtitleOutlineColor,
                subtitleFont = subtitleFont,
                subtitleOffset = subtitleOffset,
                subtitleStylized = subtitleStylized,
                filterSubtitlesByLanguage = filterSubtitlesByLanguage,
                useForcedSubtitles = useForcedSubtitles,
                secondarySubtitle = secondarySubtitle,
                dnsProvider = dnsProviderLabel(dnsProviderValue),
                customUserAgent = customUserAgent,
                includeSpecials = includeSpecials,
                spoilerBlurEnabled = spoilerBlurEnabled,
                isLoggedIn = isLoggedIn,
                accountEmail = accountEmail,
                isTraktAuthenticated = traktConnection.connected,
                traktReconnectRequired = traktConnection.reconnectRequired,
                traktExpiration = traktExpiration,
                watchlistCount = watchlistCount,
                historyCount = historyCount,
                traktUsername = null,
                isMdbListConnected = isMdbList,
                isMdbListAuthStarting = false,
                isMdbListPolling = false,
                mdbListCode = null,
                mdbListUrl = null,
                mdbListUsername = null,
                isWeTrakrConnected = weTrakr.isConnected(),
                weTrakrBusy = false, weTrakrCode = null,
                isSimklConnected = isSimkl,
                simklUsername = null,
                trackingWatchlistReadMode = trackingPreferences.watchlistReadMode,
                trackingContinueReadMode = trackingPreferences.continueWatchingReadMode,
                trackingWatchedReadMode = trackingPreferences.watchedReadMode,
                trackingWriteToTrakt = trackingPreferences.writeToTrakt == true,
                trackingWriteToWeTrakr = trackingPreferences.writeToWeTrakr == true,
                trackingWriteToSimkl = trackingPreferences.writeToSimkl == true,
                lastSyncTime = null,
                syncedMovies = 0,
                syncedEpisodes = 0,
                contentLanguage = contentLang,
                deviceModeOverride = deviceModeOverride,
                skipProfileSelection = skipProfileSelection,
                oledBlackBackground = oledBlackBackground,
                clockFormat = clockFormat,
                accentColor = accentColor,
                qualityFilters = qualityFilters,
                qualityFilterPresetLabel = detectQualityFilterPreset(qualityFilters).label,
                subtitleAiEnabled = subtitleAiEnabled,
                subtitleAiAutoSelect = subtitleAiAutoSelect,
                subtitleAiFindBestMatch = subtitleAiFindBestMatch,
                subtitleHearingSync = subtitleHearingSync,
                subtitleHearingSyncLowMemory = hearingLowMemory,
                subtitlePreloadEnabled = subtitlePreloadEnabled,
                dolbyVisionCompatEnabled = dolbyVisionCompatEnabled,
                subtitleAiApiKey = subtitleAiApiKey,
                subtitleAiModel = subtitleAiModel,
                subtitleRemoveHearingImpaired = subtitleRemoveHearingImpaired,
                smoothScrolling = smoothScrolling,
                vodSearchEnabled = vodSearchEnabled,
                epgVodActionsEnabled = epgVodActionsEnabled,
                fallbackChannelLogosEnabled = prefs[IPTV_FALLBACK_LOGOS_ENABLED_KEY] ?: false,
            )

            refreshIntegrationUsernames(loadProfileId, isTrakt, isMdbList, isSimkl)
            if (isTrakt || isMdbList || isSimkl) refreshSyncSummary(loadProfileId)
        }
    }

    private fun refreshIntegrationUsernames(
        profileId: String,
        isTraktConnected: Boolean,
        isMdbListConnected: Boolean,
        isSimklConnected: Boolean = false
    ) {
        integrationMetadataJob?.cancel()
        integrationMetadataJob = viewModelScope.launch {
            if (isTraktConnected) {
                launch {
                    // A slow answer is not a failure; only a real error marks the session unavailable.
                    val session = withTimeoutOrNull(5_000L) { traktRepository.checkSession() }
                    if (
                        profileManager.getProfileIdSync() == profileId &&
                        _uiState.value.isTraktAuthenticated
                    ) {
                        _uiState.value = _uiState.value.copy(
                            traktUsername = session?.getOrNull(),
                            traktUnavailable = session?.isFailure == true
                        )
                    }
                }
            }

            if (isMdbListConnected) {
                launch {
                    // A slow answer is not a failure; only a real error marks the connection unavailable.
                    val session = withTimeoutOrNull(5_000L) { mdbListRepository.checkSession() }
                    if (
                        profileManager.getProfileIdSync() == profileId &&
                        _uiState.value.isMdbListConnected
                    ) {
                        _uiState.value = _uiState.value.copy(
                            mdbListUsername = session?.getOrNull(),
                            mdbListUnavailable = session?.isFailure == true
                        )
                    }
                }
            }

            if (isSimklConnected) {
                launch {
                    val username = try {
                        withTimeoutOrNull(5_000L) { simklAuthManager.fetchUsername() }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (
                        profileManager.getProfileIdSync() == profileId &&
                        _uiState.value.isSimklConnected
                    ) {
                        _uiState.value = _uiState.value.copy(simklUsername = username)
                    }
                }
            }
        }
    }

    private fun refreshSyncSummary(profileId: String) {
        syncSummaryJob?.cancel()
        syncSummaryJob = viewModelScope.launch(Dispatchers.IO) {
            val summary = traktSyncService.getLastSyncSummary()
            var movies = summary?.moviesSynced ?: 0
            var episodes = summary?.episodesSynced ?: 0
            var lastSyncAt = summary?.lastSyncAt

            val isTrakt = _uiState.value.isTraktAuthenticated
            val isMdbList = _uiState.value.isMdbListConnected
            val isSimkl = _uiState.value.isSimklConnected

            // If summary has 0/null but a provider is connected, query provider caches directly
            if (movies == 0 && episodes == 0 && (isTrakt || isMdbList || isSimkl)) {
                if (isTrakt) {
                    val traktMovies = runCatching { traktRepository.getWatchedMovies() }.getOrDefault(emptySet())
                    val traktEpisodes = runCatching { traktRepository.getWatchedEpisodes() }.getOrDefault(emptySet())
                    movies += traktMovies.size
                    episodes += traktEpisodes.size
                }
                if (isMdbList) {
                    val mdbMovies = runCatching { mdbListRepository.getWatchedMovies() }.getOrDefault(emptySet())
                    val mdbEpisodes = runCatching { mdbListRepository.getWatchedEpisodes() }.getOrDefault(emptySet())
                    movies += mdbMovies.size
                    episodes += mdbEpisodes.size
                }
                if (isSimkl) {
                    val simklMovies = runCatching { simklSyncService.getWatchedMovies() }.getOrDefault(emptySet())
                    val simklEpisodes = runCatching { simklSyncService.getWatchedEpisodes() }.getOrDefault(emptySet())
                    movies += simklMovies.size
                    episodes += simklEpisodes.size
                }
                if (lastSyncAt == null && (movies > 0 || episodes > 0)) {
                    lastSyncAt = java.time.Instant.now().toString()
                    traktSyncService.saveLocalSyncSummary(lastSyncAt, movies, episodes)
                }
            }

            if (profileManager.getProfileIdSync() != profileId) return@launch
            withContext(Dispatchers.Main) {
                _uiState.value = _uiState.value.copy(
                    lastSyncTime = formatSyncTime(lastSyncAt),
                    syncedMovies = movies,
                    syncedEpisodes = episodes
                )
            }
        }
    }

    private fun observeProfileChanges() {
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(profileManager.activeProfileId, context.settingsDataStore.data) { profileId, prefs ->
                com.arflix.tv.util.readHiddenNavigationSections(prefs[com.arflix.tv.util.hiddenNavigationSectionsKey(profileId)])
            }.distinctUntilChanged().collect { hidden ->
                storedHiddenNavigationSections.value = hidden
                _uiState.update { it.copy(hiddenNavigationSections = hidden) }
            }
        }
        viewModelScope.launch {
            // Same repair as the kids flag below: loadSettings and other updates build a state copy
            // around a suspending call, and writing that back reset the toggles to "shown" (the
            // default) while the nav bar kept hiding News, Search or Library.
            _uiState.collect { state ->
                val stored = storedHiddenNavigationSections.value ?: return@collect
                if (state.hiddenNavigationSections != stored) _uiState.update { it.copy(hiddenNavigationSections = stored) }
            }
        }
        viewModelScope.launch {
            profileRepository.activeProfile.map { it?.isKidsProfile == true }.distinctUntilChanged().collect { isKids ->
                activeProfileIsKids.value = isKids
                _uiState.update { it.copy(isKidsProfile = isKids) }
            }
        }
        viewModelScope.launch {
            // A stale state copy written back must not take the kids flag with it.
            _uiState.collect { state ->
                val isKids = activeProfileIsKids.value
                if (state.isKidsProfile != isKids) _uiState.update { it.copy(isKidsProfile = isKids) }
            }
        }
        viewModelScope.launch {
            profileManager.activeProfileId.collect { profileId ->
                if (observedProfileId == profileId) return@collect
                observedProfileId = profileId
                dismissYouTubeApproval()
                dismissKidsListApproval()
                cancelMdbListAuth()
                hasObservedIptvConfig = false
                lastObservedIptvConfigSignature = null
                loadSettings()
            }
        }
    }

    fun refreshSubtitleOptions() {
        viewModelScope.launch {
            val options = loadSubtitleOptions(_uiState.value.defaultSubtitle)
            if (_uiState.value.subtitleOptions != options) {
                _uiState.value = _uiState.value.copy(subtitleOptions = options)
            }
        }
    }

    fun refreshAudioLanguageOptions() {
        viewModelScope.launch {
            val options = loadAudioLanguageOptions(_uiState.value.defaultAudioLanguage)
            if (_uiState.value.audioLanguageOptions != options) {
                _uiState.value = _uiState.value.copy(audioLanguageOptions = options)
            }
        }
    }

    private fun observeAddons() {
        viewModelScope.launch {
            streamRepository.personalAddons.collect { addons ->
                runCatching {
                    withContext(Dispatchers.Default) { catalogRepository.syncAddonCatalogs(addons) }
                }
                if (_uiState.value.addons != addons) {
                    _uiState.value = _uiState.value.copy(addons = addons)
                }
            }
        }
    }

    private fun observeTorrServer() {
        viewModelScope.launch {
            streamRepository.observeTorrServerBaseUrl().collect { url ->
                if (_uiState.value.torrServerBaseUrl != url) {
                    _uiState.value = _uiState.value.copy(torrServerBaseUrl = url)
                }
            }
        }
    }

    private fun observeHomeServer() {
        viewModelScope.launch {
            homeServerRepository.personalConnections.collect { connections ->
                _uiState.value = _uiState.value.copy(
                    homeServerConnection = connections.firstOrNull(),
                    homeServerConnections = connections
                )
            }
        }
    }

    private fun observeStreamIntegrations() {
        viewModelScope.launch {
            streamIntegrationRepository.observeConfigs().flowOn(Dispatchers.IO).collect { configs ->
                _uiState.value = _uiState.value.copy(streamIntegrations = configs)
            }
        }
        viewModelScope.launch {
            streamIntegrationRepository.observeProviderItems().collect { items ->
                _uiState.value = _uiState.value.copy(streamProviderItems = items)
            }
        }
        viewModelScope.launch {
            streamIntegrationRepository.observeSearchMode().collect { mode ->
                _uiState.value = _uiState.value.copy(streamSearchMode = mode)
            }
        }
        viewModelScope.launch {
            pluginManager.scrapers.collect { scrapers ->
                _uiState.value = _uiState.value.copy(pluginsCount = scrapers.count { it.enabled })
            }
        }
        viewModelScope.launch {
            telegramRepository.authState.collect { authState ->
                _uiState.value = _uiState.value.copy(
                    isTelegramConnected = authState is TelegramAuthState.Ready,
                    telegramUserName = (authState as? TelegramAuthState.Ready)?.firstName?.takeIf { it.isNotBlank() }
                )
            }
        }
    }

    private fun observeSyncState() {
        // Observe sync progress
        viewModelScope.launch {
            traktSyncService.syncProgress.collect { progress ->
                if (_uiState.value.syncProgress != progress) {
                    _uiState.value = _uiState.value.copy(syncProgress = progress)
                }
            }
        }

        // Observe sync status
        viewModelScope.launch {
            traktSyncService.isSyncing.collect { isSyncing ->
                val busy = isSyncing || manualTrackingSync
                if (_uiState.value.isSyncing != busy) {
                    _uiState.value = _uiState.value.copy(isSyncing = busy)
                }
            }
        }

    }

    private fun observeTraktConnection() {
        viewModelScope.launch {
            traktRepository.connection.collect { connection ->
                if (connection.profileId != profileManager.getProfileIdSync()) return@collect
                _uiState.value = _uiState.value.copy(
                    isTraktAuthenticated = connection.connected,
                    traktReconnectRequired = connection.reconnectRequired,
                    traktUsername = _uiState.value.traktUsername.takeIf { connection.connected },
                    traktUnavailable = _uiState.value.traktUnavailable && connection.connected
                )
            }
        }
    }

    private fun observeMdbListConnection() {
        viewModelScope.launch {
            mdbListRepository.connection.collect { connection ->
                if (connection.profileId != profileManager.getProfileIdSync()) return@collect
                _uiState.value = _uiState.value.copy(
                    mdbListReconnectRequired = connection.connected && connection.reconnectRequired,
                    mdbListUnavailable = _uiState.value.mdbListUnavailable && connection.connected
                )
            }
        }
    }

    private fun formatSyncTime(isoTime: String?): String? {
        if (isoTime == null) return null
        return try {
            val instant = java.time.Instant.parse(isoTime)
            val formatter = java.time.format.DateTimeFormatter
                .ofPattern("MMM dd, yyyy 'at' h:mm a")
                .withZone(java.time.ZoneId.systemDefault())
            formatter.format(instant)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e

            null
        }
    }

    fun resetIptvGroupOrder(playlistId: String) {
        viewModelScope.launch {
            iptvRepository.resetGroupOrder(playlistId)
        }
    }

    fun setIptvSelectedPlaylistId(playlistId: String?) {
        val selectedPlaylistId = playlistId?.trim().orEmpty()
        if (selectedPlaylistId.isBlank()) {
            _uiState.value = _uiState.value.copy(
                iptvSelectedPlaylistId = null,
                iptvAvailableGroups = emptyList(),
                iptvSelectedHasCatalogTabs = false,
                iptvCategoryTab = StalkerCategoryTab.LIVE,
                iptvStalkerVodCategories = emptyList(),
                iptvStalkerSeriesCategories = emptyList(),
                iptvStalkerCategoriesLoaded = false
            )
            return
        }

        // The page always opens on live TV, whatever the last portal was left
        // on: that is the list it has always shown, and the tab bar above it
        // says where the other two are.
        _uiState.value = _uiState.value.copy(
            iptvSelectedPlaylistId = selectedPlaylistId,
            iptvAvailableGroups = emptyList(),
            // Portals are known at once; an Xtream playlist (#1202) is
            // confirmed below, once its login has been read from the link.
            iptvSelectedHasCatalogTabs = _uiState.value.iptvStalkerPortals.any { it.id == selectedPlaylistId },
            iptvCategoryTab = StalkerCategoryTab.LIVE,
            iptvStalkerVodCategories = emptyList(),
            iptvStalkerSeriesCategories = emptyList(),
            iptvStalkerCategoriesLoaded = false
        )
        viewModelScope.launch {
            val hasTabs = runCatching { iptvRepository.hasCatalogCategoryTabs(selectedPlaylistId) }.getOrDefault(false)
            if (_uiState.value.iptvSelectedPlaylistId == selectedPlaylistId &&
                _uiState.value.iptvSelectedHasCatalogTabs != hasTabs) {
                _uiState.value = _uiState.value.copy(iptvSelectedHasCatalogTabs = hasTabs)
            }
        }
        viewModelScope.launch {
            val groups = loadIptvGroupsForPlaylist(selectedPlaylistId)
            if (_uiState.value.iptvSelectedPlaylistId == selectedPlaylistId) {
                _uiState.value = _uiState.value.copy(iptvAvailableGroups = groups)
            }
        }
    }

    /**
     * Switch the categories page between live TV, movies and series.
     *
     * Reuse stored names, or fetch a missing list without requiring live TV.
     */
    fun setIptvCategoryTab(tab: StalkerCategoryTab) {
        if (_uiState.value.iptvCategoryTab == tab) return
        _uiState.value = _uiState.value.copy(
            iptvCategoryTab = tab,
            isIptvStalkerCategoriesLoading = false,
            iptvStalkerCategoriesLoaded = false
        )
        val kind = tab.catalogKind() ?: return
        val portalId = _uiState.value.iptvSelectedPlaylistId.orEmpty()
        if (portalId.isBlank() || !_uiState.value.iptvSelectedHasCatalogTabs) return

        _uiState.value = _uiState.value.copy(isIptvStalkerCategoriesLoading = true)
        viewModelScope.launch {
            val snapshot = runCatching { iptvRepository.catalogCategories(portalId, kind) }
                .getOrNull()
            // A slow portal response must not replace the newly selected tab.
            if (_uiState.value.iptvSelectedPlaylistId != portalId ||
                _uiState.value.iptvCategoryTab != tab) return@launch
            val categories = snapshot?.categories.orEmpty()
            _uiState.value = when (kind) {
                StalkerCatalogKind.MOVIES ->
                    _uiState.value.copy(iptvStalkerVodCategories = categories)
                StalkerCatalogKind.SERIES ->
                    _uiState.value.copy(iptvStalkerSeriesCategories = categories)
            }.copy(
                isIptvStalkerCategoriesLoading = false,
                iptvStalkerCategoriesLoaded = snapshot?.loaded == true
            )
        }
    }

    private fun stalkerCategoriesFor(kind: StalkerCatalogKind): List<StalkerApi.StalkerCategory> =
        when (kind) {
            StalkerCatalogKind.MOVIES -> _uiState.value.iptvStalkerVodCategories
            StalkerCatalogKind.SERIES -> _uiState.value.iptvStalkerSeriesCategories
        }

    /** Show or hide one catalog category of the open Stalker portal. */
    fun toggleIptvHiddenStalkerCategory(kind: StalkerCatalogKind, portalId: String, categoryId: String) {
        viewModelScope.launch {
            iptvRepository.toggleHiddenStalkerCategory(kind, portalId, categoryId)
        }
    }

    /** The bulk "show all / hide all" of the movies and series tabs. */
    fun setAllIptvStalkerCategoriesVisible(
        kind: StalkerCatalogKind,
        portalId: String,
        visible: Boolean
    ) {
        viewModelScope.launch {
            val categories = stalkerCategoriesFor(kind)
            if (categories.isEmpty()) return@launch
            iptvRepository.setStalkerCategoriesHidden(
                kind = kind,
                portalId = portalId,
                categoryIds = categories.map { it.id },
                hidden = !visible
            )
        }
    }

    private suspend fun loadIptvGroupsForPlaylist(playlistId: String): List<String> {
        val stalkerPortalIds = _uiState.value.iptvStalkerPortals.map { it.id }.toSet()
        val isStalkerPortal = playlistId in stalkerPortalIds

        val pagedGroups = withContext(Dispatchers.IO) {
            iptvRepository.pagedPlaylistGroupCounts()
                .asSequence()
                .filter { (id, _, count) -> id == playlistId && count > 0 }
                .map { (_, group, _) -> group.trim().ifBlank { "Ungrouped" } }
                .distinct()
                .toList()
        }
        if (pagedGroups.isNotEmpty()) return pagedGroups

        val snapshot = iptvRepository.getMemoryCachedSnapshot()
            ?: iptvRepository.getCachedSnapshotOrNull()
        val prefix = if (isStalkerPortal) "stalker:$playlistId:" else "$playlistId:"
        return withContext(Dispatchers.Default) {
            snapshot?.channels
                ?.asSequence()
                ?.filter { it.id.startsWith(prefix) }
                ?.map { it.group.trim().ifBlank { "Ungrouped" } }
                ?.distinct()
                ?.toList()
                .orEmpty()
        }
    }

    fun toggleIptvHiddenGroup(playlistId: String, groupName: String) {
        viewModelScope.launch {
            iptvRepository.toggleHiddenGroup(playlistId, groupName)
        }
    }

    fun moveIptvGroupUp(playlistId: String, groupName: String) {
        viewModelScope.launch {
            iptvRepository.moveGroupUp(playlistId, groupName, _uiState.value.iptvAvailableGroups)
        }
    }

    fun moveIptvGroupDown(playlistId: String, groupName: String) {
        viewModelScope.launch {
            iptvRepository.moveGroupDown(playlistId, groupName, _uiState.value.iptvAvailableGroups)
        }
    }

    fun moveIptvGroupToTop(playlistId: String, groupName: String) {
        viewModelScope.launch {
            iptvRepository.moveGroupToTop(playlistId, groupName, _uiState.value.iptvAvailableGroups)
        }
    }

    /**
     * Bulk-show or bulk-hide all groups of a playlist at once. Drives the
     * "show all / hide all" button in the categories screen. The current
     * available groups are taken from the UI state so the operation only
     * touches groups that actually belong to the selected playlist.
     */
    fun setAllIptvGroupsVisible(playlistId: String, visible: Boolean) {
        viewModelScope.launch {
            val groups = _uiState.value.iptvAvailableGroups
            if (groups.isEmpty()) return@launch
            iptvRepository.setGroupsHidden(playlistId, groups, hidden = !visible)
        }
    }

    // ========== App Updates ==========

    private var lastManualSyncTimeMs = 0L
    private var manualTrackingSync = false

    fun forceTraktSync() {
        val now = System.currentTimeMillis()
        if (_uiState.value.isSyncing || now - lastManualSyncTimeMs < 10_000L) return
        lastManualSyncTimeMs = now
        viewModelScope.launch {
            val profileId = profileManager.getProfileIdSync()
            manualTrackingSync = true
            _uiState.value = _uiState.value.copy(isSyncing = true)
            try {
                val result = withContext(Dispatchers.IO) { traktManualSync.sync() }
                if (profileManager.getProfileIdSync() != profileId) return@launch
                _uiState.value = when (result) {
                    is SyncResult.Success -> _uiState.value.copy(
                        syncedMovies = result.moviesSynced,
                        syncedEpisodes = result.episodesSynced,
                        lastSyncTime = formatSyncTime(java.time.Instant.now().toString()),
                        toastMessage = SettingsMessage.Res(R.string.settings_sync_summary,
                            listOf(result.moviesSynced, result.episodesSynced)),
                        toastType = ToastType.SUCCESS
                    )
                    is SyncResult.Error -> _uiState.value.copy(
                        syncProgress = SyncProgress(status = SyncStatus.ERROR, message = result.message),
                        toastMessage = if (result.reconnectRequired) SettingsMessage.Res(R.string.trakt_reconnect_required)
                            else SettingsMessage.Res(R.string.sync_failed, listOf(result.message)),
                        toastType = ToastType.ERROR
                    )
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (profileManager.getProfileIdSync() == profileId) {
                    _uiState.value = _uiState.value.copy(
                        syncProgress = SyncProgress(status = SyncStatus.ERROR, message = error.message.orEmpty()),
                        toastMessage = SettingsMessage.Res(R.string.sync_failed, listOf(error.message.orEmpty())),
                        toastType = ToastType.ERROR
                    )
                }
            } finally {
                manualTrackingSync = false
                _uiState.value = _uiState.value.copy(isSyncing = traktSyncService.isSyncing.value)
            }
        }
    }

    fun syncAllTrackingProviders(silent: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!silent && now - lastManualSyncTimeMs < 10_000L) {
            return
        }
        if (!silent) {
            lastManualSyncTimeMs = now
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (_uiState.value.isSyncing) return@launch
            withContext(Dispatchers.Main) {
                manualTrackingSync = true
                _uiState.value = _uiState.value.copy(isSyncing = true)
            }
            try {
                var totalMovies = 0
                var totalEpisodes = 0
                var syncedAny = false
                val connectedProviders = mutableListOf<String>()
                val failures = mutableListOf<String>()

                if (_uiState.value.isTraktAuthenticated) {
                    connectedProviders += "Trakt"
                    when (val result = traktSyncService.performFullSync()) {
                        is SyncResult.Success -> {
                            totalMovies += result.moviesSynced
                            totalEpisodes += result.episodesSynced
                            syncedAny = true
                        }
                        is SyncResult.Error -> failures += "Trakt: ${result.message}"
                    }
                }
                if (_uiState.value.isMdbListConnected) {
                    connectedProviders += "MDBList"
                    mdbListRepository.getWatchedSnapshot()
                        .onSuccess { snapshot ->
                            totalMovies += snapshot.movies.size
                            totalEpisodes += snapshot.episodes.size
                            syncedAny = true
                        }
                        .onFailure { error ->
                            failures += "MDBList: ${error.message ?: "request failed"}"
                        }
                }
                if (_uiState.value.isSimklConnected) {
                    connectedProviders += "Simkl"
                    if (simklSyncService.syncIfNeeded(force = true)) {
                        val simklMovies = simklSyncService.getWatchedMovies()
                        val simklEpisodes = simklSyncService.getWatchedEpisodes()
                        totalMovies += simklMovies.size
                        totalEpisodes += simklEpisodes.size
                        syncedAny = true
                    } else {
                        failures += "Simkl: request failed"
                    }
                }

                val nowIso = java.time.Instant.now().toString()
                if (syncedAny) {
                    traktSyncService.saveLocalSyncSummary(nowIso, totalMovies, totalEpisodes)
                    withContext(Dispatchers.Main) {
                        _uiState.value = _uiState.value.copy(
                            syncedMovies = totalMovies,
                            syncedEpisodes = totalEpisodes,
                            lastSyncTime = formatSyncTime(nowIso),
                            toastMessage = if (!silent) {
                                if (failures.isEmpty()) {
                                    SettingsMessage.Res(
                                        R.string.settings_sync_summary,
                                        listOf(totalMovies, totalEpisodes)
                                    )
                                } else {
                                    SettingsMessage.Res(
                                        R.string.settings_sync_summary_with_failures,
                                        listOf(totalMovies, totalEpisodes, failures.joinToString("; "))
                                    )
                                }
                            } else {
                                _uiState.value.toastMessage
                            },
                            toastType = if (!silent) {
                                if (failures.isEmpty()) ToastType.SUCCESS else ToastType.ERROR
                            } else {
                                _uiState.value.toastType
                            }
                        )
                    }
                    traktRepository.invalidateWatchedCache()
                    traktRepository.initializeWatchedCache()
                } else if (!silent && connectedProviders.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        _uiState.value = _uiState.value.copy(
                            toastMessage = SettingsMessage.Res(R.string.settings_sync_no_provider),
                            toastType = ToastType.ERROR
                        )
                    }
                } else if (!silent) {
                    withContext(Dispatchers.Main) {
                        _uiState.value = _uiState.value.copy(
                            toastMessage = SettingsMessage.Res(
                                R.string.sync_failed,
                                listOf(failures.joinToString("; "))
                            ),
                            toastType = ToastType.ERROR
                        )
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!silent) {
                    withContext(Dispatchers.Main) {
                        _uiState.value = _uiState.value.copy(
                            toastMessage = SettingsMessage.Res(
                                R.string.sync_failed,
                                listOf(e.message.orEmpty())
                            ),
                            toastType = ToastType.ERROR
                        )
                    }
                }
            } finally {
                withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                    manualTrackingSync = false
                    _uiState.value = _uiState.value.copy(isSyncing = traktSyncService.isSyncing.value)
                }
            }
        }
    }

    fun performFullSync(silent: Boolean = false) {
        syncAllTrackingProviders(silent = silent)
    }

    fun setDefaultSubtitle(language: String) {
        viewModelScope.launch {
            // Save locally
            val changedAt = System.currentTimeMillis()
            context.settingsDataStore.edit { prefs ->
                prefs[defaultSubtitleKey()] = language
                prefs[subtitleSettingsUpdatedAtKey()] = changedAt.toString()
            }
            val options = loadSubtitleOptions(language)
            _uiState.value = _uiState.value.copy(
                defaultSubtitle = language,
                subtitleOptions = options
            )

            // Sync to cloud
            authRepository.saveDefaultSubtitleToProfile(language)
            syncLocalStateToCloud(silent = true, force = true)
        }
    }

    fun setDefaultAudioLanguage(language: String) {
        viewModelScope.launch {
            context.settingsDataStore.edit { prefs ->
                prefs[defaultAudioLanguageKey()] = language
            }
            _uiState.value = _uiState.value.copy(
                defaultAudioLanguage = language,
                audioLanguageOptions = loadAudioLanguageOptions(language)
            )
            syncLocalStateToCloud(silent = true)
        }
    }

    private suspend fun loadSubtitleOptions(current: String): List<String> {
        val prefs = context.settingsDataStore.data.first()
        val json = prefs[subtitleUsageKey()]
        val type = TypeToken.getParameterized(Map::class.java, String::class.java, Int::class.javaObjectType).type
        val usage: Map<String, Int> = if (!json.isNullOrBlank()) {
            gson.fromJson(json, type)
        } else {
            emptyMap()
        }

        val topUsed = usage.entries
            .sortedByDescending { it.value }
            .map { entry -> displayLanguage(entry.key) }
            .filter { it.isNotBlank() }
            .take(30)

        // Keep this list >= 25 items; this is the "always available" picker list.
        val defaults = listOf(
            "English",
            "Arabic",
            "Bengali",
            "Bulgarian",
            "Chinese",
            "Croatian",
            "Czech",
            "Danish",
            "Dutch",
            "Estonian",
            "Finnish",
            "French",
            "German",
            "Greek",
            "Gujarati",
            "Hebrew",
            "Hindi",
            "Hungarian",
            "Indonesian",
            "Italian",
            "Japanese",
            "Kannada",
            "Korean",
            "Lithuanian",
            "Malay",
            "Malayalam",
            "Marathi",
            "Norwegian",
            "Persian",
            "Polish",
            "Portuguese",
            "Portuguese (Brazil)",
            "Punjabi",
            "Romanian",
            "Russian",
            "Serbian",
            "Slovak",
            "Slovenian",
            "Spanish",
            "Swedish",
            "Tamil",
            "Telugu",
            "Thai",
            "Turkish",
            "Ukrainian",
            "Vietnamese"
        )
        val base = buildList {
            add("Off")
            add("Forced")
            if (current.isNotBlank() && current != "Off" && current != "Forced") add(current)
            addAll(topUsed)
            addAll(defaults)
        }

        return base.distinct().take(60)
    }

    private fun loadAudioLanguageOptions(current: String): List<String> {
        val defaults = listOf(
            "Auto (Original)",
            "None",
            "English",
            "Arabic",
            "Bengali",
            "Bulgarian",
            "Chinese",
            "Croatian",
            "Czech",
            "Danish",
            "Dutch",
            "Estonian",
            "Finnish",
            "French",
            "German",
            "Greek",
            "Gujarati",
            "Hebrew",
            "Hindi",
            "Hungarian",
            "Indonesian",
            "Italian",
            "Japanese",
            "Kannada",
            "Korean",
            "Lithuanian",
            "Malayalam",
            "Marathi",
            "Norwegian",
            "Persian",
            "Polish",
            "Portuguese",
            "Portuguese (Brazil)",
            "Punjabi",
            "Romanian",
            "Russian",
            "Serbian",
            "Slovak",
            "Slovenian",
            "Spanish",
            "Swedish",
            "Tamil",
            "Telugu",
            "Thai",
            "Turkish",
            "Ukrainian",
            "Vietnamese"
        )
        return buildList {
            if (current.isNotBlank()) add(current)
            addAll(defaults)
        }.distinct().take(60)
    }

    private fun displayLanguage(code: String): String {
        val normalized = code.trim()
        if (normalized.isBlank()) return ""
        val isCode = normalized.length <= 3 && normalized.all { it.isLetter() }
        if (!isCode) return normalized.replaceFirstChar { it.uppercase() }
        val locale = java.util.Locale(normalized)
        val name = locale.getDisplayLanguage(java.util.Locale.ENGLISH)
        return if (name.isNullOrBlank()) normalized else name
    }

    fun setAutoPlayNext(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(autoPlayNextKey(), enabled, { it.autoPlayNext }, { state, value -> state.copy(autoPlayNext = value) }) {
            syncLocalStateToCloud(silent = true)
            authRepository.saveAutoPlayNextToProfile(enabled)
        }
    }

    fun setAutoSourceFailover(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(autoSourceFailoverKey(), enabled, { it.autoSourceFailover },
            { state, value -> state.copy(autoSourceFailover = value) })
    }

    fun setExternalPlayer(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(externalPlayerKey(), enabled, { it.externalPlayer },
            { state, value -> state.copy(externalPlayer = value) })
    }

    /**
     * Saves the custom poster template; blank turns it off. Returns false (and saves nothing)
     * for a value that is not an http(s) URL with an id placeholder.
     */
    fun setCustomPosterTemplate(template: String): Boolean {
        if (!canManage("appearance")) return false
        val value = template.trim()
        if (value.isNotEmpty() && !com.arflix.tv.util.CustomPosterTemplate.isValid(value)) return false
        preferenceWriter.save(customPosterTemplateKey(), value, { it.customPosterTemplate },
            { state, saved -> state.copy(customPosterTemplate = saved) })
        return true
    }

    fun setSecondaryAudioLanguage(language: String) {
        if (!canManage("playback")) return
        val value = language.trim().ifBlank { "Off" }
        preferenceWriter.save(secondaryAudioLanguageKey(), value, { it.secondaryAudioLanguage },
            { state, saved -> state.copy(secondaryAudioLanguage = saved) })
    }

    fun setSeekThumbnailsEnabled(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(seekThumbnailsKey(), enabled, { it.seekThumbnailsEnabled },
            { state, value -> state.copy(seekThumbnailsEnabled = value) })
    }

    fun setAutoPlaySingleSource(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(autoPlaySingleSourceKey(), enabled, { it.autoPlaySingleSource }, { state, value -> state.copy(autoPlaySingleSource = value) })
    }

    fun setSecondarySubtitle(language: String) {
        viewModelScope.launch {
            context.settingsDataStore.edit { prefs ->
                prefs[secondarySubtitleKey()] = language
            }
            _uiState.value = _uiState.value.copy(secondarySubtitle = language)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setFilterSubtitlesByLanguage(enabled: Boolean) {
        preferenceWriter.save(filterSubtitlesByLanguageKey(), enabled, { it.filterSubtitlesByLanguage }, { state, value -> state.copy(filterSubtitlesByLanguage = value) })
    }

    fun setUseForcedSubtitles(enabled: Boolean) {
        preferenceWriter.save(useForcedSubtitlesKey(), enabled, { it.useForcedSubtitles }, { state, value -> state.copy(useForcedSubtitles = value) })
    }

    fun cycleAutoPlayMinQuality() {
        val current = normalizeAutoPlayMinQuality(_uiState.value.autoPlayMinQuality)
        val maximum = AutoplayLimits(_uiState.value.autoPlayMaxQuality).qualityScore
        val options = listOf("Any", "720p", "1080p", "4K").filter {
            com.arflix.tv.ui.screens.details.minQualityThreshold(it) <= maximum
        }
        setAutoPlayMinQuality(options[(options.indexOf(current) + 1) % options.size])
    }

    fun cycleAutoPlayMaxQuality() {
        val options = AutoplayLimits.qualityOptions
        setAutoPlayMaxQuality(options[(options.indexOf(_uiState.value.autoPlayMaxQuality) + 1) % options.size])
    }

    fun setAutoPlayMaxQuality(quality: String) {
        if (!canManage("playback")) return
        val next = AutoplayLimits.normalizeQuality(quality)
        val key = profileManager.profileStringKey("auto_play_max_quality")
        val minKey = autoPlayMinQualityKey()
        val profileId = profileManager.getProfileIdSync()
        viewModelScope.launch {
            val saved = context.settingsDataStore.edit { prefs ->
                prefs[key] = next
                val minimum = com.arflix.tv.ui.screens.details.minQualityThreshold(prefs[minKey] ?: "Any")
                if (minimum > AutoplayLimits(next).qualityScore) prefs[minKey] = next
            }
            if (profileId == profileManager.getProfileIdSync()) {
                _uiState.value = _uiState.value.copy(autoPlayMaxQuality = next, autoPlayMinQuality = saved[minKey] ?: "Any")
            }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun cycleAutoPlayMaxSize() {
        val options = AutoplayLimits.sizeOptionsGb
        setAutoPlayMaxSize(options[(options.indexOf(_uiState.value.autoPlayMaxSizeGb) + 1) % options.size])
    }

    fun setAutoPlayMaxSize(sizeGb: Int) {
        if (!canManage("playback")) return
        val next = AutoplayLimits.normalizeSizeGb(sizeGb)
        val key = profileManager.profileIntKey("auto_play_max_size_gb")
        val profileId = profileManager.getProfileIdSync()
        viewModelScope.launch {
            context.settingsDataStore.edit { it[key] = next }
            if (profileId == profileManager.getProfileIdSync()) {
                _uiState.value = _uiState.value.copy(autoPlayMaxSizeGb = next)
            }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setAutoPlayMinQuality(value: String) {
        if (!canManage("playback")) return
        val normalized = normalizeAutoPlayMinQuality(value)
        val minKey = autoPlayMinQualityKey()
        val maxKey = profileManager.profileStringKey("auto_play_max_quality")
        val profileId = profileManager.getProfileIdSync()
        viewModelScope.launch {
            val saved = context.settingsDataStore.edit { prefs ->
                prefs[minKey] = normalized
                val maximum = AutoplayLimits(prefs[maxKey] ?: "Unlimited")
                if (com.arflix.tv.ui.screens.details.minQualityThreshold(normalized) > maximum.qualityScore) {
                    prefs[minKey] = AutoplayLimits.normalizeQuality(prefs[maxKey])
                }
            }
            if (profileId == profileManager.getProfileIdSync()) {
                _uiState.value = _uiState.value.copy(autoPlayMinQuality = saved[minKey] ?: "Any")
            }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun toggleCardLayoutMode() {
        val next = if (_uiState.value.cardLayoutMode.equals("Poster", ignoreCase = true)) {
            CARD_LAYOUT_MODE_LANDSCAPE
        } else {
            "Poster"
        }
        setCardLayoutMode(next)
    }

    fun setCardLayoutMode(mode: String) {
        if (!canManage("appearance")) return
        val normalized = normalizeCardLayoutMode(mode)
        viewModelScope.launch {
            context.settingsDataStore.edit { prefs ->
                prefs[cardLayoutModeKey()] = normalized
            }
            _uiState.value = _uiState.value.copy(cardLayoutMode = normalized)
            syncLocalStateToCloud(silent = true)
        }
    }

    /** Set content/metadata language for TMDB (e.g. "en-US", "fr-FR", "nl-NL"). */
    fun setContentLanguage(lang: String) {
        viewModelScope.launch {
            context.settingsDataStore.edit { prefs ->
                prefs[contentLanguageKey()] = lang
                prefs[LAST_APP_LANGUAGE_KEY] = lang
            }
            // Mirror to SharedPreferences so attachBaseContext can read it synchronously on next launch
            context.getSharedPreferences("app_locale", android.content.Context.MODE_PRIVATE)
                .edit().putString("locale_tag", lang).apply()
            mediaRepository.contentLanguage = lang
            _uiState.value = _uiState.value.copy(contentLanguage = lang)
            syncLocalStateToCloud(silent = true)

            // Refresh the Launcher "Keep watching" with the new language
            launcherContinueWatchingRepository.refreshForCurrentProfile()
        }
    }

    /** Set UI mode override: "auto", "tv", "tablet", "phone". Requires app restart. */
    fun setDeviceModeOverride(mode: String) {
        viewModelScope.launch {
            context.settingsDataStore.edit { prefs ->
                prefs[com.arflix.tv.util.DEVICE_MODE_OVERRIDE_KEY] = mode
            }
            // Mirror to SharedPreferences so the next cold start's
            // pre-onCreate detectDeviceType() read picks it up synchronously.
            com.arflix.tv.util.setDeviceModeOverrideCache(
                context,
                if (mode == "auto") null else mode,
            )
            _uiState.value = _uiState.value.copy(deviceModeOverride = mode)
        }
    }

    fun setSkipProfileSelection(skip: Boolean) {
        preferenceWriter.save(com.arflix.tv.util.SKIP_PROFILE_SELECTION_KEY, skip, { it.skipProfileSelection }, { state, value -> state.copy(skipProfileSelection = value) })
    }

    fun setOledBlackBackground(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(com.arflix.tv.util.OLED_BLACK_BACKGROUND_KEY, enabled, { it.oledBlackBackground }, { state, value -> state.copy(oledBlackBackground = value) })
    }

    fun cycleFrameRateMatchingMode() {
        val current = normalizeFrameRateMode(_uiState.value.frameRateMatchingMode)
        val next = when (current) {
            "Off" -> "Seamless only"
            "Seamless only" -> "Always"
            else -> "Off"
        }
        setFrameRateMatchingMode(next)
    }

    fun setFrameRateMatchingMode(mode: String) {
        if (!canManage("playback")) return
        val normalized = normalizeFrameRateMode(mode)
        preferenceWriter.save(frameRateMatchingModeKey(), normalized, { it.frameRateMatchingMode }, { state, value -> state.copy(frameRateMatchingMode = value) })
    }

    private fun normalizeFrameRateMode(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "off" -> "Off"
            "seamless", "seamless only", "only if seamless", "only_if_seamless" -> "Seamless only"
            "always" -> "Always"
            else -> "Off"
        }
    }

    private fun normalizeAutoPlayMinQuality(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "any" -> "Any"
            "720p", "hd" -> "720p"
            "1080p", "fullhd", "fhd" -> "1080p"
            "4k", "2160p", "uhd" -> "4K"
            else -> "Any"
        }
    }

    fun setSpoilerBlurEnabled(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(spoilerBlurKey(), enabled, { it.spoilerBlurEnabled }, { state, value -> state.copy(spoilerBlurEnabled = value) })
    }

    fun setTrailerAutoPlay(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(trailerAutoPlayKey(), enabled, { it.trailerAutoPlay }, { state, value -> state.copy(trailerAutoPlay = value) })
    }

    fun setTrailerSoundEnabled(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(trailerSoundEnabledKey(), enabled, { it.trailerSoundEnabled }, { state, value -> state.copy(trailerSoundEnabled = value) })
    }

    fun setShowAddonStreamDetails(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(addonStreamDetailsKey(), enabled, { it.showAddonStreamDetails }, { state, value -> state.copy(showAddonStreamDetails = value) })
    }

    fun setNavigationSectionVisible(section: String, visible: Boolean) {
        if (section !in com.arflix.tv.util.OPTIONAL_NAVIGATION_SECTIONS || !canManage("appearance")) return
        val hidden = _uiState.value.hiddenNavigationSections.toMutableSet().apply {
            if (visible) remove(section) else add(section)
        }
        storedHiddenNavigationSections.value = com.arflix.tv.util.normalizeHiddenNavigationSections(hidden)
        preferenceWriter.save(
            com.arflix.tv.util.hiddenNavigationSectionsKey(profileManager.getProfileIdSync()),
            com.arflix.tv.util.encodeHiddenNavigationSections(hidden),
            { com.arflix.tv.util.encodeHiddenNavigationSections(it.hiddenNavigationSections) },
            { state, value -> state.copy(hiddenNavigationSections = com.arflix.tv.util.readHiddenNavigationSections(value)) }
        )
    }

    fun setTrailerInCards(enabled: Boolean) {
        if (!canManage("playback")) return
        preferenceWriter.save(trailerInCardsKey(), enabled, { it.trailerInCards }, { state, value -> state.copy(trailerInCards = value) })
    }

    fun setNetflixHomeStyle(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(netflixHomeStyleKey(), enabled, { it.netflixHomeStyle }, { state, value -> state.copy(netflixHomeStyle = value) })
    }

    /** Home style on TV: the classic hero Home, the card Home with its banner, or the card Home over a full-screen hero. */
    fun cycleHomeStyle() {
        val state = _uiState.value
        setHomeStyle(com.arflix.tv.ui.screens.home.TvHomeStyle.of(state.netflixHomeStyle, state.netflixHomeBackdrop).next())
    }

    fun setHomeStyle(style: com.arflix.tv.ui.screens.home.TvHomeStyle) {
        if (!canManage("appearance")) return
        when (style) {
            com.arflix.tv.ui.screens.home.TvHomeStyle.CLASSIC -> setNetflixHomeStyle(false)
            com.arflix.tv.ui.screens.home.TvHomeStyle.CARDS -> {
                setNetflixHomeBackdrop(false)
                setNetflixHomeStyle(true)
            }
            com.arflix.tv.ui.screens.home.TvHomeStyle.CARDS_HERO -> {
                setNetflixHomeBackdrop(true)
                setNetflixHomeStyle(true)
            }
        }
    }

    private fun setNetflixHomeBackdrop(enabled: Boolean) {
        preferenceWriter.save(netflixHomeBackdropKey(), enabled, { it.netflixHomeBackdrop }, { state, value -> state.copy(netflixHomeBackdrop = value) })
    }

    /** Which kinds of slides the Home banner shows, and in which order. */
    fun updateHomeBillboard(transform: (com.arflix.tv.ui.screens.home.HomeBillboardConfig) -> com.arflix.tv.ui.screens.home.HomeBillboardConfig) {
        if (!canManage("appearance")) return
        preferenceWriter.save(
            homeBillboardKey(), transform(_uiState.value.homeBillboard).encode(), { it.homeBillboard.encode() },
            { state, value -> state.copy(homeBillboard = com.arflix.tv.ui.screens.home.HomeBillboardConfig.decode(value)) }
        )
    }

    fun setWatchlistOnHome(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(watchlistOnHomeKey(), enabled, { it.watchlistOnHome }, { state, value -> state.copy(watchlistOnHome = value) })
    }

    fun setComingUpOnHome(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(comingUpOnHomeKey(), enabled, { it.comingUpOnHome }, { state, value -> state.copy(comingUpOnHome = value) })
    }

    fun cycleGuideRowCount() {
        val next = when (val n = _uiState.value.guideRowCount) {
            in 6..9 -> n + 1
            10 -> 0
            else -> 6
        }
        setGuideRowCount(next)
    }

    fun setGuideRowCount(rows: Int) {
        if (!canManage("appearance")) return
        preferenceWriter.save(guideRowCountKey(), rows.toString(), { it.guideRowCount.toString() }, { state, value -> state.copy(guideRowCount = value.toInt()) })
    }

    fun cycleTrailerDelay() {
        val next = when (_uiState.value.trailerDelaySeconds) {
            0 -> 1
            1 -> 2
            2 -> 3
            3 -> 5
            else -> 0
        }
        setTrailerDelay(next)
    }

    fun setTrailerDelay(seconds: Int) {
        if (!canManage("playback")) return
        preferenceWriter.save(trailerDelayKey(), seconds.toString(), { it.trailerDelaySeconds.toString() }, { state, value -> state.copy(trailerDelaySeconds = value.toInt()) })
    }

    fun setShowBudget(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(showBudgetKey(), enabled, { it.showBudget }, { state, value -> state.copy(showBudget = value) })
    }

    fun setIptvFavoritesOnHome(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(iptvFavoritesOnHomeKey(), enabled, { it.iptvFavoritesOnHome }, { state, value -> state.copy(iptvFavoritesOnHome = value) })
        // Turning favorites on also brings the "Favorite TV" row back if it was removed
        // in Catalogs; that removal otherwise keeps it off Home whatever this switch says.
        if (enabled) {
            viewModelScope.launch {
                runCatching {
                    catalogRepository.restorePreinstalledCatalog(
                        com.arflix.tv.ui.screens.home.HomeViewModel.FAVORITE_TV_CATEGORY_ID
                    )
                }
            }
        }
    }

    fun setShowEpisodeRatings(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(showEpisodeRatingsKey(), enabled, { it.showEpisodeRatings }, { state, value -> state.copy(showEpisodeRatings = value) })
    }

    fun setAnimeStructuringStyle(style: AnimeStructuringStyle) {
        if (!canManage("metadata")) return
        viewModelScope.launch {
            context.settingsDataStore.edit { it[animeStructuringStyleKey()] = style.id }
            _uiState.value = _uiState.value.copy(animeStructuringStyle = style)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun cycleAnimeStructuringStyle() {
        val current = _uiState.value.animeStructuringStyle
        val next = if (current == AnimeStructuringStyle.BROADCAST) AnimeStructuringStyle.STANDARD else AnimeStructuringStyle.BROADCAST
        setAnimeStructuringStyle(next)
    }

    fun setSmoothScrolling(enabled: Boolean) {
        if (!canManage("appearance")) return
        preferenceWriter.save(smoothScrollingKey(), enabled, { it.smoothScrolling }, { state, value -> state.copy(smoothScrolling = value) })
    }

    fun setVodSearchEnabled(enabled: Boolean) {
        preferenceWriter.save(IPTV_VOD_SEARCH_ENABLED_KEY, enabled, { it.vodSearchEnabled }, { state, value -> state.copy(vodSearchEnabled = value) }, sync = false)
    }

    fun setEpgVodActionsEnabled(enabled: Boolean) {
        preferenceWriter.save(IPTV_EPG_VOD_ACTIONS_ENABLED_KEY, enabled, { it.epgVodActionsEnabled }, { state, value -> state.copy(epgVodActionsEnabled = value) }, sync = false)
    }

    fun setFallbackChannelLogosEnabled(enabled: Boolean) {
        preferenceWriter.save(IPTV_FALLBACK_LOGOS_ENABLED_KEY, enabled, { it.fallbackChannelLogosEnabled }, { state, value -> state.copy(fallbackChannelLogosEnabled = value) }, sync = false)
    }

    fun setShowLoadingStats(enabled: Boolean) {
        preferenceWriter.save(showLoadingStatsKey(), enabled, { it.showLoadingStats }, { state, value -> state.copy(showLoadingStats = value) })
    }

    fun cycleClockFormat() {
        val next = if (_uiState.value.clockFormat == "24h") "12h" else "24h"
        setClockFormat(next)
    }

    fun setClockFormat(format: String) {
        if (!canManage("appearance")) return
        preferenceWriter.save(clockFormatKey(), format, { it.clockFormat }, { state, value -> state.copy(clockFormat = value) })
    }

    /**
     * Cycle the accent color through the rainbow palette.
     * Order: White → Red → Coral → Orange → Amber → Yellow → Green → Teal → Cyan → Blue → Indigo → Violet → Pink → White
     */
    fun cycleAccentColor() {
        setAccentColor(ACCENT_COLORS[(ACCENT_COLORS.indexOf(_uiState.value.accentColor) + 1) % ACCENT_COLORS.size])
    }

    fun setAccentColor(color: String) {
        if (!canManage("appearance")) return
        viewModelScope.launch {
            context.settingsDataStore.edit { it[com.arflix.tv.util.ACCENT_COLOR_KEY] = color }
            _uiState.value = _uiState.value.copy(accentColor = color)
            syncLocalStateToCloud(silent = true)
        }
    }

    /**
     * Cycle the volume boost through discrete dB steps: 0 -> 3 -> 6 -> 9 -> 12 -> 15 -> 0.
     * 0 dB = LoudnessEnhancer disabled (no overhead, no clipping). Above +12 dB is
     * cropped to +15 dB since higher values tend to introduce audible distortion on
     * streaming content with already-compressed audio. Issue #88.
     */
    fun cycleVolumeBoost() {
        val current = _uiState.value.volumeBoostDb
        val next = when {
            current < 3 -> 3
            current < 6 -> 6
            current < 9 -> 9
            current < 12 -> 12
            current < 15 -> 15
            else -> 0
        }
        setVolumeBoost(next)
    }

    fun setVolumeBoost(decibels: Int) {
        preferenceWriter.save(volumeBoostDbKey(), decibels.toString(), { it.volumeBoostDb.toString() }, { state, value -> state.copy(volumeBoostDb = value.toInt()) })
    }

    fun cycleSubtitleSize() {
        val next = when (_uiState.value.subtitleSize) { "Small" -> "Medium"; "Medium" -> "Large"; "Large" -> "Extra Large"; else -> "Small" }
        setSubtitleSize(next)
    }

    fun setSubtitleSize(size: String) {
        preferenceWriter.save(subtitleSizeKey(), size, { it.subtitleSize }, { state, value -> state.copy(subtitleSize = value) })
    }

    fun cycleSubtitleColor() {
        val next = when (_uiState.value.subtitleColor) { "White" -> "Yellow"; "Yellow" -> "Green"; "Green" -> "Cyan"; else -> "White" }
        setSubtitleColor(next)
    }

    fun setSubtitleColor(color: String) {
        preferenceWriter.save(subtitleColorKey(), color, { it.subtitleColor }, { state, value -> state.copy(subtitleColor = value) })
    }

    fun cycleSubtitleOffset() {
        val next = when (_uiState.value.subtitleOffset) { "Bottom" -> "Low"; "Low" -> "Medium"; "Medium" -> "High"; else -> "Bottom" }
        setSubtitleOffset(next)
    }

    fun setSubtitleOffset(offset: String) {
        preferenceWriter.save(subtitleOffsetKey(), offset, { it.subtitleOffset }, { state, value -> state.copy(subtitleOffset = value) })
    }

    fun cycleSubtitleStyle() {
        val next = com.arflix.tv.ui.screens.player.SubtitleEdgeStyle.nextStyle(_uiState.value.subtitleStyle)
        setSubtitleStyle(next)
    }

    fun setSubtitleStyle(style: String) {
        preferenceWriter.save(subtitleStyleKey(), style, { it.subtitleStyle }, { state, value -> state.copy(subtitleStyle = value) })
    }

    fun cycleSubtitleOutlineColor() {
        val next = com.arflix.tv.ui.screens.player.SubtitleEdgeStyle.nextOutlineColor(_uiState.value.subtitleOutlineColor)
        setSubtitleOutlineColor(next)
    }

    fun setSubtitleOutlineColor(color: String) {
        preferenceWriter.save(subtitleOutlineColorKey(), color, { it.subtitleOutlineColor }, { state, value -> state.copy(subtitleOutlineColor = value) })
    }

    fun cycleSubtitleFont() {
        val next = SubtitleFontOption.nextPreference(_uiState.value.subtitleFont)
        setSubtitleFont(next)
    }

    fun setSubtitleFont(font: String) {
        preferenceWriter.save(subtitleFontKey(), font, { it.subtitleFont }, { state, value -> state.copy(subtitleFont = value) })
    }

    fun toggleSubtitleStylized() = setSubtitleStylized(!_uiState.value.subtitleStylized)

    fun setSubtitleStylized(enabled: Boolean) {
        preferenceWriter.save(subtitleStylizedKey(), enabled, { it.subtitleStylized }, { state, value -> state.copy(subtitleStylized = value) })
    }

    // -- AI Subtitles ---------------------------------------------------------

    fun setSubtitleAiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[subtitleAiEnabledKey] = enabled }
            _uiState.value = _uiState.value.copy(subtitleAiEnabled = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setSubtitleAiAutoSelect(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[subtitleAiAutoSelectKey] = enabled }
            _uiState.value = _uiState.value.copy(subtitleAiAutoSelect = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setSubtitleAiFindBestMatch(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[subtitleAiFindBestMatchKey] = enabled }
            _uiState.value = _uiState.value.copy(subtitleAiFindBestMatch = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setSubtitleHearingSync(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[subtitleHearingSyncKey] = enabled }
            _uiState.value = _uiState.value.copy(subtitleHearingSync = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setSubtitlePreloadEnabled(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[subtitlePreloadEnabledKey] = enabled }
            _uiState.value = _uiState.value.copy(subtitlePreloadEnabled = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setDolbyVisionCompatEnabled(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[dolbyVisionCompatKey] = enabled }
            _uiState.value = _uiState.value.copy(dolbyVisionCompatEnabled = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setSubtitleRemoveHearingImpaired(enabled: Boolean) {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[subtitleRemoveHearingImpairedKey] = enabled }
            _uiState.value = _uiState.value.copy(subtitleRemoveHearingImpaired = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun saveSubtitleAiApiKey(key: String) {
        viewModelScope.launch {
            // A key's fixed prefix names its provider: follow it, whether the key was typed on the
            // TV or sent from the phone, so it never sits under the wrong model.
            val keyModel = com.arflix.tv.ui.screens.player.subtitles.subtitleAiModelForKey(key)
                ?.takeIf { it != _uiState.value.subtitleAiModel }
            val leavingGemini = keyModel != null &&
                _uiState.value.subtitleAiModel == com.arflix.tv.ui.screens.player.subtitles.SubtitleAiModel.GEMINI_FLASH_25
            context.settingsDataStore.edit {
                it[subtitleAiApiKeyKey] = key.trim()
                if (keyModel != null) it[subtitleAiModelKey] = keyModel.name
            }
            _uiState.value = _uiState.value.copy(
                subtitleAiApiKey = key.trim(),
                subtitleAiModel = keyModel ?: _uiState.value.subtitleAiModel
            )
            if (leavingGemini) {
                // One key slot: live TV AI subtitles and the hearing reference need a Gemini key.
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.ai_model_switched_from_gemini),
                    toastType = ToastType.INFO
                )
            }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setSubtitleAiModel(model: SubtitleAiModel) {
        viewModelScope.launch {
            context.settingsDataStore.edit {
                it[subtitleAiModelKey] = model.name
                it[SUBTITLE_AI_PREMIUM_KEY] = false
            }
            _uiState.value = _uiState.value.copy(subtitleAiModel = model)
            syncLocalStateToCloud(silent = true)
        }
    }

    /** Translate with the allowance included in ARVIO Premium; the model and key stay as fallback. */
    fun setSubtitleAiPremium() {
        viewModelScope.launch {
            context.settingsDataStore.edit { it[SUBTITLE_AI_PREMIUM_KEY] = true }
            // A custom service goes before everything else, so choosing Premium turns it off.
            withContext(Dispatchers.IO) { CustomAiConfigStore.from(context).activate(null) }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun startAiKeyServer() {
        viewModelScope.launch {
            stopAiKeyServerInternal()
            val server = AiKeyConfigServer.startOnAvailablePort(
                onKeyReceived = { key ->
                    viewModelScope.launch {
                        // Also switches the model to the key's provider (see saveSubtitleAiApiKey).
                        saveSubtitleAiApiKey(key)
                        _uiState.value = _uiState.value.copy(
                            aiKeyServerState = _uiState.value.aiKeyServerState.copy(keyReceived = true)
                        )
                        kotlinx.coroutines.delay(2500)
                        stopAiKeyServerInternal()
                        _uiState.value = _uiState.value.copy(aiKeyServerState = AiKeyServerState())
                    }
                }
            ) ?: return@launch
            aiKeyServer = server
            val ip = DeviceIpAddress.get(context) ?: "device-ip"
            // Include the one-time pairing token as query param so the QR (scanned
            // by a phone) encodes the token and the server can validate it.
            val url = "http://$ip:${server.listeningPort}?t=${server.currentPairingToken}"
            val qr = runCatching { QrCodeGenerator.generate(url, 512) }.getOrNull()
            _uiState.value = _uiState.value.copy(
                aiKeyServerState = AiKeyServerState(isActive = true, serverUrl = url, qrBitmap = qr)
            )
        }
    }

    fun stopAiKeyServer() {
        stopAiKeyServerInternal()
        _uiState.value = _uiState.value.copy(aiKeyServerState = AiKeyServerState())
    }

    private fun stopAiKeyServerInternal() {
        aiKeyServer?.stop()
        aiKeyServer = null
    }

    private fun normalizeDnsProviderValue(raw: String?): String {
        return when (raw?.trim()?.lowercase()) {
            "system", "system dns", "system_dns" -> "system"
            "cloudflare", "cloudflare dns", "cloudflare_dns" -> "cloudflare"
            "google" -> "google"
            "adguard", "ad guard" -> "adguard"
            else -> "system"
        }
    }

    private fun dnsProviderLabel(value: String): String {
        return when (normalizeDnsProviderValue(value)) {
            "system" -> "System DNS"
            "google" -> "Google"
            "adguard" -> "AdGuard"
            else -> "Cloudflare"
        }
    }

    private fun dnsProviderValueFromLabel(label: String): String {
        return when (label.trim().lowercase()) {
            "system dns" -> "system"
            "google" -> "google"
            "adguard" -> "adguard"
            else -> "cloudflare"
        }
    }

    fun setDnsProvider(label: String) {
        val value = dnsProviderValueFromLabel(label)
        viewModelScope.launch {
            val currentValue = dnsProviderValueFromLabel(_uiState.value.dnsProvider)
            if (value == currentValue) {
                return@launch
            }

            withContext(Dispatchers.IO) {
                OkHttpProvider.setDnsProvider(OkHttpProvider.parseDnsProvider(value))
                // Warm up the new DNS provider's lazy init off the main thread
                // so the first image request doesn't block
                runCatching { OkHttpProvider.dns.lookup("image.tmdb.org") }
            }
            context.settingsDataStore.edit { prefs ->
                prefs[dnsProviderKey] = value
            }
            _uiState.value = _uiState.value.copy(
                dnsProvider = dnsProviderLabel(value)
            )
            syncLocalStateToCloud(silent = true)

            // Replace Coil image loader with one using the new DNS
            val imageLoader = withContext(Dispatchers.IO) {
                OkHttpProvider.createCoilImageLoader(context)
            }
            Coil.setImageLoader(imageLoader)
        }
    }

    fun setCustomUserAgent(value: String) {
        val trimmed = value.trim()
        viewModelScope.launch {
            context.settingsDataStore.edit { prefs ->
                if (trimmed.isBlank()) {
                    prefs.remove(customUserAgentKey)
                } else {
                    prefs[customUserAgentKey] = trimmed
                }
            }
            OkHttpProvider.setCustomUserAgent(trimmed)
            _uiState.value = _uiState.value.copy(
                customUserAgent = trimmed
            )
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setIncludeSpecials(enabled: Boolean) {
        if (!canManage("playback")) return
        viewModelScope.launch {
            context.settingsDataStore.edit { prefs ->
                prefs[includeSpecialsKey()] = enabled
            }
            _uiState.value = _uiState.value.copy(includeSpecials = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun addQualityFilter(deviceName: String, regexPattern: String): Boolean {
        val trimmedRegex = regexPattern.trim()
        if (trimmedRegex.isBlank()) return false
        try {
            Regex(trimmedRegex)
        } catch (_: java.util.regex.PatternSyntaxException) {
            return false
        } catch (_: IllegalArgumentException) {
            return false
        }

        viewModelScope.launch {
            val next = _uiState.value.qualityFilters + QualityFilterConfig(
                id = java.util.UUID.randomUUID().toString(),
                deviceName = deviceName.trim(),
                regexPattern = trimmedRegex,
                enabled = true
            )
            saveQualityFilters(next)
        }
        return true
    }

    fun updateQualityFilter(filterId: String, deviceName: String, regexPattern: String): Boolean {
        val trimmedRegex = regexPattern.trim()
        if (trimmedRegex.isBlank()) return false
        try {
            Regex(trimmedRegex)
        } catch (_: java.util.regex.PatternSyntaxException) {
            return false
        } catch (_: IllegalArgumentException) {
            return false
        }

        viewModelScope.launch {
            val next = _uiState.value.qualityFilters.map { filter ->
                if (filter.id == filterId) {
                    filter.copy(
                        deviceName = deviceName.trim(),
                        regexPattern = trimmedRegex
                    )
                } else {
                    filter
                }
            }
            saveQualityFilters(next)
        }
        return true
    }

    fun cycleQualityFilterPreset() {
        viewModelScope.launch {
            val currentPreset = detectQualityFilterPreset(_uiState.value.qualityFilters)

            // Prevent losing custom filters by cycling into a preset
            if (currentPreset == QualityFilterPreset.CUSTOM) {
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_quality_filters_custom),
                    toastType = ToastType.INFO
                )
                return@launch
            }

            val nextPreset = when (currentPreset) {
                QualityFilterPreset.OFF -> QualityFilterPreset.HD_1080_PLUS
                QualityFilterPreset.HD_1080_PLUS -> QualityFilterPreset.HD_1080_ONLY
                QualityFilterPreset.HD_1080_ONLY -> QualityFilterPreset.HD_720_PLUS
                QualityFilterPreset.HD_720_PLUS -> QualityFilterPreset.OFF
                QualityFilterPreset.CUSTOM -> return@launch // Already handled above
            }
            saveQualityFilters(nextPreset.toFilters())
        }
    }

    /** Picks a ready-made filter by its label. Filters the member wrote themselves are never replaced. */
    fun setQualityFilterPreset(label: String) {
        val preset = QualityFilterPreset.entries.firstOrNull { it.label == label && it != QualityFilterPreset.CUSTOM } ?: return
        if (detectQualityFilterPreset(_uiState.value.qualityFilters) == QualityFilterPreset.CUSTOM) return
        viewModelScope.launch { saveQualityFilters(preset.toFilters()) }
    }

    fun toggleQualityFilter(filterId: String) {
        viewModelScope.launch {
            val next = _uiState.value.qualityFilters.map { filter ->
                if (filter.id == filterId) filter.copy(enabled = !filter.enabled) else filter
            }
            saveQualityFilters(next)
        }
    }

    fun deleteQualityFilter(filterId: String) {
        viewModelScope.launch {
            val next = _uiState.value.qualityFilters.filterNot { it.id == filterId }
            saveQualityFilters(next)
        }
    }

    private suspend fun saveQualityFilters(filters: List<QualityFilterConfig>) {
        context.settingsDataStore.edit { prefs ->
            prefs[qualityFiltersKey] = gson.toJson(filters)
        }
        // Device-scoped capability filter: intentionally local and not cloud-synced.
        _uiState.value = _uiState.value.copy(
            qualityFilters = filters,
            qualityFilterPresetLabel = detectQualityFilterPreset(filters).label
        )
        // Update in-memory cache in StreamRepository to avoid DataStore reads in hot path
        streamRepository.updateQualityFiltersCache(filters)
    }

    private fun detectQualityFilterPreset(filters: List<QualityFilterConfig>): QualityFilterPreset {
        val enabled = filters.filter { it.enabled && it.regexPattern.isNotBlank() }
        if (enabled.isEmpty()) return QualityFilterPreset.OFF
        if (enabled.size != 1) return QualityFilterPreset.CUSTOM

        val single = enabled.first()
        return QualityFilterPreset.entries.firstOrNull { preset ->
            preset != QualityFilterPreset.OFF &&
                preset != QualityFilterPreset.CUSTOM &&
                preset.filterId == single.id &&
                preset.regexPattern == single.regexPattern
        } ?: QualityFilterPreset.CUSTOM
    }

    // ========== Addon Management ==========

    fun moveStreamIntegrationUp(type: StreamIntegrationType) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamIntegrationRepository.moveIntegrationUp(type)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun moveStreamIntegrationDown(type: StreamIntegrationType) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamIntegrationRepository.moveIntegrationDown(type)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun toggleStreamIntegration(type: StreamIntegrationType) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamIntegrationRepository.toggleIntegration(type)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun moveStreamProviderUp(id: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamIntegrationRepository.moveProviderItemUp(id)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun moveStreamProviderDown(id: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamIntegrationRepository.moveProviderItemDown(id)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun moveStreamProviderBy(id: String, steps: Int) {
        viewModelScope.launch {
            if (streamIntegrationRepository.moveProviderItemBy(id, steps)) {
                syncLocalStateToCloud(silent = true)
            }
        }
    }

    fun toggleStreamProvider(id: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamIntegrationRepository.toggleProviderItem(id)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setStreamSearchMode(mode: StreamSearchMode) {
        if (!canManage("playback")) return
        viewModelScope.launch {
            streamIntegrationRepository.setSearchMode(mode)
            syncLocalStateToCloud(silent = true)
        }
    }

    @Deprecated("Addon ordering is now managed via StreamIntegrationsScreen.")
    fun moveAddonUp(addonId: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamRepository.moveAddonUp(addonId)
        }
    }

    @Deprecated("Addon ordering is now managed via StreamIntegrationsScreen.")
    fun moveAddonDown(addonId: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamRepository.moveAddonDown(addonId)
        }
    }

    fun toggleAddon(addonId: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            val addon = streamRepository.installedAddons.first().firstOrNull { it.id == addonId }
            if (addon != null && addon.needsConfiguration && !addon.isEnabled) {
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_addon_setup_first, listOf(addon.name)),
                    toastType = ToastType.INFO
                )
                return@launch
            }
            streamRepository.toggleAddon(addonId)
            val addonsAfterToggle = streamRepository.installedAddons.first()
            runCatching {
                catalogRepository.syncAddonCatalogs(addonsAfterToggle)
            }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun addCustomAddon(url: String) {
        if (!canManage("connections")) return
        requestAddonInstall(url, fromLink = false)
    }

    private var addonInstallJob: Job? = null

    /**
     * Fetch the addon behind [url] and install it. A link opened from a website always asks
     * first; so does any install that would add a second setup of an addon already installed.
     */
    fun requestAddonInstall(url: String, fromLink: Boolean) {
        if (!canManage("connections")) return
        addonInstallJob?.cancel()
        addonInstallJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isAddonInstallLoading = fromLink,
                pendingAddonInstall = null
            )
            val result = streamRepository.prepareCustomAddon(url)
            _uiState.value = _uiState.value.copy(isAddonInstallLoading = false)
            result.onSuccess { addon ->
                val manifestId = addon.manifest?.id
                val existing = if (manifestId == null) {
                    emptyList()
                } else {
                    streamRepository.installedAddons.first()
                        .filter { it.manifest?.id == manifestId && it.id != addon.id }
                }
                if (fromLink || existing.isNotEmpty()) {
                    _uiState.value = _uiState.value.copy(
                        pendingAddonInstall = PendingAddonInstall(addon, existing, fromLink)
                    )
                } else {
                    installAddon(addon, replaceAddonIds = emptySet())
                }
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.message.orMessage(
                        SettingsMessage.Res(R.string.addon_failed_add)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    /** Install the pending addon; [replaceExisting] removes the older setups of it. */
    fun confirmAddonInstall(replaceExisting: Boolean) {
        if (!canManage("connections")) return
        val pending = _uiState.value.pendingAddonInstall ?: return
        _uiState.value = _uiState.value.copy(pendingAddonInstall = null)
        viewModelScope.launch {
            val replaceIds = if (replaceExisting) pending.existing.map { it.id }.toSet() else emptySet()
            installAddon(pending.addon, replaceIds)
        }
    }

    fun cancelAddonInstall() {
        addonInstallJob?.cancel()
        _uiState.value = _uiState.value.copy(pendingAddonInstall = null, isAddonInstallLoading = false)
    }

    private suspend fun installAddon(addon: Addon, replaceAddonIds: Set<String>) {
        runCatching { streamRepository.installPreparedAddon(addon, replaceAddonIds) }
            .onSuccess {
                // Small delay to let DataStore flush the write before reading back
                delay(150)
                val currentAddons = streamRepository.installedAddons.first()
                val importedCatalogs = addon.manifest?.catalogs?.size ?: 0
                runCatching {
                    // Installing is a request to see the addon's rows, including any the
                    // user deleted under an earlier install of it.
                    catalogRepository.restoreHiddenAddonCatalogs(addon)
                    catalogRepository.syncAddonCatalogs(currentAddons)
                }
                _uiState.value = _uiState.value.copy(
                    addons = currentAddons,
                    toastMessage = if (importedCatalogs > 0) {
                        SettingsMessage.Res(
                            R.string.settings_addon_added_with_catalogs,
                            listOf(addon.name, importedCatalogs)
                        )
                    } else {
                        SettingsMessage.Res(
                            R.string.settings_addon_added_no_catalogs,
                            listOf(addon.name)
                        )
                    },
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.message.orMessage(
                        SettingsMessage.Res(R.string.addon_failed_add)
                    ),
                    toastType = ToastType.ERROR
                )
            }
    }

    fun loadCommunityAddons(forceRefresh: Boolean = false) {
        if (_uiState.value.isCommunityAddonsLoading) return
        _uiState.value = _uiState.value.copy(isCommunityAddonsLoading = true, communityAddonsFailed = false)
        viewModelScope.launch {
            communityAddonRepository.getCommunityAddons(forceRefresh)
                .onSuccess { addons ->
                    _uiState.value = _uiState.value.copy(
                        communityAddons = addons,
                        isCommunityAddonsLoading = false
                    )
                }
                .onFailure {
                    _uiState.value = _uiState.value.copy(
                        isCommunityAddonsLoading = false,
                        communityAddonsFailed = true
                    )
                }
        }
    }

    /** Install a community addon straight away: it was picked from a list, not opened from a link. */
    fun installCommunityAddon(entry: CommunityAddon) {
        if (!canManage("connections")) return
        if (!markCommunityAddonBusy(entry)) return
        viewModelScope.launch {
            try {
                streamRepository.prepareCustomAddon(entry.transportUrl)
                    .onSuccess { addon -> installAddon(addon, replaceAddonIds = emptySet()) }
                    .onFailure { error ->
                        _uiState.value = _uiState.value.copy(
                            toastMessage = error.message.orMessage(
                                SettingsMessage.Res(R.string.addon_failed_add)
                            ),
                            toastType = ToastType.ERROR
                        )
                    }
            } finally {
                clearCommunityAddonBusy(entry)
            }
        }
    }

    /** Remove every installed setup of a community addon. */
    fun uninstallCommunityAddon(entry: CommunityAddon) {
        if (!canManage("connections")) return
        if (!markCommunityAddonBusy(entry)) return
        viewModelScope.launch {
            try {
                val setups = entry.installedSetups(streamRepository.installedAddons.first())
                    .filter { it.isRemovable }
                if (setups.isEmpty()) return@launch
                setups.forEach { streamRepository.removeAddon(it.id) }
                runCatching {
                    catalogRepository.syncAddonCatalogs(streamRepository.installedAddons.first())
                }
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_community_addon_removed, listOf(entry.name)),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            } finally {
                clearCommunityAddonBusy(entry)
            }
        }
    }

    private fun markCommunityAddonBusy(entry: CommunityAddon): Boolean {
        val busy = _uiState.value.communityAddonBusyUrls
        if (entry.transportUrl in busy) return false
        _uiState.value = _uiState.value.copy(communityAddonBusyUrls = busy + entry.transportUrl)
        return true
    }

    private fun clearCommunityAddonBusy(entry: CommunityAddon) {
        _uiState.value = _uiState.value.copy(
            communityAddonBusyUrls = _uiState.value.communityAddonBusyUrls - entry.transportUrl
        )
    }

    fun refreshAddons() {
        if (_uiState.value.isRefreshingAddons) return
        _uiState.value = _uiState.value.copy(isRefreshingAddons = true)
        viewModelScope.launch {
            try {
                if (authRepository.hasValidCloudSyncSession()) {
                    val restoreResult = restoreCloudStateToLocalInternal(
                        silent = true,
                        pushPendingLocalFirst = false
                    )
                    if (restoreResult == CloudRestoreResult.FAILED) {
                        _uiState.value = _uiState.value.copy(
                            isRefreshingAddons = false,
                            toastMessage = SettingsMessage.Res(R.string.settings_addons_cloud_restore_failed),
                            toastType = ToastType.ERROR
                        )
                        return@launch
                    }
                }
                val report = streamRepository.refreshInstalledAddons()
                val updatedAddons = streamRepository.installedAddons.first()
                runCatching {
                    catalogRepository.syncAddonCatalogs(updatedAddons)
                }
                val toast = SettingsMessage.Res(
                    R.string.settings_addons_refresh_report,
                    listOf(report.refreshed, report.failed)
                )
                _uiState.value = _uiState.value.copy(
                    addons = updatedAddons,
                    isRefreshingAddons = false,
                    toastMessage = toast,
                    toastType = if (report.failed == 0) ToastType.SUCCESS else ToastType.INFO
                )
                syncLocalStateToCloud(silent = true)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.value = _uiState.value.copy(
                    isRefreshingAddons = false,
                    toastMessage = SettingsMessage.Res(R.string.settings_addons_refresh_failed),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    private fun observeAuthState() {
        viewModelScope.launch {
            authRepository.authState.collect { state ->
                val isLoggedIn = state is AuthState.Authenticated
                val email = (state as? AuthState.Authenticated)?.email
                val userId = (state as? AuthState.Authenticated)?.userId
                _uiState.value = _uiState.value.copy(
                    isLoggedIn = isLoggedIn,
                    accountEmail = email
                )
                if (!userId.isNullOrBlank() && lastCloudSyncedUserId != userId) {
                    lastCloudSyncedUserId = userId
                    val restoreResult = restoreCloudStateToLocalInternal(
                        silent = true,
                        pushPendingLocalFirst = false
                    )
                    // Only seed cloud when there is truly no backup yet.
                    if (
                        restoreResult == CloudRestoreResult.NO_BACKUP &&
                        cloudSyncRepository.hasMeaningfulLocalProfiles()
                    ) {
                        syncLocalStateToCloud(silent = true, force = true)
                    }
                    if (pendingProfileSwitchAfterCloudLogin) {
                        pendingProfileSwitchAfterCloudLogin = false
                        _uiState.value = _uiState.value.copy(shouldSwitchProfile = true)
                    }
                } else if (!isLoggedIn) {
                    lastCloudSyncedUserId = null
                }
            }
        }
    }

    private fun observeIptvConfig() {
        viewModelScope.launch {
            // Same repair as the hidden sections in observeProfileChanges: a stale state copy
            // written back must not empty the lists. Adding a list saves "the lists shown" plus
            // the new one, so an empty page could also lose the others.
            _uiState.collect { state ->
                val stored = storedIptvConfig.value ?: return@collect
                if (!state.lostIptvLists(stored)) return@collect
                android.util.Log.w("SettingsViewModel", "IPTV lists were missing from the settings page; put back")
                _uiState.update { if (it.lostIptvLists(stored)) it.withIptvLists(stored) else it }
            }
        }
        viewModelScope.launch {
            iptvRepository.observeAccountInfo().flowOn(Dispatchers.Default).collect { info ->
                if (_uiState.value.iptvAccountInfo != info) {
                    _uiState.value = _uiState.value.copy(iptvAccountInfo = info)
                }
            }
        }
        viewModelScope.launch {
            iptvRepository.observeSourceStatuses().collect { statuses ->
                _uiState.update { it.copy(iptvSourceStatuses = statuses) }
            }
        }
        viewModelScope.launch {
            iptvRepository.observeConnectionLimits().flowOn(Dispatchers.IO).collect { limits ->
                if (_uiState.value.iptvConnectionLimits != limits) {
                    _uiState.value = _uiState.value.copy(iptvConnectionLimits = limits)
                }
            }
        }
        viewModelScope.launch {
            // Parsing stored playlists includes keystore decryption; never do it on the input thread.
            iptvRepository.observePersonalConfig().distinctUntilChanged().flowOn(Dispatchers.IO).collect { config ->
                val stalkerConfigured = config.stalkerPortals.any { it.portalUrl.isNotBlank() }
                storedIptvConfig.value = config
                _uiState.update { it.withIptvLists(config) }
                if (!hasObservedIptvConfig) {
                    hasObservedIptvConfig = true
                    lastObservedIptvM3u = config.m3uUrl
                    lastObservedStalkerUrl = if (stalkerConfigured) "stalker" else ""
                    lastObservedIptvConfigSignature = config.syncSignature()
                    val hasAnyIptvConfig = config.m3uUrl.isNotBlank() ||
                        stalkerConfigured ||
                        config.playlists.any { it.enabled && it.m3uUrl.isNotBlank() }
                    if (!hasAnyIptvConfig) {
                        _uiState.value = _uiState.value.copy(
                            iptvChannelCount = 0,
                            iptvError = null,
                            iptvProgressText = null,
                            iptvProgressPercent = 0
                        )
                    } else if (hasAnyIptvConfig && iptvLoadJob?.isActive != true && _uiState.value.iptvChannelCount == 0) {
                        // Auto-refresh IPTV on startup/profile switch when configured but not loaded yet.
                        refreshIptv(showToast = false, force = false)
                    }
                    return@collect
                }

                val hasAnyConfig = config.m3uUrl.isNotBlank() ||
                    stalkerConfigured ||
                    config.playlists.any { it.enabled && it.m3uUrl.isNotBlank() }
                val configSignature = config.syncSignature()
                if (hasAnyConfig && configSignature != lastObservedIptvConfigSignature) {
                    lastObservedIptvM3u = config.m3uUrl
                    lastObservedStalkerUrl = if (stalkerConfigured) "stalker" else ""
                    lastObservedIptvConfigSignature = configSignature
                    if (iptvLoadJob?.isActive != true) {
                        refreshIptv(showToast = false, force = false)
                    }
                } else if (!hasAnyConfig) {
                    lastObservedIptvM3u = ""
                    lastObservedStalkerUrl = ""
                    lastObservedIptvConfigSignature = configSignature
                    _uiState.value = _uiState.value.copy(
                        iptvChannelCount = 0,
                        iptvError = null,
                        iptvProgressText = null,
                        iptvProgressPercent = 0
                    )
                }
            }
        }
    }

    private fun observeCatalogs() {
        viewModelScope.launch {
            catalogRepository.observePersonalCatalogs().collect { catalogs ->
                val visible = visibleCatalogs(catalogs)
                if (_uiState.value.catalogs != visible) {
                    _uiState.value = _uiState.value.copy(catalogs = visible)
                }
            }
        }
    }

    private fun initializeCatalogs() {
        viewModelScope.launch {
            // Read it first: a copy made around this suspending call wrote the state from before it back,
            // and playlists that arrived in between were gone from the page until the app restarted.
            val enabled = catalogRepository.isBuiltInCollectionsEnabled()
            _uiState.update { it.copy(builtInCollectionsEnabled = enabled) }
        }
    }

    fun loadPackManifest(url: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isPackLoading = true,
                packError = null,
                pendingPackManifest = null,
                pendingPackUrl = null
            )
            // Collections documents (e.g. a collections export file, by URL or pasted
            // JSON) install directly; anything else continues as a catalog pack.
            val collectionsResult = catalogRepository.importCollections(url)
            if (collectionsResult != null) {
                collectionsResult.onSuccess { (name, railCount) ->
                    syncLocalStateToCloud(silent = true)
                    _uiState.value = _uiState.value.copy(
                        isPackLoading = false,
                        toastMessage = SettingsMessage.Res(
                            R.string.settings_collections_installed,
                            listOf(name, railCount)
                        ),
                        toastType = ToastType.SUCCESS
                    )
                }.onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isPackLoading = false,
                        packError = error.orCatalogMessage(
                            SettingsMessage.Res(R.string.catalog_collections_invalid)
                        )
                    )
                }
                return@launch
            }
            val result = catalogRepository.fetchCatalogPackManifest(url)
            result.onSuccess { manifest ->
                _uiState.value = _uiState.value.copy(
                    isPackLoading = false,
                    pendingPackManifest = manifest,
                    pendingPackUrl = url
                )
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    isPackLoading = false,
                    packError = error.orCatalogMessage(
                        SettingsMessage.Res(R.string.settings_pack_load_failed)
                    ),
                    pendingPackUrl = null
                )
            }
        }
    }

    fun clearPendingPack() {
        _uiState.value = _uiState.value.copy(
            pendingPackManifest = null,
            pendingPackUrl = null,
            isPackLoading = false,
            packError = null
        )
    }

    fun confirmInstallPack(url: String) {
        if (!canManage("catalogs")) return
        val manifest = _uiState.value.pendingPackManifest
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isPackLoading = true,
                packError = null
            )
            val result = catalogRepository.addCatalogPack(url, manifest)
            result.onSuccess { installedManifest ->
                _uiState.value = _uiState.value.copy(
                    isPackLoading = false,
                    pendingPackManifest = null,
                    pendingPackUrl = null,
                    toastMessage = SettingsMessage.Res(
                        R.string.settings_pack_installed,
                        listOf(installedManifest.name.orEmpty())
                    ),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    isPackLoading = false,
                    packError = error.orCatalogMessage(
                        SettingsMessage.Res(R.string.settings_pack_install_failed)
                    )
                )
            }
        }
    }

    fun toggleBuiltInCollections() {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            val enabled = !catalogRepository.isBuiltInCollectionsEnabled()
            catalogRepository.setBuiltInCollectionsEnabled(enabled)
            _uiState.value = _uiState.value.copy(builtInCollectionsEnabled = enabled)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun removeCatalogPack(packId: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            val result = catalogRepository.removeCatalogPack(packId)
            result.onSuccess {
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_pack_removed),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.orCatalogMessage(
                        SettingsMessage.Res(R.string.settings_pack_remove_failed)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun addCatalog(url: String) {
        if (!canManage("catalogs")) return
        // An addon manifest also brings catalogs, so it is a natural thing to paste
        // here. Install it as an addon rather than rejecting it as a bad catalog URL.
        if (CatalogUrlParser.isStremioManifestUrl(url)) {
            requestAddonInstall(url, fromLink = false)
            return
        }
        // A YouTube video link goes into the profile's own YouTube row.
        if (YouTubeCollection.videoIdFromUrl(url) != null) {
            addYouTubeVideo(url)
            return
        }
        viewModelScope.launch {
            val result = catalogRepository.addCustomCatalog(url)
            result.onSuccess { catalog ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(
                        R.string.settings_catalog_added,
                        listOf(catalog.title)
                    ),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.orCatalogMessage(
                        SettingsMessage.Res(R.string.catalog_failed_add)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun addYouTubeVideo(url: String) {
        if (!canManage("catalogs")) return
        val profileId = profileManager.getProfileIdSync()
        viewModelScope.launch {
            val profile = profileRepository.getActiveProfile()
            if (profileManager.getProfileIdSync() != profileId) return@launch
            if (profile?.isKidsProfile == true) {
                _uiState.value = _uiState.value.copy(
                    pendingYouTubeUrl = url,
                    youTubeApprovalProfileId = profileId,
                    youTubeApprovalError = null
                )
            } else {
                performYouTubeAddition(url, profileId)
            }
        }
    }

    fun requestKidsListApproval(catalog: CatalogConfig) {
        if (!activeProfileIsKids.value || !KidsTrustedTitles.isTrustedSource(catalog) || !canManage("catalogs")) return
        dismissKidsListApproval()
        _uiState.update { it.copy(kidsListApproval = KidsListApprovalUi(profileManager.getProfileIdSync(), catalog)) }
    }

    fun dismissKidsListApproval() {
        kidsListApprovalJob?.cancel()
        kidsListApprovalJob = null
        kidsListApprovalSession = null
        _uiState.update { it.copy(kidsListApproval = null) }
    }

    fun confirmKidsListPin(pin: String) {
        val request = _uiState.value.kidsListApproval?.takeIf { it.needsPin && !it.loading } ?: return
        runKidsListApproval(request) {
            val session = catalogRepository.beginKidsListApproval(request.profileId, request.catalog, pin)
            kidsListApprovalSession = session
            loadKidsApprovalPage(session, request.copy(needsPin = false), 0)
        }
    }

    fun loadMoreKidsListTitles() {
        val request = _uiState.value.kidsListApproval?.takeIf { !it.loading } ?: return
        val session = kidsListApprovalSession ?: return
        val offset = request.nextOffset ?: return
        runKidsListApproval(request) { loadKidsApprovalPage(session, request, offset) }
    }

    private suspend fun loadKidsApprovalPage(session: KidsListApprovalSession, request: KidsListApprovalUi, offset: Int) {
        catalogRepository.checkKidsListApproval(session)
        val page = mediaRepository.loadCustomCatalogPage(session.catalog, offset, 24)
        catalogRepository.checkKidsListApproval(session)
        _uiState.update { state ->
            state.copy(kidsListApproval = request.copy(
                items = (request.items + page.items).distinctBy { it.mediaType to it.id },
                nextOffset = page.nextOffset?.takeIf { page.hasMore && it > offset },
                error = null
            ))
        }
    }

    fun approveKidsListTitle(item: MediaItem) {
        val request = _uiState.value.kidsListApproval?.takeIf { !it.needsPin && !it.loading && item in it.items } ?: return
        val session = kidsListApprovalSession ?: return
        val filter = kidsContentFilter ?: return
        runKidsListApproval(request) {
            filter.approveListTitle(session, item)
            kidsListApprovalSession = null
            _uiState.update { it.copy(
                kidsListApproval = null,
                toastMessage = SettingsMessage.Res(R.string.kids_list_title_approved, listOf(item.title)),
                toastType = ToastType.SUCCESS
            ) }
        }
    }

    private fun runKidsListApproval(request: KidsListApprovalUi, action: suspend () -> Unit) {
        _uiState.update { it.copy(kidsListApproval = request.copy(loading = true, error = null)) }
        kidsListApprovalJob = viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (request.needsPin) kidsListApprovalSession = null
                _uiState.update { it.copy(kidsListApproval = request.copy(
                    pinAttempts = request.pinAttempts + 1,
                    error = e.orCatalogMessage(SettingsMessage.Res(R.string.kids_list_approval_unavailable))
                )) }
            }
        }
    }

    /** Opens the kids approval of an addon catalog row or collection tile (kids profiles only). */
    fun openKidsCatalogApproval(catalog: CatalogConfig) {
        if (!activeProfileIsKids.value || !KidsTrustedCatalogs.isApprovable(catalog) || !canManage("catalogs")) return
        val profileId = profileManager.getProfileIdSync()
        viewModelScope.launch {
            val keys = runCatching { mediaRepository.kidsCatalogKeys(catalog) }.getOrDefault(emptyList())
            if (keys.isEmpty()) {
                _uiState.update { it.copy(
                    toastMessage = SettingsMessage.Res(R.string.kids_catalog_unavailable),
                    toastType = ToastType.ERROR
                ) }
                return@launch
            }
            val approved = catalogRepository.kidsCatalogApprovals(profileId).containsAll(keys)
            _uiState.update { it.copy(kidsCatalogApproval = KidsCatalogApprovalUi(profileId, catalog, keys, approved)) }
        }
    }

    /** "Approve" / "Remove approval" pressed: the parent PIN comes next. */
    fun requestKidsCatalogPin() {
        _uiState.update { state -> state.copy(kidsCatalogApproval = state.kidsCatalogApproval?.copy(needsPin = true, error = null)) }
    }

    fun dismissKidsCatalogApproval() {
        _uiState.update { it.copy(kidsCatalogApproval = null) }
    }

    fun confirmKidsCatalogPin(pin: String) {
        val request = _uiState.value.kidsCatalogApproval?.takeIf { it.needsPin && !it.saving } ?: return
        _uiState.update { it.copy(kidsCatalogApproval = request.copy(saving = true, error = null)) }
        viewModelScope.launch {
            try {
                catalogRepository.setKidsCatalogApproval(request.profileId, request.catalogKeys, !request.approved, pin)
                _uiState.update { it.copy(
                    kidsCatalogApproval = null,
                    toastMessage = SettingsMessage.Res(
                        if (request.approved) R.string.kids_catalog_unapproved_toast else R.string.kids_catalog_approved_toast,
                        listOf(request.catalog.title)
                    ),
                    toastType = ToastType.SUCCESS
                ) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(kidsCatalogApproval = request.copy(
                    saving = false,
                    pinAttempts = request.pinAttempts + 1,
                    error = e.orCatalogMessage(SettingsMessage.Res(R.string.kids_list_approval_unavailable))
                )) }
            }
        }
    }

    fun dismissYouTubeApproval() {
        _uiState.value = _uiState.value.copy(pendingYouTubeUrl = null, youTubeApprovalProfileId = null, youTubeApprovalError = null)
    }

    fun confirmYouTubeAddition(pin: String) {
        if (!canManage("catalogs")) return
        val state = _uiState.value
        val url = state.pendingYouTubeUrl ?: return
        val profileId = state.youTubeApprovalProfileId ?: return
        viewModelScope.launch { performYouTubeAddition(url, profileId, pin) }
    }

    private suspend fun performYouTubeAddition(url: String, profileId: String, pin: String? = null) {
        catalogRepository.addYouTubeVideo(url, parentPin = pin, targetProfileId = profileId).onSuccess { (_, title) ->
            dismissYouTubeApproval()
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_catalog_added, listOf(title)),
                toastType = ToastType.SUCCESS
            )
            syncLocalStateToCloud(silent = true)
        }.onFailure { error ->
            if (error is CatalogException && error.messageRes == R.string.youtube_parent_approval_required) {
                _uiState.value = _uiState.value.copy(
                    youTubeApprovalError = SettingsMessage.Res(error.messageRes),
                    youTubeApprovalFailures = _uiState.value.youTubeApprovalFailures + 1
                )
                return@onFailure
            }
            dismissYouTubeApproval()
            _uiState.value = _uiState.value.copy(
                toastMessage = error.orCatalogMessage(SettingsMessage.Res(R.string.catalog_failed_add)),
                toastType = ToastType.ERROR
            )
        }
    }

    internal fun moveYouTubeVideo(catalogId: String, video: YouTubeCollection.Video, delta: Int) {
        viewModelScope.launch {
            catalogRepository.moveYouTubeVideo(catalogId, video.id, delta).onSuccess {
                syncLocalStateToCloud(silent = true)
            }
        }
    }

    internal fun removeYouTubeVideo(catalogId: String, video: YouTubeCollection.Video) {
        viewModelScope.launch {
            catalogRepository.removeYouTubeVideo(catalogId, video.id).onSuccess {
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.youtube_video_removed, listOf(video.title)),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.orCatalogMessage(SettingsMessage.Res(R.string.catalog_not_found)),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun setCatalogSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(
            catalogSearchQuery = query,
            catalogSearchError = null
        )
    }

    fun refreshSimklListsConnection() {
        _uiState.value = _uiState.value.copy(isSimklV2Connected = simklAuthManager.isV2Connected())
    }

    fun searchCatalogLists(query: String = _uiState.value.catalogSearchQuery) {
        val normalizedQuery = query.trim()
        catalogSearchJob?.cancel()
        if (normalizedQuery.length < 2) {
            _uiState.value = _uiState.value.copy(
                catalogSearchResults = emptyList(),
                isCatalogSearching = false,
                catalogSearchError = if (normalizedQuery.isBlank()) {
                    null
                } else {
                    SettingsMessage.Res(R.string.settings_catalog_search_min_chars)
                }
            )
            return
        }

        catalogSearchJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isCatalogSearching = true,
                catalogSearchError = null
            )
            val result = catalogDiscoveryRepository.searchCatalogLists(normalizedQuery)
            result.onSuccess { lists ->
                _uiState.value = _uiState.value.copy(
                    catalogSearchResults = lists,
                    isCatalogSearching = false,
                    catalogSearchError = if (lists.isEmpty()) {
                        SettingsMessage.Res(R.string.settings_catalog_search_no_lists)
                    } else {
                        null
                    }
                )
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    catalogSearchResults = emptyList(),
                    isCatalogSearching = false,
                    catalogSearchError = error.message.orMessage(
                        SettingsMessage.Res(R.string.catalog_failed_search)
                    )
                )
            }
        }
    }

    fun clearCatalogDiscovery() {
        catalogSearchJob?.cancel()
        catalogSearchJob = null
        _uiState.value = _uiState.value.copy(
            catalogSearchQuery = "",
            catalogSearchResults = emptyList(),
            isCatalogSearching = false,
            catalogSearchError = null
        )
    }

    fun addDiscoveredCatalog(result: CatalogDiscoveryResult) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            val addResult = catalogRepository.addCustomCatalog(result.sourceUrl)
            addResult.onSuccess { catalog ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(
                        R.string.settings_catalog_added,
                        listOf(catalog.title)
                    ),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.orCatalogMessage(
                        SettingsMessage.Res(R.string.catalog_failed_add)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun updateCatalog(catalogId: String, url: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            val result = catalogRepository.updateCustomCatalog(catalogId, url)
            result.onSuccess { catalog ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(
                        R.string.settings_catalog_updated,
                        listOf(catalog.title)
                    ),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.orCatalogMessage(
                        SettingsMessage.Res(R.string.catalog_failed_update)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun removeCatalog(catalogId: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            val result = catalogRepository.removeCustomCatalog(catalogId)
            result.onSuccess {
                // Refresh the catalog list in UI state after removal
                val updatedCatalogs = visibleCatalogs(catalogRepository.getCatalogs())
                _uiState.value = _uiState.value.copy(
                    catalogs = updatedCatalogs,
                    toastMessage = SettingsMessage.Res(R.string.settings_catalog_removed),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.orCatalogMessage(
                        SettingsMessage.Res(R.string.catalog_failed_remove)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun unpackCatalog(catalogId: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            val current = catalogRepository.getCatalogs()
            val index = current.indexOfFirst { it.id == catalogId }
            if (index != -1) {
                val target = current[index]
                if (target.packId != null) {
                    val updated = current.toMutableList()
                    updated[index] = target.copy(packId = null, packName = null)
                    catalogRepository.replaceCatalogsForActiveProfile(updated)

                    // Update state
                    val visible = visibleCatalogs(updated)
                    _uiState.value = _uiState.value.copy(
                        catalogs = visible,
                        toastMessage = SettingsMessage.Res(R.string.settings_catalog_unpacked),
                        toastType = ToastType.SUCCESS
                    )
                    syncLocalStateToCloud(silent = true)
                }
            }
        }
    }

    fun renameCatalog(catalogId: String, newTitle: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            val success = catalogRepository.renameCatalog(catalogId, newTitle)
            if (success) {
                syncLocalStateToCloud(silent = true)
            }
        }
    }

    fun moveCatalogUp(catalogId: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            catalogRepository.moveCatalogUp(catalogId)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun moveCatalogDown(catalogId: String) {
        if (!canManage("catalogs")) return
        viewModelScope.launch {
            catalogRepository.moveCatalogDown(catalogId)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun moveCatalogBy(catalogId: String, steps: Int) {
        viewModelScope.launch {
            if (catalogRepository.moveCatalogBy(catalogId, steps)) {
                syncLocalStateToCloud(silent = true)
            }
        }
    }

    fun saveIptvConfig(m3uUrl: String, epgUrl: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            val trimmedM3u = m3uUrl.trim()
            val trimmedEpg = epgUrl.trim()
            if (trimmedM3u.isBlank()) {
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_iptv_m3u_required),
                    toastType = ToastType.ERROR
                )
                return@launch
            }

            // Prevent duplicate auto-refresh from observer right after save.
            lastObservedIptvM3u = trimmedM3u
            iptvRepository.saveConfig(trimmedM3u, trimmedEpg)
            // Push to cloud AFTER the DataStore write is confirmed, so all profiles
            // (not just the active one) have their latest IPTV config captured.
            syncLocalStateToCloud(silent = true)
            refreshIptv(showToast = true, configured = true, force = true)
        }
    }

    /** Tries what the source form holds; nothing is saved. */
    suspend fun testIptvSource(
        draft: com.arflix.tv.data.repository.IptvSourceDraft
    ): com.arflix.tv.data.repository.IptvSourceTestResult = iptvRepository.testSource(draft)

    /**
     * Add a new Stalker portal at the end of the list (capped at
     * [MAX_STALKER_PORTALS]). Returns false (with a toast) when
     * the limit is reached or the URL/MAC are blank. A new portal imports
     * live TV, movies and series unless the dialog says otherwise.
     */
    fun onAddStalkerPortal(
        portalUrl: String,
        macAddress: String,
        name: String? = null,
        importLiveTv: Boolean = true,
        importVod: Boolean = true,
        importSeries: Boolean = true,
        connectionLimit: IptvConnectionLimit = IptvConnectionLimit.AUTO,
        /** Other addresses of the portal, one per line. */
        backupUrls: String = ""
    ) {
        if (!canManage("connections")) return
        val trimmedUrl = portalUrl.trim().trimEnd('/')
        val trimmedMac = macAddress.trim().uppercase()
        if (trimmedUrl.isBlank() || trimmedMac.isBlank()) {
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_iptv_portal_mac_required),
                toastType = ToastType.ERROR
            )
            return
        }
        val current = _uiState.value.iptvStalkerPortals
        if (current.size >= MAX_STALKER_PORTALS) {
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_iptv_stalker_max_reached),
                toastType = ToastType.ERROR
            )
            return
        }
        val portalId = StalkerPortalSupport.nextAvailablePortalId(
            current.map { it.id },
            MAX_STALKER_PORTALS,
        ) ?: return
        val portalNumber = portalId.removePrefix("stalker").toIntOrNull() ?: (current.size + 1)
        val portal = StalkerPortalEntry(
            id = portalId,
            name = name?.trim()?.ifBlank { null } ?: "Portal $portalNumber",
            portalUrl = trimmedUrl,
            macAddress = trimmedMac,
            importLiveTv = importLiveTv,
            importVod = importVod,
            importSeries = importSeries,
            backupUrls = com.arflix.tv.data.repository.StalkerBackups.fromFormInput(backupUrls)
        )
        persistStalkerPortals(current + portal, connectionLimit)
    }

    /**
     * Update an existing portal's URL/MAC (and optionally its name and its
     * live TV / movie / series import switches). The edit dialog calls this with the
     * portal's id. Omitted optional values keep what the portal already has -
     * passing `true` as a default here would quietly re-enable switches the
     * user had turned off.
     */
    fun onEditStalkerPortal(
        portalId: String,
        portalUrl: String,
        macAddress: String,
        name: String? = null,
        importLiveTv: Boolean? = null,
        importVod: Boolean? = null,
        importSeries: Boolean? = null,
        /** One per line; null keeps the saved ones. */
        backupUrls: String? = null
    ) {
        if (!canManage("connections")) return
        val trimmedUrl = portalUrl.trim().trimEnd('/')
        val trimmedMac = macAddress.trim().uppercase()
        if (trimmedUrl.isBlank() || trimmedMac.isBlank()) {
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_iptv_portal_mac_required),
                toastType = ToastType.ERROR
            )
            return
        }
        val updated = _uiState.value.iptvStalkerPortals.map { portal ->
            if (portal.id == portalId) portal.copy(
                portalUrl = trimmedUrl,
                macAddress = trimmedMac,
                name = name?.trim()?.ifBlank { portal.name } ?: portal.name,
                importLiveTv = importLiveTv ?: portal.importLiveTv,
                importVod = importVod ?: portal.importVod,
                importSeries = importSeries ?: portal.importSeries,
                backupUrls = if (backupUrls == null) portal.backupUrls
                    else com.arflix.tv.data.repository.StalkerBackups.fromFormInput(backupUrls)
            ) else portal
        }
        if (updated == _uiState.value.iptvStalkerPortals) return
        persistStalkerPortals(updated)
    }

    /**
     * Rename a portal without touching its URL/MAC.
     */
    fun onRenameStalkerPortal(portalId: String, name: String) {
        if (!canManage("connections")) return
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        val updated = _uiState.value.iptvStalkerPortals.map { portal ->
            if (portal.id == portalId) portal.copy(name = trimmed) else portal
        }
        if (updated == _uiState.value.iptvStalkerPortals) return
        viewModelScope.launch {
            // Survives leaving Settings right after the tap (viewModelScope is cancelled then).
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { iptvRepository.saveStalkerPortals(updated) }
            _uiState.value = _uiState.value.copy(iptvStalkerPortals = updated)
            syncLocalStateToCloud(silent = true)
        }
    }

    /** Enable / disable a portal. */
    fun onToggleStalkerPortal(portalId: String) {
        if (!canManage("connections")) return
        val updated = _uiState.value.iptvStalkerPortals.map { portal ->
            if (portal.id == portalId) portal.copy(enabled = !portal.enabled) else portal
        }
        if (updated == _uiState.value.iptvStalkerPortals) return
        persistStalkerPortals(updated)
    }

    fun onMoveStalkerPortalUp(portalId: String) {
        if (!canManage("connections")) return
        val current = _uiState.value.iptvStalkerPortals.toMutableList()
        val idx = current.indexOfFirst { it.id == portalId }
        if (idx <= 0) return
        val item = current.removeAt(idx)
        current.add(idx - 1, item)
        persistStalkerPortals(current)
    }

    fun onMoveStalkerPortalDown(portalId: String) {
        if (!canManage("connections")) return
        val current = _uiState.value.iptvStalkerPortals.toMutableList()
        val idx = current.indexOfFirst { it.id == portalId }
        if (idx !in 0 until current.lastIndex) return
        val item = current.removeAt(idx)
        current.add(idx + 1, item)
        persistStalkerPortals(current)
    }

    fun onMoveStalkerPortalBy(portalId: String, steps: Int) {
        val current = _uiState.value.iptvStalkerPortals
        val idx = current.indexOfFirst { it.id == portalId }
        if (idx < 0) return
        val updated = current.withItemMoved(idx, (idx + steps).coerceIn(0, current.lastIndex))
        if (updated == current) return
        persistStalkerPortals(updated)
    }

    /** Moves a playlist several places at once - one save, so one reload, for a row dragged on the phone. */
    fun moveIptvPlaylistBy(playlistId: String, steps: Int) {
        val current = _uiState.value.iptvPlaylists
        val idx = current.indexOfFirst { it.id == playlistId }
        if (idx < 0) return
        val updated = current.withItemMoved(idx, (idx + steps).coerceIn(0, current.lastIndex))
        if (updated == current) return
        saveIptvPlaylists(updated)
    }

    fun onRemoveStalkerPortal(portalId: String) {
        if (!canManage("connections")) return
        val updated = _uiState.value.iptvStalkerPortals.filterNot { it.id == portalId }
        if (updated == _uiState.value.iptvStalkerPortals) return
        persistStalkerPortals(updated)
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_iptv_stalker_removed),
                toastType = ToastType.SUCCESS
            )
        }
    }

    fun removeStalkerPortals(portalIds: Set<String>) {
        val current = _uiState.value.iptvStalkerPortals
        val updated = current.filterNot { it.id in portalIds }
        if (updated != current) persistStalkerPortals(updated)
    }

    fun removeIptvPlaylists(playlistIds: Set<String>) {
        val current = _uiState.value.iptvPlaylists
        val updated = current.filterNot { it.id in playlistIds }
        if (updated != current) saveIptvPlaylists(updated)
    }

    /**
     * Open the categories dialog for a specific Stalker portal. Each portal has
     * its own independent group set (decision #3) — the portal id is used as
     * the playlist id for [PlaylistGroupKey] and hidden-group filtering.
     */
    fun onManageStalkerCategories(portalId: String) {
        setIptvSelectedPlaylistId(portalId)
    }

    private fun persistStalkerPortals(
        portals: List<StalkerPortalEntry>,
        newSourceConnectionLimit: IptvConnectionLimit = IptvConnectionLimit.AUTO,
    ) {
        val previous = _uiState.value.iptvStalkerPortals
        viewModelScope.launch {
            // Survives leaving Settings right after the tap (viewModelScope is cancelled then).
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { iptvRepository.saveStalkerPortals(portals) }
            // Compare what was actually stored: saving normalizes entries.
            val stored = iptvRepository.observePersonalConfig().first()
            saveNewSourceConnectionLimit(previous.map { it.id }, stored.stalkerPortals.map { it.id }, newSourceConnectionLimit)
            onIptvSourcesSaved(
                changedIds = changedAccountSources(previous, stored.stalkerPortals, { p: StalkerPortalEntry -> p.id }, { p: StalkerPortalEntry -> IptvAccountInfoParser.fingerprint(p) }),
                playlists = stored.playlists,
                portals = stored.stalkerPortals,
            )
            _uiState.value = _uiState.value.copy(iptvStalkerPortals = portals)
            syncLocalStateToCloud(silent = true)
            refreshIptv(showToast = true, configured = true, force = true)
        }
    }

    /**
     * Ids of sources that are new or whose address / login changed. Toggling,
     * renaming or reordering keeps the fingerprint, so it asks nothing.
     */
    private fun <T> changedAccountSources(
        previous: List<T>,
        next: List<T>,
        id: (T) -> String,
        fingerprint: (T) -> String,
    ): Set<String> {
        val before = previous.associate { id(it) to fingerprint(it) }
        return next.filter { before[id(it)] != fingerprint(it) }.map(id).toSet()
    }

    /**
     * Account details are asked when a source is added or edited, via
     * [refreshIptvAccountInfo], and once per process when a user-started Xtream play
     * finds none stored ([IptvRepository.bootstrapAccountAllowance]) - never on start-up
     * or while browsing, to keep the requests a provider sees to the minimum.
     */
    private fun onIptvSourcesSaved(
        changedIds: Set<String>,
        playlists: List<IptvPlaylistEntry>,
        portals: List<StalkerPortalEntry>,
    ) {
        com.arflix.tv.data.repository.allowSourceRetry(
            playlists.filter { it.id in changedIds }, portals.filter { it.id in changedIds }
        )
        viewModelScope.launch {
            iptvRepository.retainAccountInfo((playlists.map { it.id } + portals.map { it.id }).toSet())
        }
        changedIds.forEach { refreshIptvAccountInfo(it, playlists, portals, automatic = true) }
    }

    /**
     * "Refresh IPTV" on the TV settings page: reloads channels and EPG as
     * before and, once that is done, asks every playlist and portal for its
     * account details too - a user who refreshes everything expects the
     * remaining time to be current afterwards.
     */
    fun refreshIptvAndAccountInfo() {
        refreshIptv()
        val playlists = _uiState.value.iptvPlaylists
        val portals = _uiState.value.iptvStalkerPortals
        (playlists.map { it.id } + portals.map { it.id }).forEach {
            refreshIptvAccountInfo(it, playlists, portals, automatic = true)
        }
    }

    /** The row belongs to this device, so unlike a source edit it syncs and reloads nothing. */
    fun stepIptvConnectionLimit(sourceId: String) {
        if (!canManage("connections")) return
        viewModelScope.launch { iptvRepository.stepConnectionLimit(sourceId) }
    }

    /**
     * The limit chosen while adding a source goes to the id its save assigned, on this
     * device only like [stepIptvConnectionLimit]. Auto is the absence of an entry.
     */
    private suspend fun saveNewSourceConnectionLimit(previousIds: List<String>, storedIds: List<String>, limit: IptvConnectionLimit) {
        if (limit == IptvConnectionLimit.AUTO) return
        val newId = (storedIds - previousIds.toSet()).singleOrNull() ?: return
        iptvRepository.saveConnectionLimit(newId, limit)
    }

    /** "Refresh now" in the edit dialog of a playlist or portal. */
    fun refreshIptvAccountInfo(sourceId: String) {
        refreshIptvAccountInfo(sourceId, _uiState.value.iptvPlaylists, _uiState.value.iptvStalkerPortals, automatic = false)
    }

    /**
     * Saving a source starts a full channel reload against the same provider,
     * and the provider request guard allows only two requests at a time and
     * thirty a minute per host - an account request sent alongside it is
     * deferred and never reaches the provider. Wait for the reload first.
     */
    private suspend fun awaitIptvLoadIdle() {
        delay(1_000L)
        withTimeoutOrNull(5 * 60_000L) { _uiState.first { !it.isIptvLoading } }
    }

    private fun refreshIptvAccountInfo(
        sourceId: String,
        playlists: List<IptvPlaylistEntry>,
        portals: List<StalkerPortalEntry>,
        automatic: Boolean,
    ) {
        val playlist = playlists.firstOrNull { it.id == sourceId }
        val portal = portals.firstOrNull { it.id == sourceId }
        if (playlist == null && portal == null) return
        if (sourceId in _uiState.value.iptvAccountInfoRefreshing) return
        _uiState.value = _uiState.value.copy(
            iptvAccountInfoRefreshing = _uiState.value.iptvAccountInfoRefreshing + sourceId
        )
        viewModelScope.launch {
            try {
                awaitIptvLoadIdle()
                // The request quota refills over a minute, so an automatic
                // attempt that was deferred gets two more chances.
                val attempts = if (automatic) 3 else 1
                var info: IptvAccountInfo? = null
                for (attempt in 1..attempts) {
                    info = if (playlist != null) {
                        iptvRepository.fetchAccountInfo(playlist)
                    } else {
                        iptvRepository.fetchAccountInfo(portal!!)
                    }
                    if (info != null || attempt == attempts) break
                    delay(20_000L)
                }
                // A provider that did not answer keeps what it said last time;
                // a source it never answered for keeps showing its address.
                if (info != null) {
                    iptvRepository.saveAccountInfo(sourceId, info)
                } else if (!automatic) {
                    _uiState.value = _uiState.value.copy(
                        toastMessage = SettingsMessage.Res(R.string.iptv_account_refresh_failed),
                        toastType = ToastType.ERROR
                    )
                }
            } finally {
                _uiState.value = _uiState.value.copy(
                    iptvAccountInfoRefreshing = _uiState.value.iptvAccountInfoRefreshing - sourceId
                )
            }
        }
    }

    /**
     * Save IPTV config while supporting explicit Xtream credentials.
     * Host/base is taken from M3U field; credentials are entered separately.
     */
    fun saveIptvConfigWithXtream(
        sourceOrHost: String,
        epgUrl: String,
        xtreamUsername: String,
        xtreamPassword: String
    ) {
        if (!canManage("connections")) return
        val host = sourceOrHost.trim()
        val epg = epgUrl.trim()
        val user = xtreamUsername.trim()
        val pass = xtreamPassword.trim()

        val usingXtream = user.isNotBlank() || pass.isNotBlank()
        if (usingXtream && (user.isBlank() || pass.isBlank())) {
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_iptv_xtream_credentials_required),
                toastType = ToastType.ERROR
            )
            return
        }

        val m3uInput = if (usingXtream) "$host $user $pass" else host
        // If no manual EPG was provided, derive Xtream XMLTV from host/user/pass.
        val epgInput = when {
            epg.isNotBlank() -> epg
            usingXtream -> "$host $user $pass"
            else -> epg
        }

        saveIptvConfig(m3uInput, epgInput)
    }

    fun saveIptvPlaylists(
        playlists: List<IptvPlaylistEntry>,
        newSourceConnectionLimit: IptvConnectionLimit = IptvConnectionLimit.AUTO,
    ) {
        if (!canManage("connections")) return
        if (playlists.count { it.m3uUrl.isNotBlank() } > com.arflix.tv.data.repository.MAX_IPTV_PLAYLISTS) {
            _uiState.value = _uiState.value.copy(toastMessage = SettingsMessage.Res(R.string.settings_iptv_max_reached), toastType = ToastType.ERROR)
            return
        }
        val previous = _uiState.value.iptvPlaylists
        viewModelScope.launch {
            // Survives leaving Settings right after the tap (viewModelScope is cancelled then).
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { iptvRepository.savePlaylists(playlists) }
            // Compare what was actually stored: saving rewrites "host user pass"
            // into a get.php address, so the entry as typed never matches a row.
            val stored = iptvRepository.observePersonalConfig().first()
            saveNewSourceConnectionLimit(previous.map { it.id }, stored.playlists.map { it.id }, newSourceConnectionLimit)
            onIptvSourcesSaved(
                changedIds = changedAccountSources(previous, stored.playlists, { p: IptvPlaylistEntry -> p.id }, { p: IptvPlaylistEntry -> IptvAccountInfoParser.fingerprint(p) }),
                playlists = stored.playlists,
                portals = stored.stalkerPortals,
            )
            _uiState.value = _uiState.value.copy(
                iptvPlaylists = stored.playlists
            )
            syncLocalStateToCloud(silent = true)
            refreshIptv(showToast = true, configured = true, force = true)
        }
    }

    fun refreshIptv(showToast: Boolean = true, configured: Boolean = false, force: Boolean = true) {
        viewModelScope.launch {
            val currentConfig = iptvRepository.observePersonalConfig().first()
            // Check legacy m3uUrl, multi-playlist entries, and Stalker portals
            val hasPlaylists = currentConfig.playlists.any { it.m3uUrl.isNotBlank() && it.enabled }
            val hasStalker = currentConfig.stalkerPortals.any { it.portalUrl.isNotBlank() }
            if (currentConfig.m3uUrl.isBlank() && !hasStalker && !hasPlaylists &&
                iptvRepository.observeAddonLiveSources().first().isEmpty()) {
                return@launch
            }

            val runningJob = iptvLoadJob
            if (runningJob?.isActive == true) {
                if (!force) {
                    return@launch
                }
                runningJob.cancelAndJoin()
            }

            iptvLoadJob = launch {
            _uiState.value = _uiState.value.copy(isIptvLoading = true, iptvError = null)
            // When the user explicitly forces a refresh (Settings → Refresh
            // IPTV), nuke every IPTV-side cache before reloading so the
            // snapshot + warm-up below go all the way back to the provider.
            // Auto-triggered refreshes (force=false) keep their soft TTL
            // behavior.
            if (force) {
                runCatching { iptvRepository.purgeAllIptvSourceCaches(preserveLiveSnapshot = true) }
            }
            runCatching {
                val refreshPolicy = settingsIptvRefreshPolicy(force)
                val snapshot = iptvRepository.loadSnapshot(
                    forcePlaylistReload = refreshPolicy.forcePlaylistReload,
                    forceEpgReload = refreshPolicy.forceEpgReload,
                    allowNetworkEpgFetch = refreshPolicy.allowNetworkEpgFetch,
                    onProgress = { progress ->
                        // Reported from the loader's thread, so it must not overwrite what the main thread just set.
                        _uiState.update {
                            it.copy(
                                isIptvLoading = true,
                                iptvProgressText = progress.message,
                                iptvProgressPercent = progress.percent ?: it.iptvProgressPercent
                            )
                        }
                    }
                )
                // Totals come from the snapshot's full-catalog counters: on large
                // lists snapshot.channels/nowNext are memory-capped windows, so
                // counting them would report e.g. "240 channels" for a 50k list.
                val totalChannels = snapshot.totalChannelCount
                    .takeIf { it > 0 } ?: snapshot.channels.size
                val epgCovered = if (snapshot.epgCoveredCount >= 0) {
                    snapshot.epgCoveredCount
                } else {
                    snapshot.channels.count { channel ->
                        val item = snapshot.nowNext[channel.id]
                        item != null && (
                            item.now != null ||
                                item.next != null ||
                                item.later != null ||
                                item.upcoming.isNotEmpty() ||
                                item.recent.isNotEmpty()
                            )
                    }
                }
                val epgMissing = (totalChannels - epgCovered).coerceAtLeast(0)
                val epgStatus: SettingsMessage? = when {
                    snapshot.channels.isEmpty() -> null
                    epgCovered > 0 -> SettingsMessage.Res(
                        R.string.settings_iptv_epg_matched,
                        listOf(epgCovered, epgMissing)
                    )
                    else -> SettingsMessage.Res(R.string.settings_iptv_epg_none)
                }
                val channelCount = totalChannels
                val loadedMsg = when {
                    configured && epgStatus != null -> SettingsMessage.Res(
                        R.string.settings_iptv_connected_channels_epg,
                        listOf(channelCount, epgStatus)
                    )
                    configured -> SettingsMessage.Res(
                        R.string.settings_iptv_connected_channels,
                        listOf(channelCount)
                    )
                    epgStatus != null -> SettingsMessage.Res(
                        R.string.settings_iptv_refreshed_channels_epg,
                        listOf(channelCount, epgStatus)
                    )
                    else -> SettingsMessage.Res(
                        R.string.settings_iptv_refreshed_channels,
                        listOf(channelCount)
                    )
                }
                val doneMsg = snapshot.epgWarning?.let { SettingsMessage.Raw(it) } ?: loadedMsg
                _uiState.value = _uiState.value.copy(
                    isIptvLoading = false,
                    iptvChannelCount = totalChannels,
                    iptvError = null,
                    iptvStatusMessage = doneMsg,
                    iptvStatusType = if (snapshot.epgWarning != null) ToastType.INFO else ToastType.SUCCESS,
                    iptvProgressText = context.getString(R.string.done),
                    iptvProgressPercent = 100,
                    toastMessage = if (showToast) {
                        SettingsMessage.Res(
                            if (configured) {
                                R.string.settings_iptv_configured_toast
                            } else {
                                R.string.settings_iptv_refreshed_toast
                            },
                            listOf(channelCount)
                        )
                    } else _uiState.value.toastMessage,
                    toastType = if (showToast) ToastType.SUCCESS else _uiState.value.toastType
                )
                launch {
                    runCatching { iptvRepository.warmVodCachesIfPossible() }
                }
            }.onFailure { error ->
                if (error is CancellationException) {
                    return@onFailure
                }
                val failMessage = SettingsMessage.Res(
                    if (configured) {
                        R.string.settings_iptv_load_failed
                    } else {
                        R.string.settings_iptv_refresh_failed
                    }
                )
                val failDetail = error.message.orMessage(failMessage)
                _uiState.value = _uiState.value.copy(
                    isIptvLoading = false,
                    iptvError = failDetail,
                    iptvStatusMessage = failDetail,
                    iptvStatusType = ToastType.ERROR,
                    iptvProgressText = null,
                    iptvProgressPercent = 0,
                    toastMessage = if (showToast) failMessage else _uiState.value.toastMessage,
                    toastType = if (showToast) ToastType.ERROR else _uiState.value.toastType
                )
            }
            }.also { job ->
                job.invokeOnCompletion {
                    if (iptvLoadJob === job) {
                        iptvLoadJob = null
                    }
                }
            }
        }
    }

    fun setIptvStartLastChannel(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(iptvStartLastChannel = enabled)
        viewModelScope.launch {
            // Survives leaving Settings right after the tap (viewModelScope is cancelled then).
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { iptvRepository.setStartLastChannel(enabled) }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setIptvMergeSourceChannels(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(iptvMergeSourceChannels = enabled)
        viewModelScope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { iptvRepository.setMergeSourceChannels(enabled) }
        }
    }

    fun setIptvSortOrder(mode: String) {
        val normalized = normalizeIptvSortOrder(mode)
        _uiState.value = _uiState.value.copy(iptvSortOrder = normalized)
        viewModelScope.launch {
            // Survives leaving Settings right after the tap (viewModelScope is cancelled then).
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { iptvRepository.saveSortOrder(normalized) }
            syncLocalStateToCloud(silent = true)
        }
    }

    private val _iptvDeleteRequest = MutableStateFlow<IptvDeleteRequest?>(null)
    internal val iptvDeleteRequest: StateFlow<IptvDeleteRequest?> = _iptvDeleteRequest.asStateFlow()

    internal fun askIptvDelete(request: IptvDeleteRequest) {
        if (!canManage("connections")) return
        val state = _uiState.value
        val nothingToDelete = request.isEmpty ||
            (request.everything && state.iptvPlaylists.isEmpty() && state.iptvStalkerPortals.isEmpty())
        if (nothingToDelete) return
        _iptvDeleteRequest.value = request
    }

    fun cancelIptvDelete() {
        _iptvDeleteRequest.value = null
    }

    fun confirmIptvDelete() {
        val request = _iptvDeleteRequest.value ?: return
        _iptvDeleteRequest.value = null
        if (request.everything) {
            clearIptvConfig()
            return
        }
        if (request.playlistIds.isNotEmpty()) removeIptvPlaylists(request.playlistIds)
        if (request.portalIds.size == 1) onRemoveStalkerPortal(request.portalIds.first())
        else if (request.portalIds.isNotEmpty()) removeStalkerPortals(request.portalIds)
    }

    private fun clearIptvConfig() {
        if (!canManage("connections")) return
        viewModelScope.launch {
            iptvLoadJob?.cancel()
            iptvRepository.clearConfig()
            _uiState.value = _uiState.value.copy(
                isIptvLoading = false,
                iptvChannelCount = 0,
                iptvError = null,
                iptvStatusMessage = SettingsMessage.Res(R.string.settings_iptv_config_removed),
                iptvStatusType = ToastType.SUCCESS,
                iptvProgressText = null,
                iptvProgressPercent = 0,
                toastMessage = SettingsMessage.Res(R.string.settings_iptv_config_removed),
                toastType = ToastType.SUCCESS
            )
            syncLocalStateToCloud(silent = true)
        }
    }

    fun removeAddon(addonId: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamRepository.removeAddon(addonId)
            val addonsAfterRemove = streamRepository.installedAddons.first()
            runCatching {
                catalogRepository.syncAddonCatalogs(addonsAfterRemove)
            }
            syncLocalStateToCloud(silent = true)
        }
    }

    fun setTorrServerBaseUrl(url: String) {
        if (!canManage("connections")) return
        viewModelScope.launch {
            streamRepository.setTorrServerBaseUrl(url)
            syncLocalStateToCloud(silent = true)
        }
    }

    fun startCloudAuth() {
        if (_uiState.value.isLoggedIn || _uiState.value.isCloudAuthWorking) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isCloudAuthWorking = true)
            ensureCloudAuthSession(startPolling = true)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        isCloudAuthWorking = false,
                        showCloudPairDialog = true,
                        cloudUserCode = cloudUserCode,
                        cloudVerificationUrl = cloudVerificationUrl
                    )
                }
                .onFailure { error ->
                    clearCloudAuthSession()
                    _uiState.value = _uiState.value.copy(
                        isCloudAuthWorking = false,
                        toastMessage = error.message.orMessage(
                            SettingsMessage.Res(R.string.cloud_login_failed_start)
                        ),
                        toastType = ToastType.ERROR
                    )
                }
        }
    }

    fun cancelCloudAuth() {
        clearCloudAuthSession()
        _uiState.value = _uiState.value.copy(
            showCloudPairDialog = false,
            cloudUserCode = null,
            cloudVerificationUrl = null,
            showCloudEmailPasswordDialog = false,
            isCloudAuthWorking = false
        )
    }

    fun openCloudEmailPasswordDialog() {
        if (_uiState.value.isLoggedIn) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                showCloudPairDialog = false,
                showCloudEmailPasswordDialog = false,
                isCloudAuthWorking = true
            )
            ensureCloudAuthSession(startPolling = false)
                .onSuccess {
                    _uiState.value = _uiState.value.copy(
                        showCloudPairDialog = false,
                        showCloudEmailPasswordDialog = true,
                        isCloudAuthWorking = false
                    )
                }
                .onFailure { error ->
                    clearCloudAuthSession()
                    _uiState.value = _uiState.value.copy(
                        showCloudEmailPasswordDialog = false,
                        isCloudAuthWorking = false,
                        toastMessage = error.message.orMessage(
                            SettingsMessage.Res(R.string.cloud_signin_failed_start)
                        ),
                        toastType = ToastType.ERROR
                    )
                }
        }
    }

    fun closeCloudEmailPasswordDialog() {
        _uiState.value = _uiState.value.copy(showCloudEmailPasswordDialog = false)
    }

    fun completeCloudAuthWithEmailPassword(
        email: String,
        password: String,
        createAccount: Boolean
    ) {
        val trimmedEmail = AuthEmailValidator.normalize(email)
        AuthEmailValidator.validate(trimmedEmail, rejectDisposable = createAccount)?.let { messageRes ->
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(messageRes),
                toastType = ToastType.ERROR
            )
            return
        }
        if (password.isBlank()) {
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_cloud_password_required),
                toastType = ToastType.ERROR
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isCloudAuthWorking = true)
            val sessionReady = ensureCloudAuthSession(startPolling = false)
            if (sessionReady.isFailure) {
                clearCloudAuthSession()
                _uiState.value = _uiState.value.copy(
                    toastMessage = sessionReady.exceptionOrNull()?.message.orMessage(
                        SettingsMessage.Res(R.string.cloud_signin_could_not_start)
                    ),
                    toastType = ToastType.ERROR,
                    isCloudAuthWorking = false
                )
                return@launch
            }

            val userCode = cloudUserCode
            if (userCode.isNullOrBlank()) {
                clearCloudAuthSession()
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_cloud_session_unavailable),
                    toastType = ToastType.ERROR,
                    isCloudAuthWorking = false
                )
                return@launch
            }

            tvDeviceAuthRepository.completeWithEmailPassword(
                userCode = userCode,
                email = trimmedEmail,
                password = password,
                intent = if (createAccount) "signup" else "signin"
            ).onSuccess {
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_waiting_for_approval),
                    toastType = ToastType.INFO,
                    showCloudEmailPasswordDialog = false,
                    isCloudAuthWorking = true
                )
                startCloudPolling()
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    toastMessage = error.message.orMessage(
                        SettingsMessage.Res(R.string.tv_link_failed)
                    ),
                    toastType = ToastType.ERROR,
                    isCloudAuthWorking = false
                )
            }
        }
    }

    private fun startCloudPolling() {
        val deviceCode = cloudDeviceCode ?: return
        cloudPollingJob?.cancel()
        cloudPollingJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isCloudAuthWorking = true)

            val now = System.currentTimeMillis()
            val intervalMs = cloudPollIntervalMs.coerceIn(500L, 3_000L)
            val hardDeadline = now + 10 * 60_000L // never poll longer than 10 minutes
            val deadline = listOf(
                cloudExpiresAtMs.takeIf { it > 0L } ?: (now + 60_000L),
                hardDeadline
            ).minOrNull() ?: hardDeadline

            while (System.currentTimeMillis() < deadline) {
                val status = tvDeviceAuthRepository.pollStatus(deviceCode).getOrNull()
                when (status?.status) {
                    TvDeviceAuthStatusType.PENDING -> Unit
                    TvDeviceAuthStatusType.APPROVED -> {
                        val access = status.accessToken
                        val refresh = status.refreshToken
                        if (access.isNullOrBlank() || refresh.isNullOrBlank()) {
                            _uiState.value = _uiState.value.copy(
                                isCloudAuthWorking = false,
                                toastMessage = status.message.orMessage(
                                    SettingsMessage.Res(R.string.tv_link_approved_no_tokens)
                                ),
                                toastType = ToastType.ERROR
                            )
                            return@launch
                        }

                        val tokenImport = authRepository.signInWithSessionTokens(access, refresh)
                        if (tokenImport.isSuccess) {
                            // TV auth previously stopped at token import, relying only on
                            // auth-state observation for restore. On slower networks/session
                            // propagation this could fail once and never retry, leaving a
                            // freshly signed-in device with empty addons/settings/CW.
                            // Now with timeout protection and retry.
                            var restoreResult = withTimeoutOrNull(15_000L) {
                                restoreCloudStateToLocalInternal(
                                    silent = true,
                                    pushPendingLocalFirst = false
                                )
                            } ?: CloudRestoreResult.FAILED
                            if (restoreResult == CloudRestoreResult.FAILED) {
                                delay(1200)
                                restoreResult = withTimeoutOrNull(15_000L) {
                                    restoreCloudStateToLocalInternal(
                                        silent = true,
                                        pushPendingLocalFirst = false
                                    )
                                } ?: CloudRestoreResult.FAILED
                            }

                            clearCloudAuthSession(cancelPolling = false)
                            pendingProfileSwitchAfterCloudLogin = false
                            _uiState.value = _uiState.value.copy(
                                isCloudAuthWorking = false,
                                showCloudPairDialog = false,
                                showCloudEmailPasswordDialog = false,
                                cloudUserCode = null,
                                cloudVerificationUrl = null,
                                shouldSwitchProfile = true,
                                toastMessage = SettingsMessage.Res(
                                    when (restoreResult) {
                                        CloudRestoreResult.RESTORED -> R.string.settings_cloud_signed_in_restored
                                        CloudRestoreResult.NO_BACKUP -> R.string.settings_cloud_signed_in
                                        CloudRestoreResult.FAILED -> R.string.settings_cloud_signed_in_restore_failed
                                    }
                                ),
                                toastType = when (restoreResult) {
                                    CloudRestoreResult.FAILED -> ToastType.ERROR
                                    else -> ToastType.SUCCESS
                                }
                            )
                            return@launch
                        } else {
                            _uiState.value = _uiState.value.copy(
                                isCloudAuthWorking = false,
                                toastMessage = tokenImport.exceptionOrNull()?.message.orMessage(
                                    SettingsMessage.Res(R.string.cloud_failed_import_tokens)
                                ),
                                toastType = ToastType.ERROR
                            )
                            return@launch
                        }
                    }
                    TvDeviceAuthStatusType.EXPIRED -> {
                        _uiState.value = _uiState.value.copy(
                            isCloudAuthWorking = false,
                            showCloudPairDialog = false,
                            showCloudEmailPasswordDialog = false,
                            cloudUserCode = null,
                            cloudVerificationUrl = null,
                            toastMessage = status.message.orMessage(
                                SettingsMessage.Res(R.string.cloud_signin_expired)
                            ),
                            toastType = ToastType.ERROR
                        )
                        clearCloudAuthSession(cancelPolling = false)
                        return@launch
                    }
                    TvDeviceAuthStatusType.ERROR -> {
                        _uiState.value = _uiState.value.copy(
                            isCloudAuthWorking = false,
                            toastMessage = status.message.orMessage(
                                SettingsMessage.Res(R.string.cloud_signin_failed)
                            ),
                            toastType = ToastType.ERROR
                        )
                        return@launch
                    }
                    else -> Unit
                }
                delay(intervalMs)
            }

            _uiState.value = _uiState.value.copy(
                isCloudAuthWorking = false,
                toastMessage = SettingsMessage.Res(R.string.settings_cloud_signin_incomplete),
                toastType = ToastType.ERROR
            )
            clearCloudAuthSession(cancelPolling = false)
        }
    }

    private fun hasActiveCloudAuthSession(): Boolean {
        val hasCodes = !cloudDeviceCode.isNullOrBlank() && !cloudUserCode.isNullOrBlank()
        if (!hasCodes) return false
        return cloudExpiresAtMs <= 0L || System.currentTimeMillis() < cloudExpiresAtMs
    }

    private fun applyCloudAuthSession(session: TvDeviceAuthSession) {
        cloudDeviceCode = session.deviceCode
        cloudUserCode = session.userCode
        cloudVerificationUrl = session.verificationUrl
        cloudPollIntervalMs = (session.intervalSeconds.coerceIn(1, 10) * 1000L)
        cloudExpiresAtMs = System.currentTimeMillis() + (session.expiresInSeconds.coerceAtLeast(30) * 1000L)
    }

    private fun clearCloudAuthSession(cancelPolling: Boolean = true) {
        cloudDeviceCode = null
        cloudUserCode = null
        cloudVerificationUrl = null
        cloudPollIntervalMs = 800L
        cloudExpiresAtMs = 0L
        if (cancelPolling) {
            cloudPollingJob?.cancel()
        }
        cloudPollingJob = null
    }

    private suspend fun ensureCloudAuthSession(startPolling: Boolean): Result<Unit> {
        if (hasActiveCloudAuthSession()) {
            if (startPolling && cloudPollingJob?.isActive != true) {
                startCloudPolling()
            }
            return Result.success(Unit)
        }

        clearCloudAuthSession()
        return tvDeviceAuthRepository.startSession().map { session ->
            applyCloudAuthSession(session)
            if (startPolling) {
                startCloudPolling()
            }
        }
    }

    fun connectHomeServer(serverUrl: String, username: String, password: String, displayName: String = "") {
        if (!canManage("connections")) return
        if (_uiState.value.isHomeServerConnecting) return
        viewModelScope.launch {
            cancelPlexHomeServerAuth(updateState = false)
            _uiState.value = _uiState.value.copy(
                isHomeServerConnecting = true,
                homeServerError = null,
                toastMessage = SettingsMessage.Res(R.string.settings_homeserver_connecting),
                toastType = ToastType.INFO
            )
            val result = homeServerRepository.connect(serverUrl, username, password, displayName)
            result.onSuccess { connection ->
                val connections = homeServerRepository.personalConnections.first()
                _uiState.value = _uiState.value.copy(
                    isHomeServerConnecting = false,
                    homeServerConnection = connection,
                    homeServerConnections = connections,
                    homeServerError = null,
                    toastMessage = SettingsMessage.Res(R.string.settings_homeserver_connected),
                    toastType = ToastType.SUCCESS
                )
                syncLocalStateToCloud(silent = true)
                // Catalog enumeration is not part of signing in and can involve other servers.
                try {
                    syncHomeServerCatalogsFromConnections()
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    android.util.Log.w("SettingsViewModel", "Home server connected; catalog discovery deferred")
                }
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    isHomeServerConnecting = false,
                    homeServerError = error.message.orMessage(
                        SettingsMessage.Res(R.string.homeserver_connection_failed)
                    ),
                    toastMessage = error.message.orMessage(
                        SettingsMessage.Res(R.string.homeserver_connection_failed)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun startPlexHomeServerAuth(serverUrl: String, displayName: String = "") {
        if (!canManage("connections")) return
        if (_uiState.value.isHomeServerConnecting || _uiState.value.isPlexHomeServerPolling) return
        val trimmedUrl = serverUrl.trim()

        viewModelScope.launch {
            cancelPlexHomeServerAuth(updateState = false)
            plexHomeServerUrl = trimmedUrl
            plexHomeServerDisplayName = displayName.trim()
            _uiState.value = _uiState.value.copy(
                isHomeServerConnecting = true,
                homeServerError = null,
                plexHomeServerAuth = null,
                isPlexHomeServerPolling = false,
                toastMessage = SettingsMessage.Res(R.string.settings_homeserver_code_starting),
                toastType = ToastType.INFO
            )
            val result = homeServerRepository.startHomeServerCodeAuth(trimmedUrl)
            result.onSuccess { session ->
                _uiState.value = _uiState.value.copy(
                    isHomeServerConnecting = false,
                    plexHomeServerAuth = session,
                    isPlexHomeServerPolling = true,
                    homeServerError = null,
                    toastMessage = SettingsMessage.Res(R.string.settings_homeserver_enter_code),
                    toastType = ToastType.INFO
                )
                startPlexHomeServerPolling(trimmedUrl, session)
            }.onFailure { error ->
                plexHomeServerUrl = null
                plexHomeServerDisplayName = null
                _uiState.value = _uiState.value.copy(
                    isHomeServerConnecting = false,
                    plexHomeServerAuth = null,
                    isPlexHomeServerPolling = false,
                    homeServerError = error.message.orMessage(
                        SettingsMessage.Res(R.string.homeserver_code_signin_failed)
                    ),
                    toastMessage = error.message.orMessage(
                        SettingsMessage.Res(R.string.homeserver_code_signin_failed)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    private fun startPlexHomeServerPolling(serverUrl: String, session: PlexPinAuthSession) {
        plexHomeServerPollingJob?.cancel()
        plexHomeServerPollingJob = viewModelScope.launch {
            val deadline = System.currentTimeMillis() + (session.expiresIn.coerceIn(60, 900) * 1000L)
            var lastFailure: String? = null
            while (System.currentTimeMillis() < deadline) {
                delay(session.interval.coerceIn(2, 15) * 1000L)
                val connectionResult = homeServerRepository.pollHomeServerCodeAuth(
                    session = session,
                    preferredServerUrl = serverUrl,
                    displayName = plexHomeServerDisplayName.orEmpty()
                )
                val connection = connectionResult.getOrElse { error ->
                    lastFailure = error.message
                    null
                }
                if (connection == null) {
                    continue
                }

                _uiState.value = _uiState.value.copy(
                    isHomeServerConnecting = true,
                    toastMessage = SettingsMessage.Res(R.string.settings_homeserver_connecting_server),
                    toastType = ToastType.INFO
                )
                runCatching {
                    syncHomeServerCatalogsFromConnections()
                    val connections = homeServerRepository.personalConnections.first()
                    plexHomeServerUrl = null
                    plexHomeServerDisplayName = null
                    _uiState.value = _uiState.value.copy(
                        isHomeServerConnecting = false,
                        homeServerConnection = connection,
                        homeServerConnections = connections,
                        plexHomeServerAuth = null,
                        isPlexHomeServerPolling = false,
                        homeServerError = null,
                        toastMessage = SettingsMessage.Res(R.string.settings_homeserver_server_connected),
                        toastType = ToastType.SUCCESS
                    )
                    syncLocalStateToCloud(silent = true)
                    return@launch
                }.onFailure { error ->
                    plexHomeServerUrl = null
                    plexHomeServerDisplayName = null
                    _uiState.value = _uiState.value.copy(
                        isHomeServerConnecting = false,
                        plexHomeServerAuth = null,
                        isPlexHomeServerPolling = false,
                        homeServerError = error.message.orMessage(
                            SettingsMessage.Res(R.string.homeserver_server_connection_failed)
                        ),
                        toastMessage = error.message.orMessage(
                            SettingsMessage.Res(R.string.homeserver_server_connection_failed)
                        ),
                        toastType = ToastType.ERROR
                    )
                    return@launch
                }
            }

            plexHomeServerUrl = null
            plexHomeServerDisplayName = null
            _uiState.value = _uiState.value.copy(
                isHomeServerConnecting = false,
                plexHomeServerAuth = null,
                isPlexHomeServerPolling = false,
                homeServerError = lastFailure.orMessage(
                    SettingsMessage.Res(R.string.settings_homeserver_code_expired)
                ),
                toastMessage = lastFailure.orMessage(
                    SettingsMessage.Res(R.string.settings_homeserver_code_expired)
                ),
                toastType = ToastType.ERROR
            )
        }
    }

    fun cancelPlexHomeServerAuth(updateState: Boolean = true) {
        plexHomeServerPollingJob?.cancel()
        plexHomeServerPollingJob = null
        plexHomeServerUrl = null
        plexHomeServerDisplayName = null
        if (updateState) {
            _uiState.value = _uiState.value.copy(
                isHomeServerConnecting = false,
                plexHomeServerAuth = null,
                isPlexHomeServerPolling = false
            )
        }
    }

    fun testHomeServerConnection() {
        if (_uiState.value.isHomeServerConnecting) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isHomeServerConnecting = true,
                homeServerError = null
            )
            val result = homeServerRepository.testConnections()
            result.onSuccess { test ->
                syncHomeServerCatalogsFromConnections()
                val failure = test.failed.map { failed ->
                    failed.reason?.let { SettingsMessage.Res(it.messageRes, listOf(failed.serverName)) }
                        ?: SettingsMessage.Raw("${failed.serverName}: ${failed.message}")
                }.reduceOrNull<SettingsMessage, SettingsMessage> { first, next ->
                    SettingsMessage.Res(R.string.homeserver_problem_lines, listOf(first, next))
                }
                _uiState.value = _uiState.value.copy(
                    isHomeServerConnecting = false,
                    homeServerConnection = test.connections.firstOrNull(),
                    homeServerConnections = test.connections,
                    homeServerError = failure,
                    toastMessage = failure ?: SettingsMessage.Res(R.string.settings_homeserver_reachable),
                    toastType = if (failure == null) ToastType.SUCCESS else ToastType.ERROR
                )
                syncLocalStateToCloud(silent = true)
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(
                    isHomeServerConnecting = false,
                    homeServerError = error.message.orMessage(
                        SettingsMessage.Res(R.string.homeserver_test_failed)
                    ),
                    toastMessage = error.message.orMessage(
                        SettingsMessage.Res(R.string.homeserver_test_failed)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun disconnectHomeServer() {
        if (!canManage("connections")) return
        viewModelScope.launch {
            cancelPlexHomeServerAuth(updateState = false)
            homeServerRepository.disconnect()
            catalogRepository.syncHomeServerCatalogs(emptyList())
            _uiState.value = _uiState.value.copy(
                homeServerConnection = null,
                homeServerConnections = emptyList(),
                plexHomeServerAuth = null,
                isPlexHomeServerPolling = false,
                homeServerError = null,
                toastMessage = SettingsMessage.Res(R.string.settings_homeserver_disconnected),
                toastType = ToastType.INFO
            )
            syncLocalStateToCloud(silent = true)
        }
    }

    private suspend fun syncHomeServerCatalogsFromConnections() {
        val candidates = homeServerRepository.getCatalogCandidates()
        catalogRepository.syncHomeServerCatalogs(candidates)
    }

    fun syncLocalStateToCloud(silent: Boolean = false, force: Boolean = false) {
        if (!force && !_uiState.value.isLoggedIn) return
        if (silent && !force) settingsCloudSyncJob?.cancel()
        val job = viewModelScope.launch {
            if (!ensureCloudSyncSession()) return@launch
            if (force) {
                cloudSyncRepository.markLocalStateDirtyNow()
            } else {
                cloudSyncRepository.markLocalStateDirty()
            }
            if (!force) {
                delay(350)
            }
            var result = cloudSyncRepository.pushToCloud(force = force, skipIfUnchanged = !force)
            if (result.isFailure) {
                delay(1200)
                result = cloudSyncRepository.pushToCloud(force = force, skipIfUnchanged = !force)
            }

            if (!silent && result.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    toastMessage = SettingsMessage.Res(R.string.settings_cloud_sync_complete),
                    toastType = ToastType.SUCCESS
                )
            } else if (!silent && result.isFailure) {
                _uiState.value = _uiState.value.copy(
                    toastMessage = result.exceptionOrNull()?.message.orMessage(
                        SettingsMessage.Res(R.string.cloud_sync_failed)
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
        if (silent && !force) settingsCloudSyncJob = job
    }

    fun syncCloudStateToLocal(silent: Boolean = false) {
        if (!_uiState.value.isLoggedIn) return
        viewModelScope.launch {
            restoreCloudStateToLocalInternal(silent = silent)
        }
    }

    fun forceCloudSyncNow() {
        if (_uiState.value.isForceCloudSyncing) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isForceCloudSyncing = true,
                lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_upload_starting_status),
                toastMessage = SettingsMessage.Res(R.string.settings_cloud_force_sync_toast),
                toastType = ToastType.INFO
            )

            if (!ensureCloudSyncSession()) {
                _uiState.value = _uiState.value.copy(
                    isForceCloudSyncing = false,
                    lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_session_expired_sync_status),
                    toastMessage = SettingsMessage.Res(R.string.settings_cloud_session_expired_sync_toast),
                    toastType = ToastType.INFO
                )
                return@launch
            }

            // Push local state first (30s timeout), then pull remote state so this device ends
            // with the server-authoritative snapshot after upload.
            cloudSyncRepository.markLocalStateDirtyNow()
            var pushResult = withTimeoutOrNull(30_000L) {
                cloudSyncRepository.pushLocalSnapshotToCloud()
            }
            if (pushResult == null) {
                _uiState.value = _uiState.value.copy(
                    isForceCloudSyncing = false,
                    lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_upload_timeout_status),
                    toastMessage = SettingsMessage.Res(R.string.settings_cloud_upload_timeout_toast),
                    toastType = ToastType.ERROR
                )
                return@launch
            }
            if (pushResult.isFailure) {
                delay(1200)
                pushResult = withTimeoutOrNull(30_000L) {
                    cloudSyncRepository.pushLocalSnapshotToCloud()
                }
            }
            if (pushResult == null || pushResult.isFailure) {
                val uploadErrorText = pushResult?.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                val uploadError = uploadErrorText.orMessage(
                    SettingsMessage.Res(R.string.cloud_sync_failed_upload)
                )
                _uiState.value = _uiState.value.copy(
                    isForceCloudSyncing = false,
                    lastCloudSyncStatus = SettingsMessage.Res(
                        R.string.settings_cloud_upload_failed_status,
                        listOf(
                            uploadErrorText?.take(120).orMessage(
                                SettingsMessage.Res(R.string.cloud_sync_failed_upload)
                            )
                        )
                    ),
                    toastMessage = uploadError,
                    toastType = ToastType.ERROR
                )
                return@launch
            }

            // Pull from cloud with timeout and single retry on failure
            var restoreResult = withTimeoutOrNull(30_000L) {
                restoreCloudStateToLocalInternal(
                    silent = true,
                    pushPendingLocalFirst = false
                )
            } ?: CloudRestoreResult.FAILED

            if (restoreResult == CloudRestoreResult.FAILED) {
                delay(1200)
                restoreResult = withTimeoutOrNull(30_000L) {
                    restoreCloudStateToLocalInternal(
                        silent = true,
                        pushPendingLocalFirst = false
                    )
                } ?: CloudRestoreResult.FAILED
            }

            _uiState.value = _uiState.value.copy(
                isForceCloudSyncing = false,
                lastCloudSyncStatus = SettingsMessage.Res(
                    when (restoreResult) {
                        CloudRestoreResult.RESTORED -> R.string.settings_cloud_sync_verified_status
                        CloudRestoreResult.NO_BACKUP -> R.string.settings_cloud_sync_no_restore_status
                        CloudRestoreResult.FAILED -> R.string.settings_cloud_sync_restore_failed_status
                    }
                ),
                toastMessage = SettingsMessage.Res(
                    when (restoreResult) {
                        CloudRestoreResult.RESTORED -> R.string.settings_cloud_sync_complete
                        CloudRestoreResult.NO_BACKUP -> R.string.settings_cloud_sync_complete_no_backup_toast
                        CloudRestoreResult.FAILED -> R.string.settings_cloud_sync_restore_failed_status
                    }
                ),
                toastType = if (restoreResult == CloudRestoreResult.FAILED) {
                    ToastType.ERROR
                } else {
                    ToastType.SUCCESS
                }
            )
        }
    }

    fun forceCloudPushOnly() {
        if (_uiState.value.isForceCloudSyncing) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isForceCloudSyncing = true,
                lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_push_status_uploading),
                toastMessage = SettingsMessage.Res(R.string.settings_cloud_push_toast_uploading),
                toastType = ToastType.INFO
            )

            if (!ensureCloudSyncSession()) {
                _uiState.value = _uiState.value.copy(
                    isForceCloudSyncing = false,
                    lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_session_expired_status),
                    toastMessage = SettingsMessage.Res(R.string.settings_cloud_session_expired_push_toast),
                    toastType = ToastType.INFO
                )
                return@launch
            }

            cloudSyncRepository.markLocalStateDirtyNow()
            val pushResult = withTimeoutOrNull(30_000L) {
                cloudSyncRepository.pushLocalSnapshotToCloud()
            }

            if (pushResult == null || pushResult.isFailure) {
                val uploadErrorText = pushResult?.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                val uploadError = uploadErrorText.orMessage(
                    SettingsMessage.Res(R.string.settings_cloud_pull_upload_error_default)
                )
                _uiState.value = _uiState.value.copy(
                    isForceCloudSyncing = false,
                    lastCloudSyncStatus = SettingsMessage.Res(
                        R.string.settings_cloud_push_failed_status,
                        listOf(
                            uploadErrorText?.take(120).orMessage(
                                SettingsMessage.Res(R.string.settings_cloud_pull_upload_error_default)
                            )
                        )
                    ),
                    toastMessage = uploadError,
                    toastType = ToastType.ERROR
                )
            } else {
                _uiState.value = _uiState.value.copy(
                    isForceCloudSyncing = false,
                    lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_push_success_status),
                    toastMessage = SettingsMessage.Res(R.string.settings_cloud_push_success_toast),
                    toastType = ToastType.SUCCESS
                )
            }
        }
    }

    fun forceCloudPullOnly() {
        if (_uiState.value.isForceCloudSyncing) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isForceCloudSyncing = true,
                lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_pull_status_pulling),
                toastMessage = SettingsMessage.Res(R.string.settings_cloud_pull_toast_pulling),
                toastType = ToastType.INFO
            )

            if (!ensureCloudSyncSession()) {
                _uiState.value = _uiState.value.copy(
                    isForceCloudSyncing = false,
                    lastCloudSyncStatus = SettingsMessage.Res(R.string.settings_cloud_session_expired_status),
                    toastMessage = SettingsMessage.Res(R.string.settings_cloud_session_expired_pull_toast),
                    toastType = ToastType.INFO
                )
                return@launch
            }

            val restoreResult = withTimeoutOrNull(30_000L) {
                restoreCloudStateToLocalInternal(
                    silent = true,
                    pushPendingLocalFirst = false
                )
            } ?: CloudRestoreResult.FAILED

            _uiState.value = _uiState.value.copy(
                isForceCloudSyncing = false,
                lastCloudSyncStatus = SettingsMessage.Res(
                    when (restoreResult) {
                        CloudRestoreResult.RESTORED -> R.string.settings_cloud_pull_restored_status
                        CloudRestoreResult.NO_BACKUP -> R.string.settings_cloud_pull_no_backup_status
                        CloudRestoreResult.FAILED -> R.string.settings_cloud_pull_failed_status
                    }
                ),
                toastMessage = SettingsMessage.Res(
                    when (restoreResult) {
                        CloudRestoreResult.RESTORED -> R.string.settings_cloud_pull_restored_toast
                        CloudRestoreResult.NO_BACKUP -> R.string.settings_cloud_pull_no_backup_toast
                        CloudRestoreResult.FAILED -> R.string.settings_cloud_pull_failed_status
                    }
                ),
                toastType = if (restoreResult == CloudRestoreResult.FAILED) ToastType.ERROR else ToastType.SUCCESS
            )
        }
    }

    private suspend fun ensureCloudSyncSession(): Boolean {
        if (authRepository.hasValidCloudSyncSession()) {
            return true
        }
        if (authRepository.getCurrentUserIdForSync().isNullOrBlank()) {
            authRepository.checkAuthState()
        }
        return authRepository.hasValidCloudSyncSession()
    }

    private suspend fun restoreCloudStateToLocalInternal(
        silent: Boolean,
        pushPendingLocalFirst: Boolean = true
    ): CloudRestoreResult {
        return when (cloudSyncRepository.pullFromCloud(pushPendingLocalFirst = pushPendingLocalFirst)) {
            CloudSyncRepository.RestoreResult.RESTORED -> {
                loadSettings()
                runCatching { launcherContinueWatchingRepository.refreshForCurrentProfile() }
                if (!silent) {
                    _uiState.value = _uiState.value.copy(
                        toastMessage = SettingsMessage.Res(R.string.settings_cloud_restore_complete),
                        toastType = ToastType.SUCCESS
                    )
                }
                CloudRestoreResult.RESTORED
            }
            CloudSyncRepository.RestoreResult.NO_BACKUP -> {
                if (!silent) {
                    _uiState.value = _uiState.value.copy(
                        toastMessage = SettingsMessage.Res(R.string.settings_cloud_pull_no_backup_toast),
                        toastType = ToastType.INFO
                    )
                }
                CloudRestoreResult.NO_BACKUP
            }
            CloudSyncRepository.RestoreResult.FAILED -> {
                if (!silent) {
                    _uiState.value = _uiState.value.copy(
                        toastMessage = SettingsMessage.Res(R.string.settings_cloud_restore_failed),
                        toastType = ToastType.ERROR
                    )
                }
                CloudRestoreResult.FAILED
            }
        }
    }

    fun onCloudProfileSwitchHandled() {
        if (_uiState.value.shouldSwitchProfile) {
            _uiState.value = _uiState.value.copy(shouldSwitchProfile = false)
        }
    }

    fun checkForAppUpdates(force: Boolean, showNoUpdateFeedback: Boolean) {
        if (!appUpdateRepository.supportsSelfUpdate()) {
            _uiState.value = _uiState.value.copy(showAppUpdateDialog = force)
            return
        }

        viewModelScope.launch {
            updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.Checking)
            val result = appUpdateRepository.getLatestUpdate()
            updatePreferences.setLastCheckAtMs(System.currentTimeMillis())

            result.onSuccess { update ->
                val localVer = appUpdateRepository.getInstalledVersionName()
                val isNewer = com.arflix.tv.updater.VersionUtils.isRemoteNewer(update.tag, localVer)

                if (isNewer) {
                    updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.UpdateAvailable(update))
                    // If force is true, we want to show the dialog even if ignored
                    if (force) {
                        _uiState.value = _uiState.value.copy(showAppUpdateDialog = true)
                    }
                } else {
                    if (showNoUpdateFeedback) {
                        _uiState.value = _uiState.value.copy(
                            toastMessage = SettingsMessage.Res(R.string.settings_update_already_latest),
                            toastType = ToastType.INFO
                        )
                    }
                    updateStatusManager.reset()
                }
            }.onFailure { error ->
                if (showNoUpdateFeedback) {
                    _uiState.value = _uiState.value.copy(
                        toastMessage = error.message.orMessage(
                            SettingsMessage.Res(R.string.update_check_failed)
                        ),
                        toastType = ToastType.ERROR
                    )
                }
                updateStatusManager.reset()
            }
        }
    }

    fun dismissAppUpdateDialog() {
        _uiState.value = _uiState.value.copy(showAppUpdateDialog = false, showUnknownSourcesDialog = false)
    }

    fun ignoreAppUpdate() {
        val currentStatus = updateStatusManager.status.value
        if (currentStatus is com.arflix.tv.updater.UpdateStatus.UpdateAvailable) {
            updateStatusManager.sessionIgnoredTag = currentStatus.update.tag
            viewModelScope.launch {
                updatePreferences.setIgnoredTag(currentStatus.update.tag)
            }
        }
        _uiState.value = _uiState.value.copy(showAppUpdateDialog = false)
        updateStatusManager.reset()
    }

    private var downloadJob: kotlinx.coroutines.Job? = null

    fun downloadAppUpdate() {
        val currentStatus = updateStatusManager.status.value
        val update = when (currentStatus) {
            is com.arflix.tv.updater.UpdateStatus.UpdateAvailable -> currentStatus.update
            is com.arflix.tv.updater.UpdateStatus.Failure -> currentStatus.update
            else -> return
        } ?: return

        if (!appUpdateRepository.supportsSelfUpdate()) return

        downloadJob = viewModelScope.launch {
            updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.Downloading(0f, update))

            val safeName = update.assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(File(context.cacheDir, "updates"), safeName)

            val result = withContext(Dispatchers.IO) {
                apkDownloader.download(update.assetUrl, dest) { downloaded, total ->
                    val progress = if (total != null && total > 0L) {
                        (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else null

                    updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.Downloading(progress, update))
                }
            }

            result.onSuccess { file ->
                updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.ReadyToInstall(file.absolutePath, update))
                installAppUpdateOrRequestPermission()
            }.onFailure { error ->
                updateStatusManager.updateStatus(
                    com.arflix.tv.updater.UpdateStatus.Failure(error.message ?: context.getString(R.string.update_download_failed), update)
                )
            }
        }
    }

    fun cancelDownloadAppUpdate() {
        downloadJob?.cancel()
        downloadJob = null
        val currentStatus = updateStatusManager.status.value
        if (currentStatus is com.arflix.tv.updater.UpdateStatus.Downloading) {
            updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.UpdateAvailable(currentStatus.update))
        }
    }

    fun installAppUpdateOrRequestPermission() {
        val (apkPath, update) = updateStatusManager.status.value.installableApk() ?: return
        val apkFile = File(apkPath)

        if (!apkFile.exists()) {
            updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.Failure("Downloaded file is missing", update))
            return
        }

        if (!ApkInstaller.canRequestPackageInstalls(context)) {
            _uiState.value = _uiState.value.copy(showUnknownSourcesDialog = true, showAppUpdateDialog = false)
            return
        }

        // Shows at once; checking the APK's signature reads the whole file, off the main thread.
        updateStatusManager.updateStatus(
            com.arflix.tv.updater.UpdateStatus.Installing(update, preparing = 0f, apkPath = apkPath)
        )
        viewModelScope.launch {
            val conflictMsg = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ApkInstaller.checkSignatureConflict(context, apkFile)
            }
            if (conflictMsg != null) {
                updateStatusManager.updateStatus(com.arflix.tv.updater.UpdateStatus.Failure(conflictMsg, update))
                return@launch
            }
            ApkInstaller.launchInstall(context, apkFile)
            updatePreferences.setIgnoredTag(update.tag)
        }
    }

    fun openUnknownSourcesSettings() {
        ApkInstaller.buildUnknownSourcesSettingsIntent(context)?.let { intent ->
            updateStatusManager.awaitInstallPermission()
            context.startActivity(intent)
        }
    }

    /**
     * Settings is back on screen: once ARVIO may install apps, continue the install instead of
     * leaving the permission dialog up for a second Install press.
     */
    fun continueInstallAfterPermission() {
        if (!updateStatusManager.takeInstallAfterPermission()) return
        if (!ApkInstaller.canRequestPackageInstalls(context)) return
        _uiState.value = _uiState.value.copy(showUnknownSourcesDialog = false, showAppUpdateDialog = true)
        installAppUpdateOrRequestPermission()
    }

    // ========== Trakt Authentication ==========

    fun startTraktAuth() {
        val current = _uiState.value
        if (current.isTraktAuthStarting || current.isTraktPolling) return

        traktStartupJob?.cancel()
        traktPollingJob?.cancel()
        traktStartupJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                traktCode = null,
                traktCodeExpiresAtMillis = null,
                traktAuthOutcome = null,
                isTraktAuthStarting = true,
                isTraktPolling = false,
                traktUsername = null,
                toastMessage = null
            )

            try {
                val deviceCode = withContext(Dispatchers.IO) {
                    traktRepository.getDeviceCode()
                }
                traktRepository.logout()
                _uiState.value = _uiState.value.copy(
                    traktCode = deviceCode,
                    traktCodeExpiresAtMillis = System.currentTimeMillis() +
                        (deviceCode.expiresIn * 1000L),
                    isTraktAuthStarting = false,
                    isTraktAuthenticated = false,
                    traktUsername = null,
                    isTraktPolling = true
                )

                // Start polling for token
                startTraktPolling(deviceCode)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e

                System.err.println("SettingsVM: failed to start Trakt auth: ${e.message}")
                val message: SettingsMessage = when (e) {
                    is retrofit2.HttpException -> if (e.code() == 429) {
                        SettingsMessage.Res(R.string.settings_trakt_rate_limited)
                    } else if (e.code() in 500..599) {
                        SettingsMessage.Res(R.string.settings_trakt_unavailable)
                    } else SettingsMessage.Res(
                        R.string.settings_trakt_activation_failed_code,
                        listOf(e.code())
                    )
                    else -> e.message.orMessage(
                        SettingsMessage.Res(R.string.settings_trakt_activation_failed)
                    )
                }
                _uiState.value = _uiState.value.copy(
                    traktCode = null,
                    traktCodeExpiresAtMillis = null,
                    traktAuthOutcome = null,
                    isTraktAuthStarting = false,
                    isTraktPolling = false,
                    traktUsername = null,
                    toastMessage = message,
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    fun reconnectTrakt() {
        cancelTraktAuth()
        startTraktAuth()
    }

    private fun startTraktPolling(deviceCode: TraktDeviceCode) {
        traktPollingJob?.cancel()
        traktPollingJob = viewModelScope.launch {
            val expiresAt = System.currentTimeMillis() + (deviceCode.expiresIn * 1000)
            var lastFailure: SettingsMessage? = null
            // Set while polls fail without reaching Trakt; reported if the code runs out that way.
            var networkFailure: SettingsMessage? = null
            var pollDelayMs = deviceCode.interval.coerceAtLeast(1) * 1000L

            while (System.currentTimeMillis() < expiresAt) {
                delay(minOf(pollDelayMs, (expiresAt - System.currentTimeMillis()).coerceAtLeast(0L)))
                if (System.currentTimeMillis() >= expiresAt) break

                var tokenSaved = false
                try {
                    traktRepository.pollForToken(deviceCode.deviceCode)
                    tokenSaved = true

                    // Get the expiration date
                    val expirationDate = traktRepository.getTokenExpirationDate()

                    // Success. Tracking integrations are independent credentials.
                    simklPollingJob?.cancel()
                    simklPollingJob = null
                    syncProviderStore.onProviderConnected(com.arflix.tv.data.repository.sync.SyncProvider.TRAKT)
                    val simklStillConnected = simklAuthManager.isConnected()
                    val mdbListStillConnected = mdbListRepository.isConnected()
                    val trackingPreferences = syncProviderStore.getTrackingPreferences()
                    _uiState.value = _uiState.value.copy(
                        isTraktAuthenticated = true,
                        traktUsername = null,
                        isMdbListConnected = mdbListStillConnected,
                        isSimklConnected = simklStillConnected,
                        isSimklPolling = false,
                        simklUserCode = null,
                        simklCodeExpiresAtMillis = null,
                        simklVerificationUrl = null,
                        traktAuthOutcome = TraktAuthOutcome.CONNECTED,
                        isTraktAuthStarting = false,
                        isTraktPolling = false,
                        traktExpiration = expirationDate,
                        trackingWatchlistReadMode = trackingPreferences.watchlistReadMode,
                        trackingContinueReadMode = trackingPreferences.continueWatchingReadMode,
                        trackingWatchedReadMode = trackingPreferences.watchedReadMode,
                        trackingWriteToTrakt = trackingPreferences.writeToTrakt == true,
                        trackingWriteToWeTrakr = trackingPreferences.writeToWeTrakr == true,
                        trackingWriteToSimkl = trackingPreferences.writeToSimkl == true,
                        toastMessage = SettingsMessage.Res(R.string.settings_trakt_connected_toast),
                        toastType = ToastType.SUCCESS
                    )
                    // Let the dialog report the success for a moment instead of vanishing the
                    // instant the token arrives; the toast below it stays untouched. This runs in
                    // its own coroutine on purpose: the work below belongs to the polling job, and
                    // waiting here would put it at the mercy of a dismiss.
                    viewModelScope.launch {
                        delay(2_000L)
                        _uiState.value = _uiState.value.dismissTraktSuccess(deviceCode.deviceCode)
                    }
                    refreshIntegrationUsernames(
                        profileManager.getProfileIdSync(),
                        isTraktConnected = true,
                        isMdbListConnected = mdbListStillConnected,
                        isSimklConnected = simklStillConnected
                    )
                    // The sync runs in its own job and fills the sync summary when it ends; start it
                    // first so the summary does not also wait for the Continue Watching fetch.
                    performFullSync(silent = true)
                    traktRepository.clearContinueWatchingCache()
                    runCatching { traktRepository.getContinueWatching() }
                    syncLocalStateToCloud(silent = true, force = true)
                    runCatching { launcherContinueWatchingRepository.refreshForCurrentProfile() }
                    return@launch
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e

                    val httpError = e as? retrofit2.HttpException
                    val isPending = when {
                        httpError?.code() == 400 -> true
                        else -> e.message?.contains("400") == true ||
                            e.message?.contains("pending", ignoreCase = true) == true
                    }
                    if (isPending) {
                        networkFailure = null
                        continue
                    }

                    // Trakt uses 429 to ask device clients to slow down. Keep the
                    // activation alive and honor Retry-After instead of aborting it.
                    if (httpError?.code() == 429) {
                        networkFailure = null
                        pollDelayMs = com.arflix.tv.data.repository.traktRetryDelayMs(
                            httpError.response()?.headers()?.get("Retry-After"),
                            pollDelayMs + 1_000L
                        )
                        continue
                    }

                    // Only the poll itself is retried (pollForToken also stores the token): once
                    // the token is saved, asking again would report the code as already used.
                    if (!tokenSaved && com.arflix.tv.data.repository.isTransientTraktPollFailure(e)) {
                        networkFailure = if (httpError != null) SettingsMessage.Res(R.string.settings_trakt_unavailable)
                            else e.message.orMessage(SettingsMessage.Res(R.string.settings_trakt_auth_failed))
                        pollDelayMs = com.arflix.tv.data.repository.traktRetryDelayMs(
                            httpError?.response()?.headers()?.get("Retry-After"), maxOf(pollDelayMs, 15_000L)
                        )
                        continue
                    }

                    lastFailure = when (httpError?.code()) {
                        404 -> SettingsMessage.Res(R.string.settings_trakt_code_invalid)
                        // Right after a dropped poll, 409 most likely means Trakt issued the token
                        // but the answer was lost - not that the user reused an old code.
                        409 -> networkFailure ?: SettingsMessage.Res(R.string.settings_trakt_code_used)
                        410 -> SettingsMessage.Res(R.string.settings_trakt_code_expired)
                        418 -> SettingsMessage.Res(R.string.settings_trakt_denied)
                        null -> e.message.orMessage(
                            SettingsMessage.Res(R.string.settings_trakt_auth_failed)
                        )
                        else -> SettingsMessage.Res(
                            R.string.settings_trakt_auth_failed_code,
                            listOf(httpError.code())
                        )
                    }
                    break
                }
            }

            // Local timeout and server-reported expiry both offer Retry; other failures keep
            // their error toast and dismiss the dialog. A code that ran out while the network was
            // down reports the network error instead of a plain expiry.
            _uiState.value = _uiState.value.finishTraktActivationPolling(lastFailure ?: networkFailure)
        }
    }

    fun cancelTraktAuth() {
        // Once the activation succeeded the dialog only lingers to show the result, while the
        // polling job finishes the first sync. Dismissing that must not cancel the sync.
        if (_uiState.value.traktAuthOutcome != TraktAuthOutcome.CONNECTED) {
            traktPollingJob?.cancel()
            traktStartupJob?.cancel()
        }
        _uiState.value = _uiState.value.copy(
            traktCode = null,
            traktCodeExpiresAtMillis = null,
            traktAuthOutcome = null,
            isTraktAuthStarting = false,
            isTraktPolling = false,
            traktUsername = null
        )
    }

    fun disconnectTrakt() {
        viewModelScope.launch {
            cancelTraktAuth()
            traktRepository.logout()
            syncProviderStore.onProviderDisconnected(com.arflix.tv.data.repository.sync.SyncProvider.TRAKT)
            val preferences = syncProviderStore.getTrackingPreferences()
            _uiState.value = _uiState.value.copy(
                isTraktAuthenticated = false,
                traktUsername = null,
                traktExpiration = null,
                lastSyncTime = null,
                syncedMovies = 0,
                syncedEpisodes = 0,
                trackingWatchlistReadMode = preferences.watchlistReadMode,
                trackingContinueReadMode = preferences.continueWatchingReadMode,
                trackingWatchedReadMode = preferences.watchedReadMode,
                trackingWriteToTrakt = false,
                trackingWriteToWeTrakr = preferences.writeToWeTrakr == true,
                trackingWriteToSimkl = preferences.writeToSimkl == true,
                toastMessage = SettingsMessage.Res(R.string.settings_trakt_disconnected),
                toastType = ToastType.SUCCESS
            )
            syncLocalStateToCloud(silent = true, force = true)
        }
    }

    // ========== MDBList Authentication ==========

    fun openMdbListApiKeyDialog() {
        cancelMdbListAuth()
        _uiState.value = _uiState.value.copy(showMdbListApiKeyDialog = true)
    }

    fun dismissMdbListApiKeyDialog() {
        _uiState.value = _uiState.value.copy(showMdbListApiKeyDialog = false)
    }

    fun connectMdbListApiKey(apiKey: String) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty() || _uiState.value.mdbListConnecting) return
        val targetProfileId = profileManager.getProfileIdSync()
        mdbListPollingJob?.cancel()
        mdbListPollingJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(mdbListConnecting = true)
            val valid = mdbListRepository.validateKey(trimmed)
            if (profileManager.getProfileIdSync() != targetProfileId) return@launch
            if (!valid) {
                _uiState.value = _uiState.value.copy(
                    mdbListConnecting = false,
                    toastMessage = SettingsMessage.Res(R.string.mdblist_invalid_key),
                    toastType = ToastType.ERROR
                )
                return@launch
            }
            if (profileManager.getProfileIdSync() != targetProfileId) return@launch
            syncProviderStore.setMdbListApiKey(trimmed, targetProfileId)
            syncProviderStore.onProviderConnected(com.arflix.tv.data.repository.sync.SyncProvider.MDBLIST, targetProfileId)
            val traktStillConnected = traktRepository.hasTrakt()
            val simklStillConnected = simklAuthManager.isConnected()
            val trackingPreferences = syncProviderStore.getTrackingPreferences()
            if (profileManager.getProfileIdSync() != targetProfileId) return@launch
            _uiState.value = _uiState.value.copy(
                mdbListConnecting = false,
                showMdbListApiKeyDialog = false,
                isMdbListConnected = true,
                mdbListUsername = null,
                isTraktAuthenticated = traktStillConnected,
                isSimklConnected = simklStillConnected,
                lastSyncTime = null,
                syncedMovies = 0,
                syncedEpisodes = 0,
                trackingWatchlistReadMode = trackingPreferences.watchlistReadMode,
                trackingContinueReadMode = trackingPreferences.continueWatchingReadMode,
                trackingWatchedReadMode = trackingPreferences.watchedReadMode,
                trackingWriteToTrakt = trackingPreferences.writeToTrakt == true,
                trackingWriteToWeTrakr = trackingPreferences.writeToWeTrakr == true,
                trackingWriteToSimkl = trackingPreferences.writeToSimkl == true,
                toastMessage = SettingsMessage.Res(R.string.mdblist_connected),
                toastType = ToastType.SUCCESS
            )
            refreshIntegrationUsernames(
                targetProfileId,
                isTraktConnected = traktStillConnected,
                isMdbListConnected = true,
                isSimklConnected = simklStillConnected
            )
            syncLocalStateToCloud(silent = true, force = true)
            runCatching { launcherContinueWatchingRepository.refreshForCurrentProfile() }
        }
    }

    fun connectMdbList(apiKey: String) = connectMdbListApiKey(apiKey)

    fun startMdbListAuth() {
        val clientId = Constants.MDBLIST_CLIENT_ID.trim()
        if (clientId.isBlank()) {
            openMdbListApiKeyDialog()
            return
        }

        val targetProfileId = profileManager.getProfileIdSync()
        mdbListPollingJob?.cancel()
        mdbListPollingJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isMdbListAuthStarting = true)
            runCatching {
                val deviceRes = mdbListRepository.requestDeviceCode(clientId)
                if (profileManager.getProfileIdSync() != targetProfileId) return@launch
                _uiState.value = _uiState.value.copy(
                    isMdbListAuthStarting = false,
                    isMdbListPolling = true,
                    mdbListCode = deviceRes.userCode,
                    mdbListUrl = deviceRes.verificationUriComplete ?: deviceRes.verificationUri
                )
                startMdbListPolling(
                    deviceCode = deviceRes.deviceCode,
                    clientId = clientId,
                    expiresInSec = deviceRes.expiresIn,
                    intervalSec = deviceRes.interval,
                    targetProfileId = targetProfileId
                )
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.value = _uiState.value.copy(
                    isMdbListAuthStarting = false,
                    showMdbListApiKeyDialog = true,
                    isMdbListPolling = false,
                    mdbListCode = null,
                    mdbListUrl = null,
                    toastMessage = SettingsMessage.Res(
                        R.string.mdblist_auth_error,
                        listOf(e.message.orEmpty())
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    private fun startMdbListPolling(
        deviceCode: String,
        clientId: String,
        expiresInSec: Int,
        intervalSec: Int,
        targetProfileId: String
    ) {
        mdbListPollingJob?.cancel()
        mdbListPollingJob = viewModelScope.launch {
            val expiresAt = System.currentTimeMillis() + (expiresInSec.coerceAtLeast(0) * 1000L)
            var pollDelayMs = intervalSec.coerceAtLeast(5) * 1000L
            var lastFailure: SettingsMessage? = null

            while (System.currentTimeMillis() < expiresAt) {
                delay(minOf(pollDelayMs, (expiresAt - System.currentTimeMillis()).coerceAtLeast(0L)))
                if (profileManager.getProfileIdSync() != targetProfileId) return@launch
                if (System.currentTimeMillis() >= expiresAt) break

                try {
                    val token = mdbListRepository.pollDeviceToken(deviceCode, clientId)
                    if (profileManager.getProfileIdSync() != targetProfileId) return@launch
                    mdbListRepository.saveTokens(token, targetProfileId)
                    val traktStillConnected = traktRepository.hasTrakt()
                    val simklStillConnected = simklAuthManager.isConnected()
                    val trackingPreferences = syncProviderStore.getTrackingPreferences()
                    if (profileManager.getProfileIdSync() != targetProfileId) return@launch
                    _uiState.value = _uiState.value.copy(
                        isMdbListPolling = false,
                        isMdbListConnected = true,
                        mdbListCode = null,
                        mdbListUrl = null,
                        mdbListUsername = null,
                        isTraktAuthenticated = traktStillConnected,
                        isSimklConnected = simklStillConnected,
                        lastSyncTime = null,
                        syncedMovies = 0,
                        syncedEpisodes = 0,
                        trackingWatchlistReadMode = trackingPreferences.watchlistReadMode,
                        trackingContinueReadMode = trackingPreferences.continueWatchingReadMode,
                        trackingWatchedReadMode = trackingPreferences.watchedReadMode,
                        trackingWriteToTrakt = trackingPreferences.writeToTrakt == true,
                        trackingWriteToWeTrakr = trackingPreferences.writeToWeTrakr == true,
                        trackingWriteToSimkl = trackingPreferences.writeToSimkl == true,
                        toastMessage = SettingsMessage.Res(R.string.mdblist_connected),
                        toastType = ToastType.SUCCESS
                    )
                    refreshIntegrationUsernames(
                        targetProfileId,
                        isTraktConnected = traktStillConnected,
                        isMdbListConnected = true,
                        isSimklConnected = simklStillConnected
                    )
                    syncLocalStateToCloud(silent = true, force = true)
                    runCatching { launcherContinueWatchingRepository.refreshForCurrentProfile() }
                    return@launch
                } catch (e: Exception) {
                    if (e is CancellationException) throw e

                    when (parseMdbListDeviceError(e)) {
                        MdbListDeviceError.AUTHORIZATION_PENDING -> continue
                        MdbListDeviceError.SLOW_DOWN -> {
                            pollDelayMs += 5_000L
                            continue
                        }
                        MdbListDeviceError.ACCESS_DENIED -> {
                            lastFailure = SettingsMessage.Res(R.string.mdblist_code_denied)
                            break
                        }
                        MdbListDeviceError.EXPIRED_TOKEN -> {
                            lastFailure = SettingsMessage.Res(R.string.mdblist_code_expired)
                            break
                        }
                        MdbListDeviceError.OTHER -> {
                            val code = (e as? retrofit2.HttpException)?.code() ?: -1
                            AppLogger.e("SettingsViewModel", "MDBList polling error ($code): ${e.message}")
                            lastFailure = SettingsMessage.Res(
                                R.string.mdblist_auth_error,
                                listOf(e.message.orEmpty())
                            )
                            break
                        }
                    }
                }
            }

            _uiState.value = _uiState.value.copy(
                isMdbListPolling = false,
                mdbListCode = null,
                mdbListUrl = null,
                toastMessage = lastFailure ?: SettingsMessage.Res(R.string.mdblist_code_expired),
                toastType = ToastType.ERROR
            )
        }
    }

    fun cancelMdbListAuth() {
        mdbListPollingJob?.cancel()
        mdbListPollingJob = null
        _uiState.value = _uiState.value.copy(
            mdbListConnecting = false,
            isMdbListAuthStarting = false,
            isMdbListPolling = false,
            mdbListCode = null,
            mdbListUrl = null
        )
    }

    fun disconnectMdbList() {
        cancelMdbListAuth()
        val targetProfileId = profileManager.getProfileIdSync()
        viewModelScope.launch {
            mdbListRepository.disconnect(targetProfileId)
            val trackingPreferences = syncProviderStore.getTrackingPreferences()
            if (profileManager.getProfileIdSync() != targetProfileId) return@launch
            _uiState.value = _uiState.value.copy(
                isMdbListConnected = false,
                mdbListUsername = null,
                isMdbListAuthStarting = false,
                isMdbListPolling = false,
                mdbListCode = null,
                mdbListUrl = null,
                trackingWatchlistReadMode = trackingPreferences.watchlistReadMode,
                trackingContinueReadMode = trackingPreferences.continueWatchingReadMode,
                trackingWatchedReadMode = trackingPreferences.watchedReadMode,
                trackingWriteToTrakt = trackingPreferences.writeToTrakt == true,
                trackingWriteToWeTrakr = trackingPreferences.writeToWeTrakr == true,
                trackingWriteToSimkl = trackingPreferences.writeToSimkl == true,
                toastMessage = SettingsMessage.Res(R.string.mdblist_disconnected),
                toastType = ToastType.SUCCESS
            )
            refreshSyncSummary(targetProfileId)
            syncLocalStateToCloud(silent = true, force = true)
        }
    }

    // ========== Simkl Authentication ==========

    fun startSimklAuth() {
        simklPollingJob?.cancel()
        simklPollingJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSimklAuthStarting = true)
            runCatching {
                val pinRes = simklAuthManager.startPinAuth()
                val expiresAt = System.currentTimeMillis() + (pinRes.expiresIn * 1000L)
                _uiState.value = _uiState.value.copy(
                    isSimklAuthStarting = false,
                    isSimklPolling = true,
                    simklUserCode = pinRes.userCode,
                    simklVerificationUrl = pinRes.verificationUrl,
                    simklCodeExpiresAtMillis = expiresAt
                )
                startSimklPolling(pinRes.userCode, expiresAt, pinRes.interval)
            }.onFailure { e ->
                if (e is CancellationException) throw e
                _uiState.value = _uiState.value.copy(
                    isSimklAuthStarting = false,
                    isSimklPolling = false,
                    simklUserCode = null,
                    simklCodeExpiresAtMillis = null,
                    simklVerificationUrl = null,
                    toastMessage = SettingsMessage.Res(
                        R.string.settings_simkl_auth_error,
                        listOf(e.message.orEmpty())
                    ),
                    toastType = ToastType.ERROR
                )
            }
        }
    }

    private fun startSimklPolling(userCode: String, expiresAt: Long, intervalSec: Int) {
        simklPollingJob?.cancel()
        simklPollingJob = viewModelScope.launch {
            // Same deadline the dialog counts down to, so the two never disagree.
            val pollDelayMs = intervalSec.coerceAtLeast(3) * 1000L

            while (System.currentTimeMillis() < expiresAt) {
                delay(minOf(pollDelayMs, (expiresAt - System.currentTimeMillis()).coerceAtLeast(0L)))
                if (System.currentTimeMillis() >= expiresAt) break
                try {
                    val success = simklAuthManager.pollPinAuth(userCode)
                    if (success) {
                        syncProviderStore.onProviderConnected(com.arflix.tv.data.repository.sync.SyncProvider.SIMKL)
                        val traktStillConnected = traktRepository.hasTrakt()
                        val mdbListStillConnected = mdbListRepository.isConnected()
                        val trackingPreferences = syncProviderStore.getTrackingPreferences()
                        _uiState.value = _uiState.value.copy(
                            isSimklPolling = false,
                            isSimklConnected = true,
                            isSimklV2Connected = simklAuthManager.isV2Connected(),
                            simklUserCode = null,
                            simklCodeExpiresAtMillis = null,
                            simklVerificationUrl = null,
                            isTraktAuthenticated = traktStillConnected,
                            isMdbListConnected = mdbListStillConnected,
                            trackingWatchlistReadMode = trackingPreferences.watchlistReadMode,
                            trackingContinueReadMode = trackingPreferences.continueWatchingReadMode,
                            trackingWatchedReadMode = trackingPreferences.watchedReadMode,
                            trackingWriteToTrakt = trackingPreferences.writeToTrakt == true,
                            trackingWriteToWeTrakr = trackingPreferences.writeToWeTrakr == true,
                            trackingWriteToSimkl = trackingPreferences.writeToSimkl == true,
                            toastMessage = SettingsMessage.Res(R.string.settings_simkl_connected),
                            toastType = ToastType.SUCCESS
                        )
                        refreshIntegrationUsernames(
                            profileManager.getProfileIdSync(),
                            isTraktConnected = traktStillConnected,
                            isMdbListConnected = mdbListStillConnected,
                            isSimklConnected = true
                        )
                        syncLocalStateToCloud(silent = true, force = true)
                        runCatching { launcherContinueWatchingRepository.refreshForCurrentProfile() }
                        return@launch
                    }
                } catch (e: com.arflix.tv.data.repository.simkl.SimklPinExpiredException) {
                    AppLogger.w("SettingsViewModel", "Simkl PIN expired or invalidated: ${e.message}")
                    break
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    AppLogger.e("SettingsViewModel", "Simkl polling error: ${e.message}")
                }
            }
            _uiState.value = _uiState.value.copy(
                isSimklPolling = false,
                simklUserCode = null,
                simklCodeExpiresAtMillis = null,
                simklVerificationUrl = null,
                toastMessage = SettingsMessage.Res(R.string.settings_simkl_timed_out),
                toastType = ToastType.ERROR
            )
        }
    }

    fun pollSimklAuth() {
        val userCode = _uiState.value.simklUserCode ?: return
        simklPollingJob?.cancel()
        simklPollingJob = viewModelScope.launch {
            runCatching {
                val success = simklAuthManager.pollPinAuth(userCode)
                if (success) {
                    syncProviderStore.onProviderConnected(com.arflix.tv.data.repository.sync.SyncProvider.SIMKL)
                    val traktStillConnected = traktRepository.hasTrakt()
                    val mdbListStillConnected = mdbListRepository.isConnected()
                    val trackingPreferences = syncProviderStore.getTrackingPreferences()
                    _uiState.value = _uiState.value.copy(
                        isSimklPolling = false,
                        isSimklConnected = true,
                            isSimklV2Connected = simklAuthManager.isV2Connected(),
                        simklUserCode = null,
                        simklCodeExpiresAtMillis = null,
                        simklVerificationUrl = null,
                        isTraktAuthenticated = traktStillConnected,
                        isMdbListConnected = mdbListStillConnected,
                        trackingWatchlistReadMode = trackingPreferences.watchlistReadMode,
                        trackingContinueReadMode = trackingPreferences.continueWatchingReadMode,
                        trackingWatchedReadMode = trackingPreferences.watchedReadMode,
                        trackingWriteToTrakt = trackingPreferences.writeToTrakt == true,
                        trackingWriteToWeTrakr = trackingPreferences.writeToWeTrakr == true,
                        trackingWriteToSimkl = trackingPreferences.writeToSimkl == true,
                        toastMessage = SettingsMessage.Res(R.string.settings_simkl_connected),
                        toastType = ToastType.SUCCESS
                    )
                    refreshIntegrationUsernames(
                        profileManager.getProfileIdSync(),
                        isTraktConnected = traktStillConnected,
                        isMdbListConnected = mdbListStillConnected,
                        isSimklConnected = true
                    )
                    syncLocalStateToCloud(silent = true, force = true)
                    runCatching { launcherContinueWatchingRepository.refreshForCurrentProfile() }
                }
            }
        }
    }

    fun cancelSimklAuth() {
        simklAuthManager.cancelPinAuth()
        simklPollingJob?.cancel()
        simklPollingJob = null
        _uiState.value = _uiState.value.copy(
            isSimklAuthStarting = false,
            isSimklPolling = false,
            simklUserCode = null,
            simklCodeExpiresAtMillis = null,
            simklVerificationUrl = null
        )
    }

    fun disconnectSimkl() {
        simklPollingJob?.cancel()
        simklPollingJob = null
        viewModelScope.launch {
            simklAuthManager.disconnect()
            syncProviderStore.onProviderDisconnected(com.arflix.tv.data.repository.sync.SyncProvider.SIMKL)
            val preferences = syncProviderStore.getTrackingPreferences()
            _uiState.value = _uiState.value.copy(
                isSimklConnected = false,
                isSimklPolling = false,
                simklUserCode = null,
                simklCodeExpiresAtMillis = null,
                simklVerificationUrl = null,
                simklUsername = null,
                trackingWatchlistReadMode = preferences.watchlistReadMode,
                trackingContinueReadMode = preferences.continueWatchingReadMode,
                trackingWatchedReadMode = preferences.watchedReadMode,
                trackingWriteToTrakt = preferences.writeToTrakt == true,
                trackingWriteToSimkl = false,
                toastMessage = SettingsMessage.Res(R.string.settings_simkl_disconnected),
                toastType = ToastType.SUCCESS
            )
            syncLocalStateToCloud(silent = true, force = true)
        }
    }

    private var weTrakrJob: kotlinx.coroutines.Job? = null
    fun toggleWeTrakr() {
        val profile = profileManager.getProfileIdSync()
        val cancel = _uiState.value.weTrakrBusy
        weTrakrJob?.cancel()
        weTrakrJob = viewModelScope.launch {
            try {
                if (cancel) { weTrakr.cancel(profile); return@launch }
                if (weTrakr.isConnected(profile)) {
                    weTrakr.disconnect(profile)
                    syncProviderStore.onProviderDisconnected(com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR, profile)
                } else {
                    _uiState.value = _uiState.value.copy(weTrakrBusy = true)
                    val code = weTrakr.start(profile)
                    if (profileManager.getProfileIdSync() != profile) return@launch
                    _uiState.value = _uiState.value.copy(weTrakrCode = code)
                    while (System.currentTimeMillis() < code.expiresAt && profileManager.getProfileIdSync() == profile) {
                        delay(code.interval * 1000)
                        if (weTrakr.poll(profile)) {
                            syncProviderStore.onProviderConnected(com.arflix.tv.data.repository.sync.SyncProvider.WETRAKR, profile)
                            break
                        }
                    }
                    if (!weTrakr.isConnected(profile)) throw com.arflix.tv.data.repository.wetrakr.WeTrakrError(410, "expired_token")
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (profileManager.getProfileIdSync() == profile) _uiState.value = _uiState.value.copy(toastMessage = SettingsMessage.Raw(e.message ?: "WeTrakr unavailable"), toastType = ToastType.ERROR)
            } finally {
                if (profileManager.getProfileIdSync() == profile) {
                    val prefs = syncProviderStore.getTrackingPreferences()
                    _uiState.value = _uiState.value.copy(weTrakrBusy = false, weTrakrCode = null, isWeTrakrConnected = weTrakr.isConnected(profile),
                        trackingWriteToWeTrakr = prefs.writeToWeTrakr == true, trackingWatchlistReadMode = prefs.watchlistReadMode,
                        trackingContinueReadMode = prefs.continueWatchingReadMode, trackingWatchedReadMode = prefs.watchedReadMode)
                }
            }
        }
    }

    fun setTrackingReadMode(
        feature: com.arflix.tv.data.repository.sync.TrackingFeature,
        mode: com.arflix.tv.data.repository.sync.TrackingReadMode
    ) {
        viewModelScope.launch {
            syncProviderStore.setReadMode(feature, mode)
            val preferences = syncProviderStore.getTrackingPreferences()
            _uiState.value = _uiState.value.copy(
                trackingWatchlistReadMode = preferences.watchlistReadMode,
                trackingContinueReadMode = preferences.continueWatchingReadMode,
                trackingWatchedReadMode = preferences.watchedReadMode
            )
            syncLocalStateToCloud(silent = true, force = true)
        }
    }

    fun setTrackingWriteTarget(provider: com.arflix.tv.data.repository.sync.SyncProvider, enabled: Boolean) {
        viewModelScope.launch {
            syncProviderStore.setWriteTarget(provider, enabled)
            val preferences = syncProviderStore.getTrackingPreferences()
            _uiState.value = _uiState.value.copy(
                trackingWriteToTrakt = preferences.writeToTrakt == true,
                trackingWriteToWeTrakr = preferences.writeToWeTrakr == true,
                trackingWriteToSimkl = preferences.writeToSimkl == true
            )
            syncLocalStateToCloud(silent = true, force = true)
        }
    }

    fun dismissToast() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }

    fun logout() {
        viewModelScope.launch {
            cancelCloudAuth()
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_signing_out),
                toastType = ToastType.INFO
            )
            authRepository.signOut()
            _uiState.value = _uiState.value.copy(
                toastMessage = SettingsMessage.Res(R.string.settings_signed_out),
                toastType = ToastType.SUCCESS
            )
            // Repositories still hold the signed-out account in memory (addons, IPTV, rows).
            // A fresh process is the one state that cannot leak any of it into the next sign-in.
            com.arflix.tv.util.restartApp(context)
        }
    }

    override fun onCleared() {
        super.onCleared()
        traktPollingJob?.cancel()
        simklPollingJob?.cancel()
        mdbListPollingJob?.cancel()
        stopAiKeyServerInternal()
        plexHomeServerPollingJob?.cancel()
    }
}

internal fun SettingsUiState.withIptvLists(config: IptvConfig): SettingsUiState = copy(
    iptvM3uUrl = config.m3uUrl,
    iptvEpgUrl = config.epgUrl,
    iptvPlaylists = config.playlists,
    iptvStalkerPortals = config.stalkerPortals,
    iptvSortOrder = config.sortOrder,
)

/** Whether the page shows no list at all while [stored] has some; an edit on its way is not that. */
internal fun SettingsUiState.lostIptvLists(stored: IptvConfig): Boolean =
    iptvPlaylists.isEmpty() && iptvStalkerPortals.isEmpty() &&
        (stored.playlists.isNotEmpty() || stored.stalkerPortals.isNotEmpty())

internal fun IptvConfig.syncSignature(): String {
    val playlistsSignature = playlists
        .joinToString("|") { playlist ->
            listOf(
                playlist.id,
                playlist.name,
                playlist.m3uUrl,
                playlist.epgUrl,
                playlist.epgUrls.orEmpty().joinToString(","),
                playlist.enabled.toString()
            ).joinToString("~")
        }
    val stalkerSignature = stalkerPortals
        .joinToString("|") { portal ->
            listOf(
                portal.id,
                portal.name,
                portal.portalUrl,
                portal.macAddress,
                portal.enabled.toString(),
                (portal.importLiveTv ?: true).toString(),
                (portal.importVod ?: true).toString(),
                (portal.importSeries ?: true).toString()
            ).joinToString("~")
        }
    return listOf(
        m3uUrl,
        epgUrl,
        stalkerSignature,
        playlistsSignature
    ).joinToString("||")
}

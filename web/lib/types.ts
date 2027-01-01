export type MediaType = "movie" | "tv";

export type NavSection = "home" | "tv" | "sports" | "music" | "search" | "watchlist" | "addons" | "settings";

export interface MediaItem {
  id: number;
  title: string;
  subtitle?: string;
  overview?: string;
  year?: string;
  releaseDate?: string | null;
  rating?: string;
  duration?: string;
  mediaType: MediaType;
  image?: string;
  backdrop?: string | null;
  episodeStill?: string | null;
  progress?: number;
  resumePositionSeconds?: number;
  durationSeconds?: number;
  streamAddonId?: string | null;
  isWatched?: boolean;
  traktId?: number | null;
  imdbId?: string | null;
  badge?: string | null;
  genreIds?: number[];
  genres?: string[];
  status?: string | null;
  budget?: number | null;
  revenue?: number | null;
  originalLanguage?: string | null;
  providerLogos?: Array<{ name: string; logo: string }>;
  networkLogos?: Array<{ name: string; logo: string }>;
  numberOfSeasons?: number | null;
  numberOfEpisodes?: number | null;
  lastAirDate?: string | null;
  nextEpisode?: NextEpisode | null;
  seasonNumber?: number | null;
  episodeNumber?: number | null;
  episodeTitle?: string | null;
  timeRemainingLabel?: string | null;
  // Epoch ms of the last activity (Trakt paused_at / last_watched_at, or cloud
  // history updated_at). Continue Watching is ordered by this, newest first.
  activityAt?: number;
  // Explicit tracker progress reset; show-level activity is not a rewatch.
  progressResetAt?: number;
  trailerUrl?: string | null;
  cast?: PersonCredit[];
  seasons?: SeasonSummary[];
  related?: MediaItem[];
  // Home server (Plex/Jellyfin/Emby) direct playback
  isHomeServer?: boolean;
  homeServerUrl?: string | null;
  homeServerItemId?: string | null;
  /** Mirrors what a home server remembers of plays outside ARVIO (lib/homeServerWatch.ts). */
  isHomeServerProgress?: boolean;
  homeServerId?: string | null;
  homeServerType?: "plex" | "jellyfin" | "emby" | null;
  tmdbId?: number | null;
  // Native addon items (no TMDB identity, see addonNative.ts): the addon's own id.
  addonNativeId?: string | null;
  addonNativeAddonId?: string | null;
  // External metadata IDs & classification
  isAnime?: boolean;
  anilistId?: number | null;
  tvdbId?: number | null;
}

export interface NextEpisode {
  id: number;
  seasonNumber: number;
  episodeNumber: number;
  name: string;
  overview?: string;
}

export interface PersonCredit {
  id: number;
  name: string;
  character?: string;
  image?: string;
}

export interface PersonDetails {
  id: number;
  name: string;
  biography: string;
  placeOfBirth?: string | null;
  birthday?: string | null;
  profilePath?: string | null;
  knownFor: MediaItem[];
}

export interface SeasonSummary {
  id: number;
  seasonNumber: number;
  name: string;
  episodeCount?: number;
  poster?: string;
}

export interface EpisodeInfo {
  id: number;
  episodeNumber: number;
  seasonNumber: number;
  name: string;
  overview?: string;
  still?: string;
  voteAverage?: number;
  imdbRating?: string;
  airDate?: string;
  runtime?: number;
}

export interface ReviewInfo {
  id: string;
  author: string;
  content: string;
  rating?: number | null;
  createdAt?: string;
  likes?: number;
  /** Two-letter code of the language `content` is written in. */
  language?: string;
  /** The writer marked the whole review as a spoiler. */
  spoiler?: boolean;
  /** `content` in the interface language, when it was written in another one. */
  translation?: string;
}

/** The reviews of a title or of one episode, with what stands above them. */
export interface ReviewPage {
  reviews: ReviewInfo[];
  /** `distribution` holds the number of votes for 1 up to 10. */
  summary: { votes: number; positive: number; distribution: number[] } | null;
  points: { good: string[]; bad: string[] } | null;
  /** Some of it is not in the interface language yet and can be translated. */
  pending: boolean;
}

export interface Category {
  id: string;
  title: string;
  items: MediaItem[];
  sourceLabel?: string;
  layout?: "landscape" | "poster";
  sourceUrl?: string;
  /** The source has more titles than the row shows (Home rows stop at HOME_ROW_LIMIT). */
  hasMore?: boolean;
}

export type CatalogSourceType =
  | "preinstalled"
  | "tmdb"
  | "mdblist"
  | "trakt"
  | "simkl"
  | "addon"
  | "home-server"
  | "template"
  // The profile's own YouTube row (see youtubeCollection.ts).
  | "youtube";

export interface CatalogConfig {
  id: string;
  name: string;
  sourceType: CatalogSourceType;
  mediaType?: MediaType | "all";
  sourceUrl?: string;
  sourceRef?: string;
  endpoint?: string;
  params?: Record<string, string | number | boolean>;
  enabled: boolean;
  isPreinstalled?: boolean;
  layout?: "landscape" | "poster";
  title?: string;
  kind?: "STANDARD" | "COLLECTION" | "COLLECTION_RAIL" | "standard" | "collection" | "collection_rail";
  addonId?: string | null;
  addonCatalogType?: string | null;
  addonCatalogId?: string | null;
  addonName?: string | null;
  addonGenre?: string | null;
  collectionGroup?: string | null;
  collectionRailKey?: string | null;
  collectionCoverImageUrl?: string | null;
  collectionHeroImageUrl?: string | null;
  packId?: string | null;
  packName?: string | null;
  collectionDescription?: string | null;
  collectionTileShape?: "LANDSCAPE" | "POSTER" | "landscape" | "poster";
  collectionHideTitle?: boolean;
  collectionSources?: CollectionSourceConfig[];
  requiredAddonUrls?: string[];
  clientDelegate?: string | null;
  clientFilter?: string | null;
}

export interface CollectionSourceConfig {
  addonGenre?: string | null;
  kind: string;
  mediaType?: string | null;
  addonId?: string | null;
  addonCatalogType?: string | null;
  addonCatalogId?: string | null;
  tmdbGenreId?: number | null;
  tmdbPersonId?: number | null;
  tmdbCreditRole?: string | null;
  tmdbCollectionId?: number | null;
  tmdbKeywordId?: number | null;
  tmdbWatchProviderId?: number | null;
  watchRegion?: string | null;
  sortBy?: string | null;
  curatedRefs?: string[] | null;
  mdblistSlug?: string | null;
  discoverParams?: Record<string, string> | null;
  tmdbListId?: number | null;
  traktListId?: string | null;
  /** The catalog's own name inside its folder ("New Action Movies"). */
  title?: string | null;
  homeServerId?: string | null;
  homeServerLibraryKey?: string | null;
}

export interface StreamBehaviorHints {
  notWebReady?: boolean;
  cached?: boolean | null;
  bingeGroup?: string | null;
  directUrl?: string | null;
  url?: string | null;
  externalUrl?: string | null;
  videoHash?: string | null;
  videoSize?: number | null;
  proxyHeaders?: {
    request?: Record<string, string>;
    response?: Record<string, string>;
  } | null;
  filename?: string | null;
  browserPlayable?: boolean;
  iosPlayable?: boolean;
  externalPlayerRecommended?: boolean;
}

export interface SubtitleTrack {
  id: string;
  url: string;
  lang: string;
  label: string;
  provider?: string;
  isEmbedded?: boolean;
  isForced?: boolean;
}

/** `index` counts the audio tracks of the file, from 0. */
export type ProviderAudioTrack = { index: number; label: string; language?: string; codec?: string };

export interface StreamSource {
  transport?: "file" | "hls" | "dash" | "mpegts";
  media?: { container?: string; videoCodec?: string; audioCodec?: string; hdr?: string };
  homeServer?: { serverId: string; itemId: string; mediaSourceId?: string; mediaIndex?: number; partIndex?: number };
  playbackSession?: { serverId: string; itemId: string; sessionId: string; mediaSourceId?: string; transcoding: boolean; startOffset?: number };
  autoSelect?: boolean;
  resumePositionSeconds?: number;
  source: string;
  addonName: string;
  addonId?: string;
  quality?: string;
  size?: string;
  sizeBytes?: number | null;
  url?: string | null;
  infoHash?: string | null;
  fileIdx?: number | null;
  behaviorHints?: StreamBehaviorHints | null;
  subtitles?: SubtitleTrack[];
  sources?: string[];
  description?: string | null;
  // Set when playback was switched to a debrid-transcoded HLS stream; external
  // players should keep using originalUrl.
  transcoded?: boolean;
  originalUrl?: string | null;
  /** What the debrid service converted, as it was: for another audio track, or for the browser to try. */
  convertedFrom?: StreamSource;
  /** The audio tracks the debrid service can convert, and the one it did. */
  providerAudio?: { tracks: ProviderAudioTrack[]; index: number };
  /** The audio track to ask the debrid service for. */
  providerAudioIndex?: number;
  /** The debrid service's conversion was tried and did not play. */
  providerFailed?: boolean;
  // Set when this source should play through the in-browser MKV remux path.
  remux?: boolean;
  // Preserve an explicit audio choice while preparing/remounting this source.
  remuxAudioIndex?: number;
  /** Remux was chosen because this browser cannot play the file's audio (shown while it starts). */
  convertAudio?: boolean;
  /** The page may not read this file (no CORS, no ranges), so it can only play as it is, never converted. */
  conversionBlocked?: boolean;
  /** <video> already refused this file; do not hand it back when repackaging fails too. */
  directFailed?: boolean;
  /** The same film through the relay, for when its host stops answering this page. */
  relayUrl?: string;
  /** The host asks for headers no page can send, or is http://: the ARVIO Browser Helper would open it. */
  helperWanted?: boolean;
  /** The file's own name points at another film ("other"), or does not carry this title ("unsure"). */
  titleMatch?: "other" | "unsure";
}

export interface InstalledAddon {
  /** Runtime-only managed assignment. Never copied to the personal addon list. */
  managedOrganizationId?: string;
  id: string;
  name: string;
  version: string;
  manifestUrl: string;
  description?: string | null;
  catalogs: AddonCatalog[];
  resources: Array<string | AddonResource>;
  types?: string[];
  idPrefixes?: string[];
  logo?: string | null;
  background?: string | null;
  enabled?: boolean;
  setupUpdatedAt?: number;
  metadataUpdatedAt?: number;
}

export interface AddonResource {
  name: string;
  types?: string[];
  idPrefixes?: string[];
}

export interface AddonCatalog {
  type: string;
  id: string;
  name: string;
  extra?: Array<{ name: string; isRequired?: boolean; options?: string[] }>;
  clientDelegate?: string;
  clientFilter?: string;
}

export interface AuthSession {
  accessToken: string;
  refreshToken: string;
  userId: string;
  email: string;
  expiresAt: number;
  provider?: "netlify" | "supabase";
}

/**
 * Mirrors the Android `Profile` data model (com.arflix.tv.data.model.Profile).
 * Serialized identically inside account_sync_state.payload.profiles, so the web
 * reads/writes the same profiles the Android app created.
 */
export interface Profile {
  id: string;
  name: string;
  avatarColor: number;        // ARGB long, e.g. 0xFFE50914
  avatarId: number;           // 0 = legacy letter+color, 1-84 = fluent emoji avatar
  avatarImageVersion?: number; // 0 = no custom uploaded photo
  avatarImageStoragePath?: string | null;
  isKidsProfile?: boolean;
  // KidsAgeLevel name (LITTLE_KIDS | OLDER_KIDS | TEENS); missing reads as the default.
  kidsAgeLevel?: string | null;
  // The kids starter rows were added once; a row the parent removed must not come back.
  kidsStarterRowsAdded?: boolean;
  // Hashed parent PIN of a kids profile: needed to edit or delete it, never to watch.
  parentPin?: string | null;
  pin?: string | null;
  isLocked?: boolean;
  createdAt?: number;
  lastUsedAt?: number;
  // Last edit of the profile itself (not a selection); the cloud merge keeps the newer copy.
  updatedAt?: number;
}

export interface UserProfile {
  id: string;
  email?: string | null;
  addons?: string | null;
  default_subtitle?: string | null;
  auto_play_next?: boolean | null;
}

export interface WatchHistoryEntry {
  addon_native_id?: string | null;
  addon_native_addon_id?: string | null;
  id?: string | null;
  user_id: string;
  profile_id?: string | null;
  media_type: MediaType;
  show_tmdb_id: number;
  show_trakt_id?: number | null;
  season?: number | null;
  episode?: number | null;
  title?: string | null;
  episode_title?: string | null;
  progress: number;
  duration_seconds: number;
  position_seconds: number;
  paused_at?: string | null;
  updated_at?: string | null;
  source?: string | null;
  backdrop_path?: string | null;
  episode_still_path?: string | null;
  poster_path?: string | null;
  stream_key?: string | null;
  stream_addon_id?: string | null;
  stream_title?: string | null;
  /** Android "up next" pointer: the episode after a finished one (progress 0). */
  is_up_next?: boolean | null;
  /** Air date of an up-next episode (YYYY-MM-DD); unaired pointers stay hidden. */
  release_date?: string | null;
}

export interface IptvPlaylistEntry {
  id: string;
  name: string;
  m3uUrl: string;
  epgUrl?: string;
  epgUrls?: string[];
  enabled: boolean;
  /** Android/TV: what the app imports from this playlist. Undefined = on (Android's default). */
  importLiveTv?: boolean;
  importVod?: boolean;
  importSeries?: boolean;
  /** Android/TV: backup server URLs tried when m3uUrl fails. Never replaces m3uUrl. */
  backupUrls?: string[];
  /** Managed IPTV options. Undefined preserves the provider's default behavior. */
  enableEpg?: boolean;
  enableCatchup?: boolean;
}

/**
 * One Stalker/Ministra portal, in the Android app's shape
 * (iptvByProfile.<id>.stalkerPortals[], IptvRepository.StalkerPortalEntry).
 * Fields ARVIO Web does not know are kept when the list is written back.
 */
export interface StalkerPortalEntry {
  /** "stalker1", "stalker2", … Channel ids are `stalker:<id>:<channel>`, category keys `<id>|<group>`. */
  id: string;
  name: string;
  portalUrl: string;
  macAddress: string;
  enabled: boolean;
  /** Android/TV: what the app imports from this portal. Undefined = on. */
  importLiveTv?: boolean;
  importVod?: boolean;
  importSeries?: boolean;
  [field: string]: unknown;
}

export interface IptvTvSession {
  lastChannelId: string;
  lastGroupName: string;
  lastFocusedZone: string;
  lastOpenedAt: number;
  /** Android stores oldest first, most recently played last. */
  recentChannelIds: string[];
}

/** A folder of channels the user made: ids from any playlist, portal or add-on, in the user's order. */
export interface IptvChannelFolder {
  id: string; name: string; channels: string[];
  /** Channels keep the number of their own list, instead of 1, 2, 3 in the folder's order. Set in the Android app. */
  listNumbers?: boolean;
}

export interface IptvChannel {
  stalker?: { portal: string; mac: string; cmd: string; direct: boolean };
  /** A channel of an add-on: `streamUrl` stays empty until the add-on is asked (addonLiveStreams.ts). */
  addonTv?: { addonId: string; type: string };
  /** Exact provider-playlist identity used by Android cloud sync. */
  cloudId?: string;
  /** The playlist's own name, when `name` is the one the user gave the channel. */
  listName?: string;
  syncAliases?: string[];
  requestHeaders?: Record<string, string>;
  id: string;
  name: string;
  group: string;
  logo?: string;
  streamUrl: string;
  tvgId?: string;
  number?: string;
  catchupDays?: number;
  catchupType?: string;
  catchupSource?: string;
  language?: string;
  country?: string;
  qualityLabel?: string;
}

export interface IptvProgram {
  title: string;
  description?: string;
  startUtcMillis: number;
  endUtcMillis: number;
  catchupAvailable?: boolean;
  artworkUrl?: string;
  category?: string;
}

export interface IptvNowNext {
  now?: IptvProgram;
  next?: IptvProgram;
  later?: IptvProgram;
  upcoming: IptvProgram[];
  recent: IptvProgram[];
}

export interface IptvSnapshot {
  scopeKey?: string;
  identitiesLoaded?: boolean;
  allChannels?: IptvChannel[];
  channels: IptvChannel[];
  grouped: Record<string, IptvChannel[]>;
  nowNext: Record<string, IptvNowNext>;
  favoriteGroups: string[];
  favoriteChannels: string[];
  hiddenGroups: string[];
  groupOrder: string[];
  playlistWarnings?: string[];
  /** How many of `allChannels` come from add-ons (withAddonChannels); the rest are playlist channels. */
  addonChannelCount?: number;
  /** One entry per playlist (or the Stalker portal, id "stalker") that failed to load. */
  playlistErrors?: Array<{ playlistId: string; name: string; message: string }>;
  epgWarning?: string;
  loadedAt: number;
  /**
   * Identifies the playlist set this snapshot was built from, so re-entering
   * Live TV can reuse it instead of re-parsing every channel. Changing a
   * playlist changes the signature and forces a rebuild.
   */
  signature?: string;
}

export interface HomeServerCollectionConfig {
  id: string;
  name: string;
  type: string;
  enabled: boolean;
}

export interface HomeServerConfig {
  id: string;
  type: "plex" | "jellyfin" | "emby";
  name: string;
  url: string;
  token?: string;
  username?: string;
  password?: string;
  enabled: boolean;
  // APK-parity fields (carried through cloud sync so a server configured on the
  // TV resolves as a source in the web app without re-entry).
  serverId?: string;
  userId?: string;
  userName?: string;
  accountToken?: string; // Plex account token (accessToken is the server token)
  collections?: HomeServerCollectionConfig[];
  lastConnectedAt?: number;
}

export interface QualityFilterConfig {
  id: string;
  deviceName: string;
  regexPattern: string;
  enabled: boolean;
  createdAt?: number;
}

/** Android TV Home: cards over a full-screen hero (the default), cards under a banner, or the classic hero. */
export type TvHomeStyle = "classic" | "cards" | "cards_hero";

export interface AppSettings {
  // Playback
  autoPlayNext: boolean;
  autoPlaySingleSource: boolean;
  autoPlayMinQuality: "any" | "hd" | "fhd" | "4k";
  frameRateMatchingMode: "off" | "seamless" | "always";
  trailerAutoPlay: boolean;
  trailerSound: boolean;
  trailerDelaySeconds: number;
  trailerInCards: boolean;
  /** Android/TV: highest quality and largest file Auto-Play may pick. Undefined = keep the app's value. */
  autoPlayMaxQuality?: "Unlimited" | "720p" | "1080p" | "4K";
  autoPlayMaxSizeGb?: number;
  /** Android/TV: search sources from all integrations at once or one after another. */
  streamSearchMode: "parallel" | "sequential";
  volumeBoostDb: number;
  includeSpecials: boolean;
  qualityFilterPreset: "off" | "1080p-plus" | "1080p-only" | "720p-plus" | "custom";
  qualityFilters: QualityFilterConfig[];
  // Language & audio
  language: string;
  defaultSubtitle: string;
  secondarySubtitle: string;
  audioLanguage: string;
  /** Used when the preferred audio language is not on the stream; "" = off. */
  secondaryAudioLanguage: string;
  // Subtitles
  subtitleSize: number;
  subtitleColor: string;
  subtitleColorName: "White" | "Yellow" | "Green" | "Cyan" | "Red" | "Orange" | "Blue" | "Violet";
  subtitleOffsetMs: number;
  subtitleOffset: "bottom" | "low" | "medium" | "high";
  subtitleStyle: "outline" | "shadow" | "background" | "raised";
  subtitleStylized: boolean;
  filterSubtitlesByLanguage: boolean;
  removeHearingImpaired: boolean;
  /** Android/TV subtitle font (System, Noto Sans, …). */
  subtitleFont: string;
  useForcedSubtitles: boolean;
  /** Android/TV: wait for subtitles before the video starts. */
  subtitlePreload: boolean;
  // AI subtitles
  aiSubtitlesEnabled: boolean;
  /** "off" is a legacy value from older web builds; it reads as Groq. */
  aiSubtitleModel: "off" | "groq" | "gemini";
  aiAutoSelect: boolean;
  aiApiKey: string;
  /** Translate with the allowance included in ARVIO Premium; the key takes over when it runs out. */
  aiPremium: boolean;
  /** Android/TV: let AI pick the best-synced subtitle from your addons. */
  aiFindBestMatch: boolean;
  /** Android/TV: play Dolby Vision releases as HDR10 where the device can't decode them. */
  dolbyVisionCompat: boolean;
  /** Android/TV: only search Telegram when its source row is selected. */
  telegramSearchOnClickOnly: boolean;
  // Playback target: "browser" plays in the built-in player; "vlc"/"infuse"
  // hand the top source straight to that external player on Play (Trakt still
  // syncs via the return-to-app prompt).
  defaultPlayer: "browser" | "vlc" | "infuse" | "movento";
  // Appearance
  cardLayoutMode: "landscape" | "poster";
  deviceModeOverride: "auto" | "tv" | "tablet" | "phone" | "desktop";
  oledBlack: boolean;
  clockFormat: "12h" | "24h";
  showBudget: boolean;
  /** Android TV home layout. Undefined = never chosen here and no updated app on the account yet. */
  tvHomeStyle?: TvHomeStyle;
  /** The same layout as apps before `tvHomeStyle` (and partner configurations) know it. */
  netflixHomeStyle?: boolean;
  netflixHomeBackdrop?: boolean;
  watchlistOnHome?: boolean;
  /** Profile-scoped optional navigation tabs; absent in older cloud snapshots. */
  hiddenNavigationSections?: string[];
  /** Android/TV guide rows: 0 = automatic, 6–10. Undefined = keep the app's value. */
  guideRowCount?: number;
  showEpisodeRatings: boolean;
  animeEpisodeStructuring: "broadcast" | "standard";
  /** Settings > IPTV "Favorite channels on Home" (Android `iptvFavoritesOnHome`). */
  iptvFavoritesOnHome: boolean;
  smoothScrolling: boolean;
  spoilerBlur: boolean;
  accentColor: string;
  // Network
  dnsProvider: "system" | "cloudflare" | "google" | "adguard" | "quad9";
  showLoadingStats: boolean;
  customUserAgent: string;
  torrServerBaseUrl: string;
  // Profiles
  skipProfileSelection: boolean;
  cardDensity: "comfortable" | "compact";
  // Catalogs / addons
  catalogs: CatalogConfig[];
  hiddenCatalogIds: string[];
  hiddenAddonCatalogIds: string[];
  hiddenHomeServerCatalogIds: string[];
  disabledAddonIds: string[];
  // Home servers
  homeServers: HomeServerConfig[];
  // IPTV
  iptvPlaylists: IptvPlaylistEntry[];
  /** Legacy single-portal fields; kept equal to the first enabled portal for older apps. */
  iptvStalkerUrl: string;
  iptvStalkerMac: string;
  /** Every Stalker portal (iptvByProfile.stalkerPortals). Undefined = never read: use the legacy fields. */
  iptvStalkerPortals?: StalkerPortalEntry[];
  favoriteChannelIds: string[];
  iptvTvSession?: IptvTvSession;
  favoriteGroupIds: string[];
  hiddenGroupIds: string[];
  /** Read from cloud; locked IPTV groups are not exposed without a PIN flow. */
  lockedIptvGroupIds?: string[];
  groupOrder: string[];
  /** Manual channel order per category: { "<playlistId>|<group>": [channel ids…] } (iptvByProfile.channelOrder). */
  iptvChannelOrder?: Record<string, string[]>;
  /** Category display names: { "<playlistId>|<group>": "<name>" } (iptvByProfile.groupNames). Keys keep the playlist's name. */
  iptvGroupNames?: Record<string, string>;
  /** The user's own channel names: { "<channelId>": "<name>" } (iptvByProfile.channelNames). */
  iptvChannelNames?: Record<string, string>;
  /** Folders of channels the user made, in their order (iptvByProfile.channelFolders). */
  iptvChannelFolders?: IptvChannelFolder[];
  /** Guide fixes per channel: { "<channelId>": "<channel whose guide it shows>" | "none" } (iptvByProfile.guideSources). */
  iptvGuideSources?: Record<string, string>;
  /** Guide time correction per playlist/portal, in minutes (iptvByProfile.guideOffsets). */
  iptvGuideOffsets?: Record<string, number>;
  /** Open the app straight into the last watched channel (iptvByProfile.startLastChannel). */
  iptvStartLastChannel?: boolean;
  /** Android/TV source priority (profileSettingsById). Undefined = keep the app's value. */
  streamProvidersCustomOrder?: string;
  streamIntegrationsMacroOrder?: string;
  streamMacroEnabledMap?: Record<string, boolean>;
  streamProviderEnabledMap?: Record<string, boolean>;
  /** Per-row card style the Android app keeps ({ "home:<catalogId>": "Poster" | "Landscape" }). */
  catalogueRowLayoutModes?: Record<string, string>;
  /** Read only: plugin repositories installed on the Android app (names for the source list). */
  androidPluginRepositories?: Array<{ id: string; name: string; enabled: boolean }>;
  // Metadata & API Keys
  customTmdbApiKey: string;
  customTvdbApiKey: string;
  customTvdbUserPin: string;
  metadataMovieProviders: string[];
  metadataTvProviders: string[];
  metadataAnimeProviders: string[];
  iptvSortOrder?: "provider" | "number" | "name";
}

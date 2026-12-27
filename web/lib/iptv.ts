import { repairIptvPlaylistIds } from "./iptvPlaylistIdentity";
import { loadStalkerChannels, loadStalkerGuide } from "./stalker";
import { proxiedUrl, streamTextRequest, textRequest } from "./http";
import { loadStored, saveStored } from "./storage";
import { channelPlaylistId, legacyStalkerPortal } from "./stalkerPortals";
import { guideNameKey, isAddonChannelId } from "./addonLiveChannels";
import { channelListName } from "./iptvChannelEdits";
import type { IptvChannel, IptvNowNext, IptvPlaylistEntry, IptvProgram, IptvSnapshot, StalkerPortalEntry } from "./types";

const IPTV_KEY = "arvio.web.iptv.playlists";
const IPTV_TEXT_CACHE = "arvio.web.iptv.text.v1";
const IPTV_TEXT_CACHE_META = "arvio.web.iptv.textMeta.v1";
const PLAYLIST_TTL_MS = 6 * 60 * 60 * 1000;
const EPG_TTL_MS = 3 * 60 * 60 * 1000;
const LARGE_IPTV_LIST_CHANNEL_COUNT = 10_000;
const DEFAULT_IPTV_USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20";

type ProviderBudget = {
  starts: number[];
  active: number;
  nextStart: number;
  blockedUntil: number;
  blockedMessage?: string;
};
const providerBudgets = new Map<string, ProviderBudget>();
const proxyPreferences = new Map<string, number>();
const apiInFlight = new Map<string, Promise<unknown>>();
const guideApiCache = new Map<string, { data: unknown; expires: number }>();

class ProviderPauseError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "ProviderPauseError";
  }
}

function providerHostKey(providerUrl: string): string {
  const url = new URL(providerUrl);
  return url.hostname + (url.port && !["80", "443"].includes(url.port) ? `:${url.port}` : "");
}

function providerBudgetFor(providerUrl: string): ProviderBudget {
  const key = providerHostKey(providerUrl);
  let budget = providerBudgets.get(key);
  if (!budget) {
    budget = { starts: [], active: 0, nextStart: 0, blockedUntil: 0 };
    providerBudgets.set(key, budget);
  }
  return budget;
}

function isRateOrServerStatus(status: number) {
  return [429, 503, 513].includes(status) || (status >= 500 && status <= 599);
}

function shouldStopFallback(error: unknown) {
  if (error instanceof ProviderPauseError) return true;
  const status = Number((error as { status?: number })?.status);
  return status === 451 || isRateOrServerStatus(status);
}

function preserveAuthStatusInError(error: unknown, status: number) {
  if (![401, 403].includes(status) || !(error instanceof Error)) return error;
  if (/\b(401|403)\b|unauthori[sz]ed|forbidden|expired|auth/i.test(error.message)) return error;
  return Object.assign(new Error(`${error.message} (HTTP ${status})`), {
    status,
    retryAfter: (error as { retryAfter?: string | null }).retryAfter ?? null
  });
}

// Shared by every visible row and fallback. Media segments do not use this path.
async function providerTextRequest(
  providerUrl: string,
  requestUrl: string,
  options: { deferAuthCooldown?: boolean } = {}
): Promise<string> {
  return providerRequest(providerUrl, options, () => textRequest(requestUrl, { cache: "no-store" }));
}

/** Like providerTextRequest, but hands the body over in pieces (see streamTextRequest). */
async function providerStreamRequest(
  providerUrl: string,
  requestUrl: string,
  onText: (chunk: string) => boolean | void,
  options: { deferAuthCooldown?: boolean } = {}
): Promise<void> {
  return providerRequest(providerUrl, options, () => streamTextRequest(requestUrl, { cache: "no-store" }, onText));
}

async function providerRequest<T>(
  providerUrl: string,
  options: { deferAuthCooldown?: boolean },
  run: () => Promise<T>
): Promise<T> {
  const budget = providerBudgetFor(providerUrl);
  const queuedAt = Date.now();
  while (true) {
    const now = Date.now();
    budget.starts = budget.starts.filter((at) => now - at < 60_000);
    if (now < budget.blockedUntil) {
      throw new ProviderPauseError(budget.blockedMessage || "IPTV provider requests are temporarily paused. Please wait before refreshing.");
    }
    if (budget.starts.length >= 30 || now - queuedAt >= 5_000) {
      throw new ProviderPauseError("IPTV provider requests are temporarily paused. Please wait before refreshing.");
    }
    if (budget.active < 2 && now >= budget.nextStart) break;
    await new Promise((resolve) => setTimeout(resolve, budget.active >= 2 ? 50
      : Math.max(1, Math.min(100, budget.nextStart - now))));
  }
  budget.starts.push(Date.now());
  budget.nextStart = Date.now() + 500;
  budget.active++;
  try { return await run(); }
  catch (error) {
    const status = Number((error as { status?: number })?.status);
    const skipAuthCooldown = Boolean(options.deferAuthCooldown && [401, 403].includes(status));
    const cooldown = skipAuthCooldown ? 0
      : [401, 403, 451].includes(status) ? 900_000
      : [429, 503, 513].includes(status) ? 300_000 : status >= 500 && status <= 599 ? 60_000 : 0;
    if (cooldown) {
      const header = (error as { retryAfter?: string | null })?.retryAfter;
      const requested = header ? (/^\d+$/.test(header) ? Number(header) * 1000 : Date.parse(header) - Date.now()) : 0;
      budget.blockedUntil = Math.max(budget.blockedUntil, Date.now() + Math.max(cooldown,
        Number.isFinite(requested) ? Math.min(86_400_000, requested) : 0));
      budget.blockedMessage = [401, 403, 451].includes(status)
        ? `IPTV provider refused access (HTTP ${status}). Please check your login or wait before refreshing.`
        : undefined;
    }
    throw preserveAuthStatusInError(error, status);
  } finally { budget.active--; }
}

type IptvLoadOptions = {
  /** Portals that fill Live TV (see liveTvStalkerPortals); each one is its own playlist id. */
  stalkerPortals?: StalkerPortalEntry[];
  /** Single portal (older callers); used as Portal 1 when `stalkerPortals` is not given. */
  stalkerUrl?: string;
  stalkerMac?: string;
  userAgent?: string;
  /** Ask the portals again instead of reusing a channel list loaded in the last few minutes. */
  freshPortals?: boolean;
};

/** A portal's channel list is reused for this long, so editing one portal does not reload the others. */
const STALKER_LIST_TTL_MS = 5 * 60 * 1000;
const stalkerLists = new Map<string, { expires: number; task: Promise<IptvChannel[]> }>();

function loadPortalChannels(portal: StalkerPortalEntry, fresh = false): Promise<IptvChannel[]> {
  const key = JSON.stringify([portal.id, portal.portalUrl, portal.macAddress]);
  const cached = stalkerLists.get(key);
  // A load still running (expires = Infinity) is always shared, even by a fresh request.
  if (cached && (cached.expires === Infinity || (!fresh && cached.expires > Date.now()))) return cached.task;
  const entry = { expires: Infinity, task: loadStalkerChannels(portal.portalUrl, portal.macAddress, portal.id) };
  stalkerLists.set(key, entry);
  entry.task.then(() => { entry.expires = Date.now() + STALKER_LIST_TTL_MS; },
    () => { if (stalkerLists.get(key) === entry) stalkerLists.delete(key); });
  while (stalkerLists.size > 8) stalkerLists.delete(stalkerLists.keys().next().value!);
  return entry.task;
}

/**
 * Every portal's channels, one portal at a time: a portal answers in dozens
 * of paged requests, so loading several at once would multiply the load on
 * the proxy and on providers that share a host.
 */
async function loadPortals(portals: StalkerPortalEntry[], fresh: boolean, errors: NonNullable<IptvSnapshot["playlistErrors"]>, warnings: string[]) {
  const sets: IptvChannel[][] = [];
  for (const portal of portals) {
    try { sets.push(await loadPortalChannels(portal, fresh)); }
    catch (error) {
      const message = error instanceof Error ? error.message : "Could not load IPTV portal";
      const name = portal.name || "Stalker portal";
      warnings.push(`${name}: ${message}`);
      errors.push({ playlistId: portal.id, name, message });
    }
  }
  return sets;
}

function portalsOf(options: IptvLoadOptions): StalkerPortalEntry[] {
  if (options.stalkerPortals) return options.stalkerPortals;
  const legacy = legacyStalkerPortal(options.stalkerUrl, options.stalkerMac);
  return legacy ? [legacy] : [];
}

type TextValidator = (text: string) => boolean;

export type XtreamInfo = {
  baseUrl: string;
  username: string;
  password: string;
};

/** Xtream credentials from a playlist's get.php/player_api URL, or null if it isn't an Xtream playlist. */
export function xtreamInfoFromUrl(url: string): XtreamInfo | null {
  return xtreamInfoFromPlaylist(normalizeIptvInput(url));
}

export { buildXtreamPlayerApiUrl, playlistProxyHeaders, fetchXtreamJson, fetchXtreamAccountUsage };

type XtreamCategory = {
  category_id?: string | number;
  category_name?: string;
};

type XtreamStream = {
  name?: string;
  stream_id?: string | number;
  stream_icon?: string;
  epg_channel_id?: string;
  category_id?: string | number;
  num?: string | number;
  tv_archive?: number | string;
  tv_archive_duration?: number | string;
};

export function loadPlaylists() {
  return loadStored<IptvPlaylistEntry[]>(IPTV_KEY, []);
}

export function savePlaylists(playlists: IptvPlaylistEntry[]) {
  saveStored(IPTV_KEY, playlists);
}

/**
 * Try one playlist (or a Stalker portal) before saving it: the channel count,
 * or the loader's error. Uses the same loading path and cache as Live TV.
 */
export async function testIptvPlaylist(playlist: IptvPlaylistEntry | null, options: IptvLoadOptions = {}): Promise<{ ok: true; channels: number } | { ok: false; message: string }> {
  try {
    const snapshot = await loadIptvSnapshot(playlist ? [{ ...playlist, enabled: true }] : [], [], [], [], [], { freshPortals: true, ...options });
    const error = snapshot.playlistErrors?.[0];
    if (error) return { ok: false, message: error.message };
    const channels = (snapshot.allChannels ?? snapshot.channels).length;
    return channels ? { ok: true, channels } : { ok: false, message: "Playlist response did not contain any channels." };
  } catch (error) {
    return { ok: false, message: error instanceof Error ? error.message : "Could not load playlist" };
  }
}

export async function loadIptvChannels(playlists: IptvPlaylistEntry[]) {
  return (await loadIptvSnapshot(playlists)).channels;
}

export async function loadIptvSnapshot(
  playlists: IptvPlaylistEntry[],
  favoriteChannels: string[] = [],
  favoriteGroups: string[] = [],
  hiddenGroups: string[] = [],
  groupOrder: string[] = [],
  options: IptvLoadOptions = {}
): Promise<IptvSnapshot> {
  const normalizedPlaylists = normalizeIptvPlaylists(playlists);
  const enabled = normalizedPlaylists.filter((playlist) => playlist.enabled && playlist.importLiveTv !== false && playlist.m3uUrl.trim());
  const playlistWarnings: string[] = [];
  const playlistErrors: NonNullable<IptvSnapshot["playlistErrors"]> = [];
  const hostChains = new Map<string, Promise<unknown>>();
  const runForHost = <T>(playlistUrl: string, task: () => Promise<T>): Promise<T> => {
    let key = playlistUrl;
    try { key = providerHostKey(playlistUrl); } catch { /* Non-URL inputs keep their own chain. */ }
    const previous = hostChains.get(key) ?? Promise.resolve();
    const current = previous.catch(() => undefined).then(task);
    hostChains.set(key, current);
    return current;
  };
  const channelSets = await Promise.all(
    enabled.map((playlist) => runForHost(playlist.m3uUrl, async () => {
      try {
        // Xtream playlists load API-first: the JSON API is faster than a huge
        // M3U text, provides category names + EPG channel ids, and yields HLS
        // (.m3u8) stream URLs the browser can actually play.
        const isXtream = Boolean(xtreamInfoFromPlaylist(playlist.m3uUrl));
        let xtreamError: unknown = null;
        if (isXtream) {
          try {
            const xtreamChannels = await fetchXtreamChannels(playlist, options);
            if (xtreamChannels.length) return xtreamChannels;
          } catch (error) {
            xtreamError = error;
          }
        }
        if (xtreamError && shouldStopAfterXtreamError(xtreamError)) {
          throw xtreamError;
        }
        try {
          const text = await fetchPlaylistText(playlist.m3uUrl, options);
          const channels = parseM3u(text, playlist.id);
          guidesFromPlaylists.set(playlist.m3uUrl, playlistGuideUrls(text));
          if (channels.length) return channels;
        } catch (m3uError) {
          const xtreamChannels = isXtream ? [] : await fetchXtreamChannels(playlist, options).catch(() => []);
          if (xtreamChannels.length) return xtreamChannels;
          if (xtreamError && m3uError instanceof Error && /temporarily paused/i.test(m3uError.message)) {
            throw xtreamError;
          }
          throw m3uError;
        }

        const xtreamChannels = isXtream ? [] : await fetchXtreamChannels(playlist, options).catch(() => []);
        if (xtreamChannels.length) return xtreamChannels;
        throw new Error("Playlist response did not contain any channels.");
      } catch (error) {
        const message = error instanceof Error ? error.message : "Could not load playlist";
        playlistWarnings.push(`${playlist.name || playlist.m3uUrl}: ${message}`);
        playlistErrors.push({ playlistId: playlist.id, name: playlist.name || playlist.m3uUrl, message });
        return [] as IptvChannel[];
      }
    }))
  );
  // Portals after the playlists, as the single portal always was.
  channelSets.push(...await loadPortals(portalsOf(options), Boolean(options.freshPortals), playlistErrors, playlistWarnings));
  const catchupDisabled = new Set(enabled.filter(p => p.enableCatchup === false).map(p => p.id));
  const allChannels = channelSets.flat().map(channel => catchupDisabled.has(channel.id.split(':')[0])
    ? { ...channel, catchupDays: undefined, catchupType: undefined, catchupSource: undefined, catchupAvailable: false } : channel);
  const channels = accessibleChannels(allChannels, hiddenGroups);
  // Xtream channels get now/next on demand from the panel's JSON EPG (fast,
  // per-channel); only non-Xtream channels need the upfront XMLTV pass.
  const xtreamPlaylistIds = new Set(enabled.filter((playlist) => xtreamInfoFromPlaylist(playlist.m3uUrl)).map((playlist) => playlist.id));
  const xmltvChannels = channels.filter((channel) => !xtreamPlaylistIds.has(channel.id.split(":")[0] ?? ""));
  const skipInitialEpg = xmltvChannels.length > LARGE_IPTV_LIST_CHANNEL_COUNT;
  // Channels must not wait for a potentially huge XMLTV response. The visible
  // window requests its guide independently after the snapshot is painted.
  const nowNext = {};
  const epgWarning = skipInitialEpg
    ? `Guide loads on demand for this ${channels.length.toLocaleString()} channel playlist, so Live TV opens fast without parsing the full EPG upfront.`
    : undefined;
  const hidden = new Set(hiddenGroups);
  const grouped = channels.reduce<Record<string, IptvChannel[]>>((acc, channel) => {
    const group = channel.group || "Uncategorized";
    if (hidden.has(group) || hidden.has(groupKey(channel))) return acc;
    (acc[group] ??= []).push(channel);
    return acc;
  }, {});
  const orderedGroups = orderGroups(grouped, groupOrder, channels);
  return {
    channels,
    allChannels,
    grouped: Object.fromEntries(orderedGroups.map((group) => [group, grouped[group]])),
    nowNext,
    favoriteChannels,
    favoriteGroups,
    hiddenGroups,
    groupOrder,
    playlistWarnings,
    playlistErrors,
    epgWarning,
    loadedAt: Date.now()
  };
}

/** `perChannel`: how many programmes to ask an Xtream panel for; other guides are complete either way. */
export async function loadIptvGuideForChannels(playlists: IptvPlaylistEntry[], channels: IptvChannel[], perChannel = 8) {
  if (!channels.length) return {} as Record<string, IptvNowNext>;
  const normalizedPlaylists = normalizeIptvPlaylists(playlists);
  const enabled = normalizedPlaylists.filter((playlist) => playlist.enabled && playlist.importLiveTv !== false && playlist.enableEpg !== false && playlist.m3uUrl.trim());
  if (!enabled.length) return loadStalkerGuide(channels);

  // Xtream channels get their guide from the panel's own per-channel EPG API —
  // instant JSON now/next without downloading a multi-megabyte XMLTV file.
  // Everything else falls back to the XMLTV path.
  const byPlaylist = new Map(enabled.map((playlist) => [playlist.id, playlist]));
  const xtreamChannels: Array<{ info: XtreamInfo; channel: IptvChannel; streamId: string }> = [];
  const xmltvChannels: IptvChannel[] = [];
  // Channels of an add-on have no guide of their own: the playlists' XMLTV guides may know
  // them by name. An Xtream panel's XMLTV is left alone, the browser never downloads that.
  const guidePlaylists = enabled.filter((playlist) => !xtreamInfoFromPlaylist(playlist.m3uUrl));
  for (const channel of channels) {
    if (isAddonChannelId(channel.id)) { if (guidePlaylists.length) xmltvChannels.push(channel); continue; }
    const playlist = byPlaylist.get(channel.id.split(":")[0] ?? "");
    if (!playlist) continue;
    const info = playlist ? xtreamInfoFromPlaylist(playlist.m3uUrl) : null;
    const streamId = info ? xtreamStreamIdFromUrl(channel.streamUrl) : null;
    if (info && streamId) xtreamChannels.push({ info, channel, streamId });
    else xmltvChannels.push(channel);
  }

  const [xtreamGuide, xmltvGuide, stalkerGuide] = await Promise.all([
    loadXtreamGuide(xtreamChannels, perChannel),
    xmltvChannels.length ? loadNowNext(enabled, xmltvChannels).catch(() => ({} as Record<string, IptvNowNext>)) : Promise.resolve({} as Record<string, IptvNowNext>),
    loadStalkerGuide(channels)
  ]);
  return { ...xmltvGuide, ...xtreamGuide, ...stalkerGuide };
}

function xtreamStreamIdFromUrl(url: string) {
  return url.match(/\/(\d+)\.(?:m3u8|ts)(?:[?#]|$)/i)?.[1] ?? url.match(/\/live\/[^/]+\/[^/]+\/(\d+)(?:[?#]|$)/i)?.[1] ?? null;
}

type XtreamEpgListing = {
  title?: string;
  description?: string;
  start?: string;
  start_timestamp?: string | number;
  stop_timestamp?: string | number;
};

function decodeXtreamText(value?: string) {
  if (!value) return "";
  try {
    // Xtream EPG titles are base64-encoded UTF-8.
    return decodeURIComponent(escape(atob(value)));
  } catch {
    return value;
  }
}

async function loadXtreamGuide(entries: Array<{ info: XtreamInfo; channel: IptvChannel; streamId: string }>, perChannel: number) {
  const guide: Record<string, IptvNowNext> = {};
  if (!entries.length) return guide;
  const results = await mapWithConcurrency(entries, 6, async (entry) => {
    const target = new URL(`${entry.info.baseUrl.replace(/\/+$/, "")}/player_api.php`);
    target.searchParams.set("username", entry.info.username);
    target.searchParams.set("password", entry.info.password);
    target.searchParams.set("action", "get_short_epg");
    target.searchParams.set("stream_id", entry.streamId);
    target.searchParams.set("limit", String(perChannel));
    const data = await fetchXtreamJson<{ epg_listings?: XtreamEpgListing[] }>(target.toString(), playlistProxyHeaders()).catch(() => null);
    const programs: IptvProgram[] = (data?.epg_listings ?? [])
      .map((listing) => ({
        title: decodeXtreamText(listing.title) || "Untitled",
        description: decodeXtreamText(listing.description),
        startUtcMillis: Number(listing.start_timestamp) * 1000,
        endUtcMillis: Number(listing.stop_timestamp) * 1000
      }))
      .filter((program) => Number.isFinite(program.startUtcMillis) && program.startUtcMillis > 0 && program.endUtcMillis > program.startUtcMillis);
    return { channelId: entry.channel.id, programs };
  });
  const now = Date.now();
  for (const result of results) {
    if (!result || !result.programs.length) continue;
    const sorted = result.programs.sort((a, b) => a.startUtcMillis - b.startUtcMillis);
    const live = sorted.find((program) => now >= program.startUtcMillis && now < program.endUtcMillis);
    const future = sorted.filter((program) => program.startUtcMillis > now);
    guide[result.channelId] = {
      now: live,
      next: future[0],
      later: future[1],
      upcoming: future.slice(0, perChannel),
      recent: []
    };
  }
  return guide;
}

export type CatchupProgram = IptvProgram & { hasArchive: boolean };

function xtreamInfoForChannel(playlists: IptvPlaylistEntry[], channel: IptvChannel) {
  const playlistId = channel.id.split(":")[0] ?? "";
  const playlist = normalizeIptvPlaylists(playlists).find((entry) => entry.id === playlistId && entry.enabled && entry.importLiveTv !== false && entry.enableEpg !== false && entry.enableCatchup !== false);
  return playlist ? xtreamInfoFromPlaylist(playlist.m3uUrl) : null;
}

/** Past programmes available for catch-up on an Xtream channel (tv_archive). */
export async function loadXtreamCatchup(playlists: IptvPlaylistEntry[], channel: IptvChannel): Promise<CatchupProgram[]> {
  const info = xtreamInfoForChannel(playlists, channel);
  const streamId = info ? xtreamStreamIdFromUrl(channel.streamUrl) : null;
  if (!info || !streamId) return [];
  const target = new URL(`${info.baseUrl.replace(/\/+$/, "")}/player_api.php`);
  target.searchParams.set("username", info.username);
  target.searchParams.set("password", info.password);
  target.searchParams.set("action", "get_simple_data_table");
  target.searchParams.set("stream_id", streamId);
  const [data] = await Promise.all([
    fetchXtreamJson<{ epg_listings?: Array<XtreamEpgListing & { has_archive?: number | string }> }>(
      target.toString(),
      playlistProxyHeaders()
    ).catch(() => null),
    learnXtreamServerZone(info)
  ]);
  rememberXtreamGuideOffset(info.baseUrl, data?.epg_listings ?? []);
  const now = Date.now();
  const oldest = now - (channel.catchupDays || 1) * 24 * 60 * 60 * 1000;
  return (data?.epg_listings ?? [])
    .map((listing) => ({
      title: decodeXtreamText(listing.title) || "Untitled",
      description: decodeXtreamText(listing.description),
      startUtcMillis: Number(listing.start_timestamp) * 1000,
      endUtcMillis: Number(listing.stop_timestamp) * 1000,
      hasArchive: Number(listing.has_archive) === 1
    }))
    .filter((program) =>
      program.hasArchive &&
      Number.isFinite(program.startUtcMillis) &&
      program.endUtcMillis > program.startUtcMillis &&
      program.endUtcMillis <= now &&
      program.startUtcMillis >= oldest
    )
    .sort((a, b) => b.startUtcMillis - a.startUtcMillis)
    .slice(0, 40);
}

// The panel's wall-clock zone, per panel. Timeshift starts are read in it,
// so a viewer abroad (or a panel hosted in another zone) used to request the
// wrong hour and got "no stream".
const XTREAM_SERVER_ZONES = new Map<string, string>();
const XTREAM_GUIDE_OFFSETS = new Map<string, number>();
const XTREAM_ZONE_CHECKED = new Map<string, number>();

function zoneIsValid(zone: string) {
  try {
    new Intl.DateTimeFormat("en-US", { timeZone: zone });
    return true;
  } catch {
    return false;
  }
}

/** Reads `server_info.timezone` (or the clock offset) from the account answer, at most every 12 h. */
async function learnXtreamServerZone(info: { baseUrl: string; username: string; password: string }) {
  const key = info.baseUrl;
  const checked = XTREAM_ZONE_CHECKED.get(key) ?? 0;
  if (Date.now() - checked < 12 * 60 * 60 * 1000) return;
  XTREAM_ZONE_CHECKED.set(key, Date.now());
  const target = new URL(`${info.baseUrl.replace(/\/+$/, "")}/player_api.php`);
  target.searchParams.set("username", info.username);
  target.searchParams.set("password", info.password);
  const data = await fetchXtreamJson<{ server_info?: { timezone?: string; timestamp_now?: string | number; time_now?: string } }>(
    target.toString(),
    playlistProxyHeaders()
  ).catch(() => null);
  const server = data?.server_info;
  if (server?.timezone && zoneIsValid(server.timezone.trim())) {
    XTREAM_SERVER_ZONES.set(key, server.timezone.trim());
    return;
  }
  const epoch = Number(server?.timestamp_now);
  const wall = server?.time_now ? Date.parse(`${server.time_now.trim().replace(" ", "T")}Z`) : NaN;
  if (Number.isFinite(epoch) && Number.isFinite(wall)) {
    const quarterHours = Math.round((wall / 1000 - epoch) / 900);
    if (Math.abs(quarterHours) <= 18 * 4) XTREAM_GUIDE_OFFSETS.set(key, quarterHours * 900 * 1000);
  }
}

/** The guide's `start` text is panel wall-clock time; its epoch twin gives the offset. */
function rememberXtreamGuideOffset(baseUrl: string, listings: XtreamEpgListing[]) {
  if (XTREAM_GUIDE_OFFSETS.has(baseUrl)) return;
  const sample = listings.find((listing) => listing.start && listing.start_timestamp);
  if (!sample?.start) return;
  const wall = Date.parse(`${sample.start.trim().replace(" ", "T")}Z`);
  const epoch = Number(sample.start_timestamp) * 1000;
  if (!Number.isFinite(wall) || !Number.isFinite(epoch)) return;
  const offset = Math.round((wall - epoch) / 900_000) * 900_000;
  if (Math.abs(offset) <= 18 * 3_600_000) XTREAM_GUIDE_OFFSETS.set(baseUrl, offset);
}

/** `YYYY-MM-DD:HH-MM` for a timeshift start, in the panel's zone when known. */
export function xtreamTimeshiftStamp(startUtcMillis: number, serverZone?: string, offsetMs?: number): string {
  const pad = (value: number) => String(value).padStart(2, "0");
  if (serverZone) {
    const parts = Object.fromEntries(
      new Intl.DateTimeFormat("en-CA", {
        timeZone: serverZone,
        year: "numeric",
        month: "2-digit",
        day: "2-digit",
        hour: "2-digit",
        minute: "2-digit",
        hourCycle: "h23"
      }).formatToParts(new Date(startUtcMillis)).map((part) => [part.type, part.value])
    );
    return `${parts.year}-${parts.month}-${parts.day}:${parts.hour}-${parts.minute}`;
  }
  if (offsetMs !== undefined) {
    const shifted = new Date(startUtcMillis + offsetMs);
    return `${shifted.getUTCFullYear()}-${pad(shifted.getUTCMonth() + 1)}-${pad(shifted.getUTCDate())}:${pad(shifted.getUTCHours())}-${pad(shifted.getUTCMinutes())}`;
  }
  // Unknown panel zone: the viewer's zone matches panels sold for a local market.
  const start = new Date(startUtcMillis);
  return `${start.getFullYear()}-${pad(start.getMonth() + 1)}-${pad(start.getDate())}:${pad(start.getHours())}-${pad(start.getMinutes())}`;
}

/**
 * Xtream timeshift URL for a finished programme:
 * {base}/timeshift/{user}/{pass}/{durationMinutes}/{YYYY-MM-DD:HH-MM}/{id}.m3u8
 * The start stamp is in the panel's own time zone (server_info, else the
 * guide's clock offset, else the viewer's zone).
 */
export function buildXtreamCatchupUrl(playlists: IptvPlaylistEntry[], channel: IptvChannel, program: IptvProgram): string | null {
  const info = xtreamInfoForChannel(playlists, channel);
  const streamId = info ? xtreamStreamIdFromUrl(channel.streamUrl) : null;
  if (!info || !streamId) return null;
  const stamp = xtreamTimeshiftStamp(program.startUtcMillis, XTREAM_SERVER_ZONES.get(info.baseUrl), XTREAM_GUIDE_OFFSETS.get(info.baseUrl));
  const durationMinutes = Math.max(1, Math.ceil((program.endUtcMillis - program.startUtcMillis) / 60000));
  const base = info.baseUrl.replace(/\/+$/, "");
  return `${base}/timeshift/${encodeURIComponent(info.username)}/${encodeURIComponent(info.password)}/${durationMinutes}/${stamp}/${streamId}.m3u8`;
}

async function mapWithConcurrency<T, R>(items: T[], limit: number, task: (item: T) => Promise<R>): Promise<Array<R | null>> {
  const results: Array<R | null> = new Array(items.length).fill(null);
  let cursor = 0;
  const workers = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (cursor < items.length) {
      const index = cursor;
      cursor += 1;
      results[index] = await task(items[index]).catch(() => null);
    }
  });
  await Promise.all(workers);
  return results;
}

function playlistTextUrl(url: string, headers?: Record<string, string>) {
  const target = new URL(proxiedUrl(url, headers));
  target.searchParams.set("rewrite", "0");
  return target.toString();
}

function proxyPreferenceKey(url: string, headers: Record<string, string>) {
  const endpoint = new URL(url);
  // API actions share routing, but not with other endpoints, accounts or headers.
  if (/\/player_api\.php$/i.test(endpoint.pathname)) {
    endpoint.searchParams.delete("action");
    endpoint.searchParams.delete("stream_id");
  }
  endpoint.searchParams.sort();
  return JSON.stringify([endpoint.toString(), Object.entries(headers).sort(([a], [b]) => a.localeCompare(b))]);
}

function rememberProxyPreference(key: string) {
  proxyPreferences.delete(key);
  proxyPreferences.set(key, Date.now() + 900_000);
  while (proxyPreferences.size > 128) proxyPreferences.delete(proxyPreferences.keys().next().value!);
}

function shouldStopAfterXtreamError(error: unknown) {
  const status = Number((error as { status?: number })?.status);
  return [401, 403].includes(status) || shouldStopFallback(error);
}

async function fetchPlaylistText(url: string, options: IptvLoadOptions = {}) {
  return cachedRemoteText(
    `playlist:${url}`,
    PLAYLIST_TTL_MS,
    async () => {
      const headers = playlistProxyHeaders(options.userAgent);
      const preferenceKey = proxyPreferenceKey(url, headers);
      const preferProxy = Date.now() < (proxyPreferences.get(preferenceKey) ?? 0);
      const candidates: Array<{ label: string; isDirect?: boolean; load: () => Promise<string> }> = [
        ...(preferProxy ? [] : [{ label: "direct", isDirect: true, load: () => providerTextRequest(url, url, { deferAuthCooldown: true }) }]),
        { label: "proxy", load: () => providerTextRequest(url, playlistTextUrl(url), { deferAuthCooldown: true }) },
        { label: "proxy with media headers", load: () => providerTextRequest(url, playlistTextUrl(url, headers)) }
      ];
      const errors: string[] = [];

      for (const candidate of candidates) {
        try {
          const text = await candidate.load();
          assertPlaylistText(text);
          if (!candidate.isDirect && !preferProxy) {
            rememberProxyPreference(preferenceKey);
          }
          return text;
        } catch (error) {
          errors.push(`${candidate.label}: ${error instanceof Error ? error.message : "failed"}`);
          if (shouldStopFallback(error)) {
            break;
          }
        }
      }

      throw new Error(errors.join("; "));
    },
    isPlaylistText
  );
}

export function normalizeIptvPlaylists(playlists: IptvPlaylistEntry[]) {
  return repairIptvPlaylistIds(playlists
    .map((playlist, index) => normalizeIptvPlaylist(playlist, index))
    .filter((playlist): playlist is IptvPlaylistEntry => Boolean(playlist)));
}

export function accessibleChannels(channels: IptvChannel[], hiddenGroups: string[]) {
  const hidden = new Set(hiddenGroups);
  return channels.filter((channel) => !hidden.has(channel.group || "Uncategorized") && !hidden.has(groupKey(channel)));
}

export function normalizeIptvPlaylist(playlist: IptvPlaylistEntry, index = 0): IptvPlaylistEntry | null {
  const m3uUrl = normalizeIptvInput(playlist.m3uUrl);
  if (!m3uUrl) return null;
  const epgUrls = normalizeEpgInputs([playlist.epgUrl, ...(playlist.epgUrls ?? [])].filter(Boolean).join("\n"));
  return {
    id: playlist.id?.trim() || `list_${index + 1}`,
    name: playlist.name?.trim() || `List ${index + 1}`,
    m3uUrl,
    epgUrl: epgUrls[0] ?? "",
    epgUrls,
    enabled: playlist.enabled !== false,
    ...(playlist.importLiveTv !== undefined ? { importLiveTv: playlist.importLiveTv } : {}),
    ...(playlist.importVod !== undefined ? { importVod: playlist.importVod } : {}),
    ...(playlist.importSeries !== undefined ? { importSeries: playlist.importSeries } : {}),
    ...(playlist.enableEpg !== undefined ? { enableEpg: playlist.enableEpg } : {}),
    ...(playlist.enableCatchup !== undefined ? { enableCatchup: playlist.enableCatchup } : {}),
    ...(playlist.backupUrls?.length ? { backupUrls: playlist.backupUrls } : {})
  };
}

export function normalizeIptvInput(raw: string): string {
  const trimmed = decodeLegacyBase64Url(raw.trim()) ?? raw.trim();
  if (!trimmed) return "";
  const triplet = extractXtreamTriplet(trimmed);
  if (triplet) return buildXtreamM3uUrl(triplet.baseUrl, triplet.username, triplet.password);
  const parsed = parseUrl(trimmed);
  if (!parsed) return trimmed;
  const creds = xtreamCredentialsFromUrl(parsed);
  if (creds && isXtreamUrl(parsed)) return buildXtreamM3uUrl(xtreamBaseUrl(parsed), creds.username, creds.password);
  return trimmed;
}

export function normalizeEpgInputs(raw: string): string[] {
  const trimmed = decodeLegacyBase64Url(raw.trim()) ?? raw.trim();
  if (!trimmed) return [];
  const triplet = extractXtreamTriplet(trimmed);
  if (triplet) return [buildXtreamEpgUrl(triplet.baseUrl, triplet.username, triplet.password)];
  const urls = trimmed.match(/https?:\/\/[^\s,;|]+/gi);
  if (urls && urls.length > 1) return [...new Set(urls.flatMap(normalizeEpgInputs))];
  const parts = trimmed.split(/[\n\r,;|]+/).map((part) => part.trim()).filter(Boolean);
  if (parts.length > 1) return [...new Set(parts.flatMap(normalizeEpgInputs))];
  const parsed = parseUrl(trimmed);
  if (!parsed) return [trimmed];
  const creds = xtreamCredentialsFromUrl(parsed);
  if (creds && isXtreamUrl(parsed)) return [buildXtreamEpgUrl(xtreamBaseUrl(parsed), creds.username, creds.password)];
  return [trimmed];
}

/** `playlistId|group`, the key Android uses for hidden, ordered, favourite and renamed categories. */
export function groupKey(channel: Pick<IptvChannel, "id" | "group">) {
  return `${channelPlaylistId(channel.id)}|${channel.group?.trim() || "Ungrouped"}`;
}

function parseUrl(value: string) {
  try {
    return new URL(value);
  } catch {
    return null;
  }
}

function decodeLegacyBase64Url(value: string): string | null {
  if (value.length < 12 || value.includes("://") || /\s/.test(value)) return null;
  try {
    const decoded = atob(value.replace(/-/g, "+").replace(/_/g, "/")).trim();
    return /^https?:\/\//i.test(decoded) ? decoded : null;
  } catch {
    return null;
  }
}

function extractXtreamTriplet(raw: string): { baseUrl: string; username: string; password: string } | null {
  const parts = raw
    .split(/\s+/)
    .map((part) => part.trim())
    .filter(Boolean);
  const lineParts = raw
    .split(/[\n\r]+/)
    .map((part) => part.trim())
    .filter(Boolean);
  const chosen = lineParts.length >= 3 ? lineParts : parts;
  if (chosen.length < 3) return null;
  const host = chosen[0];
  const username = chosen[1];
  const password = chosen[2];
  const baseUrl = normalizeXtreamHost(host);
  return baseUrl && username && password ? { baseUrl, username, password } : null;
}

function normalizeXtreamHost(host: string): string | null {
  const cleaned = host
    .trim()
    .replace(/^xtream:\/\//i, "")
    .replace(/^xstream:\/\//i, "")
    .replace(/^xtreamcodes:\/\//i, "")
    .replace(/^xc:\/\//i, "")
    .replace(/^http:\/(?!\/)/i, "http://")
    .replace(/^https:\/(?!\/)/i, "https://")
    .replace(/\/+$/, "");
  if (!cleaned) return null;
  return /^https?:\/\//i.test(cleaned) ? cleaned : `http://${cleaned}`;
}

function isXtreamUrl(url: URL) {
  const path = url.pathname.toLowerCase();
  return path.endsWith("/get.php") || path.endsWith("/xmltv.php") || path.endsWith("/player_api.php");
}

function xtreamCredentialsFromUrl(url: URL) {
  const username = url.searchParams.get("username") || url.searchParams.get("user") || url.searchParams.get("uname") || "";
  const password = url.searchParams.get("password") || url.searchParams.get("pass") || url.searchParams.get("pwd") || "";
  return username.trim() && password.trim() ? { username: username.trim(), password: password.trim() } : null;
}

function xtreamBaseUrl(url: URL) {
  const base = `${url.protocol}//${url.host}${url.pathname}`
    .replace(/\/(?:get|xmltv|player_api)\.php$/i, "")
    .replace(/\/+$/, "");
  return base;
}

function buildXtreamM3uUrl(baseUrl: string, username: string, password: string) {
  const target = new URL(`${baseUrl.replace(/\/+$/, "")}/get.php`);
  target.searchParams.set("username", username.trim());
  target.searchParams.set("password", password.trim());
  target.searchParams.set("type", "m3u_plus");
  target.searchParams.set("output", "m3u8");
  return target.toString();
}

function buildXtreamEpgUrl(baseUrl: string, username: string, password: string) {
  const target = new URL(`${baseUrl.replace(/\/+$/, "")}/xmltv.php`);
  target.searchParams.set("username", username.trim());
  target.searchParams.set("password", password.trim());
  return target.toString();
}

function buildXtreamPlayerApiUrl(baseUrl: string, username: string, password: string, action?: string) {
  const target = new URL(`${baseUrl.replace(/\/+$/, "")}/player_api.php`);
  target.searchParams.set("username", username.trim());
  target.searchParams.set("password", password.trim());
  if (action) target.searchParams.set("action", action);
  return target.toString();
}

function xtreamInfoFromPlaylist(url: string): XtreamInfo | null {
  const parsed = parseUrl(url);
  if (!parsed) return null;
  const creds = xtreamCredentialsFromUrl(parsed);
  if (!creds || !isXtreamUrl(parsed)) return null;
  return {
    baseUrl: xtreamBaseUrl(parsed),
    username: creds.username,
    password: creds.password
  };
}

function playlistProxyHeaders(userAgent?: string) {
  const trimmedUserAgent = userAgent?.trim() || DEFAULT_IPTV_USER_AGENT;
  return {
    Accept: "*/*",
    "User-Agent": trimmedUserAgent,
    "Icy-MetaData": "1"
  };
}

async function fetchXtreamChannels(playlist: IptvPlaylistEntry, options: IptvLoadOptions = {}) {
  const info = xtreamInfoFromPlaylist(playlist.m3uUrl);
  if (!info) return [] as IptvChannel[];
  const headers = playlistProxyHeaders(options.userAgent);
  const streamsUrl = buildXtreamPlayerApiUrl(info.baseUrl, info.username, info.password, "get_live_streams");
  const categoriesUrl = buildXtreamPlayerApiUrl(info.baseUrl, info.username, info.password, "get_live_categories");
  const [streams, categories] = await Promise.all([
    fetchXtreamJson<XtreamStream[]>(streamsUrl, headers),
    fetchXtreamJson<XtreamCategory[]>(categoriesUrl, headers).catch(() => [] as XtreamCategory[])
  ]);
  if (!Array.isArray(streams)) return [];
  const groupById = new Map(
    categories
      .map((category) => [String(category.category_id ?? ""), category.category_name?.trim() ?? ""])
      .filter((entry): entry is [string, string] => Boolean(entry[0] && entry[1]))
  );
  const seen = new Set<string>();

  return streams.flatMap((stream) => {
    const streamId = String(stream.stream_id ?? "").trim();
    if (!streamId) return [];
    const streamUrl = buildXtreamStreamUrl(info, streamId);
    // Match Android's provider identity; the browser uses HLS while Android
    // may use TS, so hashing the playback URL creates different favorites.
    const id = `${playlist.id}:xtream:${streamId}`;
    if (seen.has(id)) return [];
    seen.add(id);
    const group = groupById.get(String(stream.category_id ?? "")) || "Uncategorized";
    const name = stream.name?.trim() || `Channel ${streamId}`;
    // tv_archive=1 means the panel keeps a rolling archive of this channel
    // (catch-up); tv_archive_duration is how many days back it reaches.
    const archiveDays = Number(stream.tv_archive) ? Number(stream.tv_archive_duration) || 1 : 0;
    return [{
      id,
      name,
      group,
      logo: stream.stream_icon?.trim() || undefined,
      tvgId: stream.epg_channel_id?.trim() || undefined,
      number: stream.num === undefined ? undefined : String(stream.num),
      qualityLabel: inferQualityLabel(name, group),
      catchupDays: archiveDays,
      catchupType: archiveDays ? "xtream" : undefined,
      streamUrl
    } satisfies IptvChannel];
  });
}

function buildXtreamStreamUrl(info: XtreamInfo, streamId: string) {
  const base = info.baseUrl.replace(/\/+$/, "");
  return `${base}/live/${encodeURIComponent(info.username)}/${encodeURIComponent(info.password)}/${encodeURIComponent(streamId)}.m3u8`;
}

async function fetchXtreamJson<T>(url: string, headers: Record<string, string>) {
  const key = `${url}|${JSON.stringify(headers)}`;
  const cached = guideApiCache.get(key);
  if (cached && cached.expires > Date.now()) return cached.data as T;
  const existing = apiInFlight.get(key);
  if (existing) return existing as Promise<T>;
  const task = (async () => {
    const load = () => xtreamApiText(url, headers);
    const action = new URL(url).searchParams.get("action");
    const guide = action === "get_short_epg" || action === "get_simple_data_table";
    const text = guide ? await load() : await cachedRemoteText(`api:${key}`, PLAYLIST_TTL_MS, load);
    const data = jsonFromText<T>(text);
    if (guide) {
      const empty = !(data as { epg_listings?: unknown[] })?.epg_listings?.length;
      guideApiCache.set(key, { data, expires: Date.now() + (empty ? 600_000 : 120_000) });
      while (guideApiCache.size > 128) guideApiCache.delete(guideApiCache.keys().next().value!);
    }
    return data;
  })();
  apiInFlight.set(key, task);
  try { return await task; } finally { if (apiInFlight.get(key) === task) apiInFlight.delete(key); }
}

async function requestWithProxyFallback(
  url: string,
  headers: Record<string, string>,
  validate?: (text: string) => void
): Promise<string> {
  const preferenceKey = proxyPreferenceKey(url, headers);
  const preferProxy = Date.now() < (proxyPreferences.get(preferenceKey) ?? 0);
  if (!preferProxy) {
    try {
      const text = await providerTextRequest(url, url, { deferAuthCooldown: true });
      validate?.(text);
      return text;
    } catch (error) {
      if (shouldStopFallback(error)) throw error;
    }
  }
  const text = await providerTextRequest(url, playlistTextUrl(url, headers));
  validate?.(text);
  if (!preferProxy) rememberProxyPreference(preferenceKey);
  return text;
}

/** player_api.php text, directly and then through the app proxy (panels without CORS), both behind the provider request guard. */
async function xtreamApiText(url: string, headers: Record<string, string>) {
  return requestWithProxyFallback(url, headers, (text) => {
    jsonFromText(text);
  });
}

/**
 * The line's connection count from player_api.php user_info, which opens no
 * stream. Never cached (the numbers change by the second); asks made at the
 * same time share one request. Null when the panel does not say.
 */
async function fetchXtreamAccountUsage(info: XtreamInfo, headers: Record<string, string>): Promise<{ active: number; max: number } | null> {
  const url = buildXtreamPlayerApiUrl(info.baseUrl, info.username, info.password);
  const key = `usage|${url}`;
  const existing = apiInFlight.get(key);
  if (existing) return existing as Promise<{ active: number; max: number } | null>;
  const task = (async () => {
    const user = jsonFromText<{ user_info?: { active_cons?: unknown; max_connections?: unknown } }>(await xtreamApiText(url, headers))?.user_info;
    const active = Number(user?.active_cons);
    const max = Number(user?.max_connections);
    return user && Number.isFinite(active) && Number.isFinite(max) ? { active, max } : null;
  })();
  apiInFlight.set(key, task);
  try { return await task; } finally { if (apiInFlight.get(key) === task) apiInFlight.delete(key); }
}

function jsonFromText<T>(text: string) {
  if (isHtmlText(text)) throw new Error("The remote service returned an HTML error page instead of API data.");
  return JSON.parse(text) as T;
}

function isHtmlText(text: string) {
  const trimmed = text.trimStart().slice(0, 600).toLowerCase();
  return trimmed.startsWith("<!doctype html") || trimmed.startsWith("<html") || trimmed.includes("<html") || trimmed.includes("<head");
}

function isPlaylistText(text: string) {
  const trimmed = text.trimStart();
  return trimmed.startsWith("#EXTM3U") || trimmed.includes("#EXTINF");
}

function assertPlaylistText(text: string) {
  if (isPlaylistText(text)) return;
  if (isHtmlText(text)) throw new Error("The provider returned an HTML page instead of an M3U playlist.");
  throw new Error("The provider returned data, but it was not an M3U playlist.");
}

function orderGroups(grouped: Record<string, IptvChannel[]>, groupOrder: string[], channels: IptvChannel[]) {
  if (!groupOrder.length) return Object.keys(grouped);
  const firstChannelByGroup = channels.reduce<Record<string, IptvChannel>>((acc, channel) => {
    const group = channel.group || "Uncategorized";
    if (!acc[group]) acc[group] = channel;
    return acc;
  }, {});
  const orderMap = new Map(groupOrder.map((group, index) => [group, index]));
  return Object.keys(grouped).sort((a, b) => {
    const aKey = firstChannelByGroup[a] ? groupKey(firstChannelByGroup[a]) : a;
    const bKey = firstChannelByGroup[b] ? groupKey(firstChannelByGroup[b]) : b;
    const ai = orderMap.get(aKey) ?? orderMap.get(a) ?? Number.MAX_SAFE_INTEGER;
    const bi = orderMap.get(bKey) ?? orderMap.get(b) ?? Number.MAX_SAFE_INTEGER;
    return ai === bi ? 0 : ai - bi;
  });
}

const CATCHUP_DAYS = ["catchup-days", "timeshift", "tvg-rec"];
const CATCHUP_TYPE = ["catchup", "catchup-type"];

/** Android builds the same id, so a favorite made in one app works in the other. */
function repeatedChannelId(firstId: string, group: string) {
  return `${firstId}~g${sha1Hex(group.trim()).slice(0, 8)}`;
}

/** The guide addresses a playlist names in its own "#EXTM3U" line. */
export function playlistGuideUrls(text: string): string[] {
  const line = text.slice(0, 16_384).match(/^\s*#EXTM3U([^\r\n]*)/i)?.[1] ?? "";
  const raw = ["url-tvg", "x-tvg-url", "tvg-url"].map((name) => attr(line, name)).filter(Boolean).join(",");
  return [...new Set(raw.split(",").map((url) => decodeXml(url.trim())).filter((url) => /^https?:\/\//i.test(url)))].slice(0, 2);
}

/** By playlist address: what {@link playlistGuideUrls} found when its channels were read. */
const guidesFromPlaylists = new Map<string, string[]>();

export function parseM3u(text: string, playlistId = "default") {
  const lines = text.split(/\r?\n/);
  const channels: IptvChannel[] = [];
  const seen = new Set<string>();
  const firstGroupById = new Map<string, string>();
  let pending: Record<string, string> | null = null;
  let requestHeaders: Record<string, string> = Object.create(null);
  // What the "#EXTM3U" line sets for every channel, and the group of the last "#EXTGRP" line.
  let playlistLine = "";
  let openGroup = "";

  for (const rawLine of lines) {
    const line = rawLine.trim();
    if (/^#EXTM3U/i.test(line)) {
      playlistLine = line;
    } else if (/^#EXTGRP:/i.test(line)) {
      openGroup = line.slice("#EXTGRP:".length).trim();
    } else if (/^#EXTINF:/i.test(line)) {
      // Header values can contain commas; only an unquoted comma starts the title.
      const [, metadata = line, title = ""] = line.match(/^#EXTINF:((?:[^"',]|"[^"]*"|'[^']*')*),(.*)$/i) ?? [];
      pending = {
        name: attr(metadata, "tvg-name") || title.trim() || "Unknown Channel",
        // Android: a blank group-title counts as missing.
        group: attr(metadata, "group-title").trim() ? attr(metadata, "group-title") : "",
        logo: attr(metadata, "tvg-logo"),
        tvgId: attr(metadata, "tvg-id"),
        number: firstAttr(metadata, ["tvg-chno", "tvg-ch-number", "channel-number", "ch-number", "number"]),
        catchupDays: firstAttr(metadata, CATCHUP_DAYS) || firstAttr(playlistLine, CATCHUP_DAYS),
        catchupType: firstAttr(metadata, CATCHUP_TYPE) || firstAttr(playlistLine, CATCHUP_TYPE),
        catchupSource: attr(metadata, "catchup-source") || attr(playlistLine, "catchup-source"),
        language: firstAttr(metadata, ["tvg-language", "tvg-lang", "language", "lang"]),
        country: firstAttr(metadata, ["tvg-country", "country"]),
        qualityLabel: firstAttr(metadata, ["quality", "tvg-quality", "resolution"])
      };
      // Options may also stand above this line, so they are only cleared after an address.
      for (const match of metadata.matchAll(/(?:^|\s)([\w-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))/g)) {
        const name = m3uHeaderName(match[1]);
        if (name) setM3uHeader(requestHeaders, name, match[2] ?? match[3] ?? match[4] ?? "");
      }
    } else if (/^#EXTVLCOPT:/i.test(line)) {
      const option = line.match(/^#EXTVLCOPT:\s*([^=]+)=(.*)$/i);
      const name = option && m3uHeaderName(option[1]);
      if (name && option) setM3uHeader(requestHeaders, name, option[2].trim().replace(/^(["'])(.*)\1$/, "$2"));
    } else if (line && !line.startsWith("#")) {
      const entry = pending;
      const headers = requestHeaders;
      pending = null;
      requestHeaders = Object.create(null);
      if (!entry || isDividerChannelName(entry.name)) continue;
      const pipe = line.indexOf("|");
      const streamUrl = (pipe < 0 ? line : line.slice(0, pipe)).trim();
      // URL headers override entry options, without decoding/re-serializing a signed stream URL.
      if (pipe >= 0) {
        for (const [name, value] of new URLSearchParams(line.slice(pipe + 1).replace(/\|/g, "&"))) {
          setM3uHeader(headers, name, value);
        }
      }
      if (!streamUrl) continue;
      const group = entry.group || openGroup || "Uncategorized";
      const firstId = `${playlistId}:${buildChannelId(streamUrl, entry.tvgId)}`;
      // The same channel in another group is a row of its own there; favorites keep the first id.
      const firstGroup = firstGroupById.get(firstId);
      const id = firstGroup === undefined || firstGroup === group ? firstId : repeatedChannelId(firstId, group);
      if (seen.has(id)) continue;
      seen.add(id);
      if (firstGroup === undefined) firstGroupById.set(firstId, group);
      channels.push({
        id,
        name: entry.name || "Channel",
        group,
        logo: entry.logo,
        tvgId: entry.tvgId,
        number: entry.number,
        catchupDays: Number(entry.catchupDays || 0),
        catchupType: entry.catchupType,
        catchupSource: entry.catchupSource,
        language: entry.language,
        country: entry.country,
        qualityLabel: entry.qualityLabel || inferQualityLabel(entry.name, group),
        streamUrl,
        ...(Object.keys(headers).length ? { requestHeaders: { ...headers } } : {})
      });
    }
  }

  return channels;
}

export function migrateXtreamFavoriteIds(favorites: string[], channels: IptvChannel[]): string[] {
  const legacyPrefixes = new Set(favorites.filter((id) => id.includes(":m3u:"))
    .map((id) => id.slice(0, id.lastIndexOf(":") + 1)));
  if (!legacyPrefixes.size) return favorites;
  const favoriteSet = new Set(favorites);
  const replacements = new Map<string, string>();
  for (const channel of channels) {
    const match = channel.id.match(/^(.+):xtream:\d+$/);
    if (!match) continue;
    const epg = normalizeChannelKey(channel.tvgId ?? "");
    const prefix = `${match[1]}:m3u:${epg ? `${epg}:` : ""}`;
    if (!legacyPrefixes.has(prefix)) continue;
    // Recognize the previous web HLS hash and Android's M3U/TS hash without
    // guessing by name (HD/SD variants and other playlists must stay distinct).
    for (const url of [channel.streamUrl, channel.streamUrl.replace(/\.m3u8(?=[?#]|$)/i, ".ts")]) {
      const legacy = `${match[1]}:${buildChannelId(url, channel.tvgId)}`;
      if (favoriteSet.has(legacy)) replacements.set(legacy, channel.id);
    }
  }
  if (!replacements.size) return favorites;
  return [...new Set(favorites.map((id) => replacements.get(id) ?? id))];
}

function m3uHeaderName(name: string): string | undefined {
  switch (name.trim().toLowerCase()) {
    case "http-user-agent": case "user-agent": case "useragent": return "User-Agent";
    case "http-referrer": case "http-referer": case "referrer": case "referer": return "Referer";
    case "http-origin": case "origin": return "Origin";
    default: return undefined;
  }
}

function setM3uHeader(headers: Record<string, string>, rawName: string, rawValue: string) {
  const name = m3uHeaderName(rawName) ?? rawName.trim();
  const value = rawValue.trim();
  if (!/^[!#$%&'*+.^_`|~0-9a-z-]+$/i.test(name) || !value || /[^\t\x20-\x7e]/.test(rawValue)) return;
  const existing = Object.keys(headers).find((key) => key.toLowerCase() === name.toLowerCase());
  headers[existing ?? name] = value;
}

export function isDividerChannelName(name?: string) {
  const trimmed = (name ?? "").trim();
  if (!trimmed) return true;
  // Separator rows like "###### ALBANIA ######" or "---- SPORTS ----" are
  // playlist decoration, not channels; playing them always fails.
  if (/^[#=\-*•_~|<>♦►\s]+$/.test(trimmed)) return true;
  return /^[#=\-*•_~|<>♦►]{3,}/.test(trimmed) && /[#=\-*•_~|<>♦►]{3,}$/.test(trimmed);
}

async function loadNowNext(playlists: IptvPlaylistEntry[], channels: IptvChannel[]) {
  if (!channels.length) return {};
  const programsById: Record<string, IptvProgram[]> = {};
  for (const playlist of playlists) {
    const lookup = new Map<string, Set<string>>();
    // By the guide's display name: channels whose guide id is unknown to the guide, and add-on
    // channels, which only have a name.
    const byName = new Map<string, Set<string>>();
    const guideForAddons = !xtreamInfoFromPlaylist(playlist.m3uUrl);
    const add = (map: Map<string, Set<string>>, key: string, id: string) => {
      if (key) map.set(key, (map.get(key) ?? new Set()).add(id));
    };
    for (const channel of channels) {
      if (isAddonChannelId(channel.id)) {
        if (guideForAddons) add(byName, guideNameKey(channelListName(channel)), channel.id);
        continue;
      }
      if (!channel.id.startsWith(`${playlist.id}:`)) continue;
      for (const key of [channel.tvgId, channelListName(channel)]) add(lookup, key?.trim().toLowerCase() ?? "", channel.id);
      add(byName, guideNameKey(channelListName(channel)), channel.id);
    }
    if (!lookup.size && !byName.size) continue;
    const own = [...new Set([playlist.epgUrl, ...(playlist.epgUrls ?? [])].filter((url): url is string => Boolean(url?.trim())))];
    // A guide the user filled in replaces the one the playlist names.
    const urls = own.length ? own : guidesFromPlaylists.get(playlist.m3uUrl) ?? [];
    for (const url of urls) {
      const { programs, names } = await cachedXmltvPrograms(url).catch(() => emptyGuide);
      const matchedThisSource = new Set<string>();
      const guideIds = new Set(names.keys());
      for (const { channel } of programs) guideIds.add(channel);
      const directlyMatched = new Set<string>();
      for (const guideId of guideIds) for (const id of lookup.get(guideId.trim().toLowerCase()) ?? []) directlyMatched.add(id);
      // One guide channel per channel by name, or two schedules would be mixed.
      const nameOwner = new Map<string, string>();
      const idsOf = new Map<string, Set<string>>();
      const channelsOf = (guideId: string) => {
        let ids = idsOf.get(guideId);
        if (!ids) {
          ids = new Set(lookup.get(guideId.trim().toLowerCase()));
          for (const name of names.get(guideId) ?? [guideId]) {
            for (const id of byName.get(guideNameKey(name)) ?? []) {
              if (directlyMatched.has(id) || (nameOwner.get(id) ?? guideId) !== guideId) continue;
              nameOwner.set(id, guideId);
              ids.add(id);
            }
          }
          idsOf.set(guideId, ids);
        }
        return ids;
      };
      for (const { channel, program } of programs) {
        for (const id of channelsOf(channel)) {
          // Earlier configured sources own the channel when they contain data.
          if (programsById[id] && !matchedThisSource.has(id)) continue;
          matchedThisSource.add(id);
          (programsById[id] ??= []).push(program);
        }
      }
    }
  }

  const now = Date.now();
  return Object.fromEntries(Object.entries(programsById).map(([channelId, programs]) => {
    const sorted = [...new Map(programs.map((p) => [p.startUtcMillis, p])).values()].sort((a, b) => a.startUtcMillis - b.startUtcMillis);
    const live = sorted.find((program) => now >= program.startUtcMillis && now < program.endUtcMillis);
    const future = sorted.filter((program) => program.startUtcMillis > now);
    const recent = sorted.filter((program) => program.endUtcMillis <= now && program.endUtcMillis >= now - 48 * 3600_000);
    return [channelId, {
      now: live,
      next: future[0],
      later: future[1],
      upcoming: future.filter((program) => program.startUtcMillis < now + 48 * 3600_000),
      recent
    } satisfies IptvNowNext];
  }));
}

const emptyGuide: ReturnType<typeof parseXmltv> = { programs: [], names: new Map() };
const parsedGuides = new Map<string, { at: number; promise: Promise<ReturnType<typeof parseXmltv>> }>();
function cachedXmltvPrograms(url: string) {
  const cached = parsedGuides.get(url);
  if (cached && Date.now() - cached.at < EPG_TTL_MS) return cached.promise;
  const promise = fetchEpgText(url).then(parseXmltv).catch((error) => {
    parsedGuides.delete(url);
    throw error;
  });
  if (parsedGuides.size >= 4) parsedGuides.delete(parsedGuides.keys().next().value!);
  parsedGuides.set(url, { at: Date.now(), promise });
  return promise;
}

function parseXmltv(xml: string) {
  const results: Array<{ channel: string; program: IptvProgram }> = [];
  const names = new Map<string, string[]>();
  for (const [, attrs, body] of xml.matchAll(/<channel\b([^>]*)>([\s\S]*?)<\/channel>/gi)) {
    const id = attr(attrs, "id");
    if (id) names.set(id, [...body.matchAll(/<display-name\b[^>]*>([\s\S]*?)<\/display-name>/gi)].slice(0, 8).map((name) => xmlText(name[1])).filter(Boolean));
  }
  const programRe = /<programme\b([^>]*)>([\s\S]*?)<\/programme>/gi;
  // The guide only shows 48 h back and ahead (loadNowNext); a provider EPG
  // often holds 7-14 days, and keeping every programme of it (with its
  // description) is what pushed iOS Safari over its memory limit. The margin
  // covers the parsed guide being reused for EPG_TTL_MS.
  const now = Date.now();
  const oldestEnd = now - 49 * 3600_000;
  const latestStart = now + 48 * 3600_000 + EPG_TTL_MS;
  const language = guideLanguage();
  let someAreOpenEnded = false;
  let match: RegExpExecArray | null;
  while ((match = programRe.exec(xml))) {
    const attrs = match[1];
    const body = match[2];
    const channel = attr(attrs, "channel");
    const start = parseXmltvTime(attr(attrs, "start"));
    const stop = parseXmltvTime(attr(attrs, "stop"));
    if (!channel || !start) continue;
    if ((stop || start + OPEN_END_MAX_MS) < oldestEnd || start > latestStart) continue;
    const program: IptvProgram = {
      title: textTag(body, "title", language) || "Untitled",
      description: withEpisode(body, textTag(body, "desc", language), language),
      artworkUrl: safeGuideImage(decodeXml(attr(body.match(/<icon\b([^>]*)\/?\s*>/i)?.[1] ?? "", "src"))),
      category: textTag(body, "category", language).slice(0, 200) || undefined,
      startUtcMillis: start,
      endUtcMillis: stop
    };
    results.push({ channel, program });
    if (!stop) someAreOpenEnded = true;
  }
  if (someAreOpenEnded) closeOpenEndedPrograms(results);
  return { programs: results, names };
}

const OPEN_END_MAX_MS = 6 * 3600_000;

/** A programme without an end time lasts until the next one on its channel; the last one an hour. */
function closeOpenEndedPrograms(results: Array<{ channel: string; program: IptvProgram }>) {
  const byChannel = new Map<string, IptvProgram[]>();
  for (const { channel, program } of results) {
    const list = byChannel.get(channel);
    if (list) list.push(program); else byChannel.set(channel, [program]);
  }
  for (const list of byChannel.values()) {
    if (list.every((program) => program.endUtcMillis)) continue;
    list.sort((a, b) => a.startUtcMillis - b.startUtcMillis);
    list.forEach((program, index) => {
      if (program.endUtcMillis) return;
      const next = list.slice(index + 1).find((later) => later.startUtcMillis > program.startUtcMillis)?.startUtcMillis;
      program.endUtcMillis = next ? Math.min(next, program.startUtcMillis + OPEN_END_MAX_MS) : program.startUtcMillis + 3600_000;
    });
  }
}

const EPISODE = /\bS(\d{1,4})\s*[.:]?\s*EP?(\d{1,4})\b/i;

/** "S2 E5", from `1.4.` (XMLTV counts from zero), `S02E05` or `2x05`. */
function episodeNumber(body: string): string | undefined {
  for (const [, attrs, raw] of body.matchAll(/<episode-num\b([^>]*)>([\s\S]*?)<\/episode-num>/gi)) {
    const value = xmlText(raw);
    if (attr(attrs, "system").toLowerCase() === "xmltv_ns") {
      const [season, episode] = value.split(".").map((part) => part.split("/")[0].trim()).map((part) => /^\d+$/.test(part) ? Number(part) + 1 : 0);
      if (episode) return season ? `S${season} E${episode}` : `E${episode}`;
      continue;
    }
    const full = EPISODE.exec(value) ?? /^(\d{1,3})x(\d{1,4})$/i.exec(value);
    if (full) return `S${Number(full[1])} E${Number(full[2])}`;
    const only = /^E(?:p(?:isode)?)?\.?\s*(\d{1,5})$/i.exec(value);
    if (only) return `E${Number(only[1])}`;
  }
  return undefined;
}

/** The episode in front of the description, so it shows wherever the description does; the app does the same. */
function withEpisode(body: string, description: string, language: string): string {
  if (!/<(?:sub-title|episode-num)\b/i.test(body)) return description;
  const number = EPISODE.test(description.slice(0, 40)) ? undefined : episodeNumber(body);
  const title = textTag(body, "sub-title", language).slice(0, 80);
  const head = [number, title && !description.toLowerCase().startsWith(title.toLowerCase()) ? title : undefined].filter(Boolean).join(" · ");
  if (!head || !description) return head || description;
  return `${head}${/[.!?…]$/.test(head) ? "" : "."} ${description}`;
}

/** The language ARVIO is shown in, for guides that hold a title in several. */
function guideLanguage(): string {
  return typeof document === "undefined" ? "" : document.documentElement.lang.split("-")[0].toLowerCase();
}

function safeGuideImage(value: string): string | undefined {
  try { return value.length <= 2048 && ["https:", "http:"].includes(new URL(value).protocol) ? value : undefined; } catch { return undefined; }
}

const identityLoads = new Map<string, { expires: number; task: Promise<IptvChannel[]> }>();

/** A single cached metadata request, never a stream probe or a request per channel. */
export async function loadIptvChannelIdentities(playlists: IptvPlaylistEntry[], channels: IptvChannel[], options: IptvLoadOptions = {}) {
  const replacements = new Map<string, IptvChannel>();
  for (const playlist of normalizeIptvPlaylists(playlists).filter(p => p.enabled)) {
    const scoped = channels.filter(c => c.id.startsWith(`${playlist.id}:xtream:`));
    if (!scoped.length) continue;
    const url = new URL(playlist.m3uUrl);
    url.searchParams.set("output", "ts");
    const key = `${playlist.id}:${url}`;
    let cached = identityLoads.get(key);
    if (!cached || cached.expires < Date.now()) {
      const task = loadXtreamIdentities(url.toString(), scoped, playlist.id, options);
      cached = { expires: Date.now() + PLAYLIST_TTL_MS, task };
      identityLoads.set(key, cached);
      // A provider failure must not become a render/retry loop.
      void task.catch(() => { if (identityLoads.get(key) === cached) cached!.expires = Date.now() + 300_000; });
      if (identityLoads.size > 12) identityLoads.delete(identityLoads.keys().next().value!);
    }
    try { for (const channel of await cached.task) replacements.set(channel.id, channel); }
    catch { /* Keep API channels available when the optional identity bridge fails. */ }
  }
  return channels.map(channel => {
    const identity = replacements.get(channel.id);
    return identity?.cloudId ? { ...channel, cloudId: identity.cloudId, syncAliases: identity.syncAliases } : channel;
  });
}

export async function attachM3uChannelIdentities(channels: IptvChannel[], text: string, playlistId: string) {
  const scanner = m3uIdentityScanner(channels, playlistId);
  const step = 256 * 1024;
  for (let offset = 0; offset < text.length; offset += step) {
    if (offset) await new Promise(resolve => setTimeout(resolve, 0));
    if (scanner.push(text.slice(offset, offset + step))) break;
  }
  return scanner.finish();
}

/**
 * Matches an Xtream panel's M3U lines to the API channels, line by line, so
 * the playlist never has to exist as one string. An m3u_plus list also holds
 * every movie and episode (often 100-400 MB); it lists live channels first, so
 * push() returns true as soon as every channel is matched and VOD starts.
 */
function m3uIdentityScanner(channels: IptvChannel[], playlistId: string) {
  const byId = new Map(channels.map(c => [c.id, c]));
  const replacements = new Map<string, IptvChannel>();
  let epgId: string | undefined;
  let rest = "";
  let checked = false;
  let head = "";
  const line = (raw: string): boolean => {
    const value = raw.trim();
    if (value.startsWith("#EXTINF:")) { epgId = attr(value, "tvg-id"); return false; }
    if (!value || value.startsWith("#")) return false;
    const path = value.split(/[?#]/, 1)[0];
    if (/\/(?:movie|series)\//i.test(path)) {
      epgId = undefined;
      return replacements.size >= byId.size;
    }
    const streamId = path.match(/\/(\d+)(?:\.[a-z0-9]+)?$/i)?.[1];
    const id = `${playlistId}:xtream:${streamId}`;
    const channel = streamId ? byId.get(id) : undefined;
    if (channel) {
      const cloudId = `${playlistId}:${buildChannelId(value, epgId)}`;
      const hlsAlias = `${playlistId}:${buildChannelId(value.replace(/\.ts(?=\?|$)/i, ".m3u8"), epgId)}`;
      const previous = replacements.get(id);
      replacements.set(id, { ...channel, cloudId: previous?.cloudId ?? cloudId,
        syncAliases: [...new Set([...(previous?.syncAliases ?? []), cloudId, hlsAlias])] });
    }
    epgId = undefined;
    return false;
  };
  return {
    /** Feeds the next piece of text; true when the rest is not needed. */
    push(chunk: string): boolean {
      if (!checked) {
        head += chunk;
        if (head.length < 4096 && !isPlaylistText(head)) { rest += chunk; return false; }
        checked = true;
        assertPlaylistText(head.slice(0, 64 * 1024));
        head = "";
      }
      const text = rest + chunk;
      let start = 0;
      for (let end = text.indexOf("\n"); end >= 0; end = text.indexOf("\n", start)) {
        if (line(text.slice(start, end))) { rest = ""; return true; }
        start = end + 1;
      }
      rest = text.slice(start);
      return false;
    },
    finish(): IptvChannel[] {
      if (!checked) assertPlaylistText(head);
      if (rest) line(rest);
      rest = "";
      return channels.map(channel => replacements.get(channel.id) ?? channel);
    }
  };
}

/**
 * Android identities for an Xtream playlist's API channels. Streams the M3U
 * (direct, then the proxy) and caches only the small id map, never the text.
 */
async function loadXtreamIdentities(url: string, channels: IptvChannel[], playlistId: string, options: IptvLoadOptions): Promise<IptvChannel[]> {
  // The previous version kept the whole M3U in the Cache API; free that space.
  void dropCachedText(`playlist:${url}`);
  const cacheKey = `identities:${url}`;
  const apply = (map: Record<string, string[]>) => channels.map(channel => {
    const aliases = map[channel.id];
    // syncAliases always starts with the cloudId (see m3uIdentityScanner).
    return aliases?.length ? { ...channel, cloudId: aliases[0], syncAliases: aliases } : channel;
  });
  const text = await cachedRemoteText(cacheKey, PLAYLIST_TTL_MS, async () => {
    const headers = playlistProxyHeaders(options.userAgent);
    const preferenceKey = proxyPreferenceKey(url, headers);
    const preferProxy = Date.now() < (proxyPreferences.get(preferenceKey) ?? 0);
    const candidates: Array<{ label: string; isDirect?: boolean; requestUrl: string; deferAuthCooldown?: boolean }> = [
      ...(preferProxy ? [] : [{ label: "direct", isDirect: true, requestUrl: url, deferAuthCooldown: true }]),
      { label: "proxy", requestUrl: playlistTextUrl(url), deferAuthCooldown: true },
      { label: "proxy with media headers", requestUrl: playlistTextUrl(url, headers) }
    ];
    const errors: string[] = [];
    for (const candidate of candidates) {
      const scanner = m3uIdentityScanner(channels, playlistId);
      try {
        await providerStreamRequest(url, candidate.requestUrl, (chunk) => scanner.push(chunk), { deferAuthCooldown: candidate.deferAuthCooldown });
        const matched = scanner.finish();
        if (!candidate.isDirect && !preferProxy) rememberProxyPreference(preferenceKey);
        const map: Record<string, string[]> = {};
        for (const channel of matched) if (channel.cloudId) map[channel.id] = channel.syncAliases?.length ? channel.syncAliases : [channel.cloudId];
        return JSON.stringify(map);
      } catch (error) {
        errors.push(`${candidate.label}: ${error instanceof Error ? error.message : "failed"}`);
        if (shouldStopFallback(error)) break;
      }
    }
    throw new Error(errors.join("; "));
  }, (value) => value.startsWith("{"));
  return apply(JSON.parse(text) as Record<string, string[]>);
}

function parseXmltvTime(value: string) {
  const match = value.match(/^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?\s*([+-]\d{4})?/);
  if (!match) return 0;
  const [, year, month, day, hour, minute, second = "0", offset] = match;
  const base = Date.UTC(Number(year), Number(month) - 1, Number(day), Number(hour), Number(minute), Number(second));
  if (!offset) return base;
  const sign = offset.startsWith("-") ? -1 : 1;
  const hours = Number(offset.slice(1, 3));
  const minutes = Number(offset.slice(3, 5));
  return base - sign * (hours * 60 + minutes) * 60_000;
}

/** The text of a tag, in [language] when the guide has it more than once. */
function textTag(xml: string, tag: string, language = "") {
  let first: string | undefined;
  for (const [, attrs, content] of xml.matchAll(new RegExp(`<${tag}\\b([^>]*)>([\\s\\S]*?)<\\/${tag}>`, "gi"))) {
    const own = language ? attr(attrs, "lang").split(/[-_]/)[0].toLowerCase() : "";
    if (!language || own === language) return xmlText(content);
    first ??= content;
  }
  return xmlText(first ?? "");
}

/** Text between two tags: entities decoded, the insides of CDATA kept as they are. */
function xmlText(content: string) {
  if (!content.includes("<![CDATA[")) return decodeXml(content).trim();
  return content.split(/(<!\[CDATA\[[\s\S]*?\]\]>)/).map((part) => part.startsWith("<![CDATA[") ? part.slice(9, -3) : decodeXml(part)).join("").trim();
}

const XML_ENTITIES: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " " };

function decodeXml(value: string) {
  if (!value.includes("&")) return value;
  return value.replace(/&(?:#(\d{1,7})|#x([\da-f]{1,6})|(\w{2,5}));/gi, (whole, decimal?: string, hex?: string, name?: string) => {
    if (name) return XML_ENTITIES[name.toLowerCase()] ?? whole;
    const code = decimal ? Number(decimal) : parseInt(hex ?? "", 16);
    return code > 0 && code <= 0x10ffff ? String.fromCodePoint(code) : whole;
  });
}

function attr(line: string, name: string) {
  const match = line.match(new RegExp(`${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)'|([^\\s,]+))`, "i"));
  return match?.[1] ?? match?.[2] ?? match?.[3] ?? "";
}

async function fetchEpgText(url: string) {
  return cachedRemoteText(
    `epg:${url}`,
    EPG_TTL_MS,
    () => requestWithProxyFallback(url, playlistProxyHeaders()),
    isXmltvText
  );
}

function isXmltvText(text: string) {
  const trimmed = text.trimStart();
  return trimmed.startsWith("<?xml") || trimmed.includes("<tv") || trimmed.includes("<programme");
}

async function cachedRemoteText(key: string, ttlMs: number, loader: () => Promise<string>, validator?: TextValidator) {
  const cacheKey = `https://arvio.local/iptv-cache/${sha1Hex(key)}`;
  const cached = await readCachedText(cacheKey);
  const cachedIsValid = cached?.text && (!validator || validator(cached.text));
  if (cached && cachedIsValid && Date.now() - cached.cachedAt < ttlMs) return cached.text;
  try {
    const fresh = await loader();
    if (validator && !validator(fresh)) throw new Error("The remote response was not valid data.");
    await writeCachedText(cacheKey, fresh);
    return fresh;
  } catch (error) {
    if (cachedIsValid) return cached.text;
    throw error;
  }
}

export async function readCachedText(cacheKey: string) {
  if (typeof caches === "undefined" || typeof localStorage === "undefined") return null;
  try {
    const meta = loadStored<Record<string, number>>(IPTV_TEXT_CACHE_META, {});
    const cachedAt = meta[cacheKey] ?? 0;
    if (!cachedAt) return null;
    const cache = await caches.open(IPTV_TEXT_CACHE);
    const response = await cache.match(cacheKey);
    if (!response) return null;
    return { text: await response.text(), cachedAt };
  } catch {
    return null;
  }
}

export async function writeCachedText(cacheKey: string, text: string) {
  if (typeof caches === "undefined" || typeof localStorage === "undefined") return;
  try {
    const cache = await caches.open(IPTV_TEXT_CACHE);
    await cache.put(cacheKey, new Response(text, { headers: { "content-type": "text/plain; charset=utf-8" } }));
    const meta = loadStored<Record<string, number>>(IPTV_TEXT_CACHE_META, {});
    const next = { ...meta, [cacheKey]: Date.now() };
    const entries = Object.entries(next).sort((a, b) => b[1] - a[1]).slice(0, 12);
    saveStored(IPTV_TEXT_CACHE_META, Object.fromEntries(entries));
  } catch {
    // Cache API quota varies by browser; failing to cache should never block TV.
  }
}

async function dropCachedText(key: string) {
  if (typeof caches === "undefined" || typeof localStorage === "undefined") return;
  try {
    const cacheKey = `https://arvio.local/iptv-cache/${sha1Hex(key)}`;
    const meta = loadStored<Record<string, number>>(IPTV_TEXT_CACHE_META, {});
    if (!(cacheKey in meta)) return;
    delete meta[cacheKey];
    saveStored(IPTV_TEXT_CACHE_META, meta);
    await (await caches.open(IPTV_TEXT_CACHE)).delete(cacheKey);
  } catch {
    // Best effort only.
  }
}

function buildChannelId(streamUrl: string, epgId?: string) {
  const streamKey = stableStreamKey(streamUrl);
  const normalizedEpg = normalizeChannelKey(epgId ?? "");
  return normalizedEpg ? `m3u:${normalizedEpg}:${streamKey}` : `m3u:${streamKey}`;
}

function stableStreamKey(streamUrl: string) {
  const normalized = streamUrl.trim();
  if (!normalized) return "empty";
  return `${normalized.length}-${sha1Hex(normalized).slice(0, 16)}`;
}

function normalizeChannelKey(value: string) {
  return value.trim().toLowerCase().replace(/\s+/g, " ");
}

function inferQualityLabel(name?: string, group?: string) {
  const text = `${name ?? ""} ${group ?? ""}`.toUpperCase();
  if (text.includes("UHD") || text.includes("4K") || text.includes("2160")) return "4K";
  if (text.includes("FHD") || text.includes("1080")) return "FHD";
  if (text.includes("HD") || text.includes("720")) return "HD";
  if (text.includes("SD")) return "SD";
  return undefined;
}

function firstAttr(line: string, names: string[]) {
  for (const name of names) {
    const value = attr(line, name);
    if (value) return value;
  }
  return "";
}

export function sha1Hex(input: string) {
  const bytes = new TextEncoder().encode(input);
  const words: number[] = [];
  for (let i = 0; i < bytes.length; i += 1) words[i >> 2] |= bytes[i] << (24 - (i % 4) * 8);
  words[bytes.length >> 2] |= 0x80 << (24 - (bytes.length % 4) * 8);
  words[(((bytes.length + 8) >> 6) << 4) + 15] = bytes.length * 8;
  let h0 = 0x67452301;
  let h1 = 0xefcdab89;
  let h2 = 0x98badcfe;
  let h3 = 0x10325476;
  let h4 = 0xc3d2e1f0;
  for (let i = 0; i < words.length; i += 16) {
    const w = new Array<number>(80);
    for (let t = 0; t < 16; t += 1) w[t] = words[i + t] | 0;
    for (let t = 16; t < 80; t += 1) w[t] = rol(w[t - 3] ^ w[t - 8] ^ w[t - 14] ^ w[t - 16], 1);
    let a = h0;
    let b = h1;
    let c = h2;
    let d = h3;
    let e = h4;
    for (let t = 0; t < 80; t += 1) {
      const f = t < 20 ? (b & c) | (~b & d) : t < 40 ? b ^ c ^ d : t < 60 ? (b & c) | (b & d) | (c & d) : b ^ c ^ d;
      const k = t < 20 ? 0x5a827999 : t < 40 ? 0x6ed9eba1 : t < 60 ? 0x8f1bbcdc : 0xca62c1d6;
      const temp = (rol(a, 5) + f + e + k + w[t]) | 0;
      e = d;
      d = c;
      c = rol(b, 30);
      b = a;
      a = temp;
    }
    h0 = (h0 + a) | 0;
    h1 = (h1 + b) | 0;
    h2 = (h2 + c) | 0;
    h3 = (h3 + d) | 0;
    h4 = (h4 + e) | 0;
  }
  return [h0, h1, h2, h3, h4].map((h) => (h >>> 0).toString(16).padStart(8, "0")).join("");
}

function rol(value: number, bits: number) {
  return (value << bits) | (value >>> (32 - bits));
}

/**
 * Identity of a playlist set. Live TV reuses an in-memory snapshot while this
 * is unchanged, instead of re-parsing every channel on each visit (a large
 * provider is ~139k channels, measured at ~3.3s of pure CPU work per entry).
 */
export function iptvPlaylistSignature(playlists: IptvPlaylistEntry[]): string {
  return playlists
    .map((playlist) => `${playlist.id}:${playlist.enabled}:${playlist.m3uUrl}:${playlist.epgUrl ?? ""}:${playlist.epgUrls?.join("|") ?? ""}:${playlist.importLiveTv !== false}:${playlist.importVod !== false}:${playlist.importSeries !== false}:${playlist.enableEpg !== false}:${playlist.enableCatchup !== false}`)
    .join("||");
}

/** How long an in-memory channel snapshot stays good before a rebuild. */
export const IPTV_SNAPSHOT_TTL_MS = 6 * 60 * 60 * 1000;

export type XtreamVodCatalogSeed = {
  id: number;
  imdbId?: string;
  title: string;
  mediaType: "movie" | "tv";
  year?: string;
  categoryId?: string;
  addedAt: number;
};

type RawXtreamVodEntry = {
  stream_id?: number | string;
  series_id?: number | string;
  name?: string;
  title?: string;
  tmdb?: number | string;
  tmdb_id?: number | string;
  imdb?: string;
  imdb_id?: string;
  year?: string;
  category_id?: string | number;
  added?: string | number;
  last_modified?: string | number;
};

const vodCatalogMemoryCache = new Map<string, { expiresAt: number; items: XtreamVodCatalogSeed[] }>();

async function fetchXtreamVodEntriesForPlaylist(playlist: IptvPlaylistEntry, type: "movie" | "tv"): Promise<XtreamVodCatalogSeed[]> {
  if (!playlist.enabled) return [];
  if (type === "movie" && playlist.importVod === false) return [];
  if (type === "tv" && playlist.importSeries === false) return [];
  const info = xtreamInfoFromPlaylist(playlist.m3uUrl);
  if (!info) return [];
  const action = type === "movie" ? "get_vod_streams" : "get_series";
  const url = buildXtreamPlayerApiUrl(info.baseUrl, info.username, info.password, action);
  const raw = await fetchXtreamJson<RawXtreamVodEntry[]>(url, playlistProxyHeaders()).catch(() => []);
  if (!Array.isArray(raw)) return [];
  const seeds: XtreamVodCatalogSeed[] = [];
  for (const entry of raw) {
    const title = String(entry.name ?? entry.title ?? "").trim();
    if (!title) continue;
    const tmdb = Number(entry.tmdb ?? entry.tmdb_id ?? 0);
    const id = Number.isSafeInteger(tmdb) && tmdb > 0 ? tmdb : 0;
    const imdbRaw = String(entry.imdb ?? entry.imdb_id ?? "").trim();
    const imdbId = /^tt\d+$/i.test(imdbRaw) ? imdbRaw : undefined;
    const fallbackId = Number(entry.stream_id ?? entry.series_id ?? 0) || 0;
    const addedAt = Number(entry.added ?? entry.last_modified ?? 0) || fallbackId;
    seeds.push({
      id,
      imdbId,
      title,
      mediaType: type,
      year: entry.year ? String(entry.year).trim() : undefined,
      categoryId: entry.category_id != null ? String(entry.category_id) : undefined,
      addedAt
    });
  }
  return seeds;
}

export async function loadXtreamVodCatalogSeeds(
  playlists: IptvPlaylistEntry[],
  mediaType: "movie" | "tv" | null,
  categoryFilter?: string
): Promise<XtreamVodCatalogSeed[]> {
  const sig = `${iptvPlaylistSignature(playlists)}:${mediaType ?? "all"}`;
  const cached = vodCatalogMemoryCache.get(sig);
  let all: XtreamVodCatalogSeed[];
  if (cached && cached.expiresAt > Date.now()) {
    all = cached.items;
  } else {
    const active = playlists.filter((p) => p.enabled);
    const jobs: Array<Promise<XtreamVodCatalogSeed[]>> = [];
    for (const p of active) {
      if (mediaType !== "tv") jobs.push(fetchXtreamVodEntriesForPlaylist(p, "movie"));
      if (mediaType !== "movie") jobs.push(fetchXtreamVodEntriesForPlaylist(p, "tv"));
    }
    const lists = await Promise.all(jobs);
    all = lists.flat().sort((a, b) => b.addedAt - a.addedAt);
    vodCatalogMemoryCache.set(sig, { expiresAt: Date.now() + 10 * 60_000, items: all });
  }
  if (!categoryFilter?.trim()) return all;
  const catNorm = categoryFilter.trim().toLowerCase();
  return all.filter((seed) => seed.categoryId?.toLowerCase() === catNorm);
}

export async function hasXtreamVodMatch(
  playlists: IptvPlaylistEntry[],
  item: { id: number; mediaType: "movie" | "tv"; title: string; imdbId?: string }
): Promise<boolean> {
  const seeds = await loadXtreamVodCatalogSeeds(playlists, item.mediaType);
  if (!seeds.length) return false;
  if (item.id > 0 && seeds.some((s) => s.id === item.id)) return true;
  if (item.imdbId && seeds.some((s) => s.imdbId?.toLowerCase() === item.imdbId!.toLowerCase())) return true;
  const targetTitle = item.title.toLowerCase().replace(/[^a-z0-9]+/g, " ").trim();
  return Boolean(targetTitle) && seeds.some((s) => s.title.toLowerCase().replace(/[^a-z0-9]+/g, " ").trim() === targetTitle);
}

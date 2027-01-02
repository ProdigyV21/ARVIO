import { apiProxiedUrl, jsonRequest } from "./http";
import { preferredAudioIndex } from "./remuxProtocol";
import type { ProviderAudioTrack } from "./types";

// Debrid-side transcoding (Tier 2): when a source can't direct-play (MKV
// container, TrueHD/DTS audio, missing HEVC hardware), ask the user's own
// debrid service for a transcoded HLS stream instead of punting to VLC.
// API calls go through /api/proxy because the debrid APIs lack CORS headers.

export type DebridProvider = "torbox" | "realdebrid" | "premiumize" | "alldebrid";

export type DebridStreamInfo = {
  provider: DebridProvider;
  apiKey: string;
  infoHash: string;
  fileName?: string;
  // Torrentio's file selector, not an arbitrary provider file ID.
  fileIndex?: number;
};

export type TranscodeResult =
  | { url: string; error?: undefined; audio?: { tracks: ProviderAudioTrack[]; index: number } }
  | { url?: undefined; error: string };
/** `language`: the audio language(s) as in preferredAudioIndex. `index` is the viewer's own pick and wins. */
export type TranscodeAudio = { language?: string; index?: number };

// Torrentio emits /<provider>/<key>/<hash>/<filename-or-null>/<fileIdx>.
// Since late 2026 it repeats the file name: /<filename-or-null>/<fileIdx>/<filename>.
// Also retain the /resolve prefix and legacy /<index>/<filename> inputs.
// https://github.com/TheBeastLT/torrentio-scraper/tree/master/addon/moch
const TORRENTIO_RESOLVE = /\/(?:resolve\/)?(torbox|realdebrid|real-debrid|premiumize|alldebrid)(?:=|\/)([^/]+)\/([a-fA-F0-9]{40})(?:\/([^/]+))?(?:\/([^/]+))?(?:\/([^/]+))?\/?$/;

function normalizeProvider(raw: string): DebridProvider {
  if (raw === "torbox") return "torbox";
  if (raw === "premiumize") return "premiumize";
  if (raw === "alldebrid") return "alldebrid";
  return "realdebrid";
}

export function parseDebridStream(url: string | null | undefined): DebridStreamInfo | null {
  if (!url) return null;
  let path: string;
  try { path = new URL(url).pathname; } catch { return null; }
  const match = path.match(TORRENTIO_RESOLVE);
  if (!match) return null;
  const [, provider, apiKey, infoHash, first, second, repeated] = match;
  if (!apiKey || apiKey.length < 8) return null;
  let fileName: string | undefined = first;
  let fileIndex: number | undefined;
  // Only the known long form: an index, then a video file's name.
  if (repeated !== undefined && !(/^\d+$/.test(second) && VIDEO_FILE.test(safeDecode(repeated)))) return null;
  if (second !== undefined) {
    if (/^\d+$/.test(second)) {
      fileIndex = Number(second);
      if (first === "null" || first === "undefined") fileName = repeated;
    } else if (/^\d+$/.test(first)) {
      fileIndex = Number(first);
      fileName = second;
    } else if (second !== "null" && second !== "undefined") {
      return null;
    } else if (first === "null" || first === "undefined") {
      fileName = undefined;
    }
    if (fileIndex !== undefined && !Number.isSafeInteger(fileIndex)) return null;
  }
  return {
    provider: normalizeProvider(provider),
    apiKey,
    infoHash: infoHash.toLowerCase(),
    fileName: fileName ? safeDecode(fileName) : undefined,
    fileIndex
  };
}

export async function resolveTranscodeStream(info: DebridStreamInfo, audio: TranscodeAudio = {}): Promise<TranscodeResult> {
  info = { ...info, infoHash: info.infoHash.toLowerCase() };
  const selectionError = validateFileSelection(info);
  if (selectionError) return { error: selectionError };
  try {
    if (info.provider === "torbox") return await torboxTranscode(info, audio);
    if (info.provider === "realdebrid") return await realDebridTranscode(info);
    // Premiumize/AllDebrid have no server-side transcoding endpoint. Their files
    // still direct-play/remux in the browser; if a codec truly can't decode,
    // the player's error screen offers VLC/Infuse (which decode anything).
    return { error: "This debrid service has no web transcoding — use VLC/Infuse for this source." };
  } catch (error) {
    const message = (error as Error | undefined)?.message || "Transcoding failed";
    // TorBox answers this one with a 403, so it arrives as an exception.
    return { error: /PLAN_RESTRICTED_FEATURE/.test(message) ? TORBOX_PLAN_MESSAGE : message };
  }
}

// Dispatch to the provider's direct-CDN-URL resolver. Every provider returns a
// plain https file URL the browser can fetch/remux and the worker can proxy for
// download — so download + remux work identically once resolved.
async function directUrlForProvider(info: DebridStreamInfo): Promise<TranscodeResult> {
  switch (info.provider) {
    case "torbox": return torboxDirectUrl(info);
    case "realdebrid": return realDebridDirectUrl(info);
    case "premiumize": return premiumizeDirectUrl(info);
    case "alldebrid": return allDebridDirectUrl(info);
  }
}

// Torrentio marks debrid sources that are NOT in the provider's cache with a
// "download" tag (e.g. "[TB download]") or a ⏳ marker — playing those means
// waiting for the whole torrent to download server-side first.
export function isUncachedDebridStream(stream: { url?: string | null; source?: string | null; addonName?: string | null; description?: string | null }) {
  if (!stream.url || !parseDebridStream(stream.url)) return false;
  const text = `${stream.source ?? ""} ${stream.addonName ?? ""} ${stream.description ?? ""}`.toLowerCase();
  return /\[\s*(?:tb|rd|ad|pm|dl|oc)\s+download\s*\]|⏳|\bnot cached\b|\buncached\b/i.test(text);
}

// Resolve a debrid stream to its final, browser-fetchable direct file URL (the
// CDN URL). Used by the in-browser remux path — the torrentio /resolve/ redirect
// chain isn't CORS-traversable by the browser, but the CDN file itself is.
// Cache only explicit playback resolutions, scoped to this tab and account.
const directUrlCache = new Map<string, { at: number; url: string }>();
const directUrlInFlight = new Map<string, Promise<TranscodeResult>>();
// Debrid CDN links are presigned and short-lived — TorBox answers an expired one
// with "Invalid Presigned Token" (HTTP 400). Cache them for well under their
// lifetime, and drop an entry the moment playback proves it dead (see
// invalidateDebridDirectUrl) so the next attempt mints a fresh link instead of
// replaying the broken one.
const DIRECT_URL_TTL_MS = 3 * 60 * 1000;
const DIRECT_URL_LIMIT = 100;

function directUrlCacheKey(info: DebridStreamInfo) {
  return JSON.stringify([info.provider, info.apiKey, info.infoHash.toLowerCase(), info.fileName ?? null, info.fileIndex ?? null]);
}

function pruneDirectUrlCache() {
  const now = Date.now();
  for (const [key, entry] of directUrlCache) {
    if (now < entry.at || now - entry.at >= DIRECT_URL_TTL_MS) directUrlCache.delete(key);
  }
}

function readDirectUrlCache(key: string): string | null {
  pruneDirectUrlCache();
  const cached = directUrlCache.get(key);
  if (!cached) return null;
  directUrlCache.delete(key);
  directUrlCache.set(key, cached);
  return cached.url;
}

/**
 * Forget the cached CDN link for a stream. Called when playback fails, so a
 * retry re-resolves rather than reusing a URL the CDN has already rejected —
 * this is what made a whole run of sources "fail" in a row when the real
 * problem was one stale token.
 */
export function invalidateDebridDirectUrl(url: string | null | undefined) {
  const info = parseDebridStream(url);
  if (!info) return false;
  const key = directUrlCacheKey(info);
  const cached = directUrlCache.delete(key);
  const pending = directUrlInFlight.delete(key);
  return cached || pending;
}

export function resolveDebridDirectUrl(info: DebridStreamInfo): Promise<TranscodeResult> {
  const snapshot = { ...info, infoHash: info.infoHash.toLowerCase() };
  const selectionError = validateFileSelection(snapshot);
  if (selectionError) return Promise.resolve({ error: selectionError });
  const key = directUrlCacheKey(snapshot);
  const cached = readDirectUrlCache(key);
  if (cached) return Promise.resolve({ url: cached });
  const existing = directUrlInFlight.get(key);
  if (existing) return existing;
  if (directUrlInFlight.size >= DIRECT_URL_LIMIT) {
    return Promise.resolve({ error: "Too many source resolutions are in progress. Try again shortly." });
  }
  const pending: Promise<TranscodeResult> = Promise.resolve().then(() => directUrlForProvider(snapshot)).catch((error: unknown): TranscodeResult => ({
    error: error instanceof Error ? error.message : "Could not resolve direct URL"
  })).then((result) => {
    // Invalidation also detaches pending work. A late response must neither
    // publish a rejected link nor replace the cache entry of a newer attempt.
    if (directUrlInFlight.get(key) !== pending) return { error: "This source resolution was invalidated. Try again." };
    if (result.url) {
      pruneDirectUrlCache();
      directUrlCache.set(key, { at: Date.now(), url: result.url });
      while (directUrlCache.size > DIRECT_URL_LIMIT) {
        directUrlCache.delete(directUrlCache.keys().next().value!);
      }
    }
    return result;
  }).finally(() => {
    if (directUrlInFlight.get(key) === pending) directUrlInFlight.delete(key);
  });
  directUrlInFlight.set(key, pending);
  return pending;
}

/** Kept for callers; browsing sources must never create provider downloads. */
export function prefetchDebridDirectUrl(_url: string | null | undefined): void {
  // All supported resolvers can mutate provider state or mint metered links.
  // Resolution is intentionally deferred until the user selects playback.
}

/** Synchronous cache lookup — lets playback start on the final CDN URL and skip
 * the torrentio redirect chain after a previous explicit resolution. */
export function cachedDebridDirectUrl(url: string | null | undefined): string | null {
  const info = parseDebridStream(url);
  if (!info) return null;
  return readDirectUrlCache(directUrlCacheKey(info));
}

// ---------- TorBox ----------

type TorboxEnvelope<T> = { success: boolean; error?: string | null; detail?: string; data?: T };

type TorboxTorrent = {
  id: number;
  hash?: string;
  files?: Array<{ id: number; name?: string; short_name?: string; size?: number }>;
};

const VIDEO_FILE = /\.(mkv|mp4|m4v|mov|avi|ts|webm|wmv)$/i;

async function torboxApi<T>(path: string, apiKey: string, form?: Record<string, string>): Promise<TorboxEnvelope<T>> {
  return jsonRequest<TorboxEnvelope<T>>(
    apiProxiedUrl(`https://api.torbox.app/v1/api${path}`, {
      Authorization: `Bearer ${apiKey}`,
      ...(form ? { "content-type": "application/x-www-form-urlencoded" } : {})
    }),
    form ? { method: "POST", body: new URLSearchParams(form).toString(), cache: "no-store" } : { cache: "no-store" }
  );
}

// Only read-only account lookup is retried. An uncertain create/requestdl
// response may already have created a download or minted a metered link.
async function torboxApiRetry<T>(path: string, apiKey: string): Promise<TorboxEnvelope<T>> {
  try {
    return await torboxApi<T>(path, apiKey);
  } catch {
    await new Promise((resolve) => setTimeout(resolve, 600));
    return torboxApi<T>(path, apiKey);
  }
}

// Torrents resolved in this tab (a next episode of the same pack, another try).
const TORBOX_KNOWN_TTL_MS = 10 * 60 * 1000;
const TORBOX_KNOWN_LIMIT = 50;
const torboxKnown = new Map<string, { at: number; torrent: TorboxTorrent }>();
const torboxKey = (info: DebridStreamInfo) => `${info.apiKey}|${info.infoHash}`;

function knownTorboxTorrent(info: DebridStreamInfo): TorboxTorrent | null {
  const known = torboxKnown.get(torboxKey(info));
  return known && Date.now() >= known.at && Date.now() - known.at < TORBOX_KNOWN_TTL_MS ? known.torrent : null;
}

function rememberTorboxTorrent(info: DebridStreamInfo, torrent: TorboxTorrent) {
  torboxKnown.delete(torboxKey(info));
  torboxKnown.set(torboxKey(info), { at: Date.now(), torrent });
  while (torboxKnown.size > TORBOX_KNOWN_LIMIT) torboxKnown.delete(torboxKnown.keys().next().value!);
  return torrent;
}

/** Looks through the whole account: megabytes and seconds on a large one, and only its newest 1000. */
async function findTorboxTorrent(info: DebridStreamInfo): Promise<TorboxTorrent | null> {
  const list = await torboxApiRetry<TorboxTorrent[]>("/torrents/mylist?bypass_cache=true&limit=1000", info.apiKey);
  if (!list.success) throw new Error(torboxError(list));
  return (list.data ?? []).find((entry) => entry.hash?.toLowerCase() === info.infoHash) ?? null;
}

type TorboxFile = { id: number; name?: string; short_name?: string; size?: number };
type TorboxFileResolution =
  | { ok: false; error: string }
  | { ok: true; torrent: TorboxTorrent; file: TorboxFile };

/**
 * A cached torrent, without reading the account. Adding it (they just clicked
 * Play on this exact source) is instant, never starts a download
 * (add_only_if_cached) and answers with the same id when it is there already;
 * the cache lists its files under the ids that requestdl takes.
 */
async function addCachedTorboxTorrent(info: DebridStreamInfo): Promise<{ torrent: TorboxTorrent | null; unanswered: boolean }> {
  let unanswered = false;
  const [added, cached] = await Promise.all([
    torboxApi<{ torrent_id?: number }>("/torrents/createtorrent", info.apiKey, {
      magnet: `magnet:?xt=urn:btih:${info.infoHash}`,
      add_only_if_cached: "true"
    }).catch(() => { unanswered = true; return null; }),
    torboxApi<Record<string, { files?: TorboxFile[] | null } | undefined> | null>(`/torrents/checkcached?format=object&list_files=true&hash=${info.infoHash}`, info.apiKey).catch(() => null)
  ]);
  const id = added?.success ? added.data?.torrent_id : undefined;
  const files = cached?.success ? cached.data?.[info.infoHash]?.files : undefined;
  return { torrent: id !== undefined && files?.length ? { id, hash: info.infoHash, files } : null, unanswered };
}

async function resolveTorboxTorrentAndFile(info: DebridStreamInfo, thorough = false): Promise<TorboxFileResolution> {
  let torrent = thorough ? null : knownTorboxTorrent(info);
  let sawTransportFailure = false;
  if (!torrent && !thorough) {
    const added = await addCachedTorboxTorrent(info);
    torrent = added.torrent;
    sawTransportFailure = added.unanswered;
  }
  // Not in TorBox's cache can still be in the account (downloaded earlier).
  const quick = !!torrent;
  if (!torrent) torrent = await findTorboxTorrent(info);
  if (!torrent) {
    // Only claim "not cached" when TorBox actually said so — a failed proxy
    // round-trip is a connectivity problem, not a caching problem.
    return {
      ok: false,
      error: sawTransportFailure
        ? "TorBox did not respond — trying the next source."
        : "This file is not cached on TorBox yet. Start the download once, then try again."
    };
  }

  const files = (torrent.files ?? []).filter((file) => VIDEO_FILE.test(file.short_name ?? file.name ?? ""));
  const file = pickDebridFile(files, info.fileName, (candidate) => candidate.name ?? candidate.short_name ?? "", (candidate) => candidate.size ?? 0);
  if (!file && quick) return resolveTorboxTorrentAndFile(info, true);
  if (!file) return { ok: false, error: SELECTED_FILE_UNAVAILABLE };
  return { ok: true, torrent: rememberTorboxTorrent(info, torrent), file };
}

async function torboxDirectUrl(info: DebridStreamInfo, thorough = false): Promise<TranscodeResult> {
  const resolved = await resolveTorboxTorrentAndFile(info, thorough);
  if (!resolved.ok) return { error: resolved.error };
  const params = new URLSearchParams({ token: info.apiKey, torrent_id: String(resolved.torrent.id), redirect: "false" });
  params.set("file_id", String(resolved.file.id));
  const dl = await torboxApi<string>(`/torrents/requestdl?${params.toString()}`, info.apiKey);
  if (!dl.success || typeof dl.data !== "string" || !/^https?:\/\//i.test(dl.data)) {
    // Refused (removed since, or its id not known everywhere yet): look it up in the account.
    if (!thorough) return torboxDirectUrl(info, true);
    return { error: torboxError(dl) };
  }
  return { url: dl.data };
}

type TorboxAudio = { codec?: string; channels?: number; language?: string | null; language_full?: string | null; title?: string | null };

function torboxAudioTracks(data: Record<string, unknown> | undefined): ProviderAudioTrack[] {
  const audios = (data?.metadata as { audios?: unknown } | null | undefined)?.audios;
  return (Array.isArray(audios) ? audios as TorboxAudio[] : []).map((track, index) => ({
    index, language: track.language ?? undefined, codec: track.codec,
    label: [track.language_full ?? track.language?.toUpperCase(), track.title, track.codec?.toUpperCase(), track.channels ? `${track.channels}ch` : ""].filter(Boolean).join(" / ") || `Audio ${index + 1}`
  }));
}

/** Which audio track a file was last converted with, so that the next start asks for it straight away. */
const torboxAudioChoice = new Map<string, number>();

async function torboxTranscode(info: DebridStreamInfo, audio: TranscodeAudio): Promise<TranscodeResult> {
  const resolved = await resolveTorboxTorrentAndFile(info);
  if (!resolved.ok) return { error: resolved.error };
  const { torrent, file } = resolved;

  const create = (audioIndex?: number) => {
    const params = new URLSearchParams({ id: String(torrent.id), type: "torrent" });
    params.set("file_id", String(file.id));
    // Counted over the audio tracks alone, from 0. Left out, TorBox takes the first one,
    // which in many releases is another language than the film's own.
    if (audioIndex !== undefined) params.set("chosen_audio_index", String(audioIndex));
    return torboxApi<Record<string, unknown>>(`/stream/createstream?${params.toString()}`, info.apiKey);
  };
  const choiceKey = JSON.stringify([info.infoHash, file.id, audio.language ?? ""]);
  const asked = audio.index ?? torboxAudioChoice.get(choiceKey);
  let created = await create(asked);
  if (!created.success) return { error: torboxError(created) };
  const tracks = torboxAudioTracks(created.data);
  let index = asked ?? (typeof created.data?.audio_index === "number" ? created.data.audio_index : 0);
  if (asked === undefined && tracks.length > 1) {
    const wanted = preferredAudioIndex(tracks.map((track) => ({ ...track, codec: track.codec ?? "", browserPlayable: true, passthrough: false })), audio.language);
    if (wanted >= 0 && wanted !== index) {
      const again = await create(wanted).catch(() => null);
      if (again?.success) { created = again; index = wanted; }
    }
  }
  if (tracks.length > 1) torboxAudioChoice.set(choiceKey, index);
  const withAudio = (url: string): TranscodeResult => ({ url, ...(tracks.length ? { audio: { tracks, index } } : {}) });

  const direct = findStreamUrl(created.data);
  if (direct) return withAudio(direct);

  const token = stringField(created.data, "token") ?? stringField(created.data, "file_token");
  const presigned = stringField(created.data, "presigned_token");
  if (token && presigned) {
    const data = await torboxApi<Record<string, unknown>>(
      `/stream/getstreamdata?token=${encodeURIComponent(token)}&presigned_token=${encodeURIComponent(presigned)}`,
      info.apiKey
    );
    if (!data.success) return { error: torboxError(data) };
    const url = findStreamUrl(data.data);
    if (url) return withAudio(url);
  }

  return { error: "TorBox did not return a playable stream URL." };
}

const TORBOX_PLAN_MESSAGE = "Web transcoding requires the TorBox Pro plan. Upgrade at torbox.app, or use VLC/Infuse.";

function torboxError(envelope: TorboxEnvelope<unknown>): string {
  if (envelope.error === "PLAN_RESTRICTED_FEATURE") {
    return TORBOX_PLAN_MESSAGE;
  }
  return envelope.detail || envelope.error || "TorBox stream request failed";
}

// ---------- Real-Debrid ----------

type RdTorrent = { id: string; hash?: string };
type RdTorrentInfo = {
  id: string;
  status?: string;
  files?: Array<{ id: number; path?: string; bytes?: number; selected?: number }>;
  links?: string[];
};
type RdUnrestrict = { id?: string; download?: string; streamable?: number };

const RD_BASE = "https://api.real-debrid.com/rest/1.0";

async function rdGet<T>(path: string, apiKey: string): Promise<T> {
  return jsonRequest<T>(apiProxiedUrl(`${RD_BASE}${path}`, { Authorization: `Bearer ${apiKey}` }), { cache: "no-store" });
}

async function rdPost<T>(path: string, apiKey: string, form: Record<string, string>): Promise<T> {
  return jsonRequest<T>(apiProxiedUrl(`${RD_BASE}${path}`, {
    Authorization: `Bearer ${apiKey}`,
    "content-type": "application/x-www-form-urlencoded"
  }), {
    method: "POST",
    body: new URLSearchParams(form).toString()
  });
}

/**
 * Adds the torrent the viewer just pressed Play on, as the other services do and
 * as the addon's own link would. A cached torrent is ready right after its files
 * are selected; Real-Debrid starts downloading anything else, like it does for
 * the addon's link.
 */
async function rdAddTorrent(info: DebridStreamInfo): Promise<RdTorrentInfo | { error: string }> {
  const added = await rdPost<{ id?: string }>("/torrents/addMagnet", info.apiKey, { magnet: `magnet:?xt=urn:btih:${info.infoHash}` });
  if (!added?.id) return { error: "Real-Debrid could not add this source." };
  const listed = await rdGet<RdTorrentInfo>(`/torrents/info/${added.id}`, info.apiKey);
  // Every episode of a pack, so the next one is in the account as well.
  const videos = (listed.files ?? []).filter((file) => VIDEO_FILE.test(file.path ?? ""));
  if (videos.length) {
    await rdPost(`/torrents/selectFiles/${added.id}`, info.apiKey, { files: videos.map((file) => file.id).join(",") });
    const detail = await rdGet<RdTorrentInfo>(`/torrents/info/${added.id}`, info.apiKey);
    if (detail.status === "downloaded") return detail;
  }
  return { error: "This file is not cached on Real-Debrid yet. Try again once Real-Debrid has downloaded it, or choose another source." };
}

async function rdUnrestrict(info: DebridStreamInfo): Promise<RdUnrestrict | { error: string }> {
  const torrents = await rdGet<RdTorrent[]>("/torrents?limit=100", info.apiKey);
  const torrent = torrents.find((entry) => entry.hash?.toLowerCase() === info.infoHash);
  const detail = torrent ? await rdGet<RdTorrentInfo>(`/torrents/info/${torrent.id}`, info.apiKey) : await rdAddTorrent(info);
  if ("error" in detail) return { error: detail.error };
  const selected = (detail.files ?? []).filter((file) => file.selected === 1);
  const videos = selected.filter((file) => VIDEO_FILE.test(file.path ?? ""));
  // Torrentio's Real-Debrid /null/<index> route explicitly uses file.id - 1.
  // No such mapping is assumed for other providers or their array ordering.
  // https://github.com/TheBeastLT/torrentio-scraper/blob/master/addon/moch/realdebrid.js
  const file = info.fileName === undefined && info.fileIndex !== undefined
    ? videos.find((candidate) => candidate.id === info.fileIndex! + 1)
    : pickDebridFile(videos, info.fileName, (candidate) => candidate.path ?? "", (candidate) => candidate.bytes ?? 0);
  if (!file) return { error: SELECTED_FILE_UNAVAILABLE };
  // A bundled archive cannot safely be associated with one selected episode.
  if (detail.links?.length !== selected.length) return { error: "Real-Debrid did not expose separate links for the selected files." };
  const link = detail.links[selected.indexOf(file)];
  if (!link) return { error: "Real-Debrid did not expose a link for this file." };
  const unrestricted = await rdPost<RdUnrestrict>("/unrestrict/link", info.apiKey, { link });
  if (!unrestricted.id) return { error: "Real-Debrid could not unrestrict this file." };
  return unrestricted;
}

async function realDebridDirectUrl(info: DebridStreamInfo): Promise<TranscodeResult> {
  const unrestricted = await rdUnrestrict(info);
  if ("error" in unrestricted) return { error: unrestricted.error };
  return unrestricted.download ? { url: unrestricted.download } : { error: "Real-Debrid returned no direct download URL." };
}

async function realDebridTranscode(info: DebridStreamInfo): Promise<TranscodeResult> {
  const unrestricted = await rdUnrestrict(info);
  if ("error" in unrestricted) return { error: unrestricted.error };

  const transcoded = await rdGet<Record<string, unknown>>(`/streaming/transcode/${unrestricted.id}`, info.apiKey);
  const apple = transcoded.apple;
  const appleUrl =
    typeof apple === "string" ? apple : apple && typeof apple === "object" ? firstStringValue(apple as Record<string, unknown>, ["full"]) : null;
  if (appleUrl) return { url: appleUrl };
  const any = findStreamUrl(transcoded);
  if (any) return { url: any };
  return { error: "Real-Debrid has no transcode for this file (it may not be streamable)." };
}

// ---------- Premiumize ----------
// Docs: POST /transfer/directdl with src=magnet returns the file tree for a
// cached torrent immediately (content[].link is the direct CDN url). Bearer
// auth; all calls ride /api/proxy (no CORS on the debrid API). Verified URL
// token against live torrentio: /resolve/premiumize/<key>/<hash>/<file>.
type PmContentItem = { path?: string; link?: string; size?: number };
type PmDirectDl = { status?: string; message?: string; content?: PmContentItem[] };

async function premiumizeDirectUrl(info: DebridStreamInfo): Promise<TranscodeResult> {
  const magnet = `magnet:?xt=urn:btih:${info.infoHash}`;
  const payload = await jsonRequest<PmDirectDl>(
    apiProxiedUrl("https://www.premiumize.me/api/transfer/directdl", {
      Authorization: `Bearer ${info.apiKey}`,
      "content-type": "application/x-www-form-urlencoded"
    }),
    { method: "POST", body: new URLSearchParams({ src: magnet }).toString(), cache: "no-store" }
  ).catch(() => null);
  if (!payload || payload.status !== "success") {
    return { error: payload?.message || "Premiumize could not open this torrent (it may not be cached)." };
  }
  const videos = (payload.content ?? []).filter((item) => item.link && VIDEO_FILE.test(item.path ?? ""));
  if (!videos.length) return { error: "Premiumize returned no downloadable video file for this source." };
  const pick = pickDebridFile(videos, info.fileName, (item) => item.path ?? "", (item) => item.size ?? 0);
  return pick?.link ? { url: pick.link } : { error: SELECTED_FILE_UNAVAILABLE };
}

// ---------- AllDebrid ----------
// Docs (v4, Bearer auth, agent no longer required): magnet/upload adds/looks up
// by infohash → magnet/status(id) reports ready + gives file links → link/unlock
// turns a locked link into a direct CDN url. Verified URL token against live
// torrentio: /resolve/alldebrid/<key>/<hash>/<file>.
type AdEnvelope<T> = { status?: string; data?: T; error?: { code?: string; message?: string } };
type AdMagnet = { id?: number; hash?: string; ready?: boolean; name?: string };
type AdStatusFile = { n?: string; l?: string; s?: number; e?: AdStatusFile[] };
type AdStatus = { id?: number; status?: string; statusCode?: number; links?: Array<{ link?: string; filename?: string; size?: number }>; files?: AdStatusFile[] };

async function adPost<T>(path: string, apiKey: string, form: Record<string, string>) {
  return jsonRequest<AdEnvelope<T>>(
    apiProxiedUrl(`https://api.alldebrid.com/v4${path}`, {
      Authorization: `Bearer ${apiKey}`,
      "content-type": "application/x-www-form-urlencoded"
    }),
    { method: "POST", body: new URLSearchParams(form).toString(), cache: "no-store" }
  );
}

async function allDebridDirectUrl(info: DebridStreamInfo): Promise<TranscodeResult> {
  // Upload/look up the magnet — for a cached torrent this returns immediately
  // with an id we can query. (Re-uploading an existing magnet is idempotent.)
  const upload = await adPost<{ magnets?: AdMagnet[] }>("/magnet/upload", info.apiKey, {
    "magnets[]": `magnet:?xt=urn:btih:${info.infoHash}`
  }).catch(() => null);
  if (!upload || upload.status !== "success") {
    return { error: upload?.error?.message || "AllDebrid could not open this torrent." };
  }
  const magnet = (upload.data?.magnets ?? [])[0];
  if (!magnet?.id) return { error: "AllDebrid did not return a magnet id for this source." };

  const status = await adPost<{ magnets?: AdStatus }>("/magnet/status", info.apiKey, { id: String(magnet.id) }).catch(() => null);
  if (!status || status.status !== "success") {
    return { error: status?.error?.message || "AllDebrid could not read this torrent's status." };
  }
  // status.data.magnets is an object (single) when queried by id.
  const detail = status.data?.magnets;
  if (!detail || (detail.statusCode !== undefined && detail.statusCode !== 4)) {
    // statusCode 4 = "Ready". Anything else means it's still downloading/queued.
    return { error: "This file is not cached on AllDebrid yet. Start it once, then try again." };
  }
  // Prefer the flat `links` list; fall back to the nested `files` tree (v4.1).
  const flat = (detail.links ?? [])
    .filter((entry) => entry.link && VIDEO_FILE.test(entry.filename ?? ""))
    .map((entry) => ({ name: entry.filename ?? "", link: entry.link!, size: entry.size ?? 0 }));
  const nested = flat.length ? [] : flattenAdFiles(detail.files ?? []);
  const candidates = flat.length ? flat : nested;
  if (!candidates.length) return { error: "AllDebrid returned no downloadable video file for this source." };
  const pick = pickDebridFile(candidates, info.fileName, (c) => c.name, (c) => c.size);
  if (!pick?.link) return { error: SELECTED_FILE_UNAVAILABLE };

  // The link from status is a locked AllDebrid link — unlock it to the CDN url.
  const unlocked = await adPost<{ link?: string }>("/link/unlock", info.apiKey, { link: pick.link }).catch(() => null);
  if (!unlocked || unlocked.status !== "success") {
    return { error: unlocked?.error?.message || "AllDebrid could not unlock this file." };
  }
  return unlocked.data?.link ? { url: unlocked.data.link } : { error: "AllDebrid returned no direct download URL." };
}

function flattenAdFiles(files: AdStatusFile[], prefix = ""): Array<{ name: string; link: string; size: number }> {
  const out: Array<{ name: string; link: string; size: number }> = [];
  for (const file of files) {
    const name = `${prefix}${file.n ?? ""}`;
    if (file.l && VIDEO_FILE.test(name)) out.push({ name, link: file.l, size: file.s ?? 0 });
    if (file.e?.length) out.push(...flattenAdFiles(file.e, `${name}/`));
  }
  return out;
}

const SELECTED_FILE_UNAVAILABLE = "The selected file is missing or ambiguous in this provider's available files. Choose another source.";

function validateFileSelection(info: DebridStreamInfo): string | null {
  if (info.fileName !== undefined && !info.fileName.trim()) return SELECTED_FILE_UNAVAILABLE;
  if (info.fileIndex !== undefined) {
    if (!Number.isSafeInteger(info.fileIndex) || info.fileIndex < 0 || info.fileIndex >= Number.MAX_SAFE_INTEGER) {
      return "The selected file index is invalid.";
    }
    if (info.fileName === undefined && info.provider !== "realdebrid") {
      return "The selected file needs a filename; this provider's file IDs cannot be inferred from a torrent index.";
    }
  }
  return null;
}

// A requested episode must match a unique filename/path, never a substring or
// the largest fallback. Provider-added root directories are allowed at a path
// boundary; duplicate basenames require a more specific path.
function pickDebridFile<T>(items: T[], wantedName: string | undefined, nameOf: (item: T) => string, sizeOf: (item: T) => number): T | undefined {
  if (wantedName === undefined) return items.slice().sort((a, b) => sizeOf(b) - sizeOf(a))[0];
  const normalize = (name: string) => name.replace(/\\/g, "/").replace(/^\/+/, "").toLowerCase();
  const wanted = normalize(wantedName);
  if (!wanted) return undefined;
  const matches = items.filter((item) => {
    const name = normalize(nameOf(item));
    return name === wanted || name.endsWith(`/${wanted}`);
  });
  return matches.length === 1 ? matches[0] : undefined;
}

// ---------- helpers ----------

function safeDecode(value: string) {
  try {
    return decodeURIComponent(value);
  } catch {
    return value;
  }
}

function stringField(data: unknown, key: string): string | null {
  if (!data || typeof data !== "object") return null;
  const value = (data as Record<string, unknown>)[key];
  return typeof value === "string" && value ? value : null;
}

function firstStringValue(record: Record<string, unknown>, preferredKeys: string[] = []): string | null {
  for (const key of preferredKeys) {
    if (typeof record[key] === "string") return record[key] as string;
  }
  for (const value of Object.values(record)) {
    if (typeof value === "string" && /^https?:\/\//i.test(value)) return value;
  }
  return null;
}

function findStreamUrl(data: unknown, depth = 0): string | null {
  if (depth > 4 || data == null) return null;
  if (typeof data === "string") {
    return /^https?:\/\//i.test(data) && (data.includes(".m3u8") || data.includes("/stream")) ? data : null;
  }
  if (Array.isArray(data)) {
    for (const item of data) {
      const found = findStreamUrl(item, depth + 1);
      if (found) return found;
    }
    return null;
  }
  if (typeof data === "object") {
    const record = data as Record<string, unknown>;
    for (const key of ["stream_url", "hls_url", "playback_url", "url", "link"]) {
      const value = record[key];
      if (typeof value === "string" && /^https?:\/\//i.test(value)) return value;
    }
    for (const value of Object.values(record)) {
      const found = findStreamUrl(value, depth + 1);
      if (found) return found;
    }
  }
  return null;
}

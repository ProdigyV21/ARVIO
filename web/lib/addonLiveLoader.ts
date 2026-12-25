// Loads the channel lists of add-ons for Live TV (rules: addonLiveChannels.ts). Real lists run
// from a few dozen channels to 70,000+, so pages are read a few at a time, the first channels
// show at once, and a finished list is kept in the browser's cache for the next visits.
import { addonSourceSignature, channelBuilder, keepMissingChannels, mergeCatalogChannels, qualityLabel, type AddonCatalogChannel, type AddonLiveSource } from "./addonLiveChannels";
import { proxiedUrl, jsonRequest } from "./http";
import { readCachedText, sha1Hex, writeCachedText } from "./iptv";
import { sportsAddonUrl } from "./sportsAddons";
import { loadStored, saveStored } from "./storage";
import type { AddonCatalog, IptvChannel } from "./types";

/** Only there to stop an add-on whose catalog never ends. */
export const MAX_ADDON_CHANNELS = 150_000;
/** Add-ons normally allow direct browser requests; one that does not goes through the app's server, which is not made for thousands of pages. */
export const MAX_PROXY_REQUESTS = 40;
export const ADDON_LIST_TTL_MS = 6 * 60 * 60_000;
/** A list with missing pages is tried again this soon. */
const INCOMPLETE_TTL_MS = 2 * 60_000;
/** An add-on that only had games is asked again after this long. */
const NO_CHANNELS_TTL_MS = 24 * 60 * 60_000;
const NO_CHANNELS_KEY = "arvio.web.addonLive.empty.v1";
const REQUESTS_AT_ONCE = 5;
const PAGES_AT_ONCE = 4;
const PAGE_ATTEMPTS = 3;
const PAGE_TIMEOUT_MS = 25_000;

export type AddonList = { signature: string; at: number; channels: IptvChannel[]; complete: boolean };
export type AddonListError = { playlistId: string; name: string; message: string };
/** `complete`: no pages are missing, so the lists need no reload for a while. */
export type AddonLoad = { channels: IptvChannel[]; errors: AddonListError[]; complete: boolean };

const lists = new Map<string, AddonList>();
const running = new Map<string, { signature: string; task: Promise<AddonList | null>; listeners: Set<(channels: IptvChannel[]) => void> }>();
/** Add-ons whose server refuses direct browser requests, by source id. */
const throughProxy = new Set<string>();
/** Add-ons that answered this browser itself: a hiccup there is no reason to use the app's server. */
const answersDirectly = new Set<string>();

const signatureOf = (source: AddonLiveSource) => sha1Hex(addonSourceSignature(source));
const wait = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

/** True when the add-on turned out to have games only (they are in Sports). */
export function knownWithoutChannels(source: AddonLiveSource, now = Date.now()): boolean {
  const at = loadStored<Record<string, number>>(NO_CHANNELS_KEY, {})[signatureOf(source)] ?? 0;
  return at > 0 && now >= at && now - at < NO_CHANNELS_TTL_MS;
}

function rememberChannelCount(signature: string, count: number) {
  const known = loadStored<Record<string, number>>(NO_CHANNELS_KEY, {});
  if (count && !(signature in known)) return;
  const now = Date.now();
  const kept = Object.entries(known).filter(([key, at]) => key !== signature && now - at < NO_CHANNELS_TTL_MS).slice(-20);
  saveStored(NO_CHANNELS_KEY, Object.fromEntries(count ? kept : [...kept, [signature, now]]));
}

export function isUsableDirectly(source: Pick<AddonLiveSource, "id">) {
  return !throughProxy.has(source.id);
}

/** An add-on answer: straight from the add-on, or through the app's server when its server refuses browsers. */
export async function addonLiveRequest<T>(source: Pick<AddonLiveSource, "id">, url: string, signal: AbortSignal): Promise<T> {
  if (!throughProxy.has(source.id)) {
    try {
      const answer = await jsonRequest<T>(url, { signal });
      answersDirectly.add(source.id);
      return answer;
    } catch (error) {
      // An HTTP answer or a cancelled request is not a browser restriction: the server would get the same.
      if (signal.aborted || answersDirectly.has(source.id) || typeof (error as { status?: number })?.status === "number") throw error;
    }
  }
  const answer = await jsonRequest<T>(proxiedUrl(url), { signal });
  throughProxy.add(source.id);
  return answer;
}

type Page = Record<string, unknown>[];

/**
 * Reads one catalog page by page until the add-on has no more. `page` answers null when a
 * request failed; `onItems` receives the items not seen before and returns how many channels
 * the catalog holds so far. True when every page answered, false when some are missing, null
 * when the add-on did not answer at all.
 */
export async function readCatalog(paginated: boolean, limit: number, page: (skip?: number) => Promise<Page | null>, onItems: (items: Page) => number): Promise<boolean | null> {
  const first = await page(paginated ? 0 : undefined);
  if (!first) return null;
  let count = onItems(first);
  // A catalog of games and events: leave it to Sports.
  if (!count || !paginated) return true;
  const seen = new Set(first.map((item) => item?.id));
  let next = 1;
  let complete = true;
  while (count < limit) {
    const pages = await Promise.all(Array.from({ length: PAGES_AT_ONCE }, (_, index) => page((next + index) * first.length)));
    next += PAGES_AT_ONCE;
    if (pages.every((items) => !items)) return false;
    for (const items of pages) {
      // One lost page does not end the list; the channels after it still show.
      if (!items) { complete = false; continue; }
      const fresh = items.filter((item) => item?.id && !seen.has(item.id) && seen.add(item.id));
      // Past the end, or an add-on that ignores paging and repeats itself. A page that is
      // merely short is not the end: add-ons drop items from a page.
      if (!fresh.length) return complete;
      count = onItems(fresh);
    }
  }
  return complete;
}

function limiter(max: number) {
  let active = 0;
  const queue: Array<() => void> = [];
  return async <T>(task: () => Promise<T>): Promise<T> => {
    if (active >= max) await new Promise<void>((resolve) => queue.push(resolve));
    else active++;
    try { return await task(); }
    finally { const next = queue.shift(); if (next) next(); else active--; }
  };
}

async function loadSource(source: AddonLiveSource, signature: string, publish: (channels: IptvChannel[]) => void): Promise<AddonList | null> {
  const permit = limiter(REQUESTS_AT_ONCE);
  const build = channelBuilder(source);
  const items: AddonCatalogChannel[][] = source.catalogs.map(() => []);
  const answers: Array<boolean | null | undefined> = source.catalogs.map(() => undefined);
  const previous = lists.get(source.id)?.channels ?? [];
  let proxied = 0;
  let shownAt = 0;
  const count = () => items.reduce((sum, list) => sum + list.length, 0);
  const current = () => {
    const merged = mergeCatalogChannels(items, MAX_ADDON_CHANNELS);
    if (answers.every((answer) => answer === true)) return merged;
    const groupsOf = (finished: boolean) => new Set(items.flatMap((list, index) => (answers[index] === true) === finished ? [...new Set(list.map((item) => item.channel.group))] : []));
    const open = groupsOf(false);
    return keepMissingChannels(merged, previous, new Set([...groupsOf(true)].filter((group) => !open.has(group))));
  };
  // The first channels show at once; after that every few seconds, less often for a long list.
  const progress = () => {
    const now = Date.now();
    const total = count();
    if (!total || (shownAt && now - shownAt < 1500 + total / 10)) return;
    shownAt = now;
    publish(current());
  };
  const page = async (catalog: AddonCatalog, skip?: number): Promise<Page | null> => {
    const url = sportsAddonUrl(source.addon.manifestUrl, "catalog", catalog.type, catalog.id, skip);
    // Only later pages are asked again: a dead add-on should not take three times as long.
    for (let attempt = 0; attempt < (skip ? PAGE_ATTEMPTS : 1); attempt++) {
      if (attempt) await wait(1000 * attempt);
      const answer = await permit(async () => {
        if (throughProxy.has(source.id) && ++proxied > MAX_PROXY_REQUESTS) return "stop" as const;
        try { return await addonLiveRequest<{ metas?: Page; items?: Page }>(source, url, AbortSignal.timeout(PAGE_TIMEOUT_MS)) ?? {}; }
        catch { return null; }
      });
      if (answer === "stop") return null;
      if (answer) { const metas = answer.metas ?? answer.items; return Array.isArray(metas) ? metas : []; }
    }
    return null;
  };
  await Promise.all(source.catalogs.map(async (catalog, index) => {
    answers[index] = await readCatalog(Boolean(catalog.extra?.some((extra) => extra.name === "skip")), MAX_ADDON_CHANNELS,
      (skip) => page(catalog, skip),
      (metas) => {
        for (const meta of metas) { const channel = meta && build(meta, catalog); if (channel) items[index].push(channel); }
        progress();
        return items[index].length;
      });
  }));
  if (answers.every((answer) => answer === null)) return null;
  return { signature, at: Date.now(), channels: current(), complete: answers.every((answer) => answer === true) };
}

// The browser's copy: no add-on link in it, only a hash of it.
type StoredList = { signature: string; at: number; groups: string[]; types: string[]; rows: Array<[string, string, number, number, string?]> };
const cacheKeyOf = (source: AddonLiveSource) => `https://arvio.local/iptv-cache/${sha1Hex(`addon-live:${source.id}`)}`;

export function packList(list: AddonList): string {
  const groups = new Map<string, number>(), types = new Map<string, number>();
  const indexOf = (map: Map<string, number>, key: string) => { if (!map.has(key)) map.set(key, map.size); return map.get(key)!; };
  const rows = list.channels.map((channel): StoredList["rows"][number] => {
    const row: StoredList["rows"][number] = [channel.id.slice(channel.id.indexOf(":") + 1), channel.name, indexOf(groups, channel.group), indexOf(types, channel.addonTv?.type ?? "tv")];
    if (channel.logo) row.push(channel.logo);
    return row;
  });
  return JSON.stringify({ signature: list.signature, at: list.at, groups: [...groups.keys()], types: [...types.keys()], rows } satisfies StoredList);
}

export function unpackList(value: string, source: AddonLiveSource): AddonList | null {
  try {
    const stored = JSON.parse(value) as StoredList;
    const refs = stored.types.map((type) => ({ addonId: source.addon.id, type }));
    return { signature: stored.signature, at: stored.at, complete: true, channels: stored.rows.map(([id, name, group, type, logo]) =>
      ({ id: `${source.id}:${id}`, name, group: stored.groups[group], logo, streamUrl: "", addonTv: refs[type], qualityLabel: qualityLabel(name) })) };
  } catch { return null; }
}

async function restore(source: AddonLiveSource): Promise<AddonList | null> {
  const stored = await readCachedText(cacheKeyOf(source));
  const list = stored?.text ? unpackList(stored.text, source) : null;
  if (list) lists.set(source.id, list);
  return list;
}

function isFresh(list: AddonList, signature: string) {
  const age = Date.now() - list.at;
  return list.signature === signature && age >= 0 && age < (list.complete ? ADDON_LIST_TTL_MS : INCOMPLETE_TTL_MS);
}

/**
 * The channels of every source. `onProgress` gets what is in so far, while the rest loads.
 * An add-on that fails keeps the channels it had. `fresh` asks the add-ons again (Refresh).
 */
export async function loadAddonLiveChannels(sources: AddonLiveSource[], { fresh = false, onProgress }: { fresh?: boolean; onProgress?: (channels: IptvChannel[]) => void } = {}): Promise<AddonLoad> {
  const parts: IptvChannel[][] = sources.map(() => []);
  const errors: AddonListError[] = [];
  let complete = true;
  await Promise.all(sources.map(async (source, index) => {
    const signature = signatureOf(source);
    const show = (channels: IptvChannel[]) => { parts[index] = channels; onProgress?.(parts.flat()); };
    if (!fresh && knownWithoutChannels(source)) return;
    const known = lists.get(source.id) ?? await restore(source);
    if (known && !fresh && isFresh(known, signature)) { parts[index] = known.channels; complete &&= known.complete; return; }
    if (known?.channels.length) show(known.channels);
    let load = running.get(source.id);
    if (!load || load.signature !== signature) {
      const listeners = new Set<(channels: IptvChannel[]) => void>();
      const task = loadSource(source, signature, (channels) => listeners.forEach((listener) => listener(channels))).catch(() => null);
      const started = { signature, task, listeners };
      load = started;
      running.set(source.id, started);
      void task.then(async (list) => {
        if (running.get(source.id) !== started) return;
        running.delete(source.id);
        if (!list) return;
        lists.set(source.id, list);
        if (!list.complete) return;
        rememberChannelCount(signature, list.channels.length);
        if (list.channels.length) await writeCachedText(cacheKeyOf(source), packList(list));
      });
    }
    load.listeners.add(show);
    const list = await load.task;
    load.listeners.delete(show);
    complete &&= Boolean(list?.complete);
    if (list) parts[index] = list.channels;
    else {
      parts[index] = known?.channels ?? [];
      errors.push({ playlistId: source.id, name: source.name, message: "Failed to fetch" });
    }
  }));
  // One source keeps its own array, so an unchanged list does not look like a new one.
  const filled = parts.filter((channels) => channels.length);
  return { channels: filled.length === 1 ? filled[0] : filled.flat(), errors, complete };
}

// Everything Live TV shows, from the web store: channels, groups, guide, favorites, folders.
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { sportsEventCatalogs } from "@/lib/sportsAddons";
import { accessibleChannels, groupKey, IPTV_SNAPSHOT_TTL_MS, iptvPlaylistSignature, xtreamInfoFromUrl } from "@/lib/iptv";
import { applyChannelNames, channelListName, numberedInFolder } from "@/lib/iptvChannelEdits";
import { applyChannelOrder, groupNameOf } from "@/lib/iptvGroups";
import { applyGuideFixes, guideChannelOf, type GuideFixes } from "@/lib/iptvGuideFixes";
import { channelIdentityIndex, normalizeTvSession, resolveChannelReferences } from "@/lib/iptvSession";
import { remindedProgrammeIds } from "@/lib/programmeReminders";
import { useSportsPreferences } from "@/lib/sportsPreferences";
import { channelPlaylistId, liveTvStalkerPortals, stalkerSourceSignature } from "@/lib/stalkerPortals";
import { authClient, useAppPick } from "@/lib/store";
import type { IptvChannel, IptvChannelFolder } from "@/lib/types";
import { usePrefs } from "~/data/prefs";
import { channelsIn, folderOf, groupOf, tidy, traitsOf, treeOf, type Category } from "./category";

const NO_FOLDERS: IptvChannelFolder[] = [];
const GUIDE_BATCH_MS = 300;
const NO_COPIES = new Set<string>();
const NO_KEY = new Set(["none", "null", "nil", "dummy", "0", "-", "n/a", "na", "no epg", "noepg", "unknown"]);
/** What two copies of a channel share: the id of its guide, or its name (Android's IptvChannelMerge). */
function channelKey(channel: IptvChannel): string | null {
  const plain = (value: string | undefined) => { const text = value?.trim().toLowerCase(); return text && !NO_KEY.has(text) ? text : null; };
  return plain(channel.tvgId) ?? plain(channelListName(channel));
}
/** The channels an earlier list already has. Doubles inside one list stay: that is how the provider made it. */
function copiesIn(channels: IptvChannel[]): Set<string> {
  const owner = new Map<string, string>(), copies = new Set<string>();
  for (const channel of channels) {
    const key = channelKey(channel), source = channelPlaylistId(channel.id);
    if (!key) continue;
    const first = owner.get(key);
    if (first === undefined) owner.set(key, source); else if (first !== source) copies.add(channel.id);
  }
  return copies;
}
/** Which lists the page shows: kept while the app is open, like Android's saved screen state. */
export interface Source { id: string; name: string }

export function useLive(categoryId: string, provider: string, unlocked: Set<string>) {
  const store = useAppPick("iptvSnapshot", "settings", "updateSettings", "refreshIptv", "loadIptvGuide", "busy", "activeProfile", "addons", "addonTv", "loadAddonTv");
  const { iptvSnapshot, settings, updateSettings, refreshIptv, loadIptvGuide, busy, activeProfile, addons, addonTv, loadAddonTv } = store;
  const prefs = usePrefs();
  const { reminders, updateReminders } = useSportsPreferences(authClient, activeProfile?.id);
  const reminded = useMemo(() => remindedProgrammeIds(reminders), [reminders]);

  const playlists = useMemo(() => settings.iptvPlaylists.filter((playlist) => playlist.enabled && playlist.m3uUrl.trim()), [settings.iptvPlaylists]);
  const portals = useMemo(() => liveTvStalkerPortals(settings), [settings.iptvStalkerPortals, settings.iptvStalkerUrl, settings.iptvStalkerMac]); // eslint-disable-line react-hooks/exhaustive-deps
  const sources = useMemo<Source[]>(() => {
    const own = [...portals, ...playlists].map(({ id, name }) => ({ id, name }));
    const taken = new Set(own.map(({ name }) => name?.trim().toLowerCase()));
    return [...own, ...addonTv.sources.map(({ id, name }) => ({ id, name: taken.has(name.trim().toLowerCase()) ? `${name} (add-on)` : name }))];
  }, [playlists, portals, addonTv.sources]);
  const chosen = sources.some((source) => source.id === provider) ? provider : "all";

  // ── Loading ──
  const signature = iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings);
  useEffect(() => {
    if (!playlists.length && !portals.length) return;
    const total = (iptvSnapshot.allChannels ?? iptvSnapshot.channels).length;
    const matches = total > (iptvSnapshot.addonChannelCount ?? 0) && iptvSnapshot.signature === signature;
    if (matches && Date.now() - (iptvSnapshot.loadedAt ?? 0) < IPTV_SNAPSHOT_TTL_MS) return;
    void refreshIptv();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [signature, refreshIptv, playlists.length]);
  useEffect(() => { void loadAddonTv(); }, [addonTv.signature, activeProfile?.id, loadAddonTv]);
  const loading = addonTv.loading || Boolean(busy && /syncing|loading tv/i.test(busy));

  // ── Channels ──
  const listed = iptvSnapshot.allChannels ?? iptvSnapshot.channels;
  const named = useMemo(() => applyChannelNames(listed, settings.iptvChannelNames), [listed, settings.iptvChannelNames]);
  const every = useMemo(() => chosen === "all" ? named : named.filter((channel) => channelPlaylistId(channel.id) === chosen), [named, chosen]);
  const hidden = settings.hiddenGroupIds, lockedKeys = settings.lockedIptvGroupIds;
  const locked = useMemo(() => new Set((lockedKeys ?? []).filter((key) => !unlocked.has(key))), [lockedKeys, unlocked]);
  const channels = useMemo(() => accessibleChannels(every, [...hidden, ...Array.from(locked)]), [every, hidden, locked]);
  const index = useMemo(() => channelIdentityIndex(channels), [channels]);
  const session = useMemo(() => normalizeTvSession(settings.iptvTvSession), [settings.iptvTvSession]);
  /** The number of every channel: the provider's own, or its place in the list. */
  const numbers = useMemo(() => new Map(channels.map((channel, at) => [channel.id, channel.number || String(at + 1)])), [channels]);
  const favorites = useMemo(() => resolveChannelReferences(settings.favoriteChannelIds, index).filter((channel) => !traitsOf(channel).adult), [settings.favoriteChannelIds, index]);
  const favoriteIds = useMemo(() => new Set(favorites.map((channel) => channel.id)), [favorites]);
  const recent = useMemo(() => resolveChannelReferences([...session.recentChannelIds].reverse(), index).filter((channel) => !traitsOf(channel).adult), [session, index]);
  const folders = settings.iptvChannelFolders ?? NO_FOLDERS;
  const folderChannels = useMemo(() => new Map(folders.map((folder) => [folder.id, numberedInFolder(folder, resolveChannelReferences(folder.channels, index))])), [folders, index]);
  /** Saved favorites that have not turned up yet because their list is still on its way. */
  const waiting = loading || (listed.length > 0 && !iptvSnapshot.identitiesLoaded && playlists.length + portals.length > 0);

  // A channel that several lists carry shows once in All Channels; "Choose source" has the others.
  const copies = useMemo(() => prefs.mergeSources && chosen === "all" && sources.length > 1 ? copiesIn(channels) : NO_COPIES, [prefs.mergeSources, chosen, sources.length, channels]);
  const copiesOf = useCallback((channel: IptvChannel) => {
    const key = channelKey(channel), open = accessibleChannels(named, [...hidden, ...Array.from(locked)]);
    const same = key ? open.filter((other) => channelKey(other) === key) : [];
    return same.some(({ id }) => id === channel.id) ? same : [channel, ...same];
  }, [named, hidden, locked]);

  const tree = useMemo(() => {
    const lockedGroups = new Map<string, Category>();
    if (locked.size) for (const channel of accessibleChannels(every, hidden)) {
      const key = groupKey(channel);
      if (!locked.has(key)) continue;
      const group = lockedGroups.get(key);
      if (group) group.count++;
      else lockedGroups.set(key, { id: `grp:${key}`, label: settings.iptvGroupNames?.[key] || tidy(groupNameOf(key)), count: 1, icon: "gridView", group: key, source: channelPlaylistId(channel.id) });
    }
    return treeOf(channels, { favorites: favorites.length, recent: recent.length, folders: folders.map((folder) => ({ folder, count: folderChannels.get(folder.id)?.length ?? 0 })), locked: Array.from(lockedGroups.values()), groupOrder: settings.groupOrder, groupNames: settings.iptvGroupNames, copies: copies.size });
  }, [channels, every, hidden, locked, favorites.length, recent.length, folders, folderChannels, settings.groupOrder, settings.iptvGroupNames, copies]);

  const shown = useMemo(() => {
    const folder = folderOf(categoryId);
    if (folder !== null) return folderChannels.get(folder) ?? [];
    if (categoryId === "fav") return favorites;
    if (categoryId === "recent") return recent;
    const all = channelsIn(categoryId, channels), base = categoryId === "all" && copies.size ? all.filter((channel) => !copies.has(channel.id)) : all;
    const order = settings.iptvSortOrder ?? "provider";
    const number = (channel: IptvChannel) => { const value = parseFloat(channel.number ?? ""); return Number.isNaN(value) ? Infinity : value; };
    const sorted = order === "name" ? [...base].sort((a, b) => a.name.localeCompare(b.name)) : order === "number" ? base.map((channel, at) => ({ channel, at, number: number(channel) })).sort((a, b) => a.number === b.number ? a.at - b.at : a.number - b.number).map(({ channel }) => channel) : base;
    const group = groupOf(categoryId);
    return group === null ? sorted : applyChannelOrder(sorted, settings.iptvChannelOrder?.[group]);
  }, [categoryId, channels, copies, favorites, recent, folderChannels, settings.iptvSortOrder, settings.iptvChannelOrder]);

  // ── Guide ──
  const fixes = useMemo<GuideFixes>(() => ({ sources: settings.iptvGuideSources ?? {}, offsets: settings.iptvGuideOffsets ?? {} }), [settings.iptvGuideSources, settings.iptvGuideOffsets]);
  const guide = useMemo(() => applyGuideFixes(fixes, iptvSnapshot.nowNext), [fixes, iptvSnapshot.nowNext]);
  const [settled, setSettled] = useState<Set<string>>(() => new Set());
  const latest = useRef({ guide, fixes, named, loadIptvGuide });
  latest.current = { guide, fixes, named, loadIptvGuide };
  const queue = useRef(new Map<string, IptvChannel>());
  const timer = useRef(0);
  useEffect(() => { setSettled(new Set()); return () => { window.clearTimeout(timer.current); timer.current = 0; queue.current.clear(); }; }, [signature, activeProfile?.id]);
  /** Asks the guide of these channels, in one go. */
  const want = useCallback((wanted: IptvChannel[]) => {
    const { guide: known, fixes: fixed, named: all } = latest.current;
    const missing: string[] = [];
    for (const channel of wanted) {
      const now = known[channel.id]?.now;
      if (now && now.endUtcMillis > Date.now()) continue;
      const id = guideChannelOf(fixed, channel.id);
      const from = !id ? undefined : id === channel.id ? channel : all.find((item) => item.id === id);
      if (from) queue.current.set(from.id, from); else missing.push(channel.id);
    }
    if (missing.length) setSettled((current) => missing.every((id) => current.has(id)) ? current : new Set([...Array.from(current), ...missing]));
    if (!queue.current.size || timer.current) return;
    timer.current = window.setTimeout(() => {
      timer.current = 0;
      const batch = Array.from(queue.current.values());
      queue.current.clear();
      const ids = batch.map((channel) => channel.id);
      for (const [target, source] of Object.entries(latest.current.fixes.sources)) if (ids.includes(source)) ids.push(target);
      void Promise.resolve(latest.current.loadIptvGuide(batch)).catch(() => undefined).then(() => setSettled((current) => ids.every((id) => current.has(id)) ? current : new Set([...Array.from(current), ...ids])));
    }, GUIDE_BATCH_MS);
  }, []);

  /** Asks the guide of these channels at once and waits for it: the Sports page looks for games in many channels. */
  const readGuide = useCallback(async (wanted: IptvChannel[]) => {
    const { fixes: fixed, named: all, loadIptvGuide: load } = latest.current;
    const moved = Object.keys(fixed.sources).length ? new Map(all.map((channel) => [channel.id, channel])) : null;
    await load(wanted.map((channel) => { const id = guideChannelOf(fixed, channel.id); return id && id !== channel.id ? moved?.get(id) : id ? channel : undefined; }).filter((channel): channel is IptvChannel => Boolean(channel)));
  }, []);

  const hasSports = addons.some((addon) => sportsEventCatalogs(addon).length > 0);
  const xtreamOriginOf = useCallback((channelId: string) => {
    const playlist = settings.iptvPlaylists.find((entry) => entry.id === channelPlaylistId(channelId));
    return playlist ? xtreamInfoFromUrl(playlist.m3uUrl)?.baseUrl ?? null : null;
  }, [settings.iptvPlaylists]);
  return {
    settings, updateSettings, sources, provider: chosen, loading, waiting, channels, every, named, index, favorites, favoriteIds, recent, folders, folderChannels, tree, shown, session, locked, numbers, copiesOf, prefs,
    guide, settled, want, readGuide, addons, profileId: activeProfile?.id ?? null, reminded, reminders, updateReminders, hasSports, xtreamOriginOf, hasSources: sources.length > 0, signature
  };
}
export type Live = ReturnType<typeof useLive>;

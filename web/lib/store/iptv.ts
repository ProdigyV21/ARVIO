// App store (lib/store.tsx): Live TV: the playlist snapshot, channel identities, the guide and the Home "Favorite TV" row.
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { accessibleChannels, iptvPlaylistSignature, loadIptvChannelIdentities, loadIptvGuideForChannels, loadIptvSnapshot } from "../iptv";
import { addonLiveSources, addonSourceSignature, isAddonChannelId, withAddonChannels } from "../addonLiveChannels";
import { ADDON_LIST_TTL_MS, knownWithoutChannels, loadAddonLiveChannels, type AddonListError } from "../addonLiveLoader";
import { loadPublicGuide } from "../publicGuideLoader";
import { cachedFavoriteChannels, favoriteCopyIsStale, resolveFavoriteChannels, saveFavoriteChannels } from "../favoriteTv";
import { applyChannelNames } from "../iptvChannelEdits";
import { isCurrentIptvSnapshot, normalizeTvSession } from "../iptvSession";
import { shouldStartInLastChannel } from "../liveTvStartup";
import { createIptvRefresher } from "../iptvRefresh";
import { channelPlaylistId, hasStalkerPortals, liveTvStalkerPortals, stalkerSourceSignature } from "../stalkerPortals";
import type { AppSettings, IptvChannel, IptvSnapshot } from "../types";
import { authClient } from "./clients";
import type { StoreCore } from "./core";
import type { AddonTvInfo } from "./types";

export const emptyIptv: IptvSnapshot = {
  channels: [],
  grouped: {},
  nowNext: {},
  favoriteGroups: [],
  favoriteChannels: [],
  hiddenGroups: [],
  groupOrder: [],
  playlistWarnings: [],
  epgWarning: undefined,
  loadedAt: 0
};

type AddonTvState = { scope: string; signature: string; channels: IptvChannel[]; errors: AddonListError[]; loading: boolean; loaded: boolean };
const emptyAddonTv: AddonTvState = { scope: "", signature: "", channels: [], errors: [], loading: false, loaded: false };

/**
 * Channels of installed add-ons (addonLiveLoader.ts), kept apart from the playlist snapshot: a
 * list that is still growing must not reset the playlists' guide, and either side can reload alone.
 */
function useAddonTv({ addons, addonsRef, activeProfileId, activeProfileIdRef, auth }: StoreCore) {
  const [state, setState] = useState<AddonTvState>(emptyAddonTv);
  const sources = useMemo(() => addonLiveSources(addons), [addons]);
  const signature = useMemo(() => sources.map(addonSourceSignature).join("\n"), [sources]);
  const scope = `${auth?.userId ?? "local"}:${activeProfileId ?? "local"}`;
  const run = useRef<{ key: string; task: Promise<void> } | null>(null);
  const complete = useRef<{ key: string; at: number } | null>(null);
  const loadAddonTv = useCallback(({ fresh = false }: { fresh?: boolean } = {}): Promise<void> => {
    const wanted = addonLiveSources(addonsRef.current);
    const signature = wanted.map(addonSourceSignature).join("\n");
    const scope = `${authClient.session?.userId ?? "local"}:${activeProfileIdRef.current ?? "local"}`;
    const key = `${scope}\n${signature}`;
    if (run.current?.key === key) return run.current.task;
    if (!fresh && complete.current?.key === key && Date.now() - complete.current.at < ADDON_LIST_TTL_MS) return Promise.resolve();
    complete.current = null;
    const update = (patch: Partial<AddonTvState>) => { if (run.current?.key === key) setState((current) => ({ ...current, ...patch })); };
    const task = (async () => {
      const { channels, errors, complete: whole } = await loadAddonLiveChannels(wanted, { fresh, onProgress: (channels) => update({ channels }) });
      update({ channels, errors, loading: false, loaded: whole });
      if (run.current?.key !== key) return;
      run.current = null;
      if (whole) complete.current = { key, at: Date.now() };
    })();
    run.current = { key, task };
    // Another account or profile starts empty; the same one keeps its list while the new one loads.
    setState((current) => ({ ...(current.scope === scope ? current : emptyAddonTv), scope, signature, errors: [], loading: wanted.length > 0 }));
    return task;
  }, [addonsRef, activeProfileIdRef]);
  return useMemo(() => {
    const own = state.scope === scope ? state : emptyAddonTv;
    const current = own.signature === signature;
    const ids = new Set(sources.map((source) => source.id));
    const channels = current ? own.channels : own.channels.filter((channel) => ids.has(channelPlaylistId(channel.id)));
    const withChannels = new Set(channels.map((channel) => channelPlaylistId(channel.id)));
    return {
      loadAddonTv,
      channels,
      loaded: current && own.loaded,
      // An add-on counts until a load finds it has games only; those stay in Sports.
      info: {
        sources: sources.filter((source) => withChannels.has(source.id) || !(current && own.loaded) && !knownWithoutChannels(source)).map(({ id, name }) => ({ id, name })),
        signature,
        loading: current && own.loading,
        errors: current ? own.errors : []
      } satisfies AddonTvInfo
    };
  }, [state, scope, signature, sources, loadAddonTv]);
}

export function useIptvState(store: StoreCore) {
  const addonTv = useAddonTv(store);
  const { loadAddonTv } = addonTv;
  const { activeProfileId, activeProfileIdRef, auth, guideRetryAfter, iptvGuideInFlightRef, iptvSnapshot, section, setBusy, setIptvSnapshot, setSection, setToast, settings, settingsRef, view } = store;
  // Settings > Live TV > Start in last channel: the first Home of this page load opens Live TV.
  const startupLastChannelId = normalizeTvSession(settings.iptvTvSession).lastChannelId;
  useEffect(() => {
    if (view !== "app") return;
    if (shouldStartInLastChannel(settings.iptvStartLastChannel, startupLastChannelId, section)) setSection("tv");
  }, [view, section, settings.iptvStartLastChannel, startupLastChannelId, setSection]);
  // `quiet` is the Home background load for the Favorite TV row: no status text, no
  // error toast — Live TV reports playlist problems when the user opens it.
  const iptvRefresher = useRef<ReturnType<typeof createIptvRefresher<AppSettings, IptvSnapshot>> | null>(null);
  // `fresh` (a Refresh / Retry button): portals are asked again instead of answering from their recent list.
  const refreshIptv = useCallback(({ quiet = false, fresh = false }: { quiet?: boolean; fresh?: boolean } = {}) => {
    iptvRefresher.current ??= createIptvRefresher<AppSettings, IptvSnapshot>({
      read: () => {
        const current = settingsRef.current;
        return {
          scope: `${authClient.session?.userId ?? "local"}:${activeProfileIdRef.current ?? "local"}`,
          signature: iptvPlaylistSignature(current.iptvPlaylists) + stalkerSourceSignature(current),
          settings: current
        };
      },
      load: (currentSettings, { fresh: freshPortals }) => loadIptvSnapshot(
        currentSettings.iptvPlaylists,
        currentSettings.favoriteChannelIds,
        currentSettings.favoriteGroupIds,
        currentSettings.hiddenGroupIds,
        currentSettings.groupOrder,
        { userAgent: currentSettings.customUserAgent, stalkerPortals: liveTvStalkerPortals(currentSettings), freshPortals }
      ),
      // Stamp which playlists this snapshot came from so Live TV can reuse it
      // on re-entry instead of rebuilding ~139k channels every visit.
      apply: (loadedIptv, { signature, scope }) => setIptvSnapshot({ ...loadedIptv, signature, scopeKey: scope }),
      report: (error) => setToast(error instanceof Error ? error.message : "Failed to load Live TV"),
      setLoading: (loading) => setBusy(current => loading ? "Loading TV" : current === "Loading TV" ? "" : current)
    });
    // A Refresh button means every source of Live TV.
    if (fresh) void loadAddonTv({ fresh });
    return iptvRefresher.current({ quiet, fresh });
  }, [loadAddonTv]);

  useEffect(() => {
    const channels = iptvSnapshot.allChannels ?? iptvSnapshot.channels;
    if (!channels.length || iptvSnapshot.identitiesLoaded || iptvSnapshot.signature !== (iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings))) return;
    let cancelled = false;
    const profileId = activeProfileId;
    void loadIptvChannelIdentities(settings.iptvPlaylists, channels, { userAgent: settings.customUserAgent }).then(enriched => {
      if (cancelled || activeProfileIdRef.current !== profileId) return;
      const byId = new Map(enriched.map(channel => [channel.id, channel]));
      setIptvSnapshot(current => current.scopeKey !== iptvSnapshot.scopeKey || current.signature !== iptvSnapshot.signature
        || (current.allChannels ?? current.channels) !== channels ? current : ({ ...current, identitiesLoaded: true, allChannels: enriched,
        channels: current.channels.map(channel => byId.get(channel.id) ?? channel) }));
    });
    return () => { cancelled = true; };
  }, [iptvSnapshot.allChannels, iptvSnapshot.channels, iptvSnapshot.signature, iptvSnapshot.identitiesLoaded, settings.iptvPlaylists, settings.iptvStalkerUrl, settings.iptvStalkerMac, settings.iptvStalkerPortals, settings.customUserAgent, activeProfileId]);

  // Home "Favorite TV" row (see favoriteTv.ts): from the loaded playlist when Live TV
  // has one, otherwise from the copy the last loaded playlist left behind.
  const iptvScopeKey = `${auth?.userId ?? "local"}:${activeProfileId ?? "local"}`;
  const iptvSourceSignature = iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings);
  const currentIptvChannels = isCurrentIptvSnapshot(iptvSnapshot, iptvScopeKey, iptvSourceSignature) ? iptvSnapshot.allChannels ?? iptvSnapshot.channels : null;
  // Favorites can sit in playlists and in add-ons: the row waits for the sides it needs, so
  // a half-loaded Live TV never drops the other half's favorites from the saved copy.
  const hasPlaylists = settings.iptvPlaylists.some((playlist) => playlist.enabled && playlist.m3uUrl.trim()) || hasStalkerPortals(settings);
  const favoritesInAddons = Boolean(addonTv.info.sources.length) && (settings.favoriteChannelIds ?? []).some(isAddonChannelId);
  const favoritesInPlaylists = (settings.favoriteChannelIds ?? []).some((id) => !isAddonChannelId(id));
  const addonSourceIds = addonTv.info.sources.map((source) => source.id).join(",");
  const favoriteCopySignature = favoritesInAddons ? `${iptvSourceSignature}\n${addonSourceIds}` : iptvSourceSignature;
  const favoriteSourceChannels = useMemo(() => favoritesInAddons ? [...(currentIptvChannels ?? []), ...addonTv.channels] : currentIptvChannels ?? [],
    [favoritesInAddons, currentIptvChannels, addonTv.channels]);
  const favoriteSourcesReady = Boolean(favoriteSourceChannels.length) && (!favoritesInAddons || addonTv.loaded)
    && (!(hasPlaylists && favoritesInPlaylists) || Boolean(currentIptvChannels?.length));
  const favoriteTvChannels = useMemo(() => {
    const favorites = settings.favoriteChannelIds ?? [];
    if (!settings.iptvFavoritesOnHome || !favorites.length) return [];
    const source = favoriteSourcesReady ? favoriteSourceChannels : cachedFavoriteChannels(iptvScopeKey, favoriteCopySignature)?.channels ?? favoriteSourceChannels;
    return applyChannelNames(resolveFavoriteChannels(favorites, accessibleChannels(source, [...(settings.hiddenGroupIds ?? []), ...(settings.lockedIptvGroupIds ?? [])])), settings.iptvChannelNames);
  }, [favoriteSourceChannels, favoriteSourcesReady, iptvScopeKey, favoriteCopySignature, settings.favoriteChannelIds, settings.iptvFavoritesOnHome, settings.hiddenGroupIds, settings.lockedIptvGroupIds, settings.iptvChannelNames]);
  useEffect(() => {
    // An empty (cold or failed) playlist says nothing about the favorites: keep the copy.
    if (!favoriteSourcesReady) return;
    const favorites = settings.favoriteChannelIds ?? [];
    saveFavoriteChannels(iptvScopeKey, favoriteCopySignature, favorites, resolveFavoriteChannels(favorites, favoriteSourceChannels));
  }, [favoriteSourceChannels, favoriteSourcesReady, iptvScopeKey, favoriteCopySignature, settings.favoriteChannelIds]);
  // Without a usable copy, load the playlist once in the background so the row can appear.
  const favoriteTvLoadKey = useRef("");
  useEffect(() => {
    const favorites = settings.favoriteChannelIds ?? [];
    if (view !== "app" || section !== "home" || !settings.iptvFavoritesOnHome || !favorites.length || favoriteSourcesReady) return;
    const loadPlaylists = hasPlaylists && !currentIptvChannels?.length && (favoritesInPlaylists || !favoritesInAddons);
    if (!loadPlaylists && !favoritesInAddons) return;
    const key = `${iptvScopeKey}:${favoriteCopySignature}`;
    if (favoriteTvLoadKey.current === key || !favoriteCopyIsStale(cachedFavoriteChannels(iptvScopeKey, favoriteCopySignature), favorites)) return;
    // Home's own rows go first.
    const timer = setTimeout(() => {
      favoriteTvLoadKey.current = key;
      if (loadPlaylists) void refreshIptv({ quiet: true });
      if (favoritesInAddons) void loadAddonTv();
    }, 2500);
    return () => clearTimeout(timer);
  }, [view, section, currentIptvChannels, favoriteSourcesReady, favoritesInAddons, favoritesInPlaylists, hasPlaylists, iptvScopeKey, favoriteCopySignature, refreshIptv, loadAddonTv, settings.favoriteChannelIds, settings.iptvFavoritesOnHome]);

  // What the app sees: the playlists' snapshot with the add-ons' channels behind it.
  const addonChannels = addonTv.channels;
  const visibleAddonChannels = useMemo(() => accessibleChannels(addonChannels, settings.hiddenGroupIds ?? []), [addonChannels, settings.hiddenGroupIds]);
  const playlistSnapshot = isCurrentIptvSnapshot(iptvSnapshot, iptvScopeKey, iptvSourceSignature) ? iptvSnapshot : emptyIptv;
  // The public guide of add-on channels. Apart from the playlists' snapshot, which someone with add-ons alone never gets.
  const [publicGuide, setPublicGuide] = useState<IptvSnapshot["nowNext"]>({});
  const publicGuideRef = useRef(publicGuide);
  publicGuideRef.current = publicGuide;
  const liveSnapshot = useMemo(() => {
    const snapshot = withAddonChannels(playlistSnapshot, addonChannels, visibleAddonChannels);
    return addonChannels.length && Object.keys(publicGuide).length ? { ...snapshot, nowNext: { ...publicGuide, ...snapshot.nowNext } } : snapshot;
  }, [playlistSnapshot, addonChannels, visibleAddonChannels, publicGuide]);

  const loadIptvGuide = useCallback(async (channels: IptvChannel[]) => {
    if (!channels.length) return;
    const currentSettings = settingsRef.current;
    const profileId = activeProfileIdRef.current;
    const account = authClient.session?.userId;
    const signature = iptvPlaylistSignature(currentSettings.iptvPlaylists) + stalkerSourceSignature(currentSettings);
    const scopedKey = (id: string) => `${account}:${profileId}:${signature}:${id}`;
    // A guide entry whose "now" programme already ended is stale — refetch it so
    // the rows keep showing what is actually on air.
    const isFresh = (channelId: string) => {
      const entry = iptvSnapshot.nowNext[channelId] ?? publicGuideRef.current[channelId];
      if (!entry) return false;
      if (entry.now) return entry.now.endUtcMillis > Date.now();
      return true;
    };
    const missing = channels.filter((channel) => !isFresh(channel.id) && !iptvGuideInFlightRef.current.has(scopedKey(channel.id)) && (guideRetryAfter.current.get(scopedKey(channel.id)) ?? 0) < Date.now());
    if (!missing.length) return;
    missing.forEach((channel) => { iptvGuideInFlightRef.current.add(scopedKey(channel.id)); guideRetryAfter.current.set(scopedKey(channel.id), Date.now() + 60_000); });
    if (guideRetryAfter.current.size > 2000) for (const [key, expiry] of guideRetryAfter.current) if (expiry < Date.now()) guideRetryAfter.current.delete(key);
    try {
      const guide = await loadIptvGuideForChannels(currentSettings.iptvPlaylists, missing);
      // A guide the user added themselves goes first; the public one fills what is left.
      const publicLoad = loadPublicGuide(missing.filter((channel) => channel.addonTv && !guide[channel.id]), (found) => setPublicGuide((current) => ({ ...current, ...found })));
      const unchanged = activeProfileIdRef.current === profileId && authClient.session?.userId === account
        && iptvPlaylistSignature(settingsRef.current.iptvPlaylists) + stalkerSourceSignature(settingsRef.current) === signature;
      if (unchanged && Object.keys(guide).length) setIptvSnapshot((current) => ({
        ...current,
        nowNext: {
          ...current.nowNext,
          ...guide
        }
      }));
      await publicLoad;
    } catch {
      // Guide is helpful but should never block channel browsing/playback.
    } finally {
      missing.forEach((channel) => iptvGuideInFlightRef.current.delete(scopedKey(channel.id)));
    }
  }, [iptvSnapshot.nowNext]);
  return { iptvRefresher, refreshIptv, liveSnapshot, addonTv: addonTv.info, loadAddonTv, iptvScopeKey, iptvSourceSignature, currentIptvChannels, favoriteTvChannels, favoriteTvLoadKey, loadIptvGuide };
}

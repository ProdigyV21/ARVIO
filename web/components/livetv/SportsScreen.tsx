"use client";
import "./livetv.css";
import { useCallback, useEffect, useMemo } from "react";
import { SportsGuidePane } from "@/components/livetv/SportsGuidePane";
import { isAddonChannelId } from "@/lib/addonLiveChannels";
import { accessibleChannels, iptvPlaylistSignature, IPTV_SNAPSHOT_TTL_MS } from "@/lib/iptv";
import { applyChannelNames } from "@/lib/iptvChannelEdits";
import { applyGuideFixes, type GuideFixes } from "@/lib/iptvGuideFixes";
import { requestSourceSettings } from "@/lib/sourceSetup";
import { liveTvStalkerPortals, stalkerPortalsOf, stalkerSourceSignature } from "@/lib/stalkerPortals";
import { useAppPick } from "@/lib/store";
import { playerIsOpen } from "@/lib/tvNav";
import type { IptvChannel } from "@/lib/types";

/** Sports as its own page. It uses the channels and guide of Live TV, loaded here when Live TV was not opened yet. */
export function SportsScreen() {
  const { iptvSnapshot, settings, addons, addonTv, activeProfile, busy, playChannel, refreshIptv, loadAddonTv, setSection } = useAppPick("iptvSnapshot", "settings", "addons", "addonTv", "activeProfile", "busy", "playChannel", "refreshIptv", "loadAddonTv", "setSection");
  const listed = iptvSnapshot.allChannels ?? iptvSnapshot.channels;
  const channels = useMemo(() => accessibleChannels(applyChannelNames(listed, settings.iptvChannelNames), [...settings.hiddenGroupIds, ...(settings.lockedIptvGroupIds ?? [])]),
    [listed, settings.iptvChannelNames, settings.hiddenGroupIds, settings.lockedIptvGroupIds]);
  const guide = useMemo(() => {
    const fixes: GuideFixes = { sources: settings.iptvGuideSources ?? {}, offsets: settings.iptvGuideOffsets ?? {} };
    return applyGuideFixes(fixes, iptvSnapshot.nowNext);
  }, [settings.iptvGuideSources, settings.iptvGuideOffsets, iptvSnapshot.nowNext]);
  const sourceNames = useMemo(() => Object.fromEntries([
    ...settings.iptvPlaylists.map(playlist => [playlist.id, playlist.name] as const),
    ...stalkerPortalsOf(settings).map(portal => [portal.id, portal.name || portal.id] as const),
    ...addonTv.sources.filter(source => isAddonChannelId(source.id)).map(source => [source.id, source.name] as const)
  ]), [settings, addonTv.sources]);

  // Same rule as Live TV: load the channel list unless a recent one of these playlists is in memory.
  const signature = iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings);
  const hasPlaylists = settings.iptvPlaylists.length > 0 || liveTvStalkerPortals(settings).length > 0;
  useEffect(() => {
    if (!hasPlaylists) return;
    const loaded = listed.length > (iptvSnapshot.addonChannelCount ?? 0) && iptvSnapshot.signature === signature;
    if (loaded && Date.now() - (iptvSnapshot.loadedAt ?? 0) < IPTV_SNAPSHOT_TTL_MS) return;
    void refreshIptv();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [signature, hasPlaylists, refreshIptv]);
  useEffect(() => { void loadAddonTv(); }, [addonTv.signature, activeProfile?.id, loadAddonTv]);

  const play = useCallback((channel: IptvChannel) => {
    void playChannel(channel);
    // The fullscreen player listens on window: a card that keeps focus would swallow Back and OK.
    for (const delay of [60, 320]) window.setTimeout(() => {
      const active = document.activeElement as HTMLElement | null;
      if (playerIsOpen() && active && !active.closest(".player-overlay")) active.blur();
    }, delay);
  }, [playChannel]);
  const addSource = useCallback((kind: "iptv" | "addons") => {
    if (kind === "addons") { setSection("addons"); return; }
    requestSourceSettings("tv");
    setSection("settings");
  }, [setSection]);

  return <div className="screen livetv-shell sports-screen">
    <SportsGuidePane key={activeProfile?.id ?? "local"} profileId={activeProfile?.id} clockFormat={settings.clockFormat} channels={channels} guide={guide} addons={addons}
      providerNames={sourceNames} sourcesLoading={addonTv.loading || /syncing|loading tv/i.test(busy ?? "")} onPlay={play} onAddSource={addSource} />
  </div>;
}

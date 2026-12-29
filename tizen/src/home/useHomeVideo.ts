// Video on Home: a favorite channel plays, with sound, while its card is selected, and a service's
// own clip plays once when its folder is. Only the selected card opens a stream, and only once the
// person has moved and rests on it, so a list that allows one stream is never asked for two.
import { useEffect, useRef, useState } from "react";
import { prefetchAddonChannel, resolveAddonChannel } from "@/lib/addonLiveStreams";
import { fetchXtreamAccountUsage, playlistProxyHeaders, xtreamInfoFromUrl } from "@/lib/iptv";
import { ACCOUNT_CHECK_TIMEOUT_MS, accountVerdict, iptvAccountOf, noteIptvAccountInUse, shouldCheckIptvAccount } from "@/lib/iptvConnections";
import { xtreamTwinUrl } from "@/lib/liveTvPlayback";
import { musicPlayer } from "@/lib/music/player";
import { resolveStalkerChannel } from "@/lib/stalker";
import { channelPlaylistId } from "@/lib/stalkerPortals";
import { useAppPick } from "@/lib/store";
import type { IptvChannel, StreamSource } from "@/lib/types";
import { createEngine, type Box, type Engine } from "~/player/engine";
import { useStable } from "~/ui/kit";

const REST_MS = 600;
const PREFETCH_MS = 400;
/** A panel that did not answer is asked again after this long. */
const SILENT_MS = 60_000;
const silent = new Map<string, number>();

export type HomeVideo = { id: string; channel: IptvChannel } | { id: string; clip: string };
/** What plays, and where on the screen; null as long as there is no picture. */
export interface HomePicture { id: string; box: Box }

/** Whether a preview may open this channel now. An Xtream account is always asked for a free stream first. */
async function admitted(channel: IptvChannel, xtreamOrigin: string | null): Promise<boolean> {
  const stream: StreamSource = { source: channel.name, addonName: "Live TV", quality: "Live", size: "", url: channel.streamUrl };
  const account = iptvAccountOf(stream, { liveTv: true, xtreamOrigin });
  if (!account) return true;
  // The panel still counts the stream this device had a moment ago.
  if (shouldCheckIptvAccount(account)) {
    const key = `${account.baseUrl}|${account.username}`;
    if (Date.now() - (silent.get(key) ?? 0) < SILENT_MS) return false;
    const headers = channel.requestHeaders && Object.keys(channel.requestHeaders).length ? channel.requestHeaders : playlistProxyHeaders();
    const wait = new Promise<"silent">((resolve) => window.setTimeout(() => resolve("silent"), ACCOUNT_CHECK_TIMEOUT_MS));
    const usage = await Promise.race([fetchXtreamAccountUsage(account, headers).catch(() => "silent" as const), wait]);
    if (usage === "silent") { silent.set(key, Date.now()); return false; }
    silent.delete(key);
    if (accountVerdict(usage) === "full") return false;
  }
  noteIptvAccountInUse(account);
  return true;
}

export function useHomeVideo(wanted: HomeVideo | null, boxOf: () => Box | null): HomePicture | null {
  const { settings, addons } = useAppPick("settings", "addons");
  const [picture, setPicture] = useState<HomePicture | null>(null);
  const [awake, setAwake] = useState(!document.hidden);
  const played = useRef("");
  const place = useStable(boxOf);
  const latest = useRef({ settings, addons, wanted });
  latest.current = { settings, addons, wanted };
  useEffect(() => {
    const seen = () => setAwake(!document.hidden);
    document.addEventListener("visibilitychange", seen);
    return () => document.removeEventListener("visibilitychange", seen);
  }, []);
  const id = awake ? wanted?.id ?? "" : "";
  useEffect(() => {
    const { wanted: target } = latest.current;
    if (!id || !target) { played.current = ""; return undefined; }
    if (played.current !== id) played.current = "";
    if ("clip" in target && played.current === id) return undefined;
    let closed = false, engine: Engine | null = null, frame = 0;
    const stop = () => {
      closed = true;
      window.clearTimeout(frame);
      engine?.destroy(); engine = null;
      document.documentElement.classList.remove("is-playing");
      setPicture(null);
    };
    const start = async () => {
      let url: string, headers: Record<string, string> | undefined, agent: string | undefined, origin: string | null = null;
      if ("clip" in target) url = target.clip;
      else {
        const { settings: { iptvPlaylists }, addons: installed } = latest.current;
        const playlist = iptvPlaylists.find((entry) => entry.id === channelPlaylistId(target.channel.id));
        origin = playlist ? xtreamInfoFromUrl(playlist.m3uUrl)?.baseUrl ?? null : null;
        let { channel } = target;
        try {
          if (!await admitted(channel, origin) || closed) return;
          channel = channel.addonTv ? await resolveAddonChannel(channel, installed) : channel.stalker ? await resolveStalkerChannel(channel) : channel;
        } catch { return; }
        url = channel.streamUrl;
        headers = channel.requestHeaders;
        agent = latest.current.settings.customUserAgent || undefined;
      }
      const box = place();
      if (closed || !box || musicPlayer.get().playing) return;
      const options = { live: !("clip" in target), headers, userAgent: agent };
      let started = false;
      const player = engine = createEngine();
      player.setBox(box);
      player.setFit("crop");
      player.addEventListener("playing", () => {
        if (closed) return;
        started = true;
        document.documentElement.classList.add("is-playing");
        // The rows may still glide the last pixels to their place.
        const follow = (turns: number) => {
          if (closed) return;
          const now = place() ?? box;
          player.setBox(now);
          setPicture((before) => before && before.id === id && before.box.x === now.x && before.box.y === now.y ? before : { id, box: now });
          if (turns) frame = window.setTimeout(() => follow(turns - 1), 120);
        };
        window.clearTimeout(frame);
        follow(5);
      });
      // Some panels refuse one of the two formats of a channel.
      let twin = "clip" in target || !origin ? null : xtreamTwinUrl(url, origin);
      player.addEventListener("error", () => {
        if (closed || !twin || started) return stop();
        url = twin; twin = null;
        window.setTimeout(() => { if (!closed) player.open(url, options); }, 0);
      });
      player.addEventListener("ended", () => { if ("clip" in target) played.current = id; stop(); });
      player.open(url, options);
    };
    const early = "channel" in target && target.channel.addonTv ? window.setTimeout(() => prefetchAddonChannel(target.channel, latest.current.addons), PREFETCH_MS) : 0;
    const timer = window.setTimeout(() => void start(), "clip" in target ? 0 : REST_MS);
    return () => { window.clearTimeout(early); window.clearTimeout(timer); stop(); };
  }, [id, place]);
  return picture;
}

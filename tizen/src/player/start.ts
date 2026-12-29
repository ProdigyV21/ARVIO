// From a chosen source to something the player can open. Torrents only play through the
// person's own TorrServer (Settings > Network), and only after they switched them on.
import type { AppSettings, StreamSource } from "@/lib/types";

const VIDEO = /\.(mkv|mp4|m4v|avi|mov|ts|m2ts|webm|wmv|mpg|mpeg)$/i;
export const isTorrent = (stream: StreamSource) => !stream.url && Boolean(stream.infoHash) || /^magnet:/i.test(stream.url ?? "");

export function magnetOf(stream: StreamSource): string {
  if (/^magnet:/i.test(stream.url ?? "")) return stream.url!;
  const trackers = (stream.sources ?? []).filter((source) => source.startsWith("tracker:")).map((source) => `&tr=${encodeURIComponent(source.slice(8))}`).join("");
  return `magnet:?xt=urn:btih:${stream.infoHash}&dn=${encodeURIComponent(stream.behaviorHints?.filename ?? stream.source)}${trackers}`;
}

export class TorrentError extends Error {}

export async function throughTorrServer(stream: StreamSource, settings: AppSettings, enabled: boolean, signal?: AbortSignal): Promise<StreamSource> {
  const base = settings.torrServerBaseUrl?.trim().replace(/\/+$/, "");
  if (!enabled || !base) throw new TorrentError("This is a torrent. Switch on P2P torrents and enter your TorrServer in Settings > Network, or choose another source.");
  const link = encodeURIComponent(magnetOf(stream));
  const timeout = AbortSignal.timeout(60_000);
  let list = "";
  for (const path of [`/stream?m3u&link=${link}`, `/torrent/play?m3u=true&link=${link}`]) {
    const response = await fetch(`${base}${path}`, { signal: signal ?? timeout }).catch(() => null);
    if (response?.ok) { list = await response.text(); if (/https?:\/\//.test(list)) break; }
    if (signal?.aborted) throw new DOMException("Cancelled", "AbortError");
  }
  const lines = list.split(/\r?\n/).map((line) => line.trim());
  const files = lines.map((line, index) => ({ url: line, name: (lines[index - 1] ?? "").replace(/^#EXTINF[^,]*,/, "") })).filter((file) => /^https?:\/\//.test(file.url));
  if (!files.length) throw new TorrentError("TorrServer could not open this torrent.");
  const videos = files.filter((file) => VIDEO.test(file.name) || VIDEO.test(decodeURIComponent(file.url).split("?")[0]));
  const wanted = stream.behaviorHints?.filename?.split("/").pop();
  const pick = (wanted && files.find((file) => file.name === wanted || decodeURIComponent(file.url).includes(wanted)))
    // TorrServer counts files from 1, add-ons from 0.
    || (stream.fileIdx != null && files.find((file) => new RegExp(`[?&]index=${stream.fileIdx! + 1}(?:&|$)`).test(file.url)))
    || videos[0] || files[0];
  return { ...stream, url: pick.url.replace(/^https?:\/\/[^/]+/, base.match(/^https?:\/\/[^/]+/)?.[0] ?? base), transport: "file" };
}

/** Torrents ARVIO may start by itself, after every direct source: the ones someone's TorrServer can play. */
export function torrentCandidates(streams: StreamSource[], settings: AppSettings, enabled: boolean, tried: Set<string>): StreamSource[] {
  return enabled && settings.torrServerBaseUrl?.trim() ? streams.filter((stream) => isTorrent(stream) && !tried.has(magnetOf(stream))) : [];
}

// A channel's logo: the playlist's own, else (when Settings says so) one from the public directory. One answer per
// channel, so a row that comes back into view has its logo at once.
import { channelLogoCandidates, channelLogoFailed, failChannelLogo, providerLogoUrl } from "@/lib/channelLogos";
import type { IptvChannel } from "@/lib/types";
import { prefsNow } from "~/data/prefs";

const found = new Map<string, string | null>();
const waiting = new Map<string, Promise<string | null>>();
const keyOf = (channel: IptvChannel) => `${prefsNow().spareLogos}|${channel.logo ?? ""}|${channel.tvgId ?? ""}|${channel.listName ?? channel.name}`;

const loads = (url: string) => new Promise<boolean>((resolve) => {
  const image = new Image();
  const timer = window.setTimeout(() => { image.src = ""; resolve(false); }, 12_000);
  image.onload = () => { window.clearTimeout(timer); resolve(image.naturalWidth > 1); };
  image.onerror = () => { window.clearTimeout(timer); resolve(false); };
  image.src = url;
});

/** undefined: not looked up yet. null: there is none. */
export const logoOf = (channel: IptvChannel) => found.get(keyOf(channel));

export function findLogo(channel: IptvChannel): Promise<string | null> {
  const key = keyOf(channel);
  const known = found.get(key);
  if (known !== undefined) return Promise.resolve(known);
  let search = waiting.get(key);
  if (!search) {
    search = (async () => {
      const own = providerLogoUrl(channel.logo);
      if (own && !channelLogoFailed(own)) { if (await loads(own)) return own; failChannelLogo(own); }
      if (prefsNow().spareLogos) for (const url of (await channelLogoCandidates(channel.tvgId, channel.listName ?? channel.name)).slice(0, 4)) {
        if (channelLogoFailed(url)) continue;
        if (await loads(url)) return url;
        failChannelLogo(url);
      }
      return null;
    })().catch(() => null).then((url) => {
      if (found.size > 5000) found.clear();
      found.set(key, url);
      waiting.delete(key);
      return url;
    });
    waiting.set(key, search);
  }
  return search;
}

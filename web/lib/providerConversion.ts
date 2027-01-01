// Which side converts a film this browser cannot play as it is: the browser itself, or the
// viewer's own debrid service.
//
// On a computer the browser goes first: measured on TorBox it starts sooner (2-8 s against
// 5-14 s), and it keeps HDR and the original picture, where TorBox makes H.264 without HDR.
// That ends with very heavy films. TorBox hands one reader 25-45 Mbit/s in the first half
// minute, also on a fast line: films of 29 and 64 Mbit/s stuttered and took 6-25 s to jump
// in, those of 20 Mbit/s played on. Converted, the same films were half a minute ahead and
// jumped in 0.5-5 s.
// On an iPhone or iPad the service always goes first. WebKit opens no MKV, its memory for a page
// is small and its own HLS player is the one thing that always works, so TorBox goes first
// and the browser is what is left when TorBox does not deliver.
import { parseDebridStream } from "./debrid";
import { exceedsConnection, fileMbps, rankingRuntimeMinutes } from "./connectionBudget";
import { streamSizeBytes } from "./sourceRank";
import { canTryRemux, playbackPlan } from "./streamCompatibility";
import type { StreamSource } from "./types";

/** How long the debrid service gets to answer before the browser converts the film itself. */
export const PROVIDER_FIRST_MS = 12_000;
/** And then to deliver its first picture: a conversion that hangs says nothing. */
export const PROVIDER_PICTURE_MS = 18_000;

/** iPhone and iPad, whatever the browser is called; an iPad calls itself a Mac. */
export function isAppleTouch(nav: { userAgent?: string; maxTouchPoints?: number } | undefined = typeof navigator === "undefined" ? undefined : navigator) {
  const agent = nav?.userAgent ?? "";
  return /iPhone|iPad|iPod/.test(agent) || (/Macintosh/.test(agent) && (nav?.maxTouchPoints ?? 0) > 1);
}

// An account without this feature is asked once per visit, not for every film.
const refused = new Set<string>();
export function rememberProviderRefusal(stream: StreamSource, reason: string) {
  const info = parseDebridStream(stream.originalUrl ?? stream.url);
  if (info && /pro plan|PLAN_RESTRICTED/i.test(reason)) refused.add(info.apiKey);
}

/** From this average bit rate a computer leaves the conversion to the service too. */
export const HEAVY_MBPS = 25;
export function tooHeavyForBrowser(stream: StreamSource, minutes = rankingRuntimeMinutes() ?? 110) {
  const bytes = streamSizeBytes(stream);
  return (fileMbps(bytes, minutes * 60) ?? 0) >= HEAVY_MBPS || exceedsConnection(bytes, minutes);
}

export function providerConvertsFirst(stream: StreamSource, appleTouch = isAppleTouch()) {
  if (!(appleTouch || tooHeavyForBrowser(stream)) || stream.transcoded || stream.homeServer || stream.providerFailed) return false;
  const info = parseDebridStream(stream.originalUrl ?? stream.url);
  return info?.provider === "torbox" && !refused.has(info.apiKey) && playbackPlan(stream).method === "remux";
}

/** The same film for the browser to convert, after the provider's conversion failed; null when the browser already tried. */
export function browserConversionAfter(stream: StreamSource): StreamSource | null {
  const original = stream.transcoded ? stream.convertedFrom : undefined;
  if (!original || original.remux || original.conversionBlocked || !canTryRemux(original)) return null;
  return { ...original, providerFailed: true };
}

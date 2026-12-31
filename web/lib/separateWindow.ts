// play.arvio.tv (resolver-worker/src/playPage.ts): one player on a page without https,
// so the browser's own player may load a http:// channel or film there, straight from
// its host. The address travels behind the "#", which browsers do not send anywhere.
import { config } from "./config";

const PAGE = "http://play.arvio.tv/";

/** A link that plays these addresses (in order) in a window of its own; null when that would not help. */
export function separateWindowUrl(urls: string[], title: string, failed: string, nativeHls: boolean) {
  if (config.selfHosted) return null;
  const playable = urls.filter((url) => {
    try {
      const { protocol, pathname } = new URL(url);
      return protocol === "http:" && (/\.(mp4|m4v|webm)$/i.test(pathname) || (nativeHls && !/\.(ts|mkv|avi|mpd)$/i.test(pathname)));
    } catch { return false; }
  });
  return playable.length ? `${PAGE}#${encodeURIComponent(JSON.stringify({ title, urls: playable, failed }))}` : null;
}

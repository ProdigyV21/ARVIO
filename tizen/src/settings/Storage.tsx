// What ARVIO keeps on the TV and clearing it per part (Android's StorageOverview.kt).
import { useEffect, useState } from "react";
import { clearSaved } from "~/news/feeds";
import { F, Overlay } from "~/ui/focus";
import { useT } from "~/ui/kit";

type Part = "guide" | "channels" | "other" | "data";
const PARTS: Array<[Part, string, string]> = [
  ["guide", "TV guide", "Programme info for Live TV and catch-up. Downloaded again when you open Live TV."],
  ["channels", "Channel lists", "Saved IPTV channels and catalogues. Loaded again when you open Live TV."],
  ["other", "Other cache", "Images, music and downloaded updates."],
  ["data", "Settings and other data", "Profiles, add-ons and settings. Not cleared here."]
];
export const bytesText = (value: number) => {
  const units = ["B", "kB", "MB", "GB"];
  let at = 0, size = value;
  while (size >= 900 && at < 3) { size /= 1000; at++; }
  return `${at && size < 10 ? size.toFixed(size < 1 ? 2 : 1) : Math.round(size)} ${units[at]}`;
};
/** Answers of other services that are asked again when needed. Everything else in here is a choice someone made. */
const CACHE = /^(arvio\.web\.(mdblist\.ratings|traktlist|trakt\.progressCache|imdbRatings|cardExtras|seasonEpisodes|calendarSnapshots|calendarTitles|youtubeItems|addonNativeItems)|arvio\.tv\.(facts|homeRows|scenes)\.|arvio-tmdb-missing|arvio_kids_ratings|arvio:sports-fixtures)/;
const LISTS = "arvio.web.iptv.text.v1", LISTS_META = "arvio.web.iptv.textMeta.v1";
/** The downloaded lists and guides; a guide is an XML file. */
async function storedLists(): Promise<Array<{ request: Request; size: number; part: Part }>> {
  try {
    if (!await caches.has(LISTS)) return [];
    const store = await caches.open(LISTS), found: Array<{ request: Request; size: number; part: Part }> = [];
    for (const request of await store.keys()) {
      const blob = await (await store.match(request))?.blob();
      if (blob) found.push({ request, size: blob.size, part: /^\s*(<\?xml|<!doctype tv|<tv)/i.test(await new Response(blob.slice(0, 200)).text()) ? "guide" : "channels" });
    }
    return found;
  } catch { return []; }
}
export interface Usage { parts: Record<Part, number>; total: number; free: number; quota: number }
export async function measureStorage(): Promise<Usage> {
  const parts: Record<Part, number> = { guide: 0, channels: 0, other: 0, data: 0 };
  let kept = 0, lists = 0;
  for (let index = 0; index < localStorage.length; index++) {
    const key = localStorage.key(index)!, size = (key.length + (localStorage.getItem(key)?.length ?? 0)) * 2;
    parts[CACHE.test(key) ? "other" : "data"] += size;
    kept += size;
  }
  for (const { size, part } of await storedLists()) { parts[part] += size; lists += size; }
  const estimate = await navigator.storage?.estimate?.().catch(() => null);
  const disk = estimate?.usage ?? 0, quota = estimate?.quota ?? 0;
  parts.other += Math.max(0, disk - lists);
  return { parts, total: kept + Math.max(disk, lists), free: Math.max(0, quota - disk), quota };
}
async function clearPart(part: Part) {
  if (part === "other") {
    for (const key of Object.keys(localStorage)) if (CACHE.test(key)) localStorage.removeItem(key);
    await clearSaved();
    return;
  }
  const store = await caches.open(LISTS), meta = JSON.parse(localStorage.getItem(LISTS_META) ?? "{}") as Record<string, number>;
  for (const { request, part: own } of await storedLists()) if (own === part) { await store.delete(request); delete meta[request.url]; }
  localStorage.setItem(LISTS_META, JSON.stringify(meta));
}

export function StorageDialog({ onClose }: { onClose: () => void }) {
  const t = useT();
  const [usage, setUsage] = useState<Usage | null>(null), [clearing, setClearing] = useState<Part | null>(null), [cleared, setCleared] = useState<string | null>(null);
  useEffect(() => { let live = true; void measureStorage().then((found) => { if (live) setUsage(found); }); return () => { live = false; }; }, []);
  const clear = async (part: Part, name: string) => {
    if (clearing) return;
    setClearing(part);
    await clearPart(part).catch(() => undefined);
    setUsage(await measureStorage());
    setClearing(null);
    setCleared(name);
  };
  return <Overlay onClose={onClose} className="scrim"><div className="storage">
    <h2>{t("Storage")}</h2>
    <p>{usage ? t("ARVIO uses %1$s · %2$s free on this device", bytesText(usage.total), bytesText(usage.free)) : t("Measuring…")}</p>
    {cleared && <p className="is-good">{t("%1$s cleared", cleared)}</p>}
    {PARTS.map(([part, name, about]) => <div key={part} className="storage-part">
      <span className="grow"><b>{t(name)}</b><small>{t(about)}</small></span>
      <em>{usage ? bytesText(usage.parts[part]) : "…"}</em>
      {part !== "data" && <F className="grey-button" off={!usage || clearing !== null || !usage.parts[part]} onOk={() => void clear(part, t(name))}>{t(clearing === part ? "Clearing…" : "Clear")}</F>}
    </div>)}
    <F className="grey-button" auto onOk={onClose}>{t("Close")}</F>
  </div></Overlay>;
}

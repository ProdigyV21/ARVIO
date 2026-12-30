// The page's side of the public guide (publicGuide.ts): asks the worker for the countries the
// channels on screen need.
import { config } from "./config";
import { proxiedUrl } from "./http";
import { channelListName } from "./iptvChannelEdits";
import { homeGuideFile, planGuideFiles, publicGuideKey } from "./publicGuide";
import type { PublicGuideAnswer, PublicGuideRequest } from "./publicGuide.worker";
import type { IptvChannel, IptvNowNext } from "./types";
import { nowNextFrom } from "./xmltvText";

const RETRY_MS = 10 * 60_000;

/** Through ARVIO's relay (cached at Cloudflare); a self-hosted ARVIO uses its own server. */
export function publicGuideUrl(file: string): string | null {
  if (config.resolverUrl) return `${config.resolverUrl.replace(/\/+$/, "")}/tv-guide/${file}`;
  return config.selfHosted ? proxiedUrl(`https://epgshare01.online/epgshare01/epg_ripper_${file}.xml.gz`) : null;
}

const asked = new Set<string>();
const failedAt = new Map<string, number>();
const waiting = new Map<number, (programs: PublicGuideAnswer["programs"]) => void>();
let worker: Worker | null | undefined;
let nextId = 1;

function guideWorker(): Worker | null {
  if (worker !== undefined) return worker;
  if (typeof Worker === "undefined" || typeof DecompressionStream === "undefined") return (worker = null);
  const fail = () => { for (const done of waiting.values()) done(null); waiting.clear(); };
  try {
    worker = new Worker(new URL("./publicGuide.worker.ts", import.meta.url), { type: "module" });
    worker.onmessage = (event: MessageEvent<PublicGuideAnswer>) => { waiting.get(event.data.id)?.(event.data.programs); waiting.delete(event.data.id); };
    worker.onerror = () => { fail(); worker?.terminate(); worker = null; };
  } catch { worker = null; }
  return worker;
}

const ask = (request: Omit<PublicGuideRequest, "id">) => new Promise<PublicGuideAnswer["programs"]>((resolve) => {
  const target = guideWorker();
  if (!target) { resolve(null); return; }
  const id = nextId++;
  waiting.set(id, resolve);
  target.postMessage({ id, ...request } satisfies PublicGuideRequest);
});

/** What is on for these add-on channels, as far as the public guide knows them. `onGuide` gets each country as it comes in. */
export async function loadPublicGuide(channels: IptvChannel[], onGuide: (guide: Record<string, IptvNowNext>) => void): Promise<void> {
  if (!channels.length || !guideWorker()) return;
  const home = homeGuideFile(Intl.DateTimeFormat().resolvedOptions().timeZone, navigator.languages ?? []);
  const saveData = Boolean((navigator as { connection?: { saveData?: boolean } }).connection?.saveData);
  const language = document.documentElement.lang.split("-")[0].toLowerCase();
  await Promise.all([...planGuideFiles(channels, home, asked, saveData)].map(async ([file, wanted]) => {
    const url = publicGuideUrl(file);
    if (!url || Date.now() - (failedAt.get(file) ?? 0) < RETRY_MS) return;
    asked.add(file);
    const keys = new Map(wanted.map((channel) => [channel.id, publicGuideKey(channelListName(channel))]));
    const programs = await ask({ file, url, language, keys: [...new Set(keys.values())].filter(Boolean) });
    if (!programs) { failedAt.set(file, Date.now()); asked.delete(file); return; }
    const now = Date.now();
    const guide: Record<string, IptvNowNext> = {};
    for (const [id, key] of keys) if (programs[key]?.length) guide[id] = nowNextFrom(programs[key], now);
    if (Object.keys(guide).length) onGuide(guide);
  }));
}

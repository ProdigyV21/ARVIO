// What Search asks: TMDB, add-ons that keep their own titles, YouTube and the viewer's own AI key.
import { registerNativeItem } from "@/lib/addonNative";
import { jsonRequest, proxiedUrl } from "@/lib/http";
import { completeWithOwnKey, type OwnAiKey } from "@/lib/subtitleAi";
import { getPersonDetails, mapTmdbItem, tmdb } from "@/lib/tmdb";
import type { InstalledAddon, MediaItem } from "@/lib/types";
import { youTubeCatalogItems, youTubeItemId } from "@/lib/youtubeCollection";
import type { KidsAgeLevel } from "@/lib/kids";
import { distinct, ranked, titleAndYear, plainTitle, type Ask, type Found, type Smart } from "./model";

type Raw = Parameters<typeof mapTmdbItem>[0] & { original_title?: string; original_name?: string; vote_count?: number; popularity?: number; known_for?: Raw[] };
interface List { results: Raw[]; total_pages?: number }
const found = (raw: Raw, type: "movie" | "tv"): Found => ({ ...mapTmdbItem(raw, type), originalTitle: raw.original_title ?? raw.original_name });

export async function discover(ask: Ask, language: string, page = 1): Promise<{ items: MediaItem[]; pages: number }> {
  const answer = await tmdb<List>(`discover/${ask.type}`, { ...ask.params, language, page });
  return { items: answer.results.map((raw) => mapTmdbItem(raw, ask.type)), pages: Math.min(500, answer.total_pages ?? 1) };
}

export interface PersonRow { id: number; name: string; items: MediaItem[] }
export async function searchTitles(query: string, language: string): Promise<{ items: Found[]; people: PersonRow[] }> {
  const ask = async (text: string) => (await tmdb<List>("search/multi", { query: text, language, page: 1 })).results;
  let raws = await ask(query);
  // "the matrix 1999": TMDB finds nothing with the year in the phrase, unless the year is part of a title.
  const split = titleAndYear(query);
  const whole = plainTitle(query);
  if (split && !raws.some((raw) => plainTitle(raw.title ?? raw.name ?? "") === whole)) raws = raws.concat(await ask(split.title).catch(() => []));
  const titles = raws.filter((raw) => raw.media_type === "movie" || raw.media_type === "tv").map((raw) => found(raw, raw.media_type === "tv" ? "tv" : "movie"));
  const people = raws.filter((raw) => (raw.media_type as string) === "person" && raw.name).sort((a, b) => (b.popularity ?? 0) - (a.popularity ?? 0)).slice(0, 3).map((raw) => ({
    id: raw.id, name: raw.name!,
    items: distinct((raw.known_for ?? []).filter((title) => title.poster_path && (title.media_type === "movie" || title.media_type === "tv")).sort((a, b) => (b.vote_count ?? 0) - (a.vote_count ?? 0)).map((title) => mapTmdbItem(title, title.media_type === "tv" ? "tv" : "movie")))
  }));
  return { items: ranked(query, titles), people };
}
export const creditsOf = async (id: number, language: string) => distinct((await getPersonDetails(id, language))?.knownFor.map((item) => ({ ...item, subtitle: undefined })) ?? []);

/** Titles that only an add-on knows (a broadcaster's shows): asked of add-ons with their own details. */
const TMDB_FAMILIES = ["tt", "tmdb", "imdb", "kitsu", "mal", "anilist", "anidb", "tvdb"];
export async function searchAddons(query: string, addons: InstalledAddon[]): Promise<MediaItem[]> {
  const asks = addons.filter((addon) => addon.enabled !== false && addon.manifestUrl && (addon.resources ?? []).some((resource) => {
    if ((typeof resource === "string" ? resource : resource.name)?.toLowerCase() !== "meta") return false;
    const prefixes = (typeof resource === "string" ? undefined : resource.idPrefixes) ?? addon.idPrefixes ?? [];
    return prefixes.some((prefix) => prefix.trim() && !TMDB_FAMILIES.some((family) => prefix.trim().toLowerCase().startsWith(family)));
  })).flatMap((addon) => (addon.catalogs ?? []).filter((catalog) => catalog.extra?.some((extra) => extra.name?.toLowerCase() === "search")).map((catalog) => async () => {
    const [address, extra] = addon.manifestUrl.split("?");
    const base = address.replace(/\/manifest\.json$/, "").replace(/\/+$/, "");
    const url = `${base}/catalog/${encodeURIComponent(catalog.type)}/${encodeURIComponent(catalog.id)}/search=${encodeURIComponent(query)}.json${extra ? `?${extra}` : ""}`;
    const stop = new AbortController();
    const timer = window.setTimeout(() => stop.abort(), 6000);
    try {
      const page = await jsonRequest<{ metas?: Array<{ id?: string; type?: string; name?: string; title?: string; poster?: string }> }>(proxiedUrl(url), { signal: stop.signal });
      return (page.metas ?? []).filter((meta) => meta.id && !/^(tt\d+|tmdb:|imdb:)/i.test(meta.id.trim())).map((meta) => {
        const type = (meta.type || catalog.type).trim();
        return registerNativeItem(addon, meta, /^(series|tv|show)$/i.test(type) ? "tv" : "movie", type);
      }).filter((item): item is MediaItem => Boolean(item));
    } catch { return []; } finally { window.clearTimeout(timer); }
  }));
  const pages: MediaItem[][] = [];
  let next = 0;
  await Promise.all(Array.from({ length: Math.min(4, asks.length) }, async () => { while (next < asks.length) { const at = next++; pages[at] = await asks[at](); } }));
  return distinct(pages.filter(Boolean).flat());
}

export async function answerSmart(smart: Smart, language: string): Promise<MediaItem[]> {
  if (smart.like) {
    const first = (await searchTitles(smart.like, language)).items[0];
    if (!first) return [];
    return (await tmdb<List>(`${first.mediaType}/${first.id}/similar`, { language })).results.map((raw) => mapTmdbItem(raw, first.mediaType === "tv" ? "tv" : "movie"));
  }
  const lists = await Promise.all(smart.asks.map((ask) => discover(ask, language).then((answer) => answer.items)));
  const items: MediaItem[] = [];
  for (let index = 0; index < Math.max(...lists.map((list) => list.length)); index++) for (const list of lists) if (list[index]) items.push(list[index]);
  return smart.limit ? items.slice(0, smart.limit) : items;
}

// ---- Search with the viewer's own AI key
const MOST = 20;
const TASK = `You are the search box of a movie and TV streaming app. The user describes what they want to
watch, in any language: a genre, a theme, a studio, a decade, an actor, a mood, or a title.
Answer with ONLY one JSON object, no other text:
{"summary": "...", "results": [{"title": "...", "year": 1961, "type": "movie"}]}
Rules:
1. "summary": what you searched for, at most 8 words, in the same language as the request.
2. "results": up to ${MOST} real, released movies or TV series that best match, best match first.
3. "title": the original English release title (or the original title when there is no English one).
4. "year": the first release year. "type": "movie" or "tv".
5. Never invent titles. If unsure a title exists, leave it out.
6. If the request names a specific title, put it first.`;
interface Named { title: string; year: number | null; type: "movie" | "tv" | null }
export function readNamed(raw: string): { summary: string; titles: Named[] } {
  const none = { summary: "", titles: [] };
  const from = raw.indexOf("{"), to = raw.lastIndexOf("}");
  if (from < 0 || to <= from) return none;
  let json: { summary?: unknown; results?: unknown; titles?: unknown };
  try { json = JSON.parse(raw.slice(from, to + 1)); } catch { return none; }
  const list = Array.isArray(json.results) ? json.results : Array.isArray(json.titles) ? json.titles : null;
  if (!list) return none;
  const seen = new Set<string>();
  const titles = (list as Array<Record<string, unknown> | null>).map((entry): Named | null => {
    const title = String(entry?.title ?? "").trim();
    if (!title) return null;
    const year = parseInt(String(entry!.year ?? "").trim().slice(0, 4), 10), type = String(entry!.type ?? "").trim().toLowerCase();
    return { title, year: year >= 1880 && year <= 2100 ? year : null, type: /^(movie|film)$/.test(type) ? "movie" : /^(tv|series|show|tv series|tv show)$/.test(type) ? "tv" : null };
  }).filter((entry): entry is Named => { if (!entry) return false; const key = `${entry.title.toLowerCase()}|${entry.year}|${entry.type}`; return seen.has(key) ? false : Boolean(seen.add(key)); }).slice(0, MOST);
  return { summary: String(json.summary ?? "").trim(), titles };
}
/** The model only names titles; each is looked up, so one it made up finds no card. Null when it didn't answer. */
export async function askOwnAi(key: OwnAiKey, query: string, language: string): Promise<{ reading: string; items: MediaItem[] } | null> {
  const answer = await completeWithOwnKey(key, TASK, query.trim());
  if (answer === null) return null;
  const { summary, titles } = readNamed(answer);
  const items: Array<MediaItem | null> = [];
  let next = 0;
  await Promise.all(Array.from({ length: Math.min(4, titles.length) }, async () => {
    while (next < titles.length) {
      const at = next++, named = titles[at];
      const list = await searchTitles(named.title, language).then((answer) => answer.items).catch(() => []);
      const typed = named.type ? list.filter((item) => item.mediaType === named.type) : list;
      items[at] = (named.year === null ? typed[0] : typed.find((item) => Math.abs(Number(item.year) - named.year!) <= 1)) ?? null;
    }
  }));
  return { reading: summary, items: distinct(items.filter((item): item is MediaItem => Boolean(item))) };
}

// ---- YouTube, only once the viewer presses its card
type Node = Record<string, unknown>;
const answers = new Map<string, { at: number; items: MediaItem[] }>();
const lines = (node: unknown): string => {
  const text = node as { simpleText?: string; runs?: Array<{ text?: string }> } | undefined;
  return (text?.simpleText ?? text?.runs?.map((run) => run.text ?? "").join("") ?? "").trim();
};
function videosIn(node: unknown, out: Node[]) {
  if (Array.isArray(node)) node.forEach((entry) => videosIn(entry, out));
  else if (node && typeof node === "object") for (const [key, value] of Object.entries(node)) {
    if ((key === "videoRenderer" || key === "compactVideoRenderer") && value && typeof value === "object") out.push(value as Node);
    else videosIn(value, out);
  }
}
export function readYouTube(answer: unknown): MediaItem[] {
  const nodes: Node[] = [];
  videosIn(answer, nodes);
  const videos = nodes.map((node) => {
    const id = String(node.videoId ?? ""), title = lines(node.title), length = lines(node.lengthText);
    // Without a length it is live or still to come; the player plays finished videos.
    if (!/^[A-Za-z0-9_-]{11}$/.test(id) || !title || !length) return null;
    const pictures = ((node.thumbnail as { thumbnails?: Array<{ url?: string; width?: number; height?: number }> })?.thumbnails ?? []).slice().sort((a, b) => (b.width ?? 0) * (b.height ?? 0) - (a.width ?? 0) * (a.height ?? 0));
    const picture = pictures[0]?.url?.replace(/^\/\//, "https://");
    return { id, title, subtitle: [lines(node.ownerText) || lines(node.longBylineText) || lines(node.shortBylineText), length].filter(Boolean).join(" · "), picture: picture?.startsWith("https://") ? picture : `https://i.ytimg.com/vi/${id}/mqdefault.jpg` };
  }).filter((video): video is NonNullable<typeof video> => Boolean(video)).filter((video, index, all) => all.findIndex((other) => other.id === video.id) === index).slice(0, 30);
  // Going through the row's own reader also remembers the videos, so that they open and play.
  const cards = youTubeCatalogItems({ id: "search", title: "", sourceRef: `youtube:${JSON.stringify(videos.map(({ id, title }) => ({ id, title })))}` } as never);
  return videos.map((video) => ({ ...cards.find((card) => card.id === youTubeItemId(video.id))!, subtitle: video.subtitle, image: video.picture, backdrop: video.picture }));
}
export async function searchYouTube(query: string, language: string, kids: KidsAgeLevel | null): Promise<MediaItem[]> {
  const text = query.trim(), key = `${kids ?? "all"}|${text.toLowerCase()}`;
  const known = answers.get(key);
  if (known && Date.now() - known.at < 1_800_000) return known.items;
  const [hl, gl] = language.split("-");
  const client: Node = { clientName: kids ? "WEB_KIDS" : "WEB", clientVersion: kids ? "2.20261112.00.00" : "2.20261112.10.00", hl: hl || "en", gl: gl?.length === 2 ? gl.toUpperCase() : "US" };
  if (kids) client.kidsAppInfo = { contentSettings: { corpusPreference: `KIDS_CORPUS_PREFERENCE_${kids === "LITTLE_KIDS" ? "YOUNGER" : "TWEEN"}`, kidsNoSearchMode: "YT_KIDS_NO_SEARCH_MODE_OFF" } };
  const stop = new AbortController();
  const timer = window.setTimeout(() => stop.abort(), 15_000);
  try {
    const answer = await jsonRequest<unknown>(proxiedUrl(`https://www.${kids ? "youtubekids" : "youtube"}.com/youtubei/v1/search?prettyPrint=false`), {
      method: "POST", signal: stop.signal, headers: { "Content-Type": "application/json" }, body: JSON.stringify({ context: { client }, query: text, ...(kids ? {} : { params: "EgIQAQ==" }) })
    });
    const items = readYouTube(answer);
    if (answers.size > 32) answers.delete(answers.keys().next().value!);
    answers.set(key, { at: Date.now(), items });
    return items;
  } finally { window.clearTimeout(timer); }
}

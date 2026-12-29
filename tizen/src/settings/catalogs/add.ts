// Adding rows to Home by link: lists of Trakt, MDBList, Simkl and TMDB, packs of them, collections
// and YouTube videos (Android's CatalogRepository.kt, CatalogUrlParser.kt, CatalogDiscoveryRepository.kt).
import { parseCustomCollections } from "@/lib/customCollections";
import { jsonRequest, proxiedUrl, textRequest } from "@/lib/http";
import { loadSimklCustomList, parseSimklListUrl, searchSimklCustomLists } from "@/lib/simklLists";
import { simklClient } from "@/lib/simkl";
import { tmdb } from "@/lib/tmdb";
import type { CatalogConfig } from "@/lib/types";
import { decodeYouTubeVideos, YOUTUBE_SOURCE_REF_PREFIX } from "@/lib/youtubeCollection";

/** Its message is one of the app's texts, with what goes into it. */
export class CatalogError extends Error { args: Array<string | number>; constructor(message: string, ...args: Array<string | number>) { super(message); this.args = args; } }
export const newId = () => `custom_${Date.now()}${Math.floor(Math.random() * 1000)}`;
export const normalUrl = (raw: string) => { const text = raw.trim(); return text && `${/^https?:\/\//i.test(text) ? "" : "https://"}${text}`.replace(/\/$/, ""); };
const title = (slug: string) => decodeURIComponent(slug).split(/[-_\s]+/).filter(Boolean).map((word) => word.charAt(0).toUpperCase() + word.slice(1)).join(" ");
const hostIs = (host: string, name: string) => host === name || host.endsWith(`.${name}`);
const TMDB_KINDS = ["list", "collection", "company", "network", "person", "keyword", "genre"];

export const isManifestLink = (raw: string) => /^stremio:\/\//i.test(raw.trim()) || /\/manifest\.json(?:[?#]|$)/i.test(normalUrl(raw));
export function videoIdOf(raw: string): string | null {
  try {
    const url = new URL(normalUrl(raw)), host = url.hostname.toLowerCase().replace(/^www\./, "").replace(/^m\./, ""), parts = url.pathname.split("/").filter(Boolean);
    const id = host === "youtu.be" ? parts[0] : host === "youtube.com" || host === "music.youtube.com" ? parts[0] === "watch" ? url.searchParams.get("v") : ["shorts", "embed", "live"].includes(parts[0]) ? parts[1] : null : null;
    return id && /^[A-Za-z0-9_-]{11}$/.test(id) ? id : null;
  } catch { return null; }
}

const sameList = (catalog: CatalogConfig, url: string, ref?: string) => catalog.sourceUrl?.toLowerCase() === url.toLowerCase() || (ref?.startsWith("simkl_list:") && catalog.sourceRef === ref);
/** What a link stands for, with the name of the list where that can be read. */
export async function catalogOf(raw: string, current: CatalogConfig[], id = newId()): Promise<CatalogConfig> {
  let url = normalUrl(raw), host = "", parts: string[] = [];
  if (!url) throw new CatalogError("URL is required");
  try { const parsed = new URL(url); host = parsed.hostname.toLowerCase(); parts = parsed.pathname.split("/").filter(Boolean); } catch { throw new CatalogError("Invalid URL format"); }
  const made = (name: string, sourceType: CatalogConfig["sourceType"], sourceRef: string, mediaType: CatalogConfig["mediaType"] = "all"): CatalogConfig => ({ id, name, title: name, sourceType, sourceUrl: url, sourceRef, mediaType, enabled: true, isPreinstalled: false });
  const fresh = (ref?: string) => { if (current.some((catalog) => sameList(catalog, url, ref))) throw new CatalogError("Catalog already added"); };
  if (hostIs(host, "trakt.tv")) {
    const own = parts[0] === "users" && parts[2] === "lists" && parts[3];
    if (!own && !(parts[0] === "lists" && parts[1])) throw new CatalogError("Use a Trakt list URL: trakt.tv/users/{user}/lists/{list}");
    url = own ? `https://trakt.tv/users/${parts[1]}/lists/${parts[3]}` : `https://trakt.tv/lists/${parts[1]}`;
    fresh();
    const list = await jsonRequest<{ name?: string }>(`${window.location.origin}/api/trakt/${own ? `users/${parts[1]}/lists/${parts[3]}` : `lists/${parts[1]}`}`).catch(() => null);
    return made(list?.name?.trim() || title(own ? parts[3] : parts[1]), "trakt", own ? `trakt_user:${parts[1]}:${parts[3]}` : `trakt_list:${parts[1]}`);
  }
  if (host === "simkl.com" || host === "www.simkl.com") {
    const parsed = parseSimklListUrl(url);
    if (!parsed) throw new CatalogError("Use a SIMKL custom-list URL, e.g. simkl.com/5/list/14462.");
    url = parsed.url;
    const ref = `simkl_list:${parsed.id}`;
    fresh(ref);
    const list = await loadSimklCustomList(url);
    return made(list.name, "simkl", ref, list.media_type === "movies" ? "movie" : list.media_type === "shows" ? "tv" : "all");
  }
  if (hostIs(host, "mdblist.com")) {
    fresh();
    const page = await textRequest(proxiedUrl(url)).catch(() => "");
    const found = /<meta\s+property=["']og:title["']\s+content=["']([^"']+)["']/i.exec(page)?.[1] ?? /<title>([^<]+)<\/title>/i.exec(page)?.[1]?.replace(/ - MDBList/i, "");
    const text = document.createElement("textarea");
    text.innerHTML = found ?? "";
    return made(text.value.trim() || (parts.length && parts[parts.length - 1] !== "lists" ? title(parts[parts.length - 1]) : "MDBList Catalog"), "mdblist", `mdblist:${url}`);
  }
  if (hostIs(host, "themoviedb.org")) {
    if (/^[a-z]{2}(-[A-Za-z]{2})?$/.test(parts[0] ?? "")) parts.shift();
    const kind = parts[0]?.toLowerCase(), number = Number.parseInt(parts[1] ?? "", 10), slug = parts[1]?.replace(/^\d+-?/, ""), scope = parts.slice(2).map((part) => part.toLowerCase()).find((part) => part === "movie" || part === "tv");
    if (!TMDB_KINDS.includes(kind) || !(number > 0)) throw new CatalogError("Use a TMDB list, collection, company, network, person, keyword or genre page URL");
    fresh();
    const page = kind === "genre" ? null : await tmdb<{ name?: string }>(`${kind}/${number}`).catch(() => null);
    return made(page?.name?.trim() || (slug ? title(slug) : "TMDB catalog"), "tmdb", `tmdb:${kind}:${number}:${scope ?? ""}`, (scope as "movie" | "tv" | undefined) ?? "all");
  }
  throw new CatalogError("Only Trakt, MDBList, SIMKL, TMDB and YouTube video URLs are supported");
}

/** The profile's one row of YouTube videos, with this video in front. */
export async function withVideo(raw: string, current: CatalogConfig[]): Promise<{ catalogs: CatalogConfig[]; name: string }> {
  const id = videoIdOf(raw);
  if (!id) throw new CatalogError("Invalid URL");
  const about = await jsonRequest<{ title?: string }>(proxiedUrl(`https://www.youtube.com/oembed?format=json&url=${encodeURIComponent(`https://www.youtube.com/watch?v=${id}`)}`)).catch(() => null);
  const name = about?.title?.trim() || id, row = current.find((catalog) => catalog.sourceType === "youtube"), videos = decodeYouTubeVideos(row?.sourceRef);
  if (videos.some((video) => video.id === id)) throw new CatalogError("Catalog already added");
  if (videos.length >= 500) throw new CatalogError("This collection has reached the limit of %1$d videos. Remove a video before adding another.", 500);
  const sourceRef = YOUTUBE_SOURCE_REF_PREFIX + JSON.stringify([{ id, title: name }, ...videos]);
  return { name, catalogs: row ? current.map((catalog) => catalog === row ? { ...row, sourceRef } : catalog) : [{ id: `youtube_${Date.now()}`, name: "YouTube", title: "YouTube", sourceType: "youtube", sourceRef, mediaType: "movie", enabled: true, isPreinstalled: false }, ...current] };
}

// ── Packs and collections ──
export interface Pack { id: string; name: string; author?: string; version?: string; description?: string; catalogs: Array<{ name: string; url: string }> }
/** A file with collections, or a pack of lists. */
export async function readPack(input: string): Promise<{ collections: CatalogConfig[] } | { pack: Pack; url: string }> {
  const text = input.trim(), pasted = /^[[{]/.test(text), url = pasted ? "" : normalUrl(text);
  const json = pasted ? text : await textRequest(proxiedUrl(url)).catch(() => { throw new CatalogError("Failed to fetch catalog pack from URL"); });
  let root: unknown;
  try { root = JSON.parse(json); } catch { throw new CatalogError(pasted ? "This is not a valid collections file (collections export JSON expected)" : "Failed to parse catalog pack manifest"); }
  const document = root as { collections?: unknown; folders?: unknown } & Partial<Pack>;
  if (pasted || Array.isArray(root) || Array.isArray(document.collections) || Array.isArray(document.folders)) {
    try { return { collections: await parseCustomCollections(json, url || undefined) }; } catch { throw new CatalogError("This is not a valid collections file (collections export JSON expected)"); }
  }
  if (!document?.id || !document.name) throw new CatalogError("Invalid catalog pack manifest: missing ID or Name");
  if (!Array.isArray(document.catalogs) || !document.catalogs.length) throw new CatalogError("Invalid catalog pack manifest: catalogs list is empty or missing");
  const seen = new Set<string>();
  document.catalogs.forEach((item) => {
    if (!item?.name || !item.url) throw new CatalogError("Invalid catalog pack manifest: catalog items must have a name and url");
    const key = normalUrl(item.url).toLowerCase();
    if (seen.has(key)) throw new CatalogError("Invalid catalog pack manifest: duplicate catalog URL '%1$s'", key);
    seen.add(key);
  });
  return { pack: document as Pack, url };
}
async function shortHash(text: string) {
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text)));
  return Array.from(digest.slice(0, 8), (byte) => byte.toString(16).padStart(2, "0")).join("");
}
export async function packRows(pack: Pack, url: string, current: CatalogConfig[]): Promise<CatalogConfig[]> {
  const packId = `pack_${await shortHash(`${url.toLowerCase()}|${pack.id}`)}`;
  const rows = await Promise.all(pack.catalogs.map(async (item) => {
    try {
      const row = await catalogOf(item.url, current);
      return { ...row, id: `custom_${await shortHash(`${packId}|${row.sourceUrl}`)}`, name: item.name.trim() || row.name, title: item.name.trim() || row.name, packId, packName: pack.name };
    } catch { return null; }
  }));
  const good = rows.filter((row): row is NonNullable<typeof row> => row !== null);
  if (!good.length) throw new CatalogError("No new or valid catalogs found in this pack to import");
  return good;
}
export const isPack = (catalog: CatalogConfig) => Boolean(catalog.packId) && !["system", "addon", "trakt", "simkl", "mdblist", "tmdb", "home_server", "youtube"].includes(catalog.packId!);

// ── Looking for lists ──
export interface Found { id: string; title: string; about: string | null; source: "Trakt" | "MDBList" | "SIMKL"; url: string; by: string | null; updated: string | null; items: number | null; likes: number | null; posters: string[] }
const picture = (url: string) => !url.trim() ? "" : /^https?:\/\//i.test(url.trim()) ? url.trim() : url.trim().startsWith("//") ? `https:${url.trim()}` : `https://${url.trim()}`;
const unique = (urls: string[]) => Array.from(new Set(urls.map(picture).filter(Boolean))).slice(0, 5);
async function searchTrakt(query: string): Promise<Found[]> {
  interface Raw { list?: { name?: string; description?: string; privacy?: string; updated_at?: string; item_count?: number; likes?: number; ids?: { slug?: string }; user?: { username?: string; name?: string; ids?: { slug?: string } }; images?: { posters?: string[] } } }
  const found = await jsonRequest<Raw[]>(`${window.location.origin}/api/trakt/search/list?query=${encodeURIComponent(query)}&page=1&limit=40&extended=full`);
  return found.flatMap(({ list }) => {
    const user = list?.user?.ids?.slug || list?.user?.username, slug = list?.ids?.slug, name = list?.name?.trim();
    return !list || !user || !slug || !name || list.privacy?.toLowerCase() !== "public" ? [] : [{ id: `trakt:${user}:${slug}`, title: name, about: list.description?.trim() || null, source: "Trakt" as const, url: `https://trakt.tv/users/${user}/lists/${slug}`, by: list.user?.name?.trim() || user, updated: list.updated_at ?? null, items: list.item_count ?? null, likes: list.likes ?? null, posters: unique(list.images?.posters ?? []) }];
  });
}
async function searchMdblist(query: string): Promise<Found[]> {
  const html = await textRequest(proxiedUrl(`https://mdblist.com/toplists/?public_list_name=${encodeURIComponent(query)}&preferences=bot_test_message`));
  const page = new DOMParser().parseFromString(html, "text/html");
  const number = (text?: string | null) => { const digits = text?.replace(/\D/g, ""); return digits ? Number(digits) : null; };
  return Array.from(page.querySelectorAll("article.related-list-card")).flatMap((card) => {
    const say = (name: string) => card.querySelector(`.related-list-meta__${name}`)?.textContent?.trim() || null, link = card.querySelector(".related-list-meta__title a"), name = link?.textContent?.trim(), href = link?.getAttribute("href");
    if (!name || !href) return [];
    const url = new URL(href, "https://mdblist.com/").toString(), [user, slug] = url.split("mdblist.com/lists/")[1]?.split("/").filter(Boolean) ?? [];
    return !user || !slug ? [] : [{ id: `mdblist:${user}:${slug}`, title: name, about: say("type") && `${say("type")} list from MDBList`, source: "MDBList" as const, url, by: say("user") || user, updated: say("updated")?.replace(/^Updated\s*/, "") || null, items: number(say("items")?.split(" items")[0]), likes: number(say("likes")), posters: unique(Array.from(card.querySelectorAll(".related-list-posters img"), (image) => image.getAttribute("src") ?? "")) }];
  });
}
const searchSimkl = async (query: string): Promise<Found[]> => !simklClient.isV2Connected ? [] : (await searchSimklCustomLists(query)).map((list) => ({
  id: `simkl:${list.id}`, title: list.name, about: list.description?.trim() || null, source: "SIMKL" as const, url: list.user?.id ? `https://simkl.com/${list.user.id}/list/${list.id}` : `https://simkl.com/lists/${list.id}`, by: list.user?.name ?? null, updated: list.updated_at ?? null, items: list.counts?.items ?? null, likes: list.counts?.likes ?? null,
  posters: (list.top_items ?? []).flatMap((item) => item.poster ? [`https://simkl.in/posters/${item.poster}_m.webp`] : []).slice(0, 5)
}));
export async function searchLists(query: string): Promise<Found[]> {
  const tries = await Promise.all([searchTrakt, searchMdblist, searchSimkl].map((search) => search(query).then((list) => ({ list, failed: false }), () => ({ list: [] as Found[], failed: true }))));
  const words = Array.from(new Set(query.toLowerCase().split(/[^a-z0-9]+/).filter((word) => word.length >= 3)));
  const score = (found: Found) => words.reduce((sum, word) => sum + (found.title.toLowerCase().includes(word) ? 5 : (found.about ?? "").toLowerCase().includes(word) ? 1 : 0), 0);
  const seen = new Set<string>();
  const all = tries.flatMap(({ list }) => list).filter((found) => { const key = found.url.toLowerCase(); if (seen.has(key)) return false; seen.add(key); return true; });
  if (!all.length && tries[0].failed && tries[1].failed) throw new CatalogError("Failed to search catalogs");
  return all.sort((a, b) => Number(score(b) > 0) - Number(score(a) > 0) || (b.likes ?? 0) - (a.likes ?? 0) || score(b) - score(a) || (b.items ?? 0) - (a.items ?? 0)).slice(0, 24);
}

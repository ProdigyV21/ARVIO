// What the hero and the open card show of a title, from one TMDB request: overview, runtime or
// seasons, age rating, network, logo, a second picture. Kept for a week.
import { useEffect, useState } from "react";
import { config } from "@/lib/config";
import { pickLogoPath } from "@/lib/cardExtras";
import { getImdbRating, peekImdbRating } from "@/lib/imdbRatings";
import { regionOf } from "@/lib/kids";
import { formatRuntime } from "@/lib/mediaFormat";
import { loadStored, saveStored } from "@/lib/storage";
import { useAppSelector } from "@/lib/store";
import { genreNamesFromIds, tmdb } from "@/lib/tmdb";
import type { MediaItem } from "@/lib/types";

export interface Facts {
  logo: string | null;
  overview: string;
  year: string;
  endYear: string;
  ongoing: boolean;
  /** "2h 28m"; of a series the minutes of one episode, "50m". */
  runtime: string;
  seasons: number;
  age: string;
  studio: string;
  networkLogo: string | null;
  genres: string[];
  imdbId: string | null;
  poster: string | null;
  backdrop: string | null;
  releaseDate: string;
  budget: number;
  /** Other backdrops without text, best first. */
  scenes: string[];
  at: number;
}

interface Raw {
  overview?: string; runtime?: number; episode_run_time?: number[]; release_date?: string; first_air_date?: string; last_air_date?: string; status?: string; budget?: number;
  last_episode_to_air?: { runtime?: number | null; episode_type?: string } | null;
  poster_path?: string | null; backdrop_path?: string | null; genres?: Array<{ name: string }>;
  production_companies?: Array<{ name?: string }>; networks?: Array<{ name?: string; logo_path?: string | null }>;
  seasons?: Array<{ season_number: number; episode_count?: number }>; number_of_seasons?: number;
  external_ids?: { imdb_id?: string | null };
  images?: { logos?: Array<{ file_path?: string; iso_639_1?: string | null; vote_average?: number }>; backdrops?: Array<{ file_path: string; iso_639_1?: string | null; vote_average?: number; vote_count?: number }> };
  release_dates?: { results?: Array<{ iso_3166_1: string; release_dates?: Array<{ certification?: string }> }> };
  content_ratings?: { results?: Array<{ iso_3166_1: string; rating?: string }> };
}

const KEY = "arvio.tv.facts.v2";
const WEEK = 7 * 86_400_000;
const memory = new Map<string, Facts>();
const running = new Map<string, Promise<Facts | null>>();
let restored = false;
let saveTimer = 0;
const keyOf = (item: Pick<MediaItem, "mediaType" | "id">, language: string) => `${language}:${item.mediaType}:${item.id}`;

function restore() {
  if (restored) return;
  restored = true;
  for (const [key, value] of Object.entries(loadStored<Record<string, Facts>>(KEY, {}))) if (value?.at > Date.now() - WEEK) memory.set(key, value);
}
function keep() {
  window.clearTimeout(saveTimer);
  saveTimer = window.setTimeout(() => {
    saveStored(KEY, Object.fromEntries(Array.from(memory.entries()).sort((a, b) => b[1].at - a[1].at).slice(0, 500)));
  }, 4000);
}

function ageRating(raw: Raw, language: string): string {
  const regions = [regionOf(language), "US"];
  for (const region of regions) {
    const found = raw.release_dates?.results?.find((entry) => entry.iso_3166_1 === region)?.release_dates?.map((entry) => entry.certification?.trim()).find(Boolean)
      ?? raw.content_ratings?.results?.find((entry) => entry.iso_3166_1 === region)?.rating?.trim();
    if (found) return found;
  }
  return "";
}

const picture = (base: string, path?: string | null) => path ? `${base}${path}` : null;

export function peekFacts(item: Pick<MediaItem, "mediaType" | "id"> | null | undefined, language: string): Facts | null {
  restore();
  return item && item.id > 0 ? memory.get(keyOf(item, language)) ?? null : null;
}

export function loadFacts(item: Pick<MediaItem, "mediaType" | "id" | "isHomeServer">, language: string): Promise<Facts | null> {
  restore();
  if (!(item.id > 0)) return Promise.resolve(null);
  const key = keyOf(item, language);
  const known = memory.get(key);
  if (known) return Promise.resolve(known);
  const busy = running.get(key);
  if (busy) return busy;
  const movie = item.mediaType === "movie";
  const task = tmdb<Raw>(`${item.mediaType}/${item.id}`, {
    language, append_to_response: `images,external_ids,${movie ? "release_dates" : "content_ratings"}`, include_image_language: "en,null"
  }).then((raw) => {
    const series = !movie;
    const running = raw.status === "Returning Series";
    const names = (list?: Array<{ name?: string }>) => list?.map((entry) => entry.name).filter(Boolean).slice(0, 2).join(", ") ?? "";
    const seasons = raw.seasons?.filter((season) => season.season_number > 0 && (season.episode_count ?? 1) > 0).length || raw.number_of_seasons || 0;
    // TMDB often leaves the length of a series out; its latest episode stands in, but not a finale, which runs long.
    const latest = raw.last_episode_to_air?.episode_type === "finale" ? 0 : raw.last_episode_to_air?.runtime;
    const minutes = raw.episode_run_time?.find((length) => length > 0) || latest || 0;
    const facts: Facts = {
      logo: picture(config.logoBase, pickLogoPath(raw.images?.logos)),
      overview: raw.overview ?? "",
      year: (raw.release_date ?? raw.first_air_date ?? "").slice(0, 4),
      endYear: series && !running && raw.status !== "In Production" && raw.status !== "Planned" ? raw.last_air_date?.slice(0, 4) ?? "" : "",
      ongoing: series && running,
      runtime: series ? minutes ? `${minutes}m` : "" : formatRuntime(raw.runtime ?? 0),
      seasons: series ? seasons : 0,
      age: ageRating(raw, language),
      studio: (series && names(raw.networks)) || names(raw.production_companies),
      networkLogo: series ? picture(config.logoBase, raw.networks?.find((network) => network.logo_path)?.logo_path) : null,
      genres: raw.genres?.map((genre) => genre.name) ?? [],
      imdbId: raw.external_ids?.imdb_id ?? null,
      poster: picture(config.imageBase, raw.poster_path),
      backdrop: picture(config.backdropBase, raw.backdrop_path),
      releaseDate: raw.release_date ?? raw.first_air_date ?? "",
      budget: raw.budget ?? 0,
      scenes: (raw.images?.backdrops ?? []).filter((image) => !image.iso_639_1).sort((a, b) => (b.vote_count ?? 0) * (b.vote_average ?? 0) - (a.vote_count ?? 0) * (a.vote_average ?? 0)).slice(0, 6).map((image) => `${config.backdropBase}${image.file_path}`),
      at: Date.now()
    };
    memory.set(key, facts);
    keep();
    return facts;
  }).catch(() => null).finally(() => { running.delete(key); });
  running.set(key, task);
  return task;
}

/** A title's facts; loads them after `wait` ms, so that running along a row asks nothing. */
export function useFacts(item: MediaItem | null | undefined, wait = 0): Facts | null {
  const language = useAppSelector((state) => state.settings.language);
  const [, renew] = useState(0);
  const known = peekFacts(item, language);
  useEffect(() => {
    if (!item || known || !(item.id > 0)) return undefined;
    let active = true;
    const timer = window.setTimeout(() => { void loadFacts(item, language).then((facts) => { if (active && facts) renew((count) => count + 1); }); }, wait);
    return () => { active = false; window.clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [item?.mediaType, item?.id, language, wait, Boolean(known)]);
  return known;
}

export function useImdb(item: MediaItem | null | undefined, facts: Facts | null): string | null {
  const id = item?.imdbId ?? facts?.imdbId ?? null;
  const [, renew] = useState(0);
  const known = id ? peekImdbRating(id) : null;
  useEffect(() => {
    if (!item || !id || known !== undefined) return undefined;
    let active = true;
    void getImdbRating(item.mediaType, id).then(() => { if (active) renew((count) => count + 1); }).catch(() => undefined);
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id, known]);
  return known || null;
}

export function genresOf(item: MediaItem, facts: Facts | null): string[] {
  return item.genres?.length ? item.genres : facts?.genres.length ? facts.genres : genreNamesFromIds(item.genreIds);
}
export function isInCinema(item: MediaItem): boolean {
  if (item.mediaType !== "movie" || !item.releaseDate) return false;
  const days = (Date.now() - new Date(`${item.releaseDate.slice(0, 10)}T00:00:00`).getTime()) / 86_400_000;
  return days >= 0 && days < 60;
}

// ── Pictures read as pixels ──

const canvas = document.createElement("canvas");
function pixels(url: string, width: number, height: number): Promise<Uint8ClampedArray | null> {
  return new Promise((resolve) => {
    const image = new Image();
    image.crossOrigin = "anonymous";
    image.onerror = () => resolve(null);
    image.onload = () => {
      try {
        canvas.width = width; canvas.height = height;
        const context = canvas.getContext("2d")!;
        context.clearRect(0, 0, width, height);
        context.drawImage(image, 0, 0, width, height);
        resolve(context.getImageData(0, 0, width, height).data);
      } catch { resolve(null); }
    };
    image.src = url;
  });
}

const GRID_W = 32, GRID_H = 18;
async function grey(url: string): Promise<Float32Array | null> {
  const data = await pixels(url.replace(/\/t\/p\/(w\d+|original)\//, "/t/p/w300/"), GRID_W, GRID_H);
  if (!data) return null;
  const result = new Float32Array(GRID_W * GRID_H);
  for (let index = 0; index < result.length; index++) result[index] = 0.299 * data[index * 4] + 0.587 * data[index * 4 + 1] + 0.114 * data[index * 4 + 2];
  return result;
}
function contrast(values: Float32Array): number {
  let mean = 0, spread = 0;
  values.forEach((value) => { mean += value / values.length; });
  values.forEach((value) => { spread += (value - mean) ** 2; });
  return Math.sqrt(spread / values.length);
}
/** Best correlation over small shifts: another crop or colour of one artwork scores high. */
function similarity(first: Float32Array, second: Float32Array): number {
  let best = -1;
  for (let shiftY = -3; shiftY <= 3; shiftY++) for (let shiftX = -6; shiftX <= 6; shiftX++) {
    let n = 0, a = 0, b = 0, aa = 0, bb = 0, ab = 0;
    for (let y = Math.max(0, -shiftY); y < Math.min(GRID_H, GRID_H - shiftY); y++) for (let x = Math.max(0, -shiftX); x < Math.min(GRID_W, GRID_W - shiftX); x++) {
      const p = first[y * GRID_W + x], q = second[(y + shiftY) * GRID_W + x + shiftX];
      n++; a += p; b += q; aa += p * p; bb += q * q; ab += p * q;
    }
    const spread = Math.sqrt((n * aa - a * a) * (n * bb - b * b));
    if (spread > 1e-6) best = Math.max(best, (n * ab - a * b) / spread);
  }
  return best;
}

const SCENES = "arvio.tv.scenes.v1";
let scenes: Record<string, string> | null = null;
const sceneKey = (item: MediaItem) => `${item.mediaType}_${item.id}`;
const fileOf = (url?: string | null) => url?.split("/").pop() ?? "";
const known = () => (scenes ??= loadStored<Record<string, string>>(SCENES, {}));

/** Another picture of the title than its backdrop, which already fills the screen. */
export function useScene(item: MediaItem | null, on: boolean): string | null {
  const language = useAppSelector((state) => state.settings.language);
  const [, renew] = useState(0);
  const found = item && on ? known()[sceneKey(item)] : undefined;
  useEffect(() => {
    if (!item || !on || found !== undefined || !item.backdrop || !(item.id > 0)) return undefined;
    let active = true;
    const timer = window.setTimeout(async () => {
      const facts = await loadFacts(item, language);
      const others = facts?.scenes.filter((url) => fileOf(url) !== fileOf(item.backdrop)).slice(0, 5) ?? [];
      if (!facts || !active) return;
      const main = others.length ? await grey(item.backdrop!) : null;
      let picked = "";
      for (const url of main ? others : []) {
        const other = await grey(url);
        if (other && contrast(other) >= 14 && similarity(main!, other) < 0.55) { picked = url; break; }
      }
      const all = known();
      if (Object.keys(all).length > 1500) scenes = {};
      known()[sceneKey(item)] = picked;
      saveStored(SCENES, known());
      if (active) renew((count) => count + 1);
    }, 260);
    return () => { active = false; window.clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [item?.id, item?.mediaType, on, found, language]);
  return found || null;
}

// ── The colour of a title (Android TitleColors.kt) ──

const colours = new Map<string, string | null>();
async function colourOf(url: string | null | undefined, minimum: number): Promise<string | null> {
  if (!url) return null;
  const small = url.replace(/\/t\/p\/(w\d+|original)\//, "/t/p/w185/");
  if (colours.has(small)) return colours.get(small)!;
  const data = await pixels(small, 36, 36);
  if (!data) return null;
  // Colours in steps, like a palette of the picture.
  const bins = new Map<number, { count: number; hue: number; saturation: number; lightness: number }>();
  let total = 0;
  for (let index = 0; index < data.length; index += 4) {
    if (data[index + 3] < 128) continue;
    const r = data[index] / 255, g = data[index + 1] / 255, b = data[index + 2] / 255;
    const max = Math.max(r, g, b), min = Math.min(r, g, b), delta = max - min, lightness = (max + min) / 2;
    if (lightness <= 0.08) continue;
    total++;
    if (delta < 0.001) continue;
    const saturation = delta / (1 - Math.abs(2 * lightness - 1));
    if (saturation < 0.28 || lightness < 0.14 || lightness > 0.9) continue;
    const hue = 60 * (max === r ? ((g - b) / delta + 6) % 6 : max === g ? (b - r) / delta + 2 : (r - g) / delta + 4);
    const key = Math.floor(hue / 20) * 10 + Math.floor(lightness * 4);
    const bin = bins.get(key) ?? { count: 0, hue: 0, saturation: 0, lightness: 0 };
    bin.count++; bin.hue += hue; bin.saturation += saturation; bin.lightness += lightness;
    bins.set(key, bin);
  }
  let best: { hue: number; saturation: number } | null = null, top = 0;
  bins.forEach((bin) => {
    const hue = bin.hue / bin.count, saturation = Math.min(1, bin.saturation / bin.count), lightness = bin.lightness / bin.count;
    const score = Math.sqrt(bin.count / total) * (0.25 + saturation * (1 - Math.abs(2 * lightness - 1))) * (hue >= 8 && hue <= 42 && saturation < 0.62 ? 0.4 : 1);
    if (score > top) { top = score; best = { hue, saturation }; }
  });
  let result: string | null = null;
  if (best) {
    const { hue, saturation } = best as { hue: number; saturation: number };
    let related = 0;
    bins.forEach((bin) => { if (Math.abs(((bin.hue / bin.count - hue + 540) % 360) - 180) < 30) related += bin.count; });
    if (related / total >= minimum) result = `${Math.round(hue)}, ${Math.round(Math.min(0.85, Math.max(0.4, saturation)) * 100)}%, 45%`;
  }
  colours.set(small, result);
  return result;
}
/** "h, s%, l%", or null for a title that is (nearly) black and white. */
export async function titleColour(logo?: string | null, image?: string | null): Promise<string | null> {
  return await colourOf(logo, 0.18) ?? colourOf(image, 0.02);
}

// ── Overview cut after a whole sentence ──

const ABBREVIATIONS = new Set(["mr", "mrs", "ms", "dr", "st", "jr", "sr", "vs", "lt", "sgt", "capt", "col", "gen", "prof", "no"]);
export function shortenOverview(text: string, atLeast: number, atMost: number): string {
  const ends = /[.!?]["'”’)\]]*(?=\s)|[。！？][」』”]*/g;
  let cut = -1;
  for (let match = ends.exec(text); match; match = ends.exec(text)) {
    const last = match.index + match[0].length - 1;
    if (last >= atMost) break;
    if (last < atLeast) continue;
    if (match[0][0] === ".") {
      const word = text.slice(0, match.index).split(/\s/).pop()!.replace(/^["“('"]+/, "");
      const next = text.slice(last + 1).trimStart().charAt(0);
      if (word.length <= 1 || word.includes(".") || ABBREVIATIONS.has(word.toLowerCase()) || (next && next !== next.toUpperCase())) continue;
    }
    cut = last + 1;
  }
  if (cut > 0) return text.slice(0, cut);
  const room = Math.max(0, atMost - 3), space = text.lastIndexOf(" ", room);
  return `${text.slice(0, space >= atLeast ? space : room).replace(/[\s,;:\-–—]+$/, "")}…`;
}

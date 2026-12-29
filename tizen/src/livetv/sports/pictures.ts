// Club badges and the colour that goes with them (Android's SportsTeamBadges.kt and SportsTeamColors).
// A badge the schedule does not have is asked by name, in small batches as cards appear, and kept for weeks.
import { config } from "@/lib/config";
import { jsonRequest } from "@/lib/http";
import type { SportsEventArtwork } from "@/lib/sportsArtwork";
import { sportsFollowKey } from "@/lib/sportsFollows";
import { countryFlag, fallbackColor } from "./hub";

const DAY = 86_400_000, STORE = "arvio.tv.sports.badges", BATCH = 24, MAX = 4000;
const BADGE_SPORTS: Record<string, string> = { football: "FOOTBALL", basketball: "BASKETBALL", "american-football": "AMERICAN_FOOTBALL", hockey: "HOCKEY", baseball: "BASEBALL", rugby: "RUGBY", cricket: "CRICKET", "australian-football": "AUSTRALIAN_FOOTBALL", volleyball: "VOLLEYBALL", handball: "HANDBALL" };

export const metadataUrl = (query: string) => {
  const endpoint = config.sportsMetadataUrl || (config.netlifyBackendUrl ? `${config.netlifyBackendUrl.replace(/\/$/, "")}/sports-metadata` : "");
  return endpoint ? `${endpoint}${endpoint.includes("?") ? "&" : "?"}${query}` : "";
};
/** Clean and with its sport, as the server wants a team: "FOOTBALL~Ajax". */
export const teamQuery = (name: string, sport?: string | null) => { const clean = name.replace(/[|~]/g, " ").trim().slice(0, 60), known = sport && BADGE_SPORTS[sport]; return known ? `${known}~${clean}` : clean; };
export function badgeUrl(value: unknown): string | null {
  if (typeof value !== "string") return null;
  try {
    const url = new URL(value);
    return url.protocol === "https:" && /^(www|r2)\.thesportsdb\.com$/.test(url.hostname) && url.pathname.startsWith("/images/media/") && !url.search ? value : null;
  } catch { return null; }
}

// ── Badges by name ──
interface Entry { b: string | null; t: number }
let entries: Map<string, Entry> | null = null;
const again = new Map<string, number>();
const waiting = new Map<string, { query: string; name: string; done: Array<(url: string | null) => void> }>();
let flushing = false, saving = 0;

function known(): Map<string, Entry> {
  if (entries) return entries;
  entries = new Map();
  try {
    const now = Date.now();
    for (const [key, entry] of Object.entries(JSON.parse(localStorage.getItem(STORE) ?? "{}") as Record<string, Entry>)) {
      const url = badgeUrl(entry?.b);
      if (typeof entry?.t === "number" && now - entry.t < (url ? 30 : 3) * DAY) entries.set(key, { b: url, t: entry.t });
    }
  } catch { /* Starts empty. */ }
  return entries;
}
function save() {
  if (saving) return;
  saving = window.setTimeout(() => {
    saving = 0;
    const newest = Array.from(known()).sort((a, b) => b[1].t - a[1].t).slice(0, MAX), stored: Record<string, Entry> = {};
    newest.forEach(([key, entry]) => { stored[key] = entry; });
    try { localStorage.setItem(STORE, JSON.stringify(stored)); } catch { /* Asked again after a restart. */ }
  }, 3000);
}
const knownBadge = (name: string) => known().get(sportsFollowKey(name))?.b ?? null;
/** Badges seen in the schedule, at no cost. */
export function learnBadges(items: SportsEventArtwork[]) {
  const all = known(), now = Date.now();
  let changed = false;
  for (const { homeTeam, awayTeam, homeBadge, awayBadge } of items) for (const [name, badge] of [[homeTeam, homeBadge], [awayTeam, awayBadge]]) {
    const url = badgeUrl(badge), key = name ? sportsFollowKey(name) : "";
    if (!url || !key || all.get(key)?.b === url) continue;
    all.set(key, { b: url, t: now });
    changed = true;
  }
  if (changed) save();
}
function findBadge(name: string, sport?: string | null): Promise<string | null> {
  const key = sportsFollowKey(name), entry = known().get(key), now = Date.now();
  if (key.length < 2) return Promise.resolve(null);
  if (entry && now - entry.t < (entry.b ? 30 : 3) * DAY) return Promise.resolve(entry.b);
  if ((again.get(key) ?? 0) > now || !metadataUrl("x")) return Promise.resolve(entry?.b ?? null);
  return new Promise((done) => {
    const asked = waiting.get(key);
    if (asked) asked.done.push(done); else waiting.set(key, { query: teamQuery(name, sport), name: teamQuery(name), done: [done] });
    if (!flushing) { flushing = true; void flush(); }
  });
}
async function flush() {
  // Cards appear a few at a time while a row scrolls in; ask for them together.
  await new Promise((done) => window.setTimeout(done, 150));
  while (waiting.size) {
    const batch = Array.from(waiting).slice(0, BATCH);
    const answer = await jsonRequest<{ version?: number; badges?: Record<string, unknown> }>(metadataUrl(`badges=${encodeURIComponent(batch.map(([, { query }]) => query).join("|"))}`), { signal: AbortSignal.timeout(8000) })
      .then((payload) => payload?.version === 1 && payload.badges && typeof payload.badges === "object" ? payload.badges : null).catch(() => null);
    const now = Date.now();
    for (const [key, { name, done }] of batch) {
      waiting.delete(key);
      const told = answer !== null && Object.prototype.hasOwnProperty.call(answer, name);
      if (told) known().set(key, { b: badgeUrl(answer![name]), t: now }); else again.set(key, now + 600_000);
      const url = known().get(key)?.b ?? null;
      done.forEach((give) => give(url));
    }
    save();
  }
  flushing = false;
}

// ── Pictures and colours ──
/** The strongest colour of a badge, chosen as Android's Palette does: vibrant, dark vibrant, or what there is most of. */
function colorOf(pixels: Uint8ClampedArray): string | null {
  const bins = new Map<number, [number, number, number, number]>();
  for (let at = 0; at < pixels.length; at += 4) {
    if (pixels[at + 3] < 128) continue;
    const r = pixels[at], g = pixels[at + 1], b = pixels[at + 2], light = (Math.max(r, g, b) + Math.min(r, g, b)) / 510;
    if (light >= 0.95 || light <= 0.05) continue;
    const key = (r >> 5 << 6) | (g >> 5 << 3) | b >> 5, bin = bins.get(key);
    if (bin) { bin[0] += r; bin[1] += g; bin[2] += b; bin[3]++; } else bins.set(key, [r, g, b, 1]);
  }
  const colors = Array.from(bins.values()).map(([r, g, b, count]) => ({ r: r / count, g: g / count, b: b / count, count })).sort((a, b) => b.count - a.count).slice(0, 12);
  if (!colors.length) return null;
  const pick = (low: number, goal: number, high: number) => {
    let best: typeof colors[0] | null = null, top = 0;
    for (const color of colors) {
      const max = Math.max(color.r, color.g, color.b) / 255, min = Math.min(color.r, color.g, color.b) / 255, light = (max + min) / 2;
      const strength = max === min ? 0 : (max - min) / (light > 0.5 ? 2 - max - min : max + min);
      if (strength < 0.35 || light < low || light > high) continue;
      const score = 0.24 * strength + 0.52 * (1 - Math.abs(light - goal)) + 0.24 * color.count / colors[0].count;
      if (score > top) { top = score; best = color; }
    }
    return best;
  };
  const { r, g, b } = pick(0.3, 0.5, 0.7) ?? pick(0, 0.26, 0.45) ?? colors[0];
  const linear = (value: number) => { const part = value / 255; return part <= 0.04045 ? part / 12.92 : ((part + 0.055) / 1.055) ** 2.4; };
  const light = 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b);
  // Very dark or washed-out badge colours read as grey; keep the steady one then.
  return light >= 0.025 && light <= 0.8 ? `rgb(${Math.round(r)}, ${Math.round(g)}, ${Math.round(b)})` : null;
}

interface Picture { /** Small, for a card. */ small: string; color: string | null }
const pictures = new Map<string, Promise<Picture>>();
const busy: Array<() => void> = [];
let running = 0;
async function gate<Value>(work: () => Promise<Value>): Promise<Value> {
  if (running >= 4) await new Promise<void>((go) => busy.push(go));
  running++;
  try { return await work(); } finally { running--; busy.shift()?.(); }
}
const SIZE = 88;
/** A badge is 500 pixels wide; a card shows 48 of them, so it keeps a small copy. */
function pictureOf(url: string): Promise<Picture> {
  let picture = pictures.get(url);
  if (!picture) {
    picture = gate(async () => {
      const blob = await fetch(url, { signal: AbortSignal.timeout(12_000) }).then((answer) => { if (!answer.ok) throw new Error(String(answer.status)); return answer.blob(); });
      const image = await createImageBitmap(blob), scale = Math.min(SIZE / image.width, SIZE / image.height);
      const canvas = document.createElement("canvas");
      canvas.width = Math.max(1, Math.round(image.width * scale)); canvas.height = Math.max(1, Math.round(image.height * scale));
      const pen = canvas.getContext("2d")!;
      pen.imageSmoothingQuality = "high";
      pen.drawImage(image, 0, 0, canvas.width, canvas.height);
      image.close();
      const color = colorOf(pen.getImageData(0, 0, canvas.width, canvas.height).data);
      const small = await new Promise<Blob | null>((done) => canvas.toBlob(done));
      return { small: small ? URL.createObjectURL(small) : url, color };
    });
    pictures.set(url, picture);
    picture.catch(() => { pictures.delete(url); });
  }
  return picture;
}

/** What stands for a team: its badge, its country's flag, or neither. */
export interface Look { /** The full badge. */ badge: string | null; small: string | null; flag: string | null; color: string | null }
const looks = new Map<string, Look>();
// The colour a team got from its badge, so a game that arrives without badge art keeps the same colours.
const byTeam = new Map<string, string>();
const listeners = new Set<(name: string) => void>();
/** Tells when a badge or colour of a team has come in. */
export function onLook(listener: (name: string) => void): () => void { listeners.add(listener); return () => { listeners.delete(listener); }; }

export function lookOf(name: string, badge: string | null | undefined, sport?: string | null): Look {
  const key = `${name}|${badge ?? ""}`, found = looks.get(key);
  if (found) return found;
  if (looks.size > 1500) looks.clear();
  const flag = badge ? null : countryFlag(name), look: Look = { badge: badge ?? (flag ? null : knownBadge(name)), small: null, flag, color: null };
  looks.set(key, look);
  void (async () => {
    const url = look.badge ?? await findBadge(name, sport);
    if (!url) return;
    if (!flag) look.badge = url;
    listeners.forEach((tell) => tell(name));
    const picture = await pictureOf(url);
    if (!flag) look.small = picture.small;
    look.color = picture.color;
    if (picture.color) byTeam.set(name.trim().toLowerCase(), picture.color);
    listeners.forEach((tell) => tell(name));
  })().catch(() => { window.setTimeout(() => looks.delete(key), 60_000); });
  return look;
}
export const teamColor = (look: Look, name: string, avoid?: string) => look.color ?? byTeam.get(name.trim().toLowerCase()) ?? fallbackColor(name, avoid);

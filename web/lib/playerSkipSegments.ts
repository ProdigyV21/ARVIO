// Skip intro / recap / credits, matching the Android app's SkipIntroRepository:
//   1. IntroDB (https://api.introdb.app/segments?imdb_id&season&episode) for shows;
//   2. otherwise AniSkip (https://api.aniskip.com/v2/skip-times/{malId}/{episode})
//      after resolving IMDb → MyAnimeList through ARM (arm.haglund.dev);
//   3. otherwise IntroHater (https://introhater.com/api/v1/segments/{imdbId}:{season}:{episode}).
// Movies use SkipDB (https://api.skipdb.tv/api/segments?imdb_id&duration) with the length of the
// playing file, because times differ per cut.
// IntroDB only allows its own origin (CORS), so it goes through the app's
// /api/proxy route; AniSkip, ARM, IntroHater and SkipDB answer browsers directly.
// The button shows 1.2 s before a segment and hides 0.5 s before its end
// (PlayerViewModel.updateActiveSkipInterval).

export type SkipSegment = {
  startMs: number;
  endMs: number;
  /** "intro" | "recap" | "outro" (IntroDB, IntroHater, SkipDB) or "op" | "ed" | "recap" | "mixed-op" | "mixed-ed" (AniSkip). */
  type: string;
  provider: "introdb" | "aniskip" | "introhater" | "skipdb";
};

const SHOW_EARLY_MS = 1_200;
const END_GUARD_MS = 500;
const MIN_VISIBLE_MS = 250;

type IntroDbSegment = { start_ms?: number; end_ms?: number; start_sec?: number | null; end_sec?: number | null } | null | undefined;

export function parseIntroDb(body: unknown): SkipSegment[] {
  const data = (body ?? {}) as Record<string, IntroDbSegment>;
  const out: SkipSegment[] = [];
  for (const type of ["recap", "intro", "outro"] as const) {
    const segment = data[type];
    if (!segment) continue;
    const startMs = (segment.start_ms ?? 0) > 0 ? Number(segment.start_ms) : Math.round((segment.start_sec ?? 0) * 1000);
    const endMs = (segment.end_ms ?? 0) > 0 ? Number(segment.end_ms) : Math.round((segment.end_sec ?? 0) * 1000);
    if (Number.isFinite(startMs) && Number.isFinite(endMs) && endMs > startMs && startMs >= 0) out.push({ startMs, endMs, type, provider: "introdb" });
  }
  return out.sort((a, b) => a.startMs - b.startMs);
}

export function parseAniSkip(body: unknown): SkipSegment[] {
  const data = (body ?? {}) as { found?: boolean; results?: Array<{ interval?: { startTime?: number; endTime?: number }; skipType?: string }> };
  if (!data.found) return [];
  return (data.results ?? []).flatMap((result) => {
    const startMs = Math.round((result.interval?.startTime ?? 0) * 1000);
    const endMs = Math.round((result.interval?.endTime ?? 0) * 1000);
    return endMs > startMs && result.skipType ? [{ startMs, endMs, type: result.skipType, provider: "aniskip" as const }] : [];
  }).sort((a, b) => a.startMs - b.startMs);
}

const INTROHATER_TYPES: Record<string, "intro" | "recap" | "outro"> = { intro: "intro", op: "intro", recap: "recap", outro: "outro", credits: "outro", ed: "outro" };
const INTROHATER_MAX_MS = { intro: 180_000, recap: 300_000, outro: 900_000 };

/**
 * Same rules as introHaterIntervals in the Android app. Intros of exactly 90 seconds are left out:
 * they are mostly a default length, and about half of them disagree with IntroDB.
 */
export function parseIntroHater(body: unknown): SkipSegment[] {
  if (!Array.isArray(body)) return [];
  return (body as Array<{ start?: number; end?: number; label?: string; votes?: number } | null>).flatMap((segment) => {
    const type = INTROHATER_TYPES[String(segment?.label ?? "").toLowerCase()];
    if (!segment || !type || typeof segment.start !== "number" || typeof segment.end !== "number") return [];
    const startMs = Math.round(segment.start * 1000);
    const endMs = Math.round(segment.end * 1000);
    const length = endMs - startMs;
    if (startMs < 0 || !(length >= 3_000 && length <= INTROHATER_MAX_MS[type]) || (type === "intro" && length === 90_000) || (segment.votes ?? 0) < 0) return [];
    return [{ startMs, endMs, type, provider: "introhater" as const }];
  }).sort((a, b) => a.startMs - b.startMs);
}

type SkipDbSegment = { start_ms?: number | null; end_ms?: number | null; match?: string } | null | undefined;
const SKIPDB_MIN_MOVIE_SECONDS = 20 * 60;
const SKIPDB_MAX_MS = { intro: 300_000, recap: 300_000, outro: 900_000 };

/**
 * Same rules as skipDbIntervals in the Android app: only times that belong to a file of this
 * length ("exact" or "shifted"), and credits stop where a scene inside them ("preview") starts.
 */
export function parseSkipDb(body: unknown, durationSeconds: number): SkipSegment[] {
  const data = ((body ?? {}) as { segments?: Record<string, SkipDbSegment> | null }).segments ?? {};
  const durationMs = Math.round(durationSeconds * 1000);
  const fits = (segment: SkipDbSegment) => segment?.match === "exact" || segment?.match === "shifted";
  const scene = data.preview;
  const sceneStart = fits(scene) && typeof scene?.start_ms === "number" && scene.start_ms > (data.outro?.start_ms ?? 0) ? scene.start_ms : durationMs;
  return (["intro", "recap", "outro"] as const).flatMap((type) => {
    const segment = data[type];
    if (!segment || !fits(segment) || typeof segment.start_ms !== "number") return [];
    const startMs = Math.max(0, segment.start_ms);
    const endMs = Math.min(segment.end_ms ?? (type === "outro" ? durationMs : 0), durationMs, type === "outro" ? sceneStart : durationMs);
    const length = endMs - startMs;
    if (length < 5_000 || length > SKIPDB_MAX_MS[type] || (type === "outro" && startMs < durationMs / 2)) return [];
    return [{ startMs, endMs, type, provider: "skipdb" as const }];
  }).sort((a, b) => a.startMs - b.startMs);
}

export type SkipFetchJson = (url: string, signal?: AbortSignal) => Promise<unknown>;

const cache = new Map<string, SkipSegment[]>();
const malIds = new Map<string, string | null>();

export async function fetchSkipSegments(
  target: { imdbId: string | null | undefined; season: number | null | undefined; episode: number | null | undefined },
  options: { fetchJson: SkipFetchJson; introDbUrl: (url: string) => string; signal?: AbortSignal }
): Promise<SkipSegment[]> {
  const { imdbId, season, episode } = target;
  if (!imdbId || !/^tt\d+$/.test(imdbId) || season == null || episode == null) return [];
  const key = `${imdbId}:${season}:${episode}`;
  const hit = cache.get(key);
  if (hit) return hit;
  const introDb = await options.fetchJson(options.introDbUrl(`https://api.introdb.app/segments?imdb_id=${encodeURIComponent(imdbId)}&season=${season}&episode=${episode}`), options.signal)
    .then(parseIntroDb).catch(() => [] as SkipSegment[]);
  if (introDb.length) { cache.set(key, introDb); return introDb; }
  let malId = malIds.get(imdbId);
  if (malId === undefined) {
    malId = await options.fetchJson(`https://arm.haglund.dev/api/v2/imdb?id=${encodeURIComponent(imdbId)}&include=myanimelist`, options.signal)
      .then((rows) => {
        const first = Array.isArray(rows) ? rows[0] as { myanimelist?: number | null } | undefined : undefined;
        return first?.myanimelist ? String(first.myanimelist) : null;
      }).catch(() => null);
    if (!options.signal?.aborted) malIds.set(imdbId, malId);
  }
  if (malId) {
    const types = ["op", "ed", "recap", "mixed-op", "mixed-ed"].map((type) => `types=${type}`).join("&");
    const aniSkip = await options.fetchJson(`https://api.aniskip.com/v2/skip-times/${malId}/${episode}?${types}&episodeLength=0`, options.signal)
      .then(parseAniSkip).catch(() => [] as SkipSegment[]);
    if (aniSkip.length) { cache.set(key, aniSkip); return aniSkip; }
  }
  // A failed answer is not remembered, so the next playback asks again.
  const introHater = await options.fetchJson(`https://introhater.com/api/v1/segments/${key}`, options.signal)
    .then(parseIntroHater).catch(() => null);
  if (introHater && !options.signal?.aborted) cache.set(key, introHater);
  return introHater ?? [];
}

/** Skip times for a movie file of this length. A failed answer is not remembered. */
export async function fetchMovieSkipSegments(
  target: { imdbId: string | null | undefined; durationSeconds: number },
  options: { fetchJson: SkipFetchJson; signal?: AbortSignal }
): Promise<SkipSegment[]> {
  const { imdbId, durationSeconds } = target;
  if (!imdbId || !/^tt\d+$/.test(imdbId) || !Number.isFinite(durationSeconds) || durationSeconds < SKIPDB_MIN_MOVIE_SECONDS) return [];
  const seconds = Math.round(durationSeconds);
  const key = `${imdbId}:movie:${seconds}`;
  const hit = cache.get(key);
  if (hit) return hit;
  const segments = await options.fetchJson(`https://api.skipdb.tv/api/segments?imdb_id=${imdbId}&duration=${seconds}`, options.signal)
    .then((body) => parseSkipDb(body, durationSeconds)).catch(() => null);
  if (segments && !options.signal?.aborted) cache.set(key, segments);
  return segments ?? [];
}

/** The segment whose skip button should show at this position, if any. */
export function activeSkipSegment(segments: SkipSegment[], positionMs: number) {
  return segments.find((segment) => {
    const effectiveEnd = Math.max(segment.endMs - END_GUARD_MS, segment.startMs + MIN_VISIBLE_MS);
    return positionMs >= segment.startMs - SHOW_EARLY_MS && positionMs < effectiveEnd;
  }) ?? null;
}

export function isCreditsSegment(segment: Pick<SkipSegment, "type">) {
  return /^(outro|ed|mixed-ed)$/i.test(segment.type);
}

export function skipSegmentLabel(segment: Pick<SkipSegment, "type">) {
  if (isCreditsSegment(segment)) return "Skip credits";
  if (/recap/i.test(segment.type)) return "Skip recap";
  return "Skip intro";
}

/**
 * When the "Up next" card appears: at the credits when known (an outro
 * segment in the second half), else 40 s before the end of anything ten
 * minutes or longer, else at 95 %.
 */
export function upNextStartTime(durationSeconds: number, segments: SkipSegment[] = []) {
  if (!Number.isFinite(durationSeconds) || durationSeconds <= 0) return Infinity;
  const credits = segments.find((segment) => isCreditsSegment(segment)
    && segment.startMs / 1000 > durationSeconds * 0.5 && segment.startMs / 1000 < durationSeconds - 5);
  if (credits) return credits.startMs / 1000;
  return durationSeconds >= 600 ? durationSeconds - 40 : durationSeconds * 0.95;
}

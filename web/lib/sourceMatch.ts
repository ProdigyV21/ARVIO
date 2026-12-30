// Addons also return files of other films: a spoof, the sequel in the same
// collection, a trailer. Told from the file's own name, for films only (episode
// files are numbered too many ways to judge), and only on clear signs.
import type { MediaItem, StreamSource } from "./types";

type Judged = { stream: StreamSource; verdict: StreamSource["titleMatch"] | "same" };

const VIDEO_NAME = /\.(?:mkv|mp4|m4v|mov|avi|ts|m2ts|webm|wmv)$/i;
const YEARS = /(?:^|[^0-9a-z])((?:19|20)\d{2})(?![0-9a-z])/gi;
const EXTRAS = /\b(?:rifftrax|trailer|teaser|featurettes?|bonus dis[ck]|soundtrack|behind the scenes|making of|deleted scenes)\b/;

const words = (value: string) => value.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase()
  .replace(/&/g, " and ").replace(/['’`]/g, "").replace(/[^\p{L}\p{N}]+/gu, " ").trim();

/** The name that says what the file is, when the addon gives one. */
function fileName(stream: StreamSource) {
  const own = typeof stream.behaviorHints?.filename === "string" ? stream.behaviorHints.filename.trim() : "";
  if (own) return { name: own, own: true };
  const line = (stream.description ?? "").split("\n").map((entry) => entry.trim()).find((entry) => VIDEO_NAME.test(entry) || /[^\s.]+\.[^\s.]+\.[^\s.]+/.test(entry));
  return line ? { name: line, own: false } : null;
}

function judge(stream: StreamSource, title: string, year: number): Judged["verdict"] {
  if (stream.homeServer) return undefined;
  const file = fileName(stream);
  if (!file) return undefined;
  const name = ` ${words(file.name.replace(VIDEO_NAME, ""))} `;
  const extra = EXTRAS.test(name) && !EXTRAS.test(title);
  if (extra && file.own) return "other";
  const at = name.indexOf(` ${title} `);
  // Years in the title itself ("Blade Runner 2049") say nothing about the release.
  const rest = at < 0 ? name : `${name.slice(0, at)} ${name.slice(at + title.length + 1)}`;
  const years = [...rest.matchAll(YEARS)].map((match) => Number(match[1]));
  if (year && years.length && !years.some((entry) => Math.abs(entry - year) <= 1)) return "other";
  return at < 0 || extra ? "unsure" : "same";
}

/**
 * Marks the sources of [all] and [batch] that are, or may be, another film.
 * "Unsure" counts only when most files do carry this title: releases often use
 * the original title where the app shows a translated one.
 */
export function markOtherTitles(item: Pick<MediaItem, "title" | "year" | "releaseDate" | "mediaType">, all: StreamSource[], batch: StreamSource[] = []): [StreamSource[], StreamSource[]] {
  // Release names often drop the article ("Matrix.1999").
  const title = words(item.title ?? "").replace(/^(?:the|an?) (?=.)/, "");
  if (item.mediaType !== "movie" || !title) return [all, batch];
  const year = Number(/(?:19|20)\d{2}/.exec(item.year || item.releaseDate || "")?.[0] ?? 0);
  const judged = new Map<StreamSource, Judged["verdict"]>();
  for (const stream of [...all, ...batch]) if (!judged.has(stream)) judged.set(stream, judge(stream, title, year));
  let same = 0;
  let unsure = 0;
  for (const stream of all) { const verdict = judged.get(stream); if (verdict === "same") same += 1; else if (verdict === "unsure") unsure += 1; }
  const mark = (stream: StreamSource): StreamSource => {
    const verdict = judged.get(stream);
    const titleMatch = verdict === "other" || (verdict === "unsure" && same > unsure) ? verdict : undefined;
    if (titleMatch === stream.titleMatch) return stream;
    return { ...stream, titleMatch };
  };
  return [all.map(mark), batch.map(mark)];
}

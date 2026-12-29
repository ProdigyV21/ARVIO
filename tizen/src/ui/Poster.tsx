// The poster of a title, from the person's own poster service when they entered one (Android's CustomPosters.kt).
import { useState, type ReactNode } from "react";
import type { MediaItem } from "@/lib/types";
import { useFacts } from "~/data/facts";
import { usePrefs } from "~/data/prefs";
import { Img } from "./kit";

const failed = new Set<string>();
/** null: keep the normal picture. */
export function posterFrom(template: string, item: MediaItem, imdbId?: string | null): string | null {
  const id = item.tmdbId ?? item.id, text = template.trim();
  if (!/^https?:\/\//i.test(text) || !/\{(id|tmdb|imdb)\}/i.test(text) || !(id > 0) || (/\{imdb\}/i.test(text) && !imdbId?.startsWith("tt"))) return null;
  const series = item.mediaType === "tv";
  const parts: Record<string, string> = { type: series ? "series" : "movie", tmdbtype: series ? "tv" : "movie", shape: "poster", id: String(id), tmdb: String(id), imdb: imdbId ?? "" };
  return text.replace(/\{(type|tmdbtype|shape|id|tmdb|imdb)\}/gi, (_, name: string) => parts[name.toLowerCase()]);
}

export function Poster({ item, src, className, fallback, onFail }: { item: MediaItem; src: string; className?: string; fallback?: ReactNode; onFail?: () => void }) {
  const template = usePrefs().customPosterTemplate, facts = useFacts(/\{imdb\}/i.test(template) && !item.imdbId ? item : null, 160);
  const own = template ? posterFrom(template, item, item.imdbId ?? facts?.imdbId) : null;
  const [, again] = useState(0);
  return own && !failed.has(own) ? <Img src={own} className={className} onFail={() => { failed.add(own); again((count) => count + 1); }} /> : <Img src={src} className={className} fallback={fallback} onFail={onFail} />;
}

import { Fragment } from "react";
import type { MediaItem } from "@/lib/types";
import { genresOf, useImdb, type Facts } from "~/data/facts";
import type { OwnItem } from "~/data/ownRows";
import { ImdbBadge, useT } from "~/ui/kit";

export function yearsOf(item: MediaItem, facts: Facts | null): string {
  const year = item.year || facts?.year || item.releaseDate?.slice(0, 4) || "";
  if (item.mediaType !== "tv" || !year || !facts) return year;
  if (facts.ongoing) return `${year}–`;
  return facts.endYear && facts.endYear !== year ? `${year}–${facts.endYear}` : year;
}
export function lengthOf(item: MediaItem, facts: Facts | null, t: ReturnType<typeof useT>): string {
  if (item.mediaType === "tv") {
    const seasons = facts?.seasons || item.numberOfSeasons || 0;
    if (seasons > 0) return seasons === 1 ? t("%d season", 1) : t("%d seasons", seasons);
  }
  return facts?.runtime || (/\d/.test(item.duration ?? "") ? item.duration! : "");
}

/** How long a film or one episode takes, "2h 28m" or "50m". */
export const minutesOf = (item: MediaItem, facts: Facts | null): string => facts?.runtime || (item.mediaType === "movie" && /\d/.test(item.duration ?? "") && item.duration !== "0m" ? item.duration! : "");
export const startYear = (item: MediaItem, facts: Facts | null): string => (item.year || facts?.year || item.releaseDate || "").slice(0, 4);

/** How long is left of what is being watched: "2hr 13min left", or "2h 13m" where there is no room. */
export function timeLeft(item: MediaItem, t: ReturnType<typeof useT>, short = false): string {
  const seconds = (item.durationSeconds ?? 0) - (item.resumePositionSeconds ?? 0);
  const total = item.durationSeconds && item.resumePositionSeconds ? Math.floor(seconds / 60) : Number(/^(\d+)m left$/.exec(item.timeRemainingLabel ?? "")?.[1] ?? 0);
  if (total < 1 || item.isWatched) return "";
  const hours = Math.floor(total / 60), minutes = total % 60;
  if (!hours) return t(short ? "%1$dm" : "%1$dmin left", minutes);
  if (!minutes) return t(short ? "%1$dh" : "%1$dhr left", hours);
  return t(short ? "%1$dh %2$dm" : "%1$dhr %2$dmin left", hours, minutes);
}

/** "Series • Drama • 2026 • 50m • 16+ • IMDb 8.1" */
export function MetaLine({ item, facts, size = 13, age = true }: { item: OwnItem; facts: Facts | null; size?: number; age?: boolean | "short" }) {
  const t = useT();
  const rating = useImdb(item, facts);
  const parts = [item.mediaType === "tv" ? t("Series") : t("Movie"), genresOf(item, facts)[0] ? t(genresOf(item, facts)[0]) : "", item.comingUp || startYear(item, facts), minutesOf(item, facts), age && !item.because && (age !== "short" || (facts?.age.length ?? 0) <= 6) ? facts?.age : ""].filter(Boolean);
  return <div className="meta-line" style={{ fontSize: size * 2 }}>{item.because && <span className="because">{t("Because you watched %1$s", item.because)}<i>•</i></span>}<span className="meta-parts">{parts.map((part, index) => <Fragment key={index}>{index > 0 && <i>•</i>}{part}</Fragment>)}</span>{rating && <span><i>•</i><ImdbBadge rating={rating} size={size} /></span>}</div>;
}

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

/** "Series • Drama • 2026 • 1h • 16+ • IMDb 8.1" */
export function MetaLine({ item, facts, size = 13, age = true }: { item: OwnItem; facts: Facts | null; size?: number; age?: boolean }) {
  const t = useT();
  const rating = useImdb(item, facts);
  const parts = [item.mediaType === "tv" ? t("Series") : t("Movie"), genresOf(item, facts)[0] ? t(genresOf(item, facts)[0]) : "", item.comingUp || yearsOf(item, facts), lengthOf(item, facts, t), age && !item.because ? facts?.age : ""].filter(Boolean);
  return <div className="meta-line" style={{ fontSize: size * 2 }}>{item.because && <span className="because">{t("Because you watched %1$s", item.because)}<i>•</i></span>}{parts.map((part, index) => <span key={index}>{index > 0 && <i>•</i>}{part}</span>)}{rating && <span><i>•</i><ImdbBadge rating={rating} size={size - 1} /></span>}</div>;
}

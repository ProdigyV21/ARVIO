// The row of filters under the search bar and the panel that opens below it.
import { useLayoutEffect, useRef, type ReactNode } from "react";
import { decadeOptions, type Decade } from "@/lib/searchModel";
import { reveal } from "~/ui/Glide";
import { Icon, type T } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { agesIn, genresOf, hasFilters, KINDS, LANGUAGES, NO_RATING, RATINGS, ratingSet, VOTES, withCeiling, withDecade, withFloor, type Filters, type Kind, type Rating, type Shape, type Spot } from "./model";

export type FilterId = "type" | "genre" | "sort" | "rating" | "year" | "age" | "language" | "watched" | "clear";
export interface Chip { id: FilterId; label: string; value?: string | null; icon?: IconName; panel: boolean; on: boolean; off?: boolean }
const KIND_LABELS: Record<Kind, string> = { movies: "Movies", tv: "TV Shows", anime: "Anime" };
const SORTS = [["popular", "Popular"], ["rated", "Top rated"], ["newest", "Newest"]] as const;

const decadeText = (decade: Decade, t: T) => decade.end - decade.start > 9 ? t("older") : t("%1$ss", decade.start >= 2000 ? decade.start : String(decade.start % 100).padStart(2, "0"));
const genreText = (id: number, filters: Filters, t: T) => t(genresOf(filters.kind).find((genre) => genre.id === id)?.label ?? "");
function ratingText(rating: Rating, t: T) {
  const range = t("%1$s – %2$s", rating.min ?? t("Any"), rating.max ?? t("Any"));
  return rating.votes ? `${range} · ${rating.votes}+` : range;
}
const languageText = (code: string | null, t: T) => { const found = LANGUAGES.find(([value]) => value === code); return found ? t(found[1]) : null; };

export function chipsOf(filters: Filters, region: string, t: T): Chip[] {
  const ages = filters.kind === "movies" && agesIn(region).length > 0;
  const chips: Chip[] = [
    { id: "type", label: t(KIND_LABELS[filters.kind]), panel: false, on: false },
    { id: "genre", label: t("Genre"), value: filters.genres.map((id) => genreText(id, filters, t)).join(", "), icon: "localOffer", panel: true, on: filters.genres.length > 0 },
    { id: "sort", label: t("Sort"), value: t(SORTS.find(([id]) => id === filters.sort)![1]), icon: "sort", panel: true, on: filters.sort !== "popular" },
    { id: "rating", label: t("Rating"), value: ratingText(filters.rating, t), icon: "starBorder", panel: true, on: ratingSet(filters.rating) },
    { id: "year", label: t("Year"), value: filters.year ? String(filters.year) : filters.decade ? decadeText(filters.decade, t) : null, icon: "dateRange", panel: true, on: filters.year !== null || filters.decade !== null },
    { id: "age", label: t("Age rating"), value: filters.age, icon: "security", panel: true, on: ages && filters.age !== null, off: !ages },
    { id: "language", label: t("Language"), value: languageText(filters.language, t), icon: "globe", panel: true, on: filters.language !== null },
    { id: "watched", label: t("Hide watched"), icon: "visibilityOff", panel: false, on: filters.hideWatched }
  ];
  if (hasFilters(filters)) chips.push({ id: "clear", label: t("Clear filters"), icon: "filterOff", panel: false, on: false });
  return chips;
}

/** A centred row that only moves when the chosen child isn't wholly on screen. */
export function ChipStrip({ at, focused, className, children }: { at: number; focused: boolean; className: string; children: ReactNode }) {
  const box = useRef<HTMLDivElement>(null), line = useRef<HTMLDivElement>(null), scroll = useRef(0);
  useLayoutEffect(() => {
    const row = line.current, frame = box.current;
    if (!row || !frame) return;
    const child = row.children[at] as HTMLElement | undefined;
    const spare = row.offsetWidth - frame.clientWidth;
    if (spare <= 0) scroll.current = 0;
    else if (child && focused) scroll.current = Math.max(0, Math.min(spare, reveal(scroll.current, child.offsetLeft - 44, child.offsetLeft + child.offsetWidth + 44, frame.clientWidth)));
    row.style.transform = `translate3d(${-scroll.current}px,0,0)`;
  });
  return <div ref={box} className={`chip-strip ${className}`}><div ref={line} className="chip-line">{children}</div></div>;
}

export function FilterRow({ chips, filters, at, focused, t }: { chips: Chip[]; filters: Filters; at: number; focused: boolean; t: T }) {
  return <ChipStrip at={at} focused={focused} className="search-filters">
    {chips.map((chip, index) => {
      const on = focused && index === at;
      if (chip.id === "type") return <span key="type" className={`schip is-kinds ${on ? "is-on" : ""}`}>{KINDS.map((kind) => <i key={kind} className={kind === filters.kind ? "is-set" : ""}>{t(KIND_LABELS[kind])}</i>)}</span>;
      return <span key={chip.id} className={`schip ${on ? "is-on" : ""} ${chip.on ? "is-set" : ""} ${chip.off ? "is-off" : ""}`}>
        {chip.icon && <Icon name={chip.icon} size={14} />}
        <b>{(chip.on && chip.value) || chip.label}</b>
        {chip.panel && <Icon name="arrowDown" size={11} className="schip-arrow" />}
      </span>;
    })}
  </ChipStrip>;
}

// ---- Panels
export interface Option { label: string; on: boolean; pick: () => void }
export interface Field { key: string; label: string; value: string; options: Option[] }
export interface Section { caption?: string; columns: number; options?: Option[]; fields?: Field[] }
export interface Panel { id: FilterId; title: string; subtitle?: string | null; bar?: [number, number]; sections: Section[]; footer: string }
export const shapeOf = (section: Section): Shape => ({ count: (section.options ?? section.fields ?? []).length, columns: section.columns });

export function panelOf(id: FilterId, filters: Filters, region: string, set: (next: Filters) => void, t: T): Panel | null {
  const any = t("Any");
  const rating = (next: Rating) => set({ ...filters, rating: next });
  if (id === "genre") return {
    id, title: t("Genres"), subtitle: filters.genres.length ? t("%1$d selected", filters.genres.length) : null, footer: t("AND: only titles carrying every genre · OR: titles with at least one"),
    sections: [
      { columns: 4, options: [{ label: t("AND"), on: filters.matchAll, pick: () => set({ ...filters, matchAll: true }) }, { label: t("OR"), on: !filters.matchAll, pick: () => set({ ...filters, matchAll: false }) }] },
      { columns: 3, options: genresOf(filters.kind).map((genre) => { const on = filters.genres.includes(genre.id); return { label: t(genre.label), on, pick: () => set({ ...filters, genres: on ? filters.genres.filter((other) => other !== genre.id) : [...filters.genres, genre.id] }) }; }) }
    ]
  };
  if (id === "sort") return { id, title: t("Sort"), footer: t("The grid updates as you tick · BACK closes the panel"), sections: [{ columns: 3, options: SORTS.map(([value, label]) => ({ label: t(label), on: filters.sort === value, pick: () => set({ ...filters, sort: value }) })) }] };
  if (id === "rating") {
    const values = (chosen: number | null, pick: (value: number | null) => void): Option[] => [null, ...RATINGS].map((value) => ({ label: value === null ? any : String(value), on: chosen === value, pick: () => pick(value) }));
    const { rating: now } = filters;
    return {
      id, title: t("Rating"), subtitle: ratingText(now, t), bar: [now.min ?? 0, now.max ?? 10], footer: t("Whole points only — no 7.5 · the bar shows what is set"),
      sections: [
        { columns: 2, fields: [
          { key: "min", label: t("From"), value: now.min === null ? any : String(now.min), options: values(now.min, (value) => rating(withFloor(now, value))) },
          { key: "max", label: t("To"), value: now.max === null ? any : String(now.max), options: values(now.max, (value) => rating(withCeiling(now, value))) }
        ] },
        { caption: t("Minimum votes"), columns: 5, options: VOTES.map((value) => ({ label: value === null ? any : `${value}+`, on: now.votes === value, pick: () => rating({ ...(now ?? NO_RATING), votes: value }) })) }
      ]
    };
  }
  if (id === "year") {
    const today = new Date().getFullYear(), { decade } = filters;
    const sections: Section[] = [{ caption: t("Decade"), columns: 4, options: [{ label: any, on: !decade, pick: () => set(withDecade(filters, null)) }, ...decadeOptions(today).map((value) => ({ label: decadeText(value, t), on: decade?.start === value.start, pick: () => set(withDecade(filters, value)) }))] }];
    if (decade) {
      const years: number[] = [];
      for (let year = Math.min(decade.end, today); year >= decade.start; year--) years.push(year);
      sections.push({ caption: t("Exact year"), columns: 5, options: [{ label: any, on: filters.year === null, pick: () => set({ ...filters, year: null }) }, ...years.map((year) => ({ label: String(year), on: filters.year === year, pick: () => set({ ...filters, year }) }))] });
    }
    return { id, title: t("Year"), subtitle: filters.year ? String(filters.year) : decade ? decadeText(decade, t) : null, sections, footer: t("The decade filters on its own · the exact year is one more press, not a must") };
  }
  if (id === "age") return { id, title: t("Age rating"), footer: t("Movies only — TMDB has no age filter for series"), sections: [{ columns: 3, options: [{ label: any, on: filters.age === null, pick: () => set({ ...filters, age: null }) }, ...agesIn(region).map((age) => ({ label: age, on: filters.age === age, pick: () => set({ ...filters, age }) }))] }] };
  if (id === "language") return { id, title: t("Language"), footer: t("The language a title was made in — not the language of the app"), sections: [{ columns: 3, options: [{ label: any, on: filters.language === null, pick: () => set({ ...filters, language: null }) }, ...LANGUAGES.map(([code, label]) => ({ label: t(label), on: filters.language === code, pick: () => set({ ...filters, language: code }) }))] }] };
  return null;
}

const MOST = 600;
export function FilterPanel({ panel, spot, list }: { panel: Panel; spot: Spot; list: { key: string; at: number } | null }) {
  const inner = useRef<HTMLDivElement>(null), frame = useRef<HTMLDivElement>(null), scroll = useRef(0), track = useRef<HTMLDivElement>(null);
  // The chosen line goes to the top of the list, as far as there is list left (LazyColumn).
  useLayoutEffect(() => {
    const line = inner.current?.querySelector<HTMLElement>("[data-line-on]"), content = inner.current, box = frame.current;
    if (!content || !box) return;
    const tall = content.scrollHeight, view = Math.min(MOST, tall);
    box.style.height = `${view}px`;
    scroll.current = Math.max(0, Math.min(tall - view, line?.offsetTop ?? 0));
    if (track.current) track.current.style.transform = `translate3d(0,${-scroll.current}px,0)`;
  });
  return <div className="fpanel">
    <header><b>{panel.title}</b>{panel.subtitle && <span>{`\u00a0\u00a0·\u00a0\u00a0${panel.subtitle}`}</span>}</header>
    {panel.bar && <div className="fpanel-bar"><i><em style={{ marginLeft: `${panel.bar[0] * 10}%`, width: `${Math.max(0, panel.bar[1] - panel.bar[0]) * 10}%` }} /></i><p>{["0", "2.5", "5", "7.5", "10"].map((tick) => <span key={tick}>{tick}</span>)}</p></div>}
    <div ref={frame} className="fpanel-list"><div ref={track} className="fpanel-track"><div ref={inner}>
      {panel.sections.map((section, sectionAt) => {
        const { count, columns } = shapeOf(section);
        const lines: ReactNode[] = [];
        for (let from = 0; from < count; from += columns) {
          const here = !list && spot.section === sectionAt && spot.entry >= from && spot.entry < from + columns;
          lines.push(<div key={`${sectionAt}-${from}`} className="fpanel-row" data-line-on={here ? "" : undefined}>
            {from === 0 && section.caption && <p>{section.caption}</p>}
            <div>{Array.from({ length: columns }, (_, column) => {
              const index = from + column, on = here && spot.entry === index;
              const option = section.options?.[index], field = section.fields?.[index];
              if (field) return <span key={index} className="ffield"><small>{field.label}</small><b className={`${on ? "is-on" : ""} ${list?.key === field.key ? "is-open" : ""}`}>{field.value}<Icon name="arrowDown" size={14} /></b></span>;
              return option ? <span key={index} className={`fopt ${option.on ? "is-set" : ""} ${on ? "is-on" : ""}`}>{option.label}</span> : <span key={index} className="fopt is-none" />;
            })}</div>
          </div>);
          const open = list && section.fields?.slice(from, from + columns).find((field) => field.key === list.key);
          if (open) open.options.forEach((option, index) => lines.push(<div key={`${open.key}-${index}`} className={`fvalue ${option.on ? "is-set" : ""} ${index === list.at ? "is-on" : ""}`} data-line-on={index === list.at ? "" : undefined}>{option.label}</div>));
        }
        return lines;
      })}
    </div></div></div>
    <footer>{panel.footer}</footer>
  </div>;
}

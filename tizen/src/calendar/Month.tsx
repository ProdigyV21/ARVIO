// The month: a grid of days and the releases of the chosen one (Android's LibraryCalendarPane.kt).
import { memo, useEffect, useImperativeHandle, useLayoutEffect, useMemo, useRef, useState } from "react";
import { calendarPreviewTitles, shiftCalendarMonth, calendarDate } from "@/lib/calendar";
import { useFacts } from "~/data/facts";
import { Glide, useBox } from "~/ui/Glide";
import { Icon, Img, sized, useT } from "~/ui/kit";
import { HOLD_STEP_MS } from "~/ui/motion";
import { addDays, asDate, dayCards, type Card, type Release } from "./agenda";
import { isLive, useOnTv, type Airing } from "./onTv";
import { OnTvSheet, useAiringLabel } from "./Sheets";
import { artOf, type PaneProps } from "./Upcoming";
import { useWords, type Words } from "./words";

/** Screen pixels. */
const WIDTH = 1816, GAP = 8, DAY = (WIDTH - 6 * GAP) / 7, CARD = Math.round(WIDTH / 3.28), CARD_GAP = 20;
type Zone = "bar" | "grid" | "cards" | "tv" | "next" | "retry";

const Day = memo(function Day({ date, inMonth, today, selected, lit, tall, releases, words }: { date: string; inMonth: boolean; today: boolean; selected: boolean; lit: boolean; tall: number; releases: Release[]; words: Words }) {
  const first = releases[0], several = releases.length > 1;
  const titles = several ? calendarPreviewTitles(releases) as Release[] : [], shown = titles.slice(0, 3), extra = titles.length - shown.length;
  const room = DAY - 64 - 6 * (shown.length - 1) - (extra ? 40 : 0), poster = Math.min(tall - 16, room / Math.max(1, shown.length) * 1.5);
  return <div className={`cal-day ${lit ? "is-lit" : selected ? "is-selected" : ""} ${inMonth || selected ? "" : "is-other"}`} data-here={lit ? "" : undefined}>
    {first && !selected && !several && <><Img src={artOf(first, DAY)} className="cover" /><i className="cal-day-shade" /></>}
    <span className={selected || today ? "is-strong" : ""}>{asDate(date).getDate()}{today && <u />}</span>
    {several ? <div className="cal-posters">{shown.map((release) => <div key={release.id} style={{ width: poster / 1.5, height: poster }}><small>{release.item.title.slice(0, 1)}</small><Img src={release.item.image ? sized(release.item.image, 92) : artOf(release, 92)} className="cover" /></div>)}{extra > 0 && <em>+{extra}</em>}</div>
      : first && <div className={`cal-day-text ${selected ? "is-top" : ""}`}><b>{first.item.title}</b><small>{words.release(first)}</small></div>}
    {first && selected && !several && <Img src={artOf(first, 78)} className="cal-day-art" />}
  </div>;
});

const ReleaseCard = memo(function ReleaseCard({ card, focused, words }: { card: Card; focused: boolean; words: Words }) {
  const t = useT(), facts = useFacts(card.lead.item, 60);
  return <div className={`cal-release ${focused ? "is-on" : ""}`} data-here={focused ? "" : undefined}>
    <div className="cal-release-art"><Img src={artOf(card.lead, CARD)} className="cover" />
      {facts?.logo && <><i /><Img src={sized(facts.logo, CARD * 0.52, "logo")} className="cal-release-logo" /></>}
      {card.watched && <span className="cal-seen"><Icon name="check" size={10} /></span>}</div>
    <b>{card.lead.item.title}</b>
    <small>{card.episodes > 1 ? `${t("%1$d episodes", card.episodes)} · ` : ""}{words.release(card.lead, { title: card.episodes === 1 })}</small>
  </div>;
});

export function Month({ calendar, focused, hidden, handle, onEnter, onUp, onOpen }: PaneProps) {
  const t = useT(), { today, now, selected, month, days, entries, next, broken, loading, watched } = calendar, words = useWords(today);
  const [spot, setSpot] = useState<{ zone: Zone; at: number }>({ zone: "grid", at: 0 }), [tv, setTv] = useState<Release | null>(null);
  const byDay = useMemo(() => { const found = new Map<string, Release[]>(); for (const release of entries) { const day = found.get(release.date); if (day) day.push(release); else found.set(release.date, [release]); } return found; }, [entries]);
  const releases = byDay.get(selected), cards = useMemo(() => dayCards(releases ?? [], watched), [releases, watched]);
  const onTv = useOnTv(hidden ? [] : releases ?? [], today, now), label = useAiringLabel(words, today);
  const airings = cards.map((card) => onTv.of([card.lead])), hasTv = airings.some((list) => list.length > 0);

  const bar = ["previous", "next", ...(selected === today ? [] : ["today"])] as const;
  const has: Record<Zone, boolean> = { bar: true, grid: true, cards: cards.length > 0, tv: Boolean(airings[spot.at]?.length), next: !cards.length && Boolean(next), retry: broken };
  const zone: Zone = has[spot.zone] ? spot.zone : spot.zone === "tv" && cards.length ? "cards" : "grid";
  const at = zone === "bar" ? Math.min(spot.at, bar.length - 1) : zone === "cards" || zone === "tv" ? Math.min(spot.at, cards.length - 1) : 0;
  const on = (name: Zone, index = 0) => focused && zone === name && at === index;
  const enter = useRef(onEnter); enter.current = onEnter;
  useEffect(() => { enter.current(); }, []);

  const last = useRef(0), held = useRef(false);
  const openDay = () => setSpot({ zone: cards.length ? "cards" : next ? "next" : broken ? "retry" : "grid", at: 0 });
  const goTo = (date: string) => { setSpot({ zone: "grid", at: 0 }); calendar.choose({ selected: date }); };
  useImperativeHandle(handle, () => ({ key({ key, repeat }) {
    if (key !== "up" && key !== "down" && key !== "left" && key !== "right") {
      if (key !== "ok") return key === "okLong";
      if (zone === "grid") openDay();
      else if (zone === "bar") { if (bar[at] === "today") goTo(today); else calendar.choose({ selected: calendarDate(shiftCalendarMonth(asDate(selected), bar[at] === "next" ? 1 : -1)) }); }
      else if (zone === "cards") onOpen(cards[at].lead);
      else if (zone === "tv") setTv(cards[at].lead);
      else if (zone === "next") goTo(next!);
      else calendar.retry();
      return true;
    }
    const time = performance.now();
    if (repeat && time - last.current < HOLD_STEP_MS - 10) return true;
    last.current = time; held.current = repeat;
    const side = key === "left" ? -1 : key === "right" ? 1 : 0;
    if (zone === "grid") {
      const date = addDays(selected, side || (key === "up" ? -7 : 7));
      if (date.slice(0, 7) === month) calendar.choose({ selected: date });
      else if (key === "up") setSpot({ zone: "bar", at: 0 });
      else if (key === "down") openDay();
    } else if (zone === "bar") {
      if (side) setSpot({ zone, at: Math.max(0, Math.min(bar.length - 1, at + side)) });
      else if (key === "down") setSpot({ zone: "grid", at: 0 });
      else if (!repeat) onUp();
    } else if (side) { if (zone !== "next" && zone !== "retry" && cards[at + side] && (zone === "cards" || airings[at + side].length)) setSpot({ zone, at: at + side }); }
    else if (key === "up") setSpot({ zone: zone === "tv" ? "cards" : "grid", at });
    else if (zone === "cards" && airings[at].length) setSpot({ zone: "tv", at });
    else if (zone === "retry" && cards.length) setSpot({ zone: "cards", at: 0 });
    return true;
  } }));

  // Anything that fits with the page at its top shows it from the top; lower things only scroll as far as they need.
  const view = useRef<HTMLDivElement>(null), page = useRef<HTMLDivElement>(null), scroll = useRef(0);
  const { height } = useBox(view);
  useLayoutEffect(() => {
    const target = page.current!.querySelector<HTMLElement>("[data-here]");
    if (target && height) {
      const base = page.current!.getBoundingClientRect().top, box = target.getBoundingClientRect(), top = box.top - base, bottom = box.bottom - base;
      if (bottom <= height) scroll.current = 0;
      else if (top < scroll.current) scroll.current = top;
      else if (bottom > scroll.current + height) scroll.current = bottom - height;
    }
    page.current!.style.transform = `translate3d(0,${-scroll.current}px,0)`;
  });

  const weeks = days.length / 7, gridHeight = weeks * 104, tall = (gridHeight - GAP * (weeks - 1)) / weeks;
  const total = cards.length * (CARD + CARD_GAP) - CARD_GAP, rail = Math.max(0, Math.min((zone === "cards" || zone === "tv" ? at : 0) * (CARD + CARD_GAP) - WIDTH * 0.3, total - WIDTH));
  const empty = calendar.counts[calendar.source] === 0, retry = <span className={`cal-flat ${on("retry") ? "is-on" : ""}`} data-here={on("retry") ? "" : undefined}>{t("Some release details unavailable")} · {t("Retry")}</span>;
  const names = useMemo(() => days.slice(0, 7).map((day) => words.week(asDate(day))), [days, words]);
  return <div ref={view} className="cal-month"><div ref={page} className="cal-page">
    <div className="cal-bar">
      <span className={`cal-arrow ${on("bar", 0) ? "is-on" : ""}`}><Icon name="chevronLeft" size={22} /></span><b>{words.month(asDate(selected))}</b><span className={`cal-arrow ${on("bar", 1) ? "is-on" : ""}`}><Icon name="chevronRight" size={22} /></span>
      {bar.length > 2 && <span className={`cal-flat ${on("bar", 2) ? "is-on" : ""}`}>{t("Today")}</span>}
    </div>
    <div className="cal-week">{names.map((name) => <span key={name}>{name}</span>)}</div>
    <div className="cal-grid" style={{ height: gridHeight }}>{days.map((date, index) => <div key={date} style={{ left: (index % 7) * (DAY + GAP), top: Math.floor(index / 7) * (tall + GAP), width: DAY, height: tall }}>
      <Day date={date} inMonth={date.slice(0, 7) === month} today={date === today} selected={date === selected} lit={date === selected && on("grid")} tall={tall} releases={byDay.get(date) ?? NONE} words={words} /></div>)}</div>
    <div className="cal-chosen"><b>{words.fullDay(selected)}</b>{(!loading || cards.length > 0) && <span>{releases?.length ?? 0} {t(releases?.length === 1 ? "release" : "releases")}</span>}{broken && <><span className="grow" />{retry}</>}</div>
    {cards.length ? <div className="cal-releases" style={{ height: 260 + (hasTv ? 64 : 0) }}><Glide key={selected} axis="x" to={rail} held={held.current}>{cards.map((card, index) => <div key={card.key} style={{ left: index * (CARD + CARD_GAP), width: CARD }}>
      <ReleaseCard card={card} focused={on("cards", index)} words={words} />
      {airings[index].length > 0 && <OnTvPill airings={airings[index]} label={label(airings[index][0], now)} reminded={airings[index].some(onTv.isReminded)} live={isLive(airings[index][0], now)} focused={on("tv", index)} />}
    </div>)}</Glide></div> : <div className="cal-empty">
      <h3>{t(loading ? "Finding your releases…" : broken ? "Release schedule incomplete" : empty ? "Your watchlist, on the calendar" : "No releases on this day")}</h3>
      {!loading && !broken && !next && <p>{t(empty ? "Add movies and shows to your ARVIO watchlist. No tracking account needed." : "Choose another day or watchlist to explore upcoming releases.")}</p>}
      {next && <span className={`cal-flat ${on("next") ? "is-on" : ""}`} data-here={on("next") ? "" : undefined}>{t("Next release")} · {words.date(next)}</span>}
    </div>}
  </div>
    {tv && <OnTvSheet release={tv} airings={onTv.of([tv])} onTv={onTv} words={words} now={now} onClose={() => setTv(null)} />}
  </div>;
}
const NONE: Release[] = [];

const OnTvPill = ({ airings, label, reminded, live, focused }: { airings: Airing[]; label: string; reminded: boolean; live: boolean; focused: boolean }) =>
  <span className={`cal-ontv ${focused ? "is-on" : ""}`} data-here={focused ? "" : undefined} data-count={airings.length}>{live ? <u /> : <Icon name="liveTvO" size={13} />}<b>{label}</b>{reminded && <Icon name="bellO" size={13} />}</span>;

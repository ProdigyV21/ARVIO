// "Coming up": what is out and not watched, then day by day, with the films further away in a row
// of their own (Android's CalendarUpcomingPane.kt).
import { memo, useEffect, useImperativeHandle, useMemo, useRef, useState, type Ref } from "react";
import type { MediaItem } from "@/lib/types";
import { useFacts } from "~/data/facts";
import { Glide } from "~/ui/Glide";
import { Icon, Img, sized, useT } from "~/ui/kit";
import { HOLD_STEP_MS } from "~/ui/motion";
import type { Press } from "~/ui/focus";
import { isEmpty, isFollowed, type Card, type Release } from "./agenda";
import { useOnTv } from "./onTv";
import { toggleReminder, useReminders } from "./reminders";
import { CardSheet, OnTvSheet, useAiringLabel } from "./Sheets";
import type { Calendar } from "./useCalendar";
import { useWords, type Words } from "./words";

export interface PaneHandle { key(press: Press): boolean }
export interface PaneProps {
  calendar: Calendar; focused: boolean; hidden: boolean; handle: Ref<PaneHandle>;
  /** The page moves the focus in here. */ onEnter: () => void; onUp: () => void;
  onOpen: (release: Release, play?: boolean) => void; onPreview: (item: MediaItem | null) => void;
}
/** Screen pixels: the size of a Continue Watching card on Home. */
const CARD = 562, TALL = 316, HEAD = 56, TEXT = 88, PEEK = 80, GAP = 24, DAY_GAP = 56, SIDE = 52, ROW = HEAD + TALL + TEXT, WIDTH = 1920;

export const artOf = (release: Release, width: number) => {
  const still = release.still && release.artwork;
  return still ? sized(release.artwork, width, "still") : release.item.backdrop ? sized(release.item.backdrop, width, "backdrop") : sized(release.artwork || release.item.image, width);
};

interface Cell { card: Card; heading?: string; note?: string; x: number }
interface Row { later: boolean; cells: Cell[]; width: number }

const CalendarCard = memo(function CalendarCard({ card, words, followed, focused }: { card: Card; words: Words; followed: boolean; focused: boolean }) {
  const facts = useFacts(card.lead.item, 60), badge = words.badge(card);
  return <div className={`cal-art ${focused ? "is-on" : ""}`} style={{ height: TALL }}><div>
    <Img src={artOf(card.lead, CARD)} className="cover" />
    <i className="cal-shade" />
    {facts?.logo && <Img src={sized(facts.logo, 264, "logo")} className="cal-card-logo" />}
    {card.watched && <span className="cal-seen"><Icon name="check" size={10} /></span>}
    {badge && <span className="cal-badge">{badge}</span>}
    {followed && <span className="cal-bell"><Icon name="notifications" size={14} /></span>}
  </div></div>;
});

export function Upcoming({ calendar, focused, hidden, handle, onEnter, onUp, onOpen, onPreview }: PaneProps) {
  const t = useT(), { agenda, today, now, broken, loading } = calendar, words = useWords(today);
  const reminders = useReminders(calendar.profile);
  const retry = broken && !loading;
  const rows = useMemo<Row[]>(() => {
    const lay = (later: boolean, list: Array<Omit<Cell, "x">>): Row => {
      let x = SIDE;
      const cells = list.map((cell, index) => { if (index) x += cell.heading ? DAY_GAP : GAP; const placed = { ...cell, x }; x += CARD; return placed; });
      return { later, cells, width: x + SIDE };
    };
    return [
      lay(false, [...agenda.outNow.map((card, index) => ({ card, heading: index ? undefined : t("Out now") })),
        ...agenda.days.flatMap((day) => day.cards.map((card, index) => ({ card, heading: index ? undefined : words.day(day.date), note: index ? undefined : words.date(day.date) })))]),
      lay(true, agenda.later.map((card, index) => ({ card, heading: index ? undefined : t("Films later on") })))
    ].filter((row) => row.cells.length);
  }, [agenda, words, t]);

  // Titles come in one by one. Until the first key press the page stays on whatever is first by then.
  const [at, setAt] = useState<{ browsed: boolean; later: boolean | null; keys: Record<string, string>; retry: boolean }>({ browsed: false, later: null, keys: {}, retry: false });
  const [options, setOptions] = useState<Card | null>(null), [tv, setTv] = useState<Release | null>(null);
  const rowIndex = Math.max(0, at.browsed ? rows.findIndex((row) => row.later === at.later) : 0), row = rows[rowIndex];
  /** The place of a card, also when its release came out since and it moved to "Out now". */
  const placeIn = (cells: Cell[], later: boolean) => {
    const key = at.browsed ? at.keys[String(later)] : undefined;
    if (!key) return 0;
    const exact = cells.findIndex((cell) => cell.card.key === key), id = key.replace(/^now:/, "");
    return Math.max(0, exact >= 0 ? exact : cells.findIndex((cell) => cell.card.releases.some((release) => release.id === id)));
  };
  const index = row ? placeIn(row.cells, row.later) : 0, shown = row?.cells[index]?.card ?? null, onRetry = at.retry && retry && rowIndex === 0;

  const enter = useRef(onEnter); enter.current = onEnter;
  const filled = rows.length > 0;
  useEffect(() => { if (filled) enter.current(); }, [filled]);
  // A held key passes many cards; only the one it rests on needs artwork and a look in the guide.
  const [rested, setRested] = useState<Card | null>(null);
  const tell = useRef(onPreview); tell.current = onPreview;
  useEffect(() => { const timer = window.setTimeout(() => { setRested(shown); tell.current(shown?.lead.item ?? null); }, 120); return () => window.clearTimeout(timer); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [shown?.key, shown?.lead.item.backdrop]);
  useEffect(() => () => tell.current(null), []);
  const onTv = useOnTv(rested && !hidden ? rested.releases : [], today, now), label = useAiringLabel(words, today);

  const last = useRef(0), held = useRef(false);
  const go = (next: { row?: number; cell?: number; retry?: boolean }) => {
    const target = rows[next.row ?? rowIndex], cell = target.cells[next.cell ?? placeIn(target.cells, target.later)];
    setAt((old) => ({ browsed: true, later: target.later, keys: { ...old.keys, [String(target.later)]: cell.card.key }, retry: next.retry === true }));
  };
  useImperativeHandle(handle, () => ({ key({ key, repeat }) {
    if (!row) { if (key === "up") onUp(); else if (key === "ok" && retry) calendar.retry(); return key !== "back"; }
    if (key === "left" || key === "right") {
      const time = performance.now();
      if (repeat && time - last.current < HOLD_STEP_MS - 10) return true;
      last.current = time; held.current = repeat;
      if (key === "left") { if (onRetry) go({ cell: index }); else if (index > 0) go({ cell: index - 1 }); }
      else if (index < row.cells.length - 1) go({ cell: index + 1 });
      else if (retry && rowIndex === 0) go({ retry: true });
      return true;
    }
    if (key === "up") { if (rowIndex > 0) go({ row: rowIndex - 1 }); else if (!repeat) onUp(); return true; }
    if (key === "down") { if (rowIndex < rows.length - 1) go({ row: rowIndex + 1 }); return true; }
    // The card to try again goes away while loading; the focus waits on the one before it.
    if (key === "ok") { if (onRetry) { go({ cell: index }); calendar.retry(); } else onOpen(shown!.lead); return true; }
    if (key === "okLong") { if (!onRetry) { go({ cell: index }); setOptions(shown); } return true; }
    return false;
  } }));

  if (!row || !shown || isEmpty(agenda)) return <div className="cal-none">
    <h3>{t(loading ? "Finding your releases…" : retry ? "Release schedule incomplete" : "Nothing coming up yet")}</h3>
    {!loading && !retry && <p>{t("Add series and films to your watchlist and their new releases show up here.")}</p>}
    {retry && <span className={`cal-pill ${focused ? "is-on" : ""}`}>{t("Retry")}</span>}
  </div>;

  const airing = rested?.key === shown.key ? onTv.of(shown.releases)[0] : undefined, followed = isFollowed(reminders, shown.lead.item);
  return <div className="cal-upcoming">
    <Hero card={shown} words={words} notes={<>
      {shown.upToDate && <span>{t("You are up to date with this series.")}</span>}
      {airing && <span><Icon name="liveTvO" size={14} />{label(airing, now)}</span>}
      {followed ? <span><Icon name="notifications" size={14} />{t("Reminder on")}</span> : !airing && (shown.isEpisode || !shown.outNow) && <span>{t("Hold OK for a reminder")}</span>}
    </>} />
    <div className="cal-rows" style={{ height: ROW + PEEK }}><Glide to={rowIndex * ROW}>
      {rows.map(({ later, cells, width: end }, place) => {
        const here = placeIn(cells, later), again = retry && place === 0, width = again ? end + GAP + CARD : end;
        const scroll = Math.max(0, Math.min((again && onRetry ? end - SIDE + GAP : cells[here].x) - SIDE, width - WIDTH));
        return <div key={String(later)} className={`cal-rail ${place === rowIndex ? "" : "is-resting"}`} style={{ top: place * ROW, height: ROW }}><Glide axis="x" to={scroll} held={held.current}>
          {cells.map((cell, spot) => cell.x < scroll - 1400 || cell.x > scroll + WIDTH + 1400 ? null : <div key={cell.card.key} className="cal-cell" style={{ left: cell.x, width: CARD }}>
            <div className="cal-head">{cell.heading && <h2>{cell.heading}</h2>}{cell.note && <span>{cell.note}</span>}</div>
            <CalendarCard card={cell.card} words={words} followed={isFollowed(reminders, cell.card.lead.item)} focused={focused && place === rowIndex && spot === here && !onRetry} />
            <b>{cell.card.lead.item.title}</b><small>{words.subtitle(cell.card, later)}</small>
          </div>)}
          {again && <div className="cal-cell" style={{ left: end - SIDE + GAP, width: CARD, paddingTop: HEAD }}><div className={`cal-art is-retry ${focused && onRetry ? "is-on" : ""}`} style={{ height: TALL }}><div><p>{t("Some release details unavailable")}<br />{t("Retry")}</p></div></div></div>}
        </Glide></div>;
      })}
    </Glide></div>
    {options && <CardSheet card={options} followed={isFollowed(reminders, options.lead.item)} onClose={() => setOptions(null)} onRemind={() => toggleReminder(calendar.profile, options.lead.item, calendar.all)}
      onTv={onTv.of(options.releases).length ? () => setTv(options.releases.find((release) => onTv.of([release]).length) ?? null) : null} onPlay={() => onOpen(options.lead, true)} onOpen={() => onOpen(options.lead)} />}
    {tv && <OnTvSheet release={tv} airings={onTv.of([tv])} onTv={onTv} words={words} now={now} onClose={() => setTv(null)} />}
  </div>;
}

function Hero({ card, words, notes }: { card: Card; words: Words; notes: React.ReactNode }) {
  const facts = useFacts(card.lead.item, 60);
  return <div className="cal-hero" style={{ bottom: ROW + PEEK }}>
    <div className="cspot-title"><Img key={card.lead.item.id} src={facts?.logo ? sized(facts.logo, 560, "logo") : null} fallback={<b>{card.lead.item.title}</b>} /></div>
    <h2>{words.moment(card)}</h2>
    <p>{words.details(card)}</p>
    <div className="cal-notes">{notes}</div>
  </div>;
}

// The whole schedule of one channel beside the picture (Android's FullscreenGuideOverlay.kt): what
// was on and can be watched again, what is on, and what comes, with the days to jump between.
import { useEffect, useMemo, useRef, useState, type CSSProperties } from "react";
import { loadXtreamCatchup } from "@/lib/iptv";
import type { IptvChannel, IptvProgram } from "@/lib/types";
import { F, focusElement, glideTo, Overlay } from "~/ui/focus";
import { Icon, useAccent, useDate, useNow, useT } from "~/ui/kit";
import { traitsOf } from "./category";
import { startsIn } from "./Guide";
import { canReplay, programmes, rangeText } from "./model";
import { Logo } from "./Search";
import type { Live } from "./useLive";

const DAY = 86_400_000;
type State = "replay" | "past" | "live" | "future";
interface Item { program: IptvProgram; state: State; day: string }
const keyOf = (program: IptvProgram) => `${program.startUtcMillis}:${program.endUtcMillis}:${program.title}`;

export function ChannelGuide({ live, channel, replay, onPick, onInfo, onZap, onClose }: { live: Live; channel: IptvChannel; replay: IptvProgram | null; onPick: (program: IptvProgram) => void; onInfo: (program: IptvProgram) => void; onZap: () => void; onClose: () => void }) {
  const t = useT();
  const accent = useAccent();
  const day = useDate();
  const now = useNow(30_000);
  const guide = live.guide[channel.id];
  const [archive, setArchive] = useState<IptvProgram[]>([]);
  useEffect(() => {
    let open = true;
    live.want([channel]);
    setArchive([]);
    if (channel.catchupType !== "none") void loadXtreamCatchup(live.settings.iptvPlaylists, channel).then((found) => { if (open) setArchive(found.map((program) => ({ ...program, catchupAvailable: program.catchupAvailable ?? program.hasArchive }))); }).catch(() => undefined);
    return () => { open = false; };
  }, [channel.id]); // eslint-disable-line react-hooks/exhaustive-deps

  const items = useMemo<Item[]>(() => {
    const oldest = now - (channel.catchupDays || 3) * DAY, seen = new Set<string>();
    const known = programmes(guide, oldest, Infinity);
    // Two sources of the same schedule: what the guide has wins over the archive's own list.
    const extra = archive.filter((program) => program.endUtcMillis >= oldest && !known.some((own) => own.startUtcMillis < program.endUtcMillis - 60_000 && own.endUtcMillis > program.startUtcMillis + 60_000));
    return [...known, ...extra].filter((program) => !seen.has(keyOf(program)) && Boolean(seen.add(keyOf(program)))).sort((a, b) => a.startUtcMillis - b.startUtcMillis)
      .map((program) => ({ program, day: new Date(program.startUtcMillis).toDateString(), state: program.endUtcMillis <= now ? canReplay(channel, program, now) ? "replay" : "past" : program.startUtcMillis <= now ? "live" : "future" }));
  }, [guide, archive, channel, now]);
  const days = useMemo(() => items.reduce<Array<{ day: string; first: number }>>((all, item, index) => { if (all[all.length - 1]?.day !== item.day) all.push({ day: item.day, first: index }); return all; }, []), [items]);
  const anchor = useMemo(() => {
    const chosen = replay ? items.findIndex(({ program }) => keyOf(program) === keyOf(replay)) : -1;
    if (chosen >= 0) return chosen;
    const on = items.findIndex(({ state }) => state === "live");
    if (on >= 0) return on;
    const next = items.findIndex(({ program }) => program.startUtcMillis > now);
    return next >= 0 ? next : Math.max(0, items.length - 1);
  }, [items, replay, now]);

  const list = useRef<HTMLDivElement>(null), rail = useRef<HTMLDivElement>(null), hold = useRef<HTMLDivElement>(null);
  const rowAt = (index: number) => list.current?.children[index] as HTMLElement | undefined;
  const scrollTo = (index: number, instant = true) => { const row = rowAt(index); if (row && list.current) glideTo(list.current, { y: row.offsetTop }, instant); };
  const placed = useRef(false);
  useEffect(() => {
    // The list opens on what is on; schedules that come in later leave the cursor where it is.
    if (!items.length || placed.current) { if (!items.length) focusElement(hold.current); return; }
    placed.current = true;
    scrollTo(Math.max(0, anchor - 1));
    focusElement(rowAt(anchor), true);
  }, [items.length > 0]); // eslint-disable-line react-hooks/exhaustive-deps

  const [top, setTop] = useState(0);
  const inView = Math.max(0, days.reduce((found, entry, index) => entry.first <= top ? index : found, 0));
  const onScroll = () => {
    const box = list.current;
    if (!box) return;
    let first = 0;
    for (let low = 0, high = box.children.length - 1; low <= high;) { const middle = (low + high) >> 1, row = box.children[middle] as HTMLElement; if (row.offsetTop + row.offsetHeight > box.scrollTop + 1) { first = middle; high = middle - 1; } else low = middle + 1; }
    setTop(first);
  };
  const jump = (index: number, enterList: boolean) => {
    if (!enterList && index === inView) return;
    const { first } = days[index], end = days[index + 1]?.first ?? items.length;
    const goal = enterList && anchor >= first && anchor < end ? anchor : first;
    scrollTo(goal === first ? goal : Math.max(0, goal - 1), !enterList ? false : true);
    if (enterList) focusElement(rowAt(goal), true);
  };
  const dayName = (at: number, long: boolean) => {
    const from = new Date(now).setHours(0, 0, 0, 0), own = new Date(at).setHours(0, 0, 0, 0), apart = Math.round((own - from) / DAY);
    return apart === 0 ? t("Today") : apart === -1 ? t("Yesterday") : apart === 1 ? t("Tomorrow") : `${day(at, { weekday: "short" })}${long ? ` ${day(at, { day: "numeric" })} ${day(at, { month: "short" })}` : ""}`;
  };
  const catchup = (channel.catchupDays ?? 0) > 0 || Boolean(channel.catchupSource) || Boolean(channel.catchupType && channel.catchupType !== "none") || /\/(timeshift|live)\//i.test(channel.streamUrl);
  const count = (...states: State[]) => items.filter(({ state }) => states.includes(state)).length;
  const quality = traitsOf(channel).quality, number = live.numbers.get(channel.id);
  return <Overlay className="chg" onClose={onClose}>
    <aside style={{ "--a13": `${accent}21`, "--a18": `${accent}2e`, "--a22": `${accent}38`, "--a60": `${accent}99` } as CSSProperties}>
      <header><Logo channel={channel} className="chg-logo" /><div><h3>{channel.name}</h3><p>{number && <em>{t("CH %1$d", number)}</em>}{quality && <em>{quality}</em>}{catchup && <em className="is-accent">{t("Catchup")}</em>}</p></div></header>
      <div className="chg-counts">
        <span className={catchup ? "is-accent" : ""}>{t("Aired")}<b>{count("replay", "past")}</b></span><span className="is-red">{t("Live")}<b>{Math.min(1, count("live"))}</b></span><span>{t("Later")}<b>{count("future")}</b></span>
      </div>
      <div className="chg-body">
        {days.length > 1 && <div ref={rail} className="chg-days" data-scroll="y" data-edge="12" data-group="" data-lock="y">
          {days.map((entry, index) => { const at = items[entry.first].program.startUtcMillis; return <F key={entry.day} className={`chg-day ${index === inView ? "is-chosen" : ""}`} onFocus={() => jump(index, false)} onKey={(press) => {
            if (press.key === "right" || press.key === "ok") { jump(index, true); return true; }
            if (press.key === "left") { onZap(); return true; }
            return false;
          }}><b>{dayName(at, false)}</b><small>{day(at, { day: "numeric" })} {day(at, { month: "short" })}</small></F>; })}
        </div>}
        {items.length ? <div ref={list} className="chg-list" data-scroll="y" data-edge="16" data-group="" data-lock="y" onScroll={onScroll}>
          {items.map(({ program, state }) => {
            const chosen = state === "live" ? !replay : Boolean(replay && keyOf(replay) === keyOf(program));
            return <F key={keyOf(program)} className={`chg-row is-${state} ${chosen ? "is-chosen" : ""}`} onOk={() => { if (state === "replay" || state === "live") onPick(program); }} onLong={() => onInfo(program)} onKey={(press) => {
              if (press.key !== "left") return false;
              if (days.length > 1) focusElement(rail.current?.children[inView]); else onZap();
              return true;
            }}>
              <span className="chg-when"><b>{dayName(program.startUtcMillis, true)}</b><small>{rangeText(program.startUtcMillis, program.endUtcMillis)}</small></span>
              <span className="chg-icon"><Icon name={state === "live" ? "play" : state === "future" ? "schedule" : "replay"} size={20} /></span>
              <span className="chg-text"><em>{state === "live" ? t("LIVE") : state === "future" ? startsIn(t, program.startUtcMillis, now) : t("AIRED")}</em><b>{program.title}</b>{program.description?.trim() && <small>{program.description}</small>}
                {state === "live" && <i><i style={{ width: `${Math.min(1, (now - program.startUtcMillis) / (program.endUtcMillis - program.startUtcMillis)) * 100}%` }} /></i>}</span>
            </F>;
          })}
        </div> : <F className="chg-none" elementRef={hold} onKey={(press) => { if (press.key !== "left") return false; onZap(); return true; }}>{t(catchup ? "No guide timeline is available yet." : "No programme timeline is available for this channel.")}</F>}
      </div>
    </aside>
  </Overlay>;
}

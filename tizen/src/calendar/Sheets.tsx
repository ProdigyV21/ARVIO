// The small panels of the calendar (Android's CalendarFilterDialog.kt and CalendarTvUi.kt).
import type { ReactNode } from "react";
import { createPortal } from "react-dom";
import type { MediaType } from "@/lib/types";
import { F, Overlay } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, useT } from "~/ui/kit";
import type { Card, Release } from "./agenda";
import { isLive, type Airing, type OnTv } from "./onTv";
import { SOURCES, type Calendar } from "./useCalendar";
import type { Words } from "./words";

/** Over the whole screen: the page below may stand a little higher or lower. */
const Layer = ({ onClose, children }: { onClose: () => void; children: ReactNode }) => createPortal(<Overlay className="cal-dim" onClose={onClose}>{children}</Overlay>, document.querySelector(".lib-page")!);
const Sheet = ({ title, onClose, children }: { title: string; onClose: () => void; children: ReactNode }) =>
  <Layer onClose={onClose}><div className="cal-sheet" data-scroll="y"><h2>{title}</h2>{children}</div></Layer>;
const Row = ({ label, icon, checked = false, trailing, auto, onOk }: { label: string; icon?: IconName; checked?: boolean; trailing?: string | number; auto?: boolean; onOk: () => void }) =>
  <F className="cal-row" auto={auto} onOk={onOk}>{icon && <Icon name={icon} size={20} />}<span className="grow">{label}</span>{trailing !== undefined && <small>{trailing}</small>}<i>{checked && <Icon name="checkO" size={18} />}</i></F>;

const TYPES: Array<{ type: MediaType | null; label: string }> = [{ type: null, label: "Everything" }, { type: "tv", label: "Series" }, { type: "movie", label: "Movies" }];
/** Series or films, and which list they come from. */
export function FilterSheet({ calendar, onClose }: { calendar: Calendar; onClose: () => void }) {
  const t = useT();
  return <Sheet title={t("Filter")} onClose={onClose}>
    <h4>{t("Show")}</h4>
    {TYPES.map(({ type, label }) => <Row key={label} label={t(label)} checked={calendar.type === type} auto={calendar.type === type} onOk={() => { calendar.choose({ type }); onClose(); }} />)}
    <h4>{t("Lists")}</h4>
    {calendar.sources.map((id) => <Row key={id} label={t(SOURCES[id].label)} icon={SOURCES[id].icon} checked={calendar.source === id} trailing={calendar.counts[id]} onOk={() => { calendar.choose({ source: id }); onClose(); }} />)}
  </Sheet>;
}

export function CardSheet({ card, followed, onTv, onRemind, onPlay, onOpen, onClose }: { card: Card; followed: boolean; onTv: (() => void) | null; onRemind: () => void; onPlay: () => void; onOpen: () => void; onClose: () => void }) {
  const t = useT(), series = card.lead.item.mediaType === "tv", remind = series || !card.outNow, title = card.lead.item.title;
  const then = (action: () => void) => () => { onClose(); action(); };
  return <Sheet title={title} onClose={onClose}>
    {remind && <Row label={t(followed ? "Reminder on" : series ? "Remind me of every new episode" : "Remind me when it is out")} icon={followed ? "notifications" : "notificationsO"} checked={followed} auto onOk={then(onRemind)} />}
    {remind && <p className="cal-hint">{t("On a TV, reminders show while ARVIO is open.")}</p>}
    {onTv && <Row label={t("%1$s on TV", title)} icon="liveTvO" onOk={then(onTv)} />}
    {card.outNow && <Row label={t("Play")} icon="play" auto={!remind} onOk={then(onPlay)} />}
    <Row label={t("Open")} icon="infoO" onOk={then(onOpen)} />
  </Sheet>;
}

/** "On TV · Tue 21:00 · Channel", or "On now · Channel". */
export function useAiringLabel(words: Words, today: string) {
  const t = useT();
  return (airing: Airing, now: number) => {
    if (isLive(airing, now)) return t("On now · %1$s", airing.name);
    const at = airing.program.startUtcMillis, day = new Date(at).toDateString() === new Date(`${today}T12:00:00`).toDateString() ? "" : `${words.weekShort(at)} `;
    return t("On TV · %1$s", `${day}${words.clock(at)} · ${airing.name}`);
  };
}

/** Every showing of one release in the guide, with Remind me and Watch. */
export function OnTvSheet({ release, airings, onTv, words, now, onClose }: { release: Release; airings: Airing[]; onTv: OnTv; words: Words; now: number; onClose: () => void }) {
  const t = useT();
  return <Layer onClose={onClose}><div className="cal-tv" data-scroll="y">
    <h2>{t("%1$s on TV", release.item.title)}</h2>
    <p>{t("From your Live TV guide. With a reminder on, ARVIO switches to the channel when it starts. ARVIO has to be open.")}</p>
    {airings.map((airing, index) => {
      const { program, channels } = airing, live = isLive(airing, now), reminded = onTv.isReminded(airing), others = channels.length - 1;
      const day = new Date(program.startUtcMillis).toDateString() === new Date(now).toDateString() ? t("Today") : words.shortDay(program.startUtcMillis);
      return <div key={`${program.startUtcMillis}${program.title}`} className="cal-airing">
        <div className="cal-airing-when">{live && <u />}<b>{`${day} · ${words.clock(program.startUtcMillis)} – ${words.clock(program.endUtcMillis)}`}</b>{airing.sameEpisode && <em>{t("This episode")}</em>}</div>
        <span>{airing.name}{others > 0 && `  ${t("+%1$d channels", others)}`}</span>
        {program.title.toLowerCase() !== release.item.title.toLowerCase() && <small>{program.title}</small>}
        <div className="cal-airing-row">{live ? <F className="cal-button is-main" auto={!index} onOk={() => { onClose(); onTv.watch(airing); }}><Icon name="liveTvO" size={16} />{t("Watch now")}</F> : <>
          <F className={`cal-button ${reminded ? "" : "is-main"}`} auto={!index} onOk={() => onTv.toggle(release, airing)}><Icon name={reminded ? "bellO" : "notificationsO"} size={16} />{t(reminded ? "Reminder on" : "Remind me")}</F>
          <F className="cal-button" onOk={() => { onClose(); onTv.watch(airing); }}><Icon name="liveTvO" size={16} />{t("Open channel")}</F></>}</div>
      </div>;
    })}
  </div></Layer>;
}

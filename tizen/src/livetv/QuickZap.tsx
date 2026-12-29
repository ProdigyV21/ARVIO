// The channel list over the picture (Android's QuickZapOverlay.kt): a wheel of channels, with the
// groups to its left.
import { useEffect, useMemo, useRef, useState } from "react";
import type { IptvChannel } from "@/lib/types";
import { F, Overlay } from "~/ui/focus";
import { Icon, useNow, useT } from "~/ui/kit";
import { categoryLabel } from "./Categories";
import type { Category, Tree } from "./category";
import { clockText, rangeText } from "./model";
import { Logo } from "./Search";
import type { Live } from "./useLive";

function categoriesOf(tree: Tree): Category[] {
  const list: Category[] = [];
  const add = (entry: Category) => { if (entry.count > 0 && !list.some(({ id }) => id === entry.id)) list.push(entry); };
  for (const entry of tree.top) {
    if (entry.count > 0 || entry.id === "all") list.push(entry);
    if (entry.id === "all") for (const child of entry.children ?? []) { add(child); child.children?.forEach(add); }
  }
  return list;
}

export function QuickZap({ live, playing, category, onCategory, onPick, onGuide, onClose }: { live: Live; playing: IptvChannel; category: string; onCategory: (id: string) => void; onPick: (channel: IptvChannel) => void; onGuide: (channel: IptvChannel) => void; onClose: () => void }) {
  const t = useT();
  const now = useNow(30_000);
  const channels = live.shown;
  const categories = useMemo(() => categoriesOf(live.tree), [live.tree]);
  const group = Math.max(0, categories.findIndex((entry) => entry.id === category));
  const [onGroups, setOnGroups] = useState(false);
  const before = useRef(category);
  // A new list starts at the playing channel, or at its first one.
  const start = Math.max(0, channels.findIndex((channel) => channel.id === playing.id));
  const [cursor, setCursor] = useState({ list: category, at: start });
  const at = cursor.list === category ? Math.min(cursor.at, Math.max(0, channels.length - 1)) : start;
  const wheel = useRef<HTMLDivElement>(null);
  const slide = (down: boolean) => { wheel.current?.animate([{ transform: `translateY(${down ? 36 : -36}px)` }, { transform: "none" }], { duration: 150, easing: "cubic-bezier(.4, 0, .2, 1)" }); };
  useEffect(() => {
    const timer = window.setTimeout(() => { if (channels.length) live.want([-3, -2, -1, 0, 1, 2, 3, 4].map((offset) => channels[(at + offset + channels.length * 4) % channels.length])); }, 250);
    return () => window.clearTimeout(timer);
  }, [at, channels]); // eslint-disable-line react-hooks/exhaustive-deps
  const step = (by: 1 | -1) => {
    if (onGroups) { if (categories.length) onCategory(categories[(group + by + categories.length) % categories.length].id); return; }
    if (channels.length) { setCursor({ list: category, at: (at + by + channels.length) % channels.length }); slide(by > 0); }
  };
  const leaveGroups = () => { onCategory(before.current); setOnGroups(false); };
  const rows = channels.length ? [-3, -2, -1, 0, 1, 2, 3, 4].map((offset) => ({ offset, channel: channels[(at + offset + channels.length * 10) % channels.length] })) : [];
  const names = categories.length ? [-3, -2, -1, 0, 1, 2, 3].map((offset) => ({ offset, entry: categories[(group + offset + categories.length * 10) % categories.length] })) : [];
  return <Overlay className="zap" onClose={onGroups ? leaveGroups : onClose}>
    <F className="zap-keys" auto onKey={(press) => {
      switch (press.key) {
        case "up": step(-1); return true;
        case "down": step(1); return true;
        case "left": if (onGroups) leaveGroups(); else { before.current = category; setOnGroups(true); } return true;
        case "right": if (onGroups) setOnGroups(false); else if (channels[at]) onGuide(channels[at]); return true;
        case "ok": if (onGroups) setOnGroups(false); else if (channels[at]) onPick(channels[at]); return true;
        case "okLong": return false;
        default: return press.key !== "back";
      }
    }} />
    <header>
      <span className={onGroups ? "is-accent" : ""}>{onGroups ? t("Select Group").toUpperCase() : `< ${t("Channel Groups").toUpperCase()}`}</span>
      <h3>{(categories[group] ? categoryLabel(categories[group], t) : t("All Channels")).toUpperCase()}</h3>
      <span>{t("Channel Guide").toUpperCase()} &gt;</span>
    </header>
    <div className={`zap-groups ${onGroups ? "is-on" : ""}`}>
      {names.map(({ offset, entry }) => offset ? <p key={offset}>{categoryLabel(entry, t)}</p>
        : <div key={offset}>{onGroups && <span><Icon name="keyUp" size={10} /><Icon name="keyDown" size={10} /></span>}<b>{categoryLabel(entry, t)}</b></div>)}
    </div>
    <div className={`zap-channels ${onGroups ? "" : "is-on"}`}><div ref={wheel}>
      {!rows.length && <p className="zap-none">{t("No channels in this group")}</p>}
      {rows.map(({ offset, channel }) => {
        const guide = live.guide[channel.id], program = guide?.now && guide.now.endUtcMillis > now ? guide.now : guide?.next && guide.next.startUtcMillis <= now ? guide.next : undefined, next = program === guide?.now ? guide?.next : undefined;
        const number = live.numbers.get(channel.id), plays = channel.id === playing.id;
        return offset ? <div key={offset} className="zap-row"><small className={plays ? "is-playing" : ""}>{number}</small><Logo channel={channel} className="zap-logo" /><b>{channel.name}</b><span>{program?.title}</span>{plays && <i />}</div>
          : <div key={offset} className="zap-row is-chosen">
            <small>{!onGroups && <Icon name="keyUp" size={16} />}{number}{!onGroups && <Icon name="keyDown" size={16} />}</small>
            <Logo channel={channel} className="zap-logo is-big" />
            <div>
              <p>{plays && <i />}<span>{channel.name}</span></p>
              <h4><b>{program?.title ?? channel.name}</b>{program && <time>{rangeText(program.startUtcMillis, program.endUtcMillis)}</time>}</h4>
              {program && <em><i style={{ width: `${Math.max(0, Math.min(1, (now - program.startUtcMillis) / (program.endUtcMillis - program.startUtcMillis))) * 100}%` }} /></em>}
              {next && <p className="zap-next">{clockText(next.startUtcMillis)}{"\u00a0\u00a0"}{next.title}</p>}
            </div>
          </div>;
      })}
    </div></div>
  </Overlay>;
}

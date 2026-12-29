// The player's subtitle and sound menu, and the small panel for the look of subtitles.
import { useLayoutEffect, useRef, type ReactNode } from "react";
import { subtitleLanguageLabel } from "@/lib/playerSubtitles";
import { Icon, useT } from "~/ui/kit";
import type { MediaTrack } from "./engine";
import { channelName, codecName, type Choice, type Group } from "./tracks";

/** A list that keeps the row in focus at the top, as far as its length allows. */
function Rows({ at, gap, children }: { at: number; gap: number; children: ReactNode }) {
  const list = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const inner = list.current!;
    const row = inner.children[Math.max(0, at)] as HTMLElement | undefined;
    const most = Math.max(0, inner.scrollHeight - inner.parentElement!.clientHeight);
    inner.style.transform = `translate3d(0,${-Math.min(row ? row.offsetTop : 0, most)}px,0)`;
  });
  return <div className="menu-rows"><div ref={list} className={gap === 4 ? "is-loose" : ""}>{children}</div></div>;
}

function Track({ label, badge, detail, chosen, on }: { label: string; badge?: string; detail?: string; chosen: boolean; on: boolean }) {
  return <div className={`track ${on ? "is-on" : ""}`}><div><b>{label}</b>{badge && <small>{badge}</small>}{detail && <em>{detail}</em>}</div>{chosen && <Icon name="check" size={18} />}</div>;
}

export interface MenuState { tab: 0 | 1; side: 0 | 1; language: number; track: number; audio: number }
/** Extra first rows of the person's own language: best match and AI translation. */
export interface Extra { key: "match" | "ai"; label: string; badge: string; detail?: string; chosen: boolean }

export function TrackMenu({ menu, groups, extras, chosen, source, audio, audioAt }: { menu: MenuState; groups: Group[]; extras: (group: Group) => Extra[]; chosen: Choice | null; source: string; audio: MediaTrack[]; audioAt: number }) {
  const t = useT();
  const group = groups[menu.language - 1];
  const extra = group ? extras(group) : [];
  return <div className="track-scrim"><div className="track-menu">
    <div className="track-tabs">{[t("Subtitles"), t("Audio")].map((name, index) => <span key={index} className={menu.tab === index ? "is-chosen" : ""}>{name}</span>)}</div>
    {source && <p className="track-source">{source}</p>}
    <div className="track-body">
      {menu.tab === 0 ? <>
        <div className="track-languages"><Rows at={menu.language} gap={2}>
          <Language name={t("Off")} count={0} on={menu.side === 0 && menu.language === 0} open={menu.language === 0} chosen={!chosen} />
          {groups.map((entry, index) => <Language key={entry.name} name={t(entry.name)} count={entry.choices.length} on={menu.side === 0 && menu.language === index + 1} open={menu.language === index + 1} chosen={entry.choices.includes(chosen!)} />)}
        </Rows></div>
        <i className="track-line" />
        {group ? <Rows at={menu.side ? menu.track : 0} gap={2}>
          {extra.map((entry, index) => <Track key={entry.key} label={entry.label} badge={entry.badge} detail={entry.detail} chosen={entry.chosen} on={menu.side === 1 && menu.track === index} />)}
          {group.choices.map((choice, index) => {
            const named = choice.built !== null && choice.label && choice.label.toLowerCase() !== choice.group.toLowerCase() ? `${t(choice.group)} — ${choice.label}` : t(choice.group);
            const forced = choice.forced ? t("Forced") : "";
            return <Track key={choice.key} label={choice.built === null && choice.score > 0 ? `${named} (${choice.score}%)` : named} badge={[choice.built !== null ? t("Built-in") : choice.provider, forced].filter(Boolean).join(" · ")} detail={choice.detail} chosen={choice.key === chosen?.key} on={menu.side === 1 && menu.track === index + extra.length} />;
          })}
        </Rows> : <p className="track-off">{t("Subtitles Off")}</p>}
      </> : audio.length ? <Rows at={menu.audio} gap={4}>
        {audio.map((track, index) => <Track key={track.id} label={track.label || (track.language ? t(subtitleLanguageLabel(track.language)) : t("Track %1$d", index + 1))} badge={[codecName(track.codec, track.label), channelName(track.channels)].filter(Boolean).join(" • ")} chosen={index === audioAt} on={index === menu.audio} />)}
      </Rows> : <p className="track-none">{t("No audio tracks available")}</p>}
    </div>
    <p className="track-foot">{`${t("Subtitles")} • ${t("Back")} • ${t("Close")}`}</p>
  </div></div>;
}

function Language({ name, count, on, open, chosen }: { name: string; count: number; on: boolean; open: boolean; chosen: boolean }) {
  return <div className={`language ${on ? "is-on" : ""} ${open ? "is-open" : ""}`}><b>{name}</b>{count > 0 ? <span>{count}</span> : chosen ? <Icon name="check" size={14} /> : null}</div>;
}

export function LookPanel({ row, delay, size, vertical, second, accent }: { row: number; delay: number; size: number; vertical: number; second: string; accent: string }) {
  const t = useT();
  const ms = Math.abs(delay);
  const rows = [
    [t("Delay"), delay ? `${delay > 0 ? "+" : "-"}${Math.floor(ms / 1000)}.${Math.floor(ms % 1000 / 100)}s` : "0.0s"], [t("Size"), `${size}%`], [t("Vertical Position"), `${vertical}%`], [t("Subtitles in two languages"), second]
  ];
  return <div className="look-panel"><h3>{t("Subtitle Settings")}</h3>
    {rows.map(([label, value], index) => <div key={index} className={row === index ? "is-on" : ""}><small>{label}</small><p><i>−</i><b style={{ color: row === index ? accent : "#fff" }}>{value}</b><i>+</i></p></div>)}
  </div>;
}

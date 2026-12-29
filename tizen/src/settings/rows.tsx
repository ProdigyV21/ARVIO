// The rows of the settings pages (Android's SettingsRows.kt, SourceRows.kt).
import type { ReactNode } from "react";
import { createPortal } from "react-dom";
import type { TvHomeStyle } from "@/lib/types";
import { F } from "~/ui/focus";
import { Icon, useAccent, useT } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { HOME_STYLES, type Setting } from "./registry";

export const Switch = ({ on, small }: { on: boolean; small?: boolean }) => <span className={`set-switch ${on ? "is-on" : ""} ${small ? "is-small" : ""}`}><i /></span>;

/** One of the rows that stand together on a card. */
export function Row({ setting, onOk }: { setting: Setting; onOk: () => void }) {
  if (setting.id === 49) return <HomeStyleRow setting={setting} onOk={onOk} />;
  return <><F className={`set-row ${setting.dim ? "is-dim" : ""}`} data-setting={setting.id} onOk={onOk}>
    <span className="grow"><b>{setting.title}</b>{setting.about && <small>{setting.about}</small>}</span>
    {setting.on !== undefined ? <Switch on={setting.on} /> : setting.value !== null && <span className="set-value">
      {setting.color && <i style={{ background: setting.color }} />}
      {setting.value && <em>{setting.value}</em>}
      <Icon name="arrowRight" size={20} />
    </span>}
  </F>{setting.note && <p className="set-note">{setting.note}</p>}</>;
}

/** A row on its own card: accounts, device and the buttons above a list. */
export function Single({ id, icon, title, about, value, on, tone, busy, connected, dim, code, bar, onOk }: {
  id?: string | number; icon?: IconName; title: string; about?: ReactNode; value?: string | null; on?: boolean; tone?: "warn"; busy?: boolean; connected?: string; dim?: boolean; code?: ReactNode; bar?: number | null; onOk?: () => void;
}) {
  return <F className={`set-single ${dim ? "is-dim" : ""}`} data-setting={id ?? title} onOk={onOk}>
    {icon && <Icon name={icon} size={19} />}
    <span className="grow"><b>{title}</b>{about && <small className={tone === "warn" ? "is-warn" : ""}>{about}</small>}{bar !== undefined && bar !== null && <span className="set-bar"><i className={bar >= .9 ? "is-full" : bar >= .75 ? "is-high" : ""} style={{ width: `${Math.min(100, Math.max(0, bar * 100))}%` }} /></span>}{code}</span>
    {on !== undefined ? <Switch on={on} /> : busy ? <svg className="spinner" viewBox="0 0 48 48" width={48} height={48}><circle cx="24" cy="24" r="20" fill="none" stroke="currentColor" strokeWidth="4" strokeLinecap="round" strokeDasharray="88 126" /></svg>
      : connected ? <span className="set-connected"><i />{connected}</span>
        : value !== null && value !== undefined && <span className="set-value"><em>{value}</em></span>}
  </F>;
}

export type Tone = "good" | "attention" | "busy" | "off";
export interface State { tone: Tone; text: string; note?: string }
export const StateLine = ({ state }: { state: State }) => <span className={`src-state is-${state.tone}`}><i /><span>{state.text}</span>{state.note && <em>{state.note}</em>}</span>;

/** A TV list, server, add-on or row of Home, with how it is doing. */
export function SourceRow({ id, name, state, about, icon, held, badge, onOk }: { id: string; name: string; state?: State | null; about?: string; icon: ReactNode; held?: boolean; badge?: string; onOk: () => void }) {
  const t = useT();
  return <F className={`src-row ${held ? "is-held" : ""}`} data-setting={id} onOk={onOk}>
    <span className="src-icon">{icon}</span>
    <span className="grow"><b>{name}{badge && <u>{badge}</u>}</b>{held ? <small className="is-hint">{t("Press up or down to move it, OK when it is right")}</small> : state ? <StateLine state={state} /> : about ? <small>{about}</small> : null}</span>
    <Icon name={held ? "unfoldMore" : "arrowRight"} size={22} />
  </F>;
}

// Small drawings of the three Home styles: x, y, width, height of the screen, and what the block is.
type Block = [number, number, number, number, "line" | "title" | "card" | "focus" | "picture" | "banner"];
const row = (from: number, step: number, y: number, w: number, h: number, count: number, lit: boolean): Block[] => Array.from({ length: count }, (_, index) => [from + step * index, y, w, h, lit && index === 0 ? "focus" : "card"]);
const SKETCH: Record<TvHomeStyle, Block[]> = {
  classic: [[0, 0, 1, .62, "picture"], [.05, .24, .30, .08, "title"], [.05, .37, .40, .04, "line"], ...row(.05, .28, .68, .26, .25, 4, true)],
  cards: [[.05, .10, .90, .42, "banner"], [.05, .60, .30, .33, "focus"], ...row(.37, .14, .60, .12, .33, 5, false)],
  cards_hero: [[0, 0, 1, .85, "picture"], [.05, .14, .30, .09, "title"], [.05, .29, .43, .04, "line"], [.05, .37, .35, .04, "line"], [.05, .53, .36, .40, "focus"], ...row(.43, .16, .53, .14, .40, 4, false)]
};
function HomeStyleRow({ setting, onOk }: { setting: Setting; onOk: () => void }) {
  const t = useT(), chosen = HOME_STYLES.find(([value]) => value === setting.current) ?? HOME_STYLES[2];
  return <F className="set-row is-style" data-setting={setting.id} onOk={onOk}>
    <span className="grow"><b>{setting.title}</b><small>{t(chosen[2])}</small>
      <span className="style-sketches">{HOME_STYLES.map(([value, name]) => <span key={value} className={value === chosen[0] ? "is-chosen" : ""}>
        <span className="sketch">{SKETCH[value].map(([x, y, w, h, kind], index) => <i key={index} className={`is-${kind}`} style={{ left: `${x * 100}%`, top: `${y * 100}%`, width: `${w * 100}%`, height: `${h * 100}%` }} />)}</span>
        <em>{t(name)}</em>
      </span>)}</span>
    </span>
    <span className="set-value"><em>{setting.value}</em><Icon name="arrowRight" size={20} /></span>
  </F>;
}

/** Windows of a page stand over all of Settings, not inside the part that scrolls. */
export function Above({ children }: { children: ReactNode }) {
  const accent = useAccent();
  return createPortal(<div style={{ ["--accent" as string]: accent }}>{children}</div>, document.getElementById("app")!);
}

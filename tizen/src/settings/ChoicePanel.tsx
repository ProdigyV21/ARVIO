// The panel at the right with the values of a setting (Android's SettingChoicePanel.kt). The six
// settings of the subtitles share one, beside an example that follows the highlighted value.
import { useLayoutEffect, useMemo, useRef, useState } from "react";
import { useAppSelector } from "@/lib/store";
import { usePrefs } from "~/data/prefs";
import { lookOf, SubtitleText, type Look } from "~/player/subtitles";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import { LOOK, type Setting } from "./registry";

export function ChoicePanel({ setting, all, onClose }: { setting: Setting; all: Map<number, Setting>; onClose: () => void }) {
  const t = useT();
  const look = LOOK.includes(setting.id);
  const [open, setOpen] = useState(setting.id);
  const [lit, setLit] = useState<string | null>(setting.current ?? null);
  const list = useRef<HTMLDivElement>(null);
  const group = look ? LOOK.map((id) => all.get(id)!).filter(Boolean) : [all.get(setting.id) ?? setting];
  useLayoutEffect(() => {
    const own = list.current!;
    focusElement(own.querySelector<HTMLElement>(".is-chosen") ?? own.querySelector<HTMLElement>(".pick"), true);
  }, [open]);
  const pick = (from: Setting, value: string) => {
    if (value !== from.current) from.set?.(value);
    if (!look) onClose();
  };
  return <Overlay onClose={onClose} className={`panel-scrim ${look ? "has-example" : ""}`} onKey={({ key }) => key === "left" || key === "right" || key === "okLong"}>
    {look && <div className="panel-example"><h2>{t("Subtitle look")}</h2><Example open={open} value={lit} /></div>}
    <div className="panel">
      {!look && <header><h2>{setting.title}</h2>{setting.about && <p>{setting.about}</p>}</header>}
      <div ref={list} className="panel-list" data-scroll="y" data-edge="88" data-group="" data-lock="all">
        {group.map((item) => <div key={item.id}>
          {look && (item.id === open ? <div className="pick-head is-open">{item.title}</div>
            : <F className="pick-head" onOk={() => setOpen(item.id)} onFocus={() => setLit(null)}><span className="grow">{item.title}</span><em>{item.value}</em><Icon name="arrowDown" size={18} /></F>)}
          {item.id === open && item.options?.map((option) => {
            const chosen = option.value === item.current;
            return <F key={option.value} className={`pick ${chosen ? "is-chosen" : ""}`} onFocus={() => setLit(option.value)} onOk={() => pick(item, option.value)}>
              {option.color && <i style={{ background: option.color }} />}
              <span className="grow"><b>{option.label}</b>{option.about && <small>{option.about}</small>}</span>
              {chosen && <Icon name="check" size={20} />}
            </F>;
          })}
        </div>)}
      </div>
    </div>
  </Overlay>;
}

const SIZE: Record<string, number> = { Small: 80, Medium: 100, Large: 120, "Extra Large": 140 };
const PLACE: Record<string, number> = { Bottom: 2, Low: 8, Medium: 15, High: 25 };
const COLOR: Record<string, string> = { White: "#fff", Yellow: "#ff0", Green: "#0f0", Cyan: "#0ff" };
const OUTLINE: Record<string, string> = { Black: "#000", Gray: "#4a4a4a", Blue: "#0d3b8c", Red: "#9b1111", Yellow: "#ffd400", White: "#fff" };
function Example({ open, value }: { open: number; value: string | null }) {
  const t = useT();
  const settings = useAppSelector((state) => state.settings), prefs = usePrefs();
  const look = useMemo((): Look => {
    const now = lookOf(settings, prefs);
    if (value === null) return now;
    return open === 4 ? { ...now, size: SIZE[value] ?? now.size } : open === 5 ? { ...now, color: COLOR[value] ?? now.color } : open === 6 ? { ...now, vertical: PLACE[value] ?? now.vertical }
      : open === 7 ? { ...now, style: value } : open === 76 ? { ...now, outline: OUTLINE[value] ?? now.outline } : { ...now, font: value };
  }, [open, value, settings, prefs]);
  return <div className="example">
    <svg viewBox="0 0 160 90" preserveAspectRatio="none">
      <defs>
        <linearGradient id="evening" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stopColor="#1d2b4c" /><stop offset=".45" stopColor="#6a5c80" /><stop offset=".72" stopColor="#d08a68" /><stop offset="1" stopColor="#8a5648" /></linearGradient>
        <radialGradient id="sun"><stop offset="0" stopColor="#ffd08a" /><stop offset="1" stopColor="#ffd08a" stopOpacity="0" /></radialGradient>
      </defs>
      <rect width="160" height="90" fill="url(#evening)" /><circle cx="115.2" cy="49.5" r="27.2" fill="url(#sun)" />
      <path fill="#2b2a3e" d="M0 90V73.8L22.4 61.2 48 72 73.6 54 99.2 69.3 126.4 58.5 160 73.8V90z" /><path fill="#10151f" d="M0 90V83.7L35.2 73.8 68.8 82.8 105.6 72 160 84.6V90z" />
    </svg>
    <div className="example-screen"><SubtitleText lines={[t("This is how your\nsubtitles will look")]} look={look} /></div>
  </div>;
}

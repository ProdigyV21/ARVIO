// A list of things to do over the page; OK picks one, Back closes it (Android's TvChoiceDialog).
// And the pages' big round button (TvPillButton).
import type { IconName } from "./icons";
import { F, Overlay } from "./focus";
import { isPale, textOn } from "~/music/cover";
import { Icon, useAccent } from "./kit";

export interface Pick { label: string; icon?: IconName; run: () => void }
export function Choices({ title, text, items, onClose, stay = false }: { title?: string | null; text?: string; items: Pick[]; onClose: () => void; stay?: boolean }) {
  return <Overlay onClose={onClose} className="dim" onKey={(press) => press.key === "okLong"}>
    <div className="choices">
      {title && <h2>{title}</h2>}{text && <p>{text}</p>}
      <div className="choices-list" data-scroll="y" data-edge="4" data-group="" data-lock="all">
        {items.map((item, index) => <F key={`${index}${item.label}`} className="choice" auto={index === 0} onOk={() => { if (!stay) onClose(); item.run(); }}>{item.icon && <Icon name={item.icon} size={22} />}<span>{item.label}</span></F>)}
      </div>
    </div>
  </Overlay>;
}

export function Pill({ label, icon, filled = false, off = false, onOk, auto, className = "", elementRef }: { label: string; icon: IconName; filled?: boolean; off?: boolean; onOk: () => void; auto?: boolean; className?: string; elementRef?: (element: HTMLDivElement | null) => void }) {
  const accent = useAccent();
  return <F className={`big-pill ${filled ? "is-filled" : ""} ${off ? "is-off" : ""} ${isPale(accent) ? "" : "has-accent"} ${className}`} style={{ ["--accent" as string]: accent, ["--on-accent" as string]: textOn(accent) }} off={off} auto={auto} onOk={onOk} elementRef={elementRef}><Icon name={icon} size={22} /><span>{label}</span></F>;
}

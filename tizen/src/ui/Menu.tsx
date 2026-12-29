// The menu of an episode, a season or a title (Android's ContextMenu.kt).
import { F, Overlay } from "./focus";
import { Icon } from "./kit";
import type { IconName } from "./icons";

export interface MenuItem { label: string; icon: IconName; run: () => void; color?: string }
export function Menu({ title, text, items, onClose }: { title: string; text?: string; items: MenuItem[]; onClose: () => void }) {
  return <Overlay onClose={onClose} className="context-menu" onKey={(press) => press.key === "menu" || press.key === "okLong"}>
    <div className="context-card">
      <h2>{title}</h2>{text && <p>{text}</p>}<hr />
      <div data-group="" data-lock="all" className="context-rows">{items.map((item, index) => <F key={item.label} className="context-row" auto={index === 0} onOk={() => { onClose(); item.run(); }}><Icon name={item.icon} size={24} color={item.color} /><span>{item.label}</span></F>)}</div>
    </div>
  </Overlay>;
}

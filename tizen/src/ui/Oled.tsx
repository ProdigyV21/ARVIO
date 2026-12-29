// The small flat button of Android's Library and News dialogs (OledControl).
import type { IconName } from "./icons";
import { F } from "./focus";
import { Icon, useAccent } from "./kit";

export const isLight = (color: string) => { const part = (at: number) => (parseInt(color.slice(at, at + 2), 16) / 255) ** 2.2; return 0.2126 * part(1) + 0.7152 * part(3) + 0.0722 * part(5) > 0.4; };
export function Oled({ label, chosen = false, compact = false, icon, trailing, auto, start, onOk }: { label: string; chosen?: boolean; compact?: boolean; icon?: IconName; trailing?: IconName; auto?: boolean; start?: boolean; onOk: () => void }) {
  const accent = useAccent();
  return <F className={`oled ${chosen ? "is-chosen" : ""} ${compact ? "is-compact" : ""}`} auto={auto} start={start} onOk={onOk} style={{ ["--accent" as string]: accent, ["--on-accent" as string]: isLight(accent) ? "#000" : "#fff" }}>
    {icon && <Icon name={icon} size={18} />}<span>{label}</span>{trailing && <Icon name={trailing} size={18} />}
  </F>;
}

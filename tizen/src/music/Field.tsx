// A line to type in, with its name on the border (Android's OutlinedTextField in TvMusicScreen.kt).
import { useEffect, useRef } from "react";
import { F, type KeyHandler } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, useStable } from "~/ui/kit";

export function Field({ value, onChange, label, placeholder, icon, password = false, onDone, onKey, auto, typing = false }: {
  value: string; onChange: (value: string) => void; label?: string; placeholder?: string; icon?: IconName; password?: boolean; onDone?: (value: string) => void; onKey?: KeyHandler; auto?: boolean; /** Opens the keyboard by itself. */ typing?: boolean;
}) {
  const input = useRef<HTMLInputElement>(null);
  const left = useStable((how: string) => { if (how === "imeDone" || how === "ok") onDone?.(input.current!.value); });
  useEffect(() => {
    const field = input.current!, leave = (event: Event) => left((event as CustomEvent<string>).detail);
    field.addEventListener("tv-leave", leave);
    const timer = typing ? window.setTimeout(() => field.focus(), 200) : 0;
    return () => { window.clearTimeout(timer); field.removeEventListener("tv-leave", leave); };
  }, [left, typing]);
  return <F className={`m-field ${value ? "has-value" : ""} ${label ? "has-label" : ""} ${icon ? "has-icon" : ""}`} auto={auto} onOk={() => input.current?.focus()} onKey={onKey}>
    {icon && <Icon name={icon} size={24} />}{label && <span>{label}</span>}
    <input ref={input} value={value} type={password ? "password" : "text"} placeholder={placeholder} spellCheck={false} autoComplete="off" tabIndex={-1} onChange={(event) => onChange(event.target.value)} />
  </F>;
}

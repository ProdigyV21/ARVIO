// The web app's settings blocks, drawn and worked like the Android TV settings: a row is one
// thing to land on, OK changes it, and lists open in a dialog.
import { createContext, useContext, useLayoutEffect, useRef, useState, type ReactNode } from "react";
import { useTranslation } from "@/lib/i18n";
import { F, type KeyHandler } from "~/ui/focus";
import { Icon, Picker } from "~/ui/kit";

export type SettingScope = "all" | "android" | "web" | "browser";
interface Control { ok?: () => void; key?: KeyHandler }
/** The row a control sits in; the first control of a row is worked through the row itself. */
const RowContext = createContext<{ claim: (id: object, control: Control) => boolean; drop: (id: object) => void } | null>(null);

function useControl(control: Control): boolean {
  const row = useContext(RowContext);
  const id = useRef({}).current;
  const [own, setOwn] = useState(true);
  useLayoutEffect(() => { setOwn(!row?.claim(id, control)); });
  useLayoutEffect(() => () => row?.drop(id), [row, id]);
  return own;
}
/** The control on its own, or as the value of its row. */
function Shell({ control, className, disabled, children }: { control: Control; className?: string; disabled?: boolean; children: ReactNode }) {
  const own = useControl(disabled ? {} : control);
  return own ? <F className={`st-alone ${className ?? ""}`} off={disabled} onOk={control.ok} onKey={control.key}>{children}</F> : <span className={`st-value ${className ?? ""}`}>{children}</span>;
}

export function ScopeBadge(_: { scope: SettingScope }) { return null; }

export function SectionHeader({ title, description, children }: { title: string; description?: ReactNode; children?: ReactNode }) {
  const t = useTranslation();
  return <header className="st-head"><h2>{t(title)}</h2>{description && <p>{typeof description === "string" ? t(description) : description}</p>}{children && <div className="st-head-actions" data-web="">{children}</div>}</header>;
}

export function Group({ title, description, children, footer }: { title?: string; description?: ReactNode; children: ReactNode; footer?: ReactNode }) {
  const t = useTranslation();
  return <section className="st-group">
    {title && <h3>{t(title)}</h3>}
    {description && <p className="st-group-text">{typeof description === "string" ? t(description) : description}</p>}
    <div className="st-card">{children}</div>
    {footer && <div className="st-foot" data-web="">{footer}</div>}
  </section>;
}

export function Row({ id, label, hint, children, stack, disabled }: { id?: string; label: string; hint?: ReactNode; scope?: SettingScope; children?: ReactNode; stack?: boolean; disabled?: boolean }) {
  const t = useTranslation();
  const first = useRef<object | null>(null);
  const control = useRef<Control>({});
  const [works, setWorks] = useState(false);
  const context = useRef({
    claim: (key: object, next: Control) => {
      if (first.current && first.current !== key) return false;
      first.current = key;
      control.current = next;
      setWorks(Boolean(next.ok || next.key));
      return true;
    },
    drop: (key: object) => { if (first.current === key) { first.current = null; control.current = {}; setWorks(false); } }
  }).current;
  const body = <>
    <span className="st-text"><b>{t(label)}</b>{hint && <small>{typeof hint === "string" ? t(hint) : hint}</small>}</span>
    {children !== undefined && children !== null && <RowContext.Provider value={context}><span className="st-control" data-web="">{children}</span></RowContext.Provider>}
  </>;
  const className = `st-row ${stack ? "is-stacked" : ""} ${disabled ? "is-disabled" : ""}`;
  // The same element either way: swapping it would mount the control again and again.
  return <F className={className} id={id ? `st-${id}` : undefined} data-setting={id} data-row="" off={disabled || !works} onOk={() => control.current.ok?.()} onKey={(press) => control.current.key?.(press)}>{body}</F>;
}

export function SettingAnchor({ id, children }: { id: string; children: ReactNode }) { return <div className="st-anchor" id={`st-${id}`} data-setting={id} data-web="">{children}</div>; }

export function Toggle({ value, onChange, disabled }: { value: boolean; onChange: (v: boolean) => void; disabled?: boolean; label?: string }) {
  return <Shell control={{ ok: () => onChange(!value) }} disabled={disabled}><span className={`switch ${value ? "is-on" : ""}`}><i /></span></Shell>;
}

export function Select<V extends string>({ value, options, onChange, disabled, translateLabels = true, label }: { value: V; options: Array<[V, string]>; onChange: (v: V) => void; disabled?: boolean; translateLabels?: boolean; label?: string }) {
  const t = useTranslation();
  const [open, setOpen] = useState(false);
  const name = (text: string) => translateLabels ? t(text) : text;
  return <>
    <Shell control={{ ok: () => setOpen(true) }} disabled={disabled}><em>{name(options.find(([option]) => option === value)?.[1] ?? value)}</em><Icon name="chevronRight" size={16} /></Shell>
    {open && <Picker title={t(label ?? "Choose option")} value={value} choices={options.map(([option, text]) => ({ value: option, label: name(text) }))} onPick={onChange} onClose={() => setOpen(false)} />}
  </>;
}
export function Segmented<V extends string>(props: { value: V; options: Array<[V, string]>; onChange: (v: V) => void; label: string; disabled?: boolean }) { return <Select {...props} />; }

export function Slider({ value, min, max, step = 1, onChange, format }: { value: number; min: number; max: number; step?: number; onChange: (v: number) => void; format?: (v: number) => string; label: string }) {
  const clamp = (next: number) => Math.min(max, Math.max(min, Math.round(next / step) * step));
  const current = clamp(Number.isFinite(value) ? value : min);
  const change = (by: number) => onChange(clamp(current + by));
  const key: KeyHandler = (press) => {
    if (press.key === "right") { change(step); return true; }
    if (press.key === "left" && current > min) { change(-step); return true; }
    return false;
  };
  return <Shell control={{ key, ok: () => onChange(current >= max ? min : clamp(current + step)) }} className="is-slider">
    <span className="slider"><i style={{ width: `${((current - min) / (max - min)) * 100}%` }} /></span><em>{format ? format(current) : String(current)}</em>
  </Shell>;
}

function Input({ value, onChange, placeholder, type, secret }: { value: string; onChange: (v: string) => void; placeholder?: string; type?: string; secret?: boolean }) {
  const t = useTranslation();
  const input = useRef<HTMLInputElement>(null);
  const [typing, setTyping] = useState(false);
  return <Shell control={{ ok: () => input.current?.focus() }} className="is-input">
    <input ref={input} data-plain="" value={value} type={secret && !typing ? "password" : type === "number" ? "number" : "text"} placeholder={placeholder ? t(placeholder) : ""} spellCheck={false} autoComplete="off" tabIndex={-1}
      onFocus={() => setTyping(true)} onBlur={() => setTyping(false)} onChange={(event) => onChange(secret ? event.target.value.trim() : event.target.value)} />
  </Shell>;
}
export function TextInput(props: { value: string; onChange: (v: string) => void; placeholder?: string; label: string; type?: "text" | "url" | "number"; inputMode?: string; wide?: boolean }) { return <Input {...props} />; }
export function SecretInput(props: { value: string; onChange: (v: string) => void; placeholder?: string; label: string }) { return <Input {...props} secret />; }

export function Swatches<V extends string>({ value, options, onChange, label }: { value: V | null; options: Array<[V, string, string]>; onChange: (v: V) => void; label: string }) {
  const t = useTranslation();
  const [open, setOpen] = useState(false);
  const chosen = options.find(([option]) => option === value);
  return <>
    <Shell control={{ ok: () => setOpen(true) }}><i className="swatch" style={{ background: chosen?.[2] }} /><em>{chosen ? t(chosen[1]) : ""}</em><Icon name="chevronRight" size={16} /></Shell>
    {open && <Picker title={t(label)} value={value ?? undefined} choices={options.map(([option, name]) => ({ value: option, label: t(name) }))} onPick={onChange} onClose={() => setOpen(false)} />}
  </>;
}

export function Status({ tone, children }: { tone: "ok" | "warn" | "off" | "busy"; children: ReactNode }) { return <span className={`st-status is-${tone}`}>{children}</span>; }
export function Empty({ children }: { children: ReactNode }) { return <p className="st-empty">{children}</p>; }
export function safeArray<V>(value: V[] | null | undefined): V[] { return Array.isArray(value) ? value : []; }
export function fallbackId(prefix: string, index: number, preferred?: string | null) { return preferred && String(preferred).trim() ? String(preferred) : `${prefix}-${index}`; }

// One page of a form over the whole screen: questions, fields, choices and buttons below each
// other (Android's SetupScreen.kt). Adding a list, a server or an add-on is a few of these;
// <InputPage> is the single page with fields and Save.
import { useEffect, useRef, useState } from "react";
import { Qr } from "~/profiles/CloudSignIn";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, Spinner, useT } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { Switch } from "./rows";

export interface SetupField { id: string; label: string; value: string; hint?: string; help?: string; number?: boolean; hidden?: boolean; multiline?: boolean; good?: boolean; onChange: (value: string) => void }
export interface SetupRow { id: string; title: string; value?: string; on?: boolean; onOk: () => void }
export interface SetupButton { id: string; text: string; main?: boolean; onOk: () => void }
export interface SetupPage {
  id: string;
  label?: string;
  /** Which step of `steps` this is; left out for a form of one page. */
  step?: number;
  steps?: number;
  title: string;
  about?: string;
  mood?: "busy" | "good" | "problem";
  cards?: Array<{ id: string; icon: IconName; title: string; about: string; onOk: () => void }>;
  facts?: Array<{ value: string; label: string }>;
  code?: string;
  waiting?: string;
  fields?: SetupField[];
  rows?: SetupRow[];
  buttons?: SetupButton[];
  note?: string;
  firstFocus?: string;
}

export function Setup({ page, onBack, level = 12 }: { page: SetupPage; onBack: () => void; level?: number }) {
  const root = useRef<HTMLDivElement>(null);
  const single = page.step === undefined;
  useEffect(() => {
    const own = root.current!;
    focusElement((page.firstFocus && own.querySelector<HTMLElement>(`[data-part="${page.firstFocus}"]`)) || own.querySelector<HTMLElement>("[data-f]"), true);
    // Only a new page moves the focus.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [page.id]);
  /** Done in a field goes on to the next one, with the keyboard; the last one goes to what is below. */
  const next = (at: number) => window.setTimeout(() => {
    const own = root.current;
    if (!own) return;
    const parts = Array.from(own.querySelectorAll<HTMLElement>("[data-f]")), fields = Array.from(own.querySelectorAll<HTMLElement>(".setup-field"));
    if (fields[at + 1]) { focusElement(fields[at + 1]); fields[at + 1].querySelector("input")?.focus(); }
    else focusElement(parts[parts.indexOf(fields[at]) + 1]);
  }, 0);
  return <Overlay onClose={onBack} className="setup" level={level}>
    <div ref={root} className="setup-body">
      <div className="setup-top">{!single && <span className="setup-dots">{Array.from({ length: page.steps ?? 3 }, (_, index) => <i key={index} className={`${index <= page.step! ? "is-done" : ""} ${index === page.step ? "is-now" : ""}`} />)}</span>}<span className="grow" /><small>{page.label}</small></div>
      <div className="setup-title">
        {page.mood === "busy" ? <Spinner size={24} /> : page.mood ? <span className={`setup-mood is-${page.mood}`}><Icon name={page.mood === "good" ? "check" : "priorityHigh"} size={18} /></span> : null}
        <h1>{page.title}</h1>
      </div>
      {page.about && <p className={`setup-about ${single ? "is-long" : ""}`}>{page.about}</p>}
      <div className="setup-main" data-scroll="y" data-edge="60">
        {page.cards && <div className="setup-cards" data-group="">{page.cards.map((card) => <F key={card.id} data-part={card.id} className="setup-card" onOk={card.onOk}><Icon name={card.icon} size={28} /><b>{card.title}</b><small>{card.about}</small></F>)}</div>}
        {page.code ? <div className="setup-code"><div className="setup-qr"><Qr text={page.code} /></div><div>
          {page.facts?.map((fact) => <p key={fact.label} className="setup-big"><small>{fact.label}</small><b>{fact.value}</b></p>)}
          {page.waiting && <p className="setup-wait"><Spinner size={18} /><span>{page.waiting}</span></p>}
        </div></div> : <>
          {Boolean(page.facts?.length) && <div className="setup-facts">{page.facts!.map((fact) => <span key={fact.label}><b>{fact.value}</b><small>{fact.label}</small></span>)}</div>}
          {page.waiting && <p className="setup-wait"><Spinner size={18} /><span>{page.waiting}</span></p>}
        </>}
        {page.fields?.map((field, index) => <Field key={field.id} field={field} onDone={() => next(index)} />)}
        {Boolean(page.rows?.length) && <div className="setup-rows">{page.rows!.map((row) => <F key={row.id} data-part={row.id} className="setup-row" onOk={row.onOk}>
          <span className="grow">{row.title}</span>{row.on !== undefined ? <Switch on={row.on} small /> : <><em>{row.value}</em><Icon name="arrowRight" size={20} /></>}
        </F>)}</div>}
      </div>
      {(Boolean(page.buttons?.length) || page.note) && <div className="setup-buttons" data-group="" data-keep="">
        {page.buttons?.map((button) => <F key={button.id} data-part={button.id} className={`setup-button ${button.main ? "is-main" : ""}`} start={button.main} onOk={button.onOk}><span>{button.text}</span></F>)}
        <small className="grow">{page.note}</small>
      </div>}
    </div>
  </Overlay>;
}

function Field({ field, onDone }: { field: SetupField; onDone: () => void }) {
  const input = useRef<HTMLInputElement | HTMLTextAreaElement>(null);
  const done = useRef(onDone);
  done.current = onDone;
  useEffect(() => {
    const own = input.current!;
    const leave = (event: Event) => { const key = (event as CustomEvent<string>).detail; if (key === "ok" || key === "imeDone") done.current(); };
    own.addEventListener("tv-leave", leave);
    return () => own.removeEventListener("tv-leave", leave);
  }, []);
  const common = { value: field.value, placeholder: field.hint, spellCheck: false, autoComplete: "off", tabIndex: -1, onChange: (event: { target: { value: string } }) => field.onChange(event.target.value) };
  return <div className="setup-part" data-row="">
    <small>{field.label}</small>{field.help && <small className="is-help">{field.help}</small>}
    <F className={`setup-field ${field.multiline ? "is-tall" : ""}`} data-part={field.id} onOk={() => input.current?.focus()}>
      {field.multiline ? <textarea ref={input as React.RefObject<HTMLTextAreaElement>} {...common} /> : <input ref={input as React.RefObject<HTMLInputElement>} {...common} type={field.hidden ? "password" : "text"} inputMode={field.number ? "numeric" : undefined} />}
      {field.good && <Icon name="check" size={18} />}
    </F>
  </div>;
}

/** Fields with Save; leaving with unsaved words asks first. */
export function InputPage({ title, about, fields, switches = [], problem, busy, save, onSave, onRemove, onClose, level }: {
  title: string; about?: string; fields: SetupField[]; switches?: Array<{ id: string; title: string; on: boolean; onChange: (on: boolean) => void }>; problem?: string | null; busy?: boolean; save?: string; onSave: () => void; onRemove?: () => void; onClose: () => void; level?: number;
}) {
  const t = useT();
  const typed = JSON.stringify([fields.map((field) => field.value), switches.map((item) => item.on)]);
  const opened = useRef(typed);
  const [leaving, setLeaving] = useState(false);
  const back = () => { if (leaving) setLeaving(false); else if (typed !== opened.current) setLeaving(true); else onClose(); };
  const page: SetupPage = leaving ? { id: "leave", title: t("Discard your changes?"), buttons: [{ id: "stay", text: t("Keep editing"), main: true, onOk: () => setLeaving(false) }, { id: "discard", text: t("Discard"), onOk: onClose }] }
    : busy ? { id: "busy", title, mood: "busy", buttons: [{ id: "cancel", text: t("Cancel"), onOk: onClose }] }
      : {
        id: "fields", title, mood: problem ? "problem" : undefined, about: problem || about, fields,
        rows: switches.map((item) => ({ id: item.id, title: item.title, on: item.on, onOk: () => item.onChange(!item.on) })),
        buttons: [{ id: "save", text: save ?? t("Save"), main: true, onOk: onSave }, ...(onRemove ? [{ id: "remove", text: t("Delete"), onOk: onRemove }] : [])]
      };
  return <Setup page={page} onBack={back} level={level} />;
}

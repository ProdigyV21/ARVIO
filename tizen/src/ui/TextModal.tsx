// Asks for one line of text over a black page (Android's TextInputModal).
import { useEffect, useRef, useState } from "react";
import { F, focusElement, Overlay } from "./focus";
import { useT } from "./kit";

export function TextModal({ title, hint = "", initial = "", password = false, numeric = false, onDone, onClose }: { title: string; hint?: string; initial?: string; password?: boolean; numeric?: boolean; onDone: (text: string) => void; onClose: () => void }) {
  const t = useT();
  const [text, setText] = useState(initial);
  const input = useRef<HTMLInputElement>(null), field = useRef<HTMLDivElement>(null);
  const done = (value = text) => { onClose(); onDone(value); };
  useEffect(() => {
    // The keyboard is there at once, as on Android.
    const timer = window.setTimeout(() => input.current?.focus(), 200);
    return () => window.clearTimeout(timer);
  }, []);
  useEffect(() => {
    const own = input.current!;
    const leave = (event: Event) => { const key = (event as CustomEvent<string>).detail; if (key === "ok" || key === "imeDone") done(own.value); };
    own.addEventListener("tv-leave", leave);
    return () => own.removeEventListener("tv-leave", leave);
  });
  return <Overlay onClose={onClose} className="text-modal" level={12}>
    <div className="text-modal-card">
      <h2>{title}</h2>
      <F className="text-modal-field" auto elementRef={field} onOk={() => input.current?.focus()}>
        <input ref={input} value={text} type={password ? "password" : "text"} inputMode={numeric ? "numeric" : undefined} placeholder={hint} spellCheck={false} autoComplete="off" tabIndex={-1} onChange={(event) => setText(event.target.value)} />
      </F>
      <div className="text-modal-buttons" data-group="">
        <F className="text-modal-button" onOk={onClose}>{t("Cancel").toUpperCase()}</F>
        <F className="text-modal-button is-primary" onOk={() => done()} onKey={(press) => press.key === "up" && focusElement(field.current)}>{t("Confirm").toUpperCase()}</F>
      </div>
    </div>
  </Overlay>;
}

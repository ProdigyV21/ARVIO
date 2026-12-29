// One line of text to type, over the whole screen (Android's TextInputModal.kt).
import { useEffect, useRef, useState } from "react";
import { F, Overlay } from "./focus";
import { useStable, useT } from "./kit";

export function TextModal({ title, value: start = "", hint = "", onDone, onClose, maxLength }: { title: string; value?: string; hint?: string; onDone: (value: string) => void; onClose: () => void; maxLength?: number }) {
  const t = useT();
  const [value, setValue] = useState(start);
  const input = useRef<HTMLInputElement>(null);
  const left = useStable((how: string) => { if (how === "imeDone" || how === "ok") onDone(input.current!.value); });
  useEffect(() => {
    const field = input.current!;
    const leave = (event: Event) => left((event as CustomEvent<string>).detail);
    field.addEventListener("tv-leave", leave);
    const timer = window.setTimeout(() => field.focus(), 200);
    return () => { window.clearTimeout(timer); field.removeEventListener("tv-leave", leave); };
  }, [left]);
  return <Overlay className="tmodal" onClose={onClose}>
    <div className="tmodal-box">
      <h2>{title}</h2>
      <F className="tmodal-field" auto onOk={() => input.current!.focus()}><input ref={input} value={value} placeholder={hint} maxLength={maxLength} spellCheck={false} autoComplete="off" tabIndex={-1} onChange={(event) => setValue(event.target.value)} /></F>
      <div className="tmodal-row"><F className="tmodal-button" onOk={onClose}>{t("Cancel").toUpperCase()}</F><F className="tmodal-button is-main" onOk={() => onDone(value)}>{t("Confirm").toUpperCase()}</F></div>
    </div>
  </Overlay>;
}

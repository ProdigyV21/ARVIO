import { useEffect, useState } from "react";
import { useAppPick } from "@/lib/store";
import { useT } from "./kit";

let show: ((text: string) => void) | null = null;
/** A short message at the bottom of the screen. */
export function toast(text: string) { show?.(text); }

export function Toasts() {
  const t = useT();
  const store = useAppPick("toast");
  const [text, setText] = useState("");
  const [on, setOn] = useState(false);
  show = (next) => { setText(next); setOn(true); };
  const shared = (store.toast as unknown as { message?: string } | string | null);
  const message = typeof shared === "string" ? shared : shared?.message ?? "";
  // Advice about browsers makes no sense on a TV.
  useEffect(() => { if (message && !/browser|tab\b|install the app|premium/i.test(message)) { setText(t(message)); setOn(true); } }, [message, t]);
  useEffect(() => { if (!on) return undefined; const timer = window.setTimeout(() => setOn(false), 3500); return () => window.clearTimeout(timer); }, [on, text]);
  return <div className={`toast ${on ? "is-on" : ""}`}>{text}</div>;
}

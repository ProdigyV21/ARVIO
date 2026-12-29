import { useEffect, useState } from "react";
import { useAppPick } from "@/lib/store";
import { Icon, useT } from "./kit";

export type ToastKind = "info" | "success" | "error";
interface Message { text: string; kind: ToastKind; top: boolean }
let show: ((message: Message) => void) | null = null;
/** A short message at the bottom of the screen, or at the top where the buttons are at the bottom. */
export function toast(text: string, kind: ToastKind = "info", top = false) { show?.({ text, kind, top }); }

export function Toasts() {
  const t = useT();
  const store = useAppPick("toast", "view");
  const [message, setMessage] = useState<Message>({ text: "", kind: "info", top: false });
  const [on, setOn] = useState(false);
  show = (next) => { setMessage(next); setOn(true); };
  const shared = (store.toast as unknown as { message?: string } | string | null);
  const text = typeof shared === "string" ? shared : shared?.message ?? "";
  // Advice about browsers makes no sense on a TV.
  useEffect(() => { if (text && !/browser|tab\b|install the app|premium/i.test(text)) { setMessage({ text: t(text), kind: "info", top: store.view !== "app" }); setOn(true); } }, [text, t]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { if (!on) return undefined; const timer = window.setTimeout(() => setOn(false), 3000); return () => window.clearTimeout(timer); }, [on, message]);
  return <div className={`toast is-${message.kind} ${message.top ? "is-top" : ""} ${on ? "is-on" : ""}`}><i><Icon name={message.kind === "success" ? "check" : message.kind === "error" ? "close" : "info"} size={16} /></i><span>{message.text}</span></div>;
}

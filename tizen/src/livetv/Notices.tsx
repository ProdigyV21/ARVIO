// The short messages over Live TV: the number being typed, what the player is doing, and a full account.
import { useEffect, useState } from "react";
import { useAppPick } from "@/lib/store";
import { channelPlaylistId } from "@/lib/stalkerPortals";
import { F, Overlay } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";

export interface NoticeText { tone: "info" | "warning" | "error"; title: string; detail: string }
/** Goes after eight seconds; over the whole screen a failure stays, because nothing else explains the black picture. */
export function PlaybackNotice({ text, full }: { text: NoticeText; full: boolean }) {
  const [old, setOld] = useState<NoticeText | null>(null);
  useEffect(() => { const timer = window.setTimeout(() => setOld(text), 8000); return () => window.clearTimeout(timer); }, [text]);
  if (old === text && !(full && text.tone === "error")) return null;
  return <div className={`live-notice is-${text.tone} ${full ? "is-full" : ""}`}><Icon name="errorO" size={20} /><div><b>{text.title}</b><small>{text.detail}</small></div></div>;
}

/** Which of the person's lists did not answer, for twelve seconds and again when that changes. */
export function SourceWarning({ lifted }: { lifted: boolean }) {
  const t = useT();
  const { iptvSnapshot } = useAppPick("iptvSnapshot");
  const [old, setOld] = useState("");
  const errors = iptvSnapshot.playlistErrors ?? [], names = [...new Set(errors.map(({ name }) => name))].join(", ");
  useEffect(() => { const timer = window.setTimeout(() => setOld(names), 12_000); return () => window.clearTimeout(timer); }, [names]);
  if (!names || old === names) return null;
  // Without saved channels there is nothing to promise.
  const saved = errors.every(({ playlistId }) => iptvSnapshot.channels.some((channel) => channelPlaylistId(channel.id) === playlistId));
  const text = !saved ? `${names}: ${t("Did not answer at the last refresh")}`
    : errors.length === 1 ? t("%1$s could not be reached. You see its saved channels until it answers again.", names)
      : t("These sources could not be reached: %1$s. You see their saved channels until they answer again.", names);
  return <div className={`live-notice is-warning is-top ${lifted ? "is-low" : ""}`}><Icon name="errorO" size={20} /><div><small>{text}</small></div></div>;
}

/** The provider says every screen of the account is taken. */
export function AccountBusy({ usage, onRetry, onPlay, onClose }: { usage: { active: number; max: number } | null; onRetry: () => void; onPlay: () => void; onClose: () => void }) {
  const t = useT();
  return <Overlay className="live-busy" onClose={onClose}><div>
    <h3>{t("This account is full")}</h3>
    {usage && <p>{t("The provider reports %1$d of %2$d streams in use.", usage.active, usage.max)}</p>}
    <div data-group="" data-lock="all"><F auto onOk={onRetry}>{t("Retry")}</F><F onOk={onPlay}>{t("Play anyway")}</F></div>
  </div></Overlay>;
}

/** The number being typed on the remote. */
export function NumberEntry({ typed, matches, exact, low }: { typed: string; matches: number; exact?: string; low: boolean }) {
  const t = useT();
  return typed ? <div className={`live-number ${low ? "is-low" : ""}`}><b>{typed}</b><span className={matches ? "" : "is-none"}>{exact ?? (matches ? t("%1$d matches", matches) : t("No channel"))}</span></div> : null;
}

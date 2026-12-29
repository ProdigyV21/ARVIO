// The TV page (Android's LiveGuidePage.kt): preview and channels on the left line, text and
// programmes on the right one.
import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { useLanguage } from "@/lib/i18n";
import { F, focusElement } from "~/ui/focus";
import { useStable, useT } from "~/ui/kit";
import { nav } from "~/ui/nav";
import type { IptvChannel } from "@/lib/types";
import { GuideState, type Content, type Selection } from "./guideState";
import { guideName, MINUTE, rangeText } from "./model";
import { GuideSurface } from "./surface";
import type { LivePlayer } from "./livePlayer";

export const PREVIEW = { left: 56, top: 10, width: 424, height: 238 };
/** Top of the page with the menu bar on screen and without it. */
export const PAGE_TOP = 148, PAGE_LIFT = 108;
const SURFACE_TOP = PREVIEW.top + PREVIEW.height + 18;

export interface GuideActions {
  onSelection: (selection: Selection, byViewer: boolean) => void;
  onSelect: (selection: Selection) => void;
  onMenu: (channel: IptvChannel) => void;
  onOpenCategories: () => void;
  onExitUp: () => void;
  onKeyMoved: (key: "up" | "down", row: number) => void;
}

export function minutesLeft(t: ReturnType<typeof useT>, ms: number): string {
  if (ms <= 0) return "";
  const minutes = Math.ceil(ms / MINUTE);
  return minutes < 60 ? t("%1$d min left", minutes) : t("%1$d h %2$d min left", Math.floor(minutes / 60), minutes % 60);
}
export function startsIn(t: ReturnType<typeof useT>, start: number, now: number): string {
  if (start <= now) return "";
  const minutes = Math.ceil((start - now) / MINUTE);
  return minutes < 60 ? t("in %1$dm", minutes) : t("in %1$dh %2$dm", Math.floor(minutes / 60), minutes % 60);
}

export function Guide({ state, content, title, selectedId, active, covered, rowCount, lifted, player, playing, actions, waiting, children }: {
  state: GuideState; content: Content; title: string; selectedId: string | null; active: boolean; covered: boolean; rowCount?: number; lifted: boolean;
  player: LivePlayer; playing: IptvChannel | null; actions: GuideActions; waiting: boolean; children?: ReactNode;
}) {
  const t = useT();
  const language = useLanguage();
  const own = useRef<HTMLDivElement>(null);
  const canvas = useRef<HTMLDivElement>(null);
  const surface = useRef<GuideSurface | null>(null);
  const [selection, setSelection] = useState<Selection | null>(null);
  const date = useMemo(() => {
    const format = new Intl.DateTimeFormat(language, { weekday: "long", day: "numeric", month: "long" });
    let at = 0, text = "";
    return (time: number) => { if (time !== at) { at = time; text = format.format(time); } return text; };
  }, [language]);
  const onSelection = useStable((next: Selection, byViewer: boolean) => { setSelection(next); actions.onSelection(next, byViewer); });

  useLayoutEffect(() => {
    const drawn = new GuideSurface(canvas.current!, state);
    surface.current = drawn;
    state.onSelection = onSelection;
    return () => { drawn.destroy(); surface.current = null; };
  }, [state, onSelection]);
  const visible = 1080 - PAGE_TOP + (lifted ? PAGE_LIFT : 0) - SURFACE_TOP;
  // The chosen number of rows fits with the menu bar on screen; without it there is room for more.
  const rowPx = rowCount ? Math.round(Math.max(56, Math.min(120, (1080 - PAGE_TOP - 328 - 24) / rowCount))) : 72;
  useLayoutEffect(() => { surface.current!.layout(visible, rowPx); }, [visible, rowPx]);
  useLayoutEffect(() => { surface.current!.setStrings({ title, noGuide: t("Live, no guide for this channel"), loading: t("Loading guide..."), date }); }, [title, t, date]);
  useLayoutEffect(() => { state.update(content, selectedId); surface.current!.refresh(); }, [state, content, selectedId]);
  // The ring shows where the remote is; a menu over the guide leaves it on.
  const [focused, setFocused] = useState(false);
  useEffect(() => { surface.current!.setActive(active && (focused || covered)); }, [active, focused, covered]);
  // Opened from the menu bar, the page takes the remote over at once.
  const opened = useRef(false);
  useEffect(() => { if (active && !covered && (!opened.current || !nav.get().barFocused)) { opened.current = true; focusElement(own.current); } }, [active, covered]);

  return (
    <div className="guide">
      <Preview player={player} channel={playing} />
      <Info selection={content.channels.length ? selection : null} now={content.now} />
      <F className="guide-surface" elementRef={own} off={!active} onFocus={() => setFocused(true)} onBlur={() => setFocused(false)} data-guide="" style={{ height: visible }}
        onKey={(press) => {
          if (!active) return false;
          const { key, repeat } = press;
          switch (key) {
            case "down": state.moveRows(1); actions.onKeyMoved("down", state.row); return true;
            // Holding Up stops at the first row; a new press leaves the guide.
            case "up": if (!state.moveRows(-1)) { if (!repeat) actions.onExitUp(); } else actions.onKeyMoved("up", state.row); return true;
            case "right": state.moveLater(); return true;
            case "left": if (!state.moveEarlier() && !repeat) actions.onOpenCategories(); return true;
            case "chdown": state.moveRows(state.fullRows - 1); actions.onKeyMoved("down", state.row); return true;
            case "chup": state.moveRows(1 - state.fullRows); actions.onKeyMoved("up", state.row); return true;
            case "ok": { const chosen = state.selection(); if (chosen) actions.onSelect(chosen); return true; }
            case "okLong": case "menu": { const chosen = state.selection(); if (chosen && !repeat) actions.onMenu(chosen.channel); return true; }
            case "back": return state.backToNow();
            default: return false;
          }
        }}>
        <div ref={canvas} className="guide-canvas" style={{ height: visible }} />
        {!content.channels.length && <EmptyGroup key={content.listKey} waiting={waiting} />}
      </F>
      {children}
    </div>
  );
}

/** A list that is still being read looks the same as an empty one for a moment; wait before saying so. */
function EmptyGroup({ waiting }: { waiting: boolean }) {
  const t = useT();
  const [stage, setStage] = useState(0);
  useEffect(() => { const timers = [window.setTimeout(() => setStage(1), 1500), window.setTimeout(() => setStage(2), 61_500)]; return () => timers.forEach((timer) => window.clearTimeout(timer)); }, []);
  return stage ? <div className="guide-empty">{t(waiting && stage === 1 ? "Loading…" : "No channels in this group")}</div> : null;
}

/** The channel that plays, with its name: the text beside it is about the cursor, not about this. */
function Preview({ player, channel }: { player: LivePlayer; channel: IptvChannel | null }) {
  const t = useT();
  const [wait, setWait] = useState(0);
  const loading = Boolean(channel) && player.status === "loading";
  useEffect(() => {
    setWait(0);
    if (!loading) return undefined;
    const timers = [window.setTimeout(() => setWait(1), 800), window.setTimeout(() => setWait(2), 6000)];
    return () => timers.forEach((timer) => window.clearTimeout(timer));
  }, [loading, channel?.id]);
  return <div className={`guide-preview ${player.engine && player.status === "playing" ? "is-video" : ""}`}>
    {player.status === "failed" && channel && <div className="guide-preview-failed">{t("Playback failed")}</div>}
    {loading && wait > 0 && <div className="guide-preview-wait">{t(wait === 2 ? "Still connecting…" : "Loading…")}</div>}
    {channel && <span>{t("You're watching: %1$s", guideName(channel).text)}</span>}
  </div>;
}

/** What the cursor is on. While the cursor is still moving fast the text waits for it to rest. */
function Info({ selection, now }: { selection: Selection | null; now: number }) {
  const t = useT();
  const [shown, setShown] = useState<Selection | null>(null);
  const last = useRef(0);
  useEffect(() => {
    const at = performance.now(), fast = at - last.current < 180;
    last.current = at;
    if (!fast) { setShown(selection); return undefined; }
    const timer = window.setTimeout(() => setShown(selection), 110);
    return () => window.clearTimeout(timer);
  }, [selection]);
  if (!shown) return null;
  const { program, channel } = shown;
  const name = guideName(channel).text;
  if (!program) return <div className="guide-info"><h4>{t("LIVE")}</h4><h2>{name}</h2><p>{t(shown.loading ? "Loading guide..." : "There is no programme information for this channel.")}</p></div>;
  const moment = startsIn(t, program.startUtcMillis, now) || minutesLeft(t, program.endUtcMillis - now);
  return <div className="guide-info">
    <h4>{name}</h4><h2>{program.title}</h2>
    <h3>{[rangeText(program.startUtcMillis, program.endUtcMillis), moment].filter(Boolean).join("  ·  ")}</h3>
    {program.description?.trim() && <p className="is-long">{program.description.trim()}</p>}
  </div>;
}

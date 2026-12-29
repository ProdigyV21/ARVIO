// Subtitles are drawn by the app itself, so a file from an add-on and a built-in track look the
// same and follow the person's size, colour, place and font (Android: SubtitleViewStyling.kt).
import { useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import type { AppSettings, StreamSource } from "@/lib/types";
import type { Engine } from "./engine";

export type Subtitle = NonNullable<StreamSource["subtitles"]>[number];
export interface Cue { start: number; end: number; text: string }

const time = (value: string) => { const parts = value.trim().replace(",", ".").split(":").map(Number); return parts.reduce((sum, part) => sum * 60 + part, 0); };
export function parseCues(vtt: string): Cue[] {
  const cues: Cue[] = [];
  for (const block of vtt.replace(/\r\n?/g, "\n").split(/\n{2,}/)) {
    const lines = block.split("\n");
    const at = lines.findIndex((line) => line.includes("-->"));
    if (at < 0) continue;
    const [from, rest] = lines[at].split("-->");
    const start = time(from);
    const end = time(rest.trim().split(/\s+/)[0]);
    const text = lines.slice(at + 1).join("\n").trim();
    if (text && Number.isFinite(start) && end > start) cues.push({ start, end, text });
  }
  return cues.sort((a, b) => a.start - b.start);
}

const entities: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " ", lrm: "", rlm: "" };
const unescape = (text: string) => text.replace(/&(#x?[0-9a-f]+|\w+);/gi, (all, name: string) => name[0] === "#" ? String.fromCodePoint(name[1] === "x" ? parseInt(name.slice(2), 16) : Number(name.slice(1))) : entities[name.toLowerCase()] ?? all);
/** Text with <i>, <b> and <u>; every other tag is dropped. */
export function rich(text: string, styled: boolean): ReactNode[] {
  const out: ReactNode[] = [];
  const on = { i: false, b: false, u: false };
  text.replace(/<br\s*\/?>/gi, "\n").replace(/\{\\[^}]*\}/g, "").split(/(<[^>]*>)/).forEach((part, index) => {
    const tag = part.match(/^<(\/?)\s*([a-z]+)/i);
    if (part.startsWith("<")) { const name = tag?.[2].toLowerCase(); if (name === "i" || name === "b" || name === "u") on[name] = !tag![1]; return; }
    if (!part) return;
    const words = unescape(part);
    out.push(styled && (on.i || on.b || on.u) ? <span key={index} style={{ fontStyle: on.i ? "italic" : undefined, fontWeight: on.b ? 700 : undefined, textDecoration: on.u ? "underline" : undefined }}>{words}</span> : words);
  });
  return out;
}

const COLORS: Record<string, string> = { White: "#fff", Yellow: "#ff0", Green: "#0f0", Cyan: "#0ff", Red: "#ff6666", Orange: "#ffa500", Blue: "#6aa6ff", Violet: "#c79bff" };
const OUTLINES: Record<string, string> = { Black: "#000", Gray: "#4a4a4a", Blue: "#0d3b8c", Red: "#9b1111", Yellow: "#ffd400", White: "#fff" };
const FONTS: Record<string, string> = { System: "Roboto" };
export interface Look { size: number; vertical: number; color: string; style: string; outline: string; font: string; stylized: boolean }
/** Bold · Regular (thin with an outline) · Normal · Background, as on Android. */
export const lookOf = (settings: AppSettings, extra: { subtitleRegular: boolean; subtitleOutline: string; subtitleSizePct: number | null; subtitleVerticalPct: number | null }): Look => ({
  size: extra.subtitleSizePct ?? sizeOf(settings.subtitleSize),
  vertical: extra.subtitleVerticalPct ?? { bottom: 2, low: 8, medium: 15, high: 25 }[settings.subtitleOffset ?? "bottom"] ?? 2,
  color: COLORS[settings.subtitleColorName ?? "White"] ?? "#fff",
  style: settings.subtitleStyle === "background" ? "Background" : settings.subtitleStyle === "outline" ? extra.subtitleRegular ? "Regular" : "Bold" : "Normal",
  outline: OUTLINES[extra.subtitleOutline] ?? "#000", font: settings.subtitleFont || "System", stylized: settings.subtitleStylized
});
/** The account keeps a percentage; Android has four sizes: 80, 100, 120 and 140 %. */
export function sizeOf(size: number | undefined): number { const value = Number(size) || 100; return value <= 85 ? 80 : value >= 160 ? 140 : value >= 125 ? 120 : 100; }

function outlineShadow(color: string, width: number) {
  const steps: string[] = [];
  for (let turn = 0; turn < 16; turn++) { const angle = turn / 16 * Math.PI * 2; steps.push(`${(Math.cos(angle) * width).toFixed(1)}px ${(Math.sin(angle) * width).toFixed(1)}px 0 ${color}`); }
  return steps.join(",");
}

export function SubtitleText({ lines, look, raised, scale = 1 }: { lines: string[]; look: Look; raised?: boolean; scale?: number }) {
  const outlined = look.style === "Bold" || look.style === "Regular";
  const shadow = useMemo(() => outlined ? outlineShadow(look.outline, 4 * scale) : undefined, [outlined, look.outline, scale]);
  if (!lines.length) return null;
  // The seek bar and buttons cover the lowest 23 %: subtitles move above them while they show.
  const bottom = Math.max(look.vertical, raised ? 23 : 0);
  return <div className="subtitle-lines" style={{ bottom: `${bottom}%` }}>
    {lines.map((line, index) => <span key={index} style={{ fontSize: 48 * scale * look.size / 100, color: look.color, textShadow: shadow, fontFamily: `"${FONTS[look.font] ?? look.font}", Roboto, sans-serif`, fontWeight: look.style === "Normal" || look.style === "Regular" ? 400 : 700, background: look.style === "Background" ? "rgba(0,0,0,.7)" : undefined }}>{rich(line, true)}</span>)}
  </div>;
}

/** The words on screen right now, from a file's cues or from the built-in track. */
export function useSubtitleLines(engine: Engine | null, cues: Cue[] | null, offsetMs: number): string[] {
  const [lines, setLines] = useState<string[]>([]);
  const shown = useRef("");
  const show = (next: string[]) => { const key = next.join("\u0000"); if (key !== shown.current) { shown.current = key; setLines(next); } };
  useEffect(() => {
    if (!engine) return undefined;
    if (!cues) {
      let timers: number[] = [];
      engine.onText = (text) => {
        // The delay can only hold a built-in line back: it is known no earlier than its moment.
        const run = () => show(text.trim() ? [text] : []);
        if (offsetMs > 0) timers.push(window.setTimeout(run, offsetMs)); else run();
      };
      return () => { engine.onText = null; timers.forEach((timer) => window.clearTimeout(timer)); timers = []; show([]); };
    }
    let index = 0;
    const timer = window.setInterval(() => {
      const now = engine.currentTime - offsetMs / 1000;
      if (index >= cues.length || cues[index].start > now + 1 || (index > 0 && cues[index - 1].start > now)) index = 0;
      while (index < cues.length && cues[index].end < now && cues[index].start < now - 30) index++;
      const active: string[] = [];
      for (let at = index; at < cues.length && cues[at].start <= now; at++) if (cues[at].end > now) active.push(cues[at].text);
      show(active);
    }, 80);
    return () => { window.clearInterval(timer); show([]); };
  }, [engine, cues, offsetMs]);
  return lines;
}

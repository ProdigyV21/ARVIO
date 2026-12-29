// Draws the TV guide (Android's GuidePainter.kt). Every row is built once, its channel in one
// layer and its programmes in another; a step only moves those two layers and the ring, so it
// costs no layout. The rows that come into view next are built ahead of time.
import type { IptvChannel } from "@/lib/types";
import { programmeReminderId } from "@/lib/programmeReminders";
import { icons } from "~/ui/icons";
import type { Content, GuideState, Ring } from "./guideState";
import { findLogo, logoOf } from "./logos";
import { clockText, HALF_HOUR, halfHour, initialsOf, MINUTE, nameInList, rangeText, type Cell } from "./model";

export const HEADER = 62;
const LEFT = 56, CHANNEL = 424, TIMELINE = 504, MINUTE_PX = 8, END = 56, MAX_ROWS = 40, MARGIN = 60 * MINUTE;
/** Of the springs of the list and the ring: critically damped, about 140 ms for a step. */
const OMEGA = Math.sqrt(1300);

export interface Strings { title: string; noGuide: string; loading: string; date: (at: number) => string }

export const escape = (text: string) => text.replace(/[&<>"]/g, (char) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[char]!);
export const make = (className: string, parent?: Element) => { const element = document.createElement("div"); element.className = className; parent?.appendChild(element); return element; };
let pen: CanvasRenderingContext2D | null = null;
const widths = new Map<string, number>();
export function widthOf(text: string, font: string): number {
  const key = `${font}|${text}`;
  const known = widths.get(key);
  if (known !== undefined) return known;
  pen ??= document.createElement("canvas").getContext("2d")!;
  pen.font = `${font} Inter`;
  const width = pen.measureText(text).width;
  if (widths.size > 4000) widths.clear();
  widths.set(key, width);
  return width;
}

export class Spring {
  at = 0; to = 0; private speed = 0;
  snap(to: number) { this.at = this.to = to; this.speed = 0; }
  /** One frame; true when it has arrived. */
  step(seconds: number, near: number): boolean {
    const off = this.at - this.to, pull = this.speed + OMEGA * off, fade = Math.exp(-OMEGA * seconds);
    const next = (off + pull * seconds) * fade;
    this.speed = (pull - OMEGA * (off + pull * seconds)) * fade;
    this.at = this.to + next;
    if (Math.abs(next) > near || Math.abs(this.speed) > near * OMEGA) return false;
    this.snap(this.to);
    return true;
  }
}

interface Row { strip: HTMLElement; cell: HTMLElement; index: number; used: number; stripKey: unknown[]; cellKey: unknown[]; cells: Cell[] | null }

export class GuideSurface {
  private header: HTMLElement; private heading: HTMLElement; private date: HTMLElement; private axis: HTMLElement; private pill: HTMLElement;
  private times: HTMLElement; private nowLine: HTMLElement; private strips: HTMLElement; private channels: HTMLElement; private ring: HTMLElement; private ringRow: HTMLElement;
  private rows = new Map<string, Row>();
  private uses = 0;
  private x = new Spring(); private y = new Spring();
  private ringLeft = new Spring(); private ringRight = new Spring(); private ringTop = new Spring();
  private frame = 0; private last = 0; private ahead = 0;
  private base = 0;
  private rowPx = 72; private scale = 1;
  private width = 1920; private height = 0;
  private marks: Array<{ at: number; element: HTMLElement; shown: boolean }> = [];
  private dateText = ""; private dateLeft = 0;
  private strings: Strings = { title: "", noGuide: "", loading: "", date: () => "" };

  constructor(private root: HTMLElement, private state: GuideState) {
    root.textContent = "";
    this.times = make("guide-times", root);
    this.nowLine = make("guide-nowline", this.times);
    this.strips = make("guide-layer", this.times);
    const body = make("guide-body", root);
    this.channels = make("guide-layer", body);
    this.ringRow = make("guide-ring-row", body);
    this.ring = make("guide-ring", body);
    make("guide-fade-side", root);
    make("guide-fade-bottom", root);
    this.header = make("guide-header", root);
    this.axis = make("guide-axis", make("guide-axis-area", this.header));
    this.pill = make("guide-pill", this.header);
    this.heading = make("guide-heading", this.header);
    this.date = make("guide-date", this.header);
    state.onMove = (snap) => this.move(snap);
  }

  layout(height: number, rowPx: number) {
    if (height === this.height && rowPx === this.rowPx) return;
    const sameRows = rowPx === this.rowPx && this.height > 0;
    this.height = height; this.rowPx = rowPx;
    this.scale = Math.max(0.84, Math.min(1.25, rowPx / 72));
    this.root.style.setProperty("--s", String(this.scale));
    this.root.style.setProperty("--row", `${rowPx}px`);
    // Taller or lower only means more or fewer of the same rows.
    if (!sameRows) { this.rows.forEach((row) => { row.strip.remove(); row.cell.remove(); }); this.rows.clear(); }
    const area = this.width - TIMELINE;
    this.state.resize(Math.max(1, Math.floor((height - HEADER - 24) / rowPx)), Math.floor(area / MINUTE_PX) * MINUTE, END * 0.6 / MINUTE_PX);
  }

  setStrings(strings: Strings) {
    if (strings.title !== this.strings.title) this.heading.textContent = strings.title;
    const again = strings.noGuide !== this.strings.noGuide || strings.date !== this.strings.date;
    this.strings = strings;
    if (again) { this.dateText = ""; this.paint(); }
  }
  setActive(active: boolean) { this.root.classList.toggle("is-active", active); }
  /** Something other than the place changed: guide data, favorites, a reminder. */
  refresh() { this.paint(); }

  private move(snap: boolean) {
    const { state } = this, ring: Ring = state.ring();
    const targets: Array<[Spring, number]> = [[this.x, state.minutes(state.viewStart)], [this.y, state.top], [this.ringLeft, ring.left], [this.ringRight, ring.right], [this.ringTop, ring.top]];
    for (const [spring, to] of targets) if (snap) spring.snap(to); else spring.to = to;
    if (Math.abs(state.top - this.base) > 300) this.rebase(state.top);
    this.paint();
    if (!snap && !this.frame) { this.last = performance.now(); this.frame = requestAnimationFrame(this.tick); }
  }
  private tick = (now: number) => {
    const seconds = Math.min(0.05, Math.max(0.001, (now - this.last) / 1000));
    this.last = now;
    // Not a short-circuit: every spring has to move.
    const done = [this.x.step(seconds, 0.02), this.y.step(seconds, 0.002), this.ringLeft.step(seconds, 0.02), this.ringRight.step(seconds, 0.02), this.ringTop.step(seconds, 0.002)].every(Boolean);
    this.place();
    this.frame = done ? 0 : requestAnimationFrame(this.tick);
  };
  /** Layers are placed around a row nearby: a list of 50,000 channels is taller than a TV can draw. */
  private rebase(row: number) {
    this.base = row;
    this.rows.forEach((entry) => this.seat(entry));
  }
  private seat(row: Row) { const top = `${(row.index - this.base) * this.rowPx}px`; row.strip.style.top = top; row.cell.style.top = top; }

  private paint() {
    const { content } = this.state;
    if (!content || !this.height) return;
    const count = content.channels.length;
    const from = Math.max(0, this.state.top), to = Math.min(count - 1, this.state.top + this.state.fullRows + 1);
    const shown = new Set<string>();
    for (let index = from; index <= to; index++) { this.build(content, index); shown.add(content.channels[index].id); }
    this.rows.forEach((row, id) => {
      // Rows of another list, or far away, would only cost memory.
      const visible = shown.has(id) || (content.channels[row.index]?.id === id && row.index >= from - 14 && row.index <= to + 14);
      if (!visible) { row.strip.remove(); row.cell.remove(); this.rows.delete(id); }
    });
    this.place();
    cancelAnimationFrame(this.ahead);
    const near = [to + 1, from - 1, to + 2, from - 2, to + 3, to + 4].filter((index) => index >= 0 && index < count);
    const prepare = () => {
      const index = near.shift();
      if (index === undefined || this.state.content !== content) return;
      this.build(content, index);
      this.ahead = requestAnimationFrame(prepare);
    };
    this.ahead = requestAnimationFrame(prepare);
  }

  private build(content: Content, index: number) {
    const channel = content.channels[index];
    let row = this.rows.get(channel.id);
    if (!row) {
      if (this.rows.size >= MAX_ROWS) {
        const [id, oldest] = Array.from(this.rows).reduce((a, b) => a[1].used <= b[1].used ? a : b);
        this.rows.delete(id);
        row = { ...oldest, stripKey: [], cellKey: [], cells: null, index: -1 };
      } else row = { strip: make("guide-strip", this.strips), cell: make("guide-channel", this.channels), index: -1, used: 0, stripKey: [], cellKey: [], cells: null };
      this.rows.set(channel.id, row);
    }
    row.used = ++this.uses;
    if (row.index !== index) { row.index = index; this.seat(row); }
    const cells = this.state.cells(channel), loading = content.isLoading(channel);
    const stripKey = [cells, this.state.viewStart, content.reminded, loading, content.now, this.strings.noGuide];
    if (stripKey.some((value, at) => value !== row!.stripKey[at])) { row.stripKey = stripKey; row.cells = cells; row.strip.innerHTML = this.strip(content, channel, cells, loading); }
    const name = nameInList(content.channels, index), logo = logoOf(channel);
    const cellKey = [name.text, name.tag, logo, content.favorites.has(channel.id), content.playingId === channel.id];
    if (cellKey.some((value, at) => value !== row!.cellKey[at])) { row.cellKey = cellKey; row.cell.innerHTML = this.channel(name, logo, cellKey[3] as boolean, cellKey[4] as boolean); }
    if (logo === undefined) void findLogo(channel).then((url) => { if (url && this.rows.get(channel.id) === row && this.state.content) this.build(this.state.content, row!.index); });
  }

  private channel(name: { text: string; tag: string }, logo: string | null | undefined, favorite: boolean, playing: boolean): string {
    return `${playing ? '<i class="guide-playing"></i>' : ""}${logo ? `<img class="guide-logo" src="${escape(logo)}" alt="">` : `<span class="guide-logo is-letters">${escape(initialsOf(name.text))}</span>`}`
      + `<span class="guide-name${favorite ? " has-star" : ""}"><b>${escape(name.text)}</b>${name.tag ? `<small>${escape(name.tag)}</small>` : ""}</span>${favorite ? '<span class="guide-star">★</span>' : ""}`;
  }

  private strip(content: Content, channel: IptvChannel, cells: Cell[], loading: boolean): string {
    const { state, scale } = this, from = state.viewStart - MARGIN, to = state.viewStart + state.span + MARGIN;
    const px = (at: number) => state.minutes(at) * MINUTE_PX, viewLeft = px(state.viewStart);
    let html = "";
    for (const cell of cells) {
      if (cell.end <= from || cell.start >= to) continue;
      const left = px(cell.start) + 2, width = Math.max(2, px(cell.end) - px(cell.start) - 4);
      const indent = Math.max(0, viewLeft - left) + 16, room = width - indent - 16;
      if (!cell.program) {
        if (room >= 120) html += `<div class="guide-open" style="left:${left + indent - 16}px;max-width:${room + 32}px">${escape(loading ? this.strings.loading : this.strings.noGuide)}</div>`;
        continue;
      }
      const { program } = cell;
      const played = cell.live ? Math.max(0, Math.min(width, px(content.now) - left)) : 0;
      html += `<div class="guide-cell${cell.live ? " is-live" : ""}${cell.focusable ? "" : " is-past"}" style="left:${left}px;width:${width}px">${played ? `<i style="width:${played}px"></i>` : ""}`;
      if (room >= 52) {
        const reminded = content.reminded.size > 0 && content.reminded.has(programmeReminderId(channel.id, program));
        const time = room >= 140 * scale ? rangeText(program.startUtcMillis, program.endUtcMillis) : clockText(program.startUtcMillis);
        // "20:…" says nothing.
        const fits = widthOf(time, `500 ${20 * scale}px`) <= room;
        html += `<div class="guide-text" style="left:${indent}px;width:${room}px"><b${reminded ? ' style="padding-right:28px"' : ""}>${escape(program.title)}</b><small>${fits ? time : ""}</small></div>`;
        if (reminded) html += `<svg class="guide-bell" viewBox="0 0 24 24">${icons.notifications}</svg>`;
      }
      html += "</div>";
    }
    return html;
  }

  /** Everything that moves with a step. */
  private place() {
    const { state } = this, { content } = state;
    if (!content) return;
    const viewPx = this.x.at * MINUTE_PX, top = Math.round((this.base - this.y.at) * this.rowPx);
    this.strips.style.transform = `translate3d(${Math.round(-viewPx)}px, ${top}px, 0)`;
    this.channels.style.transform = `translate3d(0, ${top}px, 0)`;
    const empty = !content.channels.length;
    const left = TIMELINE + this.ringLeft.at * MINUTE_PX - viewPx, ringTop = (this.ringTop.at - this.y.at) * this.rowPx;
    this.ring.style.transform = `translate3d(${left}px, ${ringTop}px, 0)`;
    this.ring.style.width = `${Math.max(0, (this.ringRight.at - this.ringLeft.at) * MINUTE_PX)}px`;
    this.ringRow.style.transform = `translate3d(0, ${ringTop + 2}px, 0)`;
    this.ring.hidden = this.ringRow.hidden = empty;
    const nowX = Math.round(state.minutes(content.now) * MINUTE_PX - viewPx);
    this.nowLine.style.transform = `translate3d(${nowX - 1.5}px, 0, 0)`;
    this.nowLine.style.height = `${Math.max(0, Math.min(this.height - HEADER, Math.round((content.channels.length - this.y.at) * this.rowPx)))}px`;
    this.placeHeader(content, viewPx, nowX);
  }

  private placeHeader(content: Content, viewPx: number, nowX: number) {
    const { state } = this;
    const date = this.strings.date(state.viewStart);
    if (date !== this.dateText) { this.dateText = date; this.date.textContent = date; this.dateLeft = this.width - END - widthOf(date, "500 23px"); }
    const first = halfHour(content.now) - 3 * HALF_HOUR * 2;
    if (this.marks[0]?.at !== first) {
      this.axis.textContent = "";
      this.marks = Array.from({ length: 30 }, (_, index) => {
        const at = first + index * HALF_HOUR, element = make("", this.axis);
        element.textContent = clockText(at);
        element.style.left = `${state.minutes(at) * MINUTE_PX}px`;
        return { at, element, shown: true };
      });
    }
    const right = this.dateLeft - 24 - TIMELINE;
    const text = clockText(content.now), pillWidth = widthOf(text, "700 22px") + 28, pillLeft = nowX - pillWidth / 2;
    const showsNow = nowX >= -2 && nowX < right;
    this.pill.hidden = !showsNow;
    if (showsNow) { if (this.pill.textContent !== text) this.pill.textContent = text; this.pill.style.transform = `translate(${TIMELINE + pillLeft}px, -50%)`; this.pill.style.width = `${pillWidth}px`; }
    this.axis.style.transform = `translate3d(${Math.round(-viewPx)}px, 0, 0)`;
    const label = widthOf("00:00", "500 23px");
    for (const mark of this.marks) {
      const left = state.minutes(mark.at) * MINUTE_PX - viewPx;
      const shown = left >= -4 && left + label <= right && !(showsNow && left < pillLeft + pillWidth + 8 && left + label > pillLeft - 8);
      if (shown !== mark.shown) { mark.shown = shown; mark.element.style.visibility = shown ? "" : "hidden"; }
    }
  }

  destroy() {
    cancelAnimationFrame(this.frame);
    cancelAnimationFrame(this.ahead);
    this.state.onMove = () => undefined;
  }
}

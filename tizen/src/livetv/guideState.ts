// Where the cursor of the TV guide is (GuideSurfaceState in Android's GuideSurface.kt). Positions
// are in rows and minutes, so they do not depend on what is drawn.
import type { IptvChannel, IptvNowNext, IptvProgram } from "@/lib/types";
import { cellAt, cellsOf, halfHour, MINUTE, nextFocusable, topRowFor, viewStartFor, type Cell } from "./model";

export interface Content {
  channels: IptvChannel[];
  /** The list this belongs to: another group brings back its own place in the list. */
  listKey: string;
  now: number;
  guideOf: (id: string) => IptvNowNext | undefined;
  favorites: Set<string>;
  reminded: Set<string>;
  isLoading: (channel: IptvChannel) => boolean;
  playingId: string | null;
}
export interface Selection { channel: IptvChannel; program?: IptvProgram; live: boolean; loading: boolean }
export interface Ring { left: number; top: number; right: number }

interface Place { id: string | null; row: number; top: number }

export class GuideState {
  content: Content | null = null;
  row = 0;
  top = 0;
  viewStart: number;
  readonly origin: number;
  fullRows = 8;
  span = 177 * MINUTE;
  edge = 4;
  /** Drawing: `snap` shows the new place without a movement. */
  onMove: (snap: boolean) => void = () => undefined;
  onSelection: (selection: Selection, byViewer: boolean) => void = () => undefined;
  private anchor: number | null = null;
  private indexById = new Map<string, number>();
  private channelId: string | null = null;
  private pending: string | null = null;
  private selectedId: string | null = null;
  private movedByViewer = false;
  private places = new Map<string, Place>();
  private cache = new Map<string, { guide: IptvNowNext | undefined; now: number; cells: Cell[] }>();

  constructor(now: number) { this.origin = halfHour(now); this.viewStart = this.origin; }

  minutes(at: number) { return (at - this.origin) / MINUTE; }

  cells(channel: IptvChannel): Cell[] {
    const { content } = this;
    if (!content) return [];
    const guide = content.guideOf(channel.id);
    const known = this.cache.get(channel.id);
    if (known && known.guide === guide && known.now === content.now) return known.cells;
    const fresh = cellsOf(channel, guide, content.now);
    // A refresh usually brings the same programmes: keep the row that is drawn already.
    const cells = known && sameCells(known.cells, fresh) ? known.cells : fresh;
    this.cache.delete(channel.id);
    this.cache.set(channel.id, { guide, now: content.now, cells });
    if (this.cache.size > 96) this.cache.delete(this.cache.keys().next().value as string);
    return cells;
  }

  selection(): Selection | null {
    const channel = this.content?.channels[this.row];
    if (!channel) return null;
    const cells = this.cells(channel), cell = cells[cellAt(cells, this.anchor)];
    return { channel, program: cell?.program, live: cell?.live ?? true, loading: !cell?.program && this.content!.isLoading(channel) };
  }

  /** New channels, guide data or minute. Keeps the cursor on its channel wherever that moved to. */
  update(next: Content, selectedId: string | null) {
    const before = this.content;
    if (before === next) return;
    const sameList = before !== null && before.listKey === next.listKey;
    if (before && !sameList && before.channels.length) {
      this.places.delete(before.listKey);
      this.places.set(before.listKey, { id: this.channelId, row: this.row, top: this.top });
      if (this.places.size > 24) this.places.delete(this.places.keys().next().value as string);
    }
    if (before?.channels !== next.channels) this.indexById = new Map(next.channels.map((channel, index) => [channel.id, index]));
    this.content = next;
    const count = next.channels.length;
    if (!count) { this.anchor = null; this.onMove(true); return; }
    let snap = false;
    if (sameList && before!.channels.length) {
      if (before!.channels !== next.channels) {
        // Rows were added, removed or sorted: same picture, other row numbers.
        const target = (this.channelId === null ? undefined : this.indexById.get(this.channelId)) ?? Math.min(this.row, count - 1);
        const shift = target - this.row;
        this.row = target;
        this.channelId = next.channels[target].id;
        this.top = topRowFor(this.top + shift, target, count, this.fullRows);
        snap = true;
      }
    } else {
      const place = this.places.get(next.listKey);
      const target = this.indexById.get(selectedId ?? "") ?? this.indexById.get(place?.id ?? "") ?? 0;
      this.row = target;
      this.channelId = next.channels[target].id;
      this.anchor = null;
      this.viewStart = halfHour(next.now);
      this.top = topRowFor(place && place.id === this.channelId ? place.top : target - 1, target, count, this.fullRows);
      snap = true;
    }
    if (!sameList) this.movedByViewer = false;
    const follows = !this.movedByViewer && selectedId !== this.selectedId;
    this.selectedId = selectedId;
    this.settle(snap);
    if (this.pending && this.indexById.has(this.pending)) this.jumpTo(this.pending);
    else if (follows && selectedId && selectedId !== this.channelId && this.indexById.has(selectedId)) this.jumpTo(selectedId);
    this.report(false);
  }

  /** Puts the cursor on what a channel shows now; waits for the channel when it is not loaded yet. */
  jumpTo(id: string) {
    const target = this.indexById.get(id);
    if (target === undefined) { this.pending = id; return; }
    this.pending = null;
    const far = target < this.top - this.fullRows || target > this.top + 2 * this.fullRows;
    if (far) this.top = topRowFor(target - 1, target, this.content!.channels.length, this.fullRows);
    this.moveTo(target, null, false, far);
  }

  resize(rows: number, span: number, edge: number) {
    this.fullRows = rows; this.span = span; this.edge = edge;
    const count = this.content?.channels.length ?? 0;
    if (!count) return;
    this.top = topRowFor(this.top, this.row, count, rows);
    this.settle(true);
  }

  /** Up and Down. False at the top of the list, and for Up in a group without channels. */
  moveRows(delta: number): boolean {
    const count = this.content?.channels.length ?? 0;
    if (!count) return delta > 0;
    const target = Math.max(0, Math.min(count - 1, this.row + delta));
    if (target === this.row) return delta > 0 || this.row > 0;
    this.moveTo(target, this.anchor);
    return true;
  }
  moveLater() {
    const cells = this.current();
    const index = nextFocusable(cells, cellAt(cells, this.anchor), 1);
    if (index >= 0) this.moveTo(this.row, anchorOf(cells[index]));
  }
  /** False when there is nothing earlier to go to. */
  moveEarlier(): boolean {
    const cells = this.current();
    const index = nextFocusable(cells, cellAt(cells, this.anchor), -1);
    // Up or Down can end on a long programme that began before the column: first back to now.
    if (index >= 0) this.moveTo(this.row, anchorOf(cells[index]));
    else if (this.anchor !== null) this.moveTo(this.row, null);
    else return false;
    return true;
  }
  /** Back from an earlier or later programme. False when the cursor is on now already. */
  backToNow(): boolean {
    if (this.anchor === null) return false;
    this.moveTo(this.row, null);
    return true;
  }

  private moveTo(row: number, time: number | null, byViewer = true, snap = false) {
    const { content } = this;
    const channel = content?.channels[row];
    if (!content || !channel) return;
    this.row = row;
    this.channelId = channel.id;
    this.anchor = time;
    this.pending = null;
    this.top = topRowFor(this.top, row, content.channels.length, this.fullRows);
    if (byViewer) this.movedByViewer = true;
    this.settle(snap);
    this.report(byViewer);
  }
  private report(byViewer: boolean) { const selection = this.selection(); if (selection) this.onSelection(selection, byViewer); }
  private current(): Cell[] { const channel = this.content?.channels[this.row]; return channel ? this.cells(channel) : []; }

  ring(): Ring {
    const cells = this.current(), cell = cells[cellAt(cells, this.anchor)];
    const viewLeft = this.minutes(this.viewStart), viewRight = viewLeft + this.span / MINUTE - this.edge;
    if (!cell) return { left: viewLeft, top: this.row, right: viewRight };
    const left = Math.max(this.minutes(cell.start), viewLeft);
    return { left, top: this.row, right: Math.max(left + 2, Math.min(this.minutes(cell.end), viewRight)) };
  }
  private settle(snap: boolean) {
    const cells = this.current(), cell = cells[cellAt(cells, this.anchor)];
    if (cell && this.content) this.viewStart = viewStartFor(this.viewStart, cell, this.anchor === null, this.content.now, this.span);
    this.onMove(snap);
  }
}

const anchorOf = (cell: Cell) => cell.live ? null : cell.start;
function sameCells(a: Cell[], b: Cell[]) {
  return a.length === b.length && a.every((cell, index) => {
    const other = b[index];
    return cell.start === other.start && cell.end === other.end && cell.live === other.live && cell.focusable === other.focusable
      && cell.program?.title === other.program?.title && cell.program?.description === other.program?.description && cell.program?.startUtcMillis === other.program?.startUtcMillis;
  });
}

// The cursor of the Sports page and where everything stands (Android's SportsBoard.kt), in pixels.
// Nothing is drawn here; board.ts reads the targets and lets them glide.
import type { Card } from "./hub";

export interface Pill { key: string; label: string; selected?: boolean; dot?: boolean; tool?: boolean }
export interface Row { id: string; title: string; count: number; /** What is on now gets larger cards. */ big: boolean; cards: Card[] }
export interface Content { /** The filter and day. Another one starts at the top again. */ view: string; pills: Pill[]; rows: Row[]; loading: boolean }
export interface PillLayout { lefts: number[]; widths: number[]; filtersEnd: number }
export interface Box { left: number; top: number; right: number; bottom: number }

export const LEFT = 56, PILL_HEIGHT = 56, PILL_GAP = 12, FIRST_ROW = 84, ROW_TITLE = 44, ROW_GAP = 30, NEXT_ROW = 80, WIDTH = 1920;
export const PILLS = -1, PILL_DAY = "day";
const PEEK = 88, ROW_MARGIN = 12;
export const columnsOf = (big: boolean) => big ? 3 : 4;
export const heightOf = (big: boolean) => big ? 240 : 164;
export const gapOf = (big: boolean) => big ? 25 : 24;
export const cardWidth = (big: boolean) => (WIDTH - 2 * LEFT - (columnsOf(big) - 1) * gapOf(big)) / columnsOf(big);
export const cardStep = (big: boolean) => cardWidth(big) + gapOf(big);

const between = (value: number, low: number, high: number) => Math.max(low, Math.min(high, value));
const gameOf = (key: string) => key.slice(key.indexOf("|") + 1);
function nearest(count: number, from: number, left: (index: number) => number): number {
  let best = 0, off = Infinity;
  for (let index = 0; index < count; index++) { const now = Math.abs(left(index) - from); if (now < off) { off = now; best = index; } }
  return best;
}

export class BoardState {
  content: Content | null = null;
  /** The row of the cursor; PILLS is the row of buttons above the games. */
  row = PILLS; column = 0;
  scrollTo = 0; pillsTo = 0; ring: Box = { left: 0, top: 0, right: 2, bottom: 2 };
  layout: PillLayout | null = null;
  measure: (pills: Pill[]) => PillLayout = (pills) => ({ lefts: pills.map(() => 0), widths: pills.map(() => 0), filtersEnd: 0 });
  /** The targets changed: glide there, or stand there at once. */
  onMove: (snap: boolean) => void = () => undefined;
  private shown: Content | null = null;
  private height = 932; private tops: number[] = [];
  private moved = false;
  private firsts = new Map<string, number>();
  /** The game the viewer went to. It keeps the cursor when it is gone for a moment and comes back. */
  private cursorRow: string | null = null; private cursorKey: string | null = null;

  top(row: number) { return this.tops[row] ?? FIRST_ROW; }
  first(row: Row) { return this.firsts.get(row.id) ?? 0; }
  pill() { return this.row === PILLS ? this.content?.pills[this.column] : undefined; }
  card() { return this.content?.rows[this.row]?.cards[this.column]; }

  /** Sports was chosen in the menu: start at the first game, not where the last visit ended. */
  startOver() {
    this.moved = false;
    this.firsts.clear();
    const { content } = this, some = Boolean(content?.rows.length);
    this.row = some ? 0 : PILLS;
    this.column = !some && content ? this.selectedPill(content) : 0;
    this.remember();
    this.settle(true);
  }
  private remember() { this.cursorRow = this.content?.rows[this.row]?.id ?? null; this.cursorKey = this.card()?.key ?? null; }

  update(latest: Content) {
    const previous = this.content;
    // Back from a game the page is built again: what it showed stays until it is ready.
    const next = latest.loading && !latest.rows.length && previous && previous.view === latest.view && previous.rows.length ? { ...latest, rows: previous.rows } : latest;
    if (previous === next || this.shown === latest) return;
    this.shown = latest;
    this.content = next;
    if (previous?.pills !== next.pills || !this.layout) this.layout = this.measure(next.pills);
    const oldTop = this.top(this.row), oldTops = this.tops;
    let y = FIRST_ROW;
    this.tops = next.rows.map((row) => { const at = y; y += ROW_TITLE + heightOf(row.big) + ROW_GAP; return at; });
    const otherView = previous !== null && previous.view !== next.view;
    if (otherView) { this.firsts.clear(); if (this.row !== PILLS) this.moved = false; }
    let jump = previous === null || otherView;
    if (!next.rows.length) {
      if (this.row !== PILLS) { this.row = PILLS; this.column = this.selectedPill(next); jump = true; this.moved = false; } else this.column = this.pillAfter(previous, next);
    } else if (this.row === PILLS && this.moved) {
      // On a filter: it was just chosen there, and the games change below it.
      this.column = this.pillAfter(previous, next);
    } else if (!this.moved || otherView) {
      jump = jump || this.row !== 0 || this.column !== 0 || oldTops.length !== this.tops.length || oldTops.some((top, index) => top !== this.tops[index]);
      this.row = this.column = 0;
      this.remember();
    } else if (this.moveWithGame(next)) {
      // Followed, or it has begun: the game has a place in another row now, and the cursor goes with it.
      jump = true;
    } else {
      const known = next.rows.findIndex(({ id }) => id === this.cursorRow), target = known >= 0 ? known : Math.min(this.row, next.rows.length - 1);
      const { cards, id } = next.rows[target], found = cards.findIndex(({ key }) => key === this.cursorKey);
      const at = found >= 0 ? found : Math.min(this.column, cards.length - 1), first = this.firsts.get(id);
      // Cards were added or removed before this one: the picture stays, the numbers change.
      if (first !== undefined && at !== this.column) { this.firsts.set(id, Math.max(0, first + at - this.column)); jump = true; }
      if (target !== this.row || this.top(target) !== oldTop) {
        // From the top of the page a new first row just comes in above.
        if (this.scrollTo > 0) this.scrollTo += this.top(target) - oldTop;
        jump = true;
      }
      this.row = target; this.column = at;
    }
    this.settle(jump);
  }
  private moveWithGame(next: Content): boolean {
    const key = this.cursorKey;
    if (!key || next.rows.some(({ id, cards }) => id === this.cursorRow && cards.some((card) => card.key === key))) return false;
    for (let index = 0; index < next.rows.length; index++) {
      const at = next.rows[index].cards.findIndex((card) => gameOf(card.key) === gameOf(key));
      if (at >= 0) { this.row = index; this.column = at; this.remember(); return true; }
    }
    return false;
  }
  resize(height: number) { if (height !== this.height) { this.height = height; if (this.content) this.settle(false); } }
  /** The letters are ready, or another language: the pills got another width. */
  remeasure() { if (this.content) { this.layout = this.measure(this.content.pills); this.settle(true); } }

  private selectedPill(content: Content) { return Math.max(0, content.pills.findIndex((pill) => pill.selected && pill.key !== PILL_DAY)); }
  private pillAfter(previous: Content | null, next: Content) {
    const key = previous?.pills[this.column]?.key, at = key ? next.pills.findIndex((pill) => pill.key === key) : -1;
    return at >= 0 ? at : this.selectedPill(next);
  }

  /** Up and Down go to what is right above or below. Returns false above the pills. */
  moveRows(delta: number): boolean {
    const { content, layout } = this;
    if (!content) return false;
    const target = between(this.row + delta, PILLS, content.rows.length - 1), from = this.ring.left;
    if (target === this.row) return delta > 0;
    if (target === PILLS) this.moveTo(PILLS, layout ? nearest(content.pills.length, from, (index) => layout.lefts[index] - (content.pills[index].tool ? 0 : this.pillsTo)) : 0);
    else {
      const to = content.rows[target], first = this.first(to), step = cardStep(to.big);
      this.moveTo(target, first + nearest(Math.min(columnsOf(to.big), to.cards.length - first), from, (index) => LEFT + index * step));
    }
    return true;
  }
  /** Right and Left. Returns false at the start of the row. */
  moveColumns(delta: number): boolean {
    const { content } = this;
    if (!content) return false;
    const count = this.row === PILLS ? content.pills.length : content.rows[this.row]?.cards.length ?? 0;
    const target = between(this.column + delta, 0, Math.max(0, count - 1));
    if (target === this.column) return delta > 0;
    this.moveTo(this.row, target);
    return true;
  }
  moveTo(row: number, column: number) { this.row = row; this.column = column; this.remember(); this.moved = true; this.settle(false); }

  private stop(row: number) { return row === 0 ? 0 : this.top(row) - ROW_MARGIN; }
  private settle(snap: boolean) {
    const { content, layout, row, column } = this;
    if (!content) return;
    if (row === PILLS) {
      this.scrollTo = 0;
      const pill = content.pills[column];
      if (!layout || !pill) return;
      const left = layout.lefts[column], right = left + layout.widths[column], room = layout.filtersEnd;
      if (!pill.tool) {
        const last = content.pills.reduce((found, { tool }, index) => tool ? found : index, 0), end = layout.lefts[last] + layout.widths[last];
        // Part of the next one stays in view, so it is clear that there is more.
        const low = Math.min(right + PEEK - room, left - LEFT), high = Math.max(left - PEEK - LEFT, right + PEEK - room);
        this.pillsTo = between(between(this.pillsTo, low, high), 0, Math.max(0, end - room));
      }
      const x = left - (pill.tool ? 0 : this.pillsTo);
      this.ring = { left: x, top: 0, right: x + layout.widths[column], bottom: PILL_HEIGHT };
    } else {
      const current = content.rows[row];
      if (!current) return;
      const columns = columnsOf(current.big);
      const first = Math.min(between(this.first(current), Math.max(0, column - columns + 1), column), Math.max(0, current.cards.length - columns));
      this.firsts.set(current.id, first);
      const left = LEFT + (column - first) * cardStep(current.big), top = this.top(row) + ROW_TITLE, bottom = top + heightOf(current.big);
      this.ring = { left, top, right: left + cardWidth(current.big), bottom };
      // Always starts on a whole row, never halfway through the cards of one.
      const least = Math.max(this.scrollTo, bottom + (row < content.rows.length - 1 ? NEXT_ROW : ROW_GAP) - this.height) - 1;
      let to = this.stop(row);
      for (let index = 0; index <= row; index++) if (this.stop(index) >= least) { to = this.stop(index); break; }
      this.scrollTo = to;
    }
    this.onMove(snap);
  }
}

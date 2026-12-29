// Draws the Sports page (Android's SportsBoardPainter.kt). A card is built once and then only moves:
// a step moves the page, one row and the ring, and costs no layout.
import { icons } from "~/ui/icons";
import { initialsOf } from "../model";
import { escape, make, Spring, widthOf } from "../surface";
import { cardStep, cardWidth, columnsOf, FIRST_ROW, heightOf, LEFT, PILL_GAP, PILL_HEIGHT, ROW_GAP, ROW_TITLE, WIDTH, type BoardState, type Content, type Pill, type PillLayout, type Row } from "./boardState";
import type { Card, CardTeam } from "./hub";
import { lookOf, onLook, teamColor } from "./pictures";

const PILL_PAD = 24, DOT_ROOM = 21, MAX_CARDS = 60, NEAR = 0.2;
interface Drawn { element: HTMLElement; row: string; says: string; used: number }
interface Track { element: HTMLElement; title: HTMLElement; count: HTMLElement; cards: HTMLElement; offset: Spring; says: string }

export class Board {
  private page: HTMLElement; private filters: HTMLElement; private tools: HTMLElement; private pillClip: HTMLElement; private fade: HTMLElement; private ring: HTMLElement; private waiting: HTMLElement;
  private tracks = new Map<string, Track>();
  private cards = new Map<string, Drawn>();
  private uses = 0;
  private scroll = new Spring(); private pillScroll = new Spring();
  private left = new Spring(); private top = new Spring(); private right = new Spring(); private bottom = new Spring();
  private frame = 0; private last = 0; private ahead = 0; private repaint = 0;
  private height = 932; private pills: Pill[] | null = null;
  private stopLooks: () => void;

  constructor(private root: HTMLElement, private state: BoardState) {
    root.textContent = "";
    this.page = make("board-page", root);
    this.pillClip = make("board-pills", this.page);
    this.filters = make("board-filters", this.pillClip);
    this.fade = make("board-pills-fade", this.pillClip);
    this.tools = make("board-tools", this.page);
    this.waiting = make("board-waiting", this.page);
    this.ring = make("board-ring", this.page);
    make("board-fade", root);
    state.measure = (pills) => this.measure(pills);
    state.onMove = (snap) => this.move(snap);
    // A badge that comes in changes the cards of that team, a few at once.
    this.stopLooks = onLook(() => { this.repaint ||= requestAnimationFrame(() => { this.repaint = 0; this.paint(); }); });
    state.remeasure();
  }
  layout(height: number) { this.height = height; this.root.style.height = `${height}px`; this.state.resize(height); this.paint(); }
  setActive(active: boolean) { this.root.classList.toggle("is-active", active); }

  private measure(pills: Pill[]): PillLayout {
    const widths = pills.map(({ label, dot }) => Math.ceil(Math.min(360, widthOf(label, "600 24px"))) + 2 * PILL_PAD + (dot ? DOT_ROOM : 0));
    const lefts = pills.map(() => 0);
    let left = LEFT, right = WIDTH - LEFT;
    pills.forEach(({ tool }, index) => { if (!tool) { lefts[index] = left; left += widths[index] + PILL_GAP; } });
    for (let index = pills.length - 1; index >= 0; index--) if (pills[index].tool) { right -= widths[index]; lefts[index] = right; }
    return { lefts, widths, filtersEnd: pills.some(({ tool }) => tool) ? right - 20 : WIDTH };
  }

  private move(snap: boolean) {
    const { state } = this, { ring, content } = state;
    const targets: Array<[Spring, number]> = [[this.scroll, state.scrollTo], [this.pillScroll, state.pillsTo], [this.left, ring.left], [this.top, ring.top], [this.right, ring.right], [this.bottom, ring.bottom]];
    if (content) this.keepTracks(content);
    content?.rows.forEach((row) => { const track = this.tracks.get(row.id); if (track) targets.push([track.offset, state.first(row) * cardStep(row.big)]); });
    for (const [spring, to] of targets) if (snap) spring.snap(to); else spring.to = to;
    this.paint();
    if (!snap && !this.frame) { this.last = performance.now(); this.frame = requestAnimationFrame(this.tick); }
  }
  private tick = (now: number) => {
    const seconds = Math.min(0.05, Math.max(0.001, (now - this.last) / 1000));
    this.last = now;
    // Not a short-circuit: every spring has to move.
    const done = [this.scroll, this.pillScroll, this.left, this.top, this.right, this.bottom, ...Array.from(this.tracks.values()).map(({ offset }) => offset)].map((spring) => spring.step(seconds, NEAR)).every(Boolean);
    this.place();
    this.frame = done ? 0 : requestAnimationFrame(this.tick);
  };

  private keepTracks(content: Content) {
    const ids = new Set(content.rows.map(({ id }) => id));
    this.tracks.forEach((track, id) => { if (!ids.has(id)) { track.element.remove(); this.tracks.delete(id); this.cards.forEach((card, key) => { if (card.row === id) this.cards.delete(key); }); } });
    content.rows.forEach((row, index) => {
      let track = this.tracks.get(row.id);
      if (!track) {
        const element = document.createElement("div");
        element.className = "board-row";
        this.page.insertBefore(element, this.ring);
        const head = make("board-row-head", element), title = document.createElement("b"), count = document.createElement("span");
        head.append(title, count);
        track = { element, title, count, cards: make("board-row-cards", element), offset: new Spring(), says: "" };
        track.offset.snap(this.state.first(row) * cardStep(row.big));
        this.tracks.set(row.id, track);
      }
      const says = `${row.title}|${row.count}`;
      if (track.says !== says) { track.says = says; track.title.textContent = row.title; track.count.textContent = String(row.count); }
      track.element.style.top = `${this.state.top(index)}px`;
    });
  }

  /** What is on screen, and after that the cards that come next, one per frame. */
  private paint() {
    const { content } = this.state;
    if (!content) return;
    this.paintPills(content.pills);
    const wait = !content.rows.length && content.loading;
    if (wait && !this.waiting.childElementCount) this.placeholders();
    this.waiting.hidden = !wait;
    const from = Math.min(this.scroll.at, this.scroll.to), to = Math.max(this.scroll.at, this.scroll.to) + this.height;
    const later: Array<[Row, number]> = [];
    content.rows.forEach((row, index) => {
      const top = this.state.top(index), seen = top < to && top + ROW_TITLE + heightOf(row.big) > from, near = index >= this.state.row - 1 && index <= this.state.row + 3;
      const track = this.tracks.get(row.id);
      if (!track) return;
      track.element.style.visibility = seen || near ? "" : "hidden";
      if (!seen && !near) return;
      const step = cardStep(row.big), columns = columnsOf(row.big), first = Math.max(0, Math.floor((Math.min(track.offset.at, track.offset.to) - LEFT) / step)), last = Math.ceil(Math.max(track.offset.at, track.offset.to) / step) + columns;
      for (let column = first; column <= last && column < row.cards.length; column++) if (seen) this.card(row, column); else later.push([row, column]);
      if (row.cards[last + 1]) later.push([row, last + 1]);
    });
    this.trim(content);
    this.place();
    cancelAnimationFrame(this.ahead);
    const prepare = () => {
      const next = later.shift();
      if (!next || this.state.content !== content) return;
      this.card(next[0], next[1]);
      this.ahead = requestAnimationFrame(prepare);
    };
    this.ahead = requestAnimationFrame(prepare);
  }
  private trim(content: Content) {
    const keys = new Set<string>();
    content.rows.forEach((row) => row.cards.forEach(({ key }) => keys.add(key)));
    this.cards.forEach((card, key) => { if (!keys.has(key)) { card.element.remove(); this.cards.delete(key); } });
    if (this.cards.size <= MAX_CARDS) return;
    Array.from(this.cards).sort((a, b) => a[1].used - b[1].used).slice(0, this.cards.size - MAX_CARDS).forEach(([key, card]) => { card.element.remove(); this.cards.delete(key); });
  }

  private card(row: Row, column: number) {
    const card = row.cards[column], track = this.tracks.get(row.id);
    if (!track) return;
    let drawn = this.cards.get(card.key);
    if (!drawn) { drawn = { element: make("", track.cards), row: row.id, says: "", used: 0 }; this.cards.set(card.key, drawn); }
    drawn.used = ++this.uses;
    drawn.element.style.left = `${LEFT + column * cardStep(row.big)}px`;
    const looks = card.teams.map((team) => lookOf(team.name, team.badge, team.sport));
    const colors = row.big ? card.teams.map((team, index) => teamColor(looks[index], team.name)) : [];
    const says = JSON.stringify([card, row.big, colors, looks.map(({ small }) => small)]);
    if (says === drawn.says) return;
    drawn.says = says;
    drawn.element.className = `board-card ${row.big ? "is-big" : ""}`;
    drawn.element.style.width = `${cardWidth(row.big)}px`;
    drawn.element.innerHTML = this.draw(card, row.big, colors, looks.map(({ small }) => small));
  }
  private draw(card: Card, big: boolean, colors: string[], crests: Array<string | null>): string {
    const time = `<span class="board-time">${card.live ? "<i></i>" : ""}${escape(card.time)}</span>`, bell = card.reminded ? `<svg class="board-bell" viewBox="0 0 24 24">${icons.notifications}</svg>` : "";
    const other = `<span class="board-quiet">${escape((big ? card.competition : card.competition ?? card.channel) ?? "")}</span>`;
    // On a large card the competition comes first and the channel goes below; a small one starts with the time.
    const head = `<div class="board-card-head">${big ? other + bell + time : time + bell + other}</div>`;
    const team = ({ name, flag, score }: CardTeam, index: number) => {
      const crest = crests[index] ? `<img src="${escape(crests[index]!)}" alt="">` : flag ? `<em>${flag}</em>` : `<u>${escape(initialsOf(name))}</u>`;
      return `<div class="board-team"><span class="board-crest">${crest}</span><b>${escape(name)}</b>${score === null ? "" : `<strong>${score}</strong>`}</div>`;
    };
    const tint = colors.length === 2 ? `<div class="board-tint"><i style="background:linear-gradient(${colors[0]} 30%, ${colors[1]} 74%)"></i></div>` : "";
    return `${tint}${head}${card.teams.length ? card.teams.map(team).join("") : `<div class="board-title"><b>${escape(card.title)}</b></div>`}${big && card.channel ? `<div class="board-channel">${escape(card.channel)}</div>` : ""}`;
  }

  private paintPills(pills: Pill[]) {
    if (this.pills === pills) return;
    this.pills = pills;
    const layout = this.state.layout;
    if (!layout) return;
    const draw = ({ label, selected, dot, tool }: Pill, index: number) => `<div class="board-pill${selected ? " is-on" : ""}${tool ? " is-tool" : ""}" style="left:${layout.lefts[index]}px;width:${layout.widths[index]}px">${dot ? "<i></i>" : ""}<span>${escape(label).replace("▾", "<s>▾</s>")}</span></div>`;
    this.filters.innerHTML = pills.map((pill, index) => pill.tool ? "" : draw(pill, index)).join("");
    this.tools.innerHTML = pills.map((pill, index) => pill.tool ? draw(pill, index) : "").join("");
    this.pillClip.style.width = `${layout.filtersEnd}px`;
  }
  private placeholders() {
    let y = FIRST_ROW, html = "";
    for (const big of [true, false, false]) {
      html += `<i style="left:${LEFT}px;top:${y + 6}px;width:180px;height:22px;border-radius:6px"></i>`;
      y += ROW_TITLE;
      for (let column = 0; column < columnsOf(big); column++) html += `<i style="left:${LEFT + column * cardStep(big)}px;top:${y}px;width:${cardWidth(big)}px;height:${heightOf(big)}px"></i>`;
      y += heightOf(big) + ROW_GAP;
    }
    this.waiting.innerHTML = html;
  }

  /** Everything that moves with a step. */
  private place() {
    const { state } = this, { content, layout } = state;
    if (!content) return;
    this.page.style.transform = `translate3d(0, ${-Math.round(this.scroll.at)}px, 0)`;
    this.filters.style.transform = `translate3d(${-Math.round(this.pillScroll.at)}px, 0, 0)`;
    if (layout) {
      const last = content.pills.reduce((found, { tool }, index) => tool ? found : index, -1);
      this.fade.hidden = last < 0 || layout.lefts[last] + layout.widths[last] - this.pillScroll.at <= layout.filtersEnd;
    }
    this.tracks.forEach(({ cards, offset }) => { cards.style.transform = `translate3d(${-Math.round(offset.at)}px, 0, 0)`; });
    const width = this.right.at - this.left.at, height = this.bottom.at - this.top.at;
    // From round on a pill to a card corner, as the ring grows.
    const grown = Math.max(0, Math.min(1, (height - PILL_HEIGHT) / (heightOf(false) - PILL_HEIGHT)));
    this.ring.style.transform = `translate3d(${this.left.at}px, ${this.top.at}px, 0)`;
    this.ring.style.width = `${Math.max(0, width)}px`;
    this.ring.style.height = `${Math.max(0, height)}px`;
    this.ring.style.borderRadius = `${28 - 14 * grown}px`;
  }

  destroy() {
    [this.frame, this.ahead, this.repaint].forEach((id) => cancelAnimationFrame(id));
    this.stopLooks();
    this.state.onMove = () => undefined;
  }
}

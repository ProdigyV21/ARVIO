// The tile view of Live TV: which rows it has. Pure, so tests can use it without a page.
import type { IptvChannel, IptvNowNext, IptvProgram } from "./types";

export type TileSection = { id: string; title: string; channels: IptvChannel[]; /** Opens the whole section; without it every channel is shown here. */ openable?: boolean; rows?: number };
export type TileRow = { key: string; section: TileSection; first: boolean; channels: IptvChannel[]; /** Channels behind the "All" tile that ends the row. */ more: number };

const MIN_TILE = 168;
const GAP = 14;

/** Two on a phone, more where there is room. */
export function tileColumns(width: number): number {
  return Math.max(2, Math.min(10, Math.floor((width + GAP) / (MIN_TILE + GAP))));
}

/** A section that opens shows its first channels, and ends with a tile for the rest. */
export function tileRows(sections: TileSection[], columns: number): TileRow[] {
  const rows: TileRow[] = [];
  for (const section of sections) {
    if (!section.channels.length) continue;
    const room = section.openable ? columns * (section.rows ?? (columns < 4 ? 2 : 1)) : Infinity;
    const cut = section.channels.length > room;
    const shown = cut ? section.channels.slice(0, room - 1) : section.channels;
    for (let at = 0; at < shown.length; at += columns) {
      const channels = shown.slice(at, at + columns);
      rows.push({ key: `${section.id}:${at}`, section, first: at === 0, channels, more: cut && at + columns >= shown.length ? section.channels.length - shown.length : 0 });
    }
  }
  return rows;
}

/** What is on at `now`; the guide entry itself was made when the guide was loaded, which can be hours ago. */
export function programAt(guide: IptvNowNext | undefined, now: number): IptvProgram | undefined {
  if (!guide) return undefined;
  const on = (program?: IptvProgram) => Boolean(program && program.startUtcMillis <= now && program.endUtcMillis > now);
  return [guide.now, guide.next, guide.later].find(on) ?? guide.upcoming?.find(on);
}

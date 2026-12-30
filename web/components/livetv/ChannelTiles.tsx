"use client";
import { ChevronRight, Play, Star } from "lucide-react";
import { memo, useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState, type KeyboardEvent as ReactKeyboardEvent } from "react";
import { ChannelLogo } from "@/components/livetv/ChannelLogo";
import { usePressHandlers, useVisibility, type GuideCallbacks } from "@/components/livetv/GuideGrid";
import { VirtualList } from "@/components/ui/VirtualList";
import { programAt, tileColumns, tileRows, type TileRow, type TileSection } from "@/lib/channelTiles";
import { useDirection, useTranslation } from "@/lib/i18n";
import { sharedChannelPrefix, withoutCategoryPrefix } from "@/lib/iptvCategoryFilter";
import type { IptvChannel, IptvSnapshot } from "@/lib/types";
import { uiLocales } from "@/lib/uiLocale";

const rowKey = (row: TileRow) => row.key;

/** Channels as tiles: logo, name and, where a guide knows it, what is on. */
export function ChannelTiles({ sections, favorites, nowNext, selectedId, playingId, callbacks, onOpenSection }: {
  sections: TileSection[];
  favorites: Set<string>;
  nowNext: IptvSnapshot["nowNext"];
  selectedId: string | null;
  playingId: string | null;
  callbacks: GuideCallbacks;
  onOpenSection: (id: string) => void;
}) {
  const translateUi = useTranslation();
  const rtl = useDirection() === "rtl";
  const root = useRef<HTMLDivElement>(null);
  const [columns, setColumns] = useState(0);
  const [clock, setClock] = useState(() => Date.now());
  useLayoutEffect(() => {
    const element = root.current;
    if (!element) return undefined;
    const measure = () => { if (element.clientWidth) setColumns(tileColumns(element.clientWidth - 32)); };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  useEffect(() => {
    const timer = window.setInterval(() => setClock(Date.now()), 60_000);
    return () => window.clearInterval(timer);
  }, []);
  const rows = useMemo(() => columns ? tileRows(sections, columns) : [], [sections, columns]);
  // The tag every channel of a category starts with is left off its tiles.
  const prefixes = useMemo(() => new Map(sections.map((section) => [section.id, sharedChannelPrefix(section.channels.slice(0, 60).map((channel) => channel.name))])), [sections]);

  const onKeyDown = (event: ReactKeyboardEvent<HTMLDivElement>) => {
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    const row = (event.target as HTMLElement).closest<HTMLElement>("[data-virtual-index]");
    if (!row) return;
    const tiles = Array.from(row.querySelectorAll<HTMLElement>(".livetv-tile-main"));
    const index = tiles.indexOf(event.target as HTMLElement);
    if (index < 0) return;
    const forward = event.key === (rtl ? "ArrowLeft" : "ArrowRight");
    const next = tiles[index + (forward ? 1 : -1)];
    // Back from the first tile: Live TV opens the categories.
    if (!next && !forward) return;
    event.preventDefault(); event.stopPropagation();
    next?.focus();
  };
  const focusTarget = useCallback((row: HTMLElement, from: HTMLElement) => {
    const x = from.getBoundingClientRect().left;
    let best: HTMLElement | undefined;
    for (const tile of row.querySelectorAll<HTMLElement>(".livetv-tile-main")) {
      if (!best || Math.abs(tile.getBoundingClientRect().left - x) < Math.abs(best.getBoundingClientRect().left - x)) best = tile;
    }
    return best;
  }, []);

  return <div ref={root} className="livetv-tiles" onKeyDown={onKeyDown}>
    {columns > 0 && <VirtualList items={rows} itemKey={rowKey} label={translateUi("Channels")} estimate={156} focusTarget={focusTarget} renderItem={(row) => <>
      {row.first && row.section.title && <h4 className="livetv-tiles-heading">
        {row.section.openable
          ? <button type="button" tabIndex={-1} onClick={() => onOpenSection(row.section.id)}><span>{row.section.title}</span><ChevronRight size={18} className="rtl-flip" aria-hidden="true" /></button>
          : <span>{row.section.title}</span>}
      </h4>}
      <div className="livetv-tiles-row" style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}>
        {row.channels.map((channel) => {
          const program = programAt(nowNext[channel.id], clock);
          return <ChannelTile key={channel.id} channel={channel} name={withoutCategoryPrefix(channel.name, prefixes.get(row.section.id) ?? "")}
            now={program?.title} progress={program ? Math.round((clock - program.startUtcMillis) / (program.endUtcMillis - program.startUtcMillis) * 100) : 0}
            favorite={favorites.has(channel.id)} selected={selectedId === channel.id} playing={playingId === channel.id} callbacks={callbacks} />;
        })}
        {row.more > 0 && <div className="livetv-tile">
          <button type="button" className="livetv-tile-main is-more" onClick={() => onOpenSection(row.section.id)}
            aria-label={`${translateUi("Show all")}: ${row.section.title}`}>
            <span className="livetv-tile-art"><b>+{row.more.toLocaleString(uiLocales())}</b></span>
            <span className="livetv-tile-name">{translateUi("Show all")}</span>
          </button>
        </div>}
      </div>
    </>} />}
  </div>;
}

const ChannelTile = memo(function ChannelTile({ channel, name, now, progress, favorite, selected, playing, callbacks }: {
  channel: IptvChannel;
  name: string;
  now?: string;
  progress: number;
  favorite: boolean;
  selected: boolean;
  playing: boolean;
  callbacks: GuideCallbacks;
}) {
  const translateUi = useTranslation();
  const tile = useRef<HTMLDivElement | null>(null);
  useVisibility(tile, channel.id, () => callbacks.onVisible(channel), "200px");
  const press = usePressHandlers(channel, callbacks);
  const star = favorite ? translateUi("Remove favorite") : translateUi("Add favorite");
  return <div ref={tile} data-channel-id={channel.id} className={`livetv-tile ${selected ? "is-selected" : ""} ${playing ? "is-playing" : ""}`} onFocus={() => callbacks.onFocusChannel(channel)}>
    <button type="button" className="livetv-tile-main" title={now ? `${channel.name} · ${now}` : channel.name}
      aria-label={[channel.name, now, favorite ? translateUi("Favorite") : "", playing ? translateUi("Playing") : ""].filter(Boolean).join(", ")} {...press}>
      <span className="livetv-tile-art">
        <ChannelLogo channel={channel} size={30} />
        {playing && <i className="livetv-tile-playing"><Play size={14} fill="currentColor" /></i>}
        {now && <span className="livetv-progress"><span style={{ width: `${Math.max(2, Math.min(100, progress))}%` }} /></span>}
      </span>
      <span className="livetv-tile-name">{name}</span>
      <span className="livetv-tile-now">{now ?? ""}</span>
    </button>
    {/* Remote users have the star in the menu behind a held OK, so it is not a focus stop. */}
    <button type="button" tabIndex={-1} className={`livetv-tile-star ${favorite ? "is-active" : ""}`} aria-label={star} title={star} onClick={() => callbacks.onToggleFavorite(channel)}>
      <Star size={16} fill={favorite ? "currentColor" : "none"} />
    </button>
  </div>;
});

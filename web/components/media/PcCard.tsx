"use client";

import { Check, Eye, EyeOff, Play, Plus } from "lucide-react";
import { createContext, useContext, useMemo, useState, type ReactNode } from "react";
import { useTranslation } from "@/lib/i18n";
import { usePcLayout } from "@/lib/pcLayout";
import { openAndPlay } from "@/lib/playIntent";
import { useAppPick } from "@/lib/store";
import type { MediaItem } from "@/lib/types";

/** Set by Home and Search outside TV browsers: rows and pages inside show posters, with buttons under a mouse. */
const PcHome = createContext<{ onPlay: (item: MediaItem) => void } | null>(null);
export const PcHomeProvider = PcHome.Provider;
export const usePcHome = () => useContext(PcHome);

/** The value for PcHomeProvider: Play opens the title and starts it. Null in TV browsers. */
export function usePcCards(onOpen: (item: MediaItem) => unknown) {
  const pc = usePcLayout();
  return useMemo(() => pc ? { onPlay: (item: MediaItem) => openAndPlay(item, onOpen) } : null, [pc, onOpen]);
}

/** A title card plus the buttons that appear while the mouse is on it. The menu of a right click or a long press has the same actions for keyboard and touch. */
export function PcCard({ item, wide, children }: { item: MediaItem; wide?: boolean; children: ReactNode }) {
  const [hovered, setHovered] = useState(false);
  // Only a real mouse: a tap also reports "enter", and a page that changes on it makes iPads and iPhones
  // wait for a second tap before they open the card.
  const over = (event: React.PointerEvent) => { if (event.pointerType === "mouse") setHovered(true); };
  // Move as well: coming back from a title, the page appears under a mouse that never "entered" the card.
  return (
    <div className={`pc-card ${wide ? "is-wide" : ""} ${hovered ? "is-hovered" : ""}`} onPointerEnter={over} onPointerMove={over} onPointerLeave={() => setHovered(false)}>
      {children}
      {hovered && <PcCardActions item={item} wide={wide} />}
    </div>
  );
}

function PcCardActions({ item, wide }: { item: MediaItem; wide?: boolean }) {
  const translateUi = useTranslation();
  const pc = usePcHome();
  const { watchlist, isWatched, toggleWatchlist, toggleWatched } = useAppPick("watchlist", "isWatched", "toggleWatchlist", "toggleWatched");
  const listed = watchlist.some((entry) => entry.mediaType === item.mediaType && entry.id === item.id);
  const watched = isWatched(item);
  const action = (label: string, icon: ReactNode, run: () => void, className = "", pressed?: boolean) => (
    <button type="button" tabIndex={-1} data-tv-skip className={`pc-card-action ${className}`} aria-label={`${label}: ${item.title}`} aria-pressed={pressed} title={label} onClick={run}>{icon}</button>
  );
  const play = action(translateUi("Play"), <Play size={wide ? 20 : 16} fill="currentColor" aria-hidden />, () => pc?.onPlay(item), "is-play");
  if (wide) return <div className="pc-card-overlay">{play}</div>;
  return (
    <div className="pc-card-overlay">
      {item.overview && <p>{item.overview}</p>}
      <div className="pc-card-actions">
        {play}
        {action(translateUi("Watchlist"),
          listed ? <Check size={17} aria-hidden /> : <Plus size={17} aria-hidden />, () => void toggleWatchlist(item), listed ? "is-on" : "", listed)}
        {action(watched ? translateUi("Watched") : translateUi("Mark Watched"),
          watched ? <EyeOff size={17} aria-hidden /> : <Eye size={17} aria-hidden />, () => void toggleWatched(item), watched ? "is-on" : "", watched)}
      </div>
    </div>
  );
}

"use client";
import { useEffect, useRef, useState, type KeyboardEvent as ReactKeyboardEvent, type PointerEvent as ReactPointerEvent } from "react";
import { BellRing, Ellipsis, Play, Tv } from "lucide-react";
import { useTranslation } from "@/lib/i18n";
import { guideSports, isOnAir, type SportsGuideEvent } from "@/lib/sportsGuide";
import { isNetworkEvent } from "@/lib/sportsExtras";
import { sizedSportsImage } from "@/lib/sportsImageSize";

/** A short press does the main thing; holding it (touch or a remote's OK), a right click or the menu key opens the rest. */
function usePressOrHold(onPress: () => void, onHold: () => void) {
  const timer = useRef<number | null>(null);
  const held = useRef(false);
  const downAt = useRef(0);
  const clear = () => { if (timer.current) window.clearTimeout(timer.current); timer.current = null; };
  useEffect(() => clear, []);
  return {
    onClick: () => { if (held.current) { held.current = false; return; } onPress(); },
    onContextMenu: (event: React.MouseEvent) => { event.preventDefault(); clear(); if (!held.current) onHold(); held.current = false; },
    onPointerDown: (event: ReactPointerEvent) => {
      held.current = false; downAt.current = 0;
      if (event.pointerType !== "touch") return;
      clear();
      timer.current = window.setTimeout(() => { held.current = true; onHold(); }, 550);
    },
    onPointerUp: clear, onPointerCancel: clear, onPointerLeave: clear,
    onKeyDown: (event: ReactKeyboardEvent) => {
      if (event.key === "ContextMenu") { event.preventDefault(); onHold(); return; }
      if (event.key !== "Enter") return;
      // Enter acts on key up, so holding OK can open the window instead.
      event.preventDefault();
      if (!event.repeat) { downAt.current = Date.now(); held.current = false; return; }
      if (downAt.current && !held.current && Date.now() - downAt.current > 450) { held.current = true; onHold(); }
    },
    onKeyUp: (event: ReactKeyboardEvent) => {
      if (event.key !== "Enter") return;
      event.preventDefault();
      const press = !held.current && downAt.current > 0;
      held.current = false; downAt.current = 0;
      if (press) onPress();
    }
  };
}

/** One match: a click starts it when it is live, and opens its window otherwise. */
export function SportsEventCard({ event, now, stamp, playsOn, compact, showArtwork, starts, starting, reminded, onPress, onOptions, onFocus, onMove, onArtworkUnavailable }: {
  event: SportsGuideEvent; now: number; stamp: string | null;
  /** Where the match plays, such as "Ziggo Sport +2". */
  playsOn: string;
  compact: boolean; showArtwork: boolean; starts: boolean; starting: boolean; reminded: boolean;
  onPress: () => void; onOptions: () => void; onFocus: (card: HTMLButtonElement) => void;
  onMove: (key: ReactKeyboardEvent<HTMLButtonElement>) => void; onArtworkUnavailable: () => void;
}) {
  const translateUi = useTranslation();
  const press = usePressOrHold(onPress, onOptions);
  const sport = guideSports.find(item => item.id === event.sportId)!;
  const network = isNetworkEvent(event);
  const live = !network && isOnAir(event, now);
  const label = <>{starting ? translateUi("Loading…") : stamp}{reminded && <BellRing size={12} aria-label={translateUi("Reminder on")} />}</>;
  return <div className="tv-event-cell">
    <button type="button" className={`tv-event-card${compact ? " is-schedule" : ""}${network ? " is-network" : ""}${starts ? " starts" : ""}`} aria-busy={starting || undefined}
      {...press} onFocus={focus => onFocus(focus.currentTarget)} onKeyDown={key => { press.onKeyDown(key); if (!key.defaultPrevented) onMove(key); }}>
      {compact ? (stamp || starting) && <span className={`tv-event-schedule-time${live ? " is-on-air" : ""}`}>{label}</span> : <div className="tv-event-art">
        {showArtwork && <EventArtwork event={event} onUnavailable={onArtworkUnavailable} />}
        <span className={`tv-event-stamp${live ? " is-on-air" : ""}`}>{label}</span>
        {starts && <span className={`tv-event-play${starting ? " is-starting" : ""}`} aria-hidden><Play size={22} fill="currentColor" /></span>}
      </div>}
      <strong>{event.title}</strong>
      <small className="tv-event-meta"><span className="tv-event-competition">{[event.sportId === "other" ? "" : translateUi(sport.title), event.competition].filter(Boolean).join(" · ")}</span>
        {(live || network) && playsOn && <span className="tv-event-plays-on">{starts ? <Play size={14} fill="currentColor" /> : <Tv size={16} />}<i>{playsOn}</i></span>}</small>
    </button>
    {starts && <button type="button" className="tv-event-more" title={translateUi("More options")} aria-label={`${translateUi("More options")}: ${event.title}`} onClick={onOptions}><Ellipsis size={20} /></button>}
  </div>;
}

// Ask TheSportsDB for a resized copy first; fall back to the original if the
// resized one is missing.
function useSizedImage(url: string | undefined, size: "medium" | "small") {
  const [fallback, setFallback] = useState<string | null>(null);
  const sized = sizedSportsImage(url, size);
  const src = fallback === url ? url : sized;
  return { src, canFallBack: src !== url, fallBack: () => setFallback(url ?? null) };
}

export function EventArtwork({ event, onUnavailable }: { event: SportsGuideEvent; onUnavailable?: () => void }) {
  const translateUi = useTranslation();
  const banner = useSizedImage(event.artwork, "medium");
  const home = useSizedImage(event.teamArtwork?.homeBadge, "small");
  const away = useSizedImage(event.teamArtwork?.awayBadge, "small");
  const [loadedUrl, setLoadedUrl] = useState<string | null>(null);
  const [badges, setBadges] = useState<string[]>([]);
  const loaded = Boolean(event.artwork) && loadedUrl === event.artwork;
  const pair = event.teamArtwork;
  const [bannerFailed, setBannerFailed] = useState(false);
  const [pairFailed, setPairFailed] = useState(false);
  useEffect(() => { setBannerFailed(false); setPairFailed(false); }, [event.artwork, pair?.homeBadge, pair?.awayBadge]);
  useEffect(() => { if ((!event.artwork || bannerFailed) && (!pair || pairFailed)) onUnavailable?.(); }, [event.artwork, bannerFailed, pair, pairFailed, onUnavailable]);
  const pairLoaded = pair && badges.includes(pair.homeBadge) && badges.includes(pair.awayBadge);
  return <div className="tv-event-image">
    {!loaded && pair && <div className="tv-event-teams" style={{ opacity: pairLoaded ? 1 : 0 }}>
      <img src={home.src} alt={pair.homeTeam ?? ""} loading="lazy" decoding="async" onLoad={() => setBadges(current => [...current, pair.homeBadge])} onError={() => home.canFallBack ? home.fallBack() : setPairFailed(true)} />
      <strong>{translateUi("VS")}</strong>
      <img src={away.src} alt={pair.awayTeam ?? ""} loading="lazy" decoding="async" onLoad={() => setBadges(current => [...current, pair.awayBadge])} onError={() => away.canFallBack ? away.fallBack() : setPairFailed(true)} />
    </div>}
    {event.artwork && <img src={banner.src} alt="" loading="lazy" decoding="async" style={{ opacity: loaded ? 1 : 0 }} onLoad={() => setLoadedUrl(event.artwork!)} onError={() => { setLoadedUrl(null); if (banner.canFallBack) banner.fallBack(); else setBannerFailed(true); }} />}
  </div>;
}

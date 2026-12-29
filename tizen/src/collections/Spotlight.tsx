// The title in focus above a grid of cards, and its picture behind the whole page
// (Android's CollectionSpotlight.kt). The Library and the collection pages share it.
import { useEffect, useState } from "react";
import { useAppSelector } from "@/lib/store";
import type { MediaItem } from "@/lib/types";
import { loadFacts, peekFacts, useImdb, type Facts } from "~/data/facts";
import { loadServices } from "~/data/providers";
import { lengthOf } from "~/home/Meta";
import { ImdbBadge, Img, sized, useT } from "~/ui/kit";

export interface Preview { item: MediaItem; facts: Facts | null; service: string | null }
const keyOf = (item: MediaItem | null) => item ? `${item.mediaType}:${item.id}:${item.homeServerItemId ?? ""}` : "";

/** Changes as a whole: the last title stays until everything about the next one is known. `scope`: another list starts afresh. */
export function usePreview(item: MediaItem | null, scope: string): Preview | null {
  const language = useAppSelector((state) => state.settings.language);
  const [ready, setReady] = useState<{ scope: string; preview: Preview } | null>(null);
  useEffect(() => {
    if (!item) { setReady(null); return undefined; }
    let active = true;
    const timer = window.setTimeout(() => {
      void Promise.all([loadFacts(item, language), loadServices(item, language)]).then(([facts, services]) => {
        if (active) setReady({ scope, preview: { item, facts, service: services[0]?.logo ?? item.networkLogos?.[0]?.logo ?? null } });
      });
    }, 100);
    return () => { active = false; window.clearTimeout(timer); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [keyOf(item), scope, language]);
  return item && ready?.scope === scope ? ready.preview : item && { item, facts: peekFacts(item, language), service: null };
}

export function CollectionBackdrop({ preview, hero }: { preview: Preview | null; hero?: string | null }) {
  const url = preview?.item.backdrop || preview?.facts?.backdrop || hero || "";
  const src = url && sized(url, 1280, "backdrop");
  const [shown, setShown] = useState<{ now: string; before: string }>({ now: "", before: "" });
  useEffect(() => {
    if (src === shown.now) return undefined;
    let active = true;
    const image = new Image();
    image.onload = () => { if (active) setShown((old) => ({ now: src, before: old.now })); };
    if (src) image.src = src; else setShown({ now: "", before: "" });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [src]);
  return <div className="cbackdrop">
    {shown.before && <img key={`b${shown.before}`} src={shown.before} alt="" />}
    {shown.now && <img key={shown.now} src={shown.now} alt="" className="is-new" />}
    <i />
  </div>;
}

function money(value: number): string | null {
  if (!(value > 0)) return null;
  const short = (by: number) => `$${(value / by).toLocaleString("en-US", { maximumFractionDigits: 1 })}`;
  return value >= 1e9 ? `${short(1e9)}B` : value >= 1e6 ? `${short(1e6)}M` : `$${value.toLocaleString("en-US")}`;
}

export function CollectionSpotlight({ title, preview, compact = false, description, className = "" }: { title: string; preview: Preview | null; compact?: boolean; description?: string | null; className?: string }) {
  const t = useT();
  const item = preview?.item ?? null, facts = preview?.facts ?? null;
  const imdb = useImdb(item, facts);
  const score = !imdb && item?.isHomeServer && Number(item?.rating) > 0 ? Number(item!.rating).toFixed(1) : null;
  const rated = Boolean(imdb || score), budget = item?.mediaType === "movie" ? money(item.budget || facts?.budget || 0) : null;
  const line = item ? [item.year || facts?.year, lengthOf(item, facts, t), facts?.age].filter(Boolean).join("  ·  ") : "";
  const name = item?.title ?? title;
  return <div className={`cspot ${compact ? "is-compact" : ""} ${className}`}>
    <span className="cspot-source">{title}</span>
    <div className="cspot-title"><Img src={facts?.logo ? sized(facts.logo, 560, "logo") : null} fallback={<b>{name}</b>} /></div>
    <span className="cspot-facts">{line}</span>
    <div className="cspot-brands">
      {imdb ? <ImdbBadge rating={imdb} size={13} /> : score && <b>TMDB {score}</b>}
      {preview?.service && <>{rated && <i />}<Img src={preview.service} className="cspot-service" /></>}
      {budget && <>{(rated || preview?.service) && <i />}<span>{t("Budget")} {budget}</span></>}
    </div>
    <p>{item?.overview || facts?.overview || description}</p>
  </div>;
}

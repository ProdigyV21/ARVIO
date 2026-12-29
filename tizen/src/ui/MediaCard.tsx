// The card of Android's MediaCard.kt outside Home: a picture with its title and one line below.
import { memo, useState, type ReactNode } from "react";
import type { MediaItem } from "@/lib/types";
import { useFacts } from "~/data/facts";
import { useSeen } from "~/home/Rows";
import { Icon, Img, sized, useT } from "./kit";
import { Poster } from "./Poster";

/** "TV Series · 12 Jan 2025": the line under a card in Library and in collections. */
export const useKindDate = () => {
  const t = useT();
  return (item: MediaItem) => {
    const [, year, month, day] = item.releaseDate?.match(/^(\d{4})-(\d\d)-(\d\d)/) ?? [];
    const date = year ? `${Number(day)} ${"Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split(" ")[Number(month) - 1]} ${year}` : item.year;
    return [t(item.mediaType === "tv" ? "TV Series" : "Movie"), date && `\u200E${date}`].filter(Boolean).join(" · ");
  };
};
/** "Series · 2024", in Search */
export const useKindYear = () => { const t = useT(); return (item: MediaItem) => [t(item.mediaType === "tv" ? "Series" : "Movie"), item.year].filter(Boolean).join(" · "); };

export const MediaCard = memo(function MediaCard({ item, width, wide = false, focused, title, sub, lines = 2, logo = true, art, badge, progress }: {
  item: MediaItem;
  /** In dp. */
  width: number; wide?: boolean; focused: boolean; title?: string; sub?: string; lines?: 1 | 2; logo?: boolean; art?: ReactNode; badge?: ReactNode; progress?: number;
}) {
  const seen = useSeen(item) && !art;
  const own = wide ? item.backdrop || item.image : item.image || item.backdrop;
  const facts = useFacts(!art && ((wide && logo) || !own) ? item : null, 160);
  const picture = own || (wide ? facts?.backdrop || facts?.poster : facts?.poster || facts?.backdrop);
  const [failed, setFailed] = useState("");
  const px = width * 2, tall = wide ? Math.round(px * 9 / 16) : Math.round(px * 1.5);
  const missing = !picture || failed === picture;
  return <div className={`mcard ${focused ? "is-on" : ""} ${wide ? "is-wide" : ""}`} style={{ width: px }}>
    <div className="mcard-art" style={{ height: tall }}>
      <div className="mcard-clip">
        {art ?? (missing ? <b className="mcard-none">{title ?? item.title}</b> : wide ? <Img src={sized(picture, px, item.backdrop ? "backdrop" : "poster")} className="cover" onFail={() => setFailed(picture)} /> : <Poster item={item} src={sized(picture, px)} className="cover" onFail={() => setFailed(picture)} />)}
        {wide && logo && !art && !missing && facts?.logo && <><i className="mcard-shade" /><Img src={sized(facts.logo, Math.round(px * 0.6), "logo")} className="mcard-logo" /></>}
        {badge}
        {Boolean(progress) && <span className="progress"><i style={{ width: `${progress}%` }} /></span>}
        {seen && <span className="mcard-seen"><Icon name="check" size={8} /></span>}
      </div>
    </div>
    <b className={`mcard-title ${lines === 1 ? "is-one" : ""}`}>{title ?? item.title}</b>
    {sub && <span className="mcard-sub">{sub}</span>}
  </div>;
});

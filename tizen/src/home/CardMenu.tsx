// The menu a long press (or Menu) opens on a card. It grows out of the card it belongs to.
import { useLayoutEffect, useRef, useState } from "react";
import { requestPlayOnOpen } from "@/lib/playIntent";
import { useAppPick } from "@/lib/store";
import type { MediaItem } from "@/lib/types";
import { peekFacts, useFacts } from "~/data/facts";
import { F, Overlay } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, Img, sized, useT } from "~/ui/kit";
import { MetaLine } from "./Meta";
import { AddToList, useCanAddToList } from "./AddToList";

export interface MenuFor { item: MediaItem; box: DOMRect | null; continuing?: boolean }

export function CardMenu({ menu, onClose, onOpen }: { menu: MenuFor; onClose: () => void; onOpen: (item: MediaItem) => void }) {
  const t = useT();
  const { item, box } = menu;
  const { watchlist, toggleWatchlist, toggleWatched, isWatched, removeFromContinueWatching } = useAppPick("watchlist", "toggleWatchlist", "toggleWatched", "isWatched", "removeFromContinueWatching");
  const listed = watchlist.some((entry) => entry.id === item.id && entry.mediaType === item.mediaType);
  const watched = item.isWatched || isWatched(item);
  const canList = useCanAddToList();
  const [listing, setListing] = useState(false);
  const facts = useFacts(item);
  const panel = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState<{ left: number; top: number; origin: string } | null>(null);
  useLayoutEffect(() => {
    const width = 648, height = panel.current!.offsetHeight, gap = 36, margin = 40;
    const lowest = Math.max(margin, 1080 - margin - height);
    if (box) {
      const top = Math.min(lowest, Math.max(margin, box.top + box.height / 2 - height / 2));
      if (box.right + gap + width <= 1920 - margin) return setPlace({ left: box.right + gap, top, origin: "0 50%" });
      if (box.left - gap - width >= margin) return setPlace({ left: box.left - gap - width, top, origin: "100% 50%" });
    }
    setPlace({ left: (1920 - width) / 2, top: Math.max(0, (1080 - height) / 2), origin: "50% 50%" });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  const rows: Array<[IconName, string, () => void]> = [
    ["play", "Play", () => { requestPlayOnOpen(item); onOpen(item); }],
    ["info", "Details", () => onOpen(item)],
    [listed ? "remove" : "add", listed ? "Remove from Watchlist" : "Add to Watchlist", () => void toggleWatchlist(item)],
    ...(canList ? [["list", "Add to list", () => setListing(true)] as [IconName, string, () => void]] : []),
    [watched ? "visibility" : "check", watched ? "Unwatched" : "Watched", () => void toggleWatched(item)],
    ...(menu.continuing ? [["close", "Delete", () => void removeFromContinueWatching(item)] as [IconName, string, () => void]] : [])
  ];
  if (listing) return <AddToList item={item} onClose={onClose} />;
  const logo = facts?.logo ?? peekFacts(item, "")?.logo, picture = item.backdrop || item.image;
  return (
    <Overlay onClose={onClose} className="card-menu-layer" onKey={(press) => { if (press.key === "menu" || press.key === "okLong") { return true; } return false; }}>
      {box ? <div className="card-menu-hole" style={{ left: box.left - 4, top: box.top - 4, width: box.width + 8, height: box.height + 8 }} /> : <div className="card-menu-dim" />}
      <div ref={panel} className="card-menu" style={place ? { left: place.left, top: place.top, transformOrigin: place.origin } : { opacity: 0 }}>
        {picture ? <div className="card-menu-art">
          <Img src={sized(picture, 648, "backdrop")} />
          <Img key={logo ?? ""} src={sized(logo, 380, "logo")} className="card-menu-logo" fallback={<h3>{item.title}</h3>} />
        </div> : <h3 className="card-menu-title">{item.title}</h3>}
        <div className="card-menu-facts"><MetaLine item={{ ...item, because: undefined, comingUp: undefined }} facts={facts} size={11} age={false} />{(item.overview || facts?.overview) && <p>{item.overview || facts?.overview}</p>}</div>
        <div className="card-menu-rows" data-group="" data-lock="all">
          {rows.map(([icon, label, action], index) => <F key={label} className="card-menu-row" auto={index === 0} onOk={() => { if (label !== "Add to list") onClose(); action(); }}><Icon name={icon} size={20} /><span>{t(label)}</span></F>)}
        </div>
      </div>
    </Overlay>
  );
}

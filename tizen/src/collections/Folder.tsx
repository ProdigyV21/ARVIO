// A folder that was opened on Home: its lists as rows, or its titles as a grid. The grids that the
// rows and the Filter button open lie on top (Android's CollectionDetailsScreen).
import { useEffect, useMemo, useRef, useState } from "react";
import { useAppPick } from "@/lib/store";
import type { CatalogConfig, CollectionSourceConfig, MediaItem, MediaType } from "@/lib/types";
import { useKidsFilter } from "@/lib/useKids";
import { useStable, useT } from "~/ui/kit";
import { GridPage } from "./Grid";
import { ServiceHome } from "./ServiceHome";
import { genresOn, gridCatalog, hasRows, missingAddons, pagesOf, sourceHolds, tabSources, takesGenres, titleOf, type Page } from "./service";

export interface GridWish { id: string; title: string; sources: CollectionSourceConfig[] | null; mixed: boolean; tab: MediaType }
interface Shelf { items: MediaItem[]; next: () => Promise<Page>; sources: CollectionSourceConfig[]; busy: boolean; more: boolean; failed: boolean; asked: boolean }
const TYPES: MediaType[] = ["movie", "tv"];

function FolderGrid({ folder, wish, hidden, onClose }: { folder: CatalogConfig; wish: GridWish | null; hidden: boolean; onClose: () => void }) {
  const t = useT();
  const { settings, addons, openDetails } = useAppPick("settings", "addons", "openDetails");
  const kids = useKidsFilter();
  const catalog = useMemo(() => wish?.sources ? { ...folder, collectionSources: wish.sources } : gridCatalog(folder), [folder, wish]);
  const narrow = takesGenres(catalog);
  const types = useMemo(() => { const held = TYPES.filter((type) => (catalog.collectionSources ?? []).some((source) => sourceHolds(source, type))); return held.length ? held : ["movie" as const]; }, [catalog]);
  const [type, setType] = useState<MediaType>(wish && types.includes(wish.tab) ? wish.tab : types[0]);
  const [genres, setGenres] = useState<Record<MediaType, number | null>>({ movie: null, tv: null });
  const [, renew] = useState(0);
  const shelves = useRef(new Map<string, Shelf>()), alive = useRef(true);
  useEffect(() => { alive.current = true; return () => { alive.current = false; }; }, []);
  const keyOf = (tab: MediaType) => `${tab}:${genres[tab] ?? ""}`;
  const shelfOf = (tab: MediaType): Shelf => {
    const known = shelves.current.get(keyOf(tab));
    if (known) return known;
    const sources = tabSources(catalog, tab, narrow ? genres[tab] : null);
    const shelf: Shelf = { items: [], sources, next: pagesOf(sources, wish?.mixed ?? String(folder.collectionGroup).toUpperCase() === "GENRE", tab, { language: settings.language, addons, servers: settings.homeServers }), busy: false, more: true, failed: false, asked: false };
    shelves.current.set(keyOf(tab), shelf);
    return shelf;
  };
  const load = useStable((tab: MediaType) => {
    const shelf = shelfOf(tab);
    if (shelf.busy || !shelf.more) return;
    shelf.busy = true;
    void shelf.next().then((page) => { shelf.items = [...shelf.items, ...page.items]; shelf.more = page.more; shelf.failed = page.failed; }).catch(() => { shelf.more = false; shelf.failed = true; }).then(() => {
      shelf.busy = false;
      shelf.asked = true;
      if (alive.current) renew((n) => n + 1);
    });
    renew((n) => n + 1);
  });
  const shelf = shelfOf(type), items = useMemo(() => kids.filter(shelf.items), [kids, shelf.items]);
  // The other tab follows once this one stands.
  useEffect(() => {
    if (shelf.items.length === 0 && !shelf.asked) load(type);
    const timer = window.setTimeout(() => types.forEach((other) => { if (other !== type && !shelfOf(other).asked) load(other); }), 1500);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [type, genres]);
  const missing = missingAddons(shelf.sources, addons);
  return <GridPage scope={keyOf(type)} title={wish?.title || titleOf(folder)} hero={folder.collectionHeroImageUrl} description={folder.collectionDescription} hidden={hidden}
    poster={settings.cardLayoutMode === "poster" && String(folder.collectionGroup).toUpperCase() !== "GENRE"} items={items} loading={!shelf.asked || (shelf.busy && !items.length)} more={shelf.busy || (shelf.more && !items.length)}
    empty={missing.length ? t("This collection needs an add-on that is not installed or is turned off: %1$s", missing.join(", ")) : t(shelf.failed ? "Failed to load collection" : "Nothing to show here yet.")}
    onNear={(index) => { if (shelf.asked && shelf.more && !shelf.busy && index >= items.length - 8) load(type); }} onOpen={(item) => void openDetails(item)} onClose={onClose}
    tabs={{ types, type, onType: setType, genres: narrow ? genresOn(type) : [], genre: genres[type], onGenre: (genre) => setGenres((old) => ({ ...old, [type]: genre })) }} />;
}

export function Folder({ folder, hidden, onClose }: { folder: CatalogConfig; hidden: boolean; onClose: () => void }) {
  const [wish, setWish] = useState<GridWish | null>(null);
  if (!hasRows(folder)) return <FolderGrid folder={folder} wish={null} hidden={hidden} onClose={onClose} />;
  return <>
    <ServiceHome folder={folder} hidden={hidden || Boolean(wish)} onGrid={setWish} onClose={onClose} />
    {wish && <FolderGrid key={wish.id} folder={folder} wish={wish} hidden={hidden} onClose={() => setWish(null)} />}
  </>;
}

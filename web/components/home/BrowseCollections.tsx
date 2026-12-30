"use client";
import "@/app/collections.css";

import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { useTranslation } from "@/lib/i18n";
import type { CatalogConfig, MediaItem } from "@/lib/types";
import { CollectionDetails } from "@/components/media/CollectionDetails";
import { CollectionTile } from "@/components/media/CustomCollectionRail";
import { RowTabs } from "./RowTabs";

const GAP = 14;
const isPosterTile = (folder: CatalogConfig) => String(folder.collectionTileShape).toUpperCase() === "POSTER";
// Home is unmounted while a title is open; coming back shows the same tab.
let lastRail = "";
let lastExpanded = false;

/** Every collection row of Home in one block: a tab per row, two lines of tiles, "View all" for the rest. */
export function BrowseCollections({ rails, onOpen, onCollectionOpenChange }: {
  rails: Array<{ catalog: CatalogConfig; folders: CatalogConfig[] }>;
  onOpen: (item: MediaItem) => void;
  onCollectionOpenChange?: (open: boolean) => void;
}) {
  const translateUi = useTranslation();
  const filled = rails.filter((rail) => rail.folders.length > 0);
  const [railId, setRailId] = useState(lastRail);
  const [expanded, setExpanded] = useState(lastExpanded);
  lastRail = railId;
  lastExpanded = expanded;
  const rail = filled.find((entry) => entry.catalog.id === railId) ?? filled[0];
  const [folderId, setFolderId] = useState<string | null>(null);
  const folder = rail?.folders.find((entry) => entry.id === folderId);
  const grid = useRef<HTMLDivElement | null>(null);
  const [width, setWidth] = useState(() => typeof window === "undefined" ? 1360 : window.innerWidth * 0.944);

  useLayoutEffect(() => {
    const node = grid.current;
    if (!node) return undefined;
    const measure = () => { if (node.clientWidth > 0) setWidth(node.clientWidth); };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(node);
    return () => observer.disconnect();
  }, []);

  const open = Boolean(folder);
  useEffect(() => {
    if (!open) return undefined;
    onCollectionOpenChange?.(true);
    return () => onCollectionOpenChange?.(false);
  }, [open, onCollectionOpenChange]);

  if (!rail) return null;
  const posters = isPosterTile(rail.folders[0]);
  // Tiles grow a little with the screen, so a big monitor does not get twenty tiny ones.
  const target = (posters ? 138 : 176) + Math.max(0, width - 1360) * 0.05;
  const columns = Math.max(3, Math.floor((width + GAP) / (target + GAP)));
  const firstLines = columns * (posters ? 1 : 2);
  const shown = expanded ? rail.folders : rail.folders.slice(0, firstLines);
  const title = translateUi("Browse");
  return (
    <section className="rail browse-collections" data-rail-id="collections">
      <div className="rail-head">
        <h3>{filled.length > 1 ? title : rail.catalog.name}</h3>
        {filled.length > 1 && <RowTabs label={title} active={rail.catalog.id} onSelect={setRailId}
          tabs={filled.map((entry) => ({ id: entry.catalog.id, label: entry.catalog.name }))} />}
        {rail.folders.length > firstLines && <button type="button" className="rail-view-all-link" aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>
          {expanded ? translateUi("Show less") : translateUi("View all")}
        </button>}
      </div>
      <div ref={grid} className="browse-grid" style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}>
        {shown.map((entry) => <CollectionTile key={`${entry.id}:${entry.collectionCoverImageUrl}`} folder={entry} onOpen={() => setFolderId(entry.id)} />)}
      </div>
      {folder && <CollectionDetails key={folder.id} catalog={folder} onBack={() => setFolderId(null)} onOpen={onOpen} />}
    </section>
  );
}

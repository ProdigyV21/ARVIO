import { useEffect, useState } from "react";
import { useAppPick } from "@/lib/store";
import type { CatalogConfig } from "@/lib/types";
import type { HomeRow } from "~/data/homeRows";
import { Details } from "~/details/Details";
import { Home } from "~/home/Home";
import { focusRoot, move, useKeys } from "~/ui/focus";
import { nav, usePage } from "~/ui/nav";
import { TopBar, useBackToBar } from "~/ui/TopBar";
import { Toasts } from "~/ui/Toast";

export function App() {
  const { view, settings, selected, activeStream, activeProfile, selectProfile, profiles } = useAppPick("view", "settings", "selected", "activeStream", "activeProfile", "selectProfile", "profiles");
  const [page] = usePage();
  const [folder, setFolder] = useState<CatalogConfig | null>(null);
  const [viewAll, setViewAll] = useState<HomeRow | null>(null);
  void folder; void viewAll; void profiles; void selectProfile; void focusRoot; void move; void useKeys; void nav;
  useEffect(() => { document.documentElement.classList.toggle("is-oled", settings.oledBlack === true); }, [settings.oledBlack]);
  useBackToBar(!selected && !activeStream);
  const covered = Boolean(selected || activeStream);
  return <>
    {activeProfile && view === "app" && <>
      <Home hidden={page !== "home" || covered} onFolder={setFolder} onViewAll={setViewAll} />
      {selected && <Details key={`${selected.mediaType}-${selected.id}`} item={selected} hidden={Boolean(activeStream)} />}
      {!activeStream && <TopBar onProfiles={() => undefined} />}
    </>}
    <Toasts />
  </>;
}

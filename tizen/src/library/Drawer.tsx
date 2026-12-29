// The panel with the order and the kind of titles (OledDrawer in WatchlistScreen.kt).
import type { LibrarySort } from "@/lib/librarySort";
import type { MediaType } from "@/lib/types";
import { Overlay } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { useT } from "~/ui/kit";
import { Oled } from "~/ui/Oled";
import { SORTS } from "./model";

const TYPES: Array<{ value: MediaType | null; label: string; icon?: IconName }> = [{ value: null, label: "All" }, { value: "movie", label: "Movies", icon: "movieO" }, { value: "tv", label: "Series", icon: "tv" }];

export function Drawer({ sort, type, types, onSort, onType, onReset, onRefresh, onClose }: { sort: LibrarySort; type: MediaType | null; types: boolean; onSort: (sort: LibrarySort) => void; onType: (type: MediaType | null) => void; onReset: () => void; onRefresh: () => void; onClose: () => void }) {
  const t = useT();
  return <Overlay className="lib-dim" onClose={onClose}>
    <div className="lib-drawer" data-scroll="y">
      <div className="lib-drawer-head"><h2>{t("Filters")}</h2><Oled label={t("Close")} icon="close" auto onOk={onClose} /></div>
      <h4>{t("Sort")}</h4>
      {SORTS.map((entry) => <Oled key={entry.value} label={t(entry.label)} chosen={entry.value === sort} trailing={entry.value === sort ? "checkO" : undefined} onOk={() => onSort(entry.value)} />)}
      {types && <>
        <h4 className="is-second">{t("Type")}</h4>
        <div className="lib-drawer-row">{TYPES.map((entry) => <Oled key={entry.label} compact label={t(entry.label)} icon={entry.icon} chosen={entry.value === type} onOk={() => onType(entry.value)} />)}</div>
        <div className="lib-drawer-row is-last">
          {(type || sort !== "added") && <Oled label={t("Reset")} onOk={onReset} />}
          <Oled label={t("Refresh")} onOk={onRefresh} />
        </div>
      </>}
    </div>
  </Overlay>;
}

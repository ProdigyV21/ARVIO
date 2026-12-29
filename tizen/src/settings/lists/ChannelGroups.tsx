// Which groups of a TV list are shown, and in what order (Android's IptvCategoriesPage.kt).
import { useEffect, useMemo, useState } from "react";
import { playlistGroups, replacePlaylistGroupOrder, setPlaylistGroupsVisible, type PlaylistGroup } from "@/lib/iptvGroups";
import { useAppPick } from "@/lib/store";
import { F, focusElement, Keys } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import { settingRow, useHeld } from "../held";
import { Single } from "../rows";

/** Rows drawn around the focus; a big provider has hundreds of groups. */
const AROUND = 12, ROW = 152;
const keyOf = (group: PlaylistGroup) => group.key;

export function ChannelGroups({ listId, onBack }: { listId: string; onBack: () => void }) {
  const t = useT();
  const { settings, updateSettings, iptvSnapshot, busy } = useAppPick("settings", "updateSettings", "iptvSnapshot", "busy");
  const [at, setAt] = useState(0);
  const channels = iptvSnapshot.allChannels ?? iptvSnapshot.channels;
  const groups = useMemo(() => playlistGroups(channels, listId, settings.groupOrder ?? [], settings.iptvGroupNames), [channels, listId, settings.groupOrder, settings.iptvGroupNames]);
  const hidden = useMemo(() => new Set(settings.hiddenGroupIds ?? []), [settings.hiddenGroupIds]);
  const { held, shown, hold, onKey } = useHeld(groups, keyOf, (next) => updateSettings({ groupOrder: replacePlaylistGroupOrder(settings.groupOrder ?? [], next.map(keyOf)) }));
  const allHidden = groups.length > 0 && groups.every((group) => hidden.has(group.key));
  const heldAt = held ? shown.findIndex((group) => group.key === held) : -1, middle = heldAt >= 0 ? heldAt : at;
  const from = Math.max(0, middle - AROUND), to = Math.min(shown.length, middle + AROUND + 1);
  // After the menu or form this was opened from has given the focus back.
  useEffect(() => { const timer = window.setTimeout(() => focusElement(settingRow("reset")), 0); return () => window.clearTimeout(timer); }, []);
  const show = (list: PlaylistGroup[], visible: boolean) => updateSettings({ hiddenGroupIds: setPlaylistGroupsVisible(settings.hiddenGroupIds ?? [], list, visible) });
  return <Keys onKey={(press) => {
    if (onKey(press)) return true;
    const chip = document.activeElement?.closest("[data-line]");
    if (press.key === "back" || (press.key === "left" && (!chip || chip.querySelector("[data-f]") === document.activeElement))) { if (!press.repeat || press.key === "back") onBack(); return true; }
    return false;
  }}>
    <h2 className="set-section">{t("Channel groups")}</h2>
    <Single id="reset" icon="refresh" title={t("Reset Order")} about={t("Put the groups back in their own order")} value={t("Reset")} onOk={() => updateSettings({ groupOrder: (settings.groupOrder ?? []).filter((key) => !key.startsWith(`${listId}|`)) })} />
    {groups.length > 0 && <Single id="bulk" icon={allHidden ? "visibility" : "visibilityOff"} title={t(allHidden ? "Show all" : "Hide all")} about={t(allHidden ? "Show every group of this list again" : "Hide every group of this list")} value={t("Reset")} onOk={() => show(groups, allHidden)} />}
    {!groups.length ? <p className="set-empty">{t(busy === "Loading TV" ? "Loading categories…" : "No categories available")}</p> : <div className="group-rows" style={{ paddingTop: from * ROW, paddingBottom: (shown.length - to) * ROW }}>
      {shown.slice(from, to).map((group, index) => {
        const off = hidden.has(group.key), lift = held === group.key;
        return <div key={group.key} className={`group-row ${lift ? "is-held" : ""}`} data-line="" data-row="" onFocus={() => setAt(from + index)}>
          {lift && <Icon name="swapVert" size={20} />}
          <span className="grow"><b>{group.label}</b><small>{t(off ? "Hidden" : "Visible")}</small></span>
          <F className="chip-button" data-setting={lift ? undefined : group.key} onOk={() => show([group], off)}><Icon name={off ? "visibilityOff" : "check"} size={16} /></F>
          <F className="chip-button" data-setting={lift ? group.key : undefined} onOk={() => { hold(group.key); window.setTimeout(() => focusElement(settingRow(group.key)), 0); }}><Icon name="swapVert" size={16} /></F>
        </div>;
      })}
    </div>}
  </Keys>;
}

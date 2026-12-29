// Which source is asked first when something plays (Android's StreamIntegrationsScreen.kt).
import { moveWithinSubset } from "@/lib/ordering";
import { serializeIdList, type SourceProvider } from "@/lib/sourceOrder";
import { useAppPick } from "@/lib/store";
import { allProviders, onThisTv, ownAddons, providerOn } from "~/data/sourceOrder";
import { F, focusElement } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import { Switch } from "../rows";

const ICONS = { home_server: "cloud", stremio_addons: "extensionF", iptv_vod: "liveTv", plugins: "widgets", telegram: "widgets" } as const;
export function SourcesPage() {
  const t = useT();
  const { settings, addons, setAddonsState, updateSettings } = useAppPick("settings", "addons", "setAddonsState", "updateSettings");
  const own = ownAddons(addons), all = allProviders(settings, addons), list = all.filter(onThisTv);
  const isOn = (item: SourceProvider) => providerOn(settings, addons, item);
  const about = (item: SourceProvider) => {
    const server = item.type === "home_server" && settings.homeServers.find((one) => `homeserver:${one.id}` === item.id);
    return server ? `${server.type.charAt(0).toUpperCase()}${server.type.slice(1)}${server.url ? ` • ${server.url}` : ""}` : item.type === "iptv_vod" ? "M3U / Xtream VOD" : item.detail || "Stremio Addon";
  };
  const save = (next: typeof own) => void setAddonsState(next).catch(() => {});
  const move = (at: number, by: number) => {
    if (!list[at + by]) return;
    const next = moveWithinSubset(all, (item) => item.id, list.map((item) => item.id), at, at + by), rank = new Map(next.map((item, index) => [item.id, index]));
    updateSettings({ streamProvidersCustomOrder: serializeIdList(next.map((item) => item.id)) });
    const place = (id: string) => rank.get(`stremio:${id}`) ?? Number.MAX_SAFE_INTEGER, sorted = [...own].sort((a, b) => place(a.id) - place(b.id));
    if (sorted.some((addon, index) => addon.id !== own[index].id)) save(sorted);
    // The button goes along with its row.
    window.setTimeout(() => focusElement(document.querySelector<HTMLElement>(`[data-provider="${CSS.escape(list[at].id)}"] ${by < 0 ? ".is-up" : ".is-down"}`)), 0);
  };
  const toggle = (item: SourceProvider) => {
    const on = !isOn(item);
    updateSettings({ streamProviderEnabledMap: { ...settings.streamProviderEnabledMap, [item.id]: on }, ...(on && settings.streamMacroEnabledMap?.[item.type] === false ? { streamMacroEnabledMap: { ...settings.streamMacroEnabledMap, [item.type]: true } } : {}) });
    if (item.type === "stremio_addons") save(own.map((addon) => `stremio:${addon.id}` === item.id ? { ...addon, enabled: on } : addon));
  };
  const mode = (value: "parallel" | "sequential", title: string, text: string) => <F className={`order-mode ${(settings.streamSearchMode ?? "parallel") === value ? "is-on" : ""}`} data-setting={`mode-${value}`} onOk={() => updateSettings({ streamSearchMode: value })}><b>{t(title)}</b><small>{t(text)}</small></F>;
  return <div className="order">
    <h3>{t("Search Mode")}</h3>
    <div className="order-modes" data-line="">{mode("parallel", "All at once", "Search all integrations simultaneously.")}{mode("sequential", "One by one", "Search integrations by priority.")}</div>
    <h3 className="is-list">{t("Integrations")}</h3><p>{t("Higher integrations are searched first.")}</p>
    <div className="order-list">{!list.length ? <p className="order-none">{t("No stream integrations configured. Add add-ons, plugins, home servers, IPTV playlists, or Telegram to set their playback order.")}</p>
      : list.map((item, index) => <div key={item.id} className="order-row" data-line="" data-provider={item.id}>
        <span className="order-icon"><Icon name={ICONS[item.type]} size={28} /></span>
        <span className="grow"><b>{item.label}</b><small>{about(item)}</small></span>
        <F className="order-switch" data-setting={item.id} onOk={() => toggle(item)}><Switch on={isOn(item)} /></F>
        {list.length > 1 && <><F className={`order-button is-up ${index ? "" : "is-end"}`} onOk={() => move(index, -1)}><Icon name="arrowUpward" size={18} /></F><F className={`order-button is-down ${index < list.length - 1 ? "" : "is-end"}`} onOk={() => move(index, 1)}><Icon name="arrowDownward" size={18} /></F></>}
      </div>)}</div>
  </div>;
}

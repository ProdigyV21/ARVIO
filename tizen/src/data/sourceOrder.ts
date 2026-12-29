// Settings > Sources > Source order: which sources are asked, and whose answer goes first.
import "./hiddenQualities";
import { effectiveProviderOrder, knownProviders, parseIdList, type SourceProvider } from "@/lib/sourceOrder";
import type { AppSettings, InstalledAddon, StreamSource } from "@/lib/types";

type Order = Pick<AppSettings, "homeServers" | "androidPluginRepositories" | "iptvPlaylists" | "streamProvidersCustomOrder" | "streamIntegrationsMacroOrder" | "streamMacroEnabledMap" | "streamProviderEnabledMap">;
export const ownAddons = (addons: InstalledAddon[]) => addons.filter((addon) => !addon.managedOrganizationId);

/** Everything in the saved order, also what only the Android app can use. */
export const allProviders = (settings: Order, addons: InstalledAddon[]): SourceProvider[] => effectiveProviderOrder(
  knownProviders({ homeServers: settings.homeServers, addons: ownAddons(addons), pluginRepositories: settings.androidPluginRepositories, playlists: settings.iptvPlaylists, existingOrder: parseIdList(settings.streamProvidersCustomOrder) }),
  settings.streamProvidersCustomOrder, settings.streamIntegrationsMacroOrder);
/** Telegram, plugins and portals are not searched on this TV. */
export const onThisTv = (item: SourceProvider) => item.type !== "telegram" && item.type !== "plugins" && item.detail !== "On your TV";

export function providerOn(settings: Order, addons: InstalledAddon[], item: SourceProvider): boolean {
  const id = item.id.slice(item.id.indexOf(":") + 1);
  const own: { id: string; enabled?: boolean }[] = item.type === "stremio_addons" ? addons : item.type === "home_server" ? settings.homeServers : settings.iptvPlaylists;
  return settings.streamMacroEnabledMap?.[item.type] !== false && (settings.streamProviderEnabledMap?.[item.id] ?? own.find((entry) => entry.id === id)?.enabled !== false);
}

const places = (settings: Order, addons: InstalledAddon[]) => allProviders(settings, addons).filter((item) => onThisTv(item) && providerOn(settings, addons, item));
/** The place of a source in that order; what is not in it comes last. */
export function sourcePlace(settings: Order, addons: InstalledAddon[]): (stream: StreamSource) => number {
  const list = places(settings, addons);
  return (stream) => {
    const type = stream.addonId === "home_server" ? "home_server" : stream.addonId === "iptv_xtream_vod" ? "iptv_vod" : null;
    const exact = list.findIndex((item) => type ? item.type === type && item.label === stream.addonName : item.id === `stremio:${stream.addonId}`);
    const at = exact < 0 && type ? list.findIndex((item) => item.type === type) : exact;
    return at < 0 ? 500 : at;
  };
}

// The search for sources (lib/store/details.ts) leaves out what is switched off here.
(globalThis as Record<string, unknown>).arvioSearched = <T extends { id: string }>(kind: "homeserver" | "iptv_playlist", list: T[] | undefined, settings: Order): T[] | undefined => {
  const type = kind === "homeserver" ? "home_server" : "iptv_vod";
  return settings.streamMacroEnabledMap?.[type] === false ? [] : list?.filter((entry) => settings.streamProviderEnabledMap?.[`${kind}:${entry.id}`] !== false);
};

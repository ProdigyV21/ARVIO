// 24/7 TV channels that installed add-ons list in their catalogs, shown in Live TV next to
// the IPTV playlists. Pure rules, the same as the Android app's AddonLiveChannels.kt:
//   - every add-on is its own source, `addon~<add-on id>`, and a channel is
//     `<source>:<meta id>`, so favourites, hidden categories and the channel order sync
//     with the phone and TV and treat an add-on like any other playlist;
//   - a channel has no stream address: add-on links are signed and expire, so the add-on is
//     asked when the channel is opened (addonLiveStreams.ts).
import type { AddonCatalog, InstalledAddon, IptvChannel, IptvSnapshot } from "./types";

export const ADDON_SOURCE_PREFIX = "addon~";

const liveTypes = new Set(["tv", "channel", "channels", "live", "livetv", "live_tv", "tvchannel", "tvchannels"]);

export type AddonLiveSource = { id: string; name: string; addon: InstalledAddon; catalogs: AddonCatalog[] };

export function isAddonChannelId(id: string | null | undefined): boolean {
  return Boolean(id?.startsWith(ADDON_SOURCE_PREFIX));
}

export function addonSourceId(addonId: string): string {
  return ADDON_SOURCE_PREFIX + (addonId.trim().toLowerCase().replace(/[^a-z0-9._-]/g, "_") || "addon");
}

/** The add-on's own id of a channel: everything after the source. */
export function addonChannelMetaId(channelId: string): string {
  return channelId.slice(channelId.indexOf(":") + 1);
}

function isLiveType(type: unknown): boolean {
  return typeof type === "string" && liveTypes.has(type.trim().toLowerCase());
}

function servesStreams(addon: InstalledAddon, type: string): boolean {
  return (addon.resources ?? []).some((resource) => {
    const name = typeof resource === "string" ? resource : resource.name;
    if (!/^streams?$/i.test(name ?? "")) return false;
    const types = typeof resource === "string" ? undefined : resource.types;
    return !types?.length || types.some((entry) => entry.toLowerCase() === type.toLowerCase());
  });
}

/** Catalogs of 24/7 channels: a live type the add-on streams, nothing required but paging. */
export function channelCatalogs(addon: InstalledAddon): AddonCatalog[] {
  if (addon.enabled === false || !addon.manifestUrl) return [];
  return (addon.catalogs ?? []).filter((catalog) => typeof catalog.id === "string" && isLiveType(catalog.type)
    && servesStreams(addon, catalog.type) && !catalog.extra?.some((extra) => extra.isRequired && extra.name !== "skip"));
}

/** Add-ons that can put channels into Live TV, in install order. */
export function addonLiveSources(addons: InstalledAddon[]): AddonLiveSource[] {
  const sources = new Map<string, AddonLiveSource>();
  for (const addon of addons) {
    const catalogs = channelCatalogs(addon);
    const id = addonSourceId(addon.id);
    if (catalogs.length && !sources.has(id)) sources.set(id, { id, name: addon.name || addon.id, addon, catalogs });
  }
  return [...sources.values()];
}

/** Changes when an add-on's channel list has to be loaded again. Holds the add-on's private link: hash it before storing. */
export function addonSourceSignature(source: AddonLiveSource): string {
  return JSON.stringify([source.addon.id, source.addon.version, source.addon.manifestUrl, source.catalogs.map((catalog) => [catalog.type, catalog.id])]);
}

/** Provider section headers such as "☰☰☰☰ NL┃ FILM EN SERIE ☰☰☰☰" or "#### SPORT ####". */
const separatorName = /([☰≡═━─=#*~]\s*){3,}/;
const eventDescription = /\b(kickoff|kick-off|starts \w{3} \d)/i;

const text = (value: unknown) => (typeof value === "string" ? value.trim() : "");

/**
 * A catalog item that is a channel rather than a game or event. Events carry a date or
 * status in `releaseInfo` ("Dec 7, 14:45", "LIVE"), channels nothing or "24/7"; events
 * stay in Sports.
 */
export function isChannelItem(meta: Record<string, unknown>): boolean {
  const id = text(meta.id), name = text(meta.name);
  if (!id || !name || /^(leaf:|recap:)/.test(id) || separatorName.test(name)) return false;
  const info = text(meta.releaseInfo);
  if (info.includes("24/7")) return true;
  if (info || text(meta.released)) return false;
  return !eventDescription.test(text(meta.description));
}

/** Leading decoration goes; the heavy bar after a country code becomes "|", as playlists write it. */
export function cleanChannelName(raw: string): string {
  const name = raw.trim();
  return name.replace(/^[^\p{L}\p{N}[(]+/u, "").replace(/\s*[┃│｜]\s*/g, "| ").trim() || name;
}

/**
 * A channel's name as a guide knows it, without country code and quality: "NL| NPO 1 HD" and
 * the guide's "NPO 1" are the same channel. Empty when nothing is left to compare.
 */
export function guideNameKey(name: string): string {
  return name.normalize("NFKD").toLowerCase().replace(/^\s*[a-z]{2,3}\s*[|:┃]\s*/, "").replace(/\b(uhd|fhd|hd|sd|4k|8k|hevc|h\.?26[45]|raw|1080p|720p)\b/g, "").replace(/[^\p{L}\p{N}+]/gu, "");
}

function catalogLabel(catalog: AddonCatalog): string {
  const name = text(catalog.name) || catalog.id;
  return name.replace(/\s*[-–·|]\s*(tv|channels?|live tv|live)\s*$/i, "").trim() || name;
}

export function qualityLabel(name: string): string | undefined {
  if (/\b(4K|8K|UHD|2160P)\b/i.test(name)) return "4K";
  if (/\b(FHD|1080P)\b/i.test(name)) return "FHD";
  return /\b(HD|720P)\b/i.test(name) ? "HD" : undefined;
}

/** `ownGroup` is false when the channel's category is only the catalog's name. */
export type AddonCatalogChannel = { channel: IptvChannel; ownGroup: boolean };

/**
 * Turns catalog items into channels. A long list has few categories and one or two types:
 * those are shared between its channels, so 70,000 of them stay small in memory.
 */
export function channelBuilder(source: AddonLiveSource) {
  const groups = new Map<string, string>();
  const refs = new Map<string, NonNullable<IptvChannel["addonTv"]>>();
  return (meta: Record<string, unknown>, catalog: AddonCatalog): AddonCatalogChannel | null => {
    if (!isChannelItem(meta)) return null;
    const name = cleanChannelName(text(meta.name));
    const genre = Array.isArray(meta.genres) ? meta.genres.map(text).find(Boolean) : undefined;
    const own = genre ? cleanChannelName(genre) : "";
    const label = own || catalogLabel(catalog);
    if (!groups.has(label)) groups.set(label, label);
    const type = isLiveType(meta.type) ? text(meta.type) : catalog.type;
    if (!refs.has(type)) refs.set(type, { addonId: source.addon.id, type });
    const logo = [meta.logo, meta.poster].map(text).find((url) => /^https?:\/\//i.test(url));
    return { ownGroup: Boolean(own), channel: { id: `${source.id}:${text(meta.id)}`, name, group: groups.get(label)!, logo,
      streamUrl: "", addonTv: refs.get(type)!, qualityLabel: qualityLabel(name) } };
  };
}

/**
 * One list out of an add-on's catalogs, in catalog order and without doubles. A channel
 * without a category of its own that sits in several catalogs is filed under the smallest
 * one: an "all channels" catalog says less about it than "Sport".
 */
export function mergeCatalogChannels(catalogs: AddonCatalogChannel[][], limit: number): IptvChannel[] {
  const result = new Map<string, IptvChannel>();
  const namedByCatalogOfSize = new Map<string, number>();
  for (const items of catalogs) for (const { channel, ownGroup } of items) {
    const known = result.get(channel.id);
    if (!known) {
      if (result.size >= limit) continue;
      result.set(channel.id, channel);
      if (!ownGroup) namedByCatalogOfSize.set(channel.id, items.length);
    } else {
      const size = namedByCatalogOfSize.get(channel.id);
      if (size !== undefined && !ownGroup && items.length < size) {
        result.set(channel.id, { ...known, group: channel.group });
        namedByCatalogOfSize.set(channel.id, items.length);
      }
    }
  }
  return [...result.values()];
}

/**
 * A list that is still loading or missed pages, completed with the channels of the previous
 * one it did not get to. Categories of catalogs that did load completely are taken from the
 * new list alone, so channels that left them go.
 */
export function keepMissingChannels(loaded: IptvChannel[], previous: IptvChannel[], finishedGroups: ReadonlySet<string>): IptvChannel[] {
  if (!previous.length) return loaded;
  const ids = new Set(loaded.map((channel) => channel.id));
  return [...loaded, ...previous.filter((channel) => !ids.has(channel.id) && !finishedGroups.has(channel.group))];
}

/** The Live TV snapshot with the add-ons' channels after the playlists'. `visible` leaves out hidden categories. */
export function withAddonChannels(snapshot: IptvSnapshot, channels: IptvChannel[], visible: IptvChannel[]): IptvSnapshot {
  if (!channels.length) return snapshot;
  return { ...snapshot, allChannels: [...(snapshot.allChannels ?? snapshot.channels), ...channels],
    channels: [...snapshot.channels, ...visible], addonChannelCount: channels.length };
}

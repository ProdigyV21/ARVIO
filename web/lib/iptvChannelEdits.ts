import { moveIndex } from "./ordering";
import { channelRef } from "./iptvGroups";
import type { IptvChannel, IptvChannelFolder } from "./types";

/**
 * The user's own channel names and folders, shared with the Android app
 * through iptvByProfile.<profile>.channelNames / channelFolders. Both point at
 * channels by id; the playlist itself is never changed. Same limits as
 * IptvChannelEdits.kt.
 */
export const MAX_CHANNEL_NAME_LENGTH = 80;
export const MAX_CHANNEL_FOLDERS = 100;

export function cleanChannelEditName(value: unknown): string {
  return typeof value === "string" ? value.replace(/\s+/g, " ").trim().slice(0, MAX_CHANNEL_NAME_LENGTH).trim() : "";
}

/** Drops blank ids and names. */
export function normalizeChannelNames(value: unknown): Record<string, string> {
  const result: Record<string, string> = {};
  if (!value || typeof value !== "object" || Array.isArray(value)) return result;
  for (const [rawId, rawName] of Object.entries(value as Record<string, unknown>)) {
    const id = rawId.trim();
    const name = cleanChannelEditName(rawName);
    if (id && name) result[id] = name;
  }
  return result;
}

/** Drops folders without an id or name, repeated folders and repeated channels. */
export function normalizeChannelFolders(value: unknown): IptvChannelFolder[] {
  const result = new Map<string, IptvChannelFolder>();
  for (const raw of Array.isArray(value) ? value as Array<Partial<IptvChannelFolder> | null> : []) {
    const id = typeof raw?.id === "string" ? raw.id.trim() : "";
    const name = cleanChannelEditName(raw?.name);
    if (!id || !name || result.has(id)) continue;
    const channels = (Array.isArray(raw?.channels) ? raw.channels as unknown[] : [])
      .flatMap((channel) => typeof channel === "string" && channel.trim() ? [channel.trim()] : []);
    result.set(id, { id, name, channels: [...new Set(channels)], ...(raw?.listNumbers === true ? { listNumbers: true } : {}) });
  }
  return [...result.values()].slice(0, MAX_CHANNEL_FOLDERS);
}

/** Every id a channel can be saved under, the one Android uses first. */
function channelRefs(channel: IptvChannel): string[] {
  return [...new Set([channelRef(channel), channel.id, ...(channel.syncAliases ?? [])])];
}

/** The playlist's name of a channel: what logos, guides and sports are matched by. */
export function channelListName(channel: Pick<IptvChannel, "name" | "listName">): string {
  return channel.listName ?? channel.name;
}

/** The channels with the user's own names. The same list when none of them has one. */
export function applyChannelNames(channels: IptvChannel[], names: Record<string, string> | undefined): IptvChannel[] {
  if (!names || !Object.keys(names).length) return channels;
  let changed = false;
  const next = channels.map((channel) => {
    const own = (channel.cloudId ? names[channel.cloudId] : undefined) ?? names[channel.id]
      ?? channel.syncAliases?.map((alias) => names[alias]).find(Boolean);
    if (!own || own === channel.name) return channel;
    changed = true;
    return { ...channel, name: own, listName: channelListName(channel) };
  });
  return changed ? next : channels;
}

/** Gives a channel its own name; a blank name, or the playlist's, brings the playlist's back. */
export function withChannelName(names: Record<string, string> | undefined, channel: IptvChannel, name: string): Record<string, string> {
  const next = { ...(names ?? {}) };
  for (const ref of channelRefs(channel)) delete next[ref];
  const cleaned = cleanChannelEditName(name);
  if (cleaned && cleaned !== channelListName(channel)) next[channelRef(channel)] = cleaned;
  return next;
}

/** A folder's channels as shown: numbered 1, 2, 3, unless the folder keeps the numbers of the lists. */
export function numberedInFolder(folder: IptvChannelFolder, channels: IptvChannel[]): IptvChannel[] {
  return folder.listNumbers ? channels : channels.map((channel, index) => ({ ...channel, number: String(index + 1) }));
}

export function isInFolder(folder: IptvChannelFolder, channel: IptvChannel): boolean {
  const refs = channelRefs(channel);
  return folder.channels.some((id) => refs.includes(id));
}

export function withNewFolder(folders: IptvChannelFolder[], id: string, name: string, channel?: IptvChannel): IptvChannelFolder[] {
  const cleaned = cleanChannelEditName(name);
  if (!cleaned || folders.length >= MAX_CHANNEL_FOLDERS || folders.some((folder) => folder.id === id)) return folders;
  return [...folders, { id, name: cleaned, channels: channel ? [channelRef(channel)] : [] }];
}

export function withFolderName(folders: IptvChannelFolder[], id: string, name: string): IptvChannelFolder[] {
  const cleaned = cleanChannelEditName(name);
  return cleaned ? folders.map((folder) => folder.id === id ? { ...folder, name: cleaned } : folder) : folders;
}

/** Puts a channel at the end of a folder, or takes it out. */
export function withChannelInFolder(folders: IptvChannelFolder[], id: string, channel: IptvChannel, inside: boolean): IptvChannelFolder[] {
  const refs = channelRefs(channel);
  return folders.map((folder) => {
    if (folder.id !== id || isInFolder(folder, channel) === inside) return folder;
    return { ...folder, channels: inside ? [...folder.channels, channelRef(channel)] : folder.channels.filter((ref) => !refs.includes(ref)) };
  });
}

export function withFolderMoved(folders: IptvChannelFolder[], id: string, direction: -1 | 1): IptvChannelFolder[] {
  const from = folders.findIndex((folder) => folder.id === id);
  const to = from + direction;
  return from < 0 || to < 0 || to >= folders.length ? folders : moveIndex(folders, from, to);
}

/** `shown`: the folder's channels on screen. Ones the playlists no longer have are stepped over, so one press is one row. */
export function withChannelMoved(folders: IptvChannelFolder[], id: string, channel: IptvChannel, direction: -1 | 1, shown: IptvChannel[]): IptvChannelFolder[] {
  const neighbour = shown[shown.findIndex((item) => item.id === channel.id) + direction];
  if (!neighbour) return folders;
  const place = (folder: IptvChannelFolder, item: IptvChannel) => {
    const refs = channelRefs(item);
    return folder.channels.findIndex((ref) => refs.includes(ref));
  };
  return folders.map((folder) => {
    if (folder.id !== id) return folder;
    const from = place(folder, channel);
    const to = place(folder, neighbour);
    return from < 0 || to < 0 ? folder : { ...folder, channels: moveIndex(folder.channels, from, to) };
  });
}

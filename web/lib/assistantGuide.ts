import { applyChannelNames } from "./iptvChannelEdits";
import { channelRef, isFavoriteGroup, playlistGroupKey } from "./iptvGroups";
import { guidePrograms } from "./iptvGuide";
import { guideChannelOf, resolveGuide, type GuideFixes } from "./iptvGuideFixes";
import { channelPlaylistId } from "./stalkerPortals";
import type { AppSettings, IptvChannel, IptvNowNext, IptvProgram } from "./types";

/**
 * What is on TV, for the assistant (lib/assistant.ts). The browser holds the guide of only a few
 * channels at a time, so a question first picks the channels it is about, favourites first, and
 * loads theirs. The Android app reads its stored guide instead (AssistantGuide.kt).
 */

/** A programme the assistant was told about, with every channel that shows it (HD/SD, other playlists). */
export interface AssistantProgramme { ref: string; program: IptvProgram; channelIds: string[]; channelName: string }

/** The server's guide lookup: words from titles, and local times ("2026-12-27T20:00"). */
export interface GuideLookup { words: string[]; from: string; to: string }
interface GuideGroup { ref: string; key: string }

export type GuideLoader = (channels: IptvChannel[]) => Promise<Record<string, IptvNowNext>>;

const HOUR_MS = 3_600_000;
const GUIDE_AHEAD_MS = 7 * 24 * HOUR_MS;
/** An Xtream panel answers one channel at a time, so this is also the number of requests to it. */
const MAX_CHANNELS = 80;
const MAX_CHANNELS_PER_GROUP = 20;
const MAX_PROGRAMMES = 300;
const MAX_COPIES = 8;
const LOAD_TIMEOUT_MS = 25_000;
// The same words as the Android app (LiveCategory.kt).
const ADULT = /adult|xxx|18\+|erot|nsfw/i;

export function assistantLocalTime(ms: number): string {
  const date = new Date(ms);
  const two = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${two(date.getMonth() + 1)}-${two(date.getDate())}T${two(date.getHours())}:${two(date.getMinutes())}`;
}

/** From the server's local times: never before now, at most a week ahead, four hours when no end was given. */
export function guideWindow({ from, to }: Pick<GuideLookup, "from" | "to">, now: number): { start: number; end: number } {
  // Without a time zone the browser reads these as local time.
  const ms = (text: string) => /^\d{4}-\d\d-\d\dT\d\d:\d\d/.test(text) ? Date.parse(text.slice(0, 16)) || 0 : 0;
  const last = now + GUIDE_AHEAD_MS;
  const start = Math.min(Math.max(ms(from) || now, now), last - HOUR_MS);
  const wanted = ms(to);
  return { start, end: Math.min(wanted > start ? wanted : start + 4 * HOUR_MS, last) };
}

const groupKeyOf = (channel: IptvChannel) => playlistGroupKey(channelPlaylistId(channel.id), channel.group);

/**
 * The channels a question is about, in the member's own order: the asked categories, or else the
 * favourites and then every visible category. Hidden, locked and adult ones stay out.
 */
export function guideChannels(channels: IptvChannel[], groups: GuideGroup[], wantedRefs: string[], settings: AppSettings): IptvChannel[] {
  const hidden = new Set(settings.hiddenGroupIds ?? []);
  const wanted = new Set(groups.filter((group) => wantedRefs.includes(group.ref)).map((group) => group.key));
  // `groups` holds what the server was told about, so nothing behind the PIN.
  const order = groups.filter((group) => wanted.size ? wanted.has(group.key) : !hidden.has(group.key));
  const byGroup = new Map<string, IptvChannel[]>(order.map((group) => [group.key, []]));
  for (const channel of channels) if (!ADULT.test(`${channel.group} ${channel.name}`)) byGroup.get(groupKeyOf(channel))?.push(channel);
  if (wanted.size) return [...byGroup.values()].flat();
  const favorites = new Set(settings.favoriteChannelIds ?? []);
  const favorite = (channel: IptvChannel) => [channelRef(channel), channel.id, ...(channel.syncAliases ?? [])].some((id) => favorites.has(id));
  const open = [...byGroup.values()].flat();
  const favoriteGroups = order.filter((group) => isFavoriteGroup(settings.favoriteGroupIds, group.key));
  return [...new Set([
    ...open.filter(favorite),
    ...favoriteGroups.flatMap((group) => byGroup.get(group.key)!),
    // A few from each category first, so one huge category does not take every place.
    ...order.flatMap((group) => byGroup.get(group.key)!.slice(0, MAX_CHANNELS_PER_GROUP)),
    ...open
  ])];
}

/** The part of the guide a question is about, one entry per programme, in time order. */
export async function findProgrammes({ lookup, groups, groupRefs, channels, settings, loaded, load, now = Date.now() }: {
  lookup: GuideLookup;
  groups: GuideGroup[];
  groupRefs: string[];
  channels: IptvChannel[];
  settings: AppSettings;
  /** The guide this browser has already, by channel id. */
  loaded: Record<string, IptvNowNext>;
  load: GuideLoader;
  now?: number;
}): Promise<AssistantProgramme[]> {
  const { start, end } = guideWindow(lookup, now);
  const fixes: GuideFixes = { sources: settings.iptvGuideSources ?? {}, offsets: settings.iptvGuideOffsets ?? {} };
  const candidates = applyChannelNames(guideChannels(channels, groups, groupRefs, settings).filter((channel) => guideChannelOf(fixes, channel.id)), settings.iptvChannelNames);
  const byId = new Map(channels.map((channel) => [channel.id, channel]));
  const sources = new Set(candidates.slice(0, MAX_CHANNELS).map((channel) => guideChannelOf(fixes, channel.id)!));
  const fresh = await inTime(load([...sources].flatMap((id) => byId.get(id) ?? [])));
  const guide = { ...loaded, ...fresh };
  const words = lookup.words.map((word) => word.toLowerCase().trim()).filter(Boolean);
  // A channel that is only in the browser's guide counts when they ask for a title by name.
  const asked = words.length ? candidates : candidates.slice(0, MAX_CHANNELS);
  const rows = asked.flatMap((channel) => guidePrograms(resolveGuide(fixes, channel.id, guide, now))
    .filter((program) => program.endUtcMillis > start && program.startUtcMillis < end)
    .filter((program) => !words.length || words.some((word) => program.title.toLowerCase().includes(word)))
    .map((program) => ({ channel, program })));
  return mergeProgrammes(rows, MAX_PROGRAMMES);
}

/** A slow provider may not hold up the answer: what was loaded before still counts. */
function inTime(guide: Promise<Record<string, IptvNowNext>>): Promise<Record<string, IptvNowNext>> {
  return Promise.race([
    guide.catch(() => ({})),
    new Promise<Record<string, IptvNowNext>>((resolve) => { setTimeout(() => resolve({}), LOAD_TIMEOUT_MS); })
  ]);
}

/**
 * One entry per programme with every channel that shows it. With more than `limit`, every channel
 * keeps its longest ones, so films and matches stay in and short bulletins go first.
 */
export function mergeProgrammes(rows: Array<{ channel: IptvChannel; program: IptvProgram }>, limit: number): AssistantProgramme[] {
  const merged = new Map<string, AssistantProgramme>();
  for (const { channel, program } of rows) {
    const key = `${program.startUtcMillis}:${program.title.trim().toLowerCase()}`;
    const known = merged.get(key);
    if (!known) merged.set(key, { ref: "", program, channelIds: [channel.id], channelName: channel.name });
    else if (known.channelIds.length < MAX_COPIES && !known.channelIds.includes(channel.id)) known.channelIds.push(channel.id);
  }
  let kept = [...merged.values()];
  if (kept.length > limit) {
    const length = ({ program }: AssistantProgramme) => program.endUtcMillis - program.startUtcMillis;
    const perChannel = new Map<string, AssistantProgramme[]>();
    for (const item of kept) perChannel.set(item.channelIds[0], [...(perChannel.get(item.channelIds[0]) ?? []), item]);
    // Round by round, so a playlist with many channels still gets one programme from each.
    kept = [...perChannel.values()]
      .flatMap((list) => list.sort((a, b) => length(b) - length(a)).map((item, round) => ({ item, round })))
      .sort((a, b) => a.round - b.round).slice(0, limit).map(({ item }) => item);
  }
  return kept.sort((a, b) => a.program.startUtcMillis - b.program.startUtcMillis).map((item, index) => ({ ...item, ref: `e${index + 1}` }));
}

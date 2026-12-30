import { addonEventIsLive, type SportsAddonEvent, type SportsAddonStream } from "./sportsAddons";
import { channelMemoryKeys, isNetworkEvent, SPORTS_ROW_NETWORKS, withRememberedFirst } from "./sportsExtras";
import { isFinished, isFollowed, SPORTS_ROW_MINE, type SportsFollow } from "./sportsFollows";
import { availableEventChannels, hasSportsChannels, isOnAir, sportsGuideRows, type SportsGuideEvent } from "./sportsGuide";
import type { IptvChannel } from "./types";

/* The Sports page: which rows it shows, in what order, and what one click on a live match plays. */

export interface SportsPageRow { id: string; title: string; events: SportsGuideEvent[] }

export const SPORTS_ROW_LIVE = "live-now";
/** Today first, then the week ahead. The past week sits behind its own chip. */
export const SPORTS_COMING_DAYS = Array.from({ length: 8 }, (_, day) => day);
export const SPORTS_PAST_DAYS = Array.from({ length: 7 }, (_, day) => -1 - day);

export const isIllustrated = (event: SportsGuideEvent, failedArtwork: ReadonlySet<string>) =>
  !failedArtwork.has(event.id) && Boolean(event.artwork || (event.teamArtwork?.homeBadge && event.teamArtwork.awayBadge));

const byStart = (a: SportsGuideEvent, b: SportsGuideEvent) => a.programme.startUtcMillis - b.programme.startUtcMillis || a.id.localeCompare(b.id);

/**
 * The overview: every live match first (followed teams in front), then what comes
 * next, then general sports channels and league networks. Each match is shown once.
 */
export function sportsOverviewRows(events: SportsGuideEvent[], networks: SportsGuideEvent[], follows: SportsFollow[], now: number, failedArtwork: ReadonlySet<string>): SportsPageRow[] {
  const watchable = events.filter(event => hasSportsChannels(event, now));
  const live = watchable.filter(event => !event.channelOnly && isOnAir(event, now)).sort((a, b) =>
    Number(isFollowed(b, follows)) - Number(isFollowed(a, follows)) || (b.prominence ?? 0) - (a.prominence ?? 0)
    || Number(isIllustrated(b, failedArtwork)) - Number(isIllustrated(a, failedArtwork)) || byStart(a, b));
  const shown = new Set(live.map(event => event.id));
  const mine = watchable.filter(event => !shown.has(event.id) && !isFinished(event) && event.programme.startUtcMillis > now && isFollowed(event, follows)).sort(byStart);
  mine.forEach(event => shown.add(event.id));
  const rest = sportsGuideRows(watchable.filter(event => !shown.has(event.id)), now);
  const upcoming = rest.find(row => row.id === "upcoming");
  const highlighted = new Set(upcoming?.events.map(event => event.id));
  const channels = rest.find(row => row.id === "live-channels");
  return [
    { id: SPORTS_ROW_LIVE, title: "Live now", events: live },
    { id: SPORTS_ROW_MINE, title: "My sports", events: mine },
    ...(upcoming ? [{ ...upcoming, title: "Coming up" }] : []),
    ...rest.filter(row => row !== upcoming && row !== channels && row.id !== "featured")
      .map(row => ({ ...row, events: row.events.filter(event => !highlighted.has(event.id)) })),
    ...(channels ? [channels] : []),
    { id: SPORTS_ROW_NETWORKS, title: "League networks", events: networks },
  ].filter(row => row.events.length > 0);
}

/** Channels showing a match: the one last used for this competition first, then sure matches, then likely ones. */
export function sportsWatchChannels(event: SportsGuideEvent, memory: Record<string, string>, now: number): IptvChannel[] {
  const all = [...(isOnAir(event, now) ? availableEventChannels(event, now) : event.channels), ...(event.possibleChannels ?? [])];
  return withRememberedFirst([...new Map(all.map(channel => [channel.id, channel] as const)).values()], memory, channelMemoryKeys(event));
}

/** Whether a click starts the match, rather than opening its window. A network tile lists several channels, so it opens. */
export const startsOnClick = (event: SportsGuideEvent, now: number) => !isNetworkEvent(event) && isOnAir(event, now) && hasSportsChannels(event, now);

/**
 * What one click tries, in order. Channels that surely show the match (or were picked for this
 * competition before) go before the add-ons, which name the match itself; a channel that only
 * usually broadcasts the competition comes last.
 */
export function sportsStartPlan(event: SportsGuideEvent, memory: Record<string, string>, now: number): { sure: IptvChannel[]; addons: SportsAddonEvent[]; likely: IptvChannel[] } {
  const channels = sportsWatchChannels(event, memory, now);
  const matched = new Set(availableEventChannels(event, now).map(channel => channel.id));
  const remembered = new Set(channelMemoryKeys(event).map(key => memory[key]).filter(Boolean));
  const sure = channels.filter(channel => matched.has(channel.id) || remembered.has(channel.id));
  const addons = (event.addonSources ?? []).filter(source => source.startsAt === undefined || source.startsAt <= now)
    .sort((a, b) => Number(addonEventIsLive(b, now)) - Number(addonEventIsLive(a, now)));
  return { sure, addons, likely: channels.filter(channel => !sure.includes(channel)) };
}

const notAStream = /🔒|\b(premium|upgrade|unlock|locked|subscribe|sale|black friday|discount|tip|donat\w*|support the project|configure|settings|install)\b/i;
const notAHost = /^(www\.)?(google|paypal|patreon)\.com$|^ko-fi\.com$/i;
/** Add-ons also list locked teasers, tips and settings links as streams. Those are never what a click plays. */
export function isPlayableSportsStream(stream: SportsAddonStream): boolean {
  if (stream.external) return false;
  try {
    const url = new URL(stream.url.trim());
    return /^https?:$/.test(url.protocol) && !notAHost.test(url.hostname) && !/\/configure\/*$/i.test(url.pathname)
      && !notAStream.test(`${stream.name} ${stream.description ?? ""}`);
  } catch { return false; }
}

/** An add-on's stream as a channel for the live player. Each stream has its own id, so the next one can take over when it fails. */
export function sportsAddonChannel(source: SportsAddonEvent, stream: SportsAddonStream, index = 0): IptvChannel {
  return { id: `sports-addon:${source.addonId}:${source.type}:${source.eventId}${index ? `#${index}` : ""}`, name: source.title, group: source.addonName,
    streamUrl: stream.url, requestHeaders: stream.headers };
}

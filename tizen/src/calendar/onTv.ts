// Where a coming episode is on TV, from the guide of the person's own channels (Android's
// CalendarTvAirings.kt). A Samsung TV holds the guide of the channels it was asked for, so the
// favorites are asked first; Android looks in its stored guide of every channel.
import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { guidePrograms } from "@/lib/iptvGuide";
import { applyGuideFixes, guideChannelOf, type GuideFixes } from "@/lib/iptvGuideFixes";
import { applyChannelNames, channelListName } from "@/lib/iptvChannelEdits";
import { accessibleChannels } from "@/lib/iptv";
import { channelIdentityIndex, resolveChannelReferences } from "@/lib/iptvSession";
import { programmeReminder, programmeReminderId, remindedProgrammeIds, withProgrammeReminder } from "@/lib/programmeReminders";
import { useSportsPreferences } from "@/lib/sportsPreferences";
import { authClient, useAppPick } from "@/lib/store";
import type { IptvChannel, IptvProgram } from "@/lib/types";
import { traitsOf } from "~/livetv/category";
import { useOpenLive } from "~/livetv/open";
import { addDays, asDate, type Release } from "./agenda";
import { episodeMark } from "./reminders";

/** One showing; `channels` are the channel and its copies that show the same programme at that time. */
export interface Airing { channels: IptvChannel[]; name: string; program: IptvProgram; sameEpisode: boolean }
export const isLive = (airing: Airing, now: number) => airing.program.startUtcMillis <= now && now < airing.program.endUtcMillis;

const HOUR = 3_600_000, DAYS_AHEAD = 14, MAX_CHANNELS = 60;
const YEAR = /\s*\((?:19|20)\d{2}\)\s*$/, PREFIX = /^(?:new|premiere|nieuw|neu|live|new episode)\s*[:\-–—|]\s*/i;
const EPISODE_WORD = /^(?:s\d{1,2}(?:e\d{1,3})?|e\d{1,3}|ep\d*|episode|season|series|seizoen|staffel|part|pt|\d{1,4}|new|premiere|finale|special|live|repeat|r|hd|uhd)$/;
const NUMBERS = [/\bs(\d{1,2})\s*[ .:-]?\s*ep?\s?(\d{1,4})\b/g, /\b(\d{1,2})x(\d{1,3})\b/g, /\b(?:season|series|seizoen|staffel|saison|temporada)\s*(\d{1,2})\W+(?:episode|ep|aflevering|folge|episodio)\s*(\d{1,4})\b/g];
const fold = (text: string) => text.normalize("NFD").replace(/\p{Mn}+/gu, "").toLowerCase().replace(/&/g, " and ");

/** Words of a title and, per word, whether punctuation (":", "-", "(") follows it. */
function wordsOf(text: string): { words: string[]; cut: boolean[] } {
  let words: string[] = [], cut: boolean[] = [];
  // "Grey's" and "S.W.A.T." stay one word.
  const plain = fold(text).replace(/['’]/g, "").replace(/([\p{L}\p{N}])\.(?=[\p{L}\p{N}])/gu, "$1");
  for (const [, word, after] of Array.from(plain.matchAll(/([\p{L}\p{N}]+)([^\p{L}\p{N}]*)/gu))) { words.push(word); cut.push(/\S/.test(after)); }
  // A leading article is often dropped or moved ("Office, The").
  if (words.length > 1 && words[0] === "the") { words = words.slice(1); cut = cut.slice(1); }
  else if (words.length > 1 && words[words.length - 1] === "the" && cut[words.length - 2]) { words = words.slice(0, -1); cut = cut.slice(0, -1); }
  return { words, cut };
}
const keysOf = (release: Release) => [release.item.title, (release.item as { originalTitle?: string }).originalTitle].filter(Boolean).map((title) => wordsOf(title!.replace(YEAR, "")).words).filter((words) => words.join("").length >= 2);

/** 2: the show itself; 1: its title followed by other words, which needs other proof. */
export function programmeMatch(title: string, keys: string[][]): 0 | 1 | 2 {
  const { words, cut } = wordsOf(title.replace(PREFIX, ""));
  return Math.max(0, ...keys.map((key) => words.length < key.length || key.some((word, index) => words[index] !== word) ? 0
    : words.length === key.length || EPISODE_WORD.test(words[key.length]) ? 2 : cut[key.length - 1] ? 1 : 0)) as 0 | 1 | 2;
}
/** True when the guide names this episode, false when it names another one, null when it says neither. */
export function namesEpisode(release: Release, program: IptvProgram, keys: string[][]): boolean | null {
  const text = fold(`${program.title} ${program.description ?? ""}`);
  const named = NUMBERS.flatMap((pattern) => Array.from(text.matchAll(pattern), (found) => `${Number(found[1])}:${Number(found[2])}`));
  if (named.length && release.season !== undefined && release.episode !== undefined) return named.includes(`${release.season}:${release.episode}`);
  const episode = wordsOf(release.episodeTitle ?? "").words.join(" ");
  if (episode.length < 4 || /^(?:episode|aflevering|folge) \d+$/.test(episode) || keys.some((key) => ` ${key.join(" ")} `.includes(` ${episode} `))) return null;
  const line = (value: string) => ` ${wordsOf(value).words.join(" ")} `, about = line(program.description ?? "");
  // A short title such as "Home" also occurs in ordinary descriptions; there it only counts at the start.
  return line(program.title).includes(` ${episode} `) || about.startsWith(` ${episode} `) || (episode.length >= 10 && episode.includes(" ") && about.includes(` ${episode} `)) || null;
}
/** Around its air time, or on its day and the night after when only the date is known. */
function airsAround(release: Release, start: number): boolean {
  if (release.timestamp) { const at = Date.parse(release.timestamp); return start >= at - 3 * HOUR && start < at + 20 * HOUR; }
  return start >= asDate(release.date).setHours(0, 0, 0, 0) && start < asDate(addDays(release.date, 1)).setHours(6, 0, 0, 0);
}
const canAir = (release: Release, today: string) => (release.kind === "episode" || release.kind === "tv" || release.item.mediaType === "tv") && release.date >= today && release.date <= addDays(today, DAYS_AHEAD);

export function airingsOf(release: Release, rows: Array<{ channel: IptvChannel; program: IptvProgram }>, now: number): Airing[] {
  const keys = keysOf(release), found = new Map<string, Airing>();
  if (!keys.length) return [];
  const from = Math.max(now, asDate(addDays(release.date, -1)).setHours(0, 0, 0, 0)), until = asDate(addDays(release.date, 8)).setHours(0, 0, 0, 0);
  for (const { channel, program } of rows) {
    if (program.endUtcMillis <= from || program.startUtcMillis >= until) continue;
    const match = programmeMatch(program.title, keys);
    if (!match) continue;
    const named = namesEpisode(release, program, keys);
    if (named === false || (named === null && !(match === 2 && airsAround(release, program.startUtcMillis)))) continue;
    const key = `${program.startUtcMillis}:${fold(program.title).trim()}`, known = found.get(key);
    if (!known) found.set(key, { channels: [channel], name: channelListName(channel), program, sameEpisode: named === true });
    else { if (known.channels.length < 8 && !known.channels.some(({ id }) => id === channel.id)) known.channels.push(channel); known.sameEpisode = known.sameEpisode || named === true; }
  }
  return Array.from(found.values()).sort((a, b) => Number(b.sameEpisode) - Number(a.sameEpisode) || a.program.startUtcMillis - b.program.startUtcMillis).slice(0, 12);
}

export function useOnTv(releases: Release[], today: string, now: number) {
  const { settings, iptvSnapshot, activeProfile, loadIptvGuide } = useAppPick("settings", "iptvSnapshot", "activeProfile", "loadIptvGuide");
  const open = useOpenLive();
  const { reminders, updateReminders } = useSportsPreferences(authClient, activeProfile?.id);
  const reminded = useMemo(() => remindedProgrammeIds(reminders), [reminders]);
  const kids = activeProfile?.isKidsProfile === true, listed = iptvSnapshot.allChannels ?? iptvSnapshot.channels;
  // Locked groups stay out altogether: the calendar asks no PIN.
  const channels = useMemo(() => kids || !listed.length ? [] : applyChannelNames(accessibleChannels(listed, [...settings.hiddenGroupIds, ...(settings.lockedIptvGroupIds ?? [])]).filter((channel) => !traitsOf(channel).adult), settings.iptvChannelNames),
    [kids, listed, settings.hiddenGroupIds, settings.lockedIptvGroupIds, settings.iptvChannelNames]);
  const fixes = useMemo<GuideFixes>(() => ({ sources: settings.iptvGuideSources ?? {}, offsets: settings.iptvGuideOffsets ?? {} }), [settings.iptvGuideSources, settings.iptvGuideOffsets]);
  const wanted = releases.filter((release) => canAir(release, today)), wantedKey = wanted.map(({ id }) => id).join();
  const load = useRef(loadIptvGuide); load.current = loadIptvGuide;
  const [asked, setAsked] = useState(false);
  useEffect(() => {
    if (asked || !wantedKey || !channels.length) return undefined;
    const timer = window.setTimeout(() => {
      setAsked(true);
      const favorites = resolveChannelReferences(settings.favoriteChannelIds, channelIdentityIndex(channels)), byId = new Map(listed.map((channel) => [channel.id, channel]));
      const ask = Array.from(new Set([...favorites, ...channels.slice(0, MAX_CHANNELS)])).slice(0, MAX_CHANNELS).map((channel) => byId.get(guideChannelOf(fixes, channel.id) ?? "")).filter((channel): channel is IptvChannel => Boolean(channel));
      void Promise.resolve(load.current(ask)).catch(() => undefined);
    }, 1500);
    return () => window.clearTimeout(timer);
  }, [asked, wantedKey, channels, listed, fixes, settings.favoriteChannelIds]);
  const minute = Math.floor(now / 60_000);
  const found = useMemo(() => {
    const result = new Map<string, Airing[]>();
    if (!wantedKey || !channels.length) return result;
    const guide = applyGuideFixes(fixes, iptvSnapshot.nowNext), rows = channels.flatMap((channel) => guide[channel.id] ? guidePrograms(guide[channel.id]).map((program) => ({ channel, program })) : []);
    if (rows.length) for (const release of wanted) { const airings = airingsOf(release, rows, now); if (airings.length) result.set(release.id, airings); }
    return result;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [wantedKey, channels, fixes, iptvSnapshot.nowNext, minute]);
  const idsOf = (airing: Airing) => airing.channels.map((channel) => programmeReminderId(channel.id, airing.program));
  const isReminded = (airing: Airing) => idsOf(airing).some((id) => reminded.has(id));
  return {
    of: useCallback((list: Release[]) => { for (const release of list) { const airings = found.get(release.id); if (airings) return airings; } return []; }, [found]),
    isReminded,
    toggle: (release: Release, airing: Airing) => {
      const plain = programmeReminder(airing.channels.map(({ id }) => id), airing.program);
      if (!plain) return;
      const copies = new Set(idsOf(airing)), on = !isReminded(airing), mark = airing.sameEpisode ? episodeMark(release.season, release.episode) : null;
      const reminder = { ...plain, title: `${release.item.title || airing.program.title}${mark ? ` · ${mark}` : ""}` };
      updateReminders((list) => withProgrammeReminder(list.filter((entry) => !copies.has(entry.eventId)), reminder, on));
    },
    watch: (airing: Airing) => open.watch(airing.program.title, airing.channels.map(({ id }) => id))
  };
}
export type OnTv = ReturnType<typeof useOnTv>;

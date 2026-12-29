// Everything the Sports page shows (Android's SportsGuidePane.kt): the schedule, the games in the TV
// guide of the own channels, and those of sports add-ons.
import { useEffect, useMemo, useRef, useState } from "react";
import { channelListName } from "@/lib/iptvChannelEdits";
import { attachSportsAddonSources, loadSportsAddonEvents, sportsEventCatalogs, type SportsAddonEvent } from "@/lib/sportsAddons";
import { cachedSportsMetadata, loadSportsDay, loadSportsMetadata, type SportsEventArtwork, type SportsFixture } from "@/lib/sportsArtwork";
import { sportsBroadcasterKeys, sportsChannelKey } from "@/lib/sportsCatalogue";
import { sportsNetworkEvents, sportsNetworkFor } from "@/lib/sportsExtras";
import { localDateKey, localDayStart, utcDaysFor, withAutoReminders } from "@/lib/sportsFollows";
import { useSportsPreferences } from "@/lib/sportsPreferences";
import { authClient } from "@/lib/store";
import type { IptvChannel, IptvNowNext } from "@/lib/types";
import { channelMatchup, sportsChannelSport } from "~/shims/sportsGuide";
import type { Live } from "../useLive";
import { findGames } from "./finder";
import { withKnownScores, withoutUnfollowed, type Game } from "./hub";
import { learnBadges } from "./pictures";

const REFRESH_MS = 120_000, GUIDE_AGAIN_MS = 10 * 60_000;
/** An Xtream provider answers one channel at a time, a guide file has them all: so few or many at once. */
const ASKED = { batch: 60, most: 400 }, READ = { batch: 1000, most: 5000 };
const NO_ART: SportsEventArtwork[] = [], NO_GAMES: Game[] = [], NO_ADDON_GAMES: SportsAddonEvent[] = [];

/** Kept while the app is open: back from a game the page is there at once. */
const kept = { profile: "", games: NO_GAMES, addon: NO_ADDON_GAMES, scores: new Map<string, SportsFixture>(), found: false };

const breathe = () => new Promise((done) => window.setTimeout(done, 0));
/** Who shows the games, as one text: the schedule comes again every two minutes, mostly with the same names. */
function broadcasterNames(artwork: SportsEventArtwork[]) {
  const keys = new Set<string>();
  artwork.forEach((item) => item.fixture?.broadcasters.forEach(({ name, country }) => sportsBroadcasterKeys(name, country).forEach((key) => keys.add(key))));
  return Array.from(keys).sort().join("\n");
}
/** The channels worth a look, best first: those the schedule names, those about sport, then the others. */
async function sportsChannels(channels: IptvChannel[], keys: Set<string>, stopped: () => boolean): Promise<{ named: Set<string>; list: IptvChannel[] } | null> {
  const first: IptvChannel[] = [], second: IptvChannel[] = [], rest: IptvChannel[] = [], named = new Set<string>();
  for (let at = 0; at < channels.length; at++) {
    if (at % 500 === 499) { await breathe(); if (stopped()) return null; }
    const channel = channels[at], name = channelListName(channel);
    if (keys.has(sportsChannelKey(name))) { first.push(channel); named.add(channel.id); }
    else if (sportsChannelSport(`${channel.group} ${name}`) || channelMatchup(name) || sportsNetworkFor(name)) second.push(channel);
    else rest.push(channel);
  }
  return { named, list: first.concat(second, rest) };
}

export function useSports(live: Live, active: boolean, day: number | null, now: number) {
  const { channels, addons, profileId, readGuide, guide, xtreamOriginOf } = live;
  const profile = profileId ?? "local";
  if (kept.profile !== profile) Object.assign(kept, { profile, games: NO_GAMES, addon: NO_ADDON_GAMES, scores: new Map(), found: false });
  const prefs = useSportsPreferences(authClient, profileId);
  const { follows, updateReminders, reminders } = prefs;
  const [retry, setRetry] = useState(0);

  // ── Sports add-ons ──
  const sportAddons = useMemo(() => addons.filter((addon) => addon.enabled !== false && sportsEventCatalogs(addon).length > 0), [addons]);
  const [addonGames, setAddonGames] = useState(kept.addon);
  const [addonBusy, setAddonBusy] = useState(false);
  kept.addon = addonGames;
  useEffect(() => {
    if (!active) return undefined;
    if (!sportAddons.length) { setAddonGames(NO_ADDON_GAMES); return undefined; }
    const stop = new AbortController();
    let running = false, first = !kept.addon.length;
    const load = async () => {
      if (running) return;
      running = true;
      setAddonBusy(true);
      try {
        const games = await loadSportsAddonEvents(sportAddons, stop.signal, (some) => { if (first) setAddonGames(some); });
        if (!stop.signal.aborted) { setAddonGames(games); first = false; }
      } catch { /* The next round tries again. */ } finally { running = false; if (!stop.signal.aborted) setAddonBusy(false); }
    };
    void load();
    const timer = window.setInterval(() => void load(), REFRESH_MS);
    return () => { stop.abort(); window.clearInterval(timer); setAddonBusy(false); };
  }, [active, sportAddons, retry]);

  // ── The schedule ──
  const [artwork, setArtwork] = useState<SportsEventArtwork[]>(cachedSportsMetadata);
  const [scheduleBusy, setScheduleBusy] = useState(true);
  useEffect(() => {
    if (!active) return undefined;
    let on = true;
    const load = () => { setScheduleBusy(true); void loadSportsMetadata().then((items) => { if (!on) return; learnBadges(items); setArtwork((before) => items.length || !before.length ? items : before); }).finally(() => { if (on) setScheduleBusy(false); }); };
    load();
    const timer = window.setInterval(load, REFRESH_MS);
    return () => { on = false; window.clearInterval(timer); };
  }, [active, retry]);

  // ── The guide of the channels that may have games ──
  const [picked, setPicked] = useState<{ named: Set<string>; list: IptvChannel[] } | null>(null);
  const [guideBusy, setGuideBusy] = useState(true);
  const names = useMemo(() => broadcasterNames(artwork), [artwork]);
  const round = Math.floor(now / GUIDE_AGAIN_MS);
  useEffect(() => {
    if (!active) return undefined;
    let stop = false;
    void (async () => {
      setGuideBusy(true);
      const found = await sportsChannels(channels, new Set(names.split("\n")), () => stop);
      if (!found || stop) return;
      setPicked(found);
      const asked: IptvChannel[] = [], read: IptvChannel[] = [], sources = new Map<string, boolean>();
      for (const channel of found.list) {
        const source = channel.id.split(":")[0];
        if (!sources.has(source)) sources.set(source, xtreamOriginOf(channel.id) !== null);
        const list = sources.get(source) ? asked : read;
        if (list.length < (list === asked ? ASKED : READ).most) list.push(channel);
      }
      for (const [list, { batch }] of [[read, READ], [asked, ASKED]] as const) for (let at = 0; at < list.length && !stop; at += batch) {
        await readGuide(list.slice(at, at + batch)).catch(() => undefined);
        if (!stop) setGuideBusy(false);
      }
      if (!stop) setGuideBusy(false);
    })();
    return () => { stop = true; };
  }, [active, channels, names, readGuide, xtreamOriginOf, round, retry]);

  // ── The games ──
  const [games, setGames] = useState(kept.games);
  const [found, setFound] = useState(kept.found);
  const [failed, setFailed] = useState(false);
  kept.games = games; kept.found = found;
  const asked = useRef(0);
  useEffect(() => {
    if (!active || !picked) return undefined;
    let on = true;
    const ask = () => {
      asked.current = Date.now();
      // Only the channels with a guide, and those the schedule names, go to the worker.
      const list = picked.list.filter(({ id }) => guide[id] || picked.named.has(id)), slices: Record<string, IptvNowNext> = {};
      list.forEach(({ id }) => { if (guide[id]) slices[id] = guide[id]; });
      findGames({ channels: list, guide: slices, artwork, now: Date.now() }).then((all) => { if (on && all) { setGames(all); setFound(true); setFailed(false); } }, () => { if (on) { setFailed(true); setFound(true); } });
    };
    // While the guide comes in, not at every part of it.
    const timer = window.setTimeout(ask, Math.max(120, asked.current + (guideBusy ? 1500 : 600) - Date.now()));
    return () => { on = false; window.clearTimeout(timer); };
  }, [active, picked, guide, artwork, guideBusy]);

  const open = useMemo(() => new Set(channels.map(({ id }) => id)), [channels]);
  const events = useMemo(() => {
    const own = games.map((game) => ({
      ...game, channels: game.channels.filter(({ id }) => open.has(id)), possibleChannels: game.possibleChannels?.filter(({ id }) => open.has(id)),
      schedules: game.schedules ? Object.fromEntries(Object.entries(game.schedules).filter(([id]) => open.has(id))) : undefined
    })).filter((game) => game.fixture || (game.channels.length > 0 && Object.values(game.schedules ?? { own: game.programme }).some(({ endUtcMillis }) => endUtcMillis > now)));
    const installed = addonGames.filter((game) => sportAddons.some(({ manifestUrl }) => manifestUrl === game.installation));
    return withKnownScores(attachSportsAddonSources(own, installed, now, artwork) as Game[], kept.scores, now);
  }, [games, open, addonGames, sportAddons, now, artwork]);

  const hour = Math.floor(now / 3_600_000);
  const networks = useMemo(() => active ? sportsNetworkEvents(channels, follows, Date.now()) as Game[] : NO_GAMES, [active, channels, follows, hour]); // eslint-disable-line react-hooks/exhaustive-deps

  // ── Another day ──
  const dayKey = day === null ? null : localDateKey(localDayStart(now, day));
  const [extra, setExtra] = useState<{ key: string; items: SportsEventArtwork[] } | null>(null);
  useEffect(() => {
    if (dayKey === null || day === null) return undefined;
    let on = true;
    void Promise.all(utcDaysFor(localDayStart(Date.now(), day)).map(loadSportsDay)).catch(() => []).then((lists) => {
      const items = (lists as SportsEventArtwork[][]).reduce<SportsEventArtwork[]>((all, list) => all.concat(list), []);
      learnBadges(items);
      if (on) setExtra({ key: dayKey, items });
    });
    return () => { on = false; };
  }, [dayKey]); // eslint-disable-line react-hooks/exhaustive-deps
  const dayItems = extra && extra.key === dayKey ? extra.items : NO_ART;
  const fixtures = useMemo(() => dayItems.length ? artwork.concat(dayItems) : artwork, [artwork, dayItems]);

  // Games of followed teams get a reminder by themselves, and lose it when the team is let go.
  useEffect(() => {
    if (!found || (!follows.length && !reminders.length)) return;
    updateReminders((list) => withAutoReminders(withoutUnfollowed(list, events, follows), events, follows, Date.now()));
  }, [found, events, follows, reminders.length, updateReminders]);

  const searching = !found || (channels.length > 0 && guideBusy) || addonBusy || scheduleBusy;
  return { events, networks, fixtures, prefs, failed, /** Still reading: no games does not mean there are none. */ searching, dayBusy: dayKey !== null && extra?.key !== dayKey, retry: () => setRetry((count) => count + 1), addons: sportAddons };
}
export type Sports = ReturnType<typeof useSports>;

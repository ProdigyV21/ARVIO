// The music player (Android's MusicPlayer.kt and MusicPlaybackService.kt): one <audio> for the whole
// app, so songs play on while the viewer walks through it. Chart and add-on songs carry placeholders
// that are resolved when they start; songs that no source has are jumped over in one go.
import { useSyncExternalStore } from "react";
import { musicLibrary, musicSource, recordMusicPlay } from "@/lib/music/library";
import { resolveAddonStream } from "@/lib/music/sources";
import { ADDON_STREAM_SCHEME } from "@/lib/music/text";
import type { MusicTrack } from "@/lib/music/types";
import { find, firstAvailable, isPlaceholder, lookAhead, NotInSources, songOf, unreachable, type Song } from "./match";
import { radio, sourceNow } from "./source";

export type Repeat = "off" | "all" | "one";
export interface Problem { kind: "addonTimeout" | "addonError" | "stream" | "offline" | "notInSources" | "format" | "other"; code?: number; title?: string }
export interface MusicState {
  queue: MusicTrack[]; index: number;
  /** The queue's places in the order they play. */
  order: number[];
  playing: boolean; buffering: boolean; skipping: boolean;
  duration: number; shuffle: boolean; repeat: Repeat;
  problem: Problem | null; wait: "none" | "preparing" | "slow";
  sleepAt: number | null; sleepAtEnd: boolean;
}
const EMPTY: MusicState = { queue: [], index: -1, order: [], playing: false, buffering: false, skipping: false, duration: 0, shuffle: false, repeat: "off", problem: null, wait: "none", sleepAt: null, sleepAtEnd: false };
let state = EMPTY, position = 0;
const listeners = new Set<() => void>(), clocks = new Set<() => void>();
const PREPARING_MS = 3000, SLOW_MS = 15_000, RESOLVED_TTL_MS = 30 * 60_000, LOOK_AHEAD = 6, FADE_MS = 8000;

let waitTimers: number[] = [], waitingFor = "";
function set(patch: Partial<MusicState>) {
  state = { ...state, ...patch };
  // A song that takes long to start says so.
  const waiting = state.buffering && !state.playing ? `${state.index}/${current()?.id}` : "";
  if (waiting !== waitingFor) {
    waitingFor = waiting;
    waitTimers.forEach((timer) => window.clearTimeout(timer));
    if (state.wait !== "none") state = { ...state, wait: "none" };
    waitTimers = waiting ? [window.setTimeout(() => set({ wait: "preparing" }), PREPARING_MS), window.setTimeout(() => set({ wait: "slow" }), SLOW_MS)] : [];
  }
  listeners.forEach((listener) => listener());
}
function setPosition(next: number) { position = next; clocks.forEach((listener) => listener()); }
const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
const tick = (listener: () => void) => { clocks.add(listener); return () => { clocks.delete(listener); }; };
export const useMusic = () => useSyncExternalStore(subscribe, () => state);
export const usePosition = () => useSyncExternalStore(tick, () => position);
export const musicNow = () => state;
export const current = (from = state): MusicTrack | null => from.queue[from.index] ?? null;
export const isPreparing = (from: MusicState) => from.skipping || (from.buffering && !from.playing);
export const problemOf = (from: MusicState) => from.skipping ? null : from.problem;
/** What still comes, as places in the queue. */
export const upNext = (from: MusicState) => from.order.slice(from.order.indexOf(from.index) + 1);

function shuffled<V>(items: V[]): V[] {
  const out = items.slice();
  for (let at = out.length - 1; at > 0; at--) { const other = Math.floor(Math.random() * (at + 1)); [out[at], out[other]] = [out[other], out[at]]; }
  return out;
}
const straight = (count: number) => Array.from({ length: count }, (_, index) => index);

// ── The address of a song ──

const resolved = new Map<string, { url: string; at: number }>();
function classify(error: unknown): Problem {
  if (error instanceof NotInSources) return { kind: "notInSources", title: error.title };
  const text = error instanceof Error ? error.message : "", code = Number(text.match(/HTTP (\d{3})/)?.[1]);
  if (code) return { kind: "addonError", code };
  if (unreachable(error)) return { kind: "offline" };
  if (/took too long|timeout|aborted/i.test(text)) return { kind: "addonTimeout" };
  return { kind: "addonError" };
}
async function addressOf(track: MusicTrack): Promise<string> {
  const from = track.streamUrl, known = resolved.get(from);
  if (known && Date.now() - known.at < RESOLVED_TTL_MS) return known.url;
  const keep = (url: string) => { resolved.set(from, { url, at: Date.now() }); if (resolved.size > 50) resolved.delete(resolved.keys().next().value!); return url; };
  const song = songOf(track);
  if (song) return keep(await addressOf(await find(sourceNow(), song)));
  if (from.startsWith(`${ADDON_STREAM_SCHEME}:`)) return keep(await resolveAddonStream(from));
  // A song from the server, also one that was liked on another device, plays with this TV's login.
  const own = musicSource();
  if (own?.server && track.id.startsWith("server~")) return own.server.streamUrl(track.id.slice(7));
  return from;
}

// ── Playing ──

// A free source like Audius can take half a minute to get a song ready, or not answer at all the first
// time, and be quick right after. So a song that gives no sign is asked again a few times.
const AGAIN_MS = [12_000, 18_000, 25_000, 35_000];
let asked = 0, againTimer = 0;
function ask(url: string, at: number) {
  const mine = load, player = element();
  window.clearTimeout(againTimer);
  player.src = url;
  if (at > 0) player.addEventListener("loadedmetadata", () => { if (mine === load) player.currentTime = at; }, { once: true });
  if (wanted) player.play().catch((error: unknown) => { if (mine === load && error instanceof DOMException && error.name === "NotAllowedError") { wanted = false; set({ playing: false, buffering: false }); } });
  else set({ buffering: false });
  againTimer = window.setTimeout(() => {
    if (mine !== load || !wanted || player.readyState > 0) return;
    if (asked < AGAIN_MS.length) ask(url, at); else void failed(url, 2);
  }, AGAIN_MS[asked++] ?? 45_000);
}

let audio: HTMLAudioElement | null = null, load = 0, reported = "", wanted = false;
function element(): HTMLAudioElement {
  if (audio) return audio;
  const player = new Audio();
  audio = player;
  player.preload = "auto";
  player.addEventListener("timeupdate", () => {
    if (!player.src) return;
    setPosition(player.currentTime);
    const track = current(), key = `${track?.id}#${state.index}`;
    if (track && player.duration > 0 && reported !== key && player.currentTime >= Math.min(player.duration / 2, 240)) {
      reported = key;
      heard.track = track;
      void sourceNow().reportPlayed(track.id).catch(() => undefined);
      recordMusicPlay(track.artist);
    }
  });
  player.addEventListener("durationchange", () => { if (Number.isFinite(player.duration) && player.duration > 0) set({ duration: player.duration }); });
  player.addEventListener("playing", () => { set({ playing: true, buffering: false, problem: null }); prepareNext(); });
  player.addEventListener("pause", () => { if (state.playing) set({ playing: false }); });
  player.addEventListener("waiting", () => { if (player.src && wanted) set({ playing: false, buffering: true }); });
  player.addEventListener("ended", ended);
  player.addEventListener("error", () => { // Emptying the player gives an error too, which may arrive when the next song is in.
    if (player.error && player.getAttribute("src")) void failed(player.src, player.error.code); });
  return player;
}
function silence() {
  window.clearTimeout(againTimer);
  if (!audio) return;
  audio.pause();
  audio.removeAttribute("src");
  audio.load();
}
async function failed(url: string, code: number) {
  const mine = load, begun = (audio?.readyState ?? 0) > 0;
  let problem: Problem = { kind: code === 2 ? "stream" : "format" };
  window.clearTimeout(againTimer);
  if (code !== 3) {
    // The element does not say why: ask the server for the first bytes.
    const stop = new AbortController(), late = window.setTimeout(() => stop.abort(), 15_000);
    try {
      const answer = await fetch(url, { headers: { range: "bytes=0-1" }, signal: stop.signal });
      if (!answer.ok) problem = { kind: "stream" };
      else if (mine === load && !begun && wanted && asked < AGAIN_MS.length) { ask(url, position); return; }
    } catch { problem = { kind: navigator.onLine ? "stream" : "offline" }; }
    finally { window.clearTimeout(late); stop.abort(); }
  }
  if (mine !== load) return;
  resolved.clear();
  wanted = false;
  silence();
  set({ playing: false, buffering: false, problem });
}

async function start(at = 0, play = true) {
  const track = current(), mine = ++load;
  wanted = play;
  silence();
  setPosition(at);
  if (!track) { set({ playing: false, buffering: false, problem: null, skipping: false, duration: 0 }); return; }
  set({ playing: false, buffering: play, problem: null, skipping: false, duration: track.durationSec });
  lookFurther();
  if (!play) return;
  let url: string;
  try { url = await addressOf(track); } catch (error) {
    if (mine !== load) return;
    const problem = classify(error);
    if (problem.kind !== "notInSources") resolved.clear();
    set({ buffering: false, problem });
    if (problem.kind === "notInSources") void jumpOver(mine);
    return;
  }
  if (mine !== load) return;
  asked = 0;
  ask(url, at);
}
/** The first song after this one that a source has. */
async function jumpOver(mine: number) {
  const after = following(), songs = after.map((index) => songOf(state.queue[index]));
  if (!after.length) return;
  set({ skipping: true });
  const place = await firstAvailable(sourceNow(), songs).catch(() => null);
  if (mine !== load) return;
  if (place === null) { set({ skipping: false }); return; }
  // The queue may have changed while looking.
  const next = state.queue.indexOf(musicQueueAt(after[place], songs[place]));
  if (next < 0) { set({ skipping: false }); return; }
  set({ index: next });
  void start();
}
const musicQueueAt = (index: number, song: Song | null): MusicTrack => {
  const there = state.queue[index];
  if (there && (!song || songOf(there)?.title === song.title)) return there;
  return state.queue.find((track) => { const other = songOf(track); return Boolean(song && other && other.title === song.title && other.artist === song.artist); }) as MusicTrack;
};
/** All places after this one; with "repeat all" also those before it. */
function following(): number[] {
  const at = state.order.indexOf(state.index);
  return state.repeat === "all" ? [...state.order.slice(at + 1), ...state.order.slice(0, at)] : state.order.slice(at + 1);
}
function lookFurther() {
  const songs = following().slice(0, LOOK_AHEAD).map((index) => songOf(state.queue[index])).filter((song): song is Song => song !== null);
  if (songs.length) void lookAhead(sourceNow(), songs);
}
/** The next song's address is asked while this one plays, so it starts at once. */
function prepareNext() {
  const next = state.queue[following()[0]];
  if (next && (isPlaceholder(next.streamUrl) || next.streamUrl.startsWith(`${ADDON_STREAM_SCHEME}:`))) void addressOf(next).catch(() => undefined);
}
function ended() {
  const at = state.order.indexOf(state.index);
  if (state.sleepAtEnd) {
    const next = state.order[at + 1] ?? (state.repeat === "all" ? state.order[0] : undefined);
    set({ sleepAtEnd: false, ...(next === undefined || state.repeat === "one" ? {} : { index: next }) });
    void start(0, false);
    return;
  }
  if (state.repeat === "one") { void start(); return; }
  const next = state.order[at + 1] ?? (state.repeat === "all" ? state.order[0] : undefined);
  if (next === undefined) { wanted = false; set({ playing: false, buffering: false }); return; }
  set({ index: next });
  void start();
}

let radioTurn = 0;
export function playQueue(queue: MusicTrack[], from = 0, shuffle = false) {
  if (!queue.length) return;
  const index = shuffle ? Math.floor(Math.random() * queue.length) : Math.max(0, Math.min(from, queue.length - 1));
  const all = straight(queue.length);
  set({ queue, index, shuffle, order: shuffle ? [index, ...shuffled(all.filter((place) => place !== index))] : all });
  reported = "";
  void start();
  const mine = ++radioTurn;
  // One song goes on with songs like it.
  if (queue.length === 1 && !shuffle) void radio(sourceNow(), queue[0]).then((more) => {
    if (mine !== radioTurn || !more.length || state.queue.length !== 1 || current()?.id !== queue[0].id) return;
    insert(more, 1);
  }).catch(() => undefined);
}
function insert(tracks: MusicTrack[], at: number) {
  const queue = [...state.queue.slice(0, at), ...tracks, ...state.queue.slice(at)], moved = (place: number) => place >= at ? place + tracks.length : place;
  const order = state.order.map(moved), fresh = tracks.map((_, index) => at + index);
  order.splice(at === state.index + 1 ? order.indexOf(moved(state.index)) + 1 : order.length, 0, ...fresh);
  set({ queue, index: moved(state.index), order });
  lookFurther();
}
export function playNext(track: MusicTrack) { if (state.queue.length) insert([track], state.index + 1); else playQueue([track]); }
export function addToQueue(track: MusicTrack) { if (state.queue.length) insert([track], state.queue.length); else playQueue([track]); }
export function removeFromQueue(index: number) {
  if (index === state.index || !state.queue[index]) return;
  const moved = (place: number) => place > index ? place - 1 : place;
  set({ queue: state.queue.filter((_, place) => place !== index), index: moved(state.index), order: state.order.filter((place) => place !== index).map(moved) });
}
export function skipTo(index: number) { if (state.queue[index]) { set({ index }); void start(); } }
export function pause() { wanted = false; audio?.pause(); if (state.buffering) set({ buffering: false }); }
export function togglePlay() {
  if (!current()) return;
  if (state.playing) { pause(); return; }
  if (state.buffering) return;
  if (!audio?.getAttribute("src")) { void start(position); return; }
  wanted = true;
  void audio.play().catch(() => undefined);
}
export function next() {
  const at = state.order.indexOf(state.index), to = state.order[at + 1] ?? (state.repeat === "all" ? state.order[0] : undefined);
  if (to !== undefined) skipTo(to);
}
export function previous() {
  const at = state.order.indexOf(state.index), to = state.order[at - 1] ?? (state.repeat === "all" ? state.order[state.order.length - 1] : undefined);
  if (position > 3 || to === undefined) seek(0); else skipTo(to);
}
export function seek(seconds: number) {
  const to = Math.max(0, state.duration > 0 ? Math.min(seconds, state.duration) : seconds);
  setPosition(to);
  if (audio?.getAttribute("src")) audio.currentTime = to;
}
export function toggleShuffle() {
  const all = straight(state.queue.length);
  set(state.shuffle ? { shuffle: false, order: all } : { shuffle: true, order: [state.index, ...shuffled(all.filter((place) => place !== state.index))] });
  lookFurther();
}
export const cycleRepeat = () => set({ repeat: state.repeat === "off" ? "all" : state.repeat === "all" ? "one" : "off" });
export function stop() {
  load++; radioTurn++;
  wanted = false;
  silence();
  cancelSleep();
  set({ ...EMPTY, repeat: state.repeat });
  setPosition(0);
}
/** A film or channel starts: the TV has one decoder, so the song lets go of it and keeps its place. */
export function makeRoom() {
  if (!state.queue.length || !audio?.getAttribute("src")) return;
  load++;
  wanted = false;
  silence();
  set({ playing: false, buffering: false });
}

// ── Sleep timer ──

let sleepTimers: number[] = [];
function clearSleep() { sleepTimers.forEach((timer) => window.clearTimeout(timer)); sleepTimers = []; if (audio) audio.volume = 1; }
export function setSleep(minutes: number) {
  clearSleep();
  const wait = minutes * 60_000;
  set({ sleepAt: Date.now() + wait, sleepAtEnd: false });
  for (let step = 1; step <= 20; step++) sleepTimers.push(window.setTimeout(() => { if (audio) audio.volume = 1 - step / 20; }, wait - FADE_MS + step * FADE_MS / 20));
  sleepTimers.push(window.setTimeout(() => { pause(); if (audio) audio.volume = 1; set({ sleepAt: null }); }, wait + 50));
}
export function sleepAtEnd() { clearSleep(); set({ sleepAt: null, sleepAtEnd: true }); }
export function cancelSleep() { clearSleep(); set({ sleepAt: null, sleepAtEnd: false }); }

// "Jump back in" on Music's start page: the web's record of a play knows only the artist, so the
// song is added there (scripts/patches.mjs).
const heard: { track: MusicTrack | null } = { track: null };
(globalThis as Record<string, unknown>).arvioHeard = <V extends { recent?: unknown[] }>(taste: V): V => {
  const track = heard.track;
  heard.track = null;
  return track ? { ...taste, recent: [track, ...(taste.recent ?? []).filter((song) => (song as MusicTrack | null)?.id !== track.id)].slice(0, 30) } : taste;
};

// Another profile has its own sources.
let profile: string | null = null;
musicLibrary.subscribe(() => {
  const next = musicLibrary.get().profileKey;
  if (next === profile) return;
  if (profile !== null && state.queue.length) stop();
  profile = next;
});

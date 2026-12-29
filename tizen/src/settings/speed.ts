// The internet speed test (Android's InternetSpeedTest.kt): the same server, times and limits.
import { useSyncExternalStore } from "react";

export interface Speed { phase: "idle" | "ping" | "download" | "upload" | "done" | "failed"; ping?: number; jitter?: number; down?: number; up?: number | null; live?: number | null; server?: string }
const BASE = "https://speed.cloudflare.com", MB = 1024 * 1024;
let now: Speed = { phase: "idle" };
const watchers = new Set<() => void>();
const put = (patch: Partial<Speed>) => { now = { ...now, ...patch }; watchers.forEach((tell) => tell()); };
export const useSpeed = () => useSyncExternalStore((tell) => { watchers.add(tell); return () => watchers.delete(tell); }, () => now);
export const running = (speed: Speed) => speed.phase === "ping" || speed.phase === "download" || speed.phase === "upload";
export const mbps = (value: number) => value >= 100 ? String(Math.round(value)) : value.toFixed(1);
export const verdict = (down: number) => down >= 100 ? "Excellent: even 4K remuxes play smoothly" : down >= 50 ? "Very good for 4K; the largest 4K remuxes may buffer" : down >= 25 ? "Good for 4K web releases; 4K remuxes will buffer"
  : down >= 10 ? "Fine for 1080p; 4K may buffer" : down >= 4 ? "Enough for 720p; 1080p may buffer" : "Too slow for smooth streaming";

/** One request that counts its bytes; XMLHttpRequest because only it tells how much was sent. */
function carry(up: boolean, body: Blob | null, moved: (bytes: number) => boolean): Promise<boolean> {
  return new Promise((done) => {
    const request = new XMLHttpRequest();
    let seen = 0;
    const count = (event: ProgressEvent) => { const more = event.loaded - seen; seen = event.loaded; if (!moved(more)) request.abort(); };
    request.open(up ? "POST" : "GET", up ? `${BASE}/__up` : `${BASE}/__down?bytes=25000000&at=${Math.random()}`);
    if (up) request.upload.onprogress = count; else { request.responseType = "arraybuffer"; request.onprogress = count; }
    request.timeout = 10_000;
    request.onload = () => done(request.status < 400);
    request.onerror = request.onabort = request.ontimeout = () => done(false);
    request.send(body);
  });
}
async function throughput(up: boolean): Promise<number> {
  const started = performance.now(), end = started + (up ? 6000 : 8000), cap = (up ? 60 : 300) * MB;
  const body = up ? new Blob([new Uint8Array(8 * MB)]) : null;
  let total = 0, ramp = -1, rampAt = 0, last = 0, lastAt = started;
  const going = () => performance.now() < end && total < cap;
  const rate = (bytes: number, ms: number) => ms > 0 ? bytes * 8 / (ms / 1000) / 1_000_000 : 0;
  const sampler = window.setInterval(() => {
    const at = performance.now();
    if (ramp < 0 && at - started >= 1000) { ramp = total; rampAt = at; }
    if (at - lastAt >= 750) { put({ live: rate(total - last, at - lastAt) }); last = total; lastAt = at; }
  }, 250);
  const worker = async () => { while (going()) if (!await carry(up, body, (bytes) => { total += bytes; return going(); })) return; };
  await Promise.all(Array.from({ length: up ? 3 : 4 }, worker));
  window.clearInterval(sampler);
  const at = performance.now();
  if (total <= 0) throw new Error("No data moved");
  return ramp >= 0 && ramp < total && at - rampAt > 300 ? rate(total - ramp, at - rampAt) : rate(total, at - started);
}
export async function startSpeed(): Promise<void> {
  if (running(now)) return;
  now = { phase: "idle" };
  put({ phase: "ping" });
  try {
    const samples: number[] = [];
    for (let attempt = 0; attempt < 7; attempt++) {
      const at = performance.now(), response = await fetch(`${BASE}/__down?bytes=0&at=${Math.random()}`, { cache: "no-store" });
      if (!response.ok) throw new Error(`HTTP ${response.status}`);
      await response.arrayBuffer();
      if (attempt) samples.push(performance.now() - at); else put({ server: response.headers.get("cf-ray")?.split("-").pop() });
    }
    const jitter = samples.slice(1).reduce((sum, value, index) => sum + Math.abs(value - samples[index]), 0) / (samples.length - 1);
    put({ ping: Math.round([...samples].sort((a, b) => a - b)[3]), jitter: Math.round(jitter), phase: "download", live: null });
    put({ down: await throughput(false), phase: "upload", live: null });
    put({ up: await throughput(true).catch(() => null), phase: "done", live: null });
  } catch { put({ phase: "failed", live: null }); }
}

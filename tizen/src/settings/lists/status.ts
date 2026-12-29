// How the TV lists did at their last refresh, kept on the TV like Android's IptvSourceStatus.kt,
// and what the provider says about the subscription.
import { useEffect, useState } from "react";
import { buildXtreamPlayerApiUrl, fetchXtreamJson, playlistProxyHeaders, xtreamInfoFromUrl, type XtreamInfo } from "@/lib/iptv";
import { playlistErrorCause } from "@/lib/iptvGuide";
import { channelPlaylistId } from "@/lib/stalkerPortals";
import type { AppSettings, IptvSnapshot } from "@/lib/types";

export interface Status { channels: number; at: number; problem?: "unreachable" | "no_channels" }
const KEY = "arvio.tv.lists";
const read = (): Record<string, Status> => { try { return JSON.parse(localStorage.getItem(KEY) ?? "{}"); } catch { return {}; } };

/** The status per list, brought up to date with what is loaded now. */
export function useStatuses(profile: string, snapshot: IptvSnapshot): Record<string, Status> {
  const [all, setAll] = useState(read);
  useEffect(() => {
    if (!snapshot.loadedAt || (!snapshot.channels.length && !snapshot.playlistErrors?.length)) return;
    const counts = new Map<string, number>();
    for (const channel of snapshot.allChannels ?? snapshot.channels) { const id = channelPlaylistId(channel.id); counts.set(id, (counts.get(id) ?? 0) + 1); }
    const next = { ...read() };
    counts.forEach((channels, id) => { next[`${profile}|${id}`] = { channels, at: snapshot.loadedAt }; });
    for (const { playlistId, message } of snapshot.playlistErrors ?? []) {
      const key = `${profile}|${playlistId}`;
      next[key] = { channels: next[key]?.channels ?? 0, at: next[key]?.at ?? 0, problem: playlistErrorCause(message) === "empty" ? "no_channels" : "unreachable" };
    }
    try { localStorage.setItem(KEY, JSON.stringify(next)); } catch { /* No room: they are read again next time. */ }
    setAll(next);
  }, [profile, snapshot]);
  return all;
}

export interface Account { refused?: boolean; ended?: boolean; until?: number; streams?: number }
interface Answer { user_info?: { auth?: unknown; status?: unknown; exp_date?: unknown; max_connections?: unknown } }
export async function askAccount(login: XtreamInfo, userAgent?: string): Promise<Account | null> {
  const user = (await fetchXtreamJson<Answer>(buildXtreamPlayerApiUrl(login.baseUrl, login.username, login.password), playlistProxyHeaders(userAgent)))?.user_info;
  if (!user) return null;
  if (String(user.auth) === "0") return { refused: true };
  const until = Number(user.exp_date) * 1000 || undefined, status = String(user.status ?? "").toLowerCase();
  return { until, streams: Number(user.max_connections) || undefined, ended: /expired|banned|disabled/.test(status) || Boolean(until && until <= Date.now()) };
}

const accounts = new Map<string, Account | null>();
/** Subscriptions by list id; asked once per list while the app is open. */
export function useAccounts(settings: AppSettings): Record<string, Account | undefined> {
  const [, renew] = useState(0);
  useEffect(() => {
    let live = true;
    void (async () => {
      for (const list of settings.iptvPlaylists) {
        const login = list.enabled ? xtreamInfoFromUrl(list.m3uUrl) : null;
        if (!login || accounts.has(list.m3uUrl)) continue;
        accounts.set(list.m3uUrl, null);
        await askAccount(login, settings.customUserAgent).then((account) => { accounts.set(list.m3uUrl, account); }, () => { accounts.delete(list.m3uUrl); });
        if (!live) return;
        renew((value) => value + 1);
      }
    })();
    return () => { live = false; };
  }, [settings.iptvPlaylists, settings.customUserAgent]);
  return Object.fromEntries(settings.iptvPlaylists.map((list) => [list.id, accounts.get(list.m3uUrl) ?? undefined]));
}

export const hostOf = (address: string) => { try { return new URL(/^[a-z]+:\/\//i.test(address.trim()) ? address.trim().split(" ")[0] : `http://${address.trim().split(" ")[0]}`).hostname; } catch { return ""; } };

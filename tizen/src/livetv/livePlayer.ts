// Plays the chosen channel. The web store resolves it (playChannel, playCatchup); this opens it in
// the TV's own player, in the corner of the guide or over the whole screen, and reconnects when
// the provider drops it.
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { takeLiveReconnect, xtreamTwinUrl, type LiveReconnects } from "@/lib/liveTvPlayback";
import { fetchXtreamAccountUsage, playlistProxyHeaders } from "@/lib/iptv";
import { ACCOUNT_CHECK_TIMEOUT_MS, accountVerdict, iptvAccountOf, noteIptvAccountInUse, shouldCheckIptvAccount } from "@/lib/iptvConnections";
import type { StreamSource } from "@/lib/types";
import { createEngine, type Box, type Engine, type Fit } from "~/player/engine";
import { keepAwake } from "~/platform/tv";
import { useStable } from "~/ui/kit";

/** "busy": the account already plays on as many screens as the provider allows, so nothing was opened. */
export type LiveStatus = "loading" | "playing" | "failed" | "busy";
export interface LivePlayer { engine: Engine | null; status: LiveStatus; paused: boolean; reconnecting: boolean; /** Why it failed or is being tried again, as a text of the app. */ failure: string; usage: { active: number; max: number } | null; retry: (skipCheck?: boolean) => void }
/** A channel that shows nothing for this long gets the same treatment as one that fails. */
const failureOf = (error: string) => /CONNECTION|NETWORK|TIMED?_?OUT/i.test(error) ? "Network or provider error" : /FORMAT|URI|NOT_SUPPORTED/i.test(error) ? "Problem with the stream format" : /DECOD|RESOURCE/i.test(error) ? "This device cannot decode the stream" : "The source did not start";
const START_LIMIT_MS = 20_000;
const STALL_LIMIT_MS = 25_000;

export function useLivePlayer(stream: StreamSource | null, options: { box: Box | null; fit?: Fit; userAgent?: string; xtreamOrigin?: string | null; startAt?: number; /** Other addresses of the same programme. */ others?: string[]; onEnded?: () => void }): LivePlayer {
  const [engine, setEngine] = useState<Engine | null>(null);
  const [status, setStatus] = useState<LiveStatus>("loading");
  const [paused, setPaused] = useState(false);
  const [reconnecting, setReconnecting] = useState(false);
  const [failure, setFailure] = useState("");
  const [usage, setUsage] = useState<LivePlayer["usage"]>(null);
  const skipCheck = useRef(false);
  const [round, setRound] = useState(0);
  const own = useRef<Engine | null>(null);
  const budget = useRef<LiveReconnects | null>(null);
  const latest = useRef(options);
  latest.current = options;
  const ended = useStable(() => options.onEnded?.());
  const url = stream?.url;

  useEffect(() => {
    if (!stream || !url) { own.current?.destroy(); own.current = null; setEngine(null); return undefined; }
    const live = stream.addonName !== "Catch-up";
    setUsage(null);
    setFailure("");
    setReconnecting(false);
    // One player for every channel: AVPlay has only one, and opening it again is faster than making a new one.
    const player = own.current ??= createEngine();
    setEngine(player);
    let tries = 0, timer = 0, closed = false, started = false, twin: string | null | undefined;
    let current = url;
    const account = iptvAccountOf(stream, { liveTv: live, xtreamOrigin: latest.current.xtreamOrigin });
    const watch = (ms: number) => { window.clearTimeout(timer); timer = window.setTimeout(failed, ms); };
    const open = () => {
      if (closed) return;
      setStatus("loading");
      setPaused(false);
      if (account) noteIptvAccountInUse(account);
      const { box, fit, userAgent, startAt } = latest.current;
      player.setBox(box);
      player.setFit(fit ?? "auto");
      player.open(current, { live, startAt: live ? 0 : startAt, headers: stream.behaviorHints?.proxyHeaders?.request ?? undefined, userAgent, ultraHd: true });
      watch(START_LIMIT_MS);
    };
    function failed() {
      if (closed) return;
      window.clearTimeout(timer);
      setFailure(failureOf(player.error));
      // Some panels refuse one of the two formats of a channel: try the other before giving up.
      if (!started && twin === undefined && live) {
        twin = xtreamTwinUrl(current, latest.current.xtreamOrigin);
        if (twin) { current = twin; open(); return; }
      }
      const other = !started && !live ? latest.current.others?.[tries++] : undefined;
      if (other) { current = other; open(); return; }
      const wait = live ? takeLiveReconnect(budget, url!, Date.now()) : null;
      if (wait === null) { setReconnecting(false); setStatus("failed"); return; }
      setReconnecting(true);
      setStatus("loading");
      if (twin) current = started ? current : url!;
      timer = window.setTimeout(open, wait);
    }
    const on: Array<[string, () => void]> = [
      ["playing", () => { started = true; window.clearTimeout(timer); setReconnecting(false); setStatus("playing"); setPaused(false); }],
      ["timeupdate", () => { if (!player.buffering && player.readyState === 3) window.clearTimeout(timer); }],
      ["waiting", () => { if (!player.seeking) { setStatus("loading"); if (live) watch(started ? STALL_LIMIT_MS : START_LIMIT_MS); } }],
      ["pause", () => { if (player.readyState) { setPaused(true); window.clearTimeout(timer); } }],
      ["play", () => setPaused(false)],
      ["error", failed],
      ["ended", () => { if (live) failed(); else ended(); }]
    ];
    on.forEach(([type, run]) => player.addEventListener(type, run));
    if (account && !skipCheck.current && shouldCheckIptvAccount(account)) {
      setStatus("loading");
      const silence = new Promise<null>((resolve) => window.setTimeout(() => resolve(null), ACCOUNT_CHECK_TIMEOUT_MS));
      const headers = stream.behaviorHints?.proxyHeaders?.request;
      void Promise.race([fetchXtreamAccountUsage(account, headers && Object.keys(headers).length ? headers : playlistProxyHeaders()).catch(() => null), silence]).then((found) => {
        if (closed) return;
        if (accountVerdict(found) !== "full") return open();
        setUsage(found && { active: found.active, max: found.max });
        setStatus("busy");
        own.current?.destroy(); own.current = null; setEngine(null);
      });
    } else open();
    skipCheck.current = false;
    return () => { closed = true; window.clearTimeout(timer); on.forEach(([type, run]) => player.removeEventListener(type, run)); };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [stream, url, round]);
  useEffect(() => () => { own.current?.destroy(); own.current = null; }, []);

  const { box, fit } = options;
  useLayoutEffect(() => { own.current?.setBox(box); }, [box?.x, box?.y, box?.width, box?.height, engine]); // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { own.current?.setFit(fit ?? "auto"); }, [fit, engine]);
  useEffect(() => {
    if (!engine) return undefined;
    document.documentElement.classList.add("is-playing");
    keepAwake(true);
    return () => { document.documentElement.classList.remove("is-playing"); keepAwake(false); };
  }, [engine]);
  return { engine, status, paused, reconnecting, failure, usage, retry: (skip = false) => { skipCheck.current = skip; budget.current = null; setRound((value) => value + 1); } };
}

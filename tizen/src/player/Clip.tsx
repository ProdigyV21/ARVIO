// Trailers and other YouTube films. YouTube only plays inside a page with a real address, which
// an app on the TV does not have, so a tiny page on arvio.tv holds the YouTube player.
import { useEffect, useRef, useState } from "react";
import { useAppPick } from "@/lib/store";
import { frames, LARGE_MS, otherTrailer } from "~/home/Trailer";
import { keepAwake } from "~/platform/tv";
import { useKeys } from "~/ui/focus";
import { Spinner, useT } from "~/ui/kit";
import { SeekBar } from "./Chrome";
import { endSession } from "./session";

const PAGE = process.env.ARVIO_YOUTUBE_PAGE as string;
export function Clip({ id }: { id: string }) {
  const t = useT();
  const { closePlayer, selected, settings } = useAppPick("closePlayer", "selected", "settings");
  const [tried, setTried] = useState([id]);
  const video = tried[tried.length - 1];
  const frame = useRef<HTMLIFrameElement>(null);
  const [state, setState] = useState({ at: 0, length: 0, playing: false, begun: false, failed: false });
  const [shown, setShown] = useState(0);
  const [small, setSmall] = useState(frames.small);
  const leave = () => { closePlayer(); endSession(); };
  const tell = (action: string, value?: number) => frame.current?.contentWindow?.postMessage({ arvio: action, value }, "*");
  const failed = () => setState((old) => ({ ...old, failed: true }));
  const refused = () => { if (selected) void otherTrailer(selected, tried, settings.language || "en-US").then((next) => next ? setTried([...tried, next]) : failed()); else failed(); };
  const now = useRef({ leave, refused });
  now.current = { leave, refused };
  useEffect(() => {
    const hear = ({ data, source }: MessageEvent) => {
      if (source !== frame.current?.contentWindow || !data || typeof data !== "object" || !("arvioState" in data)) return;
      if (data.arvioState === "ended") now.current.leave();
      else if (data.arvioState === "error") now.current.refused();
      else setState({ at: Number(data.at) || 0, length: Number(data.length) || 0, playing: data.arvioState === "playing", begun: data.arvioState !== "loading", failed: false });
    };
    window.addEventListener("message", hear);
    keepAwake(true);
    const late = window.setTimeout(() => setState((old) => old.begun ? old : { ...old, failed: true }), 20_000);
    return () => { window.removeEventListener("message", hear); window.clearTimeout(late); keepAwake(false); };
  }, []);
  useEffect(() => {
    if (state.begun) { if (small) frames.small = true; return undefined; }
    if (small) return undefined;
    const timer = window.setTimeout(() => setSmall(true), LARGE_MS);
    return () => window.clearTimeout(timer);
  }, [state.begun, small, video]);
  useEffect(() => { if (!shown) return undefined; const timer = window.setTimeout(() => setShown(0), 3000); return () => window.clearTimeout(timer); }, [shown]);
  useKeys(({ key }) => {
    if (key === "back" || key === "stop") { leave(); return true; }
    if (key === "ok" || key === "playpause" || key === "play" || key === "pause") tell(key === "play" ? "play" : key === "pause" || state.playing ? "pause" : "play");
    if (key === "left" || key === "rw") tell("seek", Math.max(0, state.at - 10));
    if (key === "right" || key === "ff") tell("seek", state.at + 10);
    setShown(performance.now());
    return true;
  }, true, 20);
  return <div className="player player-clip">
    <iframe key={`${video}${small}`} className={small ? "is-small" : ""} ref={frame} src={`${PAGE}?v=${video}`} allow="autoplay; encrypted-media" title="YouTube" />
    {!state.begun && !state.failed && <div className="player-wait"><Spinner size={40} /></div>}
    {state.failed && <div className="player-wait"><p>{t("Couldn't play this video")}</p></div>}
    <div className={`player-ui ${shown || (state.begun && !state.playing) ? "is-on" : ""}`}><div className="player-bottom"><SeekBar at={state.at} length={state.length} on={false} /></div></div>
  </div>;
}

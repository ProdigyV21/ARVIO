// Music around the whole app: the remote's music buttons, and making room when a film starts.
import { useEffect } from "react";
import { useKeys } from "~/ui/focus";
import { mediaKey } from "./Player";
import { current, makeRoom, musicNow, useMusic } from "./engine";

/** `video` is on while a film or a channel has the TV's only decoder. */
export function MusicHost({ video }: { video: boolean }) {
  const music = useMusic(), on = Boolean(current(music));
  useEffect(() => { if (video) makeRoom(); }, [video]);
  useKeys((press) => mediaKey(press, musicNow().playing, false), on && !video, -2);
  return null;
}

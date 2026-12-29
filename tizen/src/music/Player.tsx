// The song over the whole screen: cover, buttons, lyrics, queue and sleep timer (Android's TvPlayer).
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { isFavoriteTrack, toggleFavoriteTrack, useMusicLibrary } from "@/lib/music/library";
import type { MusicTrack } from "@/lib/music/types";
import { Choices, Pill } from "~/ui/Choices";
import { F, focusElement, Overlay, type Press } from "~/ui/focus";
import { Glide, useBox } from "~/ui/Glide";
import { Icon, Spinner, useAccent, useStable, useT } from "~/ui/kit";
import { isPale, textOn, useTint, veil } from "./cover";
import { Songs } from "./List";
import { lineAt } from "./lyrics";
import { askTrack } from "./menus";
import { Bars, Blurred, Chip, Cover, joined, Round, time, useNote, useSleepLabel } from "./parts";
import { places } from "./places";
import { cancelSleep, current, cycleRepeat, isPreparing, next, pause, previous, problemOf, removeFromQueue, seek, setSleep, skipTo, sleepAtEnd, stop, toggleShuffle, togglePlay, upNext, useMusic, usePosition } from "./engine";
import { loadLyrics, setPlayerOpen, useMusicPage } from "./store";

/** The remote's own buttons for a song; true when it was one of them. */
export function mediaKey({ key }: Press, playing: boolean, all: boolean): boolean {
  if (key === "playpause") togglePlay();
  else if (key === "play") { if (!playing) togglePlay(); }
  else if (key === "pause" || key === "stop") pause();
  else if (key === "next" || (all && key === "ff")) next();
  else if (key === "previous" || (all && key === "rw")) previous();
  else return false;
  return true;
}

export function Player() { const track = current(useMusic()); return track ? <Screen track={track} /> : null; }
function Screen({ track }: { track: MusicTrack }) {
  const t = useT(), own = useAccent(), music = useMusic(), { collections } = useMusicLibrary();
  const tint = useTint(track.coverUrl), accent = tint?.accent ?? own, base = tint?.background ?? "#000000";
  const [lyrics, setLyrics] = useState(false), [queue, setQueue] = useState(false), [sleep, setSleepOpen] = useState(false);
  const liked = isFavoriteTrack(collections, track.id), note = useNote(music, false), left = useSleepLabel(music);
  const column = useRef<HTMLDivElement>(null), fixed = useRef<HTMLDivElement>(null), queueChip = useRef<HTMLDivElement | null>(null);
  useEffect(() => { if (lyrics) loadLyrics(track); /* eslint-disable-next-line react-hooks/exhaustive-deps */ }, [lyrics, track.id]);
  const room = useBox(column).height - useBox(fixed).height;
  const coming = lyrics ? [] : upNext(music).slice(0, Math.max(0, Math.min(2, Math.floor((room - 40) / 56) - 1))).map((place) => music.queue[place]);
  const closeQueue = () => { setQueue(false); window.setTimeout(() => focusElement(queueChip.current), 0); };
  const size = lyrics ? 250 : 340, pale = isPale(accent);
  return <Overlay className="m-player" onClose={() => { if (queue) closeQueue(); else setPlayerOpen(false); }} onKey={(press) => mediaKey(press, music.playing, true)}>
    <div className="m-player-in" style={{ ["--accent" as string]: accent, ["--on-accent" as string]: pale ? "#fff" : textOn(accent), ["--fill" as string]: pale ? "rgba(255, 255, 255, .3)" : accent, ["--band" as string]: veil(accent, 0.3) }}>
      <Blurred url={track.coverUrl} />
      <div className="m-player-shade" style={{ background: `linear-gradient(90deg, ${veil(base, 0.55)}, ${veil(base, 0.8)}, rgba(0, 0, 0, .92))` }} />
      <div className={`m-player-row ${lyrics ? "has-lyrics" : ""}`}>
        <div className="m-player-cover" style={{ width: size * 2 }}>
          <div className={`m-player-square ${music.playing ? "" : "is-paused"}`} style={{ width: size * 2, height: size * 2 }}><div key={track.id}><Cover url={track.coverUrl} icon="musicNote" size={340} radius={20} large /></div></div>
          {lyrics && <><h2>{track.title}</h2><p>{track.artist}</p></>}
        </div>
        <div className="m-player-column" ref={column}>
          {lyrics && <Lyrics track={track} />}
          <div ref={fixed}>
            {!lyrics && <><h1>{track.title}</h1><p className="m-player-by">{joined([track.artist.trim(), track.album.trim()])}</p></>}
            {note && <p className={`m-note ${problemOf(music) ? "is-problem" : ""}`}>{note}</p>}
            {left && <p className="m-sleep"><Icon name="bedtime" size={16} /><span>{left}</span></p>}
            <SeekBar duration={music.duration} />
            <div className="m-buttons" data-group="">
              <Round icon="shuffle" active={music.shuffle} onOk={toggleShuffle} /><Round icon="skipPrevious" size={56} onOk={previous} />
              <F className="m-play" auto style={{ width: lyrics ? 128 : 168, height: lyrics ? 128 : 168 }} onOk={togglePlay}>{isPreparing(music) ? <Spinner size={(lyrics ? 64 : 84) * 0.4} /> : <Icon name={music.playing ? "pause" : "play"} size={(lyrics ? 64 : 84) * 0.55} />}</F>
              <Round icon="skipNext" size={56} onOk={next} /><Round icon={music.repeat === "one" ? "repeatOne" : "repeat"} active={music.repeat !== "off"} onOk={cycleRepeat} />
              <Round icon="close" onOk={() => { setPlayerOpen(false); stop(); }} />
            </div>
            <div className="m-extras" data-group="">
              <Round icon={liked ? "heart" : "heartBorder"} active={liked} onOk={() => toggleFavoriteTrack(track)} />
              <Chip label={t("Lyrics")} icon="lyrics" chosen={lyrics} onOk={() => setLyrics(!lyrics)} /><Chip label={t("Queue")} icon="queue" chosen={false} elementRef={queueChip} onOk={() => { places.delete("queue"); setQueue(true); }} />
              <Round icon="bedtime" active={Boolean(music.sleepAt) || music.sleepAtEnd} onOk={() => setSleepOpen(true)} /><Round icon="more" onOk={() => askTrack(t, track)} />
            </div>
          </div>
          {coming.length > 0 && <div className="m-coming"><b>{t("Up next")}</b>{coming.map((song, index) => <p key={index}>{song.title}{song.artist.trim() ? `  ·  ${song.artist}` : ""}</p>)}</div>}
        </div>
      </div>
      {queue && <Queue onClose={closeQueue} />}
    </div>
    {sleep && <Choices title={t("Sleep timer")} onClose={() => setSleepOpen(false)} items={[
      ...[15, 30, 45, 60, 90].map((minutes) => ({ label: t("%1$d minutes", minutes), icon: "bedtime" as const, run: () => setSleep(minutes) })),
      { label: t("End of this song"), icon: "musicNote", run: sleepAtEnd }, ...(music.sleepAt || music.sleepAtEnd ? [{ label: t("Turn off timer"), icon: "close" as const, run: cancelSleep }] : [])
    ]} />}
  </Overlay>;
}

function SeekBar({ duration }: { duration: number }) {
  const position = usePosition(), part = Math.max(0, Math.min(1, position / Math.max(1, duration)));
  return <div className="m-seek">
    <F className="m-seek-bar" onKey={({ key }) => { if (key !== "left" && key !== "right") return false; seek(position + (key === "right" ? 10 : -10)); return true; }}><i /><i style={{ width: `${part * 100}%` }} /><b style={{ left: `${part * 100}%` }} /></F>
    <div><span>{time(position)}</span><span>{time(duration)}</span></div>
  </div>;
}

function Queue({ onClose }: { onClose: () => void }) {
  const t = useT(), music = useMusic(), now = current(music), coming = upNext(music), tracks = coming.map((place) => music.queue[place]);
  // It lies over the player, and only its own songs can be reached.
  return <div className="m-queue" data-layer="">
    <h2>{t("Queue")}</h2>
    {now && <><h3>{t("Now playing")}</h3><div className="m-queue-now"><Cover url={now.coverUrl} icon="musicNote" size={52} radius={6} /><span className="grow"><b>{now.title}</b><small>{now.artist}</small></span><Bars playing={music.playing} /></div></>}
    <h3>{t("Up next")}</h3>
    {tracks.length ? <div className="m-queue-list"><Songs cover plain auto part="queue" memory="queue" icon="close" tracks={tracks} onPlay={(index) => skipTo(coming[index])} onMenu={(index) => removeFromQueue(coming[index])} /></div>
      : <><p>{t("Nothing else in the queue.")}</p><Pill label={t("Close")} icon="close" auto onOk={onClose} /></>}
  </div>;
}

function Lyrics({ track }: { track: MusicTrack }) {
  const t = useT(), { lyrics } = useMusicPage(), mine = lyrics?.id === track.id ? lyrics : null, found = mine?.found;
  return <div className="m-lyrics">
    {!mine || mine.loading ? <Spinner size={28} /> : mine.failed ? <p>{t("Couldn't load the lyrics.")}</p>
      : found?.synced.length ? <Synced lines={found.synced} />
        : found?.plain?.trim() ? <div className="m-plain"><div>{found.plain}</div><small>{t("Lyrics: LRCLIB")}</small></div>
          : <p>{t(found?.instrumental ? "Instrumental" : "No lyrics found for this song.")}</p>}
  </div>;
}
function Synced({ lines }: { lines: Array<{ at: number; text: string }> }) {
  const t = useT(), at = lineAt(lines, usePosition());
  const box = useRef<HTMLDivElement>(null), list = useRef<HTMLDivElement>(null), { height } = useBox(box);
  const [to, setTo] = useState(0);
  const place = useStable(() => {
    const line = list.current?.children[at] as HTMLElement | undefined;
    if (line && height) setTo(Math.max(0, Math.min(list.current!.offsetHeight - height, line.offsetTop - height / 2 + line.offsetHeight / 2)));
  });
  useLayoutEffect(place, [at, height, lines, place]);
  return <div className="m-synced" ref={box}><Glide to={to}><div ref={list} className="m-synced-list">
    {lines.map((line, index) => <p key={index} className={index === at ? "is-now" : index < at ? "is-past" : ""}><span>{line.text || "♪"}</span></p>)}
    <small>{t("Lyrics: LRCLIB")}</small>
  </div></Glide></div>;
}

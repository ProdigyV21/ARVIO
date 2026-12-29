// The Music page (Android's TvMusicScreen.kt): its tabs, the pages over them and the player.
import { useEffect, useRef } from "react";
import { useMusicLibrary } from "@/lib/music/library";
import { Choices } from "~/ui/Choices";
import { focusRoot, move, useKeys } from "~/ui/focus";
import { useAccent, useT } from "~/ui/kit";
import { nav, useNav } from "~/ui/nav";
import { isPale, textOn } from "./cover";
import { Library } from "./Library";
import { focusPart } from "./List";
import { ask, useQuestion } from "./menus";
import { Page } from "./Pages";
import { mediaKey, Player } from "./Player";
import { current, useMusic } from "./engine";
import { Connect, SourcePrompt, useMusicSources } from "./Sources";
import { askPlaylist, closePage, connectView, followLibrary, intoPlaylist, newPlaylist, pageKey, setPlayerOpen, useMusicPage } from "./store";

export function Music({ hidden }: { hidden: boolean }) {
  const t = useT(), accent = useAccent(), state = useMusicPage(), music = useMusic(), question = useQuestion();
  const { collections } = useMusicLibrary(), library = useMusicSources(), { bar, barFocused } = useNav(), { pages, connecting, adding } = state;
  useEffect(() => { followLibrary(); }, [library]);
  useEffect(() => () => { ask(null); connectView(false); setPlayerOpen(false); askPlaylist(null); }, []);
  const page = pages[pages.length - 1], depth = useRef(pages.length), back = pages.length < depth.current;
  useEffect(() => { depth.current = pages.length; });
  const song = current(music), playerOpen = state.playerOpen && Boolean(song), shown = !hidden;
  // Closing the player goes to the song at the top.
  const wasOpen = useRef(false);
  useEffect(() => { if (wasOpen.current && !playerOpen) window.setTimeout(() => { if (focusRoot() === document.body && !focusPart("now")) focusPart("tab"); }, 60); wasOpen.current = playerOpen; }, [playerOpen]);
  useKeys((press) => {
    if (song && mediaKey(press, music.playing, true)) return true;
    if (focusRoot() !== document.body) return false;
    if (barFocused) { if (press.key !== "down") return false; if (!press.repeat) { if (page || connecting) nav.hideBar(); if (page || connecting || !focusPart("tab")) move("down"); } return true; }
    if (press.key !== "back") return false;
    if (connecting) { connectView(false); return true; }
    if (pages.length) { closePage(); return true; }
    return false;
  }, shown, 0);
  const pale = isPale(accent);
  return <div className="page music" style={{ visibility: shown ? "visible" : "hidden", ["--accent" as string]: accent, ["--on-accent" as string]: textOn(accent), ["--fill" as string]: pale ? "rgba(255, 255, 255, .3)" : accent }}>
    <div className={`m-body ${bar || barFocused ? "" : "is-lifted"}`}>
      {library.profileKey === null ? null : connecting ? <Connect onTop={() => nav.showBar()} /> : page ? <Page key={pageKey(page)} page={page} back={back} /> : <Library key={state.library} active={shown && !barFocused} />}
    </div>
    {playerOpen && shown && <Player />}
    {question && shown && <Choices title={question.title} text={question.text} items={question.items} onClose={() => ask(null)} />}
    {state.sourcePrompt && shown && <SourcePrompt />}
    {adding && shown && <Choices stay title={t("Add to playlist")} onClose={() => askPlaylist(null)} items={[
      ...collections.playlists.map((list) => ({ label: list.name, icon: "queue" as const, run: () => intoPlaylist(list.id, adding) })),
      { label: t("New playlist"), icon: "playlistAdd", run: () => newPlaylist(adding[0]?.album.trim() || "Playlist", adding) }
    ]} />}
  </div>;
}

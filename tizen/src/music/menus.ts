// What holding OK offers, and the questions over the Music page (Android's trackChoices and friends).
import { useSyncExternalStore } from "react";
import { isFavoriteAlbum, isFavoriteTrack, musicLibrary, toggleFavoriteAlbum, toggleFavoriteTrack } from "@/lib/music/library";
import type { MusicAlbum, MusicArtist, MusicTrack } from "@/lib/music/types";
import type { Pick } from "~/ui/Choices";
import type { T } from "~/ui/kit";
import { isPinned, pinOf, type Pin } from "./rows";
import { addToQueue, playNext } from "./engine";
import { askPlaylist, openArtistOf, play, playAlbums, shuffle, togglePin } from "./store";

export interface Question { title: string; text?: string; items: Pick[] }
let question: Question | null = null;
const listeners = new Set<() => void>();
export function ask(next: Question | null) { if (next && !next.items.length) return; question = next; listeners.forEach((listener) => listener()); }
export const useQuestion = () => useSyncExternalStore((listener) => { listeners.add(listener); return () => { listeners.delete(listener); }; }, () => question);

const kept = () => musicLibrary.get().collections;
const pinItem = (t: T, pin: Pin): Pick => { const pinned = isPinned(kept(), pin.type, pin.id); return { label: t(pinned ? "Unpin from Speed dial" : "Pin to Speed dial"), icon: pinned ? "pin" : "pinO", run: () => togglePin(pin) }; };
export const askPin = (t: T, pin: Pin, name = pin.name) => ask({ title: name, items: [pinItem(t, pin)] });
export function askTrack(t: T, track: MusicTrack, extra: Pick[] = []) {
  const liked = isFavoriteTrack(kept(), track.id);
  ask({ title: track.title, items: [...extra,
    { label: t(liked ? "Remove from liked songs" : "Add to liked songs"), icon: liked ? "heart" : "heartBorder", run: () => toggleFavoriteTrack(track) },
    { label: t("Add to playlist"), icon: "playlistAdd", run: () => askPlaylist([track]) },
    { label: t("Play next"), icon: "playlistPlay", run: () => playNext(track) },
    { label: t("Add to queue"), icon: "queue", run: () => addToQueue(track) }
  ] });
}
export function askAlbum(t: T, album: MusicAlbum) {
  const liked = isFavoriteAlbum(kept(), album.id);
  ask({ title: album.name, items: [
    { label: t("Play"), icon: "play", run: () => void playAlbums([album]) }, { label: t("Shuffle"), icon: "shuffle", run: () => void playAlbums([album], true) },
    { label: t(liked ? "Remove from favourites" : "Add to favourites"), icon: liked ? "heart" : "heartBorder", run: () => toggleFavoriteAlbum(album) },
    pinItem(t, pinOf.album(album)),
    ...(album.artistId?.trim() ? [{ label: t("Go to artist"), icon: "person", run: () => openArtistOf(album) } as Pick] : [])
  ] });
}
export const askArtist = (t: T, artist: MusicArtist) => askPin(t, pinOf.artist(artist));
export function askList(t: T, pin: Pin, tracks: MusicTrack[]) {
  ask({ title: pin.name, items: [
    ...(tracks.length ? [{ label: t("Play"), icon: "play", run: () => play(tracks) }, { label: t("Shuffle"), icon: "shuffle", run: () => shuffle(tracks) }] as Pick[] : []), pinItem(t, pin)
  ] });
}

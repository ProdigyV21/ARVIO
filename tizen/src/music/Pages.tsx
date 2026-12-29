// The pages over the Music tabs: an album, an artist, a playlist, everything of a row
// (Android's TvAlbumPage, TvArtistPage, TvPlaylistPage and TvShelfPage).
import { useEffect, useRef, type ReactNode } from "react";
import { isFavoriteAlbum, removeFromPlaylist, toggleFavoriteAlbum, useMusicLibrary } from "@/lib/music/library";
import { F, focusElement } from "~/ui/focus";
import { Pill } from "~/ui/Choices";
import { Icon, useStable, useT } from "~/ui/kit";
import { nav } from "~/ui/nav";
import { isPinned, LIKED, pinOf, type Pin } from "./rows";
import { AlbumGrid, focusPart, Songs } from "./List";
import { ask, askAlbum, askTrack } from "./menus";
import { Blurred, Cover, joined, Loading, Message, NowPlaying, Round, songs } from "./parts";
import { askPlaylist, closePage, dropPlaylist, openAlbum, openArtistOf, pageKey, play, playAlbums, setPlayerOpen, shuffle, togglePin, type MusicPage } from "./store";

type PageOf<K extends MusicPage["kind"]> = Extract<MusicPage, { kind: K }>;
export function Page({ page, back }: { page: MusicPage; back: boolean }) {
  return <div key={pageKey(page)} className={`m-page ${back ? "is-back" : ""}`} onFocus={() => nav.hideBar()}>
    {page.kind === "album" ? <Album page={page} /> : page.kind === "artist" ? <Artist page={page} /> : page.kind === "playlist" ? <Playlist page={page} /> : <Shelf page={page} />}
  </div>;
}

const Now = () => <NowPlaying onOpen={() => setPlayerOpen(true)} />;
function Shelf({ page }: { page: PageOf<"shelf"> }) {
  const t = useT();
  return <>
    <div className="m-shelf-top"><Round icon="arrowBack" onOk={closePage} /><h1>{page.title}</h1><Now /></div>
    <div className="m-content">{page.albums.length ? <AlbumGrid part="shelf" memory={pageKey(page)} auto albums={page.albums} columns={4} width={201} onOk={(index) => openAlbum(page.albums[index])} onMenu={(index) => askAlbum(t, page.albums[index])} />
      : <Message text={t("Nothing here yet. Search for a song, artist or playlist to get going.")} />}</div>
  </>;
}

/** The cover, the name and what can be done with it on the left; what is in it on the right. */
function Frame({ url, cover, title, artist, meta, canPlay, onPlay, onShuffle, actions, near = false, children }: {
  url: string | null; cover: ReactNode; title: string; artist?: { name: string; onOk?: () => void }; meta?: string; canPlay: boolean; onPlay: () => void; onShuffle: () => void; actions: ReactNode; near?: boolean; children: (toPlay: () => void) => ReactNode;
}) {
  const t = useT(), own = useRef<HTMLDivElement | null>(null);
  const toPlay = useStable(() => { focusElement(own.current); });
  // The remote starts on Play, and again once there is something to play.
  useEffect(() => { const timer = window.setTimeout(() => { if (!document.activeElement?.closest("[data-layer]")) focusElement(own.current, true); }, 120); return () => window.clearTimeout(timer); }, [canPlay]);
  return <>
    {url && <div className="m-page-back"><Blurred url={url} /></div>}
    <div className="m-side" data-scroll="y" data-edge="24">
      {cover}
      <h1>{title}</h1>
      {artist && (artist.onOk ? <F className="m-artist" onOk={artist.onOk}><span>{artist.name}</span></F> : <p className="m-by">{artist.name}</p>)}
      {meta && <p className="m-meta">{meta}</p>}
      <div className="m-side-pills" data-group=""><Pill label={t("Play")} icon="play" filled className={canPlay ? "" : "is-half"} auto elementRef={(element) => { own.current = element; }} onOk={() => { if (canPlay) onPlay(); }} /><Pill label={t("Shuffle")} icon="shuffle" off={!canPlay} onOk={onShuffle} /></div>
      <div className="m-side-rounds" data-group="">{actions}</div>
    </div>
    <div className={`m-main ${near ? "is-near" : ""}`}>
      <div className="m-page-top"><Round icon="arrowBack" onOk={closePage} /><span className="grow" /><Now /></div>
      <div className="m-main-list">{children(toPlay)}</div>
    </div>
  </>;
}
function PinButton({ pin }: { pin: Pin }) {
  const { collections } = useMusicLibrary(), pinned = isPinned(collections, pin.type, pin.id);
  return <Round icon={pinned ? "pin" : "pinO"} active={pinned} onOk={() => togglePin(pin)} />;
}
function Failed({ error }: { error: string }) { const t = useT(); return <Message text={`${t("Could not load your music.")}\n${error}`} />; }

function Album({ page }: { page: PageOf<"album"> }) {
  const t = useT(), { collections } = useMusicLibrary(), { album, tracks } = page, liked = isFavoriteAlbum(collections, album.id);
  const count = tracks.length || album.trackCount;
  return <Frame url={album.coverUrl} cover={<Cover url={album.coverUrl} icon="album" size={220} radius={14} />} title={album.name}
    artist={album.artist.trim() ? { name: album.artist, onOk: album.artistId ? () => openArtistOf(album) : undefined } : undefined}
    meta={joined([album.year?.toString(), count ? songs(t, count) : null])} canPlay={tracks.length > 0} onPlay={() => play(tracks)} onShuffle={() => shuffle(tracks)}
    actions={<><Round icon={liked ? "heart" : "heartBorder"} active={liked} onOk={() => toggleFavoriteAlbum(album)} /><PinButton pin={pinOf.album(album)} /><Round icon="playlistAdd" off={!tracks.length} onOk={() => askPlaylist(tracks)} /></>}>
    {(toPlay) => page.loading ? <Loading /> : page.error !== null ? <Failed error={page.error} />
      : tracks.length > 0 && <Songs part="songs" memory={pageKey(page)} tracks={tracks} number={(track, index) => track.trackNumber ?? index + 1} artist={(track) => track.artist !== album.artist} onLeft={toPlay} onPlay={(index) => play(tracks, index)} onMenu={(index) => askTrack(t, tracks[index])} />}
  </Frame>;
}
function Artist({ page }: { page: PageOf<"artist"> }) {
  const t = useT(), { artist, albums } = page;
  return <Frame near url={artist.coverUrl} cover={<Cover url={artist.coverUrl} icon="person" size={200} round />} title={artist.name} meta={albums.length ? `${albums.length} ${t("Albums").toLowerCase()}` : undefined}
    canPlay={albums.length > 0} onPlay={() => void playAlbums(albums)} onShuffle={() => void playAlbums(albums, true)} actions={<PinButton pin={pinOf.artist(artist)} />}>
    {(toPlay) => page.loading ? <Loading /> : page.error !== null ? <Failed error={page.error} />
      : albums.length ? <AlbumGrid part="albums" memory={pageKey(page)} albums={albums} columns={2} width={246} onLeft={toPlay} onOk={(index) => openAlbum(albums[index])} onMenu={(index) => askAlbum(t, albums[index])} />
        : <Message text={t("Nothing here yet. Search for a song, artist or playlist to get going.")} />}
  </Frame>;
}
function Playlist({ page }: { page: PageOf<"playlist"> }) {
  const t = useT(), { collections } = useMusicLibrary(), liked = page.id === LIKED, list = collections.playlists.find((entry) => entry.id === page.id);
  if (!liked && !list) return <><div className="m-shelf-top"><Round icon="arrowBack" onOk={closePage} data-part="back" elementRef={(element) => { if (element) window.setTimeout(() => focusPart("back"), 0); }} /></div><Message text={t("This playlist no longer exists.")} /></>;
  const name = list?.name ?? t("Liked songs"), tracks = list?.tracks ?? collections.favoriteTracks, url = liked ? null : tracks.find((track) => track.coverUrl)?.coverUrl ?? null;
  const remove = () => ask({ title: t("Delete playlist"), text: t('Delete "%1$s"? The songs themselves stay where they are.', name), items: [{ label: t("Delete"), icon: "del", run: () => dropPlaylist(page.id) }, { label: t("Cancel"), icon: "close", run: () => undefined }] });
  return <Frame url={url} cover={liked ? <div className="m-cover m-gradient is-liked"><Icon name="heart" size={84} /></div> : <Cover url={url} icon="queue" size={220} radius={14} />} title={name} meta={songs(t, tracks.length)}
    canPlay={tracks.length > 0} onPlay={() => play(tracks)} onShuffle={() => shuffle(tracks)}
    actions={<><PinButton pin={pinOf.playlist(list ?? { id: LIKED, name, tracks: [] })} />{list && <Round icon="del" onOk={remove} />}</>}>
    {(toPlay) => tracks.length ? <Songs cover part="songs" memory={pageKey(page)} tracks={tracks} onLeft={toPlay} onPlay={(index) => play(tracks, index)}
      onMenu={(index) => askTrack(t, tracks[index], list ? [{ label: t("Remove from this playlist"), icon: "close", run: () => removeFromPlaylist(list.id, index) }] : [])} />
      : <Message text={t(liked ? "No liked songs yet. Tap the heart in the player or use the ⋮ menu next to a song." : "This playlist is empty. Add songs with the ⋮ menu next to any song.")} />}
  </Frame>;
}

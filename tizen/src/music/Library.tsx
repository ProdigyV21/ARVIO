// The tabs of the Music page: For you, My music, Albums, Artists and Search (Android's TvLibrary).
import { useEffect, useRef, useState, type ReactNode } from "react";
import { activeServer, useMusicLibrary } from "@/lib/music/library";
import { recentSearches } from "@/lib/music/taste";
import { searchOrder } from "@/lib/music/text";
import type { MusicAlbum, MusicTrack } from "@/lib/music/types";
import { focusElement, Overlay } from "~/ui/focus";
import { Choices, Pill } from "~/ui/Choices";
import type { IconName } from "~/ui/icons";
import { useStable, useT } from "~/ui/kit";
import { nav } from "~/ui/nav";
import { Field } from "./Field";
import { ForYou } from "./Home";
import { genresOf, LIKED, pinOf } from "./rows";
import { AlbumGrid, focusPart, Grid } from "./List";
import { ask, askAlbum, askArtist, askList, askTrack } from "./menus";
import { Chip, CoverCard, GenreTile, Loading, Message, NowPlaying, Real, Round, shelfTitle, songLine, songs, useSongs } from "./parts";
import { opened } from "./places";
import { connectView, disconnect, newPlaylist, openAlbum, openArtist, openPlaylist, openShelf, play, removeAddon, selectTab, setPlayerOpen, setQuery, useMusicPage, type Tab } from "./store";

const TABS: Array<[Tab, string]> = [["home", "For you"], ["mine", "My music"], ["albums", "Albums"], ["artists", "Artists"], ["search", "Search"]];
export const serverText = (url: string) => url.slice(url.indexOf("://") < 0 ? 0 : url.indexOf("://") + 3);

export function Library({ active }: { active: boolean }) {
  const t = useT(), { tab, albums, artists, library: owner } = useMusicPage(), library = useMusicLibrary();
  // Back from a page: the card it was opened from.
  useEffect(() => {
    const from = opened.from;
    opened.from = null;
    if (!(from && focusPart(from))) focusPart("tab");
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  const sources = () => {
    const server = activeServer(library);
    ask({ title: t("Add source"), text: server ? t("Connected to %1$s as %2$s", serverText(server.baseUrl), server.username) : undefined, items: [
      ...library.addons.map((addon) => ({ label: t("Remove %1$s", addon.name), icon: "del" as IconName, run: () => removeAddon(addon.baseUrl) })),
      ...(library.server ? [{ label: t("Disconnect server"), icon: "close" as IconName, run: disconnect }] : []),
      { label: t("Add source"), icon: "libraryMusic", run: () => connectView(true) }
    ] });
  };
  const nothing = <Message text={t("Nothing here yet. Search for a song, artist or playlist to get going.")} action={t("Search")} icon="search" onAction={() => { selectTab("search"); focusPart("tab"); }} />;
  // One group, so that Up from the page finds the row of tabs and never the hidden menu bar above it.
  return <div data-group="" style={{ display: "contents" }}>
    {tab === "home" && <ForYou active={active} />}
    <div className="m-tabs" onFocus={() => nav.showBar()}>
      <div data-group="" data-keep="" className="m-tablist">{TABS.map(([name, label]) => <Chip key={name} label={t(label)} icon={name === "search" ? "search" : undefined} chosen={tab === name} start={tab === name} data-part={tab === name ? "tab" : undefined}
        onFocus={() => { if (tab !== name) selectTab(name); }} onOk={() => selectTab(name)} />)}</div>
      <Round icon="settingsF" onOk={sources} /><span className="grow" /><NowPlaying onOpen={() => setPlayerOpen(true)} />
    </div>
    {tab !== "home" && <div className="m-content" data-group="" data-lock="x" onFocus={() => nav.hideBar()}>
      {tab === "mine" ? <Mine /> : tab === "search" ? <Find />
        : tab === "albums" ? albums === null ? <Loading /> : !albums.length ? nothing : <AlbumGrid part="albums" memory={`albums${owner}`} albums={albums} columns={4} width={201} onOk={(index) => { opened.from = "albums"; openAlbum(albums[index]); }} onMenu={(index) => askAlbum(t, albums[index])} />
          : artists === null ? <Loading /> : !artists.length ? nothing : <Grid part="artists" memory={`artists${owner}`} count={artists.length} columns={5} width={156.8} two={artists.some((artist) => artist.albumCount)} onOk={(index) => { opened.from = "artists"; openArtist(artists[index]); }} onMenu={(index) => askArtist(t, artists[index])}>
            {(index, focused) => <CoverCard title={artists[index].name} subtitle={artists[index].albumCount ? `${artists[index].albumCount} ${t("Albums").toLowerCase()}` : null} url={artists[index].coverUrl} icon="person" width={156.8} round focused={Boolean(focused)} />}
          </Grid>}
    </div>}
  </div>;
}

// ── My music ──

/** A card that is an element of its own, with the name it is found back by. */
function Card({ part, onOk, onLong, ...card }: Omit<Parameters<typeof CoverCard>[0], "focused"> & { part: string; onOk: () => void; onLong?: () => void }) {
  return <Real className="m-real" data-part={part} onOk={() => { opened.from = part; onOk(); }} onLong={onLong} style={{ width: card.width * 2 }}>{(focused) => <CoverCard {...card} focused={focused} />}</Real>;
}
function Mine() {
  const t = useT(), { collections } = useMusicLibrary(), { favoriteTracks, favoriteAlbums, playlists } = collections;
  const [dialog, setDialog] = useState<"name" | "import" | null>(null);
  const liked = t("Liked songs"), wide = { width: 201 };
  return <div className="m-mine" data-scroll="y" data-pivot="">
    <div className="m-grid">
      <Card part="liked" {...wide} title={liked} subtitle={songs(t, favoriteTracks.length)} url={null} icon="heart" gradient="accent" onOk={() => openPlaylist(LIKED)} onLong={() => askList(t, pinOf.playlist({ id: LIKED, name: liked, tracks: [] }), favoriteTracks)} />
      {playlists.map((list) => <Card key={list.id} part={`list:${list.id}`} {...wide} title={list.name} subtitle={songs(t, list.tracks.length)} url={list.tracks.find((track) => track.coverUrl)?.coverUrl ?? null} icon="queue" onOk={() => openPlaylist(list.id)} onLong={() => askList(t, pinOf.playlist(list), list.tracks)} />)}
      <Card part="new" {...wide} title={t("New playlist")} url={null} icon="add" gradient="grey" onOk={() => setDialog("name")} />
      <Card part="import" {...wide} title={t("Import from Spotify")} url={null} icon="upload" gradient="grey" onOk={() => setDialog("import")} />
    </div>
    {favoriteAlbums.length > 0 && <><h2>{t("Favourite albums & playlists")}</h2><div className="m-grid">{favoriteAlbums.map((album) => <Card key={album.id} part={`album:${album.id}`} {...wide} title={album.name} subtitle={album.artist} url={album.coverUrl} icon="album" onOk={() => openAlbum(album)} onLong={() => askAlbum(t, album)} />)}</div></>}
    {!favoriteTracks.length && !favoriteAlbums.length && !playlists.length && <p>{t("Tap the heart on a song or album to keep it here, or make your own playlist.")}</p>}
    {dialog === "name" && <NameDialog onClose={() => setDialog(null)} />}
    {dialog === "import" && <Choices title={t("Import from Spotify")} text={t("Open ARVIO on your phone, go to Music, My music, and choose Import from Spotify. With the same account and profile, the playlists show up on this TV by themselves.")} items={[{ label: t("Close"), icon: "close", run: () => undefined }]} onClose={() => setDialog(null)} />}
  </div>;
}
function NameDialog({ onClose }: { onClose: () => void }) {
  const t = useT(), [name, setName] = useState("");
  const done = (value: string) => { if (value.trim()) { onClose(); newPlaylist(value.trim()); } };
  return <Overlay className="dim" onClose={onClose}><div className="m-name">
    <h2>{t("New playlist")}</h2>
    <Field value={name} onChange={setName} placeholder={t("Playlist name")} onDone={done} typing auto />
    <div data-group=""><Pill label={t("Create")} icon="add" filled off={!name.trim()} onOk={() => done(name)} /><Pill label={t("Cancel")} icon="close" onOk={onClose} /></div>
  </div></Overlay>;
}

// ── Search ──

function Find() {
  const t = useT(), { query, results, resultsQuery, searching, shelves } = useMusicPage(), { taste } = useMusicLibrary();
  const box = useRef<HTMLDivElement>(null), field = useRef<HTMLDivElement>(null), waiting = useRef(false);
  const first = useStable(() => { focusElement(box.current?.querySelector(".m-results [data-f]")); });
  // Done on the keyboard goes to the first result once it is there.
  const ready = results !== null && resultsQuery === query;
  useEffect(() => { if (!ready || !waiting.current) return; waiting.current = false; if (field.current?.contains(document.activeElement)) first(); }, [ready, first]);
  const done = () => { if (!query.trim()) return; if (ready) first(); else waiting.current = true; };
  const found = results && results.artists.length + results.albums.length + results.tracks.length + results.playlists.length > 0;
  const recent = recentSearches(taste, 8), genres = genresOf(shelves);
  return <div className="m-find" ref={box}>
    <div className="m-find-field" ref={field}><Field value={query} onChange={(value) => { waiting.current = false; setQuery(value); }} placeholder={t("Search artists, albums, songs")} icon="search" onDone={done} onKey={(press) => { if (press.key !== "down") return false; if (!press.repeat) first(); return true; }} /></div>
    {!query.trim() ? (recent.length > 0 || genres.length > 0) && <div className="m-results is-start" data-scroll="y" data-pivot="">
      {recent.length > 0 && <><h2>{t("Recent searches")}</h2><div className="m-recent" data-group="" data-lock="x" data-scroll="x" data-pivot="">{recent.map((text) => <Chip key={text} label={text} icon="search" chosen={false} onOk={() => setQuery(text)} />)}</div></>}
      {genres.length > 0 && <><h2>{t("Genres & moods")}</h2><div className="m-genres">{genres.map((shelf, index) => <Real key={shelf.key} className="m-real" data-part={`genre:${shelf.key}`} onOk={() => { opened.from = `genre:${shelf.key}`; openShelf(shelf.key, shelfTitle(t, shelf), shelf.albums); }}>{(focused) => <GenreTile title={shelfTitle(t, shelf)} url={shelf.albums[0]?.coverUrl} index={index} width={204} focused={focused} />}</Real>)}</div></>}
    </div>
      : !results ? <Loading /> : !found && !searching ? <Message text={t('Nothing found for "%1$s"', query.trim())} />
        : <div className="m-results" data-scroll="y" data-pivot="">{searchOrder(query, results).map((section) =>
          section === "tracks" ? results.tracks.length > 0 && <div key={section}><h2>{t("Songs")}</h2>{results.tracks.map((track, index) => <Song key={track.id} track={track} onOk={() => play(results.tracks, index)} />)}</div>
            : section === "artists" ? results.artists.length > 0 && <div key={section}><h2>{t("Artists")}</h2><Rail>{results.artists.map((artist) => <Card key={artist.id} part={`artist:${artist.id}`} width={150} title={artist.name} url={artist.coverUrl} icon="person" round onOk={() => openArtist(artist)} />)}</Rail></div>
              : <Albums key={section} title={t(section === "albums" ? "Albums" : "Playlists")} albums={results[section]} />)}
        </div>}
  </div>;
}
const Rail = ({ children }: { children: ReactNode }) => <div className="m-rail" data-group="" data-lock="x" data-scroll="x" data-pivot="">{children}</div>;
function Albums({ title, albums }: { title: string; albums: MusicAlbum[] }) {
  const t = useT();
  return albums.length ? <div><h2>{title}</h2><Rail>{albums.map((album) => <Card key={album.id} part={`found:${album.id}`} width={150} title={album.name} subtitle={album.artist} url={album.coverUrl} icon="album" onOk={() => openAlbum(album)} onLong={() => askAlbum(t, album)} />)}</Rail></div> : null;
}
function Song({ track, onOk }: { track: MusicTrack; onOk: () => void }) {
  const t = useT(), look = useSongs();
  return <div className="m-line" data-group="" data-lock="x"><Real className="m-real grow" onOk={onOk} onLong={() => askTrack(t, track)}>{(focused) => songLine(t, { track, ...look(track), focused: focused ? "row" : null, cover: true })}</Real><Round icon="more" size={44} onOk={() => askTrack(t, track)} /></div>;
}

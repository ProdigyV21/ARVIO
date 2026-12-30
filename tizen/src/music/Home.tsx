// "For you": a large headline over rows of covers (Android's TvMusicHome.kt).
import { useEffect, useMemo, useRef, useState } from "react";
import { hasMusicSources, useMusicLibrary } from "@/lib/music/library";
import { isChartShelf } from "@/lib/music/text";
import type { MusicAlbum } from "@/lib/music/types";
import { useAppPick } from "@/lib/store";
import { usePrefs } from "~/data/prefs";
import { Pill } from "~/ui/Choices";
import { F } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, Img, Spinner, useDebounced, useT } from "~/ui/kit";
import { nav } from "~/ui/nav";
import { Lanes, resolve, type Lane, type LanesHandle, type Spot } from "~/ui/Lanes";
import { coverOf, useTint } from "./cover";
import { featuredOf, LIKED, pinOf, rowsOf, TOP_SONGS, visiblePins, isPinned } from "./rows";
import { isMissing, useMissing } from "./match";
import { askAlbum, askPin, askTrack } from "./menus";
import { albumCard, colourOf, Cover, CoverCard, GenreTile, Loading, Message, shelfTitle } from "./parts";
import { opened } from "./places";
import { connectView, loadHome, openAlbum, openPin, openPlaylist, openShelf, play, startWithFreeMusic, surpriseMe, useMusicPage } from "./store";

export interface HeroItem { label: string; title: string; subtitle: string; url: string | null }
const HERO = 300, WELCOME = 424, HEAD = 96, COVERS = (150 + 10 + 17.6 + 15.2 + 4) * 2;
interface Row { lane: Lane; ok: (index: number) => void; menu?: (index: number) => void; hero?: (index: number) => HeroItem }
const spots = new Map<string, Spot | null>(), heroes = new Map<string, HeroItem>();

export function ForYou({ active }: { active: boolean }) {
  const t = useT(), missing = useMissing();
  const state = useMusicPage(), library = useMusicLibrary(), { collections, taste } = library, { shelves, topSongs, chartsPlayable } = state;
  const memory = state.library ?? "", own = hasMusicSources(library);
  const [spot, setSpot] = useState<Spot | null>(spots.get(memory) ?? null), [focused, setFocused] = useState(false);
  const [picked, setPicked] = useState<HeroItem | null>(heroes.get(memory) ?? null);
  const handle = useRef<LanesHandle>(null);
  useEffect(() => { setSpot(spots.get(memory) ?? null); setPicked(heroes.get(memory) ?? null); }, [memory]);
  const { setToast } = useAppPick("setToast");
  const nothing = !collections.favoriteTracks.length && !collections.favoriteAlbums.length && !collections.playlists.length;

  const rows = useMemo<Row[]>(() => rowsOf(shelves, collections, taste, topSongs, chartsPlayable).map((row, place): Row => {
    const lane = (id: string, title: string, keys: string[], height: number, card: Lane["card"], more: Partial<Lane> = {}): Lane => ({ id, title: <h2>{title}</h2>, keys, head: HEAD, height, gap: 36, card, ...more });
    const heroOf = (label: string, album: MusicAlbum | undefined): HeroItem => ({ label, title: album?.name ?? "", subtitle: album?.artist ?? "", url: album?.coverUrl ?? null });
    const albums = (id: string, title: string, list: MusicAlbum[], round = false): Row => ({
      lane: lane(id, title, list.map((album) => album.id), COVERS, (index, on) => albumCard(list[index], 150, on, round), { width: 300 }),
      ok: (index) => openAlbum(list[index]), menu: (index) => askAlbum(t, list[index]), hero: (index) => heroOf(title, list[index])
    });
    switch (row.kind) {
      case "dial": {
        const liked = t("Liked songs"), pins = visiblePins(collections), first = collections.favoriteTracks.length > 0 && !isPinned(collections, "PLAYLIST", LIKED);
        const tiles = [...(first ? [{ ...pinOf.playlist({ id: LIKED, name: liked, tracks: [] }), loose: true }] : []), ...pins.map((pin) => ({ ...pin, loose: false }))];
        const isLiked = (index: number) => tiles[index].type === "PLAYLIST" && tiles[index].id === LIKED;
        return {
          lane: lane("dial", t("Speed dial"), ["surprise", ...tiles.map((tile) => `${tile.type}/${tile.id}`)], 152, (index, on) => {
            if (!index) return <div className={`m-dial is-surprise ${on ? "is-focused" : ""}`}><span><Icon name="autoAwesome" size={30} /></span><b>{t("Surprise me")}</b></div>;
            const tile = tiles[index - 1], round = tile.type === "ARTIST", icon: IconName = round ? "person" : tile.type === "PLAYLIST" ? "queue" : "album";
            return <div className={`m-dial ${on ? "is-focused" : ""}`}>{isLiked(index - 1) ? <span className="is-liked"><Icon name="heart" size={28} /></span> : <span><Cover url={tile.coverUrl} icon={icon} size={round ? 60 : 76} radius={0} round={round} /></span>}<b>{isLiked(index - 1) ? liked : tile.name}</b></div>;
          }, { width: 480, gap: 28 }),
          ok: (index) => { if (!index) void surpriseMe().then((found) => { if (!found) setToast(t("Could not load")); }); else if (isLiked(index - 1)) openPlaylist(LIKED); else openPin(tiles[index - 1]); },
          menu: (index) => { if (index && !tiles[index - 1].loose) askPin(t, tiles[index - 1], isLiked(index - 1) ? liked : tiles[index - 1].name); }
        };
      }
      case "recent": {
        const title = t("Jump back in"), { tracks } = row;
        return {
          lane: lane("recent", title, tracks.map((track) => track.id), COVERS - 20, (index, on) => <CoverCard title={tracks[index].title} subtitle={tracks[index].artist} url={tracks[index].coverUrl} icon="musicNote" width={140} focused={on} />, { width: 280 }),
          ok: (index) => play(tracks, index), menu: (index) => askTrack(t, tracks[index]), hero: (index) => ({ label: title, title: tracks[index].title, subtitle: tracks[index].artist, url: tracks[index].coverUrl })
        };
      }
      case "top": {
        const { tracks, title } = row;
        return {
          lane: lane("top", title, tracks.map((track) => track.id), COVERS - 28, (index, on) => {
            const track = tracks[index], away = isMissing(missing, track);
            return <div className={`m-top ${away ? "is-away" : ""}`} style={{ width: index + 1 < TOP_SONGS ? 380 : 444 }}><i>{index + 1}</i><CoverCard title={track.title} subtitle={away ? t("Not in your sources") : track.artist} url={track.coverUrl} icon="musicNote" width={136} focused={on} /></div>;
          }, { inset: 108 }),
          ok: (index) => play(tracks, index), menu: (index) => askTrack(t, tracks[index]), hero: (index) => ({ label: title, title: tracks[index].title, subtitle: tracks[index].artist, url: tracks[index].coverUrl })
        };
      }
      case "favourites": return albums("favourites", t("Your favourites"), row.albums);
      case "covers": return albums(row.shelf.key, shelfTitle(t, row.shelf), row.shelf.albums, row.round);
      default: {
        const label = t("Genres & moods"), list = row.shelves;
        return {
          lane: lane(`tiles${place}`, label, list.map((shelf) => shelf.key), 232, (index, on) => <GenreTile title={shelfTitle(t, list[index])} url={list[index].albums[0]?.coverUrl} index={index} width={214} focused={on} />, { width: 428 }),
          ok: (index) => openShelf(list[index].key, shelfTitle(t, list[index]), list[index].albums), hero: (index) => ({ label, title: shelfTitle(t, list[index]), subtitle: "", url: list[index].albums[0]?.coverUrl ?? null })
        };
      }
    }
  }).filter((row) => row.lane.keys.length > 0), [shelves, collections, taste, topSongs, chartsPlayable, missing, t]);

  const lanes = useMemo(() => rows.map((row) => row.lane), [rows]), at = resolve(lanes, spot), row = rows[at.lane] as Row | undefined;
  // The space above the first title scrolls away with the first step down, and stays away after that.
  const lifted = useRef(false);
  if (at.lane > 0) lifted.current = true;
  const choose = (next: Spot | null) => { spots.set(memory, next); setSpot(next); };
  // The headline follows the remote; a tile of the speed dial leaves it as it was.
  const show = (lane: number, card: number) => { const item = rows[lane]?.hero?.(card); if (item) { heroes.set(memory, item); setPicked(item); } };
  const featured = useMemo(() => featuredOf(shelves, chartsPlayable), [shelves, chartsPlayable]);
  const first = useMemo<HeroItem | null>(() => featured && { label: shelfTitle(t, featured.shelf), title: featured.album.name, subtitle: featured.album.artist, url: featured.album.coverUrl }, [featured, t]);
  const hero = picked ?? first;

  const top = own ? HERO : WELCOME;
  return <>
    <Backdrop item={hero} />
    <div className="m-under" onFocus={() => nav.hideBar()}>
      {own ? <div className="m-hero" style={{ height: HERO }}>{hero && <>{hero.label.trim() && <p>{hero.label}</p>}<h1>{hero.title}</h1>{hero.subtitle.trim() && <small>{hero.subtitle}</small>}</>}</div> : <Welcome />}
      {state.loading && !shelves.length ? <Loading style={{ top }} />
        : state.error && !shelves.length && nothing ? <div className="m-below" style={{ top }}><Message text={`${t("Could not load your music.")}\n${state.error}`} action={t("Try again")} onAction={() => void loadHome()} /></div>
          : !shelves.length && nothing ? <div className="m-below" style={{ top }}><Message text={t("Nothing here yet. Search for a song, artist or playlist to get going.")} /></div>
            : <F className="m-area" data-part="home" style={{ top }}
              onFocus={() => { setFocused(true); if (!spot && row) choose({ lane: row.lane.id, key: row.lane.keys[at.card] }); show(at.lane, at.card); }} onBlur={() => setFocused(false)}
              onOk={() => { opened.from = "home"; row?.ok(at.card); }}
              onKey={({ key, repeat }) => {
                if (key === "okLong" || key === "menu") { row?.menu?.(at.card); return true; }
                if (key !== "up" && key !== "down" && key !== "left" && key !== "right") return false;
                return handle.current?.move(key, repeat) || key !== "up" || repeat;
              }}>
              <Lanes lanes={lanes} spot={spot} focused={focused && active} top={0} handle={handle} allLit start={96} lift={lifted.current ? 22 : 0}
                onSpot={(next) => { choose(next); const found = resolve(lanes, next); show(found.lane, found.card); }}
                after={shelves.some((shelf) => isChartShelf(shelf.key)) && <p className="m-credit">{t("Charts and playlists: Deezer. Songs play from your own sources.")}</p>} />
            </F>}
    </div>
  </>;
}

function Welcome() {
  const t = useT(), { busy, problem } = useMusicPage();
  return <div className="m-hero is-welcome" style={{ height: WELCOME }}>
    <h1>{t("Your own music in ARVIO")}</h1>
    <p>{t("Start right away with Audius, where artists share their music for free. Or add your own server or music add-on. ARVIO itself does not provide any music.")}</p>
    <div data-group=""><Pill label={t("Start with free music (Audius)")} icon="play" filled off={busy} onOk={() => void startWithFreeMusic()} /><Pill label={t("Add your own source")} icon="libraryMusic" onOk={() => connectView(true)} />
      {busy ? <Spinner size={24} /> : problem && <em>{t("Could not add the add-on: %1$s", problem)}</em>}</div>
  </div>;
}

/** The cover at the top right, fading into the colour of the page. */
function Backdrop({ item }: { item: HeroItem | null }) {
  const { titleColors, liteMode } = usePrefs();
  const shown = useDebounced(item, item ? 180 : 0) ?? item, tint = useTint(shown?.url, titleColors);
  // The cover before stays below for as long as the new one takes to appear.
  const before = useRef<HeroItem[]>([]);
  if (shown && before.current[0] !== shown) before.current = [shown, ...before.current].slice(0, 2);
  return <div className={`m-backdrop ${liteMode ? "is-still" : ""}`} style={{ backgroundColor: tint?.background ?? "#000" }}>
    {before.current.slice().reverse().map((entry) => <Picture key={`${entry.url}|${entry.title}`} item={entry} away={entry !== shown} />)}
    <div className="m-backdrop-shade" />
  </div>;
}
function Picture({ item, away }: { item: HeroItem; away: boolean }) {
  const [ready, setReady] = useState(false), url = coverOf(item.url, 500);
  return <div className={`m-picture ${away ? "is-away" : ""}`}>
    {!ready && <div className="m-glow" style={{ background: `radial-gradient(circle 396px at 65% 40%, ${colourOf(item.title)}b3, transparent)` }} />}
    {url && <div className="m-photo"><div><Img src={url} className="cover" onReady={() => setReady(true)} /></div></div>}
  </div>;
}

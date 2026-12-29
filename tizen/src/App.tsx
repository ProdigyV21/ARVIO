// The frame of the app: who is watching, which page is open and what lies on top of it.
// Home stays alive under the other pages, so coming back to it is instant.
import { useEffect, useState } from "react";
import { authClient, useAppPick } from "@/lib/store";
import { refreshStreamTicket } from "@/lib/streamTicket";
import type { CatalogConfig } from "@/lib/types";
import { ReminderHost } from "~/calendar/reminders";
import { Folder } from "~/collections/Folder";
import { ViewAll } from "~/collections/ViewAll";
import { HOME_WATCHLIST_ROW_ID, type HomeRow } from "~/data/homeRows";
import { COMING_UP_ROW_ID } from "~/data/ownRows";
import { jumps } from "~/ui/motion";
import { usePrefsSync } from "~/data/prefsSync";
import { Details } from "~/details/Details";
import { Home } from "~/home/Home";
import { Library } from "~/library/Library";
import { LiveTv } from "~/livetv/LiveTv";
import { SportsAlerts } from "~/livetv/sports/Alerts";
import { useStage } from "~/livetv/stage";
import { MusicHost } from "~/music/Host";
import { Music } from "~/music/Music";
import { News } from "~/news/News";
import { Player } from "~/player/Player";
import { useSession } from "~/player/session";
import { Login } from "~/profiles/Login";
import { Profiles } from "~/profiles/Profiles";
import { Search } from "~/search/Search";
import { GetStarted } from "~/home/GetStarted";
import { Settings } from "~/settings/Settings";
import { useKeys } from "~/ui/focus";
import { nav, usePage } from "~/ui/nav";
import { TopBar, useBackToBar } from "~/ui/TopBar";
import { Toasts } from "~/ui/Toast";

export function App() {
  const { view, settings, auth, selected, activeStream, activeChannel, activeProfile, switchProfile } = useAppPick("view", "settings", "auth", "selected", "activeStream", "activeChannel", "activeProfile", "switchProfile");
  const session = useSession();
  usePrefsSync();
  useEffect(() => { jumps.on = settings.smoothScrolling === false; }, [settings.smoothScrolling]);
  // Live TV shows its channels itself, in the corner or over the whole screen.
  const live = Boolean(activeChannel) || activeStream?.addonName === "Catch-up";
  const playing = session.open || (Boolean(activeStream) && !live);
  const [page, go] = usePage();
  const { full, multi } = useStage();
  const wholeScreen = (full || multi) && page === "tv";
  const [folder, setFolder] = useState<CatalogConfig | null>(null);
  const [viewAll, setViewAll] = useState<HomeRow | null>(null);
  // The watchlist and Coming Up have a page of their own in the Library.
  const openAll = (row: HomeRow) => {
    if (row.id !== COMING_UP_ROW_ID && row.id !== HOME_WATCHLIST_ROW_ID) return setViewAll(row);
    nav.aimLibrary(row.id === COMING_UP_ROW_ID ? "calendar" : "watchlists");
    go("watchlist");
  };
  const profileId = activeProfile?.id;
  useEffect(() => { document.documentElement.classList.toggle("is-oled", settings.oledBlack === true); }, [settings.oledBlack]);
  // Premium's own AI allowance needs a pass from the account server; without Premium this does nothing.
  useEffect(() => { if (auth) void refreshStreamTicket(authClient); }, [auth, playing]);
  useEffect(() => { setFolder(null); setViewAll(null); }, [profileId]);
  const over = page === "home" && Boolean(folder || viewAll);
  useBackToBar(!selected && !playing && !over && !wholeScreen && view === "app");
  useKeys(({ key }) => { if (key !== "back") return false; if (folder) setFolder(null); else setViewAll(null); return true; }, over && !selected && !playing, 1);
  const covered = Boolean(selected) || playing;
  return <>
    {view === "login" ? <Login /> : view === "profiles" || !activeProfile ? <Profiles /> : <div className="shell" key={profileId}>
      <Home hidden={page !== "home" || covered || over} onFolder={setFolder} onViewAll={openAll} />
      {page === "home" && viewAll && <ViewAll row={viewAll} hidden={covered} onClose={() => setViewAll(null)} />}
      {page === "home" && folder && <Folder key={folder.id} folder={folder} hidden={covered} onClose={() => setFolder(null)} />}
      {page === "search" && <Search hidden={covered} />}
      {page === "watchlist" && <Library hidden={covered} />}
      {page === "tv" && <LiveTv hidden={covered} />}
      {page === "news" && <News hidden={covered} />}
      {page === "music" && <Music hidden={covered} />}
      {page === "settings" && <Settings hidden={covered} />}
      {selected && <Details key={`${selected.mediaType}-${selected.id}`} item={selected} hidden={playing} />}
      {!playing && ((!over && !wholeScreen) || selected) && <TopBar onProfiles={switchProfile} />}
      {playing && <Player />}
      {page === "home" && !covered && !over && <GetStarted />}
      <MusicHost video={playing || live || multi} />
      <ReminderHost enabled={!playing} />
      {!activeProfile.isKidsProfile && <SportsAlerts />}
    </div>}
    <Toasts />
  </>;
}

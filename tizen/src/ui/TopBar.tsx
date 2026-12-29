// The menu bar over the picture: icons that unfold their names while the bar has the focus.
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { navigationSectionVisible } from "@/lib/navigationVisibility";
import { kidsLevelOf } from "@/lib/kids";
import { useAppPick } from "@/lib/store";
import { current, useMusic } from "~/music/engine";
import { Bars } from "~/music/parts";
import { setPlayerOpen } from "~/music/store";
import { exitApp } from "~/platform/tv";
import { F, focusElement, focusRoot, move, useKeys } from "./focus";
import { Avatar, Icon, timeText, useAccent, useClockFormat, useNow, useStable, useT } from "./kit";
import type { IconName } from "./icons";
import { nav, useNav, usePage, type Page } from "./nav";

const PAGES: Array<[Page, IconName, string]> = [["search", "search", "Search"], ["home", "home", "Home"], ["watchlist", "bookmarkO", "Library"], ["tv", "liveTvO", "TV"], ["news", "newspaper", "News"], ["music", "libraryMusic", "Music"]];
export const focusBar = () => focusElement(document.querySelector("[data-topbar]"));

export function useMenuPages() {
  const { settings, activeProfile } = useAppPick("settings", "activeProfile");
  const kids = Boolean(activeProfile && kidsLevelOf(activeProfile));
  return PAGES.filter(([page]) => page === "home" || (navigationSectionVisible(page, settings.hiddenNavigationSections, kids) && !(kids && page === "news")));
}

export function TopBar({ onProfiles }: { onProfiles: () => void }) {
  const t = useT();
  const { activeProfile, selected, closeDetails } = useAppPick("activeProfile", "selected", "closeDetails");
  const { bar, barFocused } = useNav();
  const [page, go] = usePage();
  const pages = useMenuPages();
  const accent = useAccent();
  const now = useNow();
  const clock = useClockFormat();
  // While Music holds a song, its place in the menu shows that song.
  const music = useMusic(), song = current(music);
  // -1 is the avatar, pages.length the gear.
  const own = page === "settings" ? pages.length : Math.max(0, pages.findIndex(([name]) => name === page));
  const [at, setAt] = useState(own);
  const names = useRef<Array<HTMLSpanElement | null>>([]);
  const [widths, setWidths] = useState<number[]>([]);
  const labels = pages.map(([name, , label]) => name === "music" && song ? song.title : t(label)).join("|");
  useLayoutEffect(() => { setWidths(names.current.slice(0, pages.length).map((name) => name?.scrollWidth ?? 0)); }, [labels, pages.length]);
  useEffect(() => { if (!barFocused) setAt(own); }, [own, barFocused]);

  const choose = useStable((index: number) => {
    if (index < 0) return onProfiles();
    const next = index >= pages.length ? "settings" : pages[index][0];
    if (selected) { move("down"); closeDetails(); go(next); return; }
    if (next === page) { if (next !== "home") move("down"); return; }
    if (next === "music" && song) setPlayerOpen(true);
    go(next);
  });
  return (
    <div className={`topbar ${bar ? "" : "is-away"} ${barFocused ? "is-open" : ""}`} style={{ ["--accent" as string]: accent }}>
      <div className="topbar-shade" />
      <F className="topbar-row" data-topbar="" onFocus={() => { setAt(own); nav.setBarFocused(true); }} onBlur={() => nav.setBarFocused(false)}
        onKey={(press) => {
          if (press.key === "left" || press.key === "right") { setAt((index) => Math.max(-1, Math.min(pages.length, index + (press.key === "left" ? -1 : 1)))); return true; }
          if (press.key === "up") return true;
          if (press.key === "ok") { choose(at); return true; }
          if (press.key === "back") { if (selected) return false; if (page === "home") exitApp(); else { go("home"); setAt(Math.max(0, pages.findIndex(([name]) => name === "home"))); } return true; }
          return false;
        }}>
        <span className={`topbar-avatar ${barFocused && at === -1 ? "is-on" : ""}`}>{activeProfile && <span data-profile-place=""><Avatar profile={activeProfile} /></span>}</span>
        {pages.map(([name, icon, label], index) => {
          const playing = name === "music" ? song : null;
          const on = barFocused && at === index, chosen = name === page;
          return <span key={name} className={`chip ${on ? "is-on" : ""} ${chosen ? "is-chosen" : ""}`}>
            {playing ? <Bars playing={music.playing} className="is-small" /> : <Icon name={icon} size={18} />}
            <span className="chip-name" style={{ width: barFocused ? (widths[index] ?? 0) + 16 : 0 }}><span ref={(element) => { names.current[index] = element; }} className={playing ? "is-song" : ""}>{playing ? playing.title : t(label)}</span></span>
            {chosen && !on && <i style={{ width: barFocused ? (widths[index] ?? 8) : 8 }} />}
          </span>;
        })}
        <span className="grow" />
        <span className={`topbar-gear ${barFocused && at === pages.length ? "is-on" : ""} ${page === "settings" ? "is-chosen" : ""}`}><Icon name="settings" size={20} /></span>
        <time>{timeText(now, clock)}</time>
      </F>
    </div>
  );
}

/** Back on a page goes to the menu bar; its Down goes back into the page. */
export function useBackToBar(active = true) {
  useKeys((press) => {
    if (press.key !== "back" || focusRoot() !== document.body) return false;
    nav.showBar();
    return focusBar();
  }, active, -1);
}

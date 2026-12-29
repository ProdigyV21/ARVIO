// Settings like Android's SettingsScreen.kt: seven entries at the left, the rows of the chosen one
// at the right. A row changes something, opens a panel with its values, or opens a page of its own.
import { Fragment, useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { kidsLevelOf } from "@/lib/kids";
import { clearSourceSettingsRequest, requestedSetting } from "@/lib/sourceSetup";
import { useAppPick } from "@/lib/store";
import { Assistant } from "~/assistant/Assistant";
import { PinPad } from "~/profiles/PinPad";
import { F, focusElement, focusRoot, glideTo, Keys, useKeys } from "~/ui/focus";
import { Icon, useAccent, useStable, useT } from "~/ui/kit";
import { nav, useNav, usePage } from "~/ui/nav";
import { focusBar } from "~/ui/TopBar";
import { ChoicePanel } from "./ChoicePanel";
import { SettingDialog } from "./Dialogs";
import { Find, type Findable } from "./Find";
import { hasPage, useOwnPage, usePills, type PageProps } from "./pages";
import { MENU, pageOfRow, PAGES, rowGroups, useSettings, WEB_IDS, type Setting } from "./registry";
import { Row } from "./rows";

/** Names other screens and the web app use for the pages here. */
const ALIASES: Record<string, string> = { addons: "stremio", account: "accounts", profiles: "accounts", services: "accounts", subtitles: "language", ai: "ai_subtitles", tv: "iptv", homeserver: "home_server", android: "system", browser: "system", metadata: "system", credits: "privacy" };

export function Settings({ hidden }: { hidden: boolean }) {
  const t = useT();
  const { activeProfile } = useAppPick("activeProfile");
  const [, go] = usePage();
  const guarded = Boolean(activeProfile && kidsLevelOf(activeProfile) && activeProfile.parentPin);
  const [open, setOpen] = useState(!guarded);
  if (!open) return <div className="page settings" hidden={hidden}><PinPad title={t("Ask a grown-up for the parent PIN")} storedPin={activeProfile!.parentPin} profile={activeProfile} onPin={() => setOpen(true)} onClose={() => go("home")} /></div>;
  return <Pages hidden={hidden} />;
}

function Pages({ hidden }: { hidden: boolean }) {
  const t = useT(), accent = useAccent();
  const { settingsAt } = useNav();
  const { rows, placed, kids } = useSettings();
  // Opened for one thing: a page, or a row the assistant pointed at.
  const [aim] = useState(() => {
    const id = WEB_IDS[requestedSetting() ?? ""], page = settingsAt ? ALIASES[settingsAt] ?? settingsAt : null;
    const place = id === undefined ? page : placed.find((setting) => setting.id === id)?.place ?? pageOfRow(id, kids) ?? page;
    return place && PAGES[place] ? { page: place, row: id === undefined ? "first" : String(id) } : null;
  });
  const start = aim?.page ?? null;
  const [menu, setMenu] = useState(() => { const page = start && (PAGES[start]?.parent ?? start); return Math.max(0, MENU.indexOf(page ?? "")); });
  const [trail, setTrail] = useState<string[]>(() => start && PAGES[start]?.parent ? [start] : []);
  const [choosing, setChoosing] = useState<number | null>(null);
  const [dialog, setDialog] = useState<string | null>(null);
  const [finding, setFinding] = useState(false);
  const page = trail[trail.length - 1] ?? MENU[menu];
  const linked = trail.length > 0;
  const own = useOwnPage(page), pills = usePills(page);
  const column = useRef<HTMLDivElement>(null), content = useRef<HTMLDivElement>(null);
  /** Where the focus goes once the next page is drawn: a row's name, or its first row. */
  const want = useRef<string | null>(aim?.row ?? null);
  const timer = useRef(0);
  useEffect(() => { nav.aimSettings(null); clearSourceSettingsRequest(); return () => window.clearTimeout(timer.current); }, []);

  const focusContent = (target = "first") => {
    const area = content.current!;
    const row = target === "first" ? null : area.querySelector<HTMLElement>(`[data-setting="${target}"]`);
    return focusElement(row ?? area.querySelector<HTMLElement>("[data-default]") ?? area.querySelector<HTMLElement>("[data-f]:not([data-off])"), true);
  };
  useLayoutEffect(() => {
    content.current!.scrollTop = 0;
    content.current!.parentElement!.classList.remove("is-scrolled");
    if (want.current) { focusContent(want.current); want.current = null; }
  }, [page]);
  const focusMenu = (index = menu) => focusElement(column.current!.querySelectorAll<HTMLElement>("[data-entry]")[index]);
  /** The panel follows the column a moment later, so walking past an entry costs nothing. */
  const follow = (index: number) => {
    window.clearTimeout(timer.current);
    if (index === menu && !linked) return;
    timer.current = window.setTimeout(() => { setTrail([]); setMenu(index); }, 250);
  };
  const intoContent = (index: number) => {
    window.clearTimeout(timer.current);
    if (index === menu && !linked) { focusContent(); return; }
    want.current = "first";
    setTrail([]);
    setMenu(index);
  };
  const openPage = useStable((next: string) => {
    if (!PAGES[next]) return;
    want.current = "first";
    if (PAGES[next].parent) { setMenu(MENU.indexOf(PAGES[next].parent!)); setTrail((now) => PAGES[next].parent === (now[now.length - 1] ?? MENU[menu]) || now.length ? [...now.filter((name) => name !== next), next] : [next]); }
    else { setTrail([]); setMenu(MENU.indexOf(next)); }
  });
  const leave = () => {
    if (!linked) { focusMenu(); return; }
    // Back on the row that opened this page.
    const door = Array.from(rows.values()).find((setting) => setting.page === page);
    want.current = door ? String(door.id) : "first";
    setTrail((now) => now.slice(0, -1));
  };
  const work = useStable((setting: Setting) => {
    if (setting.dim) return;
    if (setting.page) openPage(setting.page);
    else if (setting.dialog) setDialog(setting.dialog);
    else if (setting.on !== undefined) setting.set?.(setting.on ? "Off" : "On");
    else if (setting.options?.length) setChoosing(setting.id);
  });

  const shell = !hidden;
  // Down from the menu bar lands on the entry that is open, the first time on "Find a setting".
  useKeys(({ key }) => {
    if (key !== "down" || !(document.activeElement as HTMLElement | null)?.hasAttribute("data-topbar")) return false;
    return menu === 0 ? focusElement(column.current!.querySelector<HTMLElement>("[data-find]")) : focusMenu();
  }, shell, 1);
  useLayoutEffect(() => { if (!want.current && focusRoot() === document.body && document.activeElement === document.body) focusBar(); }, []);

  const findable = useMemo<Findable[]>(() => {
    if (!finding) return [];
    const list: Findable[] = [], doors = new Set<string>();
    const where = (name: string) => PAGES[name].parent ? `${t(PAGES[PAGES[name].parent!].title)} › ${t(PAGES[name].title)}` : t(PAGES[name].title);
    const add = (setting: Setting, name: string, run: () => void, title = setting.title) => list.push({ key: `${name}:${setting.id}`, title, where: where(name), value: setting.value ?? "", on: setting.on, about: setting.about, also: setting.also ?? "", run });
    const away = (run: () => void) => () => { setFinding(false); run(); };
    for (const name of Object.keys(PAGES)) for (const group of rowGroups(name, kids)) for (const id of group.rows) {
      const setting = rows.get(id);
      if (!setting || (setting.page && !hasPage(setting.page))) continue;
      if (setting.page) { if (!setting.page.endsWith("_more") && !doors.has(setting.page)) add(setting, setting.page, away(() => openPage(setting.page!)), id === 201 ? t("IPTV playlist") : undefined); doors.add(setting.page); }
      else add(setting, name, setting.on !== undefined ? () => setting.set?.(setting.on ? "Off" : "On") : setting.options ? () => setChoosing(id) : setting.dialog ? () => setDialog(setting.dialog!) : away(() => openPage(name)));
    }
    for (const setting of placed) add(setting, setting.place, setting.on !== undefined ? () => setting.set?.(setting.on ? "Off" : "On") : away(() => openPage(setting.place)));
    for (const [title, about, also] of [["ARVIO Cloud", "Optional account for syncing profiles, add-ons, catalogs and IPTV settings", "cloud sync account login email"], ["Tracking Integrations", "Sync watch history, progress, and watchlist", "trakt simkl mdblist wetrakr discord"]])
      list.push({ key: title, title: t(title), where: t("Accounts"), value: "", about: t(about), also, run: away(() => openPage("accounts")) });
    return list;
  }, [finding, rows, placed, kids, t, openPage]);

  const props: PageProps = { rows, placed, work, openPage };
  const info = PAGES[page], chosen = choosing !== null ? rows.get(choosing) ?? placed.find((setting) => setting.id === choosing) : null;
  const plain = MENU.includes(page) ? page !== "accounts" : rowGroups(page, kids).length > 0 || page === "device";
  return <div className="page settings" hidden={hidden} style={{ ["--accent" as string]: accent }}>
    <Keys className="set-column" onKey={({ key }) => {
      if (key === "left") return true;
      if (key === "back") return focusBar();
      if (key === "up" && document.activeElement?.hasAttribute("data-find")) return focusBar();
      return false;
    }}>
      <div ref={column} data-group="" data-lock="all">
        <h2>{t("Settings")}</h2>
        <F className="set-find" data-find="" onOk={() => setFinding(true)} onKey={({ key }) => key === "right" && (setFinding(true), true)}><Icon name="searchF" size={16} /><span>{t("Find a setting")}</span></F>
        {MENU.map((name, index) => <F key={name} className={`set-entry ${index === menu ? "is-chosen" : ""}`} data-entry="" start={index === menu} onFocus={() => follow(index)} onOk={() => intoContent(index)} onKey={({ key }) => key === "right" && (intoContent(index), true)}>
          <Icon name={PAGES[name].icon!} size={16} /><span>{t(PAGES[name].title)}</span>
        </F>)}
      </div>
      <small>ARVIO V{process.env.ARVIO_TV_VERSION}</small>
    </Keys>
    <Keys className="set-panel" onKey={({ key, repeat }) => {
      if (key === "back") { leave(); return true; }
      if (key === "left") { if (!repeat && !sideways(-1)) leave(); return true; }
      if (key === "right") { sideways(1); return true; }
      if (key === "up" && atTop(content.current!)) { if (!linked) focusMenu(); else glideTo(content.current!, { y: 0 }); return true; }
      return false;
    }}>
      <div ref={content} key={page} className="set-content" data-scroll="y" data-edge="64" data-group="" data-lock="all"
        onScroll={(event) => event.currentTarget.parentElement!.classList.toggle("is-scrolled", event.currentTarget.scrollTop > 4)}
        onFocus={() => { if (atTop(content.current!)) glideTo(content.current!, { y: 0 }); }}>
        <header className="set-head">
          {info.parent && <small>{t(PAGES[info.parent].title)}</small>}
          <div><h1 className={page === "stream_integrations" ? "is-large" : ""}>{t(info.title)}</h1>{!plain && pills.map((pill) => <span key={pill} className="set-pill"><i />{pill}</span>)}</div>
          {!plain && <p>{t(info.about)}</p>}
        </header>
        {own ? <Fragment>{own(props)}</Fragment> : rowGroups(page, kids).map((group, index) => <Group key={index} title={group.title && t(group.title)}>
          {group.rows.map((id) => { const setting = rows.get(id); return setting && (!setting.page || hasPage(setting.page)) && <Row key={id} setting={setting} onOk={() => work(setting)} />; })}
        </Group>)}
      </div>
    </Keys>
    {finding && <Find all={findable} onClose={() => setFinding(false)} />}
    {chosen?.options && <ChoicePanel setting={chosen} all={new Map([...Array.from(rows), ...placed.map((setting) => [setting.id, setting] as [number, Setting])])} onClose={() => setChoosing(null)} />}
    {dialog === "assistant" ? <Assistant question={null} hidden={hidden} onClose={() => setDialog(null)} /> : dialog && <SettingDialog name={dialog} onClose={() => setDialog(null)} />}
  </div>;
}

const Group = ({ title, children }: { title?: string; children: ReactNode }) => <section className={title ? "has-title" : ""}>{title && <h3>{title}</h3>}<div className="set-card">{children}</div></section>;

/** Whether the focus is on the first line of the page. */
function atTop(area: HTMLElement): boolean {
  const first = area.querySelector<HTMLElement>("[data-f]:not([data-off])"), now = document.activeElement;
  if (!first || !now || !area.contains(now)) return false;
  return first === now || Math.abs(first.getBoundingClientRect().top - now.getBoundingClientRect().top) < 4;
}
/** Left and right walk the buttons of one line; there is nothing else beside a row. */
function sideways(by: 1 | -1): boolean {
  const line = document.activeElement?.closest("[data-line]");
  if (!line) return false;
  const parts = Array.from(line.querySelectorAll<HTMLElement>("[data-f]:not([data-off])"));
  return focusElement(parts[parts.indexOf(document.activeElement as HTMLElement) + by]);
}

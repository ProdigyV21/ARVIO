// The category menu over the TV page (Android's CategorySidebar.kt): sources, search, favorites,
// folders, every group. One cursor of its own, so a list of thousands of groups stays light.
import { useEffect, useMemo, useRef, useState } from "react";
import { useAppPick } from "@/lib/store";
import { uiLocales } from "@/lib/uiLocale";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, useStable, useT, type T } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { nav } from "~/ui/nav";
import { focusBar } from "~/ui/TopBar";
import { contains, type Category, type Tree } from "./category";
import type { Source } from "./useLive";

interface Line { key: string; y: number; height: number; indent: number; size: number; label: string; entry?: Category; section?: string; open?: boolean; group?: boolean; header?: boolean; icon?: IconName; count: number }
const ROW = 72, GAP = 4;
const BUILT_IN = new Set(["fav", "recent", "all", "sports", "adult", "g-sports", "g-movies", "g-news", "g-kids", "g-docs", "g-music"]);
export const categoryLabel = (entry: Category, t: T) => BUILT_IN.has(entry.id) || entry.label === "Ungrouped" ? t(entry.label) : entry.label;
const flag = (code: string) => code.length === 2 ? String.fromCodePoint(...Array.from(code).map((char) => 0x1f1a5 + char.charCodeAt(0))) : "🌐";

export interface CategoryActions {
  onSelect: (entry: Category, keepOpen: boolean) => void;
  onLeave: () => void;
  onSearch: () => void;
  onProvider: (id: string) => void;
  onFolder: (id: string) => void;
  onMove: (entry: Category, to: "top" | "up" | "down") => void;
  onHide: (entry: Category) => void;
  onLock: (entry: Category) => void;
}

export function Categories({ open, lifted, tree, selected, sources, provider, locked, actions }: { open: boolean; lifted: boolean; tree: Tree; selected: string; sources: Source[]; provider: string; locked: Set<string>; actions: CategoryActions }) {
  const t = useT();
  const { settings } = useAppPick("settings");
  const [allOpen, setAllOpen] = useState(false);
  const [sections, setSections] = useState<Set<string>>(() => new Set());
  const [cursor, setCursor] = useState<string>("");
  const [menu, setMenu] = useState<Category | null>(null);
  const [picking, setPicking] = useState(false);
  const own = useRef<HTMLDivElement>(null);
  const [room, setRoom] = useState(800);
  const many = sources.length > 1;

  const lines = useMemo(() => {
    const list: Line[] = [];
    let y = 0;
    const add = (line: Omit<Line, "y" | "height">, height = ROW, gap = GAP) => { if (list.length) y += gap; list.push({ ...line, y, height }); y += height; };
    const row = (entry: Category, key: string, indent: number, size: number, gap: number, rest: Partial<Line> = {}) =>
      add({ key, entry, indent, size, label: categoryLabel(entry, t), icon: entry.icon, count: entry.count, ...rest }, ROW, gap);
    for (const entry of tree.top) {
      const group = entry.id === "all" && Boolean(entry.children?.length);
      row(entry, entry.id, 0, 22, GAP, { group, open: group && allOpen });
      if (!group || !allOpen) continue;
      for (const child of entry.children!) {
        const inside = contains(child, selected);
        row(child, `all:${child.id}`, 56, 22, 0, { group: Boolean(child.children?.length), open: inside });
        if (inside) for (const part of child.children ?? []) row(part, `all:${part.id}`, 96, 21, 0);
      }
    }
    if (many) for (const source of sources) {
      const groups = tree.groups.filter((entry) => entry.source === source.id);
      if (!groups.length) continue;
      const isOpen = sections.has(source.id);
      add({ key: `source:${source.id}`, section: source.id, indent: 0, size: 22, label: source.name, icon: "libraryBooks", count: groups.reduce((sum, entry) => sum + entry.count, 0), group: true, open: isOpen });
      if (isOpen) for (const entry of groups) row(entry, entry.id, 56, 22, GAP);
    } else if (tree.groups.length) {
      add({ key: "header", header: true, indent: 0, size: 20, label: t("CATEGORIES"), count: 0 }, 46);
      for (const entry of tree.groups) row(entry, entry.id, 0, 22, GAP);
    }
    return list;
  }, [tree, allOpen, sections, sources, many, selected, t]);

  // Opens on what is shown, with the group it is in unfolded.
  const lineOf = (id: string) => lines.find((line) => line.entry?.id === id) ?? lines.find((line) => line.section && tree.groups.some((entry) => entry.source === line.section && entry.id === id));
  useEffect(() => {
    const all = tree.top.find((entry) => entry.id === "all");
    if (all?.children?.some((child) => contains(child, selected))) setAllOpen(true);
    const source = many ? tree.groups.find((entry) => entry.id === selected)?.source : undefined;
    if (source) setSections((current) => current.has(source) ? current : new Set([...Array.from(current), source]));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selected, open]);
  const started = useRef(false);
  useEffect(() => {
    if (!open) { started.current = false; setMenu(null); return; }
    if (!started.current) { started.current = true; setCursor(""); }
    focusElement(own.current);
  }, [open]);
  useEffect(() => { if (own.current) setRoom(own.current.querySelector(".cat-list")!.clientHeight); }, [open, lifted, many]);
  const fallback = lineOf(selected) ?? lines[0];
  const at = cursor === "search" || cursor === "provider" ? cursor : (lines.some((line) => line.key === cursor) ? cursor : fallback?.key ?? "search");
  const active = lines.find((line) => line.key === at);

  const total = lines.length ? lines[lines.length - 1].y + lines[lines.length - 1].height : 0;
  const held = useRef(0);
  // Android keeps the row with the cursor at three tenths of the list.
  if (active) held.current = Math.max(0, Math.min(Math.max(0, total - room), active.y - room * 0.3));
  const top = Math.min(held.current, Math.max(0, total - room));

  const step = (delta: 1 | -1, repeat: boolean) => {
    const list = lines.filter((line) => !line.header);
    if (at === "provider") { if (delta > 0) setCursor("search"); else if (!repeat) { nav.showBar(); focusBar(); } return; }
    if (at === "search") {
      if (delta > 0) { if (list[0]) setCursor(list[0].key); } else if (many) { setCursor("provider"); nav.showBar(); } else if (!repeat) { nav.showBar(); focusBar(); }
      return;
    }
    const next = list[list.findIndex((line) => line.key === at) + delta];
    if (next) setCursor(next.key);
    else if (delta < 0) { setCursor("search"); if (!many) nav.showBar(); }
  };
  const choose = () => {
    if (at === "provider") return setPicking(true);
    if (at === "search") return actions.onSearch();
    if (!active) return undefined;
    if (active.section) {
      const { section } = active;
      return setSections((current) => { const next = new Set(current); if (!next.delete(section)) next.add(section); return next; });
    }
    if (active.entry!.id === "all" && active.group) setAllOpen((value) => !value);
    return actions.onSelect(active.entry!, active.entry!.id === "all" && Boolean(active.group));
  };
  const hold = () => {
    const entry = active?.entry;
    if (!entry) return;
    if (entry.id.startsWith("folder:")) actions.onFolder(entry.id.slice(7));
    else if (entry.group) setMenu(entry);
  };
  const refocus = useStable(() => { if (open) focusElement(own.current); });

  const number = useMemo(() => new Intl.NumberFormat(uiLocales() as string | string[] | undefined), []);
  const group = menu?.group ?? "";
  const isLocked = (settings.lockedIptvGroupIds ?? []).includes(group);
  return <>
    <div className={`cat-dim ${open ? "is-open" : ""}`} />
    <F className={`cat-drawer ${open ? "is-open" : ""} ${lifted ? "is-lifted" : ""}`} off={!open} elementRef={own} data-cats=""
      onKey={(press) => {
        if (!open) return false;
        switch (press.key) {
          case "up": step(-1, press.repeat); return true;
          case "down": step(1, press.repeat); return true;
          case "left": return true;
          case "right": if (!press.repeat) actions.onLeave(); return true;
          case "ok": choose(); return true;
          case "okLong": case "menu": hold(); return true;
          default: return false;
        }
      }}>
      {many && <div className={`cat-provider ${open && at === "provider" ? "is-on" : ""}`}><span>{provider === "all" ? t("All playlists") : sources.find((source) => source.id === provider)?.name}</span><Icon name="expandMore" size={18} /></div>}
      <div className={`cat-search ${open && at === "search" ? "is-on" : ""}`}><Icon name="search" size={14} /><span>{t("Search channels")}</span></div>
      <div className="cat-list">
        <div className="cat-lines" style={{ transform: `translate3d(0, ${-top}px, 0)` }}>
          {lines.filter((line) => line.y + line.height > top - 500 && line.y < top + room + 500).map((line) => line.header
            ? <div key={line.key} className="cat-header" style={{ top: line.y }}>{line.label}</div>
            : <div key={line.key} className={`cat-row ${line.key === at ? "is-on" : (line.entry ? line.entry.id === selected : tree.groups.some((entry) => entry.source === line.section && entry.id === selected)) ? "is-active" : ""}`} style={{ top: line.y, left: line.indent + 24, fontSize: line.size }}>
              {line.entry?.flag ? <span className="cat-flag">{flag(line.entry.flag)}</span> : line.icon ? <Icon name={line.icon} size={17} /> : <i />}
              <b>{line.label}</b>
              {line.count > 0 && <small>{number.format(line.count)}</small>}
              {line.group && <Icon name={line.open ? "keyDown" : "keyRight"} size={16} className="cat-accessory" />}
              {line.entry?.group && locked.has(line.entry.group) && <Icon name="lock" size={14} className="cat-accessory" />}
            </div>)}
        </div>
      </div>
    </F>
    {menu && <Overlay className="cat-menu" onClose={() => { setMenu(null); refocus(); }} onKey={(press) => { if (press.key === "left" || press.key === "menu") { setMenu(null); refocus(); return true; } return press.key === "okLong" || press.key === "right"; }}>
      <div className="cat-menu-card" data-group="" data-lock="all">
        {([["Move to top", "keyUp", () => actions.onMove(menu, "top")], ["Move up", "keyUp", () => actions.onMove(menu, "up")], ["Move down", "keyDown", () => actions.onMove(menu, "down")], ["Hide group", "visibilityOff", () => actions.onHide(menu)],
          isLocked ? ["Remove PIN lock", "lockOpen", () => actions.onLock(menu)] : ["Lock with profile PIN", "lock", () => actions.onLock(menu)]] as Array<[string, IconName, () => void]>)
          .map(([label, icon, run], index) => <F key={label} auto={index === 0} className="cat-menu-row" onOk={() => { setMenu(null); refocus(); run(); }}><Icon name={icon} size={16} /><span>{t(label)}</span></F>)}
      </div>
    </Overlay>}
    {picking && <Overlay className="scrim" onClose={() => { setPicking(false); refocus(); }}>
      <div className="cat-sources" data-scroll="y" data-edge="20" data-group="" data-lock="all">
        {[{ id: "all", name: t("All playlists") }, ...sources].map((source) => <F key={source.id} auto={source.id === provider} onOk={() => { setPicking(false); refocus(); actions.onProvider(source.id); }}>{source.name}</F>)}
      </div>
    </Overlay>}
  </>;
}

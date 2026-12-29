// The full-screen list of sources, with the add-ons beside it.
import { useEffect, useLayoutEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { useAppPick } from "@/lib/store";
import type { MediaItem, StreamSource } from "@/lib/types";
import { F, Overlay, focusElement } from "~/ui/focus";
import { Icon, Spinner, useStable, useT } from "~/ui/kit";
import { nav } from "~/ui/nav";
import { toast } from "~/ui/Toast";
import { usePrefs } from "~/data/prefs";
import { sourcePlace } from "~/data/sourceOrder";
import { videoResolution } from "./streamNames";
import { factsOf, isNotice, orderSources, recentSource, type SourceFacts } from "./sourceFacts";

export function Sources({ item, episode, current, onClose, onPlay }: { item: MediaItem; episode: { season: number; episode: number } | null; current?: StreamSource | null; onClose: () => void; onPlay: (stream: StreamSource) => void }) {
  const t = useT();
  const { streams, busy, addons, settings, setSection, closeDetails } = useAppPick("streams", "busy", "addons", "settings", "setSection", "closeDetails");
  const searching = busy === "Finding sources" || busy === "Opening details";
  const [tab, setTab] = useState("all");
  const [seconds, setSeconds] = useState(0);
  useEffect(() => { if (!searching) return undefined; const timer = window.setInterval(() => setSeconds((value) => value + 1), 1000); return () => window.clearInterval(timer); }, [searching]);
  const usable = useMemo(() => addons.filter((addon) => addon.enabled !== false && addon.resources.some((resource) => (typeof resource === "string" ? resource : resource.name) === "stream")), [addons]);
  const language = /^[a-z]/i.test(settings.audioLanguage) && !/auto|original/i.test(settings.audioLanguage) ? settings.audioLanguage : settings.language ?? "en";
  const { sourceDetails: details } = usePrefs();
  const all = useMemo(() => orderSources(streams.map((stream) => factsOf(stream, language, item.title)), sourcePlace(settings, addons)), [streams, addons, settings, language, item.title]);
  const recent = useMemo(() => recentSource(item.mediaType, item.id, episode?.season, episode?.episode, streams), [item, episode, streams]);
  const shown = useMemo(() => {
    const own = tab === "all" ? all : all.filter((facts) => facts.tab === tab);
    const first = own.find((facts) => facts.stream === recent);
    return first ? [first, ...own.filter((facts) => facts !== first)] : own;
  }, [all, tab, recent]);
  const tabs = useMemo(() => {
    const found = new Map<string, string>();
    all.forEach((facts) => { if (!found.has(facts.tab)) found.set(facts.tab, facts.addon); });
    const names = Array.from(found.values());
    return Array.from(found.entries()).map(([id, name]) => ({ id, name: names.filter((other) => other === name).length > 1 ? `${name} #${id.slice(-4).toUpperCase() || "ADDON"}` : name }));
  }, [all]);
  const real = all.filter((facts) => !isNotice(facts.stream));
  const answered = usable.filter((addon) => streams.some((stream) => stream.addonId === addon.id)).length;
  const left = Math.max(0, usable.length - answered);
  const checked = searching ? answered : usable.length;
  const elapsed = searching && seconds > 0 ? `${seconds}s • ` : "";
  const status = usable.length > checked ? t(left === 1 ? "%1$s%2$d found - still checking %3$d add-on" : "%1$s%2$d found - still checking %3$d add-ons", elapsed, real.length, left)
    : searching ? t("%1$s%2$d found - searching sources", elapsed, real.length)
    : usable.length ? t("%1$d found - %2$d/%3$d add-ons checked", real.length, checked, usable.length) : t("%1$d found", real.length);
  const noAddons = usable.length === 0 && !settings.homeServers?.some((server) => server.enabled);
  const choose = useStable((facts: SourceFacts) => {
    if (isNotice(facts.stream)) return toast(facts.name || facts.description);
    onPlay(facts.stream);
  });
  const addSource = () => { onClose(); closeDetails(); nav.aimSettings("addons"); setSection("settings"); };
  // The focus is a place in the list, not a source: while results come in it stays on that row.
  const row = useRef(0);
  const list = useRef<HTMLDivElement>(null);
  const rail = useRef<HTMLDivElement>(null);
  const count = shown.length + (noAddons ? 1 : 0);
  const toRow = (instant = false) => { const element = list.current?.children[Math.min(row.current, count - 1)]; if (element) focusElement(element as HTMLElement, instant); };
  useLayoutEffect(() => { if (!rail.current?.contains(document.activeElement)) toRow(true); }, [shown, noAddons]);
  // Long lists: only the rows near the focus carry their full contents.
  const [reach, setReach] = useState(24);
  const pick = (id: string) => { if (id === tab) return; setTab(id); setReach(24); row.current = 0; if (list.current) list.current.scrollTop = 0; };
  return (
    <Overlay onClose={onClose} className="sources" onKey={(press) => {
      if (!rail.current?.contains(document.activeElement)) return press.key === "right" && tabs.length === 0;
      if (press.key !== "left" && press.key !== "ok") return press.key === "right";
      if (press.key === "ok") row.current = 0;
      toRow();
      return true;
    }}>
      <div className="sources-panel">
        <div className="sources-main">
          <div className="sources-head">
            <div><h2>{t("Sources")}</h2>
              <p className="sources-status">{searching && streams.length > 0 && <Spinner ring size={13} stroke={2} />}<span>{status}</span></p></div>
            {current && <div className="sources-title"><b>{item.title}</b>{episode && <small>{`S${episode.season} E${episode.episode}`}</small>}</div>}
          </div>
          {count ? <Shaded className="sources-list" size={20} listRef={list}>
            {noAddons && <F className="source" auto onOk={addSource} onFocus={() => { row.current = 0; }}><div className="source-name"><b>{t("Add a source to start watching")}</b></div><small>{t("Settings")}</small></F>}
            {shown.slice(0, reach).map((facts, index) => <Row key={`${facts.tab}|${facts.stream.url ?? facts.stream.infoHash ?? facts.name}|${facts.stream.fileIdx ?? ""}|${facts.name}|${index > 200 ? index : ""}`} facts={facts} auto={index === 0 && !noAddons}
              recent={facts.stream === recent} chosen={Boolean(current && (facts.stream.originalUrl ?? facts.stream.url) === (current.originalUrl ?? current.url))} details={details}
              onOk={() => choose(facts)} onFocus={() => { row.current = index + (noAddons ? 1 : 0); if (index > reach - 10 && reach < shown.length) setReach(reach + 24); }} />)}
          </Shaded> : <div className="sources-empty"><F className="sentinel" auto /><div>{searching
            ? <><Spinner ring size={42} stroke={4} /><b>{elapsed}{usable.length ? t("Searching add-ons (%1$d/%2$d)...", answered, usable.length) : t("Finding sources…")}</b></>
            : <><Icon name="cloud" size={36} /><b>{t("No sources found")}</b></>}</div></div>}
        </div>
        <div className="sources-rail" ref={rail}>
          <small>{t("ADD-ONS")}</small>
          <Shaded className="sources-tabs" size={16}>
            {[{ id: "all", name: t("All sources") }, ...tabs].map((entry) => <F key={entry.id} start={entry.id === tab} className={`source-tab ${entry.id === tab ? "is-chosen" : ""}`} onFocus={() => pick(entry.id)}>{entry.name}</F>)}
          </Shaded>
          <dl>
            <div><dt>{t("Total")}</dt><dd>{real.length}</dd></div>
            <div><dt>4K</dt><dd>{all.filter((facts) => videoResolution(facts.stream.quality ?? "") === "4K").length}</dd></div>
            <div><dt>1080p</dt><dd>{all.filter((facts) => videoResolution(facts.stream.quality ?? "") === "1080p").length}</dd></div>
            {usable.length > 0 && <div><dt>{t("Checked")}</dt><dd>{checked}/{usable.length}</dd></div>}
          </dl>
        </div>
      </div>
    </Overlay>
  );
}

/** A list with an arrow and a shade where it goes on. */
function Shaded({ className, size, listRef, children }: { className: string; size: number; listRef?: React.RefObject<HTMLDivElement | null>; children: ReactNode }) {
  const own = useRef<HTMLDivElement>(null);
  const box = listRef ?? own;
  const [more, setMore] = useState([false, false]);
  const look = () => {
    const element = box.current;
    if (!element) return;
    const up = element.scrollTop > 1, down = element.scrollTop + element.clientHeight < element.scrollHeight - 1;
    setMore((before) => before[0] === up && before[1] === down ? before : [up, down]);
  };
  useEffect(look);
  return <div className="sources-shaded">
    <div ref={box} className={className} data-scroll="y" data-edge="44" data-group="" data-keep="" onScroll={look}>{children}</div>
    {more[0] && <div className="sources-more is-up" style={{ height: size * 2 }}><Icon name="keyUp" size={size} /></div>}
    {more[1] && <div className="sources-more is-down" style={{ height: size * 2 }}><Icon name="keyDown" size={size} /></div>}
  </div>;
}

function Row({ facts, auto, recent, chosen, details, onOk, onFocus }: { facts: SourceFacts; auto: boolean; recent: boolean; chosen: boolean; details: boolean; onOk: () => void; onFocus: () => void }) {
  const t = useT();
  return <F className={`source ${chosen ? "is-chosen" : ""}`} auto={auto} onOk={onOk} onFocus={onFocus}>
    {recent && <span className="source-recent"><Icon name="history" size={12} />{t("Recently played")}</span>}
    <div className="source-name"><b>{facts.name || t("Unknown source")}</b><span className={chosen ? "source-check is-on" : "source-check"}>{chosen && <Icon name="check" size={15} />}</span></div>
    <small>{facts.subtitle}</small>
    <div className="source-badges">
      {facts.size && <i className="is-text">{facts.size}</i>}{facts.language && <i className="is-text">{facts.language}</i>}
      {facts.badges.map((badge) => <i key={badge}>{badge}</i>)}
      {facts.cached && <em>{t("Cached")}</em>}
    </div>
    {details && facts.description && <p>{facts.description}</p>}
  </F>;
}

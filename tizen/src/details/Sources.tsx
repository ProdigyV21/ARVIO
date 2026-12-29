// The full-screen list of sources, with the add-ons beside it.
import { useEffect, useMemo, useRef, useState } from "react";
import { useAppPick } from "@/lib/store";
import type { MediaItem, StreamSource } from "@/lib/types";
import { F, Overlay, focusElement } from "~/ui/focus";
import { Icon, Spinner, useStable, useT } from "~/ui/kit";
import { nav } from "~/ui/nav";
import { toast } from "~/ui/Toast";
import { usePrefs } from "~/data/prefs";
import { sourcePlace } from "~/data/sourceOrder";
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
    return Array.from(found.entries()).map(([id, name]) => ({ id, name: names.filter((other) => other === name).length > 1 ? `${name} #${id.replace(/[^a-z0-9]/gi, "").slice(-4).toUpperCase()}` : name }));
  }, [all]);
  const real = all.filter((facts) => !isNotice(facts.stream));
  const answered = usable.filter((addon) => streams.some((stream) => stream.addonId === addon.id)).length;
  const left = Math.max(0, usable.length - answered);
  const status = searching ? (left > 0 && answered > 0 ? t(left === 1 ? "%1$s%2$d found - still checking %3$d add-on" : "%1$s%2$d found - still checking %3$d add-ons", `${seconds}s • `, real.length, left) : t("%1$s%2$d found - searching sources", `${seconds}s • `, real.length)) : t("%1$d found", real.length);
  const noAddons = usable.length === 0 && !settings.homeServers?.some((server) => server.enabled);
  const choose = useStable((facts: SourceFacts) => {
    if (isNotice(facts.stream)) return toast(facts.name || facts.description);
    onPlay(facts.stream);
  });
  const addSource = () => { onClose(); closeDetails(); nav.aimSettings("addons"); setSection("settings"); };
  // The list keeps its first row in focus until someone moves; rows that come in above it must not push it away.
  const moved = useRef(false);
  const first = useRef<HTMLDivElement>(null);
  const firstKey = shown[0]?.stream;
  useEffect(() => { if (!moved.current && first.current) focusElement(first.current, true); }, [firstKey]);
  // Long lists: only the rows near the focus carry their full contents.
  const [reach, setReach] = useState(24);
  return (
    <Overlay onClose={onClose} className="sources" onKey={(press) => { if (press.key === "up" || press.key === "down" || press.key === "left" || press.key === "right") moved.current = true; return false; }}>
      <div className="sources-panel">
        <div className="sources-main">
          <h2>{t("Sources")}</h2>
          <p className="sources-status">{searching && <Spinner size={14} />}<span>{status}</span></p>
          {shown.length || noAddons ? <div className="sources-list" data-scroll="y" data-edge="60" data-group="" data-keep="">
            {noAddons && <F className="source is-add" auto elementRef={shown.length ? undefined : first} onOk={addSource}><b>{t("Add a source to start watching")}</b><small>{t("Settings")}</small></F>}
            {shown.slice(0, reach).map((facts, index) => <Row key={`${facts.tab}|${facts.stream.url ?? facts.stream.infoHash ?? facts.name}|${facts.stream.fileIdx ?? ""}|${facts.name}|${index > 200 ? index : ""}`} facts={facts} auto={index === 0 && !noAddons} elementRef={index === 0 ? first : undefined}
              recent={facts.stream === recent} chosen={Boolean(current && (facts.stream.originalUrl ?? facts.stream.url) === (current.originalUrl ?? current.url))} details={details}
              onOk={() => choose(facts)} onFocus={() => { if (index > reach - 10 && reach < shown.length) setReach(reach + 24); }} />)}
          </div> : <div className="sources-empty"><F className="sentinel" auto elementRef={first} />{searching ? <><Spinner size={42} /><b>{t("Finding sources…")}</b><small>{`${seconds}s • ${answered}/${usable.length}`}</small></> : <><Icon name="info" size={34} /><b>{t("No sources found")}</b></>}</div>}
        </div>
        <div className="sources-rail">
          <small>{t("ADD-ONS")}</small>
          <div className="sources-tabs" data-scroll="y" data-edge="40" data-group="" data-keep="">
            {[{ id: "all", name: t("All sources") }, ...tabs].map((entry) => <F key={entry.id} start={entry.id === tab} className={`source-tab ${entry.id === tab ? "is-chosen" : ""}`} onOk={() => { setTab(entry.id); setReach(24); moved.current = true; }}>{entry.name}</F>)}
          </div>
          <dl>
            <div><dt>{t("Total")}</dt><dd>{real.length}</dd></div>
            <div><dt>4K</dt><dd>{real.filter((facts) => facts.resolution === "4K").length}</dd></div>
            <div><dt>1080p</dt><dd>{real.filter((facts) => facts.resolution === "1080p").length}</dd></div>
            <div><dt>{t("Checked")}</dt><dd>{searching ? `${answered}/${usable.length}` : `${usable.length}/${usable.length}`}</dd></div>
          </dl>
        </div>
      </div>
    </Overlay>
  );
}

function Row({ facts, auto, recent, chosen, details, onOk, onFocus, elementRef }: { facts: SourceFacts; auto: boolean; recent: boolean; chosen: boolean; details: boolean; onOk: () => void; onFocus: () => void; elementRef?: React.Ref<HTMLDivElement> }) {
  const t = useT();
  return <F className={`source ${chosen ? "is-chosen" : ""}`} auto={auto} onOk={onOk} onFocus={onFocus} elementRef={elementRef}>
    {recent && <span className="source-recent"><Icon name="history" size={12} />{t("Recently played")}</span>}
    <div className="source-name"><b>{facts.name || t("Unknown source")}</b>{chosen && <span className="source-check"><Icon name="check" size={15} /></span>}</div>
    <small>{facts.subtitle}</small>
    <div className="source-badges">
      {facts.size && <i className="is-wide">{facts.size}</i>}{facts.language && <i className="is-wide">{facts.language}</i>}
      {facts.badges.map((badge) => <i key={badge}>{badge}</i>)}
      {facts.cached && <em>{t("Cached")}</em>}
    </div>
    {details && facts.description && <p>{facts.description}</p>}
  </F>;
}

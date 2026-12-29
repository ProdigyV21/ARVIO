// Adding or changing a TV list in three steps, tried before it is kept (Android's TvListSetup.kt).
import { useEffect, useRef, useState } from "react";
import { portalDraftProblem } from "@/lib/stalkerPortals";
import { useAppSelector } from "@/lib/store";
import type { IptvPlaylistEntry, StalkerPortalEntry } from "@/lib/types";
import { useDate, useStable, useT } from "~/ui/kit";
import { Setup, type SetupField, type SetupPage } from "../Setup";
import { checkList, draftOf, emptyDraft, listOf, nameFor, partsOf, portalOf, type Contents, type Draft, type Problem } from "./check";
import { hostOf } from "./status";

const LONG = { day: "numeric", month: "long", year: "numeric" } as const;
type T = ReturnType<typeof useT>;
const TEXTS: Record<string, [string, string]> = {
  "refused-link": ["The provider refused this link", "It may be old or blocked. Ask your provider for a new one."],
  refused: ["The login was not accepted", "The server answered, so the address is right. Check your username and password."],
  "not-a-list": ["There is no TV list at this address", "The server answered with something else. Check the address, also the last part."],
  paused: ["Too many tries in a short time", "Wait a few minutes and try again. If you add it now, the channels come later."],
  unreachable: ["The server does not answer", "Check the address for typing mistakes, or try again later."],
  "no-channels": ["The list has no channels", "The server answered, but sent no channels. Check what you filled in."],
  "no-channels-portal": ["The list has no channels", "The portal answered, but sent no channels. Check if the MAC address is the one your provider has."]
};
const partName = (part: string, kind: Draft["kind"], t: T) => t(part === "address" ? { login: "Server address", link: "Link", portal: "Portal address" }[kind] : part === "user" ? "Username" : part === "password" ? "Password" : "MAC address");
const HINTS = { login: "http://tv.example.com:8080", link: "https://example.com/list.m3u", portal: "http://portal.example.com/c/" };

export function ListSetup({ list, portal, usedNames, onSave, onGroups, onWatch, onClose }: {
  list: IptvPlaylistEntry | null; portal: StalkerPortalEntry | null; usedNames: string[]; onSave: (list: IptvPlaylistEntry | null, portal: StalkerPortalEntry | null) => void; onGroups: (id: string) => void; onWatch: () => void; onClose: () => void;
}) {
  const t = useT(), date = useDate();
  const userAgent = useAppSelector((state) => state.settings.customUserAgent);
  const change = Boolean(list ?? portal);
  const [view, setView] = useState<"kind" | "fields" | "more" | "checking" | "found" | "name">(change ? "fields" : "kind");
  const [draft, setDraft] = useState<Draft>(() => change ? draftOf(list, portal) : emptyDraft());
  const [problem, setProblem] = useState<Problem | null>(null), [missing, setMissing] = useState(false), [found, setFound] = useState<Contents | null>(null);
  const [id] = useState(() => list?.id ?? portal?.id ?? "");
  const own = useRef(id), saved = useRef<Draft | null>(null), run = useRef(0);
  useEffect(() => () => { run.current++; }, []);
  const parts = partsOf(draft.kind), empty = parts.filter((part) => !draft[part].trim());
  const label = t(change ? "Change TV list" : "Add a TV list");
  const patch = (next: Partial<Draft>) => setDraft((now) => ({ ...now, ...next }));
  const make = (from: Draft) => {
    own.current ||= from.kind === "portal" ? "" : `list_${crypto.randomUUID?.() ?? Math.random().toString(16).slice(2) + Date.now().toString(16)}`;
    return from.kind === "portal" ? { list: null, portal: portalOf(from, own.current || "test", portal ?? undefined) } : { list: listOf(from, own.current, list ?? undefined), portal: null };
  };
  const keep = useStable((from: Draft) => {
    const named = from.name.trim() ? from : { ...from, name: nameFor(hostOf(from.address), usedNames) || "List" };
    setDraft(named);
    saved.current = named;
    const made = make(named);
    // A portal's number is given out when it is kept.
    if (made.portal && !own.current) { made.portal.id = ""; }
    onSave(made.list, made.portal);
    if (made.portal) own.current = made.portal.id;
  });
  const check = async () => {
    if (empty.length) { setMissing(true); setProblem(null); return; }
    const made = make(draft), at = ++run.current;
    if (made.portal && portalDraftProblem(made.portal.portalUrl, made.portal.macAddress)) { setProblem({ kind: "unreachable" }); return; }
    setMissing(false);
    setView("checking");
    const result = await checkList(made.list, made.portal, userAgent);
    if (at !== run.current) return;
    if ("problem" in result) { setProblem(result.problem); setView("fields"); return; }
    setProblem(null);
    setFound(result.contents);
    keep(draft);
    setView("found");
  };
  const finish = (then?: () => void) => { if (saved.current !== draft) keep(draft); onClose(); then?.(); };
  const back = () => {
    if (view === "kind" || (view === "fields" && change)) onClose();
    else if (view === "fields") setView("kind");
    else if (view === "checking") { run.current++; setView("fields"); }
    else if (view === "found") finish();
    else setView(view === "more" ? "fields" : "found");
  };
  const choose = (kind: Draft["kind"]) => { if (kind !== draft.kind) setDraft(emptyDraft(kind)); setProblem(null); setMissing(false); setView("fields"); };

  const fieldsPage = (): SetupPage => {
    const lacking = missing ? empty : [], failed = problem !== null && !lacking.length;
    const [title, about] = lacking.length ? [t("Something is still missing"), t("Fill in: %1$s", lacking.map((part) => partName(part, draft.kind, t)).join(", "))]
      : !problem ? [t("Fill in what your provider sent"), t({ login: "Only these three. We find the rest.", link: "Copy the whole link, from http to the end.", portal: "Only these two. We find the rest." }[draft.kind])]
        : problem.kind === "ended" ? [t("This subscription has ended"), problem.until ? t("The login is right, but it ended on %1$s. Ask your provider to renew it.", date(problem.until, LONG)) : t("The login is right, but the provider switched it off. Ask your provider why.")]
          : (TEXTS[`${problem.kind}-${draft.kind}`] ?? TEXTS[problem.kind]).map((text) => t(text));
    const refused = problem?.kind === "refused" && draft.kind === "login";
    return {
      id: `fields-${draft.kind}-${problem?.kind}-${lacking[0]}`, label, step: 1, title, about, mood: failed || lacking.length ? "problem" : undefined,
      fields: parts.map((part): SetupField => ({ id: part, label: partName(part, draft.kind, t), value: draft[part], hint: part === "address" ? HINTS[draft.kind] : part === "mac" ? "00:1A:79:12:34:56" : "", hidden: part === "password" && !failed, good: part === "address" && refused, onChange: (value) => { setMissing(false); patch({ [part]: value }); } })),
      buttons: [{ id: "check", text: t(failed ? "Try again" : change ? "Check and save" : "Check and add"), main: true, onOk: () => void check() },
        ...(failed ? [{ id: "anyway", text: t(change ? "Save anyway" : "Add anyway"), onOk: () => { keep(draft); onClose(); } }] : []),
        { id: "more", text: t("More options"), onOk: () => setView("more") }],
      note: failed ? "" : t("Also the name, guide and backup address"),
      firstFocus: lacking[0] ?? (refused ? "password" : problem?.kind === "paused" || problem?.kind === "ended" ? "check" : parts[0])
    };
  };
  const foundPage = (): SetupPage => {
    const { channels, groups, films, series, guideDays, hasGuide, until, streams } = found!;
    const catalog = draft.films || draft.series, fact = (value: number | undefined, name: string) => value === undefined ? [] : [{ value: value.toLocaleString(), label: t(name) }];
    return {
      id: "found", label, step: 2, mood: "good", title: t("Your list works"),
      about: [hostOf(draft.address), until && t("valid until %1$s", date(until, LONG)), streams && (streams === 1 ? t("1 stream at once") : t("%1$s streams at once", streams.toLocaleString()))].filter(Boolean).join(", "),
      facts: [...fact(channels, "channels"), ...fact(films, "films"), ...fact(series, "series"), ...(guideDays !== undefined ? fact(guideDays, "days of TV guide") : hasGuide !== undefined ? [{ value: t(hasGuide ? "Included" : "None"), label: t("TV guide") }] : [])],
      rows: [{ id: "name", title: t("Name"), value: draft.name, onOk: () => setView("name") },
        ...(draft.kind !== "link" || films !== undefined || series !== undefined ? [{ id: "catalog", title: t("Show films and series from this list"), on: catalog, onOk: () => patch({ films: !catalog, series: !catalog }) }] : []),
        ...(groups > 1 ? [{ id: "groups", title: t("Choose which channel groups you see"), value: change ? "" : t("All %1$s", groups.toLocaleString()), onOk: () => finish(() => onGroups(own.current)) }] : [])],
      buttons: [{ id: "watch", text: t("Watch TV"), main: true, onOk: () => finish(onWatch) }, { id: "done", text: t("Done"), onOk: () => finish() }],
      firstFocus: change ? "done" : "watch"
    };
  };
  const page: SetupPage = view === "kind" ? {
    id: "kind", label, step: 0, title: t("What did your provider give you?"), about: t("Pick what looks like it. You can add more lists later."), firstFocus: draft.kind,
    cards: [{ id: "login", icon: "person", title: t("A username and password"), about: t("Plus a server address. Also called Xtream."), onOk: () => choose("login") },
      { id: "link", icon: "link", title: t("One long link"), about: t("Often ends in .m3u or m3u_plus."), onOk: () => choose("link") },
      { id: "portal", icon: "dns", title: t("A portal and MAC address"), about: t("Also called Stalker or Ministra."), onOk: () => choose("portal") }]
  } : view === "fields" ? fieldsPage() : view === "more" ? {
    id: "more", label, step: 1, title: t("More options"), about: t("Most lists work without changing anything here."),
    fields: [...(draft.kind === "portal" ? [] : [{ id: "guide", label: t("TV guide address"), value: draft.guide, hint: t("Empty: the guide of your provider"), onChange: (guide: string) => patch({ guide }) }]),
      { id: "backups", label: t("Backup addresses, one per line"), value: draft.backups, multiline: true, onChange: (backups) => patch({ backups }) }],
    rows: [{ id: "live", title: t("Show TV channels"), on: draft.live, onOk: () => patch({ live: !draft.live }) }, { id: "films", title: t("Show films"), on: draft.films, onOk: () => patch({ films: !draft.films }) }, { id: "series", title: t("Show series"), on: draft.series, onOk: () => patch({ series: !draft.series }) }],
    buttons: [{ id: "done", text: t("Done"), main: true, onOk: back }]
  } : view === "checking" ? {
    id: "checking", label, step: 1, mood: "busy", title: t("Checking your list"), about: t("We load the channels once. A big list can take a minute."), buttons: [{ id: "cancel", text: t("Cancel"), onOk: back }]
  } : view === "found" ? foundPage() : {
    id: "name", label, step: 2, title: t("What do you want to call this list?"), fields: [{ id: "name", label: t("Name"), value: draft.name, onChange: (name) => patch({ name }) }], buttons: [{ id: "done", text: t("Done"), main: true, onOk: back }]
  };
  return <Setup page={page} onBack={back} />;
}

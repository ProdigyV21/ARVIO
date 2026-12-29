// Looking for lists of others to put on Home, or adding one by its link (Android's CatalogDiscoveryModal.kt).
import { useRef, useState } from "react";
import { simklClient } from "@/lib/simkl";
import type { CatalogConfig } from "@/lib/types";
import { F, Overlay } from "~/ui/focus";
import { Icon, Img, Spinner, useT } from "~/ui/kit";
import { InputPage } from "../Setup";
import { CatalogError, searchLists, type Found } from "./add";

const same = (url = "") => url.trim().replace(/\/+$/, "").toLowerCase();
const day = (raw: string) => { const date = raw.split("T")[0]; return date.length === 10 ? date : raw.replace("T", " ").split(".")[0].slice(0, 16); };
export function Discovery({ catalogs, onAdd, onLink, onSimkl, onClose }: { catalogs: CatalogConfig[]; onAdd: (url: string) => void; onLink: (url: string) => void; onSimkl: () => void; onClose: () => void }) {
  const t = useT();
  const [query, setQuery] = useState(""), [link, setLink] = useState(""), [typing, setTyping] = useState<"search" | "link" | null>(null), [typed, setTyped] = useState("");
  const [found, setFound] = useState<Found[]>([]), [busy, setBusy] = useState(false), [problem, setProblem] = useState("");
  const run = useRef(0), simkl = simklClient.isV2Connected;
  const search = async (text: string) => {
    const at = ++run.current;
    setFound([]);
    setProblem(text.length === 1 ? t("Type at least 2 characters") : "");
    if (text.length < 2) { setBusy(false); return; }
    setBusy(true);
    try { const lists = await searchLists(text); if (at !== run.current) return; setFound(lists); if (!lists.length) setProblem(t("No public Trakt lists found")); }
    catch (error) { if (at === run.current) setProblem(error instanceof CatalogError ? t(error.message) : t("Failed to search catalogs")); }
    if (at === run.current) setBusy(false);
  };
  const edit = (what: "search" | "link") => { setTyped(what === "search" ? query : link); setTyping(what); };
  const added = new Set(catalogs.map((catalog) => same(catalog.sourceUrl)));
  return <Overlay onClose={onClose} className="discovery" level={11}><div className="discovery-box">
    <div className="discovery-simkl"><small className="grow">{t("SIMKL personal, followed and featured official lists. List items require SIMKL PRO/VIP.")}</small><F className="discovery-button" onOk={simkl ? undefined : onSimkl}>{t(simkl ? "SIMKL connected" : "Connect SIMKL")}</F></div>
    <div className="discovery-bar" data-group="">
      <F className="discovery-input" auto start onOk={() => edit("search")}><small>{t("Search Lists")}</small><span className={query ? "" : "is-hint"}>{query || "Trakt, MDBList, Simkl…"}</span></F>
      <F className="discovery-button is-main" off={busy || !query} onOk={() => void search(query)}>{t(busy ? "Searching" : "Search")}</F>
      <F className="discovery-input" onOk={() => edit("link")}><small>{t("Paste URL")}</small><span className={link ? "" : "is-hint"}>{link || t("YouTube, Trakt, MDBList, SIMKL or TMDB URL")}</span></F>
      <F className="discovery-button" off={!link} onOk={() => onLink(link)}>{t("Add URL")}</F>
      <F className="discovery-button" onOk={onClose}>{t("Close")}</F>
    </div>
    <div className="discovery-words"><small className="grow">{busy ? t("Searching both sources") : found.length ? t("%1$d lists found", found.length) : t("Searches Trakt and MDBList, SIMKL automatically")}</small><small>{t("Press Select on a field to edit")}</small></div>
    <div className="discovery-lists">
      {busy ? <div className="discovery-empty"><Spinner ring size={30} stroke={4} /><p>{t("Searching lists")}</p></div> : problem ? <div className="discovery-empty"><p>{problem}</p></div>
        : !found.length ? <div className="discovery-empty"><b>{t("Start with a search")}</b><p>{t("Try top trending anime, best horror, Marvel chronological, or 2025 movies.")}</p></div>
          : <div className="discovery-scroll" data-scroll="y" data-edge="24" data-group="">{found.map((item) => {
            const there = added.has(same(item.url));
            return <F key={item.id} className="discovery-row" onOk={() => { if (!there) onAdd(item.url); }}>
              <span className="discovery-posters">{Array.from({ length: item.posters.length || 5 }, (_, index) => <span key={index}>{item.posters[index] && <Img src={item.posters[index]} />}</span>)}</span>
              <span className="grow"><b>{item.title}</b><span className="discovery-facts"><u>{item.source}</u>{item.by && <i>{t("by %1$s", item.by)}</i>}<span className="grow" />{item.items !== null && <em>{t("%1$s items", String(item.items))}</em>}<em>{t("%1$s likes", String(item.likes ?? 0))}</em></span>
                {item.updated && <small>{t("Updated %1$s", day(item.updated))}</small>}{item.about && <small className="is-about">{item.about}</small>}</span>
              <span className="discovery-add">{there && <Icon name="check" size={18} />}{t(there ? "Added" : "Add")}</span>
            </F>;
          })}</div>}
    </div>
  </div>
    {typing && <InputPage title={t(typing === "search" ? "Search Lists" : "Paste catalog URL")} about={typing === "link" ? t("YouTube, Trakt, MDBList, SIMKL or TMDB URL") : undefined} save={t(typing === "search" ? "Search" : "Use URL")}
      fields={[{ id: "text", label: t(typing === "search" ? "Search Lists" : "Paste URL"), value: typed, hint: typing === "link" ? "https://trakt.tv/users/..." : "", onChange: setTyped }]} onClose={() => setTyping(null)}
      onSave={() => { const text = typed.trim(); if (typing === "search") { setQuery(text); void search(text); } else setLink(text); setTyping(null); }} />}
  </Overlay>;
}

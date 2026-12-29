// The rows of Home: adding, order, name, shape and removing (Android's CatalogsSettings.kt).
import { Fragment, useEffect, useMemo, useRef, useState } from "react";
import { catalogsPatch, isDefaultCollection, mergeCatalogs, setDefaultCollectionsEnabled } from "@/lib/catalogs";
import { mergeImportedCollections } from "@/lib/customCollections";
import { buildHomeServerCatalogConfigs } from "@/lib/homeserver";
import { rowLayoutFromModes, withRowLayoutMode } from "@/lib/homeRows";
import { moveWithinSubset } from "@/lib/ordering";
import { useAppPick } from "@/lib/store";
import type { AppSettings, CatalogConfig } from "@/lib/types";
import { decodeYouTubeVideos } from "@/lib/youtubeCollection";
import { PinPad } from "~/profiles/PinPad";
import { focusElement, Keys } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import { toast } from "~/ui/Toast";
import { CatalogError, catalogOf, isManifestLink, isPack, packRows, readPack, videoIdOf, withVideo, type Pack } from "../catalogs/add";
import { Discovery } from "../catalogs/Discovery";
import { PackWindow, RemovePack } from "../catalogs/Packs";
import { Videos } from "../catalogs/Videos";
import { settingRow, useHeld } from "../held";
import { Above, Single, SourceRow } from "../rows";
import { InputPage } from "../Setup";
import { ConfirmRemove, SourceMenu } from "../SourceMenu";
import type { PageProps } from "./index";

const isKind = (catalog: CatalogConfig, kind: string) => String(catalog.kind ?? "").toUpperCase() === kind;
const GROUPS: Record<string, string> = { FEATURED: "Discover", SERVICE: "Streaming Services", GENRE: "Genres", DECADE: "By Decade", FRANCHISE: "Film Collections", NETWORK: "Networks" };
const SOURCES: Record<string, string> = { trakt: "Trakt", simkl: "SIMKL", mdblist: "MDBList", tmdb: "TMDB" };
type T = ReturnType<typeof useT>;
const nameOf = (catalog: CatalogConfig, t: T) => catalog.isPreinstalled && !catalog.collectionRailKey ? t(catalog.name) : catalog.name;
function titleOf(catalog: CatalogConfig, t: T) {
  const name = nameOf(catalog, t);
  return !catalog.isPreinstalled || catalog.collectionRailKey ? name : t(isKind(catalog, "COLLECTION_RAIL") ? "%1$s (Built-in Rail)" : "%1$s (Built-in)", name);
}
const packOf = (catalog: CatalogConfig, t: T) => catalog.packName || (catalog.sourceType === "preinstalled" ? t("System Catalogs") : catalog.sourceType === "addon" ? t("Add-on Catalogs") : catalog.sourceType === "home-server" ? t("Home Server Catalogs") : catalog.sourceType === "youtube" ? "YouTube" : t("%1$s Catalogs", SOURCES[catalog.sourceType] ?? "TMDB"));
function aboutOf(catalog: CatalogConfig, t: T) {
  const group = GROUPS[String(catalog.collectionGroup ?? "").toUpperCase()], type = catalog.sourceType;
  const source = isKind(catalog, "COLLECTION_RAIL") ? t("%1$s rail", (catalog.collectionRailKey ? catalog.packName : group && t(group)) || t("Collection")) : catalog.sourceUrl && SOURCES[type] ? catalog.sourceUrl
    : type === "preinstalled" ? t("Preinstalled catalog") : type === "addon" ? t("From %1$s", catalog.addonName?.trim() || t("Add-on")) : type === "home-server" ? t("From Home Server") : type === "youtube" ? t("%1$d YouTube videos", decodeYouTubeVideos(catalog.sourceRef).length)
      : catalog.isPreinstalled ? t("Preinstalled catalog") : catalog.sourceUrl || t("Custom catalog");
  return t("Pack: %1$s • %2$s", packOf(catalog, t), source);
}

export function CatalogsPage({ openPage }: PageProps) {
  const t = useT();
  const { settings, updateSettings, activeProfile, installAddon } = useAppPick("settings", "updateSettings", "activeProfile", "installAddon");
  const [servers, setServers] = useState<CatalogConfig[]>([]);
  useEffect(() => {
    let live = true;
    void buildHomeServerCatalogConfigs(settings.homeServers, settings.catalogs, settings.hiddenHomeServerCatalogIds).then((next) => { if (live) setServers(next); }, () => { if (live) setServers([]); });
    return () => { live = false; };
  }, [settings.catalogs, settings.hiddenHomeServerCatalogIds, settings.homeServers]);
  const all = useMemo(() => {
    const own = mergeCatalogs(settings.catalogs, settings.hiddenCatalogIds, settings.hiddenAddonCatalogIds), known = new Map(servers.map((catalog) => [catalog.id, catalog]));
    const placed = own.map((catalog) => { const fresh = known.get(catalog.id); known.delete(catalog.id); return fresh ?? catalog; });
    return [...known.values(), ...placed];
  }, [servers, settings.catalogs, settings.hiddenCatalogIds, settings.hiddenAddonCatalogIds]);
  // Lists are read before they are added; what changed meanwhile must stay.
  const now = useRef({ all, settings, profile: activeProfile?.id });
  now.current = { all, settings, profile: activeProfile?.id };
  const save = (next: CatalogConfig[], hidden?: string[], extra?: Partial<AppSettings>) => updateSettings({ ...catalogsPatch(now.current.settings, next, hidden), ...extra });
  const patch = (id: string, change: Partial<CatalogConfig>, extra?: Partial<AppSettings>) => save(now.current.all.map((catalog) => catalog.id === id ? { ...catalog, ...change } : catalog), undefined, extra);

  const rows = useMemo(() => all.filter((catalog) => catalog.enabled && !isKind(catalog, "COLLECTION")), [all]);
  const { held, shown, hold, onKey } = useHeld(rows, (catalog) => catalog.id, (order) => {
    const from = rows.findIndex((catalog) => catalog.id === held), to = order.findIndex((catalog) => catalog.id === held);
    save(moveWithinSubset(now.current.all, (catalog) => catalog.id, rows.map((catalog) => catalog.id), from, to));
  });
  const [menu, setMenu] = useState<string | null>(null), [adding, setAdding] = useState(false), [naming, setNaming] = useState<{ id: string; name: string } | null>(null), [removing, setRemoving] = useState<CatalogConfig | null>(null), [removingPack, setRemovingPack] = useState<CatalogConfig | null>(null);
  const [videos, setVideos] = useState<string | null>(null), [video, setVideo] = useState<{ link: string; wrong: boolean } | null>(null), [asked, setAsked] = useState<string | null>(null);
  const [packLink, setPackLink] = useState<string | null>(null), [pack, setPack] = useState<{ pack: Pack | null; url: string; busy: boolean; problem: string } | null>(null);
  const packRun = useRef(0);
  const say = (error: unknown, fallback: string) => error instanceof CatalogError ? t(error.message, ...error.args) : error instanceof Error && /SIMKL/.test(error.message) ? error.message : t(fallback);

  const addVideo = async (link: string) => {
    const profile = now.current.profile;
    try {
      const { catalogs, name } = await withVideo(link, now.current.all);
      if (profile !== now.current.profile) return;
      save(catalogs);
      toast(t("Added %1$s", name), "success");
    } catch (error) { toast(say(error, "Failed to add catalog"), "error"); }
  };
  const add = async (link: string) => {
    if (videoIdOf(link)) { if (activeProfile?.isKidsProfile) setAsked(link); else void addVideo(link); return; }
    const profile = now.current.profile;
    try {
      if (isManifestLink(link)) { const addon = await installAddon(link.trim().replace(/^stremio:\/\//i, "https://")); toast(t("%1$s has been added", addon.name), "success"); return; }
      const row = await catalogOf(link, now.current.all);
      if (profile !== now.current.profile) return;
      save([row, ...now.current.all]);
      toast(t("Added %1$s", row.name), "success");
    } catch (error) { toast(error instanceof Error && error.name === "AddonAlreadyInstalledError" ? t("%1$s is already installed", (error as Error & { candidate: { name: string } }).candidate.name) : say(error, "Failed to add catalog"), "error"); }
  };
  const readLink = async (link: string) => {
    const at = ++packRun.current;
    setPack({ pack: null, url: "", busy: true, problem: "" });
    try {
      const found = await readPack(link);
      if (at !== packRun.current) return;
      if ("pack" in found) { setPack({ pack: found.pack, url: found.url, busy: false, problem: "" }); return; }
      save(mergeImportedCollections(now.current.all, found.collections));
      setPack(null);
      toast(t("Installed collections: %1$s (%2$d rails)", found.collections[0].packName ?? "", found.collections.filter((catalog) => isKind(catalog, "COLLECTION_RAIL")).length), "success");
    } catch (error) { if (at === packRun.current) setPack({ pack: null, url: "", busy: false, problem: say(error, "Failed to load pack manifest") }); }
  };
  const install = async () => {
    const at = ++packRun.current, chosen = pack!;
    setPack({ ...chosen, busy: true });
    try {
      const added = await packRows(chosen.pack!, chosen.url, now.current.all);
      if (at !== packRun.current) return;
      save([...added, ...now.current.all]);
      setPack(null);
      toast(t("Installed pack: %1$s", chosen.pack!.name), "success");
    } catch (error) { if (at === packRun.current) setPack({ ...chosen, busy: false, problem: say(error, "Failed to install pack") }); }
  };
  /** A row that comes back by itself is hidden for good; another one is taken off the list. */
  const drop = (gone: (catalog: CatalogConfig) => boolean) => save(now.current.all.filter((catalog) => !gone(catalog) || catalog.isPreinstalled || catalog.sourceType === "addon" || catalog.sourceType === "home-server").map((catalog) => gone(catalog) ? { ...catalog, enabled: false } : catalog));

  const builtIn = all.some((catalog) => isDefaultCollection(catalog) && isKind(catalog, "COLLECTION_RAIL") && catalog.enabled);
  const chosen = all.find((catalog) => catalog.id === menu), collection = all.find((catalog) => catalog.id === videos);
  const tall = chosen && (rowLayoutFromModes(settings.catalogueRowLayoutModes, chosen.id) ?? chosen.layout ?? (settings.cardLayoutMode === "poster" ? "poster" : "landscape")) === "poster";
  return <div className="set-singles is-catalogs"><Keys onKey={onKey}>
    <h3 className="set-caption">{t("Catalogs")}</h3>
    <Single id="add" icon="add" title={t("Add Catalog")} about={t("Import a Trakt, MDBList or TMDB catalog URL, or add a YouTube video link")} value={t("ADD")} onOk={() => setAdding(true)} />
    <Single id="import" icon="widgets" title={t("Import Catalog Pack / Collections")} about={t("Import a catalog pack or a collections file (e.g. a collections export) from a URL or pasted JSON")} value={t("Import")} onOk={() => setPackLink("")} />
    <Single id="collections" icon={builtIn ? "visibility" : "visibilityOff"} title={t("Built-in Collections")} about={t("Show the built-in ARVIO Services / Genres / Franchises rails. Turn off to use only your own imported collections")} value={t(builtIn ? "On" : "Off")} onOk={() => { const next = setDefaultCollectionsEnabled(all, settings.hiddenCatalogIds, !builtIn); save(next.catalogs, next.hiddenIds); }} />
    {shown.map((catalog, index) => <Fragment key={catalog.id}>
      {isPack(catalog) && catalog.packId !== shown[index - 1]?.packId && <h4 className="pack-name"><Icon name="archive" size={16} />{packOf(catalog, t)}</h4>}
      <SourceRow id={catalog.id} name={titleOf(catalog, t)} about={aboutOf(catalog, t)} icon={<Icon name="widgets" size={22} />} held={held === catalog.id} onOk={() => setMenu(catalog.id)} />
    </Fragment>)}
  </Keys>
    <Above>
      {chosen && <SourceMenu title={titleOf(chosen, t)} detail={aboutOf(chosen, t)} onClose={() => setMenu(null)} groups={[
        [{ icon: "edit", title: t(chosen.sourceType === "youtube" ? "Choose the videos" : "Rename"), opens: true, leaves: true, run: () => chosen.sourceType === "youtube" ? setVideos(chosen.id) : setNaming({ id: chosen.id, name: nameOf(chosen, t) }) },
          !isKind(chosen, "COLLECTION_RAIL") && { icon: "viewAgenda", title: t("Shape of the cards"), value: t(tall ? "Tall" : "Wide"), run: () => { const layout = tall ? "landscape" : "poster"; patch(chosen.id, { layout }, { catalogueRowLayoutModes: withRowLayoutMode(settings.catalogueRowLayoutModes, chosen.id, layout) }); } },
          rows.length > 1 && { icon: "swapVert", title: t("Move up or down"), leaves: true, run: () => hold(chosen.id) },
          isPack(chosen) && { icon: "unarchive", title: t("Take out of its pack"), about: t("You can then remove it on its own"), run: () => { patch(chosen.id, { packId: null, packName: null }); toast(t("Catalog row extracted from pack"), "success"); } }],
        [{ icon: "del", title: t("Remove this row"), danger: true, leaves: true, run: () => isPack(chosen) ? setRemovingPack(chosen) : setRemoving(chosen) }]
      ]} />}
      {adding && <Discovery catalogs={all} onAdd={(url) => void add(url)} onLink={(url) => { setAdding(false); void add(url); }} onSimkl={() => { setAdding(false); openPage("accounts"); }} onClose={() => setAdding(false)} />}
      {collection && !naming && !video && !asked && <Videos catalog={collection} onChange={(sourceRef) => patch(collection.id, { sourceRef })} onAdd={() => setVideo({ link: "", wrong: false })} onRename={() => setNaming({ id: collection.id, name: collection.name })} onClose={() => setVideos(null)} />}
      {naming && <InputPage title={t("Rename Catalog")} fields={[{ id: "name", label: t("Title"), value: naming.name, onChange: (name) => setNaming({ ...naming, name }) }]} onClose={() => setNaming(null)} onSave={() => { const name = naming.name.trim(); if (name) patch(naming.id, { name, title: name }); setNaming(null); }} />}
      {video && <InputPage title={t("Add YouTube link")} problem={video.wrong ? t(video.link.trim() ? "Invalid URL" : "Fill in the address first") : null} fields={[{ id: "link", label: t("YouTube link"), value: video.link, hint: "https://youtu.be/...", onChange: (link) => setVideo({ link, wrong: false }) }]} onClose={() => setVideo(null)}
        onSave={() => { if (!videoIdOf(video.link)) { setVideo({ ...video, wrong: true }); return; } setVideo(null); void add(video.link); }} />}
      {asked && <PinPad title={t("Parent PIN to save this video")} storedPin={activeProfile?.parentPin} hint={activeProfile?.parentPin ? undefined : t("A correct parent PIN is required to add videos to this kids profile. Set a parent PIN in Manage Profiles if needed.")} onClose={() => setAsked(null)} onPin={() => { const link = asked; setAsked(null); if (activeProfile?.parentPin) void addVideo(link); else toast(t("A correct parent PIN is required to add videos to this kids profile. Set a parent PIN in Manage Profiles if needed."), "error"); }} />}
      {packLink !== null && <InputPage title={t("Import Catalog Pack / Collections")} fields={[{ id: "link", label: t("Pack / collections URL or JSON"), value: packLink, onChange: setPackLink }]} onClose={() => setPackLink(null)} onSave={() => { if (!packLink.trim()) return; void readLink(packLink); setPackLink(null); }} />}
      {pack && <PackWindow {...pack} onInstall={() => void install()} onClose={() => { packRun.current++; setPack(null); }} />}
      {removing && <ConfirmRemove title={t("Remove %1$s?", titleOf(removing, t))} text={t("It leaves Home. You can add it again later.")} onClose={() => setRemoving(null)} onYes={() => { drop((catalog) => catalog.id === removing.id); toast(t("Catalog removed"), "success"); focusElement(settingRow("add")); }} />}
      {removingPack && <RemovePack name={packOf(removingPack, t)} onClose={() => setRemovingPack(null)} onYes={() => { drop((catalog) => catalog.packId === removingPack.packId); toast(t("Pack removed"), "success"); focusElement(settingRow("add")); }} />}
    </Above>
  </div>;
}

// The add-ons made by the Stremio community (Android's CommunityAddonsBrowser.kt).
import { useEffect, useMemo, useState, type ReactNode } from "react";
import { AddonAlreadyInstalledError, addonConfigureUrl, addonManifestId, duplicateAddons } from "@/lib/addonInstall";
import { installAddon as readAddon } from "@/lib/addons";
import { proxiedGet } from "@/lib/homeserver";
import { useAppPick } from "@/lib/store";
import type { InstalledAddon } from "@/lib/types";
import { Qr } from "~/profiles/CloudSignIn";
import { F, Overlay } from "~/ui/focus";
import { Icon, Spinner, useT } from "~/ui/kit";
import { TextModal } from "~/ui/TextModal";
import { toast } from "~/ui/Toast";
import { AddonLogo } from "./logo";

interface Entry { id: string; name: string; version: string; description: string; logo: string | null; types: string[]; url: string; configurable: boolean; required: boolean; configure: string | null }
interface Raw { transportUrl?: string; manifest?: { id?: string; name?: string; version?: string; description?: string; logo?: string; types?: string[]; behaviorHints?: { adult?: boolean; configurable?: boolean; configurationRequired?: boolean } } }
const plain = (html = "") => html.replace(/<[^>]*>/g, " ").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&nbsp;/g, " ").replace(/&amp;/g, "&").replace(/\s+/g, " ").trim();
let kept: { at: number; list: Entry[] } | null = null;
async function load(again: boolean): Promise<Entry[]> {
  if (kept && !again && Date.now() - kept.at < 6 * 3600_000) return kept.list;
  const { addons = [] } = await proxiedGet<{ addons?: Raw[] }>("https://v3-cinemeta.strem.io/addon_catalog/all/community.json");
  const seen = new Set<string>(), list: Entry[] = [];
  addons.forEach(({ manifest, transportUrl = "" }) => {
    const id = manifest?.id?.trim(), url = transportUrl.trim(), hints = manifest?.behaviorHints;
    if (!manifest || !id || !/^https?:\/\//i.test(url) || hints?.adult || seen.has(id)) return;
    seen.add(id);
    const configurable = hints?.configurable === true, required = hints?.configurationRequired === true;
    list.push({
      id, url, configurable, required, name: manifest.name?.trim() || id, version: manifest.version?.trim() ?? "", description: plain(manifest.description), logo: /^http/i.test(manifest.logo?.trim() ?? "") ? manifest.logo!.trim() : null,
      types: Array.from(new Set((manifest.types ?? []).map((type) => type?.trim().toLowerCase()).filter(Boolean))), configure: configurable || required ? `${url.replace(/[?#].*$/, "").replace(/\/manifest\.json$/, "").replace(/\/+$/, "")}/configure` : null
    });
  });
  kept = { at: Date.now(), list };
  return list;
}
const TYPES: Record<string, string> = { movie: "Movies", series: "Series", anime: "Anime", subtitles: "Subtitles", other: "Other", channel: "Channels", tv: "TV", music: "Music" };
const ROW = 212;

export function Community({ onClose }: { onClose: () => void }) {
  const t = useT();
  const { addons, installAddon, removeAddon } = useAppPick("addons", "installAddon", "removeAddon");
  const [list, setList] = useState<Entry[]>(kept?.list ?? []), [failed, setFailed] = useState(false), [loading, setLoading] = useState(!kept);
  const [query, setQuery] = useState(""), [type, setType] = useState<string | null>(null), [typing, setTyping] = useState(false), [open, setOpen] = useState<Entry | null>(null), [qr, setQr] = useState<{ name: string; url: string } | null>(null);
  const [busy, setBusy] = useState<string[]>([]), [at, setAt] = useState(0), [asked, setAsked] = useState<InstalledAddon | null>(null);
  const get = (again: boolean) => { setLoading(true); setFailed(false); void load(again).then(setList, () => setFailed(true)).finally(() => setLoading(false)); };
  useEffect(() => get(false), []); // eslint-disable-line react-hooks/exhaustive-deps
  const typeName = (item: string) => TYPES[item] ? t(TYPES[item]) : item.charAt(0).toUpperCase() + item.slice(1);
  const types = useMemo(() => {
    const count = new Map<string, number>();
    list.forEach((addon) => addon.types.forEach((item) => count.set(item, (count.get(item) ?? 0) + 1)));
    return Array.from(count).filter(([, number]) => number > 1).sort((a, b) => b[1] - a[1] || (a[0] < b[0] ? -1 : 1)).slice(0, 6).map(([item]) => item);
  }, [list]);
  const shown = useMemo(() => {
    const terms = query.toLowerCase().split(/\s+/).filter(Boolean);
    return list.filter((addon) => (!type || addon.types.includes(type)) && terms.every((term) => addon.name.toLowerCase().includes(term) || addon.description.toLowerCase().includes(term) || addon.types.some((item) => item.includes(term))));
  }, [list, query, type]);
  useEffect(() => setAt(0), [query, type]);
  const own = (entry: Entry) => addons.filter((addon) => !addon.managedOrganizationId && addonManifestId(addon) === entry.id);
  const pageOf = (entry: Entry) => own(entry).map(addonConfigureUrl).find(Boolean) ?? entry.configure;
  const work = async (id: string, job: () => Promise<unknown>) => { setBusy((now) => [...now, id]); try { await job(); } catch (error) { if (!(error instanceof Error && /saved on this device/.test(error.message))) toast(t("Failed to add add-on"), "error"); } setBusy((now) => now.filter((item) => item !== id)); };
  const install = (entry: Entry) => work(entry.id, async () => {
    const addon = await readAddon(entry.url);
    if (duplicateAddons(addons, addon).length) { setAsked(addon); return; }
    try { await installAddon(addon); } catch (error) { if (error instanceof AddonAlreadyInstalledError) { setAsked(addon); return; } throw error; }
    toast(t("%1$s has been added", addon.name), "success");
  });
  // Only the rows around the focus are made: the list has hundreds.
  const from = Math.max(0, at - 4), to = Math.min(shown.length, at + 8);
  return <Overlay onClose={onClose} className="community" level={11}>
    <h1>{t("Community add-ons")}</h1>
    {list.length > 0 && <small className="community-count">{t("%1$d add-ons from the Stremio community", list.length)}</small>}
    <div className="community-search"><F className="community-field" auto onOk={() => setTyping(true)}><Icon name="search" size={20} /><span className={query ? "has-text" : ""}>{query || t("Search add-ons")}</span></F>{query && <F className="community-clear" onOk={() => setQuery("")}><Icon name="close" size={18} /></F>}</div>
    {types.length > 0 && <div className="community-types" data-group="" data-scroll="x">{[null, ...types].map((item) => <F key={item ?? "all"} className={`community-chip ${type === item ? "is-on" : ""}`} onOk={() => setType(item === type ? null : item)}>{item ? typeName(item) : t("All")}</F>)}</div>}
    {!list.length ? <div className="community-none">{failed ? <><p>{t("Couldn't load community add-ons")}</p><F className="community-chip is-on" auto onOk={() => get(true)}>{t("Retry")}</F></> : loading && <><Spinner ring size={48} /><small>{t("Pulling latest add-ons")}</small></>}</div>
      : !shown.length ? <div className="community-none"><p>{t("No add-ons match your search")}</p><F className="community-chip is-on" auto onOk={() => { setQuery(""); setType(null); }}>{t("Clear search & filters")}</F></div>
        : <div className="community-list" data-scroll="y" data-edge="40"><div style={{ height: shown.length * ROW, position: "relative" }}>{shown.slice(from, to).map((entry, index) => <F key={entry.url} className="community-row" style={{ top: (from + index) * ROW }} data-row="" onFocus={() => setAt(from + index)} onOk={() => setOpen(entry)}>
          <span className="community-logo"><AddonLogo logo={entry.logo} size={40} /></span>
          <span className="grow"><span className="community-name"><b>{entry.name}</b>{entry.version && <i>v{entry.version}</i>}</span>{entry.description && <small>{entry.description}</small>}
            <span className="community-tags">{entry.types.slice(0, 3).map((item) => <i key={item}>{typeName(item)}</i>)}{entry.required ? <i className="is-required">{t("Setup required")}</i> : entry.configurable && <i className="is-configurable">{t("Configurable")}</i>}</span></span>
          {busy.includes(entry.id) ? <Spinner ring size={22} /> : own(entry).length > 0 && <span className="community-installed"><Icon name="check" size={13} />{t("Installed")}</span>}
        </F>)}</div></div>}
    {typing && <TextModal title={t("Search add-ons")} value={query} onDone={(text) => { setQuery(text.trim()); setTyping(false); }} onClose={() => setTyping(false)} />}
    {open && <AddonWindow wide onClose={() => setOpen(null)} options={[
      ...(busy.includes(open.id) ? [] : own(open).length
        ? [pageOf(open) && { label: t("Configure"), run: () => setQr({ name: open.name, url: pageOf(open)! }) }, { label: t("Uninstall"), run: () => void work(open.id, async () => { for (const addon of own(open)) await removeAddon(addon); toast(t("Removed %1$s", open.name), "success"); }) }]
        : open.required ? [pageOf(open) && { label: t("Configure"), run: () => setQr({ name: open.name, url: pageOf(open)! }) }]
          : [{ label: t("Install"), run: () => void install(open) }, pageOf(open) && { label: t("Configure"), run: () => setQr({ name: open.name, url: pageOf(open)! }) }]), { label: t("Close"), run: () => {} }]}>
      <div className="addon-head"><span><AddonLogo logo={open.logo} size={48} /></span><div className="grow"><h2>{open.name}</h2><small>{[open.version && `v${open.version}`, open.types.map(typeName).join(", ")].filter(Boolean).join(" · ")}</small></div>{busy.includes(open.id) && <Spinner ring size={24} />}</div>
      {open.description && <p className="is-main">{open.description}</p>}
      {open.required && !own(open).length && <p className="is-warn">{t("This add-on has to be set up before it works. Open Configure, choose your settings, then tap Install on its page.")}</p>}
      <div className="addon-link"><Icon name="contentCopy" size={16} /><span>{open.url}</span></div>
      <small>{t("Community add-ons are made by third parties, not by ARVIO. Only install add-ons you trust.")}</small>
    </AddonWindow>}
    {asked && <AddonWindow onClose={() => setAsked(null)} options={[{ label: t("Replace installed"), run: () => void work(addonManifestId(asked), () => installAddon(asked, { mode: "replace" })) }, { label: t("Keep both"), run: () => void work(addonManifestId(asked), () => installAddon(asked, { mode: "keep-both" })) }, { label: t("Cancel"), run: () => {} }]}>
      <h2>{t("%1$s is already installed", asked.name)}</h2>
      <div className="addon-card"><AddonLogo logo={asked.logo} size={36} /><div className="grow"><b>{asked.name}</b><small>{asked.manifestUrl}</small></div></div>
      <p>{t("This link has different settings. Replace the installed one, or keep both?")}</p>
    </AddonWindow>}
    {qr && <AddonQr {...qr} onClose={() => setQr(null)} />}
  </Overlay>;
}

/** The settings of an add-on are on its own page: a phone opens it with this code. */
export function AddonQr({ name, url, onClose }: { name: string; url: string; onClose: () => void }) {
  const t = useT();
  return <AddonWindow className="is-qr" onClose={onClose} options={[{ label: t("Close"), run: () => {} }]}>
    <h2>{t("Configure %1$s", name)}</h2>
    <div className="addon-qr"><Qr text={url} /></div>
    <small className="is-link">{url}</small>
    <p>{t("Scan with your phone, change the settings there and tap Install in ARVIO on your phone. Then choose Refresh add-ons here.")}</p>
  </AddonWindow>;
}
function AddonWindow({ children, options, wide, className = "", onClose }: { children: ReactNode; options: Array<{ label: string; run: () => void } | null | false | "">; wide?: boolean; className?: string; onClose: () => void }) {
  return <Overlay onClose={onClose} className="scrim" level={13} onKey={({ key }) => key === "left" || key === "right"}>
    <div className={`addon-window ${wide ? "is-wide" : ""} ${className}`} data-scroll="y" data-group="" data-lock="all">{children}
      <div className="addon-options">{(options.filter(Boolean) as Array<{ label: string; run: () => void }>).map((option, index) => <F key={option.label} className="addon-option" auto={index === 0} onOk={() => { onClose(); option.run(); }}>{option.label}</F>)}</div>
    </div>
  </Overlay>;
}

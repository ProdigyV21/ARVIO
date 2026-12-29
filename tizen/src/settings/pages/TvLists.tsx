// The TV lists of a profile: playlists, Xtream logins and portals, how each is doing and what can
// be done with it (Android's IptvSettingsPage.kt, TvListState.kt, SourceMenuHost.kt).
import { useEffect, useMemo, useState } from "react";
import { iptvPlaylistSignature, xtreamInfoFromUrl } from "@/lib/iptv";
import { playlistGroups } from "@/lib/iptvGroups";
import { MAX_STALKER_PORTALS, nextStalkerPortalId, referencedStalkerPortalIds, stalkerPortalsOf, stalkerPortalsPatch, stalkerSourceSignature } from "@/lib/stalkerPortals";
import { useAppPick } from "@/lib/store";
import type { IptvPlaylistEntry, StalkerPortalEntry } from "@/lib/types";
import { usePrefs, useProfileId, writePrefs } from "~/data/prefs";
import { focusElement, Keys } from "~/ui/focus";
import { Icon, timeText, useClockFormat, useDate, useT } from "~/ui/kit";
import { usePage } from "~/ui/nav";
import { toast } from "~/ui/Toast";
import { settingRow, useHeld } from "../held";
import { ChannelGroups } from "../lists/ChannelGroups";
import { ListSetup } from "../lists/ListSetup";
import { hostOf, useAccounts, useStatuses } from "../lists/status";
import { Above, Single, SourceRow, type State } from "../rows";
import { ConfirmRemove, SourceMenu } from "../SourceMenu";
import type { PageProps } from "./index";

interface TvList { id: string; name: string; portal: StalkerPortalEntry | null; list: IptvPlaylistEntry | null; enabled: boolean; host: string }
const LONG = { day: "numeric", month: "long", year: "numeric" } as const, SOON = 14 * 86_400_000;
const idOf = (list: TvList) => list.id;

export function TvListsPage({ placed, work }: PageProps) {
  const t = useT(), date = useDate(), clock = useClockFormat(), prefs = usePrefs(), profile = useProfileId();
  const { settings, updateSettings, iptvSnapshot, refreshIptv, busy } = useAppPick("settings", "updateSettings", "iptvSnapshot", "refreshIptv", "busy");
  const [, go] = usePage();
  const portals = useMemo(() => stalkerPortalsOf(settings), [settings.iptvStalkerPortals, settings.iptvStalkerUrl, settings.iptvStalkerMac]); // eslint-disable-line react-hooks/exhaustive-deps
  const lists = useMemo<TvList[]>(() => [
    ...settings.iptvPlaylists.map((list) => ({ id: list.id, name: list.name, list, portal: null, enabled: list.enabled, host: hostOf(list.m3uUrl) })),
    ...portals.map((portal) => ({ id: portal.id, name: portal.name, list: null, portal, enabled: portal.enabled !== false, host: hostOf(portal.portalUrl) }))
  ], [settings.iptvPlaylists, portals]);
  const statuses = useStatuses(profile ?? "", iptvSnapshot), accounts = useAccounts(settings);
  const refreshing = busy === "Loading TV";
  const [menu, setMenu] = useState<string | null>(null), [form, setForm] = useState<string | null>(null), [removing, setRemoving] = useState<string | null>(null), [groups, setGroups] = useState<string | null>(null);
  const { held, shown, hold, onKey } = useHeld(lists, idOf, (next) => updateSettings({ iptvPlaylists: next.flatMap(({ list }) => list ?? []), ...(portals.length ? stalkerPortalsPatch(next.flatMap(({ portal }) => portal ?? [])) : {}) }), (one, other) => Boolean(one.portal) === Boolean(other.portal));

  // Channels as they are now, for the numbers here and the groups behind a list.
  const signature = iptvPlaylistSignature(settings.iptvPlaylists) + stalkerSourceSignature(settings);
  useEffect(() => { if (lists.some((list) => list.enabled) && iptvSnapshot.signature !== signature) void refreshIptv({ quiet: true }); }, [signature]); // eslint-disable-line react-hooks/exhaustive-deps

  const save = (list: IptvPlaylistEntry | null, portal: StalkerPortalEntry | null) => {
    if (list) updateSettings({ iptvPlaylists: settings.iptvPlaylists.some((item) => item.id === list.id) ? settings.iptvPlaylists.map((item) => item.id === list.id ? list : item) : [...settings.iptvPlaylists, list] });
    else if (portal) {
      if (!portal.id) {
        const id = nextStalkerPortalId(portals.map((item) => item.id), referencedStalkerPortalIds(settings));
        if (!id) { toast(t("Add up to 10 M3U / Xtream IPTV lists with names"), "error"); return; }
        portal.id = id;
      }
      const next = portals.some((item) => item.id === portal.id) ? portals.map((item) => item.id === portal.id ? portal : item) : [...portals, portal];
      updateSettings(stalkerPortalsPatch(next.slice(0, MAX_STALKER_PORTALS)));
    }
  };
  const change = (list: TvList, patch: Partial<IptvPlaylistEntry>) => list.list ? save({ ...list.list, ...patch }, null) : save(null, { ...list.portal!, ...patch } as StalkerPortalEntry);
  const remove = (list: TvList) => list.list ? updateSettings({ iptvPlaylists: settings.iptvPlaylists.filter((item) => item.id !== list.id) }) : updateSettings(stalkerPortalsPatch(portals.filter((item) => item.id !== list.id)));

  const stateOf = (list: TvList): State => {
    const status = statuses[`${profile ?? ""}|${list.id}`], account = accounts[list.id], channels = (status?.channels ?? 0).toLocaleString();
    const old = status?.channels ? t("The %1$s channels from before are still shown", channels) : undefined;
    if (!list.enabled) return { tone: "off", text: t("Switched off") };
    if (refreshing) return { tone: "busy", text: t("Refreshing now") };
    if (account?.ended) return { tone: "attention", text: t("The subscription has ended") };
    if (status?.problem) return { tone: "attention", text: t(status.problem === "no_channels" ? "Sent no channels at the last refresh" : "Did not answer at the last refresh"), note: old };
    if (!status?.at) return { tone: "off", text: list.host || t("Not refreshed yet") };
    const today = new Date(status.at).toDateString() === new Date().toDateString();
    return { tone: "good", text: today ? t("%1$s channels, refreshed today at %2$s", channels, timeText(status.at, clock)) : t("%1$s channels, refreshed on %2$s", channels, date(status.at)), note: account?.until && account.until - Date.now() < SOON ? t("The subscription ends on %1$s", date(account.until, LONG)) : undefined };
  };
  const detailOf = (list: TvList) => {
    const account = accounts[list.id];
    return [list.host, account?.until && account.until > Date.now() && t("valid until %1$s", date(account.until, LONG)), account?.streams && (account.streams === 1 ? t("1 stream at once") : t("%1$s streams at once", account.streams.toLocaleString()))].filter(Boolean).join(", ");
  };
  const chosen = lists.find((list) => list.id === menu), editing = lists.find((list) => list.id === form), leaving = lists.find((list) => list.id === removing);
  const counts = useMemo(() => {
    if (!menu) return "";
    const all = playlistGroups(iptvSnapshot.allChannels ?? iptvSnapshot.channels, menu, []), hidden = new Set(settings.hiddenGroupIds ?? []);
    return all.length ? t("%1$s of %2$s", all.filter((group) => !hidden.has(group.key)).length.toLocaleString(), all.length.toLocaleString()) : "";
  }, [menu, iptvSnapshot, settings.hiddenGroupIds, t]);
  const option = (id: number) => placed.find((setting) => setting.id === id)!;
  const order = option(410), onHome = option(411), startLast = option(412);
  const problem = iptvSnapshot.playlistErrors?.length && !iptvSnapshot.channels.length ? t("Did not answer at the last refresh") : null;

  if (groups) return <ChannelGroups listId={groups} onBack={() => { const id = groups; setGroups(null); window.setTimeout(() => focusElement(settingRow(id)), 0); }} />;
  return <Keys className="set-singles" onKey={onKey}>
    <Single id="add" icon="add" title={t("Add a TV list")} about={t("With what your TV provider gave you")} onOk={() => setForm("new")} value="" />
    {shown.map((list) => <SourceRow key={list.id} id={list.id} name={list.name} icon={<Icon name="liveTv" size={22} />} state={stateOf(list)} held={held === list.id} onOk={() => setMenu(list.id)} />)}
    <p className="set-caption is-large">{t("For all lists")}</p>
    <Single id={410} icon="list" title={order.title} about={order.about} value={order.value} onOk={() => work(order)} />
    <Single id={411} icon="star" title={onHome.title} about={onHome.about} on={onHome.on} onOk={() => work(onHome)} />
    <Single id="refresh" icon="refresh" title={t("Refresh all lists")} about={refreshing ? t("Refreshing channels and EPG...") : problem ?? t("Loads the channels and the guide again")} onOk={() => { if (!refreshing) void refreshIptv({ fresh: true }); }} />
    <Single id={412} icon="tune" title={t("More TV options")} about={t("Films in search, start channel, logos and double channels")} value="" onOk={() => setMenu("all")} />
    <Above>
      {chosen && <SourceMenu title={chosen.name} state={stateOf(chosen)} detail={detailOf(chosen)} onClose={() => setMenu(null)} groups={[
        [{ icon: "visibility", title: t("Show this list"), on: chosen.enabled, run: () => change(chosen, { enabled: !chosen.enabled }) },
          { icon: "list", title: t("Channel groups"), value: counts, opens: true, leaves: true, run: () => setGroups(chosen.id) },
          chosen.list && xtreamInfoFromUrl(chosen.list.m3uUrl) && { icon: "movie", title: t("Films and series"), on: chosen.list.importVod !== false || chosen.list.importSeries !== false, run: () => { const on = chosen.list!.importVod !== false || chosen.list!.importSeries !== false; change(chosen, { importVod: !on, importSeries: !on }); } }],
        [{ icon: "refresh", title: t("Refresh now"), off: !chosen.enabled || refreshing, run: () => void refreshIptv({ fresh: true }) },
          { icon: "edit", title: t("Change login or address"), about: t("Also the name, guide and backup address"), opens: true, leaves: true, run: () => setForm(chosen.id) },
          lists.filter((list) => Boolean(list.portal) === Boolean(chosen.portal)).length > 1 && { icon: "swapVert", title: t("Move up or down"), leaves: true, run: () => hold(chosen.id) }],
        [{ icon: "del", title: t("Remove list"), danger: true, leaves: true, run: () => setRemoving(chosen.id) }]
      ]} />}
      {menu === "all" && <SourceMenu title={t("More TV options")} onClose={() => setMenu(null)} groups={[
        [{ icon: "search", title: t("IPTV VOD streams"), about: t("Include IPTV movies and shows when fetching streams"), on: prefs.listFilms, run: () => writePrefs(profile, { listFilms: !prefs.listFilms }) },
          { icon: "movie", title: t("TV guide Stream Now"), about: t("Show streaming options on matched TV guide events"), on: prefs.guideFilms, run: () => writePrefs(profile, { guideFilms: !prefs.guideFilms }) },
          { icon: "play", title: startLast.title, about: startLast.about, on: startLast.on, run: () => work(startLast) },
          { icon: "image", title: t("Fallback channel logos"), about: t("Use alternative artwork only when the provider logo is missing or fails to load."), on: prefs.spareLogos, run: () => writePrefs(profile, { spareLogos: !prefs.spareLogos }) },
          { icon: "callMerge", title: t("Combine channels from all sources"), about: t("A channel that several playlists carry shows once in All channels. Choose source switches between the copies"), on: prefs.mergeSources, run: () => writePrefs(profile, { mergeSources: !prefs.mergeSources }) }],
        [lists.length > 0 && { icon: "del", title: t("Remove all lists"), danger: true, leaves: true, run: () => setRemoving("all") }]
      ]} />}
      {form && <ListSetup list={editing?.list ?? null} portal={editing?.portal ?? null} usedNames={lists.filter((list) => list.id !== form).map((list) => list.name)} onSave={save} onGroups={setGroups} onWatch={() => go("tv")} onClose={() => setForm(null)} />}
      {leaving && <ConfirmRemove title={t("Remove %1$s?", leaving.name)} text={t("Its channels leave Live TV and its login is removed.")} onYes={() => { remove(leaving); focusElement(settingRow("add")); }} onClose={() => setRemoving(null)} />}
      {removing === "all" && <ConfirmRemove title={t("Remove all TV lists?")} text={t("All playlists and portals of this profile are removed, with their logins.")} onYes={() => { updateSettings({ iptvPlaylists: [], ...stalkerPortalsPatch([]) }); focusElement(settingRow("add")); }} onClose={() => setRemoving(null)} />}
    </Above>
  </Keys>;
}

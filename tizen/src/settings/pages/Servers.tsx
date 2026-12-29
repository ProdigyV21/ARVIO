// The servers at home of a profile (Android's HomeServerSettings.kt and its menu).
import { useEffect, useState } from "react";
import { findHomeServerProblems, testHomeServerConnection, withCurrentAddress, type HomeServerProblemReason } from "@/lib/homeserver";
import { isManagedId } from "@/lib/managedConfiguration";
import { useAppPick } from "@/lib/store";
import type { HomeServerConfig } from "@/lib/types";
import { focusElement } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import { toast } from "~/ui/Toast";
import { settingRow } from "../held";
import { hostOf } from "../lists/status";
import { Above, Single, SourceRow, type State } from "../rows";
import { ServerSetup } from "../servers/ServerSetup";
import { BRANDS, brandOf } from "../servers/signIn";
import { InputPage } from "../Setup";
import { ConfirmRemove, SourceMenu } from "../SourceMenu";

const PROBLEM: Record<HomeServerProblemReason, string> = { "sign-in": "You need to sign in again", unreachable: "Does not answer", refused: "This account is not let in" };
const SAID: Record<HomeServerProblemReason, string> = { "sign-in": "The sign-in for %1$s has expired. Connect it again in Settings.", unreachable: "ARVIO can't reach %1$s. Check that the server is on and that this device can connect to it.", refused: "%1$s refuses access. Check that your account on the server is allowed to use it." };

export function ServersPage() {
  const t = useT();
  const { settings, updateSettings } = useAppPick("settings", "updateSettings");
  const servers = settings.homeServers.filter((server) => !isManagedId(server.id)), managed = settings.homeServers.filter((server) => isManagedId(server.id));
  const [problems, setProblems] = useState<Map<string, HomeServerProblemReason> | null>(null), [checking, setChecking] = useState(false);
  const [menu, setMenu] = useState<string | null>(null), [form, setForm] = useState<string | null>(null), [removing, setRemoving] = useState<string | null>(null), [naming, setNaming] = useState<{ id: string; name: string } | null>(null);
  const put = (next: HomeServerConfig[]) => updateSettings({ homeServers: [...managed, ...next] });
  useEffect(() => {
    let live = true;
    void findHomeServerProblems(settings.homeServers).then((list) => { if (live) setProblems(new Map(list.map((item) => [item.serverId, item.reason]))); });
    return () => { live = false; };
  }, [settings.homeServers]);
  const save = (server: HomeServerConfig) => put(servers.some((item) => item.id === server.id) ? servers.map((item) => item.id === server.id ? server : item) : [...servers, server]);
  /** Asks each server again and takes over its libraries. */
  const check = async () => {
    setChecking(true);
    const found = new Map<string, HomeServerProblemReason>(), next = [...servers];
    await Promise.all(servers.map(async (server, at) => {
      const now = await withCurrentAddress(server), result = await testHomeServerConnection(now);
      if (!result.ok) found.set(server.id, /401|Authentication|unauthor/i.test(result.error ?? "") ? "sign-in" : /403|forbidden/i.test(result.error ?? "") ? "refused" : "unreachable");
      else if (result.connection?.collections) next[at] = { ...server, lastConnectedAt: Date.now(), collections: result.connection.collections.map((library) => ({ ...library, enabled: server.collections?.find((item) => item.id === library.id)?.enabled ?? library.enabled })) };
    }));
    put(next);
    setProblems(found);
    setChecking(false);
    const said = servers.filter((server) => found.has(server.id)).map((server) => t(SAID[found.get(server.id)!], server.name));
    toast(said.join("\n") || t("Home Server is reachable"), said.length ? "error" : "success");
  };
  const stateOf = (server: HomeServerConfig): State => {
    const count = server.collections?.filter((library) => library.enabled !== false).length ?? 0, problem = problems?.get(server.id);
    if (checking || !problems) return { tone: "busy", text: t("Checking") };
    return problem ? { tone: "attention", text: t(PROBLEM[problem]) } : { tone: "good", text: !count ? t("Works") : count === 1 ? t("Works, 1 library") : t("Works, %1$d libraries", count) };
  };
  const chosen = servers.find((server) => server.id === menu), leaving = servers.find((server) => server.id === removing);
  return <div className="set-singles">
    <Single id="add" icon="add" title={t("Add a home server")} about={t("Plex, Jellyfin, Emby or Silo")} value="" onOk={() => setForm("new")} />
    {servers.map((server) => <SourceRow key={server.id} id={server.id} name={server.name || server.url} icon={<Icon name="dns" size={22} />} state={stateOf(server)} onOk={() => setMenu(server.id)} />)}
    <Above>
      {chosen && <SourceMenu title={chosen.name || chosen.url} state={stateOf(chosen)} detail={[BRANDS[brandOf(chosen)], chosen.userName, hostOf(chosen.url) !== chosen.name && hostOf(chosen.url)].filter(Boolean).join(", ")} onClose={() => setMenu(null)} groups={[
        [{ icon: "refresh", title: t("Check now"), about: t("Also finds new libraries"), off: checking || !problems, run: () => void check() },
          { icon: "vpnKey", title: t("Sign in again or change address"), opens: true, leaves: true, run: () => setForm(chosen.id) },
          { icon: "edit", title: t("Rename"), opens: true, leaves: true, run: () => setNaming({ id: chosen.id, name: chosen.name }) }],
        [{ icon: "del", title: t("Remove server"), danger: true, leaves: true, run: () => setRemoving(chosen.id) }]
      ]} />}
      {form && <ServerSetup server={servers.find((server) => server.id === form) ?? null} onSave={save} onClose={() => setForm(null)} />}
      {naming && <InputPage title={t("What should this server be called?")} fields={[{ id: "name", label: t("Name"), value: naming.name, onChange: (name) => setNaming({ ...naming, name }) }]} onClose={() => setNaming(null)}
        onSave={() => { const server = servers.find((item) => item.id === naming.id); if (server && naming.name.trim()) save({ ...server, name: naming.name.trim() }); setNaming(null); }} />}
      {leaving && <ConfirmRemove title={t("Remove %1$s?", leaving.name)} text={t("Its films and series leave ARVIO. Nothing is deleted on the server itself.")} onClose={() => setRemoving(null)} onYes={() => { put(servers.filter((server) => server.id !== leaving.id)); toast(t("Home Server disconnected"), "info"); focusElement(settingRow("add")); }} />}
    </Above>
  </div>;
}

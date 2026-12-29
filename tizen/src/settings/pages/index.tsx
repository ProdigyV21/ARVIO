// The pages of Settings that are more than rows, and the words beside their titles.
import { stalkerPortalsOf } from "@/lib/stalkerPortals";
import { useAppPick } from "@/lib/store";
import type { ReactNode } from "react";
import { useT } from "~/ui/kit";
import { count, rowGroups, type Placed, type Setting } from "../registry";
import { AccountsPage } from "./Accounts";
import { DevicePage } from "./Device";
import { AddonsPage } from "./Addons";
import { CatalogsPage } from "./Catalogs";
import { ServersPage } from "./Servers";
import { SourcesPage } from "./Sources";
import { TvListsPage } from "./TvLists";
import { PrivacyPage, UpdatesPage } from "./System";

export interface PageProps { rows: Map<number, Setting>; placed: Placed[]; work: (setting: Setting) => void; openPage: (page: string) => void }
const OWN: Record<string, (props: PageProps) => ReactNode> = {
  accounts: (props) => <AccountsPage {...props} />,
  iptv: (props) => <TvListsPage {...props} />,
  stremio: () => <AddonsPage />,
  catalogs: (props) => <CatalogsPage {...props} />,
  stream_integrations: () => <SourcesPage />,
  home_server: () => <ServersPage />,
  device: () => <DevicePage />,
  updates: () => <UpdatesPage />,
  privacy: () => <PrivacyPage />
};
export const useOwnPage = (page: string) => OWN[page] ?? null;

/** Whether there is something behind a door. */
export const hasPage = (page: string) => page in OWN || rowGroups(page, false).length > 0;

const compact = (value: number) => value >= 1_000_000 ? `${Math.floor(value / 1_000_000)}M` : value >= 1000 ? `${Math.floor(value / 1000)}k` : String(value);
export function usePills(page: string): string[] {
  const t = useT();
  const { settings, addons, auth, traktConnected, iptvSnapshot } = useAppPick("settings", "addons", "auth", "traktConnected", "iptvSnapshot");
  const cloud = t(auth ? "Cloud connected" : "Cloud off");
  switch (page) {
    case "iptv": return [count(settings.iptvPlaylists.length + stalkerPortalsOf(settings).length, "1 TV list", "%1$d TV lists", t), t("%1$s channels", compact(iptvSnapshot?.channels.length ?? 0)), t("Ready")].filter(Boolean).slice(0, 2);
    case "home_server": return [t("%1$d connected", settings.homeServers.length)];
    case "catalogs": return [t("%1$d catalogs", settings.catalogs.length), cloud];
    case "stremio": return [t("%1$d installed", addons.length)];
    case "accounts": return [cloud, t(traktConnected ? "Trakt connected" : "Trakt off")];
    case "stream_integrations": return [t(settings.streamSearchMode === "sequential" ? "One by one" : "All at once")];
    default: return [];
  }
}

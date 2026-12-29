// ARVIO comes without content, so a profile without any source is shown, once, where to add one
// (HomeGetStarted.kt). Never again after a choice, "Later", or once any source exists.
import { useEffect, useRef, useState } from "react";
import { loadStored, saveStored } from "@/lib/storage";
import { useAppPick } from "@/lib/store";
import type { InstalledAddon } from "@/lib/types";
import { F, Overlay } from "~/ui/focus";
import type { IconName } from "~/ui/icons";
import { Icon, useT } from "~/ui/kit";
import { nav } from "~/ui/nav";

// A signed-in user's sources arrive from the cloud shortly after the start: wait for them.
const SETTLE_MS = 4000;
const streams = (addon: InstalledAddon) => addon.enabled !== false && addon.resources.some((resource) => (typeof resource === "string" ? resource : resource.name) === "stream");
const OPTIONS: Array<{ icon: IconName; title: string; about: string; page: string }> = [
  { icon: "liveTv", title: "TV channels (IPTV)", about: "Add an M3U playlist, Xtream Codes login or Stalker portal", page: "iptv" },
  { icon: "extensionF", title: "Add-ons", about: "Install a streaming add-on from its link", page: "stremio" },
  { icon: "storage", title: "Home server", about: "Connect Plex, Jellyfin or Emby", page: "home_server" }
];

export function GetStarted() {
  const t = useT();
  const { activeProfile, addons, settings, setSection } = useAppPick("activeProfile", "addons", "settings", "setSection");
  const key = `arvio.tv.started.v1:${activeProfile?.id}`;
  const [shown, setShown] = useState(false);
  const has = addons.some(streams) || settings.iptvPlaylists.length > 0 || settings.homeServers.length > 0;
  const latest = useRef(has);
  latest.current = has;
  useEffect(() => {
    setShown(false);
    if (!activeProfile || activeProfile.isKidsProfile || loadStored(key, false)) return undefined;
    const timer = window.setTimeout(() => { if (latest.current) saveStored(key, true); else setShown(true); }, SETTLE_MS);
    return () => window.clearTimeout(timer);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, activeProfile?.isKidsProfile]);
  if (!shown) return null;
  const done = () => { setShown(false); saveStored(key, true); };
  return <Overlay onClose={done} className="dim">
    <div className="started">
      <h2>{t("Add a source to start watching")}</h2>
      <p>{t("ARVIO is a player: it comes without channels, films or series. Add your own source and everything plays right here.")}</p>
      {OPTIONS.map((option, index) => <F key={option.page} className="started-option" auto={index === 0} onOk={() => { done(); nav.aimSettings(option.page); setSection("settings"); }}>
        <Icon name={option.icon} size={26} /><span><b>{t(option.title)}</b><small>{t(option.about)}</small></span><Icon name="chevronRight" size={24} />
      </F>)}
      <p className="is-foot">{t("You can always change this later in Settings.")}</p>
      <F className="started-later" onOk={done}>{t("Later")}</F>
    </div>
  </Overlay>;
}

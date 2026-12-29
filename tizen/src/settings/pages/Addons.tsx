// The add-ons of the account (Android's AddonsSettings.kt and the menu of an add-on).
import { useState } from "react";
import { addonConfigureUrl } from "@/lib/addonInstall";
import { addonServesStreams } from "@/lib/sourceOrder";
import { refreshStaleAddons } from "@/lib/addons";
import { useAppPick } from "@/lib/store";
import type { InstalledAddon } from "@/lib/types";
import { focusElement } from "~/ui/focus";
import { useT } from "~/ui/kit";
import { toast } from "~/ui/Toast";
import { AddonForm } from "../addons/AddonForm";
import { AddonQr, Community } from "../addons/Community";
import { AddonLogo, addonState, needsSetup } from "../addons/logo";
import { settingRow } from "../held";
import { Above, Single, SourceRow } from "../rows";
import { ConfirmRemove, SourceMenu } from "../SourceMenu";

export function AddonsPage() {
  const t = useT();
  const { addons, settings, removeAddon, setAddonsState, updateSettings } = useAppPick("addons", "settings", "removeAddon", "setAddonsState", "updateSettings");
  const list = addons.filter((addon) => !addon.managedOrganizationId);
  const [menu, setMenu] = useState<string | null>(null), [form, setForm] = useState(false), [browse, setBrowse] = useState(false), [busy, setBusy] = useState(false);
  const [removing, setRemoving] = useState<InstalledAddon | null>(null), [setUp, setSetUp] = useState<InstalledAddon | null>(null);
  // Saved on the TV; the account follows by itself, so a failed upload is not a problem to show.
  const save = (next: InstalledAddon[]) => setAddonsState(next).catch((error: unknown) => { if (!(error instanceof Error && /saved on this device/.test(error.message))) toast(error instanceof Error ? error.message : "", "error"); });
  const toggle = (addon: InstalledAddon) => {
    const enabled = addon.enabled === false;
    if (addonServesStreams(addon)) updateSettings({ streamProviderEnabledMap: { ...settings.streamProviderEnabledMap, [`stremio:${addon.id}`]: enabled } });
    void save(list.map((item) => item.id === addon.id ? { ...item, enabled } : item));
  };
  const refresh = async () => {
    if (busy) return;
    setBusy(true);
    const on = list.filter((addon) => addon.enabled !== false).length, { addons: next, refreshed } = await refreshStaleAddons(list, 0);
    await save(next);
    if (on && !refreshed) toast(t("Failed to refresh add-ons"), "error"); else toast(t("%1$d add-ons refreshed, %2$d failed", refreshed, on - refreshed), refreshed < on ? "info" : "success");
    setBusy(false);
  };
  const chosen = list.find((addon) => addon.id === menu);
  return <div className="set-singles is-addons">
    <Single id="add" icon="add" title={t("Add an add-on")} about={t("With a link that you have")} value="" onOk={() => setForm(true)} />
    <Single id="community" icon="explore" title={t("Community add-ons")} about={t("Browse and install add-ons made by the Stremio community")} value="" onOk={() => setBrowse(true)} />
    <h3 className="set-caption is-large">{t(list.length ? "Your add-ons" : "No add-ons installed")}</h3>
    {list.map((addon) => <SourceRow key={addon.id} id={addon.id} name={addon.name} icon={<AddonLogo logo={addon.logo} size={30} />} state={addonState(addon, t)} onOk={() => setMenu(addon.id)} />)}
    <Single id="refresh" icon="refresh" title={t("Refresh add-ons")} about={t(busy ? "Pulling latest add-ons" : "Pull latest add-on changes for current profile")} onOk={() => void refresh()} />
    <Above>
      {chosen && <SourceMenu title={chosen.name} state={addonState(chosen, t)} onClose={() => setMenu(null)} groups={(() => {
        const locked = needsSetup(chosen) && chosen.enabled === false, page = addonConfigureUrl(chosen);
        const use = { icon: "extensionF" as const, title: t("Use this add-on"), on: chosen.enabled !== false, off: locked, run: () => toggle(chosen) };
        const own = page !== null && { icon: "settings" as const, title: t("Settings of this add-on"), about: locked ? t("Set it up first") : undefined, opens: true, leaves: true, run: () => setSetUp(chosen) };
        return [locked ? [own, use] : [use, own], [{ icon: "del" as const, title: t("Remove add-on"), danger: true, leaves: true, run: () => setRemoving(chosen) }]];
      })()} />}
      {form && <AddonForm onClose={() => setForm(false)} onSetUp={setSetUp} />}
      {browse && <Community onClose={() => setBrowse(false)} />}
      {setUp && addonConfigureUrl(setUp) && <AddonQr name={setUp.name} url={addonConfigureUrl(setUp)!} onClose={() => setSetUp(null)} />}
      {removing && <ConfirmRemove title={t("Remove %1$s?", removing.name)} text={t("What it brought leaves ARVIO. You can add it again later.")} onClose={() => setRemoving(null)} onYes={() => { void removeAddon(removing).catch(() => {}); focusElement(settingRow("add")); }} />}
    </Above>
  </div>;
}

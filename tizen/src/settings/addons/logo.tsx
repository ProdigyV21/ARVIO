// The picture of an add-on, or a puzzle piece (Android's AddonLogo), and what it is doing now.
import { useState } from "react";
import type { InstalledAddon } from "@/lib/types";
import { Icon, useT } from "~/ui/kit";
import type { State } from "../rows";

export function AddonLogo({ logo, size }: { logo?: string | null; size: number }) {
  const [failed, setFailed] = useState("");
  return <span className="addon-logo" style={{ width: size * 2, height: size * 2 }}>{logo && failed !== logo ? <img src={logo} alt="" decoding="async" onError={() => setFailed(logo)} /> : <Icon name="extensionF" size={size * .7} />}</span>;
}
export const needsSetup = (addon: InstalledAddon) => (addon as { manifest?: { behaviorHints?: { configurationRequired?: boolean } } }).manifest?.behaviorHints?.configurationRequired === true;
export function addonState(addon: InstalledAddon, t: ReturnType<typeof useT>): State {
  const on = addon.enabled !== false;
  return on ? { tone: "good", text: addon.description?.trim() || t("Enabled") } : needsSetup(addon) ? { tone: "attention", text: t("Setup required") } : { tone: "off", text: t("Switched off") };
}

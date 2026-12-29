// Adding an add-on by its link in two steps (Android's AddonSetupForm).
import { useRef, useState } from "react";
import { AddonAlreadyInstalledError, addonCapabilities } from "@/lib/addonInstall";
import { installAddon as readAddon } from "@/lib/addons";
import { useAppPick } from "@/lib/store";
import type { InstalledAddon } from "@/lib/types";
import { useT } from "~/ui/kit";
import { Setup, type SetupPage } from "../Setup";
import { needsSetup } from "./logo";

type Problem = "missing" | "no-answer" | "not-an-addon";
export function AddonForm({ onClose, onSetUp }: { onClose: () => void; onSetUp: (addon: InstalledAddon) => void }) {
  const t = useT();
  const { installAddon } = useAppPick("installAddon");
  const [link, setLink] = useState(""), [problem, setProblem] = useState<Problem | null>(null), [checking, setChecking] = useState(false);
  const [there, setThere] = useState<InstalledAddon | null>(null), [added, setAdded] = useState<InstalledAddon | null>(null);
  const run = useRef(0);
  /** The add-on is kept on this TV even when the account could not be reached: that goes again later. */
  const install = async (addon: InstalledAddon, mode?: "replace" | "keep-both") => {
    try { setAdded(await installAddon(addon, mode ? { mode } : undefined)); }
    catch (error) {
      if (error instanceof AddonAlreadyInstalledError) { setThere(addon); return; }
      if (error instanceof Error && /saved on this device/.test(error.message)) setAdded(addon); else { setThere(null); setAdded(addon); }
    }
  };
  const check = async () => {
    if (!link.trim()) { setProblem("missing"); return; }
    const at = ++run.current;
    setChecking(true);
    setProblem(null);
    try {
      const typed = link.trim().replace(/^stremio:\/\//i, "https://");
      const addon = await readAddon(/^https?:\/\//i.test(typed) ? typed : `https://${typed}`);
      if (at !== run.current) return;
      if (!(addon as { manifest?: { id?: string } }).manifest?.id || addon.name === "Unnamed addon") setProblem("not-an-addon"); else await install(addon);
    } catch (error) {
      if (at !== run.current) return;
      const status = (error as { status?: number }).status;
      setProblem(status && status !== 429 && status < 500 || error instanceof SyntaxError ? "not-an-addon" : "no-answer");
    }
    if (at === run.current) setChecking(false);
  };
  const back = () => {
    if (added) onClose();
    else if (checking) { run.current++; setChecking(false); }
    else if (there) setThere(null);
    else onClose();
  };
  const label = t("Add an add-on"), setup = added && needsSetup(added) && added.enabled === false;
  const brings = added && addonCapabilities(added);
  const gives = brings ? [brings.streams && t("Sources"), brings.subtitles && t("Subtitles")].filter(Boolean).join(", ") : "";
  const page: SetupPage = added ? {
    id: "added", label, step: 1, steps: 2, mood: setup ? "problem" : "good", title: setup ? t("Set up %1$s first", added.name) : t("%1$s has been added", added.name),
    about: setup ? t("It only works after you choose your settings on its own page. Until then it stays switched off.") : added.description ?? "",
    facts: [...(gives ? [{ value: gives, label: t("What it brings") }] : []), ...(brings!.catalogs ? [{ value: String(brings!.catalogs), label: t("Rows for Home") }] : [])],
    buttons: [...(setup ? [{ id: "setup", text: t("Set up"), main: true, onOk: () => { onClose(); onSetUp(added); } }] : []), { id: "done", text: t("Done"), main: !setup, onOk: onClose }], firstFocus: setup ? "setup" : "done"
  } : checking ? { id: "checking", label, step: 0, steps: 2, mood: "busy", title: t("Looking for the add-on…"), buttons: [{ id: "cancel", text: t("Cancel"), onOk: back }] }
    : there ? {
      id: "there", label, step: 0, steps: 2, title: t("%1$s is already installed", there.name), about: t("This link has different settings. Replace the installed one, or keep both?"),
      buttons: [{ id: "replace", text: t("Replace installed"), main: true, onOk: () => void install(there, "replace") }, { id: "both", text: t("Keep both"), onOk: () => void install(there, "keep-both") }], firstFocus: "replace"
    } : {
      id: `link-${problem}`, label, step: 0, steps: 2, mood: problem ? "problem" : undefined,
      title: t(problem === "missing" ? "Something is still missing" : problem === "no-answer" ? "The server does not answer" : problem ? "There is no add-on at this link" : "What is the link?"),
      about: problem === "missing" ? t("Fill in: %1$s", t("Link of the add-on")) : t(problem === "no-answer" ? "Check the address for typing mistakes, or try again later." : problem ? "Check that you copied the whole link, up to manifest.json." : "Copy it from the add-on's page, under Install or Copy link. It mostly ends in manifest.json."),
      fields: [{ id: "link", label: t("Link of the add-on"), value: link, hint: "https://example.com/manifest.json", onChange: setLink }],
      buttons: [{ id: "check", text: t(problem && problem !== "missing" ? "Try again" : "Check and add"), main: true, onOk: () => void check() }], note: t("Only install add-ons you trust."), firstFocus: "link"
    };
  return <Setup page={page} onBack={back} />;
}

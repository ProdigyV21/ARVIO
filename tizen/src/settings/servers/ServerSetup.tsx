// Connecting a server at home, or signing in to it again (Android's ServerSetup.kt, ServerPages.kt).
import { useEffect, useRef, useState } from "react";
import type { HomeServerConfig } from "@/lib/types";
import { useStable, useT } from "~/ui/kit";
import { hostOf } from "../lists/status";
import { Setup, type SetupField, type SetupPage } from "../Setup";
import { askCode, BRANDS, brandOf, connect, useCode as claim, whyOf, type Brand, type Code, type Draft, type SignInError, type Why } from "./signIn";

type Part = "address" | "user" | "password" | "profile" | "pin";
const empty = (brand: Brand): Draft => ({ brand, address: "", user: "", password: "", profile: "", pin: "" });
const partsOf = (brand: Brand): Part[] => brand === "plex" ? ["address", "password"] : brand === "silo" ? ["address", "user", "password", "profile", "pin"] : ["address", "user", "password"];
const nameOf = (part: Part, brand: Brand) => ({ address: brand === "plex" ? "Server address (not required)" : "Server address", user: "Username", password: brand === "plex" ? "Plex token (instead of a code)" : "Password", profile: "Profile (if you have more than one)", pin: "PIN of the profile (if it has one)" })[part];
const lacking = (draft: Draft): Part[] => draft.brand === "plex" ? [] : (["address", "user"] as Part[]).filter((part) => !draft[part].trim());
const HINT: Record<Brand, string> = { plex: "http://192.168.1.20:32400", jellyfin: "http://192.168.1.20:8096", emby: "http://192.168.1.20:8096", silo: "https://silo.example.com" };
const problemText = (why: Why, brand: Brand, message: string, t: ReturnType<typeof useT>): [string, string] => {
  const texts: Record<Why, [string, string]> = {
    "no-codes": ["This server does not use codes", "Quick Connect is switched off there. Sign in with your username and password."],
    expired: ["The code was not used in time", "Ask for a new code and use it right away."],
    refused: ["The login was not accepted", brand === "plex" ? "Plex did not accept this token. Check it, or clear it and sign in with a code." : "The server answered, so the address is right. Check your username and password."],
    "no-answer": ["The server does not answer", "Check the address and whether the server is on. Away from home it needs an address that works outside your own network."],
    "not-a-server": ["This is not a %1$s server", brand === "silo" ? "The website may have another address. Ask the owner for the one for Jellyfin apps." : "Something else answered at this address. Check the number behind the colon, often 8096."],
    "not-allowed": ["Your account may not use this server", "The login is right, but the owner has to give this account access."],
    profile: ["Which profile do you use?", "This account has several profiles. Type the name exactly as it is on the server."],
    pin: ["This profile has a PIN", "Type the PIN you use for this profile on the server."],
    "is-plex": ["This is a Plex server", "Plex has no separate login for the server. Sign in with a code instead."],
    "nothing-shared": ["No films or series found", "You are signed in, but no server that can be reached has something for this account. Ask the owner to share a library."],
    other: ["That did not work", message]
  };
  return [t(texts[why][0], BRANDS[brand]), t(texts[why][1])];
};

export function ServerSetup({ server, onSave, onClose }: { server: HomeServerConfig | null; onSave: (server: HomeServerConfig) => void; onClose: () => void }) {
  const t = useT();
  const change = server !== null;
  const [draft, setDraft] = useState<Draft>(() => server ? { ...empty(brandOf(server)), address: server.url, user: server.type === "plex" ? "" : server.userName ?? server.username ?? "" } : empty("plex"));
  const [view, setView] = useState<"brand" | "fields" | "code" | "checking" | "found" | "name">(change ? "fields" : "brand");
  const [problem, setProblem] = useState<SignInError | null>(null), [missing, setMissing] = useState<Part[]>([]);
  const [code, setCode] = useState<Code | null>(null), [found, setFound] = useState<HomeServerConfig | null>(null), [name, setName] = useState("");
  const run = useRef(0);
  const label = t(change ? "Change home server" : "Add a home server"), { brand } = draft, plex = brand === "plex";

  const good = (connection: HomeServerConfig) => {
    const kept = { ...connection, id: server?.id ?? connection.id, enabled: server?.enabled ?? true, name: server?.name || connection.name, collections: connection.collections?.map((library) => ({ ...library, enabled: server?.collections?.find((item) => item.id === library.id)?.enabled ?? library.enabled })) };
    setFound(kept);
    setName(kept.name);
    setProblem(null);
    onSave(kept);
    setView("found");
  };
  const bad = (error: unknown) => {
    const why = whyOf(error);
    if (why.why === "profile" || why.why === "pin") setDraft((now) => ({ ...now, brand: "silo" }));
    if (why.why === "is-plex") setDraft((now) => ({ ...empty("plex"), address: now.address }));
    setProblem(why);
    setCode(null);
    setView("fields");
  };
  const withCode = useStable(async (from: Draft) => {
    if (from.brand !== "plex" && !from.address.trim()) { setMissing(["address"]); setProblem(null); setView("fields"); return; }
    const at = ++run.current;
    setProblem(null);
    setCode(null);
    setView("code");
    try {
      const asked = await askCode(from.brand, from.address);
      if (at !== run.current) return;
      setCode(asked);
      const until = Date.now() + Math.min(900, Math.max(60, asked.seconds)) * 1000;
      for (let failures = 0; Date.now() < until;) {
        await new Promise((done) => window.setTimeout(done, asked.every * 1000));
        if (at !== run.current) return;
        try { const connection = await claim(from.brand, asked, from.address); if (at !== run.current) return; if (connection) { good(connection); return; } }
        catch (error) { if (at !== run.current) return; if (whyOf(error).why === "nothing-shared" || ++failures >= 5) throw error; }
      }
      bad(Object.assign(whyOf(new Error()), { why: "expired" as Why }));
    } catch (error) { if (at === run.current) bad(error); }
  });
  useEffect(() => { if (server?.type === "plex") void withCode(draft); return () => { run.current++; }; }, []); // eslint-disable-line react-hooks/exhaustive-deps
  const check = async () => {
    if (lacking(draft).length) { setMissing(lacking(draft)); setProblem(null); return; }
    if (plex && !draft.password.trim()) { void withCode(draft); return; }
    const at = ++run.current;
    setView("checking");
    try { const connection = await connect(draft); if (at === run.current) good(connection); } catch (error) { if (at === run.current) bad(error); }
  };
  const choose = (next: Brand) => {
    const fresh = next === brand ? draft : empty(next);
    setDraft(fresh);
    setProblem(null);
    setMissing([]);
    if (next === "plex") void withCode(fresh); else setView("fields");
  };
  const finish = () => { if (found && name.trim() && name.trim() !== found.name) onSave({ ...found, name: name.trim() }); onClose(); };
  const back = () => {
    if (view === "checking" || view === "code") run.current++;
    if (view === "brand" || (view === "fields" && change) || (view === "code" && change)) onClose();
    else if (view === "found") finish();
    else setView(view === "name" ? "found" : view === "checking" ? "fields" : "brand");
  };

  const fieldsPage = (): SetupPage => {
    const parts = partsOf(brand), failed = problem !== null && !missing.length, why = problem?.why;
    const [title, about] = missing.length ? [t("Something is still missing"), t("Fill in: %1$s", missing.map((part) => t(nameOf(part, brand))).join(", "))]
      : problem ? problemText(problem.why, brand, problem.message, t)
        : plex ? [t("More options"), t("Only needed when Plex does not find your server by itself.")]
          : [t("Sign in to %1$s", BRANDS[brand]), t(brand === "silo" ? "Ask the owner for the address for Jellyfin apps. Profile and PIN are only needed when you have them." : "Use the address you open the server with in a browser, and your own login.")];
    return {
      id: `fields-${brand}-${why}-${missing[0]}`, label, step: 1, title, about, mood: failed || missing.length ? "problem" : undefined,
      fields: parts.map((part): SetupField => ({ id: part, label: t(nameOf(part, brand)), value: draft[part], hint: part === "address" ? HINT[brand] : "", hidden: (part === "password" || part === "pin") && why !== "refused", good: part === "address" && !plex && (why === "refused" || why === "profile" || why === "pin"), onChange: (value) => { setMissing([]); setDraft((now) => ({ ...now, [part]: value })); } })),
      buttons: [{ id: "check", text: t(plex && !draft.password.trim() ? "Sign in with a code" : failed ? "Try again" : change ? "Check and save" : "Check and add"), main: true, onOk: () => void check() },
        ...(brand === "jellyfin" ? [{ id: "code", text: t("Use Quick Connect"), onOk: () => void withCode(draft) }] : [])],
      note: failed ? "" : t("Use HTTPS where possible. HTTP server URLs are allowed for local networks but are not encrypted."),
      firstFocus: missing[0] ?? (plex && failed ? "check" : why === "refused" || why === "no-codes" ? "password" : why === "profile" || why === "pin" ? why : failed ? "address" : parts.find((part) => !draft[part].trim() || part === "password"))
    };
  };
  const cancel = { id: "cancel", text: t("Cancel"), onOk: back };
  const libraries = found?.collections?.filter((library) => library.enabled !== false).length ?? 0;
  const page: SetupPage = view === "brand" ? {
    id: "brand", label, step: 0, title: t("Which server do you have?"), about: t("Films and series from your own server appear in ARVIO."), firstFocus: brand,
    cards: (Object.keys(BRANDS) as Brand[]).map((item) => ({ id: item, icon: "dns" as const, title: BRANDS[item], about: t(item === "plex" ? "Sign in with a code. No address needed." : item === "silo" ? "Address and login from the owner." : "Address, username and password."), onOk: () => choose(item) }))
  } : view === "fields" ? fieldsPage() : view === "code" ? (code ? {
    id: "code", label, step: 1, title: t(plex ? "Sign in to Plex" : "Type this code in Jellyfin"),
    about: t(plex ? "Point your phone's camera at the code and sign in to Plex there. This page then continues by itself." : "On your phone or computer, open Jellyfin, go to your profile and choose Quick Connect."),
    facts: code.code.length <= 8 ? [{ value: code.code, label: t("Code") }] : [], waiting: t("Waiting for you to sign in"), code: code.url,
    buttons: [...(plex ? [{ id: "fields", text: t("More options"), onOk: () => { run.current++; setProblem(null); setView("fields"); } }] : []), cancel], firstFocus: "cancel"
  } : { id: "code-asked", label, step: 1, mood: "busy", title: t("Asking for a code…"), buttons: [cancel] })
    : view === "checking" ? { id: "checking", label, step: 1, mood: "busy", title: t("Signing in…"), about: t("ARVIO looks for the server and its films and series."), buttons: [cancel] }
      : view === "found" ? {
        id: "found", label, step: 2, mood: "good", title: t("Your server is connected"), about: t("Its libraries are in Library, and it is used as a source when you press Play."),
        facts: [{ value: BRANDS[found!.type === "jellyfin" && brand === "silo" ? "silo" : found!.type], label: hostOf(found!.url) }, ...(found!.userName ? [{ value: found!.userName, label: t("Account") }] : []), ...(libraries ? [{ value: libraries.toLocaleString(), label: t("Libraries") }] : [])],
        rows: [{ id: "name", title: t("Name"), value: name, onOk: () => setView("name") }], buttons: [{ id: "done", text: t("Done"), main: true, onOk: finish }], firstFocus: "done"
      } : { id: "name", label, step: 2, title: t("What should this server be called?"), fields: [{ id: "name", label: t("Name"), value: name, onChange: setName }], buttons: [{ id: "done", text: t("Done"), main: true, onOk: back }] };
  return <Setup page={page} onBack={back} />;
}

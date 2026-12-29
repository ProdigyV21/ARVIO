// The windows behind single rows: AI model and key, the Home banner, posters, qualities, storage.
import { useEffect, useRef, useState } from "react";
import { premiumAiOffered } from "@/lib/premiumAi";
import { useAppPick } from "@/lib/store";
import type { AppSettings, QualityFilterConfig } from "@/lib/types";
import { usePrefs, useProfileId, writePrefs } from "~/data/prefs";
import { billboardConfig } from "~/home/Billboard";
import { MusicSources } from "~/music/Sources";
import { SourcesDialog, TopicsDialog } from "~/news/Dialogs";
import { F, focusElement, Overlay } from "~/ui/focus";
import { Icon, useT } from "~/ui/kit";
import { Oled } from "~/ui/Oled";
import { MediaDialog } from "./pages/Device";
import { BANNER } from "./registry";
import { InputPage, Setup } from "./Setup";
import { StorageDialog } from "./Storage";

export function SettingDialog({ name, onClose }: { name: string; onClose: () => void }) {
  switch (name) {
    case "aiModel": return <AiModel onClose={onClose} />;
    case "aiKey": return <AiKey onClose={onClose} />;
    case "banner": return <Banner onClose={onClose} />;
    case "posters": return <Posters onClose={onClose} />;
    case "userAgent": return <UserAgent onClose={onClose} />;
    case "torrserver": return <TorrServer onClose={onClose} />;
    case "qualities": return <Qualities onClose={onClose} />;
    case "storage": return <StorageDialog onClose={onClose} />;
    case "compatibility": return <MediaDialog onClose={onClose} />;
    case "newsTopics": return <TopicsDialog onClose={onClose} />;
    case "newsSources": return <SourcesDialog onClose={onClose} />;
    case "musicSources": return <MusicSources onClose={onClose} />;
    default: return null;
  }
}

function AiModel({ onClose }: { onClose: () => void }) {
  const t = useT();
  const { settings, updateSettings } = useAppPick("settings", "updateSettings");
  const premium = premiumAiOffered() && settings.aiPremium;
  const now = premium ? "premium" : settings.aiSubtitleModel === "gemini" ? "gemini" : "groq";
  const models: Array<[string, string, string, Partial<AppSettings>]> = [
    ...(premiumAiOffered() ? [["premium", t("Included with ARVIO Premium"), t("No API key needed · For ARVIO Premium accounts"), { aiPremium: true }] as [string, string, string, Partial<AppSettings>]] : []),
    ["groq", "Groq – GPT-OSS 120B", t("Free tier: 30 RPM / 500K RPD"), { aiSubtitleModel: "groq", aiPremium: false }],
    ["gemini", "Google – Gemini 3.5 Flash Lite", t("Better quality · Requires a billing-enabled Google account"), { aiSubtitleModel: "gemini", aiPremium: false }]
  ];
  return <Overlay onClose={onClose} className="scrim"><div className="ai-window">
    <h2>{t("AI Model")}</h2><p>{t("Select the AI provider and model for subtitle translation")}</p>
    <div data-group="" data-lock="all">{models.map(([id, name, note, patch]) => <F key={id} className={`ai-model ${id === now ? "is-chosen" : ""}`} auto={id === now} onOk={() => { updateSettings(patch); onClose(); }}>
      <span className="grow"><b>{name}</b><small>{note}</small></span>{id === now && <Icon name="check" size={20} />}
    </F>)}</div>
  </div></Overlay>;
}

function AiKey({ onClose }: { onClose: () => void }) {
  const t = useT();
  const { settings, updateSettings } = useAppPick("settings", "updateSettings");
  const [key, setKey] = useState(settings.aiApiKey ?? "");
  const input = useRef<HTMLInputElement>(null), save = useRef<HTMLDivElement>(null);
  const gemini = settings.aiSubtitleModel === "gemini";
  useEffect(() => {
    const own = input.current!, timer = window.setTimeout(() => own.focus(), 200);
    const leave = (event: Event) => { const how = (event as CustomEvent<string>).detail; if (how === "ok" || how === "imeDone") window.setTimeout(() => focusElement(save.current), 0); };
    own.addEventListener("tv-leave", leave);
    return () => { window.clearTimeout(timer); own.removeEventListener("tv-leave", leave); };
  }, []);
  return <Overlay onClose={onClose} className="scrim"><div className="ai-window is-key">
    <h2>{t("API Key")}</h2><p>{t(gemini ? "Enter your Gemini API key" : "Enter your Groq API key")}</p>
    <F className="ai-field" auto onOk={() => input.current?.focus()}><input ref={input} value={key} placeholder={gemini ? "AIzaSy..." : "gsk_..."} spellCheck={false} autoComplete="off" tabIndex={-1} onChange={(event) => setKey(event.target.value)} /></F>
    <div className="ai-buttons" data-group=""><F className="ai-button" onOk={onClose}>{t("Cancel")}</F><F className="ai-button is-main" elementRef={save} onOk={() => { updateSettings({ aiApiKey: key.trim() }); onClose(); }}>{t("Save")}</F></div>
  </div></Overlay>;
}

function Banner({ onClose }: { onClose: () => void }) {
  const t = useT(), profile = useProfileId(), { homeBillboard } = usePrefs();
  const { order, on } = billboardConfig(homeBillboard);
  const keep = (next: string[], shown: Set<string>) => writePrefs(profile, { homeBillboard: next.map((kind) => shown.has(kind) ? kind : `-${kind}`).join(",") });
  const toggle = (kind: string) => { const shown = new Set<string>(on); if (!shown.delete(kind)) shown.add(kind); keep(order, shown); };
  const move = (index: number, by: number) => {
    const to = index + by;
    if (to < 0 || to >= order.length) return;
    const next = [...order];
    next.splice(to, 0, next.splice(index, 1)[0]);
    keep(next, new Set<string>(on));
    // The moved kind keeps the focus on the button that moved it.
    window.setTimeout(() => focusElement(document.querySelector<HTMLElement>(`[data-kind="${order[index]}"] .oled:nth-child(${by < 0 ? 2 : 3})`)), 0);
  };
  return <Overlay onClose={onClose} className="scrim"><div className="banner-window">
    <h2>{t("Home banner")}</h2><p>{t("Switch each kind on or off and set the order. Left and right on the banner browse through them.")}</p>
    {order.map((kind, index) => <div key={kind} className="banner-kind" data-kind={kind} data-group="">
      <Oled label={t(BANNER[kind])} chosen={on.has(kind)} trailing={on.has(kind) ? "checkO" : undefined} auto={index === 0} onOk={() => toggle(kind)} />
      <Oled label={t("Up")} icon="arrowUp" onOk={() => move(index, -1)} />
      <Oled label={t("Down")} icon="arrowDown" onOk={() => move(index, 1)} />
    </div>)}
    <div className="banner-end"><Oled label={t("Done")} chosen onOk={onClose} /></div>
  </div></Overlay>;
}

function Posters({ onClose }: { onClose: () => void }) {
  const t = useT(), profile = useProfileId(), { customPosterTemplate } = usePrefs();
  const [value, setValue] = useState(customPosterTemplate), [wrong, setWrong] = useState(false);
  const save = () => {
    const text = value.trim();
    if (text && !(/^https?:\/\//i.test(text) && /\{(id|tmdb|imdb)\}/i.test(text))) return setWrong(true);
    writePrefs(profile, { customPosterTemplate: text });
    onClose();
  };
  return <InputPage title={t("Custom posters")} about={t("Poster URL template. Placeholders: {type} (movie/series), {shape} (poster/landscape), {id} or {tmdb} (TMDB id), {imdb} (IMDb id), {tmdbtype} (movie/tv). TMDB artwork is used when a poster is missing. Leave blank to turn off.")}
    problem={wrong ? t("Enter an http(s) URL that contains {id}, {tmdb} or {imdb}.") : null} onSave={save} onClose={onClose}
    fields={[{ id: "field", label: t("Custom posters"), value, hint: "https://example.com/{type}/{shape}/{imdb}.jpg", onChange: (next) => { setValue(next); setWrong(false); } }]} />;
}

function UserAgent({ onClose }: { onClose: () => void }) {
  const t = useT();
  const { settings, updateSettings } = useAppPick("settings", "updateSettings");
  const [value, setValue] = useState(settings.customUserAgent ?? "");
  return <InputPage title={t("Custom User-Agent")} about={t("Leave blank to use ARVIO defaults. Custom values apply when a source does not provide its own User-Agent.")} onClose={onClose}
    onSave={() => { updateSettings({ customUserAgent: value.trim() }); onClose(); }} fields={[{ id: "field", label: t("Custom User-Agent"), value, hint: navigator.userAgent, onChange: setValue }]} />;
}

function TorrServer({ onClose }: { onClose: () => void }) {
  const t = useT();
  const { settings, updateSettings } = useAppPick("settings", "updateSettings");
  const [value, setValue] = useState(settings.torrServerBaseUrl ?? "");
  const save = () => {
    const text = value.trim().replace(/\/+$/, "");
    updateSettings({ torrServerBaseUrl: text && !/^https?:\/\//i.test(text) ? `http://${text}` : text });
    onClose();
  };
  return <InputPage title="TorrServer" about={t("Server address")} onClose={onClose} onSave={save} fields={[{ id: "field", label: t("Server address"), value, hint: "http://192.168.1.10:8090", onChange: setValue }]} />;
}

function Qualities({ onClose }: { onClose: () => void }) {
  const t = useT();
  const { settings, updateSettings } = useAppPick("settings", "updateSettings");
  const [draft, setDraft] = useState<QualityFilterConfig | null>(null), [wrong, setWrong] = useState(false);
  const filters = settings.qualityFilters ?? [], old = filters.find((filter) => filter.id === draft?.id);
  const keep = (next: QualityFilterConfig[]) => updateSettings({ qualityFilters: next, qualityFilterPreset: next.length ? "custom" : "off" });
  const close = () => { setDraft(null); setWrong(false); };
  const save = () => {
    const pattern = draft!.regexPattern.trim();
    try { if (!pattern) throw new Error(); new RegExp(pattern, "i"); } catch { return setWrong(true); }
    const next = { ...draft!, regexPattern: pattern, deviceName: draft!.deviceName.trim() || pattern };
    keep(old ? filters.map((filter) => filter.id === next.id ? next : filter) : [...filters, next]);
    close();
  };
  return <>
    <Setup onBack={onClose} page={{
      id: `filters-${filters.length}`, title: t("Hide qualities"), about: t(filters.length ? "Sources that match one of these filters are hidden on this device." : "No filters yet. A filter hides sources with a word you choose, such as CAM."),
      rows: filters.map((filter) => ({ id: filter.id, title: filter.deviceName || filter.regexPattern, value: t(filter.enabled ? "On" : "Off"), onOk: () => setDraft(filter) })),
      buttons: [{ id: "add", text: t("Add Filter"), main: !filters.length, onOk: () => setDraft({ id: `filter-${Date.now()}`, deviceName: "", regexPattern: "", enabled: true, createdAt: Date.now() }) }, { id: "done", text: t("Done"), main: filters.length > 0, onOk: onClose }]
    }} />
    {draft && <InputPage level={13} title={t(old ? "Edit Quality Filter" : "Add Quality Filter")} about={t("Sources with this text in their name are hidden. Put | between several words.")} problem={wrong ? t("This text can't be used as a filter") : null}
      fields={[{ id: "text", label: t("Text to hide"), value: draft.regexPattern, hint: "CAM|HDTS", onChange: (regexPattern) => { setDraft({ ...draft, regexPattern }); setWrong(false); } }, { id: "name", label: t("Name (optional)"), value: draft.deviceName, onChange: (deviceName) => setDraft({ ...draft, deviceName }) }]}
      switches={old ? [{ id: "on", title: t("Use this filter"), on: draft.enabled, onChange: (enabled) => setDraft({ ...draft, enabled }) }] : []}
      onRemove={old ? () => { keep(filters.filter((filter) => filter.id !== draft.id)); close(); } : undefined} onSave={save} onClose={close} />}
  </>;
}

// Which topics and outlets the News page shows (Android's NewsSettingsDialogs.kt). Settings opens
// the same two.
import { useMemo, useState } from "react";
import { useLanguage } from "@/lib/i18n";
import { readPrefs, usePrefs, useProfileId, writePrefs } from "~/data/prefs";
import { F, Overlay } from "~/ui/focus";
import { Icon, useAccent, useT } from "~/ui/kit";
import { Oled } from "~/ui/Oled";
import { TextModal } from "~/ui/TextModal";
import { probeFeed } from "./feeds";
import { addCustom, countries, decodeSelection, deviceCountry, encodeSelection, feedAt, INTERNATIONAL, presets, providersOf, removeCustom, toggleProvider, toggleTopic, TOPICS, type Provider, type Selection } from "./model";
import { TOPIC_NAMES } from "./parts";

export function useSelection(): [Selection, (change: (selection: Selection) => Selection) => void] {
  const profile = useProfileId(), { newsSourcesJson } = usePrefs();
  const selection = useMemo(() => decodeSelection(newsSourcesJson), [newsSourcesJson]);
  return [selection, (change) => writePrefs(profile, { newsSourcesJson: encodeSelection(change(decodeSelection(readPrefs(profile).newsSourcesJson))) })];
}

export function TopicsDialog({ onClose }: { onClose: () => void }) {
  const t = useT();
  const [{ topics }, change] = useSelection();
  return <Overlay onClose={onClose} className="dim"><div className="news-dialog">
    <h2>{t("Topics")}</h2><p>{t("Show every topic, or only the ones you pick. Feeds you added yourself always appear.")}</p>
    <div className="news-topics">
      <Oled label={t("All topics")} chosen={!topics.length} auto onOk={() => change((selection) => toggleTopic(selection, null))} />
      {TOPICS.map((topic) => { const on = topics.includes(topic); return <Oled key={topic} label={t(TOPIC_NAMES[topic])} chosen={on} trailing={on ? "checkO" : undefined} onOk={() => change((selection) => toggleTopic(selection, topic))} />; })}
    </div>
    <div className="news-dialog-end"><Oled label={t("Done")} chosen onOk={onClose} /></div>
  </div></Overlay>;
}

type Names = { of(code: string): string | undefined };
function names(language: string, type: "region" | "language"): Names {
  const known = type === "region" ? COUNTRIES : LANGUAGES;
  let display: Names | null = null;
  // The engine of 2021 TVs has only half of this: it gives the code back.
  try { display = new (Intl as unknown as { DisplayNames: new (locale: string, options: { type: string }) => Names }).DisplayNames(language, { type }); } catch { /* not there */ }
  return { of: (code) => { let name: string | undefined; try { name = display?.of(code); } catch { /* unknown code */ } return name && name !== code ? name : known[code] ?? code; } };
}
const COUNTRIES: Record<string, string> = { AE: "United Arab Emirates", AR: "Argentina", AT: "Austria", AU: "Australia", BD: "Bangladesh", BE: "Belgium", BG: "Bulgaria", BR: "Brazil", CA: "Canada", CH: "Switzerland", CL: "Chile", CN: "China", CO: "Colombia", CZ: "Czechia", DE: "Germany", DK: "Denmark", EE: "Estonia", EG: "Egypt", ES: "Spain", FI: "Finland", FR: "France", GB: "United Kingdom", GR: "Greece", HK: "Hong Kong", HR: "Croatia", HU: "Hungary", ID: "Indonesia", IE: "Ireland", IL: "Israel", IN: "India", IR: "Iran", IS: "Iceland", IT: "Italy", JP: "Japan", KE: "Kenya", KR: "South Korea", LT: "Lithuania", LV: "Latvia", MA: "Morocco", MX: "Mexico", MY: "Malaysia", NG: "Nigeria", NL: "Netherlands", NO: "Norway", NZ: "New Zealand", PE: "Peru", PH: "Philippines", PK: "Pakistan", PL: "Poland", PT: "Portugal", QA: "Qatar", RO: "Romania", RS: "Serbia", RU: "Russia", SA: "Saudi Arabia", SE: "Sweden", SG: "Singapore", SI: "Slovenia", SK: "Slovakia", TH: "Thailand", TR: "Türkiye", TW: "Taiwan", UA: "Ukraine", US: "United States", VE: "Venezuela", VN: "Vietnam", ZA: "South Africa" };
const LANGUAGES: Record<string, string> = { ar: "Arabic", bg: "Bulgarian", bn: "Bangla", cs: "Czech", da: "Danish", de: "German", el: "Greek", en: "English", es: "Spanish", et: "Estonian", fa: "Persian", fi: "Finnish", fr: "French", he: "Hebrew", hi: "Hindi", hr: "Croatian", hu: "Hungarian", id: "Indonesian", is: "Icelandic", it: "Italian", ja: "Japanese", ko: "Korean", lt: "Lithuanian", lv: "Latvian", ms: "Malay", nl: "Dutch", no: "Norwegian", nb: "Norwegian", pl: "Polish", pt: "Portuguese", "pt-BR": "Brazilian Portuguese", ro: "Romanian", ru: "Russian", sk: "Slovak", sl: "Slovenian", sr: "Serbian", sv: "Swedish", th: "Thai", tr: "Turkish", uk: "Ukrainian", ur: "Urdu", vi: "Vietnamese", zh: "Chinese" };

export function SourcesDialog({ onClose }: { onClose: () => void }) {
  const t = useT(), language = useLanguage(), accent = useAccent();
  const [selection, change] = useSelection();
  const [adding, setAdding] = useState(false);
  const [status, setStatus] = useState<"" | "checking" | "failed">("");
  const region = useMemo(() => names(language, "region"), [language]), spoken = useMemo(() => names(language, "language"), [language]);
  const country = (code: string) => code === INTERNATIONAL ? `🌐 ${t("International")}` : `${String.fromCodePoint(...Array.from(code, (letter) => 0x1f1e6 + letter.charCodeAt(0) - 65))} ${region.of(code) ?? code}`;
  // This country first, then international, the ones already followed, and the rest by name.
  const order = useMemo(() => {
    const followed = new Set(providersOf(selection).map((provider) => provider.country));
    const rest = countries.filter((code) => code !== deviceCountry && code !== INTERNATIONAL).sort((a, b) => Number(followed.has(b)) - Number(followed.has(a)) || (region.of(a) ?? a).localeCompare(region.of(b) ?? b));
    return [...(countries.includes(deviceCountry) ? [deviceCountry] : []), INTERNATIONAL, ...rest];
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [region]);
  const [filter, setFilter] = useState(countries.includes(deviceCountry) ? deviceCountry : "all");
  // An outlet that is switched off stays in the list, so that the cursor keeps its place.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  const before = useMemo(() => providersOf(selection), [filter]);
  const now = providersOf(selection);
  const rows: Array<Provider | string> = filter === "selected" ? [...before.filter((provider) => !provider.custom || selection.selected.includes(provider.id)), ...now.filter((provider) => !before.some((known) => known.id === provider.id))]
    : filter !== "all" ? presets.filter((provider) => provider.country === filter)
    : [...order.flatMap((code) => [code, ...presets.filter((provider) => provider.country === code)]), ...(selection.custom.length ? ["custom", ...selection.custom] : [])];
  const add = (address: string) => {
    if (!address.trim()) return;
    const provider = feedAt(address);
    if (!provider) { setStatus("failed"); return; }
    if (selection.custom.some((known) => known.url === provider.url)) { change((current) => addCustom(current, provider)); return; }
    // Kept only once it has been read; the feed's own title names it.
    setStatus("checking");
    probeFeed(provider).then((title) => { setStatus(""); change((current) => addCustom(current, title ? { ...provider, name: title.slice(0, 40) } : provider)); }, () => setStatus("failed"));
  };
  return <Overlay onClose={onClose} className="dim"><div className="news-dialog is-tall">
    <h2>{t("Sources")}</h2><p>{t("Pick the outlets shown on the News page, from any country. Tabs follow the order you pick them in.")}</p>
    <div className="news-filters" data-scroll="x" data-group="" data-keep="">
      <Oled compact label={t("Selected (%1$d)", selection.selected.length)} chosen={filter === "selected"} auto onOk={() => setFilter("selected")} />
      <Oled compact label={t("All countries")} chosen={filter === "all"} onOk={() => setFilter("all")} />
      {order.map((code) => <Oled key={code} compact label={country(code)} chosen={filter === code} onOk={() => setFilter(code)} />)}
    </div>
    <div className="news-outlets" data-scroll="y" data-edge="100" key={filter}>
      {!rows.length && <p>{t("No news sources yet")}</p>}
      {rows.map((row) => {
        if (typeof row === "string") return <h4 key={row}>{row === "custom" ? t("Your feed") : country(row)}</h4>;
        const place = selection.selected.indexOf(row.id) + 1;
        return <div key={row.id} className="news-outlet-line">
          <F className="news-outlet" style={{ ["--accent" as string]: accent }} onOk={() => change((current) => toggleProvider(current, row.id))}>
            <Icon name={place ? "checkCircleO" : "uncheckedO"} size={22} color={place ? accent : "rgba(255,255,255,.5)"} />
            <span className="grow"><b>{row.name}</b><small>{row.custom ? `${t("Your feed")} · ${row.url}` : [country(row.country), spoken.of(row.language) ?? row.language, ...TOPICS.filter((topic) => row.topics[topic]).slice(0, 4).map((topic) => t(TOPIC_NAMES[topic]))].join(" · ")}</small></span>
            {place > 0 && <i>#{place}</i>}
          </F>
          {row.custom && <Oled label={t("Remove")} onOk={() => change((current) => removeCustom(current, row.id))} />}
        </div>;
      })}
    </div>
    {status && <p className={`news-probe ${status === "failed" ? "is-failed" : ""}`}>{t(status === "failed" ? "That address is not a readable RSS or Atom feed" : "Checking feed…")}</p>}
    <div className="news-dialog-end"><Oled label={`+ ${t("Add RSS feed")}`} onOk={() => { setStatus(""); setAdding(true); }} /><Oled label={t("Done")} chosen onOk={onClose} /></div>
    {adding && <TextModal title={t("Add RSS feed")} hint="https://example.com/feed.xml" onDone={add} onClose={() => setAdding(false)} />}
  </div></Overlay>;
}

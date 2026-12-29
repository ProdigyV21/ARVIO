// Every setting of the TV pages once: its name, value, choices and what choosing does
// (Android's AssistantSettingsRegistry.kt and SettingsRowLayout.kt). The rows, the choice panel
// and "Find a setting" are all made from this list.
import { useEffect, useMemo, useState } from "react";
import { ACCENTS, ACCENT_NAMES } from "~/data/accents";
import languages from "@/lib/i18n/languages.json";
import { useLanguage } from "@/lib/i18n";
import { kidsLevelOf } from "@/lib/kids";
import { languageCode, TRACK_LANGUAGES } from "@/lib/languages";
import { navigationSectionVisible, withNavigationSectionVisible, type OptionalNavigationSection } from "@/lib/navigationVisibility";
import { premiumAiHours, premiumAiOffered, premiumAiUsage } from "@/lib/premiumAi";
import { stalkerPortalsOf } from "@/lib/stalkerPortals";
import { useAppPick } from "@/lib/store";
import { tvHomeStyleOf, withTvHomeStyle } from "@/lib/tvHomeStyle";
import type { AppSettings, TvHomeStyle } from "@/lib/types";
import { audioValue, MAX_SIZES, sizeName, SUB_COLORS, SUB_FONTS, subtitleValue } from "@/components/settings/settingChoices";
import { usePrefs, useProfileId, writePrefs, type Prefs } from "~/data/prefs";
import { billboardConfig } from "~/home/Billboard";
import { useT, type T } from "~/ui/kit";
import type { IconName } from "~/ui/icons";
import { useSelection } from "~/news/Dialogs";
import { providersOf } from "~/news/model";
import { TOPIC_NAMES } from "~/news/parts";
import { sourceNames, useMusicSources } from "~/music/Sources";

export interface Option { value: string; label: string; color?: string; about?: string }
export interface Setting {
  id: number;
  title: string;
  about: string;
  /** What the row says at its end: "" shows only the arrow, null nothing. */
  value: string | null;
  color?: string;
  /** A switch when set. */
  on?: boolean;
  options?: Option[];
  current?: string;
  set?: (value: string) => void;
  /** The page behind this row. */
  page?: string;
  /** Something of its own that opens: see Dialogs in Settings.tsx. */
  dialog?: string;
  dim?: boolean;
  /** Small print under the row. */
  note?: string;
  /** Other words people look for. */
  also?: string;
}
/** A setting that has no row in the lists below, with the page it is on. */
export interface Placed extends Setting { place: string }

const FULLY_TRANSLATED = new Set(["ar", "de", "en", "es", "fr", "he", "it", "nl", "pl", "pt", "ru", "tr", "zh"]);
const OUTLINE: Record<string, string> = { Black: "#000000", Gray: "#4a4a4a", Blue: "#0d3b8c", Red: "#9b1111", Yellow: "#ffd400", White: "#ffffff" };
const LETTERS: Record<string, string> = { White: "#ffffff", Yellow: "#ffff00", Green: "#00ff00", Cyan: "#00ffff" };
export const HOME_STYLES: Array<[TvHomeStyle, string, string]> = [
  ["classic", "Classic", "TV: the focused title fills the screen, with the rows below it"],
  ["cards", "Cards", "TV: large “For you” banner (browse with left and right), focused card shows its description"],
  ["cards_hero", "Cards + hero", "TV: cards that open wide over a full-screen hero with genres, studio and ratings"]
];
export const BANNER: Record<string, string> = { continue: "Continue Watching", team: "Your team", news: "News", new_episode: "New episode", watchlist: "From your watchlist", popular: "Popular today" };

/** A language in the words of the app's own language. */
export function languageLabel(value: string, language: string, t: T): string {
  const code = languageCode(value);
  if (code) {
    try {
      const name = new (Intl as unknown as { DisplayNames: new (locale: string, options: { type: string }) => { of(code: string): string | undefined } }).DisplayNames(language, { type: "language" }).of(code === "pt-br" ? "pt-BR" : code);
      if (name && name.toLowerCase() !== code) return name.charAt(0).toUpperCase() + name.slice(1);
    } catch { /* the engine of 2021 TVs does not know this */ }
  }
  return t(value);
}
export const maskKey = (key: string, t: T) => {
  const text = key.trim();
  if (!text) return t("Not set");
  const maker = text.startsWith("gsk_") ? "Groq · " : text.startsWith("AIza") ? "Gemini · " : "";
  return `${maker}••••${text.length <= 4 ? "" : text.slice(-4)}`;
};
export const count = (number: number, one: string, many: string, t: T) => number === 0 ? "" : number === 1 ? t(one) : t(many, number);

/** What the AI allowance of Premium is at, in hours. */
function usePremiumHours(active: boolean) {
  const [hours, setHours] = useState<{ used: number; total: number } | null>(null);
  useEffect(() => {
    if (!active) return undefined;
    let live = true;
    void premiumAiUsage().then((usage) => { if (live && usage) setHours(premiumAiHours(usage)); });
    return () => { live = false; };
  }, [active]);
  return hours;
}

export function useSettings(): { rows: Map<number, Setting>; placed: Placed[]; kids: boolean } {
  const t = useT(), language = useLanguage();
  const { settings, updateSettings, activeProfile, addons } = useAppPick("settings", "updateSettings", "activeProfile", "addons");
  const profile = useProfileId(), prefs = usePrefs(), music = useMusicSources();
  const kids = Boolean(activeProfile && kidsLevelOf(activeProfile));
  const premium = premiumAiOffered() && settings.aiPremium;
  const hours = usePremiumHours(premium && settings.aiSubtitlesEnabled);
  const [selection] = useSelection();
  return useMemo(() => {
    const rows = new Map<number, Setting>(), placed: Placed[] = [];
    const patch = (change: Partial<AppSettings> & { comingUpOnHome?: boolean }) => updateSettings(change as Partial<AppSettings>);
    const keep = (change: Partial<Prefs>) => writePrefs(profile, change);
    const add = (setting: Setting) => { rows.set(setting.id, setting); };
    const toggle = (id: number, title: string, about: string, on: boolean, set: (on: boolean) => void, extra: Partial<Setting> = {}): Setting =>
      ({ id, title: t(title), about: about && t(about), value: null, on, set: (value) => set(value === "On"), ...extra });
    const onOff = (...args: Parameters<typeof toggle>) => add(toggle(...args));
    const pick = (id: number, title: string, about: string, options: Option[], current: string, set: (value: string) => void, extra: Partial<Setting> = {}): Setting => {
      const chosen = options.find((option) => option.value === current);
      return { id, title: t(title), about: about && t(about), options, current, value: chosen?.label ?? current, color: chosen?.color, set, ...extra };
    };
    const choice = (...args: Parameters<typeof pick>) => add(pick(...args));
    const open = (id: number, title: string, about: string, value: string | null, extra: Partial<Setting>) => add({ id, title: t(title), about: about && t(about), value, ...extra });
    const words = (list: string[]): Option[] => list.map((value) => ({ value, label: t(value) }));
    const spoken = (list: readonly string[], first: string[], current: string): Option[] => {
      const all = [...first, ...list];
      if (current && !all.includes(current)) all.splice(first.length, 0, current);
      return all.map((value) => ({ value, label: value === "Auto (Original)" || !languageCode(value) ? t(value) : languageLabel(value, language, t) }));
    };

    // ── Language and subtitles ──
    const app = settings.language || "en-US";
    choice(0, "App Language", "App text, titles, descriptions and metadata",
      languages.map(({ code, label }) => ({ value: code, label: FULLY_TRANSLATED.has(code.split("-")[0].toLowerCase()) ? label : t("%1$s · menus mostly in English", label) })),
      app, (value) => patch({ language: value }), { value: languages.find(({ code }) => code === app)?.label ?? app });
    const audio = audioValue(settings.audioLanguage);
    choice(3, "Default Audio", "Preferred audio track", spoken(TRACK_LANGUAGES, ["Auto (Original)", "None"], audio), audio, (value) => patch({ audioLanguage: value === "Auto (Original)" ? "" : value }));
    const second = settings.secondaryAudioLanguage ? audioValue(settings.secondaryAudioLanguage) : "Off";
    choice(65, "Secondary audio", "Used when your preferred audio language is not on the stream.", spoken(TRACK_LANGUAGES, ["Off"], second), second, (value) => patch({ secondaryAudioLanguage: value === "Off" ? "" : value }));
    const subtitle = subtitleValue(settings.defaultSubtitle), other = subtitleValue(settings.secondarySubtitle);
    choice(1, "Default Subtitle", "Auto-select subtitle language", spoken(TRACK_LANGUAGES, ["Off", "Forced"], subtitle), subtitle, (value) => patch({ defaultSubtitle: value === "Off" ? "" : value }));
    choice(2, "Secondary Subtitle Language", "Fallback subtitle language when primary is unavailable", spoken(TRACK_LANGUAGES, ["Off", "Forced"], other), other, (value) => patch({ secondarySubtitle: value === "Off" ? "" : value }));
    const line = prefs.secondLine ? subtitleValue(prefs.secondLine) : "Off";
    choice(74, "Subtitles in two languages", "Show a second language under the first, for example to learn it", spoken(TRACK_LANGUAGES, ["Off"], line), line, (value) => keep({ secondLine: value === "Off" ? "" : value }));
    onOff(9, "Filter Subtitles by Language", "Show only subtitles in your preferred language", settings.filterSubtitlesByLanguage, (on) => patch({ filterSubtitlesByLanguage: on }));
    onOff(45, "Forced Subtitles", "When the film is already in your subtitle language, only lines in another language are subtitled", settings.useForcedSubtitles, (on) => patch({ useForcedSubtitles: on }));
    onOff(38, "Auto Find Best Subtitle Match", "Auto-pick the best-synced subtitle from your add-ons", settings.aiFindBestMatch, (on) => patch({ aiFindBestMatch: on }));
    onOff(39, "Preload Subtitles", "Download your subtitles in the background so switching them is instant", settings.subtitlePreload, (on) => patch({ subtitlePreload: on }));
    onOff(8, "Stylized Subtitles", "Subtitles that come with their own colours and places keep them. Works with the System font.", settings.subtitleStylized, (on) => patch({ subtitleStylized: on }));
    choice(4, "Subtitle Size", "Text size for subtitles", words(["Small", "Medium", "Large", "Extra Large"]), sizeName(settings.subtitleSize || 100), (value) => { patch({ subtitleSize: { Small: 80, Medium: 100, Large: 140 }[value] ?? 170 }); keep({ subtitleSizePct: null }); });
    choice(5, "Subtitle Color", "Text color for subtitles", ["White", "Yellow", "Green", "Cyan"].map((value) => ({ value, label: t(value), color: LETTERS[value] })), settings.subtitleColorName, (value) => { const found = SUB_COLORS.find(([name]) => name === value)!; patch({ subtitleColorName: found[0], subtitleColor: found[2] }); });
    const places: Record<string, AppSettings["subtitleOffset"]> = { Bottom: "bottom", Low: "low", Medium: "medium", High: "high" };
    choice(6, "Subtitle Position", "Vertical position for subtitles", words(Object.keys(places)), Object.keys(places).find((name) => places[name] === settings.subtitleOffset) ?? "Bottom", (value) => { patch({ subtitleOffset: places[value] }); keep({ subtitleVerticalPct: null }); });
    const style = settings.subtitleStyle === "background" ? "Background" : settings.subtitleStyle === "outline" ? prefs.subtitleRegular ? "Regular" : "Bold" : "Normal";
    choice(7, "Subtitle Style", "Bold, Outline (regular text with an outline), Normal, or Background", ["Bold", "Regular", "Normal", "Background"].map((value) => ({ value, label: t(value === "Regular" ? "Outline" : value) })), style,
      (value) => { patch({ subtitleStyle: value === "Background" ? "background" : value === "Normal" ? "shadow" : "outline" }); keep({ subtitleRegular: value === "Regular" }); });
    choice(76, "Outline color", "Color of the outline around subtitle text (Bold and Outline styles)", Object.keys(OUTLINE).map((value) => ({ value, label: t(value), color: OUTLINE[value] })), prefs.subtitleOutline, (value) => keep({ subtitleOutline: value }));
    choice(42, "Subtitle Font", "Typeface used during playback. Bundled fonts override embedded ASS/SSA fonts so your choice is always visible.", SUB_FONTS.map((value) => ({ value, label: value === "System" ? t("System") : value })), settings.subtitleFont || "System", (value) => patch({ subtitleFont: value }));

    // ── AI subtitles ──
    onOff(28, "AI Subtitle Translation", "Translate subtitles in real time", settings.aiSubtitlesEnabled, (on) => patch({
      aiSubtitlesEnabled: on, ...(settings.aiSubtitleModel === "off" ? { aiSubtitleModel: "groq" } : {}), ...(on && premiumAiOffered() && !settings.aiApiKey ? { aiPremium: true } : {})
    }));
    open(29, "AI Model", "", premium ? t("Included with ARVIO Premium") : settings.aiSubtitleModel === "gemini" ? "Google - Gemini 3.5 Flash Lite" : "Groq - GPT-OSS 120B", {
      dialog: "aiModel",
      about: premium && hours ? t("%1$s of %2$s hours used this month", String(hours.used), String(hours.total)) : t("Select translation provider and model"),
      note: premium ? t("Movies, shows and live TV share this monthly allowance. Hours are based on average dialogue, and live TV uses them about %1$d times as fast. If you add your own API key, it takes over when the allowance runs out.", 5) : undefined
    });
    onOff(30, "Auto-Select AI Translation", "Automatically activate AI when any built in language is available", settings.aiAutoSelect, (on) => patch({ aiAutoSelect: on }));
    onOff(31, "Remove Hearing Impaired Text", "Strip [bracketed] hearing-impaired markers before translation", settings.removeHearingImpaired, (on) => patch({ removeHearingImpaired: on }));
    open(32, "API Key", "Enter your Groq, Gemini or Claude API key manually", maskKey(settings.aiApiKey ?? "", t), { dialog: "aiKey", also: "gemini groq openai" });

    // ── Playback ──
    onOff(10, "Play the next episode", "Starts by itself when an episode ends", settings.autoPlayNext, (on) => patch({ autoPlayNext: on }));
    onOff(11, "Choose the source for me", "Play starts the best source at once. Off: you choose a source yourself each time.", settings.autoPlaySingleSource, (on) => patch({ autoPlaySingleSource: on }));
    onOff(66, "Switch source automatically", "Tries the next source when one does not start or stops", prefs.autoSourceFailover, (on) => keep({ autoSourceFailover: on }));
    const steps = ["720p", "1080p", "4K", "Unlimited"], highest = settings.autoPlayMaxQuality ?? "Unlimited";
    const lowest: Array<[AppSettings["autoPlayMinQuality"], string]> = [["any", "Any"], ["hd", "720p"], ["fhd", "1080p"], ["4k", "4K"]];
    choice(12, "Lowest quality", "Used when ARVIO chooses the source", lowest.filter(([, name]) => name === "Any" || steps.indexOf(name) <= steps.indexOf(highest)).map(([value, name]) => ({ value, label: t(name) })), settings.autoPlayMinQuality, (value) => patch({ autoPlayMinQuality: value as AppSettings["autoPlayMinQuality"] }));
    choice(43, "Highest quality", "Used when ARVIO chooses the source", words(["Unlimited", "720p", "1080p", "4K"]), highest, (value) => {
      const min = lowest.find(([key]) => key === settings.autoPlayMinQuality)![1];
      patch({ autoPlayMaxQuality: value as AppSettings["autoPlayMaxQuality"], ...(min !== "Any" && steps.indexOf(min) > steps.indexOf(value) ? { autoPlayMinQuality: lowest.find(([, name]) => name === value)![0] } : {}) });
    });
    choice(44, "Largest file", "Used when ARVIO chooses the source", MAX_SIZES.map((size) => ({ value: String(size), label: size ? `${size} GB` : t("Unlimited") })), String(settings.autoPlayMaxSizeGb ?? 0), (value) => patch({ autoPlayMaxSizeGb: Number(value) }));
    const presets: Record<string, string> = { off: "OFF", "1080p-plus": "1080p+", "1080p-only": "1080p only", "720p-plus": "720p+", custom: "CUSTOM" };
    open(16, "Hide qualities", "Sources in the qualities you leave out are not shown on this device", presets[settings.qualityFilterPreset] === "OFF" ? t("Off") : presets[settings.qualityFilterPreset] === "CUSTOM" ? t("Custom") : t(presets[settings.qualityFilterPreset]), { dialog: "qualities" });
    onOff(13, "Trailer Auto-Play", "TV: automatically preview trailers on Home", settings.trailerAutoPlay, (on) => patch({ trailerAutoPlay: on }));
    onOff(14, "Trailer Sound", "TV: enable audio for Home trailer previews", settings.trailerSound, (on) => patch({ trailerSound: on }));
    choice(34, "Trailer Delay", "Seconds before trailer starts playing", [0, 1, 2, 3, 5].map((value) => ({ value: String(value), label: `${value}s` })), String(settings.trailerDelaySeconds), (value) => patch({ trailerDelaySeconds: Number(value) }));
    onOff(37, "Trailers In Cards", "TV: preview trailers in the expanded card instead of the hero", settings.trailerInCards, (on) => patch({ trailerInCards: on }));
    onOff(55, "Show add-on stream details", "Show add-on descriptions below source badges on TV. Focus a source to expand its details.", prefs.sourceDetails, (on) => keep({ sourceDetails: on }));
    onOff(78, "P2P torrents", "Play torrent sources (magnets, info hashes) through TorrServer (the configured URL, or a TorrServe app on 127.0.0.1:8090). Off: torrent sources are hidden and nothing P2P runs. Saved on this device.", prefs.torrents, (on) => keep({ torrents: on }), { also: "p2p torrent torrserver" });
    open(301, "TorrServer", "", settings.torrServerBaseUrl?.replace(/^https?:\/\//, "") || t("Not set"), { dialog: "torrserver", dim: !prefs.torrents, also: "p2p torrent torrserver" });
    const buffer = { also: "buffering" };
    choice(72, "Video buffer", "Loads further ahead. Helps with large files and slow sources, but uses more memory.", words(["Auto", "Large", "Maximum"]), prefs.vodBuffer, (value) => keep({ vodBuffer: value as Prefs["vodBuffer"] }), buffer);
    choice(73, "Live TV buffer", "Keeps more of a channel loaded, so it stutters less. Channels can start a little later.", words(["Auto", "Large"]), prefs.liveBuffer, (value) => keep({ liveBuffer: value as Prefs["liveBuffer"] }), buffer);
    open(60, "Playback compatibility", "Device capabilities and your last playback session.", "", { dialog: "compatibility" });
    open(79, "Storage", "See what ARVIO keeps on this device and clear it per part", "", { dialog: "storage" });

    // ── Home ──
    const home = tvHomeStyleOf(settings);
    choice(49, "Home style", "", HOME_STYLES.map(([value, name, about]) => ({ value, label: t(name), about: t(about) })), home, (value) => patch(withTvHomeStyle(value as TvHomeStyle)));
    const banner = billboardConfig(prefs.homeBillboard);
    open(77, "Home banner", "What the big banner on Home shows, and in which order", banner.order.filter((kind) => banner.on.has(kind)).map((kind) => t(BANNER[kind])).join(", ") || t("Off"), { dialog: "banner", dim: home !== "cards" });
    onOff(50, "Show watchlist on home", "Place your watchlist below Continue Watching.", settings.watchlistOnHome === true, (on) => patch({ watchlistOnHome: on }));
    onOff(59, "Coming Up on Home", "Show upcoming episodes from your Calendar.", (settings as { comingUpOnHome?: boolean }).comingUpOnHome === true, (on) => patch({ comingUpOnHome: on }));
    onOff(91, "Channel previews on Home", "Play a favorite channel while its card is selected. Turn this off if your TV subscription allows only one stream at a time.", prefs.channelPreviews, (on) => keep({ channelPreviews: on }));
    choice(17, "Card Layout", home === "classic" ? "Landscape or poster cards" : "The rows on Home keep the shape of your Home style", [{ value: "landscape", label: t("Wide") }, { value: "poster", label: t("Tall") }], settings.cardLayoutMode, (value) => patch({ cardLayoutMode: value as AppSettings["cardLayoutMode"] }));
    const host = prefs.customPosterTemplate.replace(/^.*?:\/\//, "").split("/")[0];
    open(88, "Custom posters", "Use your own poster service for title cards", !host ? t("Off") : host.length > 24 ? `${host.slice(0, 23)}…` : host, { dialog: "posters" });

    // ── Interface ──
    const accent = ACCENTS[settings.accentColor] ? settings.accentColor : "arctic";
    choice(24, "Accent Color", "Choose the accent color for focus rings, buttons, and selected items", ACCENT_NAMES.map(([value, name]) => ({ value, label: t(name), color: ACCENTS[value] })), accent, (value) => patch({ accentColor: value }));
    onOff(89, "Title colours", "Soft light behind the rows in the colour of the title you are on", prefs.titleColors, (on) => keep({ titleColors: on }));
    onOff(90, "Lite mode", "For slower TV boxes: no automatic trailers, zoom between pages or coloured light", prefs.liteMode, (on) => keep({ liteMode: on }));
    onOff(20, "OLED Black Background", "Use pure black app backgrounds for OLED screens", settings.oledBlack, (on) => patch({ oledBlack: on }));
    choice(21, "Clock Format", "Choose 12-hour or 24-hour time", [{ value: "24h", label: t("24-hour") }, { value: "12h", label: t("12-hour") }], settings.clockFormat, (value) => patch({ clockFormat: value as AppSettings["clockFormat"] }));
    onOff(23, "Spoiler Blur", "Blur unwatched episode cards to avoid spoilers", settings.spoilerBlur, (on) => patch({ spoilerBlur: on }));
    onOff(22, "Show Budget on Home", "Display the movie budget on the home hero banner", settings.showBudget, (on) => patch({ showBudget: on }));
    onOff(41, "Show Episode Ratings", "Display episode ratings as a visual row below the episode list", settings.showEpisodeRatings, (on) => patch({ showEpisodeRatings: on }));
    onOff(36, "Smoother Scrolling", "Rows glide along instead of jumping", settings.smoothScrolling, (on) => patch({ smoothScrolling: on }));
    choice(47, "Guide Rows", "Channel rows shown in the TV guide", [0, 6, 7, 8, 9, 10].map((value) => ({ value: String(value), label: value ? String(value) : t("Auto") })), String(settings.guideRowCount ?? 0), (value) => patch({ guideRowCount: Number(value) }));
    const shown = (section: string) => navigationSectionVisible(section, settings.hiddenNavigationSections);
    const tab = (id: number, title: string, section: string, about = "") => onOff(id, title, about, shown(section), (on) => patch({ hiddenNavigationSections: withNavigationSectionVisible(settings.hiddenNavigationSections, section as OptionalNavigationSection, on) }));
    tab(56, "Show Search", "search");
    tab(57, "Show Library", "watchlist");
    tab(58, "Show TV Player", "tv");
    tab(61, "Show News", "news");
    tab(68, "Show Music on TV", "music", "Shown in the menu of this profile");
    tab(69, "Show Music on phones and tablets", "music_phone", "Shown in the menu of this profile");
    open(70, "Music sources", "The add-ons and servers Music plays from", sourceNames(t, music), { dialog: "musicSources", also: "navidrome subsonic jellyfin audius" });
    open(62, "Topics", "Show every topic, or only the ones you pick. Feeds you added yourself always appear.", selection.topics.map((topic) => t(TOPIC_NAMES[topic])).join(", ") || t("All topics"), { dialog: "newsTopics" });
    open(63, "Sources", "Pick the outlets shown on the News page, from any country. Tabs follow the order you pick them in.", providersOf(selection).map((provider) => provider.name).join(", ") || t("No news sources yet"), { dialog: "newsSources" });

    // ── System ──
    onOff(26, "Show Loading Stats", "Display stream resolution progress", settings.showLoadingStats, (on) => patch({ showLoadingStats: on }));
    const agent = settings.customUserAgent || t("Default");
    open(35, "Custom User-Agent", "Leave blank to use ARVIO defaults. Custom values apply when a source does not provide its own User-Agent.", agent.length > 30 ? `${agent.slice(0, 30)}...` : agent, { dialog: "userAgent" });
    placed.push({ ...toggle(401, "Skip Profile Selection", "Auto-load last used profile after restart", settings.skipProfileSelection, (on) => patch({ skipProfileSelection: on })), place: "accounts" });

    // ── TV lists ──
    const list = (id: number, title: string, about: string, on: boolean, set: (on: boolean) => void) => placed.push({ ...toggle(id, title, about, on, set), place: "iptv" });
    placed.push({ ...pick(410, "Channel order", "Choose how channels are ordered within each group", [["provider", "Provider order"], ["number", "Channel number"], ["name", "Alphabetical (A-Z)"]].map(([value, name]) => ({ value, label: t(name) })), settings.iptvSortOrder ?? "provider", (value) => patch({ iptvSortOrder: value as AppSettings["iptvSortOrder"] })), place: "iptv" });
    list(411, "Favorite channels on Home", "Pin your starred IPTV channels to the top of the Home screen", settings.iptvFavoritesOnHome !== false, (on) => patch({ iptvFavoritesOnHome: on }));
    list(412, "Start in last channel", "Opening the app plays the channel you watched last, full screen", settings.iptvStartLastChannel === true, (on) => patch({ iptvStartLastChannel: on }));

    // ── Doors to other pages ──
    const lists = settings.iptvPlaylists.length + stalkerPortalsOf(settings).length, servers = settings.homeServers;
    const door = (id: number, page: string, value = "", also?: string) => { const { title, about } = PAGES[page]; open(id, title, about, value, { page, also }); };
    door(201, "iptv", count(lists, "1 TV list", "%1$d TV lists", t), "iptv m3u xtream stalker ministra portal epg mac playlist");
    door(202, "stremio", count(addons.length, "1 add-on", "%1$d add-ons", t), "stremio addon add-on manifest");
    door(203, "home_server", servers.length === 1 ? servers[0].name || t("Home Server") : count(servers.length, "", "%1$d home servers", t), "plex jellyfin emby silo server");
    door(207, "music", t(shown("music") ? "On" : "Off"));
    door(208, "stream_integrations");
    door(209, "catalogs", count(settings.catalogs.length, "1 row", "%1$d rows", t));
    open(210, PAGES.assistant.title, PAGES.assistant.about, "", { dialog: "assistant", also: "ai premium" });
    door(211, "ai_subtitles", t(settings.aiSubtitlesEnabled ? "On" : "Off"));
    door(212, "news", t(shown("news") ? "On" : "Off"));
    door(213, "device");
    door(214, "updates", process.env.ARVIO_TV_VERSION ?? "", "version");
    door(215, "privacy");
    door(216, "playback_more");
    door(217, "subtitles_more");
    door(218, "interface_more");
    return { rows, placed, kids };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [settings, prefs, music, profile, addons, kids, premium, hours, selection, language, t]);
}

export interface PageInfo { title: string; about: string; parent?: string; icon?: IconName }
export const PAGES: Record<string, PageInfo> = {
  accounts: { title: "Accounts", about: "Cloud sync, Trakt connection and account controls.", icon: "person" },
  sources: { title: "Sources", about: "", icon: "videoLibrary" },
  home: { title: "Home", about: "", icon: "homeF" },
  playback: { title: "Playback", about: "Autoplay, trailers, source quality, frame-rate matching and audio boost.", icon: "play" },
  language: { title: "Language & Subtitles", about: "App text and preferred audio track.", icon: "languageF" },
  appearance: { title: "Interface", about: "Layout, OLED mode, focus styling and hero metadata.", icon: "paletteF" },
  system: { title: "System", about: "", icon: "settingsF" },
  iptv: { title: "TV lists", about: "Channels from an M3U link, an Xtream account or a portal", parent: "sources" },
  stremio: { title: "Add-ons", about: "Manage third-party add-ons used for catalog and source discovery.", parent: "sources" },
  home_server: { title: "Home Server", about: "Connect personal media servers and use their libraries as sources.", parent: "sources" },
  stream_integrations: { title: "Source order", about: "Which sources are used, and which one is searched first", parent: "sources" },
  catalogs: { title: "Catalogs", about: "Discover, rename, order and remove home rows and list catalogs.", parent: "home" },
  assistant: { title: "Assistant", about: "Ask what to watch, make catalogs, arrange Live TV and change settings in your own words.", parent: "home" },
  playback_more: { title: "More options", about: "Buffers, Dolby Vision, storage and other things few people need to change", parent: "playback" },
  subtitles_more: { title: "More options", about: "How subtitles are found and matched", parent: "language" },
  ai_subtitles: { title: "AI Subtitles", about: "AI subtitle translation and cleanup options.", parent: "language" },
  interface_more: { title: "More options", about: "Scrolling, episode order and the screen layout", parent: "appearance" },
  news: { title: "News", about: "The News tab, its sources and topics", parent: "appearance" },
  music: { title: "Music", about: "The Music tab on TV and on phones and tablets, your music sources and the song cache", parent: "appearance" },
  device: { title: "Device & performance", about: "What this device is, the memory and storage it has left, how fast its internet is and what it can play.", parent: "system" },
  updates: { title: "App Update", about: "Check for sideload app updates or install a downloaded update.", parent: "system" },
  privacy: { title: "Privacy & Data", about: "Diagnostics sharing, privacy policy, and legal documentation", parent: "system" }
};
export const MENU = ["accounts", "sources", "home", "playback", "language", "appearance", "system"];

/** The rows of a page in their groups. What a Samsung TV cannot do is left out: a DNS of its own,
 *  louder sound, frame rate matching, seek pictures, Dolby Vision, recording and other players. */
export function rowGroups(page: string, kids: boolean): Array<{ title?: string; rows: number[] }> {
  const adult = (id: number) => kids ? [] : [id];
  switch (page) {
    case "sources": return [{ rows: [201, 202, 203, ...adult(207)] }, { rows: [208] }];
    case "home": return [{ rows: [209, ...adult(210)] }, { rows: [49, 77, 50, 59, ...adult(91), 17, 88] }];
    case "language": return [{ rows: [0] }, { title: "Audio", rows: [3, 65] }, { title: "Subtitles", rows: [1, 2, 74, 211] }, { title: "Subtitle look", rows: [4, 5, 6, 7, 76, 42] }, { rows: [217] }];
    case "subtitles_more": return [{ rows: [38, 39, 9, 45, 8] }];
    case "ai_subtitles": return [{ rows: [28, 29, 30, 31, 32] }];
    case "playback": return [{ title: "Autoplay", rows: [10, 11, 66, 12, 43, 44, 16] }, { title: "Trailers", rows: [13, 14, 34, 37] }, { rows: [216] }];
    case "playback_more": return [{ title: "Sources", rows: [55, 78, 301] }, { title: "Playback", rows: [72, 73, 60] }, { title: "Storage", rows: [79] }];
    case "appearance": return [{ title: "Look", rows: [24, 89, 20, 21] }, { title: "Details", rows: [23, 22, 41] }, { title: "Navigation", rows: [56, 57, ...adult(58), ...adult(212), ...adult(207)] }, { rows: [218] }];
    case "interface_more": return [{ rows: [36, 90, 47] }];
    case "news": return [{ rows: [61] }, { rows: [62, 63] }];
    case "music": return [{ rows: [68, 69] }, { rows: [70] }];
    case "system": return [{ rows: [214, 213, 215] }, { title: "Network", rows: [26, 35] }];
    default: return [];
  }
}
export const LOOK = [4, 5, 6, 7, 76, 42];

/** The web app's names of the same settings, which the assistant answers with. */
export const WEB_IDS: Record<string, number> = {
  "skip-profile-selection": 401, "autoplay-next": 10, "autoplay-single": 11, "autoplay-min-quality": 12, "autoplay-max-quality": 43, "autoplay-max-size": 44, "quality-filter": 16,
  "trailer-autoplay": 13, "trailer-sound": 14, "trailer-delay": 34, "trailer-in-cards": 37, "content-language": 0, "audio-language": 3, "secondary-audio-language": 65, "subtitle-language": 1, "secondary-subtitle": 2,
  "filter-subtitles": 9, "forced-subtitles": 45, "subtitle-size": 4, "subtitle-color": 5, "subtitle-style": 7, "subtitle-position": 6, "subtitle-font": 42, "subtitle-stylized": 8, "remove-sdh": 31, "subtitle-preload": 39,
  "ai-enabled": 28, "ai-key": 32, "ai-auto": 30, "ai-best-match": 38, "iptv-sort": 410, "iptv-favorites-home": 411, "iptv-start-last-channel": 412, "guide-rows": 47,
  accent: 24, oled: 20, "card-layout": 17, clock: 21, "home-style": 49, "watchlist-home": 50, "navigation-search": 56, "navigation-library": 57, "navigation-tv": 58, "navigation-music": 68, "spoiler-blur": 23,
  "show-budget": 22, "episode-ratings": 41, "loading-stats": 26, "user-agent": 35, torrserver: 301, "smooth-scrolling": 36
};
/** The page a row is on. */
export const pageOfRow = (id: number, kids: boolean) => Object.keys(PAGES).find((page) => rowGroups(page, kids).some((group) => group.rows.includes(id)));

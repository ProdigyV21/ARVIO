import type { AssistantSetting } from "@/lib/assistant";
import { ACCENTS, ACCENT_NAMES } from "@/lib/accents";
import { CONTENT_LANGUAGE_OPTIONS } from "@/lib/i18n/languageOptions";
import { trackLanguageName } from "@/lib/languages";
import { navigationSectionVisible, withNavigationSectionVisible, type OptionalNavigationSection } from "@/lib/navigationVisibility";
import { premiumAiOffered } from "@/lib/premiumAi";
import { tvHomeStyleOf, withTvHomeStyle } from "@/lib/tvHomeStyle";
import type { AppSettings, TvHomeStyle } from "@/lib/types";
import { MAX_SIZES, QUALITY_PRESETS, SUB_COLORS, SUB_FONTS, SUB_SIZES, WEB_COLORS, audioValue, languageOptions, qualityPresetFilters, sizeName, subtitleValue } from "./settingChoices";
import { SETTINGS_INDEX, type SettingsIndexEntry, type SettingsSectionId } from "./settingsIndex";

/**
 * Settings as the assistant knows them: every entry of the search index (settingsIndex.ts), with
 * its value and choices when it is a plain switch or list. The rest, such as logins, keys,
 * playlists and orders, it can only explain and open.
 */
interface Control {
  hint?: string;
  value: (settings: AppSettings) => string;
  options: Array<[string, string]> | ((settings: AppSettings) => Array<[string, string]>);
  /** Names of languages and fonts are shown as they are. */
  untranslated?: boolean;
  patch: (value: string, settings: AppSettings) => Partial<AppSettings>;
}

const ON_OFF: Array<[string, string]> = [["on", "On"], ["off", "Off"]];
type FieldOf<T> = { [K in keyof AppSettings]-?: NonNullable<AppSettings[K]> extends T ? K : never }[keyof AppSettings];

const toggle = (field: FieldOf<boolean>, hint?: string): Control => ({
  hint, options: ON_OFF, value: (settings) => settings[field] ? "on" : "off", patch: (value) => ({ [field]: value === "on" })
});
const list = (field: FieldOf<string>, options: Array<[string, string]>, hint?: string, fallback = ""): Control => ({
  hint, options, value: (settings) => settings[field] || fallback, patch: (value) => ({ [field]: value })
});
const numbers = (field: FieldOf<number>, options: Array<[string, string]>, hint?: string): Control => ({
  hint, options, value: (settings) => String(settings[field] ?? 0), patch: (value) => ({ [field]: Number(value) })
});
const tab = (section: OptionalNavigationSection): Control => ({
  options: ON_OFF,
  value: (settings) => navigationSectionVisible(section, settings.hiddenNavigationSections) ? "on" : "off",
  patch: (value, settings) => ({ hiddenNavigationSections: withNavigationSectionVisible(settings.hiddenNavigationSections, section, value === "on") })
});
const SUBTITLE_COLORS = [...SUB_COLORS, ...WEB_COLORS];

const CONTROLS: Record<string, Control> = {
  "skip-profile-selection": toggle("skipProfileSelection", "Open straight into the last profile used."),
  "autoplay-next": toggle("autoPlayNext"),
  "autoplay-single": toggle("autoPlaySingleSource", "Start playing straight away when only one source is found."),
  "autoplay-min-quality": list("autoPlayMinQuality", [["any", "Any"], ["hd", "720p"], ["fhd", "1080p"], ["4k", "4K"]], "Auto-play skips sources below this quality."),
  "autoplay-max-quality": list("autoPlayMaxQuality", [["Unlimited", "No limit"], ["720p", "720p"], ["1080p", "1080p"], ["4K", "4K"]],
    "Useful on a slow connection or a TV that struggles with 4K.", "Unlimited"),
  "autoplay-max-size": numbers("autoPlayMaxSizeGb", MAX_SIZES.map((gb) => [String(gb), gb === 0 ? "No limit" : `${gb} GB`])),
  "include-specials": toggle("includeSpecials", "Count season 0 episodes when moving to the next episode."),
  "search-mode": list("streamSearchMode", [["parallel", "Parallel"], ["sequential", "Sequential"]]),
  "quality-filter": {
    hint: "Hide low-quality and camera releases from the source list.",
    value: (settings) => settings.qualityFilterPreset,
    // Filters someone wrote themselves would be lost by picking a ready-made one.
    options: (settings) => settings.qualityFilterPreset === "custom" ? [] : QUALITY_PRESETS.filter(([id]) => id !== "custom"),
    patch: (value) => ({ qualityFilterPreset: value as AppSettings["qualityFilterPreset"], qualityFilters: qualityPresetFilters(value as AppSettings["qualityFilterPreset"]) })
  },
  "trailer-autoplay": toggle("trailerAutoPlay", "Automatically preview trailers on Home."),
  "trailer-sound": toggle("trailerSound"),
  "trailer-delay": numbers("trailerDelaySeconds", [["0", "0 s"], ["1", "1 s"], ["2", "2 s"], ["3", "3 s"], ["5", "5 s"]], "Seconds before the trailer starts playing."),
  "trailer-in-cards": toggle("trailerInCards", "Preview trailers in the expanded card instead of the hero."),

  "content-language": { ...list("language", CONTENT_LANGUAGE_OPTIONS, "Menus here and titles, descriptions and artwork from TMDB."), untranslated: true },
  "audio-language": {
    hint: "Preferred audio track. Original keeps the film's own language.",
    value: (settings) => audioValue(settings.audioLanguage),
    options: (settings) => languageOptions([["Auto (Original)", "Original"], ["None", "No preference"]], audioValue(settings.audioLanguage)),
    patch: (value) => ({ audioLanguage: value === "Auto (Original)" ? "" : value })
  },
  "secondary-audio-language": {
    hint: "Used when your audio language isn't on the stream.",
    value: (settings) => trackLanguageName(settings.secondaryAudioLanguage) || settings.secondaryAudioLanguage || "Off",
    options: languageOptions([["Off", "Off"]], ""),
    patch: (value) => ({ secondaryAudioLanguage: value === "Off" ? "" : value })
  },
  "subtitle-language": {
    hint: "Turned on automatically when available. Also the language AI subtitles translate into.",
    value: (settings) => subtitleValue(settings.defaultSubtitle),
    options: languageOptions([["Off", "Off"], ["Forced", "Forced only"]], ""),
    patch: (value) => ({ defaultSubtitle: value === "Off" ? "" : value })
  },
  "secondary-subtitle": {
    hint: "Used when the first isn't available.",
    value: (settings) => subtitleValue(settings.secondarySubtitle),
    options: languageOptions([["Off", "Off"]], ""),
    patch: (value) => ({ secondarySubtitle: value === "Off" ? "" : value })
  },
  "filter-subtitles": toggle("filterSubtitlesByLanguage", "Hide other languages in the subtitle picker."),
  "forced-subtitles": toggle("useForcedSubtitles", "Prefer forced subtitles when the audio matches the subtitle language; if there are none, show nothing."),

  "subtitle-size": {
    options: SUB_SIZES.map(([value, label]) => [value, label]),
    value: (settings) => sizeName(settings.subtitleSize || 100),
    patch: (value) => ({ subtitleSize: SUB_SIZES.find(([name]) => name === value)?.[2] ?? 100 })
  },
  "subtitle-color": {
    hint: "White, yellow, green and cyan also apply on your TV.",
    options: SUBTITLE_COLORS.map(([value, label]) => [value, label]),
    value: (settings) => settings.subtitleColorName,
    patch: (value) => {
      const color = SUBTITLE_COLORS.find(([name]) => name === value) ?? SUBTITLE_COLORS[0];
      return { subtitleColorName: color[0], subtitleColor: color[2] };
    }
  },
  "subtitle-style": {
    ...list("subtitleStyle", [["outline", "Bold outline"], ["shadow", "Normal"], ["background", "Background"]]),
    value: (settings) => settings.subtitleStyle === "raised" ? "shadow" : settings.subtitleStyle
  },
  "subtitle-position": list("subtitleOffset", [["bottom", "Bottom"], ["low", "Low"], ["medium", "Middle"], ["high", "Top"]]),
  "subtitle-font": { ...list("subtitleFont", SUB_FONTS.map((font) => [font, font]), undefined, "System"), untranslated: true },
  "subtitle-stylized": toggle("subtitleStylized"),
  "remove-sdh": toggle("removeHearingImpaired", "Strip [MUSIC], (sighs) and speaker names."),
  "subtitle-preload": toggle("subtitlePreload", "Wait for subtitles before starting the video so switching them is instant."),

  "ai-enabled": {
    ...toggle("aiSubtitlesEnabled", "Translate subtitles in real time using Groq or Gemini."),
    // The same as the switch on the page: a provider is chosen, and members start on what Premium includes.
    patch: (value, settings) => ({
      aiSubtitlesEnabled: value === "on",
      ...(settings.aiSubtitleModel === "off" ? { aiSubtitleModel: "groq" as const } : {}),
      ...(value === "on" && premiumAiOffered() && !settings.aiApiKey ? { aiPremium: true } : {})
    })
  },
  "ai-auto": toggle("aiAutoSelect", "Pick AI subtitles on their own when your language is missing. Otherwise choose AI from the subtitle menu."),
  "ai-best-match": toggle("aiFindBestMatch", "Auto-pick the best-synced subtitle from your addons."),

  "iptv-sort": list("iptvSortOrder", [["provider", "Provider order"], ["number", "Channel number"], ["name", "Alphabetical (A-Z)"]],
    "How channels are ordered inside a category. A manual order you set under Layout replaces it for that category.", "provider"),
  "iptv-favorites-home": { ...toggle("iptvFavoritesOnHome", "Pin your starred channels to the top of Home."), value: (settings) => settings.iptvFavoritesOnHome === false ? "off" : "on" },
  "iptv-start-last-channel": toggle("iptvStartLastChannel", "Opening the app plays the channel you watched last, full screen"),
  "guide-rows": numbers("guideRowCount", [["0", "Automatic"], ["6", "6"], ["7", "7"], ["8", "8"], ["9", "9"], ["10", "10"]], "Channel rows shown in the TV guide."),
  "telegram-on-click": toggle("telegramSearchOnClickOnly", "Avoids Telegram's search limit. Turn off to search Telegram automatically with the other sources."),

  accent: { ...list("accentColor", ACCENT_NAMES.map(([id, name]) => [id, name])), value: (settings) => ACCENTS[settings.accentColor] ? settings.accentColor : "arctic" },
  oled: toggle("oledBlack", "Saves power on OLED screens."),
  "card-layout": list("cardLayoutMode", [["landscape", "Wide"], ["poster", "Poster"]], "Individual rows can override this in Home rows."),
  clock: list("clockFormat", [["24h", "24-hour"], ["12h", "12-hour"]]),
  "home-style": {
    options: [["cards_hero", "Cards + hero"], ["cards", "Cards"], ["classic", "Classic"]],
    value: tvHomeStyleOf,
    patch: (value) => withTvHomeStyle(value as TvHomeStyle)
  },
  "watchlist-home": toggle("watchlistOnHome", "Place your watchlist below Continue Watching."),
  "navigation-search": tab("search"),
  "navigation-library": tab("watchlist"),
  "navigation-tv": tab("tv"),
  "navigation-sports": tab("sports"),
  "navigation-music": tab("music"),
  "spoiler-blur": toggle("spoilerBlur", "Blur thumbnails and descriptions of episodes you haven't watched."),
  "show-budget": toggle("showBudget"),
  "episode-ratings": toggle("showEpisodeRatings", "Display episode ratings as a visual row below the episode list."),
  "anime-order": list("animeEpisodeStructuring", [["broadcast", "Broadcast"], ["standard", "Standard"]]),

  "frame-rate": list("frameRateMatchingMode", [["off", "Off"], ["seamless", "Only if seamless"], ["always", "Always"]],
    "Switch the TV's refresh rate to match the video for smoother motion."),
  "dolby-vision": toggle("dolbyVisionCompat", "Play Dolby Vision releases as HDR10 when the device can't decode them."),
  "volume-boost": numbers("volumeBoostDb", ["0", "3", "6", "9", "12", "15"].map((value) => [value, value === "0" ? "Off" : `+${value} dB`]),
    "Make quiet films louder. Above +12 dB can distort."),
  "loading-stats": toggle("showLoadingStats", "Display stream resolution progress while sources load."),
  dns: {
    ...list("dnsProvider", [["system", "System"], ["cloudflare", "Cloudflare"], ["google", "Google"], ["adguard", "AdGuard"]], "Private DNS can get around blocked addon or source domains."),
    value: (settings) => settings.dnsProvider === "quad9" ? "system" : settings.dnsProvider
  },
  "default-player": list("defaultPlayer", [["browser", "ARVIO player (browser)"], ["vlc", "VLC"], ["infuse", "Infuse"]],
    "Autoplay always plays in this browser. Choose external players manually from Sources."),
  "smooth-scrolling": toggle("smoothScrolling")
};

/** Buying, erasing and the assistant itself are not for the assistant. */
const LEFT_OUT = new Set<string>(["premium", "assistant", "credits", "reset-web"]);

export function assistantSettings({ settings, sectionName, translate }: {
  settings: AppSettings;
  /** The name of a section on this page; undefined for one that isn't there. */
  sectionName: (id: SettingsSectionId) => string | undefined;
  translate: (text: string) => string;
}): AssistantSetting[] {
  return SETTINGS_INDEX.flatMap((entry: SettingsIndexEntry) => {
    const section = sectionName(entry.section);
    if (!section || LEFT_OUT.has(entry.section) || LEFT_OUT.has(entry.id ?? "")) return [];
    const control = entry.id ? CONTROLS[entry.id] : undefined;
    const name = (label: string) => control?.untranslated ? label : translate(label);
    const options = typeof control?.options === "function" ? control.options(settings) : control?.options ?? [];
    const value = control?.value(settings) ?? "";
    const place = translate(section);
    return [{
      section: entry.section,
      settingId: entry.id,
      name: translate(entry.label),
      where: entry.scope === "android" ? `${place} (${translate("Android & TV")})` : place,
      about: control?.hint ? translate(control.hint) : entry.keywords ?? "",
      value: control ? name(options.find(([id]) => id === value)?.[1] ?? value) : "",
      options: options.map(([, label]) => name(label)),
      patch: (option: string, current: AppSettings) => {
        const picked = options.find(([, label]) => name(label) === option);
        return control && picked && picked[0] !== control.value(current) ? control.patch(picked[0], current) : null;
      },
      restore: (before: AppSettings) => control?.patch(control.value(before), before) ?? {}
    }];
  });
}

// Choices of the Playback, Languages and Subtitle style pages, shared with the assistant (assistantSettings.ts).
import { languageCode, TRACK_LANGUAGES, trackLanguageName } from "@/lib/languages";
import type { AppSettings, QualityFilterConfig } from "@/lib/types";

export const QUALITY_PRESETS: Array<[AppSettings["qualityFilterPreset"], string]> = [
  ["off", "Off"],
  ["1080p-plus", "1080p and above"],
  ["1080p-only", "1080p only"],
  ["720p-plus", "720p and above"],
  ["custom", "Custom"],
];

export function qualityPresetFilters(preset: AppSettings["qualityFilterPreset"]): QualityFilterConfig[] {
  const poorSources = "cam|hdcam|camrip|ts|hdts|telesync|tc|hdtc|telecine|screener|scr|dvdscr|r5";
  const make = (id: string, deviceName: string, regexPattern: string): QualityFilterConfig[] =>
    [{ id, deviceName, regexPattern, enabled: true, createdAt: Date.now() }];
  switch (preset) {
    case "1080p-plus": return make("preset-quality-1080-plus", "Preset: 1080p+", `(?:360|480|576|720)p|${poorSources}`);
    case "1080p-only": return make("preset-quality-1080-only", "Preset: 1080p only", `(?:2160|4k|uhd)|(?:360|480|576|720)p|${poorSources}`);
    case "720p-plus": return make("preset-quality-720-plus", "Preset: 720p+", `(?:360|480|576)p|${poorSources}`);
    default: return [];
  }
}

export const MAX_SIZES = [0, 1, 2, 3, 5, 10, 15, 20, 30, 50];

export const languageOptions = (extra: Array<[string, string]>, current: string): Array<[string, string]> => {
  const names: Array<[string, string]> = TRACK_LANGUAGES.map((name) => [name, name]);
  const options = [...extra, ...names];
  if (current && !options.some(([value]) => value === current)) options.splice(extra.length, 0, [current, current]);
  return options;
};

/** The stored value (a code like "en" from older web builds, or Android's
 *  display name) as the option value the picker uses. */
export function subtitleValue(value: string) {
  if (!value || !languageCode(value)) return value?.toLowerCase() === "forced" ? "Forced" : "Off";
  return trackLanguageName(value) || value;
}

export function audioValue(value: string) {
  if (!value || value.toLowerCase().startsWith("auto")) return "Auto (Original)";
  if (value.toLowerCase() === "none") return "None";
  return trackLanguageName(value) || value;
}

export const SUB_SIZES: Array<[string, string, number]> = [["Small", "Small", 80], ["Medium", "Medium", 100], ["Large", "Large", 140], ["Extra Large", "Extra large", 170]];
export const SUB_COLORS: Array<[AppSettings["subtitleColorName"], string, string]> = [
  ["White", "White", "#ffffff"], ["Yellow", "Yellow", "#ffeb3b"], ["Green", "Green", "#4caf50"], ["Cyan", "Cyan", "#00bcd4"],
];
export const WEB_COLORS: Array<[AppSettings["subtitleColorName"], string, string]> = [
  ["Red", "Red", "#f44336"], ["Orange", "Orange", "#ff9800"], ["Blue", "Blue", "#2196f3"], ["Violet", "Violet", "#8b5cf6"],
];
export const SUB_FONTS = ["System", "Noto Sans", "Atkinson Hyperlegible", "Lexend", "Roboto Condensed", "Nunito Sans", "Quicksand", "Rubik", "Varela Round"];

export function sizeName(pct: number) {
  if (pct <= 85) return "Small";
  if (pct >= 160) return "Extra Large";
  if (pct >= 125) return "Large";
  return "Medium";
}

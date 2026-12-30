// The menu of Settings (the same seven entries as the TV app) and the pages in each entry.
import { Captions, Home, Palette, Play, Puzzle, SlidersHorizontal, User } from "lucide-react";
import { config, hasResolverConfig } from "@/lib/config";
import type { SettingsSectionId } from "./settingsIndex";

export const GROUPS = [
  { id: "accounts", label: "Accounts", icon: User },
  { id: "sources", label: "Sources", icon: Puzzle },
  { id: "home", label: "Home", icon: Home },
  { id: "playback", label: "Playback", icon: Play },
  { id: "language", label: "Language & Subtitles", icon: Captions },
  { id: "interface", label: "Interface", icon: Palette },
  { id: "system", label: "System", icon: SlidersHorizontal },
] as const;

export type GroupId = (typeof GROUPS)[number]["id"];

export const SECTIONS = [
  { id: "account", group: "accounts", label: "ARVIO account" },
  { id: "premium", group: "accounts", label: "Premium" },
  { id: "profiles", group: "accounts", label: "Profiles" },
  { id: "services", group: "accounts", label: "Connected services" },
  { id: "addons", group: "sources", label: "Addons" },
  { id: "tv", group: "sources", label: "Live TV" },
  { id: "homeserver", group: "sources", label: "Home server" },
  { id: "telegram", group: "sources", label: "Telegram" },
  { id: "metadata", group: "sources", label: "Metadata and keys" },
  { id: "catalogs", group: "home", label: "Home rows" },
  { id: "homestyle", group: "home", label: "Home style" },
  { id: "assistant", group: "home", label: "Assistant" },
  { id: "playback", group: "playback", label: "Playback" },
  { id: "language", group: "language", label: "Languages" },
  { id: "subtitles", group: "language", label: "Subtitle style" },
  { id: "ai", group: "language", label: "AI subtitles" },
  { id: "appearance", group: "interface", label: "Appearance" },
  { id: "android", group: "system", label: "Android and TV" },
  { id: "browser", group: "system", label: "This browser" },
  { id: "credits", group: "system", label: "About" },
] as const;

export const VISIBLE_SECTIONS = SECTIONS.filter(section =>
  (config.telegramEnabled || section.id !== "telegram") && (hasResolverConfig() || section.id !== "assistant") && (config.paywallEnabled || section.id !== "premium"));

export type SectionId = (typeof SECTIONS)[number]["id"];

export function isSection(value: unknown): value is SectionId {
  return VISIBLE_SECTIONS.some((section) => section.id === value);
}

export function labelOf(id: SettingsSectionId) {
  return SECTIONS.find((s) => s.id === id)?.label ?? id;
}

export function groupOf(id: SettingsSectionId) {
  const group = SECTIONS.find((s) => s.id === id)?.group;
  return GROUPS.find((item) => item.id === group) ?? GROUPS[0];
}

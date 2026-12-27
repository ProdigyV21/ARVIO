// The pages of Settings, in the order of its menu.
import { Bot, Captions, Cloud, Crown, Database, Info, Languages, Link2, ListVideo, Monitor, Palette, Play, Puzzle, Send, Server, Sparkles, Tv, User } from "lucide-react";
import { config, hasResolverConfig } from "@/lib/config";
import type { SettingsSectionId } from "./settingsIndex";

export const SECTIONS = [
  { id: "account", group: "Account", label: "ARVIO account", icon: Cloud },
  { id: "premium", group: "Account", label: "Premium", icon: Crown },
  { id: "profiles", group: "Account", label: "Profiles", icon: User },
  { id: "services", group: "Account", label: "Connected services", icon: Link2 },
  { id: "playback", group: "Watching", label: "Playback", icon: Play },
  { id: "language", group: "Watching", label: "Languages", icon: Languages },
  { id: "subtitles", group: "Watching", label: "Subtitle style", icon: Captions },
  { id: "ai", group: "Watching", label: "AI subtitles", icon: Bot },
  { id: "addons", group: "Sources", label: "Addons", icon: Puzzle },
  { id: "catalogs", group: "Sources", label: "Home rows", icon: ListVideo },
  { id: "assistant", group: "Sources", label: "Assistant", icon: Sparkles },
  { id: "tv", group: "Sources", label: "Live TV", icon: Tv },
  { id: "homeserver", group: "Sources", label: "Home server", icon: Server },
  { id: "telegram", group: "Sources", label: "Telegram", icon: Send },
  { id: "metadata", group: "Sources", label: "Metadata and keys", icon: Database },
  { id: "appearance", group: "Devices", label: "Home and appearance", icon: Palette },
  { id: "android", group: "Devices", label: "Android and TV", icon: Tv },
  { id: "browser", group: "Devices", label: "This browser", icon: Monitor },
  { id: "credits", group: "Devices", label: "About", icon: Info },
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

import { loadStored, saveStored } from "./storage";

// "news" is an Android-only tab; listing it keeps a web save from dropping the synced choice.
// "sports" is a tab only the web app has.
export const OPTIONAL_NAVIGATION_SECTIONS = ["search", "watchlist", "tv", "news", "music", "sports"] as const;
export type OptionalNavigationSection = typeof OPTIONAL_NAVIGATION_SECTIONS[number];

export function normalizedHiddenNavigationSections(value: unknown): OptionalNavigationSection[] {
  return OPTIONAL_NAVIGATION_SECTIONS.filter((section) => Array.isArray(value) && value.includes(section));
}

export function navigationSectionVisible(section: string, hidden: unknown, isKids = false): boolean {
  return !normalizedHiddenNavigationSections(hidden).includes(section as OptionalNavigationSection) && !(isKids && ["tv", "sports", "music"].includes(section));
}

export function withNavigationSectionVisible(hidden: unknown, section: OptionalNavigationSection, visible: boolean): OptionalNavigationSection[] {
  const next = normalizedHiddenNavigationSections(hidden).filter((item) => item !== section);
  return normalizedHiddenNavigationSections(visible ? next : [...next, section]);
}

function navigationVisibilityKey(accountId: string | undefined, profileId: string) {
  return `arvio.web.navigation:${encodeURIComponent(accountId ?? "local")}:${encodeURIComponent(profileId)}`;
}

export function loadNavigationVisibility(accountId: string | undefined, profileId: string | null | undefined): OptionalNavigationSection[] | undefined {
  if (!profileId) return undefined;
  const stored = loadStored<unknown>(navigationVisibilityKey(accountId, profileId), null);
  return Array.isArray(stored) ? normalizedHiddenNavigationSections(stored) : undefined;
}

export function saveNavigationVisibility(accountId: string | undefined, profileId: string | null | undefined, hidden: unknown) {
  if (profileId && Array.isArray(hidden)) saveStored(navigationVisibilityKey(accountId, profileId), normalizedHiddenNavigationSections(hidden));
}

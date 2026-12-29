// Which page is open. The web store knows every section but News, so that one is kept here.
import { useSyncExternalStore } from "react";
import { useAppPick } from "@/lib/store";
import type { NavSection } from "@/lib/types";

export type Page = Exclude<NavSection, "addons"> | "news";
type State = { news: boolean; bar: boolean; barFocused: boolean; article: unknown; settingsAt: string | null; libraryAt: "watchlists" | "calendar" | null };
let state: State = { news: false, bar: true, barFocused: false, article: null, settingsAt: null, libraryAt: null };
const listeners = new Set<() => void>();
const set = (patch: Partial<State>) => {
  const next = { ...state, ...patch };
  if ((Object.keys(patch) as Array<keyof State>).every((key) => next[key] === state[key])) return;
  state = next;
  listeners.forEach((listener) => listener());
};
const subscribe = (listener: () => void) => { listeners.add(listener); return () => { listeners.delete(listener); }; };
export const useNav = () => useSyncExternalStore(subscribe, () => state);
export const nav = {
  get: () => state,
  /** The menu bar: away while the page scrolls, back on its top row or with Back. */
  showBar: () => set({ bar: true }),
  hideBar: () => set({ bar: false }),
  setBarFocused: (barFocused: boolean) => set(barFocused ? { barFocused, bar: true } : { barFocused }),
  openNews: (article: unknown = null) => set({ news: true, article }),
  leaveNews: () => set({ news: false, article: null }),
  /** Opens Settings on one of its pages. */
  aimSettings: (settingsAt: string | null) => set({ settingsAt }),
  /** Opens the Library on one of its pages, instead of where it was left. */
  aimLibrary: (libraryAt: State["libraryAt"]) => set({ libraryAt })
};

export function usePage(): [Page, (page: Page) => void] {
  const { section, setSection } = useAppPick("section", "setSection");
  const { news } = useNav();
  const page: Page = news ? "news" : section === "addons" ? "settings" : section;
  return [page, (next) => {
    nav.showBar();
    if (next === "news") nav.openNews();
    else { nav.leaveNews(); if (section !== next) setSection(next); }
  }];
}

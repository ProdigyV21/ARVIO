import { useSyncExternalStore } from "react";
import { isTvMode } from "./tvNav";

// The app's layout outside TV browsers, first made for computers (hence "pc" in the
// names and classes): the menu bar with words, rows of posters with tabs, one block
// for the collections. Phones and tablets have it too; what differs between them is
// width (the stylesheets, and the two queries below) and touch (PcCard, --pc-peek).
// TV browsers, whose remotes can also report a mouse, keep the couch layout.
export const PHONE_QUERY = "(max-width: 680px)";
export const BAR_SEARCH_QUERY = "(min-width: 981px)";

const media = (query: string) => typeof window !== "undefined" && typeof window.matchMedia === "function" ? window.matchMedia(query) : null;

function useMedia(query: string): boolean {
  return useSyncExternalStore((listener) => {
    const list = media(query);
    list?.addEventListener?.("change", listener);
    return () => list?.removeEventListener?.("change", listener);
  }, () => Boolean(media(query)?.matches), () => false);
}

const never = () => () => undefined;

export function usePcLayout(): boolean {
  return useSyncExternalStore(never, () => !isTvMode(), () => false);
}

/** The phone's own header, bottom menu and billboard. */
export function usePhoneLayout(): boolean {
  return useMedia(PHONE_QUERY);
}

/** The menu bar has room for the search field; below that Search is a menu entry and the page has the field. */
export function useBarSearch(): boolean {
  const wide = useMedia(BAR_SEARCH_QUERY);
  return usePcLayout() && wide;
}

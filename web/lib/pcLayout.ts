import { useSyncExternalStore } from "react";
import { isTvMode } from "./tvNav";

// The computer layout: a wide window with a mouse. Phones, tablets and TV
// browsers (whose remotes can also report a mouse) keep the touch and couch layouts.
export const PC_LAYOUT_QUERY = "(min-width: 981px) and (hover: hover) and (pointer: fine)";

const query = () => typeof window !== "undefined" && typeof window.matchMedia === "function" ? window.matchMedia(PC_LAYOUT_QUERY) : null;

export function isPcLayout(): boolean {
  return Boolean(query()?.matches) && !isTvMode();
}

function subscribe(listener: () => void) {
  const media = query();
  media?.addEventListener?.("change", listener);
  return () => media?.removeEventListener?.("change", listener);
}

export function usePcLayout(): boolean {
  return useSyncExternalStore(subscribe, isPcLayout, () => false);
}

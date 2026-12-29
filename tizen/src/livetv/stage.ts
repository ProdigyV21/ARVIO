// Whether Live TV fills the screen, and where Back goes from there.
import { useSyncExternalStore } from "react";

interface Stage { full: boolean; /** Opened from another page: Back returns there. */ from: "home" | null; /** The channel that page asked for. */ asked: string | null }
let state: Stage = { full: false, from: null, asked: null };
const listeners = new Set<() => void>();
export const stage = {
  get: () => state,
  set: (patch: Partial<Stage>) => { state = { ...state, ...patch }; listeners.forEach((listener) => listener()); }
};
export const useStage = () => useSyncExternalStore((listener) => { listeners.add(listener); return () => { listeners.delete(listener); }; }, () => state);

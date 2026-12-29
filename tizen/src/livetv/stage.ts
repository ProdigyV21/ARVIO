// Whether Live TV fills the screen, and where Back goes from there.
import { useSyncExternalStore } from "react";

interface Stage { full: boolean; /** Multiview is open, which also takes the whole screen. */ multi: boolean; /** Opened from another page: Back returns there. */ from: "home" | null; /** The channel that page asked for. */ asked: string | null; /** What another page wants to see; Live TV takes it once. */ wanted: { title: string; channelIds: string[]; eventId: string; at: number } | null }
let state: Stage = { full: false, multi: false, from: null, asked: null, wanted: null };
const listeners = new Set<() => void>();
export const stage = {
  get: () => state,
  set: (patch: Partial<Stage>) => { state = { ...state, ...patch }; listeners.forEach((listener) => listener()); }
};
export const useStage = () => useSyncExternalStore((listener) => { listeners.add(listener); return () => { listeners.delete(listener); }; }, () => state);

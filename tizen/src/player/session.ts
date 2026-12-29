// What is being started or played. The player opens the moment someone presses Play, before a
// source is known, and stays open between two episodes.
import { useSyncExternalStore } from "react";
import type { MediaItem } from "@/lib/types";

export interface Session { open: boolean; auto: boolean; item: MediaItem | null; episode: { season: number; episode: number } | null; seconds: number;
  /** The player still has to find a source itself; otherwise one was chosen and is being started. */
  search: boolean; failed: string | null }
let session: Session = { open: false, auto: false, item: null, episode: null, seconds: 0, search: false, failed: null };
const listeners = new Set<() => void>();
const set = (next: Session) => { session = next; listeners.forEach((listener) => listener()); };
export const startSession = (patch: Partial<Session>) => set({ open: true, auto: false, item: null, episode: null, seconds: 0, search: false, failed: null, ...patch });
export const patchSession = (patch: Partial<Session>) => set({ ...session, ...patch });
export const endSession = () => set({ open: false, auto: false, item: null, episode: null, seconds: 0, search: false, failed: null });
export const getSession = () => session;
export const useSession = () => useSyncExternalStore((listener) => { listeners.add(listener); return () => { listeners.delete(listener); }; }, () => session);

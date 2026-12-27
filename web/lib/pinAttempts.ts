// Slows down guessing a PIN: after five wrong ones every PIN pad waits, longer each time. Wrong tries
// are counted per PIN and kept in this browser, so neither another profile nor a reload starts over.
// The web port of Android's PinAttempts.kt.
import { verifyProfilePin } from "./profilePin";
import { loadStored, saveStored } from "./storage";

const KEY = "arvio.web.pinAttempts";
export const FREE_TRIES = 5;
export const FIRST_WAIT_MS = 30_000;

interface Saved { wrong: Record<string, number>; until: number }

export function createPinAttempts(
  now: () => number,
  load: () => Saved | null,
  save: (state: Saved) => void,
  verify: (pin: string, stored?: string | null) => Promise<boolean> = verifyProfilePin
) {
  const read = (): Saved => {
    const saved = load();
    return { wrong: { ...(saved?.wrong ?? {}) }, until: Number(saved?.until) || 0 };
  };
  const secondsLeft = () => {
    // The wall clock can be set back; a wait is never longer than the longest one.
    const left = Math.min(read().until - now(), FIRST_WAIT_MS * 16);
    return Math.max(0, Math.ceil(left / 1000));
  };
  const clear = (stored: string | null | undefined) => {
    const state = read();
    delete state.wrong[stored ?? ""];
    save({ wrong: state.wrong, until: 0 });
  };
  return {
    secondsLeft,
    clear,
    /** True when [pin] is right. Never true while the pad waits. */
    async check(pin: string, stored: string | null | undefined): Promise<boolean> {
      if (!stored || secondsLeft() > 0) return false;
      if (await verify(pin, stored)) { clear(stored); return true; }
      const state = read();
      const count = (state.wrong[stored] ?? 0) + 1;
      state.wrong[stored] = count;
      if (count % FREE_TRIES === 0) state.until = now() + FIRST_WAIT_MS * 2 ** Math.min(count / FREE_TRIES - 1, 4);
      save(state);
      return false;
    },
    /** The fifth digit of an older PIN whose first four were just counted as a try: not a second one. */
    async checkLonger(pin: string, stored: string | null | undefined): Promise<boolean> {
      if (!stored || !await verify(pin, stored)) return false;
      clear(stored);
      return true;
    }
  };
}

export const pinAttempts = createPinAttempts(() => Date.now(), () => loadStored<Saved | null>(KEY, null), (state) => saveStored(KEY, state));

// The top bar leaves while the page scrolls down and returns on the way up, so
// its labels never run over row titles (the TV app's bar does the same).

export interface NavReveal { hidden: boolean; /** Where the current scroll direction started. */ turn: number; }

const TOP = 80;
const HIDE_AFTER = 12;
const SHOW_AFTER = 24;

export const navRevealAt = (y: number): NavReveal => ({ hidden: false, turn: y });

export function nextNavReveal(state: NavReveal, y: number): NavReveal {
  if (y <= TOP) return navRevealAt(y);
  // Hidden: measure from the lowest point; visible: from the highest one.
  const turn = state.hidden ? Math.max(state.turn, y) : Math.min(state.turn, y);
  if (state.hidden) return turn - y >= SHOW_AFTER ? navRevealAt(y) : { hidden: true, turn };
  return y - turn >= HIDE_AFTER ? { hidden: true, turn: y } : { hidden: false, turn };
}

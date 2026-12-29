// How the running playback was started; the player reads it.
export interface PlayStart { auto: boolean }
let start: PlayStart = { auto: false };
export const setPlayStart = (next: PlayStart) => { start = next; };
export const playStart = () => start;

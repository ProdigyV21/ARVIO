// Asks the worker for the games, one question at a time; only the newest one that waits is asked next.
import { gamesOf, type Question } from "./catalogue";
import type { Game } from "./hub";

let worker: Worker | null = null, broken = false, count = 0;
let busy = false;
let next: { question: Question; done: (games: Game[] | null) => void } | null = null;

function answer(question: Question): Promise<Game[]> {
  if (broken) return Promise.resolve().then(() => gamesOf(question));
  return new Promise((done, fail) => {
    try { worker = worker ?? new Worker(new URL("./catalogue.worker.ts", import.meta.url)); } catch (error) { fail(error); return; }
    const id = ++count, own = worker;
    own.onmessage = (message: MessageEvent<{ id: number; games: Game[] }>) => { if (message.data.id === id) done(message.data.games); };
    own.onerror = (event) => { event.preventDefault?.(); fail(new Error(event.message)); };
    own.postMessage({ ...question, id });
  }).catch(() => { broken = true; worker?.terminate(); worker = null; return gamesOf(question); }) as Promise<Game[]>;
}
/** null: a newer question took its place. */
export function findGames(question: Question): Promise<Game[] | null> {
  return new Promise((done, fail) => {
    const run = async (own: Question, give: (games: Game[] | null) => void, refuse?: (error: unknown) => void) => {
      busy = true;
      try { give(await answer(own)); } catch (error) { refuse?.(error); } finally {
        busy = false;
        const waiting = next;
        next = null;
        if (waiting) void run(waiting.question, waiting.done);
      }
    };
    if (busy) { next?.done(null); next = { question, done }; } else void run(question, done, fail);
  });
}

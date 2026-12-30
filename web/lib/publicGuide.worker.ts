// Downloads a country's guide file, unpacks it and answers with the programmes of the channels
// asked for (rules: publicGuide.ts). Away from the page, which would freeze for a second or two.
import { PublicGuideReader } from "./publicGuide";
import type { IptvProgram } from "./types";

export type PublicGuideRequest = { id: number; file: string; url: string; keys: string[]; language: string };
export type PublicGuideAnswer = { id: number; programs: Record<string, IptvProgram[]> | null };

const TTL_MS = 6 * 3_600_000;
/** An unpacked country is 5 to 25 MB. */
const MAX_IN_MEMORY = 3;
const guides = new Map<string, { at: number; task: Promise<PublicGuideReader> }>();

async function load(url: string, language: string): Promise<PublicGuideReader> {
  const response = await fetch(url, { signal: AbortSignal.timeout(90_000) });
  if (!response.ok || !response.body) throw new Error(`Guide unavailable (HTTP ${response.status})`);
  const guide = new PublicGuideReader(Date.now(), language);
  const source = response.body.getReader();
  const first = await source.read();
  // A server or browser may have unpacked it on the way.
  const packed = first.value?.[0] === 0x1f && first.value[1] === 0x8b;
  const bytes = new ReadableStream<Uint8Array<ArrayBuffer>>({
    start(controller) { if (first.value) controller.enqueue(first.value); if (first.done) controller.close(); },
    async pull(controller) { const next = await source.read(); if (next.done) controller.close(); else controller.enqueue(next.value); },
    cancel: (reason) => source.cancel(reason)
  });
  const reader = (packed ? bytes.pipeThrough(new DecompressionStream("gzip")) : bytes).getReader();
  const decoder = new TextDecoder();
  for (let part = await reader.read(); !part.done; part = await reader.read()) guide.read(decoder.decode(part.value, { stream: true }));
  if (!guide.hasPrograms) throw new Error("Not a guide");
  return guide;
}

function guideOf(file: string, url: string, language: string) {
  const known = guides.get(file);
  if (known) guides.delete(file);
  const entry = known && Date.now() - known.at < TTL_MS ? known : { at: Date.now(), task: load(url, language) };
  // Last used goes last, so the first one is dropped.
  guides.set(file, entry);
  entry.task.catch(() => { if (guides.get(file) === entry) guides.delete(file); });
  while (guides.size > MAX_IN_MEMORY) guides.delete(guides.keys().next().value!);
  return entry.task;
}

self.onmessage = (message: MessageEvent<PublicGuideRequest>) => {
  const { id, file, url, keys, language } = message.data;
  const answer = (programs: PublicGuideAnswer["programs"]) => self.postMessage({ id, programs } satisfies PublicGuideAnswer);
  guideOf(file, url, language).then((guide) => answer(Object.fromEntries(keys.map((key) => [key, guide.programsFor(key)]))), () => answer(null));
};

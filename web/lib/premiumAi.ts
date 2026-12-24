// AI subtitles included with ARVIO Premium: subtitle lines go to ARVIO's own
// resolver worker (resolver-worker/src/aiSubtitles.ts), which checks the
// Premium ticket, counts the lines and has Gemini translate them. The Android
// app uses the same server and the same monthly allowance.
import { config } from "./config";
import { currentStreamTicket } from "./streamTicket";

// What the monthly allowance is worth, measured on popular films and series.
// arvio.tv shows the same numbers (scripts/premium-ai-subtitles.json).
export const PREMIUM_AI_HOURS = 30;
export const PREMIUM_AI_LIVE_HOURS = 6;
// The assistant (lib/assistant.ts): ASSISTANT_MONTHLY_REQUESTS of the server.
export const PREMIUM_ASSISTANT_REQUESTS = 30;
const FULL_MONTHLY_LINES = 25_000;

// Limits of the server for one request.
export const PREMIUM_AI_MAX_LINES = 40;
const MAX_LINE_CHARS = 600;
const MAX_TOTAL_CHARS = 8_000;

export type PremiumAiUsage = { used: number; limit: number };

export class PremiumAiError extends Error {
  constructor(readonly reason: "limit" | "unavailable") {
    super(reason === "limit" ? "AI subtitles: this month's ARVIO Premium allowance is used up" : "AI subtitles: ARVIO Premium translation isn't available right now");
    this.name = "PremiumAiError";
  }
}

/** Only hosted ARVIO Web has Premium; a self-hosted copy uses the viewer's own key. */
export function premiumAiOffered() {
  return config.paywallEnabled && Boolean(config.resolverUrl);
}

function request(init?: RequestInit) {
  const ticket = currentStreamTicket();
  if (!ticket) throw new PremiumAiError("unavailable");
  return fetch(`${config.resolverUrl.replace(/\/+$/, "")}/ai/subtitles`, {
    ...init,
    headers: { ...(init?.body ? { "content-type": "application/json" } : {}), authorization: `Bearer ${ticket}` }
  });
}

/** What the account used this month, or null when that can't be told right now. */
export async function premiumAiUsage(): Promise<PremiumAiUsage | null> {
  try {
    const response = await request();
    const body = response.ok ? await response.json() : null;
    return body?.available && Number(body.limit) > 0 ? { used: Number(body.used) || 0, limit: Number(body.limit) } : null;
  } catch {
    return null;
  }
}

/** The allowance in hours of films and series; an old regional pass has half. */
export function premiumAiHours({ used, limit }: PremiumAiUsage) {
  const total = Math.max(1, Math.round((limit / FULL_MONTHLY_LINES) * PREMIUM_AI_HOURS));
  const hours = Math.min(1, used / limit) * total;
  return { used: hours < 10 ? Math.round(hours * 10) / 10 : Math.round(hours), total };
}

/** How many of the queued lines fit in one request. */
export function premiumBatchSize(lines: string[], max = PREMIUM_AI_MAX_LINES) {
  let total = 0;
  let count = 0;
  while (count < Math.min(lines.length, max)) {
    total += Math.min(lines[count].length, MAX_LINE_CHARS);
    if (count && total > MAX_TOTAL_CHARS) break;
    count++;
  }
  return count;
}

/** The model answers with the server's numbering ("7: text"); a line it left out stays null. */
function readReply(text: string, count: number): Array<string | null> | null {
  const start = text.indexOf("[");
  const end = text.lastIndexOf("]");
  if (start < 0 || end <= start) return null;
  let parsed: unknown;
  try { parsed = JSON.parse(text.slice(start, end + 1)); } catch { return null; }
  if (!Array.isArray(parsed)) return null;
  const lines: Array<string | null> = Array(count).fill(null);
  for (const entry of parsed) {
    const match = typeof entry === "string" ? entry.match(/^\s*(\d+)\s*:\s?([\s\S]*)$/) : null;
    if (match && Number(match[1]) < count && match[2].trim()) lines[Number(match[1])] = match[2];
  }
  return lines.some((line) => line !== null) ? lines : null;
}

/**
 * Translates up to PREMIUM_AI_MAX_LINES lines; a line that could not be
 * translated comes back as null. A batch the content filter stops is split, so
 * one line never costs the others their translation.
 */
export async function premiumAiTranslate(lines: string[], language: string): Promise<Array<string | null>> {
  const response = await request({ method: "POST", body: JSON.stringify({ language, lines: lines.map((line) => line.slice(0, MAX_LINE_CHARS)) }) });
  if (response.status === 429) throw new PremiumAiError("limit");
  if (!response.ok) throw new PremiumAiError("unavailable");
  const body = await response.json() as { text?: string };
  const translated = body.text ? readReply(body.text, lines.length) : null;
  if (translated) return translated;
  if (body.text) throw new PremiumAiError("unavailable");
  if (lines.length === 1) return [null];
  const half = Math.ceil(lines.length / 2);
  return [...await premiumAiTranslate(lines.slice(0, half), language), ...await premiumAiTranslate(lines.slice(half), language)];
}

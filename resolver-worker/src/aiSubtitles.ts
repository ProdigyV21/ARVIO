// AI subtitles for ARVIO Premium members: the app sends subtitle lines, this
// Worker has Gemini translate them, so members need no API key of their own.
//
//   GET  /ai/subtitles  → { available, used, limit, resetsAt }
//   POST /ai/subtitles  { lines: string[], language: "Dutch" }
//                       → { text, finishReason, blockReason, used, limit, resetsAt }
//
//   POST /ai/live       { audio: base64 16 kHz mono WAV, context: string[], language }
//                       → the same reply; Live TV speech, a few seconds at a time
//
// All need `Authorization: Bearer <stream ticket>` (see stream-ticket on the
// auth site; Premium accounts only). The prompt is built here, so the endpoint
// can write subtitles and nothing else. Nothing of the text or audio is stored
// or logged: only a count of lines per account tag and month is kept. Films,
// series and Live TV share that one count.

export type AiEnv = {
  /** Worker secret. Without it the feature reports `available: false`. */
  GEMINI_API_KEY?: string;
  /** Subtitle lines per account per calendar month (UTC). */
  AI_SUBTITLE_MONTHLY_LINES?: string;
  /** Only for local tests against a stand-in server. */
  GEMINI_BASE_URL?: string;
};

export type Usage = { used: number; allowed: boolean };

/** The per-account counter (a Durable Object in production; see aiUsage.ts). */
export interface UsageCounter {
  read(month: string): Promise<number>;
  /** Counts [lines] when they still fit under [limit]; atomic. */
  reserve(month: string, lines: number, limit: number): Promise<Usage>;
  /** Gives back lines that were not translated after all. */
  refund(month: string, lines: number): Promise<number>;
}

export const AI_MODEL = "gemini-3.5-flash-lite";
export const DEFAULT_MONTHLY_LINES = 25_000;
// The app sends at most 40 lines at a time; the character caps stop one "line"
// from carrying a page of text past the line limit.
export const MAX_LINES = 40;
export const MAX_LINE_CHARS = 600;
export const MAX_TOTAL_CHARS = 8_000;
const MAX_BODY_BYTES = 64 * 1024;
// One Live TV segment counts as this many lines. Measured 23 Dec 2026: a 4.2 s
// segment costs $0.00022, a translated line $0.00005 to $0.00006.
export const LIVE_SEGMENT_LINES = 4;
// The app cuts segments at 5 s; 16 kHz 16-bit mono is 32,000 bytes a second.
export const MAX_LIVE_SECONDS = 8;
const WAV_BYTES_PER_SECOND = 32_000;
const WAV_HEADER_BYTES = 44;
const MAX_LIVE_BODY_BYTES = Math.ceil(((MAX_LIVE_SECONDS * WAV_BYTES_PER_SECOND + WAV_HEADER_BYTES) * 4) / 3) + 4_096;
const MAX_CONTEXT_LINES = 3;
const GEMINI_BASE_URL = "https://generativelanguage.googleapis.com";
const UPSTREAM_TIMEOUT_MS = 25_000;
const NEWLINE = "⏎";

type Reply = { status: number; body: Record<string, unknown> };

export function monthlyLimit(env: AiEnv) {
  const parsed = Number(env.AI_SUBTITLE_MONTHLY_LINES);
  return Number.isInteger(parsed) && parsed >= 0 && env.AI_SUBTITLE_MONTHLY_LINES?.trim() ? parsed : DEFAULT_MONTHLY_LINES;
}

export function monthOf(now: Date) {
  return now.toISOString().slice(0, 7);
}

export function resetsAt(now: Date) {
  return new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth() + 1, 1)).toISOString();
}

/** A language name ("Dutch", "Portuguese (Brazil)"), never free prompt text. */
function isLanguageName(value: unknown): value is string {
  return typeof value === "string" && /^\p{L}[\p{L}\p{M}\p{N} ()-]{1,39}$/u.test(value);
}

/** The request's lines and language, or null when it is not a subtitle batch. */
export function parseTranslateRequest(value: unknown): { lines: string[]; language: string } | null {
  if (!value || typeof value !== "object") return null;
  const { lines, language } = value as { lines?: unknown; language?: unknown };
  if (!isLanguageName(language)) return null;
  if (!Array.isArray(lines) || !lines.length || lines.length > MAX_LINES) return null;
  let total = 0;
  for (const line of lines) {
    if (typeof line !== "string" || line.length > MAX_LINE_CHARS) return null;
    total += line.length;
  }
  return total <= MAX_TOTAL_CHARS ? { lines: lines as string[], language } : null;
}

/** Same prompt, numbering and settings as the app's own Gemini subtitle translation. */
export function geminiBody(lines: string[], language: string) {
  const system = [
    `You are a professional subtitle translator. Translate the following JSON array into natural ${language}.`,
    "Rules:",
    "1. Return ONLY a valid JSON array of strings.",
    "2. Every input element starts with a numeric prefix like '7: ' — keep the EXACT same numeric prefix on the corresponding translated element. Never merge or split elements.",
    "3. Keep the exact same order and element count.",
    `4. Preserve the '${NEWLINE}' symbol exactly where it appears as a line break.`,
    `5. Use informal, spoken ${language} suitable for cinema.`
  ].join("\n");
  const numbered = lines.map((line, index) => `${index}: ${line.replace(/\r?\n/g, NEWLINE)}`);
  return {
    system_instruction: { parts: [{ text: system }] },
    contents: [{ parts: [{ text: `Translate to ${language}:\n${JSON.stringify(numbered)}` }] }],
    // A translation is about as long as its source; the cap only stops a runaway reply.
    generationConfig: generationConfig(0.1, 8192),
    safetySettings: SAFETY_OFF
  };
}

function generationConfig(temperature: number, maxOutputTokens: number) {
  return { temperature, responseMimeType: "application/json", maxOutputTokens, thinkingConfig: { thinkingLevel: "minimal" } };
}

// Film and TV dialogue trips the default filters; this is the programme's own text.
const SAFETY_OFF = [
  "HARM_CATEGORY_HARASSMENT",
  "HARM_CATEGORY_HATE_SPEECH",
  "HARM_CATEGORY_SEXUALLY_EXPLICIT",
  "HARM_CATEGORY_DANGEROUS_CONTENT"
].map((category) => ({ category, threshold: "BLOCK_NONE" }));

/** A Live TV segment, or null when it is not a short 16 kHz mono 16-bit WAV. */
export function parseLiveRequest(value: unknown): { audio: string; context: string[]; language: string } | null {
  if (!value || typeof value !== "object") return null;
  const { audio, context = [], language } = value as { audio?: unknown; context?: unknown; language?: unknown };
  if (!isLanguageName(language) || typeof audio !== "string" || !/^[A-Za-z0-9+/]+={0,2}$/.test(audio) || audio.length % 4) return null;
  const bytes = (audio.length / 4) * 3;
  if (bytes < WAV_HEADER_BYTES || bytes > MAX_LIVE_SECONDS * WAV_BYTES_PER_SECOND + WAV_HEADER_BYTES + 2) return null;
  // The header decides how long Gemini takes the audio to be, and so the price.
  const header = Uint8Array.from(atob(audio.slice(0, 60)), (char) => char.charCodeAt(0));
  const view = new DataView(header.buffer);
  const ascii = (at: number) => String.fromCharCode(...header.subarray(at, at + 4));
  if (ascii(0) !== "RIFF" || ascii(8) !== "WAVE" || view.getUint16(20, true) !== 1 || view.getUint16(22, true) !== 1 ||
    view.getUint32(24, true) !== 16_000 || view.getUint16(34, true) !== 16) return null;
  if (!Array.isArray(context) || context.length > MAX_CONTEXT_LINES) return null;
  if (context.some((line) => typeof line !== "string" || line.length > 200)) return null;
  return { audio, context: context as string[], language };
}

// Naming the spoken language before the first line keeps the model from writing lines in it.
const LIVE_REPLY = {
  type: "OBJECT",
  properties: {
    sourceLanguage: { type: "STRING" },
    lines: {
      type: "ARRAY",
      items: {
        type: "OBJECT",
        properties: { text: { type: "STRING" }, startOffsetMs: { type: "INTEGER" } },
        required: ["text", "startOffsetMs"],
        propertyOrdering: ["text", "startOffsetMs"]
      }
    }
  },
  required: ["sourceLanguage", "lines"],
  propertyOrdering: ["sourceLanguage", "lines"]
};

/** Same prompt as the app's own Live TV request (GeminiLiveProtocol). */
export function geminiLiveBody(audio: string, context: string[], language: string) {
  const system = [
    `You write live TV subtitles in ${language}. The audio is a few seconds of a TV broadcast and`,
    "may start or stop in the middle of a sentence or word.",
    `Listen, then translate everything that is said into ${language}. Every "text" must be ${language}, also`,
    "for half sentences, single words and unclear endings: never write a line in the spoken language.",
    "Only names stay as they are spoken.",
    `Write natural, idiomatic ${language} as a professional subtitler would: short lines, correct`,
    "grammatical gender.",
    "Split the text into subtitle lines of at most about 42 characters, in spoken order.",
    "For each line give startOffsetMs, the time from the start of the audio when it begins.",
    "If there is no intelligible speech (music, noise), return an empty \"lines\" array.",
    "Never describe sounds, never add notes or explanations.",
    `Reply with JSON only, first the language that is spoken, then the ${language} lines:`,
    `{"sourceLanguage":"en","lines":[{"text":"${language} translation","startOffsetMs":0}]}`
  ].join("\n");
  const previous = context.length
    ? `Previous subtitles, for context only (do not repeat them):\n${context.map((line) => `- ${line}\n`).join("")}`
    : "";
  return {
    system_instruction: { parts: [{ text: system }] },
    contents: [{ parts: [{ inline_data: { mime_type: "audio/wav", data: audio } }, { text: `${previous}Translate this audio into ${language} subtitles.` }] }],
    generationConfig: { ...generationConfig(0.2, 1024), responseSchema: LIVE_REPLY },
    safetySettings: SAFETY_OFF
  };
}

type GeminiReply = {
  candidates?: Array<{ finishReason?: string; content?: { parts?: Array<{ text?: string; thought?: boolean }> } }>;
  promptFeedback?: { blockReason?: string };
};

/** What one request asks Gemini, and how many lines it counts for; null when it is not valid. */
function workFor(kind: AiKind, payload: unknown): { body: unknown; count: number } | null {
  if (kind === "live") {
    const input = parseLiveRequest(payload);
    return input && { body: geminiLiveBody(input.audio, input.context, input.language), count: LIVE_SEGMENT_LINES };
  }
  const input = parseTranslateRequest(payload);
  return input && { body: geminiBody(input.lines, input.language), count: input.lines.length };
}

export type AiKind = "subtitles" | "live";

export type AiOptions = {
  kind?: AiKind;
  /** The part of the monthly limit this account gets. */
  share?: number;
  now?: Date;
  fetcher?: typeof fetch;
};

export async function aiSubtitles(
  request: Request,
  env: AiEnv,
  usage: UsageCounter,
  { kind = "subtitles", share = 1, now = new Date(), fetcher = fetch }: AiOptions = {}
): Promise<Reply> {
  const limit = Math.floor(monthlyLimit(env) * share);
  const month = monthOf(now);
  const meter = (used: number) => ({ used, limit, resetsAt: resetsAt(now) });

  if (request.method === "GET") {
    return { status: 200, body: { available: Boolean(env.GEMINI_API_KEY), ...meter(await usage.read(month)) } };
  }

  if (!env.GEMINI_API_KEY) return { status: 503, body: { error: "not_available" } };
  if (Number(request.headers.get("content-length") ?? 0) > (kind === "live" ? MAX_LIVE_BODY_BYTES : MAX_BODY_BYTES)) return { status: 413, body: { error: "too_large" } };
  const work = workFor(kind, await request.json().catch(() => null));
  if (!work) return { status: 400, body: { error: "invalid_request" } };

  const { count } = work;
  const reserved = await usage.reserve(month, count, limit);
  if (!reserved.allowed) return { status: 429, body: { error: "monthly_limit", ...meter(reserved.used) } };

  // From here every failure gives the lines back: only translated lines count.
  const failed = async (status: number, error: string): Promise<Reply> => {
    const used = await usage.refund(month, count).catch(() => reserved.used);
    return { status, body: { error, ...meter(used) } };
  };

  let upstream: Response;
  try {
    upstream = await fetcher(`${env.GEMINI_BASE_URL || GEMINI_BASE_URL}/v1beta/models/${AI_MODEL}:generateContent`, {
      method: "POST",
      headers: { "content-type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
      body: JSON.stringify(work.body),
      signal: AbortSignal.timeout(UPSTREAM_TIMEOUT_MS)
    });
  } catch {
    return failed(502, "upstream_unreachable");
  }
  if (!upstream.ok) {
    // The status alone; the body may repeat what was sent.
    console.error("ai-subtitles upstream", upstream.status);
    // Our own quota or spend cap, a bad key: nothing the viewer can fix by retrying at once.
    const ours = [400, 401, 402, 403, 404, 429].includes(upstream.status);
    return failed(ours ? 503 : 502, ours ? "not_available" : "upstream_error");
  }
  const reply = await upstream.json<GeminiReply>().catch(() => null);
  if (!reply) return failed(502, "upstream_error");
  const candidate = reply.candidates?.[0];
  const text = (candidate?.content?.parts ?? []).filter((part) => !part.thought).map((part) => part.text ?? "").join("").trim();
  // A content block carries no text: the app splits the batch and asks again, so it must not count twice.
  const used = text ? reserved.used : await usage.refund(month, count).catch(() => reserved.used);
  return {
    status: 200,
    body: {
      text,
      finishReason: candidate?.finishReason ?? "",
      blockReason: reply.promptFeedback?.blockReason ?? "",
      ...meter(used)
    }
  };
}

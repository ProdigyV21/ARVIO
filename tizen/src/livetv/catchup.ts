// Where a programme from the archive can be found (Android's IptvCatchup.kt): the address the list
// itself describes (catchup-source), what its kind of archive uses, and the forms Xtream panels know.
import { buildXtreamCatchupUrl } from "@/lib/iptv";
import type { AppSettings, IptvChannel, IptvProgram } from "@/lib/types";

const entities: Record<string, string> = { "&amp;": "&", "&quot;": '"', "&#34;": '"', "&apos;": "'", "&#39;": "'" };
const two = (value: number) => String(value).padStart(2, "0");
function datePart(at: number, pattern: string): string {
  const date = new Date(at);
  const parts: Record<string, string> = { yyyy: String(date.getUTCFullYear()), yy: two(date.getUTCFullYear() % 100), MM: two(date.getUTCMonth() + 1), dd: two(date.getUTCDate()), HH: two(date.getUTCHours()), mm: two(date.getUTCMinutes()), ss: two(date.getUTCSeconds()) };
  return pattern.replace(/'([^']*)'|yyyy|yy|MM|dd|HH|mm|ss/g, (part, plain) => plain ?? parts[part]);
}
const LETTERS: Record<string, string> = { Y: "yyyy", m: "MM", d: "dd", H: "HH", M: "mm", S: "ss" };

export function fromTemplate(channel: Pick<IptvChannel, "streamUrl">, source: string, program: Pick<IptvProgram, "startUtcMillis" | "endUtcMillis">, now: number, streamId = ""): string {
  const { startUtcMillis: start, endUtcMillis: end } = program, seconds = Math.max(1, Math.floor((end - start) / 1000)), unix = (at: number) => String(Math.floor(at / 1000));
  const values: Record<string, string> = {
    utc: unix(start), start: unix(start), end: unix(end), timestamp: unix(now), lutc: unix(now), duration: String(Math.max(1, Math.ceil(seconds / 60))), duration_sec: String(seconds),
    channel: streamId, channel_id: streamId, stream: streamId, stream_id: streamId
  };
  const made = source.replace(/&(?:amp|quot|apos|#34|#39);/g, (entity) => entities[entity])
    .replace(/\$?\{duration:(\d+)\}/g, (whole, by) => Number(by) ? String(Math.max(1, Math.floor(seconds / Number(by)))) : whole)
    .replace(/\$?\{(start|end):([^}]+)\}/g, (_, key, pattern) => datePart(key === "start" ? start : end, LETTERS[pattern] ?? pattern))
    .replace(/\{([YmdHMS])\}/g, (_, letter) => datePart(start, LETTERS[letter]))
    .replace(/\$?\{(\w+)\}/g, (whole, key) => values[key] ?? whole)
    .replace(/\$(start|timestamp|lutc|end|duration|channel_id|channel|stream_id|stream)/g, (_, key) => values[key]);
  if (made.startsWith("/")) { try { return new URL(channel.streamUrl).origin + made; } catch { return made; } }
  if (made.startsWith("?")) return channel.streamUrl.split("?")[0] + made;
  return made.startsWith("&") ? channel.streamUrl + made : made;
}

/** Every address worth trying, the most likely one first. */
export function catchupUrls(settings: AppSettings, channel: IptvChannel, program: IptvProgram, now = Date.now()): string[] {
  if (program.catchupAvailable === false || channel.catchupType === "none") return [];
  const panel = buildXtreamCatchupUrl(settings.iptvPlaylists, channel, program);
  const [, base, user, password, minutes, stamp, id] = panel?.match(/^(.*)\/timeshift\/([^/]+)\/([^/]+)\/(\d+)\/([^/]+)\/([^/.]+)\.m3u8$/) ?? [];
  const query = `username=${user}&password=${password}&stream=${id}&start=${stamp}&duration=${minutes}`;
  const own = panel ? [panel, ...(id ? [panel.replace(/m3u8$/, "ts"), `${base}/streaming/timeshift.php?${query}`, `${base}/timeshift.php?${query}`] : [])] : [];
  const kind = channel.catchupType?.trim().toLowerCase(), start = Math.floor(program.startUtcMillis / 1000), join = channel.streamUrl.includes("?") ? "&" : "?";
  return Array.from(new Set([
    ...(channel.catchupSource?.trim() ? [fromTemplate(channel, channel.catchupSource, program, now, id)] : []),
    ...(kind === "flussonic" || kind === "ts" ? [`${channel.streamUrl}${join}utc=${start}`] : kind === "append" || kind === "shift" ? [`${channel.streamUrl}${join}utc=${start}&lutc=${Math.floor(now / 1000)}`] : []),
    ...own
  ].map((url) => url.trim()).filter(Boolean)));
}
(globalThis as Record<string, unknown>).arvioCatchupUrl = (settings: AppSettings, channel: IptvChannel, program: IptvProgram) => catchupUrls(settings, channel, program)[0] ?? null;

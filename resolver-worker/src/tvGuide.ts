// GET /tv-guide/NL1: the public TV guide of one country, for the web app. The Android app reads
// the same files itself (AddonGuideRegions.kt); a browser cannot, because their server does not
// allow requests from web pages. The file is passed on as it is and unpacked in the browser, so
// this costs no computing time here, and Cloudflare's cache keeps the source from being asked
// more than a few times a day.

const SOURCE = "https://epgshare01.online/epgshare01/epg_ripper_";
/** The files change once a day. */
const CACHE_SECONDS = 6 * 60 * 60;

/** The guide file a path asks for, or null. Only a country file: two letters and a digit. */
export function guideFileOf(pathname: string): string | null {
  return /^\/tv-guide\/([A-Z]{2}[1-9])$/.exec(pathname)?.[1] ?? null;
}

export const guideSourceUrl = (file: string) => `${SOURCE}${file}.xml.gz`;

export async function tvGuide(file: string, load: typeof fetch = fetch): Promise<Response> {
  const source = await load(guideSourceUrl(file), {
    headers: { "user-agent": "ARVIO/1.0", accept: "application/gzip, application/xml" },
    signal: AbortSignal.timeout(20_000),
    // Only a good answer is kept: a missing file is asked again after a while.
    cf: { cacheEverything: true, cacheTtlByStatus: { "200-299": CACHE_SECONDS, "404": 600, "500-599": 0 } }
  } as RequestInit).catch(() => null);
  const type = source?.headers.get("content-type") ?? "";
  // A maintenance page also answers 200.
  if (!source?.ok || !source.body || /html/i.test(type)) {
    await source?.body?.cancel().catch(() => undefined);
    return new Response(JSON.stringify({ error: "guide_unavailable" }), { status: source?.status === 404 ? 404 : 502,
      headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" } });
  }
  return new Response(source.body, { headers: { "content-type": "application/gzip", "cache-control": `public, max-age=${CACHE_SECONDS}` } });
}

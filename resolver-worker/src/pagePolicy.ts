/** Keeps a relayed answer from running script on this domain when it is opened as a page. */
export const PAGE_POLICY = "sandbox; default-src 'none'; style-src 'unsafe-inline'";

/**
 * The policy for a relayed media answer. Plain video, audio and file types cannot run script and
 * get none, so opening or downloading them works as before. Everything else gets one: a page, an
 * SVG, an XML type, a list of types, or a type so vague that a browser guesses.
 */
export function pagePolicy(contentType: string): string | null {
  const passive = /^\s*(?:(?:video|audio)\/[\w.+-]+|application\/(?:octet-stream|mp4|ogg|x-matroska|vnd\.apple\.mpegurl|x-mpegurl))\s*(?:;[^,]*)?$/i;
  return !contentType || passive.test(contentType) ? null : PAGE_POLICY;
}

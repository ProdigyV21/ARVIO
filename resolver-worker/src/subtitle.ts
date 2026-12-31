export const MAX_SUBTITLE_BYTES = 2 * 1024 * 1024;

/** The body as text, or null when it is larger than any subtitle file: it is never read whole. */
export async function boundedText(response: Response, limit = MAX_SUBTITLE_BYTES): Promise<string | null> {
  if (Number(response.headers.get("content-length") ?? 0) > limit) {
    await response.body?.cancel();
    return null;
  }
  const reader = response.body?.getReader();
  if (!reader) return "";
  const decoder = new TextDecoder();
  let text = "";
  for (let bytes = 0; ; ) {
    const { done, value } = await reader.read();
    if (done) return text + decoder.decode();
    bytes += value.byteLength;
    if (bytes > limit) {
      await reader.cancel();
      return null;
    }
    text += decoder.decode(value, { stream: true });
  }
}

import test from "node:test";
import assert from "node:assert/strict";
import { guideFileOf, tvGuide } from "../src/tvGuide.ts";

test("only a country's guide file can be asked for", () => {
  assert.equal(guideFileOf("/tv-guide/NL1"), "NL1");
  for (const path of ["/tv-guide/", "/tv-guide/nl1", "/tv-guide/NL", "/tv-guide/ALL_SOURCES1", "/tv-guide/NL1/x", "/tv-guide/../NL1", "/tv-guide/NL1.xml.gz"]) assert.equal(guideFileOf(path), null, path);
});

test("the file is passed on unchanged and may be kept for hours", async () => {
  const bytes = new Uint8Array([0x1f, 0x8b, 1, 2, 3]);
  let asked;
  const reply = await tvGuide("NL1", async (url) => { asked = url; return new Response(bytes, { headers: { "content-type": "application/x-gzip" } }); });
  assert.equal(asked, "https://epgshare01.online/epgshare01/epg_ripper_NL1.xml.gz");
  assert.equal(reply.status, 200);
  assert.match(reply.headers.get("cache-control"), /max-age=21600/);
  assert.deepEqual(new Uint8Array(await reply.arrayBuffer()), bytes);
});

test("a missing file, a web page or a dead source is an error nobody caches", async () => {
  const cases = [[async () => new Response("no", { status: 404 }), 404], [async () => new Response("<html>", { headers: { "content-type": "text/html" } }), 502],
    [async () => new Response("busy", { status: 503 }), 502], [async () => { throw new Error("down"); }, 502]];
  for (const [load, status] of cases) {
    const reply = await tvGuide("NL1", load);
    assert.equal(reply.status, status);
    assert.equal(reply.headers.get("cache-control"), "no-store");
  }
});

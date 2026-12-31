import test from "node:test";
import assert from "node:assert/strict";
import { PAGE_POLICY, pagePolicy } from "../src/pagePolicy.ts";

test("video, audio and plain files are relayed as before", () => {
  for (const type of ["", "video/mp4", "video/mp2t", "video/x-matroska", "audio/mpeg; rate=44100", "application/octet-stream", "application/vnd.apple.mpegurl"]) {
    assert.equal(pagePolicy(type), null, type);
  }
});

test("anything a browser could run as a page is sandboxed", () => {
  for (const type of ["text/html", "TEXT/HTML; charset=utf-8", "application/xhtml+xml", "image/svg+xml", "application/dash+xml", "text/plain", "*/*", "unknown/unknown", "video/mp4, text/html", "video/mp4; a=b, text/html", "html"]) {
    assert.equal(pagePolicy(type), PAGE_POLICY, type);
  }
});

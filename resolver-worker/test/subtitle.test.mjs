import test from "node:test";
import assert from "node:assert/strict";
import { boundedText } from "../src/subtitle.ts";

const chunked = (chunks, onCancel = () => {}) => new Response(new ReadableStream({
  pull(controller) {
    const next = chunks.shift();
    if (next === undefined) controller.close(); else controller.enqueue(new TextEncoder().encode(next));
  },
  cancel: onCancel
}));

test("a subtitle file is read whole, also when a character is split between chunks", async () => {
  const bytes = new TextEncoder().encode("1\n00:00:01,000 --> 00:00:02,000\nÇa va ?\n");
  const split = bytes.indexOf(0xc3) + 1;
  const response = new Response(new ReadableStream({
    start(controller) { controller.enqueue(bytes.slice(0, split)); controller.enqueue(bytes.slice(split)); controller.close(); }
  }));
  assert.equal(await boundedText(response), "1\n00:00:01,000 --> 00:00:02,000\nÇa va ?\n");
  assert.equal(await boundedText(new Response(null)), "");
});

test("a body past the limit is given up, not read to the end", async () => {
  let cancelled = false;
  const chunks = Array(1000).fill("x".repeat(10));
  assert.equal(await boundedText(chunked(chunks, () => { cancelled = true; }), 25), null);
  assert.equal(cancelled, true);
  assert.ok(chunks.length > 990, "the rest was never asked for");
});

test("a body that says it is too large is not read at all", async () => {
  let pulled = false;
  const body = new ReadableStream({ pull(controller) { pulled = true; controller.close(); } }, { highWaterMark: 0 });
  assert.equal(await boundedText(new Response(body, { headers: { "content-length": "999" } }), 25), null);
  assert.equal(pulled, false);
});

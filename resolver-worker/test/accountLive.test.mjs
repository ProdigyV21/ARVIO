import test from "node:test";
import assert from "node:assert/strict";
import { changeMessage, parseChange, parseLiveToken, peersMessage, ticketFromProtocols } from "../src/accountLiveMessages.ts";

const account = "0123456789abcdef0123456789abcdef";
const token = (word, expiry = 2_000_000_000) => `${word}.${expiry}.${account}.keyid123.${"s".repeat(86)}`;

test("a ticket opens the channel, a ping announces, and neither passes for the other", () => {
  assert.equal(parseLiveToken(token("live1"), "live1", 1_900_000_000)?.account, account);
  assert.equal(parseLiveToken(token("live1"), "live1", 1_900_000_000)?.signedText, `live1.2000000000.${account}.keyid123`);
  assert.equal(parseLiveToken(token("live1"), "ping1", 1_900_000_000), null);
  assert.equal(parseLiveToken(token("v2"), "live1", 1_900_000_000), null);
});

test("an expired or malformed ticket is refused", () => {
  assert.equal(parseLiveToken(token("live1", 1_800_000_000), "live1", 1_900_000_000), null);
  for (const value of [null, "", "live1", token("live1").replace(account, "ann@arvio.dev")]) assert.equal(parseLiveToken(value, "live1"), null);
});

test("the ticket travels as the second subprotocol", () => {
  assert.equal(ticketFromProtocols("arvio-live, live1.x"), "live1.x");
  assert.equal(ticketFromProtocols("live1.x"), null);
  assert.equal(ticketFromProtocols(null), null);
});

test("messages carry only the version, the sender and the kind", () => {
  const change = parseChange({ revision: '"abc"', origin: "tv-1", kind: "progress", payload: { secret: 1 } });
  assert.deepEqual(JSON.parse(changeMessage(change)), { type: "changed", revision: '"abc"', origin: "tv-1", kind: "progress" });
  assert.deepEqual(parseChange({ origin: "<script>", kind: "x" }), { revision: null, origin: null, kind: "account" });
  assert.equal(peersMessage(-1), '{"type":"peers","peers":0}');
});

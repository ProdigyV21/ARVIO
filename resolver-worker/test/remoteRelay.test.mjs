import test from "node:test";
import assert from "node:assert/strict";
import { deviceName, MAX_COMMAND_CHARS, parseCommand, parseRemoteToken, parseState } from "../src/remoteRelayMessages.ts";

const account = "0123456789abcdef0123456789abcdef";
const signature = "s".repeat(86);
const owner = (expiry = 2_000_000_000) => `remote1.${expiry}.${account}.keyid123.${signature}`;
const guest = `guest1.2000000000.${account}.${"g".repeat(22)}.keyid123.${signature}`;
const now = 1_900_000_000;

test("only a remote or guest ticket may send commands", () => {
  assert.equal(parseRemoteToken(owner(), now)?.account, account);
  assert.equal(parseRemoteToken(owner(), now)?.signedText, `remote1.2000000000.${account}.keyid123`);
  assert.equal(parseRemoteToken(guest, now)?.guest, "g".repeat(22));
  assert.equal(parseRemoteToken(guest, now)?.signedText, guest.slice(0, guest.lastIndexOf(".")));
  // The ticket every signed-in device can get, the media ticket, and a ping.
  for (const word of ["live1", "v2", "ping1"]) assert.equal(parseRemoteToken(owner().replace("remote1", word), now), null);
});

test("an expired or malformed ticket is refused", () => {
  assert.equal(parseRemoteToken(owner(1_800_000_000), now), null);
  for (const value of [null, "", "remote1", owner().replace(account, "ann@arvio.dev"), guest.replace("guest1", "remote1")]) {
    assert.equal(parseRemoteToken(value, now), null);
  }
});

test("a command names one TV and is passed on without the envelope", () => {
  assert.deepEqual(parseCommand('{"to":"tv-living-1","command":{"t":"key","k":"ok"},"extra":1}'), { to: "tv-living-1", command: '{"t":"key","k":"ok"}' });
  for (const text of ["", "[]", "null", '{"command":{"t":"key"}}', '{"to":"tv-living-1","command":"ok"}', '{"to":"tv-living-1","command":[]}',
    '{"to":"*","command":{}}', '{"to":"tv-living-1","command":{"t":"key","type":"remotes","count":0}}', JSON.stringify({ to: "tv-living-1", command: { v: "x".repeat(MAX_COMMAND_CHARS) } })]) {
    assert.equal(parseCommand(text), null, text.slice(0, 60));
  }
});

test("a TV reports a state and nothing else", () => {
  assert.deepEqual(parseState('{"type":"state","playback":{"title":"Dune"}}'), { playback: { title: "Dune" } });
  assert.deepEqual(parseState('{"type":"state","playback":null}'), { playback: null });
  for (const text of ['{"type":"state"}', '{"type":"state","playback":"x"}', '{"type":"gone","playback":null}', "ping"]) assert.equal(parseState(text), null);
});

test("a TV's name is one short line", () => {
  assert.equal(deviceName("  Living\u0000 room\n "), "Living room");
  assert.equal(deviceName("x".repeat(100)).length, 60);
  assert.equal(deviceName(null), "TV");
});

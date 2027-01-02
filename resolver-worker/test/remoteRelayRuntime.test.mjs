import test from "node:test";
import assert from "node:assert/strict";
import http from "node:http";
import { webcrypto } from "node:crypto";
import { fileURLToPath } from "node:url";
import { unstable_dev } from "wrangler";

// The Worker and its Durable Object in Cloudflare's own runtime: sockets, tickets and closing codes
// only exist there.
const ALGORITHM = { name: "ECDSA", namedCurve: "P-256" };
const pair = await webcrypto.subtle.generateKey(ALGORITHM, true, ["sign", "verify"]);
const jwk = await webcrypto.subtle.exportKey("jwk", pair.publicKey);
const ann = "a".repeat(32), bo = "b".repeat(32);
const inSeconds = (seconds) => Math.floor(Date.now() / 1000) + seconds;

async function ticket(kind, account, expiry = inSeconds(300)) {
  const text = `${kind}.${expiry}.${account}.testkey1`;
  const signature = await webcrypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, pair.privateKey, Buffer.from(text));
  return `${text}.${Buffer.from(signature).toString("base64url")}`;
}

let worker, keys;
const open = [];
test.before(async () => {
  keys = http.createServer((_, response) => response.end(JSON.stringify({ keys: [{ ...jwk, kid: "testkey1" }] })));
  await new Promise((done) => keys.listen(0, "127.0.0.1", done));
  worker = await unstable_dev(fileURLToPath(new URL("../src/index.ts", import.meta.url)), {
    config: fileURLToPath(new URL("../wrangler.toml", import.meta.url)), local: true, persist: false, logLevel: "error",
    vars: { STREAM_TICKET_KEYS_URL: `http://127.0.0.1:${keys.address().port}/` },
    experimental: { disableExperimentalWarning: true, testMode: false }
  });
});
test.after(async () => { open.forEach((socket) => socket.close()); await worker?.stop(); keys?.close(); });

/** A socket that keeps what it hears; `next(type)` waits for the next message of that kind. */
async function connect(path, protocolTicket) {
  const socket = new WebSocket(`ws://${worker.address}:${worker.port}${path}`, ["arvio-live", protocolTicket]);
  open.push(socket);
  const heard = [], waiting = [];
  socket.onmessage = ({ data }) => { heard.push(JSON.parse(data)); waiting.splice(0).forEach((check) => check()); };
  const closed = new Promise((done) => { socket.onclose = (event) => done(event.code); });
  const next = async (wanted) => {
    for (;;) {
      const at = heard.findIndex(wanted);
      if (at >= 0) return heard.splice(at, 1)[0];
      await new Promise((done) => waiting.push(done));
    }
  };
  // Node 22 reports a refused socket only as an error, without closing it.
  const opened = await new Promise((done) => { socket.onopen = () => done(true); socket.onerror = () => done(false); });
  return { opened, closed, heard, next, send: (value) => socket.send(JSON.stringify(value)), close: () => socket.close() };
}

test("a command reaches the one TV of the same account, and its answer comes back", { timeout: 30_000 }, async () => {
  const tv = await connect("/remote/tv?id=living-room&name=Living%20room", await ticket("live1", ann));
  const otherTv = await connect("/remote/tv?id=bedroom-tv", await ticket("live1", ann));
  const neighbour = await connect("/remote/tv?id=living-room", await ticket("live1", bo));
  const remote = await connect("/remote/control", await ticket("remote1", ann));
  assert.ok(tv.opened && otherTv.opened && neighbour.opened && remote.opened);
  await tv.next((message) => message.type === "remotes" && message.count === 1);
  remote.send({ to: "living-room", command: { t: "key", k: "ok" } });
  const pressed = await tv.next((message) => message.t);
  assert.deepEqual(pressed, { t: "key", k: "ok", from: pressed.from });
  tv.send({ type: "state", profile: true, playback: { title: "Dune" } });
  assert.deepEqual(await remote.next((message) => message.type === "state"), { type: "state", id: "living-room", name: "Living room", typing: false, profile: true, playback: { title: "Dune" } });
  // A TV's ticket, which every signed-in device can get, sends nothing.
  otherTv.send({ to: "living-room", command: { t: "home" } });
  remote.send({ to: "living-room", command: { t: "key", k: "back" } });
  assert.equal((await tv.next((message) => message.t)).k, "back");
  assert.ok(![...otherTv.heard, ...neighbour.heard].some((message) => message.t));
  tv.close();
  assert.deepEqual(await remote.next((message) => message.type === "gone"), { type: "gone", id: "living-room" });
});

test("what one remote looked up reaches no other", { timeout: 30_000 }, async () => {
  const tv = await connect("/remote/tv?id=kitchen-tv", await ticket("live1", ann));
  const host = await connect("/remote/control", await ticket("remote1", ann)), other = await connect("/remote/control", await ticket("remote1", ann));
  host.send({ to: "kitchen-tv", command: { t: "browse", what: "search", q: "dune", r: 1 } });
  const { from, r } = await tv.next((message) => message.t === "browse");
  tv.send({ type: "answer", to: from, r, status: 200, body: { items: [] } });
  assert.deepEqual(await host.next((message) => message.type === "answer"), { type: "answer", id: "kitchen-tv", r: 1, status: 200, body: { items: [] } });
  tv.send({ type: "state", playback: null });
  await other.next((message) => message.type === "state");
  assert.ok(!other.heard.some((message) => message.type === "answer"));
  for (const socket of [tv, host, other]) socket.close();
});

test("only a remote ticket opens a remote, and only until it ends", { timeout: 30_000 }, async () => {
  assert.equal((await connect("/remote/control", await ticket("live1", ann))).opened, false);
  assert.equal((await connect("/remote/control", (await ticket("remote1", ann)).replace(ann, bo))).opened, false);
  const brief = await connect("/remote/control", await ticket("remote1", ann, inSeconds(3)));
  assert.equal(brief.opened, true);
  await new Promise((done) => setTimeout(done, 3_100));
  brief.send({ to: "living-room", command: { t: "home" } });
  assert.equal(await brief.closed, 4001);
});

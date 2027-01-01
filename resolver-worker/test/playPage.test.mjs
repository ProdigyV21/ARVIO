import test from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { runInNewContext } from "node:vm";
import { playPage } from "../src/playPage.ts";

test("the player page is served without https only", async () => {
  const secure = await playPage(new URL("https://play.arvio.tv/"));
  assert.equal(secure.status, 302);
  assert.equal(secure.headers.get("location"), "http://play.arvio.tv/");
  assert.equal((await playPage(new URL("http://play.arvio.tv/other"))).status, 404);
});

test("only its own script runs, and it can reach nothing but media", async () => {
  const page = await playPage(new URL("http://play.arvio.tv/"));
  const html = await page.text();
  const policy = page.headers.get("content-security-policy");
  const script = html.match(/<script>([\s\S]*?)<\/script>/)[1];
  assert.ok(policy.includes(`script-src 'sha256-${createHash("sha256").update(script).digest("base64")}'`));
  assert.match(policy, /default-src 'none'/);
  assert.doesNotMatch(policy, /connect-src|unsafe-inline/);
  assert.doesNotMatch(script, /innerHTML|document\.write|eval\(/);
});

test("each address is tried with and without CORS, and the message comes last", async () => {
  const html = await (await playPage(new URL("http://play.arvio.tv/"))).text();
  const opened = [], on = {}, note = { hidden: true };
  const video = {
    crossOrigin: null, removeAttribute() { this.crossOrigin = null; }, play() {}, addEventListener: (name, run) => { on[name] = run; },
    set src(url) { opened.push([url, this.crossOrigin]); }
  };
  const item = { title: "x", urls: ["https://a.example/1.m3u8", "http://b.example/1.m3u8"], failed: "no" };
  runInNewContext(html.match(/<script>([\s\S]*?)<\/script>/)[1], {
    document: { getElementById: (id) => id === "v" ? video : id === "n" ? note : {} },
    location: { hash: "#" + encodeURIComponent(JSON.stringify(item)), pathname: "/" },
    sessionStorage: { setItem() {} }, history: { replaceState() {} }, setTimeout
  });
  for (let i = 0; i < 4; i++) { assert.equal(note.hidden, true); on.error(); }
  assert.deepEqual(opened, [["https://a.example/1.m3u8", "anonymous"], ["https://a.example/1.m3u8", null], ["http://b.example/1.m3u8", null], ["http://b.example/1.m3u8", "anonymous"]]);
  assert.equal(note.textContent, "no");
});

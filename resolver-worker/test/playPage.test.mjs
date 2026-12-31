import test from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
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

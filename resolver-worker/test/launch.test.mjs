import test from "node:test";
import assert from "node:assert/strict";
import { launchHtml } from "../src/launch.ts";

test("only a player app's own link gets a launch page", () => {
  for (const to of ["", "https://example.org/", "javascript:alert(1)", " vlc-x-callback://x", "vlc://x"]) assert.equal(launchHtml(to), null, to);
  assert.match(launchHtml("infuse://x-callback-url/play?url=https%3A%2F%2Fexample.org%2Fa.mkv"), /Open in Infuse/);
});

test("the link cannot end the page's script and start its own", () => {
  const html = launchHtml('vlc-x-callback://x</script><script>alert(document.domain)</script>"><img src=x onerror=alert(1)>');
  // One script block, as written by the page itself.
  assert.equal(html.match(/<script/g).length, 1);
  assert.equal(html.match(/<\/script>/g).length, 1);
  assert.doesNotMatch(html, /<img/);
});

test("the page still opens the link it was given", () => {
  const to = "vlc-x-callback://x-callback-url/stream?url=https%3A%2F%2Fexample.org%2Fa.mkv&sub=<b>";
  const script = launchHtml(to).match(/window\.location\.href = (".*?"); }, 80\)/)[1];
  assert.equal(JSON.parse(script), to);
});

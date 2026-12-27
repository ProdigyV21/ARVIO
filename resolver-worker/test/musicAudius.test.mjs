import test from "node:test";
import assert from "node:assert/strict";
import { audiusAddon } from "../src/musicAudius.ts";

const BASE = "https://resolve.example/music/audius";
const get = (path) => new Request(`${BASE}/${path}`);

/** Stands in for Audius: [routes] maps a path to its data; counts what is asked. */
function audius(routes) {
  const asked = [];
  globalThis.fetch = async (input) => {
    const url = new URL(String(input));
    asked.push(url.pathname);
    const data = routes[url.pathname];
    return data === undefined ? new Response("no", { status: 404 }) : Response.json({ data: typeof data === "function" ? data() : data });
  };
  return asked;
}

function edge() {
  const kept = new Map();
  globalThis.caches = { default: {
    async match(key) { return kept.get(key.url)?.clone(); },
    async put(key, response) { kept.set(key.url, response); }
  } };
  return kept;
}

test("the artist page asks for everything at once and prefers albums", async () => {
  delete globalThis.caches;
  audius({ "/v1/users/u1": { id: "u1", name: "Band", track_count: 3 }, "/v1/users/u1/albums": [{ id: "a", playlist_name: "LP" }], "/v1/users/u1/playlists": [{ id: "p", playlist_name: "Mix" }] });
  const { meta } = await (await audiusAddon(get("meta/artist/u1.json"))).json();
  assert.deepEqual(meta.albums.map((a) => a.id), ["user-tracks:u1", "playlist:a"]);
});

test("a song found by searching carries its stream", async () => {
  delete globalThis.caches;
  audius({ "/v1/tracks/search": [{ id: "t1", title: "Song" }, { id: "t2", title: "Paid", is_streamable: false }], "/v1/playlists/search": [], "/v1/users/search": [] });
  const { metas } = await (await audiusAddon(get("catalog/music/search/search=Song.json"))).json();
  assert.equal(metas.length, 1);
  assert.match(metas[0].streams[0].url, /\/v1\/tracks\/t1\/stream\?app_name=ARVIO$/);
});

test("an answer is kept at the edge, and an old one is sent while it is renewed", async () => {
  const kept = edge();
  let round = 0;
  const asked = audius({ "/v1/playlists/trending": () => [{ id: "p", playlist_name: `Round ${++round}` }] });
  const work = [];
  const later = (promise) => work.push(promise);
  const name = async () => (await (await audiusAddon(get("catalog/music/playlists.json"), later)).json()).metas[0].name;
  assert.equal(await name(), "Round 1");
  await Promise.all(work);
  assert.equal(await name(), "Round 1");
  assert.equal(asked.length, 1);
  const [key, response] = [...kept][0];
  response.headers.set("x-arvio-stored-at", String(Date.now() - 3600_000));
  kept.set(key, response);
  assert.equal(await name(), "Round 1");
  while (work.length) await work.shift();
  assert.equal(await name(), "Round 2");
});

test("a failure is not kept", async () => {
  const kept = edge();
  audius({});
  const response = await audiusAddon(get("catalog/music/playlists.json"));
  assert.equal(response.status, 502);
  assert.equal(response.headers.get("Cache-Control"), "no-store");
  assert.equal(kept.size, 0);
});

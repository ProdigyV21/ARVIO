import test from "node:test";
import assert from "node:assert/strict";
import { assistant, cleanChanges, costMicros, ownKeyAssistant, parseAssistantRequest, readReply } from "../src/assistant.ts";
import { resolveCatalog } from "../src/assistantCatalogs.ts";

const NOW = new Date("2026-12-24T12:00:00Z");
const ENV = { ANTHROPIC_API_KEY: "test-key", TMDB_API_KEY: "tmdb-key", ASSISTANT_MONTHLY_REQUESTS: "30", ASSISTANT_MONTHLY_BUDGET_USD: "80" };
const SPEC = {
  title: "Romantiek 2010-2014", media: "tv", genres: ["romance"], genre_match: "all", exclude_genres: ["animation"], keywords: [], people: [], companies: [],
  networks: [], language: "", country: "", year_from: 2010, year_to: 2014, min_rating: 0, sort: "imdb_rating", limit: 0,
  runtime_min: 0, runtime_max: 0, hide_watched: false, show: "row", titles: []
};

function counter(start = 0) {
  let used = start;
  return {
    get used() { return used; },
    async read() { return used; },
    async reserve(_month, count, limit) {
      if (used + count > limit) return { used, allowed: false };
      used += count;
      return { used, allowed: true };
    },
    async refund(_month, count) { return (used = Math.max(0, used - count)); }
  };
}
const counters = ({ requests = 0, lookups = 0, budget = 0 } = {}) => ({ requests: counter(requests), lookups: counter(lookups), budget: counter(budget) });
const post = (body) => new Request("https://resolve.example/ai/assistant", { method: "POST", body: JSON.stringify(body) });

const NO_LOOKUP = { words: [], groups: [], guide: { on: false, words: [], from: "", to: "" }, recap: { title: "", year: 0, season: 0, episode: 0 } };
const answer = (value) => ({ reply: "Voorstel.", catalogs: [], changes: [], lookup: NO_LOOKUP, ...value });
const claude = (value, extra = {}) => Response.json({
  id: "msg_1", type: "message", role: "assistant", model: "claude-haiku-5-5", stop_reason: "end_turn", stop_sequence: null,
  content: [{ type: "thinking", thinking: "", signature: "x" }, { type: "text", text: JSON.stringify(value) }],
  usage: { input_tokens: 2_000, output_tokens: 400, cache_creation_input_tokens: 0, cache_read_input_tokens: 0 }, ...extra
});

/** Stands in for Claude, TMDB and the rating service. */
function world(reply, tmdb = {}) {
  const calls = [];
  const fetcher = async (input, init) => {
    const url = new URL(typeof input === "string" ? input : input.url ?? input);
    calls.push({ url, body: init?.body ? JSON.parse(init.body) : null, headers: new Headers(init?.headers) });
    if (url.hostname === "api.anthropic.com") return typeof reply === "function" ? reply(calls.at(-1)) : claude(reply);
    if (url.hostname === "api.agregarr.org") return Response.json(url.searchParams.getAll("id").flatMap((id) => (id === "tt3" ? [] : [{ imdbId: id, rating: { tt1: 7.1, tt2: 8.6 }[id] ?? 5 }])));
    const path = url.pathname.replace("/3", "");
    const value = tmdb[path] ?? (path.endsWith("/external_ids") ? { imdb_id: `tt${path.split("/")[2]}` } : { results: [] });
    return Response.json(typeof value === "function" ? value(url) : value);
  };
  return { fetcher, calls, tmdb: () => calls.filter((call) => call.url.hostname === "api.themoviedb.org") };
}
const show = (id, name, extra = {}) => ({ id, name, first_air_date: "2012-01-01", vote_count: 100 - id, vote_average: 7, popularity: id, genre_ids: [18], poster_path: `/p${id}.jpg`, ...extra });
const onePage = (results) => (url) => ({ results: url.searchParams.get("page") === "1" ? results : [], total_results: results.length });

test("the romance example becomes a fixed list, best IMDb rating first", async () => {
  const all = counters();
  const { fetcher, calls, tmdb } = world(answer({ catalogs: [SPEC] }), {
    "/search/keyword": { results: [{ id: 1, name: "tragic romance" }, { id: 9840, name: "romance" }] },
    "/discover/tv": onePage([show(1, "One"), show(2, "Two"), show(3, "Unrated")])
  });
  const reply = await assistant(post({ message: "Ik wil een catalog met romance series van 2010 tot 2014 sorted by imdb rating high to low", locale: "nl-NL" }), ENV, all, { now: NOW, fetcher });
  assert.equal(reply.status, 200);
  const [catalog] = reply.body.catalogs;
  assert.equal(catalog.sourceRef, "tmdb:titles:t2,t1");
  assert.equal(catalog.live, false);
  assert.equal(catalog.count, 2);
  assert.deepEqual(catalog.preview[0], { id: 2, type: "tv", title: "Two", year: 2012, poster: "/p2.jpg", rating: "8.6" });
  const discover = tmdb().find((call) => call.url.pathname.endsWith("/discover/tv")).url.searchParams;
  assert.equal(discover.get("with_keywords"), "9840");
  assert.equal(discover.get("without_genres"), "16");
  assert.equal(discover.get("first_air_date.gte"), "2010-01-01");
  assert.equal(discover.get("first_air_date.lte"), "2014-12-31");
  assert.equal(discover.get("language"), "nl-NL");

  const sent = calls.find((call) => call.url.hostname === "api.anthropic.com");
  assert.equal(sent.headers.get("authorization"), "Bearer test-key");
  assert.equal(sent.body.model, "claude-haiku-5-5");
  assert.equal(sent.body.output_config.effort, "medium");
  assert.deepEqual([reply.body.used, reply.body.limit, reply.body.resetsAt], [1, 30, "2027-01-01T00:00:00.000Z"]);
  // 2,000 tokens in and 400 out: 400 millionths of a dollar, and nothing of the reservation left behind.
  assert.equal(all.budget.used, 400);
});

test("other orders stay live, with the limit in the reference", async () => {
  const { fetcher } = world(null, { "/discover/movie": { results: [{ id: 5, title: "Film", release_date: "2026-01-01" }], total_results: 9_000 } });
  const spec = { ...SPEC, media: "movie", genres: ["comedy", "drama"], sort: "newest", year_from: 0, year_to: 2015, exclude_genres: [] };
  const live = await resolveCatalog(spec, { tmdbKey: "k", fetcher });
  assert.equal(live.sourceRef, "tmdb:discover:movie?include_adult=false&sort_by=primary_release_date.desc&with_genres=35%2C18&primary_release_date.lte=2015-12-31&vote_count.gte=5");
  assert.equal(live.count, 200);
  assert.equal(live.live, true);
  const capped = await resolveCatalog({ ...spec, media: "both", limit: 10 }, { tmdbKey: "k", fetcher });
  const { fetcher: spy, tmdb } = world(null);
  const newest = await resolveCatalog({ ...spec, year_to: 0 }, { tmdbKey: "k", fetcher: spy });
  assert.match(newest.sourceRef, /primary_release_date\.lte=today/);
  assert.match(tmdb().at(-1).url.searchParams.get("primary_release_date.lte"), /^\d{4}-\d\d-\d\d$/);
  assert.match(capped.sourceRef, /^tmdb:discover:movie\?limit=10&include_adult=.*\|tv\?include_adult=/);
});

const ANIME = { ...SPEC, title: "Trending anime", genres: ["animation"], exclude_genres: [], language: "ja", year_from: 0, year_to: 0, sort: "trending_today" };
const trendingPages = (url) => ({
  results: {
    1: [show(1, "Drama"), show(2, "Anime", { genre_ids: [16, 10765], original_language: "ja" }), show(3, "Cartoon", { genre_ids: [16], original_language: "en" })],
    25: [show(2, "Anime", { genre_ids: [16, 10765], original_language: "ja" }), show(4, "Deep down", { genre_ids: [16], original_language: "ja", first_air_date: "" })]
  }[url.searchParams.get("page")] ?? []
});

test("trending is TMDB's own list of today, narrowed by hand", async () => {
  const { fetcher, tmdb } = world(null, { "/trending/tv/day": trendingPages });
  const found = await resolveCatalog(ANIME, { tmdbKey: "k", fetcher });
  assert.equal(found.sourceRef, "tmdb:discover:tv?include_adult=false&sort_by=trending.day&with_genres=16&with_original_language=ja");
  assert.deepEqual([found.live, found.count, found.preview.map((title) => title.id)], [true, 2, [2, 4]]);
  assert.ok(tmdb().every((call) => call.url.pathname === "/3/trending/tv/day"));
  const week = await resolveCatalog({ ...ANIME, sort: "trending_week", year_from: 2012, limit: 1 }, { tmdbKey: "k", fetcher: world(null, { "/trending/tv/week": trendingPages }).fetcher });
  assert.match(week.sourceRef, /limit=1&.*sort_by=trending\.week.*first_air_date\.gte=2012-01-01/);
  assert.deepEqual(week.preview.map((title) => title.id), [2]);
});

test("what TMDB's trending list cannot be narrowed by follows popularity", async () => {
  const { fetcher } = world(null, { "/search/keyword": { results: [{ id: 9840, name: "romance" }] }, "/discover/tv": onePage([show(1, "One")]) });
  const found = await resolveCatalog({ ...SPEC, sort: "trending_today" }, { tmdbKey: "k", fetcher });
  assert.match(found.sourceRef, /sort_by=popularity\.desc/);
  assert.equal(found.count, 1);
});

test("the assistant knows where rows come from, and what it made before", async () => {
  const { fetcher, calls } = world(answer({ catalogs: [ANIME] }), { "/trending/tv/day": trendingPages });
  const first = await assistant(post({ message: "trending anime", catalogs: [{ ref: "c1", title: "Trending in Shows", source: "MDBList list trakt-s-trending-shows" }, { ref: "c2", title: "Old app" }] }), ENV, counters(), { now: NOW, fetcher });
  assert.match(calls[0].body.messages[0].content, /c1 Trending in Shows \[MDBList list trakt-s-trending-shows\]\nc2 Old app\n/);
  assert.deepEqual(JSON.parse(first.body.memo).made, [{
    title: "Trending anime", count: 2, source: "live TMDB list tv?include_adult=false&sort_by=trending.day&with_genres=16&with_original_language=ja",
    first: ["Anime (2012, 7.0)", "Deep down (?, 7.0)"]
  }]);
});

test("series with a person come from their credits, without talk shows", async () => {
  const { fetcher } = world(null, {
    "/search/person": { results: [{ id: 7, name: "Jane Doe" }] },
    "/person/7/tv_credits": { cast: [show(1, "Drama"), show(2, "Late night", { genre_ids: [10767] }), show(4, "Too late", { first_air_date: "2020-01-01" })], crew: [show(1, "Drama")] }
  });
  const found = await resolveCatalog({ ...SPEC, genres: [], people: ["Jane Doe"], sort: "popularity" }, { tmdbKey: "k", fetcher });
  assert.equal(found.sourceRef, "tmdb:titles:t1");
});

test("names TMDB does not know give an empty proposal, not unrelated titles", async () => {
  const { fetcher } = world(null, { "/discover/movie": { results: [{ id: 5, title: "Film" }] } });
  const found = await resolveCatalog({ ...SPEC, media: "movie", genres: [], people: ["Nobody Atall"], sort: "popularity" }, { tmdbKey: "k", fetcher });
  assert.equal(found.count, 0);
  assert.deepEqual(found.notFound, ["Nobody Atall"]);
});

test("titles the model names are checked against TMDB, in its order", async () => {
  const { fetcher } = world(null, {
    "/search/movie": (url) => ({ results: url.searchParams.get("query") === "Heat" ? [{ id: 1, title: "Heat", release_date: "1986-01-01" }, { id: 949, title: "Heat", release_date: "1995-12-15" }] : [] })
  });
  const spec = { ...SPEC, media: "movie", genres: [], sort: "as_listed", titles: [{ title: "Made up", year: 2001, media: "movie" }, { title: "Heat", year: 1995, media: "movie" }] };
  const found = await resolveCatalog(spec, { tmdbKey: "k", fetcher });
  assert.equal(found.sourceRef, "tmdb:titles:m949");
  assert.deepEqual(found.notFound, ["Made up"]);
});

const GUIDE = {
  message: "Alleen Nederlandse zenders",
  playlists: [{ ref: "p1", name: "Mijn lijst" }],
  groups: [{ ref: "g1", playlist: "p1", name: "NL | Algemeen", count: 40 }, { ref: "g2", playlist: "p1", name: "UK | News", count: 20, hidden: true }],
  catalogs: [{ ref: "c1", title: "Trending" }]
};
const change = (value) => ({ type: "group_hide", targets: [], name: "", position: 0, minutes: 0, source: "", ...value });

test("changes only ever point at what the app sent", () => {
  const input = parseAssistantRequest(JSON.stringify({ ...GUIDE, channels: [{ ref: "h1", name: "NPO 1" }, { ref: "h2", name: "NPO 1 HD" }] }));
  assert.deepEqual(cleanChanges([
    change({ type: "group_show_only", targets: ["g1", "g99", "g1", "c1"] }),
    change({ type: "group_hide", targets: ["g77"] }),
    change({ type: "group_rename", targets: ["g1", "g2"], name: "  Nederland\n" }),
    change({ type: "group_rename", targets: ["g1"] }),
    change({ type: "guide_use", targets: ["h2"], source: "h1" }),
    change({ type: "guide_use", targets: ["h2"], source: "h9" }),
    change({ type: "guide_offset", targets: ["p1"], minutes: 70 }),
    change({ type: "catalog_move", targets: ["c1"], position: 9 })
  ], input), [
    change({ type: "group_show_only", targets: ["g1"] }),
    change({ type: "group_rename", targets: ["g1"], name: "Nederland" }),
    change({ type: "guide_use", targets: ["h2"], source: "h1" }),
    change({ type: "guide_offset", targets: ["p1"], minutes: 60 }),
    change({ type: "catalog_move", targets: ["c1"], position: 1 })
  ]);
});

test("a channel lookup is one request, not two", async () => {
  const all = counters({ requests: 4 });
  const first = await assistant(post(GUIDE), ENV, all, { now: NOW, fetcher: world(answer({ lookup: { words: ["npo 1", ""], groups: ["g1", "g9"] }, changes: [change({ targets: ["g1"] })] })).fetcher });
  assert.deepEqual(first.body.lookup, { words: ["npo 1"], groups: ["g1"] });
  assert.deepEqual(first.body.changes, []);
  assert.equal(first.body.used, 5);
  const { fetcher, calls } = world(answer({ lookup: { words: ["again"], groups: [] }, changes: [change({ type: "channel_favorite", targets: ["h1"] })] }));
  const second = await assistant(post({ ...GUIDE, channels: [{ ref: "h1", name: "NPO 1", group: "NL | Algemeen" }] }), ENV, all, { now: NOW, fetcher });
  assert.equal(second.body.lookup, null);
  assert.equal(second.body.changes.length, 1);
  assert.equal(second.body.used, 5);
  assert.equal(all.lookups.used, 1);
  const { content } = calls[0].body.messages.at(-1);
  assert.match(content, /g2 UK \| News \(20\) hidden/);
  assert.match(content, /h1 NPO 1 \[NL \| Algemeen\] no guide/);
});

test("references behind a name are left out of the reply", async () => {
  const { fetcher } = world(answer({ reply: "Trending (c1) staat boven NL | Algemeen (g1, g2). Kijk (h264) of (c9) na." }));
  const { body } = await assistant(post(GUIDE), ENV, counters(), { now: NOW, fetcher });
  assert.equal(body.reply, "Trending staat boven NL | Algemeen. Kijk (h264) of (c9) na.");
});

test("earlier turns go along", async () => {
  const { fetcher, calls } = world(answer({}));
  await assistant(post({ message: "Maak er 20 van", turns: [{ user: "Komedies", memo: "{\"reply\":\"x\"}" }, { user: "zonder antwoord" }] }), ENV, counters(), { now: NOW, fetcher });
  assert.deepEqual(calls[0].body.messages.map((message) => message.role), ["user", "assistant", "user"]);
});

test("the member's limit and the shared budget both stop the call", async () => {
  const fetcher = () => assert.fail("called");
  const spent = await assistant(post(GUIDE), ENV, counters({ requests: 30 }), { now: NOW, fetcher });
  assert.deepEqual([spent.status, spent.body.error, spent.body.used], [429, "monthly_limit", 30]);
  const all = counters({ requests: 3, budget: 79_990_000 });
  const paused = await assistant(post(GUIDE), ENV, all, { now: NOW, fetcher });
  assert.deepEqual([paused.status, paused.body.error, paused.body.used], [503, "monthly_budget", 3]);
  assert.equal(all.requests.used, 3);
  assert.equal(all.budget.used, 79_990_000);
});

test("failed requests are given back", async () => {
  for (const [reply, status, error, cost] of [
    [() => Response.json({ type: "error", error: { type: "authentication_error", message: "no" } }, { status: 401 }), 503, "not_available", 0],
    [() => Response.json({ type: "error", error: { type: "api_error", message: "no" } }, { status: 500, headers: { "retry-after-ms": "1" } }), 502, "upstream_error", 0],
    [() => claude(answer({}), { stop_reason: "refusal" }), 502, "refused", 400],
    [() => claude(answer({}), { stop_reason: "max_tokens" }), 502, "upstream_error", 400]
  ]) {
    const all = counters({ requests: 3 });
    const result = await assistant(post(GUIDE), ENV, all, { now: NOW, fetcher: world(reply).fetcher });
    assert.deepEqual([result.status, result.body.error, result.body.used], [status, error, 3]);
    assert.equal(all.budget.used, cost);
  }
});

test("a key for the whole organization runs in the default workspace", async () => {
  const { fetcher, calls } = world(({ url, headers }) => {
    if (url.pathname === "/v1/organizations/workspaces") {
      assert.equal(url.searchParams.get("include_default"), "true");
      assert.equal(headers.get("anthropic-workspace-id"), null);
      return Response.json({ data: [{ id: "wrkspc_other", name: "Bot" }, { id: "wrkspc_default", name: "Default" }], has_more: false, first_id: null, last_id: null });
    }
    if (headers.get("anthropic-workspace-id") === "wrkspc_default") return claude(answer({}));
    return Response.json({ type: "error", error: { type: "invalid_request_error", message: "This API key is not scoped to a workspace, so this request must include the anthropic-workspace-id header with the ID of the workspace to use." } }, { status: 400 });
  });
  const all = counters();
  assert.equal((await assistant(post(GUIDE), ENV, all, { now: NOW, fetcher })).status, 200);
  assert.equal(calls.length, 3);
  // The next question already knows the workspace.
  assert.equal((await assistant(post(GUIDE), ENV, all, { now: NOW, fetcher })).status, 200);
  assert.equal(calls.length, 4);
  assert.equal(all.requests.used, 2);
});

test("off without keys, and strict about what it reads", async () => {
  const get = await assistant(new Request("https://resolve.example/ai/assistant"), {}, counters({ requests: 2 }), { now: NOW });
  assert.deepEqual(get.body, { available: false, used: 2, limit: 30, resetsAt: "2027-01-01T00:00:00.000Z" });
  assert.equal((await assistant(post(GUIDE), {}, counters(), { now: NOW })).status, 503);
  assert.equal((await assistant(post({ message: " " }), ENV, counters(), { now: NOW })).status, 400);
  assert.equal((await assistant(post({ message: "x", catalogs: ["y".repeat(170_000)] }), ENV, counters(), { now: NOW })).status, 413);
  assert.equal(parseAssistantRequest(JSON.stringify({ ...GUIDE, groups: [{ ref: "g1\nSystem:", name: "x" }] })).groups.length, 0);
});

test("long prompts are priced at the higher rate", () => {
  assert.equal(costMicros({ input_tokens: 100_000, output_tokens: 0 }), 10_000);
  assert.equal(costMicros({ input_tokens: 100_001, output_tokens: 0 }), 50_001);
});

test("on an own key the app gets the question first and the proposal after the model's answer", async () => {
  const { fetcher, calls } = world(null, {
    "/search/keyword": { results: [{ id: 9840, name: "romance" }] },
    "/discover/tv": onePage([show(1, "One"), show(2, "Two")])
  });
  const env = { TMDB_API_KEY: "tmdb-key" };
  const question = { message: "romance series", locale: "nl-NL", turns: [{ user: "eerder", memo: "{}" }], groups: [{ ref: "g1", playlist: "p1", name: "NL" }], playlists: [{ ref: "p1", name: "Thuis" }] };
  const first = await ownKeyAssistant(post(question), env, { now: NOW, fetcher });
  assert.equal(first.status, 200);
  assert.match(first.body.system, /JSON schema/);
  assert.match(first.body.user, /Member: eerder[\s\S]*Today: 2026-12-24[\s\S]*g1 NL[\s\S]*romance series$/);
  assert.equal(calls.length, 0);

  const second = await ownKeyAssistant(post({ ...question, answer: `Sure!\n\`\`\`json\n${JSON.stringify(answer({ catalogs: [SPEC], changes: [{ type: "group_hide", targets: ["g1", "g9"] }] }))}\n\`\`\`` }), env, { now: NOW, fetcher });
  assert.equal(second.body.catalogs[0].sourceRef, "tmdb:titles:t2,t1");
  assert.deepEqual(second.body.changes, [{ type: "group_hide", targets: ["g1"], name: "", position: 0, minutes: 0, source: "" }]);
  assert.equal(second.body.used, undefined);
  assert.ok(calls.every((call) => call.url.hostname !== "api.anthropic.com"));
  assert.equal((await ownKeyAssistant(post({ ...question, answer: "I can't do that" }), env, { fetcher })).status, 422);
  assert.equal((await ownKeyAssistant(post(question), {}, { fetcher })).status, 503);
});

test("a sloppy answer is read field by field", () => {
  const reply = readReply(JSON.stringify({ reply: "Ok", catalogs: [{ title: "X", genres: ["Romance", "Heist"], year_from: "2010", media: "series" }, "nonsense"], changes: [{ type: "format_disk", targets: ["g1"] }] }));
  assert.equal(reply.catalogs.length, 1);
  const [spec] = reply.catalogs;
  assert.deepEqual([spec.media, spec.genres, spec.keywords, spec.year_from, spec.year_to, spec.sort, spec.titles], ["both", ["romance"], ["Heist"], 2010, 0, "popularity", []]);
  assert.deepEqual([reply.changes, reply.lookup], [[], NO_LOOKUP]);
  assert.equal(readReply("no json"), null);
});

test("film length is checked title by title, because TMDB's filter lets longer films through", async () => {
  const films = [{ id: 1, title: "Long", vote_count: 90, popularity: 9 }, { id: 2, title: "Short", vote_count: 80, popularity: 2 }, { id: 5, title: "Unknown", vote_count: 70, popularity: 5 }, { id: 6, title: "Popular", vote_count: 60, popularity: 7 }];
  const length = (id, runtime) => ({ [`/movie/${id}`]: { runtime, external_ids: { imdb_id: `tt${id}` } } });
  const { fetcher, tmdb } = world(null, {
    "/discover/movie": onePage(films),
    "/search/movie": (url) => ({ results: [{ id: url.searchParams.get("query") === "Long" ? 1 : 2, title: "x" }] }),
    ...length(1, 180), ...length(2, 95), ...length(5, 0), ...length(6, 119)
  });
  const film = { ...SPEC, media: "movie", genres: ["thriller"], exclude_genres: [], year_from: 0, year_to: 0, runtime_max: 119 };
  const row = await resolveCatalog({ ...film, sort: "trending_today", hide_watched: true, limit: 20 }, { tmdbKey: "k", fetcher });
  assert.deepEqual([row.sourceRef, row.live, row.count, row.hideWatched], ["tmdb:titles:m6,m2,hide_watched", false, 2, true]);
  const asked = tmdb().find((call) => call.url.pathname.endsWith("/discover/movie")).url.searchParams;
  assert.deepEqual([asked.get("sort_by"), asked.get("with_runtime.gte"), asked.get("with_runtime.lte")], ["popularity.desc", "1", "119"]);
  const best = await resolveCatalog({ ...film, sort: "imdb_rating" }, { tmdbKey: "k", fetcher });
  assert.equal(best.sourceRef, "tmdb:titles:m2,m6");
  const titles = [{ title: "Long", year: 0, media: "movie", why: "" }, { title: "Short", year: 0, media: "movie", why: "tense" }];
  const named = await resolveCatalog({ ...film, genres: [], sort: "as_listed", hide_watched: true, show: "titles", titles }, { tmdbKey: "k", fetcher });
  assert.equal(named.sourceRef, "tmdb:titles:m2,hide_watched");
  assert.deepEqual([named.show, named.preview[0].why], ["titles", "tense"]);
});

test("suggestions without a name are still shown, named after the question", async () => {
  const blank = { ...SPEC, title: "", genres: [], keywords: [], exclude_genres: [] };
  const { fetcher, calls } = world(answer({ catalogs: [blank, { ...SPEC, title: "", show: "titles", titles: [{ title: "Short", year: 0, media: "movie", why: "" }] }] }), { "/search/movie": { results: [{ id: 2, title: "Short" }] } });
  const { body } = await assistant(post({ message: "Something short", version: 2 }), ENV, counters(), { now: NOW, fetcher });
  assert.deepEqual(body.catalogs.map((row) => [row.title, row.sourceRef]), [["Something short", "tmdb:titles:m2"]]);
  const { schema } = calls.find((call) => call.url.hostname === "api.anthropic.com").body.output_config.format;
  assert.equal(Object.keys(schema.properties).at(-1), "reply");
});

test("a member never gets an empty answer", async () => {
  const recap = { title: "Dark", year: 2017, season: 1, episode: 1 };
  const asked = { ...GUIDE, version: 2, message: "Where was I?", recap };
  const ai = (calls) => calls.filter((call) => call.url.hostname === "api.anthropic.com");
  const again = lookup({ recap });
  // The model asks for the same recap again and says nothing: it gets one more try.
  const answers = [answer({ reply: "", ...again }), answer({ reply: "A boy is gone." })];
  const second = world(() => claude(answers.shift()));
  const all = counters();
  const reply = await assistant(post(asked), ENV, all, { now: NOW, fetcher: second.fetcher });
  assert.deepEqual([reply.status, reply.body.reply, ai(second.calls).length], [200, "A boy is gone.", 2]);
  assert.deepEqual([all.requests.used, all.lookups.used], [0, 1]);
  // The answer to a lookup has no lookup to fill in.
  for (const call of ai(second.calls)) assert.equal("lookup" in call.body.output_config.format.schema.properties, false);
  // Still nothing: an error, and the request is given back.
  const none = counters();
  const failed = await assistant(post({ ...asked, recap: undefined }), ENV, none, { now: NOW, fetcher: world(answer({ reply: " " })).fetcher });
  assert.deepEqual([failed.status, none.requests.used], [502, 0]);
  // The first half may be silent, because the app goes on with the lookup.
  const first = world(answer({ reply: "", ...again }));
  const half = await assistant(post({ ...asked, recap: undefined }), ENV, counters(), { now: NOW, fetcher: first.fetcher });
  assert.deepEqual([half.status, half.body.lookup.recap.title, ai(first.calls).length], [200, "Dark", 1]);
});

const HOME = {
  ...GUIDE, version: 2, message: "Wat is er vanavond?", now: "2026-12-27T20:15:00",
  settings: [{ ref: "s1", name: "Subtitle size", where: "Subtitles", value: "Medium", options: ["Small", "Medium", "Large"] }, { ref: "s2", name: "Debrid", where: "Accounts" }]
};
const lookup = (value) => ({ lookup: { ...NO_LOOKUP, ...value } });

test("settings: only values the app offered, and only the settings it sent", async () => {
  const wanted = [
    change({ type: "setting_set", targets: ["s1"], name: "large" }), change({ type: "setting_set", targets: ["s1"], name: "Huge" }), change({ type: "setting_set", targets: ["s1"], name: "Medium" }),
    change({ type: "setting_set", targets: ["s2"], name: "x" }), change({ type: "setting_open", targets: ["s2", "s1"] }), change({ type: "setting_open", targets: ["s9"] })
  ];
  const { fetcher, calls } = world(answer({ reply: "Groter (s1).", changes: wanted }));
  const { body } = await assistant(post(HOME), ENV, counters(), { now: NOW, fetcher });
  assert.deepEqual(body.changes, [change({ type: "setting_set", targets: ["s1"], name: "Large" }), change({ type: "setting_open", targets: ["s2"] })]);
  assert.equal(body.reply, "Groter.");
  const { content } = calls[0].body.messages.at(-1);
  assert.match(content, /The member's time: Sunday 2026-12-27T20:15\n/);
  assert.match(content, /s1 Subtitle size \[Subtitles\] = Medium \(options: Small \/ Medium \/ Large\)\ns2 Debrid \[Accounts\] \(can only be opened\)/);
  assert.match(content, /The member's titles: not shared/);
});

test("what is on TV: a guide lookup, then programmes from that answer only", async () => {
  const all = counters();
  const asked = await assistant(post(HOME), ENV, all, { now: NOW, fetcher: world(answer(lookup({ guide: { on: true, words: [], from: "2026-12-27T20:15", to: "2026-12-27T23:59" } }))).fetcher });
  assert.deepEqual(asked.body.lookup, { words: [], groups: [], guide: { words: [], from: "2026-12-27T20:15", to: "2026-12-27T23:59" }, recap: null });
  const programmes = [{ ref: "e1", title: "Film", channel: "NPO 3", start: "2026-12-27T20:30", end: "2026-12-27T22:15", about: "Thriller" }];
  const { fetcher, calls } = world(answer({ programmes: ["e1", "e1", "e5"], ...lookup({ guide: { on: true, words: [], from: "", to: "" } }) }));
  const { body } = await assistant(post({ ...HOME, programmes }), ENV, all, { now: NOW, fetcher });
  assert.deepEqual([body.programmes, body.lookup, body.used, all.lookups.used], [["e1"], null, 1, 1]);
  assert.match(calls[0].body.messages.at(-1).content, /e1 Film \[NPO 3\] 2026-12-27T20:30 to 22:15: Thriller/);
  assert.deepEqual(JSON.parse(body.memo).on_tv, ["Film, NPO 3, 2026-12-27T20:30"]);
});

test("an app from before suggestions and settings is never offered them", async () => {
  const { fetcher } = world(answer(lookup({ guide: { on: true, words: [], from: "", to: "" }, recap: { title: "Dark", year: 2017, season: 1, episode: 1 } })));
  assert.equal((await assistant(post(GUIDE), ENV, counters(), { now: NOW, fetcher })).body.lookup, null);
});

test("titles go along only when the app sends them", async () => {
  const { fetcher, calls } = world(answer({}));
  const titles = [
    { ref: "w1", title: "Dark", year: 2017, media: "tv", state: "watching", season: 2, episode: 5, next: true }, { ref: "w2", title: "Heat", year: 1995, media: "movie", state: "watched" }
  ];
  await assistant(post({ ...HOME, titles }), ENV, counters(), { now: NOW, fetcher });
  assert.match(calls[0].body.messages.at(-1).content, /Watching now:\nw1 Dark \(2017, series, next is S2E5\)\nWatched, most recent first:\nw2 Heat \(1995, film\)\nOn the watchlist: nothing/);
});

test("a recap holds nothing past the last episode seen", async () => {
  const recap = { title: "Dark", year: 2017, season: 2, episode: 1 };
  const tmdb = {
    "/search/tv": { results: [{ id: 9, first_air_date: "1990-01-01" }, { id: 70523, first_air_date: "2017-12-01" }] },
    "/tv/70523": {
      name: "Dark",
      "season/1": { episodes: [{ episode_number: 1, name: "Secrets", overview: "A boy is gone." }] },
      "season/2": { episodes: [{ episode_number: 1, name: "Beginnings", overview: "Six months later." }, { episode_number: 2, name: "Dark Matter", overview: "SPOILER" }] }
    }
  };
  const asked = await assistant(post(HOME), ENV, counters(), { now: NOW, fetcher: world(answer(lookup({ recap }))).fetcher });
  assert.deepEqual(asked.body.lookup.recap, recap);
  const first = world(answer({ reply: "Een jongen is weg." }), tmdb);
  const all = counters();
  await assistant(post({ ...HOME, recap }), ENV, all, { now: NOW, fetcher: first.fetcher });
  const { content } = first.calls.find((call) => call.url.hostname === "api.anthropic.com").body.messages.at(-1);
  assert.match(content, /up to and including S2E1:\nS1E1 Secrets: A boy is gone\.\nS2E1 Beginnings: Six months later\./);
  assert.doesNotMatch(content, /SPOILER/);
  assert.deepEqual([all.requests.used, all.lookups.used], [0, 1]);
  const own = await ownKeyAssistant(post({ ...HOME, recap: { ...recap, episode: 0 } }), { TMDB_API_KEY: "k" }, { now: NOW, fetcher: world(null, tmdb).fetcher });
  assert.match(own.body.user, /before season 2:\nS1E1/);
  assert.doesNotMatch(own.body.user, /Six months/);
});

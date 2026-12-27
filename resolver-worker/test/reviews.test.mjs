import test from "node:test";
import assert from "node:assert/strict";
import { cleanReviewText, hasStrayLetters, loadReviewPage, parseReviewLanguage, parseReviewTarget, pickReviews, pointsOf, reviewPage, summaryOf, MAX_CHARS } from "../src/reviews.ts";

const ENV = { TRAKT_CLIENT_ID: "trakt", TMDB_API_KEY: "tmdb", ANTHROPIC_API_KEY: "key", REVIEWS_MONTHLY_BUDGET_USD: "10" };
const TARGET = { kind: "movie", imdb: "tt1234567" };
const LONG = "I went in without expecting much and came out wanting to see it again with my family. ";
let nextId = 1;
const comment = (extra = {}) => {
  const id = nextId++;
  return { id, parent_id: 0, comment: `${LONG}Number ${id}.`, spoiler: false, review: false, likes: 1, language: "en", created_at: "2026-07-20T10:00:00Z", user_stats: { rating: 8 }, user: { username: `user${id}`, name: null }, ...extra };
};

function counter() {
  let used = 0;
  return {
    get used() { return used; },
    async read() { return used; },
    async reserve(_month, count, limit) { if (used + count > limit) return { used, allowed: false }; used += count; return { used, allowed: true }; },
    async refund(_month, count) { return (used = Math.max(0, used - count)); }
  };
}
function memory() {
  const values = new Map();
  return { values, read: async (key) => structuredClone(values.get(key) ?? null), write: async (key, value) => { values.set(key, structuredClone(value)); } };
}

/** Stands in for Trakt, TMDB and Claude; the "translation" is the text with the language in front. */
function world({ comments = [], ratings = null, sentiments = null, tmdb = [], claude } = {}) {
  const calls = [];
  const fetcher = async (input, init) => {
    const url = new URL(typeof input === "string" ? input : input.url ?? input);
    const body = init?.body ? JSON.parse(init.body) : null;
    calls.push({ url, body });
    if (url.hostname === "api.anthropic.com") {
      const sources = JSON.parse(body.messages[0].content);
      const reply = claude?.(sources) ?? {};
      return Response.json({
        id: "msg", type: "message", role: "assistant", model: "claude-haiku-5-5", stop_reason: "end_turn", stop_sequence: null,
        content: [{ type: "text", text: JSON.stringify({ translations: reply.rows ?? sources.map(({ id, text }) => ({ id, text: `NL ${text}` })) }) }],
        usage: { input_tokens: 1_000, output_tokens: 800 }, ...reply.message
      });
    }
    if (url.hostname === "api.themoviedb.org") return Response.json(url.pathname.includes("/find/") ? { movie_results: [{ id: 42 }] } : { results: tmdb });
    const value = url.pathname.includes("/comments/") ? comments : url.pathname.endsWith("/ratings") ? ratings : sentiments;
    return value ? Response.json(value) : new Response("", { status: value === null ? 404 : 500 });
  };
  return { fetcher, calls, claude: () => calls.filter((call) => call.url.hostname === "api.anthropic.com") };
}

test("a long review no longer hides the most liked short one", () => {
  const picked = pickReviews([comment({ likes: 3, review: true, comment: LONG.repeat(10) }), comment({ likes: 86 }), comment({ likes: 17 })]);
  assert.deepEqual(picked.map((row) => row.likes), [86, 17, 3]);
});

test("replies, advertising, one-liners and second reviews of one person are left out", () => {
  const same = { user: { username: "same", name: "Same" } };
  const picked = pickReviews([
    comment({ parent_id: 5 }), comment({ comment: `@pedro ${LONG}` }), comment({ comment: "11/10" }), comment({ comment: `${LONG} watch free on best-films.xyz` }),
    comment({ likes: 9, ...same }), comment({ likes: 4, ...same })
  ]);
  assert.deepEqual(picked.map((row) => row.likes), [9]);
});

test("whole spoilers come last and never crowd out the rest", () => {
  const picked = pickReviews([...Array.from({ length: 4 }, () => comment({ spoiler: true, likes: 100 })), comment({ likes: 1 })]);
  assert.deepEqual(picked.map((row) => row.spoiler), [false, true, true]);
});

test("hidden parts stay marked and always in pairs", () => {
  assert.equal(cleanReviewText("Great. [spoiler]He **dies**[/spoiler] Wow"), "Great. [spoiler]He dies[/spoiler] Wow");
  assert.equal(cleanReviewText("Great. [SPOILER]He dies"), "Great. [spoiler]He dies[/spoiler]");
  assert.equal(cleanReviewText("Great[/spoiler] film"), "Great film");
  assert.equal(cleanReviewText("> **Great**, *really* **_good_**. S***!\n# A s*** of a f*ck, 5 * 3"), "Great, really good. S***!\nA s*** of a f*ck, 5 * 3");
  assert.equal(cleanReviewText(">*\"Quote\"*\r\n\r\n\r\nSee [this](https://x.y) &amp; that"), "\"Quote\"\n\nSee this & that");
  const cut = cleanReviewText(`[spoiler]${"A sentence. ".repeat(400)}[/spoiler]`);
  assert.ok(cut.length < MAX_CHARS + 20 && cut.endsWith("[/spoiler]"));
});

test("Chinese and Japanese reviews count without spaces", () => {
  assert.equal(pickReviews([comment({ language: "zh", comment: "这部电影的画面非常漂亮，音乐也很好，我会推荐给所有喜欢科幻的朋友。" })]).length, 1);
});

test("the summary needs real votes, the points at least two", () => {
  assert.deepEqual(summaryOf({ rating: 8.62, votes: 100, distribution: { 1: 5, 6: 5, 7: 20, 10: 70 } }), { average: 8.6, votes: 100, positive: 90, distribution: [5, 0, 0, 0, 0, 5, 20, 0, 0, 70] });
  assert.equal(summaryOf({ rating: 9, votes: 3, distribution: { 10: 3 } }), null);
  assert.equal(pointsOf({ good: [{ sentiment: "Nice" }], bad: [] }), null);
  assert.deepEqual(pointsOf({ good: ["a1x", "b2x", "c3x", "d4x"].map((sentiment) => ({ sentiment })), bad: null }), { good: ["a1x", "b2x", "c3x"], bad: [] });
});

test("addresses and languages are checked", () => {
  assert.deepEqual(parseReviewTarget("/reviews/show/tt11280740/1/9"), { kind: "show", imdb: "tt11280740", season: 1, episode: 9 });
  for (const path of ["/reviews/movie/tt11280740/1/9", "/reviews/movie/42", "/reviews/show/tt11280740/1", "/reviews/show/../x"]) assert.equal(parseReviewTarget(path), null);
  assert.deepEqual(["nl-NL", "pt_BR", "pt", "iw", "zh-Hant-TW", "zh", "xx", "", null].map(parseReviewLanguage), ["nl", "pt-BR", "pt", "he", "zh-TW", "zh-CN", null, null, null]);
});

test("TMDB fills in when Trakt has next to nothing, and a source that fails marks the page", async () => {
  const some = world({ comments: [comment()], tmdb: [{ id: "a", author: "Tim", content: LONG, author_details: { rating: 7 }, created_at: "2026-01-01" }] });
  const { page, complete } = await loadReviewPage(TARGET, ENV, some.fetcher);
  assert.deepEqual(page.reviews.map((row) => row.author), ["user" + (nextId - 1), "Tim"]);
  assert.equal(complete, true);
  assert.equal((await loadReviewPage(TARGET, ENV, world({ comments: undefined, ratings: undefined }).fetcher)).complete, true);
  const broken = async () => new Response("", { status: 500 });
  assert.equal((await loadReviewPage(TARGET, ENV, broken)).complete, false);
});

test("an episode asks Trakt for that episode only", async () => {
  const { fetcher, calls } = world({ comments: [comment()] });
  await loadReviewPage({ kind: "show", imdb: "tt1234567", season: 1, episode: 9 }, ENV, fetcher);
  assert.deepEqual(calls.map((call) => call.url.pathname), ["comments/likes", "ratings"].map((path) => `/shows/tt1234567/seasons/1/episodes/9/${path}`));
});

const PAGE = { ratings: null, sentiments: { good: [{ sentiment: "Great music" }], bad: [{ sentiment: "Slow start" }] } };

test("nothing is translated until somebody looks, and then once for everyone", async () => {
  const comments = [comment(), comment({ language: "nl" }), comment({ language: "pt" })];
  const { fetcher, claude } = world({ ...PAGE, comments });
  const store = memory();
  const budget = counter();
  const options = { store, budget, fetcher };

  const first = await reviewPage(TARGET, "nl", false, ENV, options);
  assert.equal(first.pending, true);
  assert.equal(claude().length, 0);

  const made = await reviewPage(TARGET, "nl", true, ENV, options);
  assert.equal(made.pending, false);
  assert.deepEqual(made.points, { good: ["NL Great music"], bad: ["NL Slow start"] });
  // The Dutch one needs no translation.
  assert.deepEqual(made.reviews.map((row) => Boolean(row.translation)), made.reviews.map((row) => row.language !== "nl"));
  assert.equal(claude().length, 1);
  assert.equal(budget.used, 500);

  const later = await reviewPage(TARGET, "nl", false, ENV, options);
  assert.deepEqual(later, made);
  assert.equal(claude().length, 1);
});

test("English readers only get the foreign reviews translated", async () => {
  const { fetcher, claude } = world({ ...PAGE, comments: [comment(), comment(), comment()] });
  const page = await reviewPage(TARGET, "en", true, ENV, { store: memory(), budget: counter(), fetcher });
  assert.equal(page.pending, false);
  assert.equal(claude().length, 0);
});

test("an edited review is translated again", async () => {
  const row = comment();
  const others = [comment(), comment()];
  const store = memory();
  await reviewPage(TARGET, "nl", true, ENV, { store, budget: counter(), fetcher: world({ comments: [row, ...others] }).fetcher });
  const edited = world({ comments: [{ ...row, comment: `${LONG}Edited.` }, ...others] });
  const page = await reviewPage(TARGET, "nl", true, ENV, { store, budget: counter(), fetcher: edited.fetcher });
  assert.equal(JSON.parse(edited.claude()[0].body.messages[0].content).length, 1);
  assert.ok(page.reviews.some((review) => review.translation?.endsWith("Edited.")));
});

test("a translation that lost its spoiler tags is not shown", async () => {
  const comments = [comment({ comment: `${LONG}[spoiler]He dies[/spoiler]` }), comment(), comment()];
  const { fetcher } = world({ comments, claude: (sources) => ({ rows: sources.map(({ id, text }) => ({ id, text: text.replace(/\[\/?spoiler]/g, "") })) }) });
  const page = await reviewPage(TARGET, "nl", true, ENV, { store: memory(), budget: counter(), fetcher });
  assert.deepEqual(page.reviews.map((row) => Boolean(row.translation)).sort(), [false, true, true]);
  assert.equal(page.pending, false);
});

test("a skipped or garbled translation gets one more try", async () => {
  const comments = [comment(), comment(), comment()];
  let asked = 0;
  const { fetcher, claude } = world({ comments, claude: (sources) => {
    asked += 1;
    return { rows: sources.map(({ id, text }, index) => ({ id, text: asked === 1 && index === 0 ? `Str\u0430nge ${text}` : `NL ${text}` })).slice(0, asked === 1 ? 2 : 3) };
  } });
  const page = await reviewPage(TARGET, "nl", true, ENV, { store: memory(), budget: counter(), fetcher });
  assert.equal(claude().length, 2);
  assert.equal(JSON.parse(claude()[1].body.messages[0].content).length, 2);
  assert.equal(page.pending, false);
  assert.ok(page.reviews.every((row) => row.translation.startsWith("NL ")));
});

test("a review that goes wrong twice keeps its original and is not paid for again", async () => {
  const comments = [comment(), comment(), comment()];
  const { fetcher, claude } = world({ comments, claude: (sources) => ({ rows: sources.map(({ id, text }) => ({ id, text: id === `trakt-${comments[0].id}` ? `Str\u0430nge ${text}` : `NL ${text}` })) }) });
  const options = { store: memory(), budget: counter(), fetcher };
  const page = await reviewPage(TARGET, "nl", true, ENV, options);
  assert.equal(page.pending, false);
  assert.equal(page.reviews.filter((row) => row.translation).length, 2);
  await reviewPage(TARGET, "nl", true, ENV, options);
  assert.equal(claude().length, 2);
});

test("letters of another alphabet are noticed, names in Latin letters are not", () => {
  assert.equal(hasStrayLetters("Strange", "\u0633\u062a\u0440", "ar"), true);
  assert.equal(hasStrayLetters("Strange", "\u0633\u062a\u0631 Marvel", "ar"), false);
  assert.equal(hasStrayLetters("Strange", "\u7279\u30ab\u306a", "ja"), false);
  assert.equal(hasStrayLetters("Strange", "\u7279", "zh-TW"), false);
  assert.equal(hasStrayLetters("\u0421\u0421\u0421\u0420", "de \u0421\u0421\u0421\u0420", "nl"), false);
});

test("without budget or when the AI fails the original stays, and it is tried again later", async () => {
  const comments = [comment(), comment(), comment()];
  const poor = world({ comments });
  const page = await reviewPage(TARGET, "nl", true, { ...ENV, REVIEWS_MONTHLY_BUDGET_USD: "0" }, { store: memory(), budget: counter(), fetcher: poor.fetcher });
  assert.equal(poor.claude().length, 0);
  assert.equal(page.reviews.length, 3);
  assert.equal(page.pending, true);

  const budget = counter();
  const store = memory();
  const cut = world({ comments, claude: () => ({ message: { stop_reason: "max_tokens" } }) });
  assert.equal((await reviewPage(TARGET, "nl", true, ENV, { store, budget, fetcher: cut.fetcher })).pending, true);
  assert.equal(store.values.size, 0);

  const refused = world({ comments, claude: () => ({ message: { stop_reason: "refusal", content: [] } }) });
  const kept = await reviewPage(TARGET, "nl", true, ENV, { store, budget, fetcher: refused.fetcher });
  assert.equal(kept.pending, false);
  assert.ok(kept.reviews.every((row) => !row.translation));
});

test("without an AI key nobody keeps asking", async () => {
  const { fetcher } = world({ comments: [comment(), comment(), comment()] });
  assert.equal((await reviewPage(TARGET, "nl", false, { ...ENV, ANTHROPIC_API_KEY: "" }, { store: memory(), budget: counter(), fetcher })).pending, false);
});

test("many long reviews are translated side by side", async () => {
  const comments = Array.from({ length: 6 }, () => comment({ comment: `${nextId} ${LONG.repeat(12)}` }));
  const { fetcher, claude } = world({ comments });
  const page = await reviewPage(TARGET, "nl", true, ENV, { store: memory(), budget: counter(), fetcher });
  assert.equal(claude().length, 6);
  assert.ok(page.reviews.every((row) => row.translation));
});

// Reviews on the details page: the server's page (the same as in the app), TMDB
// when it can't be reached, one translation per title, and hidden spoilers.
const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const text = load('components/details/detailsText.ts', { '@/lib/uiLocale': { uiLocales: () => ['en-US'] } });
const plain = (value) => JSON.parse(JSON.stringify(value));

function reviews(respond, config = { resolverUrl: 'https://resolver.test/' }) {
  const asked = [];
  const fetch = async (url) => { asked.push(String(url)); return respond(String(url)); };
  const module = load('lib/reviews.ts', { './config': { config }, fetch }, { fetch, URLSearchParams, AbortSignal });
  return { asked, ...module };
}
const answer = (body, status = 200) => ({ ok: status < 400, status, json: async () => body });
const PAGE = { summary: { average: 9, votes: 50, positive: 90, distribution: [0, 0, 0, 0, 0, 1, 2, 3, 4, 5] }, points: null, pending: true,
  reviews: [{ id: 'trakt-1', author: 'Mara', rating: 9, likes: 141, date: '2026-07-14', language: 'en', spoiler: false, text: 'Stunning' }] };

test('spoiler parts are found, also when they are never closed', () => {
  assert.deepEqual(plain(text.reviewParts('Good [spoiler]he dies[/spoiler] film')), [
    { text: 'Good ', spoiler: false }, { text: 'he dies', spoiler: true }, { text: ' film', spoiler: false }]);
  assert.deepEqual(plain(text.reviewParts('Good [SPOILER]he dies')), [{ text: 'Good ', spoiler: false }, { text: 'he dies', spoiler: true }]);
});

test('the server is asked by IMDb id, for a film, a series or one episode', async () => {
  const { asked, fetchReviewPage } = reviews(() => answer(PAGE));
  const page = await fetchReviewPage({ mediaType: 'movie', id: 1, imdbId: 'tt0111161' }, 'nl-NL', false);
  await fetchReviewPage({ mediaType: 'tv', id: 1396, imdbId: 'tt0903747', season: 1, episode: 9 }, 'nl-NL', true);
  assert.deepEqual(asked, ['https://resolver.test/reviews/movie/tt0111161?lang=nl-NL', 'https://resolver.test/reviews/show/tt0903747/1/9?lang=nl-NL&translate=1']);
  assert.equal(page.pending, true);
  assert.equal(page.reviews[0].content, 'Stunning');
  assert.equal(page.reviews[0].createdAt, '2026-07-14');
});

test('no server, no IMDb id or a failure gives null, so TMDB can fill in', async () => {
  const failing = reviews(() => answer({}, 404));
  assert.equal(await failing.fetchReviewPage({ mediaType: 'movie', id: 1, imdbId: 'tt0111161' }, 'nl', false), null);
  assert.equal(await failing.fetchReviewPage({ mediaType: 'movie', id: 1 }, 'nl', false), null);
  assert.equal(failing.asked.length, 1);
  assert.equal(await reviews(() => answer(PAGE), { resolverUrl: '' }).fetchReviewPage({ mediaType: 'movie', id: 1, imdbId: 'tt0111161' }, 'nl', false), null);
});

test('a page is asked once and translated once; what fails keeps its own language', async () => {
  const calls = [];
  let translated = { ...PAGE, reviews: [{ id: 'trakt-1', content: 'Stunning', translation: 'Prachtig' }] };
  const loaders = load('components/details/detailsLoaders.ts', {
    '@/lib/tmdb': { getReviews: async () => [{ id: 'tmdb', author: 'A', content: '<p>From TMDB</p>' }] },
    './detailsText': text,
    '@/lib/reviews': { fetchReviewPage: async (target, language, translate) => { calls.push([target.id, translate]); return target.id === 9 ? null : translate ? translated : { ...PAGE, reviews: [{ id: 'trakt-1', content: 'Stunning' }] }; } }
  });
  const request = { mediaType: 'movie', id: 1, imdbId: 'tt0111161', language: 'nl' };
  const page = await loaders.loadReviews(request);
  const after = await loaders.translateReviews(request, page);
  assert.equal(after.reviews[0].translation, 'Prachtig');
  assert.equal(after.pending, false);
  assert.equal((await loaders.loadReviews(request)).reviews[0].translation, 'Prachtig');
  assert.deepEqual(calls, [[1, false], [1, true]]);

  translated = null;
  const other = { ...request, id: 2 };
  const kept = await loaders.translateReviews(other, await loaders.loadReviews(other));
  assert.equal(kept.reviews[0].content, 'Stunning');
  assert.equal(kept.pending, false);

  const fallback = await loaders.loadReviews({ ...request, id: 9 });
  assert.equal(fallback.reviews[0].content, 'From TMDB');
  assert.equal(fallback.pending, false);
});

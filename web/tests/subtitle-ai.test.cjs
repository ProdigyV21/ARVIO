const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const plain = (value) => JSON.parse(JSON.stringify(value));

function translator(responses) {
  const requests = [];
  const queue = [...responses];
  const fetch = async (url, init) => {
    requests.push({ url, init, body: JSON.parse(init.body) });
    const next = queue.shift() ?? { status: 500, body: {} };
    return { ok: next.status >= 200 && next.status < 300, status: next.status, json: async () => next.body };
  };
  const module = load('lib/subtitleAi.ts', {}, { fetch, Math, JSON });
  const instance = new module.SubtitleTranslator('user-key-123', 'gemini', 'Dutch');
  const errors = [];
  instance.onError = (error) => errors.push(error);
  return { module, instance, requests, errors };
}

const geminiOk = (lines) => ({ status: 200, body: { candidates: [{ content: { parts: [{ thought: true, text: 'thinking…' }, { text: JSON.stringify(lines) }] } }] } });

test('own-key Gemini uses gemini-3.5-flash-lite like Android, with minimal thinking and the key in a header', async () => {
  const h = translator([geminiOk(['Hallo daar'])]);
  assert.equal(await h.instance.translate('Hello there'), 'Hallo daar');
  const [request] = h.requests;
  assert.equal(h.module.GEMINI_MODEL_ID, 'gemini-3.5-flash-lite');
  assert.equal(request.url, 'https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent');
  assert.equal(request.url.includes('user-key-123'), false, 'the key never goes in the URL');
  assert.equal(request.init.headers['x-goog-api-key'], 'user-key-123');
  assert.deepEqual(plain(request.body.generationConfig), { temperature: 0.1, responseMimeType: 'application/json', thinkingConfig: { thinkingLevel: 'minimal' } });
  assert.equal(request.body.safetySettings.length, 4);
  assert.ok(request.body.system_instruction.parts[0].text.includes('Dutch'));
  assert.match(request.body.contents[0].parts[0].text, /^Translate to Dutch:\n\["Hello there"\]$/);
  assert.equal(h.errors.length, 0);
});

test('a failed translation is reported to the viewer instead of silently showing the original', async () => {
  const h = translator([{ status: 404, body: { error: { message: 'gone' } } }]);
  assert.equal(await h.instance.translate('Hello'), 'Hello');
  assert.equal(h.errors.length, 1);
  assert.equal(h.errors[0].kind, 'model');
  assert.match(h.errors[0].message, /model is unavailable/);
  const auth = translator([{ status: 403, body: {} }]);
  await auth.instance.translate('Hi');
  assert.match(auth.errors[0].message, /rejected the API key/);
  const garbled = translator([{ status: 200, body: { candidates: [{ content: { parts: [{ text: 'not json' }] } }] } }]);
  assert.equal(await garbled.instance.translate('Hi'), 'Hi');
  assert.equal(garbled.errors[0].kind, 'response');
});

test('transient Gemini errors retry before failing, and content blocks stay quiet', async () => {
  const h = translator([{ status: 503, body: {} }, geminiOk(['Ja'])]);
  assert.equal(await h.instance.translate('Yes'), 'Ja');
  assert.equal(h.requests.length, 2);
  assert.equal(h.errors.length, 0);
  const blocked = translator([{ status: 200, body: { promptFeedback: { blockReason: 'PROHIBITED_CONTENT' } } }]);
  assert.equal(await blocked.instance.translate('Line'), 'Line');
  assert.equal(blocked.errors.length, 0, 'a content-policy block is not actionable (same as Android)');
});

function premiumTranslator(responses, { key = '', ticket = 'ticket-1' } = {}) {
  const requests = [];
  const queue = [...responses];
  const fetch = async (url, init) => {
    const body = JSON.parse(init.body);
    requests.push({ url, init, body });
    const next = queue.shift() ?? { status: 500, body: {} };
    return { ok: next.status >= 200 && next.status < 300, status: next.status, json: async () => typeof next.body === 'function' ? next.body(body) : next.body };
  };
  const mocks = { './streamTicket': { currentStreamTicket: () => ticket }, './config': { config: { resolverUrl: 'https://resolve.test/', paywallEnabled: true } } };
  const module = load('lib/subtitleAi.ts', mocks, { fetch, Math, JSON });
  const instance = new module.SubtitleTranslator(key, 'gemini', 'Dutch', true);
  const errors = [];
  instance.onError = (error) => errors.push(error);
  return { instance, requests, errors };
}
const premiumOk = { status: 200, body: ({ lines }) => ({ text: JSON.stringify(lines.map((line, i) => `${i}: nl ${line}`)), used: lines.length, limit: 25000 }) };

test('Premium translates through the ARVIO server with the member ticket and no API key', async () => {
  const h = premiumTranslator([premiumOk]);
  assert.deepEqual(await Promise.all([h.instance.translate('Hello'), h.instance.translate('Bye')]), ['nl Hello', 'nl Bye']);
  assert.equal(h.requests.length, 1);
  assert.equal(h.requests[0].url, 'https://resolve.test/ai/subtitles');
  assert.equal(h.requests[0].init.headers.authorization, 'Bearer ticket-1');
  assert.deepEqual(plain(h.requests[0].body), { language: 'Dutch', lines: ['Hello', 'Bye'] });
  assert.equal(h.errors.length, 0);
});

test('Premium starts with a small batch and then bundles up to 40 lines', async () => {
  const h = premiumTranslator(Array(4).fill(premiumOk));
  await Promise.all(Array.from({ length: 70 }, (_, i) => h.instance.translate(`Line ${i}`)));
  assert.deepEqual(h.requests.map((r) => r.body.lines.length), [12, 40, 18]);
});

test('a used-up Premium month stops asking, and says so once', async () => {
  const h = premiumTranslator([{ status: 429, body: { error: 'monthly_limit' } }]);
  assert.equal(await h.instance.translate('Hello'), 'Hello');
  assert.equal(await h.instance.translate('Again'), 'Again');
  assert.equal(h.requests.length, 1);
  assert.equal(h.errors.length, 1);
  assert.equal(h.errors[0].message, "AI subtitles: this month's ARVIO Premium allowance is used up");
});

test('an own key takes over when the Premium month is used up', async () => {
  const h = premiumTranslator([{ status: 429, body: {} }, geminiOk(['Hallo']), geminiOk(['Dag'])], { key: 'own-key' });
  assert.equal(await h.instance.translate('Hello'), 'Hallo');
  assert.equal(await h.instance.translate('Bye'), 'Dag');
  assert.deepEqual(h.requests.map((r) => new URL(r.url).host), ['resolve.test', 'generativelanguage.googleapis.com', 'generativelanguage.googleapis.com']);
  assert.equal(h.errors.length, 0);
});

test('one line the content filter stops does not cost the others their translation', async () => {
  const filter = { status: 200, body: ({ lines }) => lines.includes('bad') ? { text: '', blockReason: 'PROHIBITED_CONTENT' } : premiumOk.body({ lines }) };
  const h = premiumTranslator(Array(9).fill(filter));
  assert.deepEqual(await Promise.all(['a', 'b', 'bad', 'c'].map((line) => h.instance.translate(line))), ['nl a', 'nl b', 'bad', 'nl c']);
  assert.equal(h.errors.length, 0);
});

test('without a Premium ticket nothing is sent', async () => {
  const h = premiumTranslator([], { ticket: null });
  assert.equal(await h.instance.translate('Hello'), 'Hello');
  assert.equal(h.requests.length, 0);
  assert.equal(h.errors.length, 1);
});

test('the allowance is shown in hours, and an old regional pass has half', () => {
  const { premiumAiHours } = load('lib/premiumAi.ts', { './streamTicket': {}, './config': { config: {} } });
  assert.deepEqual(plain(premiumAiHours({ used: 0, limit: 25000 })), { used: 0, total: 30 });
  assert.deepEqual(plain(premiumAiHours({ used: 2000, limit: 25000 })), { used: 2.4, total: 30 });
  assert.deepEqual(plain(premiumAiHours({ used: 10000, limit: 25000 })), { used: 12, total: 30 });
  assert.deepEqual(plain(premiumAiHours({ used: 12500, limit: 12500 })), { used: 15, total: 15 });
});

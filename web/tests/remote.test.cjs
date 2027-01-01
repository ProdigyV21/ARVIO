// The page every TV serves to phones on its network: app/src/main/assets/remote/index.html.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

test('a held button sends its repeats one by one, and counts as pressed only once one was sent', async (t) => {
  t.mock.timers.enable({ apis: ['setTimeout'] });
  const page = fs.readFileSync(path.join(__dirname, '../../app/src/main/assets/remote/index.html'), 'utf8');
  const part = (from, to) => page.slice(page.indexOf(from), page.indexOf(to));
  const sent = [], answers = [];
  const call = (_, { body }) => new Promise((done) => { sent.push(JSON.parse(body).k); answers.push(() => done({ ok: true })); });
  const settle = () => new Promise((done) => setImmediate(done));
  const { key, hold } = new Function('call', 'token', 'status', 'tap', 'document',
    part('let queue=', 'window.remoteKey') + part('const REPEATS=', 'function press(') + 'return {key,hold}')(call, 'token', () => {}, () => {}, { querySelector: () => null });
  let pressed = false;
  key('down', true);
  const release = hold('right', () => { pressed = true; });
  t.mock.timers.tick(400);
  await settle();
  // The repeat of the button before is still on its way: letting go now has to send the press.
  assert.deepEqual([pressed, sent], [false, ['down']]);
  answers[0]();
  await settle();
  t.mock.timers.tick(130);
  await settle();
  t.mock.timers.tick(130);
  await settle();
  assert.deepEqual([pressed, sent], [true, ['down', 'right']]);
  release();
  answers[1]();
  await settle();
  t.mock.timers.tick(1_000);
  await settle();
  assert.deepEqual(sent, ['down', 'right']);
});

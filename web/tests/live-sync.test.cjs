const test = require('node:test');
const assert = require('node:assert/strict');
const { load } = require('./load.cjs');

const settle = async () => { for (let i = 0; i < 10; i++) await Promise.resolve(); };

function fixture({ access = async () => ({ url: 'wss://live.example', ticket: 't1' }), renewMs } = {}) {
  const timers = new Map();
  let nextTimer = 1;
  const add = (run, delay) => { timers.set(nextTimer, { run, delay }); return nextTimer++; };
  const remove = (id) => { timers.delete(id); };
  const live = load('lib/liveSync.ts', {}, { setTimeout: add, clearTimeout: remove, setInterval: add, clearInterval: remove });
  const sockets = [];
  const connected = [];
  const changes = [];
  const renewals = [];
  const channel = live.openLiveChannel({
    access: (renew) => { renewals.push(renew); return access(renew); },
    renewMs,
    onConnected: (value) => connected.push(value),
    onChanged: (change) => changes.push(JSON.parse(JSON.stringify(change))),
    connect: (url, protocols) => {
      const socket = { url, protocols, sent: [], closed: false, send(text) { this.sent.push(text); }, close() { this.closed = true; } };
      sockets.push(socket);
      return socket;
    }
  });
  const fire = async (max) => {
    const due = [...timers].filter(([, timer]) => timer.delay <= max);
    for (const [id, timer] of due) { timers.delete(id); timer.run(); }
    await settle();
  };
  return { live, channel, sockets, connected, changes, renewals, timers, fire };
}

test('a change by another device is passed on, the page\'s own save is not', async () => {
  const f = fixture();
  await settle();
  assert.deepEqual([...f.sockets[0].protocols], ['arvio-live', 't1']);
  f.sockets[0].onopen();
  const say = (message) => f.sockets[0].onmessage({ data: typeof message === 'string' ? message : JSON.stringify(message) });
  say({ type: 'changed', revision: 'r2', origin: 'phone', kind: 'account' });
  say({ type: 'changed', revision: 'r3', origin: f.live.syncClientId, kind: 'account' });
  say({ type: 'changed', revision: 'r4', origin: 'phone', kind: 'progress' });
  say('pong');
  assert.deepEqual(f.changes, [{ revision: 'r2', isProgress: false }, { revision: 'r4', isProgress: true }]);
  assert.deepEqual(f.connected, [true]);
});

test('saves say how many others listen, and nothing once the channel is gone', async () => {
  const f = fixture();
  await settle();
  assert.equal('livePeers' in f.live.syncSender(), false);
  f.sockets[0].onopen();
  f.sockets[0].onmessage({ data: '{"type":"peers","peers":0}' });
  assert.equal(f.live.syncSender().livePeers, 0);
  f.sockets[0].onclose();
  assert.equal('livePeers' in f.live.syncSender(), false);
  assert.deepEqual(f.connected, [true, false]);
});

test('it comes back after a drop, and asks for a new ticket only when it was not let in', async () => {
  const f = fixture();
  await settle();
  f.sockets[0].onopen();
  f.sockets[0].onclose();
  await f.fire(2_000);
  assert.equal(f.sockets.length, 2);
  f.sockets[1].onclose();
  await f.fire(3_000);
  assert.deepEqual(f.renewals, [false, false, true]);
});

test('a connection that no longer answers is replaced', async () => {
  const f = fixture();
  await settle();
  f.sockets[0].onopen();
  await f.fire(45_000);
  assert.deepEqual(f.sockets[0].sent, ['ping']);
  await f.fire(20_000);
  assert.equal(f.sockets[0].closed, true);
  assert.deepEqual(f.connected, [true, false]);
});

test('a channel that ends with its ticket comes back with a new one before that', async () => {
  const f = fixture({ renewMs: 40_000 });
  await settle();
  f.sockets[0].onopen();
  await f.fire(40_000);
  assert.equal(f.sockets[0].closed, true);
  assert.equal(f.channel.send('x'), false);
  await f.fire(0);
  f.sockets[1].onopen();
  assert.equal(f.channel.send('x'), true);
  assert.deepEqual(f.connected, [true, false, true]);
});

test('each version of the account is announced once', () => {
  const live = load('lib/liveSync.ts');
  let heard = 0;
  const stop = live.onAccountDocument(() => { heard += 1; });
  live.announceAccountDocument('user:p1', 'r1');
  live.announceAccountDocument('user:p1', 'r1');
  live.announceAccountDocument('user:p1', 'r2');
  live.announceAccountDocument('user:p2', 'r2');
  assert.equal(heard, 3);
  stop();
  live.announceAccountDocument('user:p1', 'r3');
  assert.equal(heard, 3);
});

test('switched off: no connection, and closing stops everything', async () => {
  const off = fixture({ access: async () => null });
  await settle();
  assert.equal(off.sockets.length, 0);
  assert.equal([...off.timers.values()][0].delay, 30 * 60_000);
  const f = fixture();
  await settle();
  f.sockets[0].onopen();
  f.channel.close();
  assert.equal(f.sockets[0].closed, true);
  assert.equal(f.timers.size, 0);
});

test('reads follow a change at once, spaced out while changes keep coming', () => {
  let now = 100_000;
  const schedule = load('lib/liveSync.ts').createLiveSyncSchedule(() => now);
  assert.equal(schedule.delayMs(), null);
  schedule.request(false);
  assert.equal(schedule.delayMs(), 300);
  now += 300;
  assert.equal(schedule.delayMs(), 0);
  schedule.readStarted();
  schedule.request(false);
  now += 500;
  schedule.readEnded();
  assert.equal(schedule.delayMs(), 2_500);
  schedule.readStarted(); schedule.readEnded();
  schedule.request(true);
  assert.equal(schedule.delayMs(), 10_000);
  schedule.request(false);
  assert.equal(schedule.delayMs(), 2_500);
});

test('a page that keeps being woken slows down to once a minute', () => {
  let now = 100_000;
  const schedule = load('lib/liveSync.ts').createLiveSyncSchedule(() => now);
  for (let i = 0; i < 40; i++) { schedule.request(false); schedule.readStarted(); schedule.readEnded(); now += 3_000; }
  schedule.request(false);
  assert.equal(schedule.delayMs(), 57_000);
});

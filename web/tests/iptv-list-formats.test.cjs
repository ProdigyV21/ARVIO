const test = require('node:test');
const assert = require('node:assert/strict');
const { load, storage } = require('./load.cjs');

const plain = (value) => JSON.parse(JSON.stringify(value));
const stamp = (minutes) => new Date(Date.now() + minutes * 60_000).toISOString().replace(/[-:T]/g, '').slice(0, 14) + ' +0000';
const programme = (id, start, stop, body) =>
  `<programme channel="${id}" start="${stamp(start)}"${stop === null ? '' : ` stop="${stamp(stop)}"`}>${body}</programme>`;

function iptv(answers = {}, globals = {}) {
  const asked = [];
  const textRequest = async (url) => {
    const target = Object.keys(answers).find((key) => url === key || url.includes(encodeURIComponent(key)));
    asked.push(target ?? url);
    if (!target) throw new Error('no answer');
    return answers[target];
  };
  return { asked, ...load('lib/iptv.ts', { './storage': storage(), './http': { proxiedUrl: (url) => url, textRequest, streamTextRequest: async () => {} } }, globals) };
}
const parse = (text) => plain(iptv().parseM3u(text, 'list'));

test('a channel without a group takes the group line above its address', () => {
  const list = parse('#EXTM3U\n#EXTINF:-1,A\n#EXTGRP:News\nhttp://s.example/a.m3u8\n#EXTINF:-1 group-title="Kids",B\nhttp://s.example/b.m3u8');
  assert.deepEqual(list.map((channel) => channel.group), ['News', 'Kids']);
});

test('catch-up of the whole playlist applies unless a channel says otherwise', () => {
  const list = parse('#EXTM3U url-tvg="http://g.example/x" catchup="append" catchup-days="7" catchup-source="?utc={utc}"\n#EXTINF:-1,A\nhttp://s.example/a.m3u8\n#EXTINF:-1 catchup-type="shift" tvg-rec="3",B\nhttp://s.example/b.m3u8');
  assert.deepEqual(list.map((channel) => [channel.catchupType, channel.catchupDays, channel.catchupSource]),
    [['append', 7, '?utc={utc}'], ['shift', 3, '?utc={utc}']]);
});

test('options above the channel line count for that channel only', () => {
  const list = parse('#EXTM3U\n#EXTVLCOPT:http-user-agent=Player/1\n#EXTINF:-1,A\nhttp://s.example/a.m3u8\n#EXTINF:-1,B\nhttp://s.example/b.m3u8');
  assert.deepEqual(list.map((channel) => channel.requestHeaders), [{ 'User-Agent': 'Player/1' }, undefined]);
});

test('a channel in two groups shows in both, with the ids Android gives it', () => {
  const entry = (group) => `#EXTINF:-1 tvg-id="a" group-title="${group}",A\nhttp://s.example/a.ts\n`;
  const list = parse('#EXTM3U\n' + entry('Top') + entry('Sports') + entry('Top') + entry('Sports'));
  assert.deepEqual(list.map((channel) => channel.group), ['Top', 'Sports']);
  assert.deepEqual(list.map((channel) => channel.id), ['list:m3u:a:21-80d930cee1a58248', 'list:m3u:a:21-80d930cee1a58248~g2fec45a4']);
});

const playlist = { id: 'list', name: 'List', m3uUrl: 'http://p.example/list.m3u', epgUrl: '', enabled: true };

async function guideOf(guide, m3u, options = {}) {
  const app = iptv({
    'http://p.example/list.m3u': m3u, 'http://g.example/epg.xml': guide, 'http://own.example/epg.xml': '<tv></tv>'
  }, options.globals);
  const entry = { ...playlist, ...options.playlist };
  const snapshot = await app.loadIptvSnapshot([entry]);
  const result = await app.loadIptvGuideForChannels([entry], snapshot.channels);
  return { asked: app.asked, guide: snapshot.channels.map((channel) => plain(result[channel.id] ?? null)) };
}
const header = '#EXTM3U x-tvg-url="http://g.example/epg.xml"\n';

test('the guide a playlist names is used, unless the user filled in one', async () => {
  const xml = `<tv>${programme('a', -10, 20, '<title>Now</title>')}</tv>`;
  const m3u = header + '#EXTINF:-1 tvg-id="a",A\nhttp://s.example/a.m3u8';
  const { guide } = await guideOf(xml, m3u);
  assert.equal(guide[0].now.title, 'Now');
  const own = await guideOf(xml, m3u, { playlist: { epgUrl: 'http://own.example/epg.xml' } });
  assert.equal(own.guide[0], null);
  assert.ok(!own.asked.includes('http://g.example/epg.xml'));
});

test('a channel is matched on the display name when its guide id is unknown', async () => {
  const xml = `<tv><channel id="100"><display-name>Télé Québec</display-name></channel><channel id="101"><display-name><![CDATA[Tele Quebec HD]]></display-name></channel>
    <channel id="b"><display-name>Other name</display-name></channel><channel id="102"><display-name>B</display-name></channel>
    ${programme('100', -10, 20, '<title>Right</title>')}${programme('101', -5, 25, '<title>Second</title>')}
    ${programme('b', -10, 20, '<title>By id</title>')}${programme('102', -10, 20, '<title>By name</title>')}</tv>`;
  const { guide } = await guideOf(xml, header + '#EXTINF:-1 tvg-id="unknown",Tele Quebec HD\nhttp://s.example/a.m3u8\n#EXTINF:-1 tvg-id="b",B\nhttp://s.example/b.m3u8');
  assert.equal(guide[0].now.title, 'Right');
  assert.equal(guide[1].now.title, 'By id');
});

test('programmes without an end time last until the next one', async () => {
  const xml = `<tv>${programme('a', -10, null, '<title>Now</title>')}${programme('a', 20, null, '<title>Next</title>')}</tv>`;
  const { guide } = await guideOf(xml, header + '#EXTINF:-1 tvg-id="a",A\nhttp://s.example/a.m3u8');
  assert.equal(guide[0].now.title, 'Now');
  assert.equal(guide[0].now.endUtcMillis, guide[0].next.startUtcMillis);
  assert.equal(guide[0].next.endUtcMillis - guide[0].next.startUtcMillis, 3600_000);
});

test('guide text: CDATA, numbered characters, and the title in the language of the app', async () => {
  const xml = `<tv>${programme('a', -10, 20, '<title lang="en">News</title><title lang="nl">Journaal &#233; &amp;lt;</title><desc><![CDATA[a & b <i>]]></desc>')}</tv>`;
  const m3u = header + '#EXTINF:-1 tvg-id="a",A\nhttp://s.example/a.m3u8';
  const dutch = await guideOf(xml, m3u, { globals: { document: { documentElement: { lang: 'nl' } } } });
  assert.equal(dutch.guide[0].now.title, 'Journaal é &lt;');
  assert.equal(dutch.guide[0].now.description, 'a & b <i>');
  assert.equal((await guideOf(xml, m3u)).guide[0].now.title, 'News');
});

test('the episode stands in front of the description', async () => {
  const xml = `<tv>${programme('a', -10, 20, '<title>Show</title><sub-title>The party</sub-title><episode-num system="xmltv_ns">1.4.0/2</episode-num><desc>A surprise.</desc>')}${programme('a', 20, 50, '<title>Two</title><episode-num>S03E11</episode-num>')}</tv>`;
  const { guide } = await guideOf(xml, header + '#EXTINF:-1 tvg-id="a",A\nhttp://s.example/a.m3u8');
  assert.equal(guide[0].now.description, 'S2 E5 · The party. A surprise.');
  assert.equal(guide[0].next.description, 'S3 E11');
});

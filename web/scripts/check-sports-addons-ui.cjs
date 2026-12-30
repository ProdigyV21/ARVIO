const { chromium, expect } = require('@playwright/test');
const fs = require('node:fs');
const path = require('node:path');
const assert = require('node:assert/strict');

(async () => {
  const output = path.resolve(__dirname, '../../artifacts/sports-addons');
  fs.mkdirSync(output, { recursive: true });
  const browser = await chromium.launch({ channel: 'chrome', headless: true });
  try {
    for (const [name, width, height] of [['desktop', 1440, 1000], ['tablet', 820, 1180], ['mobile', 390, 844]]) {
      const page = await browser.newPage({ viewport: { width, height } });
      const errors = [];
      // The fixture renders Live TV on the server, which the app never does: its narrow layout differs there.
      page.on('pageerror', e => { if (!/^Hydration failed/.test(e.message)) errors.push(e.message); });
      let streamRequests = 0;
      let catalogRequests = 0;
      await page.route('**/api/proxy?**', async route => {
        const target = new URL(route.request().url()).searchParams.get('url') || '';
        if (target.includes('example.invalid/sports/catalog/')) {
          catalogRequests++;
          return route.fulfill({ json: { metas: [{ id: 'sport:fixture', type: 'sport', name: 'Stuttgart vs Viking',
            genres: ['Football'], releaseInfo: 'LIVE', description: 'LIVE NOW',
            released: new Date(Math.floor(Date.now() / 3600000) * 3600000).toISOString() },
          { id: 'sport:later', type: 'sport', name: 'Later United vs Evening City', genres: ['Football'],
            released: new Date((Math.floor(Date.now() / 3600000) + 3) * 3600000).toISOString() }] } });
        }
        if (target.includes('example.invalid/sports/stream/')) {
          streamRequests++;
          return route.fulfill({ json: { streams: [{ name: 'TIP: use an external player', url: 'https://example.invalid/tip.mp4' },
            { name: 'Test add-on HD', url: 'https://example.invalid/test.mp4',
            behaviorHints: { proxyHeaders: { request: { Referer: 'https://example.invalid' } } } }] } });
        }
        return route.fulfill({ json: { metas: [], streams: [] } });
      });
      await page.route('**/api/sports/**', route => route.fulfill({ json: { events: [], fixtures: [], broadcasts: [] } }));
      await page.goto(process.env.SPORTS_UI_URL || 'http://localhost:3108/dev/stabilization', { waitUntil: 'domcontentloaded' });
      await expect(page.locator('[data-fixture-ready="true"]')).toBeVisible({ timeout: 120000 });
      await expect(page.getByRole('button', { name: /^Stuttgart vs Viking/ }).first()).toBeVisible({ timeout: 30000 });
      await page.getByRole('button', { name: 'Sports', exact: true }).click();
      const cell = title => page.locator('.tv-event-cell').filter({ hasText: title }).first();
      const card = cell('Stuttgart vs Viking').locator('.tv-event-card'), picker = page.locator('dialog[open]');
      const played = async count => expect(page.locator(`[data-play-requests="${count}"]`)).toBeVisible();
      try { await expect(card).toBeVisible({ timeout: 30000 }); }
      catch (error) { console.log({ name, catalogRequests, errors }); throw error; }
      await expect(page.locator('.tv-sports-section').first()).toHaveAttribute('data-row', 'live-now');
      await expect(page.locator('.tv-sports-section[data-row="live-now"]')).toContainText('Stuttgart vs Viking');
      await expect(page.getByRole('tab').nth(1)).toHaveText('Today');
      await expect(page.getByRole('tab', { name: 'Yesterday' })).toHaveCount(0);
      assert.equal(streamRequests, 0, 'Catalog matching must not resolve streams eagerly');
      // The window behind "More options" holds the guide channels and the add-on; its tip row is no button.
      await cell('Stuttgart vs Viking').getByRole('button', { name: /^More options/ }).click();
      await expect(picker.locator('.tv-event-source').first()).toBeVisible();
      await picker.getByRole('button', { name: /Sports fixture/ }).click();
      await expect(picker.getByRole('button', { name: /Test add-on HD/ })).toBeVisible();
      await expect(picker.getByText('TIP: use an external player')).toBeVisible();
      await expect(picker.getByRole('button', { name: /TIP/ })).toHaveCount(0);
      await page.screenshot({ path: path.join(output, `${name}-combined-picker.png`) });
      await picker.getByRole('button', { name: 'Close', exact: true }).click();
      await page.getByRole('button', { name: 'Remove test playlist', exact: true }).click();
      await expect(card).toBeVisible({ timeout: 15000 });
      // A match that has not started opens its window and plays nothing.
      await cell('Later United').locator('.tv-event-card').click();
      await expect(picker).toBeVisible();
      await page.keyboard.press('Escape');
      await expect(picker).toHaveCount(0);
      await played(0);
      await page.screenshot({ path: path.join(output, `${name}-sports.png`) });
      // One click on a live match plays the add-on's first real stream.
      await card.click();
      await played(1);
      await expect(picker).toHaveCount(0);
      const active = await page.evaluate(() => document.body.innerText.includes('TIP: use an external player'));
      assert.equal(active, false, 'The tip row must not be played');
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false, 'No page overflow');
      assert.deepEqual(errors, []);
      console.log(`${name}: one-click start, window and add-on-only sources passed; ${streamRequests} on-demand requests`);
      await page.close();
    }
  } finally { await browser.close(); }
})().catch(error => { console.error(error); process.exitCode = 1; });

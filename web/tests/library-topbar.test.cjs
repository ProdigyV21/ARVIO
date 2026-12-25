// Library section tabs (Watchlists, My lists, Home servers, Calendar) stay below
// the fixed top bar. The bar's height follows the window, so a fixed offset let
// it cover the Calendar tabs on tall windows and swallow their clicks.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const library = fs.readFileSync(path.join(__dirname, '../app/library.css'), 'utf8');
const calendar = fs.readFileSync(path.join(__dirname, '../app/calendar.css'), 'utf8');

test('Library and Calendar start below where the top bar controls end', () => {
  assert.match(library, /\.screen\.oled-library \{ --library-top:max\(100px,calc\(var\(--topnav-bottom,0px\) \+ 12px\)\);[^}]*padding:var\(--library-top\) /);
  assert.match(library, /\.screen\.oled-library\.oled-calendar-screen \{ --library-top:max\(74px,calc\(var\(--topnav-bottom,0px\) \+ 8px\)\); \}/);
});

test('viewport-sized Library and Calendar parts give back the space the bar takes', () => {
  assert.match(library, /\.oled-grid-viewport \{[^}]*height:calc\(100dvh - 84px - var\(--library-top\)\)/);
  assert.match(library, /\.oled-library-content\.has-preview \{[^}]*height:calc\(100dvh - 84px - var\(--library-top\)\)/);
  assert.equal(calendar.match(/100dvh - \d+px - var\(--library-top,74px\)/g)?.length, 2);
});

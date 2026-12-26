const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const site = path.resolve(__dirname, '..');

test('the custom 404 uses Netlify fallback without shadowing TOML routes', () => {
  const redirects = fs.readFileSync(path.join(site, '_redirects'), 'utf8');
  assert.doesNotMatch(redirects, /^\/\*\s+\/404\.html/m);
  assert.match(redirects, /^\/companion\s+\/\s+301!/m);
  assert.match(redirects, /^\/companion\/\*\s+\/\s+301!/m);
  assert.ok(fs.existsSync(path.join(site, '404.html')));
});

// Writes pass.jpg and lifetime.jpg next to card.html (uses web/'s Playwright).
const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { chromium } = require("../../web/node_modules/@playwright/test");

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1600, height: 900 } });
  for (const card of ["pass", "lifetime"]) {
    await page.goto(`${pathToFileURL(path.join(__dirname, "card.html"))}?card=${card}`);
    await page.evaluate(() => document.fonts.ready);
    await page.screenshot({ path: path.join(__dirname, `${card}.jpg`), type: "jpeg", quality: 90 });
  }
  await browser.close();
})();

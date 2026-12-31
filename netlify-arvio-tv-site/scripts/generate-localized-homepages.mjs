// Writes the homepage of every language from the English one (index.html).
//
// index.html marks its text: data-i="key" (the element's text), data-l="key"
// (its aria-label or alt) and data-copy="key" (copy shared with the Premium
// page, premium/languages.json). scripts/homepage-locales/<language>.json holds
// the translations by key. A translation names the English tags inside the text
// as <1>...</1>, <2>...</2> in English order, and gets its numbers from
// {monthly}, {yearly}, {lifetime}, {perMonth}, {hours}, {requests} and {code}.
// A missing key, tag or number stops the build, so no language can fall behind.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const siteRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const readJson = (file) => JSON.parse(fs.readFileSync(path.join(siteRoot, file), "utf8"));
const source = fs.readFileSync(path.join(siteRoot, "index.html"), "utf8");
const premiumCopy = readJson("premium/languages.json");
const allowance = readJson("scripts/premium-ai-subtitles.json");
const downloaderCode = source.match(/class="tv-code"[^>]*>(\d+)</u)[1];

const localeDir = path.join(siteRoot, "scripts/homepage-locales");
const locales = fs.readdirSync(localeDir).filter((name) => name.endsWith(".json")).sort().map((name) => {
  const key = name.replace(/\.json$/u, "");
  const guideFile = path.join(siteRoot, "scripts/guide-locales", name);
  return { key, ...readJson(`scripts/homepage-locales/${name}`), slugs: fs.existsSync(guideFile) ? JSON.parse(fs.readFileSync(guideFile, "utf8")).slugs : {} };
});

// Guides linked from the homepage. pt and es keep their addresses in
// generate-localized-guides.mjs; the other languages in scripts/guide-locales/.
const guideRoutes = {
  "/guides/": { key: "guides", pt: "/pt-br/guias/", es: "/es/guias/" },
  "/jellyfin-android-tv/": { key: "jellyfin", pt: "/pt-br/jellyfin-android-tv/", es: "/es/jellyfin-android-tv/" },
  "/plex-emby-jellyfin/": { key: "servers", pt: "/pt-br/plex-emby-jellyfin/", es: "/es/plex-emby-jellyfin/" },
  "/trakt-simkl-sync/": { key: "tracking", pt: "/pt-br/sincronizacao-trakt-simkl/", es: "/es/sincronizacion-trakt-simkl/" },
  "/live-tv-epg/": { key: "live", pt: "/pt-br/tv-ao-vivo-epg/", es: "/es/tv-en-vivo-epg/" },
  "/fire-tv-media-player/": { key: "firetv", pt: "/pt-br/arvio-fire-tv/", es: "/es/arvio-fire-tv/" },
  "/samsung-tv/": { key: "samsung", pt: "/pt-br/samsung-tv/", es: "/es/samsung-tv/" },
};

const escapeText = (text) => text.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;");
const escapeAttribute = (text) => escapeText(text).replaceAll('"', "&quot;");

function translate(locale, premium, key, english) {
  const fail = (reason) => { throw new Error(`homepage-locales/${locale.key}.json: "${key}" ${reason}`); };
  const text = locale.strings[key];
  if (typeof text !== "string" || !text.trim()) fail("is missing");
  const numbers = {
    monthly: premium.priceMonthly, yearly: premium.priceYearly, lifetime: premium.priceLifetime, perMonth: premium.pricePerMonth,
    hours: allowance.hours, requests: allowance.assistantRequests, code: downloaderCode,
  };
  const tags = [...english.matchAll(/<([a-z]+)\b[^>]*>/gu)];
  const used = [];
  const html = text
    .replace(/<(\d)>(.*?)<\/\1>/gu, (_, number, inner) => {
      const tag = tags[number - 1] ?? fail(`uses <${number}>, which the English text does not have`);
      used.push(number);
      return `\u0001${number}\u0002${inner}\u0001/${number}\u0002`;
    });
  if (new Set(used).size !== tags.length || used.length !== tags.length) fail(`must use each of the ${tags.length} English tags once`);
  return escapeText(html)
    .replace(/\u0001(\/?)(\d)\u0002/gu, (_, close, number) => close ? `</${tags[number - 1][1]}>` : tags[number - 1][0])
    .replace(/\{(\w+)\}/gu, (_, name) => numbers[name] === undefined ? fail(`uses an unknown number {${name}}`) : String(numbers[name]));
}

function render(locale) {
  const { meta } = locale;
  const canonical = `https://arvio.tv/${meta.directory}/`;
  const premium = premiumCopy[Object.keys(premiumCopy).find((code) => code === meta.lang || code.split("-")[0] === meta.lang.replace(/^nb$/u, "no").split("-")[0])];
  if (!premium) throw new Error(`No Premium copy for ${meta.lang}`);

  let html = source
    .replace(/(<([a-z0-9]+)\b[^>]*)\sdata-i="(\w+)"([^>]*>)([\s\S]*?)(<\/\2>)/gu, (_, before, tag, key, after, english, close) =>
      before + after + translate(locale, premium, key, english) + close)
    .replace(/<[a-z0-9]+\b[^>]*\sdata-l="(\w+)"[^>]*>/gu, (tag, key) => tag
      .replace(/\sdata-l="\w+"/u, "")
      .replace(/\b(aria-label|alt)="[^"]+"/u, (_, name) => `${name}="${escapeAttribute(translate(locale, premium, key, ""))}"`))
    .replace(/(<([a-z0-9]+)\b[^>]*\bdata-copy="(\w+)"[^>]*>)[^<]*(<\/\2>)/gu, (_, open, tag, key, close) => {
      if (!premium[key]) throw new Error(`No Premium copy "${key}" for ${meta.lang}`);
      return open + escapeText(premium[key]) + close;
    })
    .replace(/(<script type="application\/json" id="home-copy">)([\s\S]*?)(<\/script>)/u, (_, start, json, end) => {
      const copy = Object.fromEntries(Object.entries(JSON.parse(json)).map(([key, english]) => [key, translate(locale, premium, key, english)]));
      return start + JSON.stringify(copy).replaceAll("<", "\\u003c") + end;
    });

  const title = escapeAttribute(meta.title);
  const description = escapeAttribute(meta.description);
  html = html
    .replace('<html lang="en">', `<html lang="${meta.lang}"${meta.dir ? ` dir="${meta.dir}"` : ""}>`)
    .replace(/<title>[^<]+<\/title>/u, `<title>${title}</title>`)
    .replace('<link rel="canonical" href="https://arvio.tv/">', `<link rel="canonical" href="${canonical}">`)
    .replace('<meta property="og:url" content="https://arvio.tv/">', `<meta property="og:url" content="${canonical}">`)
    .replace('<meta property="og:site_name" content="ARVIO">', `<meta property="og:site_name" content="ARVIO">\n<meta property="og:locale" content="${meta.locale}">`)
    .replace(/(<meta (?:property|name)="(?:og:|twitter:)title" content=")[^"]+/gu, (_, start) => start + title)
    .replace(/(<meta (?:property|name)="(?:og:|twitter:)?description" content=")[^"]+/gu, (_, start) => start + description)
    .replace(/(<script type="application\/ld\+json">)([\s\S]*?)(<\/script>)/gu, (_, start, json, end) =>
      start + JSON.stringify({ ...JSON.parse(json), description: meta.description, inLanguage: meta.lang, url: canonical }).replaceAll("<", "\\u003c") + end)
    // The Premium page in the same language (scripts/build-localized-premium.mjs).
    .replaceAll('href="/premium/"', `href="/${meta.directory}/premium/"`);
  for (const [route, guide] of Object.entries(guideRoutes)) {
    const target = guide[locale.key] ?? locale.slugs[guide.key];
    if (target) html = html.replaceAll(`href="${route}" hreflang="en"`, `href="${target}"`).replaceAll(`href="${route}"`, `href="${target}"`)
      // The same link inside the text of #home-copy.
      .replaceAll(`href=\\"${route}\\"`, `href=\\"${target}\\"`);
  }
  return html;
}

for (const locale of locales) {
  const directory = path.join(siteRoot, locale.meta.directory);
  fs.mkdirSync(directory, { recursive: true });
  fs.writeFileSync(path.join(directory, "index.html"), render(locale), "utf8");
}

console.log(`Generated ${locales.length} localized homepages.`);

// The Samsung TV guide in every language, from one layout. The texts are in
// scripts/samsung-guide-locales/<language>.json. A text names its links and bold
// words as <1>...</1>, <2>...</2>; what each number stands for is set here. A
// missing text or number stops the build, so no language can fall behind.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const directory = path.join(path.dirname(fileURLToPath(import.meta.url)), "samsung-guide-locales");
const read = (key) => JSON.parse(fs.readFileSync(path.join(directory, `${key}.json`), "utf8"));
const english = read("en");
const origin = "https://arvio.tv";
export const samsungGuideUpdated = "2026-12-31";
const beta = "Beta 1.0.0";
const release = "https://github.com/ProdigyV21/ARVIO/releases/tag/samsung-tv-v1.0.0";
const tool = "https://github.com/Apps2Samsung/Apps2Samsung";

// link(id) gives { href, inEnglish, title, text } of another guide in this language.
export function renderSamsungGuide({ key, htmlLang, dir, ogLocale, skip, breadcrumb, guides, home, guidesRoute, route, hreflang, chrome, link }) {
  const copy = read(key);
  const fail = (name, reason) => { throw new Error(`samsung-guide-locales/${key}.json: "${name}" ${reason}`); };
  for (const name of Object.keys(copy)) if (!(name in english)) fail(name, "is not used");
  const strong = ["<strong>", "</strong>"];
  const to = (href, inEnglish = key !== "en") => [`<a href="${href}"${inEnglish ? ' hreflang="en"' : ""}>`, "</a>"];
  const guide = (id) => { const { href, inEnglish } = link(id); return to(href, inEnglish); };
  const t = (name, ...tags) => {
    const text = copy[name];
    if (typeof text !== "string" || !text.trim()) fail(name, "is missing");
    const used = [];
    const html = text.replaceAll("&", "&amp;").replace(/<(\d)>(.*?)<\/\1>/gu, (_, number, inner) => {
      const tag = tags[number - 1] ?? fail(name, `uses <${number}>, which this text does not have`);
      used.push(number);
      return tag[0] + inner + tag[1];
    });
    if (used.length !== tags.length || new Set(used).size !== tags.length) fail(name, `must use each of its ${tags.length} tags once`);
    return html;
  };
  const attribute = (name) => t(name).replaceAll('"', "&quot;");
  const date = new Intl.DateTimeFormat(key === "en" ? "en-GB" : htmlLang, { dateStyle: "long", numberingSystem: "latn", timeZone: "UTC" }).format(new Date(samsungGuideUpdated));
  const url = origin + route;
  const image = `${origin}/assets/samsung-tv/home.webp`;
  const picture = (file, caption) => `<section class="screen-band"><div class="shell"><figure class="guide-capture"><img src="/assets/samsung-tv/${file}.webp" alt="${attribute(caption)}" width="1920" height="1080" loading="lazy"><figcaption>${t(caption)}</figcaption></figure></div></section>`;
  const questions = ["1", "2", "3", "4"].map((number) => [`q${number}`, `a${number}`]);
  const json = JSON.stringify({ "@context": "https://schema.org", "@graph": [
    { "@type": "TechArticle", headline: copy.h1, description: copy.description, dateModified: samsungGuideUpdated, inLanguage: htmlLang, author: { "@type": "Organization", name: "ARVIO" }, url, image },
    { "@type": "BreadcrumbList", itemListElement: [["ARVIO", origin + home], [guides, origin + guidesRoute], ["Samsung TV", url]].map(([name, item], index) => ({ "@type": "ListItem", position: index + 1, name, item })) },
    { "@type": "FAQPage", inLanguage: htmlLang, mainEntity: questions.map(([question, answer]) => ({ "@type": "Question", name: copy[question], acceptedAnswer: { "@type": "Answer", text: copy[answer] } })) }
  ] }).replaceAll("<", "\\u003c");
  const related = ["/how-arvio-works/", "servers", "live"].map((id) => { const { href, inEnglish, title, text } = link(id); return `<a class="related-link" href="${href}"${inEnglish ? ' hreflang="en"' : ""}><strong>${title}</strong><span>${text}</span></a>`; }).join("");

  return `<!DOCTYPE html>
<html lang="${htmlLang}"${dir ? ` dir="${dir}"` : ""}>
<head>
  <meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
  <title>${t("title")}</title>
  <meta name="description" content="${attribute("description")}">
  <link rel="canonical" href="${url}">
  ${hreflang}
  <link rel="icon" href="/assets/arvio-icon-512.png" type="image/png"><link rel="stylesheet" href="/guides/guide.css">
  <meta property="og:type" content="article"><meta property="og:site_name" content="ARVIO">${ogLocale ? `<meta property="og:locale" content="${ogLocale}">` : ""}<meta property="og:title" content="${attribute("title")}"><meta property="og:description" content="${attribute("description")}"><meta property="og:url" content="${url}"><meta property="og:image" content="${image}"><meta property="article:modified_time" content="${samsungGuideUpdated}">
  <meta name="twitter:card" content="summary_large_image"><meta name="twitter:title" content="${attribute("title")}"><meta name="twitter:description" content="${attribute("description")}"><meta name="twitter:image" content="${image}">
  <script type="application/ld+json">${json}</script>
  <script defer src="/guides/toc.js"></script>
  <script defer src="/assets/premium-journey.js?v=2"></script>
  <script defer src="/assets/support-nudge.js?v=3"></script>
</head>
<body class="practical-guide has-toc">
  <a class="skip-link" href="#content">${skip}</a>
  ${chrome.header}
  <main id="content">
    <section class="guide-intro"><div class="shell">
      <nav class="breadcrumb" aria-label="${breadcrumb}"><a href="${home}">ARVIO</a><span aria-hidden="true">/</span><a href="${guidesRoute}">${guides}</a><span aria-hidden="true">/</span><span>Samsung TV</span></nav>
      <h1>${t("h1")}</h1>
      <p class="lead">${t("lead")}</p>
      <div class="actions"><a class="button" href="#install">${t("goInstall")}</a><a class="button secondary" href="#works">${t("goWorks")}</a></div>
      <p class="guide-updated"><time datetime="${samsungGuideUpdated}">${t("updated").replace("{date}", date)}</time> · <bdi>${beta}</bdi></p>
    </div></section>
    <nav class="guide-jump" aria-label="${attribute("onPage")}">${["need", "install", "start", "works", "update", "help", "faq"].map((id) => `<a href="#${id}">${t(id)}</a>`).join("")}</nav>

    <section class="section compact" id="need"><div class="shell guide-reading">
      <h2>${t("need")}</h2>
      <ul><li>${t("need1", strong)}</li><li>${t("need2", strong)}</li><li>${t("need3", strong)}</li></ul>
    </div></section>
    ${picture("home", "capHome")}
    <section class="section" id="install"><div class="shell guide-reading">
      <h2>${t("install")}</h2>
      <ol class="setup-list">
        <li><h3>${t("step1")}</h3><p>${t("step1Text", to(`${tool}#get-it`))}</p></li>
        <li><h3>${t("step2")}</h3><p>${t("step2Text", strong, strong, strong, strong)}</p><p>${t("step2Ip", to(`${tool}/wiki/FAQ#-how-to-enable-developer-mode-on-your-tv`))}</p></li>
        <li><h3>${t("step3")}</h3><p>${t("step3Text")}</p></li>
        <li><h3>${t("step4")}</h3><p>${t("step4Text", strong, strong)}</p></li>
      </ol>
      <p>${t("file", strong, to(release))}</p>
    </div></section>
    <section class="section" id="start"><div class="shell guide-reading">
      <h2>${t("start")}</h2>
      <p>${t("start1")}</p>
      <p>${t("start2", guide("servers"), guide("live"), guide("/stremio-addons-android-tv/"))}</p>
    </div></section>
    ${picture("livetv", "capGuide")}
    <section class="section" id="works"><div class="shell guide-reading">
      <h2>${t("works")}</h2>
      <p>${t("worksText")}</p>
      <p>${t("notText")}</p>
      <ul>${["not1", "not2", "not3", "not4"].map((name) => `<li>${t(name, strong)}</li>`).join("")}</ul>
    </div></section>
    ${picture("player", "capPlayer")}
    <section class="section compact" id="update"><div class="shell guide-reading">
      <h2>${t("update")}</h2>
      <p>${t("updateText")}</p>
    </div></section>
    <section class="section" id="help"><div class="shell guide-reading">
      <h2>${t("help")}</h2>
      <h3>${t("help1")}</h3><p>${t("help1Text")}</p>
      <h3>${t("help2")}</h3><p>${t("help2Text", to(`${tool}/wiki/FAQ#windows-smart-app-control-blocks-apps2samsung`))}</p>
      <h3>${t("help3")}</h3><p>${t("help3Text")}</p>
      <div class="callout"><strong>${t("beta")}</strong><p>${t("betaText", to("https://discord.gg/UavuEYMfQ4"), to("https://github.com/ProdigyV21/ARVIO/issues"))}</p></div>
    </div></section>
    <section class="section" id="faq"><div class="shell guide-reading">
      <h2>${t("faq")}</h2>
      <div class="faq-list">${questions.map(([question, answer]) => `<details><summary>${t(question)}</summary><p>${t(answer)}</p></details>`).join("")}</div>
    </div></section>
    <section class="section"><div class="shell"><h2>${t("more")}</h2><div class="related-grid">${related}</div></div></section>
  </main>
  ${chrome.footer}
</body>
</html>
`;
}

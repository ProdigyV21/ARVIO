// The menu bar and footer of the homepage, for the pages next to it (guides,
// media kit). They are read from the homepage of the same language, so a change
// there reaches every page and no text is translated twice.
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const siteRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const pick = (html, pattern, what) => {
  const found = html.match(pattern);
  if (!found) throw new Error(`Homepage: ${what} not found`);
  return found[0];
};

// home: "/" or "/nl/". languages: { "nl": "/nl/handleidingen/" } by hreflang, for
// pages that exist in other languages. note: one closing sentence.
export function siteChrome(home, { languages = {}, note = "", guidesPage = false } = {}) {
  const html = fs.readFileSync(path.join(siteRoot, home, "index.html"), "utf8");
  let footer = pick(html, /<footer>[\s\S]*?<\/footer>/u, "footer");
  const premium = footer.match(/href="([^"]*\/premium\/)"/u)[1];
  const outside = (part) => part.replaceAll('href="#i-', 'href="/assets/home/icons.svg#i-');
  let header = pick(html, /<header class="nav">[\s\S]*?<\/header>/u, "menu bar")
    .replace('href="#top"', `href="${home}"`).replaceAll('href="#premium"', `href="${premium}"`).replaceAll('href="#get-app"', `href="${home}#get-app"`);
  if (guidesPage) header = header.replace(/(<nav [^>]*>(?:<a href="https:[^>]*>[^<]*<\/a>)*<a )/u, '$1aria-current="page" ');
  footer = footer.replace(/<a href="[^"]*"( lang="[^"]*" hreflang="([^"]*)")/gu, (link, rest, language) => languages[language] ? `<a href="${languages[language]}"${rest}` : link);
  if (note) footer = footer.replace("<footer>", `<footer>\n  <p class="foot-note">${note}</p>`);
  // The markers of the homepage's own translation step have no use here.
  const clean = (part) => outside(part).replace(/ data-(?:i|l|copy)="\w+"/gu, "");
  return { header: clean(header), footer: clean(footer) };
}

// English pages are written by hand; only what stands between the markers is ours.
export function refreshChrome(file, options) {
  const html = fs.readFileSync(file, "utf8");
  const note = html.match(/<p class="foot-note">([\s\S]*?)<\/p>/u)?.[1] ?? "";
  const { header, footer } = siteChrome("/", { ...options, note });
  const next = html
    .replace(/<!-- nav:start -->[\s\S]*?<!-- nav:end -->/u, () => `<!-- nav:start -->${header}<!-- nav:end -->`)
    .replace(/<!-- footer:start -->[\s\S]*?<!-- footer:end -->/u, () => `<!-- footer:start -->${footer}<!-- footer:end -->`);
  if (next !== html) fs.writeFileSync(file, next, "utf8");
}

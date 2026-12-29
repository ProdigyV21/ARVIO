// The TV app shows the Android app's texts. Every language file is the web
// dictionary plus all Android strings, looked up by their English text.
import fs from "node:fs";
import path from "node:path";

function decode(text) {
  return text
    .replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, "$1")
    .replace(/<\/?(?:b|i|u|xliff:g)[^>]*>/g, "")
    .replace(/^\s*"([\s\S]*)"\s*$/, "$1")
    .replace(/\\u([0-9a-fA-F]{4})/g, (_, code) => String.fromCharCode(parseInt(code, 16)))
    .replace(/\\n/g, "\n").replace(/\\(['"@?])/g, "$1").replace(/\\\\/g, "\\")
    .replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&#(\d+);/g, (_, code) => String.fromCharCode(Number(code))).replace(/&amp;/g, "&")
    .trim();
}

/** All texts of one language: strings.xml and the smaller files beside it. */
export function readFolder(folder) {
  return Object.assign({}, ...fs.readdirSync(folder).filter((file) => /strings\.xml$/.test(file)).map((file) => readStrings(path.join(folder, file))));
}

export function readStrings(file) {
  const xml = fs.readFileSync(file, "utf8").replace(/<!--[\s\S]*?-->/g, "");
  const strings = {};
  for (const [, name, value] of xml.matchAll(/<string name="([^"]+)"[^>]*>([\s\S]*?)<\/string>/g)) strings[name] = decode(value);
  for (const [, name, body] of xml.matchAll(/<plurals name="([^"]+)"[^>]*>([\s\S]*?)<\/plurals>/g)) {
    for (const [, quantity, value] of body.matchAll(/<item quantity="([^"]+)">([\s\S]*?)<\/item>/g)) strings[`${name}#${quantity}`] = decode(value);
  }
  return strings;
}

// Android folder names that differ from the web's locale names.
const folders = { iw: "he", "pt-rBR": "pt-BR", "pt-rPT": "pt-PT", "zh-rCN": "zh-CN", "zh-rTW": "zh-TW" };

export function buildDictionaries(repo, target) {
  fs.mkdirSync(target, { recursive: true });
  const res = path.join(repo, "app/src/main/res");
  const english = readFolder(path.join(res, "values"));
  const android = new Map();
  for (const folder of fs.readdirSync(res)) {
    const code = folder.match(/^values-([a-z]{2}(?:-r[A-Z]{2})?)$/)?.[1];
    if (code) android.set(folders[code] ?? code, readFolder(path.join(res, folder)));
  }
  const webFolder = path.join(repo, "web/public/i18n");
  const locales = new Set([...fs.readdirSync(webFolder).filter((file) => file.endsWith(".json")).map((file) => file.slice(0, -5)), ...android.keys()]);
  for (const locale of locales) {
    const webFile = path.join(webFolder, `${locale}.json`);
    const dictionary = fs.existsSync(webFile) ? JSON.parse(fs.readFileSync(webFile, "utf8")) : {};
    for (const [name, value] of Object.entries(android.get(locale) ?? {})) {
      const source = english[name] ?? (name.includes("#") ? english[`${name.split("#")[0]}#other`] : undefined);
      if (source && value && source !== value) dictionary[source] = value;
    }
    fs.writeFileSync(path.join(target, `${locale}.json`), JSON.stringify(dictionary));
  }
}

// The news sources and the words that sort stories into topics, read from the Android app's own
// lists so that both apps always know the same outlets (import from "arvio:news").
import fs from "node:fs";
import path from "node:path";

const TOPICS = ["film", "world", "national", "politics", "business", "tech", "science", "health", "climate", "sports", "entertainment", "gaming"];

/** The text between the bracket at `start` and its partner. */
function inside(source, start) {
  let depth = 0, quoted = false;
  for (let at = start; at < source.length; at++) {
    const char = source[at];
    if (quoted) { if (char === "\\") at++; else if (char === '"') quoted = false; continue; }
    if (char === '"') quoted = true;
    else if (char === "/" && source[at + 1] === "/") at = source.indexOf("\n", at);
    else if (char === "(") depth++;
    else if (char === ")" && --depth === 0) return source.slice(start + 1, at);
  }
  throw new Error("News lists: a bracket is missing");
}
const after = (source, name) => {
  const at = source.indexOf(name);
  if (at < 0) throw new Error(`News lists: ${name} not found`);
  return inside(source, source.indexOf("(", at + name.length - 1));
};
/** Kotlin's `a to b` in a mapOf becomes two arguments; the rest of these lists is JavaScript already. */
const pairs = (text) => text.replace(/(NewsTopic\.[A-Z]+|\b[A-Z]{2,}|"[A-Z]{2}") to /g, "$1, ").replace(/classifies = false/g, "OFF").replace(/narrowTo = (\w+)/g, "$1");

export function newsLists(repo) {
  const folder = path.join(repo, "app/src/main/kotlin/com/arflix/tv/data/news");
  const catalog = fs.readFileSync(path.join(folder, "NewsCatalog.kt"), "utf8");
  const classifier = fs.readFileSync(path.join(folder, "NewsTopicClassifier.kt"), "utf8");
  const names = Object.fromEntries(TOPICS.map((topic) => [topic.toUpperCase(), topic]));
  const mapOf = (...items) => Object.fromEntries(items.flatMap((item, at) => at % 2 ? [] : [[item, items[at + 1]]]));
  const listOf = (...items) => items;
  const source = (value) => ({ ...value, copy: (narrow) => ({ ...value, narrow }) });
  const helpers = {
    ...names, NewsTopic: names, INTERNATIONAL: "INT", OFF: { off: true }, mapOf, listOf, setOf: listOf,
    feed: (...feeds) => source({ feeds }), sections: (...paths) => ({ paths }),
    dedicated: (url, ...topics) => Object.fromEntries(topics.map((topic) => [topic, { feeds: [url] }])),
    p: (id, name, country, language, url, ...rest) => ({ id, name, country, language, url, topics: rest.find((item) => !item.off) ?? {}, ...(rest.some((item) => item.off) ? { plain: true } : {}) })
  };
  const read = (body, more = {}) => { const all = { ...helpers, ...more }; return new Function(...Object.keys(all), `return [${pairs(body)}]`)(...Object.values(all)); };
  const presets = read(after(catalog, "val presets: List<NewsProvider> = listOf("));
  const defaults = mapOf(...read(after(catalog, "private val countryDefaults: Map<String, List<String>> = mapOf(")));
  const filmWords = read(after(classifier, "private val filmWords = setOf("));
  const filmSections = [...filmWords, ...read(after(classifier, "private val filmSections = filmWords + setOf("))];
  const keywords = mapOf(...read(after(classifier, "private val keywords: Map<NewsTopic, Set<String>> = mapOf("), { filmSections }));
  const climateWords = read(after(classifier, "private val climateWords = setOf("));
  if (presets.length < 150 || Object.keys(keywords).length !== TOPICS.length) throw new Error("News lists: not everything was read");
  return { topics: TOPICS, presets, defaults, filmWords, keywords, climateWords };
}

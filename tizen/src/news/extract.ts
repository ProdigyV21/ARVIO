// The reader view of an outlet's page (Android's NewsArticleExtractor): finds the element that holds
// the story and keeps its text, headings, quotes, lists and pictures.
import { absolute, htmlDocument, textOf } from "./parse";

export type Block = { kind: "paragraph" | "heading" | "quote" | "item"; text: string } | { kind: "image"; url: string; caption: string | null };
export interface FullArticle { blocks: Block[]; image: string | null; author: string | null }
export const MIN_TEXT = 400;
const lengthOf = (blocks: Block[]) => blocks.reduce((sum, block) => sum + (block.kind === "image" ? 0 : block.text.length), 0);
export const wordCount = (article: FullArticle) => article.blocks.reduce((sum, block) => sum + (block.kind === "image" ? 0 : block.text.split(" ").filter(Boolean).length), 0);

const STRIP = "script, style, noscript, iframe, form, button, input, select, textarea, svg, canvas, nav, footer, aside, template, dialog, object, embed, video, audio, link, meta";
const NEGATIVE = /(^|[\s_-])(comment|comments|share|sharing|social|related|promo|newsletter|subscribe|subscription|advert|advertisement|ad|ads|adslot|dfp|sponsor|sponsored|cookie|consent|gdpr|banner|breadcrumb|breadcrumbs|footer|sidebar|widget|popup|modal|outbrain|taboola|recommended|recommendations|nav|navbar|navigation|menu|skip|toolbar|signup|trending|most-read|mostread|more-stories|read-more|readmore|tags|tag-list|author-bio|byline-bio|disclaimer|correction-box|masthead|header|topbar|login|visually-hidden|sr-only|print-only)($|[\s_-])/i;
const STRONG_NEGATIVE = /comment|outbrain|taboola|related|recommend|newsletter|promo/i;
const POSITIVE = /(^|[\s_-])(article|articlebody|article-body|article-content|story|story-body|storybody|entry-content|post-content|post-body|content-body|body-text|text-block|richtext|rich-text|main-content|article-text|paywall-content)($|[\s_-])/i;
const BOILERPLATE = /^(advertisement|read more|related:|see also|sign up|subscribe|follow us|share this|click here|listen to this article|lees ook|lees meer|mehr zum thema|lire aussi|leer más|leggi anche|te puede interesar|the post .* appeared first on|for the latest from|download our app)\b.*$/i;
const AFTER_STORY = /^(related( (topics|stories|articles|content))?|more on this story|more from .*|get in touch|read more|recommended( stories)?|lees ook|meer over .*|mehr zum thema|lesen sie auch|(à )?lire aussi|sur le même sujet|relaterat|så arbetar vi|relacionad[oa]s?|te puede interesar|leggi anche|leia também|les også|læs også|lue myös):?$/i;
const NEW_WINDOW = /\s*[([](opens? in (a )?new (window|tab)|(link )?opent in (een )?nieuw (venster|tabblad)|öffnet in (einem )?neuen (fenster|tab)|(s'ouvre dans une |ouvre une )?nouvelle fenêtre|se abre en (una )?(ventana nueva|nueva ventana)|external|externe link)[)\]]/gi;
const clean = (text: string) => text.replace(/\u00a0/g, " ").replace(NEW_WINDOW, "").replace(/\s+/g, " ").trim();
const all = (root: ParentNode, selector: string) => Array.from(root.querySelectorAll(selector));
const words = (element: Element) => `${element.getAttribute("class") ?? ""} ${element.id}`;
const tagOf = (element: Element) => element.tagName.toLowerCase();
const ownText = (element: Element) => Array.from(element.childNodes).filter((node) => node.nodeType === 3).map((node) => node.nodeValue ?? "");

// The same text is measured again and again while looking for the story.
let sizes = new WeakMap<Element, number>(), linked = new WeakMap<Element, number>();
const measured = (cache: WeakMap<Element, number>, element: Element, measure: () => number) => { let size = cache.get(element); if (size === undefined) cache.set(element, size = measure()); return size; };
let paragraphs = new WeakMap<Element, number>();
const textSize = (element: Element) => measured(sizes, element, () => textOf(element).length);
const paragraphText = (element: Element) => measured(paragraphs, element, () => all(element, "p").reduce((sum, p) => sum + textSize(p), 0));
const linkDensity = (element: Element) => measured(linked, element, () => { const total = textSize(element); return total ? all(element, "a").reduce((sum, a) => sum + textSize(a), 0) / total : 1; });
const forget = () => { sizes = new WeakMap(); linked = new WeakMap(); paragraphs = new WeakMap(); };

export function extract(html: string, base: string, title: string): FullArticle | null {
  forget();
  const page = htmlDocument(html);
  const meta = (...names: string[]) => { for (const name of names) { const content = page.querySelector(`meta[property="${name}"], meta[name="${name}"]`)?.getAttribute("content")?.trim(); if (content) return content; } return null; };
  const image = absolute(meta("og:image", "twitter:image"), base), author = meta("author", "article:author", "parsely-author");
  const about = { image: image.startsWith("http") ? image : null, author: author && !author.startsWith("http") ? author : null };
  const structured = structuredBody(page);
  cleanUp(page);
  const container = bestContainer(page);
  let blocks = container ? collect(container, base, title) : [];
  if (structured && lengthOf(blocks) < structured.length * 0.6) blocks = structuredBlocks(structured, title);
  return lengthOf(blocks) >= MIN_TEXT ? finish({ blocks, ...about }) : null;
}

/** A feed that carries the whole story needs no page. */
export function fromFeed(html: string, base: string, title: string): FullArticle | null {
  forget();
  const body = htmlDocument(html).body;
  all(body, STRIP).forEach((element) => element.remove());
  const blocks = collect(body, base, title);
  return lengthOf(blocks) >= MIN_TEXT ? finish({ blocks, image: null, author: null }) : null;
}

function finish(article: FullArticle): FullArticle {
  const first = article.blocks[0], hero = article.image ?? (first?.kind === "image" ? first.url : null);
  const name = (url: string) => url.split("?")[0].split("/").pop()!.replace(/\.[^.]*$/, "");
  // The picture behind the story is not repeated as the first one in it.
  let blocks = first?.kind === "image" && hero && (first.url === hero || name(first.url) === name(hero)) ? article.blocks.slice(1) : article.blocks;
  const end = blocks.findIndex((block, index) => index > Math.floor(blocks.length / 2) && block.kind === "heading" && AFTER_STORY.test(block.text));
  if (end >= 0) blocks = blocks.slice(0, end);
  while (blocks.length && blocks[blocks.length - 1].kind === "heading") blocks = blocks.slice(0, -1);
  return { ...article, blocks: blocks.slice(0, 400), image: hero };
}

const BLOCKS = /^(p|div|table|ul|ol|section|article|h1|h2|h3|h4|blockquote|figure|pre|main|aside)$/;
function cleanUp(page: Document) {
  const body = page.body;
  // Pictures that open large when pressed.
  all(body, "button").forEach((button) => { if (button.querySelector("img")) button.replaceWith(...Array.from(button.childNodes)); });
  all(page, `${STRIP}, [hidden], [aria-hidden=true], [role=navigation], [role=complementary], [role=banner], [role=contentinfo], [role=dialog], [role=alert], header`).forEach((element) => element.remove());
  const loose = all(body, "div").reduce((sum, div) => sum + (div.querySelector("br") ? ownText(div).reduce((size, text) => size + text.trim().length, 0) : 0), 0);
  const total = Math.max(1, paragraphText(body) + loose);
  const unlikely = all(body, "[class], [id]").filter((element) => {
    if (/^(body|html|article|main|p)$/.test(tagOf(element))) return false;
    const names = words(element);
    return names.trim() !== "" && NEGATIVE.test(names) && !POSITIVE.test(names) && element.getAttribute("itemprop") !== "articleBody" && (STRONG_NEGATIVE.test(names) || paragraphText(element) < total * 0.4);
  });
  unlikely.forEach((element) => element.remove());
  // Text set straight in a div with <br>s becomes paragraphs.
  for (const div of all(body, "div")) {
    if (!div.querySelector("br") || Array.from(div.children).some((child) => BLOCKS.test(tagOf(child)))) continue;
    if (ownText(div).reduce((sum, text) => sum + text.trim().length, 0) < 100) continue;
    const parts = looseParagraphs(div);
    div.textContent = "";
    for (const part of parts) { const p = page.createElement("p"); p.textContent = part; div.appendChild(p); }
  }
  forget();
}

function initialScore(element: Element): number {
  const tag = tagOf(element);
  let score = tag === "article" ? 10 : /^(main|section)$/.test(tag) ? 5 : /^(div|pre|td|blockquote)$/.test(tag) ? 3 : /^(ol|ul|dl|form|li)$/.test(tag) ? -3 : /^(h\d|th)$/.test(tag) ? -5 : 0;
  if (POSITIVE.test(words(element))) score += 25;
  if (element.getAttribute("itemprop") === "articleBody") score += 50;
  return score;
}
function bestContainer(page: Document): Element | null {
  const marked = page.querySelector("[itemprop=articleBody]");
  if (marked && paragraphText(marked) >= MIN_TEXT) return marked;
  const scores = new Map<Element, number>();
  for (const p of all(page.body, "p, pre, td")) {
    const text = textOf(p);
    if (text.length < 25) continue;
    const score = 1 + (text.match(/[,،，]/g)?.length ?? 0) + Math.min(text.length / 100, 3);
    let ancestor = p.parentElement;
    for (let level = 0; ancestor && level < 3 && tagOf(ancestor) !== "html"; level++, ancestor = ancestor.parentElement) scores.set(ancestor, (scores.get(ancestor) ?? initialScore(ancestor)) + score / [1, 2, 6][level]);
  }
  if (!scores.size) return null;
  const adjusted = (element: Element) => (scores.get(element) ?? 0) * (1 - linkDensity(element));
  const candidates = Array.from(scores.keys()), most = Math.max(...candidates.map(paragraphText));
  let top: Element | null = null, best = -Infinity;
  for (const element of candidates) if (paragraphText(element) >= most * 0.3 && adjusted(element) > best) { top = element; best = adjusted(element); }
  if (!top) return null;
  // A story split over sibling blocks lives in their common parent.
  let from: Element = top;
  for (let step = 0; step < 6; step++) {
    if (/^(article|main)$/.test(tagOf(from))) return top;
    const parent: Element | null = from.parentElement;
    if (!parent || /^(body|html)$/.test(tagOf(parent))) return top;
    const threshold = adjusted(top) * 0.4, own = paragraphText(top), beside = Array.from(parent.children).filter((child) => child !== from);
    if (beside.some((child) => adjusted(child) >= threshold) || beside.filter((child) => linkDensity(child) < 0.3).reduce((sum, child) => sum + paragraphText(child), 0) >= own * 0.25) top = parent;
    from = parent;
  }
  return top;
}

function collect(root: Element, base: string, title: string): Block[] {
  const out: Block[] = [];
  walk(root, base, out);
  const name = title.trim().toLowerCase(), seen = new Set<string>();
  return out.filter((block, index) => {
    if (index < 3 && (block.kind === "heading" || block.kind === "paragraph") && block.text.toLowerCase() === name) return false;
    const key = block.kind === "image" ? block.url : `${block.kind}:${block.text}`;
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

function walk(element: Element, base: string, out: Block[]) {
  const picture = (image: Element | null, caption: string | null) => { const block = image && imageBlock(image, caption, base); if (block) out.push(block); };
  for (const child of Array.from(element.children)) {
    const tag = tagOf(child);
    if (tag === "p") {
      all(child, "img").forEach((image) => picture(image, null));
      const text = clean(textOf(child));
      if (!text || text.startsWith("<!--") || BOILERPLATE.test(text) || (text.length < 140 && linkDensity(child) > 0.6)) continue;
      out.push({ kind: "paragraph", text });
    } else if (/^h[1-5]$/.test(tag)) {
      const text = clean(textOf(child));
      if (text.length >= 2 && text.length <= 200) out.push({ kind: "heading", text });
    } else if (tag === "blockquote") {
      const text = clean(textOf(child));
      if (text.length >= 10 && !/twitter|instagram|tiktok|embed/.test(child.getAttribute("class") ?? "")) out.push({ kind: "quote", text });
    } else if (tag === "ul" || tag === "ol") {
      if (linkDensity(child) >= 0.5) continue;
      for (const item of Array.from(child.children)) {
        if (tagOf(item) !== "li") continue;
        const image = item.querySelector("img"), text = clean(textOf(item));
        if (image && text.length > 300) walk(item, base, out);
        else if (image) { const captions = all(item, "figcaption, p"); picture(image, clean(textOf(captions[captions.length - 1] ?? item)) || null); }
        else if (text.length >= 15) out.push({ kind: "item", text });
      }
    } else if (tag === "figure" || tag === "picture") {
      const caption = child.querySelector("figcaption");
      picture(child.querySelector("img"), caption ? clean(textOf(caption)) || null : null);
    } else if (tag === "img") picture(child, null);
    else if (tag === "table") { if (child.querySelector("p")) walk(child, base, out); }
    else if (tag === "pre") { const text = clean(textOf(child)); if (text) out.push({ kind: "paragraph", text }); }
    else if (clean(ownText(child).join(" ")).length >= 80 && !Array.from(child.children).some((inner) => tagOf(inner) === "p")) looseParagraphs(child).forEach((text) => out.push({ kind: "paragraph", text }));
    else walk(child, base, out);
  }
}
function looseParagraphs(element: Element): string[] {
  const parts = [""];
  for (const node of Array.from(element.childNodes)) {
    if (node.nodeName === "BR") parts.push("");
    else if (node.nodeType === 3) parts[parts.length - 1] += node.nodeValue;
    else if (node.nodeType === 1) parts[parts.length - 1] += textOf(node);
  }
  return parts.map(clean).filter((text) => text.length >= 25 && !BOILERPLATE.test(text));
}
function imageBlock(image: Element, caption: string | null, base: string): Block | null {
  let url = "", widest = 0;
  for (const entry of (image.getAttribute("data-srcset") || image.getAttribute("srcset") || "").split(",")) {
    const [address, size = ""] = entry.trim().split(/\s+/), width = parseFloat(size) || 1;
    if (address && width <= 1600 && width > widest) { url = absolute(address, base); widest = width; }
  }
  if (!url) for (const name of ["data-src", "data-original", "data-lazy-src", "data-url", "src"]) { const found = absolute(image.getAttribute(name), base); if (found.startsWith("http")) { url = found; break; } }
  if (!url.startsWith("http") || /\.(svg|gif)$|pixel|spacer/.test(url)) return null;
  const width = Number(image.getAttribute("width") ?? NaN), height = Number(image.getAttribute("height") ?? NaN);
  return width < 200 || height < 120 ? null : { kind: "image", url, caption: caption?.slice(0, 300) ?? null };
}

/** schema.org `articleBody`, when the page has one. */
function structuredBody(page: Document): string | null {
  const find = (value: unknown): string | null => {
    if (Array.isArray(value)) { for (const part of value) { const found = find(part); if (found) return found; } return null; }
    if (!value || typeof value !== "object") return null;
    const record = value as Record<string, unknown>;
    return typeof record.articleBody === "string" ? record.articleBody : find(record["@graph"]) ?? find(record.mainEntity);
  };
  let best = "";
  for (const script of all(page, 'script[type="application/ld+json"]')) try { const body = find(JSON.parse(script.textContent ?? "")); if (body && body.length > best.length) best = body; } catch { /* not valid JSON */ }
  return best.length >= MIN_TEXT ? best : null;
}
function structuredBlocks(body: string, title: string): Block[] {
  const text = body.includes("</p>") ? all(htmlDocument(body), "p").map(textOf).join("\n") : body;
  let lines = text.split(/\n+/).map(clean).filter(Boolean);
  if (lines.length === 1) {
    // One long run of text reads better in paragraphs of a few sentences.
    const parts: string[] = [""];
    for (const sentence of lines[0].match(/[^.!?。]+(?:[.!?。]+(?=\s|$)|[.!?。]+|$)\s*/g) ?? [lines[0]]) { parts[parts.length - 1] += sentence; if (parts[parts.length - 1].length >= 350) parts.push(""); }
    lines = parts.map((part) => part.trim()).filter(Boolean);
  }
  return lines.filter((line) => line.toLowerCase() !== title.toLowerCase()).map((line) => ({ kind: "paragraph", text: line }));
}

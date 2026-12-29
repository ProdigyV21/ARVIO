// Reads RSS, RDF and Atom feeds (Android's NewsParsers and NewsPictures). Feeds in the wild are
// often not quite XML, so a small reader of our own takes them as they come.
import type { Article, Provider } from "./model";

interface Node { name: string; attributes: string; children: Node[]; text: string }
const NAMED: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'" };
const unescapeXml = (text: string) => text.includes("&") ? text.replace(/&(?:#(\d+)|#x([\da-f]+)|(amp|lt|gt|quot|apos));/gi, (all, decimal, hex, name) => { if (name) return NAMED[name.toLowerCase()]; const code = decimal ? Number(decimal) : parseInt(hex, 16); try { return String.fromCodePoint(code); } catch { return all; } }) : text;

export function readXml(source: string): Node {
  const root: Node = { name: "", attributes: "", children: [], text: "" }, open: Node[] = [root];
  const token = /<!\[CDATA\[([\s\S]*?)\]\]>|<!--[\s\S]*?-->|<[?!][^>]*>|<\/\s*([\w:.-]+)[^>]*>|<([\w:.-]+)((?:\s+(?:[^\s=>"']+(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'>]+))?))*)\s*(\/?)>/g;
  let last = 0;
  for (let match = token.exec(source); match; match = token.exec(source)) {
    const top = open[open.length - 1];
    if (match.index > last) top.text += unescapeXml(source.slice(last, match.index));
    last = token.lastIndex;
    if (match[1] !== undefined) top.text += match[1];
    else if (match[2]) { for (let at = open.length - 1; at > 0; at--) if (open[at].name === match[2]) { open.length = at; break; } }
    else if (match[3]) {
      const node: Node = { name: match[3], attributes: match[4] ?? "", children: [], text: "" };
      top.children.push(node);
      if (!match[5]) open.push(node);
    }
  }
  return root;
}
const attribute = (node: Node, name: string) => { const found = node.attributes.match(new RegExp(`(?:^|\\s)${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`)); return found ? unescapeXml(found[1] ?? found[2] ?? "") : ""; };
const every = (node: Node, name: string, out: Node[] = []) => { for (const child of node.children) { if (child.name === name) out.push(child); else every(child, name, out); } return out; };
const whole = (node: Node | undefined): string => node ? node.text + node.children.map(whole).join("") : "";
const childText = (node: Node, name: string) => whole(node.children.find((child) => child.name === name));

const parser = new DOMParser();
export const htmlDocument = (html: string) => parser.parseFromString(html, "text/html");
const BLOCK = /^(P|DIV|LI|UL|OL|BR|H[1-6]|TD|TR|TABLE|SECTION|ARTICLE|BLOCKQUOTE|FIGURE|FIGCAPTION|HEADER|FOOTER|PRE|DD|DT)$/;
/** The text of an element with one space between blocks, as jsoup gives it. */
export function textOf(element: globalThis.Node): string {
  let out = "";
  const walk = (node: globalThis.Node) => {
    for (let child = node.firstChild; child; child = child.nextSibling) {
      if (child.nodeType === 3) out += child.nodeValue;
      else if (child.nodeType === 1) {
        if (/^(SCRIPT|STYLE)$/.test(child.nodeName)) continue;
        const block = BLOCK.test(child.nodeName);
        if (block) out += " ";
        walk(child);
        if (block) out += " ";
      }
    }
  };
  walk(element);
  return out.replace(/\s+/g, " ").trim();
}
/** Feed text may be HTML, escaped HTML, or both. */
export function plainText(raw: string): string {
  let text = raw;
  for (let time = 0; time < 2 && /[<&]/.test(text); time++) text = textOf(htmlDocument(text).body);
  return text.replace(/\s+/g, " ").trim();
}

const COUNTER = /(rss|feed|tracking|counter)[-_]?pixel|\/pixel\.|\/tracking\/|spacer\.|blank\.gif/i;
export const absolute = (address: string | null | undefined, base: string) => { if (!address) return ""; try { return new URL(address, base).href; } catch { return ""; } };
function firstImage(html: string, base: string): string | null {
  if (!/<img/i.test(html)) return null;
  for (const image of Array.from(htmlDocument(html).querySelectorAll("img[src]"))) {
    const source = image.getAttribute("src") ?? "";
    if (COUNTER.test(source) || ["width", "height"].some((name) => { const size = parseInt(image.getAttribute(name) ?? "", 10); return size <= 3; })) continue;
    const address = absolute(source, base);
    return address.startsWith("http") ? address : null;
  }
  return null;
}
function enclosed(item: Node): string | null {
  let best: string | null = null, size = -1;
  for (const child of item.children) {
    const url = child.name === "enclosure" ? attribute(child, "url") : child.name === "link" && attribute(child, "rel") === "enclosure" ? attribute(child, "href") : "";
    const type = attribute(child, "type"), length = Number(attribute(child, "length")) || 0;
    if (url.startsWith("http") && (type.startsWith("image") || (!type && /\.(jpe?g|png|webp)(\?|$)/i.test(url))) && length > size) { best = url; size = length; }
  }
  return best;
}

/** Publishers that serve the feed's thumbnail at full size under a slightly different address. */
const LARGE: Array<[string, RegExp, string]> = [
  ["bbci.co.uk", /\/240\//, "/1024/"], ["nu.nl", /_sqr256/, "_wd1280"], ["volkskrant", /\/feature-crop\/320\/320\//, "/feature-crop/1200/800/"], ["spiegel", /_w520_r2\.08_/, "_w1200_r1.778_"],
  ["n-tv.de", /\/Img_4_3\/250\//, "/Img_16_9/1200/"], ["dw.com", /_302\.jpg/, "_605.jpg"], ["heise", /\/geometry\/450\//, "/geometry/1200/"], ["srf", /\/320ws\//, "/1280ws/"],
  ["nzz", /\?.*$/, "?width=1280&height=720&fit=crop&quality=75&auto=webp"], ["rtp.pt", /\?w=350\b/, "?w=1200"], ["ceskatelevize", /\?width=360\b/, "?width=1280"], ["yit.co.il", /_medium\.jpg$/, "_x-large.jpg"],
  ["rappler", /\?.*$/, "?w=1280"], ["cnnbrasil", /\?w=200\b/, "?w=1200"], ["eluniversal", /\bwidth=500\b/, "width=1200"], ["heraldcorp", /_T1\.jpg/, "_P1.jpg"], ["yna.co.kr", /_P2\.jpg/, "_P4.jpg"], ["aljazeera", /resize=1920%2C1440/, "resize=1200%2C900"]
];
export function largePicture(url: string): string {
  let host = "";
  try { host = new URL(url).hostname.toLowerCase(); } catch { return url; }
  const rule = LARGE.find(([site, pattern]) => host.includes(site) && pattern.test(url));
  return rule ? url.replace(rule[1], rule[2]) : url;
}

export function parseDate(raw: string): number | null {
  const text = raw.trim().replace(/\s+/g, " ");
  if (!text) return null;
  const at = Date.parse(text.replace(/([+-]\d\d)$/, "$1:00"));
  return Number.isNaN(at) ? null : at;
}

function parseItem(item: Node, provider: Provider, now: number): Article | null {
  const title = plainText(childText(item, "title"));
  const links = item.children.filter((child) => child.name === "link");
  const link = links.find((entry) => { const rel = attribute(entry, "rel"); return !rel || rel === "alternate"; }) ?? links[0];
  const address = (link && (attribute(link, "href") || whole(link))).trim() || childText(item, "guid").trim();
  if (!title || !address.startsWith("http")) return null;
  const description = childText(item, "description") || childText(item, "summary");
  const atom = item.children.find((child) => child.name === "content" && attribute(child, "type") !== "text");
  const content = childText(item, "content:encoded") || whole(atom);
  let summary = plainText(description);
  if (!summary && content) { const body = htmlDocument(content).body; const first = Array.from(body.querySelectorAll("p, h2, h3, li")).map(textOf).find(Boolean); summary = first ?? textOf(body); }
  if (summary === title) summary = "";
  const media = item.children.flatMap((child) => child.name === "media:group" ? child.children : [child]).filter((child) => /^media:(content|thumbnail)$/.test(child.name) && attribute(child, "url").startsWith("http") && /^(image)?$/.test(attribute(child, "medium")) && /^(image.*)?$/.test(attribute(child, "type")));
  const width = (node: Node) => Number(attribute(node, "width")) || 0;
  const widest = media.reduce<Node | null>((best, node) => !best || width(node) > width(best) ? node : best, null);
  const image = (widest && attribute(widest, "url")) || enclosed(item) || firstImage(description, provider.url) || firstImage(content, provider.url);
  let at: number | null = null;
  for (const name of ["pubDate", "published", "updated", "dc:date"]) if ((at = parseDate(childText(item, name))) !== null) break;
  if (at !== null) at = at - now > 3_600_000 ? null : Math.min(at, now);
  const categories = Array.from(new Set(item.children.filter((child) => /^(category|dc:subject)$/.test(child.name)).map((child) => plainText(attribute(child, "term") || whole(child)).toLowerCase()).filter((label) => label && label.length <= 60))).slice(0, 12);
  const author = item.children.find((child) => child.name === "author");
  const name = plainText(childText(item, "dc:creator") || (author ? childText(author, "name") || whole(author) : ""));
  const large = image ? largePicture(image) : null;
  return { link: address, title, summary, image: large, small: image && image !== large ? image : null, at, provider: provider.id, categories, content: content.length >= 1200 && content.length <= 200_000 ? content : null, author: name && name.length <= 80 && !name.includes("@") ? name : null };
}

export function parseFeed(xml: string, provider: Provider, now = Date.now()): { title: string | null; articles: Article[] } {
  const root = readXml(xml);
  let items = every(root, "item");
  if (!items.length) items = every(root, "entry");
  const links = new Set<string>(), articles: Article[] = [];
  for (const item of items) {
    const article = parseItem(item, provider, now);
    if (!article || links.has(article.link)) continue;
    links.add(article.link);
    if (articles.push(article) >= 60) break;
  }
  const feed = every(root, "channel")[0] ?? every(root, "feed")[0];
  return { title: feed ? plainText(childText(feed, "title")) || null : null, articles };
}

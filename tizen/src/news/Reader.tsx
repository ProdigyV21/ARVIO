// An open story in reader view (Android's NewsReader.kt). Left and Right go to the stories beside
// it, OK opens the film it is about, and a QR code leads to the original.
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import QRCode from "qrcode";
import { F, focusElement, glideTo, useKeys } from "~/ui/focus";
import { CrossImage, Icon, useAccent, useT } from "~/ui/kit";
import { wordCount, type Block } from "./extract";
import type { Article } from "./model";
import { joined, NewsPicture, TitlePill, useAgo, useLoadedPicture } from "./parts";
import { pictureOf, providerOf, type NewsState, type Reader as Open } from "./store";
import type { Title } from "./titles";

const STEP = 520;
export function Reader({ state, reader, hidden, onStep, onTitle, onNeed, onClose }: { state: NewsState; reader: Open; hidden: boolean; onStep: (step: 1 | -1) => void; onTitle: (title: Title) => void; onNeed: (article: Article) => void; onClose: () => void }) {
  const t = useT(), ago = useAgo(), accent = useAccent();
  const { article, full, queue, index } = reader, outlet = providerOf(state, article.provider)?.name, title = state.titles[article.link], next = index >= 0 ? queue[index + 1]?.article : undefined;
  const picture = useLoadedPicture(article, pictureOf(state, article) ?? full?.image ?? null, 0);
  const text = useRef<HTMLDivElement>(null), own = useRef<HTMLDivElement>(null);
  const goal = useRef(0);
  const [edge, setEdge] = useState(true);
  const look = () => { const element = text.current; if (element) setEdge(element.scrollTop < 2 || element.scrollTop + element.clientHeight > element.scrollHeight - 3); };
  useLayoutEffect(() => { goal.current = 0; if (text.current) glideTo(text.current, { y: 0 }, true); }, [article.link]);
  useLayoutEffect(look);
  useEffect(() => { if (!hidden) focusElement(own.current); }, [hidden]);
  useKeys((press) => {
    const { key } = press, element = text.current!;
    const step = key === "down" ? STEP : key === "up" ? -STEP : key === "chdown" ? STEP * 3 : key === "chup" ? -STEP * 3 : 0;
    if (step) { goal.current = Math.max(0, Math.min(element.scrollHeight - element.clientHeight, goal.current + step)); glideTo(element, { y: goal.current }); return true; }
    if (key === "back") onClose();
    // A held key would race through the whole row.
    else if ((key === "right" || key === "left") && !press.repeat) onStep(key === "right" ? 1 : -1);
    else if (key === "ok" && title) onTitle(title);
    return true;
  }, !hidden, 5);
  const minutes = full ? Math.max(1, Math.floor(wordCount(full) / 220)) : 0;
  const blocks: Block[] = full?.blocks ?? (article.summary ? [{ kind: "paragraph", text: article.summary }] : []);
  return <div className="story-page" data-layer="">
    <F className="sentinel" elementRef={own} auto />
    <CrossImage src={picture.src} ms={350} /><div className="story-shade" />
    <div className="story-scroll" ref={text} onScroll={look}><div className="story-text">
      <p className="story-meta">{joined([outlet, ago(article.at, false), full?.author ?? article.author, minutes ? t("%1$d min read", minutes) : null])}</p>
      <h1 dir="auto">{article.title}</h1>
      {title && <TitlePill title={title} hint="OK" />}
      <div className="story-space" />
      {blocks.map((block, at) => <BlockView key={at} block={block} accent={accent} />)}
      {reader.loading ? <p className="story-status">{t("Loading the full article…")}</p> : !full && <p className="story-status">{t("Only the summary is available here. The original article has the full story.")}</p>}
      <div className="story-original"><Code text={article.link} /><div><b>{t("Scan to open the original article on your phone")}</b><small>{joined([outlet, article.link])}</small></div></div>
    </div></div>
    {next && <div className={`story-next ${edge ? "is-on" : ""}`}>
      <div><small>{t("Next story")}<Icon name="arrowRight" size={16} /></small><b dir="auto">{next.title}</b></div>
      <div className="story-next-picture"><NewsPicture key={next.link} article={next} url={pictureOf(state, next)} name={providerOf(state, next.provider)?.name} nameSize={10} onNeed={onNeed} /></div>
    </div>}
  </div>;
}

function BlockView({ block, accent }: { block: Block; accent: string }) {
  if (block.kind === "image") return <figure className="story-image"><img src={block.url} alt="" decoding="async" />{block.caption && <figcaption dir="auto">{block.caption}</figcaption>}</figure>;
  if (block.kind === "heading") return <h2 dir="auto">{block.text}</h2>;
  if (block.kind === "quote") return <blockquote dir="auto" style={{ borderColor: accent }}>{block.text}</blockquote>;
  if (block.kind === "item") return <p className="story-item"><i>•</i><span dir="auto">{block.text}</span></p>;
  return <p className="story-paragraph" dir="auto">{block.text}</p>;
}

function Code({ text }: { text: string }) {
  const [url, setUrl] = useState("");
  useEffect(() => { let live = true; QRCode.toDataURL(text, { width: 400, margin: 0 }).then((found) => { if (live) setUrl(found); }).catch(() => undefined); return () => { live = false; }; }, [text]);
  return <span className="story-code">{url && <img src={url} alt="" />}</span>;
}

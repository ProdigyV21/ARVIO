// What people think of the title (Android's DetailsReviews.kt).
import { useEffect, useMemo, useRef, useState } from "react";
import { cleanReviewText, reviewParts } from "../../../web/components/details/detailsText";
import { useLanguage } from "@/lib/i18n";
import type { ReviewInfo, ReviewPage } from "@/lib/types";
import { F, glideTo, Overlay } from "~/ui/focus";
import { Icon, useDate, useT } from "~/ui/kit";
import { Strip } from "~/ui/Strip";
import type { useReviews } from "./useTitle";

export const scopeCount = (series: boolean) => series ? 2 : 0;
const tone = (rating: number) => rating >= 7 ? "good" : rating >= 5 ? "fair" : "poor";

function Head({ review, large = false }: { review: ReviewInfo; large?: boolean }) {
  const date = useDate();
  return <div className={`review-head ${large ? "is-large" : ""}`}>{review.rating ? <span className={`is-${tone(review.rating)}`}>{Math.round(Number(review.rating))}</span> : null}<b>{review.author}</b>{review.likes ? <i><Icon name="thumbUp" size={large ? 14 : 12} />{review.likes.toLocaleString()}</i> : null}<em>{date(review.createdAt, { month: "short", year: "numeric" })}</em></div>;
}
const textOf = (review: ReviewInfo, original: boolean) => cleanReviewText(!original && review.translation ? review.translation : review.content);

export function ReviewsRow({ state, series, episode, at, held, focused, scopeAt, markScope, markRow }: { state: ReturnType<typeof useReviews>; series: boolean; episode: { season: number; episode: number } | null; at: number; held: boolean; focused: boolean; scopeAt: number; markScope: (element: HTMLElement | null) => void; markRow: (element: HTMLElement | null) => void }) {
  const t = useT();
  const { page, translating, ownScope } = state;
  const reviews = page?.reviews ?? [];
  return <>
    <section ref={markScope} className="reviews-top is-titled">
      <div className="reviews-title"><h3>{t("Reviews")}</h3>
        {series && episode && <><span className={`scope ${!ownScope ? "is-chosen" : ""} ${scopeAt === 0 ? "is-on" : ""}`}>{t("Whole series")}</span><span className={`scope ${ownScope ? "is-chosen" : ""} ${scopeAt === 1 ? "is-on" : ""}`}>{t("S%1$d E%2$d", episode.season, episode.episode)}</span></>}
        {translating && <small>{t("Translating…")}</small>}</div>
      {page && (page.summary || page.points) && <Overview page={page} />}
      {page && !reviews.length && <p className="title-none">{t("No reviews for this episode yet")}</p>}
    </section>
    {reviews.length > 0 && <section ref={markRow}>
      <Strip count={reviews.length} at={at} width={760} gap={32} height={412} held={held} style={{ paddingTop: 28 }} keyOf={(index) => reviews[index].id}>
        {(index) => <Card review={reviews[index]} on={focused && index === at} />}
      </Strip>
    </section>}
  </>;
}

function Card({ review, on }: { review: ReviewInfo; on: boolean }) {
  const t = useT();
  return <div className={`review ${on ? "is-on" : ""}`}><Head review={review} />
    {review.spoiler ? <p className="is-warning">{t("This review gives away the plot")}</p> : <p>{reviewParts(textOf(review, false).replace(/\s*\n\s*/g, " ")).map((part, index) => part.spoiler ? <mark key={index}>{`\u00a0${t("spoiler")}\u00a0`}</mark> : <span key={index}>{part.text}</span>)}</p>}
    {on && <kbd>{t("OK to read")}</kbd>}
  </div>;
}

function Overview({ page }: { page: ReviewPage }) {
  const t = useT();
  const { summary, points } = page;
  const most = Math.max(1, ...(summary?.distribution ?? []));
  const column = (list: string[]) => list.slice(0, list.some((point) => point.length > 44) ? 2 : 3);
  return <div className="reviews-overview">
    {summary && <div className="reviews-share"><strong>{`${Math.round(summary.positive * (summary.positive <= 1 ? 100 : 1))}%`}</strong>
      <div className="reviews-bars">{summary.distribution.map((votes, index) => <i key={index} className={index >= 6 ? "is-good" : ""} style={{ height: Math.max(4, votes / most * 66) }} />)}</div>
      <p>{t("gave it a 7 or higher")}<br />{t("%1$s ratings on Trakt", summary.votes.toLocaleString())}</p></div>}
    {points?.good.length ? <div className="reviews-points"><small>{t("What people like")}</small>{column(points.good).map((point) => <p key={point}><i>+</i>{point}</p>)}</div> : null}
    {points?.bad.length ? <div className="reviews-points is-bad"><small>{t("What people criticise")}</small>{column(points.bad).map((point) => <p key={point}><i>−</i>{point}</p>)}</div> : null}
  </div>;
}

export function ReviewReader({ page, at: first, onClose }: { page: ReviewPage; at: number; onClose: (at: number) => void }) {
  const t = useT();
  const language = useLanguage();
  const [at, setAt] = useState(first);
  const [shown, setShown] = useState<string[]>([]);
  const [original, setOriginal] = useState(false);
  const body = useRef<HTMLDivElement>(null);
  const review = page.reviews[at];
  const open = shown.includes(String(review.id));
  useEffect(() => { if (body.current) body.current.scrollTop = 0; }, [at]);
  const parts = useMemo(() => reviewParts(textOf(review, original)), [review, original]);
  const hidden = !open && (review.spoiler || parts.some((part) => part.spoiler));
  const from = useMemo(() => { try { return new (Intl as any).DisplayNames([language], { type: "language" }).of(review.language); } catch { return review.language?.toUpperCase() ?? ""; } }, [language, review.language]);
  return <Overlay onClose={() => onClose(at)} className="scrim" onKey={(press) => {
    if (press.key === "left" || press.key === "right") { setAt((index) => Math.max(0, Math.min(page.reviews.length - 1, index + (press.key === "left" ? -1 : 1)))); return true; }
    if (press.key === "up" || press.key === "down") { if (body.current) glideTo(body.current, { y: body.current.scrollTop + (press.key === "up" ? -280 : 280) }); return true; }
    if (press.key === "ok") { if (hidden) setShown((all) => [...all, String(review.id)]); else if (review.translation) setOriginal((value) => !value); return true; }
    return false;
  }}>
    <F className="sentinel" auto />
    <div className="reader"><Head review={review} large />
      {review.translation && review.language && <small style={{ opacity: original ? 0 : 1 }}>{t("Translated from %1$s", from)}</small>}
      <div ref={body} className="reader-text">{hidden && review.spoiler ? <p className="is-warning">{t("This review gives away the plot")}</p> : <p>{parts.map((part, index) => part.spoiler && !open ? <mark key={index}>{`\u00a0${t("spoiler")}\u00a0`}</mark> : <span key={index}>{part.text}</span>)}</p>}</div>
      <div className="reader-foot">
        {(hidden || review.translation) && <b><kbd>OK</kbd>{t(hidden ? "Show spoilers" : original ? "Show translation" : "Show original")}</b>}
        <span>{`‹ ›  ${t("other reviews")}`}</span><span>{`↕  ${t("scroll")}`}</span><span>{t("Back to close")}</span><i className="grow" /><span>{`${at + 1} / ${page.reviews.length}`}</span>
      </div>
    </div>
  </Overlay>;
}

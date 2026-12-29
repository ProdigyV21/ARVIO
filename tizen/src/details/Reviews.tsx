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

function Head({ review }: { review: ReviewInfo }) {
  const date = useDate();
  return <div className="review-head">{review.rating ? <span className={`is-${tone(review.rating)}`}>{Number(review.rating).toFixed(review.rating % 1 ? 1 : 0)}</span> : null}<b>{review.author}</b>{review.likes ? <i><Icon name="thumbUp" size={12} />{review.likes}</i> : null}<em>{date(review.createdAt, { month: "short", year: "numeric" })}</em></div>;
}
const textOf = (review: ReviewInfo, original: boolean) => cleanReviewText(!original && review.translation ? review.translation : review.content);

export function ReviewsRow({ state, series, episode, at, held, focused, scopeFocused, markScope, markRow }: { state: ReturnType<typeof useReviews>; series: boolean; episode: { season: number; episode: number } | null; at: number; held: boolean; focused: boolean; scopeFocused: boolean; markScope: (element: HTMLElement | null) => void; markRow: (element: HTMLElement | null) => void }) {
  const t = useT();
  const { page, translating, ownScope } = state;
  const reviews = page?.reviews ?? [];
  return <>
    <section ref={markScope} className="reviews-top">
      <div className="reviews-title"><h3>{t("Reviews")}</h3>
        {series && episode && <><span className={`scope ${!ownScope ? "is-chosen" : ""} ${scopeFocused && !ownScope ? "is-on" : ""}`}>{t("Whole series")}</span><span className={`scope ${ownScope ? "is-chosen" : ""} ${scopeFocused && ownScope ? "is-on" : ""}`}>{t("S%1$d E%2$d", episode.season, episode.episode)}</span></>}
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
    {review.spoiler ? <p className="is-warning">{t("This review gives away the plot")}</p> : <p>{reviewParts(textOf(review, false)).map((part, index) => part.spoiler ? <mark key={index}>{t("spoiler")}</mark> : <span key={index}>{part.text}</span>)}</p>}
    {on && <small>{t("OK to read")}</small>}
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
  const [open, setOpen] = useState(false);
  const [original, setOriginal] = useState(false);
  const body = useRef<HTMLDivElement>(null);
  const review = page.reviews[at];
  useEffect(() => { setOpen(false); setOriginal(false); if (body.current) body.current.scrollTop = 0; }, [at]);
  const parts = useMemo(() => reviewParts(textOf(review, original)), [review, original]);
  const hidden = !open && (review.spoiler || parts.some((part) => part.spoiler));
  const from = useMemo(() => { try { return new (Intl as any).DisplayNames([language], { type: "language" }).of(review.language); } catch { return review.language?.toUpperCase() ?? ""; } }, [language, review.language]);
  return <Overlay onClose={() => onClose(at)} className="scrim" onKey={(press) => {
    if (press.key === "left" || press.key === "right") { setAt((index) => Math.max(0, Math.min(page.reviews.length - 1, index + (press.key === "left" ? -1 : 1)))); return true; }
    if (press.key === "up" || press.key === "down") { if (body.current) glideTo(body.current, { y: body.current.scrollTop + (press.key === "up" ? -280 : 280) }); return true; }
    if (press.key === "ok") { if (hidden) setOpen(true); else if (review.translation) setOriginal((value) => !value); return true; }
    return false;
  }}>
    <F className="sentinel" auto />
    <div className="reader"><Head review={review} />
      <div ref={body} className="reader-text">{hidden && review.spoiler ? <p className="is-warning">{t("This review gives away the plot")}</p> : <p>{parts.map((part, index) => part.spoiler && !open ? <mark key={index}>{t("spoiler")}</mark> : <span key={index}>{part.text}</span>)}</p>}</div>
      <div className="reader-foot">
        {hidden ? <b>{`OK  ${t("Show spoilers")}`}</b> : review.translation ? <b>{`OK  ${t(original ? "Show translation" : "Show original")}`}</b> : null}
        {review.translation && !original && <span>{t("Translated from %1$s", from)}</span>}<i className="grow" />
        <span>{`◀ ▶ ${t("other reviews")}`}</span><span>{`▲ ▼ ${t("scroll")}`}</span><span>{t("Back to close")}</span><b>{`${at + 1} / ${page.reviews.length}`}</b>
      </div>
    </div>
  </Overlay>;
}
